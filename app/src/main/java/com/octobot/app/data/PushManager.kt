package com.octobot.app.data

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.octobot.app.BuildConfig
import kotlinx.coroutines.tasks.await

/**
 * FCM bootstrap without the google-services plugin: Firebase is initialized
 * programmatically from BuildConfig values (local.properties). If the config
 * is absent, the manager is inert and the app keeps using in-app polling.
 */
object PushManager {

    /** True when Firebase is configured and usable. */
    var configured: Boolean = false
        private set

    fun init(context: Context) {
        if (BuildConfig.FIREBASE_SENDER_ID.isBlank() || BuildConfig.FIREBASE_API_KEY.isBlank()) {
            return
        }
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    .setApplicationId(BuildConfig.APPLICATION_ID)
                    .setApiKey(BuildConfig.FIREBASE_API_KEY)
                    .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
                    .setGcmSenderId(BuildConfig.FIREBASE_SENDER_ID)
                    .build(),
            )
        }
        configured = true
    }

    /** Current FCM token, or null when Firebase isn't configured. */
    suspend fun token(): String? {
        if (!configured) return null
        return runCatching { FirebaseMessaging.getInstance().token.await() }.getOrNull()
    }

    /** A token refreshed while the app was closed (stored by the service). */
    fun consumePendingToken(context: Context): String? {
        val prefs = context.getSharedPreferences("octobot_push", Context.MODE_PRIVATE)
        val token = prefs.getString("pending_token", null)
        if (token != null) prefs.edit().remove("pending_token").apply()
        return token
    }
}
