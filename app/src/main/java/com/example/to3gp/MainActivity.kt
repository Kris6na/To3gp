package com.example.to3gp

import android.Manifest
import android.annotation.SuppressLint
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
import android.os.PowerManager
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
import android.view.WindowManager
import android.widget.FrameLayout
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
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.radiobutton.MaterialRadioButton
import com.google.android.material.shape.CornerFamily
import com.google.android.material.shape.ShapeAppearanceModel

class MainActivity : AppCompatActivity() {

    private lateinit var addBtn: MaterialButton
    private lateinit var startBtn: MaterialButton
    private lateinit var clearBtn: MaterialButton
    private lateinit var permHeaderBtn: FrameLayout
    private lateinit var permHeaderIcon: ImageView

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
        private const val REQ_NOTIF_SETUP = 3
        private const val PREF_FIRST_START_PERMS = "first_start_perms_asked"
        private const val PREF_KEEP_SCREEN_ON = "keep_screen_on"

        // Strict 3-size typography scale (Plus Jakarta Sans Regular & Medium; no Bold)
        private const val T_TITLE = 20f     // Medium: App title & dialog/sheet headers
        private const val T_PRIMARY = 15f   // Medium: Primary buttons, row labels/values, filenames, options & Help headers/names (Regular for Help descriptions)
        private const val T_BODY = 13f      // Regular: Descriptions, specs, chips, pills, section headers & card actions

