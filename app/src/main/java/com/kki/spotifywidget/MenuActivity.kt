package com.kki.spotifywidget

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle

/** 위젯의 ⋮ 버튼: 슬립 타이머 / 바로가기 / 설정 */
class MenuActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showMenu()
    }

    private fun showMenu() {
        val shortcuts = Shortcuts.load(this)
        val timerLabel = if (SleepTimer.isActive(this)) {
            getString(R.string.menu_timer_active, (SleepTimer.remainingMs(this) + 59_999) / 60_000)
        } else getString(R.string.menu_timer)

        val items = ArrayList<String>()
        items += timerLabel
        shortcuts.forEach { items += "♪  ${it.name}" }
        items += getString(R.string.menu_add_shortcut)
        items += getString(R.string.menu_settings)

        var handedOff = false
        AlertDialog.Builder(this)
            .setTitle(R.string.app_name)
            .setItems(items.toTypedArray()) { _, which ->
                when {
                    which == 0 -> {
                        handedOff = true
                        Dialogs.sleepTimer(this) { finish() }
                    }
                    which <= shortcuts.size -> ShortcutLaunchActivity.launch(this, shortcuts[which - 1].uri)
                    which == shortcuts.size + 1 -> {
                        handedOff = true
                        Dialogs.editShortcut(this, "", null) { finish() }
                    }
                    else -> startActivity(Intent(this, MainActivity::class.java))
                }
            }
            .setOnDismissListener { if (!handedOff) finish() }
            .show()
    }
}
