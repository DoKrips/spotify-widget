package com.kki.spotifywidget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var btnAccess: Button
    private lateinit var btnTimer: Button
    private lateinit var opacityLabel: TextView
    private lateinit var shortcutList: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        status = findViewById(R.id.status)
        btnAccess = findViewById(R.id.btn_access)
        btnTimer = findViewById(R.id.btn_timer)
        opacityLabel = findViewById(R.id.opacity_label)
        shortcutList = findViewById(R.id.shortcut_list)

        btnAccess.setOnClickListener { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }

        val mgr = getSystemService(AppWidgetManager::class.java)
        val pinOk = mgr.isRequestPinAppWidgetSupported
        findViewById<Button>(R.id.btn_pin).apply {
            visibility = if (pinOk) View.VISIBLE else View.GONE
            setOnClickListener { mgr.requestPinAppWidget(ComponentName(context, PlayerWidgetProvider::class.java), null, null) }
        }
        findViewById<Button>(R.id.btn_pin_mini).apply {
            visibility = if (pinOk) View.VISIBLE else View.GONE
            setOnClickListener { mgr.requestPinAppWidget(ComponentName(context, MiniWidgetProvider::class.java), null, null) }
        }
        findViewById<Button>(R.id.btn_spotify).setOnClickListener {
            SpotifyMedia.launchIntent(this)?.let { startActivity(it) }
        }

        // 테마
        val group = findViewById<RadioGroup>(R.id.theme_group)
        findViewById<View>(R.id.theme_you).isEnabled = Prefs.materialYouSupported
        group.check(
            when (Prefs.theme(this)) {
                Prefs.Theme.ALBUM -> R.id.theme_album
                Prefs.Theme.YOU -> R.id.theme_you
                Prefs.Theme.DARK -> R.id.theme_dark
            }
        )
        group.setOnCheckedChangeListener { _, id ->
            Prefs.setTheme(
                this, when (id) {
                    R.id.theme_you -> Prefs.Theme.YOU
                    R.id.theme_dark -> Prefs.Theme.DARK
                    else -> Prefs.Theme.ALBUM
                }
            )
            WidgetRenderer.updateAll(this)
        }

        // 투명도 (위젯이 완전히 안 보이지 않도록 최소 0%까지 허용하되 글자/버튼은 그대로)
        findViewById<SeekBar>(R.id.opacity).apply {
            progress = Prefs.opacity(context)
            updateOpacityLabel(progress)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar, value: Int, fromUser: Boolean) {
                    updateOpacityLabel(value)
                }
                override fun onStartTrackingTouch(sb: SeekBar) {}
                override fun onStopTrackingTouch(sb: SeekBar) {
                    Prefs.setOpacity(context, sb.progress)
                    WidgetRenderer.updateAll(context)
                }
            })
        }

        findViewById<Switch>(R.id.switch_auto_pause).apply {
            isChecked = Prefs.autoPause(this@MainActivity)
            setOnCheckedChangeListener { _, on -> Prefs.setAutoPause(this@MainActivity, on) }
        }

        btnTimer.setOnClickListener { Dialogs.sleepTimer(this) { refreshTimer() } }
        findViewById<Button>(R.id.btn_add_shortcut).setOnClickListener {
            Dialogs.editShortcut(this, "", null) { renderShortcuts() }
        }
    }

    override fun onResume() {
        super.onResume()
        val access = SpotifyMedia.hasAccess(this)
        val installed = SpotifyMedia.isInstalled(this)
        status.text = buildString {
            append(if (access) "✅ 알림 접근 권한 허용됨" else "⚠️ 알림 접근 권한이 필요해요")
            append('\n')
            append(if (installed) "✅ Spotify 설치됨" else "⚠️ Spotify 앱이 설치되어 있지 않아요")
        }
        btnAccess.text = getString(if (access) R.string.btn_access_done else R.string.btn_access)
        findViewById<View>(R.id.btn_spotify).visibility = if (installed) View.VISIBLE else View.GONE
        refreshTimer()
        renderShortcuts()
        WidgetRenderer.updateAll(this)
    }

    private fun updateOpacityLabel(v: Int) {
        opacityLabel.text = getString(R.string.opacity_label, v)
    }

    private fun refreshTimer() {
        btnTimer.text = if (SleepTimer.isActive(this)) {
            getString(R.string.menu_timer_active, (SleepTimer.remainingMs(this) + 59_999) / 60_000)
        } else getString(R.string.menu_timer)
    }

    private fun renderShortcuts() {
        shortcutList.removeAllViews()
        val list = Shortcuts.load(this)
        if (list.isEmpty()) {
            shortcutList.addView(TextView(this).apply {
                text = getString(R.string.shortcuts_empty)
                alpha = 0.6f
                setPadding(0, 8, 0, 8)
            })
            return
        }
        val d = resources.displayMetrics.density
        list.forEachIndexed { i, s ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = (48 * d).toInt()
            }
            row.addView(TextView(this).apply {
                text = s.name
                textSize = 16f
                setOnClickListener { ShortcutLaunchActivity.launch(this@MainActivity, s.uri) }
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            fun iconButton(icon: Int, desc: Int, enabled: Boolean, onClick: () -> Unit) =
                ImageButton(this).apply {
                    setImageResource(icon)
                    contentDescription = getString(desc)
                    setBackgroundResource(android.R.drawable.list_selector_background)
                    isEnabled = enabled
                    alpha = if (enabled) 1f else 0.3f
                    setColorFilter(currentTextColor())
                    setOnClickListener { onClick(); renderShortcuts(); WidgetRenderer.updateAll(this@MainActivity) }
                }.also { row.addView(it, LinearLayout.LayoutParams((44 * d).toInt(), (44 * d).toInt())) }
            iconButton(R.drawable.ic_arrow_up, R.string.cd_move_up, i > 0) { Shortcuts.move(this, s.uri, -1) }
            iconButton(R.drawable.ic_arrow_down, R.string.cd_move_down, i < list.size - 1) { Shortcuts.move(this, s.uri, 1) }
            iconButton(R.drawable.ic_delete, R.string.cd_delete, true) { Shortcuts.remove(this, s.uri) }
            shortcutList.addView(row)
        }
    }

    private fun currentTextColor(): Int = status.currentTextColor
}
