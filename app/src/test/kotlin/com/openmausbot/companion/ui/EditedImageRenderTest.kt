package com.openmausbot.companion.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Issue #65 requirement 4 through the real renderer: strokes are stored on the
 * full image and projected into the crop window when [renderEditedImage] runs.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditedImageRenderTest {
    private val redStroke = EDIT_PEN_COLORS.first()

    private fun transparentPng(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.TRANSPARENT)
        val out = ByteArrayOutputStream()
        assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
        bitmap.recycle()
        return out.toByteArray()
    }

    private fun render(source: ByteArray, edit: ImageEditState): Bitmap {
        val rendered = renderEditedImage(source, "image/png", edit)
        assertNotNull(rendered, "renderEditedImage returned null")
        val (bytes, mime) = rendered
        assertEquals("image/png", mime)
        return assertNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
    }

    private fun assertStrokePixel(bitmap: Bitmap, x: Int, y: Int) {
        val pixel = bitmap.getPixel(x, y)
        val alpha = Color.alpha(pixel)
        val red = Color.red(pixel)
        val green = Color.green(pixel)
        val blue = Color.blue(pixel)
        assertTrue(
            alpha > 200 && red > 180 && green < 130 && blue < 130,
            "expected the red stroke at ($x, $y) but was #${Integer.toHexString(pixel)}",
        )
    }

    private fun assertClearPixel(bitmap: Bitmap, x: Int, y: Int) {
        val pixel = bitmap.getPixel(x, y)
        assertEquals(
            0,
            Color.alpha(pixel),
            "expected no stroke at ($x, $y) but was #${Integer.toHexString(pixel)}",
        )
    }

    @Test
    fun `dot stroke renders at its full-image position with original crop`() {
        val source = transparentPng(200, 200)
        val edit = ImageEditState(
            strokes = listOf(EditStroke(listOf(NormalizedPoint(0.25f, 0.25f)), redStroke)),
        )

        val output = render(source, edit)

        assertEquals(200, output.width)
        assertEquals(200, output.height)
        assertStrokePixel(output, 50, 50)
        assertClearPixel(output, 150, 50)
        assertClearPixel(output, 50, 150)
        output.recycle()
    }

    @Test
    fun `square crop projects strokes and clips the part outside the crop window`() {
        val source = transparentPng(200, 100)
        val edit = ImageEditState(
            cropAspect = CropAspect.SQUARE,
            strokes = listOf(
                // Full px (50,50) -> (100,50); the square crop covers x 50..150,
                // so this becomes cropped px (0,50) -> (50,50), not (25..50).
                EditStroke(
                    listOf(NormalizedPoint(0.25f, 0.5f), NormalizedPoint(0.5f, 0.5f)),
                    redStroke,
                ),
                // Entirely left of the square crop: projected to x -40..-10 px.
                // Clamping it to the border would paint a visible line at x = 0.
                EditStroke(
                    listOf(NormalizedPoint(0.05f, 0.2f), NormalizedPoint(0.2f, 0.2f)),
                    redStroke,
                ),
            ),
        )

        val output = render(source, edit)

        assertEquals(100, output.width)
        assertEquals(100, output.height)
        assertStrokePixel(output, 5, 50)
        assertStrokePixel(output, 25, 50)
        assertStrokePixel(output, 45, 50)
        assertClearPixel(output, 80, 50)
        // The clamped-away stroke must not appear along the left edge.
        assertClearPixel(output, 2, 20)
        assertClearPixel(output, 12, 20)
        output.recycle()
    }

    @Test
    fun `rotation and flip strokes render at the transformed position inside the crop`() {
        val source = transparentPng(200, 100)
        val original = EditStroke(listOf(NormalizedPoint(0.7f, 0.3f)), redStroke)
        val edit = ImageEditState(
            rotationDegrees = 90,
            flipHorizontal = true,
            cropAspect = CropAspect.SQUARE,
            strokes = flipStrokesHorizontal(rotateStrokesClockwise90(listOf(original))),
        )

        val output = render(source, edit)

        // 200x100 -> rotated and flipped 100x200; square crop keeps y 50..150.
        // Full point (0.3, 0.7) -> px (30, 140) -> cropped px (30, 90).
        assertEquals(100, output.width)
        assertEquals(100, output.height)
        assertStrokePixel(output, 30, 90)
        // Without the flip it would be at x = 70; without rotation, at (90, 30).
        assertClearPixel(output, 70, 90)
        assertClearPixel(output, 90, 30)
        output.recycle()
    }

    @Test
    fun `changing only the crop ratio keeps a dot on the same picture spot`() {
        val source = transparentPng(200, 100)
        val stroke = EditStroke(listOf(NormalizedPoint(0.5f, 0.5f)), redStroke)

        // Original preview: the dot sits at the centre (100, 50).
        val original = render(source, ImageEditState(strokes = listOf(stroke)))
        assertEquals(200, original.width)
        assertEquals(100, original.height)
        assertStrokePixel(original, 100, 50)
        original.recycle()

        // Square crop keeps the centre column 50..150; the same full point is
        // still the centre of the cropped output (50, 50).
        val square = render(source, ImageEditState(cropAspect = CropAspect.SQUARE, strokes = listOf(stroke)))
        assertEquals(100, square.width)
        assertEquals(100, square.height)
        assertStrokePixel(square, 50, 50)
        assertClearPixel(square, 15, 50)
        square.recycle()

        // 16:9 crop (11, 0, 178, 100): full x 0.5 -> (100 - 11) px of 178.
        val wide = render(source, ImageEditState(cropAspect = CropAspect.SIXTEEN_NINE, strokes = listOf(stroke)))
        assertEquals(178, wide.width)
        assertEquals(100, wide.height)
        assertStrokePixel(wide, 89, 50)
        assertClearPixel(wide, 20, 50)
        wide.recycle()
    }
}
