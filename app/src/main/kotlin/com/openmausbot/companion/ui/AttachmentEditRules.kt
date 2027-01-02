package com.openmausbot.companion.ui

import com.openmausbot.companion.core.AttachmentPolicy
import com.openmausbot.companion.core.AttachmentPolicyException
import com.openmausbot.companion.core.PendingMessageAttachment

/** Outcome of checking an applied image edit against the composer's attachment policy. */
internal sealed interface EditedAttachmentDecision {
    /** The edited image passed validation; [index] is -1 when no draft item matched. */
    data class Accepted(
        val index: Int,
        val attachment: PendingMessageAttachment?,
        val filename: String,
    ) : EditedAttachmentDecision

    /** Validation failed with the localized sentence the editor should show. */
    data class Rejected(val message: String) : EditedAttachmentDecision
}

internal fun replaceImageExtension(name: String, newExt: String): String {
    val dot = name.lastIndexOf('.')
    val base = if (dot > 0) name.substring(0, dot) else name
    return "$base.$newExt"
}

/**
 * Builds the attachment an applied image edit would produce, validates the
 * whole candidate list (per-item 10 MiB and combined 50 MiB limits included),
 * and reports either the accepted replacement or the localized error. Nothing
 * is mutated here: the caller applies [EditedAttachmentDecision.Accepted.attachment]
 * only after this returns, so a rejection leaves the draft and preview intact.
 */
internal fun decideEditedAttachment(
    attachments: List<PendingMessageAttachment>,
    targetId: String?,
    fallbackFilename: String,
    editedBytes: ByteArray,
    editedMime: String,
    isJa: Boolean,
): EditedAttachmentDecision {
    val normalizedMime = AttachmentPolicy.normalizedMime(editedMime)
    val ext = AttachmentImportRules.extensionForImageMime(normalizedMime)
    val index = if (targetId == null) -1 else attachments.indexOfFirst { it.id == targetId }
    if (index < 0) {
        return try {
            AttachmentPolicy.validate(attachments)
            EditedAttachmentDecision.Accepted(
                index = -1,
                attachment = null,
                filename = replaceImageExtension(fallbackFilename, ext),
            )
        } catch (error: AttachmentPolicyException) {
            EditedAttachmentDecision.Rejected(error.localizedError(isJa))
        }
    }
    val old = attachments[index]
    val nextName = replaceImageExtension(old.name, ext)
    val replacement = PendingMessageAttachment(
        id = old.id,
        data = editedBytes,
        name = nextName,
        mime = normalizedMime,
        kind = old.kind,
    )
    val candidates = attachments.toMutableList().apply { this[index] = replacement }
    return try {
        AttachmentPolicy.validate(candidates)
        EditedAttachmentDecision.Accepted(
            index = index,
            attachment = replacement,
            filename = nextName,
        )
    } catch (error: AttachmentPolicyException) {
        EditedAttachmentDecision.Rejected(error.localizedError(isJa))
    }
}
