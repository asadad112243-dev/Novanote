package com.novanote.app.data

import kotlinx.coroutines.flow.Flow

class DocumentRepository(private val dao: DocumentDao) {
    fun documents(): Flow<List<DocumentEntity>> = dao.observeAll()
    fun document(id: Long): Flow<DocumentEntity?> = dao.observe(id)
    fun pages(id: Long): Flow<List<DocumentPageEntity>> = dao.observePages(id)

    suspend fun pagesOnce(id: Long): List<DocumentPageEntity> = dao.getPages(id)
    suspend fun insertDocument(d: DocumentEntity): Long = dao.insert(d)
    suspend fun insertPages(p: List<DocumentPageEntity>) = dao.insertPages(p)
    suspend fun finish(id: Long, pageCount: Int, status: String) = dao.finish(id, pageCount, status)
    suspend fun delete(id: Long) = dao.delete(id)
    suspend fun deleteStale() = dao.deleteStale()
}
