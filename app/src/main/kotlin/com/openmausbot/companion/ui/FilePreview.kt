package com.openmausbot.companion.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.ImageDecoder
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.FileProvider
import androidx.core.view.WindowInsetsControllerCompat
import androidx.exifinterface.media.ExifInterface
import com.openmausbot.companion.R
import com.openmausbot.companion.core.DownloadedFile
import com.openmausbot.companion.core.LocalMessageLink
import java.io.File
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** How a downloaded file is shown — `FilePreviewItem.Kind` in `AttachmentViews.swift`. */
enum class FilePreviewKind {
    /** Full-window, zoomable image preview. */
    IMAGE,
    /** Rendered in the app, the way a bot reply is. */
    MARKDOWN,
    /** Monospace, in the app. */
    TEXT,
    /** Handed to whatever app opens it — Android's Quick Look. */
    OTHER,
}

object FilePreviewRules {
    /** iOS reads 2 MB of a text file into the preview and says so. */
    const val TEXT_LIMIT_BYTES: Int = 2 * 1_024 * 1_024
    const val TRUNCATED_NOTE: String = "\n\n— Preview truncated. Share or open the file to read the rest. —"
    const val TRUNCATED_NOTE_JA: String =
        "\n\n— プレビューは省略されています。残りを読むにはファイルを共有するか開いてください。 —"

    fun kind(contentType: String, filename: String): FilePreviewKind {
        val mime = contentType.lowercase()
        val suffix = filename.substringAfterLast('.', "").lowercase()
        if (mime.startsWith("image/") || suffix in setOf("png", "jpg", "jpeg", "gif", "webp")) {
            return FilePreviewKind.IMAGE
        }
        if (mime == "text/markdown" || suffix == "md" || suffix == "markdown") return FilePreviewKind.MARKDOWN
        if (mime.startsWith("text/") || mime == "application/json") return FilePreviewKind.TEXT
        return FilePreviewKind.OTHER
    }

    fun text(data: ByteArray, isJa: Boolean = false): String {
        val visible = if (data.size > TEXT_LIMIT_BYTES) data.copyOf(TEXT_LIMIT_BYTES) else data
        val decoded = visible.toString(Charsets.UTF_8)
        return if (data.size > TEXT_LIMIT_BYTES) {
            decoded + if (isJa) TRUNCATED_NOTE_JA else TRUNCATED_NOTE
        } else {
            decoded
        }
    }

    /** The name a bot's link points at, for the "Opening…" line. */
    fun nameForOpening(path: String): String =
        path.split('/', '\\').lastOrNull { it.isNotEmpty() }?.take(180) ?: "file"

    internal fun sanitizeFilename(raw: String): String {
        val base = raw
            .split('/', '\\')
            .lastOrNull { it.isNotBlank() }
            ?.replace("..", "")
            ?.trim()
            .orEmpty()
        return if (base.isEmpty() || base == "." || base == "..") "file" else base.take(180)
    }

    fun noViewer(filename: String, isJa: Boolean = false): String =
        if (isJa) "このスマートフォンで $filename を開けるアプリがありません。"
        else "No app on this phone can open $filename."

    fun noSharer(filename: String, isJa: Boolean = false): String =
        if (isJa) "このスマートフォンで $filename を共有できるアプリがありません。"
        else "No app on this phone can share $filename."
}

/** Bounds shared by sent-image thumbnails, full-screen previews, and screenshots. */
object AttachmentImageRules {
    const val THUMBNAIL_EDGE: Int = 768
    const val FULL_SCREEN_EDGE: Int = 3_072
    const val LEGACY_INTERMEDIATE_PIXELS: Long = 12_000_000
    const val LEGACY_NEAR_TARGET_MAX_PIXELS: Long = 14_000_000

    /** Largest power-of-two sample whose decoded edge still reaches the requested size. */
    fun sampleSize(width: Int, height: Int, maximumEdge: Int): Int {
        if (width <= 0 || height <= 0 || maximumEdge <= 0) return 1
        var sample = 1
        val sourceEdge = max(width, height)
        while (sample <= Int.MAX_VALUE / 2) {
            val next = sample * 2
            if (sourceEdge / next < maximumEdge) break
            sample = next
        }
        return sample
    }

