package com.example.to3gp

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.example.to3gp.ConvertManager.Item

class MainActivity : Activity() {

    private lateinit var addBtn: Button
    private lateinit var startBtn: Button
    private lateinit var clearBtn: Button
    private lateinit var cpuBtn: Button
    private lateinit var presetBtn: Button
    private lateinit var permBtn: Button
    private lateinit var summaryView: TextView
    private lateinit var queueList: LinearLayout
    private lateinit var logView: TextView

    private val handler = Handler(Looper.getMainLooper())
    private val rows = HashMap<Item, Pair<ProgressBar, TextView>>()

    private val listener = object : ConvertManager.Listener {
        override fun onQueueChanged() { handler.post { refreshAll() } }
        override fun onProgress(item: Item) { handler.post { updateRow(item) } }
        override fun onLog(text: String) { handler.post { logView.text = text } }
    }

    private fun prefs() = getSharedPreferences("prefs", MODE_PRIVATE)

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
            setOnClickListener {
                ConvertManager.queue.forEach { it.closeFd() }
                ConvertManager.queue.clear()
                ConvertManager.log("")
                refreshAll()
            }
        }
        presetBtn = Button(this).apply {
            setOnClickListener {
                val cur = Presets.current(this@MainActivity)
                val labels = Presets.all.map {
                    it.label + "  (~" + ConvertManager.fmtSize(it.totalBps * 60L / 8) + "/min)"
                }.toTypedArray()
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Quality preset")
                    .setSingleChoiceItems(labels, Presets.all.indexOf(cur)) { d, which ->
                        prefs().edit().putString("preset", Presets.all[which].id).apply()
                        updatePresetLabel()
                        refreshAll()
                        d.dismiss()
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        }
        cpuBtn = Button(this).apply {
            setOnClickListener {
                val next = when (prefs().getString("cpu_mode", "auto")) {
                    "auto" -> "gentle"
                    "gentle" -> "full"
                    else -> "auto"
                }
                prefs().edit().putString("cpu_mode", next).apply()
                updateCpuLabel()
            }
        }
        permBtn = Button(this).apply {
            text = "Grant all-files access"
            setOnClickListener { requestAllFilesAccess() }
        }
        summaryView = TextView(this).apply { textSize = 12f; setPadding(0, pad / 2, 0, 0) }
        queueList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, pad, 0, pad)
        }
        logView = TextView(this).apply {
            textSize = 11f
            typeface = android.graphics.Typeface.MONOSPACE
            setBackgroundColor(0x11000000)
            setPadding(pad / 2, pad / 2, pad / 2, pad / 2)
        }

        root.addView(addBtn)
        root.addView(startBtn)
        root.addView(clearBtn)
        root.addView(presetBtn)
        root.addView(cpuBtn)
        root.addView(permBtn)
        root.addView(summaryView)
        root.addView(
            ScrollView(this).apply { addView(queueList) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )
        root.addView(logView)
        setContentView(root)
        updateCpuLabel()
        updatePresetLabel()
        if (savedInstanceState == null) handleShare(intent)

        // Ask for "All files access" on first launch (Android 11+, incl. Android 16)
        if (savedInstanceState == null && Build.VERSION.SDK_INT >= 30 && !hasAllFiles()) {
            requestAllFilesAccess()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShare(intent)
    }

    override fun onStart() {
        super.onStart()
        ConvertManager.listener = listener
        logView.text = ConvertManager.logText
        refreshAll()
    }

    override fun onStop() {
        super.onStop()
        if (ConvertManager.listener === listener) ConvertManager.listener = null
    }

    override fun onResume() {
        super.onResume()
        permBtn.visibility =
            if (Build.VERSION.SDK_INT >= 30 && !hasAllFiles()) View.VISIBLE else View.GONE
    }

    // ---------- permissions ----------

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

    // ---------- adding videos ----------

    @Deprecated("Simple picker flow")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 1 || resultCode != RESULT_OK || data == null) return

        val uris = mutableListOf<Uri>()
        data.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri)
        }
        if (uris.isEmpty()) data.data?.let { uris.add(it) }

        addUris(uris, false)
    }

    /** Adds videos to the queue. For shared videos we keep the file open so access can't expire. */
    private fun addUris(uris: List<Uri>, shared: Boolean): Int {
        val added = mutableListOf<Item>()
        for (uri in uris) {
            if (ConvertManager.queue.any { it.uri == uri }) continue
            val item = Item(uri, displayName(uri))
            if (shared) {
                try { item.pfd = contentResolver.openFileDescriptor(uri, "r") } catch (e: Exception) { }
            }
            ConvertManager.queue.add(item)
            added.add(item)
        }
        refreshAll()

        // Read size, duration and path in the background, then refresh
        Thread {
            added.forEach { ConvertManager.loadInfo(this, it) }
            handler.post { refreshAll() }
        }.start()
        return added.size
    }

    /** Handles "Share" from Gallery, WhatsApp, file managers, etc. */
    @Suppress("DEPRECATION")
    private fun handleShare(intent: Intent?) {
        if (intent == null) return
        val action = intent.action ?: return
        val uris = ArrayList<Uri>()
        if (action == Intent.ACTION_SEND) {
            intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let { uris.add(it) }
        } else if (action == Intent.ACTION_SEND_MULTIPLE) {
            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.let { uris.addAll(it) }
        } else return
        if (uris.isEmpty()) {
            intent.clipData?.let { clip ->
                for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let { uris.add(it) }
            }
        }
        intent.action = null   // don't re-add after rotation
        if (uris.isEmpty()) return
        val n = addUris(uris, true)
        Toast.makeText(this, "Added $n video(s) to the queue", Toast.LENGTH_SHORT).show()
    }

    private fun displayName(uri: Uri): String {
        var name = "video"
        try {
            contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (i >= 0) name = c.getString(i).substringBeforeLast('.')
                }
            }
        } catch (e: Exception) { }
        return name
    }

    // ---------- UI ----------

    private fun updateCpuLabel() {
        cpuBtn.text = when (prefs().getString("cpu_mode", "auto")) {
            "gentle" -> "CPU: Gentle (1 thread, lowest priority)"
            "full" -> "CPU: Full speed"
            else -> "CPU: Auto (gentle while you use the phone)"
        }
    }

    private fun updatePresetLabel() {
        presetBtn.text = "Quality: " + Presets.current(this).label
    }

    private fun bps(): Int = Presets.current(this).totalBps

    private fun freeBytes(): Long = try {
        StatFs(Environment.getExternalStorageDirectory().path).availableBytes
    } catch (e: Exception) { 0L }

    private fun pending(): List<Item> =
        ConvertManager.queue.filter { it.status in listOf("waiting", "failed", "stopped") }

    private fun refreshAll() {
        val r = ConvertManager.running
        clearBtn.isEnabled = !r
        presetBtn.isEnabled = !r
        cpuBtn.isEnabled = !r
        startBtn.text = if (r) "Stop all" else "Start queue"
        renderQueue()
        updateSummary()
    }

    private fun updateSummary() {
        val todo = pending()
        summaryView.text = if (todo.isEmpty()) {
            "Free space: ${ConvertManager.fmtSize(freeBytes())}"
        } else {
            val est = todo.sumOf { ConvertManager.estimateOutputBytes(it.durationMs, bps()) }
            "${todo.size} to convert, estimated output ~${ConvertManager.fmtSize(est)}, " +
                    "free space ${ConvertManager.fmtSize(freeBytes())}"
        }
    }

    private fun updateRow(item: Item) {
        rows[item]?.let { (bar, pct) ->
            bar.progress = item.progress
            pct.text = "${item.progress}%"
        }
    }

    private fun renderQueue() {
        queueList.removeAllViews()
        rows.clear()
        val queue = ConvertManager.queue
        if (queue.isEmpty()) {
            queueList.addView(TextView(this).apply { text = "Queue is empty. Tap \"Add videos\"." })
            return
        }
        val running = ConvertManager.running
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

            // size / duration / estimate line
            val info = mutableListOf<String>()
            if (item.sizeBytes > 0) info.add(ConvertManager.fmtSize(item.sizeBytes))
            if (item.durationMs > 0) info.add(ConvertManager.fmtDuration(item.durationMs))
            val est = ConvertManager.estimateOutputBytes(item.durationMs, bps())
            if (est > 0) info.add("-> ~" + ConvertManager.fmtSize(est))
            if (ConvertManager.isLarge(item)) info.add("(large file)")
            if (info.isNotEmpty()) {
                row.addView(TextView(this).apply {
                    text = info.joinToString("  ")
                    textSize = 11f
                })
            }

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
            rows[item] = Pair(bar, pct)

            if (item.status == "failed" && item.error != null) {
                row.addView(TextView(this).apply { text = item.error; textSize = 12f })
            }
            queueList.addView(row)
        }
    }

    // ---------- actions ----------

    /** Stop (current), Skip (waiting, while running) or Remove (when idle). */
    private fun onItemButton(item: Item) {
        if (!ConvertManager.running) {
            item.closeFd()
            ConvertManager.queue.remove(item)
            refreshAll()
            return
        }
        item.cancel = true
        if (item.status == "converting") ConvertManager.currentProc?.destroy()
    }

    private fun onStartStop() {
        if (ConvertManager.running) {
            ConvertManager.cancelAll = true
            ConvertManager.currentProc?.destroy()
            return
        }
        val todo = pending()
        if (todo.isEmpty()) {
            logView.text = "Nothing to convert."
            return
        }

        val warnings = mutableListOf<String>()
        val free = freeBytes()
        val need = todo.sumOf { ConvertManager.estimateOutputBytes(it.durationMs, bps()) }
        if (free < need * 1.3 + 30L * 1024 * 1024) {
            warnings.add(
                "Free space is ${ConvertManager.fmtSize(free)} but the output may need about " +
                        "${ConvertManager.fmtSize(need)}. Some videos may fail."
            )
        }
        val large = todo.filter { ConvertManager.isLarge(it) }
        if (large.isNotEmpty()) {
            warnings.add(
                "${large.size} large video(s) (over 1 GB or 1 hour) will take a long time." +
                        if (!hasAllFiles())
                            " They will also be copied to temporary storage first, which needs " +
                                    "extra space. All-files access avoids the copy."
                        else ""
            )
        }

        if (warnings.isEmpty()) {
            beginService()
        } else {
            AlertDialog.Builder(this)
                .setTitle("Before you start")
                .setMessage(warnings.joinToString("\n\n"))
                .setPositiveButton("Start anyway") { _, _ -> beginService() }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    private fun beginService() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
        }
        startForegroundService(
            Intent(this, ConvertService::class.java).setAction(ConvertService.ACTION_START)
        )
    }
}
