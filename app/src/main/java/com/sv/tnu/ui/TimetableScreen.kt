@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.sv.tnu.ui

import com.sv.tnu.ui.theme.AppCardDefaults

import android.util.Log
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Button
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MeetingRoom
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewModelScope
import com.sv.tnu.ui.expressive.expressiveClickable
import com.sv.tnu.data.AuthStore
import com.sv.tnu.data.CachedSchedule
import com.sv.tnu.data.CachedExamCount
import com.sv.tnu.data.SemesterSelection
import com.sv.tnu.data.SemesterWindow
import com.sv.tnu.data.ExamEntity
import com.sv.tnu.data.LessonEntity
import com.sv.tnu.data.PeriodEntity
import com.sv.tnu.data.WeekEntity
import com.sv.tnu.schools.SchoolRepository
import com.sv.tnu.ui.components.UserAvatar
import com.sv.tnu.ui.glass.LocalGlassConfig
import com.sv.tnu.rust.RustScheduleCore
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.onStart

internal fun confirmedEdgeWeekDirection(distancePx: Float, thresholdPx: Float, direction: Int, hasAdjacentWeek: Boolean): Int? =
    RustScheduleCore.confirmedEdgeWeekDirection(distancePx, thresholdPx, direction, hasAdjacentWeek)

/** Elastic resistance, moving the real list rather than drawing a progress overlay. */
internal fun elasticEdgeOffsetPx(distancePx: Float, thresholdPx: Float, direction: Int): Float =
    RustScheduleCore.elasticEdgeOffsetPx(distancePx, thresholdPx, direction)

sealed interface TimetableSyncStatus {
    data object Loading : TimetableSyncStatus
    data class Success(val examWarning: String?) : TimetableSyncStatus
    data class Failure(val detail: String) : TimetableSyncStatus
}

