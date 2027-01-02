package com.openmausbot.companion.update

import android.annotation.SuppressLint
import android.app.Activity
import android.app.PendingIntent
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.lang.ref.WeakReference
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Terminal or actionable feedback reported asynchronously by [PackageInstaller]. */
sealed interface InstallStatusEvent {
    data object Success : InstallStatusEvent
    data object Cancelled : InstallStatusEvent
    data class Failed(val message: String) : InstallStatusEvent
}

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
    private val launchSessionInstaller: ((File) -> Unit)? = null,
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
        if (launchSessionInstaller != null) {
            try {
                launchSessionInstaller(apkFile)
                return InstallOutcome.Launched
            } catch (_: Exception) {
                // Fall back to ACTION_VIEW + FileProvider below.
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
        const val ACTION_INSTALL_STATUS = "com.openmausbot.companion.update.ACTION_INSTALL_STATUS"

        private val activityLock = Any()
        private var foregroundActivityRef: WeakReference<Activity>? = null

        private val sessionLock = Any()
        private var lastSessionId: Int? = null

        private val _statusEvents = MutableSharedFlow<InstallStatusEvent>(
            replay = 1,
            extraBufferCapacity = 4,
        )
        val statusEvents: SharedFlow<InstallStatusEvent> = _statusEvents.asSharedFlow()

        /** Creates the production installer that uses `PackageInstaller.Session` with an `ACTION_VIEW` fallback. */
        fun create(context: Context): ApkInstaller {
            val appContext = context.applicationContext ?: context
            return ApkInstaller(
                context = appContext,
                launchInstaller = { uri ->
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, APK_MIME_TYPE)
                        clipData = ClipData.newRawUri(null, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    val active = foregroundActivity()
                    if (active != null) {
                        active.startActivity(intent)
                    } else {
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        appContext.startActivity(intent)
                    }
                },
                launchSessionInstaller = { apkFile ->
                    installWithPackageInstallerSession(appContext, apkFile)
                },
            )
        }

        fun setForegroundActivity(activity: Activity) {
            synchronized(activityLock) {
                foregroundActivityRef = WeakReference(activity)
            }
        }

        fun clearForegroundActivity(activity: Activity) {
            synchronized(activityLock) {
                if (foregroundActivityRef?.get() === activity) {
                    foregroundActivityRef = null
                }
            }
        }

        internal fun foregroundActivity(): Activity? = synchronized(activityLock) {
            foregroundActivityRef?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }
        }

        @OptIn(ExperimentalCoroutinesApi::class)
        internal fun clearStatusEvents() {
            _statusEvents.resetReplayCache()
        }

        internal fun lastSessionId(): Int? = synchronized(sessionLock) { lastSessionId }

        internal fun abandonPreviousSession(packageInstaller: PackageInstaller) {
            val previousId = synchronized(sessionLock) {
                lastSessionId.also { lastSessionId = null }
            }
            if (previousId != null) {
                runCatching { packageInstaller.abandonSession(previousId) }
            }
        }

        internal fun trackSessionId(sessionId: Int) {
            synchronized(sessionLock) {
                lastSessionId = sessionId
            }
        }

        internal fun clearSessionId(sessionId: Int? = null) {
            synchronized(sessionLock) {
                if (sessionId == null || lastSessionId == sessionId) {
                    lastSessionId = null
                }
            }
        }

        internal fun emitStatus(event: InstallStatusEvent, sessionId: Int? = null) {
            clearSessionId(sessionId)
            _statusEvents.tryEmit(event)
        }

        /**
         * Launches the confirmation intent supplied by `STATUS_PENDING_USER_ACTION`.
         * Prefers the live foreground Activity so Android 14+/OEM restrictions do
         * not drop background activity starts, falling back to [context] with
         * `FLAG_ACTIVITY_NEW_TASK`. Returns an error message when both fail.
         */
        internal fun launchConfirmationIntent(context: Context, confirmIntent: Intent): String? {
            val active = foregroundActivity()
            if (active != null) {
                try {
                    active.startActivity(Intent(confirmIntent))
                    return null
                } catch (_: Exception) {
                    // Retry via context with NEW_TASK below.
                }
            }
            return try {
                val fallback = Intent(confirmIntent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(fallback)
                null
            } catch (error: Exception) {
                "Could not open installer confirmation: " +
                    (error.message ?: error::class.simpleName)
            }
        }

        internal fun installWithPackageInstallerSession(context: Context, apkFile: File) {
            val packageInstaller = context.packageManager.packageInstaller
            abandonPreviousSession(packageInstaller)
            val params = PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL,
            ).apply {
                setAppPackageName(context.packageName)
                val length = apkFile.length()
                if (length > 0L) setSize(length)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
                }
            }
            val sessionId = packageInstaller.createSession(params)
            trackSessionId(sessionId)
            var committed = false
            try {
                packageInstaller.openSession(sessionId).use { session ->
                    val sizeBytes = apkFile.length().takeIf { it > 0L } ?: -1L
                    apkFile.inputStream().use { input ->
                        session.openWrite("base.apk", 0L, sizeBytes).use { output ->
                            input.copyTo(output)
                            session.fsync(output)
                        }
                    }
                    val statusIntent = Intent(context, ApkInstallStatusReceiver::class.java).apply {
                        setPackage(context.packageName)
                        action = ACTION_INSTALL_STATUS
                    }
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            PendingIntent.FLAG_MUTABLE
                        } else {
                            0
                        }
                    val pendingIntent = PendingIntent.getBroadcast(context, sessionId, statusIntent, flags)
                    session.commit(pendingIntent.intentSender)
                    committed = true
                }
            } finally {
                if (!committed) {
                    runCatching { packageInstaller.abandonSession(sessionId) }
                    clearSessionId(sessionId)
                }
            }
        }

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

        // The API 28 calls below sit behind the sdkInt guard; lint only tracks
        // Build.VERSION.SDK_INT, so the guarded branch is suppressed here.
        @SuppressLint("NewApi")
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
