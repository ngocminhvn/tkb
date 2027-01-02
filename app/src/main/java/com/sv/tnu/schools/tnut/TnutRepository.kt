package com.sv.tnu.schools.tnut

import android.content.Context
import android.util.Base64
import com.sv.tnu.rust.PortalBinaryDecoder
import com.sv.tnu.schools.StudentInfo
import android.util.Log
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import com.sv.tnu.rust.RustPortalCore
import com.sv.tnu.data.AuthStore
import com.sv.tnu.data.PortalTimetableCommit
import com.sv.tnu.data.SemesterSelection
import com.sv.tnu.data.SemesterWindow
import com.sv.tnu.schools.SchoolRepository
import com.sv.tnu.schools.ExamSyncResult
import com.sv.tnu.data.ExamEntity
import com.sv.tnu.data.LessonNoteEntity
import com.sv.tnu.data.TkbDao
import com.sv.tnu.widget.TimetableWidgetProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * The portal writes to native SQLite; the UI observes committed cache snapshots.
 */
class TnutRepository(
    private val context: Context,
    api: Lazy<TnutApi>,
    private val dao: TkbDao,
    private val authStore: AuthStore,
) : SchoolRepository {
    private val api by api
    override val schoolName: String = TnutSchoolProvider.info.displayName

    private val jsonMediaType = "application/json; charset=UTF-8".toMediaType()

    private val _avatarPath = MutableStateFlow<String?>(authStore.avatarPath)
    override val avatarPath: StateFlow<String?> = _avatarPath.asStateFlow()
    private val _studentName = MutableStateFlow<String?>(authStore.studentName)
    override val studentName: StateFlow<String?> = _studentName.asStateFlow()
    override fun scheduleSnapshot(terms: List<Int>) = dao.scheduleSnapshot(terms)
    override fun examSnapshot(terms: List<Int>): Flow<List<ExamEntity>> = dao.examSnapshot(terms)
    override fun examCountFlow(terms: List<Int>) = dao.examCountFlow(terms)
    override suspend fun liveScheduleTerms(today: String): List<Int> = dao.liveScheduleTerms(today)
    override suspend fun pruneOldTerms(terms: List<Int>, today: String): Boolean = dao.pruneOldTerms(terms, today)
    override fun updateWidget() = TimetableWidgetProvider.updateAll(context)

    override fun lessonNotesFlow(): Flow<List<LessonNoteEntity>> = dao.lessonNotes()

    override suspend fun saveLessonNote(lessonId: String, note: String) {
        val normalized = RustPortalCore.normalizeNote(note)
        if (normalized.isEmpty()) {
            dao.deleteLessonNote(lessonId)
        } else {
            dao.upsertLessonNote(
                LessonNoteEntity(
                    lessonId = lessonId,
                    note = normalized,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    override suspend fun refreshSemesterCatalog(today: String): Result<Boolean> = withContext(Dispatchers.IO) {
        try {
            val collected = sortedMapOf<Int, SemesterWindow>()
            var page = 1
            var verified = true
            while (true) {
                val body = """{"filter":{"is_tieng_anh":null},"additional":{"paging":{"limit":100,"page":$page},"ordering":[{"name":"hoc_ky","order_type":1}]}}"""
                val decoded = api.semesters(body.toRequestBody(jsonMediaType)).use {
                    RustPortalCore.semesterCatalog(page, today, it.bytes())
                }
                check(decoded.windows.isNotEmpty() || decoded.next == null) { "Portal trả trang học kỳ rỗng." }
                verified = verified && decoded.windows.isNotEmpty()
                val before = collected.size
                decoded.windows.forEach { term ->
                    val previous = collected.put(term.code, term)
                    check(previous == null || previous == term) { "Portal trả ngày học kỳ mâu thuẫn." }
                }
                check(collected.size <= 4096) { "Danh sách học kỳ quá lớn." }
                page = decoded.next ?: break
                check(collected.size > before) { "Portal lặp trang danh sách học kỳ." }
            }
            check(collected.isNotEmpty()) { "Portal chưa trả mã học kỳ." }
            authStore.semesterCatalog = SemesterSelection.encode(collected.values)
            Result.success(verified)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun refreshTimetable(
        hocKy: Int, today: String, useCurrentPeriods: Boolean,
    ): Result<PortalTimetableCommit?> =
        try {
            val committed = withContext(Dispatchers.IO) {
                val raw = api.weeklyTimetable(
                    RustPortalCore.timetableRequest(hocKy).toRequestBody(jsonMediaType),
                ).use { it.bytes() }
                currentCoroutineContext().ensureActive()
                dao.commitPortalTimetable(hocKy, today, raw, useCurrentPeriods).also {
                    currentCoroutineContext().ensureActive()
                }
            }
            Result.success(committed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e is IllegalStateException &&
                e.message?.startsWith("Portal trả lịch học rỗng (học kỳ $hocKy).") == true) {
                Result.success(null)
            } else {
                Result.failure(e)
            }
        }

    private fun decodeStudentInfo(bytes: ByteArray): StudentInfo? {
        val account = RustPortalCore.normalizeUsername(authStore.username.orEmpty())
        return PortalBinaryDecoder.decodeStudentInfo(bytes).takeIf {
            account.isNotBlank() && it.id.equals(account, ignoreCase = true)
        }
    }

    override suspend fun cachedStudentInfo(): StudentInfo? = withContext(Dispatchers.IO) {
        val encoded = authStore.studentInfoWire ?: return@withContext null
        runCatching { decodeStudentInfo(Base64.decode(encoded, Base64.NO_WRAP)) }.getOrNull()
    }

    override suspend fun refreshStudentInfo(): StudentInfo? = withContext(Dispatchers.IO) {
        try {
            val wire = api.studentInfo("".toRequestBody(jsonMediaType)).use {
                RustPortalCore.mapStudentInfoNative(it.bytes())
            }
            val profile = decodeStudentInfo(wire) ?: return@withContext null
            authStore.studentInfoWire = Base64.encodeToString(wire, Base64.NO_WRAP)
            profile
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun refreshProfileIfNeeded() {
        val student = authStore.username?.takeIf { it.isNotBlank() } ?: return
        if (!authStore.avatarPath.isNullOrBlank() && !authStore.studentName.isNullOrBlank()) return
        val now = System.currentTimeMillis()
        if (now - authStore.lastProfileCheck <= 24L * 60 * 60 * 1000) return
        authStore.lastProfileCheck = now
        fetchAndSaveAvatar(student)
    }

    override suspend fun fetchAndSaveAvatar(studentId: String): Result<String?> = withContext(Dispatchers.IO) {
        try {
            val file = File(context.filesDir, "avatar_${studentId}.jpg")
            val profile = api.avatar(studentId, "{}".toByteArray().toRequestBody(jsonMediaType)).use {
                RustPortalCore.saveAvatar(it.bytes(), file.absolutePath)
            }
            if (profile.name.isNotEmpty()) {
                authStore.studentName = profile.name
                _studentName.value = profile.name
            }
            if (profile.saved) {
                val path = file.absolutePath
                authStore.avatarPath = path
                _avatarPath.value = path
                Result.success(path)
            } else {
                Result.success(null)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Read every published exam page for one semester/type. The portal expects
     * filter.is_giua_ky AND additional.paging/ordering even for default values.
     * A failed page invalidates this batch; caller then keeps the SQLite cache.
     */
    private suspend fun loadPortalExamPages(hocKy: Int, isGiuaKy: Boolean): List<ByteArray> {
        val pages = mutableListOf<ByteArray>()
        var page = 1
        var advertisedPageCount: Int? = null
        while (true) {
            val mapped = withContext(Dispatchers.IO) {
                val raw = api.exams(
                    RustPortalCore.examRequest(hocKy, isGiuaKy, page).toRequestBody(jsonMediaType)
                ).use { it.bytes() }
                // Rust rejects invalid portal pages before any SQLite replacement.
                RustPortalCore.encodeExamPage(hocKy, isGiuaKy, page, raw)
            }
            val total = mapped.totalPages.takeIf { it > 0 }
            check(advertisedPageCount == null || total == null || advertisedPageCount == total) {
                "Số trang lịch thi thay đổi trong khi tải."
            }
            advertisedPageCount = advertisedPageCount ?: total
            check(mapped.rowCount > 0 || page == 1 || advertisedPageCount == null) {
                "Portal trả trang lịch thi rỗng trong số trang đã công bố."
            }
            check(pages.none { it.contentEquals(mapped.bytes) }) { "Portal lặp trang lịch thi." }
            pages.add(mapped.bytes)
            // Portal may omit total_pages. In that case a short page means end.
            // Never commit a partially fetched multi-page schedule.
            page = mapped.nextPage ?: break
        }
        return pages
    }

    override suspend fun fetchAndSaveExams(hocKy: Int, today: String, types: Set<Boolean>): ExamSyncResult {
        var published = false
        var changed = false
        val failures = mutableMapOf<Boolean, String>()
        for (isGiuaKy in types) {
            try {
                val pages = loadPortalExamPages(hocKy, isGiuaKy)
                currentCoroutineContext().ensureActive()
                val commit = dao.commitPortalExamPages(hocKy, isGiuaKy, pages, today)
                currentCoroutineContext().ensureActive()
                if (commit.published && !isGiuaKy && !authStore.hasCommittedFinalExams(hocKy)) {
                    authStore.markFinalExamsCommitted(hocKy)
                }
                published = published || commit.published
                changed = changed || commit.changed
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("TnutRepository", "Could not fetch exam type isGiuaKy=$isGiuaKy", e)
                failures[isGiuaKy] = e.message ?: e.javaClass.simpleName
            }
        }
        return ExamSyncResult(changed, RustPortalCore.examSyncIssue(hocKy, published, failures.values.toList()), failures.keys.toSet())
    }

    override fun clearAvatar() {
        _avatarPath.value = null
        _studentName.value = null
    }
}
