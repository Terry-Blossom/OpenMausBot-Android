package com.openmausbot.companion.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.decodeFromString
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer

class PlanUsageTest {
    @Test
    fun `decodes PC plan-usage JSON including extra models and failed providers`() {
        val raw = """
            {
              "fetchedAt": 1735488000000,
              "grokPending": true,
              "extraRootKey": "ignored",
              "providers": [
                {
                  "id": "claude-1",
                  "name": "Claude",
                  "driver": "claude",
                  "ok": true,
                  "fetchedAt": 1735488000100,
                  "plan": "Max",
                  "fiveHour": {
                    "available": true,
                    "usedPercent": 42.4,
                    "remainingPercent": 57.6,
                    "resetsAt": "2026-12-29T18:00:00Z"
                  },
                  "weekly": {
                    "available": true,
                    "usedPercent": 85.0,
                    "resetsAt": "2027-01-01T00:00:00Z"
                  },
                  "extra": [
                    {
                      "label": "Opus",
                      "usedPercent": 100.0,
                      "remainingPercent": 0.0,
                      "resetsAt": "2027-01-01T00:00:00Z"
                    },
                    {
                      "label": "   ",
                      "usedPercent": 50.0
                    }
                  ],
                  "models": [
                    {
                      "name": "claude-sonnet-4",
                      "windows": [
                        {
                          "label": "Daily",
                          "usedPercent": 30.0,
                          "remainingPercent": 70.0,
                          "resetsAt": "2026-12-30T00:00:00Z"
                        }
                      ]
                    }
                  ]
                },
                {
                  "id": "codex-1",
                  "name": "Codex",
                  "driver": "codex",
                  "ok": false,
                  "error": "Not signed in"
                }
              ]
            }
        """.trimIndent()

        val report = CompanionJson.decodeFromString<PlanUsageReport>(raw)
        assertEquals(1735488000000.0, report.fetchedAt)
        assertTrue(report.grokPending)
        assertEquals(2, report.providers.size)

        val claude = assertNotNull(report.forInstance("claude-1"))
        assertEquals("Max", claude.plan)
        assertEquals(1, claude.models.size)
        assertEquals("claude-sonnet-4", claude.models.first().name)
        assertEquals("Daily", claude.models.first().windows.first().label)

        // ok=false provider is excluded by forInstance
        assertNull(report.forInstance("codex-1"))
        assertNull(report.forInstance("missing"))

        val windows = claude.displayWindows()
        assertEquals(3, windows.size)

        assertEquals("5-hour", windows[0].label)
        assertEquals("5時間枠", windows[0].labelJa)
        assertEquals(42, windows[0].usedPercent)
        assertEquals(58, windows[0].remainingPercent)
        assertEquals(UsageTone.PLENTY, windows[0].tone)

        assertEquals("Weekly", windows[1].label)
        assertEquals("週間枠", windows[1].labelJa)
        assertEquals(85, windows[1].usedPercent)
        assertEquals(15, windows[1].remainingPercent)
        assertEquals(UsageTone.LOW, windows[1].tone)

        assertEquals("Opus", windows[2].label)
        assertEquals("Opus", windows[2].labelJa)
        assertEquals(100, windows[2].usedPercent)
        assertEquals(0, windows[2].remainingPercent)
        assertEquals(UsageTone.OUT, windows[2].tone)
    }

    @Test
    fun `displayWindows clamps out-of-range values and skips unavailable slots`() {
        val provider = PlanUsageProvider(
            id = "p-1",
            ok = true,
            fiveHour = PlanUsageSlot(available = false, usedPercent = 50.0),
            weekly = PlanUsageSlot(available = true, usedPercent = null),
            extra = listOf(
                PlanUsageExtraLine(label = "Over", usedPercent = 140.0),
                PlanUsageExtraLine(label = "Under", usedPercent = -10.0),
                PlanUsageExtraLine(label = "EdgeLow", usedPercent = 80.0),
                PlanUsageExtraLine(label = "EdgePlenty", usedPercent = 79.0),
            ),
        )

        val windows = provider.displayWindows()
        assertEquals(4, windows.size)

        assertEquals(100, windows[0].usedPercent)
        assertEquals(0, windows[0].remainingPercent)
        assertEquals(UsageTone.OUT, windows[0].tone)

        assertEquals(0, windows[1].usedPercent)
        assertEquals(100, windows[1].remainingPercent)
        assertEquals(UsageTone.PLENTY, windows[1].tone)

        assertEquals(20, windows[2].remainingPercent)
        assertEquals(UsageTone.LOW, windows[2].tone)

        assertEquals(21, windows[3].remainingPercent)
        assertEquals(UsageTone.PLENTY, windows[3].tone)
    }

