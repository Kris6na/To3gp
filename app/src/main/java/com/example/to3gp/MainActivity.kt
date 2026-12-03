package com.example.to3gp

import android.Manifest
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
import android.text.style.TypefaceSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowInsets
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.res.ResourcesCompat
import com.example.to3gp.ConvertManager.Item
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.DynamicColors
import com.google.android.material.color.MaterialColors
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.radiobutton.MaterialRadioButton
import com.google.android.material.shape.CornerFamily
import com.google.android.material.shape.ShapeAppearanceModel

class MainActivity : AppCompatActivity() {

    private lateinit var addBtn: MaterialButton
    private lateinit var startBtn: MaterialButton
    private lateinit var clearBtn: MaterialButton
    private lateinit var permBtn: MaterialButton

    private lateinit var presetRow: MaterialCardView
    private lateinit var presetValueView: TextView
    private lateinit var presetSubView: TextView

    private lateinit var modeRow: MaterialCardView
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

        // Material 3 standardized typography scale (sp)
        private const val T_APP_TITLE = 24f
        private const val T_DIALOG = 21f
        private const val T_ITEM = 15.5f
        private const val T_BODY = 14f
        private const val T_SUB = 13f
        private const val T_TECH = 11.5f
        private const val T_BADGE = 11.5f
        private const val T_PILL = 10.5f

