package com.openmausbot.companion.core

/**
 * Typed codes for user-facing error and status sentences emitted by `:core`.
 *
 * Wire protocols, server-supplied messages, and existing English `message` /
 * `detail` fields remain unchanged; UI callers opt into Japanese via
 * [message] / [localizeCoreMessage] / each error type's `localizedError(isJa)`.
 */
enum class UserErrorCode {
    STREAM_CONNECTION_LOST,
    CANNOT_FIND_HOST,
    CANNOT_CONNECT_TO_HOST,
    TIMED_OUT,
    NOT_CONNECTED_TO_INTERNET,
    CANNOT_REACH_HOST,
    GATEWAY_UNAVAILABLE,
    API_UNAUTHORIZED,
    API_FORBIDDEN,
    API_NOT_FOUND,
    API_CONFLICT,
    API_SERVER_ERROR,
    API_BAD_URL,
    SSE_EMPTY_STREAM,
    SSE_CANNOT_REACH_COMPUTER,
    SERVER_TRANSPORT_BLOCKED,
    ATTACHMENT_TOO_MANY,
    ATTACHMENT_TOTAL_TOO_LARGE,
    ATTACHMENT_INVALID_NAME,
    ATTACHMENT_UNSUPPORTED_TYPE,
    ATTACHMENT_ITEM_TOO_LARGE,
    TOKEN_STORE_UNAVAILABLE,
    ;

    fun message(isJa: Boolean = false): String = when (this) {
        STREAM_CONNECTION_LOST -> if (isJa) "接続が失われました。" else "Lost the connection."
        CANNOT_FIND_HOST -> if (isJa) {
            "ホスト名を解決できませんでした。Tailscale 名の場合、このスマートフォンが tailnet に接続されていない可能性があります。"
        } else {
            "The host didn't resolve. If that's a Tailscale name, this phone may not be on the tailnet."
        }
        CANNOT_CONNECT_TO_HOST -> if (isJa) {
            "コンピューターには到達しましたが、デバイスアクセスが応答していません。OpenMausBot → 設定 → デバイスを開いて確認してください。"
        } else {
            "Reached your computer, but Phone access isn't answering — open OpenMausBot → Settings → Phone."
        }
        TIMED_OUT -> if (isJa) {
            "コンピューターへの経路がありません。別のネットワークに接続しているか、ファイアウォールで遮断されている可能性があります。"
        } else {
            "No route to your computer — different network, or a firewall."
        }
        NOT_CONNECTED_TO_INTERNET -> if (isJa) "オフラインです。" else "You're offline."
        CANNOT_REACH_HOST -> if (isJa) "コンピューターに到達できませんでした。" else "Could not reach your computer."
        GATEWAY_UNAVAILABLE -> if (isJa) {
            "この経路は一時的に利用できません。"
        } else {
            "This route is temporarily unavailable."
        }
        API_UNAUTHORIZED -> if (isJa) {
            "このスマートフォンはそのコンピューターとペアリングされていません。"
        } else {
            "This phone is not paired with that computer."
        }
        API_FORBIDDEN -> if (isJa) {
            "この操作はコンピューター本体でのみ実行できます。"
        } else {
            "That can only be done on the computer itself."
        }
        API_NOT_FOUND -> if (isJa) {
            "対象が見つかりません（すでに削除されている可能性があります）。"
        } else {
            "That is no longer there."
        }
        API_CONFLICT -> if (isJa) {
            "ボットは作業中です。先に停止してください。"
        } else {
            "The bot is busy — stop it first."
        }
        API_SERVER_ERROR -> if (isJa) {
            "コンピューターからエラーが返されました。"
        } else {
            "The computer answered with an error."
        }
        API_BAD_URL -> if (isJa) "アドレスの形式が正しくありません。" else "That address doesn't look right."
        SSE_EMPTY_STREAM -> if (isJa) {
            "コンピューターから空のイベントストリームが返されました。"
        } else {
            "The computer sent an empty event stream."
        }
        SSE_CANNOT_REACH_COMPUTER -> if (isJa) {
            "コンピューターに到達できませんでした。"
        } else {
            "Could not reach the computer."
        }
        SERVER_TRANSPORT_BLOCKED -> if (isJa) {
            "リモートサーバーには HTTPS または Tailscale アドレスを使用してください。信頼できるネットワークの場合は「任意のカスタム URL や IP を許可」を有効にしてください。HTTP は既定ではローカルアドレスでのみ有効です。"
        } else {
            "Use HTTPS or a Tailscale address for a remote server, or enable \"Allow any custom URL or IP\" if you trust this network. HTTP is only enabled by default for local addresses."
        }
        ATTACHMENT_TOO_MANY -> if (isJa) {
            "一度に添付できるのは 4 件までです。"
        } else {
            "Attach up to 4 items at a time."
        }
        ATTACHMENT_TOTAL_TOO_LARGE -> if (isJa) {
            "添付ファイルの合計サイズが 50 MB を超えています。"
        } else {
            "Those attachments are larger than 50 MB together."
        }
        ATTACHMENT_INVALID_NAME -> if (isJa) {
            "ファイル名が有効ではありません。"
        } else {
            "That file doesn't have a valid filename."
        }
        ATTACHMENT_UNSUPPORTED_TYPE -> if (isJa) {
            "対応していないファイル形式です。PDF、テキスト、Word、Excel、または PowerPoint を試してください。"
        } else {
            "That isn't a supported file. Try PDF, text, Word, Excel, or PowerPoint."
        }
        ATTACHMENT_ITEM_TOO_LARGE -> if (isJa) {
            "ファイルサイズが上限を超えています。"
        } else {
            "That file is larger than the allowed limit."
        }
        TOKEN_STORE_UNAVAILABLE -> if (isJa) {
            "ペアリング情報に安全にアクセスできませんでした。"
        } else {
            "Couldn't access the pairing securely."
        }
    }

