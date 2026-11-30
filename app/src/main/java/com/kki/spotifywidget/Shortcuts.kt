package com.kki.spotifywidget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 사용자가 저장한 Spotify 재생목록/앨범 바로가기 */
data class Shortcut(val name: String, val uri: String)

object Shortcuts {
    private const val FILE = "shortcuts"
    private const val KEY = "list"
    const val MAX = 8

    fun load(ctx: Context): List<Shortcut> {
        val raw = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getJSONObject(it).let { o -> Shortcut(o.getString("n"), o.getString("u")) } }
        }.getOrDefault(emptyList())
    }

    private fun save(ctx: Context, list: List<Shortcut>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("n", it.name).put("u", it.uri)) }
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }

    /** 같은 링크가 있으면 이름만 바꾸고, 새 항목은 맨 앞에 넣는다. */
    fun add(ctx: Context, s: Shortcut) {
        val list = load(ctx).filterNot { it.uri == s.uri }.toMutableList()
        list.add(0, s)
        save(ctx, list.take(MAX))
    }

    fun remove(ctx: Context, uri: String) = save(ctx, load(ctx).filterNot { it.uri == uri })

    fun move(ctx: Context, uri: String, delta: Int) {
        val list = load(ctx).toMutableList()
        val i = list.indexOfFirst { it.uri == uri }
        val j = i + delta
        if (i < 0 || j !in list.indices) return
        list.add(j, list.removeAt(i))
        save(ctx, list)
    }

    private val URI_RE = Regex("""spotify:(playlist|album|artist|track|show|episode|collection)(:[A-Za-z0-9]+)?""")
    private val WEB_RE = Regex("""open\.spotify\.com/(?:intl-[a-zA-Z-]+/)?(playlist|album|artist|track|show|episode)/([A-Za-z0-9]+)""")
    private val SHORT_RE = Regex("""https?://spotify\.link/[A-Za-z0-9]+""")

    /** 공유 텍스트나 링크에서 Spotify 주소를 뽑는다. spotify: URI로 바꿀 수 있으면 바꾼다. */
    fun parse(text: String?): String? {
        if (text.isNullOrBlank()) return null
        URI_RE.find(text)?.let { return it.value }
        WEB_RE.find(text)?.let { return "spotify:${it.groupValues[1]}:${it.groupValues[2]}" }
        SHORT_RE.find(text)?.let { return it.value } // 짧은 링크는 그대로 열기용으로 보관
        return null
    }

    /** 공유 텍스트에서 링크를 뺀 나머지를 기본 이름으로 */
    fun guessName(subject: String?, text: String?): String {
        subject?.trim()?.takeIf { it.isNotEmpty() }?.let { return it.take(40) }
        val stripped = text.orEmpty().replace(Regex("""https?://\S+"""), "").trim().trim('-', '·', ':').trim()
        return stripped.ifEmpty { "바로가기" }.take(40)
    }
}