    @Test
    fun `displayWindows falls back to safe bounds for NaN and infinite percentages`() {
        val provider = PlanUsageProvider(
            id = "p-non-finite",
            ok = true,
            fiveHour = PlanUsageSlot(
                available = true,
                usedPercent = Double.NaN,
                remainingPercent = Double.NaN,
            ),
            weekly = PlanUsageSlot(
                available = true,
                usedPercent = Double.POSITIVE_INFINITY,
                remainingPercent = Double.NEGATIVE_INFINITY,
            ),
            extra = listOf(
                PlanUsageExtraLine(
                    label = "NegInfUsed",
                    usedPercent = Double.NEGATIVE_INFINITY,
                ),
                PlanUsageExtraLine(
                    label = "InfRemaining",
                    usedPercent = 40.0,
                    remainingPercent = Double.POSITIVE_INFINITY,
                ),
                PlanUsageExtraLine(
                    label = "NanRemaining",
                    usedPercent = 60.0,
                    remainingPercent = Double.NaN,
                ),
            ),
        )

        val windows = provider.displayWindows()
        assertEquals(5, windows.size)
        windows.forEach { window ->
            assertTrue(window.usedPercent in 0..100, "${window.label} used=${window.usedPercent}")
            assertTrue(window.remainingPercent in 0..100, "${window.label} remaining=${window.remainingPercent}")
        }

        // NaN used% falls back to 0 and the derived remaining to 100.
        assertEquals("5-hour", windows[0].label)
        assertEquals(0, windows[0].usedPercent)
        assertEquals(100, windows[0].remainingPercent)
        assertEquals(UsageTone.PLENTY, windows[0].tone)

        // +Infinity used% and -Infinity remaining% are treated as non-finite.
        assertEquals("Weekly", windows[1].label)
        assertEquals(0, windows[1].usedPercent)
        assertEquals(100, windows[1].remainingPercent)
        assertEquals(UsageTone.PLENTY, windows[1].tone)

        // -Infinity used% falls back to 0 and derives remaining from it.
        assertEquals("NegInfUsed", windows[2].label)
        assertEquals(0, windows[2].usedPercent)
        assertEquals(100, windows[2].remainingPercent)
        assertEquals(UsageTone.PLENTY, windows[2].tone)

        // A finite used% with a non-finite remaining% derives the complement.
        assertEquals("InfRemaining", windows[3].label)
        assertEquals(40, windows[3].usedPercent)
        assertEquals(60, windows[3].remainingPercent)
        assertEquals(UsageTone.PLENTY, windows[3].tone)

        assertEquals("NanRemaining", windows[4].label)
        assertEquals(60, windows[4].usedPercent)
        assertEquals(40, windows[4].remainingPercent)
        assertEquals(UsageTone.PLENTY, windows[4].tone)
    }

    @Test
    fun `client planUsage passes refresh flag and returns null on 404 or 405`() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val connection = requireNotNull(Connection.parse(server.url("/").toString()))
            val client = CompanionClient(connection, "tok")

            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"grokPending":false,"providers":[]}"""),
            )
            val report = assertNotNull(client.planUsage(refresh = true))
            assertEquals(0, report.providers.size)
            val req = server.takeRequest()
            assertEquals("GET", req.method)
            assertEquals("/api/plan-usage?refresh=1", req.path)

            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"grokPending":false,"providers":[]}"""),
            )
            assertNotNull(client.planUsage(refresh = false))
            assertEquals("/api/plan-usage", server.takeRequest().path)

            server.enqueue(MockResponse().setResponseCode(404).setBody("""{"error":"no route"}"""))
            assertNull(client.planUsage())

            server.enqueue(MockResponse().setResponseCode(405).setBody("""{"error":"not allowed"}"""))
            assertNull(client.planUsage())
        }
    }
}
