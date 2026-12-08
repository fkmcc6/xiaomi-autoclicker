package com.mi.autoclicker.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.mi.autoclicker.MainActivity
import com.mi.autoclicker.data.ClickerStateBus
import com.mi.autoclicker.data.ScriptRepository
import com.mi.autoclicker.model.ActionStep
import com.mi.autoclicker.model.ActionType
import com.mi.autoclicker.model.ClickScript
import com.mi.autoclicker.model.EngineRunState
import com.mi.autoclicker.model.ScriptMode
import com.mi.autoclicker.service.AutoClickerAccessibilityService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.roundToInt

class OverlayController(private val service: AutoClickerAccessibilityService) {

    private val windowManager = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val density = service.resources.displayMetrics.density

    private var controlBarRoot: View? = null
    private var controlBarParams: WindowManager.LayoutParams? = null
    private var expandedActionsContainer: LinearLayout? = null
    private var btnStartPause: TextView? = null
    private var btnRecord: TextView? = null
    private var tvBadgeMini: TextView? = null
    private var isCollapsed = false

    private var connectorView: TargetConnectorOverlayView? = null
    private val targetBadgeEntries = mutableListOf<BadgeHolder>()

    private var recorderView: GestureRecorderView? = null
    private var recorderParams: WindowManager.LayoutParams? = null
    private var recordingTopPill: View? = null
    private var tvRecordingInfo: TextView? = null
    private val recordedStepsBuffer = mutableListOf<ActionStep>()

    private var activeFloatingDialog: View? = null

    private data class BadgeHolder(
        val stepId: String,
        val isSwipeEnd: Boolean,
        val view: TargetBadgeView,
        val params: WindowManager.LayoutParams
    )

    private fun dp(value: Float): Int = (value * density).roundToInt()

    private fun baseOverlayFlags(touchable: Boolean, focusable: Boolean = false): Int {
        var flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        if (!focusable) {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        if (!touchable) {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        return flags
    }

    private fun applyCutoutShortEdges(params: WindowManager.LayoutParams) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    fun showControlBar() {
        if (controlBarRoot != null) {
            ClickerStateBus.setOverlayVisible(true)
            refreshControlBarState()
            return
        }

        ensureConnectorOverlay()

        val root = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
            background = roundedBg("#E61A1D24", cornerDp = 18f, strokeColor = "#44FF6900")
        }

        // 顶部拖拽与折叠切换手柄
        val header = TextView(service).apply {
            text = "⚡ 连点器"
            setTextColor(Color.parseColor("#FFFF8A3D"))
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(8f), dp(5f), dp(8f), dp(5f))
            background = roundedBg("#26FF6900", cornerDp = 12f)
        }
        tvBadgeMini = header
        root.addView(
            header,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        val actionsCol = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(6f), 0, 0)
        }
        expandedActionsContainer = actionsCol

        val startBtn = makeControlButton("▶ 开始", "#FF00C853") {
            service.toggleStartOrPause()
        }
        btnStartPause = startBtn
        actionsCol.addView(startBtn, btnLayoutParams())

        val recBtn = makeControlButton("● 录制", "#FFFF5252") {
            startGestureRecording()
        }
        btnRecord = recBtn
        actionsCol.addView(recBtn, btnLayoutParams())

        actionsCol.addView(
            makeControlButton("+ 点击", "#FF2979FF") {
                if (ClickerStateBus.runState.value == EngineRunState.IDLE) {
                    addClickTarget()
                }
            },
            btnLayoutParams()
        )

        actionsCol.addView(
            makeControlButton("+ 滑动", "#FF00BFA5") {
                if (ClickerStateBus.runState.value == EngineRunState.IDLE) {
                    addSwipeTarget()
                }
            },
            btnLayoutParams()
        )

        actionsCol.addView(
            makeControlButton("💾 保存", "#FF7C4DFF") {
                if (ClickerStateBus.runState.value == EngineRunState.IDLE) {
                    showSaveCurrentScriptDialog()
                }
            },
            btnLayoutParams()
        )

