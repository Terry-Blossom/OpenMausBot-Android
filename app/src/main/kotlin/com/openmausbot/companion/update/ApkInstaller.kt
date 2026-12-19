package com.openmausbot.companion.update

import android.content.Context
import android.content.Intent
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
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    },
    private val launchInstaller: (Uri) -> Unit = { uri ->
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, APK_MIME_TYPE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    },
    private val uriFor: (File) -> Uri = { file ->
        FileProvider.getUriForFile(context, authority, file)
    },
) : UpdateInstaller {

    override fun install(apkFile: File): InstallOutcome {
        if (!apkFile.isFile) {
            return InstallOutcome.Failed("The downloaded update file is missing.")
        }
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

    companion object {
        const val APK_MIME_TYPE = "application/vnd.android.package-archive"
    }
}
