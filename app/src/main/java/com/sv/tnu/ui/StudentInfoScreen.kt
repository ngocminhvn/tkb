package com.sv.tnu.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sv.tnu.grades.GradeRepository
import com.sv.tnu.ui.components.AppSummaryCard
import com.sv.tnu.ui.expressive.expressiveClickable
import com.sv.tnu.ui.glass.LocalGlassConfig
import com.sv.tnu.ui.theme.AppCardDefaults

@Composable
internal fun StudentInfoScreen(
    viewModel: TimetableViewModel,
    topBar: @Composable () -> Unit,
    contentPadding: PaddingValues,
) {
    val profile by viewModel.studentInfo.collectAsStateWithLifecycle()
    val name by viewModel.studentName.collectAsStateWithLifecycle()
    val failed by viewModel.infoFailed.collectAsStateWithLifecycle()
    val exams by viewModel.examCount.collectAsStateWithLifecycle()
    val cached by GradeRepository.cachedTranscript.collectAsStateWithLifecycle()
    val overview = cached?.takeIf { it.first == viewModel.studentId }?.second?.overview
    val info = profile
    val largeText = LocalDensity.current.fontScale > 1.2f
    Scaffold(topBar = topBar, containerColor = Color.Transparent) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp)
                .verticalScroll(rememberScrollState()).padding(contentPadding).padding(top = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppSummaryCard(isDark = LocalGlassConfig.current.dark, padding = 16.dp) {
                Column(Modifier.fillMaxWidth()) {
                    Text(
                        info?.name ?: name?.takeIf { it.isNotBlank() } ?: "Thông tin sinh viên",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    val subtitle = listOfNotNull(info?.className, info?.status)
                        .filter { it.isNotBlank() }.joinToString("  •  ")
                    if (subtitle.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(subtitle, style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(16.dp))
                    val gpa = overview?.dtbTichLuy4.displayValue()
                    val credits = overview?.soTinChiTichLuy.displayValue()
                    val sessions = "${exams.scheduled} buổi"
                    if (largeText) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ProfileField("GPA tích lũy", gpa)
                            ProfileField("Tín chỉ đạt", credits)
                            ProfileField("Lịch thi", sessions)
                        }
                    } else {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatItem(Modifier.weight(1f), "GPA tích lũy", gpa)
                            StatItem(Modifier.weight(1f), "Tín chỉ đạt", credits)
                            StatItem(Modifier.weight(1f), "Lịch thi", sessions)
                        }
                    }
                }
            }
            if (failed) {
                Text(
                    if (info == null) "Chưa tải được hồ sơ. Nhấn làm mới để thử lại."
                    else "Đang hiển thị hồ sơ đã lưu.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (info != null) {
                if (listOf(info.id, info.name, info.status,
                        info.birthDate, info.gender, info.phone, info.identityNumber,
                        info.ethnicity, info.religion, info.birthPlace, info.nationality,
                        info.email, info.secondEmail, info.address).any { it.isNotBlank() }) {
                    ProfileGroup("Thông tin cá nhân", collapsed = true) {
                        ProfileField("Mã SV", info.id)
                        ProfileField("Tên sinh viên", info.name)
                        ProfileField("Ngày sinh", info.birthDate)
                        ProfileField("Giới tính", info.gender)
                        ProfileField("Trạng thái", info.status)
                        ProfileField("Điện thoại", info.phone)
                        ProfileField("CMND/CCCD", info.identityNumber)
                        ProfileField("Dân tộc", info.ethnicity)
                        ProfileField("Tôn giáo", info.religion)
                        ProfileField("Nơi sinh", info.birthPlace)
                        ProfileField("Quốc tịch", info.nationality)
                        ProfileField("Email", info.email)
                        ProfileField("Email 2", info.secondEmail)
                        ProfileField("Địa chỉ", info.address)
                    }
                }
                if (listOf(info.className, info.major, info.specialization,
                        info.faculty, info.program, info.academicYears).any { it.isNotBlank() }) {
                    ProfileGroup("Thông tin khóa học") {
                        ProfileField("Lớp", info.className)
                        ProfileField("Ngành", info.major)
                        ProfileField("Chuyên ngành", info.specialization)
                        ProfileField("Khoa", info.faculty)
                        ProfileField("Bậc hệ đào tạo", info.program)
                        ProfileField("Niên khóa", info.academicYears)
                    }
                }
                if (listOf(info.advisorName, info.advisorId, info.advisorEmail, info.advisorPhone).any { it.isNotBlank() }) {
                    ProfileGroup("Cố vấn học tập") {
                        ProfileField("Họ và tên", info.advisorName)
                        ProfileField("Tài khoản", info.advisorId)
                        ProfileField("Email", info.advisorEmail)
                        ProfileField("Điện thoại", info.advisorPhone)
                    }
                }
            }
        }
    }
}

private fun String?.displayValue() = this?.takeIf { it.isNotBlank() && it != "-" && it != "--" } ?: "—"

@Composable
private fun ProfileGroup(title: String, collapsed: Boolean = false, content: @Composable () -> Unit) {
    var expanded by remember { mutableStateOf(!collapsed) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = AppCardDefaults.shape,
        colors = AppCardDefaults.colors(),
        elevation = AppCardDefaults.elevation(),
        border = AppCardDefaults.border(),
    ) {
        Row(
            Modifier.fillMaxWidth().expressiveClickable(onClick = { expanded = !expanded })
                .heightIn(min = 56.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (expanded) "Thu gọn" else "Mở rộng",
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (expanded) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                content()
            }
        }
    }
}

@Composable
private fun ProfileField(label: String, value: String) {
    if (value.isBlank()) return
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val style = MaterialTheme.typography.bodyMedium
    if (LocalDensity.current.fontScale > 1.2f || value.length > 28) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = muted)
            Text(value, style = style, color = MaterialTheme.colorScheme.onSurface)
        }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(label, Modifier.weight(0.42f), style = style, color = muted)
            Text(value, Modifier.weight(0.58f), style = style, color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.End)
        }
    }
}

@Composable
private fun StatItem(
    modifier: Modifier = Modifier,
    label: String,
    value: String,
) {
    val isDark = com.sv.tnu.ui.glass.LocalGlassConfig.current.dark
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (isDark) Color(0xFF1F2B3B).copy(alpha = 0.75f) else Color.White.copy(alpha = 0.75f))
            .border(
                1.dp,
                if (isDark) Color.White.copy(alpha = 0.12f) else Color(0xFF60A5FA).copy(alpha = 0.20f),
                RoundedCornerShape(14.dp),
            )
            .padding(vertical = 10.dp, horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}