        actionsCol.addView(
            makeControlButton("🗑 清空", "#FF546E7A") {
                if (ClickerStateBus.runState.value == EngineRunState.IDLE) {
                    clearAllTargetsAndActiveScript()
                }
            },
            btnLayoutParams()
        )

        actionsCol.addView(
            makeControlButton("🏠 主页", "#FF455A64") {
                val intent = Intent(service, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                runCatching { service.startActivity(intent) }
            },
            btnLayoutParams()
        )

        actionsCol.addView(
            makeControlButton("✕ 关闭", "#FF37474F") {
                service.hideFloatingPanel()
            },
            btnLayoutParams()
        )

        root.addView(actionsCol)

        val (_, screenH) = service.getRealScreenSize()
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            baseOverlayFlags(touchable = true),
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(10f)
            y = (screenH * 0.22f).roundToInt()
            applyCutoutShortEdges(this)
        }

        attachHeaderDragAndCollapse(header, root, params)

        runCatching {
            windowManager.addView(root, params)
            controlBarRoot = root
            controlBarParams = params
            ClickerStateBus.setOverlayVisible(true)
            refreshControlBarState()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachHeaderDragAndCollapse(
        handle: View,
        root: View,
        params: WindowManager.LayoutParams
    ) {
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var dragged = false

        handle.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    dragged = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!dragged && hypot(dx, dy) > dp(5f)) {
                        dragged = true
                    }
                    if (dragged) {
                        val (sw, sh) = service.getRealScreenSize()
                        params.x = (startX + dx).roundToInt().coerceIn(0, (sw - root.width).coerceAtLeast(0))
                        params.y = (startY + dy).roundToInt().coerceIn(dp(24f), (sh - root.height).coerceAtLeast(dp(48f)))
                        runCatching { windowManager.updateViewLayout(root, params) }
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (!dragged) {
                        isCollapsed = !isCollapsed
                        expandedActionsContainer?.visibility = if (isCollapsed) View.GONE else View.VISIBLE
                        tvBadgeMini?.text = if (isCollapsed) "⚡展开" else "⚡收起"
                        runCatching { windowManager.updateViewLayout(root, params) }
                    } else {
                        // 自动贴近左右屏幕边缘
                        val (sw, _) = service.getRealScreenSize()
                        val centerX = params.x + root.width / 2
                        params.x = if (centerX < sw / 2) dp(6f) else (sw - root.width - dp(6f)).coerceAtLeast(0)
                        runCatching { windowManager.updateViewLayout(root, params) }
                    }
                    true
                }

                else -> false
            }
        }
    }

    private fun btnLayoutParams(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(dp(74f), dp(34f)).apply {
            topMargin = dp(5f)
        }
    }

    private fun makeControlButton(label: String, hexColor: String, onClick: () -> Unit): TextView {
        return TextView(service).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = roundedBg(hexColor, cornerDp = 10f)
            setOnClickListener { onClick() }
        }
    }

    private fun roundedBg(
        fillHex: String,
        cornerDp: Float,
        strokeColor: String? = null
    ): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(cornerDp).toFloat()
            setColor(Color.parseColor(fillHex))
            if (strokeColor != null) {
                setStroke(dp(1.2f), Color.parseColor(strokeColor))
            }
        }
    }

    fun refreshControlBarState() {
        val state = ClickerStateBus.runState.value
        when (state) {
            EngineRunState.RUNNING -> {
                btnStartPause?.text = "⏸ 暂停"
                btnStartPause?.background = roundedBg("#FFFF5252", 10f)
            }
            EngineRunState.RECORDING -> {
                btnStartPause?.text = "✓ 完成"
                btnStartPause?.background = roundedBg("#FFFF9100", 10f)
            }
            EngineRunState.IDLE -> {
                btnStartPause?.text = "▶ 开始"
                btnStartPause?.background = roundedBg("#FF00C853", 10f)
            }
        }
    }

    private fun ensureConnectorOverlay() {
        if (connectorView != null) return
        val view = TargetConnectorOverlayView(service)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            baseOverlayFlags(touchable = false) or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            applyCutoutShortEdges(this)
        }
        runCatching {
            windowManager.addView(view, params)
            connectorView = view
        }
    }

    fun addClickTarget() {
        ClickerStateBus.setActiveRecordedScript(null)
        val (sw, sh) = service.getRealScreenSize()
        val settings = ScriptRepository.settings.value
        val count = ClickerStateBus.liveTargets.value.size
        val offset = (count % 6) * dp(28f)
        val step = ActionStep(
            type = ActionType.CLICK,
            x = (sw / 2f + offset).coerceIn(dp(40f).toFloat(), (sw - dp(40f)).toFloat()),
            y = (sh / 2f + offset).coerceIn(dp(80f).toFloat(), (sh - dp(80f)).toFloat()),
            durationMs = settings.defaultPressDurationMs,
            delayAfterMs = settings.defaultClickIntervalMs
        )
        val updated = ClickerStateBus.liveTargets.value + step
        ClickerStateBus.updateLiveTargets(updated)
        spawnBadgesForStep(step, updated.size)
        connectorView?.updateSteps(updated)
        bringControlBarToFront()
    }

    fun addSwipeTarget() {
        ClickerStateBus.setActiveRecordedScript(null)
        val (sw, sh) = service.getRealScreenSize()
        val settings = ScriptRepository.settings.value
        val count = ClickerStateBus.liveTargets.value.size
        val shift = (count % 4) * dp(24f)
        val step = ActionStep(
            type = ActionType.SWIPE,
            x = (sw * 0.5f + shift).coerceIn(dp(50f).toFloat(), (sw - dp(50f)).toFloat()),
            y = (sh * 0.65f).coerceIn(dp(100f).toFloat(), (sh - dp(100f)).toFloat()),
            endX = (sw * 0.5f + shift).coerceIn(dp(50f).toFloat(), (sw - dp(50f)).toFloat()),
            endY = (sh * 0.35f).coerceIn(dp(100f).toFloat(), (sh - dp(100f)).toFloat()),
            durationMs = settings.defaultSwipeDurationMs,
            delayAfterMs = settings.defaultClickIntervalMs.coerceAtLeast(250L)
        )
        val updated = ClickerStateBus.liveTargets.value + step
        ClickerStateBus.updateLiveTargets(updated)
        spawnBadgesForStep(step, updated.size)
        connectorView?.updateSteps(updated)
        bringControlBarToFront()
    }

    fun loadTargetSteps(steps: List<ActionStep>) {
        clearTargetViewsOnly()
        ensureConnectorOverlay()
        ClickerStateBus.updateLiveTargets(steps)
        steps.forEachIndexed { idx, step ->
            spawnBadgesForStep(step, idx + 1)
        }
        connectorView?.updateSteps(steps)
        bringControlBarToFront()
    }

    private fun spawnBadgesForStep(step: ActionStep, indexOneBased: Int) {
        ensureConnectorOverlay()
        val badgeRadius = dp(22f)

        if (step.type == ActionType.CLICK) {
            val params = WindowManager.LayoutParams(
                dp(44f),
                dp(44f),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                baseOverlayFlags(touchable = true) or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = (step.x - badgeRadius).roundToInt()
                y = (step.y - badgeRadius).roundToInt()
                applyCutoutShortEdges(this)
            }
            val view = TargetBadgeView(
                context = service,
                stepId = step.id,
                isSwipeEnd = false,
                badgeText = indexOneBased.toString(),
                windowManager = windowManager,
                layoutParams = params,
                onMoved = { cx, cy -> updateStepCoordinate(step.id, isEnd = false, cx = cx, cy = cy) },
                onTapped = { showStepEditDialog(step.id) }
            )
            runCatching {
                windowManager.addView(view, params)
                targetBadgeEntries.add(BadgeHolder(step.id, false, view, params))
            }
        } else if (step.type == ActionType.SWIPE) {
            val startParams = WindowManager.LayoutParams(
                dp(44f),
                dp(44f),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                baseOverlayFlags(touchable = true) or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = (step.x - badgeRadius).roundToInt()
                y = (step.y - badgeRadius).roundToInt()
                applyCutoutShortEdges(this)
            }
            val startView = TargetBadgeView(
                context = service,
                stepId = step.id,
                isSwipeEnd = false,
                badgeText = "${indexOneBased}起",
                windowManager = windowManager,
                layoutParams = startParams,
                onMoved = { cx, cy -> updateStepCoordinate(step.id, isEnd = false, cx = cx, cy = cy) },
                onTapped = { showStepEditDialog(step.id) }
            )

            val endParams = WindowManager.LayoutParams(
                dp(44f),
                dp(44f),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                baseOverlayFlags(touchable = true) or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = (step.endX - badgeRadius).roundToInt()
                y = (step.endY - badgeRadius).roundToInt()
                applyCutoutShortEdges(this)
            }
            val endView = TargetBadgeView(
                context = service,
                stepId = step.id,
                isSwipeEnd = true,
                badgeText = "${indexOneBased}终",
                windowManager = windowManager,
                layoutParams = endParams,
                onMoved = { cx, cy -> updateStepCoordinate(step.id, isEnd = true, cx = cx, cy = cy) },
                onTapped = { showStepEditDialog(step.id) }
            )

            runCatching {
                windowManager.addView(startView, startParams)
                targetBadgeEntries.add(BadgeHolder(step.id, false, startView, startParams))
                windowManager.addView(endView, endParams)
                targetBadgeEntries.add(BadgeHolder(step.id, true, endView, endParams))
            }
        }
    }

    private fun updateStepCoordinate(stepId: String, isEnd: Boolean, cx: Float, cy: Float) {
        val updated = ClickerStateBus.liveTargets.value.map { s ->
            if (s.id != stepId) s
            else if (isEnd) s.copy(endX = cx, endY = cy)
            else s.copy(x = cx, y = cy)
        }
        ClickerStateBus.updateLiveTargets(updated)
        connectorView?.updateSteps(updated)
    }

    private fun renumberBadges() {
        val currentSteps = ClickerStateBus.liveTargets.value
        currentSteps.forEachIndexed { index, step ->
            val num = index + 1
            targetBadgeEntries.filter { it.stepId == step.id }.forEach { holder ->
                if (step.type == ActionType.CLICK) {
                    holder.view.setLabel(num.toString())
                } else {
                    holder.view.setLabel(if (holder.isSwipeEnd) "${num}终" else "${num}起")
                }
            }
        }
        connectorView?.updateSteps(currentSteps)
    }

    fun setTargetMarkersTouchable(touchable: Boolean) {
        val alphaVal = if (touchable) 1.0f else 0.45f
        for (holder in targetBadgeEntries) {
            holder.view.alpha = alphaVal
            holder.params.flags = baseOverlayFlags(touchable = touchable) or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            runCatching { windowManager.updateViewLayout(holder.view, holder.params) }
        }
        connectorView?.alpha = alphaVal
    }

    fun clearTargetViewsOnly() {
        targetBadgeEntries.forEach { holder ->
            runCatching { windowManager.removeView(holder.view) }
        }
        targetBadgeEntries.clear()
        ClickerStateBus.updateLiveTargets(emptyList())
        connectorView?.updateSteps(emptyList())
    }

    fun clearAllTargetsAndActiveScript() {
        clearTargetViewsOnly()
        ClickerStateBus.setActiveRecordedScript(null)
        ClickerStateBus.setStatusBanner("已清空靶点与脚本")
        Toast.makeText(service, "已清空屏幕靶点与待回放脚本", Toast.LENGTH_SHORT).show()
    }

    private fun bringControlBarToFront() {
        val root = controlBarRoot ?: return
        val params = controlBarParams ?: return
        runCatching {
            windowManager.removeView(root)
            windowManager.addView(root, params)
        }
    }

    // ==================== 手势轨迹录制模块 ====================

    fun startGestureRecording() {
        if (ClickerStateBus.runState.value != EngineRunState.IDLE) {
            service.stopAll()
        }
        dismissFloatingDialog()
        clearTargetViewsOnly()
        recordedStepsBuffer.clear()

        // 隐藏主悬浮控制条，避免遮挡录制区域；改用顶部小巧录制胶囊条
        controlBarRoot?.visibility = View.GONE

        val recView = GestureRecorderView(service) { capturedStep ->
            recordedStepsBuffer.add(capturedStep)
            updateRecordingPillText()

            val passThrough = ScriptRepository.settings.value.autoPassThroughOnRecord
            if (passThrough) {
                setRecorderTouchable(false, "正在透传第 ${recordedStepsBuffer.size} 步...")
                service.replaySingleStepPassThrough(capturedStep) {
                    setRecorderTouchable(true)
                    updateRecordingPillText()
                }
            }
        }
        recView.resetSession()

        val recParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            baseOverlayFlags(touchable = true) or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            applyCutoutShortEdges(this)
        }

        val pill = buildRecordingTopPill()
        val pillParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            baseOverlayFlags(touchable = true),
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(36f)
            applyCutoutShortEdges(this)
        }

        runCatching {
            windowManager.addView(recView, recParams)
            windowManager.addView(pill, pillParams)
            recorderView = recView
            recorderParams = recParams
            recordingTopPill = pill
            ClickerStateBus.setRunState(EngineRunState.RECORDING, "正在录制屏幕手势（点击/滑动）")
            refreshControlBarState()
        }
    }

    private fun buildRecordingTopPill(): View {
        val bar = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12f), dp(7f), dp(12f), dp(7f))
            background = roundedBg("#EE1A1D24", cornerDp = 22f, strokeColor = "#FFFF6900")
        }

        val info = TextView(service).apply {
            text = "● 录制中 (0步) 请点击或滑动"
            setTextColor(Color.WHITE)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, dp(10f), 0)
        }
        tvRecordingInfo = info
        bar.addView(info)

        val finishBtn = TextView(service).apply {
            text = "✓ 完成"
            setTextColor(Color.WHITE)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(10f), dp(5f), dp(10f), dp(5f))
            background = roundedBg("#FF00C853", cornerDp = 14f)
            setOnClickListener { finishRecording(save = true) }
        }
        bar.addView(finishBtn)

        val cancelBtn = TextView(service).apply {
            text = "✕ 取消"
            setTextColor(Color.WHITE)
            textSize = 12f
            setPadding(dp(10f), dp(5f), dp(10f), dp(5f))
            background = roundedBg("#FF546E7A", cornerDp = 14f)
            setOnClickListener { finishRecording(save = false) }
        }
        val cancelLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            leftMargin = dp(6f)
        }
        bar.addView(cancelBtn, cancelLp)

        return bar
    }

    private fun setRecorderTouchable(touchable: Boolean, customHint: String? = null) {
        val view = recorderView ?: return
        val params = recorderParams ?: return
        view.isPassThroughBusy = !touchable
        params.flags = baseOverlayFlags(touchable = touchable) or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        runCatching { windowManager.updateViewLayout(view, params) }
        if (customHint != null) {
            tvRecordingInfo?.text = customHint
        }
    }

    private fun updateRecordingPillText() {
        tvRecordingInfo?.text = "● 录制中 (${recordedStepsBuffer.size}步) 点击✓完成"
    }

    fun finishRecording(save: Boolean) {
        val captured = recordedStepsBuffer.toList()
        cancelRecordingInternal()
        ClickerStateBus.setRunState(EngineRunState.IDLE, "待命中")
        refreshControlBarState()

        if (!save) {
            Toast.makeText(service, "已取消手势录制", Toast.LENGTH_SHORT).show()
            return
        }

        if (captured.isEmpty()) {
            Toast.makeText(service, "未录制到任何手势操作", Toast.LENGTH_SHORT).show()
            return
        }

        val timeTag = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        val script = ClickScript(
            name = "手势录制 $timeTag (${captured.size}步)",
            mode = ScriptMode.RECORDED_MACRO,
            steps = captured,
            loopCount = 0,
            loopIntervalMs = 400L,
            playbackSpeed = 1.0f
        )
        ScriptRepository.saveScript(script)
        ClickerStateBus.setActiveRecordedScript(script)
        ClickerStateBus.setStatusBanner("录制完成并已保存：${script.name}")
        Toast.makeText(
            service,
            "已保存 ${captured.size} 步手势！点击悬浮窗「▶ 开始」即可循环回放",
            Toast.LENGTH_LONG
        ).show()
    }

    fun cancelRecordingInternal() {
        recorderView?.let { runCatching { windowManager.removeView(it) } }
        recordingTopPill?.let { runCatching { windowManager.removeView(it) } }
        recorderView = null
        recorderParams = null
        recordingTopPill = null
        tvRecordingInfo = null
        recordedStepsBuffer.clear()
        controlBarRoot?.visibility = View.VISIBLE
    }

    // ==================== 悬浮弹窗（靶点参数编辑 / 保存脚本） ====================

    private fun showStepEditDialog(stepId: String) {
        if (ClickerStateBus.runState.value != EngineRunState.IDLE) return
        val step = ClickerStateBus.liveTargets.value.find { it.id == stepId } ?: return
        dismissFloatingDialog()

        val card = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18f), dp(16f), dp(18f), dp(16f))
            background = roundedBg("#F21E222B", cornerDp = 16f, strokeColor = "#66FF6900")
        }

        val title = TextView(service).apply {
            text = if (step.type == ActionType.CLICK) "编辑点击靶点参数" else "编辑滑动靶点参数"
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
        }
        card.addView(title)

        val lblInterval = TextView(service).apply {
            text = "动作后间隔 (毫秒 ms，最低 15)："
            setTextColor(Color.parseColor("#B0BEC5"))
            textSize = 12.5f
            setPadding(0, dp(10f), 0, dp(4f))
        }
        card.addView(lblInterval)

        val etInterval = EditText(service).apply {
            setText(step.delayAfterMs.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            setPadding(dp(10f), dp(6f), dp(10f), dp(6f))
            background = roundedBg("#FF2C313C", cornerDp = 8f)
        }
        card.addView(etInterval)

        val lblDuration = TextView(service).apply {
            text = if (step.type == ActionType.CLICK) "按压持续时长 (毫秒 ms)：" else "滑动总耗时 (毫秒 ms)："
            setTextColor(Color.parseColor("#B0BEC5"))
            textSize = 12.5f
            setPadding(0, dp(10f), 0, dp(4f))
        }
        card.addView(lblDuration)

        val etDuration = EditText(service).apply {
            setText(step.durationMs.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
            setTextColor(Color.WHITE)
            setPadding(dp(10f), dp(6f), dp(10f), dp(6f))
            background = roundedBg("#FF2C313C", cornerDp = 8f)
        }
        card.addView(etDuration)

        val btnRow = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(14f), 0, 0)
        }

        val delBtn = makeDialogBtn("删除此点", "#FFD32F2F") {
            val remaining = ClickerStateBus.liveTargets.value.filterNot { it.id == stepId }
            ClickerStateBus.updateLiveTargets(remaining)
            val toRemove = targetBadgeEntries.filter { it.stepId == stepId }
            toRemove.forEach { runCatching { windowManager.removeView(it.view) } }
            targetBadgeEntries.removeAll(toRemove)
            renumberBadges()
            dismissFloatingDialog()
        }
        btnRow.addView(delBtn)

        val cancelBtn = makeDialogBtn("取消", "#FF546E7A") {
            dismissFloatingDialog()
        }.apply {
            (layoutParams as? LinearLayout.LayoutParams)?.leftMargin = dp(8f)
        }
        btnRow.addView(cancelBtn, dialogBtnLp())

        val saveBtn = makeDialogBtn("确定", "#FFFF6900") {
            val newInterval = etInterval.text.toString().toLongOrNull()?.coerceIn(15L, 3_600_000L)
                ?: step.delayAfterMs
            val minDur = if (step.type == ActionType.CLICK) 15L else 40L
            val newDuration = etDuration.text.toString().toLongOrNull()?.coerceIn(minDur, 55_000L)
                ?: step.durationMs
            val updated = ClickerStateBus.liveTargets.value.map {
                if (it.id == stepId) it.copy(delayAfterMs = newInterval, durationMs = newDuration) else it
            }
            ClickerStateBus.updateLiveTargets(updated)
            dismissFloatingDialog()
        }
        btnRow.addView(saveBtn, dialogBtnLp())

        card.addView(btnRow)
        presentFloatingDialogCard(card)
    }

    private fun showSaveCurrentScriptDialog() {
        val targets = ClickerStateBus.liveTargets.value
        val activeMacro = ClickerStateBus.activeRecordedScript.value
        if (targets.isEmpty() && activeMacro == null) {
            Toast.makeText(service, "当前没有可保存的屏幕靶点或录制脚本", Toast.LENGTH_SHORT).show()
            return
        }
        dismissFloatingDialog()

        val card = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18f), dp(16f), dp(18f), dp(16f))
            background = roundedBg("#F21E222B", cornerDp = 16f, strokeColor = "#66FF6900")
        }

        val title = TextView(service).apply {
            text = "保存连点方案到脚本库"
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
        }
        card.addView(title)

        val defaultName = if (targets.isNotEmpty()) {
            "多点方案 (${targets.size}步)"
        } else {
            activeMacro?.name ?: "录制方案"
        }

        val etName = EditText(service).apply {
            setText(defaultName)
            setTextColor(Color.WHITE)
            setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
            background = roundedBg("#FF2C313C", cornerDp = 8f)
        }
        val etLp = LinearLayout.LayoutParams(
            dp(230f),
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12f) }
        card.addView(etName, etLp)

        val btnRow = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(14f), 0, 0)
        }

        btnRow.addView(makeDialogBtn("取消", "#FF546E7A") { dismissFloatingDialog() })
        btnRow.addView(
            makeDialogBtn("保存", "#FFFF6900") {
                val finalName = etName.text.toString().trim().ifBlank { defaultName }
                val script = if (targets.isNotEmpty()) {
                    ClickScript(
                        name = finalName,
                        mode = ScriptMode.TARGET_POINTS,
                        steps = targets
                    )
                } else {
                    activeMacro!!.copy(name = finalName)
                }
                ScriptRepository.saveScript(script)
                Toast.makeText(service, "已保存脚本「$finalName」", Toast.LENGTH_SHORT).show()
                dismissFloatingDialog()
            },
            dialogBtnLp()
        )

        card.addView(btnRow)
        presentFloatingDialogCard(card)
    }

    private fun dialogBtnLp(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            leftMargin = dp(8f)
        }
    }

    private fun makeDialogBtn(label: String, colorHex: String, onClick: () -> Unit): TextView {
        return TextView(service).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(12f), dp(7f), dp(12f), dp(7f))
            background = roundedBg(colorHex, cornerDp = 8f)
            setOnClickListener { onClick() }
        }
    }

    private fun presentFloatingDialogCard(card: View) {
        val params = WindowManager.LayoutParams(
            dp(275f),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            baseOverlayFlags(touchable = true, focusable = true) or
                WindowManager.LayoutParams.FLAG_DIM_BEHIND,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
            dimAmount = 0.45f
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
        }
        runCatching {
            windowManager.addView(card, params)
            activeFloatingDialog = card
        }
    }

    private fun dismissFloatingDialog() {
        activeFloatingDialog?.let { runCatching { windowManager.removeView(it) } }
        activeFloatingDialog = null
    }

    fun hideAllOverlays() {
        dismissFloatingDialog()
        cancelRecordingInternal()
        clearTargetViewsOnly()
        connectorView?.let { runCatching { windowManager.removeView(it) } }
        connectorView = null
        controlBarRoot?.let { runCatching { windowManager.removeView(it) } }
        controlBarRoot = null
        controlBarParams = null
        ClickerStateBus.setOverlayVisible(false)
    }

    fun destroyAll() {
        hideAllOverlays()
    }
}
