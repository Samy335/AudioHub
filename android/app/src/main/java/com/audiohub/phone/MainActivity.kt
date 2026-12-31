package com.audiohub.phone

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import kotlin.math.roundToInt

class MainActivity : Activity() {

    private companion object {
        const val REQ_PERMISSIONS = 1
        const val REQ_PROJECTION = 2

        const val PENDING_NONE = 0
        const val PENDING_SYS = 1
        const val PENDING_MIC = 2
        const val PENDING_PC = 3

        const val TAB_AUDIO = 0
        const val TAB_MIXER = 1
        const val TAB_REMOTE = 2
        const val TAB_POWER = 3
        const val TAB_SETTINGS = 4
        const val TAB_DECK = 5
        const val TAB_DISCORD = 6
    }

    /** The views of one slider row in the mixer tab, and what the user is doing with it. */
    private class MixerRow(
        val view: View,
        val name: TextView,
        val percent: TextView,
        val seek: SeekBar,
        val mute: Button,
        val meter: LedMeterView
    ) {
        var dragging = false
        var lastTouch = 0L
        var lastSent = 0L
        var muted = false
    }

    /** The views of one independent media player card in the MEDIA tab. */
    private class MediaCard(
        val sessionId: String,
        val view: View,
        val heading: TextView,
        val emblem: TextView,
        val emblemGlyph: TextView,
        val art: ImageView,
        val title: TextView,
        val artist: TextView,
        val playState: TextView,
        val pacman: PacmanProgressView,
        val timePos: TextView,
        val timeDur: TextView,
        val prevBtn: Button,
        val playPauseBtn: Button,
        val nextBtn: Button,
        val videoControlsRow: View,
        val rewBtn: Button,
        val fullBtn: Button,
        val ccBtn: Button,
        val fwdBtn: Button,
        val watchRow: View,
        val watchBtn: Button,
        val remoteBtn: Button,
        val volLabel: TextView,
        val volPercent: TextView,
        val volMeter: LedMeterView,
        val volSeek: SeekBar,
        val volMute: Button
    ) {
        var mixerId: String = ""
        var appName: String = ""
        var appId: String = ""
        var mediaTitle: String = ""
        var dragging = false
        var lastTouch = 0L
        var lastSent = 0L
        var muted = false
        var lastArtHash = ""
    }

    private lateinit var rootContainer: View
    private var mainColumn: LinearLayout? = null
    private var headerRow: LinearLayout? = null
    private var headerTitleGroup: LinearLayout? = null
    private var tabBarContainer: View? = null
    private var bottomDockHost: android.widget.FrameLayout? = null
    private var miniPlayerPill: View? = null
    private var miniPlayerText: TextView? = null
    private var miniPlayPauseBtn: Button? = null
    private var miniWatchBtn: Button? = null
    private var miniSession: MediaInfo? = null
    private lateinit var appTitle: TextView
    private lateinit var appSubtitle: TextView
    private lateinit var headerDivider: View
    private var audioPairRow: LinearLayout? = null
    private var audioCardSys: LinearLayout? = null
    private var audioCardMic: LinearLayout? = null
    private var audioSysHeading: TextView? = null
    private var audioSysDesc: TextView? = null
    private var audioMicHeading: TextView? = null
    private var audioMicDesc: TextView? = null
    private var powerRow1: LinearLayout? = null
    private var powerRow2: LinearLayout? = null
    private lateinit var hostInput: EditText
    private lateinit var findButton: Button
    private lateinit var hintText: TextView
    private lateinit var codeInput: EditText
    private lateinit var pairButton: Button
    private lateinit var pairStatus: TextView
    private lateinit var cursor: TextView
    private lateinit var tabAudio: Button
    private lateinit var tabMixer: Button
    private lateinit var tabRemote: Button
    private lateinit var tabDeck: Button
    private lateinit var tabDiscord: Button
    private lateinit var tabPower: Button
    private lateinit var tabSettings: Button
    private lateinit var pageAudio: View
    private lateinit var pageMixer: View
    private lateinit var pageRemote: View
    private lateinit var pageDeck: View
    private lateinit var pageDiscord: View
    private lateinit var pagePower: View
    private lateinit var pageSettings: View
    private lateinit var scanlinesView: View
    private lateinit var sysButton: Button
    private lateinit var quietPhoneCheck: android.widget.CheckBox
    private lateinit var sysStatus: TextView
    private lateinit var sysMeter: LedMeterView
    private lateinit var micButton: Button
    private lateinit var micStatus: TextView
    private lateinit var micMeter: LedMeterView
    private lateinit var pcButton: Button
    private lateinit var pcStatus: TextView
    private lateinit var pcMeter: LedMeterView
    private lateinit var mixStatus: TextView
    private lateinit var mixHint: TextView
    private lateinit var mixerList: LinearLayout

    // Media tab (dynamic list of independent player cards, one per app)
    private lateinit var remoteStatus: TextView
    private lateinit var remoteHint: TextView
    private lateinit var mediaEmptyPanel: View
    private lateinit var mediaList: LinearLayout
    private val mediaCards = LinkedHashMap<String, MediaCard>()
    // Dedicated Power tab
    private lateinit var powerStatus: TextView
    private lateinit var powerHint: TextView
    private lateinit var powerLockBtn: Button
    private lateinit var powerSleepBtn: Button
    private lateinit var powerRestartBtn: Button
    private lateinit var powerShutdownBtn: Button

    // Deck tab (Stream Deck custom shortcuts)
    private lateinit var deckStatus: TextView
    private lateinit var deckAddBtn: Button
    private lateinit var deckCategorySpinner: android.widget.Spinner
    private lateinit var deckGrid: LinearLayout
    private var selectedDeckCategory = "All"
    private var lastDeckKey = ""

    // Discord tab (Mute/Deafen/Stream + Voice Channel roster)
    private lateinit var discordStatus: TextView
    private lateinit var discordModeBadge: TextView
    private lateinit var discordMuteBtn: Button
    private lateinit var discordDeafenBtn: Button
    private lateinit var discordStreamBtn: Button
    private lateinit var discordRpcState: TextView
    private lateinit var discordReconnectBtn: Button
    private lateinit var discordChannelTitle: TextView
    private lateinit var discordLastEvent: TextView
    private lateinit var discordMembersEmpty: TextView
    private lateinit var discordMembersList: LinearLayout
    private lateinit var discordKeybindsSummary: TextView
    private lateinit var discordEditKeybindsBtn: Button
    private var lastDiscordMembersKey = ""

    // Settings tab + Design Studio (Live Preview before Apply)
    private lateinit var previewStatusText: TextView
    private lateinit var designPreview: DesignPreviewView
    private lateinit var applyDesignBtn: Button
    private lateinit var resetPreviewBtn: Button
    private lateinit var designPresetRow: LinearLayout
    private lateinit var designColorsHeading: TextView
    private lateinit var designColorRow: LinearLayout
    private lateinit var glassAccentBtn: Button
    private lateinit var glassFullBtn: Button
    private lateinit var glassMatteBtn: Button
    private lateinit var timelinePreviewBox: View
    private lateinit var timelineLivePreview: PacmanProgressView
    private lateinit var timelinePreviewPos: TextView
    private lateinit var timelinePreviewHint: TextView
    private lateinit var timelineStyleRow: LinearLayout
    private lateinit var customCharPanel: View
    private lateinit var customCharPresetRow: LinearLayout
    private lateinit var customCharInput: EditText
    private lateinit var customTrailRow: LinearLayout
    private lateinit var visualizersCheck: android.widget.CheckBox
    private lateinit var lowPowerCheck: android.widget.CheckBox
    private lateinit var scanlinesCheck: android.widget.CheckBox
    private lateinit var showMixerTabCheck: android.widget.CheckBox
    private lateinit var showMediaTabCheck: android.widget.CheckBox
    private lateinit var showDeckTabCheck: android.widget.CheckBox
    private lateinit var showDiscordTabCheck: android.widget.CheckBox
    private lateinit var showPowerTabCheck: android.widget.CheckBox
    private lateinit var themeSwatchGrid: LinearLayout
    private lateinit var accentSwatchRow: LinearLayout
    private lateinit var oledBlackCheck: android.widget.CheckBox
    private lateinit var cornerSpinner: android.widget.Spinner
    private lateinit var buttonStyleSpinner: android.widget.Spinner
    private lateinit var animSpinner: android.widget.Spinner
    private lateinit var deckColsSpinner: android.widget.Spinner
    private lateinit var compactModeCheck: android.widget.CheckBox
    private lateinit var callsignInput: EditText
    private lateinit var settingsSummary: TextView

    // GitHub Releases Auto-Updater UI
    private var updateBanner: View? = null
    private var updateBannerTitle: TextView? = null
    private var updateBannerSub: TextView? = null
    private var updateBannerBtn: Button? = null
    private var updateBannerCloseBtn: Button? = null
    private lateinit var updateVersionText: TextView
    private lateinit var updateStatusText: TextView
    private lateinit var updateNotesText: TextView
    private lateinit var updateProgressBar: android.widget.ProgressBar
    private lateinit var updateInstallBtn: Button
    private lateinit var updateCheckBtn: Button
    private lateinit var updateReleasesBtn: Button
    private var availableUpdate: AppUpdater.UpdateInfo? = null
    private var updateBusy = false
    private var pendingInstallApk = false
    private var didAutoCheckUpdate = false

    // Staged Design Studio preview selections (committed only when user taps Apply Design)
    private var previewDesignId: String = "liquid-studio"
    private var previewThemeId: String = "glacier"
    private var previewGlassMode: String = "accent"
    private var previewAccentId: String = "auto"
    private var previewOledBlack: Boolean = false
    private var previewTimelineStyle: String = "pacman"
    private var previewCustomChar: String = "⚡"
    private var previewCustomTrail: String = "dots"
    private var updatingCustomCharInput: Boolean = false

    private var uiAppearance: UiAppearance = RetroTheme.resolveCustom("liquid-studio", "glacier", "accent")
    private val activePalette: RetroPalette get() = uiAppearance.palette

    private lateinit var store: PcStore
    private var mixerClient: MixerClient? = null
    private val rows = LinkedHashMap<String, MixerRow>()

    private val handler = Handler(Looper.getMainLooper())
    private var ticks = 0
    private var pendingAction = PENDING_NONE
    private var scanning = false
    private var tab = TAB_AUDIO

