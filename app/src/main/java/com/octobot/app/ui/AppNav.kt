package com.octobot.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.octobot.app.DeeplinkHolder
import com.octobot.app.MainViewModel
import com.octobot.app.data.AppState
import kotlinx.coroutines.launch

// Chat-bubble icon (not in the core icon set — embedded directly).
private val ChatBubbleIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "ChatBubble",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        pathData = addPathNodes("M20 2H4c-1.1 0-2 .9-2 2v18l4-4h14c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2z"),
        fill = SolidColor(Color.Black),
    ).build()
}

// People icon (material "group" — not in the core set).
private val PeopleIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "People",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        pathData = addPathNodes(
            "M16 11c1.66 0 2.99-1.34 2.99-3S17.66 5 16 5c-1.66 0-3 1.34-3 3s1.34 3 3 3zm-8 0c1.66 0 2.99-1.34 2.99-3S9.66 5 8 5C6.34 5 5 6.34 5 8s1.34 3 3 3zm0 2c-2.33 0-7 1.17-7 3.5V19h14v-2.5c0-2.33-4.67-3.5-7-3.5zm8 0c-.29 0-.62.02-.97.05 1.16.84 1.97 1.97 1.97 3.45V19h6v-2.5c0-2.33-4.67-3.5-7-3.5z",
        ),
        fill = SolidColor(Color.Black),
    ).build()
}

@Composable
fun OctoBotApp(vm: MainViewModel = viewModel()) {
    val state by vm.state.collectAsState()
    val initialized by vm.initialized.collectAsState()
    val nav = rememberNavController()

    // Wait for the persisted session to be restored before deciding where to go.
    if (!initialized) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val loggedIn = state.myUser != null
    LaunchedEffect(loggedIn) {
        when (nav.currentDestination?.route) {
            "onboarding" -> if (loggedIn) nav.navigate("main") { popUpTo("onboarding") { inclusive = true } }
            "main" -> if (!loggedIn) nav.navigate("onboarding") { popUpTo("main") { inclusive = true } }
        }
        if (loggedIn) vm.registerPush(nav.context.applicationContext)
    }

    // Deep links from notification taps: "main:<tabIndex>".
    var initialTab by remember { mutableIntStateOf(0) }
    LaunchedEffect(loggedIn) {
        if (loggedIn) {
            DeeplinkHolder.pending?.let { dl ->
                if (dl.startsWith("main:")) {
                    initialTab = dl.removePrefix("main:").toIntOrNull() ?: 0
                }
                DeeplinkHolder.pending = null
            }
        }
    }

    NavHost(
        navController = nav,
        startDestination = if (loggedIn) "main" else "onboarding",
    ) {
        composable("onboarding") { OnboardingScreen(vm = vm) }
        composable("main") {
            MainScreen(
                vm = vm,
                state = state,
                initialTab = initialTab,
                onOpenChat = { cid, peerId -> nav.navigate("chat/$cid/${peerId ?: "none"}") },
                onOpenSettings = { nav.navigate("settings") },
                onOpenRooms = { nav.navigate("rooms") },
                onOpenRoom = { id -> nav.navigate("room/$id") },
                onOpenPerson = { id -> nav.navigate("person/$id") },
            )
        }
        composable("settings") {
            SettingsScreen(vm = vm, onBack = { nav.popBackStack() })
        }
        composable("person/{userId}") { entry ->
            val userId = entry.arguments?.getString("userId") ?: return@composable
            PersonProfileScreen(
                personId = userId,
                vm = vm,
                onBack = { nav.popBackStack() },
                onOpenChat = { cid, peerId -> nav.navigate("chat/$cid/${peerId ?: "none"}") },
            )
        }
        composable("rooms") {
            RoomsScreen(
                vm = vm,
                onBack = { nav.popBackStack() },
                onOpenRoom = { id -> nav.navigate("room/$id") },
            )
        }
        composable("room/{roomId}") { entry ->
            val roomId = entry.arguments?.getString("roomId") ?: return@composable
            RoomScreen(
                roomId = roomId,
                vm = vm,
                onBack = { nav.popBackStack() },
            )
        }
        composable("chat/{cid}/{peerId}") { entry ->
            val cid = entry.arguments?.getString("cid") ?: return@composable
            val peerId = entry.arguments?.getString("peerId")?.takeIf { it != "none" }
            ChatScreen(
                vm = vm,
                conversationId = cid,
                peerId = peerId,
                onBack = { nav.popBackStack() },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    vm: MainViewModel,
    state: AppState,
    initialTab: Int = 0,
    onOpenChat: (conversationId: String, peerId: String?) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenRooms: () -> Unit,
    onOpenRoom: (roomId: String) -> Unit,
    onOpenPerson: (userId: String) -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val pendingCount = remember(state.questions, state.myUser) {
        state.myUser?.let { me -> state.questions.count { it.toUserId == me.id && it.answerText.isEmpty() } } ?: 0
    }

    // Surface action errors (ask/answer/like) as snackbars.
    val error by vm.error.collectAsState()
    LaunchedEffect(error) {
        error?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearError()
        }
    }

    val tabs = listOf(
        Triple("Home", Icons.Filled.Home, 0),
        Triple("People", PeopleIcon, 0),
        Triple("Inbox", Icons.Filled.Email, pendingCount),
        Triple("Chats", ChatBubbleIcon, state.conversations.sumOf { it.unread }),
        Triple("Profile", Icons.Filled.Person, 0),
    )

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("OctoBot", style = MaterialTheme.typography.titleLarge) },
                actions = {
                    if (tab == 4) {
                        IconButton(onClick = onOpenSettings) {
                            Icon(Icons.Filled.Settings, contentDescription = "Settings")
                        }
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { index, (label, icon, badge) ->
                    NavigationBarItem(
                        selected = tab == index,
                        onClick = { tab = index },
                        icon = {
                            if (badge > 0) {
                                BadgedBox(badge = { Badge { Text("$badge") } }) {
                                    Icon(icon, contentDescription = label)
                                }
                            } else {
                                Icon(icon, contentDescription = label)
                            }
                        },
                        label = { Text(label) },
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding)) {
            when (tab) {
                0 -> FeedScreen(
                    state = state,
                    vm = vm,
                    snackbarHostState = snackbarHostState,
                    scope = scope,
                    onOpenChat = onOpenChat,
                    onOpenRooms = onOpenRooms,
                    onOpenRoom = onOpenRoom,
                )
                1 -> AskScreen(
                    state = state,
                    vm = vm,
                    snackbarHostState = snackbarHostState,
                    scope = scope,
                    onOpenChat = onOpenChat,
                    onOpenPerson = onOpenPerson,
                )
                2 -> InboxScreen(state = state, vm = vm, snackbarHostState = snackbarHostState, scope = scope)
                3 -> ChatsScreen(state = state, onOpenChat = onOpenChat)
                4 -> ProfileScreen(state = state, vm = vm, snackbarHostState = snackbarHostState, scope = scope)
            }
        }
    }
}
