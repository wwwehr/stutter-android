package org.tomasino.stutter.library

import kotlinx.coroutines.flow.StateFlow
import java.io.IOException

/** On-device storage for the documents a user chose to keep. */
interface LibraryRepository {
    /** Most recently opened first. */
    val items: StateFlow<List<LibraryItem>>

    suspend fun refresh()

    /**
     * Saves [content], or returns the existing entry with its position and bookmarks intact. An
     * entry from a version that did not know pictures, code or tables gets them.
     */
    @Throws(IOException::class)
    suspend fun add(content: DocumentContent): LibraryItem

    @Throws(IOException::class)
    suspend fun readChapter(id: String, chapterIndex: Int): String

    /** A picture that a chapter refers to, or null when it cannot be read. */
    suspend fun readImage(id: String, image: Int): ByteArray?

    suspend fun markOpened(id: String)
    suspend fun updatePosition(id: String, position: ReadingPosition, progress: Float)
    suspend fun addBookmark(id: String, bookmark: Bookmark)
    suspend fun removeBookmark(id: String, bookmarkId: String)
    suspend fun delete(id: String)
}
