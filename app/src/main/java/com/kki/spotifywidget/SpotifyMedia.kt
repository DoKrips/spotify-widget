package com.kki.spotifywidget

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent

/** Spotify 미디어 세션을 찾고 제어하는 도우미. */
object SpotifyMedia {
    const val SPOTIFY_PACKAGE = "com.spotify.music"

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

    const val DEFAULT_BG = 0xFF1E1F26.toInt()
}
