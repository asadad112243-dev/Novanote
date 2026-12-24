package com.novanote.app.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

data class ImportProgress(val title: String, val done: Int, val total: Int)

/**
 * Extracts text from a PDF one page at a time (so memory stays bounded) and stores it in Room.
 * The original PDF is not copied; only the extracted text is kept.
 */
class PdfImporter(
    private val context: Context,
    private val repo: DocumentRepository,
) {
    private val _progress = MutableStateFlow<ImportProgress?>(null)
    val progress: StateFlow<ImportProgress?> = _progress.asStateFlow()

    private fun meta(uri: Uri): Pair<String, Long> {
        var name = "document.pdf"
        var size = 0L
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst()) {
                it.getString(0)?.let { n -> name = n }
                if (!it.isNull(1)) size = it.getLong(1)
            }
        }
        return name to size
    }

    suspend fun import(uri: Uri): Result<Long> = withContext(Dispatchers.IO) {
        var docId = 0L
        try {
            val (fileName, size) = meta(uri)
            val title = fileName.replace(Regex("(?i)\\.pdf$"), "")
            docId = repo.insertDocument(
                DocumentEntity(
                    title = title, fileName = fileName, sizeBytes = size, pageCount = 0,
                    status = DocStatus.IMPORTING, createdAt = System.currentTimeMillis(),
                ),
            )
            _progress.value = ImportProgress(title, 0, 0)

            val input = context.contentResolver.openInputStream(uri) ?: error("Could not open the file.")
            input.use { stream ->
                PDDocument.load(stream, MemoryUsageSetting.setupTempFileOnly()).use { pdf ->
                    val total = pdf.numberOfPages
                    val stripper = PDFTextStripper().apply { sortByPosition = true }
                    val batch = mutableListOf<DocumentPageEntity>()
                    var anyText = false
                    for (page in 1..total) {
                        ensureActive()
                        stripper.startPage = page
                        stripper.endPage = page
                        // Some fonts have no Unicode map; clean what is fixable, drop what is not, skip junk pages.
                        val text = PdfTextCleaner.clean(stripper.getText(pdf)).text
                        if (text.isNotEmpty()) anyText = true
                        batch += DocumentPageEntity(documentId = docId, pageNumber = page, text = text)
                        if (batch.size >= 20) { repo.insertPages(batch.toList()); batch.clear() }
                        _progress.value = ImportProgress(title, page, total)
                    }
                    if (batch.isNotEmpty()) repo.insertPages(batch.toList())
                    repo.finish(docId, total, if (anyText) DocStatus.READY else DocStatus.NO_TEXT)
                }
            }
            Result.success(docId)
        } catch (e: CancellationException) {
            if (docId != 0L) withContext(NonCancellable) { repo.delete(docId) }
            throw e
        } catch (e: Throwable) {
            if (docId != 0L) withContext(NonCancellable) { repo.delete(docId) }
            Result.failure(
                when (e) {
                    is InvalidPasswordException -> Exception("This PDF is password protected.")
                    else -> Exception(e.message ?: "Could not read this PDF.")
                },
            )
        } finally {
            _progress.value = null
        }
    }
}
