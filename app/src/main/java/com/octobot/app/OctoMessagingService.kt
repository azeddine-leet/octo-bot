package com.octobot.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.octobot.app.data.AppSettings

/**
 * Receives FCM DATA-ONLY messages and renders the notification locally —
 * respecting the user's notification toggles. Payloads carry no identity.
 */
class OctoMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        // Store for the next app session; the ViewModel registers it.
        getSharedPreferences("octobot_push", MODE_PRIVATE).edit().putString("pending_token", token).apply()
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        val kind = data["kind"] ?: return

        // Honor the user's per-kind toggles (default on).
        val enabled = when (kind) {
            "question" -> AppSettings.notifyNewQuestions.value
            "answered" -> AppSettings.notifyAnswers.value
            "like" -> AppSettings.notifyReactions.value
            "message" -> AppSettings.notifyMessages.value
            else -> false
        }
        if (!enabled || !NotificationManagerCompat.from(this).areNotificationsEnabled()) return

        val (title, text) = when (kind) {
            "question" -> "OctoBot 🤫" to "Someone asked you a question"
            "answered" -> "OctoBot 🎉" to "Your question got answered!"
            "like" -> "OctoBot ❤️" to "Someone liked your answer"
            "message" -> "OctoBot 💬" to "New message"
            else -> return
        }
        // Deep link: which tab to open.
        val tab = when (kind) {
            "message" -> 3 // Chats
            else -> 2 // Inbox
        }

        val channel = "octobot_push"
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(channel) == null) {
            nm.createNotificationChannel(
                NotificationChannel(channel, "OctoBot", NotificationManager.IMPORTANCE_DEFAULT),
            )
        }

        val tapIntent = Intent(this, MainActivity::class.java)
            .putExtra("deeplink", "main:$tab")
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(
            this,
            kind.hashCode(),
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(this, channel)
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()

        NotificationManagerCompat.from(this).notify(kind.hashCode(), notification)
    }
}

/** Holds a pending deep link ("main:<tab>") until the app consumes it. */
object DeeplinkHolder {
    @Volatile
    var pending: String? = null
}
