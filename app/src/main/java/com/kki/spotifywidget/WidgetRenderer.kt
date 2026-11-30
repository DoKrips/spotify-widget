package com.kki.spotifywidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import android.annotation.TargetApi
import kotlin.math.roundToInt

/** 일반 위젯과 소형 위젯이 함께 쓰는 그리기 로직 */
object WidgetRenderer {

    enum class Kind { MAIN, MINI }

    private const val MAX_ART_DP = 140f
    private const val MAX_ART_PX = 360
    private const val TALL_MIN_HEIGHT_DP = 140f

    // ---------------- 상태 스냅샷 ----------------

    class Snapshot(
        val mode: Mode,
        val title: String,
        val artist: String,
        val playing: Boolean,
        val art: Bitmap?,
        val bgColor: Int,
        val durationMs: Long,
        val positionMs: Long,
        val shuffleIcon: Bitmap?,
        val shuffleName: String?,
        val repeatIcon: Bitmap?,
        val repeatName: String?,
        val timerRemainingMs: Long,
        val shortcuts: List<Shortcut>,
        val theme: Prefs.Theme,
        val opacity: Int,
    ) {
        enum class Mode { NEED_ACCESS, IDLE, RESUME, PLAYING }
    }

    private var lastArtSource: Bitmap? = null
    private var lastArtThumb: Bitmap? = null
    private var lastArtColor: Int = SpotifyMedia.DEFAULT_BG

    /** 같은 앨범 아트로 다시 그릴 때는 썸네일을 새로 만들지 않는다(진행 바 갱신이 잦아서). */
    private fun thumb(ctx: Context, raw: Bitmap?): Pair<Bitmap?, Int> {
        if (raw == null) return null to SpotifyMedia.DEFAULT_BG
        if (raw !== lastArtSource || lastArtThumb == null) {
            val px = (MAX_ART_DP * ctx.resources.displayMetrics.density).roundToInt().coerceAtMost(MAX_ART_PX)
            lastArtThumb = SpotifyMedia.roundedThumb(raw, px, px * 0.12f)
            lastArtColor = SpotifyMedia.backgroundColorFrom(raw)
            lastArtSource = raw
        }
        return lastArtThumb to lastArtColor
    }

    fun snapshot(ctx: Context): Snapshot {
        val theme = Prefs.theme(ctx)
        val opacity = Prefs.opacity(ctx)
        val timer = SleepTimer.remainingMs(ctx)
        val shortcuts = Shortcuts.load(ctx)

        fun simple(mode: Snapshot.Mode, title: String, sub: String, art: Bitmap? = null, bg: Int = SpotifyMedia.DEFAULT_BG) =
            Snapshot(mode, title, sub, false, art, bg, 0, 0, null, null, null, null, timer, shortcuts, theme, opacity)

        if (!SpotifyMedia.hasAccess(ctx)) {
            return simple(Snapshot.Mode.NEED_ACCESS, ctx.getString(R.string.widget_need_access), ctx.getString(R.string.widget_tap_to_setup))
        }
        val c = SpotifyMedia.controller(ctx)
        val meta = c?.metadata
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
        if (c == null || title.isNullOrBlank()) {
            val last = LastTrack.load(ctx)
                ?: return simple(Snapshot.Mode.IDLE, ctx.getString(R.string.widget_idle_title), ctx.getString(R.string.widget_idle_sub))
            val (t, color) = thumb(ctx, last.art)
            val sub = ctx.getString(R.string.widget_resume) + if (last.artist.isNotBlank()) " · ${last.artist}" else ""
            return simple(Snapshot.Mode.RESUME, last.title, sub, t, color)
        }

        val artist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: ""
        val (art, color) = thumb(ctx, SpotifyMedia.albumArt(meta))
        LastTrack.save(ctx, title, artist, art)

        val shuffle = SpotifyMedia.findAction(c, SpotifyMedia.Toggle.SHUFFLE)
        val repeat = SpotifyMedia.findAction(c, SpotifyMedia.Toggle.REPEAT)
        return Snapshot(
            Snapshot.Mode.PLAYING, title, artist, SpotifyMedia.isPlaying(c), art, color,
            SpotifyMedia.durationMs(meta), SpotifyMedia.positionMs(c.playbackState),
            shuffle?.let { SpotifyMedia.actionIcon(ctx, it) }, shuffle?.name?.toString(),
            repeat?.let { SpotifyMedia.actionIcon(ctx, it) }, repeat?.name?.toString(),
            timer, shortcuts, theme, opacity,
        )
    }

