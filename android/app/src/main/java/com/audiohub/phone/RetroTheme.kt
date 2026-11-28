package com.audiohub.phone

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.SeekBar
import android.widget.TextView

/**
 * Rich customizable theme engine: 10 curated palettes, optional custom accent color override,
 * OLED pure black mode, corner style (Sharp / Rounded / Pill), button style (Outline / Soft Fill / Neon),
 * themed SeekBars + LED meters, and selectable tab/button animations.
 */
data class RetroPalette(
    val id: String,
    val displayName: String,
    val bg: Int,
    val panel: Int,
    val accent: Int,
    val accentDim: Int,
    val secondary: Int,
    val danger: Int,
    val text: Int,
    val muted: Int,
    val ledOff: Int
)

data class AccentChoice(val id: String, val label: String, val color: Int)

data class UiAppearance(
    val palette: RetroPalette,
    val cornerRadiusDp: Float,
    val buttonStyle: String, // "outline", "tinted", "neon"
    val compact: Boolean,
    val animateButtons: Boolean
)

object RetroTheme {
    val palettes = listOf(
        RetroPalette(
            id = "matrix",
            displayName = "MATRIX GREEN",
            bg = Color.parseColor("#070B10"),
            panel = Color.parseColor("#0E1520"),
            accent = Color.parseColor("#3DFF7F"),
            accentDim = Color.parseColor("#0F5A2B"),
            secondary = Color.parseColor("#FFB000"),
            danger = Color.parseColor("#FF4D4D"),
            text = Color.parseColor("#CFFFE0"),
            muted = Color.parseColor("#5F8F70"),
            ledOff = Color.parseColor("#12301D")
        ),
        RetroPalette(
            id = "amber",
            displayName = "AMBER CRT",
            bg = Color.parseColor("#0D0904"),
            panel = Color.parseColor("#1A1208"),
            accent = Color.parseColor("#FFB000"),
            accentDim = Color.parseColor("#6B4A00"),
            secondary = Color.parseColor("#FFE082"),
            danger = Color.parseColor("#FF5252"),
            text = Color.parseColor("#FFF0CC"),
            muted = Color.parseColor("#9E7A38"),
            ledOff = Color.parseColor("#2E2009")
        ),
        RetroPalette(
            id = "cyan",
            displayName = "CYBER CYAN",
            bg = Color.parseColor("#050A14"),
            panel = Color.parseColor("#0C1628"),
            accent = Color.parseColor("#00E5FF"),
            accentDim = Color.parseColor("#0A4E66"),
            secondary = Color.parseColor("#B388FF"),
            danger = Color.parseColor("#FF4081"),
            text = Color.parseColor("#D6FAFF"),
            muted = Color.parseColor("#4D8899"),
            ledOff = Color.parseColor("#0B2633")
        ),
        RetroPalette(
            id = "crimson",
            displayName = "CRIMSON SYNTH",
            bg = Color.parseColor("#0F060A"),
            panel = Color.parseColor("#1C0B13"),
            accent = Color.parseColor("#FF3D71"),
            accentDim = Color.parseColor("#6E132D"),
            secondary = Color.parseColor("#FFB000"),
            danger = Color.parseColor("#FF1744"),
            text = Color.parseColor("#FFDCE6"),
            muted = Color.parseColor("#995266"),
            ledOff = Color.parseColor("#33101B")
        ),
        RetroPalette(
            id = "vapor",
            displayName = "VAPORWAVE",
            bg = Color.parseColor("#10071A"),
            panel = Color.parseColor("#1B0D2B"),
            accent = Color.parseColor("#FF6EC7"),
            accentDim = Color.parseColor("#6B1F54"),
            secondary = Color.parseColor("#00F0FF"),
            danger = Color.parseColor("#FF4D6D"),
            text = Color.parseColor("#FFE5F7"),
            muted = Color.parseColor("#9B6BAA"),
            ledOff = Color.parseColor("#2B133D")
        ),
        RetroPalette(
            id = "purple",
            displayName = "ULTRAVIOLET",
            bg = Color.parseColor("#0A0714"),
            panel = Color.parseColor("#140E26"),
            accent = Color.parseColor("#C084FC"),
            accentDim = Color.parseColor("#4C1D95"),
            secondary = Color.parseColor("#38BDF8"),
            danger = Color.parseColor("#FB7185"),
            text = Color.parseColor("#EDE9FE"),
            muted = Color.parseColor("#8B74B5"),
            ledOff = Color.parseColor("#231640")
        ),
        RetroPalette(
            id = "solar",
            displayName = "SOLAR ORANGE",
            bg = Color.parseColor("#120A05"),
            panel = Color.parseColor("#1F120A"),
            accent = Color.parseColor("#FF7A18"),
            accentDim = Color.parseColor("#6E3208"),
            secondary = Color.parseColor("#FFD166"),
            danger = Color.parseColor("#FF3B30"),
            text = Color.parseColor("#FFE8D6"),
            muted = Color.parseColor("#A36E4B"),
            ledOff = Color.parseColor("#331B0B")
        ),
        RetroPalette(
            id = "mint",
            displayName = "EMERALD MINT",
            bg = Color.parseColor("#041010"),
            panel = Color.parseColor("#091E1E"),
            accent = Color.parseColor("#2DD4BF"),
            accentDim = Color.parseColor("#115E59"),
            secondary = Color.parseColor("#A7F3D0"),
            danger = Color.parseColor("#FB7185"),
            text = Color.parseColor("#CCFBF1"),
            muted = Color.parseColor("#4C8E87"),
            ledOff = Color.parseColor("#0D2F2D")
        ),
        RetroPalette(
            id = "cobalt",
            displayName = "COBALT BLUE",
            bg = Color.parseColor("#060B17"),
            panel = Color.parseColor("#0E1830"),
            accent = Color.parseColor("#4F8BFF"),
            accentDim = Color.parseColor("#1D3F80"),
            secondary = Color.parseColor("#60D5FF"),
            danger = Color.parseColor("#FF5C77"),
            text = Color.parseColor("#DBEAFE"),
            muted = Color.parseColor("#5B7AB0"),
            ledOff = Color.parseColor("#122244")
        ),
        RetroPalette(
            id = "mono",
            displayName = "ICE MONO",
            bg = Color.parseColor("#08090B"),
            panel = Color.parseColor("#13161B"),
            accent = Color.parseColor("#F0F4F8"),
            accentDim = Color.parseColor("#475569"),
            secondary = Color.parseColor("#94A3B8"),
            danger = Color.parseColor("#FF5555"),
            text = Color.parseColor("#E2E8F0"),
            muted = Color.parseColor("#64748B"),
            ledOff = Color.parseColor("#1E242B")
        )
    )

