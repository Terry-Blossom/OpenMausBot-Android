package com.openmausbot.companion.update

import android.Manifest
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.provider.Settings
import com.openmausbot.companion.R
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

/**
 * The Android half of the installer, through Robolectric's real PackageManager,
 * FileProvider and started-activity recording:
 *
 * - without the "install unknown apps" grant the outcome is
 *   [InstallOutcome.PermissionRequired] and the intent is
 *   `ACTION_MANAGE_UNKNOWN_APP_SOURCES` for this package;
 * - with the grant the outcome is [InstallOutcome.Launched] and the intent is
 *   an `ACTION_VIEW` for the FileProvider `content://` URI with a read grant;
 * - missing files and platform exceptions become [InstallOutcome.Failed].
 *
 * What this cannot prove is that the device's package installer accepts the URI
 * and actually replaces the app; that needs a device run.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ApkInstallerTest {

    private val app get() = RuntimeEnvironment.getApplication()

    private fun apkFile(): File {
        val directory = File(app.filesDir, AppUpdater.UPDATE_DIRECTORY)
        directory.mkdirs()
        return File(directory, ReleaseFixtures.APK_NAME).apply { writeBytes(byteArrayOf(1, 2, 3)) }
    }

    @Test
    fun `without the unknown sources grant it opens the system settings page for this package`() {
        val installer = ApkInstaller(
            app,
            canInstallPackages = { false },
            verifyApk = { null },
        )

        val outcome = installer.install(apkFile())

        assertEquals(InstallOutcome.PermissionRequired, outcome)
        val intent = shadowOf(app).nextStartedActivity
        assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, intent.action)
        assertEquals("package:${app.packageName}", intent.dataString)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test
    fun `the update file provider paths expose only the updates directory`() {
        val parser = app.resources.getXml(R.xml.update_file_paths)
        var name: String? = null
        var path: String? = null
        var startTags = 0
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                startTags += 1
                if (parser.name == "files-path") {
                    name = parser.getAttributeValue(null, "name")
                    path = parser.getAttributeValue(null, "path")
                }
            }
            event = parser.next()
        }
        assertEquals("updates", name)
        assertEquals("${AppUpdater.UPDATE_DIRECTORY}/", path)
        assertEquals(2, startTags, "only <paths> and the one <files-path> root may be declared")
    }

    @Test
    fun `the manifest registers the updates FileProvider and the install permission`() {
        val provider = app.packageManager.resolveContentProvider(
            "${app.packageName}.updates",
            PackageManager.GET_META_DATA,
        )
        assertNotNull(provider, "the ${'$'}{applicationId}.updates FileProvider must be in the merged manifest")
        assertEquals("androidx.core.content.FileProvider", provider.name)
        assertTrue(provider.grantUriPermissions)
        assertTrue(!provider.exported)

        val packageInfo = app.packageManager.getPackageInfo(
            app.packageName,
            PackageManager.GET_PERMISSIONS,
        )
        val requested = packageInfo.requestedPermissions?.toList().orEmpty()
        assertTrue(
            requested.contains(Manifest.permission.REQUEST_INSTALL_PACKAGES),
            "REQUEST_INSTALL_PACKAGES must be declared; requested=$requested",
        )
    }

    @Test
    fun `with the grant it opens the installer for the FileProvider uri with a read grant`() {
        // FileProvider itself is standard AndroidX code; what this pins is that
        // ApkInstaller hands the installer its content:// URI with the right MIME
        // type, both flags, and no implicit grant to anything else. The URI is
        // injected because Robolectric's temporary filesDir on Windows is not
        // comparable by canonical path inside AndroidX's FileProvider.
        val uri = Uri.parse("content://${app.packageName}.updates/updates/${ReleaseFixtures.APK_NAME}")
        val installer = ApkInstaller(
            app,
            canInstallPackages = { true },
            uriFor = { uri },
            verifyApk = { null },
        )
        val apk = apkFile()

        val outcome = installer.install(apk)

        assertEquals(InstallOutcome.Launched, outcome)
        val intent = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(ApkInstaller.APK_MIME_TYPE, intent.type)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertEquals(uri, intent.data)
        assertEquals("content", intent.data?.scheme)
        assertEquals("${app.packageName}.updates", intent.data?.authority)
    }

    @Test
    fun `a missing apk fails before any permission or installer intent`() {
        var askedPermission = false
        val installer = ApkInstaller(
            app,
            canInstallPackages = {
                askedPermission = true
                true
            },
        )
        val missing = File(app.filesDir, "${AppUpdater.UPDATE_DIRECTORY}/does-not-exist.apk")

        val outcome = installer.install(missing)

        assertIs<InstallOutcome.Failed>(outcome)
        assertTrue(!askedPermission)
        assertNull(shadowOf(app).peekNextStartedActivity())
    }

    @Test
    fun `a missing settings activity becomes a Failed outcome instead of a crash`() {
        val installer = ApkInstaller(
            app,
            canInstallPackages = { false },
            openUnknownSourcesSettings = { throw IllegalStateException("no settings activity") },
            verifyApk = { null },
        )

        val outcome = installer.install(apkFile())

        val failure = assertIs<InstallOutcome.Failed>(outcome)
        assertTrue(failure.message.contains("no settings activity"), failure.message)
        assertNull(shadowOf(app).peekNextStartedActivity())
    }

    @Test
    fun `a missing package installer becomes a Failed outcome instead of a crash`() {
        val installer = ApkInstaller(
            app,
            canInstallPackages = { true },
            launchInstaller = { throw IllegalStateException("no package installer") },
            uriFor = { Uri.parse("content://${app.packageName}.updates/updates/${ReleaseFixtures.APK_NAME}") },
            verifyApk = { null },
        )

        val outcome = installer.install(apkFile())

        val failure = assertIs<InstallOutcome.Failed>(outcome)
        assertTrue(failure.message.contains("no package installer"), failure.message)
        assertNull(shadowOf(app).peekNextStartedActivity())
    }

    @Test
    fun `default verification rejects a corrupt archive and deletes it`() {
        val apk = apkFile()
        val installer = ApkInstaller(app, canInstallPackages = { true })

        val outcome = installer.install(apk)

        assertIs<InstallOutcome.Failed>(outcome)
        assertFalse(apk.exists())
        assertNull(shadowOf(app).peekNextStartedActivity())
    }

    @Test
    fun `a failed verification deletes the apk before checking permission or launching`() {
        val apk = apkFile()
        var askedPermission = false
        val installer = ApkInstaller(
            app,
            canInstallPackages = {
                askedPermission = true
                true
            },
            verifyApk = { "The downloaded update signature does not match this app." },
        )

        val outcome = installer.install(apk)

        val failure = assertIs<InstallOutcome.Failed>(outcome)
        assertTrue(failure.message.contains("signature"))
        assertFalse(apk.exists())
        assertFalse(askedPermission)
        assertNull(shadowOf(app).peekNextStartedActivity())
    }

    @Test
    fun `verifyPackageInfo checks package name and signing certificate digests`() {
        val pkg = app.packageName
        val certA = byteArrayOf(10, 20, 30, 40)
        val certB = byteArrayOf(50, 60, 70, 80)

        @Suppress("DEPRECATION")
        val matchingInstalled = PackageInfo().apply {
            packageName = pkg
            signatures = arrayOf(Signature(certA))
        }
        @Suppress("DEPRECATION")
        val matchingArchive = PackageInfo().apply {
            packageName = pkg
            signatures = arrayOf(Signature(certA))
        }
        @Suppress("DEPRECATION")
        val wrongPkgArchive = PackageInfo().apply {
            packageName = "com.evil.impostor"
            signatures = arrayOf(Signature(certA))
        }
        @Suppress("DEPRECATION")
        val wrongCertArchive = PackageInfo().apply {
            packageName = pkg
            signatures = arrayOf(Signature(certB))
        }

        assertNull(ApkInstaller.verifyPackageInfo(pkg, matchingArchive, matchingInstalled, sdkInt = 27))
        assertEquals(
            setOf(Checksum.sha256Hex(certA)),
            ApkInstaller.signingCertificateDigests(matchingArchive, sdkInt = 27),
        )
        assertTrue(ApkInstaller.signingCertificateDigests(PackageInfo(), sdkInt = 34).isEmpty())
        assertTrue(ApkInstaller.verifyPackageInfo(pkg, null, matchingInstalled, sdkInt = 27)!!.contains("verified"))
        assertTrue(ApkInstaller.verifyPackageInfo(pkg, wrongPkgArchive, matchingInstalled, sdkInt = 27)!!.contains("package name"))
        assertTrue(ApkInstaller.verifyPackageInfo(pkg, wrongCertArchive, matchingInstalled, sdkInt = 27)!!.contains("signature"))
        assertTrue(ApkInstaller.verifyPackageInfo(pkg, matchingArchive, null, sdkInt = 27)!!.contains("certificate"))
    }
}
