package com.openmausbot.companion.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class CropAspect(val labelJa: String, val labelEn: String, val ratio: Float?) {
    ORIGINAL("原寸", "Original", null),
    SQUARE("1:1", "1:1", 1f),
    FOUR_THREE("4:3", "4:3", 4f / 3f),
    SIXTEEN_NINE("16:9", "16:9", 16f / 9f),
    NINE_SIXTEEN("9:16", "9:16", 9f / 16f),
}

internal data class NormalizedPoint(val x: Float, val y: Float)

internal data class EditStroke(val points: List<NormalizedPoint>, val colorArgb: Long)

internal data class CropRect(val left: Int, val top: Int, val width: Int, val height: Int)

internal data class ImageEditState(
    val rotationDegrees: Int = 0,
    val flipHorizontal: Boolean = false,
    val cropAspect: CropAspect = CropAspect.ORIGINAL,
    val strokes: List<EditStroke> = emptyList(),
) {
    val normalizedRotation: Int
        get() = ((rotationDegrees % 360) + 360) % 360

    val hasChanges: Boolean
        get() = normalizedRotation != 0 ||
            flipHorizontal ||
            cropAspect != CropAspect.ORIGINAL ||
            strokes.isNotEmpty()
}

internal val EDIT_PEN_COLORS: List<Long> = listOf(
    0xFFFF3B30L,
    0xFFFFCC00L,
    0xFF0A84FFL,
    0xFFFFFFFFL,
)

private const val MAX_PREVIEW_EDIT_EDGE = 1_536
private const val EDIT_JPEG_QUALITY = 92
private const val STROKE_WIDTH_RATIO = 0.008f

/**
 * Computes a pixel-safe center crop rectangle of [ratio] (`width / height`)
 * inside `[width] x [height]`, clamped to at least 1x1.
 */
internal fun computeCenterCropRect(width: Int, height: Int, ratio: Float?): CropRect {
    val safeWidth = width.coerceAtLeast(1)
    val safeHeight = height.coerceAtLeast(1)
    if (ratio == null || !ratio.isFinite() || ratio <= 0f) {
        return CropRect(left = 0, top = 0, width = safeWidth, height = safeHeight)
    }
    val sourceRatio = safeWidth.toFloat() / safeHeight.toFloat()
    return if (sourceRatio > ratio) {
        val cropHeight = safeHeight
        val cropWidth = (safeHeight * ratio).roundToInt().coerceIn(1, safeWidth)
        val left = ((safeWidth - cropWidth) / 2).coerceIn(0, safeWidth - cropWidth)
        CropRect(left = left, top = 0, width = cropWidth, height = cropHeight)
    } else {
        val cropWidth = safeWidth
        val cropHeight = (safeWidth / ratio).roundToInt().coerceIn(1, safeHeight)
        val top = ((safeHeight - cropHeight) / 2).coerceIn(0, safeHeight - cropHeight)
        CropRect(left = 0, top = top, width = cropWidth, height = cropHeight)
    }
}

internal fun rotateNormalizedRotation90(rotationDegrees: Int): Int =
    (((rotationDegrees + 90) % 360) + 360) % 360

/**
 * The crop window expressed as fractions of the full (rotation/flip applied,
 * pre-crop) image. Pure geometry shared by input, preview and export so a
 * stroke keeps its place on the picture when the crop ratio changes.
 */
internal data class CropWindow(val left: Float, val top: Float, val width: Float, val height: Float)

/** Normalized crop window for [ratio] inside a `[fullWidth] x [fullHeight]` image. */
internal fun computeCropWindow(fullWidth: Int, fullHeight: Int, ratio: Float?): CropWindow {
    val safeWidth = fullWidth.coerceAtLeast(1)
    val safeHeight = fullHeight.coerceAtLeast(1)
    val rect = computeCenterCropRect(safeWidth, safeHeight, ratio)
    return CropWindow(
        left = rect.left.toFloat() / safeWidth.toFloat(),
        top = rect.top.toFloat() / safeHeight.toFloat(),
        width = rect.width.toFloat() / safeWidth.toFloat(),
        height = rect.height.toFloat() / safeHeight.toFloat(),
    )
}

