package com.sv.tnu.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sv.tnu.ui.expressive.expressiveClickable
import com.sv.tnu.ui.theme.AppCardDefaults

@Composable
internal fun AppHeaderRow(
    modifier: Modifier = Modifier,
    height: Dp = 64.dp,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().then(modifier)
            .statusBarsPadding().height(height).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
internal fun AppHeaderCircle(
    isDark: Boolean,
    size: Dp = 40.dp,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier.size(size)
            .shadow(
                elevation = 3.dp,
                shape = CircleShape,
                spotColor = if (isDark) Color.Black.copy(alpha = 0.4f) else Color(0x18000000),
            )
            .background(if (isDark) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.65f), CircleShape)
            .border(1.dp, if (isDark) Color.White.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.85f), CircleShape)
            .clip(CircleShape)
            .then(if (onClick != null) Modifier.expressiveClickable(enabled = enabled, onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
internal fun AppHeaderIconButton(
    isDark: Boolean,
    icon: ImageVector,
    description: String,
    enabled: Boolean = true,
    rotation: Float? = null,
    onClick: () -> Unit,
) {
    AppHeaderCircle(isDark = isDark, enabled = enabled, onClick = onClick) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(20.dp).then(if (rotation != null) Modifier.rotate(rotation) else Modifier),
        )
    }
}

@Composable
internal fun AppSummaryCard(
    isDark: Boolean,
    padding: Dp,
    content: @Composable () -> Unit,
) {
    val gradient = remember(isDark) {
        Brush.linearGradient(
            if (isDark) listOf(Color(0xFF1B293D), Color(0xFF111927))
            else listOf(Color(0xFFF0FDF4), Color(0xFFE0F2FE)),
        )
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(contentColor = MaterialTheme.colorScheme.onSurface, containerColor = Color.Transparent),
        elevation = AppCardDefaults.elevation(darkDp = 4.dp, lightDp = 2.dp),
    ) {
        Box(
            modifier = Modifier.background(gradient)
                .border(1.dp, if (isDark) Color(0xFFA9C9ED).copy(alpha = 0.28f) else Color(0xFF60A5FA).copy(alpha = 0.25f), RoundedCornerShape(22.dp))
                .padding(padding),
        ) { content() }
    }
}
