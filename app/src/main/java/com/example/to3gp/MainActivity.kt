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
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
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
                val labels = (Presets.all.map {
                    it.label + "  (~" + ConvertManager.fmtSize(it.totalBps * 60L / 8) + "/min)"
                } + "Custom settings...").toTypedArray()
                val checked = if (cur.id == "custom") Presets.all.size else Presets.all.indexOf(cur)
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Quality preset")
                    .setSingleChoiceItems(labels, checked) { d, which ->
                        d.dismiss()
                        if (which >= Presets.all.size) {
                            showCustomDialog()
                        } else {
                            prefs().edit().putString("preset", Presets.all[which].id).apply()
                            updatePresetLabel()
                            refreshAll()
                        }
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

    private fun bpsOf(item: Item): Int = (item.own ?: Presets.current(this)).totalBps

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
            val est = todo.sumOf { ConvertManager.estimateOutputBytes(it.durationMs, bpsOf(it)) }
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
            val est = ConvertManager.estimateOutputBytes(item.durationMs, bpsOf(item))
            if (est > 0) info.add("-> ~" + ConvertManager.fmtSize(est))
            if (ConvertManager.isLarge(item)) info.add("(large file)")
            if (info.isNotEmpty()) {
                row.addView(TextView(this).apply {
                    text = info.joinToString("  ")
                    textSize = 11f
                })
            }

            if (item.status != "converting" && item.status != "done") {
                val cfg = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                cfg.addView(
                    TextView(this).apply { text = settingsSummary(item); textSize = 11f },
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                )
                cfg.addView(Button(this).apply {
                    text = "Config"
                    textSize = 12f
                    minHeight = 0
                    minimumHeight = 0
                    minWidth = 0
                    minimumWidth = 0
                    setOnClickListener { showCustomDialog(item) }
                })
                row.addView(cfg)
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

    // ---------- audio track and custom settings ----------

    private fun settingsSummary(item: Item): String {
        val ov = item.own
        var s = if (ov != null) "Own settings: " + ov.label.removePrefix("Custom: ") else "Default settings"
        if (item.audioInfo.size > 1) {
            val sel = item.audioTrack.coerceIn(0, item.audioInfo.size - 1)
            s += "\nAudio: " + item.audioInfo[sel]
        }
        return s
    }

    /** Custom mode (item == null) or the settings of one video (item != null). */
    private fun showCustomDialog(item: Item? = null) {
        val dp = resources.displayMetrics.density
        val p = prefs()
        val cur = if (item != null) (item.own ?: Presets.current(this)) else Presets.custom(this)

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((20 * dp).toInt(), (8 * dp).toInt(), (20 * dp).toInt(), (8 * dp).toInt())
        }
        fun addSpinner(title: String, options: List<String>, selected: Int): Spinner {
            box.addView(TextView(this).apply {
                text = title
                textSize = 12f
                setPadding(0, (10 * dp).toInt(), 0, 0)
            })
            val s = Spinner(this)
            s.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, options)
            s.setSelection(if (selected < 0) 0 else selected)
            box.addView(s)
            return s
        }

        if (item != null) {
            box.addView(TextView(this).apply {
                text = "Changes apply to this video only. \"Use default\" goes back to the main Quality setting."
                textSize = 12f
            })
        }
        val audioSp: Spinner? =
            if (item != null && item.audioInfo.size > 1)
                addSpinner("Audio track (language)", item.audioInfo, item.audioTrack)
            else null

        val vCodecIds = Presets.vCodecOpts.map { it.first }
        val aCodecIds = Presets.aCodecOpts.map { it.first }

        val vCodecSp = addSpinner("Video codec", Presets.vCodecOpts.map { it.second }, vCodecIds.indexOf(cur.codec))
        val sizeSp = addSpinner(
            "Size (H.263 only supports 128x96, 176x144, 352x288)",
            Presets.sizeOpts, Presets.sizeOpts.indexOf("${cur.w}x${cur.h}")
        )
        val fpsSp = addSpinner("Frames per second", Presets.fpsOpts.map { "$it fps" }, Presets.fpsOpts.indexOf(cur.fps))
        val vbrSp = addSpinner(
            "Video bitrate",
            Presets.vBrOpts.map { "$it kbps" }, Presets.vBrOpts.indexOf(cur.vBps / 1000)
        )
        val aCodecSp = addSpinner("Audio codec", Presets.aCodecOpts.map { it.second }, aCodecIds.indexOf(cur.aCodec))
        val abrSp = addSpinner("Audio bitrate", Presets.amrBrOpts.map { "$it kbps" }, 0)

        // The audio bitrate choices depend on the audio codec
        val initAbr = cur.aBitrate.removeSuffix("k")
        aCodecSp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val codec = aCodecIds[position]
                val opts = Presets.audioBitrateOptions(codec)
                abrSp.adapter = ArrayAdapter(
                    this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                    opts.map { "$it kbps" }
                )
                abrSp.isEnabled = codec != "none"
                val want = if (initAbr in opts) initAbr else Presets.defaultAudioBitrate(codec)
                abrSp.setSelection(maxOf(0, opts.indexOf(want)))
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        val builder = AlertDialog.Builder(this)
            .setTitle(if (item != null) "Settings: " + item.name else "Custom settings")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Save") { _, _ ->
                val vCodec = vCodecIds[vCodecSp.selectedItemPosition]
                var size = Presets.sizeOpts[sizeSp.selectedItemPosition]
                if (vCodec == "h263" && size !in Presets.h263Sizes) {
                    size = "176x144"
                    Toast.makeText(
                        this, "H.263 only supports 128x96, 176x144 and 352x288. Using 176x144.",
                        Toast.LENGTH_LONG
                    ).show()
                }
                val fps = Presets.fpsOpts[fpsSp.selectedItemPosition]
                val vkbps = Presets.vBrOpts[vbrSp.selectedItemPosition]
                val aCodec = aCodecIds[aCodecSp.selectedItemPosition]
                val abrOpts = Presets.audioBitrateOptions(aCodec)
                val abr = abrOpts[maxOf(0, minOf(abrSp.selectedItemPosition, abrOpts.size - 1))]
                if (item != null) {
                    item.own = Presets.build(vCodec, size, fps, vkbps, aCodec, abr)
                    if (audioSp != null) item.audioTrack = audioSp.selectedItemPosition
                } else {
                    p.edit()
                        .putString("c_vcodec", vCodec)
                        .putString("c_size", size)
                        .putInt("c_fps", fps)
                        .putInt("c_vbr", vkbps)
                        .putString("c_acodec", aCodec)
                        .putString("c_abr", abr)
                        .putString("preset", "custom")
                        .apply()
                }
                updatePresetLabel()
                refreshAll()
            }
            .setNegativeButton("Cancel", null)
        if (item != null) {
            builder.setNeutralButton("Use default") { _, _ ->
                item.own = null
                if (audioSp != null) item.audioTrack = audioSp.selectedItemPosition
                refreshAll()
            }
        }
        builder.show()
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
        if (item.status == "converting") ConvertManager.killCurrent()
    }

    private fun onStartStop() {
        if (ConvertManager.running) {
            ConvertManager.cancelAll = true
            ConvertManager.killCurrent()
            return
        }
        val todo = pending()
        if (todo.isEmpty()) {
            logView.text = "Nothing to convert."
            return
        }

        val warnings = mutableListOf<String>()
        val free = freeBytes()
        val need = todo.sumOf { ConvertManager.estimateOutputBytes(it.durationMs, bpsOf(it)) }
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
