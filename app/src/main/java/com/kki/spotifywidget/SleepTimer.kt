package com.kki.spotifywidget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * 슬립 타이머. 끝나는 시각(벽시계 ms)을 저장하고 AlarmManager로 깨워 Spotify를 멈춘다.
 * '현재 곡 끝나면' 모드는 곡이 바뀌거나 탐색할 때마다 끝나는 시각을 다시 계산한다.
 */
object SleepTimer {
    private const val FILE = "sleep_timer"
    private const val KEY_END = "end_at"
    private const val KEY_EOT = "end_of_track"

    fun endAt(ctx: Context): Long = sp(ctx).getLong(KEY_END, 0L)
    fun isEndOfTrack(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_EOT, false)

    /** 남은 시간(ms). 꺼져 있으면 0 */
    fun remainingMs(ctx: Context): Long {
        val end = endAt(ctx)
        if (end <= 0) return 0
        return (end - System.currentTimeMillis()).coerceAtLeast(0)
    }

    fun isActive(ctx: Context) = endAt(ctx) > 0

    fun startMinutes(ctx: Context, minutes: Int) {
        schedule(ctx, System.currentTimeMillis() + minutes * 60_000L, endOfTrack = false)
    }

    /** 현재 곡이 끝날 때 멈춤. 곡 길이를 모르면 false */
    fun startEndOfTrack(ctx: Context): Boolean {
        val remaining = currentTrackRemainingMs(ctx) ?: return false
        schedule(ctx, System.currentTimeMillis() + remaining, endOfTrack = true)
        return true
    }

    /** '곡 끝나면' 모드에서 곡/위치가 바뀌었을 때 다시 맞춘다. */
    fun recalcEndOfTrack(ctx: Context) {
        if (!isActive(ctx) || !isEndOfTrack(ctx)) return
        val remaining = currentTrackRemainingMs(ctx) ?: return
        schedule(ctx, System.currentTimeMillis() + remaining, endOfTrack = true)
    }

    private fun currentTrackRemainingMs(ctx: Context): Long? {
        val c = SpotifyMedia.controller(ctx) ?: return null
        val dur = SpotifyMedia.durationMs(c.metadata)
        if (dur <= 0) return null
        val speed = c.playbackState?.playbackSpeed?.takeIf { it > 0f } ?: 1f
        // 다음 곡이 잠깐 들리지 않도록 끝나기 직전에 멈춘다
        return (((dur - SpotifyMedia.positionMs(c.playbackState)) / speed).toLong() - 700).coerceAtLeast(500)
    }

    fun cancel(ctx: Context) {
        sp(ctx).edit().clear().apply()
        ctx.getSystemService(AlarmManager::class.java).cancel(pending(ctx))
        PlayerWidgetProvider.updateAll(ctx)
    }

    private fun schedule(ctx: Context, at: Long, endOfTrack: Boolean) {
        sp(ctx).edit().putLong(KEY_END, at).putBoolean(KEY_EOT, endOfTrack).apply()
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = pending(ctx)
        val exactOk = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        if (exactOk) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        PlayerWidgetProvider.updateAll(ctx)
    }

    private fun pending(ctx: Context): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, 0, Intent(ctx, SleepTimerReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun sp(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}

class SleepTimerReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (!SleepTimer.isActive(ctx)) return
        SpotifyMedia.pause(ctx)
        SleepTimer.cancel(ctx)
    }
}
