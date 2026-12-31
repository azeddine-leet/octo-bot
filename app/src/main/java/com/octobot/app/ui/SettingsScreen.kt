package com.octobot.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.octobot.app.MainViewModel
import com.octobot.app.data.AppSettings
import kotlinx.coroutines.launch

/** Settings: account (password, sign out), notifications, privacy, about. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: MainViewModel, onBack: () -> Unit) {
    val state by vm.state.collectAsState()
    val me = state.myUser
    val notifyNew by AppSettings.notifyNewQuestions.collectAsState()
    val notifyAnswers by AppSettings.notifyAnswers.collectAsState()
    val notifyReactions by AppSettings.notifyReactions.collectAsState()
    val notifyMessages by AppSettings.notifyMessages.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showPasswordDialog by remember { mutableStateOf(false) }
    var showSignOutDialog by remember { mutableStateOf(false) }

    val error by vm.error.collectAsState()
    LaunchedEffect(error) {
        error?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearError()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Settings", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { SectionHeader("Account") }
            item {
                SettingsCard {
                    SettingsRow(
                        emoji = "🔒",
                        title = "Change password",
                        subtitle = "Update your account password",
                        onClick = { showPasswordDialog = true },
                    )
                }
            }
            item {
                SettingsCard {
                    SettingsRow(
                        emoji = "🚪",
                        title = "Sign out",
                        subtitle = "Sign out of @${me?.username ?: "this account"}",
                        titleColor = MaterialTheme.colorScheme.error,
                        onClick = { showSignOutDialog = true },
                    )
                }
            }

            item { SectionHeader("Notifications") }
            item {
                SettingsCard {
                    SettingsSwitchRow(
                        emoji = "❓",
                        title = "New questions",
                        subtitle = "When someone asks you anonymously",
                        checked = notifyNew,
                        onChecked = { AppSettings.setNewQuestions(it) },
                    )
                    SettingsSwitchRow(
                        emoji = "💬",
                        title = "Answers",
                        subtitle = "When someone answers your question",
                        checked = notifyAnswers,
                        onChecked = { AppSettings.setAnswers(it) },
                    )
                    SettingsSwitchRow(
                        emoji = "❤️",
                        title = "Reactions",
                        subtitle = "Likes on your answers and stories",
                        checked = notifyReactions,
                        onChecked = { AppSettings.setReactions(it) },
                    )
                    SettingsSwitchRow(
                        emoji = "💬",
                        title = "Messages",
                        subtitle = "New direct messages",
                        checked = notifyMessages,
                        onChecked = { AppSettings.setMessages(it) },
                    )
                }
            }
            item {
                SettingsCard {
                    PushStatusRow(vm)
                }
            }

            item { SectionHeader("Privacy") }
            item {
                SettingsCard {
                    SettingsSwitchRow(
                        emoji = "🤫",
                        title = "Accept anonymous questions",
                        subtitle = "While off, new questions are silently dropped — nobody is told",
                        checked = me?.allowQuestions ?: true,
                        onChecked = { me?.let { vm.updateProfile(it.copy(allowQuestions = !it.allowQuestions)) } },
                    )
                }
            }

            item { SectionHeader("About") }
            item {
                SettingsCard {
                    Column(Modifier.padding(16.dp)) {
                        Text("OctoBot 🐙", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Anonymity is enforced by the database, not by a promise. No reveal. Ever.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Version 1.0 · minSdk 26",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    if (showPasswordDialog) {
        ChangePasswordDialog(
            onDismiss = { showPasswordDialog = false },
            onSubmit = { current, new ->
                scope.launch {
                    vm.changePassword(current, new)
                        .onSuccess {
                            showPasswordDialog = false
                            snackbarHostState.showSnackbar("Password updated 🔒")
                        }
                        .onFailure { e -> snackbarHostState.showSnackbar(e.message ?: "Couldn't update password") }
                }
            },
        )
    }

    if (showSignOutDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutDialog = false },
            title = { Text("Sign out?") },
            text = { Text("Your account stays on the server — you can sign back in anytime.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSignOutDialog = false
                        vm.signOut()
                    },
                ) { Text("Sign out", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showSignOutDialog = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ChangePasswordDialog(onDismiss: () -> Unit, onSubmit: (String, String) -> Unit) {
    var current by rememberSaveable { mutableStateOf("") }
    var next by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf("") }
    val valid = current.isNotEmpty() && next.length >= 6 && next == confirm
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Change password") },
        text = {
            Column {
                OutlinedTextField(
                    value = current,
                    onValueChange = { current = it },
                    label = { Text("Current password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = next,
                    onValueChange = { next = it },
                    label = { Text("New password (min 6)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it },
                    label = { Text("Confirm new password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSubmit(current, next) },
                enabled = valid,
            ) { Text("Update") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 6.dp),
    )
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column { content() }
    }
}

@Composable
private fun SettingsRow(
    emoji: String,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    titleColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(emoji, fontSize = androidx.compose.ui.unit.TextUnit.Unspecified)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = titleColor)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    emoji: String,
    title: String,
    subtitle: String,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(emoji, fontSize = androidx.compose.ui.unit.TextUnit.Unspecified)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChecked)
    }
}

/** Live FCM diagnostics: what the phone's push stack is actually doing. */
@Composable
private fun PushStatusRow(vm: MainViewModel) {
    val status by vm.pushStatus.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("📡", fontSize = androidx.compose.ui.unit.TextUnit.Unspecified)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Push status", style = MaterialTheme.typography.bodyLarge)
            Text(
                status ?: "Checking…",
                style = MaterialTheme.typography.labelSmall,
                color = if (status?.startsWith("Push OK") == true) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = { vm.refreshPushStatus(context.applicationContext) }) {
            Text("Check again")
        }
    }
}
