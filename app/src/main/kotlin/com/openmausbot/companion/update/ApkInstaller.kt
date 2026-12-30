package com.openmausbot.companion.update

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File

/** What happened when the updater tried to hand a downloaded APK to the installer. */
sealed interface InstallOutcome {
    /** The package installer screen was opened. */
    data object Launched : InstallOutcome

    /**
     * This app is not yet allowed to install unknown apps. The system page for
     * that grant was opened; once the person returns, [UpdateInstaller.install]
     * can be called again (the downloaded APK is still on disk).
     */
    data object PermissionRequired : InstallOutcome

    data class Failed(val message: String) : InstallOutcome
}

/** The seam AppUpdater installs through. */
interface UpdateInstaller {
    fun install(apkFile: File): InstallOutcome
}

/**
 * Opens Android's package installer for an APK held in `filesDir/updates`.
 *
 * Two gates stand in the way, both handled here:
 *
 * 1. **Unknown sources.** On API 26+ installing an APK needs the user's
 *    `REQUEST_INSTALL_PACKAGES` grant (`canRequestPackageInstalls()`). Without
 *    it, an `ACTION_VIEW` intent would silently fail to install, so the app
 *    opens `ACTION_MANAGE_UNKNOWN_APP_SOURCES` for its own package instead and
 *    reports [InstallOutcome.PermissionRequired] so the screen can say
 *    「インストールを許可してください」.
 * 2. **File access.** The installer is a different app and cannot read the
 *    app's private `filesDir`. The APK is shared through the
 *    `${applicationId}.updates` FileProvider with a one-shot read grant.
 *
 * Every platform call is wrapped in try/catch: an OEM ROM without the settings
 * activity or without a package installer becomes [InstallOutcome.Failed] with
 * a message the screen can show, never a crash.
 */
class ApkInstaller(
    private val context: Context,
    private val authority: String = "${context.packageName}.updates",
    private val canInstallPackages: () -> Boolean = {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            context.packageManager.canRequestPackageInstalls()
    },
    private val openUnknownSourcesSettings: () -> Unit = {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).apply {
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    },
    private val launchInstaller: (Uri) -> Unit = { uri ->
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, APK_MIME_TYPE)
            clipData = ClipData.newRawUri(null, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    },
    private val uriFor: (File) -> Uri = { file ->
        FileProvider.getUriForFile(context, authority, file)
    },
    private val verifyApk: (File) -> String? = { file ->
        verifyApkSignature(context, file)
    },
) : UpdateInstaller {

    fun canInstall(): Boolean = canInstallPackages()

    internal fun verify(apkFile: File): String? {
        if (!apkFile.isFile) {
            return "The downloaded update file is missing."
        }
        val verificationError = try {
            verifyApk(apkFile)
        } catch (error: Exception) {
            "Could not verify the downloaded update: ${error.message ?: error::class.simpleName}"
        }
        if (verificationError != null) {
            runCatching { apkFile.delete() }
            return verificationError
        }
        return null
    }

    internal fun launch(apkFile: File): InstallOutcome {
        if (!canInstallPackages()) {
            return try {
                openUnknownSourcesSettings()
                InstallOutcome.PermissionRequired
            } catch (error: Exception) {
                InstallOutcome.Failed(
                    "Could not open the install permission settings: " +
                        (error.message ?: error::class.simpleName),
                )
            }
        }
        return try {
            launchInstaller(uriFor(apkFile))
            InstallOutcome.Launched
        } catch (error: Exception) {
            InstallOutcome.Failed(
                "Could not open the package installer: " +
                    (error.message ?: error::class.simpleName),
            )
        }
    }

    override fun install(apkFile: File): InstallOutcome {
        val verificationError = verify(apkFile)
        if (verificationError != null) {
            return InstallOutcome.Failed(verificationError)
        }
        return launch(apkFile)
    }

    companion object {
        const val APK_MIME_TYPE = "application/vnd.android.package-archive"

        /**
         * Verifies that [apkFile] belongs to this app's package name and matches
         * the installed app's signing certificate SHA-256 digests. Returns null
         * when verified, or a safe failure message otherwise.
         */
        internal fun verifyApkSignature(context: Context, apkFile: File): String? {
            val expectedPackage = context.packageName
            if (expectedPackage.isBlank()) {
                return "Could not determine the installed package name."
            }
            val pm = context.packageManager
            val archiveInfo = getPackageArchiveInfoCompat(pm, apkFile.absolutePath)
            val installedInfo = runCatching { getInstalledPackageInfoCompat(pm, expectedPackage) }
                .getOrNull()
            return verifyPackageInfo(expectedPackage, archiveInfo, installedInfo)
        }

        internal fun verifyPackageInfo(
            expectedPackage: String,
            archiveInfo: PackageInfo?,
            installedInfo: PackageInfo?,
            sdkInt: Int = Build.VERSION.SDK_INT,
        ): String? {
            if (expectedPackage.isBlank()) {
                return "Could not determine the installed package name."
            }
            if (archiveInfo == null) {
                return "The downloaded update package could not be verified."
            }
            if (archiveInfo.packageName != expectedPackage) {
                return "The downloaded update does not match this app's package name."
            }
            if (installedInfo == null) {
                return "Could not read this app's signing certificate."
            }
            val archiveSigners = signingCertificateDigests(archiveInfo, sdkInt)
            val installedSigners = signingCertificateDigests(installedInfo, sdkInt)
            if (archiveSigners.isEmpty() || installedSigners.isEmpty() || archiveSigners != installedSigners) {
                return "The downloaded update signature does not match this app."
            }
            return null
        }

        internal fun signingCertificateDigests(
            packageInfo: PackageInfo,
            sdkInt: Int = Build.VERSION.SDK_INT,
        ): Set<String> {
            val rawSignatures = if (sdkInt >= Build.VERSION_CODES.P) {
                val info = packageInfo.signingInfo ?: return emptySet()
                val signers = info.apkContentsSigners ?: emptyArray()
                val history = info.signingCertificateHistory ?: emptyArray()
                if (signers.isNotEmpty()) signers else history
            } else {
                @Suppress("DEPRECATION")
                packageInfo.signatures
            } ?: return emptySet()
            return rawSignatures
                .map { signature -> Checksum.sha256Hex(signature.toByteArray()) }
                .toSet()
        }

        private fun signingFlag(): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }

        private fun getPackageArchiveInfoCompat(pm: PackageManager, path: String): PackageInfo? {
            val flag = signingFlag()
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(path, PackageManager.PackageInfoFlags.of(flag.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(path, flag)
            }
        }

        private fun getInstalledPackageInfoCompat(pm: PackageManager, packageName: String): PackageInfo {
            val flag = signingFlag()
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flag.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, flag)
            }
        }
    }
}
