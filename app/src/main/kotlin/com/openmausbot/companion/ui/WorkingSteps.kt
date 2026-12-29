package com.openmausbot.companion.ui

import com.openmausbot.companion.core.Message
import com.openmausbot.companion.core.ThreadRuntimeStatus
import com.openmausbot.companion.core.ToolActivity
import com.openmausbot.companion.core.ToolStep

enum class WorkingStepState { RUNNING, DONE, FAILED }

enum class WorkingStepKind { SHELL, FILE, BROWSER, COMPUTER, DECIDE, DELEGATE, AI }

data class WorkingStep(
    val id: String,
    val label: String,
    val state: WorkingStepState,
    val detail: String? = null,
    val kind: WorkingStepKind = WorkingStepKind.AI,
)

data class WorkingDetails(
    val steps: List<WorkingStep>,
    val tailLines: List<String>,
    val totalStepCount: Int = steps.size,
    val inputSummary: String? = null,
    val outcomeSummary: String? = null,
)

object WorkingSteps {
    private const val MAX_INPUT_SUMMARY_CHARS = 240
    private const val MAX_OUTCOME_SUMMARY_CHARS = 600

    fun build(
        rawTranscript: List<Message>,
        runtimeStatus: ThreadRuntimeStatus?,
        maxSteps: Int = 4,
        isJa: Boolean,
    ): WorkingDetails {
        val lastUserIndex = rawTranscript.indexOfLast { msg ->
            msg.role == Message.Role.USER && msg.kind == Message.Kind.TEXT && msg.steered != true
        }
        val currentTurn = if (lastUserIndex >= 0) {
            rawTranscript.subList(lastUserIndex + 1, rawTranscript.size)
        } else {
            rawTranscript
        }

        val inputSummary = if (lastUserIndex >= 0) {
            clipSummary(rawTranscript[lastUserIndex].text, MAX_INPUT_SUMMARY_CHARS)
        } else {
            null
        }

        val steps = mutableListOf<WorkingStep>()
        val stepIndexByItemId = mutableMapOf<String, Int>()

        currentTurn.forEach { msg ->
            val tool = msg.tool
            if (msg.kind == Message.Kind.ACTIVITY && msg.comm == null && tool != null && tool.rescue != true) {
                val itemId = tool.itemId?.trim()?.takeIf { it.isNotEmpty() }
                val mapped = mapToolActivity(msg.id, tool, isJa)
                if (itemId != null) {
                    val existingIndex = stepIndexByItemId[itemId]
                    if (existingIndex != null) {
                        steps[existingIndex] = mapped
                    } else {
                        stepIndexByItemId[itemId] = steps.size
                        steps += mapped
                    }
                } else {
                    steps += mapped
                }
            }
        }

        if (runtimeStatus != null) {
            val liveItemId = runtimeStatus.itemId?.trim()?.takeIf { it.isNotEmpty() }
            val hasLiveContent = !runtimeStatus.activity.isNullOrBlank() ||
                !runtimeStatus.tool.isNullOrBlank() ||
                !runtimeStatus.target.isNullOrBlank() ||
                !runtimeStatus.file.isNullOrBlank()
            val shouldAppendLive = when {
                liveItemId != null -> liveItemId !in stepIndexByItemId && hasLiveContent
                else -> hasLiveContent && steps.none { it.state == WorkingStepState.RUNNING }
            }
            if (shouldAppendLive) {
                val label = formatStepLabel(
                    activity = runtimeStatus.activity,
                    toolName = runtimeStatus.tool,
                    file = runtimeStatus.file,
                    target = runtimeStatus.target,
                    fallbackLabel = null,
                    state = WorkingStepState.RUNNING,
                    isJa = isJa,
                )
                val detail = pickDetail(
                    detail = runtimeStatus.detail,
                    target = runtimeStatus.target,
                    file = runtimeStatus.file,
                    label = label,
                )
                steps += WorkingStep(
                    id = liveItemId ?: "live",
                    label = label,
                    state = WorkingStepState.RUNNING,
                    detail = detail,
                    kind = classifyStepKind(runtimeStatus.activity, runtimeStatus.tool),
                )
            }
        }

        val outcomeSummary = currentTurn
            .lastOrNull { it.role == Message.Role.BOT && it.kind == Message.Kind.TEXT && !it.text.isNullOrBlank() }
            ?.let { clipSummary(it.text, MAX_OUTCOME_SUMMARY_CHARS) }

        val totalStepCount = steps.size
        val cappedSteps = if (maxSteps > 0) steps.takeLast(maxSteps) else emptyList()
        val tailLines = runtimeStatus?.tailLines.orEmpty()
            .map { it.trimEnd() }
            .filter { it.isNotBlank() }

        return WorkingDetails(
            steps = cappedSteps,
            tailLines = tailLines,
            totalStepCount = totalStepCount,
            inputSummary = inputSummary,
            outcomeSummary = outcomeSummary,
        )
    }

