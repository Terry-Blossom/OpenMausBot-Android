package com.openmausbot.companion.wear

import com.openmausbot.companion.core.Connection
import java.net.URI
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale

/**
 * One validated connection snapshot bound for the Wear OS DataItem.
 *
 * Pure Kotlin (no Android or Play Services imports) so every rule below is
 * exercised by ordinary JVM unit tests. Construction goes through [create] or
 * [fromConnection], which reject anything the watch could not safely use by
 * returning `null` — never an exception that could carry the token.
 *
 * [token] is the only secret in this value. It is deliberately excluded from
 * [toString], and [fingerprint] includes it without ever exposing it.
 */
@ConsistentCopyVisibility
data class WearConnectionPayload private constructor(
    val connectionId: String,
    val baseUrl: String,
    val serverName: String,
    val token: String,
    val updatedAt: Long,
) {
    /** Schema version written into the payload's `version` field; always 1. */
    val version: Int get() = WearConnectionContract.PAYLOAD_VERSION

    /**
     * Stable SHA-256 hex digest of the payload's content, excluding
     * [updatedAt]. Repeated session emissions or a newer timestamp therefore
     * keep the same fingerprint and skip the transport write, while a change to
     * the token, connection id, base URL or server name changes it and forces
     * a publish.
     */
    fun fingerprint(): String {
        val canonical = buildString {
            append("version=").append(version).append('\n')
            append("connectionId=").append(connectionId.length).append(':').append(connectionId).append('\n')
            append("baseUrl=").append(baseUrl.length).append(':').append(baseUrl).append('\n')
            append("serverName=").append(serverName.length).append(':').append(serverName).append('\n')
            append("token=").append(token.length).append(':').append(token).append('\n')
        }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(canonical.toByteArray(StandardCharsets.UTF_8))
        val digits = "0123456789abcdef"
        return buildString(digest.size * 2) {
            for (byte in digest) {
                val value = byte.toInt() and 0xFF
                append(digits[value ushr 4]).append(digits[value and 0x0F])
            }
        }
    }

    /** True when [other] is absent or carries different syncable content. */
    fun differsFrom(other: WearConnectionPayload?): Boolean =
        other == null || fingerprint() != other.fingerprint()

    /** Inverse of [differsFrom] for a non-null comparison target. */
    fun sameContentAs(other: WearConnectionPayload?): Boolean = !differsFrom(other)

    override fun toString(): String =
        "WearConnectionPayload(version=$version, connectionId=$connectionId, " +
            "baseUrl=$baseUrl, serverName=$serverName, token=$REDACTED, updatedAt=$updatedAt)"

    companion object {
        const val REDACTED = "<redacted>"

        /** Same ceiling as the phone's endpoint validator. */
        const val MAX_BASE_URL_BYTES = 2_048

        /**
         * Validate and normalize raw values.
         *
         * - `connectionId` is trimmed and must not be blank.
         * - `token` must not be blank; otherwise it is kept byte-for-byte.
         * - `baseUrl` must be an absolute `http` or `https` origin (see
         *   [normalizeBaseUrl]).
         * - `serverName` is trimmed and falls back to the host when blank.
         */
        fun create(
            connectionId: String,
            baseUrl: String,
            serverName: String,
            token: String,
            updatedAt: Long,
        ): WearConnectionPayload? {
            val id = connectionId.trim()
            if (id.isEmpty()) return null
            if (token.isBlank()) return null
            val normalizedBaseUrl = normalizeBaseUrl(baseUrl) ?: return null
            val host = runCatching { URI(normalizedBaseUrl).host }.getOrNull()
                ?.takeIf { it.isNotEmpty() }
                ?: return null
            val name = serverName.trim().ifEmpty { host }
            return WearConnectionPayload(
                connectionId = id,
                baseUrl = normalizedBaseUrl,
                serverName = name,
                token = token,
                updatedAt = updatedAt,
            )
        }

        /**
         * Convert the phone's active [Connection] plus the token read from the
         * shared [com.openmausbot.companion.core.TokenStore]. Returns `null`
         * when the connection has no dialable/valid base URL or the token is
         * blank.
         */
        fun fromConnection(
            connection: Connection,
            token: String,
            updatedAt: Long,
        ): WearConnectionPayload? {
            val baseUrl = connection.baseUrl?.toString() ?: return null
            return create(
                connectionId = connection.id,
                baseUrl = baseUrl,
                serverName = connection.name,
                token = token,
                updatedAt = updatedAt,
            )
        }

        /**
         * Normalize an origin-only `http`/`https` URL into `scheme://host[:port]`.
         *
         * Mirrors the phone's `CompanionEndpoint.normalizedUrl` rules: the URL
         * must be absolute, use `http` or `https` (case-insensitive), have a
         * non-empty host, carry no userinfo, query or fragment, have an empty
         * path or exactly `/`, and use a valid port when one is present. The
         * result lowercases the scheme and host and preserves an explicit port;
         * a trailing `/` is dropped.
         */
        fun normalizeBaseUrl(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            if (trimmed.toByteArray(StandardCharsets.UTF_8).size > MAX_BASE_URL_BYTES) return null
            if (trimmed.any { it.isWhitespace() || it.isISOControl() }) return null

            val parsed = runCatching { URI(trimmed) }.getOrNull() ?: return null
            if (!parsed.isAbsolute) return null
            val scheme = parsed.scheme?.lowercase(Locale.ROOT) ?: return null
            if (scheme != "http" && scheme != "https") return null
            if (parsed.rawAuthority == null) return null
            val host = parsed.host?.takeIf { it.isNotEmpty() } ?: return null
            if (parsed.rawUserInfo != null || parsed.rawQuery != null || parsed.rawFragment != null) return null
            val path = parsed.rawPath
            if (path != null && path.isNotEmpty() && path != "/") return null
            if (parsed.port != -1 && parsed.port !in 1..65_535) return null
            // java.net.URI treats an empty explicit port as if no port were supplied.
            if (parsed.rawAuthority.endsWith(':')) return null

            return runCatching {
                URI(scheme, null, host.lowercase(Locale.ROOT), parsed.port, null, null, null)
                    .toASCIIString()
            }.getOrNull()
        }
    }
}
