package com.openmausbot.companion.ui

import com.openmausbot.companion.core.APIError
import com.openmausbot.companion.core.Bot
import com.openmausbot.companion.core.CompanionClient
import com.openmausbot.companion.core.CompanionEndpointKind
import com.openmausbot.companion.core.Connection
import com.openmausbot.companion.core.ConnectionAdvice
import com.openmausbot.companion.core.Fleet
import com.openmausbot.companion.core.MessageDestination
import com.openmausbot.companion.core.Room
import java.net.URI

/**
 * The portable rules of inbound share — the Android half of
 * `ios/ShareExtension/ShareViewModel.swift` and `ShareItemLoader.swift`.
 *
 * Copying bytes and talking to ContentResolver stay in the sharing package.
 * What may be sent, where it may go, and the words the user sees when it
 * cannot, live here so the tests do not have to construct an Intent.
 */
object SharePolicy {
    const val MAXIMUM_ITEMS = 4
    const val MAXIMUM_TEXT_CHARACTERS = 100_000
    const val MAXIMUM_INSTRUCTION_CHARACTERS = 20_000
    const val MAXIMUM_TOTAL_ATTACHMENT_BYTES = 50 * 1_024 * 1_024
    const val MAXIMUM_IMAGE_BYTES = 10 * 1_024 * 1_024
    const val MAXIMUM_FILE_BYTES = CompanionClient.SHARE_FILE_MAX_BYTES
    const val MAXIMUM_URL_BYTES = 8_192

    val IMAGE_MIMES = setOf("image/png", "image/jpeg", "image/gif", "image/webp")
    val DOCUMENT_MIMES = setOf(
        "text/plain", "text/markdown", "text/csv", "text/tab-separated-values",
        "application/json", "application/pdf", "application/rtf", "text/rtf",
        "application/msword",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.ms-excel",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/vnd.ms-powerpoint",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "application/vnd.oasis.opendocument.text",
        "application/vnd.oasis.opendocument.spreadsheet",
        "application/vnd.oasis.opendocument.presentation",
    )

    enum class StreamKind { IMAGE, FILE, URL, TEXT, IGNORE }

    data class ShareComputer(
        val id: String,
        val name: String,
        val routeLabel: String,
    )

    data class ShareDestination(
        val id: String,
        val name: String,
        val subtitle: String,
        val kind: Kind,
        val latestActivity: Double,
        val supportsImages: Boolean,
        val destination: MessageDestination,
    ) {
        enum class Kind { BOT, CHANNEL }
    }

    data class SharePreview(
        val textCount: Int = 0,
        val linkCount: Int = 0,
        val attachmentNames: List<String> = emptyList(),
        val imageCount: Int = 0,
        val ignoredCount: Int = 0,
    ) {
        val isEmpty: Boolean
            get() = textCount == 0 && linkCount == 0 && attachmentNames.isEmpty()
    }

    fun classifyStream(mime: String?, fileName: String?): StreamKind {
        val normalized = mime?.lowercase()?.substringBefore(';')?.trim().orEmpty()
        if (normalized in IMAGE_MIMES || (normalized.startsWith("image/") && normalized != "image/svg+xml")) {
            return StreamKind.IMAGE
        }
        val inferred = fileName?.substringAfterLast('.', "")?.lowercase()?.let(::mimeForExtension)
        if (inferred in IMAGE_MIMES) return StreamKind.IMAGE
        if (normalized == "text/x-uri" || normalized == "text/uri-list") return StreamKind.URL
        if (normalized in DOCUMENT_MIMES || inferred in DOCUMENT_MIMES) return StreamKind.FILE
        if (normalized.startsWith("text/")) {
            // Source code and HTML arrive as text/* but are files worth keeping
            // whole; only extension-less text streams stay chat text.
            return if (hasFileExtension(fileName)) StreamKind.FILE else StreamKind.TEXT
        }
        return StreamKind.FILE
    }

    /** True when [fileName] ends with a real extension such as `.html` or `.py`. */
    internal fun hasFileExtension(fileName: String?): Boolean {
        val name = fileName?.trim().orEmpty()
        val dot = name.lastIndexOf('.')
        return dot > 0 && dot < name.lastIndex && name.substring(dot + 1).isNotBlank()
    }