    /**
     * Returns up to [maxCount] distinct tool kinds ordered by most recent
     * appearance (matching desktop `SkillBurger`'s deduplicated tail-4 marks).
     */
    fun recentDistinctKinds(
        steps: List<WorkingStep>,
        maxCount: Int = 4,
    ): List<WorkingStepKind> {
        if (maxCount <= 0 || steps.isEmpty()) return emptyList()
        val ordered = LinkedHashSet<WorkingStepKind>()
        for (step in steps) {
            ordered.remove(step.kind)
            ordered.add(step.kind)
        }
        val list = ordered.toList()
        return if (list.size > maxCount) list.takeLast(maxCount) else list
    }

    /**
     * Exact PC OpenMausBot live activity phrase for [WorkingBubble] and Home
     * thread subtitles. Returns the primary `chat.activity.*` string when
     * [phraseIndex] is `0`, and rotates through `chat.activity.alt.*` entries
     * for subsequent ticks when the category provides alternatives.
     */
    fun formatLiveActivity(
        activity: String?,
        waitingOnTeammate: Boolean = false,
        runtimeStatus: ThreadRuntimeStatus? = null,
        threadTitle: String? = null,
        phraseIndex: Int = 0,
        isJa: Boolean,
    ): String {
        if (waitingOnTeammate) {
            return if (isJa) "チームと連絡中" else "Checking in with the team"
        }

        val tailText = runtimeStatus?.tail?.trim()?.takeIf { it.isNotEmpty() }
        if (tailText != null && !tailText.startsWith("step:") && !tailText.startsWith("notice:")) {
            return tailText
        }

        val toolRaw = runtimeStatus?.tool?.trim().orEmpty()
        extractMcpServer(toolRaw)?.let { server ->
            return if (isJa) "${server} で作業中" else "Working in $server"
        }

        val rawActivity = runtimeStatus?.activity?.trim()?.takeIf { it.isNotEmpty() }
            ?: activity?.trim().orEmpty()
        val combined = "$rawActivity $toolRaw".trim().lowercase()

        fileKindWriteLabel(runtimeStatus?.file, combined, isJa)?.let { return it }

        val cleanFile = runtimeStatus?.file?.trim()?.takeIf { it.isNotEmpty() }?.let(::shortFileName)
        val cleanTarget = runtimeStatus?.target?.trim()?.takeIf { it.isNotEmpty() }

        return formatPresentActivity(
            cleanActivity = rawActivity,
            cleanTool = toolRaw,
            combined = combined,
            cleanFile = cleanFile,
            cleanTarget = cleanTarget,
            phraseIndex = phraseIndex,
            isJa = isJa,
        ) ?: pickPhrase(
            phrases = if (isJa) JA_THINKING_PHRASES else EN_THINKING_PHRASES,
            phraseIndex = phraseIndex,
        )
    }

