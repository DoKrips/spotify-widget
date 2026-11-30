package com.kki.spotifywidget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.Switch
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var btnAccess: Button
    private lateinit var btnPin: Button
    private lateinit var btnSpotify: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        status = findViewById(R.id.status)
        btnAccess = findViewById(R.id.btn_access)
        btnPin = findViewById(R.id.btn_pin)
        btnSpotify = findViewById(R.id.btn_spotify)

        findViewById<Switch>(R.id.switch_auto_pause).apply {
            isChecked = Prefs.autoPause(this@MainActivity)
            setOnCheckedChangeListener { _, on -> Prefs.setAutoPause(this@MainActivity, on) }
        }

        btnAccess.setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        btnPin.setOnClickListener {
            val mgr = getSystemService(AppWidgetManager::class.java)
            mgr.requestPinAppWidget(ComponentName(this, PlayerWidgetProvider::class.java), null, null)
        }
        btnSpotify.setOnClickListener {
            SpotifyMedia.launchIntent(this)?.let { startActivity(it) }
        }
    }

    override fun onResume() {
        super.onResume()
        val access = SpotifyMedia.hasAccess(this)
        val installed = SpotifyMedia.isInstalled(this)
        val pinSupported = getSystemService(AppWidgetManager::class.java).isRequestPinAppWidgetSupported

        status.text = buildString {
            append(if (access) "✅ 알림 접근 권한 허용됨" else "⚠️ 알림 접근 권한이 필요해요")
            append('\n')
            append(if (installed) "✅ Spotify 설치됨" else "⚠️ Spotify 앱이 설치되어 있지 않아요")
        }
        btnAccess.text = getString(if (access) R.string.btn_access_done else R.string.btn_access)
        btnPin.visibility = if (pinSupported) View.VISIBLE else View.GONE
        btnSpotify.visibility = if (installed) View.VISIBLE else View.GONE

        PlayerWidgetProvider.updateAll(this)
    }
}
