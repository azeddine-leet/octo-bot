package com.octobot.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.octobot.app.MainViewModel
import com.octobot.app.data.NewProfile
import com.octobot.app.data.User
import com.octobot.app.data.askPageUrl

private enum class OnboardingMode { SignIn, SignUp }

// ---------------------------------------------------------------------------
// Onboarding — sign-in / create-account. Defaults to SignIn (returning users
// are the common case); the pill switcher at the top flips to profile setup.
// ---------------------------------------------------------------------------

@Composable
fun OnboardingScreen(vm: MainViewModel) {
    val state by vm.state.collectAsState()
    val busy by vm.busy.collectAsState()
    val error by vm.error.collectAsState()

    var mode by rememberSaveable { mutableStateOf(OnboardingMode.SignIn) }
    var username by rememberSaveable { mutableStateOf("") }
    var displayName by rememberSaveable { mutableStateOf("") }
    var bio by rememberSaveable { mutableStateOf("") }
    var emoji by rememberSaveable { mutableStateOf(AVATAR_EMOJIS[0]) }
    var colorHex by rememberSaveable { mutableStateOf(AVATAR_COLORS[0]) }
    var interests by rememberSaveable { mutableStateOf(listOf<String>()) }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }

    val normalized = username.trim().lowercase()
    val usernameError = when {
        mode == OnboardingMode.SignUp && normalized.isNotEmpty() && !USERNAME_REGEX.matches(normalized) ->
            "3–16 chars: letters, numbers, underscores"
        mode == OnboardingMode.SignUp && state.users.any { it.username == normalized } ->
            "That username is taken"
        else -> null
    }
    val emailValid = email.contains("@") && email.contains(".")
    val canSubmit = when (mode) {
        OnboardingMode.SignIn -> emailValid && password.isNotEmpty()
        OnboardingMode.SignUp ->
            normalized.isNotEmpty() && usernameError == null &&
                displayName.trim().isNotEmpty() && emailValid && password.length >= 6
    }
    val submit: () -> Unit = {
        when (mode) {
            OnboardingMode.SignIn -> vm.signIn(email, password)
            OnboardingMode.SignUp -> vm.signUp(
                email = email,
                password = password,
                profile = NewProfile(normalized, displayName.trim(), emoji, colorHex, bio.trim(), interests),
            )
        }
        Unit
    }

    // Hoisted: the drawBehind lambda is not composable.
    val washPrimary = MaterialTheme.colorScheme.primary
    val washTertiary = MaterialTheme.colorScheme.tertiary
    val washSecondary = MaterialTheme.colorScheme.secondary

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .drawBehind {
                // Soft decorative wash — keeps the auth screen friendly, not sterile.
                drawCircle(
                    washPrimary.copy(alpha = 0.10f),
                    radius = size.width * 0.55f,
                    center = Offset(size.width * 1.02f, size.height * 0.02f),
                )
                drawCircle(
                    washTertiary.copy(alpha = 0.08f),
                    radius = size.width * 0.45f,
                    center = Offset(size.width * -0.08f, size.height * 0.62f),
                )
                drawCircle(
                    washSecondary.copy(alpha = 0.07f),
                    radius = size.width * 0.40f,
                    center = Offset(size.width * 0.88f, size.height * 1.02f),
                )
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 24.dp),
        ) {
            Spacer(Modifier.height(28.dp))
            HeroHeader(mode)
            Spacer(Modifier.height(20.dp))
            ModeSwitcher(
                mode = mode,
                onChange = { newMode ->
                    if (newMode != mode) {
                        mode = newMode
                        vm.clearError()
                    }
                },
            )
            Spacer(Modifier.height(20.dp))

            AnimatedContent(
                targetState = mode,
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(140)) },
                label = "authMode",
            ) { targetMode ->
                Column {
                    if (targetMode == OnboardingMode.SignUp) {
                        SignUpProfileSection(
                            normalized = normalized,
                            username = username,
                            displayName = displayName,
                            bio = bio,
                            emoji = emoji,
                            colorHex = colorHex,
                            usernameError = usernameError,
                            interests = interests,
                            onDisplayName = { displayName = it.take(24) },
                            onUsername = { username = it },
                            onBio = { bio = it.take(120) },
                            onEmoji = { emoji = it },
                            onColor = { colorHex = it },
                            onToggleInterest = { tag ->
                                interests = if (tag in interests) interests - tag
                                else if (interests.size < 5) interests + tag else interests
                            },
                        )
                        Spacer(Modifier.height(24.dp))
                    }
                    EmailPasswordSection(
                        mode = targetMode,
                        email = email,
                        password = password,
                        busy = busy,
                        error = error,
                        canSubmit = canSubmit,
                        onEmail = { email = it.trim() },
                        onPassword = { password = it },
                        onSubmit = submit,
                    )
                }
            }
            Spacer(Modifier.height(36.dp))
        }
    }
}

