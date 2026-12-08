package com.mi.autoclicker.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import com.mi.autoclicker.model.ActionStep
import com.mi.autoclicker.model.ActionType
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

@SuppressLint("ViewConstructor")
class TargetConnectorOverlayView(context: Context) : View(context) {

    private val density = resources.displayMetrics.density
    private var steps: List<ActionStep> = emptyList()
    private val screenOffset = IntArray(2)

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#DD00E676")
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
        pathEffect = DashPathEffect(floatArrayOf(12f * density, 8f * density), 0f)
    }

    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF00E676")
        style = Paint.Style.FILL
    }

    fun updateSteps(newSteps: List<ActionStep>) {
        steps = newSteps
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        getLocationOnScreen(screenOffset)
        val ox = screenOffset[0].toFloat()
        val oy = screenOffset[1].toFloat()

        for (step in steps) {
            if (step.type != ActionType.SWIPE) continue
            val sx = step.x - ox
            val sy = step.y - oy
            val ex = step.endX - ox
            val ey = step.endY - oy
            canvas.drawLine(sx, sy, ex, ey, linePaint)

            val angle = atan2((ey - sy).toDouble(), (ex - sx).toDouble())
            val arrowLen = 12f * density
            val arrowAngle = Math.toRadians(28.0)

            val x1 = ex - (arrowLen * cos(angle - arrowAngle)).toFloat()
            val y1 = ey - (arrowLen * sin(angle - arrowAngle)).toFloat()
            val x2 = ex - (arrowLen * cos(angle + arrowAngle)).toFloat()
            val y2 = ey - (arrowLen * sin(angle + arrowAngle)).toFloat()

            val arrowPath = Path().apply {
                moveTo(ex, ey)
                lineTo(x1, y1)
                lineTo(x2, y2)
                close()
            }
            canvas.drawPath(arrowPath, arrowPaint)
        }
    }
}

@SuppressLint("ViewConstructor")
class TargetBadgeView(
    context: Context,
    val stepId: String,
    val isSwipeEnd: Boolean,
    private var badgeText: String,
    private val windowManager: WindowManager,
    private val layoutParams: WindowManager.LayoutParams,
    private val onMoved: (rawCenterX: Float, rawCenterY: Float) -> Unit,
    private val onTapped: () -> Unit
) : View(context) {

    private val density = resources.displayMetrics.density
    val sizePx: Int = (44f * density).roundToInt()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * density
    }

    private val crosshairPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#AAFFFFFF")
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 12.5f * density
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    private var downRawX = 0f
    private var downRawY = 0f
    private var initialParamX = 0
    private var initialParamY = 0
    private var dragging = false
    private val locBuf = IntArray(2)

    fun setLabel(newLabel: String) {
        badgeText = newLabel
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(sizePx, sizePx)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val radius = (width / 2f) - 3f * density

        fillPaint.color = when {
            badgeText.contains("起") -> Color.parseColor("#CC00BFA5")
            isSwipeEnd -> Color.parseColor("#CC0091EA")
            else -> Color.parseColor("#CCFF6900")
        }

        canvas.drawCircle(cx, cy, radius, fillPaint)
        canvas.drawCircle(cx, cy, radius, ringPaint)

        // 靶心准星线
        canvas.drawLine(cx - radius, cy, cx - radius * 0.45f, cy, crosshairPaint)
        canvas.drawLine(cx + radius * 0.45f, cy, cx + radius, cy, crosshairPaint)
        canvas.drawLine(cx, cy - radius, cx, cy - radius * 0.45f, crosshairPaint)
        canvas.drawLine(cx, cy + radius * 0.45f, cx, cy + radius, crosshairPaint)

        val fontMetrics = textPaint.fontMetrics
        val baseline = cy - (fontMetrics.ascent + fontMetrics.descent) / 2f
        canvas.drawText(badgeText, cx, baseline, textPaint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                initialParamX = layoutParams.x
                initialParamY = layoutParams.y
                dragging = false
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downRawX
                val dy = event.rawY - downRawY
                if (!dragging && hypot(dx, dy) > 5f * density) {
                    dragging = true
                }
                if (dragging) {
                    layoutParams.x = (initialParamX + dx).roundToInt()
                    layoutParams.y = (initialParamY + dy).roundToInt()
                    runCatching { windowManager.updateViewLayout(this, layoutParams) }
                    post {
                        getLocationOnScreen(locBuf)
                        val exactCenterX = locBuf[0] + width / 2f
                        val exactCenterY = locBuf[1] + height / 2f
                        onMoved(exactCenterX, exactCenterY)
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                if (!dragging) {
                    onTapped()
                } else {
                    getLocationOnScreen(locBuf)
                    onMoved(locBuf[0] + width / 2f, locBuf[1] + height / 2f)
                }
                return true
            }
        }
        return false
    }
}