        private const val IDLE_STATUS_TEXT = "Ready · Output: Movies/3GP"
    }

    private val handler = Handler(Looper.getMainLooper())
    private val rows = HashMap<Item, Pair<LinearProgressIndicator, TextView>>()
    private val openDialogs = mutableListOf<Dialog>()
    private var askStorageAfterNotif = false

    private val listener = object : ConvertManager.Listener {
        override fun onQueueChanged() { handler.post { refreshAll() } }
        override fun onProgress(item: Item) { handler.post { updateRow(item) } }
        override fun onLog(text: String) { handler.post { setStatusText(text) } }
    }

    private fun prefs() = getSharedPreferences("prefs", MODE_PRIVATE)

    // ---------- Material 3 theme color tokens (adapt to Dynamic Color on Android 12+) ----------

    private fun attrColor(attrRes: Int, fallbackRes: Int): Int =
        MaterialColors.getColor(this, attrRes, getColor(fallbackRes))

    private val cPrimary: Int by lazy {
        attrColor(androidx.appcompat.R.attr.colorPrimary, R.color.md_primary)
    }
    private val cOnPrimary: Int by lazy {
        attrColor(com.google.android.material.R.attr.colorOnPrimary, R.color.md_onPrimary)
    }
    private val cPrimaryContainer: Int by lazy {
        attrColor(com.google.android.material.R.attr.colorPrimaryContainer, R.color.md_primaryContainer)
    }
    private val cOnPrimaryContainer: Int by lazy {
        attrColor(com.google.android.material.R.attr.colorOnPrimaryContainer, R.color.md_onPrimaryContainer)
    }
    private val cSecondaryContainer: Int by lazy {
        attrColor(com.google.android.material.R.attr.colorSecondaryContainer, R.color.md_secondaryContainer)
    }
    private val cOnSecondaryContainer: Int by lazy {
        attrColor(com.google.android.material.R.attr.colorOnSecondaryContainer, R.color.md_onSecondaryContainer)
    }
    private val cSurface: Int by lazy {
        attrColor(com.google.android.material.R.attr.colorSurface, R.color.md_surface)
    }
    private val cSurfaceLow: Int by lazy {
        attrColor(com.google.android.material.R.attr.colorSurfaceContainerLow, R.color.md_surfaceContainerLow)
    }
    private val cSurfaceContainer: Int by lazy {
        attrColor(com.google.android.material.R.attr.colorSurfaceContainer, R.color.md_surfaceContainer)
    }
    private val cSurfaceHigh: Int by lazy {
        attrColor(com.google.android.material.R.attr.colorSurfaceContainerHigh, R.color.md_surfaceContainerHigh)
    }
    private val cSurfaceHighest: Int by lazy {
        attrColor(com.google.android.material.R.attr.colorSurfaceContainerHighest, R.color.md_surfaceContainerHighest)
    }
    private val cOnSurface: Int by lazy {
        attrColor(com.google.android.material.R.attr.colorOnSurface, R.color.md_onSurface)
    }
    private val cOnSurfaceVariant: Int by lazy {
        attrColor(com.google.android.material.R.attr.colorOnSurfaceVariant, R.color.md_onSurfaceVariant)
    }
    private val cOutlineVariant: Int by lazy {
        attrColor(com.google.android.material.R.attr.colorOutlineVariant, R.color.md_outlineVariant)
    }
    private val cError: Int by lazy {
        attrColor(androidx.appcompat.R.attr.colorError, R.color.md_error)
    }
    private val cOnError: Int by lazy {
        attrColor(com.google.android.material.R.attr.colorOnError, R.color.md_onError)
    }
    private val cErrorContainer: Int by lazy {
        attrColor(com.google.android.material.R.attr.colorErrorContainer, R.color.md_errorContainer)
    }
    private val cOnErrorContainer: Int by lazy {
        attrColor(com.google.android.material.R.attr.colorOnErrorContainer, R.color.md_onErrorContainer)
    }
    private val cSuccess: Int by lazy { getColor(R.color.success) }
    private val cSuccessContainer: Int by lazy { getColor(R.color.success_container) }
    private val cWarn: Int by lazy { getColor(R.color.warn) }
    private val cWarnContainer: Int by lazy { getColor(R.color.warn_container) }

    override fun onCreate(savedInstanceState: Bundle?) {
        DynamicColors.applyToActivityIfAvailable(this)
        super.onCreate(savedInstanceState)

        window.statusBarColor = cSurface
        window.navigationBarColor = cSurface

        val pad = dp(16)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(cSurface)
            setPadding(pad, dp(10), pad, dp(10))
        }
        applySystemBarPadding(root, baseLeft = pad, baseTop = dp(8), baseRight = pad, baseBottom = dp(10))

        addBtn = MaterialButton(this).apply {
            text = "Add videos"
            setOnClickListener {
                @Suppress("DEPRECATION")
                startActivityForResult(
                    Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "video/*"
                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    }, REQ_PICK_VIDEOS
                )
            }
        }
        startBtn = MaterialButton(this).apply {
            text = "Start queue"
            setOnClickListener { onStartStop() }
        }
        clearBtn = MaterialButton(this).apply {
            text = "Clear queue"
            setOnClickListener {
                ConvertManager.queue.forEach { it.closeFd() }
                ConvertManager.queue.clear()
                ConvertManager.log("")
                refreshAll()
            }
        }
        permBtn = MaterialButton(this).apply {
            text = "Grant all-files access"
            setOnClickListener { requestAllFilesAccess() }
        }
        summaryView = TextView(this).apply {
            textSize = T_SUB
            setTextColor(cOnSurfaceVariant)
        }
        queueList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(2), 0, dp(8))
        }
        logView = TextView(this).apply {
            textSize = 11.5f
            typeface = fontMono
            letterSpacing = -0.02f
            setTextColor(cOnSurfaceVariant)
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        val logCard = MaterialCardView(this).apply {
            radius = dp(16).toFloat()
            setCardBackgroundColor(cSurfaceContainer)
            strokeWidth = 0
            cardElevation = 0f
            addView(logView, lp())
        }

        // ---- Header: Title + M3 tonal circular Help icon button ----
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(TextView(this).apply {
            text = "To 3GP"
            textSize = T_APP_TITLE
            typeface = fontBold
            letterSpacing = -0.01f
            setTextColor(cOnSurface)
        })
        titles.addView(TextView(this).apply {
            text = "Videos for old phones"
            textSize = T_SUB
            setTextColor(cOnSurfaceVariant)
        })
        header.addView(titles, lp(w = 0, weight = 1f))

        val helpBtn = MaterialButton(this).apply {
            text = ""
            contentDescription = "Help"
            setOnClickListener { showHelp() }
        }
        styleIconOnlyButton(helpBtn, R.drawable.ic_help, tonal = true)
        header.addView(helpBtn, lp(w = dp(42), h = dp(42)))
        root.addView(header)

        // ---- Top bar: Pill action buttons + M3 grouped settings rows ----
        styleM3Button(addBtn, kind = 0, iconRes = R.drawable.ic_add_video)
        styleM3Button(startBtn, kind = 1, iconRes = R.drawable.ic_play)
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(addBtn, lp(w = 0, weight = 1f, end = 8))
        actions.addView(startBtn, lp(w = 0, weight = 1f))
        root.addView(actions, lp(top = 12))

        val pRow = buildSettingRow("Quality preset", R.drawable.ic_tune, isTop = true) { showPresetSheet() }
        presetRow = pRow.first
        presetValueView = pRow.second
        presetSubView = pRow.third

        val mRow = buildSettingRow("Processing mode", R.drawable.ic_speed, isTop = false) { showProcessingModeSheet() }
        modeRow = mRow.first
        modeValueView = mRow.second
        modeSubView = mRow.third

        root.addView(presetRow, lp(top = 10))
        root.addView(modeRow, lp(top = 3))

        styleM3Button(permBtn, kind = 1)
        root.addView(permBtn, lp(top = 8))

        // ---- Divider separating top bar from queue area ----
        root.addView(makeDivider(0.9f), lp(h = dp(1), top = 12, bottom = 6))

        // ---- Queue header: summary + Clear queue ----
        styleCardAction(clearBtn, kind = 2)
        clearBtn.setPadding(dp(8), 0, dp(4), 0)
        val sumRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        sumRow.addView(summaryView, lp(w = 0, weight = 1f))
        sumRow.addView(clearBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
        root.addView(sumRow, lp(bottom = 2))

        root.addView(
            ScrollView(this).apply {
                isVerticalScrollBarEnabled = false
                addView(queueList)
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )
        root.addView(logCard, lp(top = 8))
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

    /** M3 grouped setting row with leading tonal icon badge, value, chevron, and technical subtitle. */
    private fun buildSettingRow(
        label: String,
        iconRes: Int,
        isTop: Boolean,
        onClick: () -> Unit
    ): Triple<MaterialCardView, TextView, TextView> {
        val outerR = dp(18).toFloat()
        val innerR = dp(5).toFloat()
        val shapeModel = ShapeAppearanceModel.builder()
            .setTopLeftCorner(CornerFamily.ROUNDED, if (isTop) outerR else innerR)
            .setTopRightCorner(CornerFamily.ROUNDED, if (isTop) outerR else innerR)
            .setBottomLeftCorner(CornerFamily.ROUNDED, if (isTop) innerR else outerR)
            .setBottomRightCorner(CornerFamily.ROUNDED, if (isTop) innerR else outerR)
            .build()

        val card = MaterialCardView(this).apply {
            shapeAppearanceModel = shapeModel
            setCardBackgroundColor(cSurfaceLow)
            strokeColor = cOutlineVariant
            strokeWidth = dp(1)
            cardElevation = 0f
            rippleColor = ColorStateList.valueOf((cPrimary and 0x00FFFFFF) or 0x22000000)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(10), dp(10))
        }

        val topLine = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        // Compact leading icon
        val iconBadge = ImageView(this).apply {
            setImageResource(iconRes)
            imageTintList = ColorStateList.valueOf(cOnSecondaryContainer)
            background = shape(cSecondaryContainer, 10)
            setPadding(dp(6), dp(6), dp(6), dp(6))
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        topLine.addView(iconBadge, lp(w = dp(30), h = dp(30), end = 10))

        val labelView = TextView(this).apply {
            text = label
            textSize = T_BODY
            typeface = fontMedium
            setTextColor(cOnSurface)
        }
        val valueView = TextView(this).apply {
            textSize = T_BODY
            typeface = fontBold
            setTextColor(cPrimary)
        }
        val chevron = ImageView(this).apply {
            setImageResource(R.drawable.ic_chevron_right)
            imageTintList = ColorStateList.valueOf(cOnSurfaceVariant)
        }
        topLine.addView(labelView, lp(w = 0, weight = 1f))
        topLine.addView(valueView, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, start = 8))
        topLine.addView(chevron, lp(w = dp(20), h = dp(20), start = 2))

        val subView = TextView(this).apply {
            styleTechText(this, sizeSp = T_TECH, singleLine = false)
            setTextColor(cOnSurfaceVariant)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        inner.addView(topLine, lp())
        inner.addView(subView, lp(top = 4, start = 40, end = 4))
        card.addView(inner, lp())
        return Triple(card, valueView, subView)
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
    @Suppress("DEPRECATION")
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

        // Read size, duration and path in the background, refreshing as each completes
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

    // ---------- UI state updates ----------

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
            styleM3Button(addBtn, kind = 1, iconRes = R.drawable.ic_add_video)
            addBtn.alpha = 1f
            startBtn.text = "Stop all"
            styleM3Button(startBtn, kind = 3, iconRes = R.drawable.ic_stop)
            startBtn.alpha = 1f
        } else if (hasPending) {
            styleM3Button(addBtn, kind = 1, iconRes = R.drawable.ic_add_video)
            addBtn.alpha = 1f
            startBtn.text = "Start queue"
            styleM3Button(startBtn, kind = 0, iconRes = R.drawable.ic_play)
            startBtn.alpha = 1f
        } else {
            styleM3Button(addBtn, kind = 0, iconRes = R.drawable.ic_add_video)
            addBtn.alpha = 1f
            startBtn.text = "Start queue"
            styleM3Button(startBtn, kind = 4, iconRes = R.drawable.ic_play)
            startBtn.alpha = 0.72f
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

    // ---------- Material 3 styling helpers ----------

    private val fontRegular: Typeface by lazy {
        ResourcesCompat.getFont(this, R.font.plus_jakarta_sans_regular) ?: Typeface.DEFAULT
    }
    private val fontMedium: Typeface by lazy {
        ResourcesCompat.getFont(this, R.font.plus_jakarta_sans_medium) ?: Typeface.DEFAULT
    }
    private val fontBold: Typeface by lazy {
        ResourcesCompat.getFont(this, R.font.plus_jakarta_sans_bold) ?: Typeface.DEFAULT_BOLD
    }
    private val fontMono: Typeface by lazy {
        ResourcesCompat.getFont(this, R.font.jetbrains_mono_regular) ?: Typeface.MONOSPACE
    }
    private val fontMonoMedium: Typeface by lazy {
        ResourcesCompat.getFont(this, R.font.jetbrains_mono_medium) ?: Typeface.MONOSPACE
    }

    /** Compact tabular technical line using Plus Jakarta Sans (tnum) so multi-field specs stay on 1 line. */
    private fun styleTechText(tv: TextView, sizeSp: Float = T_TECH, singleLine: Boolean = true) {
        tv.textSize = sizeSp
        tv.typeface = fontRegular
        tv.fontFeatureSettings = "tnum"
        tv.letterSpacing = -0.01f
        if (singleLine) {
            tv.maxLines = 1
            tv.ellipsize = TextUtils.TruncateAt.END
        }
    }

    /** Crisp fixed-width technical value using JetBrains Mono (chips, File info values, progress %). */
    private fun styleMonoValue(
        tv: TextView,
        sizeSp: Float = 11.5f,
        medium: Boolean = false,
        singleLine: Boolean = true
    ) {
        tv.textSize = sizeSp
        tv.typeface = if (medium) fontMonoMedium else fontMono
        tv.letterSpacing = -0.02f
        if (singleLine) {
            tv.maxLines = 1
            tv.ellipsize = TextUtils.TruncateAt.END
        }
    }

    /** Renders a technical spec line with subtly dimmed middle-dot separators. */
    private fun formatTechLine(raw: String): CharSequence {
        val sb = SpannableStringBuilder(raw)
        val dimDot = (cOnSurfaceVariant and 0x00FFFFFF) or 0x73000000
        var i = raw.indexOf('·')
        while (i >= 0) {
            sb.setSpan(ForegroundColorSpan(dimDot), i, i + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            i = raw.indexOf('·', i + 1)
        }
        return sb
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun shape(fill: Int, radiusDp: Int, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radiusDp).toFloat()
            if (stroke != null) setStroke(dp(1), stroke)
        }

    private fun topRoundedShape(fill: Int, radiusDp: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            val r = dp(radiusDp).toFloat()
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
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

    /**
     * Styles a Material 3 pill button.
     * kind: 0 = Filled Primary, 1 = Filled Tonal, 2 = Text, 3 = Filled Error, 4 = Surface Muted.
     */
    private fun styleM3Button(b: MaterialButton, kind: Int, iconRes: Int = 0) {
        val fill = when (kind) {
            0 -> cPrimary
            1 -> cSecondaryContainer
            3 -> cError
            4 -> cSurfaceHigh
            else -> Color.TRANSPARENT
        }
        val fg = when (kind) {
            0 -> cOnPrimary
            1 -> cOnSecondaryContainer
            3 -> cOnError
            4 -> cOnSurfaceVariant
            else -> cPrimary
        }
        b.backgroundTintList = ColorStateList.valueOf(fill)
        b.setTextColor(fg)
        b.rippleColor = ColorStateList.valueOf((fg and 0x00FFFFFF) or 0x26000000)
        b.strokeWidth = 0
        b.cornerRadius = dp(24)
        b.textSize = if (kind == 2) T_BODY else T_ITEM
        b.typeface = fontMedium
        b.isAllCaps = false
        b.letterSpacing = 0.01f
        b.insetTop = 0
        b.insetBottom = 0
        b.elevation = 0f
        b.stateListAnimator = null
        b.minHeight = dp(46)
        b.minimumHeight = dp(46)
        b.minWidth = dp(48)
        b.minimumWidth = dp(48)
        b.setPadding(dp(18), 0, dp(18), 0)
        if (iconRes != 0) {
            b.setIconResource(iconRes)
            b.iconTint = ColorStateList.valueOf(fg)
            b.iconSize = dp(18)
            b.iconPadding = dp(8)
            b.iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
        } else {
            b.icon = null
        }
    }

    /** Circular Material 3 icon-only button (e.g. Help `?` or Close `✕`). */
    private fun styleIconOnlyButton(b: MaterialButton, iconRes: Int, tonal: Boolean) {
        val fill = if (tonal) cSecondaryContainer else Color.TRANSPARENT
        val fg = if (tonal) cOnSecondaryContainer else cOnSurfaceVariant
        b.text = ""
        b.backgroundTintList = ColorStateList.valueOf(fill)
        b.rippleColor = ColorStateList.valueOf((fg and 0x00FFFFFF) or 0x26000000)
        b.strokeWidth = 0
        b.cornerRadius = dp(24)
        b.insetTop = 0
        b.insetBottom = 0
        b.elevation = 0f
        b.stateListAnimator = null
        b.minWidth = 0
        b.minimumWidth = 0
        b.minHeight = 0
        b.minimumHeight = 0
        b.setPadding(0, 0, 0, 0)
        b.setIconResource(iconRes)
        b.iconTint = ColorStateList.valueOf(fg)
        b.iconSize = dp(20)
        b.iconPadding = 0
        b.iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
    }

    /** Compact Material 3 pill/text button for card action bars. */
    private fun styleCardAction(b: MaterialButton, kind: Int, iconRes: Int = 0) {
        val fill = when (kind) {
            1 -> cSecondaryContainer
            3 -> cErrorContainer
            else -> Color.TRANSPARENT
        }
        val fg = when (kind) {
            1 -> cOnSecondaryContainer
            3 -> cOnErrorContainer
            else -> cPrimary
        }
        b.backgroundTintList = ColorStateList.valueOf(fill)
        b.setTextColor(fg)
        b.rippleColor = ColorStateList.valueOf((fg and 0x00FFFFFF) or 0x26000000)
        b.strokeWidth = 0
        b.cornerRadius = dp(18)
        b.textSize = T_SUB
        b.typeface = fontMedium
        b.isAllCaps = false
        b.letterSpacing = 0.01f
        b.insetTop = 0
        b.insetBottom = 0
        b.elevation = 0f
        b.stateListAnimator = null
        b.minHeight = dp(36)
        b.minimumHeight = dp(36)
        b.minWidth = 0
        b.minimumWidth = 0
        b.setPadding(dp(12), 0, dp(14), 0)
        if (iconRes != 0) {
            b.setIconResource(iconRes)
            b.iconTint = ColorStateList.valueOf(fg)
            b.iconSize = dp(16)
            b.iconPadding = dp(6)
            b.iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
        } else {
            b.icon = null
            b.setPadding(dp(12), 0, dp(12), 0)
        }
    }

    private fun setViewEnabled(v: View, enabled: Boolean) {
        v.isEnabled = enabled
        v.isClickable = enabled
        v.alpha = if (enabled) 1f else 0.42f
    }

    private fun makeDivider(alphaVal: Float = 0.7f): View = View(this).apply {
        setBackgroundColor(cOutlineVariant)
        alpha = alphaVal
    }

    private fun makeRadioButton(checked: Boolean, enabled: Boolean = true): MaterialRadioButton =
        MaterialRadioButton(this).apply {
            isChecked = checked
            isEnabled = enabled
            isClickable = false
            isFocusable = false
            buttonTintList = ColorStateList(
                arrayOf(
                    intArrayOf(android.R.attr.state_checked),
                    intArrayOf()
                ),
                intArrayOf(cPrimary, cOnSurfaceVariant)
            )
            if (!enabled) alpha = 0.38f
        }

    /** Creates an M3 dialog (28dp rounded corners, colorSurfaceContainerHigh). */
    private fun createM3Dialog(title: String): Pair<Dialog, LinearLayout> {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = shape(cSurfaceHigh, 28)
            setPadding(dp(20), dp(22), dp(20), dp(18))
        }
        container.addView(TextView(this).apply {
            text = title
            textSize = T_DIALOG
            typeface = fontMedium
            setTextColor(cOnSurface)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }, lp(bottom = 14, start = 4, end = 4))
        dialog.setContentView(container)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        trackDialog(dialog)
        return dialog to container
    }

    private fun showSizedDialog(dialog: Dialog) {
        dialog.show()
        val maxW = minOf((resources.displayMetrics.widthPixels * 0.92f).toInt(), dp(440))
        dialog.window?.setLayout(maxW, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    /** Creates an M3 modal BottomSheetDialog with 28dp top corners and centered drag handle. */
    private fun createM3BottomSheet(title: String): Pair<BottomSheetDialog, LinearLayout> {
        val dialog = BottomSheetDialog(this)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = topRoundedShape(cSurfaceLow, 28)
            setPadding(dp(16), dp(12), dp(16), dp(18))
        }
        // Signature M3 32dp x 4dp drag handle
        val handle = View(this).apply {
            background = shape(cOnSurfaceVariant, 2)
            alpha = 0.4f
        }
        container.addView(
            handle,
            LinearLayout.LayoutParams(dp(32), dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(14)
            }
        )
        container.addView(TextView(this).apply {
            text = title
            textSize = T_DIALOG
            typeface = fontMedium
            setTextColor(cOnSurface)
        }, lp(bottom = 12, start = 8, end = 8))

        dialog.setContentView(container)
        dialog.setOnShowListener {
            val sheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            sheet?.setBackgroundColor(Color.TRANSPARENT)
            dialog.behavior.skipCollapsed = true
            dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        }
        trackDialog(dialog)
        return dialog to container
    }

    private fun statusChipColors(status: String): Pair<Int, Int> = when (status) {
        "converting" -> cPrimaryContainer to cOnPrimaryContainer
        "done" -> cSuccessContainer to cSuccess
        "failed" -> cErrorContainer to cOnErrorContainer
        "stopped", "skipped" -> cWarnContainer to cWarn
        else -> cSurfaceHighest to cOnSurfaceVariant
    }

    private fun statusText(status: String): String = status.replaceFirstChar { it.uppercase() }

    // ---------- Queue rendering ----------

    private fun renderQueue() {
        queueList.removeAllViews()
        rows.clear()
        val queue = ConvertManager.queue
        if (queue.isEmpty()) {
            queueList.addView(TextView(this).apply {
                text = "Queue is empty.\nTap \"Add videos\" to begin."
                gravity = Gravity.CENTER
                textSize = T_BODY
                setTextColor(cOnSurfaceVariant)
                setPadding(0, dp(28), 0, dp(28))
            })
            return
        }
        val running = ConvertManager.running

        queue.forEachIndexed { i, item ->
            val card = MaterialCardView(this).apply {
                radius = dp(18).toFloat()
                setCardBackgroundColor(cSurfaceLow)
                strokeColor = cOutlineVariant
                strokeWidth = dp(1)
                cardElevation = 0f
            }
            val inner = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(10))
            }

            // ---- Zone 1: Header (filename + M3 pill status chip) ----
            val titleRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            titleRow.addView(TextView(this).apply {
                text = "${i + 1}. ${item.name}"
                textSize = T_ITEM
                typeface = fontMedium
                setTextColor(cOnSurface)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }, lp(w = 0, weight = 1f))

            val (chipBg, chipFg) = statusChipColors(item.status)
            titleRow.addView(TextView(this).apply {
                text = statusText(item.status)
                textSize = T_BADGE
                typeface = fontBold
                setTextColor(chipFg)
                background = shape(chipBg, 999)
                setPadding(dp(10), dp(4), dp(10), dp(4))
            }, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, start = 10))
            inner.addView(titleRow)

            // ---- Zone 2: Technical metadata strip ----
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
                            sb.setSpan(ForegroundColorSpan(cError), idx, idx + 9, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            sb.setSpan(TypefaceSpan(fontBold), idx, idx + 9, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        }
                    } else if (large) {
                        val idx = rawInfo.lastIndexOf("Large")
                        if (idx >= 0) {
                            sb.setSpan(ForegroundColorSpan(cWarn), idx, idx + 5, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            sb.setSpan(TypefaceSpan(fontBold), idx, idx + 5, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        }
                    }
                }
                inner.addView(TextView(this).apply {
                    text = sb
                    styleTechText(this, sizeSp = T_TECH, singleLine = true)
                    setTextColor(cOnSurfaceVariant)
                }, lp(top = 4))
            }

            // Custom overrides / audio track summary (only shown when customized)
            val customLine = customOverrideSummary(item)
            if (customLine != null) {
                inner.addView(TextView(this).apply {
                    text = formatTechLine(customLine)
                    styleTechText(this, sizeSp = T_TECH, singleLine = false)
                    setTextColor(cPrimary)
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                }, lp(top = 3))
            }

            // ---- Conditional strip: M3 LinearProgressIndicator (only while converting) ----
            if (item.status == "converting") {
                val progRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val bar = LinearProgressIndicator(this).apply {
                    max = 100
                    progress = item.progress
                    trackThickness = dp(6)
                    trackCornerRadius = dp(4)
                    setIndicatorColor(cPrimary)
                    trackColor = cSurfaceHighest
                }
                val pct = TextView(this).apply {
                    text = "${item.progress}%"
                    styleMonoValue(this, sizeSp = 11.5f, medium = true, singleLine = true)
                    setTextColor(cOnSurfaceVariant)
                    minWidth = dp(40)
                    gravity = Gravity.END
                }
                progRow.addView(bar, lp(w = 0, weight = 1f))
                progRow.addView(pct, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, start = 8))
                inner.addView(progRow, lp(top = 8))
                rows[item] = Pair(bar, pct)
            }

            if (item.status == "failed" && item.error != null) {
                inner.addView(TextView(this).apply {
                    text = item.error
                    textSize = T_SUB
                    setTextColor(cError)
                }, lp(top = 5))
            } else if (item.status == "skipped" || tooLarge) {
                inner.addView(TextView(this).apply {
                    text = item.error ?: ConvertManager.TOO_LARGE_REASON
                    textSize = T_SUB
                    setTextColor(cWarn)
                }, lp(top = 4))
            } else if (item.status == "stopped" && item.error != null) {
                inner.addView(TextView(this).apply {
                    text = item.error
                    textSize = T_SUB
                    setTextColor(cWarn)
                }, lp(top = 4))
            }

            // ---- Zone 3: Unified bottom action bar ----
            inner.addView(makeDivider(0.55f), lp(h = dp(1), top = 10, bottom = 8))

            val actionBar = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val infoBtn = MaterialButton(this).apply {
                text = "Info"
                setOnClickListener { showFileInfoDialog(item) }
            }
            styleCardAction(infoBtn, kind = 1, iconRes = R.drawable.ic_info)
            actionBar.addView(infoBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))

            if (item.status !in listOf("converting", "done", "skipped") && !tooLarge) {
                val cfgBtn = MaterialButton(this).apply {
                    text = "Config"
                    setOnClickListener { showCustomDialog(item) }
                }
                styleCardAction(cfgBtn, kind = 1, iconRes = R.drawable.ic_tune)
                actionBar.addView(cfgBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, start = 8))
            }

            actionBar.addView(View(this), lp(w = 0, h = 1, weight = 1f))

            val rightLabel = when {
                item.status == "converting" -> "Stop"
                running && item.status == "waiting" -> "Skip"
                !running -> "Remove"
                else -> null
            }
            if (rightLabel != null) {
                val rightBtn = MaterialButton(this).apply {
                    text = rightLabel
                    setOnClickListener { onItemButton(item) }
                }
                if (item.status == "converting") {
                    styleCardAction(rightBtn, kind = 3, iconRes = R.drawable.ic_stop)
                } else {
                    styleCardAction(rightBtn, kind = 2)
                }
                actionBar.addView(rightBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, start = 8))
            }

            inner.addView(actionBar, lp())
            card.addView(inner, lp())
            queueList.addView(card, lp(top = if (i == 0) 4 else 8))
        }
    }

    // ---------- Quality preset & Processing mode M3 bottom sheets ----------

    private fun buildSheetOptionRow(
        title: String,
        isDefault: Boolean,
        techLine: String?,
        descLine: String?,
        checked: Boolean,
        onClick: () -> Unit
    ): LinearLayout {
        val selFill = if (checked) cSecondaryContainer else Color.TRANSPARENT
        val ripple = ColorStateList.valueOf((cPrimary and 0x00FFFFFF) or 0x22000000)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = RippleDrawable(ripple, shape(selFill, 16), null)
            setPadding(dp(8), dp(11), dp(12), dp(11))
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
            typeface = fontMedium
            setTextColor(if (checked) cOnSecondaryContainer else cOnSurface)
        }, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
        if (isDefault) {
            titleRow.addView(TextView(this).apply {
                text = "DEFAULT"
                textSize = T_PILL
                typeface = fontBold
                letterSpacing = 0.05f
                setTextColor(cOnPrimaryContainer)
                background = shape(cPrimaryContainer, 999)
                setPadding(dp(7), dp(2), dp(7), dp(2))
            }, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, start = 8))
        }
        col.addView(titleRow)

        if (techLine != null) {
            col.addView(TextView(this).apply {
                text = formatTechLine(techLine)
                styleTechText(this, sizeSp = T_TECH, singleLine = true)
                setTextColor(cOnSurfaceVariant)
            }, lp(top = 2))
        }
        if (descLine != null) {
            col.addView(TextView(this).apply {
                text = descLine
                textSize = T_BODY
                setTextColor(if (checked) cOnSecondaryContainer else cOnSurface)
                alpha = 0.82f
            }, lp(top = 3))
        }
        row.addView(col, lp(w = 0, weight = 1f))
        return row
    }

    private fun showPresetSheet() {
        val cur = Presets.current(this)
        val (dialog, container) = createM3BottomSheet("Quality preset")

        val selIdx = if (cur.id == "custom") Presets.all.size else Presets.all.indexOfFirst { it.id == cur.id }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        Presets.all.forEachIndexed { idx, preset ->
            if (idx > 0 && idx != selIdx && idx - 1 != selIdx) {
                list.addView(makeDivider(0.45f), lp(h = dp(1), top = 2, bottom = 2, start = 8, end = 8))
            }
            list.addView(
                buildSheetOptionRow(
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
            list.addView(makeDivider(0.45f), lp(h = dp(1), top = 2, bottom = 2, start = 8, end = 8))
        }
        list.addView(
            buildSheetOptionRow(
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
        container.addView(
            scroll,
            lp(w = LinearLayout.LayoutParams.MATCH_PARENT, h = LinearLayout.LayoutParams.WRAP_CONTENT, weight = 1f)
        )

        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        val cancelBtn = MaterialButton(this).apply {
            text = "Cancel"
            setOnClickListener { dialog.dismiss() }
        }
        styleM3Button(cancelBtn, kind = 2)
        footer.addView(cancelBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
        container.addView(footer, lp(top = 8))

        dialog.show()
    }

    private fun showProcessingModeSheet() {
        val cur = ProcessingModes.current(this)
        val (dialog, container) = createM3BottomSheet("Processing mode")

        val selIdx = ProcessingModes.all.indexOfFirst { it.id == cur.id }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        ProcessingModes.all.forEachIndexed { idx, mode ->
            if (idx > 0 && idx != selIdx && idx - 1 != selIdx) {
                list.addView(makeDivider(0.45f), lp(h = dp(1), top = 2, bottom = 2, start = 8, end = 8))
            }
            list.addView(
                buildSheetOptionRow(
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
        container.addView(
            scroll,
            lp(w = LinearLayout.LayoutParams.MATCH_PARENT, h = LinearLayout.LayoutParams.WRAP_CONTENT, weight = 1f)
        )

        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        val cancelBtn = MaterialButton(this).apply {
            text = "Cancel"
            setOnClickListener { dialog.dismiss() }
        }
        styleM3Button(cancelBtn, kind = 2)
        footer.addView(cancelBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
        container.addView(footer, lp(top = 8))

        dialog.show()
    }

    // ---------- Full-screen Material 3 Help dialog ----------

    private fun showHelp() {
        val dialog = Dialog(this, R.style.AppTheme)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        trackDialog(dialog)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(cSurface)
        }
        applySystemBarPadding(root)

        // Pinned top bar: "Help" + close icon button
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(12), dp(12), dp(12))
        }
        topBar.addView(TextView(this).apply {
            text = "Help"
            textSize = T_DIALOG
            typeface = fontMedium
            setTextColor(cOnSurface)
        }, lp(w = 0, weight = 1f))
        val topClose = MaterialButton(this).apply {
            contentDescription = "Close"
            setOnClickListener { dialog.dismiss() }
        }
        styleIconOnlyButton(topClose, R.drawable.ic_close, tonal = false)
        topBar.addView(topClose, lp(w = dp(42), h = dp(42)))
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
                background = shape(cPrimary, 2)
            }
            secRow.addView(bar, lp(w = dp(3), h = LinearLayout.LayoutParams.MATCH_PARENT, end = 12))

            val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

            // Small-caps accent header
            body.addView(TextView(this).apply {
                text = sec.title
                textSize = T_BADGE
                typeface = fontBold
                letterSpacing = 0.08f
                fontFeatureSettings = "smcp"
                setTextColor(cPrimary)
            })

            if (sec.intro != null) {
                body.addView(TextView(this).apply {
                    text = sec.intro
                    textSize = T_BODY
                    setTextColor(cOnSurfaceVariant)
                    setLineSpacing(dp(2).toFloat(), 1.18f)
                }, lp(top = 6))
            }

            sec.items.forEach { item ->
                val sb = SpannableStringBuilder()
                val prefix = "${item.name}: "
                sb.append(prefix)
                sb.setSpan(TypefaceSpan(fontBold), 0, prefix.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(ForegroundColorSpan(cOnSurface), 0, prefix.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                val descStart = sb.length
                sb.append(item.desc)
                sb.setSpan(ForegroundColorSpan(cOnSurfaceVariant), descStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)

                body.addView(TextView(this).apply {
                    text = sb
                    textSize = T_BODY
                    setLineSpacing(dp(2).toFloat(), 1.18f)
                }, lp(top = 6))
            }

            secRow.addView(body, lp(w = 0, weight = 1f))
            content.addView(secRow, lp())
        }

        val scroll = ScrollView(this).apply { addView(content) }
        root.addView(scroll, lp(w = LinearLayout.LayoutParams.MATCH_PARENT, h = 0, weight = 1f))

        // Pinned bottom bar with pill [Close]
        root.addView(makeDivider(0.8f), lp(h = dp(1)))
        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(dp(18), dp(12), dp(18), dp(14))
        }
        val closeBtn = MaterialButton(this).apply {
            text = "Close"
            setOnClickListener { dialog.dismiss() }
        }
        styleM3Button(closeBtn, kind = 1)
        bottomBar.addView(closeBtn, lp(w = LinearLayout.LayoutParams.MATCH_PARENT))
        root.addView(bottomBar, lp())

        dialog.setContentView(root)
        dialog.window?.statusBarColor = cSurface
        dialog.window?.navigationBarColor = cSurface
        dialog.show()
        dialog.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    }

    // ---------- File Info dialog (lazy metadata + Source | Output toggle) ----------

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

    /** Lazy diagnostic metadata dialog with M3 [ Source | Output ] segmented toggle after conversion. */
    private fun showFileInfoDialog(item: Item) {
        val isDone = item.status == "done"
        var showingOutput = isDone // Default to converted 3GP output once done
        var currentInfo: ConvertManager.MediaInfo? = null
        var loadToken = 0

        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = shape(cSurfaceHigh, 28)
            setPadding(dp(20), dp(22), dp(20), dp(18))
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        headerRow.addView(TextView(this).apply {
            text = "File info"
            textSize = T_DIALOG
            typeface = fontMedium
            setTextColor(cOnSurface)
        }, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))

        if (!isDone) {
            headerRow.addView(TextView(this).apply {
                text = "SOURCE"
                textSize = T_PILL
                typeface = fontBold
                letterSpacing = 0.05f
                setTextColor(cOnPrimaryContainer)
                background = shape(cPrimaryContainer, 999)
                setPadding(dp(8), dp(2), dp(8), dp(2))
            }, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, start = 8))
        }
        container.addView(headerRow, lp(start = 4, end = 4))

        container.addView(TextView(this).apply {
            text = item.name
            textSize = T_SUB
            setTextColor(cOnSurfaceVariant)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }, lp(top = 2, bottom = 12, start = 4, end = 4))

        // M3 Segmented pill toggle: [ Source | Output ] (shown only after conversion)
        var srcTabBtn: TextView? = null
        var outTabBtn: TextView? = null
        var loadAndRender: () -> Unit = {}

        fun styleToggleTabs() {
            val sBtn = srcTabBtn ?: return
            val oBtn = outTabBtn ?: return
            fun applyTab(tv: TextView, active: Boolean) {
                tv.setTextColor(if (active) cOnPrimary else cOnSurfaceVariant)
                tv.typeface = if (active) fontBold else fontRegular
                tv.background = if (active) shape(cPrimary, 999) else null
            }
            applyTab(sBtn, !showingOutput)
            applyTab(oBtn, showingOutput)
        }

        if (isDone) {
            val toggleWrap = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                background = shape(cSurfaceLow, 999, cOutlineVariant)
                setPadding(dp(3), dp(3), dp(3), dp(3))
            }
            srcTabBtn = TextView(this).apply {
                text = "Source"
                textSize = T_BODY
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(8), dp(8), dp(8))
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
                setPadding(dp(8), dp(8), dp(8), dp(8))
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
            container.addView(toggleWrap, lp(bottom = 12, start = 2, end = 2))
            styleToggleTabs()
        }

        val bodyBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(2), 0, dp(2), 0)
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
        val copyBtn = MaterialButton(this).apply {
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
        styleM3Button(copyBtn, kind = 2, iconRes = R.drawable.ic_copy)
        setViewEnabled(copyBtn, false)
        footer.addView(copyBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))

        footer.addView(View(this), lp(w = 0, h = 1, weight = 1f))

        val closeBtn = MaterialButton(this).apply {
            text = "Close"
            setOnClickListener { dialog.dismiss() }
        }
        styleM3Button(closeBtn, kind = 1)
        footer.addView(closeBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
        container.addView(footer, lp(top = 14))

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
                View(this).apply { background = shape(cPrimary, 2) },
                lp(w = dp(3), h = dp(12), end = 8)
            )
            hdr.addView(TextView(this).apply {
                text = title
                textSize = T_BADGE
                typeface = fontBold
                letterSpacing = 0.08f
                fontFeatureSettings = "smcp"
                setTextColor(cPrimary)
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
                setTextColor(cOnSurfaceVariant)
            }, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, end = 12))
            row.addView(TextView(this).apply {
                text = formatTechLine(value)
                styleMonoValue(this, sizeSp = 11.5f, medium = false, singleLine = singleLineVal)
                setTextColor(cOnSurface)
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
                    setTextColor(cOnSurfaceVariant)
                    setPadding(dp(4), dp(12), dp(4), dp(12))
                })
                return
            }

            addInfoSection("FILE", first = true)
            addInfoRow("Container", info.container)
            if (info.sizeBytes > 0) addInfoRow("Size", ConvertManager.fmtSize(info.sizeBytes))
            if (info.durationMs > 0) addInfoRow("Duration", ConvertManager.fmtDuration(info.durationMs))
            addInfoRow("Overall bitrate", info.overallBitrate)
            addInfoRow("Path", info.displayPath, singleLineVal = false)

            val v = info.video
            addInfoSection("VIDEO", first = false)
            if (v == null) {
                bodyBox.addView(TextView(this).apply {
                    text = "No video stream found"
                    textSize = T_SUB
                    setTextColor(cOnSurfaceVariant)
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

            addInfoSection("AUDIO", first = false)
            if (info.audioStreams.isEmpty()) {
                bodyBox.addView(TextView(this).apply {
                    text = "No audio streams"
                    textSize = T_SUB
                    setTextColor(cOnSurfaceVariant)
                    setPadding(dp(2), dp(2), dp(2), dp(2))
                })
            } else {
                info.audioStreams.forEachIndexed { idx, a ->
                    if (idx > 0) {
                        bodyBox.addView(makeDivider(0.4f), lp(h = dp(1), top = 5, bottom = 5))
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
                        typeface = fontBold
                        setTextColor(cOnSurface)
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
                            setTextColor(cOnSurfaceVariant)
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
                indeterminateTintList = ColorStateList.valueOf(cPrimary)
            }, lp(w = dp(22), h = dp(22), end = 10))
            box.addView(TextView(this).apply {
                text = "Reading metadata…"
                textSize = T_BODY
                setTextColor(cOnSurfaceVariant)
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

    // ---------- Custom settings & per-video Config ----------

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
        val (dialog, container) = createM3Dialog(title)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        options.forEachIndexed { idx, opt ->
            if (idx > 0 && idx != selectedIndex && idx - 1 != selectedIndex) {
                list.addView(makeDivider(0.4f), lp(h = dp(1), top = 1, bottom = 1, start = 6, end = 6))
            }
            val isSel = (idx == selectedIndex) && opt.enabled
            val selFill = if (isSel) cSecondaryContainer else Color.TRANSPARENT
            val ripple = ColorStateList.valueOf((cPrimary and 0x00FFFFFF) or 0x22000000)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = if (opt.enabled) RippleDrawable(ripple, shape(selFill, 14), null) else null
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
            row.addView(makeRadioButton(isSel, opt.enabled), lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, end = 8))
            val displayText = if (!opt.enabled && opt.disabledReason != null) {
                "${opt.label} (${opt.disabledReason})"
            } else {
                opt.label
            }
            row.addView(TextView(this).apply {
                text = displayText
                textSize = T_BODY
                typeface = if (isSel) fontBold else fontRegular
                setTextColor(if (opt.enabled) (if (isSel) cOnSecondaryContainer else cOnSurface) else cOnSurfaceVariant)
                alpha = if (opt.enabled) 1f else 0.42f
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }, lp(w = 0, weight = 1f))
            list.addView(row)
        }

        val scroll = ScrollView(this).apply { addView(list) }
        container.addView(
            scroll,
            lp(w = LinearLayout.LayoutParams.MATCH_PARENT, h = LinearLayout.LayoutParams.WRAP_CONTENT, weight = 1f)
        )

        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        val cancelBtn = MaterialButton(this).apply {
            text = "Cancel"
            setOnClickListener { dialog.dismiss() }
        }
        styleM3Button(cancelBtn, kind = 2)
        footer.addView(cancelBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
        container.addView(footer, lp(top = 10))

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

        val (dialog, container) = createM3Dialog(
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
                View(this).apply { background = shape(cPrimary, 2) },
                lp(w = dp(3), h = dp(12), end = 8)
            )
            hdr.addView(TextView(this).apply {
                text = title
                textSize = T_BADGE
                typeface = fontBold
                letterSpacing = 0.08f
                fontFeatureSettings = "smcp"
                setTextColor(cPrimary)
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
                setPadding(dp(2), dp(7), dp(2), dp(7))
            }
            row.addView(TextView(this).apply {
                text = label
                textSize = T_BODY
                setTextColor(cOnSurface)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }, lp(w = 0, weight = 1f, end = 10))

            val ripple = ColorStateList.valueOf((cPrimary and 0x00FFFFFF) or 0x26000000)
            val chip = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = RippleDrawable(ripple, shape(cSecondaryContainer, 12), null)
                setPadding(dp(11), dp(6), dp(6), dp(6))
                isClickable = true
                isFocusable = true
                setOnClickListener { onClick() }
            }
            val valView = TextView(this).apply {
                styleMonoValue(this, sizeSp = 11.5f, medium = true, singleLine = true)
                setTextColor(cOnSecondaryContainer)
                maxWidth = (resources.displayMetrics.widthPixels * 0.44f).toInt()
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            val dropIcon = ImageView(this).apply {
                setImageResource(R.drawable.ic_arrow_drop_down)
                imageTintList = ColorStateList.valueOf(cOnSecondaryContainer)
            }
            chip.addView(valView, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
            chip.addView(dropIcon, lp(w = dp(18), h = dp(18), start = 2))

            row.addView(chip, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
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
                        item.audioInfo[idx]
                    }
                    item.audioProbed -> "No audio"
                    else -> "Track ${audioTrack + 1}"
                }
            }
            vCodecVal.text = if (vCodec == "mpeg4") "MPEG-4" else "H.263"
            sizeVal.text = size.replace('x', '×')
            fpsVal.text = "$fps fps"
            vbrVal.text = "$vkbps kbps"
            aCodecVal.text = if (aCodec == "aac") "AAC-LC" else "AMR-NB"
            abrVal.text = "$abr kbps"
            srVal.text = "$sampleRate Hz"
            chVal.text = if (channels == 2) "Stereo" else "Mono"
        }
        refreshValues()

        val scroll = ScrollView(this).apply { addView(rowsBox) }
        container.addView(
            scroll,
            lp(w = LinearLayout.LayoutParams.MATCH_PARENT, h = LinearLayout.LayoutParams.WRAP_CONTENT, weight = 1f)
        )

        // Footer buttons: [Use default] (for per-video) | [Cancel] [Apply]
        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        if (item != null) {
            val defBtn = MaterialButton(this).apply {
                text = "Use default"
                setOnClickListener {
                    item.own = null
                    item.audioTrack = audioTrack
                    refreshAll()
                    dialog.dismiss()
                }
            }
            styleM3Button(defBtn, kind = 2)
            defBtn.setPadding(dp(8), 0, dp(8), 0)
            footer.addView(defBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        footer.addView(View(this), lp(w = 0, h = 1, weight = 1f))

        val cancelBtn = MaterialButton(this).apply {
            text = "Cancel"
            setOnClickListener { dialog.dismiss() }
        }
        styleM3Button(cancelBtn, kind = 2)
        cancelBtn.setPadding(dp(12), 0, dp(12), 0)
        footer.addView(cancelBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, end = 6))

        val applyBtn = MaterialButton(this).apply {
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
        styleM3Button(applyBtn, kind = 0)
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
        val (dialog, container) = createM3Dialog("Before you start")
        val body = TextView(this).apply {
            text = message
            textSize = T_BODY
            setTextColor(cOnSurfaceVariant)
            setLineSpacing(dp(2).toFloat(), 1.18f)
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
        val cancelBtn = MaterialButton(this).apply {
            text = "Cancel"
            setOnClickListener { dialog.dismiss() }
        }
        styleM3Button(cancelBtn, kind = 2)
        footer.addView(cancelBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, end = 6))

        val startAnywayBtn = MaterialButton(this).apply {
            text = "Start anyway"
            setOnClickListener {
                dialog.dismiss()
                beginService()
            }
        }
        styleM3Button(startAnywayBtn, kind = 0)
        footer.addView(startAnywayBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
        container.addView(footer, lp(top = 16))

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