    fun classifyStepKind(activity: String?, toolName: String?): WorkingStepKind {
        val cleanActivity = activity?.trim().orEmpty()
        val cleanTool = toolName?.trim().orEmpty()
        if (extractMcpServer(cleanTool) != null) {
            return WorkingStepKind.AI
        }
        val combined = "$cleanActivity $cleanTool".trim().lowercase()
        return when {
            "reply" in combined || "typing" in combined ||
                "thinking" in combined || "summar" in combined || "compact" in combined ->
                WorkingStepKind.AI
            "runcommand" in combined || "run_command" in combined || "bash" in combined ||
                "shell" in combined || "command" in combined || "exec" in combined || "terminal" in combined ->
                WorkingStepKind.SHELL
            "searchweb" in combined || "web_search" in combined || "search_web" in combined ||
                "readpage" in combined || "read_page" in combined ||
                "openpage" in combined || "open_page" in combined ||
                "publishpage" in combined || "publish_page" in combined ||
                "fetch" in combined || "browser" in combined || "navigate" in combined ->
                WorkingStepKind.BROWSER
            "readfile" in combined || "read_file" in combined || cleanActivity.equals("read", ignoreCase = true) ||
                "writefile" in combined || "write_file" in combined || cleanActivity.equals("write", ignoreCase = true) ||
                "editfile" in combined || "edit_file" in combined || "patch" in combined ||
                cleanActivity.equals("edit", ignoreCase = true) ||
                "grep" in combined || "glob" in combined || "searching" in combined || "search" in combined ->
                WorkingStepKind.FILE
            "screen" in combined || "computer" in combined || "click" in combined ->
                WorkingStepKind.COMPUTER
            "handoff" in combined || "team" in combined || "delegate" in combined ||
                "subagent" in combined || "coordinate" in combined || "send_message" in combined ||
                "askteammate" in combined || "ask_bot" in combined ||
                "whosaround" in combined || "list_bots" in combined || "list_agents" in combined ||
                "list_rooms" in combined || "postroom" in combined || "post_to_room" in combined ||
                "messageperson" in combined || "message_person" in combined ->
                WorkingStepKind.DELEGATE
            "decide" in combined || "review" in combined || "approve" in combined || "approval" in combined ->
                WorkingStepKind.DECIDE
            else -> WorkingStepKind.AI
        }
    }

    private fun mapToolActivity(messageId: String, tool: ToolActivity, isJa: Boolean): WorkingStep {
        val state = when (tool.ok) {
            true -> WorkingStepState.DONE
            false -> WorkingStepState.FAILED
            null -> WorkingStepState.RUNNING
        }
        val step: ToolStep? = tool.step
        val label = formatStepLabel(
            activity = step?.activity,
            toolName = tool.name,
            file = step?.file,
            target = step?.target,
            fallbackLabel = tool.label,
            state = state,
            isJa = isJa,
        )
        val detail = pickDetail(
            detail = step?.detail,
            target = step?.target,
            file = step?.file,
            label = label,
        )
        val id = tool.itemId?.trim()?.takeIf { it.isNotEmpty() } ?: messageId
        return WorkingStep(
            id = id,
            label = label,
            state = state,
            detail = detail,
            kind = classifyStepKind(step?.activity, tool.name),
        )
    }

