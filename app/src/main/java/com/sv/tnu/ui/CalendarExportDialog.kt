package com.sv.tnu.ui

import com.sv.tnu.ui.expressive.fadeClickable
import android.Manifest
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.sv.tnu.data.CachedSchedule
import com.sv.tnu.data.ExamEntity
import com.sv.tnu.rust.RustScheduleCore
import com.sv.tnu.ui.components.AppDialog
import com.sv.tnu.ui.components.AppDialogPrimaryButton
import com.sv.tnu.ui.components.AppDialogSecondaryButton
import java.security.MessageDigest
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val EXPORT_ZONE = "Asia/Ho_Chi_Minh"
private const val MARKER_PREFIX = "[TKB-SV:"
private val calendarPermissions = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)

private data class ExportCalendar(val id: Long, val name: String, val account: String, val type: String) {
    val label: String get() = when (type) {
        "com.google" -> "Google Calendar"
        CalendarContract.ACCOUNT_TYPE_LOCAL -> "Lịch trên thiết bị"
        else -> "Lịch tài khoản"
    }
}
private data class ExportEvent(val marker: String, val title: String, val start: Long, val end: Long,
                               val location: String, val details: String)
private data class ExportResult(val added: Int, val existing: Int, val skipped: Int, val failed: Int)

private fun hasCalendarPermission(context: Context): Boolean = calendarPermissions.all {
    ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
}

private fun writableCalendars(resolver: ContentResolver): List<ExportCalendar> {
    // Use the provider's actual calendars; never assume a Google account or local calendar exists.
    return resolver.query(
        CalendarContract.Calendars.CONTENT_URI,
        arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME, CalendarContract.Calendars.ACCOUNT_TYPE),
        "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ? AND ${CalendarContract.Calendars.VISIBLE} = ?",
        arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString(), "1"), null,
    )?.use { cursor ->
        buildList {
            while (cursor.moveToNext()) add(ExportCalendar(cursor.getLong(0), cursor.getString(1).orEmpty(),
                cursor.getString(2).orEmpty(), cursor.getString(3).orEmpty()))
        }
    } ?: error("Không đọc được lịch trên thiết bị.")
}

private fun eventMillis(date: String, time: String): Long? {
    val day = RustScheduleCore.normalizeDate(date)
    if (!Regex("\\d{4}-\\d{2}-\\d{2}").matches(day)) return null
    val clock = time.trim()
    val match = Regex("(\\d{1,2}):(\\d{2})(?::(\\d{2}))?").matchEntire(clock) ?: return null
    val (hour, minute, second) = match.destructured
    val value = "$day ${hour.padStart(2, '0')}:$minute:${second.ifEmpty { "00" }}"
    val parser = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).apply {
        isLenient = false
        timeZone = TimeZone.getTimeZone(EXPORT_ZONE)
    }
    val pos = ParsePosition(0)
    return parser.parse(value, pos)?.takeIf { pos.index == value.length }?.time
}

private fun marker(vararg parts: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
    parts.forEach { part ->
        val bytes = part.toByteArray(Charsets.UTF_8)
        digest.update(bytes.size.toString().toByteArray(Charsets.US_ASCII))
        digest.update(0.toByte())
        digest.update(bytes)
    }
    return MARKER_PREFIX + digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it.toInt() and 255) } + "]"
}

