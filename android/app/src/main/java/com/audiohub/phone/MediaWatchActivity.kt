package com.audiohub.phone

import android.app.Activity
import android.app.AlertDialog
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Fullscreen phone/tablet viewer to resume watching a PC media window with live video + synced PC audio.
 * Supports tap-to-toggle HUD, double-tap left/right (-10s/+10s seek), Pac-Man seek bar,
 * Window vs Full-Screen capture switch, SD/HD/FHD quality switch, and instant Landscape rotation.
 */
class MediaWatchActivity : Activity() {

    companion object {
        const val EXTRA_HOST = "host"
        const val EXTRA_SESSION_ID = "sessionId"
        const val EXTRA_APP = "app"
        const val EXTRA_APP_ID = "appId"
        const val EXTRA_MIXER_ID = "mixerId"
        const val EXTRA_TITLE = "title"
    }

    private lateinit var store: PcStore
    private lateinit var videoView: ImageView
    private lateinit var centerStatus: TextView
    private lateinit var seekFlash: TextView
    private lateinit var hudView: View
    private lateinit var hudCornerBtn: Button
    private lateinit var titleText: TextView
    private lateinit var statsText: TextView
    private lateinit var ctrlBtn: Button
    private lateinit var modeBtn: Button
    private lateinit var qualityBtn: Button
    private lateinit var audioBtn: Button
    private lateinit var rotateBtn: Button
    private lateinit var pacman: PacmanProgressView
    private lateinit var timePos: TextView
    private lateinit var timeDur: TextView
    private lateinit var playPauseBtn: Button

    private var host = ""
    private var sessionId = ""
    private var app = ""
    private var appId = ""
    private var mixerId = ""
    private var title = ""

    private var captureMode = "window" // "window" or "screen"
    private var qualityIdx = 1         // 0=SD(640), 1=HD(960), 2=FHD(1280)
    private var audioWanted = true
    private var touchControlMode = false
    private var usingServiceAudio = false
    private var hudVisible = true
    private var currentBitmap: Bitmap? = null

    // Direct Touch-on-Video gesture tracking (when touchControlMode == true)
    private var tDownX = 0f
    private var tDownY = 0f
    private var tDownTime = 0L
    private var tDragging = false
    private var tLongPressFired = false
    private var tMaxPointers = 0
    private var tLastTwoY = 0f
    private var tScrollAccum = 0f
    private var tLastMoveSentMs = 0L
    private var tDownNx = 0.5f
    private var tDownNy = 0.5f
    private val longPressTask = Runnable {
        if (touchControlMode && !tDragging && tMaxPointers == 1) {
            tLongPressFired = true
            mixerClient?.sendWindowTouch("touch_click", tDownNx, tDownNy, captureMode, sessionId, app, appId, mixerId, title, button = "right")
            showFlash("RIGHT CLICK")
        }
    }

    private var videoClient: WindowVideoClient? = null
    private var audioPlayer: PcAudioPlayer? = null
    private var mixerClient: MixerClient? = null

    private val handler = Handler(Looper.getMainLooper())
    private val hideHudTask = Runnable { setHudVisible(false) }
    private val hideFlashTask = Runnable { seekFlash.visibility = View.GONE }

