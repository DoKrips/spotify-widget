package com.kki.spotifywidget

import android.content.Context
import android.content.SharedPreferences
import android.os.Build

object Prefs {
    private const val FILE = "settings"
    private const val KEY_AUTO_PAUSE = "auto_pause_on_other_media"
    private const val KEY_THEME = "theme"
    private const val KEY_OPACITY = "bg_opacity"

    enum class Theme { ALBUM, YOU, DARK }

    private fun sp(ctx: Context): SharedPreferences = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** 다른 앱에서 미디어가 재생되기 시작하면 Spotify를 자동으로 일시정지할지. 기본값: 켬 */
    fun autoPause(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_AUTO_PAUSE, true)
    fun setAutoPause(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean(KEY_AUTO_PAUSE, on).apply()

    val materialYouSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    fun theme(ctx: Context): Theme {
        val t = runCatching { Theme.valueOf(sp(ctx).getString(KEY_THEME, null) ?: "") }.getOrDefault(Theme.ALBUM)
        return if (t == Theme.YOU && !materialYouSupported) Theme.ALBUM else t
    }
    fun setTheme(ctx: Context, t: Theme) = sp(ctx).edit().putString(KEY_THEME, t.name).apply()

    /** 위젯 배경 불투명도(%) 0~100. 기본 100 */
    fun opacity(ctx: Context): Int = sp(ctx).getInt(KEY_OPACITY, 100).coerceIn(0, 100)
    fun setOpacity(ctx: Context, v: Int) = sp(ctx).edit().putInt(KEY_OPACITY, v.coerceIn(0, 100)).apply()
}
