package com.kki.spotifywidget

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Shader
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent

/** Spotify 미디어 세션을 찾고 제어하는 도우미. */
object SpotifyMedia {
    const val SPOTIFY_PACKAGE = "com.spotify.music"
    const val DEFAULT_BG = 0xFF1E1F26.toInt()

    fun listenerComponent(ctx: Context) = ComponentName(ctx, MediaListenerService::class.java)

    /** 알림 접근 권한(미디어 세션 읽기에 필요)이 허용됐는지 확인. */
    fun hasAccess(ctx: Context): Boolean {
        val enabled = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners")
            ?: return false
        val me = listenerComponent(ctx)
        return enabled.split(":").any { ComponentName.unflattenFromString(it) == me }
    }

    /** 현재 활성화된 Spotify 미디어 세션 컨트롤러. 없거나 권한이 없으면 null. */
    fun controller(ctx: Context): MediaController? {
        if (!hasAccess(ctx)) return null
        return try {
            val msm = ctx.getSystemService(MediaSessionManager::class.java)
            msm.getActiveSessions(listenerComponent(ctx)).firstOrNull { it.packageName == SPOTIFY_PACKAGE }
        } catch (e: SecurityException) {
            null
        }
    }

    fun isPlaying(c: MediaController?): Boolean {
        val s = c?.playbackState?.state
        return s == PlaybackState.STATE_PLAYING || s == PlaybackState.STATE_BUFFERING
    }

    fun isInstalled(ctx: Context): Boolean =
        ctx.packageManager.getLaunchIntentForPackage(SPOTIFY_PACKAGE) != null

    fun launchIntent(ctx: Context): Intent? =
        ctx.packageManager.getLaunchIntentForPackage(SPOTIFY_PACKAGE)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** 세션이 없을 때(Spotify가 백그라운드에서 쉬는 중) 미디어 버튼을 Spotify로 직접 보낸다. */
    fun sendMediaKey(ctx: Context, keyCode: Int) {
        val now = SystemClock.uptimeMillis()
        for (action in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            val intent = Intent(Intent.ACTION_MEDIA_BUTTON)
                .setPackage(SPOTIFY_PACKAGE)
                .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(now, now, action, keyCode, 0))
            ctx.sendBroadcast(intent)
        }
    }

    fun pause(ctx: Context) {
        val c = controller(ctx)
        if (c != null) c.transportControls.pause() else sendMediaKey(ctx, KeyEvent.KEYCODE_MEDIA_PAUSE)
    }

    // ---------- 재생 위치 ----------

    fun durationMs(meta: MediaMetadata?): Long =
        meta?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0 } ?: 0L

    /** 마지막 보고 시점 이후 흐른 시간까지 더한 현재 재생 위치(ms). */
    fun positionMs(state: PlaybackState?): Long {
        if (state == null) return 0L
        var pos = state.position
        if (state.state == PlaybackState.STATE_PLAYING && state.lastPositionUpdateTime > 0) {
            val elapsed = SystemClock.elapsedRealtime() - state.lastPositionUpdateTime
            pos += (elapsed * state.playbackSpeed).toLong()
        }
        return pos.coerceAtLeast(0L)
    }

    // ---------- 셔플 / 반복 (Spotify가 세션에 올려 주는 커스텀 액션) ----------

    enum class Toggle(val keywords: List<String>) {
        SHUFFLE(listOf("shuffle", "셔플", "랜덤")),
        REPEAT(listOf("repeat", "반복")),
    }

    fun findAction(c: MediaController?, kind: Toggle): PlaybackState.CustomAction? =
        c?.playbackState?.customActions?.firstOrNull { a ->
            kind.keywords.any { k -> a.action.contains(k, true) || a.name.toString().contains(k, true) }
        }

    private val iconCache = HashMap<Int, Bitmap>()

    /** Spotify 앱 안의 아이콘을 꺼내 흰색 비트맵으로 만든다(켜짐/꺼짐 모양이 Spotify 아이콘 그대로 반영됨). */
    fun actionIcon(ctx: Context, a: PlaybackState.CustomAction): Bitmap? {
        iconCache[a.icon]?.let { return it }
        return try {
            val d = ctx.createPackageContext(SPOTIFY_PACKAGE, 0).getDrawable(a.icon) ?: return null
            val size = (48 * ctx.resources.displayMetrics.density).toInt()
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            d.setBounds(0, 0, size, size)
            d.colorFilter = PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN)
            d.draw(Canvas(bmp))
            if (iconCache.size > 16) iconCache.clear()
            iconCache[a.icon] = bmp
            bmp
        } catch (e: Exception) {
            null
        }
    }

    // ---------- 바로가기 재생 ----------

    /** Spotify 세션이 살아 있으면 해당 URI를 바로 재생. 성공하면 true. */
    fun playUri(ctx: Context, uri: String): Boolean {
        if (!uri.startsWith("spotify:")) return false
        val c = controller(ctx) ?: return false
        val actions = c.playbackState?.actions ?: 0L
        when {
            actions and PlaybackState.ACTION_PLAY_FROM_URI != 0L ->
                c.transportControls.playFromUri(Uri.parse(uri), null)
            actions and PlaybackState.ACTION_PLAY_FROM_MEDIA_ID != 0L ->
                c.transportControls.playFromMediaId(uri, null)
            else -> return false
        }
        return true
    }

    fun viewIntent(ctx: Context, uri: String): Intent {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val withPkg = Intent(i).setPackage(SPOTIFY_PACKAGE)
        return if (withPkg.resolveActivity(ctx.packageManager) != null) withPkg else i
    }

    // ---------- 이미지 ----------

    fun albumArt(meta: MediaMetadata?): Bitmap? =
        meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)

    /** 위젯 전송 한도에 맞게 줄이고 모서리를 둥글게 깎는다. */
    fun roundedThumb(src: Bitmap, sizePx: Int, radiusPx: Float): Bitmap {
        val scaled = Bitmap.createScaledBitmap(src, sizePx, sizePx, true)
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        Canvas(out).drawRoundRect(RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat()), radiusPx, radiusPx, paint)
        return out
    }

    /** 앨범 아트 평균색을 어둡게 눌러 위젯 배경색으로 쓴다(흰 글씨가 잘 보이도록). */
    fun backgroundColorFrom(art: Bitmap?): Int {
        if (art == null) return DEFAULT_BG
        val px = Bitmap.createScaledBitmap(art, 1, 1, true).getPixel(0, 0)
        val hsv = FloatArray(3)
        Color.colorToHSV(px, hsv)
        hsv[1] = (hsv[1] * 0.9f).coerceAtMost(0.75f)
        hsv[2] = hsv[2].coerceIn(0.18f, 0.32f)
        return Color.HSVToColor(hsv)
    }
}
