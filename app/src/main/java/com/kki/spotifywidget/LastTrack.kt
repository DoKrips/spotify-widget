package com.kki.spotifywidget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

/** 마지막으로 재생한 곡 정보. Spotify가 꺼져 있을 때 위젯에 '이어 듣기'로 보여 준다. */
object LastTrack {
    private const val FILE = "last_track"
    private const val ART = "last_art.png"
    private var savedKey: String? = null

    class Info(val title: String, val artist: String, val art: Bitmap?)

    fun save(ctx: Context, title: String, artist: String, art: Bitmap?) {
        val key = "$title\u0000$artist"
        if (key == savedKey) return
        savedKey = key
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString("title", title).putString("artist", artist).apply()
        val f = File(ctx.filesDir, ART)
        runCatching {
            if (art != null) f.outputStream().use { art.compress(Bitmap.CompressFormat.PNG, 100, it) } else f.delete()
        }
        cached = Info(title, artist, art)
    }

    private var cached: Info? = null

    fun load(ctx: Context): Info? {
        cached?.let { return it }
        val p = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val title = p.getString("title", null) ?: return null
        val art = runCatching { BitmapFactory.decodeFile(File(ctx.filesDir, ART).path) }.getOrNull()
        return Info(title, p.getString("artist", "") ?: "", art).also {
            cached = it
            savedKey = "$title\u0000${it.artist}"
        }
    }
}
