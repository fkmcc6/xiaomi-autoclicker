package com.mi.autoclicker.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.os.Build
import android.util.DisplayMetrics
import android.view.KeyEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import com.mi.autoclicker.data.ClickerStateBus
import com.mi.autoclicker.data.ScriptRepository
import com.mi.autoclicker.model.ActionStep
import com.mi.autoclicker.model.ActionType
import com.mi.autoclicker.model.ClickScript
import com.mi.autoclicker.model.EngineRunState
import com.mi.autoclicker.model.PathPoint
import com.mi.autoclicker.model.ScriptMode
import com.mi.autoclicker.overlay.OverlayController
import com.mi.autoclicker.util.XiaomiPermissionHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlin.random.Random

class AutoClickerAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: AutoClickerAccessibilityService? = null
            private set
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var executionJob: Job? = null
    lateinit var overlayController: OverlayController
        private set

    override fun onServiceConnected() {
        super.onServiceConnected()
        ScriptRepository.init(applicationContext)
        overlayController = OverlayController(this)
        instance = this
        ClickerStateBus.setServiceConnected(true)
        ClickerStateBus.setStatusBanner("无障碍服务已就绪")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // 仅使用无障碍手势分发与物理按键急停，不读取用户窗口隐私文本
    }

    override fun onInterrupt() {
        stopAll("无障碍服务被系统中断")
    }

    override fun onKeyEvent(event: KeyEvent?): Boolean {
        if (event == null) return false
        val settings = ScriptRepository.settings.value
        if (settings.volumeDownEmergencyStop &&
            event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN &&
            event.action == KeyEvent.ACTION_DOWN
        ) {
            val state = ClickerStateBus.runState.value
            if (state == EngineRunState.RUNNING || state == EngineRunState.RECORDING) {
                stopAll("已按音量减键紧急停止")
                Toast.makeText(this, "已紧急停止连点/录制", Toast.LENGTH_SHORT).show()
                return true
            }
        }
        return super.onKeyEvent(event)
    }

    override fun onDestroy() {
        stopAll("服务已关闭")
        if (::overlayController.isInitialized) {
            overlayController.destroyAll()
        }
        KeepAliveForegroundService.stop(this)
        ClickerStateBus.setServiceConnected(false)
        instance = null
        serviceScope.cancel()
        super.onDestroy()
    }

    fun showFloatingPanel(): Boolean {
        if (!XiaomiPermissionHelper.canDrawOverlays(this)) {
            Toast.makeText(this, "请先开启“显示悬浮窗”权限", Toast.LENGTH_SHORT).show()
            return false
        }
        KeepAliveForegroundService.start(this)
        overlayController.showControlBar()
        return true
    }

    fun hideFloatingPanel() {
        stopAll("悬浮窗已关闭")
        overlayController.hideAllOverlays()
        KeepAliveForegroundService.stop(this)
    }

    fun loadAndPrepareScript(script: ClickScript) {
        stopAll()
        if (!showFloatingPanel()) return
        if (script.mode == ScriptMode.TARGET_POINTS) {
            ClickerStateBus.setActiveRecordedScript(null)
            overlayController.loadTargetSteps(script.steps)
            ClickerStateBus.setStatusBanner("已加载靶点脚本：${script.name}")
            Toast.makeText(this, "已加载 ${script.steps.size} 个靶点到屏幕", Toast.LENGTH_SHORT).show()
        } else {
            overlayController.clearTargetViewsOnly()
            ClickerStateBus.setActiveRecordedScript(script)
            ClickerStateBus.setStatusBanner("已装载录制脚本：${script.name}（点击悬浮窗 ▶ 开始回放）")
            Toast.makeText(this, "已装载录制脚本「${script.name}」，点击悬浮窗开始即可回放", Toast.LENGTH_SHORT).show()
        }
    }

    fun toggleStartOrPause() {
        if (ClickerStateBus.runState.value == EngineRunState.RUNNING) {
            stopAll("已暂停执行")
            return
        }
        if (ClickerStateBus.runState.value == EngineRunState.RECORDING) {
            overlayController.finishRecording(save = true)
            return
        }

        // 优先判断屏幕上是否有靶点，否则执行当前装载的录制脚本
        val targets = ClickerStateBus.liveTargets.value
        val activeMacro = ClickerStateBus.activeRecordedScript.value
        when {
            targets.isNotEmpty() -> {
                val adhocScript = ClickScript(
                    name = "屏幕靶点连点",
                    mode = ScriptMode.TARGET_POINTS,
                    steps = targets,
                    loopCount = 0,
                    loopIntervalMs = 20L,
                    playbackSpeed = 1.0f
                )
                startScriptExecution(adhocScript, isLiveTargetMode = true)
            }
            activeMacro != null && activeMacro.steps.isNotEmpty() -> {
                startScriptExecution(activeMacro, isLiveTargetMode = false)
            }
            else -> {
                Toast.makeText(this, "请先点击「+点击 / +滑动」添加靶点，或点击「录制」录制手势", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun startScriptExecution(script: ClickScript, isLiveTargetMode: Boolean = false) {
        executionJob?.cancel()
        ClickerStateBus.resetCounters()
        ClickerStateBus.setRunState(EngineRunState.RUNNING, "正在运行：${script.name}")
        if (::overlayController.isInitialized) {
            overlayController.setTargetMarkersTouchable(false)
            overlayController.refreshControlBarState()
        }

        executionJob = serviceScope.launch {
            try {
                // 给悬浮窗切换不可触摸状态留出 60ms 窗口刷新帧时间
                delay(60L)
                var cycle = 0
                val maxLoops = script.loopCount // 0 表示无限循环
                val speed = script.playbackSpeed.coerceIn(0.25f, 5.0f)

                while (isActive && (maxLoops == 0 || cycle < maxLoops)) {
                    val stepsSnapshot = if (isLiveTargetMode) {
                        ClickerStateBus.liveTargets.value
                    } else {
                        script.steps
                    }
                    if (stepsSnapshot.isEmpty()) break

                    for (step in stepsSnapshot) {
                        if (!isActive) break
                        val settings = ScriptRepository.settings.value

                        if (step.delayBeforeMs > 0L) {
                            val preWait = (step.delayBeforeMs / speed).toLong().coerceAtLeast(10L)
                            delay(preWait)
                        }
                        if (!isActive) break

                        dispatchStepSuspend(step = step, speed = speed, applyRandom = true)
                        ClickerStateBus.incrementAction()

                        val jitter = if (settings.randomJitterMs > 0L) {
                            Random.nextLong(0L, settings.randomJitterMs + 1L)
                        } else {
                            0L
                        }
                        val postWait = ((step.delayAfterMs / speed).toLong() + jitter).coerceAtLeast(15L)
                        delay(postWait)
                    }

                    cycle++
                    ClickerStateBus.incrementCycle()
                    if (script.loopIntervalMs > 0L && (maxLoops == 0 || cycle < maxLoops)) {
                        delay((script.loopIntervalMs / speed).toLong().coerceAtLeast(10L))
                    }
                }
            } finally {
                ClickerStateBus.setRunState(EngineRunState.IDLE, "执行结束 / 待命中")
                if (::overlayController.isInitialized) {
                    overlayController.setTargetMarkersTouchable(true)
                    overlayController.refreshControlBarState()
                }
            }
        }
    }

    fun stopAll(reason: String = "已停止") {
        executionJob?.cancel()
        executionJob = null
        if (::overlayController.isInitialized) {
            if (ClickerStateBus.runState.value == EngineRunState.RECORDING) {
                overlayController.cancelRecordingInternal()
            }
            overlayController.setTargetMarkersTouchable(true)
        }
        ClickerStateBus.setRunState(EngineRunState.IDLE, reason)
        if (::overlayController.isInitialized) {
            overlayController.refreshControlBarState()
        }
    }

    /**
     * 录制手势时，松手后自动透传重放一次真实手势到底层应用
     */
    fun replaySingleStepPassThrough(step: ActionStep, onComplete: () -> Unit) {
        serviceScope.launch {
            delay(35L)
            dispatchStepSuspend(step = step, speed = 1.0f, applyRandom = false)
            delay(45L)
            onComplete()
        }
    }

    fun getRealScreenSize(): Pair<Int, Int> {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.maximumWindowMetrics.bounds
            bounds.width().coerceAtLeast(720) to bounds.height().coerceAtLeast(1280)
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            dm.widthPixels.coerceAtLeast(720) to dm.heightPixels.coerceAtLeast(1280)
        }
    }

    private suspend fun dispatchStepSuspend(
        step: ActionStep,
        speed: Float,
        applyRandom: Boolean
    ): Boolean {
        val (screenW, screenH) = getRealScreenSize()
        val settings = ScriptRepository.settings.value
        val offsetRadius = if (applyRandom) settings.randomOffsetPx.coerceAtLeast(0) else 0

        fun randDelta(): Float {
            if (offsetRadius == 0) return 0f
            return Random.nextInt(-offsetRadius, offsetRadius + 1).toFloat()
        }

        fun clampX(v: Float): Float = v.coerceIn(2f, (screenW - 2).toFloat())
        fun clampY(v: Float): Float = v.coerceIn(2f, (screenH - 2).toFloat())

        val path = Path()
        val dx = randDelta()
        val dy = randDelta()

        when (step.type) {
            ActionType.CLICK -> {
                path.moveTo(clampX(step.x + dx), clampY(step.y + dy))
            }
            ActionType.SWIPE -> {
                val endDx = randDelta()
                val endDy = randDelta()
                path.moveTo(clampX(step.x + dx), clampY(step.y + dy))
                path.lineTo(clampX(step.endX + endDx), clampY(step.endY + endDy))
            }
            ActionType.RECORDED_PATH -> {
                val sampled = downsamplePoints(step.points, maxCount = 72)
                if (sampled.size <= 1) {
                    val p = sampled.firstOrNull() ?: PathPoint(step.x, step.y)
                    path.moveTo(clampX(p.x + dx), clampY(p.y + dy))
                } else {
                    val first = sampled.first()
                    path.moveTo(clampX(first.x + dx), clampY(first.y + dy))
                    for (i in 1 until sampled.size) {
                        val pt = sampled[i]
                        path.lineTo(clampX(pt.x + dx), clampY(pt.y + dy))
                    }
                }
            }
        }

        val minDur = if (step.type == ActionType.SWIPE) 40L else 18L
        val duration = (step.durationMs / speed).roundToInt().toLong().coerceIn(minDur, 55_000L)

        val gesture = runCatching {
            val stroke = GestureDescription.StrokeDescription(path, 0L, duration)
            GestureDescription.Builder().addStroke(stroke).build()
        }.getOrNull() ?: return false

        return suspendCancellableCoroutine { cont ->
            val accepted = dispatchGesture(
                gesture,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(false)
                    }
                },
                null
            )
            if (!accepted && cont.isActive) {
                cont.resume(false)
            }
        }
    }

    private fun downsamplePoints(points: List<PathPoint>, maxCount: Int): List<PathPoint> {
        if (points.size <= maxCount) return points
        val result = ArrayList<PathPoint>(maxCount)
        result.add(points.first())
        val stride = (points.size - 1).toDouble() / (maxCount - 1).toDouble()
        for (i in 1 until maxCount - 1) {
            val index = (i * stride).roundToInt().coerceIn(1, points.size - 2)
            result.add(points[index])
        }
        result.add(points.last())
        return result
    }
}