// ---------------------------------------------------------------------------
// Header
// ---------------------------------------------------------------------------

@Composable
private fun HeroHeader(mode: OnboardingMode) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        // Glow ring + avatar circle
        Box(
            modifier = Modifier
                .size(116.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(86.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) { Text("🐙", fontSize = 42.sp) }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            "OctoBot",
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            if (mode == OnboardingMode.SignIn) "Welcome back — your questions await 👋"
            else "Make your own anonymous Q&A page",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (mode == OnboardingMode.SignIn) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 14.dp),
            ) {
                Pill("🤫 Anonymous")
                Pill("✨ Fun")
                Pill("🎉 Free")
            }
        }
    }
}

@Composable
private fun Pill(text: String) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---------------------------------------------------------------------------
// Mode switcher (segmented pill)
// ---------------------------------------------------------------------------

@Composable
private fun ModeSwitcher(mode: OnboardingMode, onChange: (OnboardingMode) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .padding(4.dp),
    ) {
        ModeTab("Sign in", selected = mode == OnboardingMode.SignIn, modifier = Modifier.weight(1f)) { onChange(OnboardingMode.SignIn) }
        ModeTab("Create account", selected = mode == OnboardingMode.SignUp, modifier = Modifier.weight(1f)) { onChange(OnboardingMode.SignUp) }
    }
}

@Composable
private fun ModeTab(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val bg by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        label = "tabBg",
    )
    val fg by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "tabFg",
    )
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = fg)
    }
}

// ---------------------------------------------------------------------------
// Sign-up: profile section
// ---------------------------------------------------------------------------

@Composable
private fun SignUpProfileSection(
    normalized: String,
    username: String,
    displayName: String,
    bio: String,
    emoji: String,
    colorHex: String,
    usernameError: String?,
    interests: List<String>,
    onDisplayName: (String) -> Unit,
    onUsername: (String) -> Unit,
    onBio: (String) -> Unit,
    onEmoji: (String) -> Unit,
    onColor: (String) -> Unit,
    onToggleInterest: (String) -> Unit,
) {
    // Live preview of the profile card
    val preview = User(
        id = "u_me",
        username = normalized.ifEmpty { "you" },
        displayName = displayName.ifEmpty { "Your name" },
        emoji = emoji,
        colorHex = colorHex,
        bio = bio.ifEmpty { "Your bio goes here" },
    )
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            UserAvatar(preview, 72.dp)
            Spacer(Modifier.height(10.dp))
            Text(preview.displayName, style = MaterialTheme.typography.titleLarge)
            Text("@${preview.username}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(6.dp))
            Text(preview.bio, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            Text(
                askPageUrl(preview.username),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
    }

    Spacer(Modifier.height(20.dp))
    FriendlyField(
        value = displayName,
        onValueChange = onDisplayName,
        label = "Display name",
    )
    Spacer(Modifier.height(12.dp))
    FriendlyField(
        value = username,
        onValueChange = onUsername,
        label = "Username",
        leadingIcon = null,
        leadingText = "@",
        isError = usernameError != null,
        supportingText = usernameError,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None),
    )
    Spacer(Modifier.height(12.dp))
    FriendlyField(
        value = bio,
        onValueChange = onBio,
        label = "Bio (optional)",
        minLines = 2,
    )

    Spacer(Modifier.height(16.dp))
    Text(
        "Interests — pick up to 5 (${interests.size}/5)",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onBackground,
    )
    Spacer(Modifier.height(2.dp))
    Text(
        "Your Home feed and Clubs open tuned to these.",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(8.dp))
    TagPicker(selected = interests, onToggle = onToggleInterest)

    Spacer(Modifier.height(16.dp))
    Text("Avatar", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onBackground)
    Spacer(Modifier.height(8.dp))
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        AVATAR_EMOJIS.forEach { e ->
            val selected = e == emoji
            Box(
                modifier = Modifier
                    .padding(end = 8.dp)
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(
                        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                        else MaterialTheme.colorScheme.surfaceVariant,
                    )
                    .border(
                        width = if (selected) 2.dp else 0.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                        shape = CircleShape,
                    )
                    .clickable { onEmoji(e) },
                contentAlignment = Alignment.Center,
            ) { Text(e, fontSize = 20.sp) }
        }
    }

    Spacer(Modifier.height(16.dp))
    Text("Color", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onBackground)
    Spacer(Modifier.height(8.dp))
    Row {
        AVATAR_COLORS.forEach { c ->
            val selected = c == colorHex
            Box(
                modifier = Modifier
                    .padding(end = 10.dp)
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(
                        if (selected) MaterialTheme.colorScheme.onSurface
                        else Color.Transparent,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(parseHexColor(c))
                        .clickable { onColor(c) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) Text("✓", color = Color.White, fontSize = 13.sp)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Email + password (shared by both modes) + submit + error + privacy note
// ---------------------------------------------------------------------------

@Composable
private fun EmailPasswordSection(
    mode: OnboardingMode,
    email: String,
    password: String,
    busy: Boolean,
    error: String?,
    canSubmit: Boolean,
    onEmail: (String) -> Unit,
    onPassword: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    var showPassword by rememberSaveable { mutableStateOf(false) }

    FriendlyField(
        value = email,
        onValueChange = onEmail,
        label = "Email",
        leadingIcon = Icons.Filled.Email,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
    )
    Spacer(Modifier.height(12.dp))
    FriendlyField(
        value = password,
        onValueChange = onPassword,
        label = if (mode == OnboardingMode.SignUp) "Password (min 6 characters)" else "Password",
        leadingIcon = Icons.Filled.Lock,
        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { if (canSubmit && !busy) onSubmit() }),
        trailingIcon = {
            IconButton(onClick = { showPassword = !showPassword }) {
                Icon(
                    if (showPassword) VisibilityOffIcon else VisibilityIcon,
                    contentDescription = if (showPassword) "Hide password" else "Show password",
                )
            }
        },
    )

    if (error != null) {
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.errorContainer)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Filled.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
        }
    }

    Spacer(Modifier.height(20.dp))
    Button(
        onClick = onSubmit,
        enabled = canSubmit && !busy,
        shape = CircleShape,
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp),
    ) {
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                color = MaterialTheme.colorScheme.onPrimary,
                strokeWidth = 2.dp,
            )
            Spacer(Modifier.width(10.dp))
            Text("Please wait…")
        } else {
            Text(
                if (mode == OnboardingMode.SignIn) "Sign in"
                else "Create my profile",
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp),
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            Icons.Filled.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(13.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            "Your email stays private — others only ever see your username.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ---------------------------------------------------------------------------
// Shared field style: rounded, filled-until-focused, friendly
// ---------------------------------------------------------------------------

@Composable
private fun FriendlyField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    leadingText: String? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    isError: Boolean = false,
    supportingText: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        leadingIcon = when {
            leadingIcon != null -> { { Icon(leadingIcon, contentDescription = null) } }
            leadingText != null -> { { Text(leadingText, style = MaterialTheme.typography.titleMedium) } }
            else -> null
        },
        trailingIcon = trailingIcon,
        singleLine = singleLine,
        minLines = minLines,
        isError = isError,
        supportingText = supportingText?.let { { Text(it) } },
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        visualTransformation = visualTransformation,
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = Color.Transparent,
        ),
        modifier = modifier.fillMaxWidth(),
    )
}