    companion object {
        fun fromHttpStatus(code: Int): UserErrorCode = when (code) {
            401 -> API_UNAUTHORIZED
            403 -> API_FORBIDDEN
            404 -> API_NOT_FOUND
            409 -> API_CONFLICT
            else -> API_SERVER_ERROR
        }

        fun formatHttpStatus(code: Int, isJa: Boolean = false): String = when (code) {
            401, 403, 404, 409 -> fromHttpStatus(code).message(isJa)
            else -> if (isJa) {
                "コンピューターからエラーが返されました（$code）。"
            } else {
                "The computer answered with an error ($code)."
            }
        }

        fun formatUnsupportedAttachment(name: String, isJa: Boolean = false): String = if (isJa) {
            "$name は対応していないファイル形式です。PDF、テキスト、Word、Excel、または PowerPoint を試してください。"
        } else {
            "$name isn't a supported file. Try PDF, text, Word, Excel, or PowerPoint."
        }

        fun formatAttachmentTooLarge(name: String, limitMB: Int, isJa: Boolean = false): String = if (isJa) {
            "$name は $limitMB MB を超えています。"
        } else {
            "$name is larger than $limitMB MB."
        }

        fun fromMessage(raw: String): UserErrorCode? {
            EXACT_EN_TO_CODE[raw]?.let { return it }
            val (core, _) = stripRetrySuffix(raw)
            return when {
                core == UserErrorCode.NOT_CONNECTED_TO_INTERNET.message(false) -> NOT_CONNECTED_TO_INTERNET
                CANNOT_FIND_HOST_REGEX.matches(core) -> CANNOT_FIND_HOST
                CANNOT_CONNECT_REGEX.matches(core) -> CANNOT_CONNECT_TO_HOST
                TIMED_OUT_REGEX.matches(core) -> TIMED_OUT
                CANNOT_REACH_HOST_REGEX.matches(core) -> CANNOT_REACH_HOST
                GATEWAY_UNAVAILABLE_REGEX.matches(core) -> GATEWAY_UNAVAILABLE
                API_SERVER_ERROR_REGEX.matches(raw) -> API_SERVER_ERROR
                ATTACHMENT_UNSUPPORTED_REGEX.matches(raw) -> ATTACHMENT_UNSUPPORTED_TYPE
                ATTACHMENT_TOO_LARGE_REGEX.matches(raw) -> ATTACHMENT_ITEM_TOO_LARGE
                else -> null
            }
        }
    }
}

private const val RETRY_SUFFIX_EN = " The app keeps retrying automatically."
private const val RETRY_SUFFIX_JA = " アプリは自動で再試行を続けます。"