    /**
     * Android 8 must decode through BitmapFactory. Keep its intermediate under
     * a fixed pixel budget even when that requires one additional power-of-two
     * sample and a modest undershoot; a bounded sharp bitmap beats an OOM.
     */
    fun legacySampleSize(
        width: Int,
        height: Int,
        maximumEdge: Int,
        maximumPixels: Long = LEGACY_INTERMEDIATE_PIXELS,
    ): Int {
        if (width <= 0 || height <= 0 || maximumEdge <= 0 || maximumPixels <= 0) return 1
        var sample = sampleSize(width, height, maximumEdge)
        while (sample <= Int.MAX_VALUE / 2) {
            val pixels = sampledPixels(width, height, sample)
            val sampledEdge = max(sampledDimension(width, sample), sampledDimension(height, sample))
            // BitmapFactory's next step halves each dimension. When the current
            // bitmap is already within 25% of the target, allow a small, hard-
            // capped allocation tolerance instead of throwing away 75% of its
            // pixels (for example 3500² -> 1750²).
            val nearTarget = sampledEdge.toLong() * 4L <= maximumEdge.toLong() * 5L
            val budget = if (nearTarget) {
                maxOf(maximumPixels, LEGACY_NEAR_TARGET_MAX_PIXELS)
            } else {
                maximumPixels
            }
            if (pixels <= budget) break
            sample *= 2
        }
        return sample
    }

    private fun sampledDimension(value: Int, sample: Int): Int {
        val divisor = sample.toLong().coerceAtLeast(1)
        return ((value.toLong() + divisor - 1) / divisor).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    private fun sampledPixels(width: Int, height: Int, sample: Int): Long {
        return sampledDimension(width, sample).toLong() * sampledDimension(height, sample).toLong()
    }

    fun targetSize(width: Int, height: Int, maximumEdge: Int): IntSize {
        if (width <= 0 || height <= 0 || maximumEdge <= 0) return IntSize.Zero
        val scale = minOf(1f, maximumEdge.toFloat() / max(width, height).toFloat())
        return IntSize(
            (width * scale).roundToInt().coerceAtLeast(1),
            (height * scale).roundToInt().coerceAtLeast(1),
        )
    }
}

/** Decode budget for a screen frame, derived from its rendered width and aspect. */
object ScreenShotImageRules {
    private const val MAXIMUM_EDGE = 4_096

    fun maximumEdge(renderedWidthPixels: Int, sourceWidth: Int, sourceHeight: Int): Int {
        if (renderedWidthPixels <= 0 || sourceWidth <= 0 || sourceHeight <= 0) return 1
        val targetWidth = minOf(renderedWidthPixels, sourceWidth)
        val targetHeight = targetWidth.toFloat() * sourceHeight.toFloat() / sourceWidth.toFloat()
        return max(targetWidth.toFloat(), targetHeight).roundToInt().coerceIn(1, MAXIMUM_EDGE)
    }
}

/** Decode untrusted remote pixels off the main thread, at a bounded display size. */
internal fun decodeAttachmentImage(data: ByteArray, maximumEdge: Int): ImageBitmap? {
    if (data.isEmpty()) return null
    return try {
        val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(data))) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val target = AttachmentImageRules.targetSize(info.size.width, info.size.height, maximumEdge)
                decoder.setTargetSize(target.width, target.height)
            }
        } else {
            decodeLegacyOrientedBitmap(data, maximumEdge)
        }
        bitmap?.asImageBitmap()
    } catch (_: OutOfMemoryError) {
        null
    } catch (_: Exception) {
        null
    }
}

/** Read the frame's source aspect first, then spend pixels on its actual on-screen width. */
internal fun decodeScreenShotImage(data: ByteArray, renderedWidthPixels: Int): ImageBitmap? {
    if (data.isEmpty()) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val orientation = runCatching {
        ExifInterface(data.inputStream()).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL,
        )
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    val swapsAxes = orientation in setOf(
        ExifInterface.ORIENTATION_TRANSPOSE,
        ExifInterface.ORIENTATION_ROTATE_90,
        ExifInterface.ORIENTATION_TRANSVERSE,
        ExifInterface.ORIENTATION_ROTATE_270,
    )
    val displayWidth = if (swapsAxes) bounds.outHeight else bounds.outWidth
    val displayHeight = if (swapsAxes) bounds.outWidth else bounds.outHeight
    return decodeAttachmentImage(
        data,
        ScreenShotImageRules.maximumEdge(renderedWidthPixels, displayWidth, displayHeight),
    )
}

