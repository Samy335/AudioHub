package com.audiohub.phone

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.Drawable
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
 * Full Modern Design System for Audio Hub Android (zero third-party libraries):
 * - 8 selectable design layouts (Floating Glass Dock, Bento Command Deck, Pro Mixer Console,
 *   Zen Spatial Split, Studio Hardware, Obsidian Glass, Midnight Acoustic, Neo-Cyber Modern)
 * - 14 curated dark & frosted-light color palettes (plus 4 signature palettes per design)
 * - 3 Liquid Glass material levels ("accent" Here & There, "full" Full Glass, "matte" Solid Matte)
 */
data class RetroPalette(
    val id: String,
    val displayName: String,
    val bg: Int,
    val panel: Int,
    val surface2: Int,
    val accent: Int,
    val accentDim: Int,
    val secondary: Int,
    val danger: Int,
    val text: Int,
    val muted: Int,
    val ledOff: Int,
    val isLight: Boolean = false
) {
    val onAccent: Int
        get() {
            val lum = (0.299 * Color.red(accent) + 0.587 * Color.green(accent) + 0.114 * Color.blue(accent)) / 255.0
            return if (lum > 0.56) Color.parseColor("#080B10") else Color.WHITE
        }
}

data class DesignPreset(
    val id: String,
    val name: String,
    val tagline: String,
    val layoutTag: String,
    val navMode: String,             // "bottom-dock", "top-pill", "bottom-flush", "top-inline", "top-cyber"
    val contentGrid: Boolean,        // true = 2-col Bento / Hardware tiles on Audio tab
    val powerStrip: Boolean,         // true = 4-across DAW power strip on Power tab
    val headerStyle: String,         // "left", "compact", "centered", "terminal"
    val borderDp: Float,
    val cardPadDp: Int,
    val panelGapDp: Int,
    val bottomDock: Boolean,         // true = dock at bottom, false = bar at top
    val showMiniPlayer: Boolean,     // true = sticky glass Now-Playing pill above dock
    val cardRadiusDp: Float,
    val buttonRadiusDp: Float,
    val defaultGlass: String,        // "accent", "full", "matte"
    val defaultPaletteId: String,
    val signaturePalettes: List<String>,
    val useMonoFont: Boolean = false
)

data class AccentChoice(val id: String, val label: String, val color: Int)

data class TimelineStylePreset(
    val id: String,
    val name: String,
    val shortLabel: String,
    val isCharacter: Boolean
)

data class UiAppearance(
    val design: DesignPreset,
    val palette: RetroPalette,
    val glassMode: String,       // "accent", "full", "matte"
    val cornerRadiusDp: Float,
    val buttonStyle: String,     // "outline", "tinted", "neon"
    val compact: Boolean,
    val animateButtons: Boolean,
    val timelineStyle: String = "pacman",
    val timelineCustomChar: String = "⚡",
    val timelineCustomTrail: String = "dots"
)

