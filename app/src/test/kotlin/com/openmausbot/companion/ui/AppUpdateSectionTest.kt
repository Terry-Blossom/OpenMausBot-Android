package com.openmausbot.companion.ui

import android.content.Intent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.openmausbot.companion.core.Connection
import com.openmausbot.companion.storage.AppLanguage
import com.openmausbot.companion.update.ApkInstaller
import com.openmausbot.companion.update.AppUpdateChecker
import com.openmausbot.companion.update.AppUpdater
import com.openmausbot.companion.update.Checksum
import com.openmausbot.companion.update.DownloadFailureReason
import com.openmausbot.companion.update.DownloadOutcome
import com.openmausbot.companion.update.InstallOutcome
import com.openmausbot.companion.update.InstallStatusEvent
import com.openmausbot.companion.update.ReleaseFixtures
import com.openmausbot.companion.update.UpdateDownloader
import com.openmausbot.companion.update.UpdateInstaller
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The update control inside Settings → About this app, driven through a fake
 * [AppUpdater] so nothing touches GitHub, the package installer or the network.
 *
 * These tests pin the wiring the policy test cannot: tapping アップデートを確認
 * runs the check and swaps in the available release, tapping アップデート runs
 * the download and then the installer, and a missing unknown-sources grant shows
 * the guidance and can be continued from the same screen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppUpdateSectionTest {

    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val temp = TemporaryFolder()

    @Before
    fun setUp() {
        ApkInstaller.clearStatusEvents()
        ApkInstaller.clearSessionId()
    }

    @After
    fun tearDown() {
        ApkInstaller.clearStatusEvents()
        ApkInstaller.clearSessionId()
    }

    private class FakeDownloader : UpdateDownloader {
        var calls = 0
        var lastDestination: File? = null
        var failOnce = false
        override suspend fun download(
            url: String,
            destination: File,
            expectedSha256: String?,
            expectedSizeBytes: Long,
            onProgress: (bytesRead: Long, totalBytes: Long) -> Unit,
        ): DownloadOutcome {
            calls += 1
            lastDestination = destination
            if (failOnce) {
                failOnce = false
                return DownloadOutcome.Failure("The download failed: offline", DownloadFailureReason.NETWORK)
            }
            val bytes = "fake apk bytes".toByteArray()
            destination.parentFile?.mkdirs()
            destination.writeBytes(bytes)
            onProgress(bytes.size.toLong() / 2, bytes.size.toLong())
            onProgress(bytes.size.toLong(), bytes.size.toLong())
            return DownloadOutcome.Success(destination, Checksum.sha256Hex(bytes))
        }
    }

    private class FakeInstaller(vararg outcomes: InstallOutcome) : UpdateInstaller {
        private val pending = ArrayDeque(outcomes.toList())
        var calls = 0
        var lastFile: File? = null
        var onInstall: ((File) -> Unit)? = null
        override fun install(apkFile: File): InstallOutcome {
            calls += 1
            lastFile = apkFile
            onInstall?.invoke(apkFile)
            return pending.removeFirstOrNull() ?: InstallOutcome.Launched
        }
    }

    private fun updater(downloader: UpdateDownloader, installer: UpdateInstaller): AppUpdater =
        AppUpdater(
            checker = AppUpdateChecker(
                currentVersion = "0.11.30",
                fetchText = { ReleaseFixtures.latestJson },
            ),
            downloader = downloader,
            installer = installer,
            fetchText = { url ->
                if (url == ReleaseFixtures.SHA_URL) ReleaseFixtures.shaFileText else ReleaseFixtures.latestJson
            },
            updatesDirectory = File(temp.root, "updates"),
        )

    private fun hasText(text: String): Boolean =
        compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun `check download and install run from the update control`() {
        val downloader = FakeDownloader()
        val installer = FakeInstaller()
        val updater = updater(downloader, installer)

        compose.setContent {
            CompanionTheme(darkTheme = false) {
                AppUpdateSection(
                    versionName = "0.11.30",
                    isJa = true,
                    updaterFactory = { _, _ -> updater },
                )
            }
        }

        // Idle: only the check button.
        compose.onNodeWithText("アップデートを確認").assertIsDisplayed().performClick()
        compose.waitUntil(5_000) { hasText("v0.11.31 が利用可能") }
        compose.onNodeWithText("v0.11.31 が利用可能").assertIsDisplayed()
        compose.onNodeWithText("リリースを開く").assertIsDisplayed()
        assertEquals(0, downloader.calls)

        compose.onNodeWithText("アップデート").assertIsDisplayed().performClick()
        compose.waitUntil(5_000) { hasText("インストール画面を開きました") }

        assertEquals(1, downloader.calls)
        assertEquals(1, installer.calls)
        assertEquals(
            File(temp.root, "updates/${ReleaseFixtures.APK_NAME}").canonicalPath,
            downloader.lastDestination?.canonicalPath,
        )
        assertEquals(downloader.lastDestination, installer.lastFile)
        assertTrue(installer.lastFile!!.isFile)
    }

    @Test
    fun `a missing install permission shows guidance and continuing opens the installer`() {
        val downloader = FakeDownloader()
        val installer = FakeInstaller(InstallOutcome.PermissionRequired, InstallOutcome.Launched)
        val updater = updater(downloader, installer)

        compose.setContent {
            CompanionTheme(darkTheme = false) {
                AppUpdateSection(
                    versionName = "0.11.30",
                    isJa = true,
                    updaterFactory = { _, _ -> updater },
                )
            }
        }

        compose.onNodeWithText("アップデートを確認").performClick()
        compose.waitUntil(5_000) { hasText("v0.11.31 が利用可能") }
        compose.onNodeWithText("アップデート").performClick()
        compose.waitUntil(5_000) { hasText("インストールを許可してください") }

        compose.onNodeWithText("インストールを許可してください").assertIsDisplayed()
        compose.onNodeWithText("インストールを続ける").assertIsDisplayed().performClick()
        compose.waitUntil(5_000) { hasText("インストール画面を開きました") }

        assertEquals(1, downloader.calls, "continuing after the grant must reuse the downloaded APK")
        assertEquals(2, installer.calls)
        assertTrue(installer.lastFile!!.isFile)
    }

    @Test
    fun `a failed download offers retry and retrying downloads again`() {
        val downloader = FakeDownloader().apply { failOnce = true }
        val installer = FakeInstaller()
        val updater = updater(downloader, installer)

        compose.setContent {
            CompanionTheme(darkTheme = false) {
                AppUpdateSection(
                    versionName = "0.11.30",
                    isJa = true,
                    updaterFactory = { _, _ -> updater },
                )
            }
        }

        compose.onNodeWithText("アップデートを確認").performClick()
        compose.waitUntil(5_000) { hasText("v0.11.31 が利用可能") }
        compose.onNodeWithText("アップデート").performClick()
        compose.waitUntil(5_000) { hasText("ダウンロードに失敗しました") }

        compose.onNodeWithText("再試行").assertIsDisplayed().performClick()
        compose.waitUntil(5_000) { hasText("インストール画面を開きました") }

        assertEquals(2, downloader.calls)
        assertEquals(1, installer.calls)
    }

    @Test
    fun `a failed check renders its retry action and clicking retry reports CHECK`() {
        val actions = mutableListOf<UpdateAction>()
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                AppUpdateContent(
                    isJa = true,
                    state = UpdateUiState.CheckFailed("GitHub returned HTTP 404."),
                    onAction = { actions += it },
                )
            }
        }

        compose.onNodeWithText("確認できませんでした").assertIsDisplayed()
        compose.onNodeWithText("再試行").assertIsDisplayed().performClick()

        assertEquals(listOf(UpdateAction.CHECK), actions)
    }

    @Test
    fun `InstallLaunched shows reopen and release buttons and transitions to InstallFailed on status error`() {
        val downloader = FakeDownloader()
        val installer = FakeInstaller(InstallOutcome.Launched, InstallOutcome.Launched)
        val updater = updater(downloader, installer)

        compose.setContent {
            CompanionTheme(darkTheme = false) {
                AppUpdateSection(
                    versionName = "0.11.30",
                    isJa = true,
                    updaterFactory = { _, _ -> updater },
                )
            }
        }

        compose.onNodeWithText("アップデートを確認").performClick()
        compose.waitUntil(5_000) { hasText("v0.11.31 が利用可能") }
        compose.onNodeWithText("アップデート").performClick()
        compose.waitUntil(5_000) { hasText("インストール画面を開きました") }

        compose.onNodeWithText("リリースを開く").assertIsDisplayed()
        compose.onNodeWithText("インストーラーをもう一度開く").assertIsDisplayed().performClick()
        compose.waitUntil(5_000) { installer.calls == 2 }
        compose.waitForIdle()

        ApkInstaller.emitStatus(InstallStatusEvent.Failed("STATUS_FAILURE_ABORTED: cancelled"))
        compose.waitUntil(5_000) { hasText("インストーラーを開けませんでした") }
        compose.onNodeWithText("インストーラーを開けませんでした").assertIsDisplayed()
        compose.onNodeWithText("再試行").assertIsDisplayed()
    }

    @Test
    fun `InstallLaunched transitions cleanly to UpdateAvailable on Cancelled status event`() {
        val downloader = FakeDownloader()
        val installer = FakeInstaller(InstallOutcome.Launched)
        val updater = updater(downloader, installer)

        compose.setContent {
            CompanionTheme(darkTheme = false) {
                AppUpdateSection(
                    versionName = "0.11.30",
                    isJa = true,
                    updaterFactory = { _, _ -> updater },
                )
            }
        }

        compose.onNodeWithText("アップデートを確認").performClick()
        compose.waitUntil(5_000) { hasText("v0.11.31 が利用可能") }
        compose.onNodeWithText("アップデート").performClick()
        compose.waitUntil(5_000) { hasText("インストール画面を開きました") }

        ApkInstaller.emitStatus(InstallStatusEvent.Cancelled)
        compose.waitUntil(5_000) { hasText("v0.11.31 が利用可能") }
        compose.onNodeWithText("アップデート").assertIsDisplayed()
        assertFalse(hasText("インストーラーを開けませんでした"))
    }

    @Test
    fun `InstallFailed shows release button and re-downloads on retry when cached APK is missing`() {
        val downloader = FakeDownloader()
        val installer = FakeInstaller(InstallOutcome.Launched, InstallOutcome.Launched)
        val updater = updater(downloader, installer)

        compose.setContent {
            CompanionTheme(darkTheme = false) {
                AppUpdateSection(
                    versionName = "0.11.30",
                    isJa = true,
                    updaterFactory = { _, _ -> updater },
                )
            }
        }

        compose.onNodeWithText("アップデートを確認").performClick()
        compose.waitUntil(5_000) { hasText("v0.11.31 が利用可能") }
        compose.onNodeWithText("アップデート").performClick()
        compose.waitUntil(5_000) { hasText("インストール画面を開きました") }

        ApkInstaller.emitStatus(InstallStatusEvent.Failed("bad signature"))
        compose.waitUntil(5_000) { hasText("インストーラーを開けませんでした") }
        compose.onNodeWithText("リリースを開く").assertIsDisplayed()

        assertTrue(installer.lastFile!!.delete())
        compose.onNodeWithText("再試行").performClick()
        compose.waitUntil(5_000) { hasText("インストール画面を開きました") }

        assertEquals(2, downloader.calls)
        assertEquals(2, installer.calls)
    }

    @Test
    fun `InstallFailed retry reuses cached APK when file still exists`() {
        val downloader = FakeDownloader()
        val installer = FakeInstaller(InstallOutcome.Failed("no installer"), InstallOutcome.Launched)
        val updater = updater(downloader, installer)

        compose.setContent {
            CompanionTheme(darkTheme = false) {
                AppUpdateSection(
                    versionName = "0.11.30",
                    isJa = true,
                    updaterFactory = { _, _ -> updater },
                )
            }
        }

        compose.onNodeWithText("アップデートを確認").performClick()
        compose.waitUntil(5_000) { hasText("v0.11.31 が利用可能") }
        compose.onNodeWithText("アップデート").performClick()
        compose.waitUntil(5_000) { hasText("インストーラーを開けませんでした") }

        assertTrue(installer.lastFile!!.isFile)
        compose.onNodeWithText("再試行").performClick()
        compose.waitUntil(5_000) { hasText("インストール画面を開きました") }

        assertEquals(1, downloader.calls)
        assertEquals(2, installer.calls)
    }

    @Test
    fun `fast status event emitted during install launch is captured via replay`() {
        val downloader = FakeDownloader()
        val installer = FakeInstaller(InstallOutcome.Launched).apply {
            onInstall = {
                ApkInstaller.emitStatus(InstallStatusEvent.Failed("fast failure"))
            }
        }
        val updater = updater(downloader, installer)

        compose.setContent {
            CompanionTheme(darkTheme = false) {
                AppUpdateSection(
                    versionName = "0.11.30",
                    isJa = true,
                    updaterFactory = { _, _ -> updater },
                )
            }
        }

        compose.onNodeWithText("アップデートを確認").performClick()
        compose.waitUntil(5_000) { hasText("v0.11.31 が利用可能") }
        compose.onNodeWithText("アップデート").performClick()
        compose.waitUntil(5_000) { hasText("インストーラーを開けませんでした") }

        assertFalse(hasText("インストール画面を開きました"))
    }

    @Test
    fun `settings about section shows the update button without touching the network on mount`() {
        val scene = WiringScene(
            connection = Connection(id = "c1", name = "Mac", host = "127.0.0.1", port = 8810),
            language = AppLanguage.EN,
        )
        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides scene.environment) {
                CompanionTheme(darkTheme = false) {
                    SettingsScreen(onBack = {})
                }
            }
        }
        compose.waitForIdle()

        // The About section sits below the fold; finding the button proves the
        // section rendered it, and no tap means no check was launched.
        assertTrue(
            compose.onAllNodesWithText("Check for updates").fetchSemanticsNodes().isNotEmpty(),
            "the About section must offer Check for updates",
        )
        assertEquals(0, scene.streamStarts.get())
    }

    @Test
    fun `openReleasePage opens only trusted GitHub HTTPS urls`() {
        val app = RuntimeEnvironment.getApplication()

        assertTrue(openReleasePage(app, ReleaseFixtures.HTML_URL))
        val first = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, first.action)
        assertEquals(ReleaseFixtures.HTML_URL, first.dataString)

        assertTrue(openReleasePage(app, "https://www.github.com/Terry-Blossom/OpenMausBot-Android/releases"))
        val second = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, second.action)
        assertEquals("https://www.github.com/Terry-Blossom/OpenMausBot-Android/releases", second.dataString)

        val rejected = listOf(
            "",
            "http://github.com/Terry-Blossom/OpenMausBot-Android/releases",
            "javascript:alert(1)",
            "https://evil.example/releases",
            "https://api.github.com/repos/Terry-Blossom/OpenMausBot-Android/releases/latest",
            "https://user:pass@github.com/Terry-Blossom/OpenMausBot-Android/releases",
            "https://github.com:8443/Terry-Blossom/OpenMausBot-Android/releases",
        )
        for (url in rejected) {
            assertFalse(openReleasePage(app, url), "expected rejected: $url")
            assertNull(shadowOf(app).peekNextStartedActivity(), "must not start activity for: $url")
        }
    }
}
