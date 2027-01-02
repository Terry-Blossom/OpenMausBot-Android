package com.openmausbot.companion.ui

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Issue #65 requirement 4: stroke coordinates live in full-image space across crop changes. */
class ImageEditProjectionTest {
    private fun assertPointClose(expected: NormalizedPoint, actual: NormalizedPoint, eps: Float = 1e-4f) {
        assertTrue(
            abs(expected.x - actual.x) <= eps && abs(expected.y - actual.y) <= eps,
            "expected $expected but was $actual",
        )
    }

    private fun assertWindowClose(expected: CropWindow, actual: CropWindow, eps: Float = 1e-4f) {
        assertTrue(
            abs(expected.left - actual.left) <= eps &&
                abs(expected.top - actual.top) <= eps &&
                abs(expected.width - actual.width) <= eps &&
                abs(expected.height - actual.height) <= eps,
            "expected $expected but was $actual",
        )
    }

    @Test
    fun `crop window expresses the center crop rect as fractions of the full image`() {
        assertWindowClose(CropWindow(0f, 0f, 1f, 1f), computeCropWindow(200, 100, null))
        // computeCenterCropRect(200, 100, 1f) = (50, 0, 100, 100)
        assertWindowClose(CropWindow(0.25f, 0f, 0.5f, 1f), computeCropWindow(200, 100, 1f))
        // computeCenterCropRect(200, 100, 16:9) = (11, 0, 178, 100)
        assertWindowClose(CropWindow(0.055f, 0f, 0.89f, 1f), computeCropWindow(200, 100, 16f / 9f))
        // computeCenterCropRect(100, 200, 1f) = (0, 50, 100, 100)
        assertWindowClose(CropWindow(0f, 0.25f, 1f, 0.5f), computeCropWindow(100, 200, 1f))
        // Invalid sizes fall back to the same clamped 1x1 crop the renderer uses.
        assertWindowClose(CropWindow(0f, 0f, 1f, 1f), computeCropWindow(0, 0, 0.5f))
    }

    @Test
    fun `preview and full coordinates round trip for every crop aspect`() {
        val fullWidth = 1600
        val fullHeight = 900
        val points = listOf(
            NormalizedPoint(0f, 0f),
            NormalizedPoint(0.123f, 0.456f),
            NormalizedPoint(0.5f, 0.5f),
            NormalizedPoint(1f, 1f),
        )
        for (aspect in CropAspect.entries) {
            val window = computeCropWindow(fullWidth, fullHeight, aspect.ratio)
            for (point in points) {
                val full = croppedToFullNormalized(point, window)
                assertPointClose(point, fullToCroppedNormalized(full, window))
                val roundTripped = fullToCroppedNormalized(croppedToFullNormalized(point, window), window)
                assertPointClose(point, roundTripped)
            }
        }
    }

    @Test
    fun `changing crop aspect keeps a stroke anchored to the same full-image spot`() {
        val fullWidth = 200
        val fullHeight = 100
        val original = computeCropWindow(fullWidth, fullHeight, CropAspect.ORIGINAL.ratio)
        val square = computeCropWindow(fullWidth, fullHeight, CropAspect.SQUARE.ratio)
        val wide = computeCropWindow(fullWidth, fullHeight, CropAspect.SIXTEEN_NINE.ratio)

        // Pen input at (0.2, 0.3) of the original preview is stored in full space.
        val previewPoint = NormalizedPoint(0.2f, 0.3f)
        val storedFull = croppedToFullNormalized(previewPoint, original)
        assertPointClose(NormalizedPoint(0.2f, 0.3f), storedFull)

        // Switch to 1:1: the same spot now projects outside the left crop edge,
        // unclamped, so it is clipped instead of being pinned to x = 0.
        val inSquare = fullToCroppedNormalized(storedFull, square)
        assertTrue(inSquare.x < 0f, "expected a negative projected x, got ${inSquare.x}")
        assertTrue(abs(inSquare.x - (-0.1f)) <= 1e-4f, "expected x -0.1, got ${inSquare.x}")
        assertTrue(abs(inSquare.y - 0.3f) <= 1e-4f, "expected y 0.3, got ${inSquare.y}")

        // Switch to 16:9: the projection moves, but the stored full point is the same.
        val inWide = fullToCroppedNormalized(storedFull, wide)
        assertPointClose(NormalizedPoint((0.2f - 0.055f) / 0.89f, 0.3f), inWide)
        assertPointClose(storedFull, croppedToFullNormalized(inWide, wide))

        // Back to Original: the stroke is exactly where it was drawn.
        assertPointClose(previewPoint, fullToCroppedNormalized(storedFull, original))
    }