object RetroTheme {
    val palettes = listOf(
        // 10 Modern Dark & Glassy Palettes (P1 - P10)
        RetroPalette(
            id = "glacier", displayName = "FROSTED GLACIER",
            bg = Color.parseColor("#070B14"), panel = Color.parseColor("#111A2B"), surface2 = Color.parseColor("#1A2740"),
            accent = Color.parseColor("#38BDF8"), accentDim = Color.parseColor("#164E63"),
            secondary = Color.parseColor("#7DD3FC"), danger = Color.parseColor("#FB7185"),
            text = Color.parseColor("#F0F9FF"), muted = Color.parseColor("#8BA6C4"), ledOff = Color.parseColor("#152338")
        ),
        RetroPalette(
            id = "aurora", displayName = "LIQUID AURORA",
            bg = Color.parseColor("#080B12"), panel = Color.parseColor("#121B24"), surface2 = Color.parseColor("#1A2836"),
            accent = Color.parseColor("#2DD4BF"), accentDim = Color.parseColor("#115E59"),
            secondary = Color.parseColor("#A78BFA"), danger = Color.parseColor("#FB7185"),
            text = Color.parseColor("#ECFEFF"), muted = Color.parseColor("#7FA3B0"), ledOff = Color.parseColor("#13292D")
        ),
        RetroPalette(
            id = "vermilion", displayName = "GRAPHITE VERMILION",
            bg = Color.parseColor("#111316"), panel = Color.parseColor("#191C21"), surface2 = Color.parseColor("#232830"),
            accent = Color.parseColor("#FF5500"), accentDim = Color.parseColor("#7C2D12"),
            secondary = Color.parseColor("#22C55E"), danger = Color.parseColor("#EF4444"),
            text = Color.parseColor("#F4F1EA"), muted = Color.parseColor("#8E95A3"), ledOff = Color.parseColor("#23272F")
        ),
        RetroPalette(
            id = "champagne", displayName = "CHAMPAGNE GOLD",
            bg = Color.parseColor("#0F0E0C"), panel = Color.parseColor("#1A1815"), surface2 = Color.parseColor("#26221D"),
            accent = Color.parseColor("#E5B567"), accentDim = Color.parseColor("#6E5220"),
            secondary = Color.parseColor("#6EE7B7"), danger = Color.parseColor("#F87171"),
            text = Color.parseColor("#F6F3EC"), muted = Color.parseColor("#9E9585"), ledOff = Color.parseColor("#26221B")
        ),
        RetroPalette(
            id = "rose", displayName = "PRISM ROSE QUARTZ",
            bg = Color.parseColor("#100B12"), panel = Color.parseColor("#1B1320"), surface2 = Color.parseColor("#281B30"),
            accent = Color.parseColor("#FB7185"), accentDim = Color.parseColor("#7A1E36"),
            secondary = Color.parseColor("#FDBA74"), danger = Color.parseColor("#F43F5E"),
            text = Color.parseColor("#FFF1F2"), muted = Color.parseColor("#A78FA8"), ledOff = Color.parseColor("#2B1929")
        ),
        RetroPalette(
            id = "cobalt", displayName = "ELECTRIC COBALT",
            bg = Color.parseColor("#070A16"), panel = Color.parseColor("#111936"), surface2 = Color.parseColor("#1B264F"),
            accent = Color.parseColor("#3B82F6"), accentDim = Color.parseColor("#1D4ED8"),
            secondary = Color.parseColor("#60A5FA"), danger = Color.parseColor("#F43F5E"),
            text = Color.parseColor("#EFF6FF"), muted = Color.parseColor("#7D95C4"), ledOff = Color.parseColor("#152040")
        ),
        RetroPalette(
            id = "emerald", displayName = "VELVET EMERALD",
            bg = Color.parseColor("#06100D"), panel = Color.parseColor("#0E1F1A"), surface2 = Color.parseColor("#152E27"),
            accent = Color.parseColor("#10B981"), accentDim = Color.parseColor("#065F46"),
            secondary = Color.parseColor("#A7F3D0"), danger = Color.parseColor("#FB7185"),
            text = Color.parseColor("#ECFDF5"), muted = Color.parseColor("#6FA392"), ledOff = Color.parseColor("#112922")
        ),
        RetroPalette(
            id = "crimson", displayName = "CRIMSON CARBON",
            bg = Color.parseColor("#0D0A0C"), panel = Color.parseColor("#191217"), surface2 = Color.parseColor("#261B23"),
            accent = Color.parseColor("#F43F5E"), accentDim = Color.parseColor("#7F1D32"),
            secondary = Color.parseColor("#E2E8F0"), danger = Color.parseColor("#FF3B5C"),
            text = Color.parseColor("#FFF1F2"), muted = Color.parseColor("#9D808C"), ledOff = Color.parseColor("#291620")
        ),
        RetroPalette(
            id = "amethyst", displayName = "AMETHYST MIST",
            bg = Color.parseColor("#0B0814"), panel = Color.parseColor("#161128"), surface2 = Color.parseColor("#221A3D"),
            accent = Color.parseColor("#C084FC"), accentDim = Color.parseColor("#581C87"),
            secondary = Color.parseColor("#818CF8"), danger = Color.parseColor("#FB7185"),
            text = Color.parseColor("#F5F3FF"), muted = Color.parseColor("#9787BA"), ledOff = Color.parseColor("#211738")
        ),
        RetroPalette(
            id = "oled-ti", displayName = "OLED TITANIUM",
            bg = Color.parseColor("#000000"), panel = Color.parseColor("#0E1014"), surface2 = Color.parseColor("#191C24"),
            accent = Color.parseColor("#E5E7EB"), accentDim = Color.parseColor("#4B5563"),
            secondary = Color.parseColor("#38BDF8"), danger = Color.parseColor("#F87171"),
            text = Color.parseColor("#FFFFFF"), muted = Color.parseColor("#9CA3AF"), ledOff = Color.parseColor("#181B22")
        ),
        // 2 Modern Frosted Light Palettes (P11 - P12)
        RetroPalette(
            id = "porcelain", displayName = "PORCELAIN LIGHT",
            bg = Color.parseColor("#EEF2F8"), panel = Color.parseColor("#FFFFFF"), surface2 = Color.parseColor("#E2E8F0"),
            accent = Color.parseColor("#2563EB"), accentDim = Color.parseColor("#93C5FD"),
            secondary = Color.parseColor("#0EA5E9"), danger = Color.parseColor("#DC2626"),
            text = Color.parseColor("#0F172A"), muted = Color.parseColor("#64748B"), ledOff = Color.parseColor("#CBD5E1"),
            isLight = true
        ),
        RetroPalette(
            id = "alabaster", displayName = "ALABASTER LIGHT",
            bg = Color.parseColor("#F5F2EB"), panel = Color.parseColor("#FFFFFF"), surface2 = Color.parseColor("#E7E2D8"),
            accent = Color.parseColor("#EA580C"), accentDim = Color.parseColor("#FDBA74"),
            secondary = Color.parseColor("#059669"), danger = Color.parseColor("#DC2626"),
            text = Color.parseColor("#1C1917"), muted = Color.parseColor("#78716C"), ledOff = Color.parseColor("#D6D1C7"),
            isLight = true
        ),
        // 2 Modernized Signature Classic Palettes
        RetroPalette(
            id = "matrix", displayName = "NEO MATRIX",
            bg = Color.parseColor("#070B10"), panel = Color.parseColor("#0F1722"), surface2 = Color.parseColor("#162232"),
            accent = Color.parseColor("#3DFF7F"), accentDim = Color.parseColor("#0F5A2B"),
            secondary = Color.parseColor("#FFB000"), danger = Color.parseColor("#FF4D4D"),
            text = Color.parseColor("#E6FFF0"), muted = Color.parseColor("#7BA38B"), ledOff = Color.parseColor("#12301D")
        ),
        RetroPalette(
            id = "vapor", displayName = "MODERN VAPORWAVE",
            bg = Color.parseColor("#10071A"), panel = Color.parseColor("#1B0F2E"), surface2 = Color.parseColor("#291745"),
            accent = Color.parseColor("#FF6EC7"), accentDim = Color.parseColor("#6B1F54"),
            secondary = Color.parseColor("#00F0FF"), danger = Color.parseColor("#FF4D6D"),
            text = Color.parseColor("#FFE5F7"), muted = Color.parseColor("#A37BB5"), ledOff = Color.parseColor("#2B133D")
        )
    )

