package com.openmausbot.companion.ui

import com.openmausbot.companion.update.ReleaseFixtures
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * State → wording, pinned in both languages. The composable draws only what
 * [UpdateUiPolicy.copy] returns, so these assertions are the whole update UI's
 * copy contract: idle has a check button, checking says 確認中…, up to date names
 * the installed version, an available update has its Update button and release
 * link, the permission step says インストールを許可してください, and every error
 * has 再試行 (or the English equivalent).
 */
class UpdateUiPolicyTest {

    private val release = ReleaseFixtures.release()

    @Test
    fun `idle shows only the check-for-updates button`() {
        for ((isJa, label) in listOf(true to "アップデートを確認", false to "Check for updates")) {
            val copy = UpdateUiPolicy.copy(UpdateUiState.Idle, isJa)
            assertNull(copy.status)
            assertNull(copy.detail)
            assertEquals(label, copy.primaryLabel)
            assertEquals(UpdateAction.CHECK, copy.primaryAction)
            assertNull(copy.secondaryLabel)
            assertFalse(copy.showSpinner)
            assertFalse(copy.isError)
        }
        assertEquals("アップデートを確認", UpdateUiPolicy.checkForUpdates(true))
        assertEquals("Check for updates", UpdateUiPolicy.checkForUpdates(false))
    }

    @Test
    fun `checking says so with a spinner and disables actions`() {
        val ja = UpdateUiPolicy.copy(UpdateUiState.Checking, true)
        assertEquals("確認中…", ja.status)
        assertTrue(ja.showSpinner)
        assertNull(ja.primaryLabel)
        assertNull(ja.secondaryLabel)

        val en = UpdateUiPolicy.copy(UpdateUiState.Checking, false)
        assertEquals("Checking for updates…", en.status)
        assertTrue(en.showSpinner)
        assertNull(en.primaryLabel)
    }

    @Test
    fun `up to date names the installed version and offers to check again`() {
        val state = UpdateUiState.UpToDate("0.11.30")
        val ja = UpdateUiPolicy.copy(state, true)
        assertEquals("最新です (v0.11.30)", ja.status)
        assertEquals("アップデートを確認", ja.primaryLabel)
        assertEquals(UpdateAction.CHECK, ja.primaryAction)
        assertFalse(ja.isError)

        val en = UpdateUiPolicy.copy(state, false)
        assertEquals("Up to date (v0.11.30)", en.status)
        assertEquals("Check for updates", en.primaryLabel)
    }

    @Test
    fun `an available update offers the update button and the release link`() {
        val state = UpdateUiState.UpdateAvailable("0.11.30", release)

        val ja = UpdateUiPolicy.copy(state, true)
        assertEquals("v0.11.31 が利用可能", ja.status)
        assertEquals("現在のバージョン: v0.11.30", ja.detail)
        assertEquals("アップデート", ja.primaryLabel)
        assertEquals(UpdateAction.UPDATE, ja.primaryAction)
        assertEquals("リリースを開く", ja.secondaryLabel)
        assertEquals(UpdateAction.OPEN_RELEASE, ja.secondaryAction)
        assertFalse(ja.isError)

        val en = UpdateUiPolicy.copy(state, false)
        assertEquals("v0.11.31 is available", en.status)
        assertEquals("Installed: v0.11.30", en.detail)
        assertEquals("Update", en.primaryLabel)
        assertEquals(UpdateAction.UPDATE, en.primaryAction)
        assertEquals("Open release", en.secondaryLabel)
        assertEquals(UpdateAction.OPEN_RELEASE, en.secondaryAction)
    }

    @Test
    fun `no release link is offered when the release has no html url`() {
        val noLink = ReleaseFixtures.release(htmlUrl = "")
        for (state in listOf(
            UpdateUiState.UpdateAvailable("0.11.30", noLink),
            UpdateUiState.DownloadFailed(noLink, "io"),
            UpdateUiState.InstallFailed(noLink, "io"),
        )) {
            for (isJa in listOf(true, false)) {
                val copy = UpdateUiPolicy.copy(state, isJa)
                assertNull(copy.secondaryLabel)
                assertNull(copy.secondaryAction)
            }
        }
    }

