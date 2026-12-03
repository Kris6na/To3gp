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
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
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
            setPadding(pad, dp(28), pad, pad)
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
        summaryView = TextView(this).apply { textSize = 12f; setTextColor(c(R.color.text2)) }
        queueList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(12), 0, dp(12))
        }
        logView = TextView(this).apply {
            textSize = 11f
            typeface = android.graphics.Typeface.MONOSPACE
            setTextColor(c(R.color.text2))
            background = shape(c(R.color.surface), 12, c(R.color.outline))
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }

        // ---- header: title and help button ----
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(TextView(this).apply {
            text = "To 3GP"
            textSize = 24f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(c(R.color.text))
        })
        titles.addView(TextView(this).apply {
            text = "Videos for old phones"
            textSize = 12f
            setTextColor(c(R.color.text2))
        })
        header.addView(titles, lp(w = 0, weight = 1f))
        val helpBtn = Button(this).apply {
            text = "?"
            textSize = 16f
            contentDescription = "Help"
            setOnClickListener { showHelp() }
        }
        styleButton(helpBtn, 1)
        helpBtn.minWidth = dp(44)
        helpBtn.minimumWidth = dp(44)
        helpBtn.setPadding(0, 0, 0, 0)
        header.addView(helpBtn, lp(w = dp(44)))
        root.addView(header)

        // ---- main actions ----
        styleButton(addBtn, 1)
        styleButton(startBtn, 0)
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(addBtn, lp(w = 0, weight = 1f, end = 8))
        actions.addView(startBtn, lp(w = 0, weight = 1f))
        root.addView(actions, lp(top = 16))

        // ---- settings card ----
        val settings = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = shape(c(R.color.surface), 14, c(R.color.outline))
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        styleButton(presetBtn, 1)
        styleButton(cpuBtn, 1)
        presetBtn.gravity = Gravity.START or Gravity.CENTER_VERTICAL
        cpuBtn.gravity = Gravity.START or Gravity.CENTER_VERTICAL
        settings.addView(presetBtn, lp())
        settings.addView(cpuBtn, lp(top = 8))
        root.addView(settings, lp(top = 12))

        styleButton(permBtn, 1)
        root.addView(permBtn, lp(top = 12))

        // ---- summary line with Clear queue ----
        styleButton(clearBtn, 2)
        val sumRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        sumRow.addView(summaryView, lp(w = 0, weight = 1f))
        sumRow.addView(clearBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
        root.addView(sumRow, lp(top = 12))

        root.addView(
            ScrollView(this).apply { addView(queueList) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )
        root.addView(logView, lp(top = 8))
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
        setBtnEnabled(clearBtn, !r)
        setBtnEnabled(presetBtn, !r)
        setBtnEnabled(cpuBtn, !r)
        startBtn.text = if (r) "Stop all" else "Start queue"
        styleButton(startBtn, if (r) 3 else 0)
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

    // ---------- look and feel helpers ----------

    private fun c(id: Int): Int = getColor(id)

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun shape(fill: Int, radiusDp: Int, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radiusDp).toFloat()
            if (stroke != null) setStroke(dp(1), stroke)
        }

    private fun lp(
        w: Int = LinearLayout.LayoutParams.MATCH_PARENT,
        h: Int = LinearLayout.LayoutParams.WRAP_CONTENT,
        weight: Float = 0f,
        top: Int = 0,
        start: Int = 0,
        end: Int = 0
    ): LinearLayout.LayoutParams {
        val p = LinearLayout.LayoutParams(w, h, weight)
        p.topMargin = dp(top)
        p.marginStart = dp(start)
        p.marginEnd = dp(end)
        return p
    }

    /** kind: 0 = main (filled), 1 = soft, 2 = text only, 3 = stop (red). */
    private fun styleButton(b: Button, kind: Int) {
        val fill = when (kind) {
            0 -> c(R.color.primary)
            1 -> c(R.color.tonal)
            3 -> c(R.color.error)
            else -> Color.TRANSPARENT
        }
        val fg = when (kind) {
            0 -> c(R.color.on_primary)
            1 -> c(R.color.on_tonal)
            3 -> Color.WHITE
            else -> c(R.color.primary_text)
        }
        b.setTextColor(fg)
        b.isAllCaps = false
        b.stateListAnimator = null
        b.minHeight = dp(44)
        b.minimumHeight = dp(44)
        b.setPadding(dp(16), 0, dp(16), 0)
        val ripple = ColorStateList.valueOf((fg and 0x00FFFFFF) or 0x33000000)
        b.background = RippleDrawable(ripple, shape(fill, 12), null)
    }

    private fun setBtnEnabled(b: Button, enabled: Boolean) {
        b.isEnabled = enabled
        b.alpha = if (enabled) 1f else 0.45f
    }

    private fun statusColor(status: String): Int = when (status) {
        "converting" -> c(R.color.primary_text)
        "done" -> c(R.color.success)
        "failed" -> c(R.color.error)
        "stopped" -> c(R.color.warn)
        else -> c(R.color.text2)
    }

    private fun statusText(status: String): String = status.replaceFirstChar { it.uppercase() }

    private fun renderQueue() {
        queueList.removeAllViews()
        rows.clear()
        val queue = ConvertManager.queue
        if (queue.isEmpty()) {
            queueList.addView(TextView(this).apply {
                text = "Queue is empty.\nTap \"Add videos\" to begin."
                gravity = Gravity.CENTER
                textSize = 14f
                setTextColor(c(R.color.text2))
                setPadding(0, dp(32), 0, dp(32))
            })
            return
        }
        val running = ConvertManager.running

        queue.forEachIndexed { i, item ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = shape(c(R.color.surface), 14, c(R.color.outline))
                setPadding(dp(12), dp(12), dp(12), dp(12))
            }

            // name, status chip and Stop / Skip / Remove
            val title = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            title.addView(TextView(this).apply {
                text = "${i + 1}. ${item.name}"
                textSize = 15f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                setTextColor(c(R.color.text))
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
            }, lp(w = 0, weight = 1f))
            val col = statusColor(item.status)
            title.addView(TextView(this).apply {
                text = statusText(item.status)
                textSize = 11f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                setTextColor(col)
                background = shape((col and 0x00FFFFFF) or 0x26000000, 10)
                setPadding(dp(8), dp(3), dp(8), dp(3))
            }, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, start = 8))
            val label = when {
                item.status == "converting" -> "Stop"
                running && item.status == "waiting" -> "Skip"
                !running -> "Remove"
                else -> null
            }
            if (label != null) {
                val actionBtn = Button(this).apply {
                    text = label
                    textSize = 12f
                    setOnClickListener { onItemButton(item) }
                }
                styleButton(actionBtn, 1)
                actionBtn.minHeight = dp(32)
                actionBtn.minimumHeight = dp(32)
                actionBtn.minWidth = 0
                actionBtn.minimumWidth = 0
                actionBtn.setPadding(dp(12), 0, dp(12), 0)
                title.addView(actionBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, start = 8))
            }
            card.addView(title)

            // size / duration / estimate line
            val info = mutableListOf<String>()
            if (item.sizeBytes > 0) info.add(ConvertManager.fmtSize(item.sizeBytes))
            if (item.durationMs > 0) info.add(ConvertManager.fmtDuration(item.durationMs))
            val est = ConvertManager.estimateOutputBytes(item.durationMs, bpsOf(item))
            if (est > 0) info.add("-> ~" + ConvertManager.fmtSize(est))
            if (ConvertManager.isLarge(item)) info.add("(large file)")
            if (info.isNotEmpty()) {
                card.addView(TextView(this).apply {
                    text = info.joinToString("  ")
                    textSize = 12f
                    setTextColor(c(R.color.text2))
                }, lp(top = 2))
            }

            // settings of this video and the Config button
            if (item.status != "converting" && item.status != "done") {
                val cfg = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                cfg.addView(
                    TextView(this).apply {
                        text = settingsSummary(item)
                        textSize = 12f
                        setTextColor(c(R.color.text2))
                    },
                    lp(w = 0, weight = 1f)
                )
                val cfgBtn = Button(this).apply {
                    text = "Config"
                    textSize = 12f
                    setOnClickListener { showCustomDialog(item) }
                }
                styleButton(cfgBtn, 2)
                cfgBtn.minHeight = dp(32)
                cfgBtn.minimumHeight = dp(32)
                cfgBtn.minWidth = 0
                cfgBtn.minimumWidth = 0
                cfgBtn.setPadding(dp(12), 0, dp(12), 0)
                cfg.addView(cfgBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
                card.addView(cfg, lp(top = 4))
            }

            // progress
            val line = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                progress = item.progress
                val tint = if (item.status == "done") c(R.color.success) else c(R.color.primary)
                progressTintList = ColorStateList.valueOf(tint)
                progressBackgroundTintList = ColorStateList.valueOf(c(R.color.outline))
            }
            val pct = TextView(this).apply {
                text = "${item.progress}%"
                textSize = 12f
                setTextColor(c(R.color.text2))
                minWidth = dp(44)
                gravity = Gravity.END
            }
            line.addView(bar, lp(w = 0, weight = 1f))
            line.addView(pct, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
            card.addView(line, lp(top = 6))
            rows[item] = Pair(bar, pct)

            if (item.status == "failed" && item.error != null) {
                card.addView(TextView(this).apply {
                    text = item.error
                    textSize = 12f
                    setTextColor(c(R.color.error))
                }, lp(top = 4))
            }
            queueList.addView(card, lp(top = 10))
        }
    }

    // ---------- audio track and custom settings ----------

    private fun showHelp() {
        val dp = resources.displayMetrics.density
        val pd = (16 * dp).toInt()
        val tv = TextView(this).apply {
            text = Help.TEXT
            textSize = 14f
            setPadding(pd, pd, pd, pd)
        }
        AlertDialog.Builder(this)
            .setTitle("Help")
            .setView(ScrollView(this).apply { addView(tv) })
            .setPositiveButton("Close", null)
            .show()
    }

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