    private fun formatStepLabel(
        activity: String?,
        toolName: String?,
        file: String?,
        target: String?,
        fallbackLabel: String?,
        state: WorkingStepState = WorkingStepState.RUNNING,
        isJa: Boolean,
    ): String {
        val cleanFallback = fallbackLabel?.trim()?.takeIf { it.isNotEmpty() }
        val cleanFile = file?.trim()?.takeIf { it.isNotEmpty() }?.let(::shortFileName)
        val cleanTarget = target?.trim()?.takeIf { it.isNotEmpty() }
        val cleanActivity = activity?.trim().orEmpty()
        val cleanTool = toolName?.trim().orEmpty()
        val done = state == WorkingStepState.DONE

        // Prefer localized activity-based labels when a structured activity is known.
        val combined = "$cleanActivity $cleanTool".trim().lowercase()
        if (cleanActivity.isNotEmpty() || cleanFallback == null) {
            extractMcpServer(cleanTool)?.let { server ->
                return if (isJa) "${server} で作業中" else "Working in $server"
            }

            if (done) {
                when {
                    "readpage" in combined || "read_page" in combined ||
                        "openpage" in combined || "open_page" in combined || "fetch" in combined ->
                        return if (cleanTarget != null) {
                            if (isJa) "$cleanTarget を読みました" else "Read $cleanTarget"
                        } else {
                            if (isJa) "ページを読みました" else "Read a page"
                        }
                    "searchweb" in combined || "web_search" in combined || "search_web" in combined ->
                        return if (cleanTarget != null) {
                            if (isJa) "ウェブで「$cleanTarget」を検索しました" else "Searched the web for “$cleanTarget”"
                        } else {
                            if (isJa) "ウェブを検索しました" else "Searched the web"
                        }
                    "readfile" in combined || "read_file" in combined ||
                        cleanActivity.equals("read", ignoreCase = true) ||
                        cleanTool.equals("read", ignoreCase = true) ->
                        return if (cleanFile != null) {
                            if (isJa) "$cleanFile を読みました" else "Read $cleanFile"
                        } else {
                            if (isJa) "ファイルを読みました" else "Read a file"
                        }
                    "writefile" in combined || "write_file" in combined ||
                        cleanActivity.equals("write", ignoreCase = true) ||
                        cleanTool.equals("write", ignoreCase = true) ->
                        return if (cleanFile != null) {
                            if (isJa) "$cleanFile を書きました" else "Wrote $cleanFile"
                        } else {
                            if (isJa) "ファイルを書きました" else "Wrote a file"
                        }
                    "editfile" in combined || "edit_file" in combined || "patch" in combined ||
                        cleanActivity.equals("edit", ignoreCase = true) ||
                        cleanTool.equals("edit", ignoreCase = true) ->
                        return if (cleanFile != null) {
                            if (isJa) "$cleanFile を編集しました" else "Edited $cleanFile"
                        } else {
                            if (isJa) "ファイルを編集しました" else "Edited a file"
                        }
                    "runcommand" in combined || "run_command" in combined || "bash" in combined ||
                        "shell" in combined || "command" in combined || "exec" in combined ->
                        return if (isJa) "コマンドを実行しました" else "Ran a command"
                    "grep" in combined || "glob" in combined || "searching" in combined || "search" in combined ->
                        return if (isJa) "ファイルを検索しました" else "Searched files"
                }
            }

            formatPresentActivity(
                cleanActivity = cleanActivity,
                cleanTool = cleanTool,
                combined = combined,
                cleanFile = cleanFile,
                cleanTarget = cleanTarget,
                phraseIndex = 0,
                isJa = isJa,
            )?.let { return it }
        }

        if (cleanFallback != null) return cleanFallback
        if (cleanTool.isNotEmpty()) return cleanTool
        if (cleanFile != null) return cleanFile
        if (cleanTarget != null) return cleanTarget
        if (cleanActivity.isNotEmpty()) return cleanActivity
        return if (isJa) "作業中" else "Working"
    }

