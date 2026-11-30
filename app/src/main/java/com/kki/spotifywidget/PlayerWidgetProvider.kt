package com.kki.spotifywidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.util.TypedValue
import android.view.KeyEvent
import android.view.View
import android.widget.RemoteViews
import kotlin.math.roundToInt

class PlayerWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        updateAll(ctx)
    }

    /** 사용자가 위젯 크기를 바꾸면 호출된다. */
    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, newOptions: Bundle) {
        mgr.updateAppWidget(id, buildForWidget(ctx, newOptions, Snapshot.read(ctx)))
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        val action = intent.action ?: return
        if (action !in CONTROL_ACTIONS) return

        val c = SpotifyMedia.controller(ctx)
        if (c != null) {
            val t = c.transportControls
            when (action) {
                ACTION_PREV -> t.skipToPrevious()
                ACTION_NEXT -> t.skipToNext()
                ACTION_PLAY_PAUSE -> {
                    if (c.playbackState?.state == PlaybackState.STATE_PLAYING) t.pause() else t.play()
                }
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

    /** 위젯에 그릴 내용을 한 번만 읽어 둔 것. 크기별 레이아웃이 모두 같은 값을 쓴다. */
    private class Snapshot(
        val mode: Mode,
        val title: String,
        val artist: String,
        val playing: Boolean,
        val art: Bitmap?,
        val bgColor: Int,
    ) {
        enum class Mode { NEED_ACCESS, IDLE, PLAYING }

        companion object {
            fun read(ctx: Context): Snapshot {
                if (!SpotifyMedia.hasAccess(ctx)) {
                    return Snapshot(
                        Mode.NEED_ACCESS, ctx.getString(R.string.widget_need_access),
                        ctx.getString(R.string.widget_tap_to_setup), false, null, SpotifyMedia.DEFAULT_BG
                    )
                }
                val c = SpotifyMedia.controller(ctx)
                val meta = c?.metadata
                val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
                if (c == null || title.isNullOrBlank()) {
                    return Snapshot(
                        Mode.IDLE, ctx.getString(R.string.widget_idle_title),
                        ctx.getString(R.string.widget_idle_sub), false, null, SpotifyMedia.DEFAULT_BG
                    )
                }
                val artist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST)
                    ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                    ?: ""
                val state = c.playbackState?.state
                val playing = state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING
                val rawArt = SpotifyMedia.albumArt(meta)
                // 썸네일은 가장 큰 위젯 기준으로 한 번만 만든다(크기별 레이아웃이 같은 Bitmap을 공유).
                val d = ctx.resources.displayMetrics.density
                val art = rawArt?.let {
                    val px = (MAX_ART_DP * d).roundToInt().coerceAtMost(MAX_ART_PX)
                    SpotifyMedia.roundedThumb(it, px, px * 0.12f)
                }
                return Snapshot(Mode.PLAYING, title, artist, playing, art, SpotifyMedia.backgroundColorFrom(rawArt))
            }
        }
    }

    /** 위젯 크기(dp)에 맞춘 각 요소 크기(dp). */
    private class Dims(widthDp: Float, heightDp: Float) {
        val pad = (heightDp * 0.12f).coerceIn(8f, 16f)
        private val avail = heightDp - pad * 2
        val art = minOf(avail, widthDp * 0.26f).coerceIn(40f, MAX_ART_DP)
        val play: Float
        val side: Float
        init {
            var p = (avail * 0.72f).coerceIn(36f, 80f)
            var s = p * 0.82f
            // 버튼 묶음이 위젯 가로의 45%를 넘지 않게(제목 자리 확보)
            val maxCtrl = widthDp * 0.45f
            val total = p + s * 2 + 4f
            if (total > maxCtrl) {
                val k = maxCtrl / total
                p *= k
                s *= k
            }
            play = p.coerceAtLeast(32f)
            side = s.coerceAtLeast(28f)
        }
        val gap = (art * 0.18f).coerceIn(10f, 18f)
        val titleSp = (heightDp * 0.17f).coerceIn(14f, 20f)
        val artistSp = titleSp * 0.86f
    }

    companion object {
        const val ACTION_PLAY_PAUSE = "com.kki.spotifywidget.PLAY_PAUSE"
        const val ACTION_NEXT = "com.kki.spotifywidget.NEXT"
        const val ACTION_PREV = "com.kki.spotifywidget.PREV"
        private val CONTROL_ACTIONS = setOf(ACTION_PLAY_PAUSE, ACTION_NEXT, ACTION_PREV)

        private const val MAX_ART_DP = 140f
        private const val MAX_ART_PX = 360

        fun updateAll(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, PlayerWidgetProvider::class.java))
            if (ids.isEmpty()) return
            val snap = Snapshot.read(ctx)
            for (id in ids) {
                mgr.updateAppWidget(id, buildForWidget(ctx, mgr.getAppWidgetOptions(id), snap))
            }
        }

        /**
         * Android 12+ : 런처가 알려 준 위젯 크기마다 레이아웃을 만들어 넘기면
         *               세로/가로 화면에서 런처가 맞는 것을 고른다.
         * Android 11- : 기본 레이아웃(고정 크기)을 쓴다.
         */
        private fun buildForWidget(ctx: Context, options: Bundle?, snap: Snapshot): RemoteViews {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                return build(ctx, snap, null)
            }
            val sizes = widgetSizes(options)
            if (sizes.isEmpty()) return build(ctx, snap, null)
            if (sizes.size == 1) return build(ctx, snap, Dims(sizes[0].width, sizes[0].height))
            return RemoteViews(sizes.associateWith { build(ctx, snap, Dims(it.width, it.height)) })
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

        private fun build(ctx: Context, snap: Snapshot, dims: Dims?): RemoteViews {
            val v = RemoteViews(ctx.packageName, R.layout.widget_player)
            if (dims != null) applyDims(ctx, v, dims)

            v.setOnClickPendingIntent(R.id.btn_prev, controlIntent(ctx, ACTION_PREV, 1))
            v.setOnClickPendingIntent(R.id.btn_play, controlIntent(ctx, ACTION_PLAY_PAUSE, 2))
            v.setOnClickPendingIntent(R.id.btn_next, controlIntent(ctx, ACTION_NEXT, 3))

            v.setTextViewText(R.id.title, snap.title)
            v.setTextViewText(R.id.artist, snap.artist)
            v.setViewVisibility(R.id.artist, if (snap.artist.isBlank()) View.GONE else View.VISIBLE)
            v.setInt(R.id.bg, "setColorFilter", snap.bgColor)
            if (snap.art != null) v.setImageViewBitmap(R.id.art, snap.art)
            else v.setImageViewResource(R.id.art, R.drawable.art_placeholder)

            v.setImageViewResource(R.id.btn_play, if (snap.playing) R.drawable.ic_pause else R.drawable.ic_play)
            v.setContentDescription(
                R.id.btn_play, ctx.getString(if (snap.playing) R.string.cd_pause else R.string.cd_play)
            )

            when (snap.mode) {
                Snapshot.Mode.NEED_ACCESS -> {
                    val setup = Intent(ctx, MainActivity::class.java)
                    v.setOnClickPendingIntent(R.id.root, activityIntent(ctx, setup, 10))
                    v.setOnClickPendingIntent(R.id.art, activityIntent(ctx, setup, 11))
                }
                else -> SpotifyMedia.launchIntent(ctx)?.let {
                    // 앨범 아트/제목을 누르면 Spotify 열기
                    v.setOnClickPendingIntent(R.id.art, activityIntent(ctx, it, 12))
                    v.setOnClickPendingIntent(R.id.text_block, activityIntent(ctx, it, 13))
                }
            }
            return v
        }

        private fun applyDims(ctx: Context, v: RemoteViews, d: Dims) {
            val density = ctx.resources.displayMetrics.density
            fun px(dp: Float) = (dp * density).roundToInt()

            val pad = px(d.pad)
            v.setViewPadding(R.id.content, pad, pad, pad, pad)
            v.setTextViewTextSize(R.id.title, TypedValue.COMPLEX_UNIT_SP, d.titleSp)
            v.setTextViewTextSize(R.id.artist, TypedValue.COMPLEX_UNIT_SP, d.artistSp)
            // 아이콘이 버튼 안에서 적당한 비율을 유지하도록 안쪽 여백도 버튼 크기에 비례
            val playPad = px(d.play * 0.25f)
            v.setViewPadding(R.id.btn_play, playPad, playPad, playPad, playPad)
            val sidePad = px(d.side * 0.2f)
            v.setViewPadding(R.id.btn_prev, sidePad, sidePad, sidePad, sidePad)
            v.setViewPadding(R.id.btn_next, sidePad, sidePad, sidePad, sidePad)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val dip = TypedValue.COMPLEX_UNIT_DIP
                v.setViewLayoutWidth(R.id.art, d.art, dip)
                v.setViewLayoutHeight(R.id.art, d.art, dip)
                v.setViewLayoutMargin(R.id.text_block, RemoteViews.MARGIN_START, d.gap, dip)
                v.setViewLayoutWidth(R.id.btn_play, d.play, dip)
                v.setViewLayoutHeight(R.id.btn_play, d.play, dip)
                for (id in intArrayOf(R.id.btn_prev, R.id.btn_next)) {
                    v.setViewLayoutWidth(id, d.side, dip)
                    v.setViewLayoutHeight(id, d.side, dip)
                }
            }
        }

        private fun controlIntent(ctx: Context, action: String, req: Int): PendingIntent {
            val i = Intent(ctx, PlayerWidgetProvider::class.java).setAction(action)
            return PendingIntent.getBroadcast(
                ctx, req, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun activityIntent(ctx: Context, i: Intent, req: Int): PendingIntent =
            PendingIntent.getActivity(
                ctx, req, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
    }
}