/** BitmapFactory ignores EXIF orientation on Android 8; repair those devices explicitly. */
private fun decodeLegacyOrientedBitmap(data: ByteArray, maximumEdge: Int): android.graphics.Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val bitmap = BitmapFactory.decodeByteArray(
            data,
            0,
            data.size,
            BitmapFactory.Options().apply {
                inSampleSize = AttachmentImageRules.legacySampleSize(
                    bounds.outWidth,
                    bounds.outHeight,
                    maximumEdge,
                )
            },
        ) ?: return null
        val orientation = runCatching {
            ExifInterface(data.inputStream()).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val matrix = Matrix().apply {
            when (orientation) {
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
                ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> { setRotate(180f); postScale(-1f, 1f) }
                ExifInterface.ORIENTATION_TRANSPOSE -> { setRotate(90f); postScale(-1f, 1f) }
                ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
                ExifInterface.ORIENTATION_TRANSVERSE -> { setRotate(-90f); postScale(-1f, 1f) }
                ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(-90f)
            }
        }
        val oriented = if (
            orientation == ExifInterface.ORIENTATION_NORMAL ||
            orientation == ExifInterface.ORIENTATION_UNDEFINED
        ) {
            bitmap
        } else {
            android.graphics.Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                .also { if (it !== bitmap) bitmap.recycle() }
        }
        val target = AttachmentImageRules.targetSize(oriented.width, oriented.height, maximumEdge)
        if (target.width == oriented.width && target.height == oriented.height) return oriented
        return android.graphics.Bitmap.createScaledBitmap(oriented, target.width, target.height, true)
            .also { if (it !== oriented) oriented.recycle() }
    }

/** Result of saving an image from the preview viewer to device storage. */
data class SaveImageResult(val ok: Boolean, val message: String)

/** Sniff an image MIME type and file extension from leading magic bytes. */
internal fun sniffKnownImageMimeType(bytes: ByteArray): Pair<String, String>? = when {
    bytes.size >= 4 &&
        bytes[0] == 0x89.toByte() &&
        bytes[1] == 0x50.toByte() &&
        bytes[2] == 0x4E.toByte() &&
        bytes[3] == 0x47.toByte() -> "image/png" to "png"
    bytes.size >= 3 &&
        bytes[0] == 0xFF.toByte() &&
        bytes[1] == 0xD8.toByte() &&
        bytes[2] == 0xFF.toByte() -> "image/jpeg" to "jpg"
    bytes.size >= 12 &&
        bytes[0] == 'R'.code.toByte() &&
        bytes[1] == 'I'.code.toByte() &&
        bytes[2] == 'F'.code.toByte() &&
        bytes[3] == 'F'.code.toByte() &&
        bytes[8] == 'W'.code.toByte() &&
        bytes[9] == 'E'.code.toByte() &&
        bytes[10] == 'B'.code.toByte() &&
        bytes[11] == 'P'.code.toByte() -> "image/webp" to "webp"
    bytes.size >= 6 &&
        bytes[0] == 'G'.code.toByte() &&
        bytes[1] == 'I'.code.toByte() &&
        bytes[2] == 'F'.code.toByte() &&
        bytes[3] == '8'.code.toByte() -> "image/gif" to "gif"
    else -> null
}

/** Sniff an image MIME type and file extension from leading magic bytes, defaulting to PNG. */
internal fun sniffImageMimeType(bytes: ByteArray): Pair<String, String> =
    sniffKnownImageMimeType(bytes) ?: ("image/png" to "png")

internal fun resolveGalleryImageMimeType(contentType: String, data: ByteArray): Pair<String, String> {
    sniffKnownImageMimeType(data)?.let { return it }
    val normalized = contentType.trim().lowercase().let { raw ->
        if (raw == "image/jpg") "image/jpeg" else raw
    }
    return when {
        normalized == "image/jpeg" -> "image/jpeg" to "jpg"
        normalized == "image/webp" -> "image/webp" to "webp"
        normalized == "image/gif" -> "image/gif" to "gif"
        normalized == "image/png" -> "image/png" to "png"
        normalized.startsWith("image/") -> normalized to normalized.substringAfter("image/").ifBlank { "png" }
        else -> "image/png" to "png"
    }
}

/** A downloaded file, on disk and in memory, ready to show. */
class FilePreviewItem(
    val file: File,
    val filename: String,
    val contentType: String,
    val data: ByteArray,
) {
    val kind: FilePreviewKind get() = FilePreviewRules.kind(contentType, filename)
}

/**
 * Where downloaded files live while they are on screen: one directory per
 * download under the app's cache, reachable through the FileProvider so a
 * viewer app can read exactly that file and nothing else. Only the most recent
 * is kept, and a replacement is written completely before the previous one is
 * removed, so a failed download cannot invalidate the file currently shown.
 */
class FilePreviews(private val context: Context) {
    private val root: File get() = File(context.cacheDir, ROOT)
    private val lock = Any()
    private var current: File? = null
    private var generation: Long = 0

