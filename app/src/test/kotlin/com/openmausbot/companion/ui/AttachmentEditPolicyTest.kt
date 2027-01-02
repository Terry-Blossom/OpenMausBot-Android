package com.openmausbot.companion.ui

import com.openmausbot.companion.core.AttachmentPolicy
import com.openmausbot.companion.core.PendingMessageAttachment
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

/** Issue #65 requirement 2: an edited attachment is validated before it replaces the draft. */
class AttachmentEditPolicyTest {
    private fun image(id: String, name: String, size: Int) = PendingMessageAttachment(
        id = id,
        data = ByteArray(size) { 1 },
        name = name,
        mime = "image/png",
        kind = PendingMessageAttachment.Kind.IMAGE,
    )

    private fun document(id: String, name: String, mime: String, size: Int) = PendingMessageAttachment(
        id = id,
        data = ByteArray(size) { 2 },
        name = name,
        mime = mime,
        kind = PendingMessageAttachment.Kind.FILE,
    )

    private val mib = 1_024 * 1_024

    @Test
    fun `accepted edit reports the replacement without mutating the draft list`() {
        val original = image("img-1", "Photo.png", 4)
        val doc = document("doc-1", "notes.pdf", "application/pdf", 10)
        val draft = listOf(original, doc)
        val edited = byteArrayOf(9, 8, 7, 6, 5)

        val decision = decideEditedAttachment(
            attachments = draft,
            targetId = "img-1",
            fallbackFilename = "ignored.png",
            editedBytes = edited,
            editedMime = "image/jpeg",
            isJa = true,
        )

        val accepted = assertIs<EditedAttachmentDecision.Accepted>(decision)
        assertEquals(0, accepted.index)
        assertEquals("Photo.jpg", accepted.filename)
        val replacement = assertNotNull(accepted.attachment)
        assertEquals("img-1", replacement.id)
        assertEquals("Photo.jpg", replacement.name)
        assertEquals("image/jpeg", replacement.mime)
        assertEquals(PendingMessageAttachment.Kind.IMAGE, replacement.kind)
        assertContentEquals(edited, replacement.data)
        assertSame(original, draft[0])
        assertEquals("Photo.png", draft[0].name)
        assertEquals("image/png", draft[0].mime)
        assertEquals(4, draft[0].data.size)
        assertEquals(2, draft.size)
    }

    @Test
    fun `edit exactly at the 10 MiB image limit is accepted`() {
        val draft = listOf(image("img-1", "Photo.jpg", 16))
        val edited = ByteArray(AttachmentPolicy.MAXIMUM_IMAGE_BYTES)

        val decision = decideEditedAttachment(draft, "img-1", "Photo.jpg", edited, "image/jpeg", isJa = false)

        val accepted = assertIs<EditedAttachmentDecision.Accepted>(decision)
        assertEquals("Photo.jpg", accepted.filename)
        assertEquals(AttachmentPolicy.MAXIMUM_IMAGE_BYTES, accepted.attachment?.data?.size)
    }

    @Test
    fun `edit one byte over the 10 MiB image limit is rejected with the localized error`() {
        val original = image("img-1", "Photo.png", 16)
        val draft = listOf(original)
        val edited = ByteArray(AttachmentPolicy.MAXIMUM_IMAGE_BYTES + 1)

        val ja = decideEditedAttachment(draft, "img-1", "Photo.png", edited, "image/jpeg", isJa = true)
        val rejectedJa = assertIs<EditedAttachmentDecision.Rejected>(ja)
        assertEquals(AttachmentPolicy.itemTooLarge("Photo.jpg", 10, isJa = true), rejectedJa.message)
        assertNull((ja as? EditedAttachmentDecision.Accepted)?.attachment)

        val en = decideEditedAttachment(draft, "img-1", "Photo.png", edited, "image/jpeg", isJa = false)
        val rejectedEn = assertIs<EditedAttachmentDecision.Rejected>(en)
        assertEquals(AttachmentPolicy.itemTooLarge("Photo.jpg", 10, isJa = false), rejectedEn.message)

        // Nothing was applied: the draft still holds the original bytes and name.
        assertEquals(16, original.data.size)
        assertEquals("Photo.png", original.name)
        assertEquals("image/png", original.mime)
    }

    @Test
    fun `edited image that pushes the total past 50 MiB is rejected as total too large`() {
        val original = image("img-1", "Photo.png", 16)
        val big = document("file-1", "big.pdf", "application/pdf", 25 * mib)
        val almostBig = document("file-2", "more.pdf", "application/pdf", 16 * mib + 1)
        val draft = listOf(original, big, almostBig)
        val edited = ByteArray(9 * mib)

        val decision = decideEditedAttachment(draft, "img-1", "Photo.png", edited, "image/jpeg", isJa = true)

        val rejected = assertIs<EditedAttachmentDecision.Rejected>(decision)
        assertEquals(AttachmentPolicy.totalTooLarge(isJa = true), rejected.message)
        assertEquals(AttachmentPolicy.totalTooLarge(isJa = false), (decideEditedAttachment(
            draft, "img-1", "Photo.png", edited, "image/jpeg", isJa = false,
        ) as EditedAttachmentDecision.Rejected).message)
        assertEquals(16, original.data.size)
        assertEquals("Photo.png", original.name)
        assertEquals("image/png", original.mime)
    }

    @Test
    fun `edited image that brings the total to exactly 50 MiB is accepted`() {
        val original = image("img-1", "Photo.png", 16)
        val big = document("file-1", "big.pdf", "application/pdf", 25 * mib)
        val rest = document("file-2", "more.pdf", "application/pdf", 16 * mib)
        val draft = listOf(original, big, rest)
        val edited = ByteArray(9 * mib)
        assertEquals(AttachmentPolicy.MAXIMUM_TOTAL_BYTES, 25 * mib + 16 * mib + 9 * mib)

        val decision = decideEditedAttachment(draft, "img-1", "Photo.png", edited, "image/jpeg", isJa = true)

        val accepted = assertIs<EditedAttachmentDecision.Accepted>(decision)
        assertEquals(0, accepted.index)
        assertEquals("Photo.jpg", accepted.filename)
        assertEquals(9 * mib, accepted.attachment?.data?.size)
    }

    @Test
    fun `missing target falls back to the preview filename without touching the draft`() {
        val draft = listOf(image("img-1", "Photo.png", 4))

        val decision = decideEditedAttachment(
            attachments = draft,
            targetId = "gone",
            fallbackFilename = "downloaded.webp",
            editedBytes = byteArrayOf(1),
            editedMime = "image/jpeg",
            isJa = false,
        )

        val accepted = assertIs<EditedAttachmentDecision.Accepted>(decision)
        assertEquals(-1, accepted.index)
        assertNull(accepted.attachment)
        assertEquals("downloaded.jpg", accepted.filename)
        assertEquals("Photo.png", draft[0].name)
    }
}