    val designs = listOf(
        DesignPreset(
            id = "liquid-studio", name = "Liquid Glass Studio",
            tagline = "Floating glass capsule dock + airy single-column cards + mini-player",
            layoutTag = "Bottom Dock · Airy Stack",
            navMode = "bottom-dock", contentGrid = false, powerStrip = false, headerStyle = "left",
            borderDp = 1.25f, cardPadDp = 16, panelGapDp = 14,
            bottomDock = true, showMiniPlayer = true, cardRadiusDp = 16f, buttonRadiusDp = 12f,
            defaultGlass = "accent", defaultPaletteId = "glacier",
            signaturePalettes = listOf("glacier", "aurora", "amethyst", "porcelain")
        ),
        DesignPreset(
            id = "bento-deck", name = "Bento Command Deck",
            tagline = "Sleek top pill bar + compact 2-column Bento audio tiles",
            layoutTag = "Top Bar · 2-Col Bento",
            navMode = "top-pill", contentGrid = true, powerStrip = false, headerStyle = "compact",
            borderDp = 1.1f, cardPadDp = 13, panelGapDp = 10,
            bottomDock = false, showMiniPlayer = true, cardRadiusDp = 14f, buttonRadiusDp = 11f,
            defaultGlass = "accent", defaultPaletteId = "aurora",
            signaturePalettes = listOf("aurora", "cobalt", "emerald", "porcelain")
        ),
        DesignPreset(
            id = "pro-console", name = "Pro Mixer Console",
            tagline = "Full-width bottom DAW bar + compact rack cards + 4-button power strip",
            layoutTag = "Flush Dock · Rack Strip",
            navMode = "bottom-flush", contentGrid = false, powerStrip = true, headerStyle = "compact",
            borderDp = 1.4f, cardPadDp = 12, panelGapDp = 8,
            bottomDock = true, showMiniPlayer = false, cardRadiusDp = 10f, buttonRadiusDp = 8f,
            defaultGlass = "accent", defaultPaletteId = "rose",
            signaturePalettes = listOf("rose", "crimson", "vermilion", "oled-ti")
        ),
        DesignPreset(
            id = "zen-split", name = "Zen Spatial Split",
            tagline = "Centered editorial header + ultra-spacious thin-rim pill cards",
            layoutTag = "Centered Zen · Wide Pad",
            navMode = "bottom-dock", contentGrid = false, powerStrip = false, headerStyle = "centered",
            borderDp = 0.85f, cardPadDp = 20, panelGapDp = 18,
            bottomDock = true, showMiniPlayer = true, cardRadiusDp = 18f, buttonRadiusDp = 15f,
            defaultGlass = "accent", defaultPaletteId = "champagne",
            signaturePalettes = listOf("champagne", "alabaster", "oled-ti", "glacier")
        ),
        DesignPreset(
            id = "studio-hardware", name = "Studio Hardware",
            tagline = "Flush matte hardware dock + 2x2 tactile grid + monospace readouts",
            layoutTag = "Matte 2-Col Hardware",
            navMode = "bottom-flush", contentGrid = true, powerStrip = false, headerStyle = "left",
            borderDp = 1.9f, cardPadDp = 12, panelGapDp = 10,
            bottomDock = true, showMiniPlayer = false, cardRadiusDp = 6f, buttonRadiusDp = 4f,
            defaultGlass = "matte", defaultPaletteId = "vermilion",
            signaturePalettes = listOf("vermilion", "oled-ti", "alabaster", "champagne"),
            useMonoFont = true
        ),
        DesignPreset(
            id = "obsidian-glass", name = "Obsidian Glass",
            tagline = "Integrated top glass command strip + translucent Full Glass cards",
            layoutTag = "Top Command · Full Glass",
            navMode = "top-inline", contentGrid = false, powerStrip = true, headerStyle = "compact",
            borderDp = 1.35f, cardPadDp = 15, panelGapDp = 12,
            bottomDock = false, showMiniPlayer = true, cardRadiusDp = 15f, buttonRadiusDp = 12f,
            defaultGlass = "full", defaultPaletteId = "cobalt",
            signaturePalettes = listOf("cobalt", "glacier", "amethyst", "porcelain")
        ),
        DesignPreset(
            id = "midnight-acoustic", name = "Midnight Acoustic",
            tagline = "Centered Hi-Fi mastering header + floating dock & warm gold hierarchy",
            layoutTag = "Hi-Fi Centered · Gold",
            navMode = "bottom-dock", contentGrid = false, powerStrip = true, headerStyle = "centered",
            borderDp = 0.9f, cardPadDp = 18, panelGapDp = 16,
            bottomDock = true, showMiniPlayer = true, cardRadiusDp = 12f, buttonRadiusDp = 10f,
            defaultGlass = "accent", defaultPaletteId = "champagne",
            signaturePalettes = listOf("champagne", "emerald", "rose", "alabaster")
        ),
        DesignPreset(
            id = "neo-cyber", name = "Neo-Cyber Modern",
            tagline = "Top neon bar + terminal [ _ ] header + sharp 2-col HUD & Consolas",
            layoutTag = "Top Neon · 2-Col Terminal",
            navMode = "top-cyber", contentGrid = true, powerStrip = false, headerStyle = "terminal",
            borderDp = 1.8f, cardPadDp = 13, panelGapDp = 10,
            bottomDock = false, showMiniPlayer = true, cardRadiusDp = 3f, buttonRadiusDp = 2f,
            defaultGlass = "accent", defaultPaletteId = "matrix",
            signaturePalettes = listOf("matrix", "vapor", "aurora", "crimson"),
            useMonoFont = true
        )
    )