    private fun formatPresentActivity(
        cleanActivity: String,
        cleanTool: String,
        combined: String,
        cleanFile: String?,
        cleanTarget: String?,
        phraseIndex: Int,
        isJa: Boolean,
    ): String? = when {
        "reply" in combined || "typing" in combined ->
            if (isJa) "返信を作成中" else "Writing a reply"
        "summar" in combined || "compact" in combined ->
            if (isJa) "以前のメッセージを要約中…" else "Summarizing earlier messages…"
        "publishpage" in combined || "publish_page" in combined || "publish page" in combined ->
            if (isJa) "ページを公開中" else "Publishing a page"
        "whosaround" in combined || "list_bots" in combined || "list_agents" in combined ->
            if (isJa) "誰がいるか確認中" else "Checking who's around"
        "list_rooms" in combined ||
            cleanActivity.equals("rooms", ignoreCase = true) ||
            cleanTool.equals("list_rooms", ignoreCase = true) ->
            if (isJa) "グループを確認中" else "Checking the groups"
        "postroom" in combined || "post_to_room" in combined ->
            if (isJa) "グループに投稿中" else "Posting in a group"
        "messageperson" in combined || "message_person" in combined ->
            if (isJa) "メッセージを伝えています" else "Passing on a message"
        "handoff" in combined || "delegate_bot" in combined -> {
            val primary = if (isJa) "タスクを引き継ぎ中" else "Handing off a task"
            pickPhrase(
                phrases = if (isJa) listOf(primary, "引き継ぎ中") else listOf(primary, "Handing it off"),
                phraseIndex = phraseIndex,
            )
        }
        "askteammate" in combined || "ask_bot" in combined || "send_message" in combined ->
            if (isJa) "仲間に確認中" else "Asking a teammate"
        "openpage" in combined || "open_page" in combined || "navigate" in combined ->
            if (isJa) "ページを開いています" else "Opening a page"
        "readpage" in combined || "read_page" in combined || "fetch" in combined -> {
            val primary = if (cleanTarget != null) {
                if (isJa) "$cleanTarget を読み込み中" else "Reading $cleanTarget"
            } else {
                if (isJa) "ページを読み中" else "Reading a page"
            }
            pickPhrase(
                phrases = if (isJa) listOf(primary, "ページをざっと確認中") else listOf(primary, "Skimming the page"),
                phraseIndex = phraseIndex,
            )
        }
        "searchweb" in combined || "web_search" in combined || "search_web" in combined -> {
            val primary = if (cleanTarget != null) {
                if (isJa) "ウェブで「$cleanTarget」を検索中" else "Searching the web for “$cleanTarget”"
            } else {
                if (isJa) "ウェブを検索中" else "Searching the web"
            }
            pickPhrase(
                phrases = if (isJa) {
                    listOf(primary, "調査中", "結果を確認中")
                } else {
                    listOf(primary, "Looking it up", "Checking results")
                },
                phraseIndex = phraseIndex,
            )
        }
        "readfile" in combined || "read_file" in combined ||
            cleanActivity.equals("read", ignoreCase = true) ||
            cleanTool.equals("read", ignoreCase = true) -> {
            val primary = if (cleanFile != null) {
                if (isJa) "$cleanFile を読み込み中" else "Reading $cleanFile"
            } else {
                if (isJa) "ファイルを読み中" else "Reading a file"
            }
            pickPhrase(
                phrases = if (isJa) {
                    listOf(primary, "内容を読み込み中", "内容を確認中")
                } else {
                    listOf(primary, "Reading through", "Checking contents")
                },
                phraseIndex = phraseIndex,
            )
        }
        "writefile" in combined || "write_file" in combined ||
            cleanActivity.equals("write", ignoreCase = true) ||
            cleanTool.equals("write", ignoreCase = true) -> {
            val primary = if (cleanFile != null) {
                if (isJa) "$cleanFile を書き込み中" else "Writing $cleanFile"
            } else {
                if (isJa) "ファイルを書き込み中" else "Writing a file"
            }
            pickPhrase(
                phrases = if (isJa) listOf(primary, "下書きを作成中") else listOf(primary, "Drafting"),
                phraseIndex = phraseIndex,
            )
        }
        "editfile" in combined || "edit_file" in combined || "patch" in combined ||
            cleanActivity.equals("edit", ignoreCase = true) ||
            cleanTool.equals("edit", ignoreCase = true) -> {
            val primary = if (cleanFile != null) {
                if (isJa) "$cleanFile を編集中" else "Editing $cleanFile"
            } else {
                if (isJa) "ファイルを編集中" else "Editing a file"
            }
            pickPhrase(
                phrases = if (isJa) listOf(primary, "変更を加えています") else listOf(primary, "Making changes"),
                phraseIndex = phraseIndex,
            )
        }
        "runcommand" in combined || "run_command" in combined || "bash" in combined ||
            "shell" in combined || "command" in combined || "exec" in combined -> {
            val primary = if (cleanTarget != null) {
                if (isJa) "$cleanTarget を実行中" else "Running $cleanTarget"
            } else {
                if (isJa) "コマンドを実行中" else "Running a command"
            }
            pickPhrase(
                phrases = if (isJa) listOf(primary, "出力を確認中") else listOf(primary, "Checking output"),
                phraseIndex = phraseIndex,
            )
        }
        "grep" in combined || "glob" in combined || "searching" in combined || "search" in combined -> {
            val primary = if (isJa) "検索中" else "Searching"
            pickPhrase(
                phrases = if (isJa) listOf(primary, "候補を絞り込み中") else listOf(primary, "Narrowing it down"),
                phraseIndex = phraseIndex,
            )
        }
        "screen" in combined -> {
            val primary = if (isJa) "画面を確認中" else "Looking at the screen"
            pickPhrase(
                phrases = if (isJa) listOf(primary, "確認中") else listOf(primary, "Taking a look"),
                phraseIndex = phraseIndex,
            )
        }
        "computer" in combined || "click" in combined -> {
            val primary = if (isJa) "画面を操作中" else "Using the screen"
            pickPhrase(
                phrases = if (isJa) listOf(primary, "クリックして確認中") else listOf(primary, "Clicking around"),
                phraseIndex = phraseIndex,
            )
        }
        "team" in combined ->
            if (isJa) "チームと連絡中" else "Checking in with the team"
        "thinking" in combined ->
            pickPhrase(
                phrases = if (isJa) JA_THINKING_PHRASES else EN_THINKING_PHRASES,
                phraseIndex = phraseIndex,
            )
        "working" in combined ->
            pickPhrase(
                phrases = if (isJa) JA_WORKING_PHRASES else EN_WORKING_PHRASES,
                phraseIndex = phraseIndex,
            )
        else -> null
    }

