package com.octobot.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.octobot.app.data.AppSettings
import com.octobot.app.data.Repositories
import com.octobot.app.ui.OctoBotApp
import com.octobot.app.ui.theme.OctoBotTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Repositories.init(applicationContext)
        AppSettings.init(applicationContext)
        // Deep link from a notification tap (consumed once the app is ready).
        intent?.getStringExtra("deeplink")?.let { DeeplinkHolder.pending = it }
        // Android 13+: ask for notifications up front — reinstalls wipe the
        // grant, and without it push notifications render silently to nowhere.
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        enableEdgeToEdge()
        setContent {
            OctoBotTheme {
                OctoBotApp()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra("deeplink")?.let { DeeplinkHolder.pending = it }
    }
}