    val accentOverrides = listOf(
        AccentChoice("auto", "AUTO", 0),
        AccentChoice("sky", "GLACIER", Color.parseColor("#38BDF8")),
        AccentChoice("teal", "AURORA", Color.parseColor("#2DD4BF")),
        AccentChoice("orange", "VERMILION", Color.parseColor("#FF5500")),
        AccentChoice("gold", "GOLD", Color.parseColor("#E5B567")),
        AccentChoice("rose", "ROSE", Color.parseColor("#FB7185")),
        AccentChoice("violet", "VIOLET", Color.parseColor("#C084FC")),
        AccentChoice("green", "MATRIX", Color.parseColor("#3DFF7F")),
        AccentChoice("blue", "COBALT", Color.parseColor("#3B82F6")),
        AccentChoice("white", "TITANIUM", Color.parseColor("#E5E7EB"))
    )

    val cornerIds = arrayOf("auto", "sharp", "rounded", "pill")
    val cornerNames = listOf("DESIGN DEFAULT", "SHARP (2 DP)", "ROUNDED (10 DP)", "SOFT PILL (16 DP)")

    val buttonStyleIds = arrayOf("tinted", "outline", "neon")
    val buttonStyleNames = listOf("MODERN TINTED GLASS", "CLEAN OUTLINE", "LUMINOUS ACCENT RIM")

    val animationIds = arrayOf("slide", "fade", "pop", "off")
    val animationNames = listOf("SLIDE (SMOOTH)", "FADE (CRISP)", "POP (ZOOM)", "OFF (INSTANT)")

    val deckColIds = arrayOf(0, 2, 3, 4)
    val deckColNames = listOf("AUTO (2 PORTRAIT / 4 LANDSCAPE)", "2 COLUMNS", "3 COLUMNS", "4 COLUMNS")

    val timelineStyles = listOf(
        TimelineStylePreset("pacman", "Pac-Man Arcade", "Pac-Man", true),
        TimelineStylePreset("ghost", "Arcade Ghost", "Ghost", true),
        TimelineStylePreset("cat", "Rainbow Cat", "Cat", true),
        TimelineStylePreset("rocket", "Starlight Rocket", "Rocket", true),
        TimelineStylePreset("shark", "Wave Shark", "Shark", true),
        TimelineStylePreset("custom", "Custom Any Character", "Custom", true),
        TimelineStylePreset("simple", "Simple Clean Pill", "Simple", false),
        TimelineStylePreset("glass", "Liquid Glass Capsule", "Glass", false),
        TimelineStylePreset("waveform", "Audio Waveform", "Wave", false),
        TimelineStylePreset("squiggle", "Living Squiggle", "Squiggle", false)
    )

    val customCharPresets = listOf("🐱", "🦊", "🐉", "🛸", "🏎️", "🦖", "⚡", "🎵", "👾", "👻", "🐢", "🦈")

    val customTrailOptions = listOf(
        "dots" to "Glowing Dots",
        "rainbow" to "Rainbow",
        "glass" to "Liquid Glass",
        "simple" to "Simple Line"
    )

    fun getTimelineStyle(id: String): TimelineStylePreset =
        timelineStyles.firstOrNull { it.id == id } ?: timelineStyles[0]

    fun getDesign(id: String): DesignPreset = designs.firstOrNull { it.id == id } ?: designs[0]

