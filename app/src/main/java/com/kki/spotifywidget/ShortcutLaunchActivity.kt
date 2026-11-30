package com.kki.spotifywidget

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast

/** 위젯의 바로가기를 누르면 잠깐 거쳐 가는 화면 없는 액티비티. */
class ShortcutLaunchActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent.getStringExtra(EXTRA_URI)
        if (uri != null) launch(this, uri)
        finish()
    }

    companion object {
        private const val EXTRA_URI = "uri"

        fun intent(ctx: Context, uri: String): Intent =
            Intent(ctx, ShortcutLaunchActivity::class.java)
                .putExtra(EXTRA_URI, uri)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)

        /** Spotify가 켜져 있으면 바로 재생, 아니면 Spotify에서 해당 화면을 연다. */
        fun launch(ctx: Context, uri: String) {
            if (SpotifyMedia.playUri(ctx, uri)) return
            try {
                ctx.startActivity(SpotifyMedia.viewIntent(ctx, uri))
            } catch (e: Exception) {
                Toast.makeText(ctx, R.string.toast_cannot_open, Toast.LENGTH_SHORT).show()
            }
        }
    }
}
