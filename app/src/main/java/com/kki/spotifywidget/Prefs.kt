package com.kki.spotifywidget

import android.content.Context

object Prefs {
    private const val FILE = "settings"
    private const val KEY_AUTO_PAUSE = "auto_pause_on_other_media"

    /** 다른 앱에서 미디어가 재생되기 시작하면 Spotify를 자동으로 일시정지할지. 기본값: 켬 */
    fun autoPause(ctx: Context): Boolean =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(KEY_AUTO_PAUSE, true)

    fun setAutoPause(ctx: Context, on: Boolean) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean(KEY_AUTO_PAUSE, on).apply()
    }
}
