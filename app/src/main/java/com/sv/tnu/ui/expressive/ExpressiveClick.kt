package com.sv.tnu.ui.expressive

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer

/** Apply before the card's shadow, border and background so they scale together. */
fun Modifier.expressiveClickable(
    enabled: Boolean = true,
    onClick: () -> Unit,
): Modifier = pressFeedback(enabled, onClick)

fun Modifier.expressiveCombinedClickable(
    onClick: () -> Unit,
    onLongClick: () -> Unit,
): Modifier = pressFeedback(true, onClick, onLongClick)

/** Plain text and table rows stay aligned while pressed. */
fun Modifier.fadeClickable(
    enabled: Boolean = true,
    onClick: () -> Unit,
): Modifier = pressFeedback(enabled, onClick, fade = true)

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun Modifier.pressFeedback(
    enabled: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    fade: Boolean = false,
): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val active = enabled && pressed
    val feedback = animateFloatAsState(
        targetValue = when {
            !active -> 1f
            fade -> 0.48f
            else -> 0.975f
        },
        animationSpec = if (fade) tween(durationMillis = if (active) 65 else 220)
            else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "pressFeedback",
    )
    // Keep hit testing at the original size. The layer provides all visual feedback.
    val target = if (onLongClick == null) {
        clickable(
            enabled = enabled,
            interactionSource = interaction,
            indication = null,
            onClick = onClick,
        )
    } else {
        combinedClickable(
            enabled = enabled,
            interactionSource = interaction,
            indication = null,
            onClick = onClick,
            onLongClick = onLongClick,
        )
    }
    target.graphicsLayer {
        alpha = if (fade) feedback.value else 1f
        scaleX = if (fade) 1f else feedback.value
        scaleY = scaleX
    }
}