/**
 * Projects a full-image normalized point into the cropped preview's normalized
 * space. Deliberately unclamped: points outside the crop window land outside
 * `[0, 1]` and are clipped by the drawing canvas rather than pinned to an edge.
 */
internal fun fullToCroppedNormalized(point: NormalizedPoint, window: CropWindow): NormalizedPoint =
    NormalizedPoint(
        x = (point.x - window.left) / window.width,
        y = (point.y - window.top) / window.height,
    )

/** Inverse of [fullToCroppedNormalized]: a preview point back to the full image. */
internal fun croppedToFullNormalized(point: NormalizedPoint, window: CropWindow): NormalizedPoint =
    NormalizedPoint(
        x = window.left + point.x * window.width,
        y = window.top + point.y * window.height,
    )

internal fun rotateStrokesClockwise90(strokes: List<EditStroke>): List<EditStroke> =
    strokes.map { stroke ->
        stroke.copy(
            points = stroke.points.map { p ->
                NormalizedPoint((1f - p.y).coerceIn(0f, 1f), p.x.coerceIn(0f, 1f))
            },
        )
    }

internal fun flipStrokesHorizontal(strokes: List<EditStroke>): List<EditStroke> =
    strokes.map { stroke ->
        stroke.copy(
            points = stroke.points.map { p ->
                NormalizedPoint((1f - p.x).coerceIn(0f, 1f), p.y.coerceIn(0f, 1f))
            },
        )
    }

/**
 * Renders [edit] onto [sourceBytes] using Android Bitmap/Matrix/Canvas APIs and
 * re-encodes to PNG (when the source is PNG with alpha) or JPEG quality 92.
 */
