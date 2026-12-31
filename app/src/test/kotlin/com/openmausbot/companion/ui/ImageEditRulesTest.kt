package com.openmausbot.companion.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ImageEditRulesTest {
    @Test
    fun `center crop rect returns full bounds for original aspect`() {
        assertEquals(
            CropRect(0, 0, 1600, 900),
            computeCenterCropRect(1600, 900, CropAspect.ORIGINAL.ratio),
        )
    }

    @Test
    fun `center crop rect computes centered bounds for all preset aspects`() {
        assertEquals(
            CropRect(350, 0, 900, 900),
            computeCenterCropRect(1600, 900, CropAspect.SQUARE.ratio),
        )
        assertEquals(
            CropRect(0, 350, 900, 900),
            computeCenterCropRect(900, 1600, CropAspect.SQUARE.ratio),
        )
        assertEquals(
            CropRect(0, 0, 1600, 1200),
            computeCenterCropRect(1600, 1200, CropAspect.FOUR_THREE.ratio),
        )
        assertEquals(
            CropRect(0, 125, 1000, 750),
            computeCenterCropRect(1000, 1000, CropAspect.FOUR_THREE.ratio),
        )
        assertEquals(
            CropRect(0, 150, 1600, 900),
            computeCenterCropRect(1600, 1200, CropAspect.SIXTEEN_NINE.ratio),
        )
        assertEquals(
            CropRect(547, 0, 506, 900),
            computeCenterCropRect(1600, 900, CropAspect.NINE_SIXTEEN.ratio),
        )
    }

    @Test
    fun `center crop rect clamps invalid dimensions and ratios to at least 1x1`() {
        assertEquals(CropRect(0, 0, 1, 1), computeCenterCropRect(0, 0, CropAspect.SQUARE.ratio))
        assertEquals(CropRect(0, 0, 1, 1), computeCenterCropRect(-10, -5, CropAspect.SIXTEEN_NINE.ratio))
        assertEquals(CropRect(0, 499, 1, 1), computeCenterCropRect(1, 1000, CropAspect.SIXTEEN_NINE.ratio))
        assertEquals(CropRect(499, 0, 1, 1), computeCenterCropRect(1000, 1, CropAspect.NINE_SIXTEEN.ratio))
        assertEquals(CropRect(0, 0, 800, 600), computeCenterCropRect(800, 600, 0f))
        assertEquals(CropRect(0, 0, 800, 600), computeCenterCropRect(800, 600, -1f))
        assertEquals(CropRect(0, 0, 800, 600), computeCenterCropRect(800, 600, Float.NaN))
    }

    @Test
    fun `image edit state tracks changes and wraps rotation at 360`() {
        val clean = ImageEditState()
        assertFalse(clean.hasChanges)
        assertEquals(0, clean.normalizedRotation)

        assertTrue(clean.copy(rotationDegrees = 90).hasChanges)
        assertTrue(clean.copy(rotationDegrees = 180).hasChanges)
        assertTrue(clean.copy(rotationDegrees = 270).hasChanges)
        assertFalse(clean.copy(rotationDegrees = 360).hasChanges)
        assertFalse(clean.copy(rotationDegrees = -360).hasChanges)

        assertEquals(90, rotateNormalizedRotation90(0))
        assertEquals(180, rotateNormalizedRotation90(90))
        assertEquals(270, rotateNormalizedRotation90(180))
        assertEquals(0, rotateNormalizedRotation90(270))

        assertTrue(clean.copy(flipHorizontal = true).hasChanges)
        assertTrue(clean.copy(cropAspect = CropAspect.SQUARE).hasChanges)
        assertTrue(
            clean.copy(
                strokes = listOf(
                    EditStroke(
                        points = listOf(NormalizedPoint(0.2f, 0.3f)),
                        colorArgb = EDIT_PEN_COLORS.first(),
                    ),
                ),
            ).hasChanges,
        )
    }

    @Test
    fun `edit pen colors expose expected four presets`() {
        assertEquals(
            listOf(0xFFFF3B30L, 0xFFFFCC00L, 0xFF0A84FFL, 0xFFFFFFFFL),
            EDIT_PEN_COLORS,
        )
    }

    @Test
    fun `horizontal reply swipe rejects vertical diagonal and below-slop drags`() {
        val slop = 8f

        // Pure vertical scroll
        assertFalse(isHorizontalReplySwipe(totalDx = 0f, totalDy = 40f, touchSlop = slop))
        assertTrue(isVerticalScrollGesture(totalDx = 0f, totalDy = 40f, touchSlop = slop))

        // 45-degree diagonal
        assertFalse(isHorizontalReplySwipe(totalDx = 30f, totalDy = 30f, touchSlop = slop))
        assertFalse(isHorizontalReplySwipe(totalDx = -30f, totalDy = -30f, touchSlop = slop))
        assertTrue(isVerticalScrollGesture(totalDx = 30f, totalDy = 30f, touchSlop = slop))

        // Exact 1.6x boundary is still rejected as horizontal swipe
        assertFalse(isHorizontalReplySwipe(totalDx = 16f, totalDy = 10f, touchSlop = slop))
        assertTrue(isVerticalScrollGesture(totalDx = 16f, totalDy = 10f, touchSlop = slop))

        // Below touch slop
        assertFalse(isHorizontalReplySwipe(totalDx = 8f, totalDy = 0f, touchSlop = slop))
        assertFalse(isHorizontalReplySwipe(totalDx = 5f, totalDy = 1f, touchSlop = slop))
        assertFalse(isVerticalScrollGesture(totalDx = 5f, totalDy = 1f, touchSlop = slop))

        // Slight-angle horizontal swipe in both directions
        assertTrue(isHorizontalReplySwipe(totalDx = 25f, totalDy = 10f, touchSlop = slop))
        assertTrue(isHorizontalReplySwipe(totalDx = -25f, totalDy = 10f, touchSlop = slop))
        assertFalse(isVerticalScrollGesture(totalDx = 25f, totalDy = 10f, touchSlop = slop))
    }
}
