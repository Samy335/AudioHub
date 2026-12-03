package com.audiohub.phone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Multi-style interactive Media Timeline & Seek Bar for Audio Hub Android.
 * Supports 10 built-in designs (6 animated character timelines including a Custom Any-Character / Emoji
 * runner + 4 sleek simple/modern timelines), adapts to Dark & Frosted Light palettes, and runs at
 * 0% CPU whenever media is paused or off-screen.
 */
class PacmanProgressView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var onSeek: ((posMs: Long) -> Unit)? = null
    var onLivePosition: ((posMs: Long, durMs: Long, scrubbing: Boolean) -> Unit)? = null

    /** Optional loop mode for Settings -> Design Studio live preview strip. */
    var demoLoop: Boolean = false

    private var basePosMs = 0L
    private var durMs = 0L
    private var syncedUptimeMs = 0L
    private var playing = false
    private var canSeek = true

    private var scrubbing = false
    private var scrubFraction = 0f
    private var animating = false

    private var timelineStyle = "pacman"
    private var customChar = "⚡"
    private var customTrail = "dots"

    private var accentColor = Color.parseColor("#38BDF8")
    private var accentDimColor = Color.parseColor("#164E63")
    private var secondaryColor = Color.parseColor("#7DD3FC")
    private var textColor = Color.parseColor("#F0F9FF")
    private var ledOffColor = Color.parseColor("#152338")
    private var isLightPalette = false

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val charTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val tmpRect = RectF()
    private val tmpPath = Path()
    private val tmpPath2 = Path()

    private val rainbowColors = intArrayOf(
        Color.parseColor("#FF4D6D"),
        Color.parseColor("#FF9F1C"),
        Color.parseColor("#FFD83D"),
        Color.parseColor("#22C55E"),
        Color.parseColor("#38BDF8"),
        Color.parseColor("#A855F7")
    )

    private val animTick = object : Runnable {
        override fun run() {
            if (!shouldAnimate()) {
                animating = false
                return
            }
            val pos = currentDisplayPosMs()
            onLivePosition?.invoke(pos, durMs, scrubbing)
            invalidate()
            postOnAnimation(this)
        }
    }

    init {
        applyTheme(accentColor, accentDimColor, secondaryColor, textColor, ledOffColor, false)
    }

    fun applyTheme(
        accent: Int,
        accentDim: Int,
        secondary: Int,
        text: Int,
        ledOff: Int,
        isLight: Boolean = false
    ) {
        accentColor = accent
        accentDimColor = accentDim
        secondaryColor = secondary
        textColor = text
        ledOffColor = ledOff
        isLightPalette = isLight
        invalidate()
    }

    fun setTimelineStyle(style: String, customCharacter: String = customChar, trail: String = customTrail) {
        timelineStyle = style
        customChar = customCharacter.ifBlank { "⚡" }
        customTrail = trail
        invalidate()
    }

    fun setTimeline(
        posMs: Long,
        durationMs: Long,
        isPlaying: Boolean,
        seekable: Boolean,
        sampleUptimeMs: Long = SystemClock.uptimeMillis()
    ) {
        durMs = max(0L, durationMs)
        canSeek = seekable && durMs > 0L
        playing = isPlaying
        if (!scrubbing) {
            basePosMs = if (durMs > 0L) posMs.coerceIn(0L, durMs) else max(0L, posMs)
            syncedUptimeMs = sampleUptimeMs
        }
        syncAnimationLoop()
        onLivePosition?.invoke(currentDisplayPosMs(), durMs, scrubbing)
        invalidate()
    }

    fun currentDisplayPosMs(): Long {
        if (durMs <= 0L) return 0L
        if (scrubbing) return (scrubFraction * durMs).toLong().coerceIn(0L, durMs)
        val elapsed = if (playing) max(0L, SystemClock.uptimeMillis() - syncedUptimeMs) else 0L
        if (demoLoop && durMs > 0L) {
            return (basePosMs + elapsed * 3L) % durMs
        }
        return (basePosMs + elapsed).coerceIn(0L, durMs)
    }

    private fun shouldAnimate(): Boolean =
        isAttachedToWindow && windowVisibility == VISIBLE && isShown && (playing || scrubbing)

    private fun syncAnimationLoop() {
        if (shouldAnimate()) {
            if (!animating) {
                animating = true
                postOnAnimation(animTick)
            }
        } else {
            animating = false
            removeCallbacks(animTick)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        syncAnimationLoop()
    }

    override fun onDetachedFromWindow() {
        animating = false
        removeCallbacks(animTick)
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        syncAnimationLoop()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        syncAnimationLoop()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!canSeek || durMs <= 0L) return false
        val dp = resources.displayMetrics.density
        val pad = 12f * dp
        val trackW = max(1f, width - pad * 2f)
        val frac = ((event.x - pad) / trackW).coerceIn(0f, 1f)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                scrubbing = true
                scrubFraction = frac
                syncAnimationLoop()
                onLivePosition?.invoke(currentDisplayPosMs(), durMs, true)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (scrubbing) {
                    scrubFraction = frac
                    onLivePosition?.invoke(currentDisplayPosMs(), durMs, true)
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (scrubbing) {
                    val targetMs = (scrubFraction * durMs).toLong().coerceIn(0L, durMs)
                    scrubbing = false
                    basePosMs = targetMs
                    syncedUptimeMs = SystemClock.uptimeMillis()
                    parent?.requestDisallowInterceptTouchEvent(false)
                    syncAnimationLoop()
                    onLivePosition?.invoke(targetMs, durMs, false)
                    invalidate()
                    if (event.actionMasked == MotionEvent.ACTION_UP) {
                        onSeek?.invoke(targetMs)
                    }
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 8f || h <= 8f) return

        val dp = resources.displayMetrics.density
        val pad = 14f * dp
        val cy = h / 2f
        val trackLeft = pad
        val trackRight = max(trackLeft + 1f, w - pad)
        val trackW = trackRight - trackLeft

        val nowMs = SystemClock.uptimeMillis()
        val fraction = if (durMs > 0L) {
            (currentDisplayPosMs().toFloat() / durMs.toFloat()).coerceIn(0f, 1f)
        } else {
            if (playing) ((nowMs % 4200L) / 4200f) else 0.15f
        }
        val px = trackLeft + fraction * trackW

        fillPaint.shader = null
        strokePaint.shader = null

        when (timelineStyle) {
            "ghost" -> drawGhostTimeline(canvas, trackLeft, trackRight, trackW, cy, h, px, nowMs, dp)
            "cat" -> drawRainbowCatTimeline(canvas, trackLeft, trackRight, trackW, cy, h, px, nowMs, dp)
            "rocket" -> drawRocketTimeline(canvas, trackLeft, trackRight, trackW, cy, h, px, nowMs, dp)
            "shark" -> drawSharkTimeline(canvas, trackLeft, trackRight, trackW, cy, h, px, nowMs, dp)
            "custom" -> drawCustomCharacterTimeline(canvas, trackLeft, trackRight, trackW, cy, h, px, nowMs, dp)
            "simple" -> drawSimpleTimeline(canvas, trackLeft, trackRight, cy, px, dp)
            "glass" -> drawLiquidGlassTimeline(canvas, trackLeft, trackRight, cy, px, dp)
            "waveform" -> drawWaveformTimeline(canvas, trackLeft, trackRight, trackW, cy, h, px, nowMs, dp)
            "squiggle" -> drawSquiggleTimeline(canvas, trackLeft, trackRight, cy, px, nowMs, dp)
            else -> drawPacmanTimeline(canvas, trackLeft, trackRight, trackW, cy, h, px, nowMs, dp)
        }
    }

    // --------------------------------------------------------- shared helpers

    private fun drawArcadeRail(canvas: Canvas, left: Float, right: Float, cy: Float, railH: Float, dp: Float, rimColor: Int = accentDimColor) {
        tmpRect.set(left - 7f * dp, cy - railH / 2f, right + 7f * dp, cy + railH / 2f)
        fillPaint.shader = null
        fillPaint.color = if (isLightPalette) {
            Color.argb(215, 226, 232, 240)
        } else {
            Color.argb(195, Color.red(ledOffColor), Color.green(ledOffColor), Color.blue(ledOffColor))
        }
        canvas.drawRoundRect(tmpRect, railH / 2f, railH / 2f, fillPaint)

        strokePaint.shader = null
        strokePaint.strokeWidth = 1.3f * dp
        strokePaint.color = if (isLightPalette) withAlpha(rimColor, 130) else withAlpha(rimColor, 185)
        canvas.drawRoundRect(tmpRect, railH / 2f, railH / 2f, strokePaint)
    }

    private fun drawPelletsAhead(canvas: Canvas, left: Float, trackW: Float, cy: Float, px: Float, headR: Float, nowMs: Long, dp: Float, withPowerEnd: Boolean) {
        val dotSpacing = 12.5f * dp
        val dotCount = max(4, (trackW / dotSpacing).roundToInt())
        val step = trackW / dotCount.toFloat()
        val dotR = 2.1f * dp
        val pulse = 0.85f + 0.25f * sin((nowMs % 900L) / 900.0 * 2.0 * PI).toFloat()

        fillPaint.shader = null
        for (i in 1..dotCount) {
            val dx = left + i * step
            if (dx <= px + headR * 0.45f) continue
            if (withPowerEnd && i == dotCount) {
                fillPaint.color = secondaryColor
                canvas.drawCircle(dx, cy, 4.0f * dp * pulse, fillPaint)
            } else {
                fillPaint.color = if (isLightPalette) withAlpha(textColor, 155) else withAlpha(textColor, 220)
                canvas.drawCircle(dx, cy, dotR, fillPaint)
            }
        }
    }

    private fun drawRainbowRibbon(canvas: Canvas, left: Float, endX: Float, cy: Float, nowMs: Long, dp: Float) {
        if (endX <= left + 2f * dp) return
        val phase = if (playing || scrubbing) (nowMs % 900L) / 900.0 * 2.0 * PI else 0.0
        strokePaint.shader = null
        strokePaint.strokeWidth = 2.0f * dp
        for (bi in rainbowColors.indices) {
            val yOff = (-5.0f + bi * 2.0f) * dp
            tmpPath.reset()
            var x = left
            var first = true
            while (x <= endX) {
                val wy = cy + yOff + sin((x - left) * 0.14 / dp - phase).toFloat() * 1.6f * dp
                if (first) {
                    tmpPath.moveTo(x, wy)
                    first = false
                } else {
                    tmpPath.lineTo(x, wy)
                }
                x += 4f * dp
            }
            strokePaint.color = withAlpha(rainbowColors[bi], 235)
            canvas.drawPath(tmpPath, strokePaint)
        }
    }

    private fun drawStar(canvas: Canvas, cx: Float, cy: Float, outerR: Float, innerR: Float, color: Int) {
        tmpPath.reset()
        for (i in 0 until 10) {
            val ang = Math.toRadians(i * 36.0 - 90.0)
            val rad = if (i % 2 == 0) outerR else innerR
            val sx = cx + (cos(ang) * rad).toFloat()
            val sy = cy + (sin(ang) * rad).toFloat()
            if (i == 0) tmpPath.moveTo(sx, sy) else tmpPath.lineTo(sx, sy)
        }
        tmpPath.close()
        fillPaint.shader = null
        fillPaint.color = color
        canvas.drawPath(tmpPath, fillPaint)
    }

    // --------------------------------------------------------- [01] PAC-MAN ARCADE

    private fun drawPacmanTimeline(canvas: Canvas, left: Float, right: Float, trackW: Float, cy: Float, h: Float, px: Float, nowMs: Long, dp: Float) {
        val pacR = min(9.5f * dp, h * 0.36f)
        drawArcadeRail(canvas, left, right, cy, pacR * 1.52f, dp)

        if (px > left + 2f * dp) {
            strokePaint.shader = null
            strokePaint.strokeWidth = 2.8f * dp
            strokePaint.color = withAlpha(accentColor, if (isLightPalette) 215 else 170)
            canvas.drawLine(left, cy, px - pacR * 0.55f, cy, strokePaint)
        }

        drawPelletsAhead(canvas, left, trackW, cy, px, pacR, nowMs, dp, withPowerEnd = true)

        val mouthHalfDeg = if (playing || scrubbing) {
            val phase = (nowMs % 310L) / 310.0 * 2.0 * PI
            4f + 36f * abs(sin(phase * 0.5)).toFloat()
        } else 24f

        val pacCol = if (isLightPalette) Color.parseColor("#F59E0B") else Color.parseColor("#FFD83D")
        fillPaint.shader = null
        fillPaint.color = withAlpha(pacCol, 58)
        canvas.drawCircle(px, cy, pacR * 1.28f, fillPaint)

        fillPaint.color = pacCol
        tmpRect.set(px - pacR, cy - pacR, px + pacR, cy + pacR)
        canvas.drawArc(tmpRect, mouthHalfDeg, 360f - 2f * mouthHalfDeg, true, fillPaint)

        val eyeAngle = Math.toRadians(-72.0)
        val eyeX = px + (pacR * 0.42f * cos(eyeAngle)).toFloat()
        val eyeY = cy + (pacR * 0.48f * sin(eyeAngle)).toFloat()
        fillPaint.color = Color.parseColor("#070B10")
        canvas.drawCircle(eyeX, eyeY, max(1.4f * dp, pacR * 0.15f), fillPaint)
    }

    // --------------------------------------------------------- [02] ARCADE GHOST

    private fun drawGhostTimeline(canvas: Canvas, left: Float, right: Float, trackW: Float, cy: Float, h: Float, px: Float, nowMs: Long, dp: Float) {
        val r = min(9.5f * dp, h * 0.36f)
        val ghostCol = if (isLightPalette) Color.parseColor("#E11D48") else Color.parseColor("#FB7185")
        drawArcadeRail(canvas, left, right, cy, r * 1.56f, dp, ghostCol)

        if (px > left + 2f * dp) {
            strokePaint.strokeWidth = 3.6f * dp
            strokePaint.shader = LinearGradient(left, cy, px, cy, withAlpha(accentColor, 110), withAlpha(ghostCol, 235), Shader.TileMode.CLAMP)
            canvas.drawLine(left, cy, px - r * 0.65f, cy, strokePaint)
            strokePaint.shader = null
        }

        drawPelletsAhead(canvas, left, trackW, cy, px, r, nowMs, dp, withPowerEnd = false)

        val bob = if (playing || scrubbing) sin((nowMs % 760L) / 760.0 * 2.0 * PI).toFloat() * 1.4f * dp else 0f
        val gy = cy + bob

        // Spectral halo
        fillPaint.shader = null
        fillPaint.color = withAlpha(ghostCol, 55)
        canvas.drawCircle(px, gy, r * 1.32f, fillPaint)

        // Ghost dome + animated waving skirt
        val waveFlip = if (playing || scrubbing) sin((nowMs % 360L) / 360.0 * 2.0 * PI).toFloat() * 1.6f * dp else 0f
        val gw = r * 0.92f
        val gh = r * 0.96f
        tmpPath.reset()
        tmpRect.set(px - gw, gy - gh, px + gw, gy + gh * 0.25f)
        tmpPath.arcTo(tmpRect, 180f, 180f, true)
        tmpPath.lineTo(px + gw, gy + gh)
        tmpPath.lineTo(px + gw * 0.55f, gy + gh * 0.62f + waveFlip * 0.5f)
        tmpPath.lineTo(px + gw * 0.18f, gy + gh - waveFlip * 0.4f)
        tmpPath.lineTo(px - gw * 0.18f, gy + gh * 0.62f - waveFlip * 0.5f)
        tmpPath.lineTo(px - gw * 0.55f, gy + gh + waveFlip * 0.4f)
        tmpPath.lineTo(px - gw, gy + gh * 0.72f)
        tmpPath.close()
        fillPaint.color = ghostCol
        canvas.drawPath(tmpPath, fillPaint)

        // Crisp eyes looking forward
        val eyeR = r * 0.24f
        val pupilR = r * 0.12f
        fillPaint.color = Color.WHITE
        canvas.drawCircle(px - gw * 0.30f, gy - gh * 0.18f, eyeR, fillPaint)
        canvas.drawCircle(px + gw * 0.34f, gy - gh * 0.18f, eyeR, fillPaint)
        fillPaint.color = Color.parseColor("#1D4ED8")
        canvas.drawCircle(px - gw * 0.20f, gy - gh * 0.18f, pupilR, fillPaint)
        canvas.drawCircle(px + gw * 0.44f, gy - gh * 0.18f, pupilR, fillPaint)
    }

    // --------------------------------------------------------- [03] RAINBOW CAT

    private fun drawRainbowCatTimeline(canvas: Canvas, left: Float, right: Float, trackW: Float, cy: Float, h: Float, px: Float, nowMs: Long, dp: Float) {
        val r = min(9.5f * dp, h * 0.36f)
        val pinkAccent = Color.parseColor("#F472B6")
        drawArcadeRail(canvas, left, right, cy, r * 1.62f, dp, pinkAccent)

        // Undulating 6-band rainbow trail behind cat
        drawRainbowRibbon(canvas, left, px - r * 0.9f, cy, nowMs, dp)

        // Twinkling stars ahead
        val starStep = 20f * dp
        val starCount = max(3, (trackW / starStep).roundToInt())
        val step = trackW / starCount.toFloat()
        val twinkle = 0.85f + 0.22f * sin((nowMs % 850L) / 850.0 * 2.0 * PI).toFloat()
        for (i in 1..starCount) {
            val sx = left + i * step
            if (sx <= px + r * 1.1f) continue
            val sy = cy + if (i % 2 == 0) -2.2f * dp else 2.2f * dp
            val starCol = if (i % 2 == 0) {
                if (isLightPalette) Color.parseColor("#D97706") else Color.parseColor("#FEF08A")
            } else pinkAccent
            drawStar(canvas, sx, sy, 3.6f * dp * twinkle, 1.5f * dp * twinkle, starCol)
        }

        // Cute cat cruising along the rail
        val bob = if (playing || scrubbing) abs(sin((nowMs % 480L) / 480.0 * PI)).toFloat() * -1.8f * dp else 0f
        val cyCat = cy + bob

        // Pink treat body
        fillPaint.shader = null
        fillPaint.color = Color.parseColor("#F9A8D4")
        tmpRect.set(px - r * 1.35f, cyCat - r * 0.65f, px - r * 0.15f, cyCat + r * 0.65f)
        canvas.drawRoundRect(tmpRect, 3.5f * dp, 3.5f * dp, fillPaint)

        // Gray cat head
        val headCol = if (isLightPalette) Color.parseColor("#64748B") else Color.parseColor("#CBD5E1")
        fillPaint.color = headCol
        tmpRect.set(px - r * 0.35f, cyCat - r * 0.72f, px + r * 1.05f, cyCat + r * 0.62f)
        canvas.drawOval(tmpRect, fillPaint)

        // Pointed cat ears
        tmpPath.reset()
        tmpPath.moveTo(px - r * 0.18f, cyCat - r * 0.55f)
        tmpPath.lineTo(px - r * 0.04f, cyCat - r * 1.15f)
        tmpPath.lineTo(px + r * 0.30f, cyCat - r * 0.65f)
        tmpPath.close()
        canvas.drawPath(tmpPath, fillPaint)

        tmpPath.reset()
        tmpPath.moveTo(px + r * 0.42f, cyCat - r * 0.65f)
        tmpPath.lineTo(px + r * 0.78f, cyCat - r * 1.15f)
        tmpPath.lineTo(px + r * 0.90f, cyCat - r * 0.55f)
        tmpPath.close()
        canvas.drawPath(tmpPath, fillPaint)

        // Eyes & blush cheeks
        fillPaint.color = Color.parseColor("#0F172A")
        canvas.drawCircle(px + r * 0.10f, cyCat - r * 0.16f, max(1.2f * dp, r * 0.13f), fillPaint)
        canvas.drawCircle(px + r * 0.62f, cyCat - r * 0.16f, max(1.2f * dp, r * 0.13f), fillPaint)
        fillPaint.color = Color.parseColor("#FB7185")
        canvas.drawCircle(px - r * 0.08f, cyCat + r * 0.16f, r * 0.13f, fillPaint)
        canvas.drawCircle(px + r * 0.78f, cyCat + r * 0.16f, r * 0.13f, fillPaint)
    }

    // --------------------------------------------------------- [04] STARLIGHT ROCKET

    private fun drawRocketTimeline(canvas: Canvas, left: Float, right: Float, trackW: Float, cy: Float, h: Float, px: Float, nowMs: Long, dp: Float) {
        val r = min(9.5f * dp, h * 0.36f)
        drawArcadeRail(canvas, left, right, cy, r * 1.56f, dp, accentColor)

        // Propulsion exhaust line behind rocket
        if (px > left + 4f * dp) {
            strokePaint.strokeWidth = 3.0f * dp
            strokePaint.shader = LinearGradient(
                left, cy, px, cy,
                withAlpha(accentColor, 45),
                Color.parseColor("#F97316"),
                Shader.TileMode.CLAMP
            )
            canvas.drawLine(left, cy, max(left, px - r * 1.1f), cy, strokePaint)
            strokePaint.shader = null
        }

        // Dotted orbital path ahead + ringed Saturn destination planet
        val dashSpacing = 9f * dp
        var dx = px + r * 1.45f
        strokePaint.strokeWidth = 1.6f * dp
        strokePaint.color = withAlpha(secondaryColor, if (isLightPalette) 140 else 120)
        while (dx < right - r * 1.3f) {
            canvas.drawLine(dx, cy, min(dx + 4f * dp, right - r * 1.3f), cy, strokePaint)
            dx += dashSpacing
        }

        // Destination Saturn planet
        val planetX = right - 2f * dp
        fillPaint.shader = null
        fillPaint.color = Color.parseColor("#A78BFA")
        canvas.drawCircle(planetX, cy, 4.4f * dp, fillPaint)
        strokePaint.strokeWidth = 1.3f * dp
        strokePaint.color = withAlpha(accentColor, 220)
        tmpRect.set(planetX - 7.5f * dp, cy - 2.2f * dp, planetX + 7.5f * dp, cy + 2.2f * dp)
        canvas.drawOval(tmpRect, strokePaint)

        // Animated flickering plasma flame
        val flicker = if (playing || scrubbing) 0.78f + 0.38f * abs(sin((nowMs % 180L) / 180.0 * PI)).toFloat() else 0.55f
        tmpPath.reset()
        tmpPath.moveTo(px - r * 0.75f, cy - r * 0.38f)
        tmpPath.lineTo(px - r * (1.85f * flicker), cy)
        tmpPath.lineTo(px - r * 0.75f, cy + r * 0.38f)
        tmpPath.close()
        fillPaint.color = Color.parseColor("#F97316")
        canvas.drawPath(tmpPath, fillPaint)

        tmpPath.reset()
        tmpPath.moveTo(px - r * 0.75f, cy - r * 0.22f)
        tmpPath.lineTo(px - r * (1.35f * flicker), cy)
        tmpPath.lineTo(px - r * 0.75f, cy + r * 0.22f)
        tmpPath.close()
        fillPaint.color = Color.parseColor("#FEF08A")
        canvas.drawPath(tmpPath, fillPaint)

        // Rocket fins
        fillPaint.color = accentColor
        tmpPath.reset()
        tmpPath.moveTo(px - r * 0.78f, cy - r * 0.34f)
        tmpPath.lineTo(px - r * 1.15f, cy - r * 0.85f)
        tmpPath.lineTo(px - r * 0.20f, cy - r * 0.42f)
        tmpPath.close()
        canvas.drawPath(tmpPath, fillPaint)

        tmpPath.reset()
        tmpPath.moveTo(px - r * 0.78f, cy + r * 0.34f)
        tmpPath.lineTo(px - r * 1.15f, cy + r * 0.85f)
        tmpPath.lineTo(px - r * 0.20f, cy + r * 0.42f)
        tmpPath.close()
        canvas.drawPath(tmpPath, fillPaint)

        // Sleek fuselage + nosecone
        fillPaint.color = if (isLightPalette) Color.parseColor("#1E293B") else Color.parseColor("#F8FAFC")
        tmpPath.reset()
        tmpPath.moveTo(px - r * 0.82f, cy - r * 0.44f)
        tmpPath.lineTo(px + r * 0.48f, cy - r * 0.44f)
        tmpPath.lineTo(px + r * 1.18f, cy)
        tmpPath.lineTo(px + r * 0.48f, cy + r * 0.44f)
        tmpPath.lineTo(px - r * 0.82f, cy + r * 0.44f)
        tmpPath.close()
        canvas.drawPath(tmpPath, fillPaint)

        // Cockpit window
        fillPaint.color = accentColor
        canvas.drawCircle(px + r * 0.10f, cy, r * 0.25f, fillPaint)
    }

    // --------------------------------------------------------- [05] LIQUID WAVE SHARK

    private fun drawSharkTimeline(canvas: Canvas, left: Float, right: Float, trackW: Float, cy: Float, h: Float, px: Float, nowMs: Long, dp: Float) {
        val r = min(9.5f * dp, h * 0.36f)
        drawArcadeRail(canvas, left, right, cy, r * 1.56f, dp, accentColor)

        val waterY = cy + 2.6f * dp

        // Calm water ahead
        strokePaint.shader = null
        strokePaint.strokeWidth = 2.0f * dp
        strokePaint.color = withAlpha(accentColor, if (isLightPalette) 90 else 80)
        if (px + r * 0.6f < right) {
            canvas.drawLine(px + r * 0.6f, waterY, right, waterY, strokePaint)
        }

        // Animated shimmering double waves behind the shark fin
        val phase = if (playing || scrubbing) (nowMs % 750L) / 750.0 * 2.0 * PI else 0.0
        if (px > left + 2f * dp) {
            tmpPath.reset()
            tmpPath2.reset()
            var x = left
            var first = true
            while (x <= px + r * 0.45f) {
                val wv = sin((x - left) * 0.14 / dp - phase).toFloat() * 2.6f * dp
                if (first) {
                    tmpPath.moveTo(x, waterY + wv)
                    tmpPath2.moveTo(x, waterY + 3.2f * dp + wv * 0.65f)
                    first = false
                } else {
                    tmpPath.lineTo(x, waterY + wv)
                    tmpPath2.lineTo(x, waterY + 3.2f * dp + wv * 0.65f)
                }
                x += 3.5f * dp
            }
            strokePaint.strokeWidth = 2.6f * dp
            strokePaint.color = accentColor
            canvas.drawPath(tmpPath, strokePaint)
            strokePaint.strokeWidth = 1.4f * dp
            strokePaint.color = withAlpha(secondaryColor, 150)
            canvas.drawPath(tmpPath2, strokePaint)
        }

        // Curved dorsal shark fin rising smoothly from the wave
        val bob = if (playing || scrubbing) sin(phase).toFloat() * 1.2f * dp else 0f
        val fy = waterY + bob
        tmpPath.reset()
        tmpPath.moveTo(px - r * 0.90f, fy + 1f * dp)
        tmpPath.cubicTo(
            px - r * 0.15f, fy - r * 1.15f,
            px + r * 0.65f, fy - r * 1.05f,
            px + r * 0.85f, fy - r * 0.90f
        )
        tmpPath.cubicTo(
            px + r * 0.35f, fy - r * 0.25f,
            px + r * 0.45f, fy + 0.5f * dp,
            px + r * 0.55f, fy + 1f * dp
        )
        tmpPath.close()
        fillPaint.shader = LinearGradient(
            px, fy - r, px, fy + 2f * dp,
            if (isLightPalette) Color.parseColor("#334155") else Color.parseColor("#E2E8F0"),
            accentColor,
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(tmpPath, fillPaint)
        fillPaint.shader = null

        // Trailing white foam droplets
        fillPaint.color = withAlpha(Color.WHITE, if (isLightPalette) 220 else 190)
        canvas.drawCircle(px - r * 1.15f, fy - 0.5f * dp, 2.0f * dp, fillPaint)
        canvas.drawCircle(px - r * 1.55f, fy + 1.2f * dp, 1.3f * dp, fillPaint)
    }

    // --------------------------------------------------------- [06] CUSTOM ANY CHARACTER / EMOJI

    private fun drawCustomCharacterTimeline(canvas: Canvas, left: Float, right: Float, trackW: Float, cy: Float, h: Float, px: Float, nowMs: Long, dp: Float) {
        val r = min(10.0f * dp, h * 0.38f)

        // Draw user's chosen trail behind/ahead of the custom character
        when (customTrail) {
            "rainbow" -> {
                drawArcadeRail(canvas, left, right, cy, r * 1.52f, dp, accentColor)
                drawRainbowRibbon(canvas, left, px - r * 0.7f, cy, nowMs, dp)
                drawPelletsAhead(canvas, left, trackW, cy, px, r, nowMs, dp, withPowerEnd = false)
            }
            "glass" -> {
                drawGlassTrackOnly(canvas, left, right, cy, px, dp)
            }
            "simple" -> {
                drawSimpleTrackOnly(canvas, left, right, cy, px, dp)
            }
            else -> { // "dots"
                drawArcadeRail(canvas, left, right, cy, r * 1.52f, dp, accentColor)
                if (px > left + 2f * dp) {
                    strokePaint.strokeWidth = 3.2f * dp
                    strokePaint.shader = LinearGradient(left, cy, px, cy, withAlpha(secondaryColor, 180), accentColor, Shader.TileMode.CLAMP)
                    canvas.drawLine(left, cy, px - r * 0.65f, cy, strokePaint)
                    strokePaint.shader = null
                }
                drawPelletsAhead(canvas, left, trackW, cy, px, r, nowMs, dp, withPowerEnd = false)
            }
        }

        // Gentle bounce & slight forward lean while playing!
        val phase = if (playing || scrubbing) (nowMs % 520L) / 520.0 * 2.0 * PI else 0.0
        val bobY = if (playing || scrubbing) -abs(sin(phase * 0.5)).toFloat() * 2.4f * dp else 0f
        val tiltDeg = if (playing || scrubbing) sin(phase).toFloat() * 6f else 0f

        // Soft glowing aura halo behind the character
        fillPaint.shader = null
        fillPaint.color = withAlpha(accentColor, if (isLightPalette) 42 else 58)
        canvas.drawCircle(px, cy + bobY, r * 1.15f, fillPaint)

        // Render ANY emoji / character in crisp native full color!
        canvas.save()
        canvas.rotate(tiltDeg, px, cy + bobY)
        charTextPaint.textSize = r * 1.65f
        charTextPaint.color = textColor
        val fm = charTextPaint.fontMetrics
        val baseline = (cy + bobY) - (fm.ascent + fm.descent) / 2f
        canvas.drawText(customChar, px, baseline, charTextPaint)
        canvas.restore()
    }

    // --------------------------------------------------------- [07] SIMPLE CLEAN PILL

    private fun drawSimpleTrackOnly(canvas: Canvas, left: Float, right: Float, cy: Float, px: Float, dp: Float) {
        val barH = 4.6f * dp
        tmpRect.set(left, cy - barH / 2f, right, cy + barH / 2f)
        fillPaint.shader = null
        fillPaint.color = if (isLightPalette) Color.argb(180, 203, 213, 225) else Color.argb(150, 71, 85, 105)
        canvas.drawRoundRect(tmpRect, barH / 2f, barH / 2f, fillPaint)

        if (px > left + 1f) {
            tmpRect.set(left, cy - barH / 2f, px, cy + barH / 2f)
            fillPaint.shader = LinearGradient(left, cy, px, cy, withAlpha(accentColor, 220), accentColor, Shader.TileMode.CLAMP)
            canvas.drawRoundRect(tmpRect, barH / 2f, barH / 2f, fillPaint)
            fillPaint.shader = null
        }
    }

    private fun drawSimpleTimeline(canvas: Canvas, left: Float, right: Float, cy: Float, px: Float, dp: Float) {
        drawSimpleTrackOnly(canvas, left, right, cy, px, dp)

        val thumbR = (if (scrubbing) 8.2f else 6.6f) * dp
        fillPaint.shader = null
        fillPaint.color = withAlpha(accentColor, 55)
        canvas.drawCircle(px, cy, thumbR * 1.55f, fillPaint)

        fillPaint.color = Color.WHITE
        canvas.drawCircle(px, cy, thumbR, fillPaint)
        strokePaint.shader = null
        strokePaint.strokeWidth = 2.0f * dp
        strokePaint.color = accentColor
        canvas.drawCircle(px, cy, thumbR, strokePaint)
    }

    // --------------------------------------------------------- [08] LIQUID GLASS CAPSULE

    private fun drawGlassTrackOnly(canvas: Canvas, left: Float, right: Float, cy: Float, px: Float, dp: Float) {
        val pillH = 11.5f * dp
        tmpRect.set(left, cy - pillH / 2f, right, cy + pillH / 2f)
        fillPaint.shader = null
        fillPaint.color = if (isLightPalette) Color.argb(195, 203, 213, 225) else Color.argb(54, 255, 255, 255)
        canvas.drawRoundRect(tmpRect, pillH / 2f, pillH / 2f, fillPaint)

        strokePaint.shader = null
        strokePaint.strokeWidth = 1.15f * dp
        strokePaint.color = if (isLightPalette) Color.argb(110, 15, 23, 42) else Color.argb(115, 255, 255, 255)
        canvas.drawRoundRect(tmpRect, pillH / 2f, pillH / 2f, strokePaint)

        if (px > left + 2f * dp) {
            tmpRect.set(left + 0.8f * dp, cy - pillH / 2f + 0.8f * dp, px, cy + pillH / 2f - 0.8f * dp)
            fillPaint.shader = LinearGradient(left, cy - pillH / 2f, px, cy + pillH / 2f, accentColor, secondaryColor, Shader.TileMode.CLAMP)
            canvas.drawRoundRect(tmpRect, pillH / 2f, pillH / 2f, fillPaint)
            fillPaint.shader = null

            // Glossy top specular catch-line
            if (px - left > 12f * dp) {
                tmpRect.set(left + 4f * dp, cy - pillH / 2f + 2f * dp, px - 4f * dp, cy - pillH / 2f + 4.4f * dp)
                fillPaint.color = Color.argb(115, 255, 255, 255)
                canvas.drawRoundRect(tmpRect, 2f * dp, 2f * dp, fillPaint)
            }
        }
    }

    private fun drawLiquidGlassTimeline(canvas: Canvas, left: Float, right: Float, cy: Float, px: Float, dp: Float) {
        drawGlassTrackOnly(canvas, left, right, cy, px, dp)

        // Refractive crystal droplet thumb
        val tr = (if (scrubbing) 10.5f else 9.0f) * dp
        fillPaint.shader = LinearGradient(
            px, cy - tr, px, cy + tr,
            Color.argb(240, 255, 255, 255),
            withAlpha(accentColor, 185),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(px, cy, tr, fillPaint)
        fillPaint.shader = null

        strokePaint.shader = null
        strokePaint.strokeWidth = 1.6f * dp
        strokePaint.color = if (isLightPalette) accentColor else Color.argb(225, 255, 255, 255)
        canvas.drawCircle(px, cy, tr, strokePaint)

        // Inner specular glass shine dot
        fillPaint.color = Color.argb(190, 255, 255, 255)
        tmpRect.set(px - tr * 0.45f, cy - tr * 0.62f, px + tr * 0.15f, cy - tr * 0.22f)
        canvas.drawOval(tmpRect, fillPaint)
    }

    // --------------------------------------------------------- [09] STUDIO AUDIO WAVEFORM

    private fun drawWaveformTimeline(canvas: Canvas, left: Float, right: Float, trackW: Float, cy: Float, h: Float, px: Float, nowMs: Long, dp: Float) {
        val barW = 3.2f * dp
        val gap = 2.6f * dp
        val step = barW + gap
        val maxH = min(22f * dp, h * 0.72f)
        val minH = 4.5f * dp
        val breathePhase = if (playing || scrubbing) (nowMs % 900L) / 900.0 * 2.0 * PI else 0.0

        fillPaint.shader = null
        val dimCol = if (isLightPalette) Color.argb(120, 100, 116, 139) else Color.argb(105, 148, 163, 184)

        var x = left
        var idx = 0
        while (x + barW <= right) {
            val seed = abs(sin(idx * 0.72) * 0.6 + cos(idx * 1.45) * 0.4).toFloat()
            val nearHead = max(0f, 1f - abs(x - px) / (28f * dp))
            val liveMod = if (playing) (1f + 0.22f * nearHead * sin(breathePhase + idx * 0.7).toFloat()) else 1f
            val bh = (minH + seed * (maxH - minH) * liveMod).coerceIn(minH, maxH)

            fillPaint.color = if (x + barW * 0.5f <= px) accentColor else dimCol
            tmpRect.set(x, cy - bh / 2f, x + barW, cy + bh / 2f)
            canvas.drawRoundRect(tmpRect, barW / 2f, barW / 2f, fillPaint)
            x += step
            idx++
        }

        // Luminous vertical playhead needle
        val nh = min(26f * dp, h * 0.82f)
        fillPaint.color = withAlpha(accentColor, 72)
        tmpRect.set(px - 3.6f * dp, cy - nh / 2f, px + 3.6f * dp, cy + nh / 2f)
        canvas.drawRoundRect(tmpRect, 3.6f * dp, 3.6f * dp, fillPaint)

        fillPaint.color = if (isLightPalette) accentColor else Color.WHITE
        tmpRect.set(px - 1.3f * dp, cy - nh / 2f, px + 1.3f * dp, cy + nh / 2f)
        canvas.drawRoundRect(tmpRect, 1.3f * dp, 1.3f * dp, fillPaint)
    }

    // --------------------------------------------------------- [10] LIVING SQUIGGLE WAVE (ANDROID 14+)

    private fun drawSquiggleTimeline(canvas: Canvas, left: Float, right: Float, cy: Float, px: Float, nowMs: Long, dp: Float) {
        // Straight unplayed line ahead
        strokePaint.shader = null
        strokePaint.strokeWidth = 3.0f * dp
        strokePaint.color = if (isLightPalette) Color.argb(185, 203, 213, 225) else Color.argb(155, 71, 85, 105)
        if (px + 5f * dp < right) {
            canvas.drawLine(px + 5f * dp, cy, right, cy, strokePaint)
        }

        // Animated undulating sine wave behind playhead (flattens straight when paused!)
        if (px > left + 2f * dp) {
            val amp = if (playing || scrubbing) 4.2f * dp else 0f
            val phase = if (playing || scrubbing) (nowMs % 1100L) / 1100.0 * 2.0 * PI else 0.0
            tmpPath.reset()
            var x = left
            val endX = max(left, px - 3.5f * dp)
            var first = true
            while (x <= endX) {
                val y = cy + sin((x - left) * 0.20 / dp - phase).toFloat() * amp
                if (first) {
                    tmpPath.moveTo(x, y)
                    first = false
                } else {
                    tmpPath.lineTo(x, y)
                }
                x += 2.5f * dp
            }
            strokePaint.strokeWidth = 3.2f * dp
            strokePaint.shader = LinearGradient(left, cy, px, cy, secondaryColor, accentColor, Shader.TileMode.CLAMP)
            canvas.drawPath(tmpPath, strokePaint)
            strokePaint.shader = null
        }

        // Sleek vertical pill thumb (Material You signature)
        val pw = (if (scrubbing) 6.5f else 5.0f) * dp
        val ph = (if (scrubbing) 20f else 17f) * dp
        fillPaint.shader = null
        fillPaint.color = if (isLightPalette) accentColor else Color.WHITE
        tmpRect.set(px - pw / 2f, cy - ph / 2f, px + pw / 2f, cy + ph / 2f)
        canvas.drawRoundRect(tmpRect, pw / 2f, pw / 2f, fillPaint)

        if (!isLightPalette) {
            strokePaint.strokeWidth = 1.4f * dp
            strokePaint.color = accentColor
            canvas.drawRoundRect(tmpRect, pw / 2f, pw / 2f, strokePaint)
        }
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    companion object {
        fun formatTime(ms: Long): String {
            if (ms < 0L) return "0:00"
            val totalSec = ms / 1000L
            val h = totalSec / 3600L
            val m = (totalSec % 3600L) / 60L
            val s = totalSec % 60L
            return if (h > 0L) String.format("%d:%02d:%02d", h, m, s) else String.format("%d:%02d", m, s)
        }
    }
}
