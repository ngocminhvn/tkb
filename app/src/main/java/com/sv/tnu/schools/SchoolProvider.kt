package com.sv.tnu.schools

import android.content.Context
import com.sv.tnu.data.AuthStore
import com.sv.tnu.data.CachedSchedule
import com.sv.tnu.data.CachedExamCount
import com.sv.tnu.data.ExamEntity
import com.sv.tnu.data.LessonNoteEntity
import com.sv.tnu.data.PortalTimetableCommit
import com.sv.tnu.data.TkbDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

object SchoolIds { const val TNUT: String = "tnut" }

data class SchoolInfo(val id: String, val displayName: String)

data class SchoolSessionTokens(
    val accessToken: String,
    val refreshToken: String?,
    val idpc: String?,
)

data class ExamSyncResult(val published: Boolean, val changed: Boolean, val issue: String?)
data class SemesterSyncResult(val timetable: Result<PortalTimetableCommit?>, val exams: ExamSyncResult)

interface SchoolRepository {
    val schoolName: String
    val avatarPath: StateFlow<String?>
    val studentName: StateFlow<String?>
    fun scheduleSnapshot(terms: List<Int>): Flow<CachedSchedule>
    fun examSnapshot(terms: List<Int>): Flow<List<ExamEntity>>
    fun examCountFlow(terms: List<Int>): Flow<CachedExamCount>
    fun lessonNotesFlow(): Flow<List<LessonNoteEntity>>
    suspend fun saveLessonNote(lessonId: String, note: String)
    suspend fun liveScheduleTerms(today: String): List<Int>
    suspend fun pruneOldTerms(terms: List<Int>, today: String): Boolean
    suspend fun refreshSemesterCatalog(today: String): Result<Boolean>
    suspend fun refresh(
        hocKy: Int, today: String, useCurrentPeriods: Boolean, previousExams: ExamSyncResult?,
    ): SemesterSyncResult
    suspend fun refreshProfileIfNeeded()
    suspend fun fetchAndSaveAvatar(studentId: String): Result<String?>
    suspend fun fetchAndSaveExams(hocKy: Int, today: String): ExamSyncResult
    fun updateWidget()
    fun clearAvatar()
}

interface SchoolSession {
    val repository: SchoolRepository
    suspend fun login(username: String, password: String)
}

interface SchoolProvider {
    val info: SchoolInfo
    fun open(context: Context, authStore: AuthStore, dao: TkbDao): SchoolSession
}
