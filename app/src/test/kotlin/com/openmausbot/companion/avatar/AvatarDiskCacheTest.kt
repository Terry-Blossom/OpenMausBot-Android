package com.openmausbot.companion.avatar

import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.rules.TemporaryFolder

/**
 * Issue #49 Tier 2-6 disk layer: app-private, SHA-256-keyed, atomic, bounded
 * by entry count and bytes, LRU-evicted and clearable on sign-out. No network
 * or Android runtime involved.
 */
class AvatarDiskCacheTest {
    @get:Rule
    val temp = TemporaryFolder()

    private fun cache(maxEntries: Int = 64, maxBytes: Long = 1_024): AvatarDiskCache =
        AvatarDiskCache(File(temp.root, "avatars"), maxEntries = maxEntries, maxBytes = maxBytes)

    private val path = "/api/attachments/123e4567-e89b-12d3-a456-426614174000.webp"

    @Test
    fun `keys are fixed-length SHA-256 hex and never expose the path`() {
        val key = AvatarDiskCache.keyFor(path)
        assertEquals(64, key.length)
        assertTrue(key.all { it in '0'..'9' || it in 'a'..'f' })
        assertFalse(key.contains("api"), "the avatar path must not leak into the filename")
        assertFalse(key.contains("webp"))
        assertFalse(key.contains('/'))
        assertFalse(key.contains(".."))
        assertEquals(key, AvatarDiskCache.keyFor(path), "deterministic")
        assertNotEquals(key, AvatarDiskCache.keyFor("/api/attachments/other.webp"))

        // Even a hostile key is only ever a hex filename inside the cache dir.
        val hostile = AvatarDiskCache.keyFor("../../etc/passwd/\u0000secret")
        assertEquals(64, hostile.length)
        assertTrue(hostile.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun `write then read round-trips bytes per key and misses stay null`() {
        val disk = cache()
        val bytes = byteArrayOf(1, 2, 3, 4, 255.toByte())
        assertNull(disk.read(path), "nothing cached yet")
        assertTrue(disk.write(path, bytes))
        assertContentEquals(bytes, disk.read(path))
        assertNull(disk.read("/api/attachments/other.webp"))
        assertEquals(1, disk.entryCount())
        assertEquals(bytes.size.toLong(), disk.totalBytes())

        // Only hex-named `.bin` entries (plus no temp files) remain.
        val names = File(temp.root, "avatars").listFiles().orEmpty().map { it.name }
        assertEquals(listOf(AvatarDiskCache.keyFor(path) + ".bin"), names)
    }

    @Test
    fun `rewriting a key keeps one entry with the newest bytes`() {
        val disk = cache()
        assertTrue(disk.write(path, byteArrayOf(1, 2)))
        assertTrue(disk.write(path, byteArrayOf(9, 8, 7)))
        assertContentEquals(byteArrayOf(9, 8, 7), disk.read(path))
        assertEquals(1, disk.entryCount())
        assertEquals(3L, disk.totalBytes())
    }

    @Test
    fun `entry count budget evicts the least recently used entry`() {
        val disk = cache(maxEntries = 2, maxBytes = 1_024)
        val a = "/api/attachments/a.webp"
        val b = "/api/attachments/b.webp"
        val c = "/api/attachments/c.webp"
        assertTrue(disk.write(a, byteArrayOf(1)))
        Thread.sleep(25)
        assertTrue(disk.write(b, byteArrayOf(2)))
        Thread.sleep(25)
        // Touch `a` so `b` becomes the least recently used.
        assertContentEquals(byteArrayOf(1), disk.read(a))
        Thread.sleep(25)
        assertTrue(disk.write(c, byteArrayOf(3)))

        assertTrue(disk.entryCount() <= 2)
        assertContentEquals(byteArrayOf(1), disk.read(a), "touched entry survives")
        assertContentEquals(byteArrayOf(3), disk.read(c))
        assertNull(File(temp.root, "avatars").listFiles().orEmpty()
            .firstOrNull { it.name == AvatarDiskCache.keyFor(b) + ".bin" }, "LRU entry evicted")
    }

    @Test
    fun `byte budget evicts oldest entries until the directory fits`() {
        val disk = cache(maxEntries = 64, maxBytes = 10)
        val a = "/api/attachments/a.webp"
        val b = "/api/attachments/b.webp"
        assertTrue(disk.write(a, ByteArray(6) { 1 }))
        Thread.sleep(25)
        assertTrue(disk.write(b, ByteArray(6) { 2 }))
        assertTrue(disk.totalBytes() <= 10)
        assertTrue(disk.entryCount() <= 1)
        assertNull(disk.read(a), "oldest was evicted for the newer 6-byte entry")
        assertContentEquals(ByteArray(6) { 2 }, disk.read(b))
    }

    @Test
    fun `empty or over-budget payloads are rejected without breaking the caller`() {
        val disk = cache(maxBytes = 10)
        assertFalse(disk.write(path, byteArrayOf()))
        assertFalse(disk.write(path, ByteArray(11)))
        assertEquals(0, disk.entryCount())
        assertEquals(0L, disk.totalBytes())
        assertNull(disk.read(path))
    }

    @Test
    fun `a corrupt oversized entry reads as a miss and is discarded`() {
        val disk = cache(maxBytes = 10)
        val dir = File(temp.root, "avatars").apply { mkdirs() }
        val corrupt = File(dir, AvatarDiskCache.keyFor(path) + ".bin")
        corrupt.writeBytes(ByteArray(11) { 7 })
        assertNull(disk.read(path))
        assertFalse(corrupt.exists(), "over-budget junk must not linger")
    }

    @Test
    fun `clear removes every entry and stray temp file`() {
        val disk = cache()
        assertTrue(disk.write(path, byteArrayOf(1, 2, 3)))
        assertTrue(disk.write("/api/attachments/b.webp", byteArrayOf(4)))
        val dir = File(temp.root, "avatars")
        File(dir, "orphan.tmp").writeText("stale")
        disk.clear()
        assertEquals(0, disk.entryCount())
        assertEquals(0L, disk.totalBytes())
        assertEquals(emptyList(), dir.listFiles().orEmpty().toList())
        assertNull(disk.read(path))
    }

    @Test
    fun `default ceilings match the in-memory cache's spirit`() {
        assertEquals(64, AvatarDiskCache.DEFAULT_MAX_ENTRIES)
        assertEquals(32L * 1_024 * 1_024, AvatarDiskCache.DEFAULT_MAX_BYTES)
    }
}
