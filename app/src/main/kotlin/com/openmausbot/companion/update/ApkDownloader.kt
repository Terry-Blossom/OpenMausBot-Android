package com.openmausbot.companion.update

import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** Why a download did not produce an installable APK. */
enum class DownloadFailureReason {
    CHECKSUM_MISMATCH,
    CHECKSUM_UNAVAILABLE,
    NETWORK,
    STORAGE,
}

sealed interface DownloadOutcome {
    data class Success(val file: File, val sha256: String) : DownloadOutcome
    data class Failure(
        val message: String,
        val reason: DownloadFailureReason = DownloadFailureReason.NETWORK,
    ) : DownloadOutcome
}

/**
 * A response body opened for streaming, plus what is known about its length.
 * [close] releases both the stream and whatever owns it (an OkHttp response).
 */
class ApkStream(
    val totalBytes: Long,
    val input: InputStream,
    private val onClose: () -> Unit = {},
) : Closeable {
    override fun close() {
        runCatching { input.close() }
        runCatching { onClose() }
    }
}

/** The seam the updater downloads through, so tests can supply bytes directly. */
interface UpdateDownloader {
    suspend fun download(
        url: String,
        destination: File,
        expectedSha256: String?,
        expectedSizeBytes: Long = -1L,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): DownloadOutcome
}

/** GETs a release asset with OkHttp and exposes its body as an [ApkStream]. */
suspend fun openOkHttpApkStream(
    client: OkHttpClient,
    url: String,
    validateUrl: UrlValidator = GitHubReleaseApi::isTrustedGitHubAssetUrl,
): ApkStream = withContext(Dispatchers.IO) {
    if (!validateUrl(url)) {
        throw IOException("Blocked untrusted update URL.")
    }
    val request = Request.Builder()
        .url(url.trim())
        .header("Accept", "application/octet-stream")
        .header("User-Agent", GitHubReleaseApi.USER_AGENT)
        .build()
    val response = GitHubReleaseApi.executeWithTrustedRedirects(client, request, validateUrl)
    if (!response.isSuccessful) {
        val code = response.code
        response.close()
        throw ReleaseFetchException(code)
    }
    val body = response.body
    if (body == null) {
        response.close()
        throw IOException("The download response had no body.")
    }
    ApkStream(
        totalBytes = body.contentLength(),
        input = body.byteStream(),
        onClose = { response.close() },
    )
}

/** The production downloader: OkHttp streaming into `filesDir/updates`. */
fun okHttpDownloader(
    client: OkHttpClient,
    validateUrl: UrlValidator = GitHubReleaseApi::isTrustedGitHubAssetUrl,
): ApkDownloader = ApkDownloader(
    openStream = { url -> openOkHttpApkStream(client, url, validateUrl) },
    validateUrl = validateUrl,
)

/**
 * Streams an APK to a temporary `.part` file, hashes it while writing, and
 * only renames it into place once it matches the published SHA-256. Missing
 * checksums and untrusted URLs fail closed before downloading. A mismatch,
 * transport error or cancellation deletes the partial file and leaves no APK
 * behind.
 */
class ApkDownloader(
    private val openStream: suspend (String) -> ApkStream,
    private val validateUrl: UrlValidator = GitHubReleaseApi::isTrustedGitHubAssetUrl,
) : UpdateDownloader {
    override suspend fun download(
        url: String,
        destination: File,
        expectedSha256: String?,
        expectedSizeBytes: Long,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit,
    ): DownloadOutcome = withContext(Dispatchers.IO) {
        if (!validateUrl(url)) {
            return@withContext DownloadOutcome.Failure(
                "Refused to download update from an untrusted URL.",
                DownloadFailureReason.NETWORK,
            )
        }
        val expected = Checksum.parseDigest(expectedSha256)
            ?: return@withContext DownloadOutcome.Failure(
                "A SHA-256 checksum is required to download this update.",
                DownloadFailureReason.CHECKSUM_UNAVAILABLE,
            )
        val directory = destination.parentFile
            ?: return@withContext DownloadOutcome.Failure(
                "The update folder is missing.",
                DownloadFailureReason.STORAGE,
            )
        if (!directory.exists() && !directory.mkdirs()) {
            return@withContext DownloadOutcome.Failure(
                "Could not create the update folder.",
                DownloadFailureReason.STORAGE,
            )
        }
        val part = File(directory, destination.name + PART_SUFFIX)
        try {
            part.delete()
            // Any APK from an earlier release is stale; only the one being
            // fetched (its destination and in-progress `.part`) belongs here.
            directory.listFiles()?.forEach { file ->
                if (file != destination && file != part) runCatching { file.delete() }
            }

            val digest = MessageDigest.getInstance("SHA-256")
            val stream = openStream(url.trim())
            val totalBytes = if (stream.totalBytes > 0) stream.totalBytes else expectedSizeBytes
            val written = copyAndHash(stream, part, digest, totalBytes, onProgress)

            val actual = digest.digest().toHexString()
            if (!Checksum.matches(expected, actual)) {
                part.delete()
                return@withContext DownloadOutcome.Failure(
                    "The downloaded APK did not match its SHA-256 checksum.",
                    DownloadFailureReason.CHECKSUM_MISMATCH,
                )
            }
            if (destination.exists() && !destination.delete()) {
                part.delete()
                return@withContext DownloadOutcome.Failure(
                    "Could not replace the previous download.",
                    DownloadFailureReason.STORAGE,
                )
            }
            if (!part.renameTo(destination)) {
                part.delete()
                return@withContext DownloadOutcome.Failure(
                    "Could not store the downloaded update.",
                    DownloadFailureReason.STORAGE,
                )
            }
            directory.listFiles()?.forEach { file ->
                if (file != destination) runCatching { file.delete() }
            }
            DownloadOutcome.Success(destination, actual)
        } catch (cancelled: CancellationException) {
            part.delete()
            throw cancelled
        } catch (error: ReleaseFetchException) {
            part.delete()
            DownloadOutcome.Failure(
                "The download failed (HTTP ${error.statusCode}).",
                DownloadFailureReason.NETWORK,
            )
        } catch (error: Exception) {
            part.delete()
            DownloadOutcome.Failure(
                "The download failed: ${error.message ?: error::class.simpleName ?: "unknown error"}",
                DownloadFailureReason.NETWORK,
            )
        }
    }

    /**
     * Copies [stream] into [part] while feeding [digest], reporting progress at
     * most every 256 KiB and once at the end. Returns the number of bytes written.
     */
    private suspend fun copyAndHash(
        stream: ApkStream,
        part: File,
        digest: MessageDigest,
        totalBytes: Long,
        onProgress: (Long, Long) -> Unit,
    ): Long {
        var written = 0L
        var lastReported = -1L
        stream.use { source ->
            FileOutputStream(part).use { output ->
                val buffer = ByteArray(BUFFER_BYTES)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = source.input.read(buffer)
                    if (read < 0) break
                    if (read == 0) continue
                    output.write(buffer, 0, read)
                    digest.update(buffer, 0, read)
                    written += read
                    if (lastReported < 0 || written - lastReported >= PROGRESS_STEP_BYTES) {
                        lastReported = written
                        onProgress(written, totalBytes)
                    }
                }
                output.flush()
            }
        }
        if (lastReported != written) onProgress(written, totalBytes)
        return written
    }

    private companion object {
        const val PART_SUFFIX = ".part"
        const val BUFFER_BYTES = 64 * 1024
        const val PROGRESS_STEP_BYTES = 256 * 1024L
    }
}