internal fun renderEditedImage(
    sourceBytes: ByteArray,
    sourceMime: String,
    edit: ImageEditState,
): Pair<ByteArray, String>? {
    if (sourceBytes.isEmpty()) return null
    val activeBitmaps = mutableListOf<Bitmap>()
    fun track(bmp: Bitmap): Bitmap {
        activeBitmaps.add(bmp)
        return bmp
    }
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(sourceBytes, 0, sourceBytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val sample = AttachmentImageRules.legacySampleSize(
            bounds.outWidth,
            bounds.outHeight,
            AttachmentImageRules.FULL_SCREEN_EDGE,
        )
        val decoded = BitmapFactory.decodeByteArray(
            sourceBytes,
            0,
            sourceBytes.size,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            },
        )?.let(::track) ?: return null

        val exifOrientation = runCatching {
            ExifInterface(sourceBytes.inputStream()).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix().apply {
            when (exifOrientation) {
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
                ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                    setRotate(180f)
                    postScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_TRANSPOSE -> {
                    setRotate(90f)
                    postScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
                ExifInterface.ORIENTATION_TRANSVERSE -> {
                    setRotate(-90f)
                    postScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(-90f)
            }
            val rot = edit.normalizedRotation
            if (rot != 0) postRotate(rot.toFloat())
            if (edit.flipHorizontal) postScale(-1f, 1f)
        }

        val oriented = if (matrix.isIdentity) {
            decoded
        } else {
            track(Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true))
        }

        val bounded = run {
            val target = AttachmentImageRules.targetSize(
                oriented.width,
                oriented.height,
                AttachmentImageRules.FULL_SCREEN_EDGE,
            )
            if (target.width == oriented.width && target.height == oriented.height) {
                oriented
            } else {
                track(Bitmap.createScaledBitmap(oriented, target.width, target.height, true))
            }
        }

        val cropRect = computeCenterCropRect(bounded.width, bounded.height, edit.cropAspect.ratio)
        val cropped = if (
            cropRect.left == 0 &&
            cropRect.top == 0 &&
            cropRect.width == bounded.width &&
            cropRect.height == bounded.height
        ) {
            bounded
        } else {
            track(Bitmap.createBitmap(bounded, cropRect.left, cropRect.top, cropRect.width, cropRect.height))
        }

        val finalBitmap = if (edit.strokes.isEmpty()) {
            cropped
        } else {
            val mutable = if (cropped.isMutable && cropped.config == Bitmap.Config.ARGB_8888) {
                cropped
            } else {
                track(cropped.copy(Bitmap.Config.ARGB_8888, true))
            }
            drawStrokesOnBitmap(
                mutable,
                edit.strokes,
                computeCropWindow(bounded.width, bounded.height, edit.cropAspect.ratio),
            )
            mutable
        }

        val normalizedMime = sourceMime.trim().lowercase()
        val isPngWithAlpha = normalizedMime == "image/png" && finalBitmap.hasAlpha()
        val format = if (isPngWithAlpha) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        val quality = if (isPngWithAlpha) 100 else EDIT_JPEG_QUALITY
        val outputMime = if (isPngWithAlpha) "image/png" else "image/jpeg"
        val out = ByteArrayOutputStream()
        val encoded = finalBitmap.compress(format, quality, out)
        if (encoded) out.toByteArray() to outputMime else null
    } catch (_: OutOfMemoryError) {
        null
    } catch (_: Throwable) {
        null
    } finally {
        activeBitmaps.asReversed().forEach { bmp ->
            if (!bmp.isRecycled) bmp.recycle()
        }
    }
}

/**
 * Draws [strokes] (full-image normalized coordinates) onto the already cropped
 * [target] bitmap. Each point is projected into the crop window without being
 * clamped first, so the bitmap's own canvas clips anything outside it.
 */
private fun drawStrokesOnBitmap(target: Bitmap, strokes: List<EditStroke>, cropWindow: CropWindow) {
    val canvas = android.graphics.Canvas(target)
    val strokeWidthPx = (max(target.width, target.height) * STROKE_WIDTH_RATIO).coerceIn(4f, 24f)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE
        strokeCap = android.graphics.Paint.Cap.ROUND
        strokeJoin = android.graphics.Paint.Join.ROUND
        strokeWidth = strokeWidthPx
    }
    val w = target.width.toFloat()
    val h = target.height.toFloat()
    for (stroke in strokes) {
        if (stroke.points.isEmpty()) continue
        paint.color = stroke.colorArgb.toInt()
        val projected = stroke.points.map { fullToCroppedNormalized(it, cropWindow) }
        if (projected.size == 1) {
            val pt = projected[0]
            paint.style = android.graphics.Paint.Style.FILL
            canvas.drawCircle(pt.x * w, pt.y * h, strokeWidthPx / 2f, paint)
            paint.style = android.graphics.Paint.Style.STROKE
        } else {
            val path = android.graphics.Path()
            val first = projected[0]
            path.moveTo(first.x * w, first.y * h)
            for (index in 1 until projected.size) {
                val pt = projected[index]
                path.lineTo(pt.x * w, pt.y * h)
            }
            canvas.drawPath(path, paint)
        }
    }
}

/**
 * What the preview shows: the cropped bitmap actually painted on screen, the
 * pixel size of the full (rotation/flip applied, pre-crop) image it came from,
 * and the crop aspect that bitmap was cut with. Carrying [cropAspect] in the
 * frame keeps the stroke crop window aligned with the painted bitmap even while
 * a new selection is still being rendered off the main thread.
 */
private data class EditorPreviewFrame(
    val bitmap: ImageBitmap,
    val fullWidth: Int,
    val fullHeight: Int,
    val cropAspect: CropAspect,
)

