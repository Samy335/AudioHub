package com.audiohub.phone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Multi-touch laptop-style trackpad surface for controlling the PC cursor & window from the phone:
 * - 1-finger drag: smooth accelerated PC cursor movement
 * - 1-finger tap: Left Click
 * - 2-finger tap: Right Click
 * - 2-finger vertical drag: Mouse Scroll Wheel
 */
class TouchpadView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var onMove: ((dx: Int, dy: Int) -> Unit)? = null
    var onClick: ((button: String) -> Unit)? = null
    var onScroll: ((wheelDelta: Int) -> Unit)? = null

    private var accentColor = Color.parseColor("#38BDF8")
    private var bgColor = Color.parseColor("#0D1524")
    private var mutedColor = Color.parseColor("#8BA6C4")

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val rect = RectF()

    private var downTime = 0L
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var maxPointers = 0
    private var movedDist = 0f
    private var activeTouchX = -1f
    private var activeTouchY = -1f
    private var accumDx = 0f
    private var accumDy = 0f
    private var accumScroll = 0f
    private var lastSentMs = 0L

    fun applyPalette(p: RetroPalette) {
        accentColor = p.accent
        bgColor = p.surface2
        mutedColor = p.muted
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val dp = resources.displayMetrics.density
        val r = 14f * dp

        rect.set(dp, dp, w - dp, h - dp)
        fillPaint.color = bgColor
        canvas.drawRoundRect(rect, r, r, fillPaint)

        // Subtle precision trackpad dot grid
        dotPaint.color = Color.argb(42, Color.red(mutedColor), Color.green(mutedColor), Color.blue(mutedColor))
        val step = 18f * dp
        var y = step
        while (y < h - step * 0.5f) {
            var x = step
            while (x < w - step * 0.5f) {
                canvas.drawCircle(x, y, 1.2f * dp, dotPaint)
                x += step
            }
            y += step
        }

        // Border rim
        strokePaint.strokeWidth = 1.4f * dp
        strokePaint.color = Color.argb(if (activeTouchX >= 0f) 210 else 105, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        canvas.drawRoundRect(rect, r, r, strokePaint)

        // Subtle live touch halo under finger
        if (activeTouchX >= 0f && activeTouchY >= 0f) {
            fillPaint.color = Color.argb(58, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
            canvas.drawCircle(activeTouchX, activeTouchY, 22f * dp, fillPaint)
            fillPaint.color = Color.argb(180, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
            canvas.drawCircle(activeTouchX, activeTouchY, 6f * dp, fillPaint)
        } else {
            textPaint.color = Color.argb(165, Color.red(mutedColor), Color.green(mutedColor), Color.blue(mutedColor))
            textPaint.textSize = 11.5f * dp
            canvas.drawText("TOUCHPAD · 1-FINGER MOVE / TAP · 2-FINGER SCROLL / R-CLICK", w / 2f, h / 2f + 4f * dp, textPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val dp = resources.displayMetrics.density
        val now = SystemClock.uptimeMillis()

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                downTime = now
                downX = event.x
                downY = event.y
                lastX = event.x
                lastY = event.y
                activeTouchX = event.x
                activeTouchY = event.y
                maxPointers = 1
                movedDist = 0f
                accumDx = 0f
                accumDy = 0f
                accumScroll = 0f
                invalidate()
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.pointerCount > maxPointers) maxPointers = event.pointerCount
                if (event.pointerCount >= 2) {
                    lastX = (event.getX(0) + event.getX(1)) * 0.5f
                    lastY = (event.getY(0) + event.getY(1)) * 0.5f
                    activeTouchX = lastX
                    activeTouchY = lastY
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount >= 2) {
                    val mx = (event.getX(0) + event.getX(1)) * 0.5f
                    val my = (event.getY(0) + event.getY(1)) * 0.5f
                    val dy = my - lastY
                    lastX = mx; lastY = my
                    activeTouchX = mx; activeTouchY = my
                    movedDist += abs(dy)
                    accumScroll += dy
                    if (now - lastSentMs >= 20L && abs(accumScroll) >= 4f * dp) {
                        val wheel = (accumScroll / dp * 4.5f).roundToInt()
                        accumScroll = 0f
                        lastSentMs = now
                        if (wheel != 0) onScroll?.invoke(wheel)
                    }
                } else if (maxPointers == 1) {
                    val dx = event.x - lastX
                    val dy = event.y - lastY
                    lastX = event.x; lastY = event.y
                    activeTouchX = event.x; activeTouchY = event.y
                    val stepDist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                    movedDist += stepDist

                    // Natural laptop trackpad acceleration curve
                    val speed = stepDist / dp
                    val gain = (1.35f + (speed * 0.08f).coerceAtMost(2.2f)) / dp * 1.35f
                    accumDx += dx * gain
                    accumDy += dy * gain

                    if (now - lastSentMs >= 14L) {
                        val sx = accumDx.roundToInt()
                        val sy = accumDy.roundToInt()
                        if (sx != 0 || sy != 0) {
                            accumDx -= sx
                            accumDy -= sy
                            lastSentMs = now
                            onMove?.invoke(sx, sy)
                        }
                    }
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (event.pointerCount == 2) {
                    val rem = if (event.actionIndex == 0) 1 else 0
                    lastX = event.getX(rem)
                    lastY = event.getY(rem)
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                val sx = accumDx.roundToInt()
                val sy = accumDy.roundToInt()
                if (maxPointers == 1 && (sx != 0 || sy != 0) && movedDist >= 8f * dp) {
                    onMove?.invoke(sx, sy)
                }
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    val dt = now - downTime
                    if (dt < 260L && movedDist < 12f * dp) {
                        if (maxPointers >= 2) onClick?.invoke("right")
                        else onClick?.invoke("left")
                    }
                }
                activeTouchX = -1f
                activeTouchY = -1f
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