    /** Register synchronously before cancelling the previous coroutine. */
    fun beginRequest(): Long = synchronized(lock) { ++generation }

    /**
     * Serialised with [beginRequest]: a stale request can finish its disk write,
     * but can never replace or delete the newer request's directory.
     */
    suspend fun store(download: DownloadedFile, requestGeneration: Long): FilePreviewItem? {
        staleCleanupComplete.await()
        if (!isCurrent(requestGeneration)) return null
        if (download.data.isEmpty()) return null
        val safeName = FilePreviewRules.sanitizeFilename(download.filename)
        val directory = File(root, UUID.randomUUID().toString()).apply { mkdirs() }
        val file = File(directory, safeName)
        try {
            file.writeBytes(download.data)
        } catch (error: Throwable) {
            directory.deleteRecursively()
            throw error
        }
        var replaced: File? = null
        val accepted = synchronized(lock) {
            if (requestGeneration != generation) return@synchronized false
            replaced = current
            current = directory
            true
        }
        if (!accepted) {
            directory.deleteRecursively()
            return null
        }
        replaced?.deleteRecursively()
        return FilePreviewItem(file, safeName, download.contentType, download.data)
    }

    fun isCurrent(requestGeneration: Long): Boolean = synchronized(lock) { requestGeneration == generation }

    /**
     * Invalidate an in-flight request and remove the preview it may already
     * have published. A request racing this call either loses before publish
     * and deletes its own directory, or is captured here after publish.
     */
    fun invalidateCurrent() {
        val discarded = synchronized(lock) {
            ++generation
            current.also { current = null }
        }
        discarded?.deleteRecursively()
    }

    /** Delete only the dismissed item's directory, never a replacement preview. */
    fun dismiss(item: FilePreviewItem) {
        val directory = item.file.parentFile ?: return
        synchronized(lock) {
            if (current == directory) current = null
        }
        directory.deleteRecursively()
    }

    fun clear() {
        val discarded = synchronized(lock) {
            ++generation
            current.also { current = null }
        }
        discarded?.deleteRecursively()
    }

    /** Hand the file to the system. Returns the sentence to show when nothing will take it. */
    fun openWithSystem(item: FilePreviewItem, isJa: Boolean = false): String? {
        val uri = contentUri(item)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, item.contentType)
            .apply { clipData = ClipData.newRawUri(null, uri) }
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return launchChooser(intent, item.filename, FilePreviewRules.noViewer(item.filename, isJa))
    }

    /** Share only the private content URI; neither the computer path nor its bearer token leaves the app. */
    fun share(item: FilePreviewItem, isJa: Boolean = false): String? {
        val uri = contentUri(item)
        val intent = Intent(Intent.ACTION_SEND)
            .setType(item.contentType)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_TITLE, item.filename)
            .apply { clipData = ClipData.newRawUri(null, uri) }
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val title = if (isJa) "${item.filename} を共有" else "Share ${item.filename}"
        return launchChooser(intent, title, FilePreviewRules.noSharer(item.filename, isJa))
    }

    private fun contentUri(item: FilePreviewItem) =
        FileProvider.getUriForFile(context, "${context.packageName}.$AUTHORITY_SUFFIX", item.file)

    private fun launchChooser(intent: Intent, title: String, failure: String): String? {
        val chooser = Intent.createChooser(intent, title).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (context !is android.app.Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(chooser)
            null
        } catch (_: ActivityNotFoundException) {
            failure
        } catch (_: SecurityException) {
            failure
        }
    }

    companion object {
        const val ROOT = "file-previews"
        const val AUTHORITY_SUFFIX = "transcripts"
        private val staleCleanupStarted = AtomicBoolean(false)
        private val staleCleanupComplete = CompletableDeferred<Unit>()

        /** One cleanup per process; stores share its barrier across instances. */
        fun startStaleCleanup(context: Context, scope: CoroutineScope) {
            if (!staleCleanupStarted.compareAndSet(false, true)) return
            val job = scope.launch(Dispatchers.IO) {
                File(context.cacheDir, ROOT).deleteRecursively()
            }
            job.invokeOnCompletion { staleCleanupComplete.complete(Unit) }
        }

        /**
         * Save an image into `Pictures/OpenMausBot` via MediaStore on API 29+.
         * On Android 9 and below, report that Share should be used instead of
         * requesting legacy `WRITE_EXTERNAL_STORAGE`.
         */
        fun saveImageToGallery(context: Context, item: FilePreviewItem, isJa: Boolean): SaveImageResult {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                return SaveImageResult(
                    ok = false,
                    message = if (isJa) {
                        "このAndroidバージョンでは直接保存できません。共有から保存してください。"
                    } else {
                        "Direct saving requires Android 10 or newer. Use Share to save."
                    },
                )
            }
            if (item.data.isEmpty()) {
                return SaveImageResult(
                    ok = false,
                    message = if (isJa) "保存できませんでした" else "Couldn't save image",
                )
            }
            val (mimeType, ext) = resolveGalleryImageMimeType(item.contentType, item.data)
            val displayName = item.filename.ifBlank {
                "openmausbot-${System.currentTimeMillis()}.$ext"
            }
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Images.Media.MIME_TYPE, mimeType)
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/OpenMausBot")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = try {
                resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            } catch (_: Exception) {
                null
            } ?: return SaveImageResult(
                ok = false,
                message = if (isJa) "保存できませんでした" else "Couldn't save image",
            )
            return try {
                resolver.openOutputStream(uri)?.use { stream ->
                    stream.write(item.data)
                } ?: error("Output stream unavailable")
                val publish = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                val updated = resolver.update(uri, publish, null, null)
                if (updated <= 0) {
                    runCatching { resolver.delete(uri, null, null) }
                    SaveImageResult(
                        ok = false,
                        message = if (isJa) "保存できませんでした" else "Couldn't save image",
                    )
                } else {
                    SaveImageResult(
                        ok = true,
                        message = if (isJa) "端末に保存しました" else "Saved to device",
                    )
                }
            } catch (_: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                SaveImageResult(
                    ok = false,
                    message = if (isJa) "保存できませんでした" else "Couldn't save image",
                )
            }
        }
    }
}

