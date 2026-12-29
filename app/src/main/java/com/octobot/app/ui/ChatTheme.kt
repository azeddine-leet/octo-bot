package com.octobot.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * "Lantern Tide" — the chat's visual identity.
 * My messages are bioluminescent ink (violet with a faint pink warp);
 * theirs are warm lantern-light on the seabed. The only two colors added
 * beyond the brand palette: Lantern Sand (theirs) and Signal Rose (recording).
 */
object LanternTide {

    /** Warm blush fill for the other person's bubbles (paper-lantern pink). */
    @Composable
    fun blushRose(): Color =
        if (isSystemInDarkTheme()) Color(0xFF3A2A2F) else Color(0xFFF9E8ED)

    /** AA-safe rose for the recording dot / destructive accents. */
    @Composable
    fun signalRose(): Color =
        if (isSystemInDarkTheme()) Color(0xFFFFB1C7) else Color(0xFFB3264A)

    /**
     * Signature "Ink Bloom": a static diagonal gradient over outgoing bubbles —
     * violet lifts at the top like bioluminescence, a faint pink warp at the
     * tail. Never applied to media pixels.
     */
    @Composable
    fun inkBloom(): Brush {
        val primary = MaterialTheme.colorScheme.primary
        val secondary = MaterialTheme.colorScheme.secondary
        val dark = isSystemInDarkTheme()
        return Brush.linearGradient(
            colors = listOf(
                primary.copy(alpha = if (dark) 0.18f else 0.15f),
                primary.copy(alpha = 0f),
                secondary.copy(alpha = if (dark) 0.10f else 0.08f),
            ),
            start = Offset.Zero,
            end = Offset.Infinite,
        )
    }
}

/** Where a bubble sits inside a sender run — drives the organic corner radii. */
enum class BubblePosition { Single, First, Middle, Last }

/** "Drifting bell" corners: asymmetric, mine mirrored against theirs. */
fun bubbleCorners(mine: Boolean, position: BubblePosition): androidx.compose.foundation.shape.RoundedCornerShape {
    val r = 14.dp
    return when (position) {
        BubblePosition.Single ->
            if (mine) androidx.compose.foundation.shape.RoundedCornerShape(14.dp, 22.dp, 6.dp, 16.dp)
            else androidx.compose.foundation.shape.RoundedCornerShape(22.dp, 14.dp, 16.dp, 6.dp)
        BubblePosition.First ->
            if (mine) androidx.compose.foundation.shape.RoundedCornerShape(14.dp, 22.dp, 14.dp, 14.dp)
            else androidx.compose.foundation.shape.RoundedCornerShape(22.dp, 14.dp, 14.dp, 14.dp)
        BubblePosition.Middle -> androidx.compose.foundation.shape.RoundedCornerShape(r)
        BubblePosition.Last ->
            if (mine) androidx.compose.foundation.shape.RoundedCornerShape(14.dp, 14.dp, 6.dp, 14.dp)
            else androidx.compose.foundation.shape.RoundedCornerShape(14.dp, 14.dp, 14.dp, 6.dp)
    }
}
