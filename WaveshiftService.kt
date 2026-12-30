package com.waveshift.nativepro.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import com.waveshift.nativepro.MainActivity
import com.waveshift.nativepro.R
import com.waveshift.nativepro.data.MusicRepository
import com.waveshift.nativepro.data.Song
import com.waveshift.nativepro.data.SoundMode
import com.waveshift.nativepro.data.WaveshiftCatalog
import com.waveshift.nativepro.overlay.DynamicIslandOverlay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class PlayerUiState(
    val currentSong: Song? = null,
    val currentArt: Bitmap? = null,
    val queue: List<Song> = emptyList(),
    val queueIndex: Int = -1,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeatMode: Int = 0, // 0 = off, 1 = all, 2 = one
    val activeMode: SoundMode = WaveshiftCatalog.soundModes.first(),
    val eqBands: List<Float> = listOf(0f, 0f, 0f, 0f, 0f),
    val crossfadeSec: Int = 0,
    val sleepMinutesLeft: Int = 0,
    val exportProgress: Int = -1,
    val exportStatus: String = ""
)

class WaveshiftService : Service() {

    companion object {
        const val CH_ID = "waveshift_native_media"
        const val NOTIF_ID = 101
        const val A_TOGGLE = "com.waveshift.nativepro.TOGGLE"
        const val A_NEXT = "com.waveshift.nativepro.NEXT"
        const val A_PREV = "com.waveshift.nativepro.PREV"

        private val _state = MutableStateFlow(PlayerUiState())
        val state: StateFlow<PlayerUiState> = _state.asStateFlow()

        @Volatile private var instance: WaveshiftService? = null
        @Volatile private var appInForeground: Boolean = true

        fun ensureStarted(ctx: Context) {
            if (instance != null) return
            val i = Intent(ctx, WaveshiftService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(i)
            } else {
                ctx.startService(i)
            }
        }

        fun setAppInForeground(fg: Boolean) {
            appInForeground = fg
            instance?.island?.setAppInForeground(fg)
        }

        @JvmStatic
        fun dispatchAction(action: String) {
            instance?.handleAction(action)
        }

        @JvmStatic
        fun seekFromOverlay(ms: Int) {
            instance?.seekTo(ms.toLong())
        }

        fun playQueue(ctx: Context, songs: List<Song>, index: Int) {
            ensureStarted(ctx)
            Handler(Looper.getMainLooper()).postDelayed({
                instance?.setQueueAndPlay(songs, index)
            }, if (instance == null) 120 else 0)
        }

        fun insertPlayNext(songs: List<Song>) {
            instance?.addPlayNext(songs)
        }

        fun addToQueue(songs: List<Song>) {
            instance?.appendQueue(songs)
        }

        fun togglePlayPause() = instance?.handleAction(A_TOGGLE)
        fun skipNext() = instance?.handleAction(A_NEXT)
        fun skipPrev() = instance?.handleAction(A_PREV)
        fun seek(ms: Long) = instance?.seekTo(ms)
        fun toggleShuffle() = instance?.flipShuffle()
        fun cycleRepeat() = instance?.nextRepeat()
        fun applySoundMode(mode: SoundMode) = instance?.setMode(mode)
        fun updateEqBand(idx: Int, db: Float) = instance?.setEq(idx, db)
        fun setCrossfade(sec: Int) = instance?.updateCrossfade(sec)
        fun setSleepTimer(minutes: Int) = instance?.startSleepTimer(minutes)
        fun exportActiveClip(ctx: Context, startMs: Long, endMs: Long, title: String) {
            instance?.runExport(ctx, startMs, endMs, title)
        }
    }