    private val ticker = object : Runnable {
        override fun run() {
            refresh()
            ticks++
            // Only refresh rapidly when visualizers are ON and the active tab actually displays meters.
            val hasMeters = store.visualizers && (tab == TAB_AUDIO || tab == TAB_MIXER || tab == TAB_REMOTE)
            val delayMs = if (hasMeters) 90L else 350L
            handler.postDelayed(this, delayMs)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        store = PcStore(this)

        // Rotating the phone recreates the screen; remember what was going on.
        pendingAction = savedInstanceState?.getInt("pending", PENDING_NONE) ?: PENDING_NONE
        tab = savedInstanceState?.getInt("tab", TAB_AUDIO) ?: TAB_AUDIO

        rootContainer = findViewById(R.id.rootContainer)
        mainColumn = findViewById(R.id.mainColumn)
        headerRow = findViewById(R.id.headerRow)
        headerTitleGroup = findViewById(R.id.headerTitleGroup)
        tabBarContainer = findViewById(R.id.tabBarContainer)
        bottomDockHost = findViewById(R.id.bottomDockHost)
        miniPlayerPill = findViewById(R.id.miniPlayerPill)
        miniPlayerText = findViewById(R.id.miniPlayerText)
        miniPlayPauseBtn = findViewById(R.id.miniPlayPauseBtn)
        miniWatchBtn = findViewById(R.id.miniWatchBtn)
        appTitle = findViewById(R.id.appTitle)
        appSubtitle = findViewById(R.id.appSubtitle)
        headerDivider = findViewById(R.id.headerDivider)
        audioPairRow = findViewById(R.id.audioPairRow)
        audioCardSys = findViewById(R.id.audioCardSys)
        audioCardMic = findViewById(R.id.audioCardMic)
        audioSysHeading = findViewById(R.id.audioSysHeading)
        audioSysDesc = findViewById(R.id.audioSysDesc)
        audioMicHeading = findViewById(R.id.audioMicHeading)
        audioMicDesc = findViewById(R.id.audioMicDesc)
        powerRow1 = findViewById(R.id.powerRow1)
        powerRow2 = findViewById(R.id.powerRow2)
        hostInput = findViewById(R.id.hostInput)
        findButton = findViewById(R.id.findButton)
        hintText = findViewById(R.id.hintText)
        codeInput = findViewById(R.id.codeInput)
        pairButton = findViewById(R.id.pairButton)
        pairStatus = findViewById(R.id.pairStatus)
        cursor = findViewById(R.id.cursor)
        tabAudio = findViewById(R.id.tabAudio)
        tabMixer = findViewById(R.id.tabMixer)
        tabRemote = findViewById(R.id.tabRemote)
        tabDeck = findViewById(R.id.tabDeck)
        tabDiscord = findViewById(R.id.tabDiscord)
        tabPower = findViewById(R.id.tabPower)
        tabSettings = findViewById(R.id.tabSettings)
        pageAudio = findViewById(R.id.pageAudio)
        pageMixer = findViewById(R.id.pageMixer)
        pageRemote = findViewById(R.id.pageRemote)
        pageDeck = findViewById(R.id.pageDeck)
        pageDiscord = findViewById(R.id.pageDiscord)
        pagePower = findViewById(R.id.pagePower)
        pageSettings = findViewById(R.id.pageSettings)
        scanlinesView = findViewById(R.id.scanlinesView)
        sysButton = findViewById(R.id.sysButton)
        quietPhoneCheck = findViewById(R.id.quietPhoneCheck)
        quietPhoneCheck.isChecked = store.quietPhone
        quietPhoneCheck.setOnCheckedChangeListener { _, on ->
            store.quietPhone = on
            if (StreamState.sysRunning) sendToService(StreamService.ACTION_SET_QUIET_PHONE)
        }
        sysStatus = findViewById(R.id.sysStatus)
        sysMeter = findViewById(R.id.sysMeter)
        micButton = findViewById(R.id.micButton)
        micStatus = findViewById(R.id.micStatus)
        micMeter = findViewById(R.id.micMeter)
        pcButton = findViewById(R.id.pcButton)
        pcStatus = findViewById(R.id.pcStatus)
        pcMeter = findViewById(R.id.pcMeter)
        mixStatus = findViewById(R.id.mixStatus)
        mixHint = findViewById(R.id.mixHint)
        mixerList = findViewById(R.id.mixerList)

        remoteStatus = findViewById(R.id.remoteStatus)
        remoteHint = findViewById(R.id.remoteHint)
        mediaEmptyPanel = findViewById(R.id.mediaEmptyPanel)
        mediaList = findViewById(R.id.mediaList)
        powerStatus = findViewById(R.id.powerStatus)
        powerHint = findViewById(R.id.powerHint)
        powerLockBtn = findViewById(R.id.powerLockBtn)
        powerSleepBtn = findViewById(R.id.powerSleepBtn)
        powerRestartBtn = findViewById(R.id.powerRestartBtn)
        powerShutdownBtn = findViewById(R.id.powerShutdownBtn)
        deckStatus = findViewById(R.id.deckStatus)
        deckAddBtn = findViewById(R.id.deckAddBtn)
        deckCategorySpinner = findViewById(R.id.deckCategorySpinner)
        deckGrid = findViewById(R.id.deckGrid)
        discordStatus = findViewById(R.id.discordStatus)
        discordModeBadge = findViewById(R.id.discordModeBadge)
        discordMuteBtn = findViewById(R.id.discordMuteBtn)
        discordDeafenBtn = findViewById(R.id.discordDeafenBtn)
        discordStreamBtn = findViewById(R.id.discordStreamBtn)
        discordRpcState = findViewById(R.id.discordRpcState)
        discordReconnectBtn = findViewById(R.id.discordReconnectBtn)
        discordChannelTitle = findViewById(R.id.discordChannelTitle)
        discordLastEvent = findViewById(R.id.discordLastEvent)
        discordMembersEmpty = findViewById(R.id.discordMembersEmpty)
        discordMembersList = findViewById(R.id.discordMembersList)
        discordKeybindsSummary = findViewById(R.id.discordKeybindsSummary)
        discordEditKeybindsBtn = findViewById(R.id.discordEditKeybindsBtn)
        previewStatusText = findViewById(R.id.previewStatusText)
        designPreview = findViewById(R.id.designPreview)
        applyDesignBtn = findViewById(R.id.applyDesignBtn)
        resetPreviewBtn = findViewById(R.id.resetPreviewBtn)
        designPresetRow = findViewById(R.id.designPresetRow)
        designColorsHeading = findViewById(R.id.designColorsHeading)
        designColorRow = findViewById(R.id.designColorRow)
        glassAccentBtn = findViewById(R.id.glassAccentBtn)
        glassFullBtn = findViewById(R.id.glassFullBtn)
        glassMatteBtn = findViewById(R.id.glassMatteBtn)
        timelinePreviewBox = findViewById(R.id.timelinePreviewBox)
        timelineLivePreview = findViewById(R.id.timelineLivePreview)
        timelinePreviewPos = findViewById(R.id.timelinePreviewPos)
        timelinePreviewHint = findViewById(R.id.timelinePreviewHint)
        timelineStyleRow = findViewById(R.id.timelineStyleRow)
        customCharPanel = findViewById(R.id.customCharPanel)
        customCharPresetRow = findViewById(R.id.customCharPresetRow)
        customCharInput = findViewById(R.id.customCharInput)
        customTrailRow = findViewById(R.id.customTrailRow)
        visualizersCheck = findViewById(R.id.visualizersCheck)
        lowPowerCheck = findViewById(R.id.lowPowerCheck)
        scanlinesCheck = findViewById(R.id.scanlinesCheck)
        showMixerTabCheck = findViewById(R.id.showMixerTabCheck)
        showMediaTabCheck = findViewById(R.id.showMediaTabCheck)
        showDeckTabCheck = findViewById(R.id.showDeckTabCheck)
        showDiscordTabCheck = findViewById(R.id.showDiscordTabCheck)
        showPowerTabCheck = findViewById(R.id.showPowerTabCheck)
        themeSwatchGrid = findViewById(R.id.themeSwatchGrid)
        accentSwatchRow = findViewById(R.id.accentSwatchRow)
        oledBlackCheck = findViewById(R.id.oledBlackCheck)
        cornerSpinner = findViewById(R.id.cornerSpinner)
        buttonStyleSpinner = findViewById(R.id.buttonStyleSpinner)
        animSpinner = findViewById(R.id.animSpinner)
        deckColsSpinner = findViewById(R.id.deckColsSpinner)
        compactModeCheck = findViewById(R.id.compactModeCheck)
        callsignInput = findViewById(R.id.callsignInput)
        settingsSummary = findViewById(R.id.settingsSummary)
        updateBanner = findViewById(R.id.updateBanner)
        updateBannerTitle = findViewById(R.id.updateBannerTitle)
        updateBannerSub = findViewById(R.id.updateBannerSub)
        updateBannerBtn = findViewById(R.id.updateBannerBtn)
        updateBannerCloseBtn = findViewById(R.id.updateBannerCloseBtn)
        updateVersionText = findViewById(R.id.updateVersionText)
        updateStatusText = findViewById(R.id.updateStatusText)
        updateNotesText = findViewById(R.id.updateNotesText)
        updateProgressBar = findViewById(R.id.updateProgressBar)
        updateInstallBtn = findViewById(R.id.updateInstallBtn)
        updateCheckBtn = findViewById(R.id.updateCheckBtn)
        updateReleasesBtn = findViewById(R.id.updateReleasesBtn)
        setupUpdateControls()

        miniPlayerText?.setOnClickListener { selectTab(TAB_REMOTE) }
        miniPlayPauseBtn?.setOnClickListener {
            miniSession?.let { mixerClient?.sendMedia("play_pause", it.id) }
        }
        miniWatchBtn?.setOnClickListener {
            miniSession?.let { s -> launchWatch(s.id, s.app, s.appId, s.mixerId, s.title) }
        }

        setupRemoteControls()
        setupDeckAndDiscordControls()
        setupSettingsControls()

        hostInput.setText(store.host)
        hostInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val typed = s?.toString()?.trim() ?: ""
                if (typed != store.host) {
                    // Typed by hand: the PC's name is no longer known, and the mixer should reconnect.
                    store.host = typed
                    store.name = ""
                    mixerClient?.reconnect()
                }
            }
        })

        findButton.setOnClickListener { findPc() }
        pairButton.setOnClickListener { pairNow() }
        // First launch (nothing saved yet): look for the PC without being asked.
        if (savedInstanceState == null && hostInput.text.isBlank()) findPc()

        if (!didAutoCheckUpdate) {
            didAutoCheckUpdate = true
            handler.postDelayed({
                if (!isFinishing && !isDestroyed) checkForUpdates(silent = true)
            }, 2200L)
        }

        tabAudio.setOnClickListener { selectTab(TAB_AUDIO) }
        tabMixer.setOnClickListener { selectTab(TAB_MIXER) }
        tabRemote.setOnClickListener { selectTab(TAB_REMOTE) }
        tabDeck.setOnClickListener { selectTab(TAB_DECK) }
        tabDiscord.setOnClickListener { selectTab(TAB_DISCORD) }
        tabPower.setOnClickListener { selectTab(TAB_POWER) }
        tabSettings.setOnClickListener { selectTab(TAB_SETTINGS) }
        selectTab(tab)

        sysButton.setOnClickListener {
            if (StreamState.sysRunning) sendToService(StreamService.ACTION_STOP_SYS) else begin(PENDING_SYS)
        }
        micButton.setOnClickListener {
            if (StreamState.micRunning) sendToService(StreamService.ACTION_STOP_MIC) else begin(PENDING_MIC)
        }
        pcButton.setOnClickListener {
            if (StreamState.pcRunning) sendToService(StreamService.ACTION_STOP_PC) else begin(PENDING_PC)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("pending", pendingAction)
        outState.putInt("tab", tab)
    }

    override fun onResume() {
        super.onResume()
        startMixer()
        handler.post(ticker)
        if (pendingInstallApk && AppUpdater.canInstallPackages(this)) {
            pendingInstallApk = false
            try {
                AppUpdater.launchInstaller(this)
            } catch (e: Exception) {
                updateStatusText.text = "Could not open installer: ${e.message}"
            }
        }
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        mixerClient?.stop()
        mixerClient = null
        super.onPause()
    }

    // ---------------------------------------------------------------- tabs

    private fun tabOrderIndex(t: Int): Int = when (t) {
        TAB_AUDIO -> 0
        TAB_MIXER -> 1
        TAB_REMOTE -> 2
        TAB_DECK -> 3
        TAB_DISCORD -> 4
        TAB_POWER -> 5
        else -> 6
    }

    private fun selectTab(selected: Int, animate: Boolean = true) {
        val prev = tab
        tab = selected
        StreamState.onAudioTab = (selected == TAB_AUDIO)
        pageAudio.visibility = if (selected == TAB_AUDIO) View.VISIBLE else View.GONE
        pageMixer.visibility = if (selected == TAB_MIXER) View.VISIBLE else View.GONE
        pageRemote.visibility = if (selected == TAB_REMOTE) View.VISIBLE else View.GONE
        pageDeck.visibility = if (selected == TAB_DECK) View.VISIBLE else View.GONE
        pageDiscord.visibility = if (selected == TAB_DISCORD) View.VISIBLE else View.GONE
        pagePower.visibility = if (selected == TAB_POWER) View.VISIBLE else View.GONE
        pageSettings.visibility = if (selected == TAB_SETTINGS) View.VISIBLE else View.GONE
        styleTab(tabAudio, selected == TAB_AUDIO)
        styleTab(tabMixer, selected == TAB_MIXER)
        styleTab(tabRemote, selected == TAB_REMOTE)
        styleTab(tabDeck, selected == TAB_DECK)
        styleTab(tabDiscord, selected == TAB_DISCORD)
        styleTab(tabPower, selected == TAB_POWER)
        styleTab(tabSettings, selected == TAB_SETTINGS)
        mixerClient?.setActiveTab(selected)

        if (animate && prev != selected) {
            val activePage = when (selected) {
                TAB_AUDIO -> pageAudio
                TAB_MIXER -> pageMixer
                TAB_REMOTE -> pageRemote
                TAB_DECK -> pageDeck
                TAB_DISCORD -> pageDiscord
                TAB_POWER -> pagePower
                else -> pageSettings
            }
            val goingRight = tabOrderIndex(selected) >= tabOrderIndex(prev)
            RetroTheme.animateTabIn(activePage, store.animationStyle, goingRight)

            val activeTabBtn = when (selected) {
                TAB_AUDIO -> tabAudio
                TAB_MIXER -> tabMixer
                TAB_REMOTE -> tabRemote
                TAB_DECK -> tabDeck
                TAB_DISCORD -> tabDiscord
                TAB_POWER -> tabPower
                else -> tabSettings
            }
            RetroTheme.pulsePop(activeTabBtn, uiAppearance.animateButtons, fromScale = 0.90f)
            (activeTabBtn.parent?.parent as? android.widget.HorizontalScrollView)?.post {
                val targetX = (activeTabBtn.left - ((activeTabBtn.parent?.parent as? View)?.width ?: 0) / 3).coerceAtLeast(0)
                (activeTabBtn.parent?.parent as? android.widget.HorizontalScrollView)?.smoothScrollTo(targetX, 0)
            }
        }
    }

    private fun styleTab(button: Button, on: Boolean) {
        val face = if (uiAppearance.design.useMonoFont) android.graphics.Typeface.MONOSPACE else android.graphics.Typeface.SANS_SERIF
        button.typeface = android.graphics.Typeface.create(face, if (on) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        button.background = RetroTheme.makeTabDrawable(uiAppearance, on, resources.displayMetrics.density)
        button.setTextColor(if (on) activePalette.onAccent else activePalette.muted)
    }

    // ---------------------------------------------------------------- screen

    private fun refresh() {
        if (uiAppearance.design.useMonoFont) {
            cursor.visibility = if ((ticks / 6) % 2 == 0) View.VISIBLE else View.INVISIBLE
        } else {
            cursor.visibility = View.GONE
        }

        render(sysButton, sysStatus, sysMeter, StreamState.sysRunning, StreamState.sysStatus, StreamState.sysLevel)
        render(micButton, micStatus, micMeter, StreamState.micRunning, StreamState.micStatus, StreamState.micLevel)
        render(pcButton, pcStatus, pcMeter, StreamState.pcRunning, StreamState.pcStatus, StreamState.pcLevel)
        renderPairing()
        renderMiniPlayer()
        if (tab == TAB_MIXER) renderMixer()
        if (tab == TAB_REMOTE) renderRemote()
        if (tab == TAB_DECK) renderDeck()
        if (tab == TAB_DISCORD) renderDiscord()
        if (tab == TAB_POWER) renderPower()
    }

    private fun renderMiniPlayer() {
        val pill = miniPlayerPill ?: return
        val animOn = uiAppearance.animateButtons
        if (!MixerState.connected || !uiAppearance.design.showMiniPlayer || tab == TAB_REMOTE) {
            RetroTheme.animateSlideVisible(pill, visible = false, fromYDp = 24f, enabled = animOn)
            miniSession = null
            return
        }
        val active = MixerState.mediaSessions.firstOrNull { it.playing }
            ?: MixerState.mediaSessions.firstOrNull { it.title.isNotEmpty() }
        if (active == null) {
            RetroTheme.animateSlideVisible(pill, visible = false, fromYDp = 24f, enabled = animOn)
            miniSession = null
            return
        }
        miniSession = active
        val appTag = active.app.ifEmpty { "Media" }
        val title = active.title.ifEmpty { appTag }
        val dot = if (active.playing) "●" else "◌"
        miniPlayerText?.text = "$dot $appTag · $title"
        miniPlayerText?.setTextColor(activePalette.text)
        miniPlayPauseBtn?.text = if (active.playing) "||" else "▶"
        miniWatchBtn?.visibility = if (isVideoMedia(active)) View.VISIBLE else View.GONE
        RetroTheme.animateSlideVisible(pill, visible = true, fromYDp = 24f, enabled = animOn)
    }

    /** True for video players & browsers (YouTube, Netflix, VLC, Chrome, etc.); false for audio-only players (Spotify, YouTube Music, Apple Music, SoundCloud, etc.). */
    private fun isVideoMedia(m: MediaInfo): Boolean {
        val app = m.app.lowercase()
        val id = m.appId.lowercase()
        val emb = m.emblem.lowercase()

        if (app.contains("youtube music") || id.contains("music.youtube")) return false
        if (emb in setOf("spotify", "apple", "soundcloud")) return false

        val audioOnlyHints = listOf(
            "spotify", "apple music", "applemusic", "itunes", "soundcloud",
            "tidal", "deezer", "amazon music", "amazonmusic", "pandora",
            "aimp", "foobar", "winamp", "musicbee"
        )
        if (audioOnlyHints.any { app.contains(it) || id.contains(it) }) return false

        if (emb in setOf("youtube", "netflix", "twitch", "vlc", "chrome", "browser", "video")) return true

        val videoHints = listOf(
            "youtube", "netflix", "twitch", "vlc", "mpv", "mpc", "potplayer",
            "plex", "disney", "prime video", "hulu", "crunchyroll", "bilibili",
            "vimeo", "dailymotion", "kick", "chrome", "edge", "firefox", "brave", "opera", "vivaldi"
        )
        return videoHints.any { app.contains(it) || id.contains(it) }
    }

    private fun launchWatch(sessionId: String, appName: String, appId: String, mixerId: String, title: String) {
        val host = hostInput.text.toString().trim().ifEmpty { store.host }
        if (host.isEmpty() || !store.paired) {
            toast("CONNECT & PAIR WITH PC FIRST")
            return
        }
        val watchIntent = Intent(this, MediaWatchActivity::class.java)
            .putExtra(MediaWatchActivity.EXTRA_HOST, host)
            .putExtra(MediaWatchActivity.EXTRA_SESSION_ID, sessionId)
            .putExtra(MediaWatchActivity.EXTRA_APP, appName)
            .putExtra(MediaWatchActivity.EXTRA_APP_ID, appId)
            .putExtra(MediaWatchActivity.EXTRA_MIXER_ID, mixerId)
            .putExtra(MediaWatchActivity.EXTRA_TITLE, title)
        startActivity(watchIntent)
    }

    // ---------------------------------------------------------------- pairing

    private var pairing = false
    private var pairMessage: String? = null

    private fun renderPairing() {
        val paired = store.paired
        if (!paired && pairMessage?.startsWith("PAIRED") == true) pairMessage = null
        pairButton.isEnabled = !pairing
        pairButton.text = if (pairing) "[ ... ]" else if (paired) "[ RE-PAIR ]" else "[ PAIR ]"
        val text = pairMessage ?: if (paired) "PAIRED. THIS PHONE CAN CONNECT." else "NOT PAIRED. TYPE THE CODE SHOWN ON THE PC."
        pairStatus.text = "> $text"
        pairStatus.setTextColor(if (paired) activePalette.accent else activePalette.secondary)
    }

    private fun pairNow() {
        val host = hostInput.text.toString().trim()
        if (host.isEmpty()) {
            pairMessage = "TAP FIND PC FIRST"
            return
        }
        if (pairing) return
        pairing = true
        pairMessage = "PAIRING..."
        store.host = host
        val code = codeInput.text.toString()

        Thread {
            val result = PcAuth.pair(host, code, store)
            runOnUiThread {
                pairing = false
                pairMessage = when (result) {
                    is PcAuth.PairResult.Ok -> {
                        codeInput.setText("")
                        store.name = result.pcName
                        mixerClient?.reconnect()
                        "PAIRED WITH ${result.pcName.uppercase()}"
                    }
                    PcAuth.PairResult.WrongCode -> "WRONG CODE"
                    PcAuth.PairResult.NoCode -> "NO VALID CODE ON THE PC. PRESS NEW CODE THERE."
                    is PcAuth.PairResult.Failed -> result.reason
                }
            }
        }.start()
    }

    private fun render(
        button: Button,
        status: TextView,
        meter: LedMeterView,
        running: Boolean,
        text: String,
        level: Float
    ) {
        button.text = if (running) "[ STOP ]" else "[ START ]"
        status.text = "> $text"
        status.setTextColor(
            when {
                text.startsWith("LIVE") -> activePalette.accent
                running -> activePalette.secondary
                else -> activePalette.muted
            }
        )
        val showMeters = store.visualizers
        meter.visibility = if (showMeters) View.VISIBLE else View.GONE
        if (showMeters) meter.setLevel(if (running) level else 0f)
    }

    // ---------------------------------------------------------------- mixer

    private fun startMixer() {
        mixerClient?.stop()
        val client = MixerClient(
            context = applicationContext,
            store = store,
            getHost = { store.host },
            getSavedName = { store.name },
            onHostFound = { pc ->
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) useFound(pc, reconnect = false)
                }
            }
        )
        mixerClient = client
        client.setActiveTab(tab)
        client.start()
    }

    private fun renderMixer() {
        val connected = MixerState.connected

        val device = MixerState.device
        mixStatus.text = "> ${MixerState.status}" + if (connected && device.isNotEmpty()) " // ${device.uppercase()}" else ""
        mixStatus.setTextColor(getColor(if (connected) R.color.green else R.color.amber))

        mixHint.visibility = if (connected) View.GONE else View.VISIBLE
        mixHint.text = if (!store.paired) {
            "NOT PAIRED. OPEN THE AUDIO TAB, TYPE THE CODE SHOWN ON THE PC AND TAP PAIR."
        } else if (store.host.isEmpty()) {
            "NO PC YET. OPEN THE AUDIO TAB AND TAP FIND PC, OR TYPE THE PC ADDRESS."
        } else {
            "CANNOT REACH THE PC. IS AUDIO HUB OPEN AND RECEIVING? THE APP KEEPS TRYING AND SEARCHES FOR THE PC AGAIN BY ITSELF."
        }

        val items: List<MixerApp> =
            if (connected) listOf(MixerState.master) + MixerState.apps.sortedBy { it.name.lowercase() }
            else emptyList()

        // Remove rows for apps that are gone.
        val ids = items.map { it.id }.toSet()
        for (id in rows.keys.filter { it !in ids }) {
            rows.remove(id)?.let { mixerList.removeView(it.view) }
        }

        // Add new rows and keep the order.
        items.forEachIndexed { index, app ->
            val row = rows.getOrPut(app.id) { createRow(app.id) }
            if (mixerList.getChildAt(index) !== row.view) {
                (row.view.parent as? LinearLayout)?.removeView(row.view)
                mixerList.addView(row.view, index)
            }
            bindRow(row, app)
        }
    }

    private fun createRow(id: String): MixerRow {
        val view = layoutInflater.inflate(R.layout.item_mixer_row, mixerList, false)
        val row = MixerRow(
            view,
            view.findViewById(R.id.rowName),
            view.findViewById(R.id.rowPercent),
            view.findViewById(R.id.rowSeek),
            view.findViewById(R.id.rowMute),
            view.findViewById(R.id.rowMeter)
        )
        RetroTheme.applyToTree(view, uiAppearance, resources.displayMetrics.density)
        row.seek.max = 100

        row.seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val now = SystemClock.uptimeMillis()
                row.lastTouch = now
                row.percent.text = "$progress%"
                if (now - row.lastSent >= 40) {
                    row.lastSent = now
                    mixerClient?.setVolume(id, progress / 100f)
                }
            }

            override fun onStartTrackingTouch(bar: SeekBar) {
                row.dragging = true
            }

            override fun onStopTrackingTouch(bar: SeekBar) {
                row.dragging = false
                row.lastTouch = SystemClock.uptimeMillis()
                mixerClient?.setVolume(id, bar.progress / 100f)
            }
        })

        row.mute.setOnClickListener {
            row.muted = !row.muted
            row.lastTouch = SystemClock.uptimeMillis()
            showMute(row)
            mixerClient?.setMute(id, row.muted)
        }
        return row
    }

    private fun bindRow(row: MixerRow, app: MixerApp) {
        val live = app.active || app.id == "master"
        row.name.text = app.name.uppercase()
        row.name.setTextColor(if (live) activePalette.text else activePalette.muted)

        // Don't fight the finger: ignore the PC's values while dragging and for a moment afterwards.
        val settling = row.dragging || SystemClock.uptimeMillis() - row.lastTouch < 700
        if (!settling) {
            val percent = (app.volume * 100f).roundToInt().coerceIn(0, 100)
            row.seek.progress = percent
            row.percent.text = "$percent%"
            row.muted = app.mute
            showMute(row)
        }
        val showMeters = store.visualizers
        row.meter.visibility = if (showMeters) View.VISIBLE else View.GONE
        if (showMeters) row.meter.setLevel(if (row.muted) 0f else app.peak)
    }

    private fun showMute(row: MixerRow) {
        row.mute.text = if (row.muted) "[ OFF ]" else "[ ON ]"
        row.mute.alpha = if (row.muted) 0.55f else 1f
    }

    // ---------------------------------------------------------------- remote (media + power)

    private fun setupRemoteControls() {
        powerLockBtn.setOnClickListener {
            if (!MixerState.connected || !MixerState.powerAllowed) return@setOnClickListener
            mixerClient?.sendPower("lock")
            toast("LOCKING PC...")
        }

        powerSleepBtn.setOnClickListener {
            if (!MixerState.connected || !MixerState.powerAllowed) return@setOnClickListener
            showRetroConfirm(
                title = "[ SLEEP PC? ]",
                message = "PUT YOUR PC TO SLEEP NOW?",
                confirmText = "[ SLEEP ]",
                destructive = false
            ) {
                mixerClient?.sendPower("sleep")
                toast("PUTTING PC TO SLEEP...")
            }
        }

        powerRestartBtn.setOnClickListener {
            if (!MixerState.connected || !MixerState.powerAllowed) return@setOnClickListener
            showRetroConfirm(
                title = "[ RESTART PC? ]",
                message = "RESTART YOUR PC NOW? UNSAVED WORK ON THE PC MAY BE LOST.",
                confirmText = "[ RESTART ]",
                destructive = true
            ) {
                mixerClient?.sendPower("restart")
                toast("RESTARTING PC...")
            }
        }

        powerShutdownBtn.setOnClickListener {
            if (!MixerState.connected || !MixerState.powerAllowed) return@setOnClickListener
            showRetroConfirm(
                title = "[ SHUTDOWN PC? ]",
                message = "SHUT DOWN YOUR PC NOW? UNSAVED WORK ON THE PC MAY BE LOST.",
                confirmText = "[ SHUTDOWN ]",
                destructive = true
            ) {
                mixerClient?.sendPower("shutdown")
                toast("SHUTTING DOWN PC...")
            }
        }
    }

    private fun renderRemote() {
        val connected = MixerState.connected
        val device = MixerState.device
        remoteStatus.text = "> ${MixerState.status}" + if (connected && device.isNotEmpty()) " // ${device.uppercase()}" else ""
        remoteStatus.setTextColor(getColor(if (connected) R.color.green else R.color.amber))

        remoteHint.visibility = if (connected) View.GONE else View.VISIBLE
        remoteHint.text = if (!store.paired) {
            "NOT PAIRED. OPEN THE AUDIO TAB, TYPE THE CODE SHOWN ON THE PC AND TAP PAIR."
        } else if (store.host.isEmpty()) {
            "NO PC YET. OPEN THE AUDIO TAB AND TAP FIND PC."
        } else {
            "CANNOT REACH THE PC. IS AUDIO HUB OPEN AND RECEIVING?"
        }

        val sessions = if (connected) MixerState.mediaSessions else emptyList()
        mediaEmptyPanel.visibility = if (sessions.isEmpty()) View.VISIBLE else View.GONE

        // Remove cards for apps that closed.
        val liveIds = sessions.map { it.id }.toSet()
        for (id in mediaCards.keys.filter { it !in liveIds }) {
            mediaCards.remove(id)?.let { mediaList.removeView(it.view) }
        }

        // Add/order/bind one independent MediaCard per active app.
        sessions.forEachIndexed { index, session ->
            val isNew = !mediaCards.containsKey(session.id)
            val card = mediaCards.getOrPut(session.id) { createMediaCard(session.id) }
            if (mediaList.getChildAt(index) !== card.view) {
                (card.view.parent as? android.view.ViewGroup)?.removeView(card.view)
                mediaList.addView(card.view, index.coerceAtMost(mediaList.childCount))
            }
            bindMediaCard(card, index + 1, session)
            if (isNew) {
                RetroTheme.animateCardEnter(card.view, delayMs = (index * 40L).coerceAtMost(200L), enabled = uiAppearance.animateButtons)
            }
        }
    }

    private fun createMediaCard(sessionId: String): MediaCard {
        val view = layoutInflater.inflate(R.layout.item_media_card, mediaList, false)
        val card = MediaCard(
            sessionId = sessionId,
            view = view,
            heading = view.findViewById(R.id.cardHeading),
            emblem = view.findViewById(R.id.cardEmblem),
            emblemGlyph = view.findViewById(R.id.cardEmblemGlyph),
            art = view.findViewById(R.id.cardArt),
            title = view.findViewById(R.id.cardTitle),
            artist = view.findViewById(R.id.cardArtist),
            playState = view.findViewById(R.id.cardPlayState),
            pacman = view.findViewById(R.id.cardPacman),
            timePos = view.findViewById(R.id.cardTimePos),
            timeDur = view.findViewById(R.id.cardTimeDur),
            prevBtn = view.findViewById(R.id.cardPrevBtn),
            playPauseBtn = view.findViewById(R.id.cardPlayPauseBtn),
            nextBtn = view.findViewById(R.id.cardNextBtn),
            videoControlsRow = view.findViewById(R.id.cardVideoControlsRow),
            rewBtn = view.findViewById(R.id.cardRewBtn),
            fullBtn = view.findViewById(R.id.cardFullBtn),
            ccBtn = view.findViewById(R.id.cardCcBtn),
            fwdBtn = view.findViewById(R.id.cardFwdBtn),
            watchRow = view.findViewById(R.id.cardWatchRow),
            watchBtn = view.findViewById(R.id.cardWatchBtn),
            remoteBtn = view.findViewById(R.id.cardRemoteBtn),
            volLabel = view.findViewById(R.id.cardVolLabel),
            volPercent = view.findViewById(R.id.cardVolPercent),
            volMeter = view.findViewById(R.id.cardVolMeter),
            volSeek = view.findViewById(R.id.cardVolSeek),
            volMute = view.findViewById(R.id.cardVolMute)
        )
        RetroTheme.applyToTree(view, uiAppearance, resources.displayMetrics.density)

        card.pacman.onLivePosition = { posMs, durMs, _ ->
            card.timePos.text = PacmanProgressView.formatTime(posMs)
            card.timeDur.text = if (durMs > 0L) PacmanProgressView.formatTime(durMs) else "LIVE"
        }
        card.pacman.onSeek = { targetMs ->
            mixerClient?.sendMediaSeek(sessionId, targetMs)
        }

        card.prevBtn.setOnClickListener { mixerClient?.sendMedia("prev", sessionId) }
        card.playPauseBtn.setOnClickListener { mixerClient?.sendMedia("play_pause", sessionId) }
        card.nextBtn.setOnClickListener { mixerClient?.sendMedia("next", sessionId) }
        card.rewBtn.setOnClickListener {
            val m = MixerState.mediaSessions.firstOrNull { it.id == sessionId }
            if (m != null && m.durMs > 0L && m.canSeek) {
                val target = (card.pacman.currentDisplayPosMs() - 10_000L).coerceIn(0L, m.durMs)
                card.pacman.setTimeline(target, m.durMs, m.playing, true)
                mixerClient?.sendMediaSeek(sessionId, target)
            } else {
                mixerClient?.sendWindowKey(sessionId, card.appName, card.appId, card.mixerId, card.mediaTitle, "LEFT")
            }
        }
        card.fwdBtn.setOnClickListener {
            val m = MixerState.mediaSessions.firstOrNull { it.id == sessionId }
            if (m != null && m.durMs > 0L && m.canSeek) {
                val target = (card.pacman.currentDisplayPosMs() + 10_000L).coerceIn(0L, m.durMs)
                card.pacman.setTimeline(target, m.durMs, m.playing, true)
                mixerClient?.sendMediaSeek(sessionId, target)
            } else {
                mixerClient?.sendWindowKey(sessionId, card.appName, card.appId, card.mixerId, card.mediaTitle, "RIGHT")
            }
        }
        card.fullBtn.setOnClickListener {
            mixerClient?.sendWindowKey(sessionId, card.appName, card.appId, card.mixerId, card.mediaTitle, "FULLSCREEN")
            toast("Fullscreen (F)")
        }
        card.ccBtn.setOnClickListener {
            mixerClient?.sendWindowKey(sessionId, card.appName, card.appId, card.mixerId, card.mediaTitle, "CAPTIONS")
            toast("Captions toggled")
        }
        card.watchBtn.setOnClickListener {
            launchWatch(sessionId, card.appName, card.appId, card.mixerId, card.mediaTitle)
        }
        card.remoteBtn.setOnClickListener {
            showWindowRemoteDialog(sessionId, card.appName, card.appId, card.mixerId, card.mediaTitle)
        }

        card.volSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val targetId = card.mixerId
                if (targetId.isEmpty()) return
                val now = SystemClock.uptimeMillis()
                card.lastTouch = now
                card.volPercent.text = "$progress%"
                if (now - card.lastSent >= 40) {
                    card.lastSent = now
                    mixerClient?.setVolume(targetId, progress / 100f)
                }
            }

            override fun onStartTrackingTouch(bar: SeekBar) {
                card.dragging = true
            }

            override fun onStopTrackingTouch(bar: SeekBar) {
                card.dragging = false
                val targetId = card.mixerId
                if (targetId.isEmpty()) return
                card.lastTouch = SystemClock.uptimeMillis()
                mixerClient?.setVolume(targetId, bar.progress / 100f)
            }
        })

        card.volMute.setOnClickListener {
            val targetId = card.mixerId
            if (targetId.isEmpty()) return@setOnClickListener
            card.muted = !card.muted
            card.lastTouch = SystemClock.uptimeMillis()
            card.volMute.text = if (card.muted) "[ OFF ]" else "[ ON ]"
            card.volMute.alpha = if (card.muted) 0.55f else 1f
            mixerClient?.setMute(targetId, card.muted)
        }

        return card
    }

    private fun bindMediaCard(card: MediaCard, number: Int, m: MediaInfo) {
        card.mixerId = m.mixerId
        card.appName = m.app
        card.appId = m.appId
        card.mediaTitle = m.title
        val appLabel = m.app.ifEmpty { "MEDIA" }.uppercase()
        val (emblemColor, glyph) = emblemStyle(m.emblem)

        card.heading.text = "[$number] $appLabel"
        card.emblem.text = "[ $appLabel ]"
        card.emblem.setTextColor(emblemColor)
        card.emblemGlyph.text = glyph
        card.emblemGlyph.setTextColor(emblemColor)

        if (m.art != null) {
            if (m.artHash != card.lastArtHash) {
                card.art.setImageBitmap(m.art)
                card.lastArtHash = m.artHash
                if (uiAppearance.animateButtons) {
                    card.art.animate().cancel()
                    card.art.alpha = 0f
                    card.art.animate().alpha(1f).setDuration(220).start()
                }
            }
            card.art.visibility = View.VISIBLE
            card.emblemGlyph.visibility = View.GONE
        } else {
            card.art.visibility = View.GONE
            card.emblemGlyph.visibility = View.VISIBLE
            card.lastArtHash = ""
        }

        card.title.text = m.title.ifEmpty { appLabel }
        card.artist.text = m.artist.ifEmpty { appLabel }
        card.playState.text = if (m.playing) "> PLAYING" else "> PAUSED"
        card.playState.setTextColor(getColor(if (m.playing) R.color.green else R.color.amber))
        card.pacman.setTimeline(m.posMs, m.durMs, m.playing, m.canSeek, m.receivedAtMs)
        card.playPauseBtn.text = if (m.playing) "[ || PAUSE ]" else "[ > PLAY ]"

        // Show video controls (-10s, F FULL, C CC, +10s, WATCH LIVE, TOUCHPAD) only for video/browser apps.
        val videoVis = if (isVideoMedia(m)) View.VISIBLE else View.GONE
        card.videoControlsRow.visibility = videoVis
        card.watchRow.visibility = videoVis

        // Independent app-only volume slider (never touches PC master volume).
        val targetApp = if (m.mixerId.isNotEmpty()) {
            MixerState.apps.firstOrNull { it.id == m.mixerId }
        } else null

        val hasAppVol = targetApp != null
        card.volSeek.isEnabled = hasAppVol
        card.volMute.isEnabled = hasAppVol
        card.volSeek.alpha = if (hasAppVol) 1f else 0.4f

        val showMeters = store.visualizers
        card.volMeter.visibility = if (showMeters) View.VISIBLE else View.GONE

        if (targetApp != null) {
            card.volLabel.text = "$appLabel VOLUME"
            val settling = card.dragging || SystemClock.uptimeMillis() - card.lastTouch < 700
            if (!settling) {
                val pct = (targetApp.volume * 100f).roundToInt().coerceIn(0, 100)
                card.volSeek.progress = pct
                card.volPercent.text = "$pct%"
                card.muted = targetApp.mute
                card.volMute.text = if (card.muted) "[ OFF ]" else "[ ON ]"
                card.volMute.alpha = if (card.muted) 0.55f else 1f
            }
            if (showMeters) card.volMeter.setLevel(if (card.muted) 0f else targetApp.peak)
        } else {
            card.volLabel.text = "$appLabel VOLUME (NO AUDIO YET)"
            card.volPercent.text = "--"
            card.volSeek.progress = 0
            card.volMute.text = "[ -- ]"
            card.volMute.alpha = 0.4f
            if (showMeters) card.volMeter.setLevel(0f)
        }
    }

    private data class DeckPreset(
        val display: String,
        val label: String,
        val type: String,
        val value: String,
        val color: String,
        val category: String
    )

    private fun setupDeckAndDiscordControls() {
        val filterCategories = arrayOf("All", "Apps", "Windows", "Media", "Gaming", "Custom")
        val filterAdapter = object : android.widget.ArrayAdapter<String>(
            this, android.R.layout.simple_spinner_item, filterCategories.map { it.uppercase() }
        ) {
            override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup): View {
                val v = super.getView(position, convertView, parent) as TextView
                v.setTextColor(activePalette.accent)
                v.typeface = if (uiAppearance.design.useMonoFont) android.graphics.Typeface.MONOSPACE else android.graphics.Typeface.SANS_SERIF
                v.textSize = 13f
                return v
            }
            override fun getDropDownView(position: Int, convertView: View?, parent: android.view.ViewGroup): View {
                val v = super.getDropDownView(position, convertView, parent) as TextView
                v.setTextColor(activePalette.text)
                v.setBackgroundColor(activePalette.panel)
                v.typeface = if (uiAppearance.design.useMonoFont) android.graphics.Typeface.MONOSPACE else android.graphics.Typeface.SANS_SERIF
                v.textSize = 13f
                val pad = (12 * resources.displayMetrics.density).roundToInt()
                v.setPadding(pad, pad, pad, pad)
                return v
            }
        }
        deckCategorySpinner.adapter = filterAdapter
        deckCategorySpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, pos: Int, id: Long) {
                selectedDeckCategory = filterCategories[pos]
                lastDeckKey = "" // force redraw
                if (tab == TAB_DECK) renderDeck()
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }

        deckAddBtn.setOnClickListener { showAddDeckDialog() }

        discordMuteBtn.setOnClickListener {
            if (!MixerState.connected) return@setOnClickListener
            mixerClient?.sendDiscord("mute")
        }
        discordDeafenBtn.setOnClickListener {
            if (!MixerState.connected) return@setOnClickListener
            mixerClient?.sendDiscord("deafen")
        }
        discordStreamBtn.setOnClickListener {
            if (!MixerState.connected) return@setOnClickListener
            mixerClient?.sendDiscord("stream")
            toast("TOGGLING DISCORD STREAM...")
        }
        discordReconnectBtn.setOnClickListener {
            if (!MixerState.connected) return@setOnClickListener
            mixerClient?.sendDiscord("reconnect")
            toast("RECONNECTING DISCORD RPC...")
        }
        discordEditKeybindsBtn.setOnClickListener {
            if (!MixerState.connected) {
                toast("CONNECT TO YOUR PC FIRST")
                return@setOnClickListener
            }
            showDiscordKeybindsDialog()
        }
    }

    private fun showDiscordKeybindsDialog() {
        val d = MixerState.discord
        val dp = resources.displayMetrics.density
        val pad = (16 * dp).roundToInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, (12 * dp).roundToInt(), pad, (8 * dp).roundToInt())
            setBackgroundColor(activePalette.panel)
        }

        fun makeField(label: String, initial: String): EditText {
            val tv = TextView(this).apply {
                text = label
                typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
                textSize = 11f
                setTextColor(activePalette.accent)
                setPadding(0, (8 * dp).roundToInt(), 0, (4 * dp).roundToInt())
            }
            val et = EditText(this).apply {
                setText(initial)
                setSingleLine(true)
                hint = "e.g. CTRL+SHIFT+M or F10"
                typeface = android.graphics.Typeface.MONOSPACE
                textSize = 13f
                setTextColor(activePalette.text)
                setHintTextColor(activePalette.muted)
                background = RetroTheme.makeInputDrawable(uiAppearance, dp)
                val ip = (10 * dp).roundToInt()
                setPadding(ip, ip, ip, ip)
            }
            root.addView(tv)
            root.addView(et)
            return et
        }

        val hint = TextView(this).apply {
            text = "Format: CTRL+SHIFT+M, CTRL+ALT+D, ALT+F9, F10, etc."
            typeface = android.graphics.Typeface.MONOSPACE
            textSize = 10.5f
            setTextColor(activePalette.muted)
        }
        root.addView(hint)

        val muteEt = makeField("MUTE KEYBIND", d.muteHotkey)
        val deafenEt = makeField("DEAFEN KEYBIND", d.deafenHotkey)
        val streamEt = makeField("GO LIVE / STREAM KEYBIND", d.streamHotkey)

        val scroll = android.widget.ScrollView(this).apply { addView(root) }
        val dialog = android.app.AlertDialog.Builder(this)
            .setTitle("Discord Keybinds")
            .setView(scroll)
            .setPositiveButton("Save to PC") { _, _ ->
                val m = muteEt.text.toString().trim().uppercase().ifEmpty { "CTRL+SHIFT+M" }
                val df = deafenEt.text.toString().trim().uppercase().ifEmpty { "CTRL+SHIFT+D" }
                val st = streamEt.text.toString().trim().uppercase().ifEmpty { "CTRL+SHIFT+S" }
                mixerClient?.sendDiscordHotkeys(m, df, st)
                MixerState.discord = MixerState.discord.copy(
                    muteHotkey = m,
                    deafenHotkey = df,
                    streamHotkey = st
                )
                renderDiscord()
                toast("SAVED KEYBINDS TO PC")
            }
            .setNeutralButton("Reset Defaults") { _, _ ->
                mixerClient?.sendDiscordHotkeys("CTRL+SHIFT+M", "CTRL+SHIFT+D", "CTRL+SHIFT+S")
                MixerState.discord = MixerState.discord.copy(
                    muteHotkey = "CTRL+SHIFT+M",
                    deafenHotkey = "CTRL+SHIFT+D",
                    streamHotkey = "CTRL+SHIFT+S"
                )
                renderDiscord()
                toast("RESET DISCORD KEYBINDS")
            }
            .setNegativeButton("Cancel", null)
            .create()
        dialog.show()
    }

    private fun retroSpinnerAdapter(items: List<String>): android.widget.ArrayAdapter<String> =
        object : android.widget.ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, items) {
            override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup): View {
                val v = super.getView(position, convertView, parent) as TextView
                v.setTextColor(activePalette.accent)
                v.typeface = if (uiAppearance.design.useMonoFont) android.graphics.Typeface.MONOSPACE else android.graphics.Typeface.SANS_SERIF
                v.textSize = 13f
                val pad = (8 * resources.displayMetrics.density).roundToInt()
                v.setPadding(pad, pad, pad, pad)
                return v
            }

            override fun getDropDownView(position: Int, convertView: View?, parent: android.view.ViewGroup): View {
                val v = super.getDropDownView(position, convertView, parent) as TextView
                v.setTextColor(activePalette.text)
                v.setBackgroundColor(activePalette.panel)
                v.typeface = if (uiAppearance.design.useMonoFont) android.graphics.Typeface.MONOSPACE else android.graphics.Typeface.SANS_SERIF
                v.textSize = 13f
                val pad = (12 * resources.displayMetrics.density).roundToInt()
                v.setPadding(pad, pad, pad, pad)
                return v
            }
        }

    private fun showWindowRemoteDialog(sessionId: String, appName: String, appId: String, mixerId: String, title: String) {
        if (!MixerState.connected) {
            toast("CONNECT TO YOUR PC FIRST")
            return
        }
        val view = layoutInflater.inflate(R.layout.dialog_window_remote, null)
        RetroTheme.applyToTree(view, uiAppearance, resources.displayMetrics.density)

        val titleTv = view.findViewById<TextView>(R.id.remoteDlgTitle)
        val touchpad = view.findViewById<TouchpadView>(R.id.remoteTouchpad)
        val textInput = view.findViewById<EditText>(R.id.remoteTextInput)
        val appLabel = appName.ifEmpty { "PC WINDOW" }.uppercase()
        titleTv.text = "REMOTE · $appLabel"
        touchpad.applyPalette(activePalette)

        // Focus target window immediately so hotkeys & typing hit it right away
        mixerClient?.sendWindowKey(sessionId, appName, appId, mixerId, title, "FOCUS")

        touchpad.onMove = { dx, dy -> mixerClient?.sendTouchpadMove(dx, dy) }
        touchpad.onClick = { btn -> mixerClient?.sendTouchpadClick(btn) }
        touchpad.onScroll = { delta -> mixerClient?.sendTouchpadScroll(delta) }

        val dialog = AlertDialog.Builder(this).setView(view).create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        view.findViewById<Button>(R.id.remoteFocusBtn).setOnClickListener {
            mixerClient?.sendWindowKey(sessionId, appName, appId, mixerId, title, "FOCUS")
            toast("Focused $appLabel")
        }
        view.findViewById<Button>(R.id.remoteCloseBtn).setOnClickListener { dialog.dismiss() }
        view.findViewById<Button>(R.id.remoteLeftClickBtn).setOnClickListener { mixerClient?.sendTouchpadClick("left") }
        view.findViewById<Button>(R.id.remoteDblClickBtn).setOnClickListener { mixerClient?.sendTouchpadClick("double") }
        view.findViewById<Button>(R.id.remoteRightClickBtn).setOnClickListener { mixerClient?.sendTouchpadClick("right") }

        fun sendKey(k: String) {
            mixerClient?.sendWindowKey(sessionId, appName, appId, mixerId, title, k)
        }
        view.findViewById<Button>(R.id.remoteKeyRew).setOnClickListener { sendKey("J") }
        view.findViewById<Button>(R.id.remoteKeySpace).setOnClickListener { sendKey("SPACE") }
        view.findViewById<Button>(R.id.remoteKeyFwd).setOnClickListener { sendKey("L") }
        view.findViewById<Button>(R.id.remoteKeyFull).setOnClickListener { sendKey("FULLSCREEN") }
        view.findViewById<Button>(R.id.remoteKeyCc).setOnClickListener { sendKey("CAPTIONS") }
        view.findViewById<Button>(R.id.remoteKeyMute).setOnClickListener { sendKey("M") }
        view.findViewById<Button>(R.id.remoteKeyEsc).setOnClickListener { sendKey("ESC") }
        view.findViewById<Button>(R.id.remoteKeyEnter).setOnClickListener { sendKey("ENTER") }
        view.findViewById<Button>(R.id.remoteBackKeyBtn).setOnClickListener { sendKey("BACK") }

        fun sendTypedText() {
            val txt = textInput.text.toString()
            if (txt.isNotEmpty()) {
                mixerClient?.sendWindowText(sessionId, appName, appId, mixerId, title, txt)
                textInput.setText("")
            }
        }
        view.findViewById<Button>(R.id.remoteSendTextBtn).setOnClickListener { sendTypedText() }
        textInput.setOnEditorActionListener { _, _, _ ->
            sendTypedText()
            sendKey("ENTER")
            true
        }

        dialog.show()
    }

    private fun showRetroConfirm(
        title: String,
        message: String,
        confirmText: String,
        destructive: Boolean,
        onConfirm: () -> Unit
    ) {
        val view = layoutInflater.inflate(R.layout.dialog_retro_confirm, null)
        RetroTheme.applyToTree(view, uiAppearance, resources.displayMetrics.density)
        val titleTv = view.findViewById<TextView>(R.id.retroDlgTitle)
        val msgTv = view.findViewById<TextView>(R.id.retroDlgMessage)
        val cancelBtn = view.findViewById<Button>(R.id.retroDlgCancel)
        val okBtn = view.findViewById<Button>(R.id.retroDlgOk)

        titleTv.text = title
        titleTv.setTextColor(if (destructive) activePalette.danger else activePalette.secondary)
        msgTv.text = message
        msgTv.setTextColor(activePalette.text)
        okBtn.text = confirmText
        if (destructive) okBtn.setTextColor(activePalette.danger)

        val dialog = AlertDialog.Builder(this).setView(view).create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        cancelBtn.setOnClickListener { dialog.dismiss() }
        okBtn.setOnClickListener {
            dialog.dismiss()
            onConfirm()
        }
        dialog.show()
    }

    private fun showRetroPicker(title: String, items: List<String>, onPick: (Int) -> Unit) {
        val view = layoutInflater.inflate(R.layout.dialog_retro_confirm, null)
        RetroTheme.applyToTree(view, uiAppearance, resources.displayMetrics.density)
        val titleTv = view.findViewById<TextView>(R.id.retroDlgTitle)
        titleTv.text = title
        titleTv.setTextColor(activePalette.secondary)
        view.findViewById<TextView>(R.id.retroDlgMessage).visibility = View.GONE
        view.findViewById<View>(R.id.retroDlgOk).visibility = View.GONE
        val listBox = view.findViewById<LinearLayout>(R.id.retroDlgList)
        listBox.visibility = View.VISIBLE

        val dialog = AlertDialog.Builder(this).setView(view).create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        val dp = resources.displayMetrics.density
        items.forEachIndexed { idx, label ->
            val btn = Button(this, null, 0, R.style.RetroButton).apply {
                text = label
                textSize = 12f
                background = RetroTheme.makeButtonDrawable(uiAppearance, dp)
                setTextColor(activePalette.accent)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (8 * dp).roundToInt() }
                RetroTheme.attachPressAnimation(this, uiAppearance.animateButtons)
                setOnClickListener {
                    dialog.dismiss()
                    onPick(idx)
                }
            }
            listBox.addView(btn)
        }
        view.findViewById<Button>(R.id.retroDlgCancel).setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    private fun showAddDeckDialog() {
        if (!MixerState.connected) {
            toast("CONNECT TO YOUR PC FIRST")
            return
        }

        val windowsPresets = listOf(
            DeckPreset("Screenshot (Win+Shift+S)", "SCREENSHOT", "hotkey", "WIN+SHIFT+S", "cyan", "Windows"),
            DeckPreset("Show Desktop (Win+D)", "DESKTOP", "hotkey", "WIN+D", "green", "Windows"),
            DeckPreset("Task Manager (Ctrl+Shift+Esc)", "TASK MGR", "hotkey", "CTRL+SHIFT+ESC", "amber", "Windows"),
            DeckPreset("Alt + Tab Switch Window", "ALT + TAB", "hotkey", "ALT+TAB", "green", "Windows"),
            DeckPreset("Close Window (Alt+F4)", "CLOSE APP", "hotkey", "ALT+F4", "red", "Windows"),
            DeckPreset("File Explorer (Win+E)", "EXPLORER", "hotkey", "WIN+E", "cyan", "Windows"),
            DeckPreset("Clipboard History (Win+V)", "CLIPBOARD", "hotkey", "WIN+V", "purple", "Windows"),
            DeckPreset("Copy (Ctrl+C)", "COPY", "hotkey", "CTRL+C", "green", "Windows"),
            DeckPreset("Paste (Ctrl+V)", "PASTE", "hotkey", "CTRL+V", "green", "Windows"),
            DeckPreset("Undo (Ctrl+Z)", "UNDO", "hotkey", "CTRL+Z", "amber", "Windows")
        )
        val mediaPresets = listOf(
            DeckPreset("Play / Pause Media", "PLAY/PAUSE", "hotkey", "PLAYPAUSE", "green", "Media"),
            DeckPreset("Next Track", "NEXT TRACK", "hotkey", "NEXT", "cyan", "Media"),
            DeckPreset("Previous Track", "PREV TRACK", "hotkey", "PREV", "cyan", "Media"),
            DeckPreset("PC Volume Up", "VOL UP", "hotkey", "VOLUP", "amber", "Media"),
            DeckPreset("PC Volume Down", "VOL DOWN", "hotkey", "VOLDOWN", "amber", "Media"),
            DeckPreset("PC Volume Mute", "MUTE PC", "hotkey", "VOLMUTE", "red", "Media"),
            DeckPreset("Open YouTube", "YOUTUBE", "url", "https://youtube.com", "red", "Media"),
            DeckPreset("Open Spotify Web", "SPOTIFY", "url", "https://open.spotify.com", "green", "Media"),
            DeckPreset("Open Twitch", "TWITCH", "url", "https://twitch.tv", "purple", "Media")
        )
        val gamingPresets = listOf(
            DeckPreset("Discord Mute (Ctrl+Shift+M)", "DISC MUTE", "hotkey", "CTRL+SHIFT+M", "purple", "Gaming"),
            DeckPreset("Discord Deafen (Ctrl+Shift+D)", "DISC DEAF", "hotkey", "CTRL+SHIFT+D", "purple", "Gaming"),
            DeckPreset("Discord Go Live (Ctrl+Shift+S)", "GO LIVE", "hotkey", "CTRL+SHIFT+S", "purple", "Gaming"),
            DeckPreset("OBS Record (F13)", "OBS REC", "hotkey", "F13", "red", "Gaming"),
            DeckPreset("OBS Stream (F14)", "OBS LIVE", "hotkey", "F14", "red", "Gaming"),
            DeckPreset("ShadowPlay Save Clip (Alt+F10)", "SAVE CLIP", "hotkey", "ALT+F10", "green", "Gaming"),
            DeckPreset("Xbox Game Bar (Win+G)", "GAME BAR", "hotkey", "WIN+G", "cyan", "Gaming")
        )

        val pcApps = MixerState.pcApps
        val appPresets = if (pcApps.isNotEmpty()) {
            pcApps.map { DeckPreset(it.name, it.name.take(18).uppercase(), "app", it.path, "cyan", "Apps") }
        } else {
            listOf(
                DeckPreset("Notepad", "NOTEPAD", "app", "notepad.exe", "cyan", "Apps"),
                DeckPreset("Calculator", "CALC", "app", "calc.exe", "cyan", "Apps"),
                DeckPreset("File Explorer", "EXPLORER", "app", "explorer.exe", "cyan", "Apps")
            )
        }

        val view = layoutInflater.inflate(R.layout.dialog_add_deck, null)
        RetroTheme.applyToTree(view, uiAppearance, resources.displayMetrics.density)
        val catSpinner = view.findViewById<android.widget.Spinner>(R.id.addDeckCatSpinner)
        val presetLabel = view.findViewById<TextView>(R.id.addDeckPresetLabel)
        val presetWrap = view.findViewById<View>(R.id.addDeckPresetWrap)
        val presetSpinner = view.findViewById<android.widget.Spinner>(R.id.addDeckPresetSpinner)
        val customTypeLabel = view.findViewById<TextView>(R.id.addDeckCustomTypeLabel)
        val customTypeWrap = view.findViewById<View>(R.id.addDeckCustomTypeWrap)
        val customTypeSpinner = view.findViewById<android.widget.Spinner>(R.id.addDeckCustomTypeSpinner)
        val labelInput = view.findViewById<EditText>(R.id.addDeckNameInput)
        val valueLabel = view.findViewById<TextView>(R.id.addDeckValueLabel)
        val valueInput = view.findViewById<EditText>(R.id.addDeckValueInput)
        val colorSpinner = view.findViewById<android.widget.Spinner>(R.id.addDeckColorSpinner)
        val cancelBtn = view.findViewById<Button>(R.id.addDeckCancelBtn)
        val confirmBtn = view.findViewById<Button>(R.id.addDeckConfirmBtn)

        val modeNames = listOf(
            "PC APPS (${appPresets.size} INSTALLED)",
            "WINDOWS SHORTCUTS",
            "MEDIA & WEB",
            "GAMING & STREAMING",
            "CUSTOM (TYPE MANUALLY)"
        )
        catSpinner.adapter = retroSpinnerAdapter(modeNames)

        customTypeSpinner.adapter = retroSpinnerAdapter(
            listOf("KEYBOARD SHORTCUT", "LAUNCH APP (.EXE)", "OPEN URL (HTTPS://)")
        )

        val colorNames = listOf("GREEN", "CYAN", "AMBER", "PURPLE", "RED")
        val colorKeys = arrayOf("green", "cyan", "amber", "purple", "red")
        colorSpinner.adapter = retroSpinnerAdapter(colorNames)

        var activePresets: List<DeckPreset> = appPresets
        var chosenType = "app"
        var chosenCategory = "Apps"

        fun applyPreset(p: DeckPreset) {
            labelInput.setText(p.label)
            valueInput.setText(p.value)
            chosenType = p.type
            chosenCategory = p.category
            val ci = colorKeys.indexOf(p.color)
            if (ci >= 0) colorSpinner.setSelection(ci)
        }

        fun loadCategory(catIndex: Int) {
            val isCustom = catIndex == 4
            presetLabel.visibility = if (isCustom) View.GONE else View.VISIBLE
            presetWrap.visibility = if (isCustom) View.GONE else View.VISIBLE
            customTypeLabel.visibility = if (isCustom) View.VISIBLE else View.GONE
            customTypeWrap.visibility = if (isCustom) View.VISIBLE else View.GONE
            valueLabel.visibility = if (isCustom) View.VISIBLE else View.GONE
            valueInput.visibility = if (isCustom) View.VISIBLE else View.GONE

            if (isCustom) {
                chosenCategory = "Custom"
                labelInput.setText("")
                valueInput.setText("")
                return
            }

            activePresets = when (catIndex) {
                0 -> appPresets
                1 -> windowsPresets
                2 -> mediaPresets
                else -> gamingPresets
            }
            presetSpinner.adapter = retroSpinnerAdapter(activePresets.map { it.display.uppercase() })
            if (activePresets.isNotEmpty()) applyPreset(activePresets[0])
        }

        catSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, v: View?, pos: Int, id: Long) {
                loadCategory(pos)
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }

        presetSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (pos in activePresets.indices) applyPreset(activePresets[pos])
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }

        loadCategory(0)

        val dialog = AlertDialog.Builder(this).setView(view).create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        cancelBtn.setOnClickListener { dialog.dismiss() }
        confirmBtn.setOnClickListener {
            val lbl = labelInput.text.toString().trim()
            val valStr = valueInput.text.toString().trim()
            val finalType = if (catSpinner.selectedItemPosition == 4) {
                arrayOf("hotkey", "app", "url")[customTypeSpinner.selectedItemPosition]
            } else chosenType
            if (lbl.isNotEmpty() && valStr.isNotEmpty()) {
                mixerClient?.addDeck(lbl.uppercase(), finalType, valStr, colorKeys[colorSpinner.selectedItemPosition], chosenCategory)
                toast("ADDED: ${lbl.uppercase()}")
                dialog.dismiss()
            } else {
                toast("ENTER NAME AND VALUE")
            }
        }
        dialog.show()
    }

    private fun renderDeck() {
        val connected = MixerState.connected
        val device = MixerState.device
        deckStatus.text = "> ${MixerState.status}" + if (connected && device.isNotEmpty()) " // ${device.uppercase()}" else ""
        deckStatus.setTextColor(getColor(if (connected) R.color.green else R.color.amber))
        deckAddBtn.isEnabled = connected

        val allButtons = if (connected) MixerState.deckButtons else emptyList()
        val buttons = if (selectedDeckCategory.equals("All", ignoreCase = true)) {
            allButtons
        } else {
            allButtons.filter { it.category.equals(selectedDeckCategory, ignoreCase = true) }
        }

        val isLandscape = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val cols = if (store.deckColumns in 2..4) store.deckColumns else if (isLandscape) 4 else 2
        val animateBtns = uiAppearance.animateButtons
        val compact = uiAppearance.compact

        val key = "$selectedDeckCategory|$cols|${activePalette.id}|${store.accentOverrideId}|${store.cornerStyle}|${store.buttonStyle}|$compact||" + buttons.joinToString("|") {
            "${it.id}:${it.label}:${it.value}:${it.color}:${it.category}:${it.icon != null}"
        }
        if (key == lastDeckKey) return
        lastDeckKey = key

        deckGrid.removeAllViews()
        val dp = resources.displayMetrics.density
        if (buttons.isEmpty()) {
            val emptyTv = TextView(this).apply {
                text = if (connected) "NO BUTTONS IN ${selectedDeckCategory.uppercase()} YET. TAP [ + ADD ] ABOVE." else "CONNECT TO YOUR PC TO USE STREAM DECK."
                typeface = android.graphics.Typeface.MONOSPACE
                textSize = 12f
                setTextColor(activePalette.muted)
            }
            deckGrid.addView(emptyTv)
            return
        }

        var i = 0
        while (i < buttons.size) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = ((if (compact) 6 else 8) * dp).roundToInt()
                }
            }
            for (col in 0 until cols) {
                val idx = i + col
                if (idx < buttons.size) {
                    val b = buttons[idx]
                    val tile = layoutInflater.inflate(R.layout.item_deck_tile, row, false)
                    val lp = tile.layoutParams as LinearLayout.LayoutParams
                    if (col < cols - 1) lp.rightMargin = ((if (compact) 6 else 8) * dp).roundToInt()
                    tile.layoutParams = lp
                    if (compact) {
                        tile.minimumHeight = (78 * dp).roundToInt()
                        val padV = (7 * dp).roundToInt()
                        val padH = (6 * dp).roundToInt()
                        tile.setPadding(padH, padV, padH, padV)
                    }
                    tile.background = RetroTheme.makeButtonDrawable(uiAppearance, dp)
                    RetroTheme.attachPressAnimation(tile, animateBtns)

                    val accent = deckColor(b.color)
                    val iconIv = tile.findViewById<ImageView>(R.id.deckTileIcon)
                    val glyphTv = tile.findViewById<TextView>(R.id.deckTileGlyph)
                    val labelTv = tile.findViewById<TextView>(R.id.deckTileLabel)
                    val subTv = tile.findViewById<TextView>(R.id.deckTileSub)

                    labelTv.text = b.label
                    labelTv.setTextColor(accent)
                    subTv.text = if (b.type == "app") "[ APP ]" else b.value.take(18)

                    if (b.icon != null) {
                        iconIv.setImageBitmap(b.icon)
                        iconIv.visibility = View.VISIBLE
                        glyphTv.visibility = View.GONE
                    } else {
                        iconIv.visibility = View.GONE
                        glyphTv.visibility = View.VISIBLE
                        glyphTv.text = deckGlyphFor(b)
                        glyphTv.setTextColor(accent)
                    }

                    tile.setOnClickListener {
                        mixerClient?.runDeck(b.id)
                        toast("RAN: ${b.label}")
                    }
                    tile.setOnLongClickListener {
                        showRetroConfirm(
                            title = "[ DELETE ${b.label}? ]",
                            message = "REMOVE THIS STREAM DECK SHORTCUT FROM YOUR PC?",
                            confirmText = "[ DELETE ]",
                            destructive = true
                        ) {
                            mixerClient?.deleteDeck(b.id)
                        }
                        true
                    }
                    row.addView(tile)
                } else {
                    val spacer = View(this).apply {
                        layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                    }
                    row.addView(spacer)
                }
            }
            deckGrid.addView(row)
            RetroTheme.animateCardEnter(row, delayMs = ((i / cols) * 35L).coerceAtMost(180L), enabled = uiAppearance.animateButtons)
            i += cols
        }
    }

    private fun deckGlyphFor(b: DeckButtonInfo): String {
        val v = "${b.label} ${b.value}".lowercase()
        return when {
            v.contains("youtube") -> "▶"
            v.contains("spotify") -> "♫"
            v.contains("twitch") -> "TV"
            v.contains("discord") || v.contains("disc ") -> "D"
            v.contains("obs") || v.contains("rec") -> "●"
            v.contains("screenshot") || v.contains("win+shift+s") -> "✂"
            v.contains("desktop") || v.contains("win+d") -> "▭"
            v.contains("task") || v.contains("esc") -> "⚙"
            v.contains("explorer") || v.contains("win+e") -> "▤"
            v.contains("alt+tab") || v.contains("tab") -> "⇄"
            v.contains("close") || v.contains("f4") -> "✕"
            v.contains("play") -> "⏯"
            v.contains("next") -> "⏭"
            v.contains("prev") -> "⏮"
            v.contains("volup") || v.contains("vol up") -> "🔊"
            v.contains("voldown") || v.contains("vol down") -> "🔉"
            v.contains("mute") -> "🔇"
            v.contains("clip") || v.contains("copy") || v.contains("paste") -> "⧉"
            v.contains("game") -> "◈"
            b.type == "url" -> "🌐"
            b.type == "app" -> "▣"
            else -> "⌨"
        }
    }

    private fun deckColor(color: String): Int = when (color.lowercase()) {
        "cyan" -> Color.parseColor("#38BDF8")
        "amber" -> getColor(R.color.amber)
        "red" -> getColor(R.color.red)
        "purple" -> Color.parseColor("#C084FC")
        else -> getColor(R.color.green)
    }

    private fun renderDiscord() {
        val connected = MixerState.connected
        val device = MixerState.device
        discordStatus.text = "> ${MixerState.status}" + if (connected && device.isNotEmpty()) " // ${device.uppercase()}" else ""
        discordStatus.setTextColor(getColor(if (connected) R.color.green else R.color.amber))

        discordMuteBtn.isEnabled = connected
        discordDeafenBtn.isEnabled = connected
        discordStreamBtn.isEnabled = connected
        discordReconnectBtn.isEnabled = connected
        discordEditKeybindsBtn.isEnabled = connected

        val d = MixerState.discord
        discordKeybindsSummary.text = "MUTE: ${d.muteHotkey}\nDEAFEN: ${d.deafenHotkey}\nSTREAM: ${d.streamHotkey}"
        if (connected && d.rpcConnected) {
            discordModeBadge.text = "[ RPC LIVE ]"
            discordModeBadge.setTextColor(getColor(R.color.green))
            discordMuteBtn.text = if (d.muted) "[ UNMUTE MIC ]" else "[ MUTE MIC ]"
            discordMuteBtn.setTextColor(getColor(if (d.muted) R.color.red else R.color.green))
            discordDeafenBtn.text = if (d.deafened) "[ UNDEAFEN ]" else "[ DEAFEN ]"
            discordDeafenBtn.setTextColor(getColor(if (d.deafened) R.color.red else R.color.green))
        } else {
            discordModeBadge.text = "[ HOTKEY ]"
            discordModeBadge.setTextColor(getColor(R.color.amber))
            discordMuteBtn.text = "[ MUTE MIC ]"
            discordMuteBtn.setTextColor(getColor(R.color.green))
            discordDeafenBtn.text = "[ DEAFEN ]"
            discordDeafenBtn.setTextColor(getColor(R.color.green))
        }
        discordRpcState.text = if (connected) d.status else "CONNECT TO YOUR PC TO CONTROL DISCORD."

        discordChannelTitle.text = if (connected && d.channel.isNotEmpty()) {
            "[2] VOICE: #${d.channel.uppercase()} (${d.members.size})"
        } else {
            "[2] VOICE CHANNEL"
        }

        if (connected && d.lastEvent.isNotEmpty()) {
            discordLastEvent.visibility = View.VISIBLE
            discordLastEvent.text = "> ${d.lastEvent.uppercase()}"
        } else {
            discordLastEvent.visibility = View.GONE
        }

        val members = if (connected) d.members else emptyList()
        discordMembersEmpty.visibility = if (members.isEmpty()) View.VISIBLE else View.GONE

        val membersKey = members.joinToString("|") { "${it.id}:${it.name}:${it.mute}:${it.deaf}" }
        if (membersKey == lastDiscordMembersKey) return
        lastDiscordMembersKey = membersKey

        discordMembersList.removeAllViews()
        val dp = resources.displayMetrics.density
        for (m in members) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setBackgroundColor(activePalette.surface2)
                val padH = (10 * dp).roundToInt()
                val padV = (8 * dp).roundToInt()
                setPadding(padH, padV, padH, padV)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = (6 * dp).roundToInt()
                }
            }
            val nameTv = TextView(this).apply {
                text = m.name.uppercase()
                typeface = if (uiAppearance.design.useMonoFont) android.graphics.Typeface.MONOSPACE else android.graphics.Typeface.SANS_SERIF
                textSize = 13f
                setTextColor(activePalette.text)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val badgeText = when {
                m.deaf -> "[ DEAF ]"
                m.mute -> "[ MUTE ]"
                else -> "[ LIVE ]"
            }
            val badgeColor = when {
                m.deaf -> getColor(R.color.red)
                m.mute -> getColor(R.color.amber)
                else -> getColor(R.color.green)
            }
            val badgeTv = TextView(this).apply {
                text = badgeText
                typeface = android.graphics.Typeface.MONOSPACE
                textSize = 11f
                setTextColor(badgeColor)
            }
            row.addView(nameTv)
            row.addView(badgeTv)
            discordMembersList.addView(row)
        }
    }

    private fun setupSettingsControls() {
        visualizersCheck.isChecked = store.visualizers
        lowPowerCheck.isChecked = store.lowPowerMode
        scanlinesCheck.isChecked = store.scanlines
        showMixerTabCheck.isChecked = store.showTabMixer
        showMediaTabCheck.isChecked = store.showTabMedia
        showDeckTabCheck.isChecked = store.showTabDeck
        showDiscordTabCheck.isChecked = store.showTabDiscord
        showPowerTabCheck.isChecked = store.showTabPower
        applyVisualPreferences()
        applyTabVisibility()

        visualizersCheck.setOnCheckedChangeListener { _, on ->
            store.visualizers = on
            applyVisualPreferences()
            mixerClient?.sendConfig()
        }
        lowPowerCheck.setOnCheckedChangeListener { _, on ->
            store.lowPowerMode = on
            applyVisualPreferences()
            mixerClient?.sendConfig()
        }
        scanlinesCheck.setOnCheckedChangeListener { _, on ->
            store.scanlines = on
            applyVisualPreferences()
        }

        showMixerTabCheck.setOnCheckedChangeListener { _, on -> store.showTabMixer = on; applyTabVisibility() }
        showMediaTabCheck.setOnCheckedChangeListener { _, on -> store.showTabMedia = on; applyTabVisibility() }
        showDeckTabCheck.setOnCheckedChangeListener { _, on -> store.showTabDeck = on; applyTabVisibility() }
        showDiscordTabCheck.setOnCheckedChangeListener { _, on -> store.showTabDiscord = on; applyTabVisibility() }
        showPowerTabCheck.setOnCheckedChangeListener { _, on -> store.showTabPower = on; applyTabVisibility() }

        // Staged Design Studio preview state (applied only when user taps Apply Design)
        previewDesignId = store.designId
        previewThemeId = store.themeId
        previewGlassMode = store.glassMode
        previewAccentId = store.accentOverrideId
        previewOledBlack = store.oledBlack
        previewTimelineStyle = store.timelineStyle
        previewCustomChar = store.timelineCustomChar
        previewCustomTrail = store.timelineCustomTrail

        // Live animated & scrubbable demo timeline strip inside Design Studio
        timelineLivePreview.demoLoop = true
        timelineLivePreview.onLivePosition = { posMs, durMs, _ ->
            timelinePreviewPos.text = PacmanProgressView.formatTime(posMs)
            timelinePreviewHint.text = "Drag to test · ${PacmanProgressView.formatTime(durMs)}"
        }
        timelineLivePreview.setTimeline(102_000L, 238_000L, isPlaying = true, seekable = true)

        updatingCustomCharInput = true
        customCharInput.setText(previewCustomChar)
        updatingCustomCharInput = false
        customCharInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (updatingCustomCharInput) return
                val typed = s?.toString()?.trim() ?: ""
                val nextChar = if (typed.isNotEmpty()) typed else "⚡"
                if (nextChar != previewCustomChar) {
                    previewCustomChar = nextChar
                    renderDesignStudio()
                }
            }
        })

        applyDesignBtn.setOnClickListener {
            store.designId = previewDesignId
            store.themeId = previewThemeId
            store.glassMode = previewGlassMode
            store.accentOverrideId = previewAccentId
            store.oledBlack = previewOledBlack
            store.timelineStyle = previewTimelineStyle
            store.timelineCustomChar = previewCustomChar
            store.timelineCustomTrail = previewCustomTrail
            applyThemeAndAnimations()
            mixerClient?.sendConfig()
            val d = RetroTheme.getDesign(store.designId)
            val t = RetroTheme.getTimelineStyle(store.timelineStyle)
            toast("Applied ${d.name} · ${t.shortLabel} Timeline")
        }

        resetPreviewBtn.setOnClickListener {
            previewDesignId = store.designId
            previewThemeId = store.themeId
            previewGlassMode = store.glassMode
            previewAccentId = store.accentOverrideId
            previewOledBlack = store.oledBlack
            previewTimelineStyle = store.timelineStyle
            previewCustomChar = store.timelineCustomChar
            previewCustomTrail = store.timelineCustomTrail
            oledBlackCheck.isChecked = previewOledBlack
            updatingCustomCharInput = true
            customCharInput.setText(previewCustomChar)
            updatingCustomCharInput = false
            renderDesignStudio()
        }

        glassAccentBtn.setOnClickListener {
            previewGlassMode = "accent"
            renderDesignStudio()
        }
        glassFullBtn.setOnClickListener {
            previewGlassMode = "full"
            renderDesignStudio()
        }
        glassMatteBtn.setOnClickListener {
            previewGlassMode = "matte"
            renderDesignStudio()
        }

        // OLED pure black (previewed live before Apply) + compact density + custom callsign
        oledBlackCheck.isChecked = previewOledBlack
        oledBlackCheck.setOnClickListener {
            previewOledBlack = oledBlackCheck.isChecked
            renderDesignStudio()
        }

        compactModeCheck.isChecked = store.compactMode
        compactModeCheck.setOnCheckedChangeListener { _, on ->
            store.compactMode = on
            applyThemeAndAnimations()
        }

        callsignInput.setText(store.customCallsign)
        callsignInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val txt = s?.toString()?.trim() ?: ""
                store.customCallsign = txt
                appSubtitle.text = if (txt.isNotEmpty()) txt.uppercase() else "${uiAppearance.design.name} · V2.2"
            }
        })

        // Corner style selector
        cornerSpinner.adapter = retroSpinnerAdapter(RetroTheme.cornerNames)
        cornerSpinner.setSelection(RetroTheme.cornerIds.indexOf(store.cornerStyle).coerceAtLeast(0), false)
        cornerSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, pos: Int, id: Long) {
                val picked = RetroTheme.cornerIds[pos]
                if (picked != store.cornerStyle) {
                    store.cornerStyle = picked
                    applyThemeAndAnimations()
                }
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }

        // Button style selector
        buttonStyleSpinner.adapter = retroSpinnerAdapter(RetroTheme.buttonStyleNames)
        buttonStyleSpinner.setSelection(RetroTheme.buttonStyleIds.indexOf(store.buttonStyle).coerceAtLeast(0), false)
        buttonStyleSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, pos: Int, id: Long) {
                val picked = RetroTheme.buttonStyleIds[pos]
                if (picked != store.buttonStyle) {
                    store.buttonStyle = picked
                    applyThemeAndAnimations()
                }
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }

        // Animation style selector
        animSpinner.adapter = retroSpinnerAdapter(RetroTheme.animationNames)
        val savedAnimIdx = RetroTheme.animationIds.indexOf(store.animationStyle).coerceAtLeast(0)
        animSpinner.setSelection(savedAnimIdx, false)
        animSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, pos: Int, id: Long) {
                val picked = RetroTheme.animationIds[pos]
                if (picked != store.animationStyle) {
                    store.animationStyle = picked
                    applyThemeAndAnimations()
                }
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }

        // Stream Deck column count selector
        deckColsSpinner.adapter = retroSpinnerAdapter(RetroTheme.deckColNames)
        deckColsSpinner.setSelection(RetroTheme.deckColIds.indexOf(store.deckColumns).coerceAtLeast(0), false)
        deckColsSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, pos: Int, id: Long) {
                val picked = RetroTheme.deckColIds[pos]
                if (picked != store.deckColumns) {
                    store.deckColumns = picked
                    lastDeckKey = ""
                    if (tab == TAB_DECK) renderDeck()
                }
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }

        applyThemeAndAnimations()
    }

    private fun contrastTextFor(bgColor: Int): Int {
        val lum = (0.299 * Color.red(bgColor) + 0.587 * Color.green(bgColor) + 0.114 * Color.blue(bgColor)) / 255.0
        return if (lum > 0.56) Color.parseColor("#080B10") else Color.WHITE
    }

    private fun renderDesignStudio() {
        val dp = resources.displayMetrics.density
        val r = (uiAppearance.cornerRadiusDp.coerceIn(8f, 14f)) * dp
        val face = if (uiAppearance.design.useMonoFont) android.graphics.Typeface.MONOSPACE else android.graphics.Typeface.SANS_SERIF

        val previewUi = RetroTheme.resolveCustom(
            designId = previewDesignId,
            themeId = previewThemeId,
            glassMode = previewGlassMode,
            accentOverrideId = previewAccentId,
            oledBlack = previewOledBlack,
            cornerStyle = store.cornerStyle,
            buttonStyle = store.buttonStyle,
            compactMode = store.compactMode,
            animationStyle = store.animationStyle,
            timelineStyle = previewTimelineStyle,
            timelineCustomChar = previewCustomChar,
            timelineCustomTrail = previewCustomTrail
        )
        val stagedDesign = previewUi.design
        val stagedPal = previewUi.palette
        val stagedTimeline = RetroTheme.getTimelineStyle(previewTimelineStyle)
        designPreview.setPreview(previewUi)

        // Sync live animated timeline preview bar with staged palette + timeline + custom char/trail!
        timelinePreviewBox.background = android.graphics.drawable.GradientDrawable().apply {
            setColor(stagedPal.panel)
            val borderC = if (stagedPal.isLight) Color.argb(55, 15, 23, 42) else RetroTheme.withAlpha(stagedPal.accent, 115)
            setStroke((1.2f * dp).roundToInt().coerceAtLeast(1), borderC)
            cornerRadius = 12f * dp
        }
        timelinePreviewPos.setTextColor(stagedPal.accent)
        timelinePreviewHint.setTextColor(stagedPal.muted)
        timelineLivePreview.applyTheme(
            stagedPal.accent,
            stagedPal.accentDim,
            stagedPal.secondary,
            stagedPal.text,
            stagedPal.ledOff,
            stagedPal.isLight
        )
        timelineLivePreview.setTimelineStyle(previewTimelineStyle, previewCustomChar, previewCustomTrail)

        val hasPending = previewDesignId != store.designId
            || previewThemeId != store.themeId
            || previewGlassMode != store.glassMode
            || previewAccentId != store.accentOverrideId
            || previewOledBlack != store.oledBlack
            || previewTimelineStyle != store.timelineStyle
            || previewCustomChar != store.timelineCustomChar
            || previewCustomTrail != store.timelineCustomTrail

        val glassLabel = when (previewGlassMode) {
            "full" -> "Full Glass"
            "matte" -> "Matte"
            else -> "Glass"
        }

        previewStatusText.typeface = android.graphics.Typeface.create(face, android.graphics.Typeface.BOLD)
        previewStatusText.text = if (hasPending) {
            "Preview: ${stagedDesign.name} · ${stagedPal.displayName} · ${stagedTimeline.shortLabel} ($glassLabel)"
        } else {
            "Active: ${stagedDesign.name} · ${stagedPal.displayName} · ${stagedTimeline.shortLabel} ($glassLabel)"
        }
        previewStatusText.setTextColor(if (hasPending) activePalette.accent else activePalette.muted)

        // Primary CTA button ("Apply Design") & Reset button
        applyDesignBtn.isEnabled = hasPending
        applyDesignBtn.alpha = if (hasPending) 1f else 0.48f
        applyDesignBtn.typeface = android.graphics.Typeface.create(face, android.graphics.Typeface.BOLD)
        applyDesignBtn.text = if (hasPending) "Apply Design" else "Applied ✓"
        applyDesignBtn.setTextColor(stagedPal.onAccent)
        applyDesignBtn.background = android.graphics.drawable.GradientDrawable().apply {
            setColor(stagedPal.accent)
            setStroke((1.2f * dp).roundToInt().coerceAtLeast(1), RetroTheme.withAlpha(Color.WHITE, 90))
            cornerRadius = r
        }

        resetPreviewBtn.isEnabled = hasPending
        resetPreviewBtn.alpha = if (hasPending) 1f else 0.45f

        // 1. Horizontal cards for all 8 Modern Designs
        designPresetRow.removeAllViews()
        for (design in RetroTheme.designs) {
            val isStaged = design.id == previewDesignId
            val isApplied = design.id == store.designId
            val defPal = RetroTheme.getPalette(design.defaultPaletteId)

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                val padH = (12 * dp).roundToInt()
                val padV = (9 * dp).roundToInt()
                setPadding(padH, padV, padH, padV)
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(defPal.panel)
                    val borderC = if (isStaged) defPal.accent else if (defPal.isLight) Color.argb(55, 15, 23, 42) else Color.argb(65, 255, 255, 255)
                    setStroke(((if (isStaged) 2.5f else 1.1f) * dp).roundToInt().coerceAtLeast(1), borderC)
                    cornerRadius = 12f * dp
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { rightMargin = (8 * dp).roundToInt() }
                RetroTheme.attachPressAnimation(this, uiAppearance.animateButtons)
                setOnClickListener {
                    previewDesignId = design.id
                    previewThemeId = design.defaultPaletteId
                    previewGlassMode = design.defaultGlass
                    renderDesignStudio()
                }
            }

            val titleTv = TextView(this).apply {
                text = if (isApplied) "${design.name} ✓" else design.name
                typeface = android.graphics.Typeface.create(face, android.graphics.Typeface.BOLD)
                textSize = 12f
                setTextColor(if (isStaged) defPal.accent else defPal.text)
            }
            val subTv = TextView(this).apply {
                text = design.layoutTag
                typeface = android.graphics.Typeface.create(face, android.graphics.Typeface.BOLD)
                textSize = 9.5f
                setTextColor(if (isStaged) defPal.accent else defPal.muted)
            }
            val dotsRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (6 * dp).roundToInt() }
            }
            for (sigId in design.signaturePalettes) {
                val sp = RetroTheme.getPalette(sigId)
                val dot = View(this).apply {
                    val sz = (9 * dp).roundToInt()
                    layoutParams = LinearLayout.LayoutParams(sz, sz).apply { rightMargin = (5 * dp).roundToInt() }
                    background = android.graphics.drawable.GradientDrawable().apply {
                        shape = android.graphics.drawable.GradientDrawable.OVAL
                        setColor(sp.accent)
                        setStroke((1 * dp).roundToInt().coerceAtLeast(1), RetroTheme.withAlpha(Color.WHITE, 90))
                    }
                }
                dotsRow.addView(dot)
            }
            card.addView(titleTv)
            card.addView(subTv)
            card.addView(dotsRow)
            designPresetRow.addView(card)
        }

        // 2. Curated signature colors for the currently staged design (4 signature palettes)
        designColorsHeading.text = "2. CURATED COLORS FOR ${stagedDesign.name.uppercase()}"
        designColorRow.removeAllViews()
        for (pid in stagedDesign.signaturePalettes) {
            val pal = RetroTheme.getPalette(pid)
            val isSel = pal.id == previewThemeId
            val chip = Button(this).apply {
                tag = "swatch"
                text = if (isSel) "● ${pal.displayName}" else pal.displayName
                typeface = android.graphics.Typeface.create(face, android.graphics.Typeface.BOLD)
                textSize = 11f
                isAllCaps = false
                setTextColor(if (isSel) pal.accent else pal.text)
                minWidth = 0
                minimumWidth = 0
                minHeight = (38 * dp).roundToInt()
                minimumHeight = (38 * dp).roundToInt()
                val padH = (12 * dp).roundToInt()
                setPadding(padH, 0, padH, 0)
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(pal.panel)
                    val borderC = if (isSel) pal.accent else if (pal.isLight) Color.argb(55, 15, 23, 42) else Color.argb(70, 255, 255, 255)
                    setStroke(((if (isSel) 2.5f else 1.2f) * dp).roundToInt().coerceAtLeast(1), borderC)
                    cornerRadius = 11f * dp
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { rightMargin = (7 * dp).roundToInt() }
                RetroTheme.attachPressAnimation(this, uiAppearance.animateButtons)
                setOnClickListener {
                    previewThemeId = pal.id
                    renderDesignStudio()
                }
            }
            designColorRow.addView(chip)
        }

        // 3. Liquid Glass Material mode selector buttons
        fun styleGlassBtn(btn: Button, mode: String) {
            val sel = previewGlassMode == mode
            btn.typeface = android.graphics.Typeface.create(face, if (sel) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
            btn.isAllCaps = false
            btn.setTextColor(if (sel) activePalette.onAccent else activePalette.text)
            btn.background = android.graphics.drawable.GradientDrawable().apply {
                setColor(if (sel) activePalette.accent else activePalette.surface2)
                setStroke((1.2f * dp).roundToInt().coerceAtLeast(1), if (sel) activePalette.accent else RetroTheme.withAlpha(activePalette.muted, 95))
                cornerRadius = 10f * dp
            }
        }
        styleGlassBtn(glassAccentBtn, "accent")
        styleGlassBtn(glassFullBtn, "full")
        styleGlassBtn(glassMatteBtn, "matte")

        // 4. Media Timeline Style Selector (10 Designs + Custom Any-Character / Trail Studio)
        timelineStyleRow.removeAllViews()
        for (ts in RetroTheme.timelineStyles) {
            val isSel = ts.id == previewTimelineStyle
            val isApplied = ts.id == store.timelineStyle
            val chip = Button(this).apply {
                tag = "swatch"
                text = when {
                    isSel -> "● ${ts.shortLabel}"
                    isApplied -> "${ts.shortLabel} ✓"
                    else -> ts.shortLabel
                }
                typeface = android.graphics.Typeface.create(face, if (isSel) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
                textSize = 11f
                isAllCaps = false
                setTextColor(if (isSel) stagedPal.onAccent else activePalette.text)
                minWidth = 0
                minimumWidth = 0
                minHeight = (36 * dp).roundToInt()
                minimumHeight = (36 * dp).roundToInt()
                val padH = (12 * dp).roundToInt()
                setPadding(padH, 0, padH, 0)
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(if (isSel) stagedPal.accent else activePalette.surface2)
                    setStroke(
                        ((if (isSel) 2f else 1.1f) * dp).roundToInt().coerceAtLeast(1),
                        if (isSel) stagedPal.accent else RetroTheme.withAlpha(activePalette.muted, 95)
                    )
                    cornerRadius = 11f * dp
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { rightMargin = (6 * dp).roundToInt() }
                RetroTheme.attachPressAnimation(this, uiAppearance.animateButtons)
                setOnClickListener {
                    previewTimelineStyle = ts.id
                    renderDesignStudio()
                }
            }
            timelineStyleRow.addView(chip)
        }

        // Custom Character / Emoji & Trail picker (expands automatically when "Custom" is selected!)
        val showCustom = previewTimelineStyle == "custom"
        customCharPanel.visibility = if (showCustom) View.VISIBLE else View.GONE
        if (showCustom) {
            customCharPresetRow.removeAllViews()
            for (emoji in RetroTheme.customCharPresets) {
                val isSel = emoji == previewCustomChar
                val chip = Button(this).apply {
                    tag = "swatch"
                    text = emoji
                    textSize = 16f
                    isAllCaps = false
                    minWidth = (40 * dp).roundToInt()
                    minimumWidth = (40 * dp).roundToInt()
                    minHeight = (38 * dp).roundToInt()
                    minimumHeight = (38 * dp).roundToInt()
                    setPadding((6 * dp).roundToInt(), 0, (6 * dp).roundToInt(), 0)
                    background = android.graphics.drawable.GradientDrawable().apply {
                        setColor(if (isSel) RetroTheme.withAlpha(stagedPal.accent, 65) else activePalette.surface2)
                        setStroke(
                            ((if (isSel) 2f else 1f) * dp).roundToInt().coerceAtLeast(1),
                            if (isSel) stagedPal.accent else RetroTheme.withAlpha(activePalette.muted, 75)
                        )
                        cornerRadius = 10f * dp
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { rightMargin = (6 * dp).roundToInt() }
                    RetroTheme.attachPressAnimation(this, uiAppearance.animateButtons)
                    setOnClickListener {
                        previewCustomChar = emoji
                        updatingCustomCharInput = true
                        customCharInput.setText(emoji)
                        customCharInput.setSelection(emoji.length)
                        updatingCustomCharInput = false
                        renderDesignStudio()
                    }
                }
                customCharPresetRow.addView(chip)
            }

            customTrailRow.removeAllViews()
            for ((trailId, trailLabel) in RetroTheme.customTrailOptions) {
                val isSel = trailId == previewCustomTrail
                val chip = Button(this).apply {
                    tag = "swatch"
                    text = if (isSel) "● $trailLabel" else trailLabel
                    typeface = android.graphics.Typeface.create(face, if (isSel) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
                    textSize = 10.5f
                    isAllCaps = false
                    setTextColor(if (isSel) stagedPal.onAccent else activePalette.text)
                    minWidth = 0
                    minimumWidth = 0
                    minHeight = (34 * dp).roundToInt()
                    minimumHeight = (34 * dp).roundToInt()
                    val padH = (11 * dp).roundToInt()
                    setPadding(padH, 0, padH, 0)
                    background = android.graphics.drawable.GradientDrawable().apply {
                        setColor(if (isSel) stagedPal.accent else activePalette.surface2)
                        setStroke(
                            (1.2f * dp).roundToInt().coerceAtLeast(1),
                            if (isSel) stagedPal.accent else RetroTheme.withAlpha(activePalette.muted, 90)
                        )
                        cornerRadius = 10f * dp
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { rightMargin = (6 * dp).roundToInt() }
                    RetroTheme.attachPressAnimation(this, uiAppearance.animateButtons)
                    setOnClickListener {
                        previewCustomTrail = trailId
                        renderDesignStudio()
                    }
                }
                customTrailRow.addView(chip)
            }
        }

        // 5. All 14 theme palette swatches (2-column grid — dark + frosted light)
        themeSwatchGrid.removeAllViews()
        val pals = RetroTheme.palettes
        var i = 0
        while (i < pals.size) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (6 * dp).roundToInt() }
            }
            for (col in 0..1) {
                val idx = i + col
                if (idx < pals.size) {
                    val pal = pals[idx]
                    val isSel = pal.id == previewThemeId
                    val lightBadge = if (pal.isLight) " ☀" else ""
                    val tile = Button(this).apply {
                        tag = "swatch"
                        text = (if (isSel) "● " else "") + pal.displayName + lightBadge
                        typeface = android.graphics.Typeface.create(face, android.graphics.Typeface.BOLD)
                        textSize = 10.5f
                        setTextColor(pal.accent)
                        isAllCaps = true
                        minHeight = (40 * dp).roundToInt()
                        minimumHeight = (40 * dp).roundToInt()
                        background = android.graphics.drawable.GradientDrawable().apply {
                            setColor(pal.panel)
                            val strokeC = if (isSel) pal.accent else if (pal.isLight) Color.argb(55, 15, 23, 42) else pal.accentDim
                            setStroke(((if (isSel) 2.5f else 1.2f) * dp).roundToInt().coerceAtLeast(1), strokeC)
                            cornerRadius = r
                        }
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                            if (col == 0) rightMargin = (6 * dp).roundToInt()
                        }
                        RetroTheme.attachPressAnimation(this, uiAppearance.animateButtons)
                        setOnClickListener {
                            previewThemeId = pal.id
                            renderDesignStudio()
                        }
                    }
                    row.addView(tile)
                }
            }
            themeSwatchGrid.addView(row)
            i += 2
        }

        // 5. Horizontal mix-and-match accent color override chips
        accentSwatchRow.removeAllViews()
        for (choice in RetroTheme.accentOverrides) {
            val isSel = choice.id == previewAccentId
            val chipColor = if (choice.color != 0) choice.color else stagedPal.accent
            val chip = Button(this).apply {
                tag = "swatch"
                text = if (isSel) "● ${choice.label}" else choice.label
                typeface = android.graphics.Typeface.create(face, android.graphics.Typeface.BOLD)
                textSize = 10.5f
                setTextColor(if (isSel) contrastTextFor(chipColor) else chipColor)
                minWidth = 0
                minimumWidth = 0
                minHeight = (34 * dp).roundToInt()
                minimumHeight = (34 * dp).roundToInt()
                val padH = (11 * dp).roundToInt()
                setPadding(padH, 0, padH, 0)
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(if (isSel) chipColor else activePalette.surface2)
                    setStroke((1.5f * dp).roundToInt().coerceAtLeast(1), chipColor)
                    cornerRadius = r
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { rightMargin = (6 * dp).roundToInt() }
                RetroTheme.attachPressAnimation(this, uiAppearance.animateButtons)
                setOnClickListener {
                    previewAccentId = choice.id
                    renderDesignStudio()
                }
            }
            accentSwatchRow.addView(chip)
        }
    }

    private fun applyThemeAndAnimations() {
        uiAppearance = RetroTheme.resolve(store)
        val p = uiAppearance.palette
        val d = uiAppearance.design
        val dp = resources.displayMetrics.density
        val face = if (d.useMonoFont) android.graphics.Typeface.MONOSPACE else android.graphics.Typeface.SANS_SERIF

        rootContainer.background = RetroTheme.makeAmbientBackground(uiAppearance)
        window.statusBarColor = p.bg
        window.navigationBarColor = p.bg

        // Switch Android system bar icons to dark when using Frosted Light palettes (Porcelain / Alabaster).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val mask = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (p.isLight) mask else 0, mask)
        } else {
            @Suppress("DEPRECATION")
            var flags = window.decorView.systemUiVisibility
            flags = if (p.isLight) {
                flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            } else {
                flags and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                @Suppress("DEPRECATION")
                flags = if (p.isLight) {
                    flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                } else {
                    flags and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()
                }
            }
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = flags
        }

        // Dynamic Layout Switching across all 8 architectures: Nav position + Header + Grids + Power Strip
        val col = mainColumn
        val bar = tabBarContainer
        val dock = bottomDockHost
        if (col != null && bar != null && dock != null) {
            if (d.bottomDock) {
                if (bar.parent !== dock) {
                    (bar.parent as? android.view.ViewGroup)?.removeView(bar)
                    val lp = android.widget.FrameLayout.LayoutParams(
                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                        android.widget.FrameLayout.LayoutParams.WRAP_CONTENT
                    )
                    dock.addView(bar, lp)
                }
                val isFlush = d.navMode == "bottom-flush"
                val dlp = dock.layoutParams as? LinearLayout.LayoutParams
                if (dlp != null) {
                    dlp.bottomMargin = if (isFlush) 0 else (8 * dp).roundToInt()
                    dock.layoutParams = dlp
                }
                val sidePad = if (isFlush) (4 * dp).roundToInt() else (14 * dp).roundToInt()
                val topPad = col.paddingTop
                val botPad = if (isFlush) (2 * dp).roundToInt() else (8 * dp).roundToInt()
                col.setPadding(sidePad, topPad, sidePad, botPad)
                dock.visibility = View.VISIBLE
            } else {
                if (bar.parent !== col) {
                    (bar.parent as? android.view.ViewGroup)?.removeView(bar)
                    val lp = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = (10 * dp).roundToInt() }
                    col.addView(bar, 2.coerceAtMost(col.childCount), lp)
                }
                val sidePad = if (d.navMode == "top-inline") (12 * dp).roundToInt() else (14 * dp).roundToInt()
                col.setPadding(sidePad, col.paddingTop, sidePad, (8 * dp).roundToInt())
                dock.visibility = View.GONE
            }
        }

        appTitle.typeface = android.graphics.Typeface.create(face, android.graphics.Typeface.BOLD)
        appTitle.setTextColor(p.text)
        cursor.setTextColor(p.accent)
        appSubtitle.typeface = face
        appSubtitle.setTextColor(p.muted)
        headerDivider.setBackgroundColor(RetroTheme.withAlpha(p.accent, if (p.isLight) 65 else 85))

        RetroTheme.applyToTree(rootContainer, uiAppearance, dp)
        applyAndroidStructuralLayout(d, p, dp)
        settingsSummary.setBackgroundColor(p.surface2)
        settingsSummary.setTextColor(p.accent)
        renderDesignStudio()

        // Re-tint spinner text cleanly to the new accent color.
        (cornerSpinner.selectedView as? TextView)?.setTextColor(p.accent)
        (buttonStyleSpinner.selectedView as? TextView)?.setTextColor(p.accent)
        (animSpinner.selectedView as? TextView)?.setTextColor(p.accent)
        (deckColsSpinner.selectedView as? TextView)?.setTextColor(p.accent)
        (deckCategorySpinner.selectedView as? TextView)?.setTextColor(p.accent)

        selectTab(tab, animate = false)
        renderMiniPlayer()
        lastDeckKey = "" // redraw deck tiles with new theme, corners & press animation
        lastDiscordMembersKey = ""
        if (tab == TAB_DECK) renderDeck()
        if (tab == TAB_DISCORD) renderDiscord()
    }

    private fun applyAndroidStructuralLayout(d: DesignPreset, p: RetroPalette, dp: Float) {
        // 1. Header alignment, typography scale & terminal cursor
        val hRow = headerRow
        val hGroup = headerTitleGroup
        when (d.headerStyle) {
            "centered" -> {
                hRow?.gravity = android.view.Gravity.CENTER_HORIZONTAL
                hGroup?.gravity = android.view.Gravity.CENTER_HORIZONTAL
                appTitle.gravity = android.view.Gravity.CENTER_HORIZONTAL
                appSubtitle.gravity = android.view.Gravity.CENTER_HORIZONTAL
                appTitle.text = "AUDIO HUB"
                appTitle.textSize = 27f
                cursor.visibility = View.GONE
                appSubtitle.text = if (store.customCallsign.isNotEmpty()) store.customCallsign.uppercase() else "${d.name.uppercase()} · ${d.layoutTag.uppercase()}"
            }
            "compact" -> {
                hRow?.gravity = android.view.Gravity.START
                hGroup?.gravity = android.view.Gravity.START
                appTitle.gravity = android.view.Gravity.START
                appSubtitle.gravity = android.view.Gravity.START
                appTitle.text = "AUDIO HUB"
                appTitle.textSize = 20f
                cursor.visibility = View.GONE
                appSubtitle.text = if (store.customCallsign.isNotEmpty()) store.customCallsign.uppercase() else "${d.name.uppercase()} · V${AppUpdater.currentVersionName(this)}"
            }
            "terminal" -> {
                hRow?.gravity = android.view.Gravity.START
                hGroup?.gravity = android.view.Gravity.START
                appTitle.gravity = android.view.Gravity.START
                appSubtitle.gravity = android.view.Gravity.START
                appTitle.text = "[ AUDIO HUB ]"
                appTitle.textSize = 24f
                cursor.visibility = View.VISIBLE
                appSubtitle.text = if (store.customCallsign.isNotEmpty()) "// ${store.customCallsign.uppercase()}" else "// ${d.name.uppercase()} · SYS_ONLINE"
            }
            else -> {
                hRow?.gravity = android.view.Gravity.START
                hGroup?.gravity = android.view.Gravity.START
                appTitle.gravity = android.view.Gravity.START
                appSubtitle.gravity = android.view.Gravity.START
                appTitle.text = "AUDIO HUB"
                appTitle.textSize = 25f
                cursor.visibility = View.GONE
                appSubtitle.text = if (store.customCallsign.isNotEmpty()) store.customCallsign.uppercase() else "${d.name.uppercase()} · V${AppUpdater.currentVersionName(this)}"
            }
        }
        (hRow?.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
            lp.topMargin = if (d.headerStyle == "compact") (4 * dp).roundToInt() else (12 * dp).roundToInt()
            hRow.layoutParams = lp
        }

        // 2. Audio Tab: 2-Column Bento/Hardware tiles vs Full-width Stack
        val pairRow = audioPairRow
        val cSys = audioCardSys
        val cMic = audioCardMic
        if (pairRow != null && cSys != null && cMic != null) {
            if (d.contentGrid) {
                pairRow.orientation = LinearLayout.HORIZONTAL
                cSys.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    rightMargin = (7 * dp).roundToInt()
                }
                cMic.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                val pad = (11 * dp).roundToInt()
                cSys.setPadding(pad, pad, pad, pad)
                cMic.setPadding(pad, pad, pad, pad)
                audioSysHeading?.text = "PHONE > PC"
                audioMicHeading?.text = "MIC > PC"
                audioSysDesc?.visibility = View.GONE
                audioMicDesc?.visibility = View.GONE
            } else {
                pairRow.orientation = LinearLayout.VERTICAL
                val gap = (d.panelGapDp * dp).roundToInt()
                val pad = (d.cardPadDp * dp).roundToInt()
                cSys.layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = gap }
                cMic.layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                cSys.setPadding(pad, pad, pad, pad)
                cMic.setPadding(pad, pad, pad, pad)
                audioSysHeading?.text = "[2] PHONE > PC"
                audioMicHeading?.text = "[3] PHONE MIC > PC"
                audioSysDesc?.visibility = View.VISIBLE
                audioMicDesc?.visibility = View.VISIBLE
            }
            (pairRow.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                lp.bottomMargin = (d.panelGapDp * dp).roundToInt()
                pairRow.layoutParams = lp
            }
        }

        // 3. Power Tab: 4-across DAW console strip vs 2x2 grid
        val r1 = powerRow1
        val r2 = powerRow2
        if (r1 != null && r2 != null) {
            val allPowerBtns = listOf(powerLockBtn, powerSleepBtn, powerRestartBtn, powerShutdownBtn)
            allPowerBtns.forEach { (it.parent as? android.view.ViewGroup)?.removeView(it) }
            if (d.powerStrip) {
                val h = (52 * dp).roundToInt()
                val gap = (5 * dp).roundToInt()
                val padH = (3 * dp).roundToInt()
                allPowerBtns.forEachIndexed { idx, btn ->
                    btn.textSize = 10f
                    btn.setPadding(padH, 0, padH, 0)
                    r1.addView(btn, LinearLayout.LayoutParams(0, h, 1f).apply {
                        if (idx < allPowerBtns.lastIndex) rightMargin = gap
                    })
                }
                r2.visibility = View.GONE
            } else {
                val h = (58 * dp).roundToInt()
                val gap = (8 * dp).roundToInt()
                val padH = (12 * dp).roundToInt()
                allPowerBtns.forEach {
                    it.textSize = 13f
                    it.setPadding(padH, 0, padH, 0)
                }
                r1.addView(powerLockBtn, LinearLayout.LayoutParams(0, h, 1f).apply { rightMargin = gap })
                r1.addView(powerSleepBtn, LinearLayout.LayoutParams(0, h, 1f))
                r2.addView(powerRestartBtn, LinearLayout.LayoutParams(0, h, 1f).apply { rightMargin = gap })
                r2.addView(powerShutdownBtn, LinearLayout.LayoutParams(0, h, 1f))
                r2.visibility = View.VISIBLE
            }
        }

        // Subtle matte accent divider thickness by hardware/minimal architecture
        (headerDivider.layoutParams as? android.view.ViewGroup.MarginLayoutParams)?.let { lp ->
            lp.height = when (d.id) {
                "neo-cyber", "studio-hardware" -> (2 * dp).roundToInt().coerceAtLeast(2)
                else -> (1 * dp).roundToInt().coerceAtLeast(1)
            }
            headerDivider.layoutParams = lp
        }
        headerDivider.setBackgroundColor(RetroTheme.withAlpha(p.accent, if (d.id == "neo-cyber") 210 else if (p.isLight) 65 else 90))
    }

    private fun applyTabVisibility() {
        tabMixer.visibility = if (store.showTabMixer) View.VISIBLE else View.GONE
        tabRemote.visibility = if (store.showTabMedia) View.VISIBLE else View.GONE
        tabDeck.visibility = if (store.showTabDeck) View.VISIBLE else View.GONE
        tabDiscord.visibility = if (store.showTabDiscord) View.VISIBLE else View.GONE
        tabPower.visibility = if (store.showTabPower) View.VISIBLE else View.GONE

        // If the currently open tab was just hidden, stay cleanly on Settings or Audio.
        val currentHidden = when (tab) {
            TAB_MIXER -> !store.showTabMixer
            TAB_REMOTE -> !store.showTabMedia
            TAB_DECK -> !store.showTabDeck
            TAB_DISCORD -> !store.showTabDiscord
            TAB_POWER -> !store.showTabPower
            else -> false
        }
        if (currentHidden) selectTab(TAB_AUDIO)
    }

    private fun applyVisualPreferences() {
        val meters = store.visualizers
        val lowPower = store.lowPowerMode
        val meterVis = if (meters) View.VISIBLE else View.GONE
        sysMeter.visibility = meterVis
        micMeter.visibility = meterVis
        pcMeter.visibility = meterVis
        for (row in rows.values) row.meter.visibility = meterVis
        for (card in mediaCards.values) card.volMeter.visibility = meterVis
        scanlinesView.visibility = if (store.scanlines) View.VISIBLE else View.GONE

        val syncText = when {
            lowPower -> "1500 MS (SAVER)"
            !meters -> "1000 MS (1 HZ)"
            else -> "250 MS (ON-DEMAND)"
        }
        settingsSummary.text = "> SYNC: $syncText · METERS: ${if (meters) "ON" else "OFF"} · ART: ${if (!lowPower) "ON" else "OFF"}"
    }

    private fun renderPower() {
        val connected = MixerState.connected
        val device = MixerState.device
        powerStatus.text = "> ${MixerState.status}" + if (connected && device.isNotEmpty()) " // ${device.uppercase()}" else ""
        powerStatus.setTextColor(getColor(if (connected) R.color.green else R.color.amber))

        val canPower = connected && MixerState.powerAllowed
        powerLockBtn.isEnabled = canPower
        powerSleepBtn.isEnabled = canPower
        powerRestartBtn.isEnabled = canPower
        powerShutdownBtn.isEnabled = canPower
        powerLockBtn.alpha = if (canPower) 1f else 0.45f
        powerSleepBtn.alpha = if (canPower) 1f else 0.45f
        powerRestartBtn.alpha = if (canPower) 1f else 0.45f
        powerShutdownBtn.alpha = if (canPower) 1f else 0.45f
        powerHint.text = when {
            !connected -> "CONNECT TO YOUR PC TO USE POWER CONTROLS."
            !MixerState.powerAllowed -> "REMOTE POWER CONTROL IS TURNED OFF IN PC SETTINGS."
            else -> "LOCK TO LOGIN SCREEN, SLEEP, RESTART, OR SHUT DOWN YOUR PC REMOTELY. SLEEP, RESTART AND SHUTDOWN ALWAYS ASK BEFORE RUNNING."
        }
    }

    private fun emblemStyle(emblem: String): Pair<Int, String> = when (emblem) {
        "spotify" -> Color.parseColor("#1DB954") to "♫"
        "youtube" -> Color.parseColor("#FF3333") to "▶"
        "vlc" -> Color.parseColor("#FF8800") to "▲"
        "netflix" -> Color.parseColor("#E50914") to "N"
        "twitch" -> Color.parseColor("#9146FF") to "TV"
        "soundcloud" -> Color.parseColor("#FF5500") to "☁"
        "discord" -> Color.parseColor("#5865F2") to "D"
        "apple" -> Color.parseColor("#FA586A") to "♪"
        "chrome" -> Color.parseColor("#4285F4") to "◎"
        "browser" -> Color.parseColor("#38BDF8") to "◎"
        "video" -> Color.parseColor("#FFB000") to "▶"
        else -> getColor(R.color.green) to "♪"
    }

    // ---------------------------------------------------------------- finding the PC

    private fun findPc() {
        if (scanning) return
        scanning = true
        findButton.isEnabled = false
        findButton.text = "[ SCANNING... ]"
        hintText.text = "SEARCHING THE WI-FI..."

        val appContext = applicationContext
        Thread {
            val pcs = try {
                PcFinder.scan(appContext)
            } catch (e: Exception) {
                emptyList()
            }

            runOnUiThread {
                scanning = false
                if (isFinishing || isDestroyed) return@runOnUiThread

                findButton.isEnabled = true
                findButton.text = "[ FIND PC ]"
                val remembered = pcs.firstOrNull { store.name.isNotEmpty() && it.name == store.name }
                when {
                    pcs.isEmpty() -> hintText.text = "NO PC FOUND. ON THE PC, OPEN AUDIO HUB AND PRESS START RECEIVING."
                    pcs.size == 1 -> useFound(pcs[0])
                    remembered != null -> useFound(remembered)
                    else -> {
                        hintText.text = "${pcs.size} PCS FOUND. PICK ONE."
                        showRetroPicker(
                            title = "[ CHOOSE A PC ]",
                            items = pcs.map { "${it.name.uppercase()}  (${it.address})" }
                        ) { which ->
                            useFound(pcs[which])
                        }
                    }
                }
            }
        }.start()
    }

    private fun useFound(pc: PcFinder.Pc, reconnect: Boolean = true) {
        store.host = pc.address
        store.name = pc.name
        if (hostInput.text.toString().trim() != pc.address) {
            hostInput.setText(pc.address) // text watcher sees store already matches
        }
        hintText.text = "FOUND ${pc.name.uppercase()} (${pc.address})"
        if (reconnect) mixerClient?.reconnect()
    }

    // ---------------------------------------------------------------- GitHub Releases auto-updater

    private fun setupUpdateControls() {
        val currentVer = AppUpdater.currentVersionName(this)
        updateVersionText.text = "v$currentVer"
        updateCheckBtn.setOnClickListener { checkForUpdates(silent = false) }
        updateInstallBtn.setOnClickListener { startAppUpdate() }
        updateReleasesBtn.setOnClickListener {
            val url = availableUpdate?.releaseUrl ?: AppUpdater.RELEASES_PAGE_URL
            try {
                startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
            } catch (_: Exception) {
                toast("Could not open browser")
            }
        }
        updateBannerBtn?.setOnClickListener { startAppUpdate() }
        updateBannerCloseBtn?.setOnClickListener {
            updateBanner?.let { RetroTheme.animateSlideVisible(it, visible = false, fromYDp = -16f, enabled = uiAppearance.animateButtons) }
        }
    }

    private fun checkForUpdates(silent: Boolean) {
        if (updateBusy) return
        updateBusy = true
        updateCheckBtn.isEnabled = false
        if (!silent) {
            updateStatusText.text = "Checking GitHub Releases..."
            updateNotesText.visibility = View.GONE
        }
        val appCtx = applicationContext
        Thread {
            val result = try {
                Result.success(AppUpdater.checkForUpdate(appCtx))
            } catch (e: Exception) {
                Result.failure(e)
            }
            runOnUiThread {
                updateBusy = false
                updateCheckBtn.isEnabled = true
                if (isFinishing || isDestroyed) return@runOnUiThread

                result.onSuccess { info ->
                    if (info.isUpdateAvailable) {
                        availableUpdate = info
                        val ready = info.isAlreadyDownloaded
                        updateStatusText.text = if (ready) {
                            "${info.tagName} is downloaded and ready to install."
                        } else {
                            "Update available: ${info.tagName} (installed v${info.currentVersionText})"
                        }
                        updateInstallBtn.text = if (ready) "Install ${info.tagName}" else "Update ${info.tagName}"
                        updateInstallBtn.visibility = View.VISIBLE
                        if (info.releaseNotes.isNotBlank()) {
                            updateNotesText.text = info.releaseNotes.take(360)
                            updateNotesText.visibility = View.VISIBLE
                        }
                        updateBannerTitle?.text = if (ready) {
                            "${info.tagName} ready to install"
                        } else {
                            "Update ${info.tagName} available"
                        }
                        updateBannerSub?.text = if (ready) {
                            "Downloaded on device — tap Install"
                        } else {
                            "Installed v${info.currentVersionText} · Tap Update"
                        }
                        updateBannerBtn?.text = if (ready) "Install" else "Update"
                        updateBanner?.let { RetroTheme.animateSlideVisible(it, visible = true, fromYDp = -18f, enabled = uiAppearance.animateButtons) }
                    } else {
                        availableUpdate = null
                        updateInstallBtn.visibility = View.GONE
                        updateNotesText.visibility = View.GONE
                        updateBanner?.let { RetroTheme.animateSlideVisible(it, visible = false, fromYDp = -18f, enabled = uiAppearance.animateButtons) }
                        updateStatusText.text = "You're up to date (v${info.currentVersionText})."
                    }
                }.onFailure { err ->
                    if (!silent) {
                        updateStatusText.text = "Check failed: ${err.message ?: "network error"}"
                    }
                }
            }
        }.start()
    }

    private fun startAppUpdate() {
        if (updateBusy) return
        val info = availableUpdate ?: run {
            checkForUpdates(silent = false)
            return
        }

        // Switch to Settings so the user sees download progress & status.
        if (tab != TAB_SETTINGS) selectTab(TAB_SETTINGS)

        updateBusy = true
        updateInstallBtn.isEnabled = false
        updateCheckBtn.isEnabled = false
        updateBannerBtn?.isEnabled = false
        updateProgressBar.visibility = View.VISIBLE
        updateProgressBar.progress = 0

        val appCtx = applicationContext
        Thread {
            val downloadResult = try {
                Result.success(
                    AppUpdater.downloadApk(appCtx, info) { pct, status ->
                        runOnUiThread {
                            if (!isFinishing && !isDestroyed) {
                                updateProgressBar.progress = pct
                                updateStatusText.text = status
                            }
                        }
                    }
                )
            } catch (e: Exception) {
                Result.failure(e)
            }

            runOnUiThread {
                updateBusy = false
                updateInstallBtn.isEnabled = true
                updateCheckBtn.isEnabled = true
                updateBannerBtn?.isEnabled = true
                if (isFinishing || isDestroyed) return@runOnUiThread

                downloadResult.onSuccess {
                    availableUpdate = info.copy(isAlreadyDownloaded = true)
                    updateInstallBtn.text = "Install ${info.tagName}"
                    updateBannerTitle?.text = "${info.tagName} ready to install"
                    updateBannerSub?.text = "Downloaded on device — tap Install"
                    updateBannerBtn?.text = "Install"
                    updateProgressBar.progress = 100
                    if (!AppUpdater.canInstallPackages(this)) {
                        pendingInstallApk = true
                        updateStatusText.text = "Allow 'Install unknown apps' for Audio Hub to finish updating."
                        toast("Enable 'Allow from this source', then return")
                        try {
                            AppUpdater.openInstallPermissionSettings(this)
                        } catch (e: Exception) {
                            updateStatusText.text = "Open Settings to allow unknown apps: ${e.message}"
                        }
                        return@onSuccess
                    }
                    updateStatusText.text = "Launching installer for ${info.tagName}..."
                    try {
                        AppUpdater.launchInstaller(this)
                    } catch (e: Exception) {
                        updateStatusText.text = "Could not launch installer: ${e.message}"
                    }
                }.onFailure { err ->
                    updateProgressBar.visibility = View.GONE
                    updateStatusText.text = "Download failed: ${err.message ?: "error"}"
                }
            }
        }.start()
    }

    // ---------------------------------------------------------------- starting streams

    private fun begin(action: Int) {
        val host = hostInput.text.toString().trim()
        if (host.isEmpty()) {
            toast("TAP FIND PC OR TYPE THE PC ADDRESS")
            return
        }
        store.host = host

        if (!store.paired) {
            toast("PAIR WITH THE PC FIRST: TYPE ITS CODE")
            return
        }

        if (action == PENDING_SYS && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            toast("PHONE AUDIO NEEDS ANDROID 10 OR NEWER. THE MICROPHONE WORKS ON THIS PHONE.")
            return
        }

        pendingAction = action
        if (action == PENDING_PC) {
            runPending()
        } else if (hasMicPermission()) {
            runPending()
        } else {
            requestAudioPermissions()
        }
    }

    private fun hasMicPermission() =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun requestAudioPermissions() {
        val permissions = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        requestPermissions(permissions.toTypedArray(), REQ_PERMISSIONS)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_PERMISSIONS) return

        if (hasMicPermission()) {
            runPending()
        } else {
            pendingAction = PENDING_NONE
            toast("MICROPHONE PERMISSION DENIED")
        }
    }

    private fun runPending() {
        val action = pendingAction
        pendingAction = PENDING_NONE

        when (action) {
            PENDING_SYS -> {
                // Android asks the user to allow capturing the phone's audio.
                val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                startActivityForResult(manager.createScreenCaptureIntent(), REQ_PROJECTION)
            }
            PENDING_MIC -> {
                val intent = Intent(this, StreamService::class.java)
                    .setAction(StreamService.ACTION_START_MIC)
                    .putExtra(StreamService.EXTRA_HOST, store.host)
                startFg(intent)
            }
            PENDING_PC -> {
                val intent = Intent(this, StreamService::class.java)
                    .setAction(StreamService.ACTION_START_PC)
                    .putExtra(StreamService.EXTRA_HOST, store.host)
                startFg(intent)
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_PROJECTION) return

        if (resultCode == Activity.RESULT_OK && data != null) {
            val intent = Intent(this, StreamService::class.java)
                .setAction(StreamService.ACTION_START_SYS)
                .putExtra(StreamService.EXTRA_HOST, store.host)
                .putExtra(StreamService.EXTRA_RESULT_CODE, resultCode)
                .putExtra(StreamService.EXTRA_DATA, data)
            startFg(intent)
        } else {
            toast("AUDIO CAPTURE WAS NOT ALLOWED")
        }
    }

    /** Starts the streaming service so it can keep running with the screen off (needs the foreground variant on Android 8+). */
    private fun startFg(intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
    }

    private fun sendToService(action: String) {
        startService(Intent(this, StreamService::class.java).setAction(action))
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
}
