package com.kki.spotifywidget

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/** Spotify에서 '공유 → Spotify 위젯'을 고르면 바로가기로 저장한다. */
class ShareReceiverActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
        val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)
        val uri = Shortcuts.parse(text)
        if (uri == null) {
            Dialogs.toast(this, getString(R.string.toast_no_link))
            finish()
            return
        }
        Dialogs.editShortcut(this, Shortcuts.guessName(subject, text), uri) { finish() }
    }
}
