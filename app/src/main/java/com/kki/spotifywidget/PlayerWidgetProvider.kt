package com.kki.spotifywidget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent

/** 일반 위젯. 모든 위젯의 버튼 클릭도 여기서 받는다. */
class PlayerWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = updateAll(ctx)

    /** 사용자가 위젯 크기를 바꾸면 호출된다. */
    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, newOptions: Bundle) =
        updateAll(ctx)

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        val action = intent.action ?: return
        val c = SpotifyMedia.controller(ctx)
        when (action) {
            ACTION_PLAY_PAUSE, ACTION_NEXT, ACTION_PREV -> {
                if (c != null) {
                    val t = c.transportControls
                    when (action) {
                        ACTION_PREV -> t.skipToPrevious()
                        ACTION_NEXT -> t.skipToNext()
                        else -> if (SpotifyMedia.isPlaying(c)) t.pause() else t.play()
                    }
                } else {
                    // 활성 세션이 없으면 Spotify에 미디어 키를 직접 보내 이어 재생을 시도한다.
                    val key = when (action) {
                        ACTION_PREV -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
                        ACTION_NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
                        else -> KeyEvent.KEYCODE_MEDIA_PLAY
                    }
                    SpotifyMedia.sendMediaKey(ctx, key)
                }
            }
            ACTION_TOGGLE -> {
                // 클릭 시점의 액션을 다시 찾는다(Spotify는 켜짐/꺼짐에 따라 액션 id를 바꾸기도 한다)
                val kind = runCatching { SpotifyMedia.Toggle.valueOf(intent.getStringExtra(EXTRA_TOGGLE) ?: "") }.getOrNull()
                    ?: return
                val a = SpotifyMedia.findAction(c, kind) ?: return
                c?.transportControls?.sendCustomAction(a, null)
            }
        }
    }

    companion object {
        const val ACTION_PLAY_PAUSE = "com.kki.spotifywidget.PLAY_PAUSE"
        const val ACTION_NEXT = "com.kki.spotifywidget.NEXT"
        const val ACTION_PREV = "com.kki.spotifywidget.PREV"
        const val ACTION_TOGGLE = "com.kki.spotifywidget.TOGGLE"
        const val EXTRA_TOGGLE = "toggle"

        fun updateAll(ctx: Context) = WidgetRenderer.updateAll(ctx)
    }
}
