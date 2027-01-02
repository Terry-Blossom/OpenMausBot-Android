package com.openmausbot.companion.ui

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Issue #65 requirement 1: edited bytes, filename, MIME and disk path stay consistent. */
class EditedImagePersistenceTest {
    private val tempDirs = mutableListOf<File>()

    private fun tempDir(): File =
        Files.createTempDirectory("issue65-preview").toFile().also { tempDirs += it }

    @AfterTest
    fun cleanup() {
        tempDirs.forEach { it.deleteRecursively() }
    }

    @Test
    fun `edited filename follows the edited mime type`() {
        assertEquals("photo.jpg", updatedFilenameForEditedMime("photo.png", "image/jpeg"))
        assertEquals("photo.png", updatedFilenameForEditedMime("photo.jpg", "image/png"))
        assertEquals("photo.webp", updatedFilenameForEditedMime("photo.webp", "image/webp"))
        assertEquals("photo.png", updatedFilenameForEditedMime("photo", "image/png"))
        assertEquals("image.jpg", updatedFilenameForEditedMime(".png", "image/jpeg"))
        assertEquals("shot.PNG.jpg", updatedFilenameForEditedMime("shot.PNG.png", "image/jpeg"))
    }

    @Test
    fun `jpeg edit rewrites png item in the same preview directory and deletes the old file`() {
        val directory = tempDir()
        val oldFile = File(directory, "photo.png").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val original = FilePreviewItem(oldFile, "photo.png", "image/png", byteArrayOf(1, 2, 3, 4))
        val editedBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 9, 8, 7)

        val updated = persistEditedPreviewItem(original, editedBytes, "image/jpeg")

        assertEquals(directory, updated.file.parentFile)
        assertEquals("photo.jpg", updated.file.name)
        assertEquals("photo.jpg", updated.filename)
        assertEquals("image/jpeg", updated.contentType)
        assertContentEquals(editedBytes, updated.data)
        assertContentEquals(editedBytes, updated.file.readBytes())
        assertFalse(oldFile.exists())
        assertEquals(listOf("photo.jpg"), directory.list()?.toList())
        // The dismiss contract: the new file shares the original item's directory.
        assertEquals(original.file.parentFile, updated.file.parentFile)
        // The original value handed in is not mutated.
        assertEquals("photo.png", original.filename)
        assertEquals("image/png", original.contentType)
    }

    @Test
    fun `edit that keeps the mime type overwrites the same file in place`() {
        val directory = tempDir()
        val oldFile = File(directory, "shot.png").apply { writeBytes(byteArrayOf(1)) }
        val original = FilePreviewItem(oldFile, "shot.png", "image/png", byteArrayOf(1))
        val editedBytes = byteArrayOf(2, 3, 4)

        val updated = persistEditedPreviewItem(original, editedBytes, "image/png")

        assertEquals(oldFile.absolutePath, updated.file.absolutePath)
        assertEquals("shot.png", updated.filename)
        assertEquals("image/png", updated.contentType)
        assertContentEquals(editedBytes, oldFile.readBytes())
        assertEquals(listOf("shot.png"), directory.list()?.toList())
    }

    @Test
    fun `sanitized edited filename never escapes the preview directory`() {
        val parent = tempDir()
        val directory = File(parent, "preview-1").apply { mkdirs() }
        val oldFile = File(directory, "escape.png").apply { writeBytes(byteArrayOf(1)) }
        val original = FilePreviewItem(oldFile, "../escape.png", "image/png", byteArrayOf(1))
        val editedBytes = byteArrayOf(5, 6, 7)

        val updated = persistEditedPreviewItem(original, editedBytes, "image/jpeg")

        assertEquals(directory, updated.file.parentFile)
        assertEquals("escape.jpg", updated.file.name)
        assertEquals("escape.jpg", updated.filename)
        assertTrue(updated.file.exists())
        assertContentEquals(editedBytes, updated.file.readBytes())
        assertFalse(oldFile.exists())
        assertFalse(File(parent, "escape.jpg").exists())
        assertEquals(listOf("escape.jpg"), directory.list()?.toList())
    }

    @Test
    fun `second edit of an already edited item stays stable in one directory`() {
        val directory = tempDir()
        val oldFile = File(directory, "photo.png").apply { writeBytes(byteArrayOf(1)) }
        val original = FilePreviewItem(oldFile, "photo.png", "image/png", byteArrayOf(1))
        val first = persistEditedPreviewItem(original, byteArrayOf(2), "image/jpeg")
        val second = persistEditedPreviewItem(first, byteArrayOf(3, 4), "image/png")

        assertEquals(directory, second.file.parentFile)
        assertEquals("photo.png", second.file.name)
        assertEquals("image/png", second.contentType)
        assertContentEquals(byteArrayOf(3, 4), second.file.readBytes())
        assertFalse(File(directory, "photo.jpg").exists())
        assertEquals(listOf("photo.png"), directory.list()?.toList())
    }
}