    fun mimeForExtension(extension: String): String? = when (extension.lowercase()) {
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "svg" -> "image/svg+xml"
        "txt" -> "text/plain"
        "md" -> "text/markdown"
        "csv" -> "text/csv"
        "tsv" -> "text/tab-separated-values"
        "json" -> "application/json"
        "pdf" -> "application/pdf"
        "rtf" -> "application/rtf"
        "doc" -> "application/msword"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "xls" -> "application/vnd.ms-excel"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "ppt" -> "application/vnd.ms-powerpoint"
        "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        "odt" -> "application/vnd.oasis.opendocument.text"
        "ods" -> "application/vnd.oasis.opendocument.spreadsheet"
        "odp" -> "application/vnd.oasis.opendocument.presentation"
        "zip" -> "application/zip"
        "rar" -> "application/vnd.rar"
        "7z" -> "application/x-7z-compressed"
        "tar" -> "application/x-tar"
        "gz" -> "application/gzip"
        "mp4" -> "video/mp4"
        "mov" -> "video/quicktime"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "mp3" -> "audio/mpeg"
        "wav" -> "audio/wav"
        "m4a" -> "audio/mp4"
        "ogg" -> "audio/ogg"
        "flac" -> "audio/flac"
        "aac" -> "audio/aac"
        "html", "htm" -> "text/html"
        "xml" -> "application/xml"
        "yaml", "yml" -> "application/yaml"
        "toml" -> "application/toml"
        "ini" -> "text/plain"
        "log" -> "text/plain"
        "sh" -> "application/x-sh"
        "py" -> "text/x-python"
        "js" -> "text/javascript"
        "ts" -> "application/typescript"
        "kt" -> "text/x-kotlin"
        "java" -> "text/x-java-source"
        "apk" -> "application/vnd.android.package-archive"
        "bin" -> "application/octet-stream"
        else -> null
    }

