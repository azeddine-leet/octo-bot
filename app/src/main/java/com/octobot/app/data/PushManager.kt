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

    /** Last FCM error message (for the Settings diagnostics row). */
    var lastError: String? = null
        private set

    /** Returns true when Firebase is configured in this build. */
    fun init(context: Context): Boolean {
        if (BuildConfig.FIREBASE_SENDER_ID.isBlank() || BuildConfig.FIREBASE_API_KEY.isBlank()) {
            configured = false
            return false
        }
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    // The Google App ID (mobilesdk_app_id), NOT the package name —
                    // GMS rejects a package name here with "Please set your
                    // Application ID".
                    .setApplicationId(BuildConfig.FIREBASE_APP_ID)
                    .setApiKey(BuildConfig.FIREBASE_API_KEY)
                    .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
                    .setGcmSenderId(BuildConfig.FIREBASE_SENDER_ID)
                    .build(),
            )
        }
        configured = true
        return true
    }

    /** Current FCM token, or null when Firebase isn't configured / fetch fails. */
    suspend fun token(): String? {
        if (!configured) return null
        return try {
            FirebaseMessaging.getInstance().token.await().also { lastError = null }
        } catch (e: Exception) {
            lastError = (e.message ?: e.javaClass.simpleName).take(120)
            null
        }
    }

    /** A token refreshed while the app was closed (stored by the service). */
    fun consumePendingToken(context: Context): String? {
        val prefs = context.getSharedPreferences("octobot_push", Context.MODE_PRIVATE)
        val token = prefs.getString("pending_token", null)
        if (token != null) prefs.edit().remove("pending_token").apply()
        return token
    }
}
