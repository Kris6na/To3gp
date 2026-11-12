package com.example.to3gp

import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import java.io.File

class MainActivity : Activity() {

    private class Item(val uri: Uri, val name: String) {
        var status = "waiting"   // waiting, converting, done, failed, stopped
        var error: String? = null
        var progress = 0
        @Volatile var cancel = false
        var bar: ProgressBar? = null
        var pct: TextView? = null
    }

    private val queue = mutableListOf<Item>()
    private lateinit var addBtn: Button
    private lateinit var startBtn: Button
    private lateinit var clearBtn: Button
    private lateinit var permBtn: Button
    private lateinit var queueList: LinearLayout
    private lateinit var logView: TextView

    @Volatile private var running = false
    @Volatile private var cancelled = false
    @Volatile private var currentProc: Process? = null

    private val durRe = Regex("""Duration:\s*(\d+):(\d+):(\d+(?:\.\d+)?)""")
    private val timeRe = Regex("""time=\s*(\d+):(\d+):(\d+(?:\.\d+)?)""")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (16 * resources.displayMetrics.density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 2, pad, pad)
        }

        addBtn = Button(this).apply {
            text = "Add videos"
            setOnClickListener {
                startActivityForResult(
                    Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "video/*"
                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    }, 1
                )
            }
        }
        startBtn = Button(this).apply {
            text = "Start queue"
            setOnClickListener { onStartStop() }
        }
        clearBtn = Button(this).apply {
            text = "Clear queue"
            setOnClickListener { queue.clear(); renderQueue(); logView.text = "" }
        }
        permBtn = Button(this).apply {
            text = "Grant all-files access"
            setOnClickListener { requestAllFilesAccess() }
        }
        queueList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, pad, 0, pad)
        }
        logView = TextView(this).apply { textSize = 12f }

        root.addView(addBtn)
        root.addView(startBtn)
        root.addView(clearBtn)
        root.addView(permBtn)
        root.addView(
            ScrollView(this).apply { addView(queueList) },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        )
        root.addView(logView)
        setContentView(root)
        renderQueue()

        // Ask for "All files access" on first launch (Android 11+, incl. Android 16)
        if (savedInstanceState == null && Build.VERSION.SDK_INT >= 30 && !hasAllFiles()) {
            requestAllFilesAccess()
        }
    }

    override fun onResume() {
        super.onResume()
        permBtn.visibility =
            if (Build.VERSION.SDK_INT >= 30 && !hasAllFiles()) View.VISIBLE else View.GONE
    }

    private fun hasAllFiles(): Boolean =
        Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()

    private fun requestAllFilesAccess() {
        if (Build.VERSION.SDK_INT < 30) return
        try {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:$packageName")
                )
            )
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
        }
    }

    @Deprecated("Simple picker flow")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 1 || resultCode != RESULT_OK || data == null || running) return

        val uris = mutableListOf<Uri>()
        data.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri)
        }
        if (uris.isEmpty()) data.data?.let { uris.add(it) }

        for (uri in uris) {
            if (queue.any { it.uri == uri }) continue
            queue.add(Item(uri, displayName(uri)))
        }
        renderQueue()
    }

    private fun displayName(uri: Uri): String {
        var name = "video"
        contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (i >= 0) name = c.getString(i).substringBeforeLast('.')
            }
        }
        return name
    }

    /** Rebuilds the queue list: one row per video with its own progress bar and % label. */
    private fun renderQueue() {
        queueList.removeAllViews()
        if (queue.isEmpty()) {
            queueList.addView(TextView(this).apply { text = "Queue is empty. Tap \"Add videos\"." })
            return
        }
        val dp = resources.displayMetrics.density
        queue.forEachIndexed { i, item ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 0, 0, (14 * dp).toInt())
            }
            val title = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            title.addView(
                TextView(this).apply { text = "${i + 1}. ${item.name}  [${item.status}]" },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            val label = when {
                item.status == "converting" -> "Stop"
                running && item.status == "waiting" -> "Skip"
                !running -> "Remove"
                else -> null
            }
            if (label != null) {
                title.addView(Button(this).apply {
                    text = label
                    textSize = 12f
                    minHeight = 0
                    minimumHeight = 0
                    minWidth = 0
                    minimumWidth = 0
                    setOnClickListener { onItemButton(item) }
                })
            }
            row.addView(title)

            val line = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                progress = item.progress
            }
            val pct = TextView(this).apply {
                text = "${item.progress}%"
                minWidth = (48 * dp).toInt()
                gravity = Gravity.END
            }
            line.addView(bar, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            line.addView(pct)
            row.addView(line)

            if (item.status == "failed" && item.error != null) {
                row.addView(TextView(this).apply { text = item.error; textSize = 12f })
            }
            item.bar = bar
            item.pct = pct
            queueList.addView(row)
        }
    }

    private fun log(s: String) = runOnUiThread { logView.text = s }

    private fun setRunning(r: Boolean) = runOnUiThread {
        running = r
        addBtn.isEnabled = !r
        clearBtn.isEnabled = !r
        startBtn.text = if (r) "Stop all" else "Start queue"
        renderQueue()
        if (r) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun setStatus(item: Item, status: String, error: String? = null) = runOnUiThread {
        item.status = status
        item.error = error
        if (status == "converting") item.progress = 0
        if (status == "done") item.progress = 100
        renderQueue()
    }

    private fun setProgress(item: Item, p: Int) = runOnUiThread {
        item.progress = p
        item.bar?.progress = p
        item.pct?.text = "$p%"
    }

    /** Stop (current), Skip (waiting while running) or Remove (when idle). */
    private fun onItemButton(item: Item) {
        if (!running) {
            queue.remove(item)
            renderQueue()
            return
        }
        item.cancel = true
        if (item.status == "converting") currentProc?.destroy()
    }

    private fun onStartStop() {
        if (running) {
            cancelled = true
            currentProc?.destroy()
            return
        }
        val todo = queue.filter { it.status in listOf("waiting", "failed", "stopped") }
        if (todo.isEmpty()) {
            log("Nothing to convert.")
            return
        }
        cancelled = false
        todo.forEach { it.cancel = false }
        setRunning(true)

        Thread {
            var ok = 0
            var failed = 0
            for ((n, item) in todo.withIndex()) {
                if (cancelled) break
                if (item.cancel) { setStatus(item, "stopped"); continue }
                setStatus(item, "converting")
                val err = convertOne(item, n + 1, todo.size)
                when {
                    err == null -> { setStatus(item, "done"); ok++ }
                    cancelled || item.cancel -> setStatus(item, "stopped")
                    else -> { setStatus(item, "failed", err); failed++ }
                }
            }
            log(
                (if (cancelled) "Stopped. " else "Finished. ") +
                        "$ok done, $failed failed.\nFiles are in Movies/3GP"
            )
            setRunning(false)
        }.start()
    }

    private fun secs(m: MatchResult): Double =
        m.groupValues[1].toDouble() * 3600 + m.groupValues[2].toDouble() * 60 +
                m.groupValues[3].toDouble()

    /** Returns null on success, otherwise a short error message. */
    private fun convertOne(item: Item, index: Int, total: Int): String? {
        val input = File(cacheDir, "in.tmp")
        val output = File(cacheDir, "out.3gp")
        try {
            log("Copying $index of $total...")
            contentResolver.openInputStream(item.uri)!!.use { i ->
                input.outputStream().use { o -> i.copyTo(o) }
            }
            output.delete()
            if (cancelled || item.cancel) return "stopped"

            val ffmpeg = File(applicationInfo.nativeLibraryDir, "libffmpeg.so")
            val cmd = listOf(
                ffmpeg.absolutePath, "-nostdin", "-y", "-i", input.absolutePath,
                "-map", "0:v:0", "-map", "0:a:0?", "-sn",
                "-vf", "scale=176:144:force_original_aspect_ratio=decrease," +
                        "pad=176:144:(ow-iw)/2:(oh-ih)/2,setsar=1",
                "-r", "15", "-c:v", "h263", "-b:v", "128k",
                "-c:a", "libopencore_amrnb", "-ar", "8000", "-ac", "1", "-b:a", "12.2k",
                "-f", "3gp", output.absolutePath
            )

            val p = ProcessBuilder(cmd).redirectErrorStream(true).start()
            currentProc = p
            var last = ""
            var duration = 0.0
            var lastPct = -1
            p.inputStream.bufferedReader().forEachLine { line ->
                if (line.isNotBlank()) last = line.trim()
                if (duration == 0.0) durRe.find(line)?.let { duration = secs(it) }
                timeRe.find(line)?.let { m ->
                    if (duration > 0) {
                        val pct = ((secs(m) / duration) * 100).toInt().coerceIn(0, 99)
                        if (pct != lastPct) { lastPct = pct; setProgress(item, pct) }
                    }
                    log("Converting $index of $total\n${line.trim()}")
                }
            }
            val code = p.waitFor()
            currentProc = null

            if (cancelled || item.cancel) return "stopped"
            if (code != 0 || !output.exists()) return "ffmpeg exit $code: $last"

            val safeName = item.name.replace(Regex("[\\\\/:*?\"<>|]"), "_")
            if (hasAllFiles()) {
                // Plain file write into Movies/3GP (all-files access granted)
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                    "3GP"
                )
                dir.mkdirs()
                var dest = File(dir, "$safeName.3gp")
                var k = 1
                while (dest.exists()) { dest = File(dir, "$safeName ($k).3gp"); k++ }
                output.copyTo(dest)
                MediaScannerConnection.scanFile(
                    this, arrayOf(dest.absolutePath), arrayOf("video/3gpp"), null
                )
            } else {
                // Fallback: MediaStore (no permission needed)
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, "$safeName.3gp")
                    put(MediaStore.Video.Media.MIME_TYPE, "video/3gpp")
                    put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/3GP")
                }
                val dest = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return "Could not create output file"
                contentResolver.openOutputStream(dest)!!.use { o ->
                    output.inputStream().use { it.copyTo(o) }
                }
            }
            return null
        } catch (e: Exception) {
            return e.message ?: e.javaClass.simpleName
        } finally {
            currentProc = null
            input.delete()
            output.delete()
        }
    }
}
