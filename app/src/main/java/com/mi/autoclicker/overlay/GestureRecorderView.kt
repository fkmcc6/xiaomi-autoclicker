package com.mi.autoclicker.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import com.mi.autoclicker.model.ActionStep
import com.mi.autoclicker.model.ActionType
import com.mi.autoclicker.model.PathPoint
import kotlin.math.hypot

@SuppressLint("ViewConstructor")
class GestureRecorderView(
    context: Context,
    private val onStepCaptured: (ActionStep) -> Unit
) : View(context) {

    private val density = resources.displayMetrics.density

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#CCFF6900")
        style = Paint.Style.STROKE
        strokeWidth = 4f * density
        pathEffect = DashPathEffect(floatArrayOf(18f * density, 10f * density), 0f)
    }

    private val historyPathPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#6600E5FF")
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val activePathPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF00E5FF")
        style = Paint.Style.STROKE
        strokeWidth = 4.5f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFFF6900")
        style = Paint.Style.FILL
    }

    private val activePoints = mutableListOf<PathPoint>()
    private val activeCanvasPoints = mutableListOf<PathPoint>()
    private val historyCanvasPaths = mutableListOf<Path>()
    private val historyTapCenters = mutableListOf<PathPoint>()

    private var touchDownTime = 0L
    private var lastGestureFinishTime = 0L
    var isPassThroughBusy: Boolean = false

    fun resetSession() {
        activePoints.clear()
        activeCanvasPoints.clear()
        historyCanvasPaths.clear()
        historyTapCenters.clear()
        lastGestureFinishTime = SystemClock.uptimeMillis()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val pad = 2f * density
        canvas.drawRect(pad, pad, width - pad, height - pad, borderPaint)

        for (p in historyCanvasPaths) {
            canvas.drawPath(p, historyPathPaint)
        }
        for (pt in historyTapCenters) {
            canvas.drawCircle(pt.x, pt.y, 8f * density, dotPaint)
        }

        if (activeCanvasPoints.size == 1) {
            val pt = activeCanvasPoints.first()
            canvas.drawCircle(pt.x, pt.y, 12f * density, dotPaint)
        } else if (activeCanvasPoints.size > 1) {
            val livePath = Path()
            livePath.moveTo(activeCanvasPoints.first().x, activeCanvasPoints.first().y)
            for (i in 1 until activeCanvasPoints.size) {
                livePath.lineTo(activeCanvasPoints[i].x, activeCanvasPoints[i].y)
            }
            canvas.drawPath(livePath, activePathPaint)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (isPassThroughBusy) return false

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchDownTime = SystemClock.uptimeMillis()
                activePoints.clear()
                activeCanvasPoints.clear()
                activePoints.add(PathPoint(event.rawX, event.rawY))
                activeCanvasPoints.add(PathPoint(event.x, event.y))
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val lastRaw = activePoints.lastOrNull()
                if (lastRaw == null || hypot(event.rawX - lastRaw.x, event.rawY - lastRaw.y) >= 3f * density) {
                    activePoints.add(PathPoint(event.rawX, event.rawY))
                    activeCanvasPoints.add(PathPoint(event.x, event.y))
                    invalidate()
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val now = SystemClock.uptimeMillis()
                if (activePoints.isEmpty()) return true
                activePoints.add(PathPoint(event.rawX, event.rawY))
                activeCanvasPoints.add(PathPoint(event.x, event.y))

                val duration = (now - touchDownTime).coerceIn(30L, 55_000L)
                val delayBefore = if (lastGestureFinishTime == 0L) {
                    120L
                } else {
                    (touchDownTime - lastGestureFinishTime).coerceIn(40L, 60_000L)
                }
                lastGestureFinishTime = now

                val first = activePoints.first()
                val last = activePoints.last()
                val totalMoveDist = activePoints.zipWithNext { a, b ->
                    hypot(b.x - a.x, b.y - a.y)
                }.sum()

                val capturedPoints = if (totalMoveDist < 8f * density) {
                    historyTapCenters.add(activeCanvasPoints.first())
                    listOf(first)
                } else {
                    val path = Path().apply {
                        moveTo(activeCanvasPoints.first().x, activeCanvasPoints.first().y)
                        for (i in 1 until activeCanvasPoints.size) {
                            lineTo(activeCanvasPoints[i].x, activeCanvasPoints[i].y)
                        }
                    }
                    historyCanvasPaths.add(path)
                    activePoints.toList()
                }

                activePoints.clear()
                activeCanvasPoints.clear()
                invalidate()

                val step = ActionStep(
                    type = ActionType.RECORDED_PATH,
                    x = first.x,
                    y = first.y,
                    endX = last.x,
                    endY = last.y,
                    points = capturedPoints,
                    delayBeforeMs = delayBefore,
                    durationMs = duration,
                    delayAfterMs = 45L
                )
                onStepCaptured(step)
                return true
            }
        }
        return false
    }
}
