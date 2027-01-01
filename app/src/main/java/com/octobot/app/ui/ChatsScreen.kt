package com.octobot.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Badge
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.octobot.app.data.AppState
import com.octobot.app.data.User

private const val ONLINE_WINDOW_MS = 3 * 60_000L

/** My DM conversations: peer, last message, unread badge. */
@Composable
fun ChatsScreen(state: AppState, onOpenChat: (conversationId: String, peerId: String?) -> Unit) {
    val conversations = state.conversations.sortedByDescending { it.lastMessageAt ?: 0L }
    if (conversations.isEmpty()) {
        EmptyState("No conversations yet — find someone and say hi 💬", "💬")
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Text("Messages", style = MaterialTheme.typography.titleMedium) }
        items(conversations, key = { it.id }) { c ->
            // Anonymous chats mask the initiator from the recipient and are
            // always their own thread, labeled with the stranger handle.
            val masked = c.anonymous && !c.revealed && !c.iAmInitiator
            val name = if (masked) "👽 Unknown #${c.anonHandle ?: "?"}" else (c.peerDisplayName ?: "Unknown")
            val emoji = if (masked) "👽" else (c.peerEmoji ?: "👤")
            val color = if (masked) "#6A4DF4" else (c.peerColorHex ?: "#6A4DF4")
            val online = !masked && c.peerLastActiveAt != null &&
                System.currentTimeMillis() - c.peerLastActiveAt < ONLINE_WINDOW_MS
            val myLastRead = c.lastMessageMine && c.lastMessageAt != null &&
                c.peerLastReadAt != null && c.lastMessageAt <= c.peerLastReadAt
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenChat(c.id, c.peerId) },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        UserAvatar(
                            user = User(c.peerId ?: "anon", c.peerUsername ?: "anonymous", name, emoji, color, ""),
                            size = 44.dp,
                        )
                        if (online) {
                            Box(
                                Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF2FA95C))
                                    .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(name, style = MaterialTheme.typography.titleSmall)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (c.lastMessageMine && c.lastMessageAt != null) {
                                Text(
                                    if (myLastRead) "✓✓" else "✓",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (myLastRead) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.width(5.dp))
                            }
                            Text(
                                c.lastMessageText ?: "Say hi 👋",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        c.lastMessageAt?.let { at ->
                            Text(
                                timeAgo(at),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (c.unread > 0) {
                            Spacer(Modifier.size(4.dp))
                            Badge { Text("${c.unread}") }
                        }
                    }
                }
            }
        }
    }
}