    // ---------------- 갱신 ----------------

    fun updateAll(ctx: Context) {
        val mgr = AppWidgetManager.getInstance(ctx)
        val main = mgr.getAppWidgetIds(ComponentName(ctx, PlayerWidgetProvider::class.java))
        val mini = mgr.getAppWidgetIds(ComponentName(ctx, MiniWidgetProvider::class.java))
        if (main.isEmpty() && mini.isEmpty()) return
        val snap = snapshot(ctx)
        for (id in main) mgr.updateAppWidget(id, build(ctx, Kind.MAIN, mgr.getAppWidgetOptions(id), snap))
        for (id in mini) mgr.updateAppWidget(id, build(ctx, Kind.MINI, mgr.getAppWidgetOptions(id), snap))
    }

    fun hasWidgets(ctx: Context): Boolean {
        val mgr = AppWidgetManager.getInstance(ctx)
        return mgr.getAppWidgetIds(ComponentName(ctx, PlayerWidgetProvider::class.java)).isNotEmpty() ||
            mgr.getAppWidgetIds(ComponentName(ctx, MiniWidgetProvider::class.java)).isNotEmpty()
    }

    /**
     * Android 12+ : 런처가 알려 준 위젯 크기마다 레이아웃을 만들어 넘기면 런처가 맞는 것을 고른다.
     * Android 11- : 크기 정보로 레이아웃(1줄/2줄)만 고르고 세부 크기는 XML 기본값을 쓴다.
     */
    fun build(ctx: Context, kind: Kind, options: Bundle?, snap: Snapshot): RemoteViews {
        val sizes = widgetSizes(options)
        if (sizes.isEmpty()) return buildOne(ctx, kind, null, snap)
        if (sizes.size == 1 || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return buildOne(ctx, kind, sizes[0], snap)
        }
        return RemoteViews(sizes.associateWith { buildOne(ctx, kind, it, snap) })
    }

