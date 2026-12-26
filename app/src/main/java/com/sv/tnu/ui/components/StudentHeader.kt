package com.sv.tnu.ui.components

import com.sv.tnu.ui.expressive.fadeClickable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sv.tnu.ui.TimetableViewModel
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

    var showSemesterOptions by remember { mutableStateOf(false) }
    var draftSemesters by remember { mutableStateOf<Set<Int>>(emptySet()) }

    val refreshTransition = rememberInfiniteTransition(label = "student-header-refresh")
    val refreshAngle by refreshTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(animation = tween(1_000, easing = LinearEasing)),
        label = "student-header-refresh-angle",
    )

    if (showSemesterOptions) {
        AppDialog(
            onDismissRequest = { showSemesterOptions = false },
            title = { Text("Hiển thị học kỳ") },
            scrollContent = false,
            showClose = false,
            text = {
                Column {
                    Row(
                        modifier = Modifier.fadeClickable { draftSemesters = emptySet() },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = draftSemesters.isEmpty(),
                            onClick = { draftSemesters = emptySet() },
                        )
                        Text("Tất cả")
                    }
                    LazyColumn(
                        modifier = Modifier.weight(1f, fill = false).heightIn(max = 300.dp),
                    ) {
                        items(availableSemesters, key = { it }) { term ->
                            val checked = term in draftSemesters
                            val toggle = {
                                draftSemesters = if (checked) draftSemesters - term else draftSemesters + term
                            }
                            Row(
                                modifier = Modifier.fadeClickable { toggle() },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked = checked, onCheckedChange = { toggle() })
                                Text("Học kỳ $term")
                            }
                        }
                    }
                    Text(
                        "Chỉ lọc lịch đang hiển thị. App vẫn tự đồng bộ tất cả học kỳ.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                AppDialogPrimaryButton(onClick = {
                    viewModel.setSelectedSemesters(draftSemesters)
                    showSemesterOptions = false
                }) { Text("Áp dụng") }
            },
            dismissButton = {
                AppDialogSecondaryButton(onClick = { showSemesterOptions = false }) { Text("Đóng") }
            },
        )
    }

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
            Text(
                text = if (selectedSemesters.isEmpty()) "Học kỳ: Tất cả ▾"
                    else "Học kỳ: ${selectedSemesters.sorted().joinToString(" // ")} ▾",
                modifier = Modifier.fadeClickable(enabled = !refreshing) {
                    draftSemesters = selectedSemesters
                    showSemesterOptions = true
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.62f),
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
        androidx.compose.foundation.layout.Box(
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