    fun getPalette(id: String): RetroPalette {
        val mapped = when (id.lowercase()) {
            "amber" -> "champagne"
            "cyan" -> "glacier"
            "purple" -> "amethyst"
            "solar" -> "vermilion"
            "mint" -> "emerald"
            "mono" -> "oled-ti"
            else -> id
        }
        return palettes.firstOrNull { it.id == mapped } ?: palettes[0]
    }

    fun resolve(store: PcStore): UiAppearance =
        resolveCustom(
            designId = store.designId,
            themeId = store.themeId,
            glassMode = store.glassMode,
            accentOverrideId = store.accentOverrideId,
            oledBlack = store.oledBlack,
            cornerStyle = store.cornerStyle,
            buttonStyle = store.buttonStyle,
            compactMode = store.compactMode,
            animationStyle = store.animationStyle,
            timelineStyle = store.timelineStyle,
            timelineCustomChar = store.timelineCustomChar,
            timelineCustomTrail = store.timelineCustomTrail
        )

    fun resolveCustom(
        designId: String,
        themeId: String,
        glassMode: String,
        accentOverrideId: String = "auto",
        oledBlack: Boolean = false,
        cornerStyle: String = "auto",
        buttonStyle: String = "tinted",
        compactMode: Boolean = false,
        animationStyle: String = "slide",
        timelineStyle: String = "pacman",
        timelineCustomChar: String = "⚡",
        timelineCustomTrail: String = "dots"
    ): UiAppearance {
        val design = getDesign(designId)
        val base = getPalette(themeId)
        val glass = if (glassMode in listOf("accent", "full", "matte")) glassMode else design.defaultGlass
        val overrideChoice = accentOverrides.firstOrNull { it.id == accentOverrideId }
        val accent = if (overrideChoice != null && overrideChoice.color != 0) overrideChoice.color else base.accent
        val accentDim = if (overrideChoice != null && overrideChoice.color != 0) darken(accent, 0.42f) else base.accentDim

        val useOled = oledBlack && !base.isLight
        val bg = if (useOled) Color.BLACK else base.bg
        val panel = if (useOled) Color.parseColor("#0D1016") else base.panel
        val surface2 = if (useOled) Color.parseColor("#161B24") else base.surface2
        val ledOff = if (useOled) Color.parseColor("#171C24") else base.ledOff

        val resolved = base.copy(
            bg = bg,
            panel = panel,
            surface2 = surface2,
            accent = accent,
            accentDim = accentDim,
            ledOff = ledOff
        )
        val radius = when (cornerStyle) {
            "sharp" -> 2f
            "rounded" -> 10f
            "pill" -> 16f
            else -> design.cardRadiusDp
        }
        return UiAppearance(
            design = design,
            palette = resolved,
            glassMode = glass,
            cornerRadiusDp = radius,
            buttonStyle = buttonStyle,
            compact = compactMode,
            animateButtons = animationStyle != "off",
            timelineStyle = getTimelineStyle(timelineStyle).id,
            timelineCustomChar = timelineCustomChar.ifBlank { "⚡" },
            timelineCustomTrail = if (timelineCustomTrail in listOf("dots", "rainbow", "glass", "simple")) timelineCustomTrail else "dots"
        )
    }

