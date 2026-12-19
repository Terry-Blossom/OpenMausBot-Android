package com.openmausbot.companion.update

import java.io.File
import java.security.MessageDigest

/**
 * SHA-256 helpers for the update APK.
 *
 * A release publishes the checksum in two places: as a `sha256sum`-style
 * `OpenMausBot-Android-<version>.apk.sha256` attachment (`{hex}  {filename}`)
 * and, since 2025, as the asset's `digest` field in the GitHub API response
 * (`sha256:<hex>`). Either is enough to detect a truncated or tampered
 * download; the sidecar file is preferred because it travels with the release.
 */
object Checksum {
    private val TOKEN_64 = Regex("(?i)(?<![0-9a-f])[0-9a-f]{64}(?![0-9a-f])")
    private val SHA256_HEX = Regex("(?i)^[0-9a-f]{64}$")
    private const val SHA256_PREFIX = "sha256:"

    /**
     * Takes the first 64-hex token from a `sha256sum` file. That is the hex
     * checksum in `{hex}  {filename}` (two spaces, or `*filename` in binary
     * mode), normalised to lower case. Null when the text has no such token.
     */
    fun parseSha256File(text: String): String? =
        TOKEN_64.find(text)?.value?.lowercase()

    /**
     * GitHub's asset `digest` as lower-case hex. Only SHA-256 is accepted; a
     * different algorithm or a malformed value reads as null rather than as a
     * checksum nobody can match.
     */
    fun parseDigest(digest: String?): String? {
        val trimmed = digest?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val value = if (trimmed.startsWith(SHA256_PREFIX, ignoreCase = true)) {
            trimmed.substring(SHA256_PREFIX.length)
        } else {
            // GitHub prefixes the algorithm. An unprefixed value is accepted only
            // when it is already a 64-hex SHA-256; anything else is not ours.
            trimmed
        }
        return value.takeIf { SHA256_HEX.matches(it) }?.lowercase()
    }

    /** Lower-case SHA-256 of [bytes]. */
    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()

    /** Lower-case SHA-256 of a file, streamed so a 26 MB APK is never loaded whole. */
    fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read > 0) digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toHexString()
    }

    /** Case-insensitive comparison, with a null expectation never matching. */
    fun matches(expectedHex: String?, actualHex: String): Boolean =
        expectedHex != null && expectedHex.equals(actualHex, ignoreCase = true)
}

/** Lower-case hex for a digest. */
internal fun ByteArray.toHexString(): String {
    val digits = "0123456789abcdef"
    val out = StringBuilder(size * 2)
    for (byte in this) {
        val value = byte.toInt() and 0xff
        out.append(digits[value ushr 4])
        out.append(digits[value and 0x0f])
    }
    return out.toString()
}
