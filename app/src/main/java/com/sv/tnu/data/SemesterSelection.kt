package com.sv.tnu.data

import com.sv.tnu.rust.RustPortalCore
import org.json.JSONArray
import org.json.JSONObject

/** Portal-provided boundaries and their status on the current date in Vietnam. */
internal data class SemesterWindow(val code: Int, val start: String, val end: String, val status: Int) {
    val current get() = status == 1
    val ended get() = status == 2
    val future get() = status == 3
}

internal data class SemesterCatalogPage(val windows: List<SemesterWindow>, val next: Int?)

internal object SemesterSelection {
    fun decode(json: String, today: String): List<SemesterWindow> =
        RustPortalCore.semesterCatalog(0, today, json.toByteArray()).windows

    fun encode(windows: Collection<SemesterWindow>): String = JSONArray().apply {
        windows.forEach { term ->
            put(JSONObject()
                .put("hoc_ky", term.code)
                .put("ngay_bat_dau_hk", term.start)
                .put("ngay_ket_thuc_hk", term.end))
        }
    }.toString()
}
