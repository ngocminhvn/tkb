@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.sv.tnu.ui

import com.sv.tnu.ui.components.AppDialogSecondaryButton
import com.sv.tnu.ui.components.AppDialogPrimaryButton
import com.sv.tnu.ui.components.AppDialog

import com.sv.tnu.ui.theme.AppCardDefaults

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sv.tnu.ui.expressive.expressiveClickable
import com.sv.tnu.quiz.QuizDeck
import com.sv.tnu.quiz.QuizImportResult
import com.sv.tnu.quiz.QuizImporter
import com.sv.tnu.quiz.QuizQuestion
import com.sv.tnu.quiz.QuizStorage
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sv.tnu.quiz.QuizPracticeMode
import com.sv.tnu.quiz.QuizPracticeSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class QuizPage { LIBRARY, PREVIEW, PRACTICE }

/** Offline-only quiz section. Persistent data is wholly separate from TKB. */
internal class QuizMockViewModel : ViewModel() {
    var attempt: Attempt? = null

    class Attempt(
        val session: QuizPracticeSession,
        val startedAt: Long,
        val deadline: Long,
        var index: Int = 0,
        var finishedAt: Long = 0,
    )
}

@Composable
fun QuizScreen(
    onBack: () -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val context = LocalContext.current
    val isDark = com.sv.tnu.ui.glass.LocalGlassConfig.current.dark
    val scope = rememberCoroutineScope()
    val storage = remember(context) { QuizStorage(context) }
    val mock: QuizMockViewModel = viewModel()
    val restored = remember { mock.attempt }
    val sharedPrefs = remember(context) { context.getSharedPreferences("quiz_prefs", Context.MODE_PRIVATE) }

    var page by remember { mutableStateOf(if (restored == null) QuizPage.LIBRARY else QuizPage.PRACTICE) }
    var decks by remember { mutableStateOf<List<QuizDeck>>(emptyList()) }
    var selectedDeckId by remember { mutableStateOf<Long?>(null) }
    var imported by remember { mutableStateOf<QuizImportResult?>(null) }
    var deckName by remember { mutableStateOf("") }
    var showMissingOnly by remember { mutableStateOf(false) }
    var practice by remember { mutableStateOf(restored?.session) }
    var practiceQuestion by remember { mutableStateOf<QuizQuestion?>(null) }
    var currentIndex by remember { mutableIntStateOf(restored?.index ?: 0) }
    var selected by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var markedCorrect by remember { mutableStateOf<Boolean?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var deleteCandidate by remember { mutableStateOf<QuizDeck?>(null) }
    var showReviewDeckPicker by remember { mutableStateOf(false) }
    var reviewMode by remember { mutableStateOf(QuizPracticeMode.WRONG) }
    var mockMinutes by remember { mutableIntStateOf(30) }
    var practiceMode by remember { mutableStateOf(if (restored == null) QuizPracticeMode.PRACTICE else QuizPracticeMode.MOCK) }
    var questionFlags by remember { mutableIntStateOf(0) }
    var practiceStartedAt by remember { mutableStateOf(restored?.startedAt ?: 0L) }
    var mockDeadline by remember { mutableStateOf(restored?.deadline ?: 0L) }
    var finishedAt by remember { mutableStateOf(restored?.finishedAt ?: 0L) }

    // 4 tùy chọn làm bài trắc nghiệm: lưu vào SharedPreferences
    var shuffleQuestions by remember {
        mutableStateOf(sharedPrefs.getBoolean("quiz_shuffle_questions", true))
    }
    fun updateShuffleQuestions(enabled: Boolean) {
        shuffleQuestions = enabled
        sharedPrefs.edit().putBoolean("quiz_shuffle_questions", enabled).apply()
    }

    var shuffleOptions by remember {
        mutableStateOf(sharedPrefs.getBoolean("quiz_shuffle_options", true))
    }
    fun updateShuffleOptions(enabled: Boolean) {
        shuffleOptions = enabled
        sharedPrefs.edit().putBoolean("quiz_shuffle_options", enabled).apply()
    }

    // Chế độ tự động chấm (hiện đáp án ngay khi chọn): lưu vào SharedPreferences
    var autoGrade by remember {
        mutableStateOf(sharedPrefs.getBoolean("auto_grade", true))
    }
    fun updateAutoGrade(enabled: Boolean) {
        autoGrade = enabled
        sharedPrefs.edit().putBoolean("auto_grade", enabled).apply()
    }

    // Timer is on for every practice session. Advance is user-configurable.
    var autoAdvance by remember {
        mutableStateOf(sharedPrefs.getBoolean("quiz_auto_advance", false))
    }
    fun updateAutoAdvance(enabled: Boolean) {
        autoAdvance = enabled
        sharedPrefs.edit().putBoolean("quiz_auto_advance", enabled).apply()
    }

    var answerPending by remember { mutableStateOf(false) }
    var showFinishExamDialog by remember { mutableStateOf(finishedAt > 0L) }

    fun finishPractice() {
        if (showFinishExamDialog) return
        finishedAt = android.os.SystemClock.elapsedRealtime()
        mock.attempt?.takeIf { it.session === practice }?.finishedAt = finishedAt
        showFinishExamDialog = true
    }

    LaunchedEffect(mockDeadline, page) {
        if (page == QuizPage.PRACTICE && mockDeadline > 0L) {
            delay((mockDeadline - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L))
            finishPractice()
        }
    }

    fun refreshLibrary() {
        scope.launch {
            val list = withContext(Dispatchers.IO) { storage.listDecks() }
            decks = list
            if (selectedDeckId == null || list.none { it.id == selectedDeckId }) {
                selectedDeckId = list.firstOrNull()?.id
            }
        }
    }

    fun returnToLibrary() {
        mock.attempt = null
        page = QuizPage.LIBRARY
        practice = null
        practiceQuestion = null
        imported = null
        selected = emptySet()
        markedCorrect = null
        showFinishExamDialog = false
        finishedAt = 0L
        mockDeadline = 0L
        showReviewDeckPicker = false
        refreshLibrary()
    }

    suspend fun showPracticeQuestion(session: QuizPracticeSession, index: Int) {
        val question = session.questionAt(index)
        val flags = if (practiceMode == QuizPracticeMode.MOCK) 0 else storage.questionFlags(question.id)
        if (practice !== session) return
        questionFlags = flags
        currentIndex = index
        mock.attempt?.takeIf { it.session === session }?.index = index
        practiceQuestion = question
        selected = question.selected.orEmpty()
        markedCorrect = question.wasCorrect
    }

    LaunchedEffect(restored) {
        if (restored != null) {
            try {
                showPracticeQuestion(restored.session, restored.index)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                returnToLibrary()
                error = e.message ?: "Không khôi phục được bài thi thử."
            }
        }
    }

    fun openPractice(
        deck: QuizDeck,
        mode: QuizPracticeMode = QuizPracticeMode.PRACTICE,
        shuffle: Boolean = false,
        shuffleOpts: Boolean = false,
    ) {
        scope.launch {
            busy = true
            error = null
            try {
                val session = storage.openPractice(deck.id, mode, shuffle, shuffleOpts)
                if (session.size == 0) {
                    error = when (mode) {
                        QuizPracticeMode.WRONG -> "Chưa có câu trả lời sai để ôn lại."
                        QuizPracticeMode.DIFFICULT -> "Bộ đề chưa có câu được đánh dấu khó."
                        QuizPracticeMode.BOOKMARKED -> "Bộ đề chưa có câu được đánh dấu."
                        else -> "Bộ đề chưa có câu hỏi."
                    }
                } else {
                    practice = session
                    practiceMode = mode
                    showPracticeQuestion(session, 0)
                    practiceStartedAt = android.os.SystemClock.elapsedRealtime()
                    mockDeadline = if (mode == QuizPracticeMode.MOCK) practiceStartedAt + mockMinutes * 60_000L else 0L
                    if (mode == QuizPracticeMode.MOCK) {
                        mock.attempt = QuizMockViewModel.Attempt(session, practiceStartedAt, mockDeadline)
                    }
                    page = QuizPage.PRACTICE
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Không mở được bộ đề"
            } finally {
                busy = false
            }
        }
    }

    val practicePage = practice?.pageAt(currentIndex)
    LaunchedEffect(practice, practicePage, page) {
        if (page == QuizPage.PRACTICE) {
            try {
                practice?.prefetch(currentIndex)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // A foreground read retries if this page is later requested.
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                busy = true
                error = null
                try {
                    val result = QuizImporter.import(context, uri)
                    imported = result
                    deckName = result.title
                    showMissingOnly = result.questions.any { it.correct.isEmpty() }
                    page = QuizPage.PREVIEW
                } catch (e: Exception) {
                    error = e.message ?: "Không thể đọc file"
                } finally {
                    busy = false
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        refreshLibrary()
    }

    BackHandler(enabled = page != QuizPage.LIBRARY && !busy && !answerPending) { returnToLibrary() }

    if (showReviewDeckPicker) {
        AppDialog(
            onDismissRequest = { showReviewDeckPicker = false },
            icon = {
                Icon(
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            },
            title = { Text("Ôn tập thông minh") },
            scrollContent = false,
            text = {
                Column {
                    listOf(
                        listOf(QuizPracticeMode.WRONG, QuizPracticeMode.DIFFICULT),
                        listOf(QuizPracticeMode.BOOKMARKED, QuizPracticeMode.MOCK),
                    ).forEach { modes ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            modes.forEach { mode ->
                                FilterChip(
                                    selected = reviewMode == mode,
                                    onClick = { reviewMode = mode },
                                    label = { Text(mode.label) },
                                )
                            }
                        }
                    }
                    if (reviewMode == QuizPracticeMode.MOCK) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(15, 30, 60).forEach { minutes ->
                                FilterChip(
                                    selected = mockMinutes == minutes,
                                    onClick = { mockMinutes = minutes },
                                    label = { Text("$minutes phút") },
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    if (decks.isEmpty()) {
                        Text(
                            "Bạn chưa import bộ đề nào.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 360.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(decks, key = { it.id }) { deck ->
                                val wrongCount = (deck.attempted - deck.correct).coerceAtLeast(0)
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .expressiveClickable(enabled = !busy && (reviewMode != QuizPracticeMode.WRONG || wrongCount > 0)) {
                                            showReviewDeckPicker = false
                                            selectedDeckId = deck.id
                                            openPractice(
                                                deck = deck,
                                                mode = reviewMode,
                                                shuffle = shuffleQuestions,
                                                shuffleOpts = shuffleOptions,
                                            )
                                        },
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                deck.title,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                if (wrongCount > 0) {
                                                    "$wrongCount câu sai · Đã làm ${deck.attempted}/${deck.total}"
                                                } else {
                                                    "Chưa có câu trả lời sai"
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        if (wrongCount > 0) {
                                            Icon(
                                                Icons.Default.ChevronRight,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                AppDialogPrimaryButton(onClick = { showReviewDeckPicker = false }) { Text("Đóng") }
            },
        )
    }

    if (deleteCandidate != null) {
        AppDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text("Xóa bộ đề?") },
            showClose = false,
            text = { Text("Bộ đề và toàn bộ tiến độ sẽ bị xóa khỏi thiết bị.") },
            confirmButton = {
                AppDialogPrimaryButton(destructive = true, onClick = {
                    val deck = deleteCandidate ?: return@AppDialogPrimaryButton
                    deleteCandidate = null
                    scope.launch {
                        withContext(Dispatchers.IO) { storage.deleteDeck(deck.id) }
                        refreshLibrary()
                    }
                }) { Text("Xóa") }
            },
            dismissButton = { AppDialogSecondaryButton(onClick = { deleteCandidate = null }) { Text("Hủy") } },
        )
    }

    if (showFinishExamDialog) {
        val total = practice?.size ?: 0
        val correctCount = practice?.correctCount ?: 0
        val elapsedSeconds = ((finishedAt - practiceStartedAt).coerceAtLeast(0L) / 1000)
            .let { if (mockDeadline > 0) minOf(it, (mockDeadline - practiceStartedAt) / 1000) else it }
        val minutes = elapsedSeconds / 60
        val seconds = elapsedSeconds % 60
        AppDialog(
            onDismissRequest = {
                showFinishExamDialog = false
                returnToLibrary()
            },
            icon = { Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF2E7D32)) },
            title = { Text(if (practiceMode == QuizPracticeMode.MOCK) "Kết quả thi thử" else "Kết quả ôn tập") },
            text = {
                Column {
                    Text("Thời gian làm bài: ${String.format("%02d:%02d", minutes, seconds)}")
                    Spacer(modifier = Modifier.height(6.dp))
                    Text("Số câu đúng: $correctCount / $total", fontWeight = FontWeight.Bold)
                    if (practiceMode == QuizPracticeMode.MOCK) {
                        if (finishedAt >= mockDeadline) Text("Đã hết giờ")
                        Text("Chưa trả lời: ${total - (practice?.mockAnswered ?: 0)}")
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (total > 0) "Tỉ lệ đúng: ${(correctCount * 100) / total}%" else "",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                AppDialogPrimaryButton(onClick = {
                    showFinishExamDialog = false
                    returnToLibrary()
                }) { Text("Xác nhận") }
            },
        )
    }

    Scaffold(
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(64.dp)
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                QuizCircleBackButton(isDark = isDark, enabled = !busy && !answerPending) {
                    if (page == QuizPage.LIBRARY) onBack() else returnToLibrary()
                }
                Spacer(modifier = Modifier.width(14.dp))
                Text(
                    text = when (page) {
                        QuizPage.LIBRARY -> "Ôn tập trắc nghiệm"
                        QuizPage.PREVIEW -> "Kiểm tra đề"
                        QuizPage.PRACTICE -> "Làm bài"
                    },
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )


            }
        },
        containerColor = Color.Transparent,
    ) { scaffoldPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(scaffoldPadding).padding(contentPadding)) {
            if (error != null) {
                Text(
                    error.orEmpty(),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }
            when (page) {
                QuizPage.LIBRARY -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        // 1. Hàng 2 thẻ: Import đề & chọn bộ đề để làm lại câu sai
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Card(
                                modifier = Modifier
                                    .weight(1f)
                                    .expressiveClickable(enabled = !busy) { filePicker.launch(arrayOf("*/*")) },
                                shape = RoundedCornerShape(16.dp),
                                colors = AppCardDefaults.colors(lightContainer = Color(0xFFF4F6FA)),
                                border = AppCardDefaults.border(),
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Icon(
                                        imageVector = Icons.Default.UploadFile,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(28.dp),
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        "Import đề",
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        "Chọn file từ máy",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }

                            Card(
                                modifier = Modifier
                                    .weight(1f)
                                    .expressiveClickable(enabled = !busy) {
                                        showReviewDeckPicker = true
                                    },
                                shape = RoundedCornerShape(16.dp),
                                colors = AppCardDefaults.colors(lightContainer = Color(0xFFF4F6FA)),
                                border = AppCardDefaults.border(),
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Icon(
                                        imageVector = Icons.Default.ErrorOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(28.dp),
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        "Ôn tập thông minh",
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        "Ôn theo nhóm hoặc thi thử",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // 2. Tùy chọn làm bài: 4 checkbox cân đối 2x2
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = AppCardDefaults.colors(lightContainer = Color(0xFFF8F9FB)),
                            border = BorderStroke(
                                1.dp,
                                if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f),
                            ),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    QuizCheckboxItem(
                                        modifier = Modifier.weight(1f),
                                        label = "Trộn thứ tự câu hỏi",
                                        checked = shuffleQuestions,
                                        enabled = !busy,
                                        onCheckedChange = { updateShuffleQuestions(it) },
                                    )
                                    QuizCheckboxItem(
                                        modifier = Modifier.weight(1f),
                                        label = "Đảo đáp án A/B/C/D",
                                        checked = shuffleOptions,
                                        enabled = !busy,
                                        onCheckedChange = { updateShuffleOptions(it) },
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    QuizCheckboxItem(
                                        modifier = Modifier.weight(1f),
                                        label = "Hiện đáp án ngay khi chọn",
                                        checked = autoGrade,
                                        enabled = !busy,
                                        onCheckedChange = { updateAutoGrade(it) },
                                    )
                                    QuizCheckboxItem(
                                        modifier = Modifier.weight(1f),
                                        label = "Tự chuyển câu khi chọn",
                                        checked = autoAdvance,
                                        enabled = !busy,
                                        onCheckedChange = { updateAutoAdvance(it) },
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        // 3. Danh sách bộ đề
                        Text(
                            "Bộ đề của tôi",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        if (decks.isEmpty()) {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                colors = AppCardDefaults.colors(lightContainer = Color(0xFFF8F9FB)),
                                border = BorderStroke(
                                    1.dp,
                                    if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f),
                                ),
                            ) {
                                if (busy) {
                                    Box(
                                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        LoadingIndicator(modifier = Modifier.size(42.dp), color = MaterialTheme.colorScheme.primary)
                                    }
                                } else {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(24.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Icon(
                                            Icons.Default.MenuBook,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                                            modifier = Modifier.size(36.dp),
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            "Chưa có bộ đề nào",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            "Nhấn nút Import đề ở trên để bắt đầu ôn tập.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        } else {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                decks.forEach { deck ->
                                    val isSelected = deck.id == selectedDeckId
                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .expressiveClickable(enabled = !busy) {
                                                selectedDeckId = deck.id
                                                openPractice(
                                                    deck = deck,
                                                    shuffle = shuffleQuestions,
                                                    shuffleOpts = shuffleOptions,
                                                )
                                            },
                                        shape = RoundedCornerShape(16.dp),
                                        colors = CardDefaults.cardColors(
                    contentColor = MaterialTheme.colorScheme.onSurface,
                                            containerColor = if (isSelected) {
                                                if (isDark) Color(0xFF22334B) else Color(0xFFEAF1FF)
                                            } else {
                                                if (isDark) Color(0xFF171D29) else Color.White
                                            },
                                        ),
                                        border = BorderStroke(
                                            if (isSelected) 1.5.dp else 1.dp,
                                            if (isSelected) MaterialTheme.colorScheme.primary
                                             else if (isDark) Color(0xFF95B5DE).copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.08f),
                                        ),
                                    ) {
                                        Column(modifier = Modifier.padding(14.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = deck.title,
                                                    fontWeight = FontWeight.Bold,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                                )
                                                Surface(
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = if (isSelected) {
                                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                                    } else {
                                                        if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)
                                                    },
                                                ) {
                                                    Text(
                                                        text = "${deck.total} câu",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                val statusText = if (deck.attempted > 0) {
                                                    "Đã làm ${deck.attempted}/${deck.total} · Đúng ${deck.correct}"
                                                } else {
                                                    "Chưa làm · Sẵn sàng ôn tập"
                                                }
                                                Text(
                                                    text = statusText,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    IconButton(
                                                        enabled = !busy,
                                                        onClick = { deleteCandidate = deck },
                                                        modifier = Modifier.size(28.dp),
                                                    ) {
                                                        Icon(
                                                            Icons.Default.DeleteOutline,
                                                            contentDescription = "Xóa bộ đề",
                                                            tint = MaterialTheme.colorScheme.error.copy(alpha = 0.75f),
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                    }
                                                    Icon(
                                                        Icons.Default.ChevronRight,
                                                        contentDescription = null,
                                                        tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(20.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                }
                                if (busy) {
                                    Box(
                                        modifier = Modifier
                                            .matchParentSize()
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(
                                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.58f),
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        LoadingIndicator(modifier = Modifier.size(42.dp), color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(100.dp))
                    }
                }
                QuizPage.PREVIEW -> {
                    val value = imported
                    if (value != null) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp),
                        ) {
                            OutlinedTextField(
                                value = deckName,
                                onValueChange = { deckName = it },
                                singleLine = true,
                                label = { Text("Tên bộ đề") },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(modifier = Modifier.height(10.dp))

                            val unanswered = value.questions.count { it.correct.isEmpty() }
                            val answered = value.questions.size - unanswered

                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                colors = AppCardDefaults.colors(lightContainer = Color(0xFFF4F6FA)),
                                border = BorderStroke(
                                    1.dp,
                                    if (unanswered == 0) Color(0xFF2E7D32).copy(alpha = 0.4f)
                                    else if (isDark) Color.White.copy(alpha = 0.1f) else Color.Black.copy(alpha = 0.08f),
                                ),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = if (unanswered == 0) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                                        contentDescription = null,
                                        tint = if (unanswered == 0) Color(0xFF2E7D32) else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(24.dp),
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Đã nhận diện ${value.questions.size} câu hỏi",
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.bodyMedium,
                                        )
                                        Text(
                                            text = if (unanswered == 0) {
                                                "Tất cả ${value.questions.size} câu đều có đáp án (nhận diện từ chữ đỏ)."
                                            } else {
                                                "Đã nhận ${answered} câu có đáp án đỏ · Còn ${unanswered} câu chưa có đáp án."
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (unanswered == 0) Color(0xFF2E7D32) else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            if (unanswered > 0 || showMissingOnly) {
                                OutlinedButton(
                                    modifier = Modifier.fillMaxWidth(),
                                    shapes = ButtonDefaults.shapes(shape = RoundedCornerShape(12.dp), pressedShape = RoundedCornerShape(16.dp)),
                                    onClick = { showMissingOnly = !showMissingOnly },
                                ) {
                                    Text(
                                        if (showMissingOnly) "Xem tất cả câu hỏi (${value.questions.size})"
                                        else "Chỉ xem $unanswered câu thiếu đáp án",
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                            }

                            Button(
                                enabled = !busy && deckName.isNotBlank(),
                                shapes = ButtonDefaults.shapes(shape = RoundedCornerShape(12.dp), pressedShape = RoundedCornerShape(16.dp)),
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    scope.launch {
                                        busy = true
                                        error = null
                                        try {
                                            withContext(Dispatchers.IO) {
                                                storage.saveDeck(deckName, value.questions)
                                            }
                                            returnToLibrary()
                                        } catch (e: Exception) {
                                            error = e.message ?: "Không lưu được bộ đề"
                                        } finally {
                                            busy = false
                                        }
                                    }
                                },
                            ) {
                                if (busy) {
                                    LoadingIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Đang lưu...", fontWeight = FontWeight.Bold)
                                } else {
                                    Text("Lưu ${value.questions.size} câu vào máy", fontWeight = FontWeight.Bold)
                                }
                            }

                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                "Chạm vào đáp án để chỉnh; có thể chọn nhiều đáp án đúng.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.height(8.dp))

                            val visibleQuestions = value.questions.withIndex().filter {
                                !showMissingOnly || it.value.correct.isEmpty()
                            }
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(top = 4.dp, bottom = 120.dp),
                            ) {
                                items(visibleQuestions, key = { it.index }) { entry ->
                                    val index = entry.index
                                    val question = entry.value
                                    QuizQuestionCard(
                                        question = question,
                                        number = index + 1,
                                        chosen = question.correct,
                                        isPreviewMode = true,
                                        onToggle = { option ->
                                            val updated = value.questions.toMutableList()
                                            val next = question.correct.toMutableSet().apply {
                                                if (!add(option)) remove(option)
                                            }
                                            updated[index] = question.copy(correct = next)
                                            imported = value.copy(questions = updated)
                                            if (showMissingOnly && updated.none { it.correct.isEmpty() }) {
                                                showMissingOnly = false
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
                QuizPage.PRACTICE -> {
                    val session = practice
                    val question = practiceQuestion
                    if (session != null && question != null) {
                        val lastIndex = session.size - 1
                        val isMock = practiceMode == QuizPracticeMode.MOCK

                        fun toggleQuestionFlag(flag: Int) {
                            answerPending = true
                            scope.launch {
                                try {
                                    val updated = storage.questionFlags(question.id, flag)
                                    if (practiceQuestion?.id == question.id) questionFlags = updated
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    error = e.message ?: "Không lưu được đánh dấu"
                                } finally {
                                    answerPending = false
                                }
                            }
                        }

                        fun moveToQuestion(index: Int) {
                            answerPending = true
                            scope.launch {
                                try {
                                    showPracticeQuestion(session, index)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    error = e.message ?: "Không đọc được câu hỏi"
                                } finally {
                                    answerPending = false
                                }
                            }
                        }

                        fun submitAnswer(choices: Set<Int>, advanceAfterSave: Boolean = false) {
                            if (answerPending || choices.isEmpty()) return
                            answerPending = true
                            val answeredIndex = currentIndex
                            scope.launch {
                                try {
                                    val toSave = question.originalIndices?.let { orig ->
                                        choices.map { orig[it] }.toSet()
                                    } ?: choices
                                    val isCorrect = withContext(Dispatchers.IO) {
                                        storage.saveAnswer(question, toSave)
                                    }
                                    markedCorrect = if (autoGrade || !advanceAfterSave) isCorrect else null
                                    val answered = question.copy(selected = choices, wasCorrect = isCorrect)
                                    session.recordAnswer(answeredIndex, answered)
                                    practiceQuestion = answered
                                    if (advanceAfterSave && page == QuizPage.PRACTICE) {
                                        // Show feedback briefly, and advance only after persistence.
                                        delay(if (autoGrade) 650L else 150L)
                                        if (page == QuizPage.PRACTICE && currentIndex == answeredIndex) {
                                            if (answeredIndex == lastIndex) {
                                                finishPractice()
                                            } else {
                                                showPracticeQuestion(session, answeredIndex + 1)
                                            }
                                        }
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    error = e.message ?: "Không lưu được đáp án"
                                } finally {
                                    answerPending = false
                                }
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "Câu " + (currentIndex + 1) + "/" + session.size,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (question.correct.size > 1) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f),
                                        ) {
                                            Text(
                                                "Chọn nhiều đáp án",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.secondary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = if (isDark) Color(0xFF1C2635) else Color(0xFFE8EEF9),
                                        border = BorderStroke(
                                            1.dp,
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.3f),
                                        ),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        ) {
                                            Icon(
                                                Icons.Default.Timer,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            QuizPracticeTimer(practiceStartedAt, mockDeadline, finishedAt.takeIf { showFinishExamDialog })
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            QuizQuestionCard(
                                question = question,
                                number = currentIndex + 1,
                                chosen = selected,
                                isPreviewMode = false,
                                isAnswered = markedCorrect != null,
                                enabled = !answerPending && !showFinishExamDialog,
                                onToggle = onToggle@{ choice ->
                                    if (isMock && android.os.SystemClock.elapsedRealtime() >= mockDeadline) {
                                        finishPractice()
                                        return@onToggle
                                    }
                                    val nextSelected = if (question.correct.size > 1) {
                                        selected.toMutableSet().apply {
                                            if (!add(choice)) remove(choice)
                                        }
                                    } else {
                                        if (isMock && choice in selected) emptySet() else setOf(choice)
                                    }
                                    selected = nextSelected

                                    // For multiple answers, wait for explicit verification.
                                    if (isMock) {
                                        session.recordMockSelection(currentIndex, question, nextSelected)
                                    } else if (question.correct.size == 1 && (autoGrade || autoAdvance)) {
                                        submitAnswer(nextSelected, advanceAfterSave = autoAdvance)
                                    } else {
                                        markedCorrect = null
                                    }
                                },
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            // Multi-answer questions must be checked after the final choice.
                            if (!isMock && (question.correct.size > 1 || (!autoGrade && !autoAdvance)) && markedCorrect == null) {
                                Button(
                                    enabled = selected.isNotEmpty() && !answerPending,
                                    onClick = { submitAnswer(selected, advanceAfterSave = autoAdvance) },
                                    modifier = Modifier.fillMaxWidth(),
                                    shapes = ButtonDefaults.shapes(shape = RoundedCornerShape(12.dp), pressedShape = RoundedCornerShape(16.dp)),
                                ) {
                                    Text("Kiểm tra đáp án", fontWeight = FontWeight.Bold)
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                            }

                            if (!isMock) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(selected = questionFlags and 1 != 0, enabled = !answerPending,
                                        onClick = { toggleQuestionFlag(1) }, label = { Text("Câu khó") })
                                    FilterChip(selected = questionFlags and 2 != 0, enabled = !answerPending,
                                        onClick = { toggleQuestionFlag(2) }, label = { Text("Đánh dấu") })
                                }
                            } else if (currentIndex != lastIndex) {
                                TextButton(onClick = { finishPractice() }, enabled = !showFinishExamDialog) { Text("Nộp bài") }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (currentIndex > 0) {
                                    OutlinedButton(
                                        modifier = Modifier.weight(1f),
                                        enabled = !answerPending,
                                        shapes = ButtonDefaults.shapes(shape = RoundedCornerShape(12.dp), pressedShape = RoundedCornerShape(16.dp)),
                                        onClick = { moveToQuestion(currentIndex - 1) },
                                    ) { Text("Câu trước") }
                                }
                                Button(
                                    modifier = Modifier.weight(1f),
                                    enabled = !answerPending,
                                    shapes = ButtonDefaults.shapes(shape = RoundedCornerShape(12.dp), pressedShape = RoundedCornerShape(16.dp)),
                                    onClick = {
                                        if (currentIndex == lastIndex) {
                                            finishPractice()
                                        } else {
                                            moveToQuestion(currentIndex + 1)
                                        }
                                    },
                                ) {
                                    Text(
                                        if (currentIndex == lastIndex) (if (isMock) "Nộp bài" else "Kết thúc") else "Câu tiếp theo",
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(120.dp))
                        }
                    }
                }
            }
        }
    }

}

@Composable
private fun QuizPracticeTimer(startedAt: Long, deadline: Long, finishedAt: Long?) {
    var clock by remember(startedAt, finishedAt) {
        mutableStateOf(finishedAt ?: android.os.SystemClock.elapsedRealtime())
    }
    LaunchedEffect(startedAt, finishedAt) {
        while (finishedAt == null) {
            delay(1000)
            clock = android.os.SystemClock.elapsedRealtime()
        }
    }
    val seconds = if (deadline > 0) (deadline - clock + 999).coerceAtLeast(0) / 1000
        else (clock - startedAt).coerceAtLeast(0) / 1000
    Text(
        text = String.format("%02d:%02d", seconds / 60, seconds % 60),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun QuizCircleBackButton(
    isDark: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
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
            .expressiveClickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "Quay lại",
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun QuizCheckboxItem(
    modifier: Modifier = Modifier,
    label: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .expressiveClickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 4.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = CheckboxDefaults.colors(
                checkedColor = MaterialTheme.colorScheme.primary,
            ),
            modifier = Modifier.size(28.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun QuizQuestionCard(
    question: QuizQuestion,
    number: Int,
    chosen: Set<Int>,
    isPreviewMode: Boolean = false,
    isAnswered: Boolean = false,
    enabled: Boolean = true,
    onToggle: (Int) -> Unit,
) {
    val isDark = com.sv.tnu.ui.glass.LocalGlassConfig.current.dark
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = AppCardDefaults.shape,
        colors = AppCardDefaults.colors(),
        elevation = AppCardDefaults.elevation(darkDp = 2.dp, lightDp = 1.dp),
        border = AppCardDefaults.border(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Câu $number. ${question.prompt}",
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(12.dp))
            question.options.forEachIndexed { index, option ->
                val isSelected = index in chosen
                val isCorrectAnswer = (isAnswered || isPreviewMode) && index in question.correct
                val isWrongSelection = isAnswered && !isPreviewMode && isSelected && index !in question.correct

                val rowBgColor = when {
                    isCorrectAnswer -> if (isDark) Color(0xFF1B3820) else Color(0xFFE8F5E9)
                    isWrongSelection -> if (isDark) Color(0xFF381B1B) else Color(0xFFFFEBEE)
                    isSelected -> if (isDark) Color(0xFF22334B) else Color(0xFFEAF1FF)
                    else -> Color.Transparent
                }

                val rowBorderColor = when {
                    isCorrectAnswer -> Color(0xFF2E7D32).copy(alpha = if (isDark) 0.6f else 0.4f)
                    isWrongSelection -> MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                    isSelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                    else -> if (isDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.05f)
                }

                val badgeBgColor = when {
                    isCorrectAnswer -> Color(0xFF2E7D32)
                    isWrongSelection -> MaterialTheme.colorScheme.error
                    isSelected -> MaterialTheme.colorScheme.primary
                    else -> if (isDark) Color(0xFF95B5DE).copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.06f)
                }

                val badgeTextColor = when {
                    isCorrectAnswer || isWrongSelection || isSelected -> Color.White
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }

                val optionTextColor = when {
                    isCorrectAnswer -> if (isDark) Color(0xFF81C784) else Color(0xFF2E7D32)
                    isWrongSelection -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurface
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .background(rowBgColor, RoundedCornerShape(12.dp))
                        .border(1.dp, rowBorderColor, RoundedCornerShape(12.dp))
                        .clip(RoundedCornerShape(12.dp))
                        .expressiveClickable(enabled = enabled) { onToggle(index) }
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .background(badgeBgColor, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = ('A' + index).toString(),
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                            color = badgeTextColor,
                        )
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Text(
                        text = option,
                        color = optionTextColor,
                        fontWeight = if (isCorrectAnswer || isWrongSelection || isSelected) FontWeight.Medium else FontWeight.Normal,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )

                    if (isCorrectAnswer) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Đáp án đúng",
                            tint = Color(0xFF2E7D32),
                            modifier = Modifier.size(18.dp),
                        )
                    } else if (isWrongSelection) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = "Chọn sai",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