    fun validWebUrl(value: String): Boolean {
        val uri = runCatching { URI(value.trim()) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase()
        return (scheme == "http" || scheme == "https") &&
            !uri.host.isNullOrEmpty() &&
            value.toByteArray().size <= MAXIMUM_URL_BYTES
    }

    fun tooManyItems(providerCount: Int): Boolean = providerCount > MAXIMUM_ITEMS

    fun instructionValidationMessage(instruction: String, isJa: Boolean = false): String? =
        if (instruction.length > MAXIMUM_INSTRUCTION_CHARACTERS) {
            if (isJa) {
                "任意の指示は 20,000 文字以内にしてください。"
            } else {
                "Keep the optional instruction under 20,000 characters."
            }
        } else {
            null
        }

    fun imageCompatibilityMessage(
        preview: SharePreview,
        destination: ShareDestination?,
        isJa: Boolean = false,
    ): String? {
        if (preview.imageCount == 0 || destination == null || destination.supportsImages) return null
        return if (destination.kind == ShareDestination.Kind.CHANNEL) {
            if (isJa) {
                "このチャンネルで応答できるすべてのボットが、画像に対応したモデルを使用している必要があります。"
            } else {
                "Every bot that may answer in this channel must use a model that supports images."
            }
        } else {
            if (isJa) {
                "${destination.name} の現在のモデルは画像に対応していません。別のボットを選ぶか、画像なしで共有してください。"
            } else {
                "${destination.name}'s current model doesn't support images. Choose another bot or share without the image."
            }
        }
    }

    fun canSend(
        ready: Boolean,
        preview: SharePreview,
        destination: ShareDestination?,
        instruction: String,
    ): Boolean = ready &&
        destination != null &&
        !preview.isEmpty &&
        imageCompatibilityMessage(preview, destination) == null &&
        instructionValidationMessage(instruction) == null

    fun computers(
        connections: List<Connection>,
        selected: Connection?,
        isJa: Boolean = false,
    ): List<ShareComputer> =
        connections.map { connection ->
            ShareComputer(
                id = connection.id,
                name = connection.name,
                routeLabel = routeLabel(if (connection.id == selected?.id) selected else connection, isJa),
            )
        }

    fun routeLabel(connection: Connection, isJa: Boolean = false): String {
        // Until a client actually works this session, iOS shows "Automatic".
        val kind = connection.activeEndpoint?.kind ?: return if (isJa) "自動" else "Automatic"
        return when (kind) {
            CompanionEndpointKind.HOSTED -> if (isJa) "安全な HTTPS" else "Secure HTTPS"
            CompanionEndpointKind.TAILNET -> "Tailscale"
            CompanionEndpointKind.LAN, CompanionEndpointKind.BONJOUR ->
                if (isJa) "ローカルネットワーク" else "Local network"
        }
    }

    fun destinations(
        fleet: Fleet,
        imageCapableInstances: Set<String>,
        isJa: Boolean = false,
    ): List<ShareDestination> {
        val botById = fleet.bots.associateBy(Bot::id)
        val bots = fleet.bots.filter { it.hidden != true }.map { bot ->
            val task = bot.tasks?.firstOrNull { it.threadId == bot.threadId }?.title
            ShareDestination(
                id = "bot:${bot.id}",
                name = bot.name,
                subtitle = task?.let { if (isJa) "ボット · $it" else "Bot · $it" }
                    ?: if (isJa) "ボット" else "Bot",
                kind = ShareDestination.Kind.BOT,
                latestActivity = bot.messages?.maxOfOrNull { it.at } ?: bot.createdAt,
                supportsImages = bot.modelSelection.instanceId in imageCapableInstances,
                destination = MessageDestination.Bot(bot.id, bot.threadId),
            )
        }
        val channels = fleet.groups.map { room ->
            val task = room.tasks?.firstOrNull { it.threadId == room.threadId }?.title
            ShareDestination(
                id = "channel:${room.id}",
                name = room.name,
                subtitle = task?.let { if (isJa) "チャンネル · $it" else "Channel · $it" }
                    ?: if (isJa) "チャンネル" else "Channel",
                kind = ShareDestination.Kind.CHANNEL,
                latestActivity = room.messages?.maxOfOrNull { it.at } ?: room.createdAt,
                supportsImages = roomSupportsImages(room, botById, imageCapableInstances),
                destination = MessageDestination.Room(room.id, room.threadId),
            )
        }
        return (bots + channels).sortedWith(
            compareByDescending<ShareDestination> { it.latestActivity }.thenBy { it.name.lowercase() },
        )
    }

    private fun roomSupportsImages(
        room: Room,
        botById: Map<String, Bot>,
        imageCapableInstances: Set<String>,
    ): Boolean = room.memberIds.isNotEmpty() && room.memberIds.all { id ->
        val instance = botById[id]?.modelSelection?.instanceId ?: return@all false
        instance in imageCapableInstances
    }

    fun rememberedSelection(destinations: List<ShareDestination>, rememberedId: String?): String? =
        rememberedId?.takeIf { id -> destinations.any { it.id == id } }
            ?: destinations.firstOrNull()?.id

    fun shouldPreservePreparedDelivery(error: Throwable): Boolean {
        val api = generateSequence(error) { it.cause }.filterIsInstance<APIError>().firstOrNull()
            ?: return true
        return when (api) {
            is APIError.Transport -> true
            is APIError.Status -> api.code == 408 || api.code == 429 || api.code >= 500
            APIError.BadUrl -> false
        }
    }

    fun isImageSupportUnavailable(error: Throwable): Boolean {
        val api = generateSequence(error) { it.cause }.filterIsInstance<APIError.Status>().firstOrNull()
        return api?.code == 404
    }

    fun destinationKey(connectionId: String): String = "share.last-destination.$connectionId"

    fun friendlyMessage(error: Throwable, computerName: String?, isJa: Boolean = false): String {
        when (error) {
            is ShareLoadException -> return error.message ?: generic(isJa)
        }
        val api = generateSequence(error) { it.cause }.filterIsInstance<APIError>().firstOrNull()
        if (api?.isUnauthorized == true) return pairingExpired(isJa)
        // withPairedShareClient's three human Transport strings arrive as
        // APIError.Transport (core is out of scope). Pass those through at the
        // border instead of collapsing them into the generic offline line.
        if (api is APIError.Transport && isKnownShareTransport(api.detail)) {
            return api.detail
        }
        if (api != null && isAmbiguousTransport(api)) {
            return computerName?.let { offline(it, isJa) }
                ?: if (isJa) {
                    "コンピューターに接続できませんでした。OpenMausBot を開いたまま、" +
                        "スマートフォンアクセスを有効にして、もう一度お試しください。"
                } else {
                    "Couldn't reach your computer. Keep OpenMausBot open and Phone access on, then try again."
                }
        }
        // Mirror ShareViewModel: raw exception text never reaches the sheet.
        return generic(isJa)
    }

    private fun isKnownShareTransport(detail: String): Boolean =
        detail == "Unlock this phone, then try sharing again." ||
            detail == "This saved connection is no longer available on this phone. Remove it and pair again." ||
            (
                detail.startsWith("Couldn't reach ") &&
                    detail.endsWith(". Keep OpenMausBot open and Phone access on, then try again.")
                )

    private fun isAmbiguousTransport(error: APIError): Boolean = when (error) {
        is APIError.Transport -> true
        is APIError.Status -> ConnectionAdvice.shouldRetryPairingOnAnotherRoute(error)
        APIError.BadUrl -> false
    }

    fun notPaired(isJa: Boolean = false): String = if (isJa) {
        "更新後に OpenMausBot アプリを一度開いてください。それでもこのスマートフォンが" +
            "接続されない場合は、共有する前にペアリングしてください。"
    } else {
        "Open the OpenMausBot app once after updating. If this phone still isn't connected, pair it before sharing."
    }

    fun noDestinations(isJa: Boolean = false): String = if (isJa) {
        "送信できるボットやチャンネルがまだありません。先にコンピューター側で作成してください。"
    } else {
        "There aren't any bots or channels to send this to yet. Create one on your computer first."
    }

    fun imageSupportUnavailable(isJa: Boolean = false): String = if (isJa) {
        "画像を共有するには、コンピューター側の OpenMausBot を更新してください。"
    } else {
        "Update OpenMausBot on this computer before sharing images."
    }

    fun offline(name: String, isJa: Boolean = false): String = if (isJa) {
        "$name に接続できませんでした。OpenMausBot を開いたまま、スマートフォンアクセスを" +
            "有効にして、もう一度お試しください。"
    } else {
        "Couldn't reach $name. Keep OpenMausBot open and Phone access on, then try again."
    }

    fun nothingSupported(isJa: Boolean = false): String = if (isJa) {
        "送信できるテキスト、リンク、画像、または対応ドキュメントがありません。"
    } else {
        "There isn't any text, link, image, or supported document to send."
    }

    fun tooManyItems(isJa: Boolean = false): String =
        if (isJa) "一度に送信できるのは 4 件までです。" else "Send up to 4 items at a time."

    fun tooMuchText(isJa: Boolean = false): String = if (isJa) {
        "テキストが大きすぎて共有できません。短い範囲を選択して送信してください。"
    } else {
        "That text is too large to share. Send a shorter selection."
    }

    fun tooLarge(name: String, limitMb: Int, isJa: Boolean = false): String =
        if (isJa) "$name は ${limitMb} MB を超えています。" else "$name is larger than $limitMb MB."

    fun unsupportedDocument(name: String, isJa: Boolean = false): String = if (isJa) {
        "$name は対応していないドキュメントです。PDF、テキスト、Word、Excel、PowerPoint を" +
            "お試しください。"
    } else {
        "$name isn't a supported document. Try PDF, text, Word, Excel, or PowerPoint."
    }

    fun unreadable(name: String, isJa: Boolean = false): String = if (isJa) {
        "OpenMausBot は $name を読み取れませんでした。先にファイルアプリへ書き出してお試しください。"
    } else {
        "OpenMausBot couldn't read $name. Try exporting it to Files first."
    }

    fun sendTimedOut(isJa: Boolean = false): String = if (isJa) {
        "送信に時間がかかりすぎました。接続を確認して、もう一度お試しください。"
    } else {
        "Sending took too long. Check your connection and try again."
    }

    fun generic(isJa: Boolean = false): String =
        if (isJa) "OpenMausBot はこれを送信できませんでした。もう一度お試しください。"
        else "OpenMausBot couldn't send this. Please try again."

    fun pairingExpired(isJa: Boolean = false): String = if (isJa) {
        "このスマートフォンのペアリングの有効期限が切れています。OpenMausBot を開いて、" +
            "もう一度ペアリングしてください。"
    } else {
        "This phone's pairing has expired. Open OpenMausBot and pair it again."
    }

    fun ignoredCaption(count: Int, isJa: Boolean = false): String = if (isJa) {
        if (count == 1) {
            "対応していない 1 件のアイテムを除きました。"
        } else {
            "対応していない ${count} 件のアイテムを除きました。"
        }
    } else {
        if (count == 1) {
            "1 unsupported item was left out."
        } else {
            "$count unsupported items were left out."
        }
    }

    fun previewChip(preview: SharePreview, isJa: Boolean = false): List<String> = buildList {
        if (preview.linkCount > 0) {
            add(
                if (preview.linkCount == 1) {
                    if (isJa) "リンク" else "Link"
                } else {
                    if (isJa) "${preview.linkCount} 件のリンク" else "${preview.linkCount} links"
                },
            )
        }
        if (preview.textCount > 0) {
            add(
                if (preview.textCount == 1) {
                    if (isJa) "テキスト" else "Text"
                } else {
                    if (isJa) "${preview.textCount} 件のテキスト" else "${preview.textCount} text items"
                },
            )
        }
        addAll(preview.attachmentNames)
    }
}

class ShareLoadException(message: String) : Exception(message)