    private val syncTicker = object : Runnable {
        override fun run() {
            updateMediaMetadata()
            handler.postDelayed(this, 250L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_media_watch)

        store = PcStore(this)
        host = intent.getStringExtra(EXTRA_HOST)?.ifEmpty { store.host } ?: store.host
        sessionId = intent.getStringExtra(EXTRA_SESSION_ID) ?: ""
        app = intent.getStringExtra(EXTRA_APP) ?: "MEDIA"
        appId = intent.getStringExtra(EXTRA_APP_ID) ?: ""
        mixerId = intent.getStringExtra(EXTRA_MIXER_ID) ?: ""
        title = intent.getStringExtra(EXTRA_TITLE) ?: app

        videoView = findViewById(R.id.watchVideo)
        centerStatus = findViewById(R.id.watchCenterStatus)
        seekFlash = findViewById(R.id.watchSeekFlash)
        hudView = findViewById(R.id.watchHud)
        hudCornerBtn = findViewById(R.id.watchHudCornerBtn)
        titleText = findViewById(R.id.watchTitle)
        statsText = findViewById(R.id.watchStats)
        ctrlBtn = findViewById(R.id.watchCtrlBtn)
        modeBtn = findViewById(R.id.watchModeBtn)
        qualityBtn = findViewById(R.id.watchQualityBtn)
        audioBtn = findViewById(R.id.watchAudioBtn)
        rotateBtn = findViewById(R.id.watchRotateBtn)
        pacman = findViewById(R.id.watchPacman)
        timePos = findViewById(R.id.watchTimePos)
        timeDur = findViewById(R.id.watchTimeDur)
        playPauseBtn = findViewById(R.id.watchPlayPauseBtn)

        // Apply active design theme & chosen timeline style to HUD controls (keep bright contrast over dark video HUD)
        val ui = RetroTheme.resolve(store)
        RetroTheme.applyToTree(hudView, ui, resources.displayMetrics.density)
        RetroTheme.applyToTree(hudCornerBtn, ui, resources.displayMetrics.density)
        pacman.applyTheme(
            ui.palette.accent,
            ui.palette.accentDim,
            ui.palette.secondary,
            android.graphics.Color.WHITE,
            android.graphics.Color.parseColor("#1E293B"),
            isLight = false
        )
        pacman.setTimelineStyle(ui.timelineStyle, ui.timelineCustomChar, ui.timelineCustomTrail)
        centerStatus.setTextColor(ui.palette.accent)
        statsText.setTextColor(ui.palette.secondary)
        titleText.text = title.ifEmpty { app }

        hudCornerBtn.setOnClickListener { setHudVisible(true) }
        ctrlBtn.setOnClickListener {
            touchControlMode = !touchControlMode
            updateCtrlButtonVisual(ui)
            if (touchControlMode) {
                showFlash("TOUCH CONTROL ON · TAP / DRAG / 2-FINGER SCROLL")
                setHudVisible(false)
            } else {
                showFlash("TOUCH CONTROL OFF")
                hudCornerBtn.visibility = View.GONE
                scheduleHudAutoHide()
            }
        }

        findViewById<Button>(R.id.watchFullBtn).setOnClickListener {
            mixerClient?.sendWindowKey(sessionId, app, appId, mixerId, title, "FULLSCREEN")
            showFlash("FULLSCREEN (F)")
            scheduleHudAutoHide()
        }
        findViewById<Button>(R.id.watchCcBtn).setOnClickListener {
            mixerClient?.sendWindowKey(sessionId, app, appId, mixerId, title, "CAPTIONS")
            showFlash("CAPTIONS (C)")
            scheduleHudAutoHide()
        }
        findViewById<Button>(R.id.watchEscBtn).setOnClickListener {
            mixerClient?.sendWindowKey(sessionId, app, appId, mixerId, title, "ESC")
            showFlash("ESC")
            scheduleHudAutoHide()
        }
        findViewById<Button>(R.id.watchFocusBtn).setOnClickListener {
            mixerClient?.sendWindowKey(sessionId, app, appId, mixerId, title, "FOCUS")
            showFlash("FOCUSED WINDOW")
            scheduleHudAutoHide()
        }
        findViewById<Button>(R.id.watchTypeBtn).setOnClickListener {
            showQuickTypeDialog()
        }

        // Show GPU Upscaler extension buttons only when watching a Chrome session.
        val isChrome = app.contains("chrome", ignoreCase = true) || appId.contains("chrome", ignoreCase = true)
        val chromeUpscaleRow = findViewById<View>(R.id.watchChromeUpscaleRow)
        chromeUpscaleRow.visibility = if (isChrome) View.VISIBLE else View.GONE
        findViewById<Button>(R.id.watchUpscaleBtn).setOnClickListener {
            mixerClient?.sendWindowKey(sessionId, app, appId, mixerId, title, "UPSCALE")
            showFlash("UPSCALE TOGGLED (Alt+Shift+U)")
            scheduleHudAutoHide()
        }
        findViewById<Button>(R.id.watchUpscaleOverlayBtn).setOnClickListener {
            mixerClient?.sendWindowKey(sessionId, app, appId, mixerId, title, "UPSCALE_OVERLAY")
            showFlash("OVERLAY TOGGLED (Alt+Shift+S)")
            scheduleHudAutoHide()
        }

        findViewById<Button>(R.id.watchBackBtn).setOnClickListener { finish() }
        findViewById<Button>(R.id.watchPrevBtn).setOnClickListener {
            mixerClient?.sendMedia("prev", sessionId)
            scheduleHudAutoHide()
        }
        playPauseBtn.setOnClickListener {
            mixerClient?.sendMedia("play_pause", sessionId)
            scheduleHudAutoHide()
        }
        findViewById<Button>(R.id.watchNextBtn).setOnClickListener {
            mixerClient?.sendMedia("next", sessionId)
            scheduleHudAutoHide()
        }
        findViewById<Button>(R.id.watchRewBtn).setOnClickListener { seekBy(-10_000L) }
        findViewById<Button>(R.id.watchFwdBtn).setOnClickListener { seekBy(10_000L) }

        modeBtn.setOnClickListener {
            captureMode = if (captureMode == "window") "screen" else "window"
            modeBtn.text = if (captureMode == "window") "[ WIN ]" else "[ SCR ]"
            restartVideoStream()
            scheduleHudAutoHide()
        }

        qualityBtn.setOnClickListener {
            qualityIdx = (qualityIdx + 1) % 3
            qualityBtn.text = when (qualityIdx) {
                0 -> "[ SD ]"
                2 -> "[ FHD ]"
                else -> "[ HD ]"
            }
            restartVideoStream()
            scheduleHudAutoHide()
        }

        audioBtn.setOnClickListener {
            audioWanted = !audioWanted
            syncAudioStream()
            scheduleHudAutoHide()
        }

        rotateBtn.setOnClickListener {
            val isLand = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            requestedOrientation = if (isLand) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            } else {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
            scheduleHudAutoHide()
        }

        pacman.onLivePosition = { posMs, durMs, _ ->
            timePos.text = PacmanProgressView.formatTime(posMs)
            timeDur.text = if (durMs > 0L) PacmanProgressView.formatTime(durMs) else "LIVE"
        }
        pacman.onSeek = { targetMs ->
            mixerClient?.sendMediaSeek(sessionId, targetMs)
            scheduleHudAutoHide()
        }

        // Watching mode: single-tap toggles HUD; double-tap left/right jumps -10s / +10s!
        // Touch Control mode: touch directly clicks/drags/right-clicks/2-finger scrolls the PC window!
        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                setHudVisible(!hudVisible)
                return true
            }
            override fun onDoubleTap(e: MotionEvent): Boolean {
                val delta = if (e.x < videoView.width / 2f) -10_000L else 10_000L
                seekBy(delta)
                return true
            }
        })
        videoView.setOnTouchListener { _, ev ->
            if (touchControlMode) handleDirectVideoTouch(ev) else detector.onTouchEvent(ev)
        }

        enterImmersive()
    }

    override fun onResume() {
        super.onResume()
        enterImmersive()
        startControlClient()
        restartVideoStream()
        syncAudioStream()
        handler.post(syncTicker)
        scheduleHudAutoHide()
    }

    override fun onPause() {
        handler.removeCallbacks(syncTicker)
        handler.removeCallbacks(hideHudTask)
        handler.removeCallbacks(hideFlashTask)
        handler.removeCallbacks(longPressTask)
        videoClient?.stop()
        videoClient = null
        audioPlayer?.stop()
        audioPlayer = null
        mixerClient?.stop()
        mixerClient = null
        super.onPause()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        enterImmersive()
    }

    private fun startControlClient() {
        mixerClient?.stop()
        mixerClient = MixerClient(
            context = applicationContext,
            store = store,
            getHost = { host },
            getSavedName = { store.name },
            onHostFound = { found ->
                host = found.address
                store.host = found.address
                store.name = found.name
            }
        ).also {
            it.setActiveTab(2) // MEDIA tab updates
            it.start()
        }
    }

    private fun restartVideoStream() {
        videoClient?.stop()
        if (host.isEmpty() || !store.paired) {
            centerStatus.visibility = View.VISIBLE
            centerStatus.text = "> NOT PAIRED OR NO PC ADDRESS"
            return
        }
        val (maxW, q, fps) = when (qualityIdx) {
            0 -> Triple(640, 58, 24)
            2 -> Triple(1280, 74, 24)
            else -> Triple(960, 68, 25)
        }
        centerStatus.visibility = View.VISIBLE
        centerStatus.text = "> CONNECTING ${captureMode.uppercase()}..."

        val client = WindowVideoClient(
            host = host,
            port = 5530,
            store = store,
            sessionId = sessionId,
            app = app,
            appId = appId,
            mixerId = mixerId,
            title = title,
            mode = captureMode,
            maxWidth = maxW,
            quality = q,
            fps = fps,
            onFrame = { bmp, w, h, liveFps, isScreen ->
                runOnUiThread {
                    if (isFinishing || isDestroyed) {
                        bmp.recycle()
                        return@runOnUiThread
                    }
                    val prev = currentBitmap
                    currentBitmap = bmp
                    videoView.setImageBitmap(bmp)
                    if (prev != null && prev !== bmp && !prev.isRecycled) {
                        prev.recycle()
                    }
                    centerStatus.visibility = View.GONE
                    val modeTag = if (isScreen) "SCREEN" else "WINDOW"
                    val sndTag = if (audioWanted) "SND:ON" else "MUTED"
                    statsText.text = "$modeTag · ${w}x${h} · ${liveFps} FPS · $sndTag"
                }
            },
            onStatus = { msg ->
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        centerStatus.visibility = View.VISIBLE
                        centerStatus.text = "> $msg"
                    }
                }
            }
        )
        videoClient = client
        client.start()
    }

    private fun syncAudioStream() {
        // Reuse StreamService's PC Audio stream if user already enabled Wireless Headphones mode.
        usingServiceAudio = StreamState.pcRunning
        audioBtn.text = if (audioWanted) "[ SND:ON ]" else "[ SND:OFF ]"
        audioBtn.alpha = if (audioWanted) 1f else 0.55f

        if (!audioWanted || usingServiceAudio) {
            audioPlayer?.stop()
            audioPlayer = null
            return
        }

        if (audioPlayer == null && host.isNotEmpty() && store.paired) {
            val player = PcAudioPlayer(
                host = host,
                port = 5530,
                store = store,
                onStatus = { },
                onLevel = { },
                onFinished = { }
            )
            audioPlayer = player
            player.start()
        }
    }

    private fun updateMediaMetadata() {
        val m = MixerState.mediaSessions.firstOrNull { it.id == sessionId }
            ?: MixerState.mediaSessions.firstOrNull()
            ?: return

        if (m.title.isNotEmpty() && m.title != title) {
            title = m.title
            titleText.text = "${m.app.uppercase()} · ${m.title}"
        }
        playPauseBtn.text = if (m.playing) "[ || PAUSE ]" else "[ > PLAY ]"
        pacman.setTimeline(m.posMs, m.durMs, m.playing, m.canSeek, m.receivedAtMs)
    }

    private fun seekBy(deltaMs: Long) {
        val m = MixerState.mediaSessions.firstOrNull { it.id == sessionId }
            ?: MixerState.mediaSessions.firstOrNull()
        val dur = m?.durMs ?: 0L
        if (dur <= 0L) return
        val next = (pacman.currentDisplayPosMs() + deltaMs).coerceIn(0L, dur)
        pacman.setTimeline(next, dur, m?.playing ?: true, true)
        mixerClient?.sendMediaSeek(sessionId, next)

        showFlash(if (deltaMs < 0) "<< -10s" else "+10s >>")
        scheduleHudAutoHide()
    }

    private fun showFlash(text: String) {
        seekFlash.text = text
        seekFlash.visibility = View.VISIBLE
        handler.removeCallbacks(hideFlashTask)
        handler.postDelayed(hideFlashTask, 850L)
    }

    private fun updateCtrlButtonVisual(ui: UiAppearance) {
        ctrlBtn.text = if (touchControlMode) "TOUCH:ON" else "TOUCH:OFF"
        ctrlBtn.setTextColor(if (touchControlMode) ui.palette.onAccent else ui.palette.accent)
        if (touchControlMode) {
            val dp = resources.displayMetrics.density
            ctrlBtn.background = android.graphics.drawable.GradientDrawable().apply {
                setColor(ui.palette.accent)
                cornerRadius = (ui.cornerRadiusDp * 0.8f) * dp
            }
        } else {
            ctrlBtn.background = RetroTheme.makeButtonDrawable(ui, resources.displayMetrics.density)
        }
    }

    private fun showQuickTypeDialog() {
        handler.removeCallbacks(hideHudTask)
        val input = EditText(this).apply {
            hint = "Type text to send to PC window..."
            setSingleLine(true)
        }
        AlertDialog.Builder(this)
            .setTitle("Type to ${app.ifEmpty { "PC Window" }}")
            .setView(input)
            .setPositiveButton("Send + Enter") { _, _ ->
                val txt = input.text.toString()
                if (txt.isNotEmpty()) {
                    mixerClient?.sendWindowText(sessionId, app, appId, mixerId, title, txt)
                    mixerClient?.sendWindowKey(sessionId, app, appId, mixerId, title, "ENTER")
                }
                enterImmersive()
                scheduleHudAutoHide()
            }
            .setNeutralButton("Send Only") { _, _ ->
                val txt = input.text.toString()
                if (txt.isNotEmpty()) {
                    mixerClient?.sendWindowText(sessionId, app, appId, mixerId, title, txt)
                }
                enterImmersive()
                scheduleHudAutoHide()
            }
            .setNegativeButton("Cancel") { _, _ ->
                enterImmersive()
                scheduleHudAutoHide()
            }
            .show()
    }

    /** Maps a touch coordinate on the fitCenter video ImageView into normalized [0..1] PC window coordinates. */
    private fun mapTouchToNormalized(x: Float, y: Float): Pair<Float, Float>? {
        val vw = videoView.width.toFloat()
        val vh = videoView.height.toFloat()
        val bmp = currentBitmap ?: return null
        if (vw <= 0f || vh <= 0f || bmp.width <= 0 || bmp.height <= 0) return null

        val bmpAspect = bmp.width.toFloat() / bmp.height.toFloat()
        val viewAspect = vw / vh
        val drawW: Float
        val drawH: Float
        val left: Float
        val top: Float
        if (bmpAspect > viewAspect) {
            drawW = vw
            drawH = vw / bmpAspect
            left = 0f
            top = (vh - drawH) * 0.5f
        } else {
            drawH = vh
            drawW = vh * bmpAspect
            left = (vw - drawW) * 0.5f
            top = 0f
        }
        val nx = ((x - left) / drawW).coerceIn(0f, 1f)
        val ny = ((y - top) / drawH).coerceIn(0f, 1f)
        return nx to ny
    }

    private fun handleDirectVideoTouch(ev: MotionEvent): Boolean {
        val dp = resources.displayMetrics.density
        val now = SystemClock.uptimeMillis()

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val norm = mapTouchToNormalized(ev.x, ev.y) ?: return true
                tDownX = ev.x
                tDownY = ev.y
                tDownNx = norm.first
                tDownNy = norm.second
                tDownTime = now
                tDragging = false
                tLongPressFired = false
                tMaxPointers = 1
                tScrollAccum = 0f
                handler.removeCallbacks(longPressTask)
                handler.postDelayed(longPressTask, 430L)
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                handler.removeCallbacks(longPressTask)
                if (ev.pointerCount > tMaxPointers) tMaxPointers = ev.pointerCount
                if (ev.pointerCount >= 2) {
                    if (tDragging) {
                        mixerClient?.sendWindowTouch("touch_up", tDownNx, tDownNy, captureMode, sessionId, app, appId, mixerId, title)
                        tDragging = false
                    }
                    tLastTwoY = (ev.getY(0) + ev.getY(1)) * 0.5f
                    tScrollAccum = 0f
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (ev.pointerCount >= 2) {
                    val mx = (ev.getX(0) + ev.getX(1)) * 0.5f
                    val my = (ev.getY(0) + ev.getY(1)) * 0.5f
                    val dy = my - tLastTwoY
                    tLastTwoY = my
                    tScrollAccum += dy
                    if (now - tLastMoveSentMs >= 24L && abs(tScrollAccum) >= 4f * dp) {
                        val norm = mapTouchToNormalized(mx, my)
                        val wheel = (tScrollAccum / dp * 4.5f).roundToInt()
                        tScrollAccum = 0f
                        tLastMoveSentMs = now
                        if (norm != null && wheel != 0) {
                            mixerClient?.sendWindowTouch("mouse_scroll", norm.first, norm.second, captureMode, sessionId, app, appId, mixerId, title, delta = wheel)
                        }
                    }
                    return true
                }
                if (tMaxPointers == 1 && !tLongPressFired) {
                    val dist = hypot((ev.x - tDownX).toDouble(), (ev.y - tDownY).toDouble()).toFloat()
                    if (!tDragging && dist > 11f * dp) {
                        handler.removeCallbacks(longPressTask)
                        tDragging = true
                        mixerClient?.sendWindowTouch("touch_down", tDownNx, tDownNy, captureMode, sessionId, app, appId, mixerId, title)
                    }
                    if (tDragging && now - tLastMoveSentMs >= 24L) {
                        val norm = mapTouchToNormalized(ev.x, ev.y)
                        if (norm != null) {
                            tLastMoveSentMs = now
                            mixerClient?.sendWindowTouch("touch_move", norm.first, norm.second, captureMode, sessionId, app, appId, mixerId, title)
                        }
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longPressTask)
                if (tDragging) {
                    val norm = mapTouchToNormalized(ev.x, ev.y) ?: (tDownNx to tDownNy)
                    mixerClient?.sendWindowTouch("touch_up", norm.first, norm.second, captureMode, sessionId, app, appId, mixerId, title)
                    tDragging = false
                } else if (ev.actionMasked == MotionEvent.ACTION_UP && tMaxPointers == 1 && !tLongPressFired) {
                    val norm = mapTouchToNormalized(ev.x, ev.y) ?: (tDownNx to tDownNy)
                    mixerClient?.sendWindowTouch("touch_click", norm.first, norm.second, captureMode, sessionId, app, appId, mixerId, title, button = "left")
                }
                return true
            }
        }
        return true
    }

    private fun setHudVisible(visible: Boolean) {
        hudVisible = visible
        hudView.animate().cancel()
        if (visible) {
            hudCornerBtn.visibility = View.GONE
            hudView.visibility = View.VISIBLE
            hudView.animate().alpha(1f).setDuration(150).start()
            scheduleHudAutoHide()
        } else {
            hudView.animate().alpha(0f).setDuration(180).withEndAction {
                if (!hudVisible) {
                    hudView.visibility = View.GONE
                    hudCornerBtn.visibility = if (touchControlMode) View.VISIBLE else View.GONE
                }
            }.start()
        }
    }

    private fun scheduleHudAutoHide() {
        handler.removeCallbacks(hideHudTask)
        handler.postDelayed(hideHudTask, 3800L)
    }

    private fun enterImmersive() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.insetsController?.let { ctrl ->
                ctrl.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                ctrl.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                )
        }
    }
}