class TimetableViewModel(
    private val repository: SchoolRepository,
    private val authStore: AuthStore,
) : ViewModel() {
    private var persistedSemester = authStore.hocKy
    private var semesterWindows = emptyList<SemesterWindow>()
    private var liveCachedTerms = emptyList<Int>()
    private var syncTerms = emptyList<Int>()
    private var selectionRestored = false
    private val _availableSemesters = MutableStateFlow<List<Int>>(emptyList())
    val availableSemesters: StateFlow<List<Int>> = _availableSemesters.asStateFlow()
    private val _selectedSemesters = MutableStateFlow(authStore.selectedSemesters)
    val selectedSemesters: StateFlow<Set<Int>> = _selectedSemesters.asStateFlow()
    private val _activeSemesters = MutableStateFlow<List<Int>?>(null)
    val hocKy: Int get() = persistedSemester

    private suspend fun readSemesterScope(today: String) {
        semesterWindows = try {
            withContext(Dispatchers.Default) { SemesterSelection.decode(authStore.semesterCatalog, today) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("TimetableViewModel", "Could not read cached semester catalog", e)
            emptyList()
        }
        liveCachedTerms = try {
            repository.liveScheduleTerms(today)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("TimetableViewModel", "Could not read cached semester codes", e)
            liveCachedTerms
        }
        val ended = semesterWindows.filter { it.ended }.mapTo(mutableSetOf()) { it.code }
        val known = semesterWindows.filter { it.current || it.future }
        val saved = (liveCachedTerms + listOfNotNull(persistedSemester.takeIf { it > 0 })).toSet()
        val candidates = semesterWindows.filter { !it.ended && (known.isEmpty() || it in known || it.code in saved) }
        syncTerms = (candidates.map { it.code } + saved).distinct().filter { it !in ended }.sorted()
        _availableSemesters.value = syncTerms
        val current = known.filter { it.current }.maxByOrNull { it.start }?.code
            ?: persistedSemester.takeIf { it in syncTerms }
            ?: known.minByOrNull { it.start }?.code
            ?: syncTerms.firstOrNull()
            ?: 0
        if (persistedSemester != current) {
            persistedSemester = current
            authStore.hocKy = current
        }
        // Keep the saved selection if there was no usable metadata/cache.
        if (syncTerms.isNotEmpty() || selectionRestored) {
            val selection = _selectedSemesters.value.intersect(syncTerms.toSet())
            _selectedSemesters.value = selection
            if (authStore.selectedSemesters != selection) authStore.selectedSemesters = selection
            selectionRestored = true
        }
        updateActiveSemesters()
    }

    private fun updateActiveSemesters() {
        val selected = _selectedSemesters.value
        // All can still show a genuinely upcoming event in a term the portal marked ended.
        val terms = if (selected.isEmpty()) (syncTerms + liveCachedTerms).distinct().sorted()
            else syncTerms.filter { it in selected }
        if (_activeSemesters.value != terms) {
            _selectedWeek.value = null
            _activeSemesters.value = terms
        }
    }

    fun setSelectedSemesters(selected: Set<Int>) {
        if (_refreshing.value) return
        val valid = selected.intersect(_availableSemesters.value.toSet())
        val next = if (valid.size == _availableSemesters.value.size) emptySet() else valid
        _selectedSemesters.value = next
        authStore.selectedSemesters = next
        updateActiveSemesters()
    }

    val avatarPath: StateFlow<String?> = repository.avatarPath
    val studentName: StateFlow<String?> = repository.studentName
    val studentId: String = authStore.username.orEmpty()

    private val _selectedWeek = MutableStateFlow<Int?>(null)
    private val _todayYmd = MutableStateFlow(RustScheduleCore.localTodayYmd())
    private val _refreshing = MutableStateFlow(false)
    // True from launch until the automatic daily sync has either started or
    // been skipped; avoids flashing "no timetable" before the first sync begins.
    private val _awaitingSync = MutableStateFlow(lessonSyncSchedule().delayMillis(System.currentTimeMillis(), daily = true) == 0L)
    val awaitingSync: StateFlow<Boolean> = _awaitingSync.asStateFlow()
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()
    private val _syncStatus = MutableStateFlow<TimetableSyncStatus?>(null)
    val syncStatus: StateFlow<TimetableSyncStatus?> = _syncStatus.asStateFlow()

    fun dismissSyncStatus() {
        if (_syncStatus.value !is TimetableSyncStatus.Loading) _syncStatus.value = null
    }

    private val _lastSyncTime = MutableStateFlow(authStore.lastSyncTime)
    private val _firstLoginRenderEpoch = MutableStateFlow(0)
    val firstLoginRenderEpoch: StateFlow<Int> = _firstLoginRenderEpoch.asStateFlow()

    private val _returnToTodayRequest = MutableStateFlow(0)
    val returnToTodayRequest: StateFlow<Int> = _returnToTodayRequest.asStateFlow()

    fun requestReturnToToday() {
        focusToday()
        _returnToTodayRequest.value += 1
    }
    val lastSyncTime: StateFlow<Long> = _lastSyncTime.asStateFlow()

    private var lastReadableSchedule: CachedSchedule? = null
    private val schedule = _activeSemesters.filterNotNull().flatMapLatest { terms ->
        repository.scheduleSnapshot(terms)
            .map<CachedSchedule, CachedSchedule?> { it.also { lastReadableSchedule = it } }
            .catch { cause ->
                if (cause is CancellationException) throw cause
                Log.e("TimetableViewModel", "Native timetable observation failed", cause)
                _error.value = "Không đọc được thời khóa biểu đã lưu. Hãy thử mở lại ứng dụng."
                // Release the startup gate on a read error, even if the database could not open.
                emit(lastReadableSchedule ?: CachedSchedule(emptyList(), emptyList(), emptyList()))
            }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val weeks: StateFlow<List<WeekEntity>> = schedule
        .map { it?.weeks.orEmpty() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _showExamsOnHome = MutableStateFlow(authStore.showExamsOnHome)
    val showExamsOnHome: StateFlow<Boolean> = _showExamsOnHome.asStateFlow()

    val allExams: StateFlow<List<ExamEntity>?> = _activeSemesters.filterNotNull()
        .flatMapLatest { terms ->
            repository.examSnapshot(terms)
                .map<List<ExamEntity>, List<ExamEntity>?> { it }
        }
        .catch { cause ->
            if (cause is CancellationException) throw cause
            Log.w("TimetableViewModel", "Could not load cached exams", cause)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), null)

    val examCount: StateFlow<CachedExamCount> = _activeSemesters.filterNotNull()
        .flatMapLatest { repository.examCountFlow(it) }
        .catch { cause ->
            if (cause is CancellationException) throw cause
            Log.w("TimetableViewModel", "Could not count cached exams", cause)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), CachedExamCount(0, 0))

    internal val timeline = combine(
        schedule.filterNotNull(),
        _showExamsOnHome.flatMapLatest { enabled ->
            if (enabled) allExams.filterNotNull() else kotlinx.coroutines.flow.flowOf(emptyList())
        },
    ) { cache, exams -> cache to exams }
        .distinctUntilChanged { previous, next ->
            previous.first.lessons == next.first.lessons &&
                previous.first.periods == next.first.periods && previous.second == next.second
        }
        .map { (cache, exams) ->
            val grouped = RustScheduleCore.timelineBatch(cache.lessons, exams, cache.periods).map { row ->
                if (row.source >= 0) {
                    ScheduleItem.Lesson(cache.lessons[row.source], row.timeLabel, row.date)
                } else {
                    ScheduleItem.Exam(exams[-1 - row.source], row.timeLabel, row.date)
                }
            }.groupBy { it.date }
            TimelineSchedule(cache.lessons.isEmpty(), exams.isEmpty(), grouped)
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val lessonNotes: StateFlow<Map<String, String>> = repository.lessonNotesFlow()
        .map { notes -> notes.associate { it.lessonId to it.note } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val currentWeekNumber: StateFlow<Int?> = combine(weeks, _todayYmd) { weekList, today ->
        currentWeekNumber(weekList, today) ?: weekList.firstOrNull()?.tuanHocKy
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val selectedWeek: StateFlow<Int?> = combine(weeks, _selectedWeek, _todayYmd) { cachedWeeks, manual, today ->
        RustScheduleCore.resolveSelectedWeek(cachedWeeks, manual, today)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _isFetchingExams = MutableStateFlow(false)
    val isFetchingExams: StateFlow<Boolean> = _isFetchingExams.asStateFlow()
    private val _examSyncError = MutableStateFlow<String?>(null)
    val examSyncError: StateFlow<String?> = _examSyncError.asStateFlow()

    private var syncJob: kotlinx.coroutines.Job? = null
    private var manualSyncQueued = false
    private var lessonRetryTerms: Pair<Long, Set<Int>>? = null
    private var examRetryTypes: Pair<Long, Map<Int, Set<Boolean>>>? = null

    fun cancelSyncOnLogout() {
        syncJob?.cancel()
    }

    private fun lessonSyncSchedule(): AutoSyncSchedule {
        val schedule = AutoSyncSchedule.decode(authStore.syncSchedule("lessons"))
        if (schedule.startedAt != 0L) return schedule
        val previousAttempt = authStore.lastAutoSyncAttempt
        return if (previousAttempt in 1..authStore.lastSyncTime) AutoSyncSchedule(previousAttempt) else schedule
    }

    private fun examSyncSchedule(): AutoSyncSchedule = AutoSyncSchedule.decode(authStore.syncSchedule("exams"))

    private val cacheReadyJob = viewModelScope.launch {
        readSemesterScope(RustScheduleCore.todayVietnamYmd())
        val firstCache = schedule.filterNotNull().first()
        viewModelScope.launch { repository.refreshProfileIfNeeded() }
        if (firstCache.weeks.isEmpty()) {
            // Observe the same source that drives the UI. A real commit is sufficient
            // to wake the first-login composition without another disk read.
            viewModelScope.launch {
                schedule.filterNotNull().first { it.weeks.isNotEmpty() }
                _firstLoginRenderEpoch.value += 1
            }
        }
    }

    fun setShowExamsOnHome(enable: Boolean) {
        authStore.showExamsOnHome = enable
        _showExamsOnHome.value = enable
    }

    fun fetchExamsOnly() {
        if (syncJob?.isActive == true || examSyncSchedule().delayMillis(System.currentTimeMillis(), daily = false) > 0) return
        startSync(lessons = false, exams = true, manual = false)
    }

    fun selectWeek(week: Int) {
        _selectedWeek.value = week
    }

    /** Return to the actual current week when the main TKB tab opens. */
    fun focusToday() {
        updateToday()
        _selectedWeek.value = null
    }

    /** Re-evaluate the local date after returning from the background. */
    fun updateToday() {
        val actualToday = RustScheduleCore.localTodayYmd()
        if (_todayYmd.value != actualToday) {
            _todayYmd.value = actualToday
            _selectedWeek.value = null // Follow the new current week at midnight.
            viewModelScope.launch {
                cacheReadyJob.join()
                if (!_refreshing.value && !_isFetchingExams.value) {
                    readSemesterScope(RustScheduleCore.todayVietnamYmd())
                }
            }
        }
    }

    fun moveWeek(delta: Int) {
        val current = selectedWeek.value ?: return
        RustScheduleCore.moveWeek(weeks.value, current, delta)?.let { _selectedWeek.value = it }
    }

    fun refresh() {
        if (!authStore.isLoggedIn) return
        val current = syncJob
        if (current?.isActive != true) {
            startSync(lessons = true, exams = true, manual = true)
        } else if (!manualSyncQueued && _syncStatus.value != TimetableSyncStatus.Loading) {
            manualSyncQueued = true
            viewModelScope.launch {
                current.join()
                manualSyncQueued = false
                refresh()
            }
        }
    }

    private data class SourceResult(
        val success: Boolean,
        val changed: Boolean = false,
        val warning: String? = null,
        val failure: Throwable? = null,
    )

    private fun startSync(lessons: Boolean, exams: Boolean, manual: Boolean) {
        _refreshing.value = lessons
        _isFetchingExams.value = exams
        if (exams) _examSyncError.value = null
        if (manual) _syncStatus.value = TimetableSyncStatus.Loading
        syncJob = viewModelScope.launch {
            try {
                cacheReadyJob.join()
                if (lessons) _error.value = null
                val started = System.currentTimeMillis()
                val today = RustScheduleCore.todayVietnamYmd()
                val lessonAttempt = if (lessons) lessonSyncSchedule().let {
                    if (manual) AutoSyncSchedule(started) else it.begin(started, daily = true)
                } else null
                val examAttempt = if (exams) examSyncSchedule().let {
                    if (manual) AutoSyncSchedule(started) else it.begin(started, daily = false)
                } else null
                if (!manual) {
                    // Persist the reserved retry before I/O so process death is still bounded.
                    lessonAttempt?.let { authStore.saveSyncSchedule("lessons", it.finish(started, false).encode()) }
                    examAttempt?.let { authStore.saveSyncSchedule("exams", it.finish(started, false).encode()) }
                }
                val catalog = if (lessons || syncTerms.isEmpty()) repository.refreshSemesterCatalog(today) else null
                catalog?.onFailure { Log.w("TimetableViewModel", "Keeping cached semester catalog", it) }
                readSemesterScope(today)
                val current = hocKy
                val terms = syncTerms.sortedByDescending { it == current }
                val examTask = examAttempt?.let { attempt ->
                    async {
                        val result = runSyncSource { syncExams(terms, today, attempt) }
                        saveSyncOutcome("exams", attempt, result, manual)
                        _examSyncError.value = result.warning
                        _isFetchingExams.value = false
                        result
                    }
                }
                val lessonResult = lessonAttempt?.let { attempt ->
                    runSyncSource { syncLessons(terms, today, current, catalog, attempt) }.also {
                        saveSyncOutcome("lessons", attempt, it, manual)
                        _awaitingSync.value = false
                    }
                }
                val examResult = examTask?.await()
                val warnings = listOfNotNull(lessonResult?.warning, examResult?.warning).joinToString("\n").ifEmpty { null }
                val failure = lessonResult?.failure ?: examResult?.failure
                if (failure != null) {
                    val issue = if (failure is retrofit2.HttpException && failure.code() == 401) {
                        "Phiên đăng nhập ${repository.schoolName} đã hết hạn. Vào Cài đặt → Đăng xuất và đăng nhập lại để đồng bộ."
                    } else describeTimetableSyncError(failure)
                    reportSyncFailure(issue, warnings, manual)
                } else if (manual) {
                    _syncStatus.value = warnings?.let { TimetableSyncStatus.Success(it) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reportSyncFailure(describeTimetableSyncError(e), null, manual, e)
            } finally {
                _refreshing.value = false
                _awaitingSync.value = false
                _isFetchingExams.value = false
            }
        }
    }

    private suspend fun runSyncSource(load: suspend () -> SourceResult): SourceResult = try {
        load()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        SourceResult(false, warning = describeTimetableSyncError(e), failure = e)
    }

    private suspend fun syncLessons(
        terms: List<Int>, today: String, current: Int, catalog: Result<Boolean>?, attempt: AutoSyncSchedule,
    ): SourceResult {
        val warnings = mutableListOf<String>()
        if (catalog?.isFailure == true) warnings.add("Chưa cập nhật được danh sách học kỳ; dùng danh sách đã lưu.")
        val failures = mutableListOf<Throwable>()
        var changed = false
        var currentHasDatedLessons = false
        val failedTerms = mutableSetOf<Int>()
        val pending = lessonRetryTerms?.takeIf { attempt.retries > 0 && it.first == attempt.startedAt }?.second
        val requested = if (pending == null) terms else terms.filter { it in pending }
        for (term in requested) {
            val result = repository.refreshTimetable(term, today, term == current)
            result.onSuccess { commit ->
                changed = changed || commit?.changed == true
                if (term == current) currentHasDatedLessons = commit?.hasDatedLessons == true
            }.onFailure {
                failedTerms.add(term)
                failures.add(it)
                warnings.add("HK $term: ${it.message ?: "Chưa tải được lịch."}")
            }
        }
        lessonRetryTerms = if (catalog?.isSuccess == true && failedTerms.isNotEmpty())
            attempt.startedAt to failedTerms else null
        if (catalog?.getOrNull() == true && currentHasDatedLessons && failures.isEmpty()) {
            val currentWindow = semesterWindows.firstOrNull { it.code == current && it.current }
            val oldTerms = semesterWindows.filter { it.ended && currentWindow != null && it.start < currentWindow.start }
                .map { it.code }
            if (oldTerms.isNotEmpty()) {
                changed = try {
                    repository.pruneOldTerms(oldTerms, today) || changed
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("TimetableViewModel", "Could not prune completed semesters", e)
                    changed
                }
            }
        }
        if (terms.isEmpty()) warnings.add("Chưa xác định được học kỳ để tải lịch học.")
        val failure = failures.firstOrNull().takeIf { requested.size == failures.size }
            ?: catalog?.exceptionOrNull().takeIf { terms.isEmpty() }
        return SourceResult(
            terms.isNotEmpty() && failures.isEmpty() && catalog?.isSuccess == true,
            changed, warnings.takeIf { it.isNotEmpty() }?.joinToString("\n"), failure,
        )
    }

    private suspend fun syncExams(terms: List<Int>, today: String, attempt: AutoSyncSchedule): SourceResult {
        val warnings = mutableListOf<String>()
        var changed = false
        val failed = mutableMapOf<Int, Set<Boolean>>()
        val pending = examRetryTypes?.takeIf { attempt.retries > 0 && it.first == attempt.startedAt }?.second
        for (term in terms) {
            val types = if (pending == null) setOf(false, true) else pending[term] ?: continue
            val result = repository.fetchAndSaveExams(term, today, types)
            changed = changed || result.changed
            if (result.failedTypes.isNotEmpty()) failed[term] = result.failedTypes
            result.issue?.let { warnings.add("HK $term: $it") }
        }
        examRetryTypes = if (failed.isEmpty()) null else attempt.startedAt to failed
        if (terms.isEmpty()) warnings.add("Chưa xác định được học kỳ để tải lịch thi.")
        return SourceResult(warnings.isEmpty(), changed, warnings.takeIf { it.isNotEmpty() }?.joinToString("\n"))
    }

    private fun saveSyncOutcome(source: String, attempt: AutoSyncSchedule, result: SourceResult, manual: Boolean) {
        val now = System.currentTimeMillis()
        val schedule = attempt.finish(now, result.success)
        if (!manual || result.success) authStore.saveSyncSchedule(source, schedule.encode())
        if (result.success || result.changed) {
            authStore.lastSyncTime = now
            _lastSyncTime.value = now
        }
        if (result.changed) repository.updateWidget()
    }

    private fun reportSyncFailure(issue: String, warning: String?, showDialog: Boolean, cause: Throwable? = null) {
        val detail = RustScheduleCore.syncFailureDetail(issue, warning, showDialog)
        if (showDialog) {
            _error.value = detail
            _syncStatus.value = TimetableSyncStatus.Failure(detail)
        } else {
            Log.w("TimetableViewModel", "Automatic timetable sync failed: $detail", cause)
        }
    }

    suspend fun waitForNextAutoSync(): Long {
        while (syncJob?.isActive == true) syncJob?.join()
        if (!authStore.isLoggedIn) return SYNC_DAY_MILLIS
        val now = System.currentTimeMillis()
        val lessons = lessonSyncSchedule().delayMillis(now, daily = true)
        val exams = examSyncSchedule().delayMillis(now, daily = false)
        if (lessons == 0L || exams == 0L) {
            startSync(lessons = lessons == 0L, exams = exams == 0L, manual = false)
            syncJob?.join()
            val finished = System.currentTimeMillis()
            return minOf(lessonSyncSchedule().delayMillis(finished, daily = true),
                examSyncSchedule().delayMillis(finished, daily = false))
        }
        _awaitingSync.value = false
        return minOf(lessons, exams)
    }

    fun saveLessonNote(lessonId: String, note: String) {
        viewModelScope.launch {
            repository.saveLessonNote(lessonId, note)
        }
    }

    /** Compare normalized local calendar dates, resolved natively in Rust core. */
    private fun currentWeekNumber(weekList: List<WeekEntity>, todayYmd: String): Int? =
        RustScheduleCore.currentWeekNumber(weekList, todayYmd)
}


private fun normalizeDateToYmd(dateStr: String): String =
    RustScheduleCore.normalizeDate(dateStr)

private fun mondayOfLocalWeek(ymd: String): String =
    RustScheduleCore.mondayOfWeek(ymd) ?: ymd

/**
 * Swipe one CALENDAR DAY, even across a week boundary. Bounds come from
 * actual semester weeks in Room; resolved natively in Rust core.
 */
internal fun adjacentTimetableDay(
    selectedYmd: String,
    direction: Int,
    weeks: List<WeekEntity>,
): Pair<String, Int>? =
    RustScheduleCore.adjacentTimetableDay(selectedYmd, direction, weeks)

internal data class TimelineSchedule(
    val hasNoLessons: Boolean,
    val hasNoExams: Boolean,
    val grouped: Map<String, List<ScheduleItem>>,
)

internal sealed interface ScheduleItem {
    val date: String

    data class Lesson(
        val lesson: LessonEntity,
        val timeDisplay: String,
        override val date: String,
    ) : ScheduleItem

    data class Exam(
        val exam: ExamEntity,
        val endTime: String,
        override val date: String,
    ) : ScheduleItem
}

/** One lazy item per card, avoiding composing every card in a whole day. */
private data class TimetableListRow(
    val date: String,
    val item: ScheduleItem?,
    val firstInDay: Boolean,
    val lastInDay: Boolean,
    val rail: Pair<String, String>?,
    val key: String,
) {
    val contentType: String = when (item) {
        null -> "empty-day"
        is ScheduleItem.Lesson -> "lesson"
        is ScheduleItem.Exam -> "exam"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimetableScreen(
    viewModel: TimetableViewModel,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val availableSemesters by viewModel.availableSemesters.collectAsStateWithLifecycle()
    val selectedSemesters by viewModel.selectedSemesters.collectAsStateWithLifecycle()
    var showSemesterOptions by remember { mutableStateOf(false) }
    var draftSemesters by remember { mutableStateOf<Set<Int>>(emptySet()) }
    if (showSemesterOptions) {
        AlertDialog(
            onDismissRequest = { showSemesterOptions = false },
            title = { Text("Hiển thị học kỳ") },
            text = {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { draftSemesters = emptySet() },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.RadioButton(
                            selected = draftSemesters.isEmpty(),
                            onClick = { draftSemesters = emptySet() },
                        )
                        Text("Tất cả")
                    }
                    LazyColumn(modifier = Modifier.heightIn(max = 300.dp)) {
                        items(availableSemesters, key = { it }) { term ->
                            val checked = term in draftSemesters
                            val toggle = {
                                draftSemesters = if (checked) draftSemesters - term else draftSemesters + term
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable { toggle() },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                androidx.compose.material3.Checkbox(checked = checked, onCheckedChange = { toggle() })
                                Text("Học kỳ $term")
                            }
                        }
                    }
                    Text(
                        "Chỉ lọc lịch đang hiển thị. App vẫn tự đồng bộ tất cả học kỳ.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setSelectedSemesters(draftSemesters)
                    showSemesterOptions = false
                }) { Text("Áp dụng") }
            },
            dismissButton = { TextButton(onClick = { showSemesterOptions = false }) { Text("Đóng") } },
        )
    }
    val weeks by viewModel.weeks.collectAsStateWithLifecycle()
    val avatarPath by viewModel.avatarPath.collectAsStateWithLifecycle()
    val studentName by viewModel.studentName.collectAsStateWithLifecycle()
    val timeline by viewModel.timeline.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val awaitingSync by viewModel.awaitingSync.collectAsStateWithLifecycle()
    val lastSyncTime by viewModel.lastSyncTime.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val returnToTodayRequest by viewModel.returnToTodayRequest.collectAsStateWithLifecycle()
    var noteLesson by remember { mutableStateOf<LessonEntity?>(null) }

    // The visible timeline starts at today and never exposes past lessons.
    // Re-evaluate the local date after midnight without background polling.
    var todayStr by remember { mutableStateOf(RustScheduleCore.localTodayYmd()) }
    // Day selection is local UI state, initialized from the phone's calendar.
    var selectedDay by remember { mutableStateOf(todayStr) }
    // Derive the visible week from the selected day immediately. The timeline
    // itself is semester-wide and must not wait for a week-specific Room Flow.
    val weekBounds = remember(weeks) {
        weeks.map { week ->
            Triple(
                normalizeDateToYmd(week.ngayBatDau),
                normalizeDateToYmd(week.ngayKetThuc),
                week.tuanHocKy,
            )
        }
    }
    // Keep a short initial window. Even when the portal has no more weeks,
    // scrolling is allowed to request additional future calendar days.
    var loadedDayCount by remember(viewModel.hocKy, todayStr) { mutableIntStateOf(14) }
    val lastLoadedDay = remember(todayStr, loadedDayCount) {
        RustScheduleCore.moveCalendarDay(todayStr, loadedDayCount - 1) ?: todayStr
    }
    // Only explicit day taps/swipes request a programmatic scroll. A day
    // inferred from vertical scrolling must not scroll the list back.
    var requestedScrollDay by remember { mutableStateOf<String?>(null) }
    // Reopening TKB returns to today. Do not let an asynchronous week
    // emission overwrite a date explicitly picked by the user.
    androidx.compose.runtime.LaunchedEffect(viewModel) {
        selectedDay = todayStr
        viewModel.focusToday()
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val actualToday = RustScheduleCore.localTodayYmd()
                if (actualToday != todayStr) {
                    todayStr = actualToday
                    selectedDay = actualToday
                }
                viewModel.updateToday()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Re-select the real local date at midnight while the screen stays open.
    // One suspended delay until the next midnight, not repeated CPU polling.
    androidx.compose.runtime.LaunchedEffect(viewModel) {
        while (true) {
            val nextMidnight = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            delay((nextMidnight - System.currentTimeMillis() + 100L).coerceAtLeast(1000L))
            val actualToday = RustScheduleCore.localTodayYmd()
            if (todayStr != actualToday) {
                todayStr = actualToday
                selectedDay = actualToday
                viewModel.updateToday()
            }
        }
    }

    // The picker follows the TOP of the scrolling timeline, including dates
    // not represented by a synced WeekEntity in SQLite.
    val startDayYmd = remember(selectedDay) { mondayOfLocalWeek(selectedDay) }

    val allGrouped = timeline?.grouped.orEmpty()

    val eventDays = allGrouped.keys

    // Keep dates earlier than today inaccessible, including via horizontal swipes.
    // A far-future calendar tap extends the data window only as far as needed.
    // 0 denotes an as-yet-unsynced week, never write that as a selected week.
    fun selectDay(date: String, weekNumber: Int) {
        if (date < todayStr) return
        if (date > lastLoadedDay) {
            loadedDayCount = RustScheduleCore.calculateExtendedDayCount(loadedDayCount, lastLoadedDay, date)
        }
        selectedDay = date
        requestedScrollDay = date
        if (weekNumber > 0 && viewModel.selectedWeek.value != weekNumber) {
            viewModel.selectWeek(weekNumber)
        }
    }

    fun changeSelectedDay(direction: Int) {
        val nextDate = RustScheduleCore.moveCalendarDay(selectedDay, direction) ?: return
        if (nextDate < todayStr) return
        val week = weekBounds.firstOrNull { (start, end, _) -> nextDate in start..end }?.third ?: 0
        selectDay(nextDate, week)
    }

    // Only materialize the current window. The database may end in the
    // middle of that window; dates beyond its last known week are placeholders,
    // not a reason to stop pagination.
    val displayedGrouped: Map<String, List<ScheduleItem>> =
        remember(todayStr, loadedDayCount, allGrouped) {
            val windowDates = RustScheduleCore.generateDateWindow(todayStr, loadedDayCount)
            windowDates.associateWith { date -> allGrouped[date].orEmpty() }
        }
    // Weeks are a database synchronization boundary: an empty day within a
    // saved week is a genuine no-class day; outside it we have no schedule.
    val syncedDays = remember(displayedGrouped, weekBounds) {
        displayedGrouped.keys.filterTo(mutableSetOf()) { day ->
            weekBounds.any { (start, end, _) -> day in start..end }
        }
    }
    // Precompute day labels once for lazy composition.
    val (flatRows, firstRowByDay) = remember(displayedGrouped) {
        val days = displayedGrouped.entries.toList()
        val offsets = RustScheduleCore.dayRowOffsets(days.map { it.value.size }.toIntArray())
        val rows = buildList(offsets.last()) {
            days.forEachIndexed { dayIndex, (date, dayItems) ->
                val rail = RustScheduleCore.dayRail(date)
                val first = offsets[dayIndex]
                val end = offsets[dayIndex + 1]
                for (row in first until end) {
                    val index = row - first
                    val item = dayItems.getOrNull(index)
                    val itemKey = when (item) {
                        null -> "empty-$date"
                        is ScheduleItem.Lesson -> "$date-lesson-${item.lesson.hocKy}-${item.lesson.occurrenceId}"
                        is ScheduleItem.Exam -> "$date-exam-${item.exam.id}-$index"
                    }
                    add(TimetableListRow(date, item, row == first, row + 1 == end, rail, itemKey))
                }
            }
        }
        rows to days.mapIndexed { index, day -> day.key to offsets[index] }.toMap()
    }
    // Day zero is always today. Preserve scroll while new pages arrive, but
    // reset to today's boundary when the local date or semester changes.
    val listState = key(todayStr, weeks.isNotEmpty(), viewModel.hocKy) {
        rememberLazyListState(initialFirstVisibleItemIndex = 0)
    }
    // A repeat tap on the TKB tab immediately returns to the first row
    // without animating across potentially thousands of unloaded dates.
    androidx.compose.runtime.LaunchedEffect(returnToTodayRequest) {
        if (returnToTodayRequest > 0) {
            requestedScrollDay = todayStr
            listState.scrollToItem(0)
            selectedDay = todayStr
            loadedDayCount = 14
            requestedScrollDay = null
        }
    }
    // Prefetch more days whenever the list approaches its current end,
    // including AFTER the final week saved in SQLite. The next page is
    // appended only on demand; the list state is stable across appends.
    androidx.compose.runtime.LaunchedEffect(listState, flatRows) {
        snapshotFlow {
            listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
        }.distinctUntilChanged().collect { lastVisible ->
            val lastLoaded = flatRows.lastOrNull()?.date
            if (lastLoaded != null &&
                RustScheduleCore.shouldAppendDays(lastVisible, flatRows.size, lastLoaded)
            ) {
                loadedDayCount += 7
            }
        }
    }

    // The FIRST visible card touching the viewport's top edge controls the
    // highlighted date. No waiting for gesture completion or switching pages.
    // Do not force-select the final date when it is merely visible at bottom.
    androidx.compose.runtime.LaunchedEffect(listState, flatRows, weekBounds) {
        snapshotFlow {
            val layout = listState.layoutInfo
            layout.visibleItemsInfo.firstOrNull { item ->
                item.offset + item.size > layout.viewportStartOffset
            }?.index ?: listState.firstVisibleItemIndex
        }.distinctUntilChanged().collect { index ->
            if (requestedScrollDay != null) return@collect
            val visibleDay = flatRows.getOrNull(index)?.date ?: return@collect
            if (visibleDay != selectedDay) {
                selectedDay = visibleDay
                weekBounds.firstOrNull { (start, end, _) -> visibleDay in start..end }
                    ?.third?.let { week ->
                        if (viewModel.selectedWeek.value != week) viewModel.selectWeek(week)
                    }
            }
        }
    }

    // Picker taps navigate to their loaded date, including newly requested
    // future pages. Large jumps skip costly off-screen scroll animation.
    androidx.compose.runtime.LaunchedEffect(requestedScrollDay, firstRowByDay, listState) {
        val requested = requestedScrollDay ?: return@LaunchedEffect
        val target = firstRowByDay[requested] ?: return@LaunchedEffect
        val firstVisible = listState.firstVisibleItemIndex
        if (firstVisible != target) {
            if (listState.isScrollInProgress || kotlin.math.abs(target - firstVisible) > 4) {
                listState.scrollToItem(target)
            } else {
                listState.animateScrollToItem(target)
            }
        }
        if (requestedScrollDay == requested) requestedScrollDay = null
    }

    val isDark = LocalGlassConfig.current.dark
    val infiniteTransition = rememberInfiniteTransition(label = "spin")
    val spinAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(animation = tween(1000, easing = FastOutSlowInEasing)),
        label = "spinAngle",
    )

    Scaffold(
        topBar = {
            // Student header follows the portal's avatar/name/ID layout.
            // Use the app's blue primary instead of introducing teal accents.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Transparent)
                    .statusBarsPadding()
                    .height(64.dp)
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .shadow(
                            elevation = 3.dp,
                            shape = CircleShape,
                            spotColor = if (isDark) Color.Black.copy(alpha = 0.4f) else Color(0x18000000),
                        )
                        .background(
                            if (isDark) Color.White.copy(alpha = 0.12f)
                            else Color.White.copy(alpha = 0.65f),
                            CircleShape,
                        )
                        .border(
                            1.dp,
                            if (isDark) Color.White.copy(alpha = 0.20f)
                            else Color.White.copy(alpha = 0.85f),
                            CircleShape,
                        )
                        .clip(CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    UserAvatar(
                        avatarPath = avatarPath,
                        defaultIcon = Icons.Default.Person,
                        modifier = Modifier.fillMaxSize(),
                        iconSize = 22.dp,
                        contentDescription = "Ảnh đại diện sinh viên",
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    if (!studentName.isNullOrBlank()) {
                        Text(
                            text = studentName.orEmpty(),
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = viewModel.studentId.ifBlank { "Chưa có MSSV" }.uppercase(Locale.ROOT),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.78f),
                        maxLines = 1,
                    )
                    Text(
                        text = if (selectedSemesters.isEmpty()) "Học kỳ: Tất cả ▾"
                            else "Học kỳ ${selectedSemesters.sorted().joinToString(" // ")} ▾",
                        modifier = Modifier.clickable(enabled = !refreshing) {
                            draftSemesters = selectedSemesters
                            showSemesterOptions = true
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .shadow(
                            elevation = 3.dp,
                            shape = CircleShape,
                            spotColor = if (isDark) Color.Black.copy(alpha = 0.4f) else Color(0x18000000),
                        )
                        .background(
                            if (isDark) Color.White.copy(alpha = 0.12f)
                            else Color.White.copy(alpha = 0.65f),
                            CircleShape,
                        )
                        .border(
                            1.dp,
                            if (isDark) Color.White.copy(alpha = 0.20f)
                            else Color.White.copy(alpha = 0.85f),
                            CircleShape,
                        )
                        .clip(CircleShape)
                        .expressiveClickable(enabled = !refreshing) { viewModel.refresh() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Đồng bộ thời khóa biểu",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .size(20.dp)
                            .then(if (refreshing) Modifier.rotate(spinAngle) else Modifier),
                    )
                }
            }
        },
        containerColor = Color.Transparent,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
        ) {
            // Weekly calendar replaces the old "Tuần 10" capsule.
            // Swipe horizontally for nearby weeks, down to show the month.
            WeekDatePicker(
                weekStartYmd = startDayYmd,
                selectedYmd = selectedDay,
                todayYmd = todayStr,
                eventDays = eventDays,
                availableWeeks = weeks,
                onPickDate = { date, weekNumber -> selectDay(date, weekNumber) },
                onMoveDay = { direction -> changeSelectedDay(direction) },
            )

            Spacer(modifier = Modifier.height(10.dp))

            error?.let {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    colors = CardDefaults.cardColors(
                    contentColor = MaterialTheme.colorScheme.onSurface,
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                    ),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            if (timeline == null || (weeks.isEmpty() && timeline?.hasNoExams == true && (refreshing || awaitingSync))) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(bottom = contentPadding.calculateBottomPadding() + 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    LoadingIndicator(modifier = Modifier.size(36.dp), color = MaterialTheme.colorScheme.primary)
                }
            } else if (displayedGrouped.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(bottom = contentPadding.calculateBottomPadding() + 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = when {
                            error?.startsWith("Không đọc được thời khóa biểu đã lưu") == true ->
                                "Không đọc được lịch đã lưu."
                            weeks.isEmpty() && timeline?.hasNoLessons == true ->
                                "Chưa có thời khóa biểu được đồng bộ."
                            else -> "Không tìm thấy tuần học trong lịch đã lưu."
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                    )
                }
            } else if (displayedGrouped.isNotEmpty()) {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        // The timeline continues across week boundaries without a pager.
                        contentPadding = PaddingValues(
                            top = 4.dp,
                            bottom = contentPadding.calculateBottomPadding() + 16.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                    items(
                        items = flatRows,
                        key = { it.key },
                        contentType = { it.contentType },
                    ) { row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    top = if (row.firstInDay) 8.dp else 0.dp,
                                    bottom = if (row.lastInDay) 8.dp else 0.dp,
                                ),
                            verticalAlignment = Alignment.Top,
                        ) {
                            if (row.firstInDay) {
                                DayRail(rail = row.rail, isToday = row.date == todayStr)
                            } else {
                                Spacer(modifier = Modifier.width(48.dp))
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                when (val item = row.item) {
                                    null -> Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(76.dp),
                                        shape = AppCardDefaults.shape,
                                        colors = AppCardDefaults.colors(),
                                        elevation = AppCardDefaults.elevation(),
                                        border = AppCardDefaults.border(),
                                    ) {
                                        Box(
                                            modifier = Modifier.fillMaxSize(),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = if (row.date in syncedDays || lastSyncTime > 0L)
                                                    "Không có lịch học hoặc lịch thi."
                                                else "Chưa đồng bộ",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.70f),
                                                textAlign = TextAlign.Center,
                                            )
                                        }
                                    }
                                    is ScheduleItem.Lesson -> {
                                        val id = item.lesson.occurrenceId
                                        val noteFlow = remember(viewModel, id) {
                                            viewModel.lessonNotes.map { it[id].orEmpty() }.distinctUntilChanged()
                                        }
                                        val note by noteFlow.collectAsStateWithLifecycle(viewModel.lessonNotes.value[id].orEmpty())
                                        LessonCard(
                                            lesson = item.lesson,
                                            time = item.timeDisplay,
                                            isToday = row.date == todayStr,
                                            note = note,
                                            onEditNote = { noteLesson = item.lesson },
                                        )
                                    }
                                    is ScheduleItem.Exam -> ExamCard(
                                        exam = item.exam,
                                        endTime = item.endTime,
                                        isToday = row.date == todayStr,
                                    )
                                }
                            }
                        }
                    }
                }
                }
            }
        }
    }

    noteLesson?.let { lesson ->
        LessonNoteDialog(
            lesson = lesson,
            initialNote = viewModel.lessonNotes.value[lesson.occurrenceId].orEmpty(),
            onDismiss = { noteLesson = null },
            onSave = { note ->
                viewModel.saveLessonNote(lesson.occurrenceId, note)
                noteLesson = null
            },
        )
    }
}

@Composable
private fun DayRail(rail: Pair<String, String>?, isToday: Boolean) {
    // Day labels are cached with the week's flattened rows.
    val weekday = rail?.second.orEmpty()
    Column(
        modifier = Modifier.width(48.dp).padding(top = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = rail?.first.orEmpty(),
            style = MaterialTheme.typography.headlineMedium,
            color = if (isToday) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = weekday,
            style = MaterialTheme.typography.bodySmall,
            color = if (isToday) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Measure against the real space left after the pencil/exam badge.
 * Fit the subject on ONE line without changing the font for short names.
 * Very long names fall back to an ellipsis once the legible minimum is hit.
 */
@Composable
private fun AutoFitSubjectTitle(
    title: String,
    modifier: Modifier = Modifier,
) {
    val baseStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
    // Shrink through the real text layout instead of BoxWithConstraints
    // subcomposition plus repeated TextMeasurer passes while the list scrolls.
    var fontSize by remember(title, baseStyle.fontSize) { mutableStateOf(baseStyle.fontSize) }
    var fitted by remember(title, baseStyle.fontSize) { mutableStateOf(false) }
    val atMinimum = fontSize.value <= 10f
    Text(
        text = title,
        style = baseStyle.copy(fontSize = fontSize),
        maxLines = 1,
        softWrap = false,
        overflow = if (atMinimum) TextOverflow.Ellipsis else TextOverflow.Clip,
        onTextLayout = { layout ->
            if (!fitted) {
                if (layout.didOverflowWidth && !atMinimum) {
                    fontSize = (fontSize.value - 0.5f).coerceAtLeast(10f).sp
                } else {
                    fitted = true
                }
            }
        },
        modifier = modifier
            .fillMaxWidth()
            .drawWithContent { if (fitted) drawContent() },
    )
}

@Composable
private fun LessonCard(
    lesson: LessonEntity,
    time: String,
    isToday: Boolean,
    note: String,
    onEditNote: () -> Unit,
) {
    val isDark = LocalGlassConfig.current.dark
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = AppCardDefaults.shape,
        colors = AppCardDefaults.colors(),
        elevation = AppCardDefaults.elevation(),
        border = if (isToday) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                 else AppCardDefaults.border(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            // The pencil replaces the old credits badge. The note editor
            // opens only when the student taps it; the original icon-button
            // style is retained (no newly added Liquid Glass buttons).
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                AutoFitSubjectTitle(
                    title = lesson.tenMon,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(
                    onClick = onEditNote,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = if (note.isBlank()) "Thêm ghi chú" else "Sửa ghi chú",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(5.dp))

            // Time & Period pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.45f))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Default.AccessTime,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = time,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "• T${lesson.tietBatDau} · ${lesson.soTiet} tiết",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    maxLines = 1,
                )
            }

            Spacer(modifier = Modifier.height(7.dp))

            // Details info
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Default.MeetingRoom,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Phòng: ${lesson.maPhong.ifBlank { "—" }}",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Default.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "GV: ${lesson.tenGiangVien.ifBlank { "—" }}",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Default.School,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "${lesson.maMon} • Nhóm ${lesson.maNhom}${if (lesson.tenLop.isNotBlank()) " • Lớp " + lesson.tenLop else ""}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                )
            }

            // Only saved notes occupy a row; empty cards show the pencil only.
            if (note.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                        .expressiveClickable(onClick = onEditNote)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 3,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun LessonNoteDialog(
    lesson: LessonEntity,
    initialNote: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var note by rememberSaveable(lesson.occurrenceId, initialNote) { mutableStateOf(initialNote) }
    val focusRequester = remember { FocusRequester() }
    val colors = MaterialTheme.colorScheme

    Dialog(onDismissRequest = onDismiss) {
        val keyboard = LocalSoftwareKeyboardController.current
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = colors.surfaceContainerHigh,
            contentColor = colors.onSurface,
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = colors.primary,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Ghi chú",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Đóng",
                            modifier = Modifier.size(20.dp),
                            tint = colors.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    text = lesson.tenMon,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
                TextField(
                    value = note,
                    onValueChange = { value ->
                        if (value.length <= 500) note = value
                    },
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                    textStyle = MaterialTheme.typography.bodyMedium,
                    placeholder = {
                        Text("Nhập ghi chú buổi học…", style = MaterialTheme.typography.bodyMedium)
                    },
                    shape = RoundedCornerShape(16.dp),
                    minLines = 2,
                    maxLines = 6,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = colors.surfaceContainerLowest,
                        unfocusedContainerColor = colors.surfaceContainerLowest,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = if (note.isBlank()) "Để trống để xoá ghi chú" else "${note.length}/500",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = { onSave(note.trim()) },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp),
                    ) {
                        Text("Lưu")
                    }
                }
            }
        }
        LaunchedEffect(Unit) {
            focusRequester.requestFocus()
            withFrameNanos { }
            keyboard?.show()
        }
    }
}

@Composable
private fun ExamCard(exam: ExamEntity, endTime: String, isToday: Boolean) {
    val isDark = LocalGlassConfig.current.dark
    val examRed = Color(0xFFE53935)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = AppCardDefaults.shape,
        colors = AppCardDefaults.colors(),
        elevation = AppCardDefaults.elevation(),
        border = if (isToday) BorderStroke(1.5.dp, examRed)
                 else AppCardDefaults.border(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Tên môn & Huy hiệu "THI" màu đỏ thay cho phần tín chỉ
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                AutoFitSubjectTitle(
                    title = exam.tenMon,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                // Thay phần "1 TC" bằng màu đỏ "THI"
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(examRed.copy(alpha = 0.16f))
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = "THI",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold),
                        color = examRed,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Giờ thi & thời lượng pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(examRed.copy(alpha = 0.10f))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Default.AccessTime,
                    contentDescription = null,
                    tint = examRed,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "${exam.gioBatDau}${if (endTime.isNotBlank()) " – $endTime" else ""}",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = examRed,
                    ),
                )
                if (exam.soPhut > 0) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "• ${exam.soPhut} phút",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    )
                }
                if (exam.isGiuaKy) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "• Giữa kỳ",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            ExamCountdown(exam)

            // Phòng thi & Địa điểm
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Default.MeetingRoom,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Phòng: ${exam.maPhong.ifBlank { "—" }}${if (exam.diaDiemThi.isNotBlank()) " • " + exam.diaDiemThi else ""}",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            // SBD & Hình thức thi
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Default.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "SBD: ${exam.soBaoDanh.ifBlank { "—" }}${if (exam.hinhThucThi.isNotBlank()) " • Hình thức: " + exam.hinhThucThi else ""}",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            if (exam.dotThi.isNotBlank() || exam.ghiChuSv.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Default.School,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "${exam.maMon}${if (exam.dotThi.isNotBlank()) " • Đợt " + exam.dotThi else ""}${if (exam.ghiChuSv.isNotBlank()) " • " + exam.ghiChuSv else ""}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                    )
                }
            }
        }
    }
}
