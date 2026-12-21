package com.openmausbot.companion.update

import java.io.File
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AppUpdaterTest {

    @get:Rule
    val temp = TemporaryFolder()

    private class RecordingDownloader : UpdateDownloader {
        var calls = 0
        var lastUrl: String? = null
        var lastDestination: File? = null
        var lastExpectedSha256: String? = null
        var lastExpectedSizeBytes: Long? = null

        override suspend fun download(
            url: String,
            destination: File,
            expectedSha256: String?,
            expectedSizeBytes: Long,
            onProgress: (bytesRead: Long, totalBytes: Long) -> Unit,
        ): DownloadOutcome {
            calls += 1
            lastUrl = url
            lastDestination = destination
            lastExpectedSha256 = expectedSha256
            lastExpectedSizeBytes = expectedSizeBytes
            destination.parentFile?.mkdirs()
            destination.writeBytes(byteArrayOf(1, 2, 3))
            onProgress(3, 3)
            return DownloadOutcome.Success(destination, Checksum.sha256Hex(byteArrayOf(1, 2, 3)))
        }
    }

    private class RecordingInstaller(
        var outcome: InstallOutcome = InstallOutcome.Launched,
    ) : UpdateInstaller {
        var calls = 0
        var lastFile: File? = null

        override fun install(apkFile: File): InstallOutcome {
            calls += 1
            lastFile = apkFile
            return outcome
        }
    }

    private fun updatesDirectory(): File = File(temp.root, "updates")

    private fun updater(
        current: String = "0.11.30",
        releaseJson: String = ReleaseFixtures.latestJson,
        downloads: RecordingDownloader = RecordingDownloader(),
        installer: RecordingInstaller = RecordingInstaller(),
        fetch: suspend (String) -> String = { url ->
            throw IOException("unexpected fetch of $url")
        },
    ): AppUpdater = AppUpdater(
        checker = AppUpdateChecker(
            currentVersion = current,
            fetchText = { url ->
                if (url == GitHubReleaseApi.LATEST_RELEASE_URL) releaseJson
                else throw IOException("unexpected check fetch of $url")
            },
        ),
        downloader = downloads,
        installer = installer,
        fetchText = fetch,
        updatesDirectory = updatesDirectory(),
    )

    @Test
    fun `checkForUpdate reports the checker's available release`() = runBlocking {
        val downloads = RecordingDownloader()
        val installer = RecordingInstaller()

        val result = updater(downloads = downloads, installer = installer).checkForUpdate()

        val available = assertIs<UpdateCheckResult.UpdateAvailable>(result)
        assertEquals("v0.11.31", available.release.tagName)
        assertEquals("0.11.30", available.current)
        assertEquals(0, downloads.calls)
        assertEquals(0, installer.calls)
    }

    @Test
    fun `a published sha256 sidecar is fetched and handed to the downloader`() = runBlocking {
        val downloads = RecordingDownloader()
        val fetched = mutableListOf<String>()
        val updater = updater(downloads = downloads, fetch = { url ->
            fetched += url
            if (url == ReleaseFixtures.SHA_URL) ReleaseFixtures.shaFileText
            else error("unexpected fetch of $url")
        })
        val release = ReleaseFixtures.release()

        val outcome = updater.downloadUpdate(release)

        val success = assertIs<DownloadOutcome.Success>(outcome)
        assertEquals(listOf(ReleaseFixtures.SHA_URL), fetched)
        assertEquals(1, downloads.calls)
        assertEquals(ReleaseFixtures.APK_URL, downloads.lastUrl)
        assertEquals(ReleaseFixtures.APK_SHA256, downloads.lastExpectedSha256)
        assertEquals(ReleaseFixtures.APK_SIZE, downloads.lastExpectedSizeBytes)
        assertEquals(
            File(updatesDirectory(), "OpenMausBot-Android-0.11.31.apk").canonicalPath,
            downloads.lastDestination?.canonicalPath,
        )
        assertEquals(downloads.lastDestination, success.file)
    }

    @Test
    fun `expectedChecksum names the sidecar as its source`() = runBlocking {
        val updater = updater(fetch = { ReleaseFixtures.shaFileText })
        val lookup = updater.expectedChecksum(ReleaseFixtures.release())
        assertEquals(
            ChecksumLookup.Found(ReleaseFixtures.APK_SHA256, ChecksumSource.CHECKSUM_ASSET),
            lookup,
        )
    }

    @Test
    fun `without a sidecar the API asset digest is used and nothing else is fetched`() = runBlocking {
        val downloads = RecordingDownloader()
        val updater = updater(downloads = downloads, fetch = { url -> error("nothing should be fetched: $url") })
        val release = ReleaseFixtures.release(assets = listOf(ReleaseFixtures.apkAsset))

        assertEquals(
            ChecksumLookup.Found(ReleaseFixtures.APK_SHA256, ChecksumSource.ASSET_DIGEST),
            updater.expectedChecksum(release),
        )
        val outcome = updater.downloadUpdate(release)

        assertIs<DownloadOutcome.Success>(outcome)
        assertEquals(ReleaseFixtures.APK_SHA256, downloads.lastExpectedSha256)
    }

    @Test
    fun `a release that publishes no checksum at all fails closed without downloading`() = runBlocking {
        val downloads = RecordingDownloader()
        val updater = updater(downloads = downloads, fetch = { url -> error("nothing should be fetched: $url") })
        val release = ReleaseFixtures.release(
            assets = listOf(ReleaseFixtures.apkAsset.copy(digest = null)),
        )

        assertEquals(ChecksumLookup.None, updater.expectedChecksum(release))
        val outcome = updater.downloadUpdate(release)

        val failure = assertIs<DownloadOutcome.Failure>(outcome)
        assertEquals(DownloadFailureReason.CHECKSUM_UNAVAILABLE, failure.reason)
        assertEquals(0, downloads.calls)
    }

    @Test
    fun `an untrusted apk download url fails closed before fetching sidecar or downloading`() = runBlocking {
        val downloads = RecordingDownloader()
        val updater = updater(downloads = downloads, fetch = { url -> error("sidecar must not be fetched: $url") })
        for (badUrl in listOf(
            "http://github.com/Terry-Blossom/OpenMausBot-Android/releases/download/v0.11.31/app.apk",
            "https://evil.example/app.apk",
            "https://user:pass@github.com/app.apk",
        )) {
            val release = ReleaseFixtures.release(
                assets = listOf(
                    ReleaseFixtures.apkAsset.copy(browserDownloadUrl = badUrl),
                    ReleaseFixtures.checksumAsset,
                ),
            )
            assertIs<ChecksumLookup.Failed>(updater.expectedChecksum(release))
            val outcome = updater.downloadUpdate(release)
            val failure = assertIs<DownloadOutcome.Failure>(outcome)
            assertEquals(DownloadFailureReason.NETWORK, failure.reason)
            assertEquals(0, downloads.calls)
        }
    }

    @Test
    fun `an untrusted sidecar url fails closed even when an api digest is present`() = runBlocking {
        val downloads = RecordingDownloader()
        val updater = updater(downloads = downloads, fetch = { url -> error("untrusted sidecar must not be fetched: $url") })
        val release = ReleaseFixtures.release(
            assets = listOf(
                ReleaseFixtures.apkAsset,
                ReleaseFixtures.checksumAsset.copy(browserDownloadUrl = "https://evil.example/${ReleaseFixtures.SHA_NAME}"),
            ),
        )

        assertIs<ChecksumLookup.Failed>(updater.expectedChecksum(release))
        val outcome = updater.downloadUpdate(release)
        val failure = assertIs<DownloadOutcome.Failure>(outcome)
        assertEquals(DownloadFailureReason.CHECKSUM_UNAVAILABLE, failure.reason)
        assertEquals(0, downloads.calls)
    }

    @Test
    fun `a sidecar fetch failure falls back to the API asset digest`() = runBlocking {
        val downloads = RecordingDownloader()
        val fetched = mutableListOf<String>()
        val updater = updater(downloads = downloads, fetch = { url ->
            fetched += url
            throw IOException("offline")
        })
        val release = ReleaseFixtures.release()

        val lookup = updater.expectedChecksum(release)
        assertEquals(
            ChecksumLookup.Found(ReleaseFixtures.APK_SHA256, ChecksumSource.ASSET_DIGEST),
            lookup,
        )
        fetched.clear()

        val outcome = updater.downloadUpdate(release)
        assertIs<DownloadOutcome.Success>(outcome)
        assertEquals(ReleaseFixtures.APK_SHA256, downloads.lastExpectedSha256)
        assertEquals(listOf(ReleaseFixtures.SHA_URL), fetched)
    }

    @Test
    fun `a malformed sidecar falls back to the API asset digest`() = runBlocking {
        val downloads = RecordingDownloader()
        val updater = updater(downloads = downloads, fetch = { "not a checksum file" })
        val release = ReleaseFixtures.release()

        assertEquals(
            ChecksumLookup.Found(ReleaseFixtures.APK_SHA256, ChecksumSource.ASSET_DIGEST),
            updater.expectedChecksum(release),
        )
        val outcome = updater.downloadUpdate(release)
        assertIs<DownloadOutcome.Success>(outcome)
        assertEquals(ReleaseFixtures.APK_SHA256, downloads.lastExpectedSha256)
    }

    @Test
    fun `a sidecar that cannot be read with no digest to fall back on fails before the APK is fetched`() = runBlocking {
        for (fetch in listOf<suspend (String) -> String>(
            { throw IOException("offline") },
            { "not a checksum file" },
        )) {
            val downloads = RecordingDownloader()
            val updater = updater(downloads = downloads, fetch = fetch)
            val release = ReleaseFixtures.release(
                assets = listOf(
                    ReleaseFixtures.apkAsset.copy(digest = null),
                    ReleaseFixtures.checksumAsset,
                ),
            )

            val lookup = updater.expectedChecksum(release)
            assertIs<ChecksumLookup.Failed>(lookup)
            val outcome = updater.downloadUpdate(release)

            val failure = assertIs<DownloadOutcome.Failure>(outcome)
            assertEquals(DownloadFailureReason.CHECKSUM_UNAVAILABLE, failure.reason)
            assertEquals(0, downloads.calls, "no APK may be downloaded without the checksum it was promised")
        }
    }

    @Test
    fun `a valid sidecar without an API digest still verifies the download`() = runBlocking {
        val downloads = RecordingDownloader()
        val updater = updater(downloads = downloads, fetch = { ReleaseFixtures.shaFileText })
        val release = ReleaseFixtures.release(
            assets = listOf(
                ReleaseFixtures.apkAsset.copy(digest = null),
                ReleaseFixtures.checksumAsset,
            ),
        )

        val outcome = updater.downloadUpdate(release)

        assertIs<DownloadOutcome.Success>(outcome)
        assertEquals(ReleaseFixtures.APK_SHA256, downloads.lastExpectedSha256)
    }

    @Test
    fun `a previously downloaded APK matching the checksum is reused without downloading again`() = runBlocking {
        val bytes = "already downloaded apk bytes".toByteArray()
        val sha = Checksum.sha256Hex(bytes)
        val downloads = RecordingDownloader()
        val updater = updater(downloads = downloads, fetch = { url ->
            assertEquals(ReleaseFixtures.SHA_URL, url)
            "$sha  ${ReleaseFixtures.APK_NAME}\n"
        })
        val release = ReleaseFixtures.release(
            assets = listOf(
                ReleaseFixtures.apkAsset.copy(digest = null),
                ReleaseFixtures.checksumAsset,
            ),
        )
        val destination = updater.apkFile(release)
        destination.parentFile!!.mkdirs()
        destination.writeBytes(bytes)

        val outcome = updater.downloadUpdate(release)

        val success = assertIs<DownloadOutcome.Success>(outcome)
        assertEquals(destination, success.file)
        assertEquals(sha, success.sha256)
        assertEquals(0, downloads.calls)
    }

    @Test
    fun `a previously downloaded APK that does not match the checksum is downloaded again`() = runBlocking {
        val downloads = RecordingDownloader()
        val updater = updater(downloads = downloads, fetch = { ReleaseFixtures.shaFileText })
        val release = ReleaseFixtures.release()
        val destination = updater.apkFile(release)
        destination.parentFile!!.mkdirs()
        destination.writeText("tampered with")

        val outcome = updater.downloadUpdate(release)

        assertIs<DownloadOutcome.Success>(outcome)
        assertEquals(1, downloads.calls)
        assertEquals(ReleaseFixtures.APK_SHA256, downloads.lastExpectedSha256)
    }

    @Test
    fun `install refuses when nothing has been downloaded and never calls the installer`() {
        val installer = RecordingInstaller()
        val updater = updater(installer = installer)

        val outcome = updater.install(ReleaseFixtures.release())

        val failure = assertIs<InstallOutcome.Failed>(outcome)
        assertTrue(failure.message.contains("not been downloaded"), failure.message)
        assertEquals(0, installer.calls)
        assertFalse(updater.apkFile(ReleaseFixtures.release()).exists())
    }

    @Test
    fun `install hands the downloaded APK to the installer`() {
        val installer = RecordingInstaller()
        val updater = updater(installer = installer)
        val release = ReleaseFixtures.release()
        val destination = updater.apkFile(release)
        destination.parentFile!!.mkdirs()
        destination.writeBytes(byteArrayOf(1, 2, 3))

        val outcome = updater.install(release)

        assertEquals(InstallOutcome.Launched, outcome)
        assertEquals(1, installer.calls)
        assertEquals(destination, installer.lastFile)
    }

    @Test
    fun `install forwards the permission-required outcome`() {
        val installer = RecordingInstaller(outcome = InstallOutcome.PermissionRequired)
        val updater = updater(installer = installer)
        val release = ReleaseFixtures.release()
        val destination = updater.apkFile(release)
        destination.parentFile!!.mkdirs()
        destination.writeBytes(byteArrayOf(1, 2, 3))

        assertEquals(InstallOutcome.PermissionRequired, updater.install(release))
        assertEquals(1, installer.calls)
    }

    @Test
    fun `install forwards an installer failure message`() {
        val installer = RecordingInstaller(outcome = InstallOutcome.Failed("no package installer"))
        val updater = updater(installer = installer)
        val release = ReleaseFixtures.release()
        val destination = updater.apkFile(release)
        destination.parentFile!!.mkdirs()
        destination.writeBytes(byteArrayOf(1, 2, 3))

        val outcome = updater.install(release)

        val failure = assertIs<InstallOutcome.Failed>(outcome)
        assertEquals("no package installer", failure.message)
    }

    @Test
    fun `update file names follow the release workflow and never escape the updates folder`() {
        assertEquals("OpenMausBot-Android-0.11.31.apk", UpdateFiles.apkFileName("0.11.31"))
        assertEquals(
            "OpenMausBot-Android-0.11.31-rc.1.apk",
            UpdateFiles.apkFileName("0.11.31-rc.1"),
        )

        val root = updatesDirectory().canonicalFile
        for (hostile in listOf(
            "../../other-app",
            "..\\..\\other-app",
            "/etc/passwd",
            "a/b/c",
            "..",
            "....",
            "0.11.31/../../evil",
            "",
            "   ",
            "v1.0.0\u0000.apk",
            "日本語",
        )) {
            val name = UpdateFiles.apkFileName(hostile)
            assertTrue(name.startsWith("OpenMausBot-Android-"), "name=$name from \"$hostile\"")
            assertTrue(name.endsWith(".apk"), "name=$name from \"$hostile\"")
            assertFalse(name.contains('/') || name.contains('\\'), "name=$name from \"$hostile\"")
            assertFalse(name.contains(".."), "name=$name from \"$hostile\"")
            val resolved = File(root, name).canonicalFile
            assertEquals(root, resolved.parentFile, "name=$name escaped the updates folder")
        }

        val veryLong = UpdateFiles.apkFileName("1.0.0-" + "a".repeat(500))
        assertTrue(veryLong.length <= "OpenMausBot-Android-".length + 120 + ".apk".length)
        assertTrue(veryLong.endsWith(".apk"))
    }

    @Test
    fun `apkFile keeps a hostile release tag inside the updates directory`() {
        val updater = updater()
        val root = updatesDirectory().canonicalFile
        val hostile = ReleaseFixtures.release(tagName = "v../../other-app")

        val resolved = updater.apkFile(hostile).canonicalFile

        assertEquals(root, resolved.parentFile)
        assertTrue(resolved.name.startsWith("OpenMausBot-Android-"))
        assertTrue(resolved.name.endsWith(".apk"))
    }
}
