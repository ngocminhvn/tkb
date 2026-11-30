package com.sv.tnu.data

import com.sv.tnu.rust.RustScheduleCore
import org.json.JSONArray

/** Portal-provided term boundaries. Never assume a future semester code or date. */
data class SemesterWindow(val code: Int, val start: String, val end: String)

object SemesterSelection {
    private val isoDate = Regex("\\d{4}-\\d{2}-\\d{2}")

    fun decode(json: String): List<SemesterWindow> = runCatching {
        val rows = JSONArray(json)
        (0 until rows.length()).mapNotNull { index ->
            val row = rows.optJSONObject(index) ?: return@mapNotNull null
            val code = row.optInt("hoc_ky")
            val start = RustScheduleCore.normalizeDate(row.optString("ngay_bat_dau_hk"))
            val end = RustScheduleCore.normalizeDate(row.optString("ngay_ket_thuc_hk"))
            if (code <= 0 || !isoDate.matches(start) || !isoDate.matches(end) || start > end)
                null else SemesterWindow(code, start, end)
        }.distinctBy { it.code }.sortedBy { it.start }
    }.getOrDefault(emptyList())

    fun active(windows: List<SemesterWindow>, today: String, fallback: Int, showNextEarly: Boolean): List<Int> {
        if (windows.isEmpty()) return listOf(fallback)
        val current = windows.lastOrNull { it.start <= today } ?: windows.first()
        val next = windows.firstOrNull { it.start > current.start }
        val cutoff = RustScheduleCore.addCalendarDays(current.end, -5) ?: current.end
        return if (next != null && (showNextEarly || today >= cutoff))
            listOf(current.code, next.code)
        else listOf(current.code)
    }

    /** The portal restarts week numbers each term. Use date-based IDs only
     * for the combined UI snapshot; persisted week and lesson IDs stay intact. */
    fun merge(snapshots: List<CachedTimetable>): CachedTimetable {
        if (snapshots.size <= 1) return snapshots.firstOrNull() ?: CachedTimetable(emptyList(), emptyList())
        val weeks = snapshots.flatMap { it.weeks }
        val ids = weeks.associate { week ->
            (week.hocKy to week.tuanHocKy) to
                RustScheduleCore.normalizeDate(week.ngayBatDau).replace("-", "").toIntOrNull()
        }
        val mergedWeeks = weeks.mapNotNull { week ->
            ids[week.hocKy to week.tuanHocKy]?.let { week.copy(tuanHocKy = it) }
        }.distinctBy { it.tuanHocKy }.sortedBy { it.tuanHocKy }
        val lessons = snapshots.flatMap { it.lessons }.map { lesson ->
            ids[lesson.hocKy to lesson.tuanHocKy]?.let { lesson.copy(tuanHocKy = it) } ?: lesson
        }
        return CachedTimetable(mergedWeeks, lessons)
    }
}
