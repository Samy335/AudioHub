package com.audiohub.phone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import kotlin.math.max
import kotlin.math.sqrt

/** A row of retro LED segments that shows the audio level (green, then amber, then red). */
class LedMeterView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val segments = 20
    private val paint = Paint()
    private val green = context.getColor(R.color.green)
    private val amber = context.getColor(R.color.amber)
    private val red = context.getColor(R.color.red)
    private val off = context.getColor(R.color.led_off)
    private var shown = 0f

    /** [raw] is the peak level from 0 to 1. The meter falls back smoothly, like an analog one. */
    fun setLevel(raw: Float) {
        val target = sqrt(raw.coerceIn(0f, 1f)) // square root so quiet sounds still show
        shown = if (target > shown) target else max(target, shown - 0.06f)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val gap = 3f * resources.displayMetrics.density
        val segmentWidth = (width - gap * (segments - 1)) / segments
        val lit = (shown * segments + 0.5f).toInt()

        for (i in 0 until segments) {
            paint.color = when {
                i >= lit -> off
                i < 12 -> green
                i < 17 -> amber
                else -> red
            }
            val x = i * (segmentWidth + gap)
            canvas.drawRect(x, 0f, x + segmentWidth, height.toFloat(), paint)
        }
    }
}
