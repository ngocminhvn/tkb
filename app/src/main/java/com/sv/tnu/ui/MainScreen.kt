package com.sv.tnu.ui

import android.app.ActivityManager
import androidx.compose.runtime.withFrameNanos
import com.sv.tnu.ui.components.AppHeaderRow
import com.sv.tnu.ui.components.StudentHeader


import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sv.tnu.data.AuthStore
import com.sv.tnu.grades.GradeRepository
import com.sv.tnu.grades.GradeViewModel
import com.sv.tnu.schools.SchoolRepository
import com.sv.tnu.schools.tnut.TnutApiClient
import com.sv.tnu.ui.glass.GlassTabBar
import com.sv.tnu.update.AppUpdateViewModel
import com.sv.tnu.vmFactory
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

enum class NavigationTab(val title: String, val icon: ImageVector) {
    INFO("Thông tin", Icons.Default.Person),
    TIMETABLE("Thời khóa biểu", Icons.Default.Home),
    SETTINGS("Cài đặt", Icons.Default.Settings),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MainScreen(
    authStore: AuthStore,
    repository: SchoolRepository,
    timetableViewModel: TimetableViewModel,
    appUpdateViewModel: AppUpdateViewModel = viewModel(),
    onLogout: () -> Unit,
) {
    val home = NavigationTab.TIMETABLE.ordinal
    val pager = rememberPagerState(initialPage = home) { NavigationTab.entries.size }
    val scope = rememberCoroutineScope()
    val account = timetableViewModel.studentId
    val appContext = LocalContext.current.applicationContext
    val gradeRepository = remember(account, authStore) {
        GradeRepository(appContext, authStore, lazy { TnutApiClient.create(authStore) })
    }
    val lowRam = remember(appContext) {
        appContext.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true
    }
    var firstFrameReady by remember { mutableStateOf(false) }
    LaunchedEffect(gradeRepository) {
        withFrameNanos { }
        firstFrameReady = true
        if (account.isNotBlank()) gradeRepository.loadCachedTranscript()
    }
    val selectedIndex = pager.settledPage
    var showQuiz by rememberSaveable { mutableStateOf(false) }
    var showGrades by rememberSaveable { mutableStateOf(false) }
    val firstLoginRenderEpoch by timetableViewModel.firstLoginRenderEpoch.collectAsState()
    val isDark = com.sv.tnu.ui.glass.LocalGlassConfig.current.dark

    // Keep the outgoing detail screen visible until navigation finishes.
    LaunchedEffect(selectedIndex) {
        if (selectedIndex == NavigationTab.INFO.ordinal) timetableViewModel.loadStudentInfo()
        if (selectedIndex != NavigationTab.SETTINGS.ordinal) {
            showQuiz = false
            showGrades = false
        }
    }

    val context = LocalContext.current
    LaunchedEffect(context) { com.sv.tnu.widget.NextLessonWidgetProvider.requestUpdate(context) }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, timetableViewModel, appUpdateViewModel) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            appUpdateViewModel.checkForUpdate()
            while (true) {
                delay(timetableViewModel.waitForNextAutoSync().coerceAtLeast(1_000L))
            }
        }
    }

    fun selectNavigationTab(index: Int) {
        if (index !in NavigationTab.entries.indices) return
        if (index == home) timetableViewModel.requestReturnToToday()
        scope.launch {
            val distance = abs(index - (pager.currentPage + pager.currentPageOffsetFraction))
            val duration = (110 + 120 * distance.coerceIn(0f, 1f)).roundToInt()
            pager.animateScrollToPage(index, animationSpec = tween(duration, easing = FastOutSlowInEasing))
        }
    }

    BackHandler(enabled = selectedIndex != NavigationTab.TIMETABLE.ordinal && !showQuiz && !showGrades) {
        selectNavigationTab(NavigationTab.TIMETABLE.ordinal)
    }
    BackHandler(enabled = selectedIndex == NavigationTab.SETTINGS.ordinal && (showQuiz || showGrades)) {
        showQuiz = false
        showGrades = false
    }

    var showCalendarExport by remember { mutableStateOf(false) }
    if (showCalendarExport) CalendarExportDialog(timetableViewModel) { showCalendarExport = false }

    // Detail screens own their refresh/back actions until navigation settles.
    val sharedHeader = !showGrades && !showQuiz
    val tabHeader: @Composable (Boolean) -> Unit = { isHome ->
        if (sharedHeader) {
            AppHeaderRow {}
        } else {
            StudentHeader(
                viewModel = timetableViewModel,
                showHomeIcon = isHome,
                onBack = { selectNavigationTab(home) },
                onHomeInfo = { showCalendarExport = true },
            )
        }
    }

    // Reserve space at the end of scrollable content, never outside its viewport.
    val tabContentPadding = PaddingValues(bottom = 104.dp)
    Box(modifier = Modifier.fillMaxSize()) {
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxSize(),
            beyondViewportPageCount = if (firstFrameReady && !lowRam) 1 else 0,
            userScrollEnabled = !showQuiz && !showGrades && !WindowInsets.isImeVisible,
            flingBehavior = PagerDefaults.flingBehavior(
                state = pager,
                pagerSnapDistance = PagerSnapDistance.atMost(1),
                snapAnimationSpec = spring(dampingRatio = 0.83f, stiffness = 438.649f),
                snapPositionalThreshold = 0.40f,
            ),
            overscrollEffect = null,
        ) { page ->
            when (NavigationTab.entries[page]) {
                NavigationTab.TIMETABLE -> {
                    // Equivalent to leaving and reopening this tab once after the
                    // first successful sync; preserves the ViewModel and Room data.
                    // The epoch does not change on subsequent cached app starts.
                    key(firstLoginRenderEpoch) {
                        TimetableScreen(
                            viewModel = timetableViewModel,
                            topBar = { tabHeader(true) },
                            contentPadding = tabContentPadding,
                        )
                    }
                }
                NavigationTab.SETTINGS -> {
                    if (showGrades) {
                        val gradesVm: GradeViewModel = viewModel(
                            factory = vmFactory { GradeViewModel(gradeRepository) },
                        )
                        GradesScreen(
                            viewModel = gradesVm,
                            headerViewModel = timetableViewModel,
                            onBack = { showGrades = false },
                            contentPadding = tabContentPadding,
                        )
                    } else if (showQuiz) {
                        QuizScreen(
                            onBack = { showQuiz = false },
                            headerViewModel = timetableViewModel,
                            contentPadding = tabContentPadding,
                        )
                    } else {
                        SettingsScreen(
                            authStore = authStore,
                            repository = repository,
                            timetableViewModel = timetableViewModel,
                            appUpdateViewModel = appUpdateViewModel,
                            onLogout = onLogout,
                            onOpenGrades = { showGrades = true },
                            onOpenQuiz = { showQuiz = true },
                            active = selectedIndex == page,
                            topBar = { tabHeader(false) },
                            contentPadding = tabContentPadding,
                        )
                    }
                }
                NavigationTab.INFO -> StudentInfoScreen(
                    viewModel = timetableViewModel,
                    topBar = { tabHeader(false) },
                    contentPadding = tabContentPadding,
                )
            }
        }

        if (sharedHeader) {
            val onInfo = selectedIndex == NavigationTab.INFO.ordinal
            val loadingInfo by timetableViewModel.loadingInfo.collectAsState()
            StudentHeader(
                refreshingOverride = if (onInfo) loadingInfo else null,
                onRefresh = {
                    if (onInfo) timetableViewModel.loadStudentInfo(force = true)
                    else timetableViewModel.refresh()
                },
                viewModel = timetableViewModel,
                showHomeIcon = pager.currentPage == home,
                onBack = { selectNavigationTab(home) },
                onHomeInfo = { showCalendarExport = true },
                backEnabled = !pager.isScrollInProgress,
                // currentPage switches at the midpoint, where the old icon disappears.
                iconVisibility = { 1f - 2f * abs(pager.currentPageOffsetFraction) },
            )
        }

        // Floating Liquid Glass Navigation Bar
        val selectedColor = MaterialTheme.colorScheme.primary
        val unselectedColor = if (isDark) Color(0xFF9EA7B8) else Color(0xFF5E6573)

        // The bar stays fixed while pages move underneath it.
        GlassTabBar(
                    itemCount = NavigationTab.entries.size,
                    selectedIndex = pager.targetPage,
                    onSelected = { index -> selectNavigationTab(index) },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 24.dp, vertical = 12.dp)
                        .navigationBarsPadding(),
                    height = 56.dp,
                ) { index, isSelected ->
                    val tab = NavigationTab.entries[index]
                    val tint = if (isSelected) selectedColor else unselectedColor
                    Column(
                        modifier = Modifier.fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.title,
                            tint = tint,
                            modifier = Modifier.size(23.dp),
                        )
                    }
                }

        MainDialogs(timetableViewModel, appUpdateViewModel)
    }
}

@Composable
private fun MainDialogs(timetable: TimetableViewModel, update: AppUpdateViewModel) {
    val syncStatus by timetable.syncStatus.collectAsState()
    val sync = syncStatus
    if (sync != null) {
        TimetableSyncDialog(sync, onDismiss = timetable::dismissSyncStatus)
        return
    }
    val showUpdateDialog by update.showDialog.collectAsState()
    if (!showUpdateDialog) return
    val updateInfo by update.updateInfo.collectAsState()
    if (updateInfo == null) return
    val downloading by update.downloading.collectAsState()
    val downloadedBytes by update.downloadedBytes.collectAsState()
    val totalBytes by update.totalBytes.collectAsState()
    val downloadResult by update.downloadResult.collectAsState()
    val updateError by update.errorMessage.collectAsState()
    UpdateDialog(
        updateInfo = updateInfo,
        currentVersionName = update.currentVersionName,
        downloading = downloading,
        downloadedBytes = downloadedBytes,
        totalBytes = totalBytes,
        downloadResult = downloadResult,
        error = updateError,
        onDismiss = update::dismissDialog,
        onStartDownload = update::startDownload,
    )
}

/**
 * Trang "Thêm" cung cấp các tiện ích học tập (Xem điểm, Ôn tập).
 */
