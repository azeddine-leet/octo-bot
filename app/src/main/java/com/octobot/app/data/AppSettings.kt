package com.octobot.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Local, device-level settings (SharedPreferences-backed). These are the
 * switches that will gate push-notification payloads once FCM lands; today
 * they persist user preferences only.
 */
object AppSettings {
    @Volatile
    private var prefs: android.content.SharedPreferences? = null

    /** Must be called once at app start (MainActivity.onCreate). */
    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences("octobot_settings", Context.MODE_PRIVATE)
    }

    private val _notifyNewQuestions = MutableStateFlow(read("notify_new_questions", true))
    val notifyNewQuestions: StateFlow<Boolean> = _notifyNewQuestions

    private val _notifyAnswers = MutableStateFlow(read("notify_answers", true))
    val notifyAnswers: StateFlow<Boolean> = _notifyAnswers

    private val _notifyReactions = MutableStateFlow(read("notify_reactions", true))
    val notifyReactions: StateFlow<Boolean> = _notifyReactions

    private val _notifyMessages = MutableStateFlow(read("notify_messages", true))
    val notifyMessages: StateFlow<Boolean> = _notifyMessages

    fun setNewQuestions(value: Boolean) {
        _notifyNewQuestions.value = value
        write("notify_new_questions", value)
    }

    fun setAnswers(value: Boolean) {
        _notifyAnswers.value = value
        write("notify_answers", value)
    }

    fun setReactions(value: Boolean) {
        _notifyReactions.value = value
        write("notify_reactions", value)
    }

    fun setMessages(value: Boolean) {
        _notifyMessages.value = value
        write("notify_messages", value)
    }

    private fun read(key: String, default: Boolean): Boolean = prefs?.getBoolean(key, default) ?: default

    private fun write(key: String, value: Boolean) {
        prefs?.edit()?.putBoolean(key, value)?.apply()
    }
}
