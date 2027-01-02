package com.openmausbot.companion.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openmausbot.companion.R
import com.openmausbot.companion.core.DownloadedFile
import com.openmausbot.companion.core.FilesIndex
import com.openmausbot.companion.core.TranscriptFile
import com.openmausbot.companion.core.TranscriptFileKind
import com.openmausbot.companion.storage.AppLanguage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The phone's simple Files view: the files conversations already carry, with
 * preview, a real save-to-Files download, and Android share.
 *
 * The computer exposes no general folder listing to a paired phone —
 * the `/api/sync/…` routes are the desktop's own Cloud sync route and the companion route
 * allowlist refuses it; the only file bytes a phone can fetch are the files a
 * stored message shares through `POST /api/threads/:threadId/messages/:messageId/file`.
 * So this screen lists [FilesIndex] (bot attachments/generated images and the
 * person's shared files from the conversations this phone has loaded), downloads
 * through that same authenticated route, and says plainly that folder browsing
 * is unavailable instead of inventing it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FilesScreen(
    onBack: () -> Unit,
    showBackButton: Boolean = true,
) {
    val environment = LocalCompanion.current
    val session = environment.session
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by session.state.collectAsState()
    val status by session.status.collectAsState()
    val language by environment.chatPreferences.language.collectAsState()
    val isJa = language == AppLanguage.JA
    val strings = remember(language) { AppStrings.forLanguage(language) }

    val files = remember(state.messages, state.bots, state.rooms) { FilesIndex.collect(state) }
    var refreshing by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var busyKey by remember { mutableStateOf<String?>(null) }
    var sizes by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    var preview by remember { mutableStateOf<FilePreviewItem?>(null) }
    var pendingSave by remember { mutableStateOf<PendingSave?>(null) }
    val filePreviews = remember(context) { FilePreviews(context) }
    val nowMillis = remember { System.currentTimeMillis() }

    fun refresh() {
        if (refreshing) return
        refreshing = true
        notice = null
        scope.launch {
            try {
                session.refresh()
            } finally {
                refreshing = false
            }
        }
    }

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val pending = pendingSave
        pendingSave = null
        val uri = result.data?.data
        if (pending != null && result.resultCode == Activity.RESULT_OK && uri != null) {
            scope.launch {
                val saved = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { stream ->
                            stream.write(pending.data)
                            true
                        } ?: false
                    }.getOrDefault(false)
                }
                notice = when {
                    saved && isJa -> "${pending.filename} を保存しました"
                    saved -> "Saved ${pending.filename}"
                    isJa -> "${pending.filename} を保存できませんでした"
                    else -> "Couldn't save ${pending.filename}"
                }
            }
        }
    }

    fun runAction(file: TranscriptFile, action: suspend (DownloadedFile) -> Unit) {
        if (busyKey != null) return
        busyKey = file.key
        notice = null
        scope.launch {
            try {
                val downloaded = session.downloadFile(
                    threadId = file.threadId,
                    messageId = file.messageId,
                    path = file.path,
                    reportError = false,
                    cacheResult = true,
                )
                if (downloaded == null) {
                    notice = if (isJa) {
                        "${file.name} を取得できませんでした。接続を確認してもう一度お試しください。"
                    } else {
                        "Couldn't download ${file.name}. Check the connection and try again."
                    }
                    return@launch
                }
                sizes = sizes + (file.key to downloaded.data.size.toLong())
                action(downloaded)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                notice = if (isJa) "${file.name} を処理できませんでした。" else "Couldn't handle ${file.name}. Try again."
            } finally {
                busyKey = null
            }
        }
    }

    fun previewFile(file: TranscriptFile) {
        runAction(file) { downloaded ->
            val generation = filePreviews.beginRequest()
            val item = withContext(Dispatchers.IO) { filePreviews.store(downloaded, generation) }
            if (item != null) {
                preview = item
            } else {
                notice = if (isJa) "ダウンロードしたファイルを開けませんでした。" else "The downloaded file couldn't be previewed."
            }
        }
    }

    fun shareFile(file: TranscriptFile) {
        runAction(file) { downloaded ->
            val generation = filePreviews.beginRequest()
            val item = withContext(Dispatchers.IO) { filePreviews.store(downloaded, generation) }
            if (item == null) {
                notice = if (isJa) "共有するファイルを準備できませんでした。" else "The file couldn't be prepared for sharing."
            } else {
                filePreviews.share(item, isJa)?.let { notice = it }
            }
        }
    }

    fun saveFile(file: TranscriptFile) {
        runAction(file) { downloaded ->
            pendingSave = PendingSave(downloaded.filename, downloaded.data)
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType(downloaded.contentType.ifBlank { "application/octet-stream" })
                .putExtra(Intent.EXTRA_TITLE, downloaded.filename)
            try {
                saveLauncher.launch(intent)
            } catch (_: ActivityNotFoundException) {
                pendingSave = null
                notice = if (isJa) "保存先を開けるアプリがありません。" else "No app can choose where to save this file."
            } catch (_: SecurityException) {
                pendingSave = null
                notice = if (isJa) "保存先を開けませんでした。" else "Couldn't open the save location."
            }
        }
    }

    val phase = FilesScreenPolicy.phase(files.size, status, refreshing)
    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showBackButton) HeaderBackButton(onBack)
                Text(
                    text = strings.filesLabel,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                if (refreshing) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                }
                TextButton(onClick = { refresh() }, enabled = !refreshing) {
                    Text(if (isJa) "更新" else "Refresh")
                }
            }
            HorizontalDivider()
            FilesScreenContent(
                files = files,
                phase = phase,
                offlineNotice = if (phase == FilesPhase.CONTENT) FilesScreenPolicy.offlineNotice(status, isJa) else null,
                errorMessage = if (phase == FilesPhase.ERROR) FilesScreenPolicy.errorMessage(status, isJa) else null,
                refreshing = refreshing,
                sizes = sizes,
                busyKey = busyKey,
                notice = notice,
                isJa = isJa,
                strings = strings,
                onRefresh = { refresh() },
                onPreview = { previewFile(it) },
                onDownload = { saveFile(it) },
                onShare = { shareFile(it) },
                nowMillis = nowMillis,
            )
        }
        preview?.let { item ->
            FilePreviewSheet(
                item = item,
                onDismiss = {
                    preview = null
                    scope.launch(Dispatchers.IO) { filePreviews.dismiss(item) }
                },
                onShare = { currentItem -> filePreviews.share(currentItem, isJa) },
                onOpen = { currentItem -> filePreviews.openWithSystem(currentItem, isJa) },
            )
        }
    }
}

