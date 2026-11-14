package com.audiohub.phone

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.AudioAttributes
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager

/**
 * Keeps the audio streams running in the background (foreground service with a notification).
 * Phone audio and microphone can run at the same time.
 */
class StreamService : Service() {

    companion object {
        const val ACTION_START_SYS = "com.audiohub.phone.START_SYS"
        const val ACTION_STOP_SYS = "com.audiohub.phone.STOP_SYS"
        const val ACTION_START_MIC = "com.audiohub.phone.START_MIC"
        const val ACTION_STOP_MIC = "com.audiohub.phone.STOP_MIC"
        const val ACTION_STOP_ALL = "com.audiohub.phone.STOP_ALL"

        const val EXTRA_HOST = "host"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_DATA = "data"

        const val PORT = 5530
        private const val SAMPLE_RATE = 48000
        private const val CHANNEL_ID = "streaming"
        private const val NOTIFICATION_ID = 1
    }

    private val main = Handler(Looper.getMainLooper())

    private var sysOn = false
    private var micOn = false
    private var sysStreamer: PcmStreamer? = null
    private var micStreamer: PcmStreamer? = null
    private var projection: MediaProjection? = null

    private val store by lazy { PcStore(this) }
    private var savedMusicVolume = -1

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_SYS -> startSystem(intent)
            ACTION_START_MIC -> startMic(intent)
            ACTION_STOP_SYS -> stopSystem()
            ACTION_STOP_MIC -> stopMic()
            ACTION_STOP_ALL -> {
                stopSystem()
                stopMic()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        sysStreamer?.stop()
        micStreamer?.stop()
        restorePhoneVolume()
        releaseProjection()
        releaseLocks()
        StreamState.sysRunning = false
        StreamState.micRunning = false
        super.onDestroy()
    }

    /** Called by a streamer that cannot reach the PC: look for it again and remember its new address. */
    private fun rediscoverHost(): String? {
        val pcs = try {
            PcFinder.scan(applicationContext)
        } catch (e: Exception) {
            emptyList()
        }
        val pick = PcFinder.pick(pcs, store.name) ?: return null
        store.host = pick.address
        store.name = pick.name
        return pick.address
    }

    // ---------------------------------------------------------------- phone audio

    @SuppressLint("MissingPermission")
    private fun startSystem(intent: Intent) {
        if (sysStreamer != null) return

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            // Android only lets apps capture other apps' audio from version 10 (API 29).
            StreamState.sysStatus = "NEEDS ANDROID 10+"
            sysOn = false
            updateForeground()
            return
        }

        // A foreground service started with startForegroundService() must call startForeground() quickly.
        sysOn = true
        updateForeground()