private fun exportEvents(
    resolver: ContentResolver,
    calendarId: Long,
    studentId: String,
    schedule: CachedSchedule?,
    exams: List<ExamEntity>,
): ExportResult {
    check(writableCalendars(resolver).any { it.id == calendarId }) { "Lịch đã chọn không còn quyền ghi." }
    val today = RustScheduleCore.todayVietnamYmd()
    var skipped = 0
    val periods = schedule?.periods.orEmpty().associateBy { it.tiet }
    val events = mutableListOf<ExportEvent>()
    for (lesson in schedule?.lessons.orEmpty()) {
        val date = RustScheduleCore.normalizeDate(lesson.ngayHoc)
        if (date.isNotBlank() && date < today) continue
        val start = eventMillis(date, periods[lesson.tietBatDau]?.gioBatDau.orEmpty())
        val end = eventMillis(date, periods[lesson.tietBatDau + lesson.soTiet - 1]?.gioKetThuc.orEmpty())
        if (lesson.soTiet <= 0 || lesson.tenMon.isBlank() || start == null || end == null || end <= start) {
            skipped++
            continue
        }
        events += ExportEvent(marker(studentId, "lesson", lesson.occurrenceId), lesson.tenMon,
            start, end, lesson.maPhong, listOfNotNull(
                lesson.tenGiangVien.takeIf { it.isNotBlank() }?.let { "Giảng viên: $it" },
                lesson.tenLop.takeIf { it.isNotBlank() }?.let { "Lớp: $it" },
                lesson.maNhom.takeIf { it.isNotBlank() }?.let { "Nhóm: $it" },
            ).joinToString("\n"))
    }
    for (exam in exams) {
        if (exam.isHoanThi) continue
        val date = RustScheduleCore.normalizeDate(exam.ngayThi)
        if (date.isNotBlank() && date < today) continue
        val start = eventMillis(date, exam.gioBatDau)
        if (exam.soPhut <= 0 || exam.tenMon.isBlank() || start == null) {
            skipped++
            continue
        }
        val examMarker = marker(studentId, "exam", exam.hocKy.toString(), exam.isGiuaKy.toString(),
            exam.maMon, exam.tenMon, date, exam.gioBatDau, exam.dotThi)
        events += ExportEvent(examMarker, "Thi: ${exam.tenMon}", start, start + exam.soPhut * 60_000L,
            listOf(exam.maPhong, exam.diaDiemThi).filter { it.isNotBlank() }.distinct().joinToString(" — "),
            listOfNotNull(if (exam.isGiuaKy) "Giữa kỳ" else "Cuối kỳ",
                exam.hinhThucThi.takeIf { it.isNotBlank() }?.let { "Hình thức: $it" }).joinToString("\n"))
    }

    // Read existing TKB markers once. No changes to other events, and no deletion of prior exports.
    val known = mutableSetOf<String>()
    val markerPattern = Regex("\\[TKB-SV:[a-f0-9]{64}\\]")
    resolver.query(CalendarContract.Events.CONTENT_URI, arrayOf(CalendarContract.Events.DESCRIPTION),
        "${CalendarContract.Events.CALENDAR_ID} = ? AND ${CalendarContract.Events.DELETED} = 0 AND ${CalendarContract.Events.DESCRIPTION} LIKE ?",
        arrayOf(calendarId.toString(), "%$MARKER_PREFIX%"), null)?.use { cursor ->
        while (cursor.moveToNext()) {
            markerPattern.findAll(cursor.getString(0).orEmpty()).forEach { known.add(it.value) }
        }
    } ?: error("Không kiểm tra được lịch đã xuất.")
    var added = 0
    var existing = 0
    var failed = 0
    for (event in events) {
        if (event.marker in known) { existing++; continue }
        val values = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, calendarId)
            put(CalendarContract.Events.TITLE, event.title)
            put(CalendarContract.Events.DTSTART, event.start)
            put(CalendarContract.Events.DTEND, event.end)
            put(CalendarContract.Events.EVENT_TIMEZONE, EXPORT_ZONE)
            put(CalendarContract.Events.EVENT_END_TIMEZONE, EXPORT_ZONE)
            put(CalendarContract.Events.EVENT_LOCATION, event.location)
            put(CalendarContract.Events.DESCRIPTION, listOf(event.details, event.marker).filter { it.isNotBlank() }.joinToString("\n"))
            put(CalendarContract.Events.ALL_DAY, 0)
        }
        try {
            if (resolver.insert(CalendarContract.Events.CONTENT_URI, values) != null) {
                known.add(event.marker)
                added++
            } else failed++
        } catch (e: SecurityException) {
            failed++
        } catch (e: IllegalArgumentException) {
            failed++
        }
    }
    return ExportResult(added, existing, skipped, failed)
}

