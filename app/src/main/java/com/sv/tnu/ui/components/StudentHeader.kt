package com.sv.tnu.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sv.tnu.ui.TimetableViewModel
import com.sv.tnu.ui.expressive.fadeClickable
import com.sv.tnu.ui.glass.LocalGlassConfig

@Composable
internal fun StudentHeader(
    viewModel: TimetableViewModel,
    showHomeIcon: Boolean,
    backButtonScale: Float = 1f,
    onBack: () -> Unit,
    onHomeInfo: () -> Unit = {},
    refreshingOverride: Boolean? = null,
    onRefresh: () -> Unit = { viewModel.refresh() },
    backEnabled: Boolean = true,
) {
    val isDark = LocalGlassConfig.current.dark
    val avatarPath by viewModel.avatarPath.collectAsStateWithLifecycle()
    val availableSemesters by viewModel.availableSemesters.collectAsStateWithLifecycle()
    val selectedSemesters by viewModel.selectedSemesters.collectAsStateWithLifecycle()
    val timetableRefreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val refreshing = refreshingOverride ?: timetableRefreshing

    val refreshTransition = rememberInfiniteTransition(label = "student-header-refresh")
    val refreshAngle by refreshTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(animation = tween(1_000, easing = LinearEasing)),
        label = "student-header-refresh-angle",
    )

    AppHeaderRow(height = 64.dp) {
        AppHeaderCircle(isDark = isDark, size = 42.dp) {
            UserAvatar(
                avatarPath = avatarPath,
                defaultIcon = Icons.Default.Person,
                modifier = Modifier.size(42.dp),
                iconSize = 22.dp,
                contentDescription = "Ảnh đại diện sinh viên",
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = viewModel.studentId.ifBlank { "Chưa có MSSV" }.uppercase(java.util.Locale.ROOT),
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Normal),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            SemesterMenu(
                available = availableSemesters,
                selected = selectedSemesters,
                enabled = !refreshing && !timetableRefreshing,
                isDark = isDark,
                onSelectionChange = viewModel::setSelectedSemesters,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        AppHeaderCircle(
            isDark = isDark,
            size = 40.dp,
            enabled = !refreshing,
            onClick = onRefresh,
        ) {
            Icon(
                imageVector = Icons.Default.Refresh,
                contentDescription = "Đồng bộ",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp).rotate(if (refreshing) refreshAngle else 0f),
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            modifier = Modifier.graphicsLayer {
                scaleX = backButtonScale
                scaleY = backButtonScale
            },
        ) {
            AppHeaderCircle(
                isDark = isDark,
                size = 40.dp,
                enabled = backEnabled,
                onClick = { if (showHomeIcon) onHomeInfo() else onBack() },
            ) {
                if (showHomeIcon) {
                    Icon(
                        imageVector = Icons.Default.EventAvailable,
                        contentDescription = "Xuất lịch",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = "Quay lại",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SemesterMenu(
    available: List<Int>,
    selected: Set<Int>,
    enabled: Boolean,
    isDark: Boolean,
    onSelectionChange: (Set<Int>) -> Unit,
) {
    // The view model stores all terms as an empty set. Keep individual checks
    // while open, even after the last term is added, so it can be toggled off.
    var openSelection by remember(available, enabled) { mutableStateOf<Set<Int>?>(null) }
    val expanded = openSelection != null
    val checked = openSelection ?: selected
    val colors = MaterialTheme.colorScheme
    val arrowAngle by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(160),
        label = "semesterArrow",
    )
    val tint by animateColorAsState(
        targetValue = if (expanded) colors.primary else colors.onBackground.copy(alpha = 0.62f),
        animationSpec = tween(140),
        label = "semesterLabel",
    )

    // Anchor to the semester line itself, not the full header or student ID.
    Box {
        Row(
            modifier = Modifier.fadeClickable(enabled = enabled) { openSelection = selected },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (selected.isEmpty()) "Học kỳ: Tất cả"
                    else "Học kỳ: ${selected.sorted().joinToString(" // ")}",
                modifier = Modifier.weight(1f, fill = false),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelSmall,
                color = tint,
            )
            Icon(
                Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(16.dp).rotate(arrowAngle),
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { openSelection = null },
            // Compensate for the 8dp outer and 12dp inner row padding.
            offset = DpOffset(x = (-20).dp, y = 2.dp),
            modifier = Modifier.width(196.dp).heightIn(max = 304.dp),
            shape = RoundedCornerShape(20.dp),
            containerColor = if (isDark) Color(0xF5202836) else Color(0xF5F4F9FF),
            tonalElevation = 0.dp,
            shadowElevation = 8.dp,
            border = BorderStroke(1.dp, Color.White.copy(alpha = if (isDark) 0.14f else 0.85f)),
        ) {
            SemesterOption("Tất cả", checked.isEmpty()) {
                openSelection = emptySet()
                onSelectionChange(emptySet())
            }
            if (available.isNotEmpty()) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    color = colors.outlineVariant.copy(alpha = 0.5f),
                )
            }
            available.forEach { term ->
                SemesterOption("Học kỳ $term", term in checked) {
                    val current = openSelection ?: return@SemesterOption
                    val next = if (term in current) current - term else current + term
                    openSelection = next
                    onSelectionChange(next)
                }
            }
        }
    }
}

@Composable
private fun SemesterOption(label: String, checked: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val background by animateColorAsState(
        targetValue = colors.primary.copy(alpha = if (checked) 0.11f else 0f),
        animationSpec = tween(130),
        label = "semesterHighlight",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .heightIn(min = 48.dp)
            .background(background, RoundedCornerShape(12.dp))
            .semantics { selected = checked }
            .fadeClickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = if (checked) colors.primary else colors.onSurface,
            fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
        )
        if (checked) {
            Icon(
                Icons.Default.Check,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
