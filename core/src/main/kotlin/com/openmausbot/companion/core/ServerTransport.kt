package com.openmausbot.companion.core

import java.net.InetAddress

/**
 * Server credentials require HTTPS, a tailnet route, or an explicitly local HTTP authority —
 * unless the user has explicitly authorized a custom URL/IP for this connection.
 */
internal val Connection.serverTransportAllowed: Boolean
    get() {
        val origin = baseUrl ?: return false
        if (allowCustomServerTransport) return true
        if (origin.scheme.equals("https", ignoreCase = true)) return true
        val host = origin.host.orEmpty().removeSurrounding("[", "]").lowercase().trimEnd('.')
        if (host == "localhost" || host.endsWith(".local") || host.endsWith(".ts.net")) return true
        // Only parse literals: never perform DNS to decide whether a public name is safe.
        val literal = host.substringBefore('%')
        val isIpv4Literal = literal.split('.').let { octets ->
            octets.size == 4 && octets.all { part ->
                part.isNotEmpty() && part.all { it in '0'..'9' } && (part.toIntOrNull() ?: -1) in 0..255
            }
        }
        if (':' !in literal && !isIpv4Literal) return false
        val address = runCatching { InetAddress.getByName(literal) }.getOrNull() ?: return false
        return address.isLoopbackAddress || address.isLinkLocalAddress || address.isSiteLocalAddress ||
            (address.address.size == 16 && (address.address[0].toInt() and 0xfe) == 0xfc)
    }

/** True when this connection's endpoint would be blocked without the custom-transport opt-in. */
val Connection.requiresCustomServerTransport: Boolean
    get() = baseUrl != null && !copy(allowCustomServerTransport = false).serverTransportAllowed

internal fun Connection.requireServerTransport() {
    if (!serverTransportAllowed) {
        throw APIError.Transport(
            "Use HTTPS or a Tailscale address for a remote server, or enable \"Allow any custom URL or IP\" if you trust this network. HTTP is only enabled by default for local addresses.",
        )
    }
}