private val TRYING_NEXT_REGEX = Regex(" Trying (.+) next\\.$")
private val CANNOT_FIND_HOST_REGEX =
    Regex("^“(.+)” didn't resolve\\. If that's a Tailscale name, this phone may not be on the tailnet\\.$")
private val CANNOT_CONNECT_REGEX =
    Regex("^Reached your computer, but Phone access isn't answering on port (\\d+) — open OpenMausBot → Settings → Phone\\.$")
private val TIMED_OUT_REGEX =
    Regex("^No route to your computer at (.+) — different network, or a firewall\\.$")
private val CANNOT_REACH_HOST_REGEX =
    Regex("^Could not reach (.+)\\.$")
private val GATEWAY_UNAVAILABLE_REGEX =
    Regex("^The route through (.+) is temporarily unavailable \\(HTTP (\\d+)\\)\\.$")
private val API_SERVER_ERROR_REGEX =
    Regex("^The computer answered with an error \\((\\d+)\\)\\.$")
private val ATTACHMENT_UNSUPPORTED_REGEX =
    Regex("^(.+) isn't a supported file\\. Try PDF, text, Word, Excel, or PowerPoint\\.$")
private val ATTACHMENT_TOO_LARGE_REGEX =
    Regex("^(.+) is larger than (\\d+) MB\\.$")

private val EXACT_EN_TO_CODE: Map<String, UserErrorCode> = listOf(
    UserErrorCode.STREAM_CONNECTION_LOST,
    UserErrorCode.NOT_CONNECTED_TO_INTERNET,
    UserErrorCode.API_UNAUTHORIZED,
    UserErrorCode.API_FORBIDDEN,
    UserErrorCode.API_NOT_FOUND,
    UserErrorCode.API_CONFLICT,
    UserErrorCode.API_BAD_URL,
    UserErrorCode.SSE_EMPTY_STREAM,
    UserErrorCode.SSE_CANNOT_REACH_COMPUTER,
    UserErrorCode.SERVER_TRANSPORT_BLOCKED,
    UserErrorCode.ATTACHMENT_TOO_MANY,
    UserErrorCode.ATTACHMENT_TOTAL_TOO_LARGE,
    UserErrorCode.ATTACHMENT_INVALID_NAME,
    UserErrorCode.TOKEN_STORE_UNAVAILABLE,
).associateBy { it.message(isJa = false) }

private fun stripRetrySuffix(raw: String): Pair<String, Pair<Boolean, String?>> {
    val hasAutoRetry = raw.endsWith(RETRY_SUFFIX_EN)
    val withoutAuto = if (hasAutoRetry) raw.removeSuffix(RETRY_SUFFIX_EN) else raw
    val tryingMatch = TRYING_NEXT_REGEX.find(withoutAuto)
    val tryingNext = tryingMatch?.groupValues?.get(1)
    val core = if (tryingMatch != null) withoutAuto.removeRange(tryingMatch.range) else withoutAuto
    return core to (hasAutoRetry to tryingNext)
}

internal fun formatConnectionFallbackAdvice(tryingNext: String?, isJa: Boolean): String =
    if (isJa) {
        tryingNext?.let { " 次は $it を試します。" }.orEmpty() + RETRY_SUFFIX_JA
    } else {
        tryingNext?.let { " Trying $it next." }.orEmpty() + RETRY_SUFFIX_EN
    }

internal fun formatConnectionAdviceMessage(
    failure: ConnectionFailure,
    host: String,
    port: Int,
    tryingNext: String? = null,
    isJa: Boolean = false,
): String {
    val advice = when (failure) {
        ConnectionFailure.CANNOT_FIND_HOST -> if (isJa) {
            "「$host」を名前解決できませんでした。Tailscale 名の場合、このスマートフォンが tailnet に接続されていない可能性があります。"
        } else {
            "“$host” didn't resolve. If that's a Tailscale name, this phone may not be on the tailnet."
        }
        ConnectionFailure.CANNOT_CONNECT_TO_HOST -> if (isJa) {
            "コンピューターには到達しましたが、ポート $port でデバイスアクセスが応答していません。OpenMausBot → 設定 → デバイスを開いて確認してください。"
        } else {
            "Reached your computer, but Phone access isn't answering on port $port — open OpenMausBot → Settings → Phone."
        }
        ConnectionFailure.TIMED_OUT -> if (isJa) {
            "$host のコンピューターへの経路がありません。別のネットワークに接続しているか、ファイアウォールで遮断されている可能性があります。"
        } else {
            "No route to your computer at $host — different network, or a firewall."
        }
        ConnectionFailure.NOT_CONNECTED_TO_INTERNET ->
            UserErrorCode.NOT_CONNECTED_TO_INTERNET.message(isJa)
        else -> if (isJa) {
            "$host に到達できませんでした。"
        } else {
            "Could not reach $host."
        }
    }
    return advice + formatConnectionFallbackAdvice(tryingNext, isJa)
}