    private fun widgetSizes(options: Bundle?): List<SizeF> {
        if (options == null) return emptyList()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            @Suppress("DEPRECATION")
            val list = options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
            if (!list.isNullOrEmpty()) return list.distinct()
        }
        // 크기 목록이 없으면 세로 화면 기준(가로=최소폭, 세로=최대높이)으로 추정
        val w = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        val h = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
        return if (w > 0 && h > 0) listOf(SizeF(w.toFloat(), h.toFloat())) else emptyList()
    }

    // ---------------- 레이아웃 1개 그리기 ----------------

    private enum class Shape { ROW, TALL, MINI }

    private fun buildOne(ctx: Context, kind: Kind, size: SizeF?, snap: Snapshot): RemoteViews {
        val w = size?.width ?: 0f
        val h = size?.height ?: 0f
        val shape = when {
            kind == Kind.MINI -> Shape.MINI
            h >= TALL_MIN_HEIGHT_DP -> Shape.TALL
            else -> Shape.ROW
        }
        val layout = when (shape) {
            Shape.ROW -> R.layout.widget_player
            Shape.TALL -> R.layout.widget_player_tall
            Shape.MINI -> R.layout.widget_mini
        }
        val v = RemoteViews(ctx.packageName, layout)
        val has = Has(shape)

        // ---- 내용 ----
        if (has.text) {
            v.setTextViewText(R.id.title, snap.title)
            v.setTextViewText(R.id.artist, snap.artist)
            v.setViewVisibility(R.id.artist, if (snap.artist.isBlank()) View.GONE else View.VISIBLE)
        }
        if (snap.art != null) v.setImageViewBitmap(R.id.art, snap.art)
        else v.setImageViewResource(R.id.art, R.drawable.art_placeholder)

        v.setImageViewResource(R.id.btn_play, if (snap.playing) R.drawable.ic_pause else R.drawable.ic_play)
        v.setContentDescription(R.id.btn_play, ctx.getString(if (snap.playing) R.string.cd_pause else R.string.cd_play))

        // 진행 바: 1줄 위젯은 높이가 충분할 때만
        val showProgress = has.text && snap.mode == Snapshot.Mode.PLAYING && snap.durationMs > 0 &&
            (shape == Shape.TALL || size == null || h >= 72f)
        if (has.text) v.setViewVisibility(R.id.progress_row, if (showProgress) View.VISIBLE else View.GONE)
        if (showProgress) {
            val ratio = (snap.positionMs.toDouble() / snap.durationMs).coerceIn(0.0, 1.0)
            v.setProgressBar(R.id.progress, 1000, (ratio * 1000).toInt(), false)
            v.setChronometer(R.id.elapsed, SystemClock.elapsedRealtime() - snap.positionMs, null, snap.playing)
            val dur = formatTime(snap.durationMs)
            v.setTextViewText(R.id.duration, if (shape == Shape.ROW) " / $dur" else dur)
        }

        // 슬립 타이머 남은 시간
        if (has.text) {
            val timerVisible = snap.timerRemainingMs > 0 && (shape == Shape.TALL || showProgress)
            v.setViewVisibility(R.id.timer, if (timerVisible) View.VISIBLE else View.GONE)
            if (timerVisible) {
                v.setChronometerCountDown(R.id.timer, true)
                v.setChronometer(R.id.timer, SystemClock.elapsedRealtime() + snap.timerRemainingMs, "⏾ %s", true)
            }
        }

        // 셔플/반복: 2줄 위젯은 항상, 1줄 위젯은 제목 자리를 지키고도 버튼이 충분히 클 때만
        val rowDims = if (shape == Shape.ROW && size != null) RowDims(w, h, snap.shuffleIcon != null || snap.repeatIcon != null) else null
        if (has.toggles) {
            val roomy = shape == Shape.TALL || (rowDims?.toggles ?: false)
            val hidden = if (shape == Shape.TALL) View.INVISIBLE else View.GONE
            bindToggle(ctx, v, R.id.btn_shuffle, snap.shuffleIcon, snap.shuffleName, roomy, hidden, SpotifyMedia.Toggle.SHUFFLE)
            bindToggle(ctx, v, R.id.btn_repeat, snap.repeatIcon, snap.repeatName, roomy, hidden, SpotifyMedia.Toggle.REPEAT)
        }

        // 바로가기 칩: 2줄 위젯에서 재생 중이 아닐 때
        if (shape == Shape.TALL) {
            val showChips = snap.mode != Snapshot.Mode.PLAYING && snap.mode != Snapshot.Mode.NEED_ACCESS &&
                snap.shortcuts.isNotEmpty()
            v.setViewVisibility(R.id.chips_row, if (showChips) View.VISIBLE else View.GONE)
            val chipIds = intArrayOf(R.id.chip1, R.id.chip2, R.id.chip3)
            chipIds.forEachIndexed { i, id ->
                val s = snap.shortcuts.getOrNull(i)
                v.setViewVisibility(id, if (showChips && s != null) View.VISIBLE else View.GONE)
                if (s != null) {
                    v.setTextViewText(id, s.name)
                    v.setOnClickPendingIntent(id, activity(ctx, ShortcutLaunchActivity.intent(ctx, s.uri), 100 + i))
                }
            }
        }

        // ---- 클릭 ----
        v.setOnClickPendingIntent(R.id.btn_play, control(ctx, PlayerWidgetProvider.ACTION_PLAY_PAUSE, 2))
        v.setOnClickPendingIntent(R.id.btn_prev, control(ctx, PlayerWidgetProvider.ACTION_PREV, 1))
        v.setOnClickPendingIntent(R.id.btn_next, control(ctx, PlayerWidgetProvider.ACTION_NEXT, 3))

        val menu = activity(ctx, Intent(ctx, MenuActivity::class.java), 20)
        if (has.menu) v.setOnClickPendingIntent(R.id.btn_menu, menu)

        if (snap.mode == Snapshot.Mode.NEED_ACCESS) {
            val setup = activity(ctx, Intent(ctx, MainActivity::class.java), 10)
            v.setOnClickPendingIntent(R.id.root, setup)
            v.setOnClickPendingIntent(R.id.art, setup)
        } else {
            SpotifyMedia.launchIntent(ctx)?.let { v.setOnClickPendingIntent(R.id.art, activity(ctx, it, 12)) }
            if (has.text) {
                // 1줄 위젯: 제목 = 메뉴(⋮ 버튼 자리를 아껴 버튼을 키움) / 2줄 위젯: 제목 = Spotify 열기
                val textClick = if (shape == Shape.ROW) menu else SpotifyMedia.launchIntent(ctx)?.let { activity(ctx, it, 13) }
                textClick?.let { v.setOnClickPendingIntent(R.id.text_block, it) }
            }
        }

        // ---- 크기 / 색 ----
        if (size != null) applyDims(ctx, v, shape, w, h, rowDims)
        applyTheme(ctx, v, snap, has)
        if (shape == Shape.MINI) {
            val showSide = size == null || w >= 140f
            v.setViewVisibility(R.id.btn_prev, if (showSide) View.VISIBLE else View.GONE)
            v.setViewVisibility(R.id.btn_next, if (showSide) View.VISIBLE else View.GONE)
        }
        return v
    }

    /** 레이아웃마다 있는 뷰 */
    private class Has(shape: Shape) {
        val text = shape != Shape.MINI
        val toggles = shape != Shape.MINI
        val menu = shape == Shape.TALL
        val chips = shape == Shape.TALL
    }

    /**
     * 1줄 위젯 크기 계산.
     * 제목 자리(폭의 30%, 70~90dp)를 먼저 확보하고, 남는 폭으로 버튼 크기를 정한다.
     * 셔플/반복은 넣어도 재생 버튼이 거의 줄지 않을 만큼 넓을 때만 넣는다.
     */
    private class RowDims(w: Float, h: Float, togglesAvailable: Boolean) {
        val pad = (h * 0.12f).coerceIn(8f, 16f)
        private val avail = h - pad * 2
        val art = minOf(avail, w * 0.2f).coerceIn(36f, MAX_ART_DP)
        val gap = (art * 0.18f).coerceIn(8f, 16f)
        val toggles: Boolean
        val play: Float
        val side: Float
        val titleSp = (h * 0.17f).coerceIn(13f, 20f)

        init {
            val maxPlay = (avail * 0.72f).coerceIn(32f, 80f)
            val textMin = (w * 0.3f).coerceIn(70f, TEXT_MAX_MIN)
            val budget = w - pad * 2 - art - gap - 8f - textMin // 8 = 여백
            fun fit(sides: Int) = minOf(maxPlay, budget / (1f + SIDE_RATIO * sides))
            val withToggles = fit(4)
            // 셔플/반복 때문에 재생 버튼이 눈에 띄게 작아지면 넣지 않는다
            toggles = togglesAvailable && withToggles >= maxPlay * 0.9f
            play = (if (toggles) withToggles else fit(2)).coerceAtLeast(28f)
            side = play * SIDE_RATIO
        }

        companion object {
            const val TEXT_MAX_MIN = 90f
            const val SIDE_RATIO = 0.82f
        }
    }

    private fun bindToggle(
        ctx: Context, v: RemoteViews, id: Int, icon: Bitmap?, name: String?, roomy: Boolean, hidden: Int,
        kind: SpotifyMedia.Toggle,
    ) {
        if (icon == null || !roomy) {
            v.setViewVisibility(id, hidden)
            return
        }
        v.setViewVisibility(id, View.VISIBLE)
        v.setImageViewBitmap(id, icon)
        name?.let { v.setContentDescription(id, it) }
        val req = if (kind == SpotifyMedia.Toggle.SHUFFLE) 4 else 5
        val i = Intent(ctx, PlayerWidgetProvider::class.java)
            .setAction(PlayerWidgetProvider.ACTION_TOGGLE)
            .putExtra(PlayerWidgetProvider.EXTRA_TOGGLE, kind.name)
        v.setOnClickPendingIntent(id, PendingIntent.getBroadcast(ctx, req, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
    }

    // ---------------- 크기 ----------------

    private fun applyDims(ctx: Context, v: RemoteViews, shape: Shape, w: Float, h: Float, row: RowDims?) {
        val density = ctx.resources.displayMetrics.density
        fun px(dp: Float) = (dp * density).roundToInt()
        val modern = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

        when (shape) {
            Shape.ROW -> {
                val d = row ?: return
                v.setViewPadding(R.id.content, px(d.pad), px(d.pad), px(d.pad), px(d.pad))
                textSizes(v, d.titleSp, timeSp = (d.titleSp * 0.72f).coerceIn(10f, 13f))
                buttons(v, d.play, d.side, ::px)
                if (modern) {
                    square(v, R.id.art, d.art)
                    v.setViewLayoutMargin(R.id.text_block, RemoteViews.MARGIN_START, d.gap, TypedValue.COMPLEX_UNIT_DIP)
                }
            }
            Shape.TALL -> {
                val pad = (h * 0.07f).coerceIn(10f, 18f)
                val play = (h * 0.24f).coerceIn(40f, 76f)
                val side = play * 0.74f
                // 아트 줄 + 진행 바(또는 바로가기) 약 32dp + 버튼 줄이 세로로 다 들어가도록
                val artRoom = h - pad * 2 - 32f - play - 12f
                val art = minOf(h * 0.36f, w * 0.3f, artRoom).coerceIn(32f, 120f)
                val titleSp = (h * 0.075f).coerceIn(14f, 22f)
                v.setViewPadding(R.id.content, px(pad), px(pad), px(pad), px(pad))
                textSizes(v, titleSp, timeSp = (titleSp * 0.66f).coerceIn(11f, 14f))
                buttons(v, play, side, ::px)
                if (modern) square(v, R.id.art, art)
            }
            Shape.MINI -> {
                val pad = (minOf(w, h) * 0.08f).coerceIn(4f, 10f)
                val art = (minOf(h, w) - pad * 2).coerceIn(32f, MAX_ART_DP)
                val play = (art * 0.5f).coerceIn(24f, 64f)
                // 2×1에서 이전/다음 버튼이 위젯 폭을 넘지 않게
                val side = minOf(art * 0.55f, (w - pad * 2 - art) / 2f - 2f).coerceIn(24f, 56f)
                v.setViewPadding(R.id.content, px(pad), px(pad), px(pad), px(pad))
                buttons(v, play, side, ::px)
                if (modern) square(v, R.id.art, art)
            }
        }
    }

    private fun textSizes(v: RemoteViews, titleSp: Float, timeSp: Float) {
        val sp = TypedValue.COMPLEX_UNIT_SP
        v.setTextViewTextSize(R.id.title, sp, titleSp)
        v.setTextViewTextSize(R.id.artist, sp, titleSp * 0.86f)
        v.setTextViewTextSize(R.id.elapsed, sp, timeSp)
        v.setTextViewTextSize(R.id.duration, sp, timeSp)
        v.setTextViewTextSize(R.id.timer, sp, timeSp)
    }

    private fun buttons(v: RemoteViews, play: Float, side: Float, px: (Float) -> Int) {
        // 아이콘이 버튼 안에서 적당한 비율을 유지하도록 안쪽 여백도 버튼 크기에 비례
        val pp = px(play * 0.25f)
        v.setViewPadding(R.id.btn_play, pp, pp, pp, pp)
        val sp = px(side * 0.2f)
        for (id in intArrayOf(R.id.btn_prev, R.id.btn_next, R.id.btn_shuffle, R.id.btn_repeat)) {
            v.setViewPadding(id, sp, sp, sp, sp)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            square(v, R.id.btn_play, play)
            for (id in intArrayOf(R.id.btn_prev, R.id.btn_next, R.id.btn_shuffle, R.id.btn_repeat)) square(v, id, side)
        }
    }

    @TargetApi(Build.VERSION_CODES.S)
    private fun square(v: RemoteViews, id: Int, dp: Float) {
        v.setViewLayoutWidth(id, dp, TypedValue.COMPLEX_UNIT_DIP)
        v.setViewLayoutHeight(id, dp, TypedValue.COMPLEX_UNIT_DIP)
    }

    // ---------------- 색 ----------------

    private fun applyTheme(ctx: Context, v: RemoteViews, snap: Snapshot, has: Has) {
        v.setInt(R.id.bg, "setImageAlpha", (snap.opacity * 255 / 100))
        when (snap.theme) {
            Prefs.Theme.ALBUM -> v.setInt(R.id.bg, "setColorFilter", snap.bgColor)
            Prefs.Theme.DARK -> v.setInt(R.id.bg, "setColorFilter", SpotifyMedia.DEFAULT_BG)
            Prefs.Theme.YOU -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) applyMaterialYou(v, has)
        }
    }

    @TargetApi(Build.VERSION_CODES.S)
    private fun applyMaterialYou(v: RemoteViews, has: Has) {
        // 색 '값'이 아니라 리소스 id를 넘기므로 배경화면·다크모드가 바뀌면 런처가 알아서 새 색으로 그린다.
        v.setColorStateList(R.id.bg, "setImageTintList", R.color.you_bg)
        v.setColorStateList(R.id.btn_play, "setBackgroundTintList", R.color.you_play_bg)
        v.setColorStateList(R.id.btn_play, "setImageTintList", R.color.you_play_icon)
        v.setColorStateList(R.id.btn_prev, "setImageTintList", R.color.you_icon)
        v.setColorStateList(R.id.btn_next, "setImageTintList", R.color.you_icon)
        if (has.toggles) {
            v.setColorStateList(R.id.btn_shuffle, "setImageTintList", R.color.you_icon)
            v.setColorStateList(R.id.btn_repeat, "setImageTintList", R.color.you_icon)
        }
        if (has.menu) v.setColorStateList(R.id.btn_menu, "setImageTintList", R.color.you_icon)
        if (has.text) {
            v.setColorStateList(R.id.title, "setTextColor", R.color.you_text)
            v.setColorStateList(R.id.artist, "setTextColor", R.color.you_text2)
            v.setColorStateList(R.id.elapsed, "setTextColor", R.color.you_text2)
            v.setColorStateList(R.id.duration, "setTextColor", R.color.you_text2)
            v.setColorStateList(R.id.timer, "setTextColor", R.color.you_text2)
            v.setColorStateList(R.id.progress, "setProgressTintList", R.color.you_accent)
            v.setColorStateList(R.id.progress, "setProgressBackgroundTintList", R.color.you_track)
        }
        if (has.chips) {
            for (id in intArrayOf(R.id.chip1, R.id.chip2, R.id.chip3)) {
                v.setColorStateList(id, "setTextColor", R.color.you_text)
                v.setColorStateList(id, "setBackgroundTintList", R.color.you_chip)
            }
        }
    }

    // ---------------- 도우미 ----------------

    private fun formatTime(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }

    private fun control(ctx: Context, action: String, req: Int): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, req, Intent(ctx, PlayerWidgetProvider::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun activity(ctx: Context, i: Intent, req: Int): PendingIntent =
        PendingIntent.getActivity(ctx, req, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
}
