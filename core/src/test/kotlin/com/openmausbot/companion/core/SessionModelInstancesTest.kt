package com.openmausbot.companion.core

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SessionModelInstancesTest {

    @Test
    fun `first model list failure is exposed and a retry recovers`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val connection = requireNotNull(Connection.parse(server.url("/").toString()))
                .copy(id = "connection-1")
            val session = session(connection)
            session.awaitRestored()

            assertTrue(session.modelInstances.value.isEmpty())
            assertTrue(!session.modelInstancesLoaded.value)
            assertNull(session.modelInstancesError.value)

            // First read fails: the spinner must be able to end via the error,
            // not stay on a false `loaded` flag forever.
            server.enqueue(
                MockResponse()
                    .setResponseCode(500)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"error":"engine catalog unavailable"}"""),
            )
            val first = session.refreshModelInstances(forceRefresh = true)
            assertTrue(first.isEmpty())
            assertTrue(!session.modelInstancesLoaded.value)
            assertEquals("engine catalog unavailable", session.modelInstancesError.value)
            assertNull(session.actionError)
            assertEquals("/api/instances", server.takeRequest().path)

            // Retrying after the error succeeds and clears it.
            server.enqueue(json(fixtureText("instances")))
            val retried = session.refreshModelInstances(forceRefresh = true)
            assertTrue(retried.isNotEmpty())
            assertTrue(session.modelInstancesLoaded.value)
            assertNull(session.modelInstancesError.value)
            assertEquals(
                retried.map { it.instanceId },
                session.modelInstances.value.map { it.instanceId },
            )
            assertEquals("/api/instances", server.takeRequest().path)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `modelInstances reports a failure to actionError and leaves the error state for the picker`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val connection = requireNotNull(Connection.parse(server.url("/").toString()))
                .copy(id = "connection-1")
            val session = session(connection)
            session.awaitRestored()

            server.enqueue(
                MockResponse()
                    .setResponseCode(500)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"error":"engine catalog unavailable"}"""),
            )
            val result = session.modelInstances(forceRefresh = true)
            assertTrue(result.isEmpty())
            assertTrue(!session.modelInstancesLoaded.value)
            assertEquals("engine catalog unavailable", session.modelInstancesError.value)
            assertEquals("engine catalog unavailable", session.actionError)
            assertEquals("/api/instances", server.takeRequest().path)

            // An attempt clears the previous error while it is in flight.
            server.enqueue(json(fixtureText("instances")))
            val recovered = session.modelInstances(forceRefresh = true)
            assertTrue(recovered.isNotEmpty())
            assertTrue(session.modelInstancesLoaded.value)
            assertNull(session.modelInstancesError.value)
            assertEquals("/api/instances", server.takeRequest().path)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `a cached model list is returned without a request once loaded`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val connection = requireNotNull(Connection.parse(server.url("/").toString()))
                .copy(id = "connection-1")
            val session = session(connection)
            session.awaitRestored()

            server.enqueue(json(fixtureText("instances")))
            val loaded = session.refreshModelInstances(forceRefresh = true)
            assertTrue(loaded.isNotEmpty())
            assertEquals("/api/instances", server.takeRequest().path)

            // forceRefresh = false reuses the cache and does not enqueue another call.
            assertEquals(loaded, session.modelInstances(forceRefresh = false))
            assertEquals(1, server.requestCount)
        } finally {
            server.shutdown()
        }
    }

    private fun TestScope.session(connection: Connection): Session = Session(
        scope = backgroundScope,
        connectionStore = ModelInstancesConnectionStore(connection),
        tokenStore = ModelInstancesTokenStore(connection.id, "paired-token"),
        onboardingStore = InMemoryOnboardingStore(),
        deviceNameProvider = { "Pixel" },
        eventsFn = { _, _, _ -> emptyFlow() },
    )

    private fun json(body: String): MockResponse = MockResponse()
        .setResponseCode(200)
        .setHeader("Content-Type", "application/json")
        .setBody(body)
}

private class ModelInstancesConnectionStore(private val connection: Connection) : ConnectionStore {
    override suspend fun load(): Connection? = connection

    override suspend fun save(connection: Connection) {}

    override suspend fun clear() {}
}

private class ModelInstancesTokenStore(connectionId: String, private val token: String) : TokenStore {
    private val id = connectionId

    override suspend fun save(connectionId: String, token: String) {}

    override suspend fun read(connectionId: String): TokenStore.ReadResult =
        if (connectionId == id) TokenStore.ReadResult.Found(token) else TokenStore.ReadResult.Missing

    override suspend fun remove(connectionId: String) {}
}
