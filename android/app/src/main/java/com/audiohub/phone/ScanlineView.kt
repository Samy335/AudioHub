package com.audiohub.phone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View

/** Faint horizontal lines drawn over the whole screen for an old CRT look. Touches pass through. */
class ScanlineView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val paint = Paint().apply {
        color = 0x26000000
        strokeWidth = 1.5f * density
    }

    override fun onDraw(canvas: Canvas) {
        val step = 3f * density
        var y = 0f
        while (y < height) {
            canvas.drawLine(0f, y, width.toFloat(), y, paint)
            y += step
        }
    }
}
