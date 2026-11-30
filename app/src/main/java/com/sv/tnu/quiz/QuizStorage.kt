package com.sv.tnu.quiz

import android.content.Context
import com.sv.tnu.rust.RustQuizCore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.random.Random

/** Isolated from tkb.db: importing quizzes never migrates or clears timetable cache. */
data class QuizQuestion(
    val prompt: String,
    val options: List<String>,
    val correct: Set<Int>,
    val id: Long = 0L,
    val selected: Set<Int>? = null,
    val wasCorrect: Boolean? = null,
    val originalIndices: List<Int>? = null,
)

data class QuizDeck(
    val id: Long,
    val title: String,
    val total: Int,
    val attempted: Int,
    val correct: Int,
)

internal enum class QuizPracticeMode(val code: Int, val label: String) {
    PRACTICE(0, "Luyện tập"),
    WRONG(1, "Câu sai"),
    DIFFICULT(2, "Câu khó"),
    BOOKMARKED(3, "Đã đánh dấu"),
    MOCK(4, "Thi thử"),
}

class QuizStorage(private val context: Context) {
    private val dbPath: String
        get() {
            val file = context.applicationContext.getDatabasePath("quiz.db")
            file.parentFile?.mkdirs()
            return file.absolutePath
        }

    fun saveDeck(title: String, questions: List<QuizQuestion>): Long {
        require(questions.isNotEmpty()) { "Danh sách câu hỏi không được rỗng" }
        val wire = RustQuizCore.encodeQuestions(questions)
        return RustQuizCore.saveDeck(dbPath, title, wire)
    }

    fun listDecks(): List<QuizDeck> {
        val wire = RustQuizCore.listDecks(dbPath)
        return RustQuizCore.decodeDecks(wire)
    }

    fun loadQuestions(deckId: Long, wrongOnly: Boolean = false): List<QuizQuestion> {
        val wire = RustQuizCore.loadQuestions(dbPath, deckId, wrongOnly)
        return RustQuizCore.decodeQuestions(wire)
    }

    fun preparePracticeSession(
        deckId: Long,
        wrongOnly: Boolean = false,
        shuffleQuestions: Boolean = false,
        shuffleOptions: Boolean = false,
    ): List<QuizQuestion> {
        return RustQuizCore.preparePracticeSession(dbPath, deckId, wrongOnly, shuffleQuestions, shuffleOptions)
    }

    internal suspend fun openPractice(
        deckId: Long, mode: QuizPracticeMode, shuffleQuestions: Boolean, shuffleOptions: Boolean,
    ): QuizPracticeSession = withContext(Dispatchers.IO) {
        val seed = Random.nextLong()
        val path = dbPath
        val (ids, progress) = RustQuizCore.reviewOrder(path, deckId, mode.code, shuffleQuestions, seed)
        QuizPracticeSession(ids, progress, mode) { page ->
            RustQuizCore.practicePage(path, page, shuffleOptions, seed)
        }
    }

    internal suspend fun questionFlags(id: Long, toggle: Int = 0): Int = withContext(Dispatchers.IO) {
        RustQuizCore.questionFlags(dbPath, id, toggle)
    }

    fun saveAnswer(question: QuizQuestion, selected: Set<Int>): Boolean {
        return RustQuizCore.saveAnswer(dbPath, question.id, selected.toIntArray())
    }

    fun deleteDeck(deckId: Long) {
        RustQuizCore.deleteDeck(dbPath, deckId)
    }
}

/** The full session retains IDs and one byte of progress per question. */
internal class QuizPracticeSession(
    private val ids: LongArray,
    private val progress: ByteArray,
    private val mode: QuizPracticeMode,
    private val load: (LongArray) -> List<QuizQuestion>,
) {
    private val mutex = Mutex()
    private val pages = LinkedHashMap<Int, MutableList<QuizQuestion>>(4, 0.75f, true)
    private val mockSelections = mutableMapOf<Int, Set<Int>>()
    val mockAnswered: Int get() = mockSelections.size
    val size: Int get() = ids.size
    var correctCount: Int = progress.count { it == 1.toByte() }
        private set

    fun pageAt(index: Int): Int = index / PAGE_SIZE

    suspend fun questionAt(index: Int): QuizQuestion {
        val question = page(pageAt(index))[index % PAGE_SIZE]
        return when {
            mode == QuizPracticeMode.MOCK -> question.copy(selected = mockSelections[index], wasCorrect = null)
            mode != QuizPracticeMode.PRACTICE && progress[index] < 0 -> question.copy(selected = null, wasCorrect = null)
            else -> question
        }
    }

    suspend fun prefetch(index: Int) {
        val current = pageAt(index)
        if (current + 1 <= pageAt(size - 1)) page(current + 1)
        if (current > 0) page(current - 1)
    }

    fun recordMockSelection(index: Int, question: QuizQuestion, selected: Set<Int>) {
        val isCorrect = selected.isNotEmpty() && selected == question.correct
        updateCorrectCount(index, isCorrect)
        progress[index] = if (isCorrect) 1 else 0
        if (selected.isEmpty()) mockSelections.remove(index) else mockSelections[index] = selected
    }

    private fun updateCorrectCount(index: Int, isCorrect: Boolean) {
        val wasCorrect = progress[index] == 1.toByte()
        if (wasCorrect != isCorrect) correctCount += if (isCorrect) 1 else -1
    }

    suspend fun recordAnswer(index: Int, question: QuizQuestion) = mutex.withLock {
        val isCorrect = question.wasCorrect == true
        updateCorrectCount(index, isCorrect)
        progress[index] = if (isCorrect) 1 else 0
        val page = pageAt(index)
        pages[page]?.set(index % PAGE_SIZE, question)
    }

    private suspend fun page(number: Int): List<QuizQuestion> = mutex.withLock {
        pages[number] ?: withContext(Dispatchers.IO) {
            val start = number * PAGE_SIZE
            val end = minOf(start + PAGE_SIZE, size)
            load(ids.copyOfRange(start, end)).toMutableList().also { require(it.size == end - start) }
        }.also { loaded ->
            pages[number] = loaded
            if (pages.size > 3) pages.remove(pages.keys.first())
        }
    }

    private companion object {
        const val PAGE_SIZE = 48
    }
}