    @Test
    fun `projection never clamps points that cross the crop boundary`() {
        val square = CropWindow(left = 0.25f, top = 0f, width = 0.5f, height = 1f)
        val leftOutside = fullToCroppedNormalized(NormalizedPoint(0.1f, 0.5f), square)
        assertPointClose(NormalizedPoint(-0.3f, 0.5f), leftOutside)
        val rightOutside = fullToCroppedNormalized(NormalizedPoint(0.9f, 0.5f), square)
        assertPointClose(NormalizedPoint(1.3f, 0.5f), rightOutside)
        val topWindow = CropWindow(left = 0f, top = 0.25f, width = 1f, height = 0.5f)
        assertPointClose(
            NormalizedPoint(0.5f, -0.5f),
            fullToCroppedNormalized(NormalizedPoint(0.5f, 0f), topWindow),
        )
        assertPointClose(
            NormalizedPoint(0.5f, 1.5f),
            fullToCroppedNormalized(NormalizedPoint(0.5f, 1f), topWindow),
        )
    }

    @Test
    fun `rotation and flip transform full-space strokes and stay aligned through a crop change`() {
        val stroke = EditStroke(
            points = listOf(NormalizedPoint(0.7f, 0.3f), NormalizedPoint(0.9f, 0.3f)),
            colorArgb = EDIT_PEN_COLORS.first(),
        )
        val rotated = rotateStrokesClockwise90(listOf(stroke)).single()
        assertEquals(2, rotated.points.size)
        assertPointClose(NormalizedPoint(0.7f, 0.7f), rotated.points[0])
        assertPointClose(NormalizedPoint(0.7f, 0.9f), rotated.points[1])
        assertTrue(rotated.points.all { it.x in 0f..1f && it.y in 0f..1f })

        // Rotated image is 100x200; a 1:1 crop keeps x full and y 0.25..0.75.
        val squareAfterRotation = computeCropWindow(100, 200, CropAspect.SQUARE.ratio)
        assertWindowClose(CropWindow(0f, 0.25f, 1f, 0.5f), squareAfterRotation)
        assertPointClose(
            NormalizedPoint(0.7f, 0.9f),
            fullToCroppedNormalized(rotated.points[0], squareAfterRotation),
        )
        assertPointClose(
            rotated.points[0],
            croppedToFullNormalized(fullToCroppedNormalized(rotated.points[0], squareAfterRotation), squareAfterRotation),
        )

        val flipped = flipStrokesHorizontal(rotated.points.map { listOf(it) }.let { groups ->
            listOf(EditStroke(groups.first(), stroke.colorArgb))
        }).single()
        assertPointClose(NormalizedPoint(0.3f, 0.7f), flipped.points[0])
        assertPointClose(
            NormalizedPoint(0.3f, 0.9f),
            fullToCroppedNormalized(flipped.points[0], squareAfterRotation),
        )

        // Flipping again and rotating four times returns every point to its origin.
        var points = flipped.points
        repeat(4) { points = rotateStrokesClockwise90(listOf(EditStroke(points, stroke.colorArgb))).single().points }
        assertPointClose(NormalizedPoint(0.3f, 0.7f), points[0])
        val unflipped = flipStrokesHorizontal(listOf(EditStroke(points, stroke.colorArgb))).single()
        assertPointClose(rotated.points[0], unflipped.points[0])
        assertFalse(rotated.points.isEmpty())
    }
}
