package com.sv.tnu.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.sv.tnu.data.ExamEntity
import com.sv.tnu.rust.RustScheduleCore
import kotlinx.coroutines.delay

@Composable
internal fun ExamCountdown(exam: ExamEntity) {
    if (exam.isHoanThi) return
    val startsAt = remember(exam.ngayThi, exam.gioBatDau) {
        RustScheduleCore.vietnamEventEpochMillis(exam.ngayThi, exam.gioBatDau)
    } ?: return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var minutes by remember(startsAt) { mutableLongStateOf(remainingExamMinutes(startsAt)) }
    LaunchedEffect(startsAt, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            minutes = remainingExamMinutes(startsAt)
            while (minutes > 0) {
                val untilStart = (startsAt - System.currentTimeMillis()).coerceAtLeast(1)
                delay((untilStart - 1) % 60_000 + 1)
                minutes = remainingExamMinutes(startsAt)
            }
        }
    }
    if (minutes <= 0) return
    val label = when {
        minutes >= 1440 -> "${minutes / 1440} ngày ${minutes % 1440 / 60} giờ"
        minutes >= 60 -> "${minutes / 60} giờ ${minutes % 60} phút"
        else -> "$minutes phút"
    }
    Text("Còn $label đến giờ thi", modifier = Modifier.padding(top = 4.dp),
        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
}

private fun remainingExamMinutes(startsAt: Long): Long =
    (startsAt - System.currentTimeMillis()).coerceAtLeast(0).let { (it + 59_999) / 60_000 }
