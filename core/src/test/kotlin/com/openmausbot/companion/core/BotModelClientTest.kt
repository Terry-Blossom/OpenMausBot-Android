package com.openmausbot.companion.core

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/**
 * The narrow model route — the port of
 * `ios/Tests/CompanionCoreTests/BotModelClientTests.swift`. Every expectation
 * is read off the Swift, not back out of the Kotlin under test.
 */
class BotModelClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: CompanionClient

    @BeforeTest
    fun setUp() {
        server = MockWebServer()
        server.start()
        val connection = requireNotNull(Connection.parse(server.url("/").toString()))
        client = CompanionClient(connection, "paired-token")
    }

    @AfterTest
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun updatesModelAndReasoningThroughTheNarrowRoute() = runBlocking {
        server.enqueue(json(botResponse(effort = "\"high\"")))

        val updated = client.updateModel(
            "bot-1",
            ModelSelection(instanceId = "codex", model = "gpt-5", effort = "high"),
        )

        val request = server.takeRequest()
        assertEquals("PATCH", request.method)
        assertEquals("/api/bots/bot-1/model", request.path)
        assertEquals("Bearer paired-token", request.getHeader("Authorization"))
        val body = CompanionJson.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals(setOf("instanceId", "model", "effort"), body.keys)
        assertEquals("codex", body.getValue("instanceId").jsonPrimitive.content)
        assertEquals("gpt-5", body.getValue("model").jsonPrimitive.content)
        assertEquals("high", body.getValue("effort").jsonPrimitive.content)
        assertEquals("high", updated.modelSelection.effort)
    }

    @Test
    fun taskModelUpdatesUseThePinnedTaskAndLeaveTheProfileRouteAlone() = runBlocking {
        server.enqueue(json(botResponse(effort = null)))
        client.updateModel("bot-1", ModelSelection("codex", "gpt-5"), "task-a")

        val request = server.takeRequest()
        assertEquals("PATCH", request.method)
        assertEquals("/api/bots/bot-1/tasks/task-a", request.path)
        val body = CompanionJson.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals(setOf("modelSelection", "requireAvailableModel"), body.keys)
        assertEquals("true", body.getValue("requireAvailableModel").jsonPrimitive.content)
        assertEquals("gpt-5", body.getValue("modelSelection").jsonObject.getValue("model").jsonPrimitive.content)
        assertFailsWith<APIError.BadUrl> {
            client.updateModel("bot-1", ModelSelection("codex", "gpt-5"), "..")
        }
        assertEquals(1, server.requestCount)
    }

    @Test
    fun engineDefaultOmitsEffortRatherThanSendingNull() = runBlocking {
        server.enqueue(json(botResponse(effort = null)))

        val updated = client.updateModel("bot-1", ModelSelection(instanceId = "codex", model = "gpt-5"))

        val body = CompanionJson.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals(setOf("instanceId", "model"), body.keys)
        assertNull(updated.modelSelection.effort)
    }

    @Test
    fun rejectsUnsafeBotIdsBeforeNetworking() = runBlocking {
        assertFailsWith<APIError.BadUrl> {
            client.updateModel("..", ModelSelection(instanceId = "codex", model = "gpt-5"))
        }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun decodesOptionalEffortAndInstanceEffortLevels() {
        val instance = CompanionJson.decodeFromString<Instance>(
            """
            {"instanceId":"codex","driverKind":"codex","snapshot":{"state":"available"},
             "models":{"default":"gpt-5","options":[{"id":"gpt-5","label":"GPT-5"}]},
             "capabilities":{"images":true,"effortLevels":["low","medium","high"]}}
            """.trimIndent(),
        )
        assertEquals(listOf("low", "medium", "high"), instance.capabilities?.effortLevels)

        val old = CompanionJson.decodeFromString<ModelSelection>("""{"instanceId":"codex","model":"gpt-5"}""")
        assertNull(old.effort)
        val new = CompanionJson.decodeFromString<ModelSelection>(
            """{"instanceId":"codex","model":"gpt-5","effort":"xhigh"}""",
        )
        assertEquals("xhigh", new.effort)
        assertNull(new.variant)
    }

    @Test
    fun decodesModelOptionEffortLevelsVariantsModelVariantsAndAdapterCapabilities() {
        val antigravity = CompanionJson.decodeFromString<Instance>(
            """
            {"instanceId":"antigravity","driverKind":"antigravity","snapshot":{"state":"available"},
             "models":{"default":"gemini-4-hydrogen","options":[
               {"id":"gemini-4-hydrogen","label":"Gemini 4 Hydrogen","variants":[
                 {"id":"low","label":"Low"},{"id":"xhigh","label":"X-High"}]}]},
             "capabilities":{"images":true,"modelVariants":true}}
            """.trimIndent(),
        )
        assertEquals(true, antigravity.capabilities?.modelVariants)
        assertEquals(
            listOf(ModelVariant("low", "Low"), ModelVariant("xhigh", "X-High")),
            antigravity.models.options.single().variants,
        )

        val codexPerModel = CompanionJson.decodeFromString<Instance>(
            """
            {"instanceId":"codex","driverKind":"codex","snapshot":{"state":"available"},
             "models":{"default":"gpt-5","options":[
               {"id":"gpt-5","label":"GPT-5","effortLevels":["low","medium","high"]},
               {"id":"gpt-5-nano","label":"GPT-5 nano","effortLevels":[]}]},
             "adapter":{"capabilities":{"effortLevels":["low","high"]}}}
            """.trimIndent(),
        )
        assertEquals(listOf("low", "medium", "high"), codexPerModel.models.options[0].effortLevels)
        assertEquals(emptyList(), codexPerModel.models.options[1].effortLevels)
        assertEquals(listOf("low", "high"), codexPerModel.adapter?.capabilities?.effortLevels)

        val selected = CompanionJson.decodeFromString<ModelSelection>(
            """{"instanceId":"antigravity","model":"gemini-4-hydrogen","variant":"xhigh"}""",
        )
        assertEquals("xhigh", selected.variant)
        assertNull(selected.effort)
    }

    @Test
    fun variantSelectionSendsOnlyVariantAndOmitsEffort() = runBlocking {
        server.enqueue(json(botResponse(effort = null, variant = "\"xhigh\"", instanceId = "antigravity", model = "gemini-4-hydrogen")))

        val updated = client.updateModel(
            "bot-1",
            ModelSelection(instanceId = "antigravity", model = "gemini-4-hydrogen", variant = "xhigh"),
        )

        val body = CompanionJson.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals(setOf("instanceId", "model", "variant"), body.keys)
        assertEquals("xhigh", body.getValue("variant").jsonPrimitive.content)
        assertNull(updated.modelSelection.effort)
        assertEquals("xhigh", updated.modelSelection.variant)
    }

    private fun json(body: String): MockResponse = MockResponse()
        .setResponseCode(200)
        .setHeader("Content-Type", "application/json")
        .setBody(body)

    private fun botResponse(
        effort: String?,
        variant: String? = null,
        instanceId: String = "codex",
        model: String = "gpt-5",
    ): String {
        val effortField = effort?.let { ""","effort":$it""" }.orEmpty()
        val variantField = variant?.let { ""","variant":$it""" }.orEmpty()
        return """
            {"bot":{"id":"bot-1","threadId":"thread-1","name":"Scout","title":"","description":"",
             "notifications":true,"color":"#3366ff","unread":false,"createdAt":1.0,
             "modelSelection":{"instanceId":"$instanceId","model":"$model"$effortField$variantField}}}
        """.trimIndent()
    }
}