private data class PendingSave(val filename: String, val data: ByteArray)

/**
 * The screen body without the session wiring, so a render test can pin the
 * loading / error / empty / list states and the row actions.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FilesScreenContent(
    files: List<TranscriptFile>,
    phase: FilesPhase,
    offlineNotice: String?,
    errorMessage: String?,
    refreshing: Boolean,
    sizes: Map<String, Long>,
    busyKey: String?,
    notice: String?,
    isJa: Boolean,
    strings: AppStrings,
    onRefresh: () -> Unit,
    onPreview: (TranscriptFile) -> Unit,
    onDownload: (TranscriptFile) -> Unit,
    onShare: (TranscriptFile) -> Unit,
    modifier: Modifier = Modifier,
    nowMillis: Long = System.currentTimeMillis(),
) {
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "source-note") {
                Text(
                    text = FilesScreenPolicy.sourceNote(isJa),
                    style = MaterialTheme.typography.bodySmall,
                    color = secondaryTint,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            notice?.let { message ->
                item(key = "notice") {
                    NoticeCard(message)
                }
            }
            offlineNotice?.let { message ->
                item(key = "offline") {
                    NoticeCard(message)
                }
            }
            when (phase) {
                FilesPhase.LOADING -> item(key = "loading") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 160.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 3.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(strings.loadingLabel, style = MaterialTheme.typography.bodyMedium, color = secondaryTint)
                    }
                }

                FilesPhase.ERROR -> item(key = "error") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = FilesScreenPolicy.errorTitle(isJa),
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                        )
                        errorMessage?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.bodyMedium,
                                color = secondaryTint,
                                textAlign = TextAlign.Center,
                            )
                        }
                        TextButton(onClick = onRefresh, enabled = !refreshing) {
                            Text(strings.retryLabel)
                        }
                    }
                }

                FilesPhase.EMPTY -> item(key = "empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = FilesScreenPolicy.emptyTitle(isJa),
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = FilesScreenPolicy.emptyDescription(isJa),
                            style = MaterialTheme.typography.bodyMedium,
                            color = secondaryTint,
                            textAlign = TextAlign.Center,
                        )
                        TextButton(onClick = onRefresh, enabled = !refreshing) {
                            Text(if (isJa) "更新" else "Refresh")
                        }
                    }
                }

                FilesPhase.CONTENT -> items(files, key = { it.key }) { file ->
                    FileRow(
                        file = file,
                        sizeBytes = sizes[file.key],
                        busy = busyKey == file.key,
                        enabled = busyKey == null,
                        isJa = isJa,
                        nowMillis = nowMillis,
                        onPreview = { onPreview(file) },
                        onDownload = { onDownload(file) },
                        onShare = { onShare(file) },
                    )
                }
            }
        }
    }
}

@Composable
private fun NoticeCard(message: String) {
    Text(
        text = message,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    )
}

@Composable
private fun FileRow(
    file: TranscriptFile,
    sizeBytes: Long?,
    busy: Boolean,
    enabled: Boolean,
    isJa: Boolean,
    nowMillis: Long,
    onPreview: () -> Unit,
    onDownload: () -> Unit,
    onShare: () -> Unit,
) {
    val stamp = remember(file.at, nowMillis, isJa) {
        if (file.at > 0.0 && file.at.isFinite()) RelativeStamp.list(file.at, nowMillis, isJa = isJa) else ""
    }
    val meta = remember(file, sizeBytes, stamp, isJa) {
        FilesScreenPolicy.metaLine(file, sizeBytes, stamp, isJa)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(enabled = enabled, role = Role.Button, onClick = onPreview)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .background(secondaryTint.copy(alpha = 0.12f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(
                    if (file.kind == TranscriptFileKind.IMAGE) R.drawable.ic_photo else R.drawable.ic_attach_file,
                ),
                contentDescription = null,
                tint = secondaryTint,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = file.name,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                color = secondaryTint,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (busy) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        } else {
            TouchTarget(
                onClick = onDownload,
                size = 34.dp,
                enabled = enabled,
                contentDescription = if (isJa) "${file.name} をダウンロード" else "Download ${file.name}",
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_download),
                    contentDescription = null,
                    tint = secondaryTint,
                    modifier = Modifier.size(18.dp),
                )
            }
            TouchTarget(
                onClick = onShare,
                size = 34.dp,
                enabled = enabled,
                contentDescription = if (isJa) "${file.name} を共有" else "Share ${file.name}",
            ) {
                Icon(
                    imageVector = Icons.Filled.Share,
                    contentDescription = null,
                    tint = secondaryTint,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
    }
}
