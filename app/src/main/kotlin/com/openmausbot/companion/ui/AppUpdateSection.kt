package com.openmausbot.companion.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.openmausbot.companion.update.ApkInstaller
import com.openmausbot.companion.update.AppRelease
import com.openmausbot.companion.update.AppUpdater
import com.openmausbot.companion.update.DownloadOutcome
import com.openmausbot.companion.update.GitHubReleaseApi
import com.openmausbot.companion.update.InstallOutcome
import com.openmausbot.companion.update.InstallStatusEvent
import com.openmausbot.companion.update.UpdateCheckResult
import com.openmausbot.companion.update.UpdateInstaller
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What the update control inside "About this app" is showing right now.
 *
 * Modelled as data so every visual state can be rendered from a plain value and
 * its wording pinned by a JVM test ([UpdateUiPolicy]); the stateful
 * [AppUpdateSection] only translates [AppUpdater] outcomes into these values.
 */
internal sealed interface UpdateUiState {
    /** Nothing checked yet: only the "check" button is shown. */
    data object Idle : UpdateUiState

    /** The GitHub lookup is in flight. */
    data object Checking : UpdateUiState

    /** The installed version is at least as new as the latest release. */
    data class UpToDate(val current: String) : UpdateUiState

    /** A newer release is published and has an APK to install. */
    data class UpdateAvailable(val current: String, val release: AppRelease) : UpdateUiState

    /** Resolving the checksum and downloading the APK; [progress] is 0..1 or null. */
    data class Downloading(val release: AppRelease, val progress: Float?) : UpdateUiState

    /** The system page granting "install unknown apps" was opened; the APK is on disk. */
    data class PermissionRequired(val release: AppRelease) : UpdateUiState

    /** The package installer screen was opened. */
    data class InstallLaunched(val release: AppRelease) : UpdateUiState

    /** The release could not be checked. */
    data class CheckFailed(val message: String?) : UpdateUiState

    /** The download or its checksum verification failed. */
    data class DownloadFailed(val release: AppRelease, val message: String?) : UpdateUiState

    /** The installer could not be opened. */
    data class InstallFailed(val release: AppRelease, val message: String?) : UpdateUiState
}

/** The things the user can tap in the update control. */
internal enum class UpdateAction { CHECK, UPDATE, INSTALL, OPEN_RELEASE }

/**
 * The words and controls that belong to one [UpdateUiState], already localized.
 * [UpdateUiPolicy.copy] is the single mapping; the composable draws it and
 * nothing else decides what a state says.
 */
internal data class UpdateUiCopy(
    val status: String? = null,
    val detail: String? = null,
    val primaryLabel: String? = null,
    val primaryAction: UpdateAction? = null,
    val secondaryLabel: String? = null,
    val secondaryAction: UpdateAction? = null,
    val showSpinner: Boolean = false,
    val progress: Float? = null,
    val isError: Boolean = false,
)

/** State → wording/controls, in Japanese and English. */
internal object UpdateUiPolicy {
    fun checkForUpdates(isJa: Boolean): String =
        if (isJa) "アップデートを確認" else "Check for updates"