internal fun formatGatewayUnavailableMessage(
    gatewayStatus: Int,
    host: String,
    tryingNext: String? = null,
    isJa: Boolean = false,
): String {
    val advice = if (isJa) {
        "$host 経由の経路は一時的に利用できません（HTTP $gatewayStatus）。"
    } else {
        "The route through $host is temporarily unavailable (HTTP $gatewayStatus)."
    }
    return advice + formatConnectionFallbackAdvice(tryingNext, isJa)
}

/**
 * Translates known English user-facing strings emitted by `:core` into Japanese
 * when [isJa] is true, leaving unknown / server-supplied strings untouched.
 */
fun localizeCoreMessage(raw: String, isJa: Boolean = false): String {
    if (!isJa || raw.isEmpty()) return raw
    EXACT_EN_TO_CODE[raw]?.let { return it.message(isJa = true) }

    API_SERVER_ERROR_REGEX.matchEntire(raw)?.let { match ->
        val code = match.groupValues[1].toIntOrNull() ?: return raw
        return UserErrorCode.formatHttpStatus(code, isJa = true)
    }
    ATTACHMENT_UNSUPPORTED_REGEX.matchEntire(raw)?.let { match ->
        return UserErrorCode.formatUnsupportedAttachment(match.groupValues[1], isJa = true)
    }
    ATTACHMENT_TOO_LARGE_REGEX.matchEntire(raw)?.let { match ->
        val limitMB = match.groupValues[2].toIntOrNull() ?: return raw
        return UserErrorCode.formatAttachmentTooLarge(match.groupValues[1], limitMB, isJa = true)
    }

    val (core, suffixInfo) = stripRetrySuffix(raw)
    val (hasAutoRetry, tryingNext) = suffixInfo
    val translatedCore = when {
        core == UserErrorCode.NOT_CONNECTED_TO_INTERNET.message(false) ->
            UserErrorCode.NOT_CONNECTED_TO_INTERNET.message(isJa = true)
        CANNOT_FIND_HOST_REGEX.matches(core) -> {
            val host = CANNOT_FIND_HOST_REGEX.matchEntire(core)!!.groupValues[1]
            "「$host」を名前解決できませんでした。Tailscale 名の場合、このスマートフォンが tailnet に接続されていない可能性があります。"
        }
        CANNOT_CONNECT_REGEX.matches(core) -> {
            val port = CANNOT_CONNECT_REGEX.matchEntire(core)!!.groupValues[1]
            "コンピューターには到達しましたが、ポート $port でデバイスアクセスが応答していません。OpenMausBot → 設定 → デバイスを開いて確認してください。"
        }
        TIMED_OUT_REGEX.matches(core) -> {
            val host = TIMED_OUT_REGEX.matchEntire(core)!!.groupValues[1]
            "$host のコンピューターへの経路がありません。別のネットワークに接続しているか、ファイアウォールで遮断されている可能性があります。"
        }
        CANNOT_REACH_HOST_REGEX.matches(core) -> {
            val host = CANNOT_REACH_HOST_REGEX.matchEntire(core)!!.groupValues[1]
            "$host に到達できませんでした。"
        }
        GATEWAY_UNAVAILABLE_REGEX.matches(core) -> {
            val match = GATEWAY_UNAVAILABLE_REGEX.matchEntire(core)!!
            "${match.groupValues[1]} 経由の経路は一時的に利用できません（HTTP ${match.groupValues[2]}）。"
        }
        else -> return raw
    }
    val nextPart = tryingNext?.let { " 次は $it を試します。" }.orEmpty()
    val retryPart = if (hasAutoRetry) RETRY_SUFFIX_JA else ""
    return translatedCore + nextPart + retryPart
}
