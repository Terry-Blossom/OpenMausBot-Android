package com.openmausbot.companion.wear

import com.openmausbot.companion.core.CompanionEndpoint
import com.openmausbot.companion.core.CompanionEndpointKind
import com.openmausbot.companion.core.Connection
import com.openmausbot.companion.core.TokenStore
import java.util.concurrent.CancellationException

/** In-memory [WearConnectionTransport] for JVM tests; records every call. */
internal class FakeWearTransport : WearConnectionTransport {
    val puts = mutableListOf<WearConnectionPayload>()
    var deletes: Int = 0
        private set
    val messages = mutableListOf<SentMessage>()

    var putResult: Boolean = true
    var deleteResult: Boolean = true
    var messageResult: Boolean = true
    var putFailure: Throwable? = null
    var deleteFailure: Throwable? = null
    var messageFailure: Throwable? = null

    override suspend fun put(payload: WearConnectionPayload): Boolean {
        putFailure?.let { throw it }
        puts += payload
        return putResult
    }

    override suspend fun delete(): Boolean {
        deleteFailure?.let { throw it }
        deletes += 1
        return deleteResult
    }

    override suspend fun sendMessage(nodeId: String, path: String, body: ByteArray): Boolean {
        messageFailure?.let { throw it }
        messages += SentMessage(nodeId, path, body.copyOf())
        return messageResult
    }

    data class SentMessage(
        val nodeId: String,
        val path: String,
        val body: ByteArray,
    ) {
        val text: String get() = body.toString(Charsets.UTF_8)
    }
}

/** In-memory [TokenStore] whose read result is set per test. */
internal class FakeTokenStore(
    var result: TokenStore.ReadResult = TokenStore.ReadResult.Missing,
) : TokenStore {
    val reads = mutableListOf<String>()
    var readFailure: Throwable? = null
    var saveCalls: Int = 0
        private set
    var removeCalls: Int = 0
        private set

    override suspend fun save(connectionId: String, token: String) {
        saveCalls += 1
    }

    override suspend fun read(connectionId: String): TokenStore.ReadResult {
        reads += connectionId
        readFailure?.let { throw it }
        return result
    }

    override suspend fun remove(connectionId: String) {
        removeCalls += 1
    }

    companion object {
        fun failing(error: Throwable): FakeTokenStore =
            FakeTokenStore().apply { readFailure = error }

        fun returning(value: TokenStore.ReadResult): FakeTokenStore =
            FakeTokenStore(result = value)

        fun cancellation(): FakeTokenStore = failing(CancellationException("cancelled"))
    }
}

internal fun lanConnection(
    id: String = "conn-lan-1",
    name: String = "Studio LAN",
    host: String = "192.168.1.20",
    port: Int = 8810,
): Connection = Connection(id = id, name = name, host = host, port = port)

internal fun hostedConnection(
    id: String = "conn-hosted-1",
    name: String = "Hosted Bot",
    url: String = "https://bot.example.com",
    host: String = "bot.example.com",
    port: Int = 443,
): Connection = Connection(
    id = id,
    name = name,
    host = host,
    port = port,
    activeEndpoint = CompanionEndpoint.create(url, CompanionEndpointKind.HOSTED, priority = 0),
)
