package com.octobot.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.octobot.app.data.NewProfile
import com.octobot.app.data.Repositories
import com.octobot.app.data.Repository
import com.octobot.app.data.User
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MainViewModel(private val repo: Repository = Repositories.default) : ViewModel() {

    val state = repo.state

    /** False until the persisted session (if any) has been restored. */
    val initialized = MutableStateFlow(false)

    /** True while an auth call is in flight (onboarding button spinner). */
    val busy = MutableStateFlow(false)

    /** Last error message for the current screen (onboarding auth errors etc.). */
    val error = MutableStateFlow<String?>(null)

    init {
        viewModelScope.launch {
            runCatching { repo.init() }
                .onFailure { error.value = it.message ?: "Couldn't reach the backend" }
            initialized.value = true
        }
        // Keep the inbox/feed fresh while signed in: bot answers arrive
        // server-side, so poll instead of waiting for a push.
        viewModelScope.launch {
            while (isActive) {
                delay(20_000)
                if (repo.state.value.myUser != null) runCatching { repo.refresh() }
            }
        }
    }

    fun signUp(email: String, password: String, profile: NewProfile) = runAuth {
        repo.signUp(email, password, profile)
    }

    fun signIn(email: String, password: String) = runAuth {
        repo.signIn(email, password)
    }

    fun signOut() = viewModelScope.launch {
        error.value = null
        repo.signOut()
    }

    fun clearError() {
        error.value = null
    }

    fun updateProfile(user: User) = viewModelScope.launch {
        repo.updateProfile(user).onFailure { error.value = it.message }
    }

    fun ask(toUserId: String, text: String) = viewModelScope.launch {
        repo.ask(toUserId, text).onFailure { error.value = it.message }
    }

    fun answer(questionId: String, text: String) = viewModelScope.launch {
        repo.answer(questionId, text).onFailure { error.value = it.message }
    }

    fun toggleLike(questionId: String) = viewModelScope.launch {
        repo.toggleLike(questionId).onFailure { error.value = it.message }
    }

    fun postStory(text: String) = viewModelScope.launch {
        repo.postStory(text).onFailure { error.value = it.message }
    }

    fun deleteStory() = viewModelScope.launch {
        repo.deleteStory().onFailure { error.value = it.message }
    }

    fun toggleStoryLike(storyId: String) = viewModelScope.launch {
        repo.toggleStoryLike(storyId).onFailure { error.value = it.message }
    }

    fun setBlocked(userId: String, blocked: Boolean) = viewModelScope.launch {
        repo.setBlocked(userId, blocked).onFailure { error.value = it.message }
    }

    fun report(contentType: String, contentId: String, contentText: String, reason: String) =
        viewModelScope.launch {
            repo.report(contentType, contentId, contentText, reason).onFailure { error.value = it.message }
        }

    private fun runAuth(block: suspend () -> Result<Unit>) = viewModelScope.launch {
        busy.value = true
        error.value = null
        block().onFailure { error.value = it.message }
        busy.value = false
    }
}
