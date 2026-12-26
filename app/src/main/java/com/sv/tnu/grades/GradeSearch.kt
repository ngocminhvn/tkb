package com.sv.tnu.grades

import java.text.Normalizer

private val marks = Regex("\\p{M}+")
private val separators = Regex("[^\\p{L}\\p{N}]+")

private fun searchText(value: String): String =
    Normalizer.normalize(value.lowercase().replace('đ', 'd'), Normalizer.Form.NFD)
        .replace(marks, "")
        .replace(separators, " ")
        .trim()

/** Build once per transcript. Row identity includes the term and source position for retakes. */
internal class GradeSearch(semesters: List<GradeSemester>) {
    class Row(val semester: GradeSemester, val course: GradeCourse, position: Int) {
        val key = "grade_${semester.hocKy}_${position}_${course.maMon}_${course.nhomTo}"
        val text = searchText(course.tenMon) + " " + searchText(course.maMon).replace(" ", "")
    }

    val newestFirst = semesters.sortedByDescending { it.hocKy }
    private val rows = newestFirst.flatMap { semester ->
        semester.courses.mapIndexed { index, course -> Row(semester, course, index) }
    }

    fun find(query: String, selected: String?): List<Row> {
        if (query.isBlank()) return if (selected == null) rows else rows.filter { it.semester.hocKy == selected }
        val normalized = searchText(query)
        if (normalized.isEmpty()) return emptyList()
        val terms = normalized.split(' ')
        val matches = rows.filter { row -> terms.all { term -> row.text.contains(term) } }
        if (selected == null) return matches
        val (current, others) = matches.partition { it.semester.hocKy == selected }
        return current + others
    }
}
