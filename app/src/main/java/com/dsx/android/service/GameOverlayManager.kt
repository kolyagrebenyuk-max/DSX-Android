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
import com.dsx.android.game.GameProfileEngine
import com.dsx.android.game.GameProfilesCatalog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Lightweight, draggable PlayStation 5 Floating Mini-HUD rendered over games (e.g., Tomb Raider 2013).
 * Shows the active weapon & allows 1-tap weapon switching and Torch Flame toggle without leaving the game.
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
            GameProfileEngine.activateGame(GameProfilesCatalog.tombRaider2013, "Активирован через мини-оверлей")
        }

        val density = appCtx.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val root = LinearLayout(appCtx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.argb(225, 11, 16, 30))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.argb(110, 255, 255, 255))
            }
            setPadding(dp(10), dp(7), dp(10), dp(7))
        }

        val header = TextView(appCtx).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            text = "PS5 · Лук ↑"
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

        // Drag or Tap header to expand/collapse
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
            GameProfileEngine.state.collect { st ->
                val w = st.activeWeapon
                val flame = if (st.torchFlameEnabled) " 🔥" else ""
                val instinct = if (st.survivalInstinctActive) " ✨" else ""
                headerText?.text = if (w != null) {
                    "DSX · ${w.shortLabel} ${w.dpadHint}$flame$instinct"
                } else {
                    "DSX · Выкл"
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

        // Bottom quick controls row: Torch Flame + Close Overlay
        val toolsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, 0)
        }

        val torchBtn = TextView(context).apply {
            text = if (st.torchFlameEnabled) "🔥 Факел ВКЛ" else "🔥 Факел"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(if (st.torchFlameEnabled) Color.rgb(8, 14, 30) else Color.WHITE)
            background = GradientDrawable().apply {
                setColor(if (st.torchFlameEnabled) Color.rgb(255, 165, 30) else Color.argb(40, 255, 255, 255))
                cornerRadius = dp(12).toFloat()
            }
            setPadding(dp(10), dp(5), dp(10), dp(5))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = dp(6) }
            setOnClickListener { GameProfileEngine.toggleTorchFlame() }
        }
        toolsRow.addView(torchBtn)

        val syncBtn = TextView(context).apply {
            text = "↻ Синхр"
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
            ).apply { rightMargin = dp(6) }
            setOnClickListener { GameProfileEngine.forceSyncActiveWeapon() }
        }
        toolsRow.addView(syncBtn)

        val closeBtn = TextView(context).apply {
            text = "✕ Скрыть"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(Color.rgb(255, 120, 130))
            background = GradientDrawable().apply {
                setColor(Color.argb(35, 255, 80, 100))
                cornerRadius = dp(12).toFloat()
            }
            setPadding(dp(10), dp(5), dp(10), dp(5))
            setOnClickListener { hide() }
        }
        toolsRow.addView(closeBtn)

        container.addView(toolsRow)

        val statusLine = TextView(context).apply {
            text = "Кнопка: ${st.lastKeySeen} · Guard #${st.keepAliveCount}"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            setTextColor(Color.argb(180, 190, 210, 240))
            setPadding(0, dp(4), 0, 0)
        }
        container.addView(statusLine)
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