        val host = intent.getStringExtra(EXTRA_HOST)
        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_DATA)
        }

        if (!store.paired) {
            StreamState.sysStatus = "NOT PAIRED - ENTER THE PC CODE"
            stopSystem()
            return
        }

        if (host.isNullOrBlank() || data == null) {
            StreamState.sysStatus = "NO PERMISSION"
            stopSystem()
            return
        }

        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val proj = try {
            manager.getMediaProjection(resultCode, data)
        } catch (e: Exception) {
            null
        }
        if (proj == null) {
            StreamState.sysStatus = "CAPTURE DENIED"
            stopSystem()
            return
        }

        // Android 14+ wants a callback registered before capturing starts.
        proj.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                main.post { stopSystem() }
            }
        }, main)
        projection = proj

        val config = buildCaptureConfig(proj)

        val streamer = PcmStreamer(
            host = host.trim(),
            port = PORT,
            store = store,
            magic = "BAH1",
            sampleRate = SAMPLE_RATE,
            channels = 2,
            createRecord = { buildPlaybackRecord(config) },
            rediscover = { rediscoverHost() },
            onStatus = { StreamState.sysStatus = it },
            onLevel = { StreamState.sysLevel = it },
            onFinished = { finished -> main.post { if (sysStreamer === finished) stopSystem() } }
        )
        sysStreamer = streamer
        silencePhoneIfWanted()
        StreamState.sysRunning = true
        StreamState.sysStatus = "CONNECTING..."
        streamer.start()
    }

    @android.annotation.TargetApi(Build.VERSION_CODES.Q)
    private fun buildCaptureConfig(proj: MediaProjection): AudioPlaybackCaptureConfiguration =
        AudioPlaybackCaptureConfiguration.Builder(proj)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()

    @android.annotation.TargetApi(Build.VERSION_CODES.Q)
    @SuppressLint("MissingPermission")
    private fun buildPlaybackRecord(config: AudioPlaybackCaptureConfiguration): AudioRecord {
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
            .build()
        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT
        )
        val wanted = SAMPLE_RATE / 50 * 4 * 8 // about 160 ms
        return AudioRecord.Builder()
            .setAudioPlaybackCaptureConfig(config)
            .setAudioFormat(format)
            .setBufferSizeInBytes(maxOf(minBuffer, wanted))
            .build()
    }

    private fun stopSystem() {
        val streamer = sysStreamer
        sysStreamer = null
        sysOn = false
        StreamState.sysRunning = false
        StreamState.sysLevel = 0f
        streamer?.stop()
        restorePhoneVolume()
        releaseProjection()
        updateForeground()
    }

    /** Optional: turns the phone's media volume to 0 so sound only comes out of the PC. */
    private fun silencePhoneIfWanted() {
        if (!store.quietPhone || savedMusicVolume >= 0) return
        try {
            val audio = getSystemService(AudioManager::class.java)
            savedMusicVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
        } catch (_: Exception) {
            savedMusicVolume = -1
        }
    }

    private fun restorePhoneVolume() {
        if (savedMusicVolume < 0) return
        try {
            getSystemService(AudioManager::class.java)
                .setStreamVolume(AudioManager.STREAM_MUSIC, savedMusicVolume, 0)
        } catch (_: Exception) {
        }
        savedMusicVolume = -1
    }

    private fun releaseProjection() {
        val p = projection
        projection = null
        try { p?.stop() } catch (_: Exception) { }
    }

    // ---------------------------------------------------------------- microphone

    @SuppressLint("MissingPermission")
    private fun startMic(intent: Intent) {
        if (micStreamer != null) return

        micOn = true
        updateForeground()

        val host = intent.getStringExtra(EXTRA_HOST)
        if (!store.paired) {
            StreamState.micStatus = "NOT PAIRED - ENTER THE PC CODE"
            stopMic()
            return
        }

        if (host.isNullOrBlank()) {
            StreamState.micStatus = "NO ADDRESS"
            stopMic()
            return
        }

        val streamer = PcmStreamer(
            host = host.trim(),
            port = PORT,
            store = store,
            magic = "BAM1",
            sampleRate = SAMPLE_RATE,
            channels = 1,
            createRecord = { buildMicRecord() },
            rediscover = { rediscoverHost() },
            onStatus = { StreamState.micStatus = it },
            onLevel = { StreamState.micLevel = it },
            onFinished = { finished -> main.post { if (micStreamer === finished) stopMic() } }
        )
        micStreamer = streamer
        StreamState.micRunning = true
        StreamState.micStatus = "CONNECTING..."
        streamer.start()
    }

    @SuppressLint("MissingPermission")
    private fun buildMicRecord(): AudioRecord {
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()
        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        val wanted = SAMPLE_RATE / 50 * 2 * 8
        return AudioRecord.Builder()
            .setAudioSource(MediaRecorder.AudioSource.MIC)
            .setAudioFormat(format)
            .setBufferSizeInBytes(maxOf(minBuffer, wanted))
            .build()
    }

    private fun stopMic() {
        val streamer = micStreamer
        micStreamer = null
        micOn = false
        StreamState.micRunning = false
        StreamState.micLevel = 0f
        streamer?.stop()
        updateForeground()
    }

    // ---------------------------------------------------------------- foreground + locks

    private fun updateForeground() {
        if (!sysOn && !micOn) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            releaseLocks()
            stopSelf()
            return
        }

        var type = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (sysOn) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            if (micOn) type = type or 128 // FOREGROUND_SERVICE_TYPE_MICROPHONE (Android 11+)
        }

        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                startForeground(NOTIFICATION_ID, buildNotification(), type)
            Build.VERSION.SDK_INT == Build.VERSION_CODES.Q ->
                // The microphone service type only exists from Android 11.
                startForeground(
                    NOTIFICATION_ID, buildNotification(),
                    if (sysOn) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION else 0
                )
            else -> startForeground(NOTIFICATION_ID, buildNotification())
        }
        acquireLocks()
    }

    private fun buildNotification(): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, "Streaming", NotificationManager.IMPORTANCE_LOW)
                )
            }
        }

        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )

        val what = listOfNotNull(
            if (sysOn) "phone audio" else null,
            if (micOn) "microphone" else null
        ).joinToString(" + ")

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this).setPriority(Notification.PRIORITY_LOW)
        }

        return builder
            .setContentTitle("Audio Hub")
            .setContentText("Sending $what to your PC")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireLocks() {
        if (wakeLock == null) {
            val power = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AudioHub:stream").apply {
                setReferenceCounted(false)
                acquire()
            }
        }
        if (wifiLock == null) {
            try {
                val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                wifiLock = wifi.createWifiLock(wifiLockMode(), "AudioHub:wifi").apply {
                    setReferenceCounted(false)
                    acquire()
                }
            } catch (_: Exception) {
                // Not critical; streaming still works without it.
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun wifiLockMode(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) WifiManager.WIFI_MODE_FULL_LOW_LATENCY
        else WifiManager.WIFI_MODE_FULL_HIGH_PERF

    private fun releaseLocks() {
        try { wakeLock?.let { if (it.isHeld) it.release() } } catch (_: Exception) { }
        try { wifiLock?.let { if (it.isHeld) it.release() } } catch (_: Exception) { }
        wakeLock = null
        wifiLock = null
    }
}
