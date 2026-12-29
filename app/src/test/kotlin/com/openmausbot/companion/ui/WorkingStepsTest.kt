package com.openmausbot.companion.ui

import com.openmausbot.companion.core.CommChip
import com.openmausbot.companion.core.CompanionJson
import com.openmausbot.companion.core.Frame
import com.openmausbot.companion.core.Message
import com.openmausbot.companion.core.RuntimeEvent
import com.openmausbot.companion.core.ThreadRuntimeStatus
import com.openmausbot.companion.core.ToolActivity
import com.openmausbot.companion.core.ToolStep
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorkingStepsTest {

    private fun userMessage(id: String, text: String = "hi", steered: Boolean? = null): Message =
        Message(
            id = id,
            role = Message.Role.USER,
            kind = Message.Kind.TEXT,
            at = 1.0,
            text = text,
            steered = steered,
        )

    private fun activityMessage(
        id: String,
        tool: ToolActivity,
        comm: CommChip? = null,
    ): Message = Message(
        id = id,
        role = Message.Role.BOT,
        kind = Message.Kind.ACTIVITY,
        at = 2.0,
        tool = tool,
        comm = comm,
    )

    @Test
    fun `slices after last non-steered user message`() {
        val transcript = listOf(
            userMessage("u1", "older prompt"),
            activityMessage("a-old", ToolActivity(name = "readFile", ok = true, label = "Old read")),
            userMessage("u2", "current prompt"),
            activityMessage("a-1", ToolActivity(name = "readFile", ok = true, step = ToolStep(activity = "readFile", file = "src/App.kt"))),
            userMessage("u3", "steered follow-up", steered = true),
            activityMessage("a-2", ToolActivity(name = "editFile", ok = false, step = ToolStep(activity = "editFile", file = "src/App.kt", detail = "line 42"))),
        )

        val details = WorkingSteps.build(transcript, runtimeStatus = null, isJa = false)
        assertEquals(2, details.steps.size)
        assertEquals("a-1", details.steps[0].id)
        assertEquals("Read App.kt", details.steps[0].label)
        assertEquals(WorkingStepState.DONE, details.steps[0].state)
        assertEquals(WorkingStepKind.FILE, details.steps[0].kind)
        assertEquals("a-2", details.steps[1].id)
        assertEquals("Editing App.kt", details.steps[1].label)
        assertEquals(WorkingStepState.FAILED, details.steps[1].state)
        assertEquals(WorkingStepKind.FILE, details.steps[1].kind)
        assertEquals("line 42", details.steps[1].detail)
    }

    @Test
    fun `skips rescue and comm activities`() {
        val transcript = listOf(
            userMessage("u1"),
            activityMessage("a-rescue", ToolActivity(name = "rescue_tool", ok = true, rescue = true)),
            activityMessage(
                "a-comm",
                ToolActivity(name = "send_message", ok = true),
                comm = CommChip(groupId = "g1", withBotId = "b2", withName = "Scout", withColor = "blue"),
            ),
            activityMessage("a-real", ToolActivity(name = "runCommand", ok = true)),
        )

        val details = WorkingSteps.build(transcript, runtimeStatus = null, isJa = true)
        assertEquals(1, details.steps.size)
        assertEquals("a-real", details.steps.single().id)
        assertEquals("コマンドを実行しました", details.steps.single().label)
        assertEquals(WorkingStepKind.SHELL, details.steps.single().kind)
    }

    @Test
    fun `formats completed steps in past tense for Japanese and English`() {
        val transcript = listOf(
            userMessage("u1"),
            activityMessage("c", ToolActivity(name = "runCommand", ok = true, step = ToolStep(activity = "runCommand", target = "ls -la"))),
            activityMessage("rf", ToolActivity(name = "readFile", ok = true, step = ToolStep(activity = "readFile", file = "src/Main.kt"))),
            activityMessage("r", ToolActivity(name = "readFile", ok = true, step = ToolStep(activity = "read"))),
            activityMessage("wf", ToolActivity(name = "writeFile", ok = true, step = ToolStep(activity = "writeFile", file = "out.txt"))),
            activityMessage("w", ToolActivity(name = "writeFile", ok = true, step = ToolStep(activity = "write"))),
            activityMessage("ef", ToolActivity(name = "editFile", ok = true, step = ToolStep(activity = "editFile", file = "app/Foo.kt"))),
            activityMessage("e", ToolActivity(name = "editFile", ok = true, step = ToolStep(activity = "edit"))),
            activityMessage("sf", ToolActivity(name = "grep", ok = true, step = ToolStep(activity = "searchFiles"))),
            activityMessage("sw-t", ToolActivity(name = "searchWeb", ok = true, step = ToolStep(activity = "searchWeb", target = "Kotlin"))),
            activityMessage("sw", ToolActivity(name = "searchWeb", ok = true, step = ToolStep(activity = "searchWeb"))),
            activityMessage("rp-t", ToolActivity(name = "readPage", ok = true, step = ToolStep(activity = "readPage", target = "example.com"))),
            activityMessage("rp", ToolActivity(name = "fetch", ok = true, step = ToolStep(activity = "openPage"))),
        )

        val ja = WorkingSteps.build(transcript, runtimeStatus = null, maxSteps = 20, isJa = true).steps
        assertEquals(
            listOf(
                "コマンドを実行しました",
                "Main.kt を読みました",
                "ファイルを読みました",
                "out.txt を書きました",
                "ファイルを書きました",
                "Foo.kt を編集しました",
                "ファイルを編集しました",
                "ファイルを検索しました",
                "ウェブで「Kotlin」を検索しました",
                "ウェブを検索しました",
                "example.com を読みました",
                "ページを読みました",
            ),
            ja.map(WorkingStep::label),
        )

        val en = WorkingSteps.build(transcript, runtimeStatus = null, maxSteps = 20, isJa = false).steps
        assertEquals(
            listOf(
                "Ran a command",
                "Read Main.kt",
                "Read a file",
                "Wrote out.txt",
                "Wrote a file",
                "Edited Foo.kt",
                "Edited a file",
                "Searched files",
                "Searched the web for “Kotlin”",
                "Searched the web",
                "Read example.com",
                "Read a page",
            ),
            en.map(WorkingStep::label),
        )
    }

    @Test
    fun `keeps running and failed steps in present tense`() {
        val transcript = listOf(
            userMessage("u1"),
            activityMessage("run", ToolActivity(name = "runCommand", ok = null, step = ToolStep(activity = "runCommand"))),
            activityMessage("fail", ToolActivity(name = "readFile", ok = false, step = ToolStep(activity = "readFile", file = "Main.kt"))),
            activityMessage("sw-run", ToolActivity(name = "searchWeb", ok = null, step = ToolStep(activity = "searchWeb", target = "Kotlin"))),
        )
        val ja = WorkingSteps.build(transcript, runtimeStatus = null, isJa = true).steps
        assertEquals(listOf("コマンドを実行中", "Main.kt を読み込み中", "ウェブで「Kotlin」を検索中"), ja.map(WorkingStep::label))
        val en = WorkingSteps.build(transcript, runtimeStatus = null, isJa = false).steps
        assertEquals(listOf("Running a command", "Reading Main.kt", "Searching the web for “Kotlin”"), en.map(WorkingStep::label))
    }

    @Test
    fun `formats additional PC tool step categories for Japanese and English`() {
        val transcript = listOf(
            userMessage("u1"),
            activityMessage("rep", ToolActivity(name = "reply", ok = null, step = ToolStep(activity = "reply"))),
            activityMessage("sum", ToolActivity(name = "compact", ok = null, step = ToolStep(activity = "summarizing"))),
            activityMessage("pub", ToolActivity(name = "publish_page", ok = null, step = ToolStep(activity = "publishPage"))),
            activityMessage("who", ToolActivity(name = "list_bots", ok = null, step = ToolStep(activity = "whosAround"))),
            activityMessage("rm", ToolActivity(name = "list_rooms", ok = null, step = ToolStep(activity = "rooms"))),
            activityMessage("pr", ToolActivity(name = "post_to_room", ok = null, step = ToolStep(activity = "postRoom"))),
            activityMessage("mp", ToolActivity(name = "message_person", ok = null, step = ToolStep(activity = "messagePerson"))),
            activityMessage("ho", ToolActivity(name = "delegate_bot", ok = null, step = ToolStep(activity = "handoff"))),
            activityMessage("ask", ToolActivity(name = "send_message", ok = null, step = ToolStep(activity = "askTeammate"))),
            activityMessage("op", ToolActivity(name = "navigate", ok = null, step = ToolStep(activity = "openPage"))),
            activityMessage("rp", ToolActivity(name = "fetch", ok = null, step = ToolStep(activity = "readPage"))),
            activityMessage("sr", ToolActivity(name = "grep", ok = null, step = ToolStep(activity = "searching"))),
            activityMessage("sc", ToolActivity(name = "screen", ok = null, step = ToolStep(activity = "screen"))),
            activityMessage("cm", ToolActivity(name = "click", ok = null, step = ToolStep(activity = "computer"))),
            activityMessage("mcp", ToolActivity(name = "mcp__github__list_issues", ok = null)),
        )

        val ja = WorkingSteps.build(transcript, runtimeStatus = null, maxSteps = 20, isJa = true).steps
        assertEquals(
            listOf(
                "返信を作成中",
                "以前のメッセージを要約中…",
                "ページを公開中",
                "誰がいるか確認中",
                "グループを確認中",
                "グループに投稿中",
                "メッセージを伝えています",
                "タスクを引き継ぎ中",
                "仲間に確認中",
                "ページを開いています",
                "ページを読み中",
                "検索中",
                "画面を確認中",
                "画面を操作中",
                "github で作業中",
            ),
            ja.map(WorkingStep::label),
        )

        val en = WorkingSteps.build(transcript, runtimeStatus = null, maxSteps = 20, isJa = false).steps
        assertEquals(
            listOf(
                "Writing a reply",
                "Summarizing earlier messages…",
                "Publishing a page",
                "Checking who's around",
                "Checking the groups",
                "Posting in a group",
                "Passing on a message",
                "Handing off a task",
                "Asking a teammate",
                "Opening a page",
                "Reading a page",
                "Searching",
                "Looking at the screen",
                "Using the screen",
                "Working in github",
            ),
            en.map(WorkingStep::label),
        )
    }

    @Test
    fun `formatLiveActivity matches exact PC phrases, rotates alts, and handles mcp and file extensions`() {
        assertEquals(
            "チームと連絡中",
            WorkingSteps.formatLiveActivity(activity = "thinking", waitingOnTeammate = true, isJa = true),
        )
        assertEquals(
            "Checking in with the team",
            WorkingSteps.formatLiveActivity(activity = "thinking", waitingOnTeammate = true, isJa = false),
        )
        assertEquals(
            "ビルド中",
            WorkingSteps.formatLiveActivity(
                activity = "runCommand",
                runtimeStatus = ThreadRuntimeStatus(tailLines = listOf("ビルド中")),
                isJa = true,
            ),
        )
        assertEquals(
            "コマンドを実行中",
            WorkingSteps.formatLiveActivity(
                activity = "runCommand",
                runtimeStatus = ThreadRuntimeStatus(activity = "runCommand", tailLines = listOf("step: 2")),
                isJa = true,
            ),
        )
        assertEquals(
            "考え中",
            WorkingSteps.formatLiveActivity(activity = null, phraseIndex = 0, isJa = true),
        )
        assertEquals(
            "じっくり考え中",
            WorkingSteps.formatLiveActivity(activity = null, phraseIndex = 1, isJa = true),
        )
        assertEquals(
            "Thinking",
            WorkingSteps.formatLiveActivity(activity = "thinking", phraseIndex = 0, isJa = false),
        )
        assertEquals(
            "作業中",
            WorkingSteps.formatLiveActivity(activity = "working", phraseIndex = 0, isJa = true),
        )
        assertEquals(
            "少しずつ作業中",
            WorkingSteps.formatLiveActivity(activity = "working", phraseIndex = 1, isJa = true),
        )
        assertEquals(
            "出力を確認中",
            WorkingSteps.formatLiveActivity(activity = "runCommand", phraseIndex = 1, isJa = true),
        )
        assertEquals(
            "内容を読み込み中",
            WorkingSteps.formatLiveActivity(activity = "readFile", phraseIndex = 1, isJa = true),
        )
        assertEquals(
            "notion で作業中",
            WorkingSteps.formatLiveActivity(
                activity = null,
                runtimeStatus = ThreadRuntimeStatus(tool = "mcp__notion__search"),
                isJa = true,
            ),
        )
        assertEquals(
            "Working in notion",
            WorkingSteps.formatLiveActivity(
                activity = null,
                runtimeStatus = ThreadRuntimeStatus(tool = "mcp__notion__search"),
                isJa = false,
            ),
        )
        assertEquals(
            "ページを作成中",
            WorkingSteps.formatLiveActivity(
                activity = "writeFile",
                runtimeStatus = ThreadRuntimeStatus(activity = "writeFile", file = "site/index.html"),
                isJa = true,
            ),
        )
        assertEquals(
            "Putting the page together",
            WorkingSteps.formatLiveActivity(
                activity = "editFile",
                runtimeStatus = ThreadRuntimeStatus(activity = "editFile", file = "site/index.htm"),
                isJa = false,
            ),
        )
        assertEquals(
            "文章にまとめ中",
            WorkingSteps.formatLiveActivity(
                activity = "writeFile",
                runtimeStatus = ThreadRuntimeStatus(activity = "writeFile", file = "docs/spec.md"),
                isJa = true,
            ),
        )
        assertEquals(
            "Writing it up",
            WorkingSteps.formatLiveActivity(
                activity = "editFile",
                runtimeStatus = ThreadRuntimeStatus(activity = "editFile", file = "notes.txt"),
                isJa = false,
            ),
        )
        // "thread" contains "read" and must fall back to thinking instead of readFile.
        assertEquals(
            "考え中",
            WorkingSteps.formatLiveActivity(activity = "thread", isJa = true),
        )
    }

    @Test
    fun `classifies step kinds and dedupes recent distinct kinds up to four`() {
        assertEquals(WorkingStepKind.SHELL, WorkingSteps.classifyStepKind("runCommand", "bash"))
        assertEquals(WorkingStepKind.FILE, WorkingSteps.classifyStepKind("readFile", "read_file"))
        assertEquals(WorkingStepKind.BROWSER, WorkingSteps.classifyStepKind("searchWeb", "search_web"))
        assertEquals(WorkingStepKind.BROWSER, WorkingSteps.classifyStepKind("readPage", "fetch"))
        assertEquals(WorkingStepKind.BROWSER, WorkingSteps.classifyStepKind(null, "agent_browser_click"))
        assertEquals(WorkingStepKind.COMPUTER, WorkingSteps.classifyStepKind("screen", "computer_click"))
        assertEquals(WorkingStepKind.DECIDE, WorkingSteps.classifyStepKind("review", null))
        assertEquals(WorkingStepKind.DELEGATE, WorkingSteps.classifyStepKind("handoff", "send_message"))
        assertEquals(WorkingStepKind.AI, WorkingSteps.classifyStepKind("thinking", null))
        assertEquals(WorkingStepKind.AI, WorkingSteps.classifyStepKind(null, "mcp__github__list_issues"))
        assertEquals(WorkingStepKind.COMPUTER, WorkingSteps.classifyStepKind(null, "mcp__computer__click"))
        assertEquals(WorkingStepKind.BROWSER, WorkingSteps.classifyStepKind(null, "mcp__browser__open"))

        val steps = listOf(
            WorkingStep("1", "s1", WorkingStepState.DONE, kind = WorkingStepKind.SHELL),
            WorkingStep("2", "s2", WorkingStepState.DONE, kind = WorkingStepKind.FILE),
            WorkingStep("3", "s3", WorkingStepState.DONE, kind = WorkingStepKind.SHELL),
            WorkingStep("4", "s4", WorkingStepState.DONE, kind = WorkingStepKind.BROWSER),
            WorkingStep("5", "s5", WorkingStepState.DONE, kind = WorkingStepKind.COMPUTER),
            WorkingStep("6", "s6", WorkingStepState.RUNNING, kind = WorkingStepKind.AI),
        )
        assertEquals(
            listOf(
                WorkingStepKind.SHELL,
                WorkingStepKind.BROWSER,
                WorkingStepKind.COMPUTER,
                WorkingStepKind.AI,
            ),
            WorkingSteps.recentDistinctKinds(steps, maxCount = 4),
        )
        assertEquals(emptyList(), WorkingSteps.recentDistinctKinds(steps, maxCount = 0))
    }

    @Test
    fun `appends live runtimeStatus step when itemId is new and avoids duplicates`() {
        val transcript = listOf(
            userMessage("u1"),
            activityMessage("a-1", ToolActivity(name = "readFile", ok = true, itemId = "item-1")),
        )

        val liveNew = ThreadRuntimeStatus(
            activity = "runCommand",
            tool = "bash",
            target = "./gradlew test",
            itemId = "item-2",
        )
        val detailsNew = WorkingSteps.build(transcript, runtimeStatus = liveNew, isJa = false)
        assertEquals(2, detailsNew.steps.size)
        assertEquals("item-2", detailsNew.steps[1].id)
        assertEquals("Running ./gradlew test", detailsNew.steps[1].label)
        assertEquals(WorkingStepState.RUNNING, detailsNew.steps[1].state)
        assertNull(detailsNew.steps[1].detail)

        val liveDuplicate = liveNew.copy(itemId = "item-1")
        val detailsDup = WorkingSteps.build(transcript, runtimeStatus = liveDuplicate, isJa = false)
        assertEquals(1, detailsDup.steps.size)
        assertEquals("item-1", detailsDup.steps.single().id)
    }

    @Test
    fun `appends live step without itemId only when no running step exists`() {
        val transcriptDone = listOf(
            userMessage("u1"),
            activityMessage("a-1", ToolActivity(name = "readFile", ok = true)),
        )
        val status = ThreadRuntimeStatus(activity = "editFile", file = "Main.kt")
        val withLive = WorkingSteps.build(transcriptDone, runtimeStatus = status, isJa = true)
        assertEquals(2, withLive.steps.size)
        assertEquals("live", withLive.steps[1].id)
        assertEquals("Main.kt を編集中", withLive.steps[1].label)
        assertEquals(WorkingStepState.RUNNING, withLive.steps[1].state)

        val transcriptRunning = listOf(
            userMessage("u1"),
            activityMessage("a-1", ToolActivity(name = "readFile", ok = null)),
        )
        val withoutExtra = WorkingSteps.build(transcriptRunning, runtimeStatus = status, isJa = true)
        assertEquals(1, withoutExtra.steps.size)
    }

    @Test
    fun `caps steps at maxSteps keeping most recent`() {
        val transcript = listOf(userMessage("u1")) + (1..6).map { i ->
            activityMessage("a-$i", ToolActivity(name = "custom_$i", ok = true, label = "Step $i"))
        }

        val details = WorkingSteps.build(transcript, runtimeStatus = null, maxSteps = 4, isJa = false)
        assertEquals(listOf("a-3", "a-4", "a-5", "a-6"), details.steps.map(WorkingStep::id))
        assertEquals(listOf("Step 3", "Step 4", "Step 5", "Step 6"), details.steps.map(WorkingStep::label))
        assertEquals(6, details.totalStepCount)
    }

    @Test
    fun `deduplicates repeated itemIds in place without double counting`() {
        val transcript = listOf(
            userMessage("u1", "Check build"),
            activityMessage("a-1-start", ToolActivity(name = "runCommand", ok = null, itemId = "cmd-1")),
            activityMessage("a-2", ToolActivity(name = "readFile", ok = true, itemId = "file-1", step = ToolStep(activity = "readFile", file = "Main.kt"))),
            activityMessage("a-1-done", ToolActivity(name = "runCommand", ok = true, itemId = "cmd-1")),
        )

        val details = WorkingSteps.build(transcript, runtimeStatus = null, maxSteps = 4, isJa = false)
        assertEquals(2, details.totalStepCount)
        assertEquals(listOf("cmd-1", "file-1"), details.steps.map(WorkingStep::id))
        assertEquals(WorkingStepState.DONE, details.steps[0].state)
        assertEquals("Ran a command", details.steps[0].label)
        assertEquals(WorkingStepState.DONE, details.steps[1].state)
    }

    @Test
    fun `extracts inputSummary and outcomeSummary from current turn`() {
        val transcript = listOf(
            userMessage("u-old", "Earlier task"),
            Message(id = "b-old", role = Message.Role.BOT, kind = Message.Kind.TEXT, at = 1.5, text = "Old answer"),
            userMessage("u-cur", "  Fix the step counter in chat  "),
            activityMessage("a-1", ToolActivity(name = "editFile", ok = true, step = ToolStep(activity = "editFile", file = "ChatScreen.kt"))),
            userMessage("u-steer", "Also keep tests green", steered = true),
            Message(id = "b-cur", role = Message.Role.BOT, kind = Message.Kind.TEXT, at = 3.0, text = "Updated step counter and tests."),
        )

        val details = WorkingSteps.build(transcript, runtimeStatus = null, isJa = false)
        assertEquals("Fix the step counter in chat", details.inputSummary)
        assertEquals("Updated step counter and tests.", details.outcomeSummary)
    }

    @Test
    fun `clips long inputSummary and outcomeSummary`() {
        val longInput = "a".repeat(300)
        val longOutcome = "b".repeat(700)
        val transcript = listOf(
            userMessage("u1", longInput),
            Message(id = "b1", role = Message.Role.BOT, kind = Message.Kind.TEXT, at = 2.0, text = longOutcome),
        )

        val details = WorkingSteps.build(transcript, runtimeStatus = null, isJa = false)
        assertEquals(241, details.inputSummary?.length)
        assertTrue(details.inputSummary?.endsWith("…") == true)
        assertEquals(601, details.outcomeSummary?.length)
        assertTrue(details.outcomeSummary?.endsWith("…") == true)
    }

    @Test
    fun `extracts non-blank tailLines from runtimeStatus`() {
        val status = ThreadRuntimeStatus(
            tailLines = listOf("  ", "Compiling :core...", "", "BUILD SUCCESSFUL  "),
        )
        val details = WorkingSteps.build(emptyList(), runtimeStatus = status, isJa = false)
        assertTrue(details.steps.isEmpty())
        assertEquals(listOf("Compiling :core...", "BUILD SUCCESSFUL"), details.tailLines)
    }

    @Test
    fun `handles empty state cleanly`() {
        val details = WorkingSteps.build(emptyList(), runtimeStatus = null, isJa = true)
        assertTrue(details.steps.isEmpty())
        assertTrue(details.tailLines.isEmpty())
    }

    @Test
    fun `runtime event decodes array tail, string tail, object quiet, and boolean quiet`() {
        val arrayFrame = CompanionJson.decodeFromString(
            Frame.serializer(),
            """{"kind":"runtime","event":{"type":"turn.progress","threadId":"t1","activity":"runCommand","quiet":{"kind":"soft","at":1234},"tail":["line 1","line 2"]}}""",
        ) as Frame.Runtime
        assertEquals(true, arrayFrame.event.quiet)
        assertEquals(listOf("line 1", "line 2"), arrayFrame.event.tailLines)
        assertEquals("line 2", arrayFrame.event.tail)

        val legacyEvent = CompanionJson.decodeFromString(
            RuntimeEvent.serializer(),
            """{"type":"turn.progress","threadId":"t1","quiet":false,"tail":"single line"}""",
        )
        assertEquals(false, legacyEvent.quiet)
        assertEquals(listOf("single line"), legacyEvent.tailLines)
        assertEquals("single line", legacyEvent.tail)

        val nullEvent = CompanionJson.decodeFromString(
            RuntimeEvent.serializer(),
            """{"type":"turn.progress","threadId":"t1","quiet":null,"tail":null}""",
        )
        assertNull(nullEvent.quiet)
        assertTrue(nullEvent.tailLines.isEmpty())
        assertNull(nullEvent.tail)
    }
}