/** One native, full-window home for an image, readable document, or downloaded file. */
@Composable
internal fun FilePreviewSheet(
    item: FilePreviewItem,
    onDismiss: () -> Unit,
    onShare: (FilePreviewItem) -> String?,
    onOpen: (FilePreviewItem) -> String?,
    onSaveImage: (() -> SaveImageResult)? = null,
    onApplyEdited: ((ByteArray, String) -> String?)? = null,
) {
    var actionError by remember(item.file.absolutePath) { mutableStateOf<String?>(null) }
    val uriHandler = LocalUriHandler.current
    val strings = LocalAppStrings.current
    val isJa = strings.isJa
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        if (item.kind == FilePreviewKind.IMAGE) {
            ImmersiveImageViewer(
                item = item,
                isJa = isJa,
                shareLabel = strings.shareLabel,
                onDismiss = onDismiss,
                onShare = onShare,
                onOpen = onOpen,
                onSaveImage = onSaveImage,
                onApplyEdited = onApplyEdited,
            )
        } else {
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                Column(modifier = Modifier.fillMaxSize().systemBarsPadding()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = onDismiss) { Text(if (isJa) "完了" else "Done") }
                        Text(
                            text = item.filename,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                        )
                        TextButton(onClick = { actionError = onShare(item) }) { Text(strings.shareLabel) }
                        TextButton(onClick = { actionError = onOpen(item) }) { Text(if (isJa) "開く" else "Open") }
                    }
                    HorizontalDivider()
                    actionError?.let { message ->
                        Text(
                            text = message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                    when (item.kind) {
                        FilePreviewKind.IMAGE -> Unit
                        FilePreviewKind.MARKDOWN -> {
                            val text = remember(item.file.absolutePath, isJa) { FilePreviewRules.text(item.data, isJa) }
                            SelectionContainer(modifier = Modifier.weight(1f)) {
                                MarkdownText(
                                    source = text,
                                    openLink = { raw ->
                                        val web = LocalMessageLink.resolve(raw) as? LocalMessageLink.Web
                                        if (web == null) {
                                            actionError = if (isJa) {
                                                "他のコンピューターのファイルへのリンクは、元のメッセージから開いてください。"
                                            } else {
                                                "Open links to other computer files from the original message."
                                            }
                                        } else {
                                            runCatching { uriHandler.openUri(web.url) }
                                                .onFailure {
                                                    actionError = if (isJa) {
                                                        "そのリンクはこのスマートフォンで開けませんでした。"
                                                    } else {
                                                        "That link couldn't be opened on this phone."
                                                    }
                                                }
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .verticalScroll(rememberScrollState())
                                        .padding(20.dp),
                                )
                            }
                        }
                        FilePreviewKind.TEXT -> {
                            val text = remember(item.file.absolutePath, isJa) { FilePreviewRules.text(item.data, isJa) }
                            SelectionContainer(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                        .horizontalScroll(rememberScrollState())
                                        .padding(20.dp),
                                )
                            }
                        }
                        FilePreviewKind.OTHER -> GenericFilePreview(item)
                    }
                }
            }
        }
    }
}

