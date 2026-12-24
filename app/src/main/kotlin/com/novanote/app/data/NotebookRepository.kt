package com.novanote.app.data

import kotlinx.coroutines.flow.Flow

/** Single entry point for notebook data. UI and ViewModels never touch Room directly. */
class NotebookRepository(
    private val notebookDao: NotebookDao,
    private val pageDao: PageDao,
) {
    fun notebooks(): Flow<List<NotebookRow>> = notebookDao.observeAll()
    fun notebook(id: Long): Flow<NotebookEntity?> = notebookDao.observe(id)
    fun pages(notebookId: Long): Flow<List<PageEntity>> = pageDao.observeByNotebook(notebookId)
    fun recentPages(limit: Int = 5): Flow<List<PageEntity>> = pageDao.observeRecent(limit)
    fun search(query: String): Flow<List<PageEntity>> = pageDao.search(query.trim())

    suspend fun createNotebook(name: String): Long {
        val now = System.currentTimeMillis()
        return notebookDao.insert(NotebookEntity(name = name.trim().ifBlank { "Untitled notebook" }, createdAt = now, updatedAt = now))
    }

    suspend fun deleteNotebook(id: Long) = notebookDao.delete(id)

    suspend fun createPage(notebookId: Long, title: String = "", content: String = ""): Long {
        val now = System.currentTimeMillis()
        val id = pageDao.insert(PageEntity(notebookId = notebookId, title = title, content = content, createdAt = now, updatedAt = now))
        notebookDao.touch(notebookId, now)
        return id
    }

    suspend fun getPage(id: Long): PageEntity? = pageDao.get(id)

    suspend fun savePage(id: Long, title: String, content: String) {
        val now = System.currentTimeMillis()
        pageDao.update(id, title, content, now)
        pageDao.get(id)?.let { notebookDao.touch(it.notebookId, now) }
    }

    suspend fun deletePage(id: Long) = pageDao.delete(id)

    /** First launch only: gives the user something to look at. */
    suspend fun seedIfEmpty() {
        if (notebookDao.count() > 0) return
        val nb = createNotebook("My First Notebook")
        createPage(nb, "Welcome to Nova", WELCOME_NOTE)
    }

    private companion object {
        val WELCOME_NOTE = """
# Welcome to Nova

Nova keeps your notes **on this device**, so they work offline.

## Try the editor
- Use the toolbar to add **bold**, *italic* and `code`
- Switch to Preview to see the formatting

- [ ] Write your first note
- [x] Install Nova

> Notes save automatically as you type.
        """.trimIndent()
    }
}
