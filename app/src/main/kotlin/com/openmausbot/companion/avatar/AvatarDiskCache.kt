package com.openmausbot.companion.avatar

import java.io.File
import java.security.MessageDigest

/**
 * Bounded on-disk cache for remote avatar image bytes (the authenticated
 * `avatarUrl` attachment raster — see BotAvatar.kt for why this is the only
 * image source the wire model exposes; PC renders its 3D object bodies on the
 * client and publishes no server-rendered avatar image endpoint).
 *
 * Lives in the app's private `cacheDir` so the OS can reclaim it, is bounded by
 * both entry count and total bytes, and is keyed by the SHA-256 hex of the
 * avatar path: neither the path/URL, the bearer token, nor the raw filename is
 * ever written to disk. Writes are atomic (temp file + rename) and eviction is
 * least-recently-used by `lastModified`.
 *
 * One instance is owned by [AvatarImageStore] and cleared with it on sign-out.
 */
class AvatarDiskCache(
    private val directory: File,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
) {
    init {
        require(maxEntries >= 0) { "maxEntries must be >= 0" }
        require(maxBytes >= 0L) { "maxBytes must be >= 0" }
    }

    /** Cached bytes for [key] (e.g. `/api/attachments/<uuid>.webp`), or null. */
    @Synchronized
    fun read(key: String): ByteArray? {
        val file = fileFor(key)
        if (!file.isFile) return null
        val bytes = runCatching { file.readBytes() }.getOrNull()
        if (bytes == null || bytes.isEmpty() || bytes.size.toLong() > maxBytes) {
            runCatching { file.delete() }
            return null
        }
        // LRU bookkeeping; a failed touch only costs precision, not correctness.
        runCatching { file.setLastModified(System.currentTimeMillis()) }
        return bytes
    }

    /**
     * Store [bytes] under [key]. Returns false when the payload is empty, too
     * large for the whole cache budget, or the filesystem refuses the write —
     * none of which may break the UI path: memory still serves what was fetched.
     */
    @Synchronized
    fun write(key: String, bytes: ByteArray): Boolean {
        if (maxEntries == 0 || bytes.isEmpty() || bytes.size.toLong() > maxBytes) return false
        if (!runCatching { directory.mkdirs() || directory.isDirectory }.getOrDefault(false)) return false
        val target = fileFor(key)
        val temp = File(directory, "${target.name}.${System.nanoTime()}.tmp")
        val wrote = runCatching { temp.writeBytes(bytes) }.isSuccess
        if (!wrote) {
            runCatching { temp.delete() }
            return false
        }
        // Rename is atomic inside the same directory; replacing an existing
        // entry first keeps a stale target from shadowing the new bytes if the
        // platform refuses to rename over an existing file.
        runCatching { if (target.exists()) target.delete() }
        if (!runCatching { temp.renameTo(target) }.getOrDefault(false)) {
            runCatching { target.delete() }
            runCatching { temp.delete() }
            return false
        }
        runCatching { target.setLastModified(System.currentTimeMillis()) }
        prune()
        return true
    }

    /** Drop every cached entry (and any orphan temp file) — sign-out path. */
    @Synchronized
    fun clear() {
        val files = runCatching { directory.listFiles() }.getOrNull() ?: return
        files.forEach { file -> runCatching { if (file.isFile) file.delete() } }
    }

    /** Test/diagnostics: resident `.bin` entries. */
    @Synchronized
    fun entryCount(): Int = cachedFiles().size

    /** Test/diagnostics: resident bytes across `.bin` entries. */
    @Synchronized
    fun totalBytes(): Long = cachedFiles().sumOf { it.length() }

    private fun cachedFiles(): List<File> =
        runCatching { directory.listFiles() }.getOrNull()
            ?.filter { it.isFile && it.name.endsWith(SUFFIX) }
            .orEmpty()

    private fun fileFor(key: String): File = File(directory, keyFor(key) + SUFFIX)

    @Synchronized
    private fun prune() {
        val files = cachedFiles().sortedBy { it.lastModified() }
        var count = files.size
        var total = files.sumOf { it.length() }
        for (file in files) {
            if (count <= maxEntries && total <= maxBytes) break
            val length = file.length()
            if (runCatching { file.delete() }.getOrDefault(false)) {
                count -= 1
                total -= length
            }
        }
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES: Int = 64
        const val DEFAULT_MAX_BYTES: Long = 32L * 1_024 * 1_024
        private const val SUFFIX = ".bin"

        /**
         * Opaque, fixed-length filename stem: SHA-256 hex of the avatar path.
         * Keeps paths/URLs out of the cache directory listing and makes path
         * traversal impossible (the result is only `[0-9a-f]`).
         */
        fun keyFor(key: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { byte -> "%02x".format(byte.toInt() and 0xFF) }
        }
    }
}