private val OpenExternalIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "OpenExternal",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            stroke = SolidColor(Color.White),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(14f, 5f)
            lineTo(19f, 5f)
            lineTo(19f, 10f)
            moveTo(19f, 5f)
            lineTo(10f, 14f)
            moveTo(17f, 14f)
            lineTo(17f, 18f)
            curveTo(17f, 19.1f, 16.1f, 20f, 15f, 20f)
            lineTo(6f, 20f)
            curveTo(4.9f, 20f, 4f, 19.1f, 4f, 18f)
            lineTo(4f, 9f)
            curveTo(4f, 7.9f, 4.9f, 7f, 6f, 7f)
            lineTo(10f, 7f)
        }
    }.build()
}

internal fun updatedFilenameForEditedMime(filename: String, editedMime: String): String {
    val ext = AttachmentImportRules.extensionForImageMime(editedMime)
    val base = filename.substringBeforeLast('.', missingDelimiterValue = filename).ifBlank { "image" }
    return "$base.$ext"
}

/**
 * Commits edited image bytes into the preview's own directory under the
 * sanitized name its new MIME type implies. When the extension changes, the new
 * file and its metadata are written first and the previous file is removed, so
 * the viewer, FileProvider and share intent all resolve to the same bytes while
 * the directory itself stays intact for [FilePreviews.dismiss].
 */
internal fun persistEditedPreviewItem(
    current: FilePreviewItem,
    editedBytes: ByteArray,
    editedMime: String,
): FilePreviewItem {
    val updatedName = FilePreviewRules.sanitizeFilename(
        updatedFilenameForEditedMime(current.filename, editedMime),
    )
    val directory = current.file.parentFile
    if (directory == null || !directory.exists()) {
        return FilePreviewItem(
            file = current.file,
            filename = updatedName,
            contentType = editedMime,
            data = editedBytes,
        )
    }
    val target = File(directory, updatedName)
    runCatching {
        target.writeBytes(editedBytes)
        if (target.absolutePath != current.file.absolutePath && current.file.exists()) {
            current.file.delete()
        }
    }
    return FilePreviewItem(
        file = target,
        filename = updatedName,
        contentType = editedMime,
        data = editedBytes,
    )
}

