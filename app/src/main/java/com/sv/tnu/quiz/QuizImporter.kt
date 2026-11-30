package com.sv.tnu.quiz

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.sv.tnu.rust.RustQuizCore
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive

data class QuizImportResult(
    val title: String,
    val questions: List<QuizQuestion>,
    val notice: String,
)

/** Imports one file on an IO dispatcher. File access is via Android's picker; no storage permission. */
object QuizImporter {
    private const val MAX_BYTES = 30 * 1024 * 1024

    suspend fun import(context: Context, uri: Uri): QuizImportResult = withContext(Dispatchers.IO) {
        val name = context.contentResolver.query(
            uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        } ?: "Bộ đề"
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        require(ext in setOf("txt", "json", "docx", "pdf")) {
            "Chỉ hỗ trợ DOCX, PDF văn bản, TXT và JSON"
        }
        val defaultTitle = name.substringBeforeLast('.').ifBlank { "Bộ đề mới" }
        val staged = File.createTempFile("quiz-import-", null, context.cacheDir)
        try {
            val input = context.contentResolver.openInputStream(uri) ?: error("Không thể mở tệp")
            input.use {
                staged.outputStream().use { output ->
                    val buffer = ByteArray(8192)
                    var count = 0
                    while (true) {
                        coroutineContext.ensureActive()
                        val size = input.read(buffer)
                        if (size < 0) break
                        count += size
                        require(count <= MAX_BYTES) { "Tệp quá lớn (giới hạn 30 MB)" }
                        output.write(buffer, 0, size)
                    }
                }
            }
            RustQuizCore.decodeQuizImportResult(
                RustQuizCore.importQuizFile(staged.absolutePath, ext, defaultTitle), defaultTitle,
            )
        } finally {
            staged.delete()
        }
    }
}