    @Test
    fun `downloading shows percent text and a progress bar once the size is known`() {
        val state = UpdateUiState.Downloading(release, 0.42f)
        val ja = UpdateUiPolicy.copy(state, true)
        assertEquals("ダウンロード中… 42%", ja.status)
        assertEquals(0.42f, ja.progress)
        assertFalse(ja.showSpinner)
        assertNull(ja.primaryLabel)
        assertNull(ja.secondaryLabel)

        val en = UpdateUiPolicy.copy(state, false)
        assertEquals("Downloading… 42%", en.status)
        assertEquals(0.42f, en.progress)

        assertEquals("ダウンロード中… 100%", UpdateUiPolicy.copy(UpdateUiState.Downloading(release, 1.8f), true).status)
        assertEquals("Downloading… 0%", UpdateUiPolicy.copy(UpdateUiState.Downloading(release, -0.2f), false).status)
    }

    @Test
    fun `downloading without a known size shows an indeterminate spinner`() {
        val state = UpdateUiState.Downloading(release, null)
        val ja = UpdateUiPolicy.copy(state, true)
        assertEquals("ダウンロード中…", ja.status)
        assertTrue(ja.showSpinner)
        assertNull(ja.progress)
        val en = UpdateUiPolicy.copy(state, false)
        assertEquals("Downloading…", en.status)
        assertTrue(en.showSpinner)
    }

    @Test
    fun `the permission step tells the person to allow installs and continue`() {
        val state = UpdateUiState.PermissionRequired(release)

        val ja = UpdateUiPolicy.copy(state, true)
        assertEquals("インストールを許可してください", ja.status)
        assertNotNull(ja.detail)
        assertTrue(ja.detail!!.contains("この提供元のアプリを許可"), ja.detail)
        assertEquals("インストールを続ける", ja.primaryLabel)
        assertEquals(UpdateAction.INSTALL, ja.primaryAction)
        assertNull(ja.secondaryLabel)
        assertFalse(ja.isError)

        val en = UpdateUiPolicy.copy(state, false)
        assertEquals("Allow installs from OpenMausBot", en.status)
        assertEquals("Continue installing", en.primaryLabel)
        assertEquals(UpdateAction.INSTALL, en.primaryAction)
    }

    @Test
    fun `a launched installer is confirmed to the person`() {
        val state = UpdateUiState.InstallLaunched(release)

        val ja = UpdateUiPolicy.copy(state, true)
        assertEquals("インストール画面を開きました", ja.status)
        assertEquals("インストーラーをもう一度開く", ja.primaryLabel)
        assertEquals(UpdateAction.INSTALL, ja.primaryAction)
        assertEquals("リリースを開く", ja.secondaryLabel)
        assertEquals(UpdateAction.OPEN_RELEASE, ja.secondaryAction)
        assertFalse(ja.isError)

        val en = UpdateUiPolicy.copy(state, false)
        assertEquals("Opened the installer", en.status)
        assertEquals("Open installer again", en.primaryLabel)
        assertEquals(UpdateAction.INSTALL, en.primaryAction)
        assertEquals("Open release", en.secondaryLabel)
        assertEquals(UpdateAction.OPEN_RELEASE, en.secondaryAction)
        assertFalse(en.isError)
    }

    @Test
    fun `a failed check says it could not check and offers retry`() {
        val state = UpdateUiState.CheckFailed("GitHub returned HTTP 404.")

        val ja = UpdateUiPolicy.copy(state, true)
        assertEquals("確認できませんでした", ja.status)
        assertEquals("再試行", ja.primaryLabel)
        assertEquals(UpdateAction.CHECK, ja.primaryAction)
        assertTrue(ja.isError)
        assertNull(ja.secondaryLabel)

        val en = UpdateUiPolicy.copy(state, false)
        assertEquals("Couldn't check for updates", en.status)
        assertEquals("Retry", en.primaryLabel)
        assertEquals(UpdateAction.CHECK, en.primaryAction)
        assertTrue(en.isError)
    }

