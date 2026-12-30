package com.openmausbot.companion.update

import android.content.Context
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Where an expected SHA-256 came from, for tests and diagnostics. */
enum class ChecksumSource {
    /** The `OpenMausBot-Android-<version>.apk.sha256` asset. */
    CHECKSUM_ASSET,

    /** The `digest` field on the APK asset in GitHub's API response. */
    ASSET_DIGEST,
}

/** The result of looking up the published SHA-256 for a release's APK. */
sealed interface ChecksumLookup {
    data class Found(val sha256: String, val source: ChecksumSource) : ChecksumLookup

    /** The release publishes no checksum at all; updates fail closed without one. */
    data object None : ChecksumLookup

    /**
     * A checksum was published but could not be obtained or understood, and no
     * API digest could stand in. The update fails rather than installing an
     * unverified APK in that case.
     */
    data class Failed(val message: String) : ChecksumLookup
}

/**
 * Orchestrates the in-app update: check GitHub, resolve the checksum, download
 * and verify the APK, then hand it to the installer.
 *
 * Every platform-dependent piece (the HTTP fetcher, the downloader, the
 * installer, the directory) is injected, which is what lets JVM tests drive
 * the whole flow with fakes. [create] wires the real Android pieces.
 */
class AppUpdater(
    private val checker: AppUpdateChecker,
    private val downloader: UpdateDownloader,
    private val installer: UpdateInstaller,
    private val fetchText: suspend (String) -> String,
    private val updatesDirectory: File,
    private val validateUrl: UrlValidator = GitHubReleaseApi::isTrustedGitHubAssetUrl,
) {
    /** Asks GitHub for the latest release and compares it with the installed app. */
    suspend fun checkForUpdate(): UpdateCheckResult = checker.check()

    /** Where the APK for [release] is kept between download and install. */
    fun apkFile(release: AppRelease): File =
        File(updatesDirectory, UpdateFiles.apkFileName(release.versionName))

    /**
     * Resolves the SHA-256 the APK must match: the `.sha256` sidecar file when
     * the release has one, falling back to the API asset `digest` when the
     * sidecar is absent, unreachable or not in `sha256sum` format.
     */
    suspend fun expectedChecksum(release: AppRelease): ChecksumLookup {
        val apk = ReleaseAssets.selectApk(release)
            ?: return ChecksumLookup.Failed("Release ${release.tagName} has no APK asset.")
        if (!validateUrl(apk.browserDownloadUrl)) {
            return ChecksumLookup.Failed("Release ${release.tagName} has an untrusted APK URL.")
        }
        val digest = Checksum.parseDigest(apk.digest)
        val sidecar = ReleaseAssets.selectChecksum(release, apk)
        if (sidecar != null) {
            if (!validateUrl(sidecar.browserDownloadUrl)) {
                return ChecksumLookup.Failed("The release checksum URL is not trusted.")
            }
            val text = try {
                fetchText(sidecar.browserDownloadUrl)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                return digest?.let { ChecksumLookup.Found(it, ChecksumSource.ASSET_DIGEST) }
                    ?: ChecksumLookup.Failed("Could not read the release checksum.")
            }
            val parsed = Checksum.parseSha256File(text)
            if (parsed != null) return ChecksumLookup.Found(parsed, ChecksumSource.CHECKSUM_ASSET)
            return digest?.let { ChecksumLookup.Found(it, ChecksumSource.ASSET_DIGEST) }
                ?: ChecksumLookup.Failed("The release checksum file was not in the expected format.")
        }
        return digest?.let { ChecksumLookup.Found(it, ChecksumSource.ASSET_DIGEST) }
            ?: ChecksumLookup.None
    }

    /**
     * Downloads the release's APK with mandatory checksum verification. A file
     * left by an earlier attempt is reused when it already matches the expected
     * SHA-256, so returning from the install-permission settings and tapping
     * continue does not fetch the APK again.
     */
    suspend fun downloadUpdate(
        release: AppRelease,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): DownloadOutcome {
        val apk = ReleaseAssets.selectApk(release)
            ?: return DownloadOutcome.Failure(
                "Release ${release.tagName} has no APK asset.",
                DownloadFailureReason.NETWORK,
            )
        if (!validateUrl(apk.browserDownloadUrl)) {
            return DownloadOutcome.Failure(
                "Release ${release.tagName} has an untrusted APK download URL.",
                DownloadFailureReason.NETWORK,
            )
        }
        val destination = apkFile(release)
        val expected = when (val lookup = expectedChecksum(release)) {
            is ChecksumLookup.Found -> lookup.sha256
            is ChecksumLookup.Failed -> return DownloadOutcome.Failure(
                lookup.message,
                DownloadFailureReason.CHECKSUM_UNAVAILABLE,
            )
            ChecksumLookup.None -> return DownloadOutcome.Failure(
                "Release ${release.tagName} does not publish a SHA-256 checksum.",
                DownloadFailureReason.CHECKSUM_UNAVAILABLE,
            )
        }
        val reusable = withContext(Dispatchers.IO) {
            destination.isFile && Checksum.sha256Hex(destination).equals(expected, ignoreCase = true)
        }
        if (reusable) return DownloadOutcome.Success(destination, expected)
        return downloader.download(
            url = apk.browserDownloadUrl,
            destination = destination,
            expectedSha256 = expected,
            expectedSizeBytes = apk.size,
            onProgress = onProgress,
        )
    }

    /** Hands the already downloaded APK for [release] to the installer. */
    fun install(release: AppRelease): InstallOutcome {
        val file = apkFile(release)
        if (!file.isFile) {
            return InstallOutcome.Failed("The update has not been downloaded yet.")
        }
        return installer.install(file)
    }

    companion object {
        const val UPDATE_DIRECTORY = "updates"

        /** The installed `versionName`, or `0.0.0` when the package manager has none. */
        fun installedVersionName(context: Context): String =
            runCatching {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: "0.0.0"

        /** Wires the real GitHub, OkHttp, FileProvider and `filesDir` pieces. */
        fun create(context: Context, currentVersionName: String? = null): AppUpdater {
            val appContext = context.applicationContext ?: context
            val client = GitHubReleaseApi.newHttpClient()
            val apiFetch: suspend (String) -> String = { url -> GitHubReleaseApi.fetchText(client, url) }
            return AppUpdater(
                checker = AppUpdateChecker(
                    currentVersion = currentVersionName ?: installedVersionName(appContext),
                    fetchText = apiFetch,
                ),
                downloader = okHttpDownloader(client),
                installer = ApkInstaller.create(appContext),
                fetchText = { url -> GitHubReleaseApi.fetchAssetText(client, url) },
                updatesDirectory = File(appContext.filesDir, UPDATE_DIRECTORY),
            )
        }
    }
}

/**
 * File naming for downloaded updates. Kept separate because release tags are
 * author-controlled text that ends up in a filesystem path: a tag such as
 * `../../other-app` must never escape the `updates` folder.
 */
object UpdateFiles {
    /** `OpenMausBot-Android-<version>.apk`, with unsafe characters replaced. */
    fun apkFileName(versionName: String): String {
        val cleaned = versionName.trim()
            .filter { ch -> (ch.isLetterOrDigit() && ch.code < 128) || ch == '.' || ch == '-' || ch == '_' }
            .replace(Regex("\\.{2,}"), "_")
            .trim('.')
            .take(MAX_VERSION_CHARS)
        val safe = if (cleaned.isEmpty()) "unknown" else cleaned
        return "OpenMausBot-Android-$safe.apk"
    }

    private const val MAX_VERSION_CHARS = 120
}
