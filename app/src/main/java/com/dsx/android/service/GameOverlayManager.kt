package com.dsx.android.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.dsx.android.data.DsxRuntime
import com.dsx.android.game.GameProfileEngine
import com.dsx.android.game.GameProfilesCatalog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Lightweight, draggable PlayStation 5 Floating Mini-HUD rendered over games (e.g., Tomb Raider 2013)
 * and the Android Home screen.
 * Shows live weapon controls, Torch Flame toggle, 1-tap background BT test pulse, AND real-time
 * diagnostic telemetry (FGS / BT TX / Accessibility / Errors) so nothing fails silently in background!
 */
object GameOverlayManager {

    private var windowManager: WindowManager? = null
    private var rootView: LinearLayout? = null
    private var headerText: TextView? = null
    private var panelContainer: LinearLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var expanded = false

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var observerJob: Job? = null

    fun canDrawOverlay(context: Context): Boolean = Settings.canDrawOverlays(context)

    @SuppressLint("ClickableViewAccessibility")
    fun show(context: Context): Boolean {
        val appCtx = context.applicationContext
        if (!Settings.canDrawOverlays(appCtx)) return false
        if (rootView != null) return true

        val wm = appCtx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager = wm

        if (GameProfileEngine.state.value.activeGame == null) {
            GameProfileEngine.activateGame(GameProfilesCatalog.tombRaider2013, "Активирован через мини-HUD")
        }

        val density = appCtx.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val root = LinearLayout(appCtx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.argb(232, 10, 15, 28))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.argb(120, 255, 255, 255))
            }
            setPadding(dp(10), dp(7), dp(10), dp(7))
        }

        val header = TextView(appCtx).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            text = "DSX · Лук ↑"
        }
        headerText = header
        root.addView(header)

        val panel = LinearLayout(appCtx).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, dp(6), 0, 0)
        }
        panelContainer = panel
        root.addView(panel)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16)
            y = dp(90)
        }
        layoutParams = params

        var initX = 0
        var initY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false
        header.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = params.x
                    initY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 6 || abs(dy) > 6) moved = true
                    params.x = initX + dx
                    params.y = initY + dy
                    runCatching { wm.updateViewLayout(root, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        expanded = !expanded
                        panel.visibility = if (expanded) View.VISIBLE else View.GONE
                        rebuildPanelButtons(appCtx, panel)
                    }
                    true
                }
                else -> false
            }
        }

        wm.addView(root, params)
        rootView = root
        GameProfileEngine.setOverlayVisible(true)

        observerJob?.cancel()
        observerJob = scope.launch {
            combine(
                GameProfileEngine.state,
                DsxRuntime.shizukuBridge.status,
                DsxRuntime.settings
            ) { st, bridge, settings ->
                Triple(st, bridge, settings)
            }.collect { (st, bridge, _) ->
                val w = st.activeWeapon
                val flame = if (st.torchFlameEnabled) " 🔥" else ""
                val instinct = if (st.survivalInstinctActive) " ✨" else ""
                val healthDot = when (bridge.lastTxOk) {
                    false -> " 🔴"
                    true -> " 🟢"
                    null -> ""
                }
                headerText?.text = if (w != null) {
                    "DSX · ${w.shortLabel} ${w.dpadHint}$flame$instinct$healthDot"
                } else {
                    "DSX · Фон$healthDot"
                }
                if (expanded) {
                    panelContainer?.let { rebuildPanelButtons(appCtx, it) }
                }
            }
        }
        return true
    }

    private fun rebuildPanelButtons(context: Context, container: LinearLayout) {
        container.removeAllViews()
        val density = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val st = GameProfileEngine.state.value
        val bridge = DsxRuntime.shizukuBridge.status.value
        val settings = DsxRuntime.settings.value
        val game = st.activeGame ?: GameProfilesCatalog.tombRaider2013

        // Weapon buttons row
        val weaponsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        game.weapons.forEach { weapon ->
            val selected = st.activeWeapon?.id == weapon.id
            val btn = TextView(context).apply {
                text = "${weapon.dpadHint} ${weapon.shortLabel}"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setTextColor(if (selected) Color.rgb(8, 14, 30) else Color.WHITE)
                background = GradientDrawable().apply {
                    setColor(if (selected) Color.WHITE else Color.argb(45, 255, 255, 255))
                    cornerRadius = dp(12).toFloat()
                }
                setPadding(dp(8), dp(5), dp(8), dp(5))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { rightMargin = dp(4) }
                setOnClickListener {
                    GameProfileEngine.selectWeapon(weapon, withEquipTick = true)
                }
            }
            weaponsRow.addView(btn)
        }
        container.addView(weaponsRow)

        // Bottom quick controls row: Torch Flame + BT Test Pulse + Sync + Close
        val toolsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, 0)
        }

        val torchBtn = TextView(context).apply {
            text = if (st.torchFlameEnabled) "🔥 ВКЛ" else "🔥 Факел"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(if (st.torchFlameEnabled) Color.rgb(8, 14, 30) else Color.WHITE)
            background = GradientDrawable().apply {
                setColor(if (st.torchFlameEnabled) Color.rgb(255, 165, 30) else Color.argb(40, 255, 255, 255))
                cornerRadius = dp(12).toFloat()
            }
            setPadding(dp(9), dp(5), dp(9), dp(5))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = dp(5) }
            setOnClickListener { GameProfileEngine.toggleTorchFlame() }
        }
        toolsRow.addView(torchBtn)

        val testBtn = TextView(context).apply {
            text = "📳 Тест BT"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(Color.rgb(46, 229, 157))
            background = GradientDrawable().apply {
                setColor(Color.argb(42, 46, 229, 157))
                cornerRadius = dp(12).toFloat()
            }
            setPadding(dp(9), dp(5), dp(9), dp(5))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = dp(5) }
            setOnClickListener { DsxRuntime.sendBackgroundDiagnosticPulse() }
        }
        toolsRow.addView(testBtn)

        val syncBtn = TextView(context).apply {
            text = "↻"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(Color.rgb(86, 204, 242))
            background = GradientDrawable().apply {
                setColor(Color.argb(40, 86, 204, 242))
                cornerRadius = dp(12).toFloat()
            }
            setPadding(dp(9), dp(5), dp(9), dp(5))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = dp(5) }
            setOnClickListener { GameProfileEngine.forceSyncActiveWeapon() }
        }
        toolsRow.addView(syncBtn)

        val closeBtn = TextView(context).apply {
            text = "✕"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(Color.rgb(255, 120, 130))
            background = GradientDrawable().apply {
                setColor(Color.argb(38, 255, 80, 100))
                cornerRadius = dp(12).toFloat()
            }
            setPadding(dp(9), dp(5), dp(9), dp(5))
            setOnClickListener { hide() }
        }
        toolsRow.addView(closeBtn)

        container.addView(toolsRow)

        val fgsOk = if (settings.backgroundServiceRunning) "✓" else "✗"
        val accOk = if (st.accessibilityEnabled) "✓" else "✗"
        val btMark = when (bridge.lastTxOk) {
            true -> "✓${bridge.txOkCount}"
            false -> "✗(${bridge.txFailCount})"
            null -> "—"
        }

        val statusLine = TextView(context).apply {
            text = "FGS:$fgsOk · BT:$btMark · ACC:$accOk · ${st.dpadTrackerStatus}"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            setTextColor(Color.argb(210, 190, 215, 245))
            setPadding(0, dp(5), 0, 0)
        }
        container.addView(statusLine)

        val err = bridge.lastTxError
        if (!err.isNullOrBlank()) {
            val errLine = TextView(context).apply {
                text = "⚠ $err"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                setTextColor(Color.rgb(255, 110, 120))
                setPadding(0, dp(2), 0, 0)
                maxWidth = dp(280)
            }
            container.addView(errLine)
        }
    }

    fun hide() {
        observerJob?.cancel()
        observerJob = null
        val root = rootView
        val wm = windowManager
        if (root != null && wm != null) {
            runCatching { wm.removeView(root) }
        }
        rootView = null
        headerText = null
        panelContainer = null
        layoutParams = null
        expanded = false
        GameProfileEngine.setOverlayVisible(false)
    }
}
