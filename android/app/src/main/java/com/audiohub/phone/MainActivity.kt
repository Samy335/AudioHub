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
        val prevBtn: Button,
        val playPauseBtn: Button,
        val nextBtn: Button,
        val volLabel: TextView,
        val volPercent: TextView,
        val volMeter: LedMeterView,
        val volSeek: SeekBar,
        val volMute: Button
    ) {
        var mixerId: String = ""
        var dragging = false
        var lastTouch = 0L
        var lastSent = 0L
        var muted = false
        var lastArtHash = ""
    }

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
    private lateinit var deckGrid: LinearLayout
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
    private var lastDiscordMembersKey = ""

    // Settings tab
    private lateinit var visualizersCheck: android.widget.CheckBox
    private lateinit var lowPowerCheck: android.widget.CheckBox
    private lateinit var scanlinesCheck: android.widget.CheckBox
    private lateinit var settingsSummary: TextView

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
        visualizersCheck = findViewById(R.id.visualizersCheck)
        lowPowerCheck = findViewById(R.id.lowPowerCheck)
        scanlinesCheck = findViewById(R.id.scanlinesCheck)
        settingsSummary = findViewById(R.id.settingsSummary)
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
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        mixerClient?.stop()
        mixerClient = null
        super.onPause()
    }

    // ---------------------------------------------------------------- tabs

    private fun selectTab(selected: Int) {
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
    }

    private fun styleTab(button: Button, on: Boolean) {
        button.setBackgroundResource(if (on) R.drawable.retro_tab_on else R.drawable.retro_tab_off)
        button.setTextColor(getColor(if (on) R.color.black else R.color.green))
    }

    // ---------------------------------------------------------------- screen

    private fun refresh() {
        cursor.visibility = if ((ticks / 6) % 2 == 0) View.VISIBLE else View.INVISIBLE

        render(sysButton, sysStatus, sysMeter, StreamState.sysRunning, StreamState.sysStatus, StreamState.sysLevel)
        render(micButton, micStatus, micMeter, StreamState.micRunning, StreamState.micStatus, StreamState.micLevel)
        render(pcButton, pcStatus, pcMeter, StreamState.pcRunning, StreamState.pcStatus, StreamState.pcLevel)
        renderPairing()
        if (tab == TAB_MIXER) renderMixer()
        if (tab == TAB_REMOTE) renderRemote()
        if (tab == TAB_DECK) renderDeck()
        if (tab == TAB_DISCORD) renderDiscord()
        if (tab == TAB_POWER) renderPower()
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
        pairStatus.setTextColor(getColor(if (paired) R.color.green else R.color.amber))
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
            getColor(
                when {
                    text.startsWith("LIVE") -> R.color.green
                    running -> R.color.amber
                    else -> R.color.muted
                }
            )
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
            onHostFound = { pc -> runOnUiThread { useFound(pc) } }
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
        row.name.setTextColor(getColor(if (live) R.color.amber else R.color.muted))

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
            AlertDialog.Builder(this)
                .setTitle("Sleep PC?")
                .setMessage("Put your PC to sleep now?")
                .setPositiveButton("SLEEP") { _, _ ->
                    mixerClient?.sendPower("sleep")
                    toast("PUTTING PC TO SLEEP...")
                }
                .setNegativeButton("CANCEL", null)
                .show()
        }

        powerRestartBtn.setOnClickListener {
            if (!MixerState.connected || !MixerState.powerAllowed) return@setOnClickListener
            AlertDialog.Builder(this)
                .setTitle("Restart PC?")
                .setMessage("Restart your PC now? Unsaved work on the PC may be lost.")
                .setPositiveButton("RESTART") { _, _ ->
                    mixerClient?.sendPower("restart")
                    toast("RESTARTING PC...")
                }
                .setNegativeButton("CANCEL", null)
                .show()
        }

        powerShutdownBtn.setOnClickListener {
            if (!MixerState.connected || !MixerState.powerAllowed) return@setOnClickListener
            AlertDialog.Builder(this)
                .setTitle("Shut down PC?")
                .setMessage("Shut down your PC now? Unsaved work on the PC may be lost.")
                .setPositiveButton("SHUTDOWN") { _, _ ->
                    mixerClient?.sendPower("shutdown")
                    toast("SHUTTING DOWN PC...")
                }
                .setNegativeButton("CANCEL", null)
                .show()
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
            val card = mediaCards.getOrPut(session.id) { createMediaCard(session.id) }
            if (mediaList.getChildAt(index) !== card.view) {
                (card.view.parent as? LinearLayout)?.removeView(card.view)
                mediaList.addView(card.view, index)
            }
            bindMediaCard(card, index + 1, session)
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
            prevBtn = view.findViewById(R.id.cardPrevBtn),
            playPauseBtn = view.findViewById(R.id.cardPlayPauseBtn),
            nextBtn = view.findViewById(R.id.cardNextBtn),
            volLabel = view.findViewById(R.id.cardVolLabel),
            volPercent = view.findViewById(R.id.cardVolPercent),
            volMeter = view.findViewById(R.id.cardVolMeter),
            volSeek = view.findViewById(R.id.cardVolSeek),
            volMute = view.findViewById(R.id.cardVolMute)
        )

        card.prevBtn.setOnClickListener { mixerClient?.sendMedia("prev", sessionId) }
        card.playPauseBtn.setOnClickListener { mixerClient?.sendMedia("play_pause", sessionId) }
        card.nextBtn.setOnClickListener { mixerClient?.sendMedia("next", sessionId) }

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
        card.playPauseBtn.text = if (m.playing) "[ || PAUSE ]" else "[ > PLAY ]"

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

    private fun setupDeckAndDiscordControls() {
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
    }

    private fun showAddDeckDialog() {
        if (!MixerState.connected) {
            toast("CONNECT TO YOUR PC FIRST")
            return
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (20 * resources.displayMetrics.density).roundToInt()
            setPadding(pad, pad / 2, pad, 0)
        }
        val labelInput = EditText(this).apply { hint = "Button Name (e.g. MUTE OBS)" }
        val types = arrayOf("hotkey", "app", "url")
        val typeSpinner = android.widget.Spinner(this).apply {
            adapter = android.widget.ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, arrayOf("Keyboard Shortcut (e.g. CTRL+SHIFT+M)", "Launch App (e.g. obs64.exe)", "Open URL (e.g. https://twitch.tv)"))
        }
        val valueInput = EditText(this).apply { hint = "CTRL+SHIFT+M or app.exe or https://..." }
        val colors = arrayOf("green", "cyan", "amber", "purple", "red")
        val colorSpinner = android.widget.Spinner(this).apply {
            adapter = android.widget.ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, arrayOf("Green", "Cyan", "Amber", "Purple", "Red"))
        }
        box.addView(labelInput)
        box.addView(typeSpinner)
        box.addView(valueInput)
        box.addView(colorSpinner)

        AlertDialog.Builder(this)
            .setTitle("Add Stream Deck Button")
            .setView(box)
            .setPositiveButton("ADD") { _, _ ->
                val lbl = labelInput.text.toString().trim()
                val valStr = valueInput.text.toString().trim()
                if (lbl.isNotEmpty() && valStr.isNotEmpty()) {
                    mixerClient?.addDeck(lbl.uppercase(), types[typeSpinner.selectedItemPosition], valStr, colors[colorSpinner.selectedItemPosition])
                } else {
                    toast("ENTER NAME AND VALUE")
                }
            }
            .setNegativeButton("CANCEL", null)
            .show()
    }

    private fun renderDeck() {
        val connected = MixerState.connected
        val device = MixerState.device
        deckStatus.text = "> ${MixerState.status}" + if (connected && device.isNotEmpty()) " // ${device.uppercase()}" else ""
        deckStatus.setTextColor(getColor(if (connected) R.color.green else R.color.amber))
        deckAddBtn.isEnabled = connected

        val buttons = if (connected) MixerState.deckButtons else emptyList()
        val key = buttons.joinToString("|") { "${it.id}:${it.label}:${it.value}:${it.color}" }
        if (key == lastDeckKey) return
        lastDeckKey = key

        deckGrid.removeAllViews()
        val dp = resources.displayMetrics.density
        var i = 0
        while (i < buttons.size) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = (10 * dp).roundToInt()
                }
            }
            for (col in 0..1) {
                val idx = i + col
                if (idx < buttons.size) {
                    val b = buttons[idx]
                    val tile = Button(this, null, 0, R.style.RetroButton).apply {
                        text = "${b.label}\n${b.value.take(18)}"
                        textSize = 12f
                        setTextColor(deckColor(b.color))
                        minHeight = (68 * dp).roundToInt()
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                            if (col == 0) rightMargin = (8 * dp).roundToInt()
                        }
                        setOnClickListener {
                            mixerClient?.runDeck(b.id)
                            toast("RAN: ${b.label}")
                        }
                        setOnLongClickListener {
                            AlertDialog.Builder(this@MainActivity)
                                .setTitle("Delete ${b.label}?")
                                .setMessage("Remove this Stream Deck shortcut?")
                                .setPositiveButton("DELETE") { _, _ -> mixerClient?.deleteDeck(b.id) }
                                .setNegativeButton("CANCEL", null)
                                .show()
                            true
                        }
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
            i += 2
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

        val d = MixerState.discord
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
                setBackgroundColor(getColor(R.color.black))
                val padH = (10 * dp).roundToInt()
                val padV = (8 * dp).roundToInt()
                setPadding(padH, padV, padH, padV)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = (6 * dp).roundToInt()
                }
            }
            val nameTv = TextView(this).apply {
                text = m.name.uppercase()
                typeface = android.graphics.Typeface.MONOSPACE
                textSize = 13f
                setTextColor(getColor(R.color.text))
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
        applyVisualPreferences()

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
                        AlertDialog.Builder(this)
                            .setTitle("Choose a PC")
                            .setItems(pcs.map { "${it.name}  (${it.address})" }.toTypedArray()) { _, which ->
                                useFound(pcs[which])
                            }
                            .show()
                    }
                }
            }
        }.start()
    }

    private fun useFound(pc: PcFinder.Pc) {
        store.host = pc.address
        store.name = pc.name
        hostInput.setText(pc.address) // the text watcher sees nothing new: the store already has it
        hintText.text = "FOUND ${pc.name.uppercase()} (${pc.address})"
        mixerClient?.reconnect()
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
