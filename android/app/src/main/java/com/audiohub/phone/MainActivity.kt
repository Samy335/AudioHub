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
    private lateinit var pageAudio: View
    private lateinit var pageMixer: View
    private lateinit var pageRemote: View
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

    // Remote tab (Media Player + PC Power)
    private lateinit var remoteStatus: TextView
    private lateinit var remoteHint: TextView
    private lateinit var mediaEmblem: TextView
    private lateinit var mediaEmblemGlyph: TextView
    private lateinit var mediaArt: ImageView
    private lateinit var mediaTitle: TextView
    private lateinit var mediaArtist: TextView
    private lateinit var mediaPlayState: TextView
    private lateinit var mediaPrevBtn: Button
    private lateinit var mediaPlayPauseBtn: Button
    private lateinit var mediaNextBtn: Button
    private lateinit var remoteVolPercent: TextView
    private lateinit var remoteVolMeter: LedMeterView
    private lateinit var remoteVolSeek: SeekBar
    private lateinit var remoteVolMute: Button
    private lateinit var powerHint: TextView
    private lateinit var powerLockBtn: Button
    private lateinit var powerSleepBtn: Button
    private lateinit var powerShutdownBtn: Button
    private var remoteVolDragging = false
    private var remoteVolLastTouch = 0L
    private var remoteVolLastSent = 0L
    private var remoteVolMuted = false
    private var lastArtHashBound = ""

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
            handler.postDelayed(this, 80)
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
        pageAudio = findViewById(R.id.pageAudio)
        pageMixer = findViewById(R.id.pageMixer)
        pageRemote = findViewById(R.id.pageRemote)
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
        mediaEmblem = findViewById(R.id.mediaEmblem)
        mediaEmblemGlyph = findViewById(R.id.mediaEmblemGlyph)
        mediaArt = findViewById(R.id.mediaArt)
        mediaTitle = findViewById(R.id.mediaTitle)
        mediaArtist = findViewById(R.id.mediaArtist)
        mediaPlayState = findViewById(R.id.mediaPlayState)
        mediaPrevBtn = findViewById(R.id.mediaPrevBtn)
        mediaPlayPauseBtn = findViewById(R.id.mediaPlayPauseBtn)
        mediaNextBtn = findViewById(R.id.mediaNextBtn)
        remoteVolPercent = findViewById(R.id.remoteVolPercent)
        remoteVolMeter = findViewById(R.id.remoteVolMeter)
        remoteVolSeek = findViewById(R.id.remoteVolSeek)
        remoteVolMute = findViewById(R.id.remoteVolMute)
        powerHint = findViewById(R.id.powerHint)
        powerLockBtn = findViewById(R.id.powerLockBtn)
        powerSleepBtn = findViewById(R.id.powerSleepBtn)
        powerShutdownBtn = findViewById(R.id.powerShutdownBtn)
        setupRemoteControls()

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
        pageAudio.visibility = if (selected == TAB_AUDIO) View.VISIBLE else View.GONE
        pageMixer.visibility = if (selected == TAB_MIXER) View.VISIBLE else View.GONE
        pageRemote.visibility = if (selected == TAB_REMOTE) View.VISIBLE else View.GONE
        styleTab(tabAudio, selected == TAB_AUDIO)
        styleTab(tabMixer, selected == TAB_MIXER)
        styleTab(tabRemote, selected == TAB_REMOTE)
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
        meter.setLevel(if (running) level else 0f)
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
        row.meter.setLevel(if (row.muted) 0f else app.peak)
    }

    private fun showMute(row: MixerRow) {
        row.mute.text = if (row.muted) "[ OFF ]" else "[ ON ]"
        row.mute.alpha = if (row.muted) 0.55f else 1f
    }

    // ---------------------------------------------------------------- remote (media + power)

    private fun setupRemoteControls() {
        mediaPrevBtn.setOnClickListener { mixerClient?.sendMedia("prev") }
        mediaPlayPauseBtn.setOnClickListener { mixerClient?.sendMedia("play_pause") }
        mediaNextBtn.setOnClickListener { mixerClient?.sendMedia("next") }

        remoteVolSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val now = SystemClock.uptimeMillis()
                remoteVolLastTouch = now
                remoteVolPercent.text = "$progress%"
                if (now - remoteVolLastSent >= 40) {
                    remoteVolLastSent = now
                    mixerClient?.setVolume("master", progress / 100f)
                }
            }

            override fun onStartTrackingTouch(bar: SeekBar) {
                remoteVolDragging = true
            }

            override fun onStopTrackingTouch(bar: SeekBar) {
                remoteVolDragging = false
                remoteVolLastTouch = SystemClock.uptimeMillis()
                mixerClient?.setVolume("master", bar.progress / 100f)
            }
        })

        remoteVolMute.setOnClickListener {
            remoteVolMuted = !remoteVolMuted
            remoteVolLastTouch = SystemClock.uptimeMillis()
            remoteVolMute.text = if (remoteVolMuted) "[ OFF ]" else "[ ON ]"
            remoteVolMute.alpha = if (remoteVolMuted) 0.55f else 1f
            mixerClient?.setMute("master", remoteVolMuted)
        }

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

        // Media player
        val m = MixerState.media
        mediaPrevBtn.isEnabled = connected
        mediaPlayPauseBtn.isEnabled = connected
        mediaNextBtn.isEnabled = connected

        if (connected && m.active) {
            val (emblemColor, glyph) = emblemStyle(m.emblem)
            mediaEmblem.text = "[ ${m.app.ifEmpty { "MEDIA" }.uppercase()} ]"
            mediaEmblem.setTextColor(emblemColor)
            mediaEmblemGlyph.text = glyph
            mediaEmblemGlyph.setTextColor(emblemColor)

            if (m.art != null) {
                if (m.artHash != lastArtHashBound) {
                    mediaArt.setImageBitmap(m.art)
                    lastArtHashBound = m.artHash
                }
                mediaArt.visibility = View.VISIBLE
                mediaEmblemGlyph.visibility = View.GONE
            } else {
                mediaArt.visibility = View.GONE
                mediaEmblemGlyph.visibility = View.VISIBLE
                lastArtHashBound = ""
            }

            mediaTitle.text = m.title.ifEmpty { m.app.ifEmpty { "ACTIVE MEDIA" } }
            mediaArtist.text = m.artist.ifEmpty { m.app.uppercase() }
            mediaPlayState.text = if (m.playing) "> PLAYING" else "> PAUSED"
            mediaPlayState.setTextColor(getColor(if (m.playing) R.color.green else R.color.amber))
            mediaPlayPauseBtn.text = if (m.playing) "[ || PAUSE ]" else "[ > PLAY ]"
        } else {
            mediaEmblem.text = "[ NO MEDIA ]"
            mediaEmblem.setTextColor(getColor(R.color.muted))
            mediaEmblemGlyph.text = "♪"
            mediaEmblemGlyph.setTextColor(getColor(R.color.muted))
            mediaArt.visibility = View.GONE
            mediaEmblemGlyph.visibility = View.VISIBLE
            lastArtHashBound = ""
            mediaTitle.text = "NOTHING PLAYING"
            mediaArtist.text = "START A VIDEO OR SONG ON YOUR PC"
            mediaPlayState.text = "> IDLE"
            mediaPlayState.setTextColor(getColor(R.color.muted))
            mediaPlayPauseBtn.text = "[ > / || ]"
        }

        // Quick PC Master Volume
        val master = MixerState.master
        remoteVolSeek.isEnabled = connected
        remoteVolMute.isEnabled = connected
        val settling = remoteVolDragging || SystemClock.uptimeMillis() - remoteVolLastTouch < 700
        if (connected && !settling) {
            val pct = (master.volume * 100f).roundToInt().coerceIn(0, 100)
            remoteVolSeek.progress = pct
            remoteVolPercent.text = "$pct%"
            remoteVolMuted = master.mute
            remoteVolMute.text = if (remoteVolMuted) "[ OFF ]" else "[ ON ]"
            remoteVolMute.alpha = if (remoteVolMuted) 0.55f else 1f
        }
        remoteVolMeter.setLevel(if (!connected || remoteVolMuted) 0f else master.peak)

        // PC Power controls
        val canPower = connected && MixerState.powerAllowed
        powerLockBtn.isEnabled = canPower
        powerSleepBtn.isEnabled = canPower
        powerShutdownBtn.isEnabled = canPower
        powerLockBtn.alpha = if (canPower) 1f else 0.45f
        powerSleepBtn.alpha = if (canPower) 1f else 0.45f
        powerShutdownBtn.alpha = if (canPower) 1f else 0.45f
        powerHint.text = when {
            !connected -> "CONNECT TO YOUR PC TO USE POWER CONTROLS."
            !MixerState.powerAllowed -> "REMOTE POWER CONTROL IS TURNED OFF IN PC SETTINGS."
            else -> "LOCK TO LOGIN SCREEN, PUT THE PC TO SLEEP, OR SHUT IT DOWN REMOTELY."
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
