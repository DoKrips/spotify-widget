package com.kki.spotifywidget

import android.app.Activity
import android.app.AlertDialog
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast

/** 메뉴/설정/공유 화면이 같이 쓰는 대화상자 */
object Dialogs {

    private val TIMER_MINUTES = intArrayOf(15, 30, 45, 60, 90)

    fun sleepTimer(a: Activity, onDone: () -> Unit) {
        val labels = ArrayList<String>()
        val active = SleepTimer.isActive(a)
        if (active) {
            val min = (SleepTimer.remainingMs(a) + 59_999) / 60_000
            labels += a.getString(R.string.timer_cancel, min)
        }
        TIMER_MINUTES.forEach { labels += a.getString(R.string.timer_minutes, it) }
        labels += a.getString(R.string.timer_end_of_track)

        AlertDialog.Builder(a)
            .setTitle(R.string.timer_title)
            .setItems(labels.toTypedArray()) { _, which ->
                var i = which
                if (active) {
                    if (i == 0) {
                        SleepTimer.cancel(a)
                        toast(a, a.getString(R.string.toast_timer_off))
                        return@setItems
                    }
                    i -= 1
                }
                if (i < TIMER_MINUTES.size) {
                    SleepTimer.startMinutes(a, TIMER_MINUTES[i])
                    toast(a, a.getString(R.string.toast_timer_set, TIMER_MINUTES[i]))
                } else if (SleepTimer.startEndOfTrack(a)) {
                    toast(a, a.getString(R.string.toast_timer_eot))
                } else {
                    toast(a, a.getString(R.string.toast_timer_eot_fail))
                }
            }
            .setOnDismissListener { onDone() }
            .show()
    }

    /** 이름 + 링크 입력. link가 주어지면 링크 칸은 숨긴다. */
    fun editShortcut(a: Activity, name: String, link: String?, onDone: (saved: Boolean) -> Unit) {
        val pad = (20 * a.resources.displayMetrics.density).toInt()
        val nameBox = EditText(a).apply {
            hint = a.getString(R.string.shortcut_name_hint)
            setText(name)
            setSingleLine()
            setSelectAllOnFocus(true)
        }
        val linkBox = EditText(a).apply {
            hint = a.getString(R.string.shortcut_link_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine()
        }
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(nameBox)
            if (link == null) addView(linkBox)
        }
        var saved = false
        AlertDialog.Builder(a)
            .setTitle(R.string.shortcut_add_title)
            .setView(box)
            .setPositiveButton(R.string.save) { _, _ ->
                val uri = link ?: Shortcuts.parse(linkBox.text.toString())
                if (uri == null) {
                    toast(a, a.getString(R.string.toast_no_link))
                    return@setPositiveButton
                }
                val n = nameBox.text.toString().trim().ifEmpty { a.getString(R.string.shortcut_default_name) }
                Shortcuts.add(a, Shortcut(n, uri))
                WidgetRenderer.updateAll(a)
                toast(a, a.getString(R.string.toast_shortcut_saved, n))
                saved = true
            }
            .setNegativeButton(android.R.string.cancel, null)
            .setOnDismissListener { onDone(saved) }
            .show()
    }

    fun toast(a: Activity, msg: String) = Toast.makeText(a.applicationContext, msg, Toast.LENGTH_SHORT).show()
}