    private lateinit var audioThread: HandlerThread
    private lateinit var audioHandler: Handler
    private val mainHandler = Handler(Looper.getMainLooper())
    private var dsp: PcmDspEngine? = null
    private var fadingDsp: PcmDspEngine? = null
    private var island: DynamicIslandOverlay? = null
    private var mediaSession: MediaSession? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var audioManager: AudioManager? = null
    private var focusReq: AudioFocusRequest? = null
    private var isForeground = false
    private var loadGen = 0
    private var nextFadeInSec = 0f
    private var sleepEndAt = 0L

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (AudioManager.ACTION_AUDIO_BECOMING_NOISY == intent?.action) {
                if (_state.value.isPlaying) handleAction(A_TOGGLE)
            }
        }
    }

    private val posTicker = object : Runnable {
        override fun run() {
            val d = dsp
            if (d != null && _state.value.isPlaying) {
                val p = d.currentPositionMs.toLong()
                val dur = d.durationMs.toLong().coerceAtLeast(_state.value.currentSong?.durationMs ?: 0L)
                _state.update { it.copy(positionMs = p, durationMs = dur) }
            }
            if (sleepEndAt > 0L) {
                val remMin = ((sleepEndAt - System.currentTimeMillis()) / 60000L).toInt().coerceAtLeast(0)
                if (System.currentTimeMillis() >= sleepEndAt) {
                    sleepEndAt = 0L
                    _state.update { it.copy(sleepMinutesLeft = 0) }
                    if (_state.value.isPlaying) handleAction(A_TOGGLE)
                } else {
                    _state.update { it.copy(sleepMinutesLeft = remMin + 1) }
                }
            }
            mainHandler.postDelayed(this, 350)
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        audioThread = HandlerThread("WaveshiftNativeAudio").apply { start() }
        audioHandler = Handler(audioThread.looper)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WaveshiftPro::Playback").apply {
            setReferenceCounted(false)
        }
        createChannel()
        setupMediaSession()
        island = DynamicIslandOverlay(this).apply { setAppInForeground(appInForeground) }
        registerReceiver(noisyReceiver, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        mainHandler.post(posTicker)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureForeground()
        intent?.action?.let { handleAction(it) }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        mainHandler.removeCallbacks(posTicker)
        try { unregisterReceiver(noisyReceiver) } catch (_: Exception) { }
        dsp?.releaseAsync(); dsp = null
        fadingDsp?.releaseAsync(); fadingDsp = null
        island?.hide()
        mediaSession?.release()
        try { if (wakeLock?.isHeld == true) wakeLock?.release() } catch (_: Exception) { }
        audioThread.quitSafely()
        instance = null
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CH_ID, "Waveshift Playback", NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    private fun setupMediaSession() {
        mediaSession = MediaSession(this, "WaveshiftNativePro").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() { if (!_state.value.isPlaying) handleAction(A_TOGGLE) }
                override fun onPause() { if (_state.value.isPlaying) handleAction(A_TOGGLE) }
                override fun onSkipToNext() { handleAction(A_NEXT) }
                override fun onSkipToPrevious() { handleAction(A_PREV) }
                override fun onSeekTo(pos: Long) { seekTo(pos) }
            })
            isActive = true
        }
    }

    private fun ensureForeground() {
        val notif = buildNotification()
        if (!isForeground) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(NOTIF_ID, notif)
            }
            isForeground = true
        } else {
            getSystemService(NotificationManager::class.java).notify(NOTIF_ID, notif)
        }
    }

    private fun buildNotification(): Notification {
        val st = _state.value
        val openPi = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        fun actPi(action: String, code: Int) = PendingIntent.getService(
            this, code, Intent(this, WaveshiftService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE
        )
        val b = NotificationCompat.Builder(this, CH_ID)
            .setSmallIcon(R.drawable.ic_launcher_waveshift)
            .setContentTitle(st.currentSong?.title ?: "Waveshift Pro")
            .setContentText(st.currentSong?.artist ?: "Ready to play")
            .setLargeIcon(st.currentArt)
            .setContentIntent(openPi)
            .setOngoing(st.isPlaying)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(android.R.drawable.ic_media_previous, "Prev", actPi(A_PREV, 1))
            .addAction(
                if (st.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (st.isPlaying) "Pause" else "Play",
                actPi(A_TOGGLE, 2)
            )
            .addAction(android.R.drawable.ic_media_next, "Next", actPi(A_NEXT, 3))
            .setStyle(androidx.media.app.NotificationCompat.MediaStyle().setShowActionsInCompactView(0, 1, 2))
        return b.build()
    }

    private fun syncSystemMedia() {
        val st = _state.value
        val song = st.currentSong
        mediaSession?.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, song?.title ?: "Waveshift Pro")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, song?.artist ?: "")
                .putLong(MediaMetadata.METADATA_KEY_DURATION, st.durationMs)
                .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, st.currentArt)
                .build()
        )
        mediaSession?.setPlaybackState(
            PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
                        PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT or
                        PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SEEK_TO
                )
                .setState(
                    if (st.isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    st.positionMs,
                    st.activeMode.speed,
                    SystemClock.elapsedRealtime()
                )
                .build()
        )
        ensureForeground()
        island?.updateState(
            st.isPlaying,
            song?.title ?: "Waveshift Pro",
            song?.artist ?: "",
            st.currentArt,
            st.durationMs,
            st.positionMs,
            st.activeMode.speed
        )
    }

    private fun requestAudioFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (focusReq == null) {
                focusReq = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setOnAudioFocusChangeListener { change ->
                        when (change) {
                            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> dsp?.setDuckVolume(0.28f)
                            AudioManager.AUDIOFOCUS_GAIN -> dsp?.setDuckVolume(1.0f)
                            AudioManager.AUDIOFOCUS_LOSS -> if (_state.value.isPlaying) handleAction(A_TOGGLE)
                        }
                    }
                    .build()
            }
            focusReq?.let { am.requestAudioFocus(it) }
        }
    }

    private fun setQueueAndPlay(songs: List<Song>, index: Int) {
        if (songs.isEmpty()) return
        val idx = index.coerceIn(0, songs.lastIndex)
        _state.update { it.copy(queue = songs, queueIndex = idx) }
        loadTrackInternal(songs[idx], isCrossfade = false)
    }

    private fun addPlayNext(songs: List<Song>) {
        val st = _state.value
        val cur = st.queue.toMutableList()
        val insertAt = if (st.queueIndex in cur.indices) st.queueIndex + 1 else cur.size
        cur.addAll(insertAt, songs)
        _state.update { it.copy(queue = cur) }
    }

    private fun appendQueue(songs: List<Song>) {
        _state.update { it.copy(queue = it.queue + songs) }
    }

    private fun loadTrackInternal(song: Song, isCrossfade: Boolean) {
        val gen = ++loadGen
        audioHandler.post {
            if (isCrossfade) {
                dsp?.let { fadingDsp?.releaseAsync(); fadingDsp = it }
                dsp = null
            } else {
                dsp?.releaseAsync(); dsp = null
                fadingDsp?.releaseAsync(); fadingDsp = null
            }

            val artBmp = MusicRepository.loadSongBitmap(this, song)
            _state.update {
                it.copy(
                    currentSong = song,
                    currentArt = artBmp,
                    isPlaying = true,
                    positionMs = 0L,
                    durationMs = song.durationMs
                )
            }

            requestAudioFocus()
            try { wakeLock?.acquire(60 * 60 * 1000L) } catch (_: Exception) { }

            val st = _state.value
            val m = st.activeMode
            val engine = PcmDspEngine(song.path, object : PcmDspEngine.Listener {
                override fun onPrepared(durationMs: Int) {
                    if (gen != loadGen) return
                    _state.update { it.copy(durationMs = durationMs.toLong()) }
                    mainHandler.post { syncSystemMedia() }
                }

                override fun onCompletion() {
                    if (gen != loadGen) return
                    mainHandler.post { advanceTrack(1, fromAuto = true, crossfade = false) }
                }

                override fun onError(message: String?) {
                    if (gen != loadGen) return
                    mainHandler.post { advanceTrack(1, fromAuto = true, crossfade = false) }
                }

                override fun onBeat(level: Float) {}

                override fun onCrossfadeStart() {
                    if (gen != loadGen) return
                    mainHandler.post { advanceTrack(1, fromAuto = true, crossfade = true) }
                }
            })
            engine.setParams(
                m.speed, m.reverbAmt, m.reverbSec, m.bassDb, m.trebleDb,
                m.lowpassHz, m.highpassHz, m.echoAmt, m.spinHz, m.makeupGainDb, m.is16D,
                st.eqBands.toFloatArray(), 0f, 0f
            )
            engine.setCrossfadeSec(st.crossfadeSec)
            if (isCrossfade && st.crossfadeSec > 0) {
                engine.setFadeInSec(st.crossfadeSec.toFloat())
            }
            dsp = engine
            engine.start(true)
            mainHandler.post { syncSystemMedia() }
        }
    }

    private fun advanceTrack(delta: Int, fromAuto: Boolean, crossfade: Boolean) {
        val st = _state.value
        if (st.queue.isEmpty()) return
        if (fromAuto && st.repeatMode == 2 && st.currentSong != null) {
            loadTrackInternal(st.currentSong, isCrossfade = false)
            return
        }
        val nextIdx = if (st.shuffle && st.queue.size > 1) {
            (st.queue.indices - st.queueIndex).random()
        } else {
            val raw = st.queueIndex + delta
            if (raw < 0) st.queue.lastIndex else if (raw >= st.queue.size) 0 else raw
        }
        _state.update { it.copy(queueIndex = nextIdx) }
        loadTrackInternal(st.queue[nextIdx], isCrossfade = crossfade)
    }

    private fun handleAction(action: String) {
        when (action) {
            A_TOGGLE -> {
                val nowPlaying = !_state.value.isPlaying
                if (nowPlaying) {
                    requestAudioFocus()
                    dsp?.play()
                } else {
                    dsp?.pause()
                }
                _state.update { it.copy(isPlaying = nowPlaying) }
                syncSystemMedia()
            }
            A_NEXT -> advanceTrack(1, fromAuto = false, crossfade = false)
            A_PREV -> {
                if (_state.value.positionMs > 4000L) seekTo(0L)
                else advanceTrack(-1, fromAuto = false, crossfade = false)
            }
        }
    }

    private fun seekTo(ms: Long) {
        dsp?.seekTo(ms.toInt())
        _state.update { it.copy(positionMs = ms) }
        syncSystemMedia()
    }

    private fun flipShuffle() = _state.update { it.copy(shuffle = !it.shuffle) }
    private fun nextRepeat() = _state.update { it.copy(repeatMode = (it.repeatMode + 1) % 3) }

    private fun setMode(mode: SoundMode) {
        _state.update { it.copy(activeMode = mode) }
        pushDspParams()
        syncSystemMedia()
    }

    private fun setEq(idx: Int, db: Float) {
        val next = _state.value.eqBands.toMutableList()
        if (idx in next.indices) next[idx] = db.coerceIn(-10f, 10f)
        _state.update { it.copy(eqBands = next) }
        pushDspParams()
    }

    private fun pushDspParams() {
        val st = _state.value
        val m = st.activeMode
        dsp?.setParams(
            m.speed, m.reverbAmt, m.reverbSec, m.bassDb, m.trebleDb,
            m.lowpassHz, m.highpassHz, m.echoAmt, m.spinHz, m.makeupGainDb, m.is16D,
            st.eqBands.toFloatArray(), 0f, 0f
        )
    }

    private fun updateCrossfade(sec: Int) {
        val c = sec.coerceIn(0, 12)
        _state.update { it.copy(crossfadeSec = c) }
        dsp?.setCrossfadeSec(c)
    }

    private fun startSleepTimer(minutes: Int) {
        sleepEndAt = if (minutes > 0) System.currentTimeMillis() + minutes * 60_000L else 0L
        _state.update { it.copy(sleepMinutesLeft = minutes) }
    }

    private fun runExport(ctx: Context, startMs: Long, endMs: Long, title: String) {
        val st = _state.value
        val song = st.currentSong ?: return
        val m = st.activeMode
        _state.update { it.copy(exportProgress = 5, exportStatus = "Rendering studio audio...") }
        Thread {
            try {
                val res = AudioExporter.exportClip(
                    ctx, song.path, startMs, endMs, title,
                    m.speed, m.reverbAmt, m.reverbSec, m.bassDb, m.trebleDb,
                    m.lowpassHz, m.highpassHz, m.echoAmt, m.spinHz, m.makeupGainDb, m.is16D,
                    st.eqBands.toFloatArray(), 0f, 0f
                ) { pct ->
                    _state.update { it.copy(exportProgress = pct, exportStatus = "Exporting $pct%...") }
                }
                _state.update {
                    it.copy(exportProgress = 100, exportStatus = "Saved to ${res.relativePath} (Alight Motion ready!)")
                }
            } catch (e: Exception) {
                _state.update { it.copy(exportProgress = -1, exportStatus = "Export error: ${e.message}") }
            }
        }.start()
    }
}