    val accentOverrides = listOf(
        AccentChoice("auto", "AUTO", 0),
        AccentChoice("green", "GREEN", Color.parseColor("#3DFF7F")),
        AccentChoice("cyan", "CYAN", Color.parseColor("#00E5FF")),
        AccentChoice("amber", "AMBER", Color.parseColor("#FFB000")),
        AccentChoice("pink", "PINK", Color.parseColor("#FF6EC7")),
        AccentChoice("purple", "VIOLET", Color.parseColor("#C084FC")),
        AccentChoice("orange", "ORANGE", Color.parseColor("#FF7A18")),
        AccentChoice("blue", "BLUE", Color.parseColor("#4F8BFF")),
        AccentChoice("red", "RED", Color.parseColor("#FF3D71")),
        AccentChoice("white", "WHITE", Color.parseColor("#F0F4F8"))
    )

    val cornerIds = arrayOf("sharp", "rounded", "pill")
    val cornerNames = listOf("SHARP RETRO (0 DP)", "ROUNDED MODERN (8 DP)", "SOFT PILL (14 DP)")

    val buttonStyleIds = arrayOf("outline", "tinted", "neon")
    val buttonStyleNames = listOf("CLASSIC OUTLINE", "SOFT TINTED FILL", "NEON GLOW BORDER")

    val animationIds = arrayOf("slide", "fade", "pop", "off")
    val animationNames = listOf("SLIDE (SMOOTH)", "FADE (CRISP)", "POP (RETRO ZOOM)", "OFF (INSTANT)")

    val deckColIds = arrayOf(0, 2, 3, 4)
    val deckColNames = listOf("AUTO (2 PORTRAIT / 4 LANDSCAPE)", "2 COLUMNS", "3 COLUMNS", "4 COLUMNS")