    @Test
    fun `a failed download offers retry-download, surfaces reason, and links the release`() {
        val state = UpdateUiState.DownloadFailed(release, "offline")

        val ja = UpdateUiPolicy.copy(state, true)
        assertEquals("ダウンロードに失敗しました", ja.status)
        assertNotNull(ja.detail)
        assertTrue(ja.detail!!.contains("offline"), ja.detail)
        assertEquals("再試行", ja.primaryLabel)
        assertEquals(UpdateAction.UPDATE, ja.primaryAction)
        assertEquals("リリースを開く", ja.secondaryLabel)
        assertEquals(UpdateAction.OPEN_RELEASE, ja.secondaryAction)
        assertTrue(ja.isError)

        val en = UpdateUiPolicy.copy(state, false)
        assertEquals("Download failed", en.status)
        assertNotNull(en.detail)
        assertTrue(en.detail!!.contains("offline"), en.detail)
        assertEquals("Retry", en.primaryLabel)
        assertEquals(UpdateAction.UPDATE, en.primaryAction)
        assertEquals("Open release", en.secondaryLabel)

        val noReason = UpdateUiPolicy.copy(UpdateUiState.DownloadFailed(release, "  "), false)
        assertFalse(noReason.detail!!.contains("("), noReason.detail)
    }

    @Test
    fun `a failed installer launch offers retry-install, release link, and surfaces error detail`() {
        val state = UpdateUiState.InstallFailed(release, "no installer")

        val ja = UpdateUiPolicy.copy(state, true)
        assertEquals("インストーラーを開けませんでした", ja.status)
        assertNotNull(ja.detail)
        assertTrue(ja.detail!!.contains("no installer"), ja.detail)
        assertEquals("再試行", ja.primaryLabel)
        assertEquals(UpdateAction.INSTALL, ja.primaryAction)
        assertEquals("リリースを開く", ja.secondaryLabel)
        assertEquals(UpdateAction.OPEN_RELEASE, ja.secondaryAction)
        assertTrue(ja.isError)

        val en = UpdateUiPolicy.copy(state, false)
        assertEquals("Couldn't open the installer", en.status)
        assertNotNull(en.detail)
        assertTrue(en.detail!!.contains("no installer"), en.detail)
        assertEquals("Retry", en.primaryLabel)
        assertEquals(UpdateAction.INSTALL, en.primaryAction)
        assertEquals("Open release", en.secondaryLabel)
        assertEquals(UpdateAction.OPEN_RELEASE, en.secondaryAction)
        assertTrue(en.isError)
    }

    @Test
    fun `every state shows something and carries at most one primary action`() {
        val states = listOf(
            UpdateUiState.Idle,
            UpdateUiState.Checking,
            UpdateUiState.UpToDate("0.11.30"),
            UpdateUiState.UpdateAvailable("0.11.30", release),
            UpdateUiState.Downloading(release, 0.5f),
            UpdateUiState.Downloading(release, null),
            UpdateUiState.PermissionRequired(release),
            UpdateUiState.InstallLaunched(release),
            UpdateUiState.CheckFailed("x"),
            UpdateUiState.DownloadFailed(release, "x"),
            UpdateUiState.InstallFailed(release, "x"),
        )
        for (state in states) {
            for (isJa in listOf(true, false)) {
                val copy = UpdateUiPolicy.copy(state, isJa)
                val hasSomething = !copy.status.isNullOrBlank() || !copy.primaryLabel.isNullOrBlank()
                assertTrue(hasSomething, "$state ($isJa) has nothing to show")
                assertEquals(copy.primaryLabel != null, copy.primaryAction != null, "$state ($isJa)")
                assertEquals(copy.secondaryLabel != null, copy.secondaryAction != null, "$state ($isJa)")
                assertTrue(copy.status == null || copy.status.isNotBlank())
                assertTrue(copy.detail == null || copy.detail.isNotBlank())
            }
        }
    }
}
