package com.example.to3gp

import android.Manifest
import android.app.Activity
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.OpenableColumns
import android.provider.Settings
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.example.to3gp.ConvertManager.Item

class MainActivity : Activity() {

    private lateinit var addBtn: Button
    private lateinit var startBtn: Button
    private lateinit var clearBtn: Button
    private lateinit var permBtn: Button

    private lateinit var presetRow: LinearLayout
    private lateinit var presetValueView: TextView
    private lateinit var presetSubView: TextView

    private lateinit var modeRow: LinearLayout
    private lateinit var modeValueView: TextView
    private lateinit var modeSubView: TextView

    private lateinit var summaryView: TextView
    private lateinit var queueList: LinearLayout
    private lateinit var logView: TextView

    companion object {
        private const val REQ_PICK_VIDEOS = 1
        private const val REQ_NOTIF_SERVICE = 2
        private const val REQ_NOTIF_FIRST_START = 3
        private const val PREF_FIRST_START_PERMS = "first_start_perms_asked"

        // Standardized typography scale (sp)
        private const val T_APP_TITLE = 24f
        private const val T_DIALOG = 20f
        private const val T_ITEM = 16f
        private const val T_BODY = 14.5f
        private const val T_SUB = 13f
        private const val T_TECH = 12.5f
        private const val T_BADGE = 11.5f
        private const val T_PILL = 10.5f

        private const val IDLE_STATUS_TEXT = "Ready · Output: Movies/3GP"
    }

    private val handler = Handler(Looper.getMainLooper())
    private val rows = HashMap<Item, Pair<ProgressBar, TextView>>()
    private val openDialogs = mutableListOf<Dialog>()
    private var askStorageAfterNotif = false

    private val listener = object : ConvertManager.Listener {
        override fun onQueueChanged() { handler.post { refreshAll() } }
        override fun onProgress(item: Item) { handler.post { updateRow(item) } }
        override fun onLog(text: String) { handler.post { setStatusText(text) } }
    }