@Composable
internal fun CalendarExportDialog(viewModel: TimetableViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var granted by remember { mutableStateOf(hasCalendarPermission(context)) }
    var calendars by remember { mutableStateOf<List<ExportCalendar>>(emptyList()) }
    var selected by remember { mutableStateOf<Long?>(null) }
    var lessons by remember { mutableStateOf(true) }
    var exams by remember { mutableStateOf(true) }
    var loading by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<ExportResult?>(null) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = hasCalendarPermission(context)
        if (!granted) message = "Cần quyền đọc và ghi lịch để xuất."
    }
    LaunchedEffect(granted) {
        if (!granted) return@LaunchedEffect
        loading = true
        message = null
        try {
            calendars = withContext(Dispatchers.IO) { writableCalendars(context.contentResolver) }
            selected = calendars.singleOrNull()?.id
            if (calendars.isEmpty()) message = "Không có lịch cho phép ghi. Hãy thêm tài khoản lịch trên máy."
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { message = "Không đọc được lịch trên thiết bị." }
        finally { loading = false }
    }
    AppDialog(
        onDismissRequest = { if (!exporting) onDismiss() },
        title = { Text("Xuất lịch") },
        showClose = false,
        dismissible = !exporting,
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (result != null) {
                    val summary = result!!
                    Text("Đã thêm: ${summary.added} • Đã có: ${summary.existing}")
                    if (summary.skipped > 0) Text("Thiếu ngày/giờ hoặc tên môn: ${summary.skipped}")
                    if (summary.failed > 0) Text("Không xuất được: ${summary.failed}")
                    if (summary.added + summary.existing + summary.skipped + summary.failed == 0) Text("Không có buổi học hoặc buổi thi phù hợp.")
                } else if (!granted) {
                    Text("Cho phép truy cập lịch để chọn nơi xuất thời khóa biểu.")
                } else if (loading) {
                    Text("Đang đọc danh sách lịch…")
                } else {
                    calendars.forEach { item ->
                        Row(Modifier.fillMaxWidth().fadeClickable(enabled = !exporting) { selected = item.id },
                            verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = selected == item.id, onClick = { selected = item.id }, enabled = !exporting)
                            Column {
                                Text(item.name.ifBlank { item.label })
                                Text(listOf(item.label, item.account.takeUnless { item.type == CalendarContract.ACCOUNT_TYPE_LOCAL }.orEmpty())
                                    .filter { it.isNotBlank() }.distinct().joinToString(" • "),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = lessons, onCheckedChange = { lessons = it }, enabled = !exporting)
                        Text("Lịch học")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = exams, onCheckedChange = { exams = it }, enabled = !exporting)
                        Text("Lịch thi")
                    }
                    Text("Từ hôm nay, theo học kỳ đã chọn. Chỉ xuất thủ công; không tự đồng bộ.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (exporting) Text("Đang xuất lịch…")
                message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            if (result != null) AppDialogPrimaryButton(onClick = onDismiss) { Text("Xong") }
            else if (!granted) AppDialogPrimaryButton(onClick = { launcher.launch(calendarPermissions) }) { Text("Cho phép") }
            else AppDialogPrimaryButton(
                enabled = !loading && !exporting && selected != null && (lessons || exams),
                onClick = {
                    val destination = selected ?: return@AppDialogPrimaryButton
                    val includeLessons = lessons
                    val includeExams = exams
                    exporting = true
                    message = null
                    scope.launch {
                        try {
                            val (schedule, examList) = viewModel.calendarExportSnapshot(includeLessons, includeExams)
                            result = withContext(Dispatchers.IO) {
                                exportEvents(context.contentResolver, destination, viewModel.studentId, schedule, examList)
                            }
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { message = "Không thể xuất lịch. Kiểm tra quyền và thử lại; lịch đã xuất sẽ được bỏ qua." }
                        finally { exporting = false }
                    }
                },
            ) { Text("Xuất lịch") }
        },
        dismissButton = if (!exporting && result == null) {
            { AppDialogSecondaryButton(onClick = onDismiss) { Text("Đóng") } }
        } else null,
    )
}