    fun darken(color: Int, factor: Float): Int {
        val r = (Color.red(color) * factor).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * factor).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * factor).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    fun blend(base: Int, tint: Int, ratio: Float): Int {
        val r = (Color.red(base) + (Color.red(tint) - Color.red(base)) * ratio).toInt().coerceIn(0, 255)
        val g = (Color.green(base) + (Color.green(tint) - Color.green(base)) * ratio).toInt().coerceIn(0, 255)
        val b = (Color.blue(base) + (Color.blue(tint) - Color.blue(base)) * ratio).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    /** Subtle ambient aura backdrop behind the entire screen when Liquid Glass is active. */
    fun makeAmbientBackground(ui: UiAppearance): Drawable {
        val p = ui.palette
        if (ui.glassMode == "matte" || p.bg == Color.BLACK) {
            return GradientDrawable().apply { setColor(p.bg) }
        }
        val ratio = if (ui.glassMode == "full") (if (p.isLight) 0.14f else 0.18f) else (if (p.isLight) 0.08f else 0.10f)
        val topTint = blend(p.bg, p.accent, ratio)
        val botTint = blend(p.bg, p.secondary, ratio * 0.85f)
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(topTint, p.bg, botTint)
        )
    }

    /** Multi-layer refractive Liquid Glass surface with bright top-edge specular sheen & crisp rim. */
    fun makeLiquidGlassDrawable(ui: UiAppearance, density: Float, radiusDp: Float = ui.cornerRadiusDp, strong: Boolean = false): Drawable {
        val p = ui.palette
        val r = radiusDp * density
        val strokePx = (ui.design.borderDp * density).toInt().coerceAtLeast(1)

        if (ui.glassMode == "matte" || ui.design.id == "neo-cyber") {
            val strokeColor = if (ui.design.id == "neo-cyber") {
                withAlpha(p.accent, 195)
            } else if (p.isLight) {
                Color.argb(65, 15, 23, 42)
            } else {
                Color.argb(72, 255, 255, 255)
            }
            return GradientDrawable().apply {
                setColor(p.panel)
                setStroke(strokePx, strokeColor)
                cornerRadius = r
            }
        }

        val topFill = if (p.isLight) {
            withAlpha(Color.WHITE, if (strong) 242 else 224)
        } else {
            withAlpha(blend(p.panel, Color.WHITE, if (strong) 0.13f else 0.09f), if (strong) 224 else 206)
        }
        val botFill = if (p.isLight) {
            withAlpha(p.surface2, if (strong) 216 else 196)
        } else {
            withAlpha(p.panel, if (strong) 208 else 188)
        }

        val body = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(topFill, botFill)).apply {
            cornerRadius = r
            val rimColor = if (p.isLight) {
                withAlpha(p.accent, if (strong) 105 else 65)
            } else {
                withAlpha(blend(Color.WHITE, p.accent, 0.35f), if (strong) 115 else 78)
            }
            setStroke(strokePx, rimColor)
        }

        // Top-edge specular catch line (signature Apple Liquid Glass refraction!)
        val spec = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                withAlpha(Color.WHITE, if (p.isLight) 170 else (if (strong) 62 else 38)),
                Color.TRANSPARENT
            )
        ).apply {
            cornerRadius = r
        }

        val layers = LayerDrawable(arrayOf(body, spec))
        layers.setLayerInset(1, strokePx, strokePx, strokePx, (18 * density).toInt())
        layers.setPadding(0, 0, 0, 0)
        return layers
    }

    fun makePanelDrawable(ui: UiAppearance, density: Float): Drawable {
        if (ui.glassMode == "full") {
            return makeLiquidGlassDrawable(ui, density, ui.cornerRadiusDp, strong = false)
        }
        val p = ui.palette
        val strokePx = (ui.design.borderDp * density).toInt().coerceAtLeast(1)
        val strokeColor = if (ui.design.id == "neo-cyber") {
            withAlpha(p.accent, 145)
        } else if (ui.glassMode == "matte") {
            if (p.isLight) Color.argb(60, 15, 23, 42) else Color.argb(68, 255, 255, 255)
        } else {
            if (p.isLight) Color.argb(34, 15, 23, 42) else Color.argb(44, 255, 255, 255)
        }
        return GradientDrawable().apply {
            setColor(p.panel)
            setStroke(strokePx, strokeColor)
            cornerRadius = ui.cornerRadiusDp * density
        }
    }

    fun makeInputDrawable(ui: UiAppearance, density: Float): GradientDrawable = GradientDrawable().apply {
        val p = ui.palette
        setColor(if (p.isLight) Color.parseColor("#F8FAFC") else withAlpha(p.bg, 225))
        setStroke((1.2f * density).toInt().coerceAtLeast(1), if (p.isLight) Color.argb(48, 15, 23, 42) else Color.argb(58, 255, 255, 255))
        cornerRadius = (ui.cornerRadiusDp * 0.72f) * density
    }

    fun makeButtonDrawable(ui: UiAppearance, density: Float): StateListDrawable {
        val p = ui.palette
        val stroke = ((if (ui.buttonStyle == "neon") 1.8f else 1.2f) * density).toInt().coerceAtLeast(1)
        val radius = (ui.cornerRadiusDp * 0.82f) * density
        val normalBg = when (ui.buttonStyle) {
            "outline" -> if (p.isLight) Color.WHITE else withAlpha(p.surface2, 165)
            "neon" -> withAlpha(p.accent, if (p.isLight) 28 else 32)
            else -> withAlpha(p.accent, if (p.isLight) 28 else 38)
        }
        val pressedBg = withAlpha(p.accent, if (p.isLight) 66 else 88)
        val borderNormal = when (ui.buttonStyle) {
            "neon" -> withAlpha(p.accent, 210)
            "outline" -> withAlpha(p.accent, 140)
            else -> if (ui.glassMode != "matte") withAlpha(blend(Color.WHITE, p.accent, 0.55f), 115) else withAlpha(p.accent, 95)
        }
        val pressed = GradientDrawable().apply {
            setColor(pressedBg)
            setStroke(stroke, p.accent)
            cornerRadius = radius
        }
        val normal = GradientDrawable().apply {
            setColor(normalBg)
            setStroke(stroke, borderNormal)
            cornerRadius = radius
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(), normal)
        }
    }

    fun makeTabDrawable(ui: UiAppearance, active: Boolean, density: Float): GradientDrawable = GradientDrawable().apply {
        val p = ui.palette
        val stroke = (1.1f * density).toInt().coerceAtLeast(1)
        cornerRadius = (ui.cornerRadiusDp.coerceAtLeast(12f)) * density
        if (active) {
            setColor(p.accent)
            setStroke(stroke, withAlpha(Color.WHITE, if (p.isLight) 120 else 95))
        } else {
            setColor(Color.TRANSPARENT)
            setStroke(0, Color.TRANSPARENT)
        }
    }

    fun applySeekBarTheme(bar: SeekBar, ui: UiAppearance, density: Float) {
        val p = ui.palette
        val r = 4f * density
        val bg = GradientDrawable().apply {
            setColor(p.surface2)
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
            shape = GradientDrawable.OVAL
            setColor(if (p.isLight) Color.WHITE else p.text)
            setStroke((2.2f * density).toInt().coerceAtLeast(2), p.accent)
            val sz = (20 * density).toInt()
            setSize(sz, sz)
        }
        bar.thumb = thumb
    }

    /** Recursively skins panels, Liquid Glass chrome, inputs, buttons, checkboxes, sliders, LED meters, Pac-Man bars, and typography. */
    fun applyToTree(root: View, ui: UiAppearance, density: Float) {
        val p = ui.palette
        val bodyFace = if (ui.design.useMonoFont) Typeface.MONOSPACE else Typeface.SANS_SERIF

        when (root) {
            is Button -> {
                if (root.tag != "tab" && root.tag != "swatch" && root.tag != "primaryCta") {
                    root.background = makeButtonDrawable(ui, density)
                    root.typeface = Typeface.create(bodyFace, Typeface.BOLD)
                    val txt = root.text?.toString() ?: ""
                    val keepRed = txt.contains("SHUTDOWN") || txt.contains("RESTART") || txt.contains("DELETE")
                    val keepPurple = txt.contains("STREAM")
                    if (!keepRed && !keepPurple) root.setTextColor(p.accent)
                }
                attachPressAnimation(root, ui.animateButtons)
            }
            is EditText -> {
                root.background = makeInputDrawable(ui, density)
                root.setTextColor(p.text)
                root.setHintTextColor(p.muted)
            }
            is CheckBox -> {
                root.buttonTintList = ColorStateList.valueOf(p.accent)
                root.setTextColor(p.text)
                root.typeface = Typeface.create(bodyFace, Typeface.BOLD)
            }
            is SeekBar -> {
                applySeekBarTheme(root, ui, density)
            }
            is LedMeterView -> {
                root.applyStyle(p.accent, p.secondary, p.danger, p.ledOff, (ui.cornerRadiusDp * 0.35f).coerceAtMost(4f))
            }
            is PacmanProgressView -> {
                if (root.tag != "previewTimeline") {
                    root.applyTheme(p.accent, p.accentDim, p.secondary, p.text, p.ledOff, p.isLight)
                    root.setTimelineStyle(ui.timelineStyle, ui.timelineCustomChar, ui.timelineCustomTrail)
                }
            }
            is TextView -> {
                val tag = root.tag?.toString() ?: ""
                if (tag != "keepColor" && tag != "swatch") {
                    val c = root.currentTextColor
                    val role = when {
                        tag in listOf("headingText", "labelAccent", "bodyText", "mutedText") -> tag
                        c == Color.parseColor("#FFB000") -> "headingText"
                        c == Color.parseColor("#3DFF7F") -> "labelAccent"
                        c == Color.parseColor("#CFFFE0") -> "bodyText"
                        c == Color.parseColor("#5F8F70") -> "mutedText"
                        else -> ""
                    }
                    if (role.isNotEmpty()) {
                        root.tag = role
                        when (role) {
                            "headingText" -> {
                                root.setTextColor(p.text)
                                root.typeface = Typeface.create(bodyFace, Typeface.BOLD)
                            }
                            "labelAccent" -> {
                                root.setTextColor(p.accent)
                                root.typeface = Typeface.create(bodyFace, Typeface.BOLD)
                            }
                            "bodyText" -> {
                                root.setTextColor(p.text)
                                root.typeface = bodyFace
                            }
                            "mutedText" -> {
                                root.setTextColor(p.muted)
                                root.typeface = bodyFace
                            }
                        }
                    }
                }
            }
            is ViewGroup -> {
                val tag = root.tag?.toString() ?: ""
                val pl = root.paddingLeft
                val pt = root.paddingTop
                val pr = root.paddingRight
                val pb = root.paddingBottom
                var bgChanged = false
                if (tag == "glassChrome") {
                    val chromeRadius = when (ui.design.navMode) {
                        "bottom-flush" -> 6f
                        "top-cyber" -> 4f
                        "top-pill" -> 99f
                        else -> ui.cornerRadiusDp.coerceAtLeast(16f)
                    }
                    root.background = makeLiquidGlassDrawable(ui, density, chromeRadius, strong = true)
                    bgChanged = true
                } else if (tag == "inputWrap") {
                    root.background = makeInputDrawable(ui, density)
                    bgChanged = true
                } else if (root.background is LayerDrawable || tag == "panel") {
                    root.tag = "panel"
                    root.background = makePanelDrawable(ui, density)
                    val pad = (ui.design.cardPadDp * density).toInt()
                    root.setPadding(pad, pad, pad, pad)
                    val mlp = root.layoutParams as? ViewGroup.MarginLayoutParams
                    if (mlp != null && mlp.bottomMargin > 0) {
                        mlp.bottomMargin = (ui.design.panelGapDp * density).toInt()
                        root.layoutParams = mlp
                    }
                    bgChanged = false
                }
                if (bgChanged) root.setPadding(pl, pt, pr, pb)
                for (i in 0 until root.childCount) {
                    applyToTree(root.getChildAt(i), ui, density)
                }
            }
        }
    }

    fun attachPressAnimation(view: View, enabled: Boolean) {
        if (!enabled) {
            view.setOnTouchListener(null)
            view.scaleX = 1f
            view.scaleY = 1f
            view.alpha = 1f
            return
        }
        view.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate().cancel()
                    v.animate()
                        .scaleX(0.95f)
                        .scaleY(0.95f)
                        .alpha(0.88f)
                        .setDuration(60)
                        .setInterpolator(DecelerateInterpolator())
                        .start()
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().cancel()
                    v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .alpha(1f)
                        .setDuration(180)
                        .setInterpolator(android.view.animation.OvershootInterpolator(2.2f))
                        .start()
                }
            }
            false
        }
    }

    /** Crisp micro-pop feedback when a tab, toggle, or status pill changes state. */
    fun pulsePop(view: View, enabled: Boolean = true, fromScale: Float = 0.92f) {
        if (!enabled) return
        view.animate().cancel()
        view.scaleX = fromScale
        view.scaleY = fromScale
        view.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(220)
            .setInterpolator(android.view.animation.OvershootInterpolator(2.0f))
            .start()
    }

    private val slideTargets = java.util.WeakHashMap<View, Boolean>()

    /** Smoothly slides & fades a floating banner or mini-player pill into view without restarting on repeated calls. */
    fun animateSlideVisible(view: View, visible: Boolean, fromYDp: Float = 20f, enabled: Boolean = true) {
        val prevTarget = slideTargets[view]
        if (prevTarget == visible) {
            if (visible && view.visibility == View.VISIBLE) return
            if (!visible && view.visibility != View.VISIBLE) return
            if (!visible) return // already animating out
        }
        slideTargets[view] = visible

        val dp = view.resources.displayMetrics.density
        if (!enabled) {
            view.animate().cancel()
            view.visibility = if (visible) View.VISIBLE else View.GONE
            view.alpha = 1f
            view.translationY = 0f
            return
        }

        if (visible) {
            view.animate().cancel()
            view.visibility = View.VISIBLE
            view.alpha = 0f
            view.translationY = fromYDp * dp
            view.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(230)
                .setInterpolator(android.view.animation.DecelerateInterpolator(1.6f))
                .start()
        } else {
            if (view.visibility != View.VISIBLE) return
            view.animate().cancel()
            view.animate()
                .alpha(0f)
                .translationY(fromYDp * dp * 0.7f)
                .setDuration(150)
                .withEndAction {
                    if (slideTargets[view] == false) {
                        view.visibility = View.GONE
                        view.alpha = 1f
                        view.translationY = 0f
                    }
                }
                .start()
        }
    }

    /** Smooth entrance for newly added dynamic cards (Media cards, Stream Deck tiles, etc.). */
    fun animateCardEnter(view: View, delayMs: Long = 0L, enabled: Boolean = true) {
        if (!enabled) {
            view.alpha = 1f
            view.translationY = 0f
            view.scaleX = 1f
            view.scaleY = 1f
            return
        }
        val dp = view.resources.displayMetrics.density
        view.animate().cancel()
        view.alpha = 0f
        view.translationY = 16f * dp
        view.scaleX = 0.965f
        view.scaleY = 0.965f
        view.animate()
            .alpha(1f)
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .setStartDelay(delayMs)
            .setDuration(260)
            .setInterpolator(android.view.animation.DecelerateInterpolator(1.8f))
            .start()
    }

    fun animateTabIn(page: View, style: String, goingRight: Boolean) {
        page.animate().cancel()
        page.alpha = 1f
        page.translationX = 0f
        page.translationY = 0f
        page.scaleX = 1f
        page.scaleY = 1f

        when (style) {
            "off" -> return
            "fade" -> {
                page.alpha = 0f
                page.animate()
                    .alpha(1f)
                    .setDuration(190)
                    .setInterpolator(DecelerateInterpolator(1.4f))
                    .start()
            }
            "pop" -> {
                page.alpha = 0f
                page.scaleX = 0.955f
                page.scaleY = 0.955f
                page.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(240)
                    .setInterpolator(android.view.animation.OvershootInterpolator(1.1f))
                    .start()
            }
            else -> {
                val shift = (if (goingRight) 42f else -42f) * page.resources.displayMetrics.density
                page.alpha = 0f
                page.translationX = shift
                page.scaleX = 0.985f
                page.scaleY = 0.985f
                page.animate()
                    .alpha(1f)
                    .translationX(0f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(235)
                    .setInterpolator(DecelerateInterpolator(1.8f))
                    .start()
            }
        }

        // Gently stagger the first few panels inside the page's ScrollView container.
        val container = if (page is ViewGroup && page.childCount == 1 && page.getChildAt(0) is ViewGroup) {
            page.getChildAt(0) as ViewGroup
        } else {
            page as? ViewGroup
        } ?: return

        val dp = page.resources.displayMetrics.density
        val count = container.childCount.coerceAtMost(6)
        for (i in 0 until count) {
            val child = container.getChildAt(i)
            if (child.visibility != View.VISIBLE) continue
            child.animate().cancel()
            child.alpha = 0f
            child.translationY = 12f * dp
            child.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(i * 32L)
                .setDuration(240)
                .setInterpolator(DecelerateInterpolator(1.7f))
                .start()
        }
    }
}
