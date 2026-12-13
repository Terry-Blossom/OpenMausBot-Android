package com.openmausbot.companion.connector

import com.openmausbot.companion.core.Frame
import com.openmausbot.companion.storage.ConnectorToolKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class DeviceToolDispatcherTest {

    private class FakeExecutor : DeviceToolExecutor {
        var called = false
        var throwSecurity: Boolean = false
        var response: JsonObject = buildJsonObject { put("status", "ok") }

        override suspend fun calendarList(args: JsonObject): JsonObject = execute()
        override suspend fun contactsSearch(args: JsonObject): JsonObject = execute()
        override suspend fun notificationsRecent(args: JsonObject): JsonObject = execute()
        override suspend fun phoneDial(args: JsonObject): JsonObject = execute()

        private fun execute(): JsonObject {
            called = true
            if (throwSecurity) throw SecurityException("denied")
            return response
        }
    }

    @Test
    fun `toggle OFF returns error without calling provider`() = runTest {
        val executor = FakeExecutor()
        val dispatcher = DeviceToolDispatcher(
            isToolEnabled = { false },
            isAppInForeground = { true },
            executor = executor,
        )

        val result = dispatcher.dispatch(
            Frame.DeviceToolRequest(requestId = "r1", tool = "android_calendar_list"),
        )

        assertEquals("r1", result.requestId)
        assertFalse(result.ok)
        assertFalse(executor.called)
        assertEquals("Tool 'android_calendar_list' is disabled in Android settings", result.error)
    }

    @Test
    fun `unknown tool returns error without calling provider`() = runTest {
        val executor = FakeExecutor()
        val dispatcher = DeviceToolDispatcher(
            isToolEnabled = { true },
            isAppInForeground = { true },
            executor = executor,
        )

        val result = dispatcher.dispatch(
            Frame.DeviceToolRequest(requestId = "r2", tool = "android_unknown_tool"),
        )

        assertEquals("r2", result.requestId)
        assertFalse(result.ok)
        assertFalse(executor.called)
        assertEquals("Unknown tool: android_unknown_tool", result.error)
    }

    @Test
    fun `SecurityException is caught cleanly and returns safe error`() = runTest {
        val executor = FakeExecutor().apply { throwSecurity = true }
        val dispatcher = DeviceToolDispatcher(
            isToolEnabled = { true },
            isAppInForeground = { true },
            executor = executor,
        )

        val result = dispatcher.dispatch(
            Frame.DeviceToolRequest(requestId = "r3", tool = "android_contacts_search"),
        )

        assertEquals("r3", result.requestId)
        assertFalse(result.ok)
        assertTrue(executor.called)
        assertNull(result.result)
        assertEquals("Permission denied for android_contacts_search", result.error)
    }

    @Test
    fun `background android_phone_dial is blocked by BAL guard`() = runTest {
        val executor = FakeExecutor()
        val dispatcher = DeviceToolDispatcher(
            isToolEnabled = { kind -> kind == ConnectorToolKind.PHONE_DIAL },
            isAppInForeground = { false },
            executor = executor,
        )

        val result = dispatcher.dispatch(
            Frame.DeviceToolRequest(
                requestId = "r4",
                tool = "android_phone_dial",
                args = buildJsonObject { put("phoneNumber", "12345") },
            ),
        )

        assertEquals("r4", result.requestId)
        assertFalse(result.ok)
        assertFalse(executor.called)
        assertEquals("Cannot open dialer while app is in background", result.error)
    }

    @Test
    fun `toggle ON returns ok true with provider result`() = runTest {
        val expected = buildJsonObject { put("opened", true) }
        val executor = FakeExecutor().apply { response = expected }
        val dispatcher = DeviceToolDispatcher(
            isToolEnabled = { true },
            isAppInForeground = { true },
            executor = executor,
        )

        val result = dispatcher.dispatch(
            Frame.DeviceToolRequest(
                requestId = "r5",
                tool = "android_phone_dial",
                args = buildJsonObject { put("phoneNumber", "12345") },
            ),
        )

        assertEquals("r5", result.requestId)
        assertTrue(result.ok)
        assertTrue(executor.called)
        assertNotNull(result.result)
        assertEquals(expected, result.result)
        assertNull(result.error)
    }
}