private fun transformPreviewBitmap(source: ImageBitmap, edit: ImageEditState): EditorPreviewFrame? {
    val activeBitmaps = mutableListOf<Bitmap>()
    fun track(bmp: Bitmap): Bitmap {
        activeBitmaps.add(bmp)
        return bmp
    }
    return try {
        val src = source.asAndroidBitmap()
        if (src.isRecycled || src.width <= 0 || src.height <= 0) return null
        val target = AttachmentImageRules.targetSize(src.width, src.height, MAX_PREVIEW_EDIT_EDGE)
        val working = if (target.width == src.width && target.height == src.height) {
            src
        } else {
            track(Bitmap.createScaledBitmap(src, target.width, target.height, true))
        }

        val matrix = Matrix().apply {
            val rot = edit.normalizedRotation
            if (rot != 0) postRotate(rot.toFloat())
            if (edit.flipHorizontal) postScale(-1f, 1f)
        }
        val transformed = if (matrix.isIdentity) {
            working
        } else {
            track(Bitmap.createBitmap(working, 0, 0, working.width, working.height, matrix, true))
        }

        val cropRect = computeCenterCropRect(transformed.width, transformed.height, edit.cropAspect.ratio)
        val cropped = if (
            cropRect.left == 0 &&
            cropRect.top == 0 &&
            cropRect.width == transformed.width &&
            cropRect.height == transformed.height
        ) {
            transformed
        } else {
            track(Bitmap.createBitmap(transformed, cropRect.left, cropRect.top, cropRect.width, cropRect.height))
        }

        val result = if (cropped === src) {
            cropped.copy(cropped.config ?: Bitmap.Config.ARGB_8888, false)
        } else {
            cropped
        }
        // Keep the returned bitmap alive by removing it from the cleanup list.
        activeBitmaps.remove(result)
        EditorPreviewFrame(result.asImageBitmap(), transformed.width, transformed.height, edit.cropAspect)
    } catch (_: OutOfMemoryError) {
        null
    } catch (_: Throwable) {
        null
    } finally {
        activeBitmaps.asReversed().forEach { bmp ->
            if (!bmp.isRecycled) bmp.recycle()
        }
    }
}

private val RotateCwIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "RotateCw",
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
            moveTo(21f, 12f)
            arcTo(9f, 9f, 0f, isMoreThanHalf = true, isPositiveArc = true, 18.36f, 5.64f)
            moveTo(21f, 3f)
            lineTo(21f, 8f)
            lineTo(16f, 8f)
        }
    }.build()
}

private val FlipHorizontalIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "FlipHorizontal",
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
            moveTo(12f, 4f)
            lineTo(12f, 20f)
            moveTo(8f, 7f)
            lineTo(4f, 12f)
            lineTo(8f, 17f)
            close()
            moveTo(16f, 7f)
            lineTo(20f, 12f)
            lineTo(16f, 17f)
            close()
        }
    }.build()
}

private val CropFrameIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "CropFrame",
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
            moveTo(6f, 3f)
            lineTo(6f, 18f)
            lineTo(21f, 18f)
            moveTo(3f, 6f)
            lineTo(18f, 6f)
            lineTo(18f, 21f)
        }
    }.build()
}