@Composable
private fun ImmersiveImageViewer(
    item: FilePreviewItem,
    isJa: Boolean,
    shareLabel: String,
    onDismiss: () -> Unit,
    onShare: (FilePreviewItem) -> String?,
    onOpen: (FilePreviewItem) -> String?,
    onSaveImage: (() -> SaveImageResult)?,
    onApplyEdited: ((ByteArray, String) -> String?)? = null,
) {
    val context = LocalContext.current
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.parent as? DialogWindowProvider)?.window
        val controller = window?.let { WindowInsetsControllerCompat(it, view) }
        val previousLightStatus = controller?.isAppearanceLightStatusBars
        val previousLightNav = controller?.isAppearanceLightNavigationBars
        controller?.isAppearanceLightStatusBars = false
        controller?.isAppearanceLightNavigationBars = false
        onDispose {
            if (controller != null) {
                if (previousLightStatus != null) {
                    controller.isAppearanceLightStatusBars = previousLightStatus
                }
                if (previousLightNav != null) {
                    controller.isAppearanceLightNavigationBars = previousLightNav
                }
            }
        }
    }
    val scope = rememberCoroutineScope()
    var activeItem by remember(item.file.absolutePath, item.data) { mutableStateOf(item) }
    var bitmap by remember(item.file.absolutePath, item.data) { mutableStateOf<ImageBitmap?>(null) }
    var finished by remember(item.file.absolutePath, item.data) { mutableStateOf(false) }
    var chromeVisible by remember(item.file.absolutePath) { mutableStateOf(true) }
    var editMode by remember(item.file.absolutePath) { mutableStateOf(false) }
    var applyingEdit by remember(item.file.absolutePath) { mutableStateOf(false) }
    var saving by remember(item.file.absolutePath) { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<SaveImageResult?>(null) }

    LaunchedEffect(item.file.absolutePath, item.data) {
        bitmap = withContext(Dispatchers.Default) {
            decodeAttachmentImage(item.data, AttachmentImageRules.FULL_SCREEN_EDGE)
        }
        finished = true
    }

    LaunchedEffect(feedback) {
        val current = feedback ?: return@LaunchedEffect
        if (current.ok) {
            delay(2_500L)
            if (feedback == current) feedback = null
        }
    }

    val scrimColor = Color.Black.copy(alpha = 0.6f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clipToBounds(),
        contentAlignment = Alignment.Center,
    ) {
        val image = bitmap
        if (editMode && image != null) {
            ImageEditorOverlay(
                sourceImage = image,
                isJa = isJa,
                applying = applyingEdit,
                onCancel = {
                    if (!applyingEdit) editMode = false
                },
                onApply = { editState ->
                    if (applyingEdit) return@ImageEditorOverlay
                    applyingEdit = true
                    scope.launch {
                        try {
                            val sourceItem = activeItem
                            val rendered = withContext(Dispatchers.Default) {
                                renderEditedImage(sourceItem.data, sourceItem.contentType, editState)
                            }
                            if (rendered == null) {
                                feedback = SaveImageResult(
                                    ok = false,
                                    message = if (isJa) "画像を編集できませんでした" else "Couldn't apply edits",
                                )
                                return@launch
                            }
                            val (editedBytes, editedMime) = rendered
                            // Validate before anything is committed. A rejection keeps
                            // the editor open with the reason shown and leaves the
                            // item, bitmap, disk file and attachment draft untouched.
                            val applyError = onApplyEdited?.invoke(editedBytes, editedMime)
                            if (applyError != null) {
                                feedback = SaveImageResult(ok = false, message = applyError)
                                return@launch
                            }
                            val editedBitmap = withContext(Dispatchers.Default) {
                                decodeAttachmentImage(editedBytes, AttachmentImageRules.FULL_SCREEN_EDGE)
                            }
                            val updatedItem = withContext(Dispatchers.IO) {
                                persistEditedPreviewItem(sourceItem, editedBytes, editedMime)
                            }
                            activeItem = updatedItem
                            if (editedBitmap != null) {
                                bitmap = editedBitmap
                                finished = true
                            }
                            editMode = false
                            feedback = SaveImageResult(
                                ok = true,
                                message = if (isJa) "編集を適用しました" else "Edits applied",
                            )
                        } catch (error: kotlinx.coroutines.CancellationException) {
                            throw error
                        } catch (_: Throwable) {
                            feedback = SaveImageResult(
                                ok = false,
                                message = if (isJa) "画像を編集できませんでした" else "Couldn't apply edits",
                            )
                        } finally {
                            applyingEdit = false
                        }
                    }
                },
            )
            feedback?.let { result ->
                if (!result.ok) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.92f),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 92.dp),
                    ) {
                        Text(
                            text = result.message,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
            return@Box
        }

        when {
            image != null -> ZoomableImage(
                image = image,
                name = activeItem.filename,
                chromeVisible = chromeVisible,
                onToggleChrome = { chromeVisible = !chromeVisible },
            )
            !finished -> CircularProgressIndicator(color = Color.White, modifier = Modifier.size(28.dp))
            else -> Text(
                text = if (isJa) "この画像を表示できませんでした。" else "This image couldn't be displayed.",
                color = Color.White,
            )
        }

        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(scrimColor)
                    .statusBarsPadding()
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss) {
                    Text(if (isJa) "完了" else "Done", color = Color.White)
                }
                Text(
                    text = activeItem.filename,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                Spacer(Modifier.size(48.dp))
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            feedback?.let { result ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = if (result.ok) {
                        Color.Black.copy(alpha = 0.78f)
                    } else {
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.92f)
                    },
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .then(if (!chromeVisible) Modifier.navigationBarsPadding() else Modifier),
                ) {
                    Text(
                        text = result.message,
                        color = if (result.ok) Color.White else MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }

            AnimatedVisibility(
                visible = chromeVisible,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(scrimColor)
                        .navigationBarsPadding()
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        enabled = !saving && !applyingEdit,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        onClick = {
                            if (saving) return@TextButton
                            saving = true
                            scope.launch {
                                try {
                                    val result = withContext(Dispatchers.IO) {
                                        onSaveImage?.invoke()
                                            ?: FilePreviews.saveImageToGallery(context, activeItem, isJa)
                                    }
                                    feedback = result
                                } catch (error: kotlinx.coroutines.CancellationException) {
                                    throw error
                                } catch (_: Throwable) {
                                    feedback = SaveImageResult(
                                        ok = false,
                                        message = if (isJa) "保存できませんでした" else "Couldn't save image",
                                    )
                                } finally {
                                    saving = false
                                }
                            }
                        },
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_download),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(if (isJa) "保存" else "Save", color = Color.White, maxLines = 1)
                        }
                    }

                    TextButton(
                        enabled = !applyingEdit,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        onClick = {
                            val err = onShare(activeItem)
                            if (err != null) feedback = SaveImageResult(ok = false, message = err)
                        },
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Share,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(shareLabel, color = Color.White, maxLines = 1)
                        }
                    }

                    TextButton(
                        enabled = !applyingEdit,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        onClick = {
                            val err = onOpen(activeItem)
                            if (err != null) feedback = SaveImageResult(ok = false, message = err)
                        },
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = OpenExternalIcon,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(if (isJa) "開く" else "Open", color = Color.White, maxLines = 1)
                        }
                    }

                    TextButton(
                        enabled = image != null && !saving && !applyingEdit,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        onClick = { editMode = true },
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = null,
                                tint = if (image != null) Color.White else Color.White.copy(alpha = 0.4f),
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = if (isJa) "編集" else "Edit",
                                color = if (image != null) Color.White else Color.White.copy(alpha = 0.4f),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ZoomableImage(
    image: ImageBitmap,
    name: String,
    chromeVisible: Boolean,
    onToggleChrome: () -> Unit,
) {
    var scale by remember(image) { mutableFloatStateOf(1f) }
    var offset by remember(image) { mutableStateOf(Offset.Zero) }
    var viewport by remember(image) { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(viewport) {
        offset = ImagePanRules.clamp(offset, scale, viewport, IntSize(image.width, image.height))
    }
    val transform = rememberTransformableState { zoomChange, panChange, _ ->
        val next = (scale * zoomChange).coerceIn(1f, 5f)
        scale = next
        offset = if (next <= 1.01f) {
            Offset.Zero
        } else {
            ImagePanRules.clamp(offset + panChange, next, viewport, IntSize(image.width, image.height))
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { viewport = it }
            .pointerInput(image) {
                detectTapGestures(
                    onTap = { onToggleChrome() },
                    onDoubleTap = { tapOffset ->
                        if (scale > 1.05f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            val target = 2.5f
                            val center = Offset(viewport.width / 2f, viewport.height / 2f)
                            scale = target
                            offset = ImagePanRules.clamp(
                                (center - tapOffset) * (target - 1f),
                                target,
                                viewport,
                                IntSize(image.width, image.height),
                            )
                        }
                    },
                )
            },
    ) {
        Image(
            bitmap = image,
            contentDescription = name,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                }
                .transformable(state = transform, canPan = { scale > 1.01f }),
        )
        if (scale > 1.01f && chromeVisible) {
            TextButton(
                onClick = {
                    scale = 1f
                    offset = Offset.Zero
                },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 64.dp, end = 12.dp)
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(18.dp)),
            ) {
                Text(if (LocalAppStrings.current.isJa) "リセット" else "Reset", color = Color.White)
            }
        }
    }
}