    private fun prefs() = getSharedPreferences("prefs", MODE_PRIVATE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = dp(14)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, dp(10), pad, dp(10))
        }
        applySystemBarPadding(root, baseLeft = pad, baseTop = dp(8), baseRight = pad, baseBottom = dp(10))

        addBtn = Button(this).apply {
            text = "Add videos"
            setOnClickListener {
                startActivityForResult(
                    Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "video/*"
                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    }, REQ_PICK_VIDEOS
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
        permBtn = Button(this).apply {
            text = "Grant all-files access"
            setOnClickListener { requestAllFilesAccess() }
        }
        summaryView = TextView(this).apply {
            textSize = T_SUB
            setTextColor(c(R.color.text2))
        }
        queueList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(2), 0, dp(8))
        }
        logView = TextView(this).apply {
            textSize = T_TECH
            typeface = Typeface.MONOSPACE
            setTextColor(c(R.color.text2))
            background = shape(c(R.color.surface), 12, c(R.color.outline))
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }

        // ---- header: title and help button ----
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(TextView(this).apply {
            text = "To 3GP"
            textSize = T_APP_TITLE
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(c(R.color.text))
        })
        titles.addView(TextView(this).apply {
            text = "Videos for old phones"
            textSize = T_SUB
            setTextColor(c(R.color.text2))
        })
        header.addView(titles, lp(w = 0, weight = 1f))
        val helpBtn = Button(this).apply {
            text = "?"
            contentDescription = "Help"
            setOnClickListener { showHelp() }
        }
        styleButton(helpBtn, 1)
        helpBtn.textSize = 18f
        helpBtn.minWidth = dp(42)
        helpBtn.minimumWidth = dp(42)
        helpBtn.minHeight = dp(42)
        helpBtn.minimumHeight = dp(42)
        helpBtn.setPadding(0, 0, 0, 0)
        header.addView(helpBtn, lp(w = dp(42)))
        root.addView(header)

        // ---- top bar: main actions + Quality preset & Processing mode (no extra outer box) ----
        styleButton(addBtn, 0)
        styleButton(startBtn, 1)
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(addBtn, lp(w = 0, weight = 1f, end = 8))
        actions.addView(startBtn, lp(w = 0, weight = 1f))
        root.addView(actions, lp(top = 12))

        val pRow = buildSettingRow("Quality preset") { showPresetDialog() }
        presetRow = pRow.first
        presetValueView = pRow.second
        presetSubView = pRow.third

        val mRow = buildSettingRow("Processing mode") { showProcessingModeDialog() }
        modeRow = mRow.first
        modeValueView = mRow.second
        modeSubView = mRow.third

        root.addView(presetRow, lp(top = 10))
        root.addView(modeRow, lp(top = 6))

        styleButton(permBtn, 1)
        root.addView(permBtn, lp(top = 8))

        // ---- divider distinguishing top bar from queue area ----
        root.addView(makeDivider(0.85f), lp(h = dp(1), top = 12, bottom = 6))

        // ---- queue summary line with Clear queue ----
        styleCardAction(clearBtn, 2)
        clearBtn.setPadding(dp(8), 0, dp(2), 0)
        val sumRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        sumRow.addView(summaryView, lp(w = 0, weight = 1f))
        sumRow.addView(clearBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
        root.addView(sumRow, lp(bottom = 2))

        root.addView(
            ScrollView(this).apply { addView(queueList) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )
        root.addView(logView, lp(top = 6))
        setContentView(root)
        updateModeRow()
        updatePresetRow()
        if (savedInstanceState == null) handleShare(intent)

        // Ask for notification and storage permissions sequentially on first start
        if (savedInstanceState == null) {
            requestFirstStartPermissions()
        }
    }

    private fun applySystemBarPadding(
        view: View,
        baseLeft: Int = 0,
        baseTop: Int = 0,
        baseRight: Int = 0,
        baseBottom: Int = 0
    ) {
        view.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                v.setPadding(
                    baseLeft + bars.left,
                    baseTop + bars.top,
                    baseRight + bars.right,
                    baseBottom + bars.bottom
                )
            } else {
                @Suppress("DEPRECATION")
                v.setPadding(
                    baseLeft + insets.systemWindowInsetLeft,
                    baseTop + insets.systemWindowInsetTop,
                    baseRight + insets.systemWindowInsetRight,
                    baseBottom + insets.systemWindowInsetBottom
                )
            }
            insets
        }
    }

    private fun trackDialog(dialog: Dialog) {
        openDialogs.add(dialog)
        dialog.setOnDismissListener { openDialogs.remove(dialog) }
    }

    private fun buildSettingRow(
        label: String,
        onClick: () -> Unit
    ): Triple<LinearLayout, TextView, TextView> {
        val ripple = ColorStateList.valueOf((c(R.color.primary) and 0x00FFFFFF) or 0x26000000)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = RippleDrawable(ripple, shape(c(R.color.surface), 12, c(R.color.outline)), null)
            setPadding(dp(13), dp(9), dp(13), dp(9))
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
        val topLine = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val labelView = TextView(this).apply {
            text = label
            textSize = T_BODY
            setTextColor(c(R.color.text))
        }
        val valueView = TextView(this).apply {
            textSize = T_ITEM
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(c(R.color.primary_text))
        }
        val chevron = TextView(this).apply {
            text = "›"
            textSize = 20f
            setTextColor(c(R.color.text2))
        }
        topLine.addView(labelView, lp(w = 0, weight = 1f))
        topLine.addView(valueView, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, start = 8))
        topLine.addView(chevron, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, start = 6))

        val subView = TextView(this).apply {
            styleTechText(this, sizeSp = T_TECH, singleLine = false)
            setTextColor(c(R.color.text2))
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        row.addView(topLine, lp())
        row.addView(subView, lp(top = 2))
        return Triple(row, valueView, subView)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShare(intent)
    }

    override fun onStart() {
        super.onStart()
        ConvertManager.listener = listener
        setStatusText(ConvertManager.logText)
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

    override fun onDestroy() {
        openDialogs.toList().forEach { d ->
            try { if (d.isShowing) d.dismiss() } catch (_: Exception) { }
        }
        openDialogs.clear()
        super.onDestroy()
    }

    // ---------- permissions ----------

    private fun hasAllFiles(): Boolean =
        Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()

    private fun hasNotifPermission(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /**
     * Prompts for notifications (Android 13+) then All-files storage access (Android 11+)
     * sequentially on first app start so the Settings screen doesn't cover the notification dialog.
     */
    private fun requestFirstStartPermissions() {
        val p = prefs()
        if (p.getBoolean(PREF_FIRST_START_PERMS, false)) return
        p.edit().putBoolean(PREF_FIRST_START_PERMS, true).apply()

        val needNotif = !hasNotifPermission()
        val needStorage = Build.VERSION.SDK_INT >= 30 && !hasAllFiles()
        when {
            needNotif -> {
                askStorageAfterNotif = needStorage
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF_FIRST_START)
            }
            needStorage -> requestAllFilesAccess()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_NOTIF_FIRST_START && askStorageAfterNotif) {
            askStorageAfterNotif = false
            if (Build.VERSION.SDK_INT >= 30 && !hasAllFiles()) {
                requestAllFilesAccess()
            }
        }
    }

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
        if (requestCode != REQ_PICK_VIDEOS || resultCode != RESULT_OK || data == null) return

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

        // Read size, duration, audio tracks and path in the background, refreshing as each completes
        Thread {
            added.forEach {
                ConvertManager.loadInfo(this, it)
                handler.post { refreshAll() }
            }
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

    private fun updateModeRow() {
        val m = ProcessingModes.current(this)
        modeValueView.text = m.name
        modeSubView.text = formatTechLine(m.techLine())
    }

    private fun updatePresetRow() {
        val pr = Presets.current(this)
        presetValueView.text = pr.name
        presetSubView.text = formatTechLine(pr.techLine())
    }

    private fun bpsOf(item: Item): Int = (item.own ?: Presets.current(this)).totalBps

    private fun freeBytes(): Long = try {
        StatFs(Environment.getExternalStorageDirectory().path).availableBytes
    } catch (e: Exception) { 0L }

    private fun pending(): List<Item> =
        ConvertManager.queue.filter {
            it.status in listOf("waiting", "failed", "stopped") && !ConvertManager.isTooLarge(it)
        }

    private fun skippedTooLargeCount(): Int =
        ConvertManager.queue.count { it.status == "skipped" || ConvertManager.isTooLarge(it) }

    private fun setStatusText(text: String) {
        logView.text = text.ifBlank { IDLE_STATUS_TEXT }
    }

    private fun refreshAll() {
        val r = ConvertManager.running
        val hasPending = pending().isNotEmpty()
        setViewEnabled(clearBtn, !r && ConvertManager.queue.isNotEmpty())
        setViewEnabled(presetRow, !r)
        setViewEnabled(modeRow, !r)

        if (r) {
            styleButton(addBtn, 1)
            addBtn.alpha = 1f
            startBtn.text = "Stop all"
            styleButton(startBtn, 3)
            startBtn.alpha = 1f
        } else if (hasPending) {
            styleButton(addBtn, 1)
            addBtn.alpha = 1f
            startBtn.text = "Start queue"
            styleButton(startBtn, 0)
            startBtn.alpha = 1f
        } else {
            styleButton(addBtn, 0)
            addBtn.alpha = 1f
            startBtn.text = "Start queue"
            styleButton(startBtn, 1)
            startBtn.alpha = 0.6f
        }

        renderQueue()
        updateSummary()
    }

    private fun updateSummary() {
        val todo = pending()
        val skipped = skippedTooLargeCount()
        val freeTxt = ConvertManager.fmtSize(freeBytes())
        summaryView.text = when {
            todo.isEmpty() && skipped > 0 ->
                "$skipped skipped (500 MB+ limit), free space $freeTxt"
            todo.isEmpty() ->
                "Free space: $freeTxt"
            else -> {
                val est = todo.sumOf { ConvertManager.estimateOutputBytes(it.durationMs, bpsOf(it)) }
                val skipPart = if (skipped > 0) ", $skipped skipped" else ""
                "${todo.size} to convert$skipPart, est. ~${ConvertManager.fmtSize(est)}, free $freeTxt"
            }
        }
    }

    private fun updateRow(item: Item) {
        rows[item]?.let { (bar, pct) ->
            bar.progress = item.progress
            pct.text = "${item.progress}%"
        }
    }

    // ---------- look and feel helpers ----------

    private val compactTechTypeface: Typeface by lazy {
        Typeface.create("sans-serif-condensed", Typeface.NORMAL)
    }

    private fun styleTechText(tv: TextView, sizeSp: Float = T_TECH, singleLine: Boolean = true) {
        tv.textSize = sizeSp
        tv.typeface = compactTechTypeface
        tv.fontFeatureSettings = "tnum"
        tv.letterSpacing = 0f
        if (singleLine) {
            tv.maxLines = 1
            tv.ellipsize = TextUtils.TruncateAt.END
        }
    }

    /** Renders a technical spec line with subtly dimmed middle-dot separators. */
    private fun formatTechLine(raw: String): CharSequence {
        val sb = SpannableStringBuilder(raw)
        val dimDot = (c(R.color.text2) and 0x00FFFFFF) or 0x73000000
        var i = raw.indexOf('·')
        while (i >= 0) {
            sb.setSpan(ForegroundColorSpan(dimDot), i, i + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            i = raw.indexOf('·', i + 1)
        }
        return sb
    }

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
        bottom: Int = 0,
        start: Int = 0,
        end: Int = 0
    ): LinearLayout.LayoutParams {
        val p = LinearLayout.LayoutParams(w, h, weight)
        p.topMargin = dp(top)
        p.bottomMargin = dp(bottom)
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
        b.textSize = if (kind == 2) T_BODY else T_ITEM
        b.typeface = if (kind == 0 || kind == 3) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        b.isAllCaps = false
        b.stateListAnimator = null
        b.minHeight = dp(46)
        b.minimumHeight = dp(46)
        b.setPadding(dp(16), 0, dp(16), 0)
        val ripple = ColorStateList.valueOf((fg and 0x00FFFFFF) or 0x33000000)
        b.background = RippleDrawable(ripple, shape(fill, 12), null)
    }

    /** Compact pill/text button for the card bottom action bar. */
    private fun styleCardAction(b: Button, kind: Int) {
        val fill = when (kind) {
            1 -> c(R.color.tonal)
            3 -> (c(R.color.error) and 0x00FFFFFF) or 0x26000000
            else -> Color.TRANSPARENT
        }
        val fg = when (kind) {
            1 -> c(R.color.on_tonal)
            3 -> c(R.color.error)
            else -> c(R.color.primary_text)
        }
        b.setTextColor(fg)
        b.textSize = T_SUB
        b.typeface = Typeface.DEFAULT_BOLD
        b.isAllCaps = false
        b.stateListAnimator = null
        b.minHeight = dp(36)
        b.minimumHeight = dp(36)
        b.minWidth = 0
        b.minimumWidth = 0
        b.setPadding(dp(13), 0, dp(13), 0)
        val ripple = ColorStateList.valueOf((fg and 0x00FFFFFF) or 0x33000000)
        b.background = RippleDrawable(ripple, shape(fill, 9), null)
    }

    private fun setViewEnabled(v: View, enabled: Boolean) {
        v.isEnabled = enabled
        v.isClickable = enabled
        v.alpha = if (enabled) 1f else 0.45f
    }

    private fun makeDivider(alphaVal: Float = 0.65f): View = View(this).apply {
        setBackgroundColor(c(R.color.outline))
        alpha = alphaVal
    }

    private fun makeRadioButton(checked: Boolean, enabled: Boolean = true): RadioButton =
        RadioButton(this).apply {
            isChecked = checked
            isEnabled = enabled
            isClickable = false
            isFocusable = false
            buttonTintList = ColorStateList(
                arrayOf(
                    intArrayOf(android.R.attr.state_checked),
                    intArrayOf()
                ),
                intArrayOf(c(R.color.primary), c(R.color.text2))
            )
            if (!enabled) alpha = 0.4f
        }

    /** Creates a themed modal card dialog matching the current app style. */
    private fun createCardDialog(title: String): Pair<Dialog, LinearLayout> {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = shape(c(R.color.surface), 16, c(R.color.outline))
            setPadding(dp(14), dp(18), dp(14), dp(14))
        }
        container.addView(TextView(this).apply {
            text = title
            textSize = T_DIALOG
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(c(R.color.text))
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }, lp(bottom = 12, start = 6, end = 6))
        dialog.setContentView(container)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        trackDialog(dialog)
        return dialog to container
    }

    private fun showSizedDialog(dialog: Dialog) {
        dialog.show()
        val maxW = minOf((resources.displayMetrics.widthPixels * 0.94f).toInt(), dp(440))
        dialog.window?.setLayout(maxW, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun statusColor(status: String): Int = when (status) {
        "converting" -> c(R.color.primary_text)
        "done" -> c(R.color.success)
        "failed" -> c(R.color.error)
        "stopped", "skipped" -> c(R.color.warn)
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
                textSize = T_BODY
                setTextColor(c(R.color.text2))
                setPadding(0, dp(24), 0, dp(24))
            })
            return
        }
        val running = ConvertManager.running

        queue.forEachIndexed { i, item ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = shape(c(R.color.surface), 14, c(R.color.outline))
                setPadding(dp(14), dp(12), dp(14), dp(10))
            }

            // ---- Zone 1: Header (filename + status chip only) ----
            val titleRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            titleRow.addView(TextView(this).apply {
                text = "${i + 1}. ${item.name}"
                textSize = T_ITEM
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(c(R.color.text))
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }, lp(w = 0, weight = 1f))

            val col = statusColor(item.status)
            titleRow.addView(TextView(this).apply {
                text = statusText(item.status)
                textSize = T_BADGE
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(col)
                background = shape((col and 0x00FFFFFF) or 0x26000000, 10)
                setPadding(dp(8), dp(3), dp(8), dp(3))
            }, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, start = 10))
            card.addView(titleRow)

            // ---- Zone 2: Compact technical info strip ----
            val infoParts = mutableListOf<String>()
            val tooLarge = ConvertManager.isTooLarge(item)
            val large = ConvertManager.isLarge(item)
            if (item.status == "done" && item.outputSizeBytes > 0) {
                if (item.sizeBytes > 0) {
                    infoParts.add("${ConvertManager.fmtSize(item.sizeBytes)} → ${ConvertManager.fmtSize(item.outputSizeBytes)}")
                } else {
                    infoParts.add(ConvertManager.fmtSize(item.outputSizeBytes))
                }
                if (item.durationMs > 0) infoParts.add(ConvertManager.fmtDuration(item.durationMs))
            } else {
                if (item.sizeBytes > 0) infoParts.add(ConvertManager.fmtSize(item.sizeBytes))
                if (item.durationMs > 0) infoParts.add(ConvertManager.fmtDuration(item.durationMs))
                if (!tooLarge) {
                    val est = ConvertManager.estimateOutputBytes(item.durationMs, bpsOf(item))
                    if (est > 0) infoParts.add("→ ~${ConvertManager.fmtSize(est)}")
                }
                if (tooLarge) infoParts.add("Too large")
                else if (large) infoParts.add("Large")
            }
            if (infoParts.isNotEmpty()) {
                val rawInfo = infoParts.joinToString(" · ")
                val sb = SpannableStringBuilder(formatTechLine(rawInfo))
                if (item.status != "done") {
                    if (tooLarge) {
                        val idx = rawInfo.lastIndexOf("Too large")
                        if (idx >= 0) {
                            sb.setSpan(ForegroundColorSpan(c(R.color.error)), idx, idx + 9, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            sb.setSpan(StyleSpan(Typeface.BOLD), idx, idx + 9, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        }
                    } else if (large) {
                        val idx = rawInfo.lastIndexOf("Large")
                        if (idx >= 0) {
                            sb.setSpan(ForegroundColorSpan(c(R.color.warn)), idx, idx + 5, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            sb.setSpan(StyleSpan(Typeface.BOLD), idx, idx + 5, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        }
                    }
                }
                card.addView(TextView(this).apply {
                    text = sb
                    styleTechText(this, sizeSp = T_TECH, singleLine = true)
                    setTextColor(c(R.color.text2))
                }, lp(top = 4))
            }

            // Custom overrides / audio track summary (only shown when customized)
            val customLine = customOverrideSummary(item)
            if (customLine != null) {
                card.addView(TextView(this).apply {
                    text = formatTechLine(customLine)
                    styleTechText(this, sizeSp = T_TECH, singleLine = false)
                    setTextColor(c(R.color.primary_text))
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                }, lp(top = 3))
            }

            // ---- Conditional strip: Progress bar (only while converting) or Error (when failed) ----
            if (item.status == "converting") {
                val progRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 100
                    progress = item.progress
                    progressTintList = ColorStateList.valueOf(c(R.color.primary))
                    progressBackgroundTintList = ColorStateList.valueOf(c(R.color.outline))
                }
                val pct = TextView(this).apply {
                    text = "${item.progress}%"
                    styleTechText(this, sizeSp = T_TECH, singleLine = true)
                    setTextColor(c(R.color.text2))
                    minWidth = dp(38)
                    gravity = Gravity.END
                }
                progRow.addView(bar, lp(w = 0, weight = 1f))
                progRow.addView(pct, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, start = 6))
                card.addView(progRow, lp(top = 8))
                rows[item] = Pair(bar, pct)
            }

            if (item.status == "failed" && item.error != null) {
                card.addView(TextView(this).apply {
                    text = item.error
                    textSize = T_SUB
                    setTextColor(c(R.color.error))
                }, lp(top = 5))
            } else if (item.status == "skipped" || tooLarge) {
                card.addView(TextView(this).apply {
                    text = item.error ?: ConvertManager.TOO_LARGE_REASON
                    textSize = T_SUB
                    setTextColor(c(R.color.warn))
                }, lp(top = 4))
            } else if (item.status == "stopped" && item.error != null) {
                card.addView(TextView(this).apply {
                    text = item.error
                    textSize = T_SUB
                    setTextColor(c(R.color.warn))
                }, lp(top = 4))
            }

            // ---- Zone 3: Unified bottom action bar ----
            card.addView(makeDivider(0.45f), lp(h = dp(1), top = 10, bottom = 6))

            val actionBar = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            // Left: Info (always) + Config (when waiting / stopped / failed and not too large)
            val infoBtn = Button(this).apply {
                text = "Info"
                setOnClickListener { showFileInfoDialog(item) }
            }
            styleCardAction(infoBtn, 1)
            actionBar.addView(infoBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))

            if (item.status !in listOf("converting", "done", "skipped") && !tooLarge) {
                val cfgBtn = Button(this).apply {
                    text = "Config"
                    setOnClickListener { showCustomDialog(item) }
                }
                styleCardAction(cfgBtn, 1)
                actionBar.addView(cfgBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, start = 8))
            }

            actionBar.addView(View(this), lp(w = 0, h = 1, weight = 1f))

            // Right: lifecycle action (Stop / Skip / Remove)
            val rightLabel = when {
                item.status == "converting" -> "Stop"
                running && item.status == "waiting" -> "Skip"
                !running -> "Remove"
                else -> null
            }
            if (rightLabel != null) {
                val rightBtn = Button(this).apply {
                    text = rightLabel
                    setOnClickListener { onItemButton(item) }
                }
                val rightKind = if (item.status == "converting") 3 else 2
                styleCardAction(rightBtn, rightKind)
                actionBar.addView(rightBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, start = 8))
            }

            card.addView(actionBar, lp())
            queueList.addView(card, lp(top = if (i == 0) 4 else 8))
        }
    }

    // ---------- Quality preset & Processing mode popups ----------

    private fun buildPopupOptionRow(
        title: String,
        isDefault: Boolean,
        techLine: String?,
        descLine: String?,
        checked: Boolean,
        onClick: () -> Unit
    ): LinearLayout {
        val selFill = if (checked) ((c(R.color.primary) and 0x00FFFFFF) or 0x1F000000) else Color.TRANSPARENT
        val ripple = ColorStateList.valueOf((c(R.color.primary) and 0x00FFFFFF) or 0x33000000)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = RippleDrawable(ripple, shape(selFill, 10), null)
            setPadding(dp(6), dp(11), dp(8), dp(11))
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
        val rb = makeRadioButton(checked)
        row.addView(rb, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, end = 6))

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(TextView(this).apply {
            text = title
            textSize = T_ITEM
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(c(R.color.text))
        }, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
        if (isDefault) {
            titleRow.addView(TextView(this).apply {
                text = "DEFAULT"
                textSize = T_PILL
                typeface = Typeface.DEFAULT_BOLD
                letterSpacing = 0.05f
                setTextColor(c(R.color.primary_text))
                background = shape(c(R.color.tonal), 6)
                setPadding(dp(6), dp(2), dp(6), dp(2))
            }, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, start = 8))
        }
        col.addView(titleRow)

        if (techLine != null) {
            col.addView(TextView(this).apply {
                text = formatTechLine(techLine)
                styleTechText(this, sizeSp = T_TECH, singleLine = true)
                setTextColor(c(R.color.text2))
            }, lp(top = 2))
        }
        if (descLine != null) {
            col.addView(TextView(this).apply {
                text = descLine
                textSize = T_BODY
                setTextColor(c(R.color.text))
                alpha = 0.8f
            }, lp(top = 4))
        }
        row.addView(col, lp(w = 0, weight = 1f))
        return row
    }

    private fun showPresetDialog() {
        val cur = Presets.current(this)
        val (dialog, container) = createCardDialog("Quality preset")

        val selIdx = if (cur.id == "custom") Presets.all.size else Presets.all.indexOfFirst { it.id == cur.id }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        Presets.all.forEachIndexed { idx, preset ->
            if (idx > 0 && idx != selIdx && idx - 1 != selIdx) {
                list.addView(makeDivider(0.45f), lp(h = dp(1), top = 2, bottom = 2, start = 6, end = 6))
            }
            list.addView(
                buildPopupOptionRow(
                    title = preset.name,
                    isDefault = preset.isDefault,
                    techLine = preset.techLine(),
                    descLine = preset.desc,
                    checked = (idx == selIdx)
                ) {
                    prefs().edit().putString("preset", preset.id).apply()
                    updatePresetRow()
                    refreshAll()
                    dialog.dismiss()
                }
            )
        }
        val customIdx = Presets.all.size
        if (customIdx != selIdx && customIdx - 1 != selIdx) {
            list.addView(makeDivider(0.45f), lp(h = dp(1), top = 2, bottom = 2, start = 6, end = 6))
        }
        list.addView(
            buildPopupOptionRow(
                title = "Custom settings...",
                isDefault = false,
                techLine = null,
                descLine = null,
                checked = (cur.id == "custom")
            ) {
                dialog.dismiss()
                showCustomDialog(null)
            }
        )

        val scroll = ScrollView(this).apply { addView(list) }
        container.addView(scroll, lp(w = LinearLayout.LayoutParams.MATCH_PARENT, h = LinearLayout.LayoutParams.WRAP_CONTENT, weight = 1f))

        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        val cancelBtn = Button(this).apply {
            text = "Cancel"
            setOnClickListener { dialog.dismiss() }
        }
        styleButton(cancelBtn, 2)
        footer.addView(cancelBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
        container.addView(footer, lp(top = 10))

        showSizedDialog(dialog)
    }

    private fun showProcessingModeDialog() {
        val cur = ProcessingModes.current(this)
        val (dialog, container) = createCardDialog("Processing mode")

        val selIdx = ProcessingModes.all.indexOfFirst { it.id == cur.id }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        ProcessingModes.all.forEachIndexed { idx, mode ->
            if (idx > 0 && idx != selIdx && idx - 1 != selIdx) {
                list.addView(makeDivider(0.45f), lp(h = dp(1), top = 2, bottom = 2, start = 6, end = 6))
            }
            list.addView(
                buildPopupOptionRow(
                    title = mode.name,
                    isDefault = mode.isDefault,
                    techLine = mode.techLine(),
                    descLine = mode.desc,
                    checked = (idx == selIdx)
                ) {
                    prefs().edit().putString("cpu_mode", mode.id).apply()
                    updateModeRow()
                    dialog.dismiss()
                }
            )
        }

        val scroll = ScrollView(this).apply { addView(list) }
        container.addView(scroll, lp(w = LinearLayout.LayoutParams.MATCH_PARENT, h = LinearLayout.LayoutParams.WRAP_CONTENT, weight = 1f))

        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        val cancelBtn = Button(this).apply {
            text = "Cancel"
            setOnClickListener { dialog.dismiss() }
        }
        styleButton(cancelBtn, 2)
        footer.addView(cancelBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
        container.addView(footer, lp(top = 10))

        showSizedDialog(dialog)
    }

    // ---------- Help full-screen dialog ----------

    private fun showHelp() {
        val dialog = Dialog(this, R.style.AppTheme)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        trackDialog(dialog)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(c(R.color.bg))
        }
        applySystemBarPadding(root)

        // Pinned top bar: "Help" + close button
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(14), dp(12), dp(12))
        }
        topBar.addView(TextView(this).apply {
            text = "Help"
            textSize = T_DIALOG
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(c(R.color.text))
        }, lp(w = 0, weight = 1f))
        val topClose = Button(this).apply {
            text = "✕"
            textSize = 16f
            contentDescription = "Close"
            setOnClickListener { dialog.dismiss() }
        }
        styleButton(topClose, 2)
        topClose.minWidth = dp(44)
        topClose.minimumWidth = dp(44)
        topClose.setPadding(0, 0, 0, 0)
        topBar.addView(topClose, lp(w = dp(44)))
        root.addView(topBar, lp())
        root.addView(makeDivider(0.8f), lp(h = dp(1)))

        // Scrollable sections body
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(20))
        }

        Help.sections.forEachIndexed { idx, sec ->
            if (idx > 0) {
                content.addView(makeDivider(0.55f), lp(h = dp(1), top = 16, bottom = 16))
            }

            // Section with 3dp vertical accent bar on the left
            val secRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            val bar = View(this).apply {
                background = shape(c(R.color.primary), 2)
            }
            secRow.addView(bar, lp(w = dp(3), h = LinearLayout.LayoutParams.MATCH_PARENT, end = 12))

            val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

            // Small-caps accent-blue header
            body.addView(TextView(this).apply {
                text = sec.title
                textSize = T_BADGE
                typeface = Typeface.DEFAULT_BOLD
                letterSpacing = 0.08f
                fontFeatureSettings = "smcp"
                setTextColor(c(R.color.primary_text))
            })

            if (sec.intro != null) {
                body.addView(TextView(this).apply {
                    text = sec.intro
                    textSize = T_BODY
                    setTextColor(c(R.color.text2))
                    setLineSpacing(dp(2).toFloat(), 1.15f)
                }, lp(top = 6))
            }

            sec.items.forEach { item ->
                val sb = SpannableStringBuilder()
                val prefix = "${item.name}: "
                sb.append(prefix)
                sb.setSpan(StyleSpan(Typeface.BOLD), 0, prefix.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(ForegroundColorSpan(c(R.color.text)), 0, prefix.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                val descStart = sb.length
                sb.append(item.desc)
                sb.setSpan(ForegroundColorSpan(c(R.color.text2)), descStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)

                body.addView(TextView(this).apply {
                    text = sb
                    textSize = T_BODY
                    setLineSpacing(dp(2).toFloat(), 1.15f)
                }, lp(top = 6))
            }

            secRow.addView(body, lp(w = 0, weight = 1f))
            content.addView(secRow, lp())
        }

        val scroll = ScrollView(this).apply { addView(content) }
        root.addView(scroll, lp(w = LinearLayout.LayoutParams.MATCH_PARENT, h = 0, weight = 1f))

        // Pinned bottom bar with [Close]
        root.addView(makeDivider(0.8f), lp(h = dp(1)))
        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(dp(18), dp(12), dp(18), dp(14))
        }
        val closeBtn = Button(this).apply {
            text = "Close"
            setOnClickListener { dialog.dismiss() }
        }
        styleButton(closeBtn, 1)
        bottomBar.addView(closeBtn, lp(w = LinearLayout.LayoutParams.MATCH_PARENT))
        root.addView(bottomBar, lp())

        dialog.setContentView(root)
        dialog.show()
        dialog.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    }

    // ---------- Custom settings & per-video Config ----------

    /** Returns a compact summary only if the user customized this video's preset or audio track. */
    private fun customOverrideSummary(item: Item): String? {
        val parts = mutableListOf<String>()
        if (item.audioInfo.size > 1) {
            val sel = item.audioTrack.coerceIn(0, item.audioInfo.size - 1)
            parts.add("Audio: ${item.audioInfo[sel]}")
        } else if (item.audioTrack > 0) {
            parts.add("Audio: Track ${item.audioTrack + 1}")
        }
        item.own?.let { ov ->
            parts.add("Custom: ${ov.shortSummary()}")
        }
        return if (parts.isEmpty()) null else parts.joinToString(" · ")
    }

    /** Lazy diagnostic metadata dialog with [ Source | Output ] toggle after conversion. */
    private fun showFileInfoDialog(item: Item) {
        val isDone = item.status == "done"
        var showingOutput = isDone // Default to converted 3GP output once done
        var currentInfo: ConvertManager.MediaInfo? = null
        var loadToken = 0

        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = shape(c(R.color.surface), 16, c(R.color.outline))
            setPadding(dp(14), dp(16), dp(14), dp(14))
        }

        // Title + optional SOURCE badge (when not yet converted)
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        headerRow.addView(TextView(this).apply {
            text = "File info"
            textSize = T_DIALOG
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(c(R.color.text))
        }, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))

        if (!isDone) {
            headerRow.addView(TextView(this).apply {
                text = "SOURCE"
                textSize = T_PILL
                typeface = Typeface.DEFAULT_BOLD
                letterSpacing = 0.05f
                setTextColor(c(R.color.primary_text))
                background = shape(c(R.color.tonal), 6)
                setPadding(dp(6), dp(2), dp(6), dp(2))
            }, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, start = 8))
        }
        container.addView(headerRow, lp(start = 6, end = 6))

        // Filename subtitle
        container.addView(TextView(this).apply {
            text = item.name
            textSize = T_SUB
            setTextColor(c(R.color.text2))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }, lp(top = 2, bottom = 10, start = 6, end = 6))

        // Segmented toggle: [ Source | Output ] (shown only after conversion)
        var srcTabBtn: TextView? = null
        var outTabBtn: TextView? = null
        var loadAndRender: () -> Unit = {}

        fun styleToggleTabs() {
            val sBtn = srcTabBtn ?: return
            val oBtn = outTabBtn ?: return
            fun applyTab(tv: TextView, active: Boolean) {
                tv.setTextColor(if (active) c(R.color.on_primary) else c(R.color.text2))
                tv.typeface = if (active) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                tv.background = if (active) shape(c(R.color.primary), 8) else null
            }
            applyTab(sBtn, !showingOutput)
            applyTab(oBtn, showingOutput)
        }

        if (isDone) {
            val toggleWrap = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                background = shape(c(R.color.bg), 10, c(R.color.outline))
                setPadding(dp(3), dp(3), dp(3), dp(3))
            }
            srcTabBtn = TextView(this).apply {
                text = "Source"
                textSize = T_BODY
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(7), dp(8), dp(7))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (showingOutput) {
                        showingOutput = false
                        styleToggleTabs()
                        loadAndRender()
                    }
                }
            }
            outTabBtn = TextView(this).apply {
                text = "Output"
                textSize = T_BODY
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(7), dp(8), dp(7))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (!showingOutput) {
                        showingOutput = true
                        styleToggleTabs()
                        loadAndRender()
                    }
                }
            }
            toggleWrap.addView(srcTabBtn, lp(w = 0, weight = 1f))
            toggleWrap.addView(outTabBtn, lp(w = 0, weight = 1f))
            container.addView(toggleWrap, lp(bottom = 12, start = 4, end = 4))
            styleToggleTabs()
        }

        val bodyBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), 0, dp(4), 0)
        }
        val scroll = ScrollView(this).apply { addView(bodyBox) }
        container.addView(
            scroll,
            lp(w = LinearLayout.LayoutParams.MATCH_PARENT, h = LinearLayout.LayoutParams.WRAP_CONTENT, weight = 1f)
        )

        // Footer: [ Copy ] ... [ Close ]
        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val copyBtn = Button(this).apply {
            text = "Copy"
            setOnClickListener {
                val info = currentInfo ?: return@setOnClickListener
                val which = if (showingOutput) "Output" else "Source"
                val report = ConvertManager.formatReport(item.name, which, info)
                val cm = getSystemService(ClipboardManager::class.java)
                cm.setPrimaryClip(ClipData.newPlainText("To 3GP File Info", report))
                Toast.makeText(this@MainActivity, "Copied metadata", Toast.LENGTH_SHORT).show()
            }
        }
        styleButton(copyBtn, 2)
        setViewEnabled(copyBtn, false)
        footer.addView(copyBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))

        footer.addView(View(this), lp(w = 0, h = 1, weight = 1f))

        val closeBtn = Button(this).apply {
            text = "Close"
            setOnClickListener { dialog.dismiss() }
        }
        styleButton(closeBtn, 1)
        footer.addView(closeBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
        container.addView(footer, lp(top = 12))

        fun addInfoSection(title: String, first: Boolean) {
            if (!first) {
                bodyBox.addView(makeDivider(0.5f), lp(h = dp(1), top = 10, bottom = 10))
            }
            val hdr = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(2), 0, dp(4))
            }
            hdr.addView(
                View(this).apply { background = shape(c(R.color.primary), 2) },
                lp(w = dp(3), h = dp(12), end = 8)
            )
            hdr.addView(TextView(this).apply {
                text = title
                textSize = T_BADGE
                typeface = Typeface.DEFAULT_BOLD
                letterSpacing = 0.08f
                fontFeatureSettings = "smcp"
                setTextColor(c(R.color.primary_text))
            }, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
            bodyBox.addView(hdr, lp())
        }

        fun addInfoRow(label: String, value: String, singleLineVal: Boolean = true) {
            if (value.isBlank()) return
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.TOP
                setPadding(dp(2), dp(3), dp(2), dp(3))
            }
            row.addView(TextView(this).apply {
                text = label
                textSize = T_SUB
                setTextColor(c(R.color.text2))
            }, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, end = 12))
            row.addView(TextView(this).apply {
                text = formatTechLine(value)
                styleTechText(this, sizeSp = T_TECH, singleLine = singleLineVal)
                setTextColor(c(R.color.text))
                gravity = Gravity.END
                if (!singleLineVal) {
                    maxLines = 3
                    ellipsize = TextUtils.TruncateAt.MIDDLE
                }
            }, lp(w = 0, weight = 1f))
            bodyBox.addView(row, lp())
        }

        fun renderInfo(info: ConvertManager.MediaInfo) {
            bodyBox.removeAllViews()
            currentInfo = info
            setViewEnabled(copyBtn, info.readable)

            if (!info.readable) {
                bodyBox.addView(TextView(this).apply {
                    text = if (showingOutput) {
                        "Could not read the converted 3GP file. It may have been moved or deleted."
                    } else {
                        "Could not read source file metadata."
                    }
                    textSize = T_BODY
                    setTextColor(c(R.color.text2))
                    setPadding(dp(4), dp(12), dp(4), dp(12))
                })
                return
            }

            // ---- FILE ----
            addInfoSection("FILE", first = true)
            addInfoRow("Container", info.container)
            if (info.sizeBytes > 0) addInfoRow("Size", ConvertManager.fmtSize(info.sizeBytes))
            if (info.durationMs > 0) addInfoRow("Duration", ConvertManager.fmtDuration(info.durationMs))
            addInfoRow("Overall bitrate", info.overallBitrate)
            addInfoRow("Path", info.displayPath, singleLineVal = false)

            // ---- VIDEO ----
            val v = info.video
            addInfoSection("VIDEO", first = false)
            if (v == null) {
                bodyBox.addView(TextView(this).apply {
                    text = "No video stream found"
                    textSize = T_SUB
                    setTextColor(c(R.color.text2))
                    setPadding(dp(2), dp(2), dp(2), dp(2))
                })
            } else {
                val codecTxt = if (v.profile.isNotEmpty()) "${v.codec} (${v.profile})" else v.codec
                addInfoRow("Codec", codecTxt)
                addInfoRow("Resolution", v.resolution)
                addInfoRow("Frame rate", v.fps)
                addInfoRow("Bitrate", v.bitrate)
                addInfoRow("Pixel format", v.pixelFormat)
            }

            // ---- AUDIO ----
            addInfoSection("AUDIO", first = false)
            if (info.audioStreams.isEmpty()) {
                bodyBox.addView(TextView(this).apply {
                    text = "No audio streams"
                    textSize = T_SUB
                    setTextColor(c(R.color.text2))
                    setPadding(dp(2), dp(2), dp(2), dp(2))
                })
            } else {
                info.audioStreams.forEachIndexed { idx, a ->
                    if (idx > 0) {
                        bodyBox.addView(makeDivider(0.35f), lp(h = dp(1), top = 5, bottom = 5))
                    }
                    val trackTitle = buildString {
                        append("Track ").append(a.index + 1)
                        if (a.lang.isNotEmpty() && !a.lang.equals("und", ignoreCase = true)) {
                            append(" (").append(a.lang).append(")")
                        }
                        if (a.title.isNotEmpty()) append(" · ").append(a.title)
                    }
                    bodyBox.addView(TextView(this).apply {
                        text = trackTitle
                        textSize = T_BODY
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(c(R.color.text))
                        maxLines = 2
                        ellipsize = TextUtils.TruncateAt.END
                    }, lp(top = 2))

                    val specLine = listOf(a.codec, a.sampleRate, a.channels, a.bitrate)
                        .filter { it.isNotEmpty() }
                        .joinToString(" · ")
                    if (specLine.isNotEmpty()) {
                        bodyBox.addView(TextView(this).apply {
                            text = formatTechLine(specLine)
                            styleTechText(this, sizeSp = T_TECH, singleLine = false)
                            setTextColor(c(R.color.text2))
                            maxLines = 2
                        }, lp(top = 2))
                    }
                }
            }
        }

        fun showLoading() {
            bodyBox.removeAllViews()
            currentInfo = null
            setViewEnabled(copyBtn, false)
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(24), dp(8), dp(24))
            }
            box.addView(ProgressBar(this).apply {
                indeterminateTintList = ColorStateList.valueOf(c(R.color.primary))
            }, lp(w = dp(22), h = dp(22), end = 10))
            box.addView(TextView(this).apply {
                text = "Reading metadata…"
                textSize = T_BODY
                setTextColor(c(R.color.text2))
            }, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
            bodyBox.addView(box, lp())
        }

        loadAndRender = {
            val targetOutput = showingOutput
            val cached = if (targetOutput) item.outputMeta else item.sourceMeta
            if (cached != null) {
                renderInfo(cached)
            } else {
                loadToken++
                val myToken = loadToken
                showLoading()
                Thread {
                    val info = if (targetOutput) {
                        ConvertManager.loadOutputInfo(this, item)
                    } else {
                        ConvertManager.loadSourceInfo(this, item)
                    }
                    handler.post {
                        if (!dialog.isShowing || myToken != loadToken) return@post
                        renderInfo(info)
                    }
                }.start()
            }
        }

        dialog.setContentView(container)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        trackDialog(dialog)
        loadAndRender()
        showSizedDialog(dialog)
    }

    private data class OptionChoice(
        val label: String,
        val enabled: Boolean = true,
        val disabledReason: String? = null
    )

    private fun showOptionPicker(
        title: String,
        options: List<OptionChoice>,
        selectedIndex: Int,
        onPick: (Int) -> Unit
    ) {
        val (dialog, container) = createCardDialog(title)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        options.forEachIndexed { idx, opt ->
            if (idx > 0 && idx != selectedIndex && idx - 1 != selectedIndex) list.addView(makeDivider(0.4f), lp(h = dp(1), top = 1, bottom = 1, start = 6, end = 6))
            val isSel = (idx == selectedIndex) && opt.enabled
            val selFill = if (isSel) ((c(R.color.primary) and 0x00FFFFFF) or 0x1F000000) else Color.TRANSPARENT
            val ripple = ColorStateList.valueOf((c(R.color.primary) and 0x00FFFFFF) or 0x33000000)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = if (opt.enabled) RippleDrawable(ripple, shape(selFill, 8), null) else null
                setPadding(dp(6), dp(9), dp(10), dp(9))
                isEnabled = opt.enabled
                isClickable = opt.enabled
                isFocusable = opt.enabled
                if (opt.enabled) {
                    setOnClickListener {
                        dialog.dismiss()
                        onPick(idx)
                    }
                }
            }
            row.addView(makeRadioButton(isSel, opt.enabled), lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, end = 10))
            val displayText = if (!opt.enabled && opt.disabledReason != null) {
                "${opt.label} (${opt.disabledReason})"
            } else {
                opt.label
            }
            row.addView(TextView(this).apply {
                text = displayText
                textSize = T_BODY
                typeface = if (isSel) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                setTextColor(if (opt.enabled) c(R.color.text) else c(R.color.text2))
                alpha = if (opt.enabled) 1f else 0.42f
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }, lp(w = 0, weight = 1f))
            list.addView(row)
        }

        val scroll = ScrollView(this).apply { addView(list) }
        container.addView(scroll, lp(w = LinearLayout.LayoutParams.MATCH_PARENT, h = LinearLayout.LayoutParams.WRAP_CONTENT, weight = 1f))

        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        val cancelBtn = Button(this).apply {
            text = "Cancel"
            setOnClickListener { dialog.dismiss() }
        }
        styleButton(cancelBtn, 2)
        footer.addView(cancelBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
        container.addView(footer, lp(top = 8))

        showSizedDialog(dialog)
    }

    /** Custom settings screen (item == null) or per-video settings (item != null). */
    private fun showCustomDialog(item: Item? = null) {
        val p = prefs()
        val cur = if (item != null) (item.own ?: Presets.current(this)) else Presets.custom(this)

        var vCodec = if (cur.codec == "mpeg4") "mpeg4" else "h263"
        val initAllowedSizes = if (vCodec == "h263") Presets.h263Sizes else Presets.sizeOpts
        var size = Presets.nearestSize("${cur.w}x${cur.h}", initAllowedSizes)
        var fps = Presets.nearestInt(cur.fps, Presets.fpsOpts)
        var vkbps = Presets.nearestInt(cur.vBps / 1000, Presets.vBrOpts)

        var aCodec = if (cur.aCodec == "aac") "aac" else "amr"
        val initAbrRaw = cur.aBitrate.removeSuffix("k")
        var abr = Presets.nearestAudioBitrate(initAbrRaw, Presets.audioBitrateOptions(aCodec))
        var sampleRate = Presets.nearestInt(cur.aSampleRate, Presets.sampleRateOptions(aCodec))
        var channels = if (aCodec == "aac" && cur.aChannels == 2) 2 else 1

        var encodingEdited = false
        var audioTrack = if (item != null) item.audioTrack.coerceAtLeast(0) else 0
        var probingTracks = false

        val (dialog, container) = createCardDialog(
            if (item != null) "Settings: ${item.name}" else "Custom settings"
        )

        val rowsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        var sectionRowCount = 0
        var sectionCount = 0

        fun addSectionHeader(title: String) {
            if (sectionCount > 0) {
                rowsBox.addView(makeDivider(0.55f), lp(h = dp(1), top = 8, bottom = 10))
            }
            sectionCount++
            sectionRowCount = 0
            val hdr = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(2), dp(2), dp(2), dp(4))
            }
            hdr.addView(
                View(this).apply { background = shape(c(R.color.primary), 2) },
                lp(w = dp(3), h = dp(12), end = 8)
            )
            hdr.addView(TextView(this).apply {
                text = title
                textSize = T_BADGE
                typeface = Typeface.DEFAULT_BOLD
                letterSpacing = 0.08f
                fontFeatureSettings = "smcp"
                setTextColor(c(R.color.primary_text))
            }, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
            rowsBox.addView(hdr, lp())
        }

        fun addTwoColRow(label: String, onClick: () -> Unit): TextView {
            if (sectionRowCount > 0) {
                rowsBox.addView(makeDivider(0.38f), lp(h = dp(1)))
            }
            sectionRowCount++
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(2), dp(8), dp(2), dp(8))
            }
            row.addView(TextView(this).apply {
                text = label
                textSize = T_BODY
                setTextColor(c(R.color.text))
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }, lp(w = 0, weight = 1f, end = 10))

            val fg = c(R.color.on_tonal)
            val ripple = ColorStateList.valueOf((fg and 0x00FFFFFF) or 0x33000000)
            val valView = TextView(this).apply {
                styleTechText(this, sizeSp = T_TECH, singleLine = true)
                setTextColor(fg)
                background = RippleDrawable(ripple, shape(c(R.color.tonal), 8), null)
                setPadding(dp(10), dp(6), dp(10), dp(6))
                maxWidth = (resources.displayMetrics.widthPixels * 0.52f).toInt()
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                isClickable = true
                isFocusable = true
                setOnClickListener { onClick() }
            }
            row.addView(valView, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
            rowsBox.addView(row, lp())
            return valView
        }

        var refreshValues: () -> Unit = {}

        // ---- VIDEO section ----
        addSectionHeader("VIDEO")

        val vCodecVal = addTwoColRow("Video codec") {
            val choices = Presets.vCodecOpts.map { OptionChoice(it.second) }
            val sel = Presets.vCodecOpts.indexOfFirst { it.first == vCodec }.coerceAtLeast(0)
            showOptionPicker("Video codec", choices, sel) { idx ->
                val picked = Presets.vCodecOpts[idx].first
                if (picked != vCodec) {
                    vCodec = picked
                    encodingEdited = true
                    if (vCodec == "h263" && size !in Presets.h263Sizes) {
                        size = Presets.nearestSize(size, Presets.h263Sizes)
                        Toast.makeText(
                            this, "Resolution changed to $size (H.263)", Toast.LENGTH_SHORT
                        ).show()
                    }
                    refreshValues()
                }
            }
        }

        val sizeVal = addTwoColRow("Resolution") {
            val choices = Presets.sizeOpts.map { sz ->
                val ok = (vCodec != "h263") || (sz in Presets.h263Sizes)
                OptionChoice(sz, enabled = ok, disabledReason = if (!ok) "not supported" else null)
            }
            val sel = Presets.sizeOpts.indexOf(size).coerceAtLeast(0)
            showOptionPicker("Resolution", choices, sel) { idx ->
                if (Presets.sizeOpts[idx] != size) {
                    size = Presets.sizeOpts[idx]
                    encodingEdited = true
                    refreshValues()
                }
            }
        }

        val fpsVal = addTwoColRow("Frame rate") {
            val choices = Presets.fpsOpts.map { f -> OptionChoice("$f fps") }
            val sel = Presets.fpsOpts.indexOf(fps).coerceAtLeast(0)
            showOptionPicker("Frame rate", choices, sel) { idx ->
                if (Presets.fpsOpts[idx] != fps) {
                    fps = Presets.fpsOpts[idx]
                    encodingEdited = true
                    refreshValues()
                }
            }
        }

        val vbrVal = addTwoColRow("Video bitrate") {
            val choices = Presets.vBrOpts.map { OptionChoice("$it kbps") }
            val sel = Presets.vBrOpts.indexOf(vkbps).coerceAtLeast(0)
            showOptionPicker("Video bitrate", choices, sel) { idx ->
                if (Presets.vBrOpts[idx] != vkbps) {
                    vkbps = Presets.vBrOpts[idx]
                    encodingEdited = true
                    refreshValues()
                }
            }
        }

        // ---- AUDIO section ----
        addSectionHeader("AUDIO")

        val trackVal: TextView? = if (item != null) {
            fun openTrackPicker(tracks: List<String>) {
                when {
                    tracks.isEmpty() -> {
                        Toast.makeText(this, "No audio tracks found in this file", Toast.LENGTH_SHORT).show()
                    }
                    tracks.size == 1 -> {
                        audioTrack = 0
                        refreshValues()
                        Toast.makeText(this, "Only 1 audio track found", Toast.LENGTH_SHORT).show()
                    }
                    else -> {
                        audioTrack = audioTrack.coerceIn(0, tracks.size - 1)
                        val choices = tracks.map { OptionChoice(it) }
                        showOptionPicker("Audio track", choices, audioTrack) { idx ->
                            audioTrack = idx
                            refreshValues()
                        }
                    }
                }
            }

            addTwoColRow("Audio track") {
                if (probingTracks) return@addTwoColRow
                if (item.audioProbed) {
                    openTrackPicker(item.audioInfo)
                } else {
                    probingTracks = true
                    refreshValues()
                    Thread {
                        val tracks = ConvertManager.loadAudioTracks(this, item)
                        handler.post {
                            probingTracks = false
                            if (!dialog.isShowing) return@post
                            refreshValues()
                            openTrackPicker(tracks)
                        }
                    }.start()
                }
            }
        } else null

        val aCodecVal = addTwoColRow("Audio codec") {
            val choices = Presets.aCodecOpts.map { OptionChoice(it.second) }
            val sel = Presets.aCodecOpts.indexOfFirst { it.first == aCodec }.coerceAtLeast(0)
            showOptionPicker("Audio codec", choices, sel) { idx ->
                val picked = Presets.aCodecOpts[idx].first
                if (picked != aCodec) {
                    aCodec = picked
                    encodingEdited = true
                    val changes = mutableListOf<String>()
                    val validAbr = Presets.audioBitrateOptions(aCodec)
                    if (abr !in validAbr) {
                        abr = Presets.nearestAudioBitrate(abr, validAbr)
                        changes.add("$abr kbps")
                    }
                    val validSr = Presets.sampleRateOptions(aCodec)
                    if (sampleRate !in validSr) {
                        sampleRate = Presets.nearestInt(sampleRate, validSr)
                        changes.add("$sampleRate Hz")
                    }
                    if (aCodec == "amr" && channels != 1) {
                        channels = 1
                        changes.add("Mono")
                    }
                    if (changes.isNotEmpty()) {
                        val codecLabel = if (aCodec == "aac") "AAC-LC" else "AMR-NB"
                        Toast.makeText(
                            this,
                            "Audio changed to ${changes.joinToString(", ")} ($codecLabel)",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    refreshValues()
                }
            }
        }

        val abrVal = addTwoColRow("Audio bitrate") {
            val opts = Presets.audioBitrateOptions(aCodec)
            val choices = opts.map { OptionChoice("$it kbps") }
            val sel = opts.indexOf(abr).coerceAtLeast(0)
            showOptionPicker("Audio bitrate", choices, sel) { idx ->
                if (opts[idx] != abr) {
                    abr = opts[idx]
                    encodingEdited = true
                    refreshValues()
                }
            }
        }

        val srVal = addTwoColRow("Sample rate") {
            val validSr = Presets.sampleRateOptions(aCodec)
            val choices = Presets.allSampleRateOpts.map { sr ->
                val ok = sr in validSr
                OptionChoice("$sr Hz", enabled = ok, disabledReason = if (!ok) "not supported" else null)
            }
            val sel = Presets.allSampleRateOpts.indexOf(sampleRate).coerceAtLeast(0)
            showOptionPicker("Sample rate", choices, sel) { idx ->
                if (Presets.allSampleRateOpts[idx] != sampleRate) {
                    sampleRate = Presets.allSampleRateOpts[idx]
                    encodingEdited = true
                    refreshValues()
                }
            }
        }

        val chVal = addTwoColRow("Channels") {
            val choices = Presets.channelOpts.map { (chCount, label) ->
                val ok = (aCodec == "aac") || (chCount == 1)
                OptionChoice(label, enabled = ok, disabledReason = if (!ok) "not supported" else null)
            }
            val sel = Presets.channelOpts.indexOfFirst { it.first == channels }.coerceAtLeast(0)
            showOptionPicker("Channels", choices, sel) { idx ->
                if (Presets.channelOpts[idx].first != channels) {
                    channels = Presets.channelOpts[idx].first
                    encodingEdited = true
                    refreshValues()
                }
            }
        }

        refreshValues = {
            if (item != null && trackVal != null) {
                trackVal.text = when {
                    probingTracks -> "Checking…"
                    item.audioInfo.isNotEmpty() -> {
                        val idx = audioTrack.coerceIn(0, item.audioInfo.size - 1)
                        "${item.audioInfo[idx]} ▾"
                    }
                    item.audioProbed -> "No audio"
                    else -> "Track ${audioTrack + 1} ▾"
                }
            }
            vCodecVal.text = (if (vCodec == "mpeg4") "MPEG-4" else "H.263") + " ▾"
            sizeVal.text = "$size ▾"
            fpsVal.text = "$fps fps ▾"
            vbrVal.text = "$vkbps kbps ▾"
            aCodecVal.text = (if (aCodec == "aac") "AAC-LC" else "AMR-NB") + " ▾"
            abrVal.text = "$abr kbps ▾"
            srVal.text = "$sampleRate Hz ▾"
            chVal.text = (if (channels == 2) "Stereo" else "Mono") + " ▾"
        }
        refreshValues()

        val scroll = ScrollView(this).apply { addView(rowsBox) }
        container.addView(scroll, lp(w = LinearLayout.LayoutParams.MATCH_PARENT, h = LinearLayout.LayoutParams.WRAP_CONTENT, weight = 1f))

        // Footer buttons: [Use default] (for per-video) | [Cancel] [Apply]
        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        if (item != null) {
            val defBtn = Button(this).apply {
                text = "Use default"
                setOnClickListener {
                    item.own = null
                    item.audioTrack = audioTrack
                    refreshAll()
                    dialog.dismiss()
                }
            }
            styleButton(defBtn, 2)
            defBtn.setPadding(dp(8), 0, dp(8), 0)
            footer.addView(defBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        footer.addView(View(this), lp(w = 0, h = 1, weight = 1f))

        val cancelBtn = Button(this).apply {
            text = "Cancel"
            setOnClickListener { dialog.dismiss() }
        }
        styleButton(cancelBtn, 2)
        footer.addView(cancelBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, end = 6))

        val applyBtn = Button(this).apply {
            text = "Apply"
            setOnClickListener {
                if (item != null) {
                    if (encodingEdited || item.own != null) {
                        item.own = Presets.build(vCodec, size, fps, vkbps, aCodec, abr, sampleRate, channels)
                    }
                    item.audioTrack = audioTrack
                } else {
                    p.edit()
                        .putString("c_vcodec", vCodec)
                        .putString("c_size", size)
                        .putInt("c_fps", fps)
                        .putInt("c_vbr", vkbps)
                        .putString("c_acodec", aCodec)
                        .putString("c_abr", abr)
                        .putInt("c_ar", sampleRate)
                        .putInt("c_ac", channels)
                        .putString("preset", "custom")
                        .apply()
                }
                updatePresetRow()
                refreshAll()
                dialog.dismiss()
            }
        }
        styleButton(applyBtn, 0)
        footer.addView(applyBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))

        container.addView(footer, lp(top = 14))
        showSizedDialog(dialog)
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

    private fun showStartWarningDialog(message: String) {
        val (dialog, container) = createCardDialog("Before you start")
        val body = TextView(this).apply {
            text = message
            textSize = T_BODY
            setTextColor(c(R.color.text2))
            setLineSpacing(dp(2).toFloat(), 1.15f)
        }
        val scroll = ScrollView(this).apply { addView(body) }
        container.addView(
            scroll,
            lp(w = LinearLayout.LayoutParams.MATCH_PARENT, h = LinearLayout.LayoutParams.WRAP_CONTENT, weight = 1f)
        )

        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        val cancelBtn = Button(this).apply {
            text = "Cancel"
            setOnClickListener { dialog.dismiss() }
        }
        styleButton(cancelBtn, 2)
        footer.addView(cancelBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, end = 6))

        val startAnywayBtn = Button(this).apply {
            text = "Start anyway"
            setOnClickListener {
                dialog.dismiss()
                beginService()
            }
        }
        styleButton(startAnywayBtn, 0)
        footer.addView(startAnywayBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
        container.addView(footer, lp(top = 14))

        showSizedDialog(dialog)
    }

    private fun onStartStop() {
        if (ConvertManager.running) {
            ConvertManager.cancelAll = true
            ConvertManager.killCurrent()
            return
        }
        val todo = pending()
        val skipped = skippedTooLargeCount()
        if (todo.isEmpty()) {
            val msg = if (skipped > 0) {
                "Nothing to convert. $skipped video(s) over 500 MB skipped automatically."
            } else {
                "Nothing to convert."
            }
            ConvertManager.log(msg)
            return
        }

        if (ConvertManager.isOverheating(this)) {
            val reason = ConvertManager.thermalReason(this)
            ConvertManager.log("Cannot start: $reason. Let phone cool down first.")
            return
        }

        val warnings = mutableListOf<String>()
        if (ConvertManager.isWarm(this)) {
            val tempC = ConvertManager.batteryTempC(this)
            val tempNote = if (tempC > 0f) " (${ConvertManager.formatTemp(tempC)})" else ""
            warnings.add(
                "Phone is already warm$tempNote. Conversion will stop automatically at " +
                        "${ConvertManager.THERMAL_STOP_C.toInt()}°C to protect the device."
            )
        }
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
                "${large.size} large video(s) (300 MB+) may take a long time and warm up your phone." +
                        if (!hasAllFiles())
                            " They will also be copied to temporary storage first, which needs " +
                                    "extra space. All-files access avoids the copy."
                        else ""
            )
        }
        if (skipped > 0 && warnings.isNotEmpty()) {
            warnings.add("$skipped video(s) over 500 MB (Too large) will be skipped automatically.")
        }

        if (warnings.isEmpty()) {
            if (skipped > 0) {
                ConvertManager.log("Skipping $skipped video(s) over 500 MB (Too large).")
            }
            beginService()
        } else {
            showStartWarningDialog(warnings.joinToString("\n\n"))
        }
    }

    private fun beginService() {
        if (!hasNotifPermission()) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF_SERVICE)
        }
        startForegroundService(
            Intent(this, ConvertService::class.java).setAction(ConvertService.ACTION_START)
        )
    }
}