private val USERNAME_REGEX = Regex("^[a-z0-9_]{3,16}$")

// Visibility toggle icons (not in the core icon set — embedded directly).
private val VisibilityIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "Visibility",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        pathData = addPathNodes(
            "M12 4.5C7 4.5 2.73 7.61 1 12c1.73 4.39 6 7.5 11 7.5s9.27-3.11 11-7.5c-1.73-4.39-6-7.5-11-7.5zM12 17c-2.76 0-5-2.24-5-5s2.24-5 5-5 5 2.24 5 5-2.24 5-5 5zm0-8c-1.66 0-3 1.34-3 3s1.34 3 3 3 3-1.34 3-3-1.34-3-3-3z",
        ),
        fill = SolidColor(Color.Black),
    ).build()
}

private val VisibilityOffIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "VisibilityOff",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        pathData = addPathNodes(
            "M12 7c2.76 0 5 2.24 5 5 0 .65-.13 1.26-.36 1.83l2.92 2.92c1.51-1.26 2.7-2.89 3.43-4.75-1.73-4.39-6-7.5-11-7.5-1.4 0-2.74.25-3.98.7l2.16 2.16C10.74 7.13 11.35 7 12 7zM2 4.27l2.28 2.28.46.46C3.08 8.3 1.78 10.02 1 12c1.73 4.39 6 7.5 11 7.5 1.55 0 3.03-.3 4.38-.84l.42.42L19.73 22 21 20.73 3.27 3 2 4.27zM7.53 9.8l1.55 1.55c-.05.21-.08.43-.08.65 0 1.66 1.34 3 3 3 .22 0 .44-.03.65-.08l1.55 1.55c-.67.33-1.41.53-2.2.53-2.76 0-5-2.24-5-5 0-.79.2-1.53.53-2.2zm4.31-.78l3.15 3.15.02-.16c0-1.66-1.34-3-3-3l-.17.01z",
        ),
        fill = SolidColor(Color.Black),
    ).build()
}