    fun copy(state: UpdateUiState, isJa: Boolean): UpdateUiCopy = when (state) {
        UpdateUiState.Idle -> UpdateUiCopy(
            primaryLabel = checkForUpdates(isJa),
            primaryAction = UpdateAction.CHECK,
        )

        UpdateUiState.Checking -> UpdateUiCopy(
            status = if (isJa) "確認中…" else "Checking for updates…",
            showSpinner = true,
        )

        is UpdateUiState.UpToDate -> UpdateUiCopy(
            status = if (isJa) "最新です (v${state.current})" else "Up to date (v${state.current})",
            primaryLabel = checkForUpdates(isJa),
            primaryAction = UpdateAction.CHECK,
        )

        is UpdateUiState.UpdateAvailable -> UpdateUiCopy(
            status = if (isJa) {
                "v${state.release.versionName} が利用可能"
            } else {
                "v${state.release.versionName} is available"
            },
            detail = if (isJa) "現在のバージョン: v${state.current}" else "Installed: v${state.current}",
            primaryLabel = if (isJa) "アップデート" else "Update",
            primaryAction = UpdateAction.UPDATE,
            secondaryLabel = releaseLinkLabel(state.release, isJa),
            secondaryAction = releaseLinkAction(state.release),
        )

        is UpdateUiState.Downloading -> {
            val percent = state.progress?.let { "${(it.coerceIn(0f, 1f) * 100).roundToInt()}%" }
            UpdateUiCopy(
                status = when {
                    isJa && percent != null -> "ダウンロード中… $percent"
                    isJa -> "ダウンロード中…"
                    percent != null -> "Downloading… $percent"
                    else -> "Downloading…"
                },
                showSpinner = state.progress == null,
                progress = state.progress,
            )
        }

        is UpdateUiState.PermissionRequired -> UpdateUiCopy(
            status = if (isJa) "インストールを許可してください" else "Allow installs from OpenMausBot",
            detail = if (isJa) {
                "設定画面で「この提供元のアプリを許可」をオンにし、戻ったら「インストールを続ける」をタップしてください。"
            } else {
                "Turn on \"Allow from this source\" in Settings, then come back and tap Continue installing."
            },
            primaryLabel = if (isJa) "インストールを続ける" else "Continue installing",
            primaryAction = UpdateAction.INSTALL,
        )

        is UpdateUiState.InstallLaunched -> UpdateUiCopy(
            status = if (isJa) "インストール画面を開きました" else "Opened the installer",
            detail = if (isJa) {
                "表示された画面でインストールを完了してください。"
            } else {
                "Finish installing from the screen that just opened."
            },
            primaryLabel = if (isJa) "インストーラーをもう一度開く" else "Open installer again",
            primaryAction = UpdateAction.INSTALL,
            secondaryLabel = releaseLinkLabel(state.release, isJa),
            secondaryAction = releaseLinkAction(state.release),
        )

        is UpdateUiState.CheckFailed -> UpdateUiCopy(
            status = if (isJa) "確認できませんでした" else "Couldn't check for updates",
            detail = if (isJa) {
                "ネットワーク接続を確認して、もう一度お試しください。"
            } else {
                "Check your connection and try again."
            },
            primaryLabel = if (isJa) "再試行" else "Retry",
            primaryAction = UpdateAction.CHECK,
            isError = true,
        )

        is UpdateUiState.DownloadFailed -> {
            val guidance = if (isJa) {
                "通信状態を確認して、もう一度お試しください。"
            } else {
                "Check your connection and try again."
            }
            val reason = state.message?.trim()?.takeIf { it.isNotBlank() }
            UpdateUiCopy(
                status = if (isJa) "ダウンロードに失敗しました" else "Download failed",
                detail = if (reason != null) "$guidance\n($reason)" else guidance,
                primaryLabel = if (isJa) "再試行" else "Retry",
                primaryAction = UpdateAction.UPDATE,
                secondaryLabel = releaseLinkLabel(state.release, isJa),
                secondaryAction = releaseLinkAction(state.release),
                isError = true,
            )
        }

        is UpdateUiState.InstallFailed -> {
            val guidance = if (isJa) {
                "端末の設定で「提供元不明のアプリ」が許可されているか確認してください。"
            } else {
                "Check that this app is allowed to install unknown apps in system settings."
            }
            val reason = state.message?.trim()?.takeIf { it.isNotBlank() }
            UpdateUiCopy(
                status = if (isJa) "インストーラーを開けませんでした" else "Couldn't open the installer",
                detail = if (reason != null) "$guidance\n($reason)" else guidance,
                primaryLabel = if (isJa) "再試行" else "Retry",
                primaryAction = UpdateAction.INSTALL,
                secondaryLabel = releaseLinkLabel(state.release, isJa),
                secondaryAction = releaseLinkAction(state.release),
                isError = true,
            )
        }
    }

    private fun releaseLinkLabel(release: AppRelease, isJa: Boolean): String? =
        if (release.htmlUrl.isBlank()) null else if (isJa) "リリースを開く" else "Open release"

    private fun releaseLinkAction(release: AppRelease): UpdateAction? =
        if (release.htmlUrl.isBlank()) null else UpdateAction.OPEN_RELEASE
}