    fun resolve(store: PcStore): UiAppearance {
        val base = palettes.firstOrNull { it.id == store.themeId } ?: palettes[0]
        val overrideChoice = accentOverrides.firstOrNull { it.id == store.accentOverrideId }
        val accent = if (overrideChoice != null && overrideChoice.color != 0) overrideChoice.color else base.accent
        val accentDim = if (overrideChoice != null && overrideChoice.color != 0) darken(accent, 0.38f) else base.accentDim
        val bg = if (store.oledBlack) Color.BLACK else base.bg
        val panel = if (store.oledBlack) Color.parseColor("#090B0E") else base.panel
        val ledOff = if (store.oledBlack) Color.parseColor("#14181E") else base.ledOff

        val resolved = base.copy(
            bg = bg,
            panel = panel,
            accent = accent,
            accentDim = accentDim,
            ledOff = ledOff
        )
        val radius = when (store.cornerStyle) {
            "rounded" -> 8f
            "pill" -> 14f
            else -> 0f
        }
        return UiAppearance(
            palette = resolved,
            cornerRadiusDp = radius,
            buttonStyle = store.buttonStyle,
            compact = store.compactMode,
            animateButtons = store.animationStyle != "off"
        )
    }

    fun darken(color: Int, factor: Float): Int {
        val r = (Color.red(color) * factor).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * factor).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * factor).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    fun makePanelDrawable(ui: UiAppearance, density: Float): GradientDrawable = GradientDrawable().apply {
        setColor(ui.palette.panel)
        setStroke((2 * density).toInt().coerceAtLeast(1), ui.palette.accentDim)
        cornerRadius = ui.cornerRadiusDp * density
    }

    fun makeInputDrawable(ui: UiAppearance, density: Float): GradientDrawable = GradientDrawable().apply {
        setColor(Color.BLACK)
        setStroke((2 * density).toInt().coerceAtLeast(1), ui.palette.accentDim)
        cornerRadius = (ui.cornerRadiusDp * 0.75f) * density
    }

    fun makeButtonDrawable(ui: UiAppearance, density: Float): StateListDrawable {
        val p = ui.palette
        val stroke = ((if (ui.buttonStyle == "neon") 2.5f else 2f) * density).toInt().coerceAtLeast(1)
        val radius = ui.cornerRadiusDp * density
        val normalBg = when (ui.buttonStyle) {
            "tinted" -> withAlpha(p.accent, 34)
            "neon" -> withAlpha(p.accent, 20)
            else -> p.bg
        }
        val pressedBg = when (ui.buttonStyle) {
            "tinted" -> withAlpha(p.accent, 90)
            "neon" -> withAlpha(p.accent, 75)
            else -> p.accentDim
        }
        val pressed = GradientDrawable().apply {
            setColor(pressedBg)
            setStroke(stroke, p.accent)
            cornerRadius = radius
        }
        val normal = GradientDrawable().apply {
            setColor(normalBg)
            setStroke(stroke, if (ui.buttonStyle == "tinted") p.accentDim else p.accent)
            cornerRadius = radius
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(), normal)
        }
    }

    fun makeTabDrawable(ui: UiAppearance, active: Boolean, density: Float): GradientDrawable = GradientDrawable().apply {
        val p = ui.palette
        val stroke = (2 * density).toInt().coerceAtLeast(1)
        cornerRadius = (ui.cornerRadiusDp * 0.85f) * density
        if (active) {
            setColor(p.accent)
            setStroke(stroke, p.accent)
        } else {
            setColor(if (ui.buttonStyle == "tinted") withAlpha(p.panel, 220) else p.bg)
            setStroke(stroke, p.accentDim)
        }
    }

    fun applySeekBarTheme(bar: SeekBar, ui: UiAppearance, density: Float) {
        val p = ui.palette
        val r = (ui.cornerRadiusDp * 0.5f) * density
        val bg = GradientDrawable().apply {
            setColor(p.ledOff)
            setStroke((1.5f * density).toInt().coerceAtLeast(1), p.accentDim)
            cornerRadius = r
        }
        val fill = GradientDrawable().apply {
            setColor(p.accent)
            cornerRadius = r
        }
        val layers = LayerDrawable(arrayOf(bg, ClipDrawable(fill, Gravity.LEFT, ClipDrawable.HORIZONTAL)))
        layers.setId(0, android.R.id.background)
        layers.setId(1, android.R.id.progress)
        bar.progressDrawable = layers

        val thumb = GradientDrawable().apply {
            setColor(p.secondary)
            setStroke((2 * density).toInt().coerceAtLeast(1), Color.BLACK)
            cornerRadius = (ui.cornerRadiusDp * 0.6f) * density
            setSize((16 * density).toInt(), (26 * density).toInt())
        }
        bar.thumb = thumb
    }

    /** Recursively skins panels, inputs, buttons, checkboxes, sliders, LED meters, and headings inside [root]. */
    fun applyToTree(root: View, ui: UiAppearance, density: Float) {
        val p = ui.palette
        when (root) {
            is Button -> {
                if (root.tag != "tab" && root.tag != "swatch") {
                    root.background = makeButtonDrawable(ui, density)
                    val txt = root.text?.toString() ?: ""
                    val keepRed = txt.contains("SHUTDOWN") || txt.contains("RESTART") || txt.contains("DELETE")
                    val keepPurple = txt.contains("STREAM")
                    if (!keepRed && !keepPurple) root.setTextColor(p.accent)
                }
                attachPressAnimation(root, ui.animateButtons)
            }
            is EditText -> {
                root.background = makeInputDrawable(ui, density)
                root.setTextColor(p.accent)
                root.setHintTextColor(p.muted)
            }
            is CheckBox -> {
                root.buttonTintList = ColorStateList.valueOf(p.accent)
                root.setTextColor(p.text)
            }
            is SeekBar -> {
                applySeekBarTheme(root, ui, density)
            }
            is LedMeterView -> {
                root.applyStyle(p.accent, p.secondary, p.danger, p.ledOff, ui.cornerRadiusDp * 0.35f)
            }
            is TextView -> {
                // Re-tint section headings like "[1] TARGET PC" to the theme's secondary color.
                val t = root.text?.toString() ?: ""
                if (t.startsWith("[") && t.contains("]") && root.textSize >= 14f * density && root.tag == null) {
                    root.setTextColor(p.secondary)
                }
            }
            is ViewGroup -> {
                if (root.tag == "inputWrap") {
                    root.background = makeInputDrawable(ui, density)
                } else if (root.background is LayerDrawable || root.tag == "panel") {
                    root.tag = "panel"
                    root.background = makePanelDrawable(ui, density)
                }
                for (i in 0 until root.childCount) {
                    applyToTree(root.getChildAt(i), ui, density)
                }
            }
        }
    }

    /** Tactile scale press animation for buttons and Stream Deck tiles. */
    fun attachPressAnimation(view: View, enabled: Boolean) {
        if (!enabled) {
            view.setOnTouchListener(null)
            view.scaleX = 1f
            view.scaleY = 1f
            return
        }
        view.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(65).start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(110)
                        .setInterpolator(DecelerateInterpolator()).start()
                }
            }
            false
        }
    }

    /** Runs the user's chosen tab transition animation on [page]. */
    fun animateTabIn(page: View, style: String, goingRight: Boolean) {
        page.animate().cancel()
        page.alpha = 1f
        page.translationX = 0f
        page.scaleX = 1f
        page.scaleY = 1f

        when (style) {
            "off" -> return
            "fade" -> {
                page.alpha = 0f
                page.animate().alpha(1f).setDuration(160).setInterpolator(DecelerateInterpolator()).start()
            }
            "pop" -> {
                page.alpha = 0f
                page.scaleX = 0.96f
                page.scaleY = 0.96f
                page.animate().alpha(1f).scaleX(1f).scaleY(1f)
                    .setDuration(180).setInterpolator(DecelerateInterpolator()).start()
            }
            else -> {
                val shift = (if (goingRight) 48f else -48f) * page.resources.displayMetrics.density
                page.alpha = 0f
                page.translationX = shift
                page.animate().alpha(1f).translationX(0f)
                    .setDuration(190).setInterpolator(DecelerateInterpolator()).start()
            }
        }
    }
}