        private const val IDLE_STATUS_TEXT = "Ready · Output: Movies/3GP"
    }

    private val handler = Handler(Looper.getMainLooper())
    private val rows = HashMap<Item, Pair<LinearProgressIndicator, TextView>>()
    private val openDialogs = mutableListOf<Dialog>()
    private var permScreenRefresh: (() -> Unit)? = null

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

    // ---------- Bundled fonts (Regular & Medium UI weights + Regular Mono for live status console) ----------

    private val fontRegular: Typeface by lazy {
        ResourcesCompat.getFont(this, R.font.plus_jakarta_sans_regular) ?: Typeface.DEFAULT
    }
    private val fontMedium: Typeface by lazy {
        ResourcesCompat.getFont(this, R.font.plus_jakarta_sans_medium) ?: Typeface.DEFAULT
    }
    private val fontMono: Typeface by lazy {
        ResourcesCompat.getFont(this, R.font.jetbrains_mono_regular) ?: Typeface.MONOSPACE
    }

    /** Factory for vertically balanced TextViews (defaults to Medium for >= 15sp, Regular for 13sp). */
    private fun makeText(
        text: CharSequence = "",
        sizeSp: Float = T_BODY,
        medium: Boolean = (sizeSp >= T_PRIMARY),
        color: Int = cOnSurface
    ): TextView = TextView(this).apply {
        this.text = text
        textSize = sizeSp
        typeface = if (medium) fontMedium else fontRegular
        setTextColor(color)
        includeFontPadding = false
    }

    /** Pixel-centered circular icon button using a FrameLayout + ImageView. */
    private fun makeCircleIconButton(
        iconRes: Int,
        contentDesc: String,
        tonal: Boolean,
        onClick: () -> Unit
    ): FrameLayout {
        val fill = if (tonal) cSecondaryContainer else Color.TRANSPARENT
        val fg = if (tonal) cOnSecondaryContainer else cOnSurfaceVariant
        val ripple = ColorStateList.valueOf((fg and 0x00FFFFFF) or 0x26000000)
        return FrameLayout(this).apply {
            background = RippleDrawable(ripple, shape(fill, 999), null)
            contentDescription = contentDesc
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
            addView(
                ImageView(this@MainActivity).apply {
                    setImageResource(iconRes)
                    imageTintList = ColorStateList.valueOf(fg)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                },
                FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER)
            )
        }
    }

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
        summaryView = makeText(sizeSp = T_BODY, color = cOnSurfaceVariant)
        queueList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        logView = TextView(this).apply {
            textSize = 11.5f
            typeface = fontMono
            letterSpacing = -0.02f
            includeFontPadding = false
            setTextColor(cOnSurfaceVariant)
            setPadding(dp(14), dp(11), dp(14), dp(11))
        }
        val logCard = MaterialCardView(this).apply {
            radius = dp(16).toFloat()
            setCardBackgroundColor(cSurfaceContainer)
            strokeWidth = 0
            cardElevation = 0f
            addView(logView, lp())
        }

        // ---- Header: Title + Permissions button + Help button ----
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(makeText("To 3GP", sizeSp = T_TITLE, color = cOnSurface))
        titles.addView(makeText("Videos for old phones", sizeSp = T_BODY, color = cOnSurfaceVariant), lp(top = 3))
        header.addView(titles, lp(w = 0, weight = 1f))

        permHeaderIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_permissions)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        permHeaderBtn = FrameLayout(this).apply {
            contentDescription = "Permissions and background settings"
            isClickable = true
            isFocusable = true
            setOnClickListener { showPermissionsScreen(isFirstLaunch = false) }
            addView(permHeaderIcon, FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
        }
        header.addView(permHeaderBtn, lp(w = dp(40), h = dp(40), end = 8))

        val helpBtn = makeCircleIconButton(R.drawable.ic_help, "Help", tonal = true) { showHelp() }
        header.addView(helpBtn, lp(w = dp(40), h = dp(40)))
        root.addView(header)

        // ---- Top bar: Clean text-only pill buttons + borderless M3 grouped settings rows ----
        styleM3Button(addBtn, kind = 0)
        styleM3Button(startBtn, kind = 1)
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(addBtn, lp(w = 0, weight = 1f, end = 8))
        actions.addView(startBtn, lp(w = 0, weight = 1f))
        root.addView(actions, lp(top = 12))

        val pRow = buildSettingRow("Quality preset", isTop = true) { showPresetSheet() }
        presetRow = pRow.first
        presetValueView = pRow.second
        presetSubView = pRow.third

        val mRow = buildSettingRow("Processing mode", isTop = false) { showProcessingModeSheet() }
        modeRow = mRow.first
        modeValueView = mRow.second
        modeSubView = mRow.third

        root.addView(presetRow, lp(top = 10))
        root.addView(modeRow, lp(top = 3))

        // ---- Divider separating top bar from queue area ----
        root.addView(makeDivider(0.8f), lp(h = dp(1), top = 12, bottom = 6))

        // ---- Queue header: summary + Clear queue ----
        styleCardAction(clearBtn, kind = 2)
        clearBtn.setPadding(dp(8), 0, dp(2), 0)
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
                background = shape(cSurfaceContainer, 20)
                clipToOutline = true
                addView(queueList)
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )
        root.addView(logCard, lp(top = 8))
        setContentView(root)
        updateModeRow()
        updatePresetRow()
        updatePermHeaderButton()
        if (savedInstanceState == null) handleShare(intent)

        // Show permissions landing page on first launch if any recommended permission is missing
        if (savedInstanceState == null) {
            maybeShowFirstStartPermissions()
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

    /** Borderless M3 grouped setting row: flush-left title + value/chevron, full-width technical subtitle. */
    private fun buildSettingRow(
        label: String,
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
            setCardBackgroundColor(cSurfaceContainer)
            strokeWidth = 0
            cardElevation = 0f
            rippleColor = ColorStateList.valueOf((cPrimary and 0x00FFFFFF) or 0x22000000)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(11), dp(10), dp(11))
        }

        val topLine = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val labelView = makeText(label, sizeSp = T_PRIMARY, color = cOnSurface)
        val valueView = makeText(sizeSp = T_PRIMARY, color = cPrimary)
        val chevron = ImageView(this).apply {
            setImageResource(R.drawable.ic_chevron_right)
            imageTintList = ColorStateList.valueOf(cOnSurfaceVariant)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        topLine.addView(labelView, lp(w = 0, weight = 1f))
        topLine.addView(valueView, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, start = 8))
        topLine.addView(chevron, lp(w = dp(18), h = dp(18), start = 2))

        val subView = makeText(sizeSp = T_BODY, color = cOnSurfaceVariant).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        inner.addView(topLine, lp())
        inner.addView(subView, lp(top = 4, end = 4))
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
        updatePermHeaderButton()
        updateKeepScreenOnFlag()
        permScreenRefresh?.invoke()
    }

    override fun onDestroy() {
        permScreenRefresh = null
        openDialogs.toList().forEach { d ->
            try { if (d.isShowing) d.dismiss() } catch (_: Exception) { }
        }
        openDialogs.clear()
        super.onDestroy()
    }

    // ---------- permissions & background ----------

    private fun hasAllFiles(): Boolean =
        Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()

    private fun hasNotifPermission(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun hasBatteryExemption(): Boolean = try {
        val pm = getSystemService(PowerManager::class.java)
        pm != null && pm.isIgnoringBatteryOptimizations(packageName)
    } catch (_: Exception) {
        true
    }

    private fun allRecommendedPermissionsGranted(): Boolean =
        hasNotifPermission() && hasAllFiles() && hasBatteryExemption()

    private fun keepScreenOnEnabled(): Boolean =
        prefs().getBoolean(PREF_KEEP_SCREEN_ON, false)

    private fun setKeepScreenOnEnabled(enabled: Boolean) {
        prefs().edit().putBoolean(PREF_KEEP_SCREEN_ON, enabled).apply()
        updateKeepScreenOnFlag()
    }

    private fun updateKeepScreenOnFlag() {
        if (keepScreenOnEnabled() && ConvertManager.running) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun updatePermHeaderButton() {
        val missing = !allRecommendedPermissionsGranted()
        val fill = if (missing) cWarnContainer else cSecondaryContainer
        val fg = if (missing) cWarn else cOnSecondaryContainer
        val ripple = ColorStateList.valueOf((fg and 0x00FFFFFF) or 0x26000000)
        permHeaderBtn.background = RippleDrawable(ripple, shape(fill, 999), null)
        permHeaderIcon.imageTintList = ColorStateList.valueOf(fg)
    }

    private fun maybeShowFirstStartPermissions() {
        val p = prefs()
        if (p.getBoolean(PREF_FIRST_START_PERMS, false)) return
        p.edit().putBoolean(PREF_FIRST_START_PERMS, true).apply()
        if (!allRecommendedPermissionsGranted()) {
            showPermissionsScreen(isFirstLaunch = true)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        updatePermHeaderButton()
        permScreenRefresh?.invoke()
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

    @SuppressLint("BatteryLife")
    private fun requestBatteryExemption() {
        try {
            startActivity(
                Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:$packageName")
                )
            )
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (_: Exception) {
                openAppInfo()
            }
        }
    }

    private fun openAppInfo() {
        try {
            startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:$packageName")
                )
            )
        } catch (_: Exception) { }
    }

    /** Full-screen Material 3 Permissions & Background setup page. */
    private fun showPermissionsScreen(isFirstLaunch: Boolean) {
        val dialog = Dialog(this, R.style.AppTheme)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        trackDialog(dialog)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(cSurface)
        }
        applySystemBarPadding(root)

        // Pinned top bar
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(12), dp(12), dp(12))
        }
        topBar.addView(
            makeText("Permissions & background", sizeSp = T_TITLE, color = cOnSurface),
            lp(w = 0, weight = 1f)
        )
        val topClose = makeCircleIconButton(R.drawable.ic_close, "Close", tonal = false) { dialog.dismiss() }
        topBar.addView(topClose, lp(w = dp(40), h = dp(40)))
        root.addView(topBar, lp())
        root.addView(makeDivider(0.8f), lp(h = dp(1)))

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(20))
        }

        content.addView(
            makeText(
                "Granting these recommended permissions lets To 3GP convert reliably with the screen off and avoids temporary file copies.",
                sizeSp = T_BODY,
                color = cOnSurfaceVariant
            ).apply {
                setLineSpacing(dp(2).toFloat(), 1.25f)
            },
            lp(bottom = 14, start = 2, end = 2)
        )

        val cardUpdaters = mutableListOf<() -> Unit>()

        fun addPermissionCard(
            title: String,
            desc: String,
            isGranted: () -> Boolean,
            onAllow: () -> Unit
        ) {
            val card = MaterialCardView(this).apply {
                radius = dp(16).toFloat()
                setCardBackgroundColor(cSurfaceContainer)
                strokeWidth = 0
                cardElevation = 0f
            }
            val inner = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
            }

            val topRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            topRow.addView(
                makeText(title, sizeSp = T_PRIMARY, color = cOnSurface),
                lp(w = 0, weight = 1f, end = 8)
            )
            val statusChip = makeText(sizeSp = T_BODY, medium = true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(4), dp(10), dp(4))
            }
            topRow.addView(statusChip, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
            inner.addView(topRow)

            inner.addView(
                makeText(desc, sizeSp = T_BODY, color = cOnSurfaceVariant).apply {
                    setLineSpacing(dp(2).toFloat(), 1.2f)
                },
                lp(top = 6)
            )

            val allowBtn = MaterialButton(this).apply {
                text = "Allow"
                setOnClickListener { onAllow() }
            }
            styleM3Button(allowBtn, kind = 1, compact = true)
            val btnRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
            }
            btnRow.addView(allowBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
            inner.addView(btnRow, lp(top = 10))

            card.addView(inner, lp())
            content.addView(card, lp(bottom = 10))

            cardUpdaters.add {
                val ok = isGranted()
                if (ok) {
                    statusChip.text = "Granted"
                    statusChip.setTextColor(cSuccess)
                    statusChip.background = shape(cSuccessContainer, 999)
                    btnRow.visibility = View.GONE
                } else {
                    statusChip.text = "Recommended"
                    statusChip.setTextColor(cWarn)
                    statusChip.background = shape(cWarnContainer, 999)
                    btnRow.visibility = View.VISIBLE
                }
            }
        }

        if (Build.VERSION.SDK_INT >= 33) {
            addPermissionCard(
                title = "Notifications",
                desc = "Shows live conversion progress and keeps Android from stopping active conversions.",
                isGranted = { hasNotifPermission() },
                onAllow = {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF_SETUP)
                }
            )
        }

        if (Build.VERSION.SDK_INT >= 30) {
            addPermissionCard(
                title = "All-files access",
                desc = "Reads videos directly and saves to Movies/3GP without making temporary copies that eat up storage.",
                isGranted = { hasAllFiles() },
                onAllow = { requestAllFilesAccess() }
            )
        }

        addPermissionCard(
            title = "Unrestricted background activity",
            desc = "Prevents Android from pausing or killing video conversion when your screen turns off.",
            isGranted = { hasBatteryExemption() },
            onAllow = { requestBatteryExemption() }
        )

        // ---- Option A: Keep screen on while converting ----
        val screenCard = MaterialCardView(this).apply {
            radius = dp(16).toFloat()
            setCardBackgroundColor(cSurfaceContainer)
            strokeWidth = 0
            cardElevation = 0f
        }
        val screenInner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        val screenTextCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        screenTextCol.addView(makeText("Keep screen on while converting", sizeSp = T_PRIMARY, color = cOnSurface))
        screenTextCol.addView(
            makeText(
                "Keeps the screen awake only while a queue is actively converting. Useful on phones that still stop background tasks.",
                sizeSp = T_BODY,
                color = cOnSurfaceVariant
            ).apply { setLineSpacing(dp(2).toFloat(), 1.2f) },
            lp(top = 4)
        )
        val screenSwitch = MaterialSwitch(this).apply {
            isChecked = keepScreenOnEnabled()
            setOnCheckedChangeListener { _, checked ->
                setKeepScreenOnEnabled(checked)
            }
        }
        screenInner.addView(screenTextCol, lp(w = 0, weight = 1f, end = 12))
        screenInner.addView(screenSwitch, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
        screenCard.addView(screenInner, lp())
        content.addView(screenCard, lp(top = 2, bottom = 8))

        // Subtle OEM App Info link
        val appInfoBtn = MaterialButton(this).apply {
            text = "Still stopping with screen off? Open App Info"
            setOnClickListener { openAppInfo() }
        }
        styleM3Button(appInfoBtn, kind = 2, compact = true)
        content.addView(appInfoBtn, lp(top = 2))

        val scroll = ScrollView(this).apply { addView(content) }
        root.addView(scroll, lp(w = LinearLayout.LayoutParams.MATCH_PARENT, h = 0, weight = 1f))

        // Pinned bottom bar
        root.addView(makeDivider(0.8f), lp(h = dp(1)))
        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(dp(18), dp(12), dp(18), dp(14))
        }
        val bottomBtn = MaterialButton(this).apply {
            setOnClickListener { dialog.dismiss() }
        }
        bottomBar.addView(bottomBtn, lp(w = LinearLayout.LayoutParams.MATCH_PARENT))
        root.addView(bottomBar, lp())

        fun refreshScreen() {
            cardUpdaters.forEach { it() }
            screenSwitch.isChecked = keepScreenOnEnabled()
            val allOk = allRecommendedPermissionsGranted()
            if (allOk) {
                bottomBtn.text = if (isFirstLaunch) "Continue" else "Done"
                styleM3Button(bottomBtn, kind = 0)
            } else {
                bottomBtn.text = if (isFirstLaunch) "Skip for now" else "Done"
                styleM3Button(bottomBtn, kind = 1)
            }
            updatePermHeaderButton()
        }

        permScreenRefresh = { refreshScreen() }
        dialog.setOnDismissListener {
            openDialogs.remove(dialog)
            permScreenRefresh = null
            updatePermHeaderButton()
        }

        refreshScreen()
        dialog.setContentView(root)
        dialog.window?.statusBarColor = cSurface
        dialog.window?.navigationBarColor = cSurface
        dialog.show()
        dialog.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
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
        updateKeepScreenOnFlag()

        if (r) {
            styleM3Button(addBtn, kind = 1)
            addBtn.alpha = 1f
            startBtn.text = "Stop all"
            styleM3Button(startBtn, kind = 3)
            startBtn.alpha = 1f
        } else if (hasPending) {
            styleM3Button(addBtn, kind = 1)
            addBtn.alpha = 1f
            startBtn.text = "Start queue"
            styleM3Button(startBtn, kind = 0)
            startBtn.alpha = 1f
        } else {
            styleM3Button(addBtn, kind = 0)
            addBtn.alpha = 1f
            startBtn.text = "Start queue"
            styleM3Button(startBtn, kind = 4)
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
     * Styles a Material 3 pill button with vertically centered text (includeFontPadding = false).
     * kind: 0 = Filled Primary, 1 = Filled Tonal, 2 = Text, 3 = Filled Error, 4 = Surface Muted.
     */
    private fun styleM3Button(b: MaterialButton, kind: Int, compact: Boolean = false) {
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
        val h = dp(if (compact) 40 else 44)
        b.backgroundTintList = ColorStateList.valueOf(fill)
        b.setTextColor(fg)
        b.rippleColor = ColorStateList.valueOf((fg and 0x00FFFFFF) or 0x26000000)
        b.strokeWidth = 0
        b.cornerRadius = dp(24)
        b.textSize = if (compact) T_BODY else T_PRIMARY
        b.typeface = fontMedium
        b.includeFontPadding = false
        b.gravity = Gravity.CENTER
        b.isAllCaps = false
        b.letterSpacing = 0f
        b.insetTop = 0
        b.insetBottom = 0
        b.elevation = 0f
        b.stateListAnimator = null
        b.minHeight = h
        b.minimumHeight = h
        b.minWidth = dp(48)
        b.minimumWidth = dp(48)
        val hPad = dp(if (kind == 2) 12 else if (compact) 16 else 18)
        b.setPadding(hPad, 0, hPad, 0)
        b.icon = null
    }

    /** Compact Material 3 pill/text button for card action bars. */
    private fun styleCardAction(b: MaterialButton, kind: Int) {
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
        b.textSize = T_BODY
        b.typeface = fontMedium
        b.includeFontPadding = false
        b.gravity = Gravity.CENTER
        b.isAllCaps = false
        b.letterSpacing = 0f
        b.insetTop = 0
        b.insetBottom = 0
        b.elevation = 0f
        b.stateListAnimator = null
        b.minHeight = dp(34)
        b.minimumHeight = dp(34)
        b.minWidth = 0
        b.minimumWidth = 0
        b.setPadding(dp(14), 0, dp(14), 0)
        b.icon = null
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

    /** Creates an M3 dialog (28dp rounded corners, colorSurfaceContainerHigh) with optional subtitle. */
    private fun createM3Dialog(title: String, subtitle: String? = null): Pair<Dialog, LinearLayout> {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = shape(cSurfaceHigh, 28)
            setPadding(dp(20), dp(20), dp(20), dp(16))
        }
        container.addView(
            makeText(title, sizeSp = T_TITLE, color = cOnSurface).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            },
            lp(bottom = if (subtitle != null) 4 else 14, start = 2, end = 2)
        )
        if (subtitle != null) {
            container.addView(
                makeText(subtitle, sizeSp = T_BODY, color = cOnSurfaceVariant).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                },
                lp(bottom = 14, start = 2, end = 2)
            )
        }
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
            setPadding(dp(16), dp(12), dp(16), dp(16))
        }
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
        container.addView(
            makeText(title, sizeSp = T_TITLE, color = cOnSurface),
            lp(bottom = 12, start = 8, end = 8)
        )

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
            queueList.addView(
                makeText("Queue is empty.\nTap \"Add videos\" to begin.", sizeSp = T_BODY, color = cOnSurfaceVariant).apply {
                    gravity = Gravity.CENTER
                    setLineSpacing(dp(2).toFloat(), 1.15f)
                    setPadding(0, dp(28), 0, dp(28))
                }
            )
            return
        }
        val running = ConvertManager.running

        queue.forEachIndexed { i, item ->
            val card = MaterialCardView(this).apply {
                radius = dp(16).toFloat()
                setCardBackgroundColor(cSurface)
                strokeWidth = 0
                cardElevation = 0f
            }
            val inner = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(10))
            }

            // ---- Zone 1: Header (filename + centered M3 pill status chip) ----
            val titleRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            titleRow.addView(
                makeText("${i + 1}. ${item.name}", sizeSp = T_PRIMARY, color = cOnSurface).apply {
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                    setLineSpacing(dp(1).toFloat(), 1.1f)
                },
                lp(w = 0, weight = 1f)
            )

            val (chipBg, chipFg) = statusChipColors(item.status)
            titleRow.addView(
                makeText(statusText(item.status), sizeSp = T_BODY, medium = true, color = chipFg).apply {
                    gravity = Gravity.CENTER
                    background = shape(chipBg, 999)
                    setPadding(dp(10), dp(4), dp(10), dp(4))
                },
                lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, start = 10)
            )
            inner.addView(titleRow)

            // ---- Zone 2: Technical metadata strip (same T_BODY style/size as descriptions) ----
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
                        }
                    } else if (large) {
                        val idx = rawInfo.lastIndexOf("Large")
                        if (idx >= 0) {
                            sb.setSpan(ForegroundColorSpan(cWarn), idx, idx + 5, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        }
                    }
                }
                inner.addView(
                    makeText(sb, sizeSp = T_BODY, color = cOnSurfaceVariant).apply {
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    },
                    lp(top = 6)
                )
            }

            // Custom overrides / audio track summary (only shown when customized)
            val customLine = customOverrideSummary(item)
            if (customLine != null) {
                inner.addView(
                    makeText(formatTechLine(customLine), sizeSp = T_BODY, color = cPrimary).apply {
                        maxLines = 2
                        ellipsize = TextUtils.TruncateAt.END
                    },
                    lp(top = 4)
                )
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
                val pct = makeText("${item.progress}%", sizeSp = T_BODY, color = cOnSurfaceVariant).apply {
                    minWidth = dp(38)
                    gravity = Gravity.END
                }
                progRow.addView(bar, lp(w = 0, weight = 1f))
                progRow.addView(pct, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, start = 8))
                inner.addView(progRow, lp(top = 8))
                rows[item] = Pair(bar, pct)
            }

            if (item.status == "failed" && item.error != null) {
                inner.addView(makeText(item.error!!, sizeSp = T_BODY, color = cError), lp(top = 6))
            } else if (item.status == "skipped" || tooLarge) {
                inner.addView(
                    makeText(item.error ?: ConvertManager.TOO_LARGE_REASON, sizeSp = T_BODY, color = cWarn),
                    lp(top = 5)
                )
            } else if (item.status == "stopped" && item.error != null) {
                inner.addView(makeText(item.error!!, sizeSp = T_BODY, color = cWarn), lp(top = 5))
            }

            // ---- Zone 3: Clean unified bottom action bar (text-only pills, perfectly centered) ----
            inner.addView(makeDivider(0.55f), lp(h = dp(1), top = 10, bottom = 8))

            val actionBar = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val infoBtn = MaterialButton(this).apply {
                text = "Info"
                setOnClickListener { showFileInfoDialog(item) }
            }
            styleCardAction(infoBtn, kind = 1)
            actionBar.addView(infoBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))

            if (item.status !in listOf("converting", "done", "skipped") && !tooLarge) {
                val cfgBtn = MaterialButton(this).apply {
                    text = "Config"
                    setOnClickListener { openConfigDialog(item) }
                }
                styleCardAction(cfgBtn, kind = 1)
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
                styleCardAction(rightBtn, kind = if (item.status == "converting") 3 else 2)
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
            setPadding(dp(8), dp(12), dp(12), dp(12))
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
        titleRow.addView(
            makeText(
                title,
                sizeSp = T_PRIMARY,
                color = if (checked) cOnSecondaryContainer else cOnSurface
            ),
            lp(w = LinearLayout.LayoutParams.WRAP_CONTENT)
        )
        if (isDefault) {
            titleRow.addView(
                makeText("DEFAULT", sizeSp = T_BODY, medium = true, color = cOnPrimaryContainer).apply {
                    gravity = Gravity.CENTER
                    background = shape(cPrimaryContainer, 999)
                    setPadding(dp(8), dp(2), dp(8), dp(2))
                },
                lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, start = 8)
            )
        }
        col.addView(titleRow)

        // Technical line and normal description share the exact same font style & size (T_BODY, fontRegular)
        if (techLine != null) {
            col.addView(
                makeText(formatTechLine(techLine), sizeSp = T_BODY, color = cOnSurfaceVariant).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                },
                lp(top = 4)
            )
        }
        if (descLine != null) {
            col.addView(
                makeText(
                    descLine,
                    sizeSp = T_BODY,
                    color = if (checked) cOnSecondaryContainer else cOnSurface
                ).apply { alpha = 0.85f },
                lp(top = 3)
            )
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
        styleM3Button(cancelBtn, kind = 2, compact = true)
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
        styleM3Button(cancelBtn, kind = 2, compact = true)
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

        // Pinned top bar: "Help" + pixel-centered close button
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(12), dp(12), dp(12))
        }
        topBar.addView(
            makeText("Help", sizeSp = T_TITLE, color = cOnSurface),
            lp(w = 0, weight = 1f)
        )
        val topClose = makeCircleIconButton(R.drawable.ic_close, "Close", tonal = false) { dialog.dismiss() }
        topBar.addView(topClose, lp(w = dp(40), h = dp(40)))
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

            body.addView(makeText(sec.title, sizeSp = T_PRIMARY, medium = true, color = cPrimary))

            if (sec.intro != null) {
                body.addView(
                    makeText(sec.intro, sizeSp = T_PRIMARY, medium = false, color = cOnSurfaceVariant).apply {
                        setLineSpacing(dp(2).toFloat(), 1.25f)
                    },
                    lp(top = 6)
                )
            }

            sec.items.forEach { item ->
                val sb = SpannableStringBuilder()
                val prefix = "${item.name}: "
                sb.append(prefix)
                sb.setSpan(TypefaceSpan(fontMedium), 0, prefix.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(ForegroundColorSpan(cOnSurface), 0, prefix.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                val descStart = sb.length
                sb.append(item.desc)
                sb.setSpan(ForegroundColorSpan(cOnSurfaceVariant), descStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)

                body.addView(
                    makeText(sb, sizeSp = T_PRIMARY, medium = false, color = cOnSurfaceVariant).apply {
                        setLineSpacing(dp(2).toFloat(), 1.25f)
                    },
                    lp(top = 6)
                )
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

    /** Returns a compact summary only if the user customized this video's preset, video stream, or audio track. */
    private fun customOverrideSummary(item: Item): String? {
        val parts = mutableListOf<String>()
        if (item.videoInfo.size > 1) {
            val vSel = item.videoStream.coerceIn(0, item.videoInfo.size - 1)
            parts.add("Video: ${item.videoInfo[vSel]}")
        } else if (item.videoStream > 0) {
            parts.add("Video: Stream ${item.videoStream + 1}")
        }
        if (item.audioInfo.size > 1) {
            val aSel = item.audioTrack.coerceIn(0, item.audioInfo.size - 1)
            parts.add("Audio: ${item.audioInfo[aSel]}")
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
            setPadding(dp(20), dp(20), dp(20), dp(16))
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        headerRow.addView(
            makeText("File info", sizeSp = T_TITLE, color = cOnSurface),
            lp(w = LinearLayout.LayoutParams.WRAP_CONTENT)
        )

        if (!isDone) {
            headerRow.addView(
                makeText("SOURCE", sizeSp = T_BODY, medium = true, color = cOnPrimaryContainer).apply {
                    gravity = Gravity.CENTER
                    background = shape(cPrimaryContainer, 999)
                    setPadding(dp(8), dp(2), dp(8), dp(2))
                },
                lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, start = 8)
            )
        }
        container.addView(headerRow, lp(start = 2, end = 2))

        container.addView(
            makeText(item.name, sizeSp = T_BODY, color = cOnSurfaceVariant).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            },
            lp(top = 4, bottom = 12, start = 2, end = 2)
        )

        // M3 Segmented pill toggle: [ Source | Output ] (shown only after conversion)
        var srcTabBtn: TextView? = null
        var outTabBtn: TextView? = null
        var loadAndRender: () -> Unit = {}

        fun styleToggleTabs() {
            val sBtn = srcTabBtn ?: return
            val oBtn = outTabBtn ?: return
            fun applyTab(tv: TextView, active: Boolean) {
                tv.setTextColor(if (active) cOnPrimary else cOnSurfaceVariant)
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
            srcTabBtn = makeText("Source", sizeSp = T_BODY, medium = true, color = cOnSurfaceVariant).apply {
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(9), dp(8), dp(9))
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
            outTabBtn = makeText("Output", sizeSp = T_BODY, medium = true, color = cOnSurfaceVariant).apply {
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(9), dp(8), dp(9))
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
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            background = shape(cSurfaceLow, 18)
            clipToOutline = true
            addView(bodyBox)
        }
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
        styleM3Button(copyBtn, kind = 2, compact = true)
        setViewEnabled(copyBtn, false)
        footer.addView(copyBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))

        footer.addView(View(this), lp(w = 0, h = 1, weight = 1f))

        val closeBtn = MaterialButton(this).apply {
            text = "Close"
            setOnClickListener { dialog.dismiss() }
        }
        styleM3Button(closeBtn, kind = 1, compact = true)
        footer.addView(closeBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
        container.addView(footer, lp(top = 14))

        fun addInfoSection(title: String, first: Boolean) {
            if (!first) {
                bodyBox.addView(makeDivider(0.5f), lp(h = dp(1), top = 10, bottom = 10))
            }
            val hdr = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(2), 0, dp(6))
            }
            hdr.addView(
                View(this).apply { background = shape(cPrimary, 2) },
                lp(w = dp(3), h = dp(11), end = 8)
            )
            hdr.addView(
                makeText(title, sizeSp = T_BODY, medium = true, color = cPrimary),
                lp(w = LinearLayout.LayoutParams.WRAP_CONTENT)
            )
            bodyBox.addView(hdr, lp())
        }

        fun addInfoRow(label: String, value: String, singleLineVal: Boolean = true) {
            if (value.isBlank()) return
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = if (singleLineVal) Gravity.CENTER_VERTICAL else Gravity.TOP
                setPadding(dp(2), dp(4), dp(2), dp(4))
            }
            row.addView(
                makeText(label, sizeSp = T_BODY, color = cOnSurfaceVariant),
                lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, end = 12)
            )
            row.addView(
                makeText(formatTechLine(value), sizeSp = T_BODY, color = cOnSurface).apply {
                    gravity = Gravity.END
                    if (singleLineVal) {
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    } else {
                        maxLines = 3
                        ellipsize = TextUtils.TruncateAt.MIDDLE
                    }
                },
                lp(w = 0, weight = 1f)
            )
            bodyBox.addView(row, lp())
        }

        fun renderInfo(info: ConvertManager.MediaInfo) {
            bodyBox.removeAllViews()
            currentInfo = info
            setViewEnabled(copyBtn, info.readable)

            if (!info.readable) {
                bodyBox.addView(
                    makeText(
                        if (showingOutput) {
                            "Could not read the converted 3GP file. It may have been moved or deleted."
                        } else {
                            "Could not read source file metadata."
                        },
                        sizeSp = T_BODY,
                        color = cOnSurfaceVariant
                    ).apply { setPadding(dp(4), dp(12), dp(4), dp(12)) }
                )
                return
            }

            addInfoSection("FILE", first = true)
            addInfoRow("Format", info.container)
            if (info.sizeBytes > 0) addInfoRow("Size", ConvertManager.fmtSize(info.sizeBytes))
            if (info.durationMs > 0) addInfoRow("Duration", ConvertManager.fmtDuration(info.durationMs))
            addInfoRow("Overall bitrate", info.overallBitrate)
            addInfoRow("Path", info.displayPath, singleLineVal = false)

            addInfoSection("VIDEO", first = false)
            if (info.videoStreams.isEmpty()) {
                bodyBox.addView(
                    makeText("No video streams", sizeSp = T_BODY, color = cOnSurfaceVariant).apply {
                        setPadding(dp(2), dp(2), dp(2), dp(2))
                    }
                )
            } else {
                val multiVideo = info.videoStreams.size > 1
                info.videoStreams.forEachIndexed { idx, v ->
                    if (idx > 0) {
                        bodyBox.addView(makeDivider(0.4f), lp(h = dp(1), top = 8, bottom = 8))
                    }
                    if (multiVideo) {
                        val streamHeader = if (v.attachedPic) {
                            "Stream ${v.index + 1} · Attached picture"
                        } else {
                            "Stream ${v.index + 1}"
                        }
                        bodyBox.addView(
                            makeText(streamHeader, sizeSp = T_BODY, medium = true, color = cOnSurface).apply {
                                setPadding(dp(2), dp(2), dp(2), dp(2))
                            }
                        )
                    }
                    val codecTxt = if (v.profile.isNotEmpty()) "${v.codec} (${v.profile})" else v.codec
                    addInfoRow("Codec", codecTxt)
                    addInfoRow("Resolution", v.resolution)
                    addInfoRow("Frame rate", v.fps)
                    addInfoRow("Bitrate", v.bitrate)
                    addInfoRow("Pixel format", v.pixelFormat)
                    if (v.lang.isNotEmpty() && !v.lang.equals("und", ignoreCase = true)) {
                        addInfoRow("Language", v.lang)
                    }
                    if (v.title.isNotEmpty()) {
                        addInfoRow("Title", v.title, singleLineVal = false)
                    }
                }
            }

            addInfoSection("AUDIO", first = false)
            if (info.audioStreams.isEmpty()) {
                bodyBox.addView(
                    makeText("No audio streams", sizeSp = T_BODY, color = cOnSurfaceVariant).apply {
                        setPadding(dp(2), dp(2), dp(2), dp(2))
                    }
                )
            } else {
                val multiTrack = info.audioStreams.size > 1
                info.audioStreams.forEachIndexed { idx, a ->
                    if (idx > 0) {
                        bodyBox.addView(makeDivider(0.4f), lp(h = dp(1), top = 8, bottom = 8))
                    }
                    if (multiTrack) {
                        bodyBox.addView(
                            makeText("Track ${a.index + 1}", sizeSp = T_BODY, medium = true, color = cOnSurface).apply {
                                setPadding(dp(2), dp(2), dp(2), dp(2))
                            }
                        )
                    }
                    addInfoRow("Codec", a.codec)
                    addInfoRow("Sample rate", a.sampleRate)
                    addInfoRow("Channel layout", a.channels)
                    addInfoRow("Sample format", a.sampleFormat)
                    addInfoRow("Bitrate", a.bitrate)
                    if (a.lang.isNotEmpty() && !a.lang.equals("und", ignoreCase = true)) {
                        addInfoRow("Language", a.lang)
                    }
                    if (a.title.isNotEmpty()) {
                        addInfoRow("Title", a.title, singleLineVal = false)
                    }
                }
            }
        }

        fun updateFileInfoWindowBounds() {
            val win = dialog.window ?: return
            val maxW = minOf((resources.displayMetrics.widthPixels * 0.92f).toInt(), dp(440))
            val maxH = (resources.displayMetrics.heightPixels * 0.68f).toInt()
            container.measure(
                View.MeasureSpec.makeMeasureSpec(maxW, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(maxH, View.MeasureSpec.AT_MOST)
            )
            val targetH = minOf(container.measuredHeight.coerceAtLeast(dp(180)), maxH)
            win.setLayout(maxW, targetH)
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
            box.addView(
                makeText("Reading metadata…", sizeSp = T_BODY, color = cOnSurfaceVariant),
                lp(w = LinearLayout.LayoutParams.WRAP_CONTENT)
            )
            bodyBox.addView(box, lp())
        }

        loadAndRender = {
            val targetOutput = showingOutput
            val cached = if (targetOutput) item.outputMeta else item.sourceMeta
            if (cached != null) {
                renderInfo(cached)
                scroll.scrollTo(0, 0)
                if (dialog.isShowing) updateFileInfoWindowBounds()
            } else {
                loadToken++
                val myToken = loadToken
                showLoading()
                if (dialog.isShowing) updateFileInfoWindowBounds()
                Thread {
                    val info = if (targetOutput) {
                        ConvertManager.loadOutputInfo(this, item)
                    } else {
                        ConvertManager.loadSourceInfo(this, item)
                    }
                    handler.post {
                        if (!dialog.isShowing || myToken != loadToken) return@post
                        renderInfo(info)
                        scroll.scrollTo(0, 0)
                        updateFileInfoWindowBounds()
                    }
                }.start()
            }
        }

        dialog.setContentView(container)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        trackDialog(dialog)
        loadAndRender()
        dialog.show()
        updateFileInfoWindowBounds()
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
        tip: String? = null,
        onPick: (Int) -> Unit
    ) {
        val (dialog, container) = createM3Dialog(title)
        if (!tip.isNullOrBlank()) {
            container.addView(
                makeText(tip, sizeSp = T_BODY, color = cOnSurfaceVariant).apply {
                    setLineSpacing(dp(1).toFloat(), 1.2f)
                },
                lp(bottom = 12, start = 2, end = 2)
            )
        }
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
            row.addView(
                makeText(
                    displayText,
                    sizeSp = T_PRIMARY,
                    color = if (opt.enabled) (if (isSel) cOnSecondaryContainer else cOnSurface) else cOnSurfaceVariant
                ).apply {
                    alpha = if (opt.enabled) 1f else 0.42f
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                },
                lp(w = 0, weight = 1f)
            )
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
        styleM3Button(cancelBtn, kind = 2, compact = true)
        footer.addView(cancelBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
        container.addView(footer, lp(top = 10))

        showSizedDialog(dialog)
    }

    /** Scans streams off the UI thread if needed before opening per-video Config. */
    private fun openConfigDialog(item: Item) {
        if (item.streamsProbed) {
            showCustomDialog(item)
            return
        }
        val (loadingDialog, container) = createM3Dialog("Video settings", item.name)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(20), dp(8), dp(20))
        }
        box.addView(ProgressBar(this).apply {
            indeterminateTintList = ColorStateList.valueOf(cPrimary)
        }, lp(w = dp(22), h = dp(22), end = 10))
        box.addView(
            makeText("Scanning streams…", sizeSp = T_BODY, color = cOnSurfaceVariant),
            lp(w = LinearLayout.LayoutParams.WRAP_CONTENT)
        )
        container.addView(box, lp())
        showSizedDialog(loadingDialog)

        Thread {
            ConvertManager.ensureStreamsScanned(this, item)
            handler.post {
                val stillOpen = loadingDialog.isShowing
                try { if (stillOpen) loadingDialog.dismiss() } catch (_: Exception) { }
                if (stillOpen && !isFinishing && !isDestroyed) {
                    showCustomDialog(item)
                }
            }
        }.start()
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

        var bufMult = Presets.nearestInt(cur.bufMult, Presets.bufOpts.map { it.first })
        var maxPct = Presets.nearestInt(cur.maxPct, Presets.maxOpts.map { it.first })
        var sharp = cur.sharpScale
        var fit = if (Presets.fitOpts.any { it.first == cur.fit }) cur.fit else "pad"

        var encodingEdited = false
        var selectedPresetLabel = "Presets"
        var videoStream = if (item != null) item.videoStream.coerceAtLeast(0) else 0
        var audioTrack = if (item != null) item.audioTrack.coerceAtLeast(0) else 0

        val (dialog, container) = createM3Dialog(
            title = if (item != null) "Video settings" else "Custom settings",
            subtitle = item?.name
        )

        fun addTwoColRow(target: LinearLayout, label: String, onClick: () -> Unit): TextView {
            if (target.childCount > 0) {
                target.addView(makeDivider(0.38f), lp(h = dp(1)))
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(2), dp(7), dp(2), dp(7))
            }
            row.addView(
                makeText(label, sizeSp = T_PRIMARY, color = cOnSurface).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                },
                lp(w = 0, weight = 1f, end = 10)
            )

            val ripple = ColorStateList.valueOf((cPrimary and 0x00FFFFFF) or 0x26000000)
            val chip = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = RippleDrawable(ripple, shape(cSecondaryContainer, 12), null)
                setPadding(dp(11), dp(7), dp(6), dp(7))
                isClickable = true
                isFocusable = true
                setOnClickListener { onClick() }
            }
            val valView = makeText(sizeSp = T_BODY, color = cOnSecondaryContainer).apply {
                maxWidth = (resources.displayMetrics.widthPixels * 0.44f).toInt()
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            val dropIcon = ImageView(this).apply {
                setImageResource(R.drawable.ic_arrow_drop_down)
                imageTintList = ColorStateList.valueOf(cOnSecondaryContainer)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            chip.addView(valView, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
            chip.addView(dropIcon, lp(w = dp(16), h = dp(16), start = 3))

            row.addView(chip, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
            target.addView(row, lp())
            return valView
        }

        var refreshValues: () -> Unit = {}

        // ---- Top preset selector row (always visible above section tabs) ----
        val presetHeaderBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val loadVal = addTwoColRow(presetHeaderBox, "Select preset to config") {
            val choices = Presets.all.map {
                OptionChoice("${it.name} · ${it.w}×${it.h}, ${it.fps} fps, ${it.vBps / 1000} kbps")
            }
            val selIdx = Presets.all.indexOfFirst { it.name == selectedPresetLabel }
            showOptionPicker(
                title = "Select preset to config",
                options = choices,
                selectedIndex = selIdx,
                tip = Help.configTips["preset"]
            ) { idx ->
                val pr = Presets.all[idx]
                vCodec = if (pr.codec == "mpeg4") "mpeg4" else "h263"
                size = Presets.nearestSize(
                    "${pr.w}x${pr.h}", if (vCodec == "h263") Presets.h263Sizes else Presets.sizeOpts
                )
                fps = Presets.nearestInt(pr.fps, Presets.fpsOpts)
                vkbps = Presets.nearestInt(pr.vBps / 1000, Presets.vBrOpts)
                aCodec = if (pr.aCodec == "aac") "aac" else "amr"
                abr = Presets.nearestAudioBitrate(
                    pr.aBitrate.removeSuffix("k"), Presets.audioBitrateOptions(aCodec)
                )
                sampleRate = Presets.nearestInt(pr.aSampleRate, Presets.sampleRateOptions(aCodec))
                channels = if (aCodec == "aac" && pr.aChannels == 2) 2 else 1
                bufMult = Presets.nearestInt(pr.bufMult, Presets.bufOpts.map { it.first })
                maxPct = Presets.nearestInt(pr.maxPct, Presets.maxOpts.map { it.first })
                sharp = pr.sharpScale
                fit = pr.fit
                encodingEdited = true
                selectedPresetLabel = pr.name
                Toast.makeText(this, "Loaded ${pr.name} values", Toast.LENGTH_SHORT).show()
                refreshValues()
            }
        }
        container.addView(presetHeaderBox, lp(bottom = 10))

        // ---- M3 Segmented pill tabs: [ Video | Quality | Audio ] ----
        var activeTab = 0
        val tabWrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = shape(cSurfaceLow, 999, cOutlineVariant)
            setPadding(dp(3), dp(3), dp(3), dp(3))
        }
        val videoBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val qualityBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val audioBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val tabBoxes = listOf(videoBox, qualityBox, audioBox)
        val tabButtons = mutableListOf<TextView>()

        fun updateTabs() {
            tabButtons.forEachIndexed { idx, tv ->
                val active = (idx == activeTab)
                tv.setTextColor(if (active) cOnPrimary else cOnSurfaceVariant)
                tv.background = if (active) shape(cPrimary, 999) else null
            }
            tabBoxes.forEachIndexed { idx, box ->
                box.visibility = if (idx == activeTab) View.VISIBLE else View.GONE
            }
        }

        listOf("Video", "Quality", "Audio").forEachIndexed { idx, title ->
            val tv = makeText(title, sizeSp = T_BODY, medium = true, color = cOnSurfaceVariant).apply {
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(9), dp(8), dp(9))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (activeTab != idx) {
                        activeTab = idx
                        updateTabs()
                    }
                }
            }
            tabButtons.add(tv)
            tabWrap.addView(tv, lp(w = 0, weight = 1f))
        }
        container.addView(tabWrap, lp(bottom = 10))

        // ---- VIDEO tab ----
        val vStreamVal: TextView? = if (item != null && item.videoInfo.size > 1) {
            addTwoColRow(videoBox, "Video stream") {
                val streams = item.videoInfo
                if (streams.size > 1) {
                    videoStream = videoStream.coerceIn(0, streams.size - 1)
                    val choices = streams.map { OptionChoice(it) }
                    showOptionPicker(
                        title = "Video stream",
                        options = choices,
                        selectedIndex = videoStream,
                        tip = Help.configTips["video_stream"]
                    ) { idx ->
                        videoStream = idx
                        refreshValues()
                    }
                }
            }
        } else null

        val vCodecVal = addTwoColRow(videoBox, "Video codec") {
            val choices = Presets.vCodecOpts.map { OptionChoice(it.second) }
            val sel = Presets.vCodecOpts.indexOfFirst { it.first == vCodec }.coerceAtLeast(0)
            showOptionPicker(
                title = "Video codec",
                options = choices,
                selectedIndex = sel,
                tip = Help.configTips["v_codec"]
            ) { idx ->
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

        val sizeVal = addTwoColRow(videoBox, "Resolution") {
            val choices = Presets.sizeOpts.map { sz ->
                val ok = (vCodec != "h263") || (sz in Presets.h263Sizes)
                OptionChoice(sz.replace('x', '×'), enabled = ok, disabledReason = if (!ok) "not supported" else null)
            }
            val sel = Presets.sizeOpts.indexOf(size).coerceAtLeast(0)
            showOptionPicker(
                title = "Resolution",
                options = choices,
                selectedIndex = sel,
                tip = Help.configTips["resolution"]
            ) { idx ->
                if (Presets.sizeOpts[idx] != size) {
                    size = Presets.sizeOpts[idx]
                    encodingEdited = true
                    refreshValues()
                }
            }
        }

        val fpsVal = addTwoColRow(videoBox, "Frame rate") {
            val choices = Presets.fpsOpts.map { f -> OptionChoice("$f fps") }
            val sel = Presets.fpsOpts.indexOf(fps).coerceAtLeast(0)
            showOptionPicker(
                title = "Frame rate",
                options = choices,
                selectedIndex = sel,
                tip = Help.configTips["fps"]
            ) { idx ->
                if (Presets.fpsOpts[idx] != fps) {
                    fps = Presets.fpsOpts[idx]
                    encodingEdited = true
                    refreshValues()
                }
            }
        }

        val vbrVal = addTwoColRow(videoBox, "Video bitrate") {
            val choices = Presets.vBrOpts.map { OptionChoice("$it kbps") }
            val sel = Presets.vBrOpts.indexOf(vkbps).coerceAtLeast(0)
            showOptionPicker(
                title = "Video bitrate",
                options = choices,
                selectedIndex = sel,
                tip = Help.configTips["v_bitrate"]
            ) { idx ->
                if (Presets.vBrOpts[idx] != vkbps) {
                    vkbps = Presets.vBrOpts[idx]
                    encodingEdited = true
                    refreshValues()
                }
            }
        }

        // ---- QUALITY tab ----
        val bufVal = addTwoColRow(qualityBox, "Quality buffer") {
            val choices = Presets.bufOpts.map { OptionChoice(it.second) }
            val sel = Presets.bufOpts.indexOfFirst { it.first == bufMult }.coerceAtLeast(0)
            showOptionPicker(
                title = "Quality buffer",
                options = choices,
                selectedIndex = sel,
                tip = Help.configTips["buffer"]
            ) { idx ->
                if (Presets.bufOpts[idx].first != bufMult) {
                    bufMult = Presets.bufOpts[idx].first
                    encodingEdited = true
                    refreshValues()
                }
            }
        }

        val maxVal = addTwoColRow(qualityBox, "Peak limit") {
            val choices = Presets.maxOpts.map { OptionChoice(it.second) }
            val sel = Presets.maxOpts.indexOfFirst { it.first == maxPct }.coerceAtLeast(0)
            showOptionPicker(
                title = "Peak limit",
                options = choices,
                selectedIndex = sel,
                tip = Help.configTips["peak"]
            ) { idx ->
                if (Presets.maxOpts[idx].first != maxPct) {
                    maxPct = Presets.maxOpts[idx].first
                    encodingEdited = true
                    refreshValues()
                }
            }
        }

        val scaleVal = addTwoColRow(qualityBox, "Scaling") {
            val choices = Presets.scaleOpts.map { OptionChoice(it.second) }
            val sel = Presets.scaleOpts.indexOfFirst { it.first == sharp }.coerceAtLeast(0)
            showOptionPicker(
                title = "Scaling",
                options = choices,
                selectedIndex = sel,
                tip = Help.configTips["scaling"]
            ) { idx ->
                if (Presets.scaleOpts[idx].first != sharp) {
                    sharp = Presets.scaleOpts[idx].first
                    encodingEdited = true
                    refreshValues()
                }
            }
        }

        val fitVal = addTwoColRow(qualityBox, "Picture fit") {
            val choices = Presets.fitOpts.map { OptionChoice(it.second) }
            val sel = Presets.fitOpts.indexOfFirst { it.first == fit }.coerceAtLeast(0)
            showOptionPicker(
                title = "Picture fit",
                options = choices,
                selectedIndex = sel,
                tip = Help.configTips["fit"]
            ) { idx ->
                if (Presets.fitOpts[idx].first != fit) {
                    fit = Presets.fitOpts[idx].first
                    encodingEdited = true
                    refreshValues()
                }
            }
        }

        // ---- AUDIO tab ----
        val trackVal: TextView? = if (item != null && item.audioInfo.size > 1) {
            addTwoColRow(audioBox, "Audio track") {
                val tracks = item.audioInfo
                if (tracks.size > 1) {
                    audioTrack = audioTrack.coerceIn(0, tracks.size - 1)
                    val choices = tracks.map { OptionChoice(it) }
                    showOptionPicker(
                        title = "Audio track",
                        options = choices,
                        selectedIndex = audioTrack,
                        tip = Help.configTips["audio_track"]
                    ) { idx ->
                        audioTrack = idx
                        refreshValues()
                    }
                }
            }
        } else null

        val aCodecVal = addTwoColRow(audioBox, "Audio codec") {
            val choices = Presets.aCodecOpts.map { OptionChoice(it.second) }
            val sel = Presets.aCodecOpts.indexOfFirst { it.first == aCodec }.coerceAtLeast(0)
            showOptionPicker(
                title = "Audio codec",
                options = choices,
                selectedIndex = sel,
                tip = Help.configTips["a_codec"]
            ) { idx ->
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

        val abrVal = addTwoColRow(audioBox, "Audio bitrate") {
            val opts = Presets.audioBitrateOptions(aCodec)
            val choices = opts.map { OptionChoice("$it kbps") }
            val sel = opts.indexOf(abr).coerceAtLeast(0)
            showOptionPicker(
                title = "Audio bitrate",
                options = choices,
                selectedIndex = sel,
                tip = Help.configTips["a_bitrate"]
            ) { idx ->
                if (opts[idx] != abr) {
                    abr = opts[idx]
                    encodingEdited = true
                    refreshValues()
                }
            }
        }

        val srVal = addTwoColRow(audioBox, "Sample rate") {
            val validSr = Presets.sampleRateOptions(aCodec)
            val choices = Presets.allSampleRateOpts.map { sr ->
                val ok = sr in validSr
                OptionChoice("$sr Hz", enabled = ok, disabledReason = if (!ok) "not supported" else null)
            }
            val sel = Presets.allSampleRateOpts.indexOf(sampleRate).coerceAtLeast(0)
            showOptionPicker(
                title = "Sample rate",
                options = choices,
                selectedIndex = sel,
                tip = Help.configTips["sample_rate"]
            ) { idx ->
                if (Presets.allSampleRateOpts[idx] != sampleRate) {
                    sampleRate = Presets.allSampleRateOpts[idx]
                    encodingEdited = true
                    refreshValues()
                }
            }
        }

        val chVal = addTwoColRow(audioBox, "Channels") {
            val choices = Presets.channelOpts.map { (chCount, label) ->
                val ok = (aCodec == "aac") || (chCount == 1)
                OptionChoice(label, enabled = ok, disabledReason = if (!ok) "not supported" else null)
            }
            val sel = Presets.channelOpts.indexOfFirst { it.first == channels }.coerceAtLeast(0)
            showOptionPicker(
                title = "Channels",
                options = choices,
                selectedIndex = sel,
                tip = Help.configTips["channels"]
            ) { idx ->
                if (Presets.channelOpts[idx].first != channels) {
                    channels = Presets.channelOpts[idx].first
                    encodingEdited = true
                    refreshValues()
                }
            }
        }

        refreshValues = {
            loadVal.text = selectedPresetLabel
            if (item != null && vStreamVal != null && item.videoInfo.isNotEmpty()) {
                val idx = videoStream.coerceIn(0, item.videoInfo.size - 1)
                vStreamVal.text = item.videoInfo[idx]
            }
            if (item != null && trackVal != null && item.audioInfo.isNotEmpty()) {
                val idx = audioTrack.coerceIn(0, item.audioInfo.size - 1)
                trackVal.text = item.audioInfo[idx]
            }
            vCodecVal.text = if (vCodec == "mpeg4") "MPEG-4" else "H.263"
            sizeVal.text = size.replace('x', '×')
            fpsVal.text = "$fps fps"
            vbrVal.text = "$vkbps kbps"
            aCodecVal.text = if (aCodec == "aac") "AAC-LC" else "AMR-NB"
            abrVal.text = "$abr kbps"
            srVal.text = "$sampleRate Hz"
            chVal.text = if (channels == 2) "Stereo" else "Mono"
            bufVal.text = Presets.bufOpts.firstOrNull { it.first == bufMult }?.second ?: "$bufMult×"
            maxVal.text = Presets.maxOpts.firstOrNull { it.first == maxPct }?.second ?: "$maxPct%"
            scaleVal.text = Presets.scaleOpts.firstOrNull { it.first == sharp }?.second ?: "Standard"
            fitVal.text = Presets.fitOpts.firstOrNull { it.first == fit }?.second ?: "Black bars"
        }
        refreshValues()
        updateTabs()

        val rowsBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(videoBox, lp())
            addView(qualityBox, lp())
            addView(audioBox, lp())
        }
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
                    item.videoStream = videoStream
                    item.audioTrack = audioTrack
                    refreshAll()
                    dialog.dismiss()
                }
            }
            styleM3Button(defBtn, kind = 2, compact = true)
            defBtn.setPadding(dp(8), 0, dp(8), 0)
            footer.addView(defBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        footer.addView(View(this), lp(w = 0, h = 1, weight = 1f))

        val cancelBtn = MaterialButton(this).apply {
            text = "Cancel"
            setOnClickListener { dialog.dismiss() }
        }
        styleM3Button(cancelBtn, kind = 2, compact = true)
        footer.addView(cancelBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, end = 6))

        val applyBtn = MaterialButton(this).apply {
            text = "Apply"
            setOnClickListener {
                if (item != null) {
                    if (encodingEdited || item.own != null) {
                        item.own = Presets.build(
                            vCodec, size, fps, vkbps, aCodec, abr, sampleRate, channels,
                            bufMult, maxPct, sharp, fit
                        )
                    }
                    item.videoStream = videoStream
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
                        .putInt("c_buf", bufMult)
                        .putInt("c_max", maxPct)
                        .putBoolean("c_sharp", sharp)
                        .putString("c_fit", fit)
                        .putString("preset", "custom")
                        .apply()
                }
                updatePresetRow()
                refreshAll()
                dialog.dismiss()
            }
        }
        styleM3Button(applyBtn, kind = 0, compact = true)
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
        val body = makeText(message, sizeSp = T_BODY, color = cOnSurfaceVariant).apply {
            setLineSpacing(dp(2).toFloat(), 1.25f)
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
        styleM3Button(cancelBtn, kind = 2, compact = true)
        footer.addView(cancelBtn, lp(w = LinearLayout.LayoutParams.WRAP_CONTENT, end = 6))

        val startAnywayBtn = MaterialButton(this).apply {
            text = "Start anyway"
            setOnClickListener {
                dialog.dismiss()
                beginService()
            }
        }
        styleM3Button(startAnywayBtn, kind = 0, compact = true)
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
