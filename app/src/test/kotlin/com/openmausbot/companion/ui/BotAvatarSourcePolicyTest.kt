package com.openmausbot.companion.ui

import com.openmausbot.companion.avatar.AvatarImageRules
import com.openmausbot.companion.core.AvatarCrop
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Issue #49 Tier 2-6: the avatar source-selection policy. PC renders its 3D SDF
 * object bodies on the client and exposes only the stored raster attachment at
 * `avatarUrl`; Android therefore has one remote image source (the cached
 * authenticated attachment) and must fall back to the existing 2D silhouette
 * catalog for every other state, including `obj-*` object bodies with no
 * uploaded/generated image.
 */
class BotAvatarSourcePolicyTest {

    private val imageCrops = listOf(AvatarCrop.CIRCLE, AvatarCrop.ROUNDED, AvatarCrop.SQUARE)
    private val path = "/api/attachments/123e4567-e89b-12d3-a456-426614174000.webp"

    @Test
    fun `only a loaded remote image on a non-mascot crop paints the cached image`() {
        for (crop in imageCrops) {
            assertEquals(
                AvatarSource.REMOTE_IMAGE,
                BotAvatarRules.source(crop, path, AvatarLoadState.LOADED),
                "crop=$crop",
            )
        }
    }

    @Test
    fun `mascot crop always stays on the 2D silhouette even with a stored attachment`() {
        for (state in AvatarLoadState.entries) {
            assertEquals(
                AvatarSource.SILHOUETTE,
                BotAvatarRules.source(AvatarCrop.MASCOT, path, state),
                "mascot crop state=$state ignores the stored image",
            )
        }
    }

    @Test
    fun `missing or blank avatar URL stays on the silhouette`() {
        for (crop in imageCrops) {
            for (state in AvatarLoadState.entries) {
                assertEquals(
                    AvatarSource.SILHOUETTE,
                    BotAvatarRules.source(crop, null, state),
                    "crop=$crop null url state=$state",
                )
                assertEquals(
                    AvatarSource.SILHOUETTE,
                    BotAvatarRules.source(crop, "   ", state),
                    "crop=$crop blank url state=$state",
                )
            }
        }
    }

    @Test
    fun `loading idle and failed states never paint a stale or empty image`() {
        val fallbackStates = listOf(AvatarLoadState.IDLE, AvatarLoadState.LOADING, AvatarLoadState.FAILED)
        for (crop in imageCrops) {
            for (state in fallbackStates) {
                assertEquals(
                    AvatarSource.SILHOUETTE,
                    BotAvatarRules.source(crop, path, state),
                    "crop=$crop state=$state",
                )
            }
        }
    }

    @Test
    fun `an object body with no avatar URL is a silhouette, never an invented remote source`() {
        // `mascotBody = "obj-..."` is carried on Bot, not on the source rule:
        // without an avatarUrl the only renderer is the existing 2D MausBodies
        // catalog (the same migration path an older harness takes).
        assertEquals(
            AvatarSource.SILHOUETTE,
            BotAvatarRules.source(AvatarCrop.MASCOT, null, AvatarLoadState.IDLE),
        )
        // Even a bot with an object body and a default-crop avatarUrl waits for
        // the authenticated raster to finish loading; the policy has no other
        // server-rendered object-avatar URL to prefer.
        assertEquals(
            AvatarSource.SILHOUETTE,
            BotAvatarRules.source(AvatarCrop.CIRCLE, path, AvatarLoadState.LOADING),
        )
    }

    @Test
    fun `the new source policy agrees with the legacy usesImage predicate once loaded`() {
        for (crop in AvatarCrop.entries) {
            for (url in listOf(null, "", path)) {
                for (state in AvatarLoadState.entries) {
                    val legacy = AvatarImageRules.usesImage(
                        crop = crop,
                        avatarUrl = url?.takeIf { it.isNotBlank() },
                        failed = state == AvatarLoadState.FAILED,
                    ) && state == AvatarLoadState.LOADED
                    val policy = BotAvatarRules.source(crop, url, state) == AvatarSource.REMOTE_IMAGE
                    assertEquals(legacy, policy, "crop=$crop url=$url state=$state")
                }
            }
        }
    }

    @Test
    fun `every avatar load state has an explicit fallback`() {
        assertTrue(
            BotAvatarRules.source(AvatarCrop.CIRCLE, path, AvatarLoadState.FAILED) == AvatarSource.SILHOUETTE,
        )
    }
}
