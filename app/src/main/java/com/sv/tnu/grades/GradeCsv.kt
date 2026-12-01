package com.sv.tnu.grades

import java.io.Writer

internal fun GradeTranscript.writeCsv(writer: Writer) {
    writer.write("\uFEFF")
    writer.writeRow(listOf(
        "Học kỳ", "Mã môn", "Tên môn", "Nhóm", "Tín chỉ", "Điểm giữa kỳ", "Điểm thi",
        "Tổng kết hệ 10", "Tổng kết hệ 4", "Điểm chữ", "Kết quả", "Điểm thành phần",
        "GPA học kỳ hệ 10", "GPA học kỳ hệ 4", "GPA tích lũy hệ 10", "GPA tích lũy hệ 4",
    ))
    semesters.forEach { semester ->
        semester.courses.forEach { course ->
            writer.writeRow(listOf(
                semester.tenHocKy.ifBlank { semester.hocKy }, course.maMon, course.tenMon, course.nhomTo,
                course.soTinChi, course.diemGiuaKy, course.diemThi, course.diemTk10, course.diemTk4,
                course.diemChu, course.ketQua,
                course.thanhPhan.joinToString(" | ") { "${it.tenThanhPhan}: ${it.diem}" },
                semester.dtbHk10, semester.dtbHk4, semester.dtbTichLuy10, semester.dtbTichLuy4,
            ))
        }
    }
}

private fun Writer.writeRow(values: List<String>) {
    write(values.joinToString(",") { value ->
        // Quoting protects CSV structure. The apostrophe also protects spreadsheet formula cells.
        val start = value.trimStart().firstOrNull()
        val safe = if (start in listOf('=', '+', '-', '@', '＝', '＋', '－', '＠') ||
            value.firstOrNull() in listOf('\t', '\r', '\n')
        ) "'$value" else value
        "\"${safe.replace("\"", "\"\"")}\""
    })
    write("\r\n")
}
