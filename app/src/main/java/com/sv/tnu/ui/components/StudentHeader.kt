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
import androidx.compose.foundation.shape.CircleShape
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
    // An empty saved filter means every available term, not zero checked rows.
    val allTerms = remember(available) { available.toSet() }
    val allChecked = selected.isEmpty() || (allTerms.isNotEmpty() && selected.containsAll(allTerms))
    val checkedTerms = if (allChecked) allTerms else selected
    var expanded by remember(available, enabled) { mutableStateOf(false) }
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
            modifier = Modifier.fadeClickable(enabled = enabled) { expanded = true },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (allChecked) "Học kỳ: Tất cả"
                    else "Học kỳ: ${checkedTerms.sorted().joinToString("+")}",
                modifier = Modifier.weight(1f, fill = false),
                maxLines = 2,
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
            onDismissRequest = { expanded = false },
            // Align the labels with the header text while keeping the menu close to its anchor.
            offset = DpOffset(x = (-16).dp, y = 2.dp),
            modifier = Modifier.width(176.dp).heightIn(max = 304.dp),
            shape = RoundedCornerShape(18.dp),
            containerColor = if (isDark) colors.surfaceContainerHigh else Color.White.copy(alpha = 0.97f),
            tonalElevation = 0.dp,
            shadowElevation = 4.dp,
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.28f)),
        ) {
            SemesterOption("Tất cả", allChecked) {
                onSelectionChange(emptySet())
            }
            if (available.isNotEmpty()) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = colors.outlineVariant.copy(alpha = 0.45f),
                )
            }
            available.forEach { term ->
                SemesterOption("Học kỳ $term", term in checkedTerms) {
                    val next = if (term in checkedTerms) checkedTerms - term else checkedTerms + term
                    // Keep the final check instead of accidentally selecting every term.
                    if (next.isNotEmpty()) onSelectionChange(next)
                }
            }
        }
    }
}

@Composable
private fun SemesterOption(label: String, checked: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val tint by animateColorAsState(
        targetValue = if (checked) colors.primary else colors.onSurface,
        animationSpec = tween(140),
        label = "semesterOptionTint",
    )
    val progress = animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = tween(140),
        label = "semesterCheck",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .fadeClickable(onClick = onClick)
            .semantics { selected = checked }
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = tint,
            fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
        )
        Icon(
            imageVector = Icons.Default.Check,
            contentDescription = null,
            tint = colors.onPrimary,
            modifier = Modifier
                .size(18.dp)
                .graphicsLayer {
                    alpha = progress.value
                    scaleX = 0.75f + 0.25f * progress.value
                    scaleY = scaleX
                }
                .background(colors.primary, CircleShape)
                .padding(2.dp),
        )
    }
}