private val defaultUpdaterFactory: (Context, String) -> AppUpdater = { context, version ->
    AppUpdater.create(context, version)
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun InstallOutcome.toUiState(release: AppRelease): UpdateUiState = when (this) {
    InstallOutcome.Launched -> UpdateUiState.InstallLaunched(release)
    InstallOutcome.PermissionRequired -> UpdateUiState.PermissionRequired(release)
    is InstallOutcome.Failed -> UpdateUiState.InstallFailed(release, message)
}

/**
 * The update control shown in Settings → About this app.
 *
 * Owns just enough state to drive one update: it checks GitHub, downloads with
 * progress, verifies the checksum, and opens the installer (or the unknown
 * sources settings page first). Work runs in [scope], which Compose cancels if
 * the screen leaves composition, and all blocking work happens on
 * [kotlinx.coroutines.Dispatchers.IO]. No network is touched until the person
 * taps "アップデートを確認".
 */
@Composable
internal fun AppUpdateSection(
    versionName: String,
    isJa: Boolean,
    modifier: Modifier = Modifier,
    updaterFactory: (Context, String) -> AppUpdater = defaultUpdaterFactory,
    installerFactory: (Context) -> UpdateInstaller = { ApkInstaller.create(it) },
) {
    val context = LocalContext.current
    val launchContext = remember(context) { context.findActivity() ?: context }
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<UpdateUiState>(UpdateUiState.Idle) }
    var installing by remember { mutableStateOf(false) }
    val useCustomUpdater = updaterFactory !== defaultUpdaterFactory
    // Built on the first tap, not on composition: merely opening Settings puts
    // this section on screen and must not construct an HTTP client or read the
    // package manager.
    val updater = remember(launchContext, versionName) {
        lazy { updaterFactory(launchContext, versionName) }
    }
    val installer = remember(launchContext) {
        lazy { installerFactory(launchContext) }
    }

    fun runInstall(release: AppRelease) {
        if (installing) return
        installing = true
        scope.launch {
            try {
                state = if (useCustomUpdater) {
                    ApkInstaller.clearStatusEvents()
                    withContext(Dispatchers.IO) { updater.value.install(release) }
                        .toUiState(release)
                } else {
                    val apk = updater.value.apkFile(release)
                    val activeInstaller = installer.value
                    val verificationError = withContext(Dispatchers.IO) {
                        if (activeInstaller is ApkInstaller) {
                            activeInstaller.verify(apk)
                        } else {
                            null
                        }
                    }
                    if (verificationError != null) {
                        UpdateUiState.InstallFailed(release, verificationError)
                    } else {
                        ApkInstaller.clearStatusEvents()
                        val outcome = withContext(Dispatchers.IO) {
                            if (activeInstaller is ApkInstaller) {
                                activeInstaller.launch(apk)
                            } else {
                                activeInstaller.install(apk)
                            }
                        }
                        outcome.toUiState(release)
                    }
                }
            } finally {
                installing = false
            }
        }
    }

    val latestRunInstall by rememberUpdatedState<(AppRelease) -> Unit> { release ->
        runInstall(release)
    }
    val launchedRelease = (state as? UpdateUiState.InstallLaunched)?.release
    LaunchedEffect(launchedRelease) {
        if (launchedRelease == null) return@LaunchedEffect
        ApkInstaller.statusEvents.collect { event ->
            val current = state
            if (current is UpdateUiState.InstallLaunched && current.release == launchedRelease) {
                when (event) {
                    is InstallStatusEvent.Failed -> {
                        state = UpdateUiState.InstallFailed(current.release, event.message)
                    }
                    InstallStatusEvent.Cancelled -> {
                        state = UpdateUiState.UpdateAvailable(versionName, current.release)
                    }
                    InstallStatusEvent.Success -> Unit
                }
            }
        }
    }
    val permissionRelease = (state as? UpdateUiState.PermissionRequired)?.release
    DisposableEffect(lifecycleOwner, permissionRelease, context) {
        if (permissionRelease == null) {
            onDispose {}
        } else {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
                        runCatching { context.packageManager.canRequestPackageInstalls() }
                            .getOrDefault(false)
                    if (allowed) {
                        latestRunInstall(permissionRelease)
                    }
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
    }

    fun runCheck() {
        if (state is UpdateUiState.Checking || state is UpdateUiState.Downloading) return
        state = UpdateUiState.Checking
        scope.launch {
            state = when (val result = updater.value.checkForUpdate()) {
                is UpdateCheckResult.UpToDate -> UpdateUiState.UpToDate(result.current)
                is UpdateCheckResult.UpdateAvailable ->
                    UpdateUiState.UpdateAvailable(result.current, result.release)
                is UpdateCheckResult.Failure -> UpdateUiState.CheckFailed(result.message)
            }
        }
    }

    fun runUpdate(release: AppRelease) {
        if (state is UpdateUiState.Downloading) return
        state = UpdateUiState.Downloading(release, null)
        scope.launch {
            val outcome = updater.value.downloadUpdate(release) { bytesRead, totalBytes ->
                val fraction = if (totalBytes > 0) {
                    (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                } else {
                    null
                }
                // Progress arrives from the downloader's IO dispatcher; hop back
                // to the composition's main-thread scope before touching state.
                scope.launch {
                    val current = state
                    if (current is UpdateUiState.Downloading && current.release == release) {
                        state = UpdateUiState.Downloading(release, fraction)
                    }
                }
            }
            when (outcome) {
                is DownloadOutcome.Success -> runInstall(release)
                is DownloadOutcome.Failure ->
                    state = UpdateUiState.DownloadFailed(release, outcome.message)
            }
        }
    }

    AppUpdateContent(
        isJa = isJa,
        state = state,
        onAction = { action ->
            when (action) {
                UpdateAction.CHECK -> runCheck()
                UpdateAction.UPDATE -> when (val current = state) {
                    is UpdateUiState.UpdateAvailable -> runUpdate(current.release)
                    is UpdateUiState.DownloadFailed -> runUpdate(current.release)
                    else -> Unit
                }
                UpdateAction.INSTALL -> when (val current = state) {
                    is UpdateUiState.PermissionRequired -> runInstall(current.release)
                    is UpdateUiState.InstallLaunched -> runInstall(current.release)
                    is UpdateUiState.InstallFailed -> {
                        val release = current.release
                        scope.launch {
                            val hasCachedApk = withContext(Dispatchers.IO) {
                                updater.value.apkFile(release).isFile
                            }
                            if (state !is UpdateUiState.InstallFailed) return@launch
                            if (hasCachedApk) {
                                runInstall(release)
                            } else {
                                runUpdate(release)
                            }
                        }
                    }
                    else -> Unit
                }
                UpdateAction.OPEN_RELEASE -> when (val current = state) {
                    is UpdateUiState.UpdateAvailable -> openReleasePage(context, current.release.htmlUrl)
                    is UpdateUiState.InstallLaunched -> openReleasePage(context, current.release.htmlUrl)
                    is UpdateUiState.DownloadFailed -> openReleasePage(context, current.release.htmlUrl)
                    is UpdateUiState.InstallFailed -> openReleasePage(context, current.release.htmlUrl)
                    else -> Unit
                }
            }
        },
        modifier = modifier,
    )
}

/** The stateless drawing of one [UpdateUiState]; kept separate so it renders from a value. */
@Composable
internal fun AppUpdateContent(
    isJa: Boolean,
    state: UpdateUiState,
    onAction: (UpdateAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val copy = UpdateUiPolicy.copy(state, isJa)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        copy.status?.let { status ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = status,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (copy.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (copy.showSpinner) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                }
            }
        }
        copy.detail?.let { detail ->
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = if (copy.isError) MaterialTheme.colorScheme.error else secondaryTint,
            )
        }
        copy.progress?.let { progress ->
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        copy.primaryLabel?.let { label ->
            copy.primaryAction?.let { action ->
                SettingsButton(text = label, onClick = { onAction(action) })
            }
        }
        copy.secondaryLabel?.let { label ->
            copy.secondaryAction?.let { action ->
                TextButton(onClick = { onAction(action) }) { Text(label) }
            }
        }
    }
}

/** Opens a trusted GitHub release [url] in the browser. Returns false if rejected or no browser exists. */
internal fun openReleasePage(context: Context, url: String): Boolean {
    val safeUrl = GitHubReleaseApi.validatedReleasePageUrl(url) ?: return false
    return runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}
