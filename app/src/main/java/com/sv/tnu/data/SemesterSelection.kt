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
            if (code <= 0) null else SemesterWindow(
                code,
                start.takeIf { isoDate.matches(it) }.orEmpty(),
                end.takeIf { isoDate.matches(it) }.orEmpty(),
            )
        }.distinctBy { it.code }.sortedBy { it.code }
    }.getOrDefault(emptyList())

    fun available(windows: List<SemesterWindow>, fallback: Int): List<Int> =
        windows.map { it.code }.ifEmpty { listOf(fallback) }

    fun current(windows: List<SemesterWindow>, today: String, fallback: Int): Int =
        windows.filter { it.start.isNotEmpty() && it.start <= today }
            .maxByOrNull { it.start }?.code
            ?: windows.firstOrNull { it.code == fallback }?.code
            ?: windows.firstOrNull()?.code ?: fallback

    /** An empty selection means all terms, including newly discovered terms. */
    fun visible(available: List<Int>, selected: Set<Int>): List<Int> =
        available.filter { it in selected }.ifEmpty { available }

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
        }.groupBy { it.tuanHocKy }.values.map { sameWeek ->
            val first = sameWeek.first()
            first.copy(
                ngayBatDau = sameWeek.minOf { RustScheduleCore.normalizeDate(it.ngayBatDau) },
                ngayKetThuc = sameWeek.maxOf { RustScheduleCore.normalizeDate(it.ngayKetThuc) },
            )
        }.sortedBy { it.tuanHocKy }
        val lessons = snapshots.flatMap { it.lessons }.map { lesson ->
            ids[lesson.hocKy to lesson.tuanHocKy]?.let { lesson.copy(tuanHocKy = it) } ?: lesson
        }
        return CachedTimetable(mergedWeeks, lessons)
    }
}
