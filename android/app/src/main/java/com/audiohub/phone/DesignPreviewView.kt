package com.audiohub.phone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View

/**
 * Live interactive miniature mockup rendered inside Android Settings -> Design Studio.
 * Lets the user visually inspect any of the 8 Designs + 14 Color Palettes + 3 Liquid Glass levels
 * before tapping Apply Design. Zero background timers; redraws strictly on selection change.
 */
class DesignPreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var previewUi: UiAppearance = RetroTheme.resolveCustom("liquid-studio", "glacier", "accent")

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) }
    private val subTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.SANS_SERIF }
    private val rect = RectF()
    private val clipPath = Path()

    fun setPreview(ui: UiAppearance) {
        previewUi = ui
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w < 60f || h < 60f) return

        val dp = resources.displayMetrics.density
        val ui = previewUi
        val d = ui.design
        val p = ui.palette
        val rOuter = 16f * dp

        clipPath.reset()
        rect.set(0f, 0f, w, h)
        clipPath.addRoundRect(rect, rOuter, rOuter, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clipPath)

        // Base canvas + optional Liquid Glass ambient glow blobs
        fillPaint.shader = null
        fillPaint.color = p.bg
        canvas.drawRect(0f, 0f, w, h, fillPaint)

        if (ui.glassMode != "matte" && p.bg != Color.BLACK) {
            val a1 = if (ui.glassMode == "full") (if (p.isLight) 55 else 72) else (if (p.isLight) 34 else 44)
            fillPaint.shader = RadialGradient(
                w * 0.25f, h * 0.28f, w * 0.45f,
                RetroTheme.withAlpha(p.accent, a1),
                Color.TRANSPARENT, Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, fillPaint)
            fillPaint.shader = RadialGradient(
                w * 0.78f, h * 0.78f, w * 0.45f,
                RetroTheme.withAlpha(p.secondary, (a1 * 0.85f).toInt()),
                Color.TRANSPARENT, Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, fillPaint)
            fillPaint.shader = null
        }

        val pad = 12f * dp
        val cardR = if (d.useMonoFont) 3f * dp else (d.cardRadiusDp * 0.78f).coerceIn(5f, 15f) * dp

        fun drawSurface(l: Float, t: Float, r: Float, b: Float, cr: Float, isGlassChrome: Boolean) {
            val useGlass = ui.glassMode == "full" || (ui.glassMode == "accent" && isGlassChrome)
            rect.set(l, t, r, b)
            if (d.id == "neo-cyber") {
                fillPaint.color = p.panel
                canvas.drawRoundRect(rect, cr, cr, fillPaint)
                strokePaint.strokeWidth = 1.6f * dp
                strokePaint.color = RetroTheme.withAlpha(p.accent, 200)
                canvas.drawRoundRect(rect, cr, cr, strokePaint)
            } else if (useGlass) {
                val topC = if (p.isLight) Color.argb(235, 255, 255, 255)
                    else RetroTheme.withAlpha(RetroTheme.blend(p.panel, Color.WHITE, 0.14f), 215)
                val botC = if (p.isLight) RetroTheme.withAlpha(p.surface2, 210)
                    else RetroTheme.withAlpha(p.panel, 192)
                fillPaint.shader = LinearGradient(l, t, l, b, topC, botC, Shader.TileMode.CLAMP)
                canvas.drawRoundRect(rect, cr, cr, fillPaint)
                fillPaint.shader = null

                strokePaint.strokeWidth = 1.25f * dp
                strokePaint.shader = LinearGradient(
                    l, t, r, b,
                    if (p.isLight) Color.argb(200, 255, 255, 255) else Color.argb(145, 255, 255, 255),
                    RetroTheme.withAlpha(p.accent, 85),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRoundRect(rect, cr, cr, strokePaint)
                strokePaint.shader = null
            } else {
                fillPaint.color = p.panel
                canvas.drawRoundRect(rect, cr, cr, fillPaint)
                strokePaint.strokeWidth = (d.borderDp * 0.85f).coerceAtLeast(0.8f) * dp
                strokePaint.color = if (p.isLight) Color.argb(48, 15, 23, 42) else Color.argb(58, 255, 255, 255)
                canvas.drawRoundRect(rect, cr, cr, strokePaint)
            }
        }

        // Top Header Bar (reflects centered Hi-Fi / Zen, compact, terminal [ AUDIO HUB _ ], or standard left)
        val topY = pad
        textPaint.color = if (d.headerStyle == "terminal") p.accent else p.text
        textPaint.textSize = (if (d.headerStyle == "compact") 11.5f else 12.5f) * dp
        textPaint.typeface = Typeface.create(if (d.useMonoFont) Typeface.MONOSPACE else Typeface.SANS_SERIF, Typeface.BOLD)
        val headerTitle = if (d.headerStyle == "terminal") "AUDIO_HUB _" else "Audio Hub"
        val titleX = if (d.headerStyle == "centered") w * 0.36f else pad + 4f * dp
        canvas.drawText(headerTitle, titleX, topY + 14f * dp, textPaint)

        // LIVE pill badge
        val pillW = 46f * dp
        drawSurface(w - pad - pillW, topY, w - pad, topY + 20f * dp, if (d.useMonoFont) 3f * dp else 10f * dp, isGlassChrome = true)
        textPaint.color = p.secondary
        textPaint.textSize = 8.5f * dp
        canvas.drawText("LIVE", w - pad - pillW + 13f * dp, topY + 13.5f * dp, textPaint)

        // If design puts nav at TOP (Bento / Obsidian / Neo-Cyber), draw top nav bar
        var contentTop = topY + 28f * dp
        if (!d.bottomDock) {
            val navH = 26f * dp
            val barPad = if (d.navMode == "top-inline") 4f * dp else pad
            drawSurface(barPad, contentTop, w - barPad, contentTop + navH, if (d.useMonoFont) 3f * dp else 13f * dp, isGlassChrome = true)
            val tabs = arrayOf("Audio", "Mixer", "Media", "Deck", "Set")
            val step = (w - barPad * 2f) / tabs.size
            for (i in tabs.indices) {
                val tx = barPad + i * step
                if (i == 2) {
                    fillPaint.color = p.accent
                    rect.set(tx + 3f * dp, contentTop + 3f * dp, tx + step - 3f * dp, contentTop + navH - 3f * dp)
                    canvas.drawRoundRect(rect, if (d.useMonoFont) 2f * dp else 10f * dp, if (d.useMonoFont) 2f * dp else 10f * dp, fillPaint)
                    textPaint.color = p.onAccent
                } else {
                    textPaint.color = p.muted
                }
                textPaint.textSize = 8.5f * dp
                canvas.drawText(tabs[i], tx + 10f * dp, contentTop + 16f * dp, textPaint)
            }
            contentTop += navH + 8f * dp
        }

        val isFlushDock = d.navMode == "bottom-flush"
        val bottomDockH = if (d.bottomDock) (if (isFlushDock) 28f else 32f) * dp else 0f
        val miniH = if (d.showMiniPlayer) 26f * dp else 0f
        val cardBottom = h - (if (isFlushDock) 4f * dp else pad) - bottomDockH - (if (d.bottomDock) 6f * dp else 0f) - miniH - (if (d.showMiniPlayer) 6f * dp else 0f)

        // Main Center Preview Area — reflects the design's REAL grid structure (2-col Grid vs Console Strip vs Editorial Card)!
        if (d.contentGrid) {
            // 2-column Bento / Studio Hardware / Neo-Cyber split cards + Media strip
            val mid = w / 2f
            val row1H = ((cardBottom - contentTop) * 0.42f).coerceAtLeast(36f * dp)
            drawSurface(pad, contentTop, mid - 4f * dp, contentTop + row1H, cardR, false)
            textPaint.color = p.text; textPaint.textSize = 9.5f * dp
            canvas.drawText("Phone > PC", pad + 10f * dp, contentTop + 16f * dp, textPaint)
            fillPaint.color = p.accent
            rect.set(pad + 10f * dp, contentTop + row1H - 16f * dp, mid - 18f * dp, contentTop + row1H - 7f * dp)
            canvas.drawRoundRect(rect, 3f * dp, 3f * dp, fillPaint)

            drawSurface(mid + 4f * dp, contentTop, w - pad, contentTop + row1H, cardR, false)
            textPaint.color = p.text
            canvas.drawText("Mic > PC", mid + 14f * dp, contentTop + 16f * dp, textPaint)
            fillPaint.color = p.surface2
            rect.set(mid + 14f * dp, contentTop + row1H - 16f * dp, w - pad - 14f * dp, contentTop + row1H - 7f * dp)
            canvas.drawRoundRect(rect, 3f * dp, 3f * dp, fillPaint)

            val mTop = contentTop + row1H + 7f * dp
            drawSurface(pad, mTop, w - pad, cardBottom, cardR, isGlassChrome = d.id != "studio-hardware")
            drawMiniMediaInside(canvas, pad + 10f * dp, mTop + 8f * dp, w - pad * 2f - 20f * dp, cardBottom - mTop - 16f * dp, ui, dp)
        } else if (d.powerStrip) {
            // Pro Console / Midnight Acoustic: Top Media card + 4-column Console Control Strip!
            val stripH = 26f * dp
            val heroBot = cardBottom - stripH - 7f * dp
            drawSurface(pad, contentTop, w - pad, heroBot, cardR, isGlassChrome = true)
            drawMiniMediaInside(canvas, pad + 12f * dp, contentTop + 8f * dp, w - pad * 2f - 24f * dp, heroBot - contentTop - 16f * dp, ui, dp)

            val stripGap = 6f * dp
            val sw = (w - pad * 2f - stripGap * 3f) / 4f
            for (k in 0..3) {
                val sx = pad + k * (sw + stripGap)
                drawSurface(sx, heroBot + 7f * dp, sx + sw, cardBottom, 6f * dp, false)
                fillPaint.color = if (k == 0) p.accent else p.surface2
                rect.set(sx + 6f * dp, heroBot + 15f * dp, sx + sw - 6f * dp, cardBottom - 7f * dp)
                canvas.drawRoundRect(rect, 3f * dp, 3f * dp, fillPaint)
            }
        } else {
            // Liquid Glass Studio / Zen Spatial: Airy single-column Editorial / Glass Hero Card
            val cPad = if (d.headerStyle == "centered") pad + 6f * dp else pad
            drawSurface(cPad, contentTop, w - cPad, cardBottom, cardR, isGlassChrome = true)
            drawMiniMediaInside(canvas, cPad + 12f * dp, contentTop + 10f * dp, w - cPad * 2f - 24f * dp, cardBottom - contentTop - 20f * dp, ui, dp)
        }

        // Sticky Liquid Glass Mini-Player Pill
        if (d.showMiniPlayer) {
            val my = cardBottom + 6f * dp
            drawSurface(pad + 4f * dp, my, w - pad - 4f * dp, my + miniH, if (d.useMonoFont) 4f * dp else 13f * dp, isGlassChrome = true)
            fillPaint.color = p.accent
            canvas.drawCircle(pad + 16f * dp, my + miniH / 2f, 4f * dp, fillPaint)
            subTextPaint.color = p.text; subTextPaint.textSize = 9f * dp
            canvas.drawText("YouTube · Playing on PC", pad + 26f * dp, my + 16.5f * dp, subTextPaint)
            fillPaint.color = p.accent
            rect.set(w - pad - 54f * dp, my + 5f * dp, w - pad - 12f * dp, my + miniH - 5f * dp)
            canvas.drawRoundRect(rect, 8f * dp, 8f * dp, fillPaint)
            textPaint.color = p.onAccent; textPaint.textSize = 8f * dp
            canvas.drawText("Watch", w - pad - 46f * dp, my + 16f * dp, textPaint)
        }

        // Bottom Dock (Floating Capsule vs Flush Hardware/Console Bar)
        if (d.bottomDock) {
            val dy = h - (if (isFlushDock) 4f * dp else pad) - bottomDockH
            val dockL = if (isFlushDock) 4f * dp else pad
            val dockR = if (isFlushDock) w - 4f * dp else w - pad
            val dockCr = if (isFlushDock) 6f * dp else 16f * dp
            drawSurface(dockL, dy, dockR, dy + bottomDockH, dockCr, isGlassChrome = !isFlushDock)
            val tabs = arrayOf("Audio", "Mixer", "Media", "Deck", "Set")
            val step = (dockR - dockL) / tabs.size
            for (i in tabs.indices) {
                val tx = dockL + i * step
                if (i == 2) {
                    fillPaint.color = p.accent
                    rect.set(tx + 4f * dp, dy + 4f * dp, tx + step - 4f * dp, dy + bottomDockH - 4f * dp)
                    canvas.drawRoundRect(rect, dockCr * 0.75f, dockCr * 0.75f, fillPaint)
                    textPaint.color = p.onAccent
                } else {
                    textPaint.color = p.muted
                }
                textPaint.textSize = 8.5f * dp
                canvas.drawText(tabs[i], tx + 11f * dp, dy + bottomDockH * 0.62f, textPaint)
            }
        }

        canvas.restore()

        // Outer preview frame border
        strokePaint.strokeWidth = 1.5f * dp
        strokePaint.color = RetroTheme.withAlpha(p.accent, 140)
        rect.set(dp, dp, w - dp, h - dp)
        canvas.drawRoundRect(rect, rOuter, rOuter, strokePaint)
    }

    private fun drawMiniMediaInside(canvas: Canvas, x: Float, y: Float, w: Float, h: Float, ui: UiAppearance, dp: Float) {
        val p = ui.palette
        // Artwork square + title
        val artSz = (26f * dp).coerceAtMost(h * 0.45f)
        fillPaint.color = RetroTheme.withAlpha(p.accent, 70)
        rect.set(x, y, x + artSz, y + artSz)
        canvas.drawRoundRect(rect, 7f * dp, 7f * dp, fillPaint)

        textPaint.color = p.text; textPaint.textSize = 10f * dp
        canvas.drawText("Lofi Beats Radio", x + artSz + 10f * dp, y + 11f * dp, textPaint)
        subTextPaint.color = p.muted; subTextPaint.textSize = 8.5f * dp
        canvas.drawText("YouTube · Chrome", x + artSz + 10f * dp, y + 23f * dp, subTextPaint)

        // Mini Timeline matching the staged timelineStyle!
        val py = y + artSz + 10f * dp
        if (py + 16f * dp > y + h) return
        val cy = py + 6f * dp
        val pacX = x + w * 0.48f

        when (ui.timelineStyle) {
            "simple" -> {
                fillPaint.color = p.surface2
                rect.set(x, cy - 2f * dp, x + w, cy + 2f * dp)
                canvas.drawRoundRect(rect, 2f * dp, 2f * dp, fillPaint)
                fillPaint.color = p.accent
                rect.set(x, cy - 2f * dp, pacX, cy + 2f * dp)
                canvas.drawRoundRect(rect, 2f * dp, 2f * dp, fillPaint)
                fillPaint.color = Color.WHITE
                canvas.drawCircle(pacX, cy, 4.5f * dp, fillPaint)
                strokePaint.strokeWidth = 1.5f * dp; strokePaint.color = p.accent
                canvas.drawCircle(pacX, cy, 4.5f * dp, strokePaint)
            }
            "glass" -> {
                fillPaint.color = RetroTheme.withAlpha(Color.WHITE, if (p.isLight) 160 else 48)
                rect.set(x, py + 1f * dp, x + w, py + 11f * dp)
                canvas.drawRoundRect(rect, 5f * dp, 5f * dp, fillPaint)
                fillPaint.color = RetroTheme.withAlpha(p.accent, 225)
                rect.set(x, py + 1f * dp, pacX, py + 11f * dp)
                canvas.drawRoundRect(rect, 5f * dp, 5f * dp, fillPaint)
                fillPaint.color = Color.argb(230, 255, 255, 255)
                canvas.drawCircle(pacX, cy, 6f * dp, fillPaint)
            }
            "waveform" -> {
                var bx = x
                var idx = 0
                while (bx + 2.5f * dp < x + w) {
                    val bh = (3f + ((idx * 37) % 9)) * dp
                    fillPaint.color = if (bx <= pacX) p.accent else p.surface2
                    rect.set(bx, cy - bh / 2f, bx + 2.4f * dp, cy + bh / 2f)
                    canvas.drawRoundRect(rect, 1.2f * dp, 1.2f * dp, fillPaint)
                    bx += 4.6f * dp
                    idx++
                }
                fillPaint.color = Color.WHITE
                rect.set(pacX - 1f * dp, py, pacX + 1f * dp, py + 12f * dp)
                canvas.drawRoundRect(rect, 1f * dp, 1f * dp, fillPaint)
            }
            "squiggle" -> {
                strokePaint.strokeWidth = 2f * dp; strokePaint.color = p.surface2
                canvas.drawLine(pacX + 4f * dp, cy, x + w, cy, strokePaint)
                strokePaint.color = p.accent
                val wavePath = Path()
                var sx = x
                var first = true
                while (sx <= pacX - 3f * dp) {
                    val sy = cy + kotlin.math.sin(((sx - x) / dp) * 0.25).toFloat() * 3f * dp
                    if (first) { wavePath.moveTo(sx, sy); first = false } else wavePath.lineTo(sx, sy)
                    sx += 2f * dp
                }
                canvas.drawPath(wavePath, strokePaint)
                fillPaint.color = if (p.isLight) p.accent else Color.WHITE
                rect.set(pacX - 2f * dp, py, pacX + 2f * dp, py + 12f * dp)
                canvas.drawRoundRect(rect, 2f * dp, 2f * dp, fillPaint)
            }
            "cat" -> {
                fillPaint.color = p.surface2
                rect.set(x, py, x + w, py + 12f * dp)
                canvas.drawRoundRect(rect, 6f * dp, 6f * dp, fillPaint)
                val rb = intArrayOf(Color.parseColor("#FF4D6D"), Color.parseColor("#FFD83D"), Color.parseColor("#22C55E"), Color.parseColor("#38BDF8"))
                for (ri in rb.indices) {
                    strokePaint.strokeWidth = 1.6f * dp; strokePaint.color = rb[ri]
                    val ry = py + 3f * dp + ri * 2f * dp
                    canvas.drawLine(x + 4f * dp, ry, pacX - 4f * dp, ry, strokePaint)
                }
                fillPaint.color = Color.parseColor("#CBD5E1")
                canvas.drawCircle(pacX, cy, 5.5f * dp, fillPaint)
            }
            "custom" -> {
                fillPaint.color = p.surface2
                rect.set(x, py, x + w, py + 12f * dp)
                canvas.drawRoundRect(rect, 6f * dp, 6f * dp, fillPaint)
                strokePaint.strokeWidth = 2f * dp; strokePaint.color = p.accent
                canvas.drawLine(x + 6f * dp, cy, pacX - 5f * dp, cy, strokePaint)
                fillPaint.color = RetroTheme.withAlpha(p.accent, 65)
                canvas.drawCircle(pacX, cy, 6.5f * dp, fillPaint)
                textPaint.textSize = 9.5f * dp; textPaint.color = p.text
                canvas.drawText(ui.timelineCustomChar, pacX - 4.5f * dp, cy + 3.5f * dp, textPaint)
            }
            else -> { // pacman, ghost, rocket, shark miniature arcade rail
                fillPaint.color = p.surface2
                rect.set(x, py, x + w, py + 12f * dp)
                canvas.drawRoundRect(rect, 6f * dp, 6f * dp, fillPaint)
                strokePaint.strokeWidth = 2f * dp
                strokePaint.color = RetroTheme.withAlpha(p.accent, 180)
                canvas.drawLine(x + 6f * dp, cy, pacX - 5f * dp, cy, strokePaint)
                fillPaint.color = RetroTheme.withAlpha(p.text, 210)
                var dx = pacX + 10f * dp
                while (dx < x + w - 8f * dp) {
                    canvas.drawCircle(dx, cy, 1.7f * dp, fillPaint)
                    dx += 9f * dp
                }
                val headCol = when (ui.timelineStyle) {
                    "ghost" -> Color.parseColor("#FB7185")
                    "rocket" -> Color.WHITE
                    "shark" -> p.accent
                    else -> Color.parseColor("#FFD83D")
                }
                fillPaint.color = headCol
                rect.set(pacX - 5.5f * dp, py + 0.5f * dp, pacX + 5.5f * dp, py + 11.5f * dp)
                if (ui.timelineStyle == "pacman") {
                    canvas.drawArc(rect, 30f, 300f, true, fillPaint)
                } else {
                    canvas.drawCircle(pacX, cy, 5.2f * dp, fillPaint)
                }
            }
        }

        // Mini Watch CTA pill if vertical room allows
        val by = py + 18f * dp
        if (by + 20f * dp <= y + h + 4f * dp) {
            fillPaint.color = RetroTheme.withAlpha(p.accent, 42)
            rect.set(x, by, x + w, by + 20f * dp)
            canvas.drawRoundRect(rect, 10f * dp, 10f * dp, fillPaint)
            strokePaint.strokeWidth = 1f * dp
            strokePaint.color = p.accent
            canvas.drawRoundRect(rect, 10f * dp, 10f * dp, strokePaint)
            textPaint.color = p.accent; textPaint.textSize = 8.5f * dp
            canvas.drawText("Watch on This Device", x + w * 0.25f, by + 13.5f * dp, textPaint)
        }
    }
}
