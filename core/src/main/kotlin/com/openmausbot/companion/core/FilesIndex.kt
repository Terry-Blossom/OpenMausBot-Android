package com.openmausbot.companion.core

import kotlinx.serialization.Serializable

/**
 * One file or image a conversation can hand back through its message's
 * authenticated file route (`POST /api/threads/:threadId/messages/:messageId/file`).
 *
 * There is no general "list this computer's folders" endpoint a paired phone may
 * call: the `/api/sync/…` routes are the desktop's own Cloud sync API (owner-admin only) and
 * the device-facing allowlist in the computer refuses it. The files a phone can
 * actually discover are the ones its conversations already carry, so this model
 * is the inventory the Files screen renders.
 */
data class TranscriptFile(
    /** Stable within a session: the conversation and computer path it belongs to. */
    val key: String,
    val threadId: String,
    val messageId: String,
    /** The computer-local path carried by the attachment, untouched. */
    val path: String,
    val name: String,
    val kind: TranscriptFileKind,
    /** Epoch milliseconds of the message that carries this file. */
    val at: Double,
    /** The bot or room the file belongs to; empty when the fleet does not name the thread. */
    val conversation: String,
    /** True when a bot attached or generated it, false when the person shared it. */
    val fromBot: Boolean,
)

enum class TranscriptFileKind { DOCUMENT, IMAGE }

/** One entry in a folder a message linked, as the scoped file route lists it. */
@Serializable
data class MessageFolderEntry(
    val name: String,
    val bytes: Long = 0,
    val mime: String = "application/octet-stream",
)

/**
 * `POST /api/threads/:threadId/messages/:messageId/file` with
 * `{ "path": …, "listFolder": true }`. The server marks it with
 * `x-openmausbot-folder: 1`; folder listings contain files only (subfolders are
 * skipped by the server) and at most 200 entries.
 */
@Serializable
data class MessageFolderListing(
    val name: String = "",
    val entries: List<MessageFolderEntry> = emptyList(),
    val truncated: Boolean = false,
)

/**
 * Collects the files conversations can hand back on this phone. Pure: the
 * transcript and fleet come from [CompanionState] and no network is touched.
 */
object FilesIndex {
    fun collect(state: CompanionState): List<TranscriptFile> =
        collect(state.messages, conversationNames(state))

    fun collect(
        messages: Map<String, List<Message>>,
        conversationNames: Map<String, String> = emptyMap(),
    ): List<TranscriptFile> {
        val found = LinkedHashMap<String, TranscriptFile>()
        for ((threadId, transcript) in messages) {
            for (message in transcript) {
                for (candidate in candidates(message)) {
                    if (!downloadable(candidate.path)) continue
                    val key = "$threadId\u0000${candidate.path}"
                    val next = TranscriptFile(
                        key = key,
                        threadId = threadId,
                        messageId = message.id,
                        path = candidate.path,
                        name = candidate.name,
                        kind = candidate.kind,
                        at = message.at,
                        conversation = conversationNames[threadId].orEmpty(),
                        fromBot = message.role == Message.Role.BOT,
                    )
                    val known = found[key]
                    if (known == null || next.at > known.at) found[key] = next
                }
            }
        }
        return found.values.sortedWith(
            compareByDescending<TranscriptFile> { it.at }
                .thenBy { it.name.lowercase() }
                .thenBy { it.key },
        )
    }

    /** Display names per conversation thread, for the file rows' second line. */
    fun conversationNames(state: CompanionState): Map<String, String> {
        val names = LinkedHashMap<String, String>()
        state.bots.forEach { bot ->
            names.putIfAbsent(bot.threadId, bot.name)
            bot.tasks.orEmpty().forEach { task -> names.putIfAbsent(task.threadId, bot.name) }
        }
        state.rooms.forEach { room ->
            names.putIfAbsent(room.threadId, room.name)
            room.tasks.orEmpty().forEach { task -> names.putIfAbsent(task.threadId, room.name) }
        }
        return names
    }

    private data class Candidate(val name: String, val path: String, val kind: TranscriptFileKind)

    private fun candidates(message: Message): List<Candidate> = when {
        message.role == Message.Role.BOT -> buildList {
            message.attachedFiles.forEach { attachment ->
                add(Candidate(attachment.name, attachment.path, TranscriptFileKind.DOCUMENT))
            }
            message.generatedImages.forEach { attachment ->
                add(Candidate(attachment.name, attachment.path, TranscriptFileKind.IMAGE))
            }
        }
        // A person's line carries attachments as transport tags in its text. Peer
        // asks and incident projections look like USER lines but are another bot's
        // words, so only a real user-authored line contributes.
        message.isUserAuthored && message.kind == Message.Kind.TEXT -> builtFromUserTags(message)
        else -> emptyList()
    }

    private fun builtFromUserTags(message: Message): List<Candidate> =
        AttachedMessageContent.parse(message.text.orEmpty()).attachments.mapNotNull { attachment ->
            when (attachment.kind) {
                DisplayedMessageAttachment.Kind.FILE -> Candidate(
                    attachment.name,
                    attachment.path,
                    TranscriptFileKind.DOCUMENT,
                )
                DisplayedMessageAttachment.Kind.IMAGE -> Candidate(
                    attachment.name,
                    attachment.path,
                    TranscriptFileKind.IMAGE,
                )
                // Voice notes are audio, not files this screen lists.
                DisplayedMessageAttachment.Kind.AUDIO -> null
            }
        }

    /**
     * Only a path the file route can resolve is listed. Absolute desktop paths
     * and relative workspace paths qualify; URLs, custom schemes and blank paths
     * do not. The same rule [LocalMessageLink.resolve] uses before a download.
     */
    private fun downloadable(path: String): Boolean =
        path.isNotBlank() && LocalMessageLink.resolve(path) is LocalMessageLink.DesktopFile
}