/** Translation bounds for a ContentScale.Fit image after zoom. */
object ImagePanRules {
    fun clamp(offset: Offset, scale: Float, viewport: IntSize, image: IntSize): Offset {
        if (viewport.width <= 0 || viewport.height <= 0 || image.width <= 0 || image.height <= 0) {
            return Offset.Zero
        }
        val fit = minOf(
            viewport.width.toFloat() / image.width,
            viewport.height.toFloat() / image.height,
        )
        val renderedWidth = image.width * fit * scale
        val renderedHeight = image.height * fit * scale
        val maximumX = ((renderedWidth - viewport.width) / 2f).coerceAtLeast(0f)
        val maximumY = ((renderedHeight - viewport.height) / 2f).coerceAtLeast(0f)
        return Offset(
            offset.x.coerceIn(-maximumX, maximumX),
            offset.y.coerceIn(-maximumY, maximumY),
        )
    }
}

@Composable
private fun GenericFilePreview(item: FilePreviewItem) {
    val suffix = item.filename.substringAfterLast('.', "file").uppercase().take(8)
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        Box(
            modifier = Modifier
                .size(88.dp)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f), androidx.compose.foundation.shape.RoundedCornerShape(22.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(suffix, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        }
        Text(
            text = item.filename,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 18.dp),
        )
        Text(
            text = "${AttachmentImportRules.formatBytes(item.data.size.toLong())} · ${item.contentType}",
            color = secondaryTint,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            text = if (LocalAppStrings.current.isJa) {
                "対応アプリで表示するには「開く」を押してください。"
            } else {
                "Use Open to view this file in a compatible app."
            },
            color = secondaryTint,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 16.dp),
        )
        Spacer(Modifier.weight(1f))
    }
}
