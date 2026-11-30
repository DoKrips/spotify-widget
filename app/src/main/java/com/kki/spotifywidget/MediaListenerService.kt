package com.kki.spotifywidget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.service.notification.NotificationListenerService

/**
 * 알림 접근 권한을 받으면 시스템이 이 서비스를 계속 살려 둔다.
 * - Spotify 세션 변화를 감지해서 위젯을 즉시 갱신한다.
 * - 다른 앱(YouTube 등)의 세션이 '재생'으로 바뀌는 순간 Spotify를 일시정지한다.
 * - 재생 중이고 화면이 켜져 있을 때만 진행 바를 주기적으로 갱신한다.
 * - 슬립 타이머 '현재 곡 끝나면' 모드에서 곡/위치가 바뀌면 끝나는 시각을 다시 맞춘다.
 */
class MediaListenerService : NotificationListenerService() {

    private val handler = Handler(Looper.getMainLooper())
    private var msm: MediaSessionManager? = null
    private var spotify: MediaController? = null

    /** Spotify가 아닌 다른 앱들의 세션과 마지막으로 본 재생 상태 */
    private class Watched(val controller: MediaController, val callback: MediaController.Callback, var lastState: Int)
    private val others = HashMap<MediaSession.Token, Watched>()

    private val refresh = Runnable {
        PlayerWidgetProvider.updateAll(this)
        scheduleTick()
    }

    private fun scheduleRefresh() {
        // 짧은 시간에 콜백이 몰려 와도 한 번만 그리도록 묶는다.
        handler.removeCallbacks(refresh)
        handler.postDelayed(refresh, 150)
    }

    // ---- 진행 바 주기 갱신 ----
    private val tick = Runnable { refresh.run() }

    private fun scheduleTick() {
        handler.removeCallbacks(tick)
        val interactive = getSystemService(PowerManager::class.java).isInteractive
        if (interactive && SpotifyMedia.isPlaying(spotify) && WidgetRenderer.hasWidgets(this)) {
            handler.postDelayed(tick, TICK_MS)
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_ON) scheduleRefresh() else handler.removeCallbacks(tick)
        }
    }
    private var screenReceiverRegistered = false

    private val spotifyCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            onTrackOrPositionChanged(trackChanged = true)
            scheduleRefresh()
        }
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            onTrackOrPositionChanged(trackChanged = false)
            scheduleRefresh()
        }
        override fun onSessionDestroyed() {
            attachSpotify(null)
            scheduleRefresh()
        }
    }

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        sync(list.orEmpty(), initial = false)
    }

    private var lastMediaId: String? = null

    private fun onTrackOrPositionChanged(trackChanged: Boolean) {
        if (!SleepTimer.isActive(this) || !SleepTimer.isEndOfTrack(this)) return
        val id = spotify?.metadata?.let {
            it.getString(MediaMetadata.METADATA_KEY_MEDIA_ID) ?: it.getString(MediaMetadata.METADATA_KEY_TITLE)
        }
        if (trackChanged && id != lastMediaId && lastMediaId != null && SleepTimer.remainingMs(this) < 3_000) {
            // 알람이 조금 늦어 다음 곡으로 넘어갔다면 바로 멈춘다
            lastMediaId = id
            SpotifyMedia.pause(this)
            SleepTimer.cancel(this)
            return
        }
        lastMediaId = id
        SleepTimer.recalcEndOfTrack(this)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        if (!screenReceiverRegistered) {
            val f = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(screenReceiver, f, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(screenReceiver, f)
            }
            screenReceiverRegistered = true
        }
        val m = getSystemService(MediaSessionManager::class.java)
        msm = m
        try {
            val comp = SpotifyMedia.listenerComponent(this)
            m.addOnActiveSessionsChangedListener(sessionsListener, comp, handler)
            sync(m.getActiveSessions(comp), initial = true)
        } catch (_: SecurityException) {
        }
        scheduleRefresh()
    }

    override fun onListenerDisconnected() {
        if (screenReceiverRegistered) {
            unregisterReceiver(screenReceiver)
            screenReceiverRegistered = false
        }
        handler.removeCallbacks(tick)
        msm?.removeOnActiveSessionsChangedListener(sessionsListener)
        attachSpotify(null)
        others.values.forEach { it.controller.unregisterCallback(it.callback) }
        others.clear()
        scheduleRefresh()
        super.onListenerDisconnected()
    }

    private fun sync(list: List<MediaController>, initial: Boolean) {
        attachSpotify(list.firstOrNull { it.packageName == SpotifyMedia.SPOTIFY_PACKAGE })

        val current = list.filter {
            it.packageName != SpotifyMedia.SPOTIFY_PACKAGE && it.packageName != packageName
        }
        val tokens = current.mapTo(HashSet()) { it.sessionToken }

        // 사라진 세션 정리
        others.keys.filter { it !in tokens }.forEach { token ->
            others.remove(token)?.let { it.controller.unregisterCallback(it.callback) }
        }

        // 새로 나타난 세션 등록
        for (c in current) {
            val token = c.sessionToken
            if (token in others) continue
            val callback = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) = onOtherState(token, state)
                override fun onSessionDestroyed() {
                    others.remove(token)?.let { it.controller.unregisterCallback(it.callback) }
                }
            }
            val state = c.playbackState?.state ?: PlaybackState.STATE_NONE
            c.registerCallback(callback, handler)
            others[token] = Watched(c, callback, state)
            // 세션이 생기자마자 재생 중이면(앱을 막 열고 바로 재생) 그것도 '재생 시작'으로 본다.
            // 서비스가 처음 연결될 때 이미 재생 중이던 건 건드리지 않는다.
            if (!initial && state == PlaybackState.STATE_PLAYING) pauseSpotifyFor(c)
        }
        scheduleRefresh()
    }

    private fun onOtherState(token: MediaSession.Token, state: PlaybackState?) {
        val w = others[token] ?: return
        val new = state?.state ?: PlaybackState.STATE_NONE
        val prev = w.lastState
        w.lastState = new
        // '재생 중이 아님 → 재생 중'으로 바뀌는 순간만 반응한다.
        // (사용자가 Spotify를 다시 틀었을 때 이미 재생 중인 다른 앱 때문에 또 멈추는 일이 없도록)
        if (new == PlaybackState.STATE_PLAYING && prev != PlaybackState.STATE_PLAYING) {
            pauseSpotifyFor(w.controller)
        }
    }

    private fun pauseSpotifyFor(other: MediaController) {
        if (!Prefs.autoPause(this)) return
        // 다른 기기로 캐스팅 중인 재생은 이 폰의 소리와 겹치지 않으니 무시
        if (other.playbackInfo?.playbackType != MediaController.PlaybackInfo.PLAYBACK_TYPE_LOCAL) return
        val sp = spotify ?: return
        if (sp.playbackState?.state == PlaybackState.STATE_PLAYING) {
            sp.transportControls.pause()
        }
    }

    private fun attachSpotify(c: MediaController?) {
        if (c?.sessionToken == spotify?.sessionToken) return
        spotify?.unregisterCallback(spotifyCallback)
        spotify = c
        c?.registerCallback(spotifyCallback, handler)
    }

    companion object {
        private const val TICK_MS = 5_000L
    }
}