    private fun extractMcpServer(toolName: String): String? {
        if (!toolName.lowercase().startsWith("mcp__")) return null
        val server = toolName.split("__").map { it.trim() }.filter { it.isNotEmpty() }.getOrNull(1)
        return server?.takeIf { it.lowercase() !in IGNORED_MCP_SERVERS }
    }

    private fun fileKindWriteLabel(file: String?, combined: String, isJa: Boolean): String? {
        val fileLower = file?.trim()?.lowercase().orEmpty()
        if (fileLower.isEmpty()) return null
        val isWriteOrEdit = "writefile" in combined || "write_file" in combined ||
            "editfile" in combined || "edit_file" in combined ||
            "write" in combined || "edit" in combined || "patch" in combined
        if (!isWriteOrEdit) return null
        return when {
            fileLower.endsWith(".html") || fileLower.endsWith(".htm") ->
                if (isJa) "ページを作成中" else "Putting the page together"
            fileLower.endsWith(".doc") || fileLower.endsWith(".docx") ||
                fileLower.endsWith(".pdf") || fileLower.endsWith(".md") ||
                fileLower.endsWith(".txt") || fileLower.endsWith(".rtf") ->
                if (isJa) "文章にまとめ中" else "Writing it up"
            else -> null
        }
    }

    private fun pickPhrase(phrases: List<String>, phraseIndex: Int): String {
        if (phrases.isEmpty()) return ""
        val idx = ((phraseIndex % phrases.size) + phrases.size) % phrases.size
        return phrases[idx]
    }

    private val IGNORED_MCP_SERVERS = setOf(
        "ogb", "agents", "omb", "openmausbot", "computer", "browser", "harness",
    )

    private val JA_THINKING_PHRASES = listOf(
        "考え中",
        "じっくり考え中",
        "情報をつなぎ合わせています",
        "解決策を検討中",
        "選択肢を比較中",
        "少しずつ作業中",
        "詳しく調査中",
        "準備を整えています",
        "作業を進めています",
    )

    private val EN_THINKING_PHRASES = listOf(
        "Thinking",
        "Thinking it through",
        "Connecting the dots",
        "Considering solutions",
        "Comparing options",
        "Chipping away",
        "Looking closer",
        "Getting ready",
        "Making progress",
    )

    private val JA_WORKING_PHRASES = listOf(
        "作業中",
        "少しずつ作業中",
        "作業を進めています",
        "準備を整えています",
    )

    private val EN_WORKING_PHRASES = listOf(
        "Working",
        "Chipping away",
        "Making progress",
        "Getting ready",
    )

    private fun pickDetail(
        detail: String?,
        target: String?,
        file: String?,
        label: String,
    ): String? {
        val cleanDetail = detail?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanDetail != null && cleanDetail != label) return cleanDetail

        val cleanTarget = target?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanTarget != null && !label.contains(cleanTarget)) return cleanTarget

        val cleanFile = file?.trim()?.takeIf { it.isNotEmpty() }?.let(::shortFileName)
        if (cleanFile != null && !label.contains(cleanFile)) return cleanFile

        return null
    }

    private fun shortFileName(path: String): String {
        val trimmed = path.trim().trimEnd('/', '\\')
        val idx = maxOf(trimmed.lastIndexOf('/'), trimmed.lastIndexOf('\\'))
        return if (idx >= 0 && idx + 1 < trimmed.length) trimmed.substring(idx + 1) else trimmed
    }

    private fun clipSummary(raw: String?, maxChars: Int): String? {
        val normalized = raw
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        return if (normalized.length > maxChars) {
            normalized.take(maxChars).trimEnd() + "…"
        } else {
            normalized
        }
    }
}