@Composable
internal fun ImageEditorOverlay(
    sourceImage: ImageBitmap,
    isJa: Boolean,
    applying: Boolean,
    onCancel: () -> Unit,
    onApply: (ImageEditState) -> Unit,
) {
    var editState by remember(sourceImage) { mutableStateOf(ImageEditState()) }
    var penMode by remember(sourceImage) { mutableStateOf(false) }
    var cropPanelOpen by remember(sourceImage) { mutableStateOf(false) }
    var selectedColor by remember { mutableStateOf(EDIT_PEN_COLORS.first()) }
    var activeStrokePoints by remember { mutableStateOf<List<NormalizedPoint>>(emptyList()) }
    var previewFrame by remember(sourceImage) {
        mutableStateOf(
            EditorPreviewFrame(sourceImage, sourceImage.width, sourceImage.height, CropAspect.ORIGINAL),
        )
    }

    LaunchedEffect(sourceImage, editState.rotationDegrees, editState.flipHorizontal, editState.cropAspect) {
        val updated = withContext(Dispatchers.Default) {
            transformPreviewBitmap(sourceImage, editState)
        }
        if (updated != null) {
            previewFrame = updated
        }
    }

    val scrimColor = Color.Black.copy(alpha = 0.72f)
    val activeAccent = MaterialTheme.colorScheme.primary

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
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
            TextButton(enabled = !applying, onClick = onCancel) {
                Text(if (isJa) "キャンセル" else "Cancel", color = Color.White)
            }
            Text(
                text = if (isJa) "編集" else "Edit",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            )
            TextButton(
                enabled = !applying,
                onClick = { onApply(editState) },
            ) {
                if (applying) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp),
                    )
                } else {
                    Text(
                        text = if (isJa) "適用" else "Apply",
                        color = activeAccent,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(12.dp),
            contentAlignment = Alignment.Center,
        ) {
            val activeFrame = previewFrame
            val activePreview = activeFrame.bitmap
            // Use the aspect recorded in the frame, not the live edit state: while a
            // newly selected crop is being rendered, the painted bitmap is still the
            // old one and the stroke projection must match it.
            val cropWindow = computeCropWindow(activeFrame.fullWidth, activeFrame.fullHeight, activeFrame.cropAspect.ratio)
            if (constraints.maxWidth > 0 && constraints.maxHeight > 0 && activePreview.width > 0 && activePreview.height > 0) {
                val scale = minOf(
                    constraints.maxWidth.toFloat() / activePreview.width.toFloat(),
                    constraints.maxHeight.toFloat() / activePreview.height.toFloat(),
                )
                val density = LocalDensity.current
                val displayWidth = with(density) { (activePreview.width * scale).toDp() }
                val displayHeight = with(density) { (activePreview.height * scale).toDp() }

                Box(
                    modifier = Modifier
                        .size(displayWidth, displayHeight)
                        .clipToBounds()
                        .pointerInput(penMode, selectedColor, activePreview, cropWindow) {
                            if (!penMode) return@pointerInput
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val pointerId = down.id
                                down.consume()
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                // Pointer positions are preview (cropped) normalized;
                                // strokes are stored in full-image normalized space.
                                val points = mutableListOf(
                                    croppedToFullNormalized(
                                        NormalizedPoint(
                                            (down.position.x / w).coerceIn(0f, 1f),
                                            (down.position.y / h).coerceIn(0f, 1f),
                                        ),
                                        cropWindow,
                                    ),
                                )
                                activeStrokePoints = points.toList()
                                var completed = false
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                    if (!change.pressed) {
                                        completed = true
                                        break
                                    }
                                    change.consume()
                                    val previewPoint = NormalizedPoint(
                                        (change.position.x / w).coerceIn(0f, 1f),
                                        (change.position.y / h).coerceIn(0f, 1f),
                                    )
                                    val lastPreview = fullToCroppedNormalized(points.last(), cropWindow)
                                    if (hypot(previewPoint.x - lastPreview.x, previewPoint.y - lastPreview.y) > 0.002f) {
                                        points.add(croppedToFullNormalized(previewPoint, cropWindow))
                                        activeStrokePoints = points.toList()
                                    }
                                }
                                if (completed && points.isNotEmpty()) {
                                    editState = editState.copy(
                                        strokes = editState.strokes + EditStroke(points.toList(), selectedColor),
                                    )
                                }
                                activeStrokePoints = emptyList()
                            }
                        },
                ) {
                    Image(
                        bitmap = activePreview,
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val strokeWidthPx = (max(size.width, size.height) * STROKE_WIDTH_RATIO).coerceIn(4f, 20f)
                        // Strokes are full-image normalized; project them into the
                        // cropped preview without clamping so the clipped Box trims them.
                        fun drawStroke(points: List<NormalizedPoint>, colorArgb: Long) {
                            if (points.isEmpty()) return
                            val color = Color(colorArgb)
                            val projected = points.map { fullToCroppedNormalized(it, cropWindow) }
                            if (projected.size == 1) {
                                val pt = projected[0]
                                drawCircle(
                                    color = color,
                                    radius = strokeWidthPx / 2f,
                                    center = Offset(pt.x * size.width, pt.y * size.height),
                                )
                            } else {
                                val path = Path().apply {
                                    moveTo(projected[0].x * size.width, projected[0].y * size.height)
                                    for (i in 1 until projected.size) {
                                        lineTo(projected[i].x * size.width, projected[i].y * size.height)
                                    }
                                }
                                drawPath(
                                    path = path,
                                    color = color,
                                    style = Stroke(
                                        width = strokeWidthPx,
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round,
                                    ),
                                )
                            }
                        }
                        editState.strokes.forEach { drawStroke(it.points, it.colorArgb) }
                        if (activeStrokePoints.isNotEmpty()) {
                            drawStroke(activeStrokePoints, selectedColor)
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(scrimColor)
                .navigationBarsPadding()
                .padding(top = 6.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (penMode) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    EDIT_PEN_COLORS.forEachIndexed { index, argb ->
                        val selected = selectedColor == argb
                        val colorLabel = when (index) {
                            0 -> if (isJa) "赤" else "Red"
                            1 -> if (isJa) "黄" else "Yellow"
                            2 -> if (isJa) "青" else "Blue"
                            else -> if (isJa) "白" else "White"
                        }
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(argb), CircleShape)
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) activeAccent else Color.White.copy(alpha = 0.45f),
                                    shape = CircleShape,
                                )
                                .clickable(role = Role.Button) { selectedColor = argb }
                                .semantics { contentDescription = colorLabel },
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    TextButton(
                        enabled = editState.strokes.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        onClick = {
                            if (editState.strokes.isNotEmpty()) {
                                editState = editState.copy(strokes = editState.strokes.dropLast(1))
                            }
                        },
                    ) {
                        Text(
                            text = if (isJa) "戻す" else "Undo",
                            color = if (editState.strokes.isNotEmpty()) Color.White else Color.White.copy(alpha = 0.4f),
                        )
                    }
                    TextButton(
                        enabled = editState.strokes.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        onClick = { editState = editState.copy(strokes = emptyList()) },
                    ) {
                        Text(
                            text = if (isJa) "消去" else "Clear",
                            color = if (editState.strokes.isNotEmpty()) Color.White else Color.White.copy(alpha = 0.4f),
                        )
                    }
                }
            } else if (cropPanelOpen) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CropAspect.entries.forEach { aspect ->
                        val selected = editState.cropAspect == aspect
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (selected) activeAccent else Color.White.copy(alpha = 0.14f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .clickable(role = Role.Button) {
                                    editState = editState.copy(cropAspect = aspect)
                                },
                        ) {
                            Text(
                                text = if (isJa) aspect.labelJa else aspect.labelEn,
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .widthIn(min = maxWidth)
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    EditorToolButton(
                        icon = RotateCwIcon,
                        label = if (isJa) "回転" else "Rotate",
                        active = false,
                        enabled = !applying,
                        onClick = {
                            val delta = if (editState.flipHorizontal) 270 else 90
                            editState = editState.copy(
                                rotationDegrees = (editState.rotationDegrees + delta) % 360,
                                strokes = rotateStrokesClockwise90(editState.strokes),
                            )
                        },
                    )
                    EditorToolButton(
                        icon = FlipHorizontalIcon,
                        label = if (isJa) "反転" else "Flip",
                        active = editState.flipHorizontal,
                        enabled = !applying,
                        onClick = {
                            editState = editState.copy(
                                flipHorizontal = !editState.flipHorizontal,
                                strokes = flipStrokesHorizontal(editState.strokes),
                            )
                        },
                    )
                    EditorToolButton(
                        icon = CropFrameIcon,
                        label = if (isJa) "トリミング" else "Crop",
                        active = cropPanelOpen || editState.cropAspect != CropAspect.ORIGINAL,
                        enabled = !applying,
                        onClick = {
                            penMode = false
                            cropPanelOpen = !cropPanelOpen
                        },
                    )
                    EditorToolButton(
                        icon = Icons.Filled.Edit,
                        label = if (isJa) "ペン" else "Pen",
                        active = penMode,
                        enabled = !applying,
                        onClick = {
                            cropPanelOpen = false
                            penMode = !penMode
                        },
                    )
                    EditorToolButton(
                        icon = Icons.Filled.Refresh,
                        label = if (isJa) "リセット" else "Reset",
                        active = false,
                        enabled = !applying && editState.hasChanges,
                        onClick = {
                            editState = ImageEditState()
                            activeStrokePoints = emptyList()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun EditorToolButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val tint = when {
        !enabled -> Color.White.copy(alpha = 0.38f)
        active -> MaterialTheme.colorScheme.primary
        else -> Color.White
    }
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            color = tint,
            fontSize = 11.sp,
            maxLines = 1,
        )
    }
}
