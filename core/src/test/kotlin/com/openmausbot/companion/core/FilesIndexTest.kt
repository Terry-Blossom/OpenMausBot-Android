package com.openmausbot.companion.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The Files screen's inventory, built only from what conversations already carry. */
class FilesIndexTest {

    private val botMessage = CompanionJson.decodeFromString<Message>(
        """
        {"id":"m-bot","at":3000,"role":"bot","kind":"text","text":"","attachments":[
          {"kind":"file","path":"C:\\Users\\alice\\reports\\report.md","mime":"text/markdown","name":"report.md"},
          {"kind":"image","path":"C:\\Users\\alice\\reports\\chart.png","name":"chart.png"},
          {"kind":"audio","path":"C:\\Users\\alice\\voice.mp3"},
          {"kind":"file","path":"   ","name":"blank.md"},
          {"kind":"file","path":"https://example.com/not-local.pdf","name":"web.pdf"},
          {"kind":"file","path":"docs/plan.pdf","name":"plan.pdf"}
        ]}
        """.trimIndent(),
    )

    private val userMessage = CompanionJson.decodeFromString<Message>(
        """
        {"id":"m-user","at":1000,"role":"user","kind":"text",
         "text":"See this\n<attached-file path=\"/Users/alice/notes.txt\" name=\"notes.txt\" />\n<attached-image path=\"/Users/alice/photo.jpg\" />"}
        """.trimIndent(),
    )

    private val roomMessage = CompanionJson.decodeFromString<Message>(
        """
        {"id":"m-room","at":2000,"role":"bot","kind":"text","text":"done",
         "attachments":[{"kind":"file","path":"/srv/team/output.csv","mime":"text/csv","name":"output.csv"}]}
        """.trimIndent(),
    )

    @Test
    fun collectsBotFilesImagesAndUserFilesWithConversationNamesNewestFirst() {
        val bot = Bot(id = "b1", threadId = "t-bot", name = "Scout")
        val room = Room(id = "r1", threadId = "t-room", name = "Everyone")
        val state = CompanionState(
            bots = listOf(bot),
            rooms = listOf(room),
            messages = mapOf(
                "t-bot" to listOf(userMessage, botMessage),
                "t-room" to listOf(roomMessage),
            ),
        )

        val files = FilesIndex.collect(state)

        assertEquals(
            listOf("chart.png", "plan.pdf", "report.md", "output.csv", "notes.txt", "photo.jpg"),
            files.map { it.name },
        )
        assertEquals(
            listOf(
                TranscriptFileKind.IMAGE,
                TranscriptFileKind.DOCUMENT,
                TranscriptFileKind.DOCUMENT,
                TranscriptFileKind.DOCUMENT,
                TranscriptFileKind.DOCUMENT,
                TranscriptFileKind.IMAGE,
            ),
            files.map { it.kind },
        )
        assertEquals("Scout", files.first().conversation)
        assertTrue(files.first().fromBot)
        assertEquals("t-bot", files.first().threadId)
        assertEquals("m-bot", files.first().messageId)
        assertEquals("Everyone", files.first { it.name == "output.csv" }.conversation)
        assertEquals("Scout", files.first { it.name == "notes.txt" }.conversation)
        assertEquals(false, files.first { it.name == "notes.txt" }.fromBot)
        // Audio and non-local paths are not files this phone can fetch.
        assertTrue(files.none { it.name == "voice.mp3" || it.name == "web.pdf" || it.name == "blank.md" })
        // Newest first, and every key is unique.
        assertEquals(files.map { it.at }.sortedDescending(), files.map { it.at })
        assertEquals(files.size, files.map { it.key }.toSet().size)
    }

    @Test
    fun duplicatePathInOneConversationKeepsTheNewestMessageThatReferencesIt() {
        val older = CompanionJson.decodeFromString<Message>(
            """{"id":"old","at":1000,"role":"bot","kind":"text","text":"first","attachments":[
                {"kind":"file","path":"C:\\work\\same.md","name":"Same.md"}]}""",
        )
        val newer = CompanionJson.decodeFromString<Message>(
            """{"id":"new","at":5000,"role":"bot","kind":"text","text":"again","attachments":[
                {"kind":"file","path":"C:\\work\\same.md","name":"Same.md"}]}""",
        )
        val files = FilesIndex.collect(
            messages = mapOf("thread-1" to listOf(older, newer)),
            conversationNames = emptyMap(),
        )
        assertEquals(1, files.size)
        assertEquals("new", files.single().messageId)
        assertEquals(5000.0, files.single().at)
        assertEquals("", files.single().conversation)
    }

    @Test
    fun peerBotLinesAndAudioOnlyMessagesDoNotInventUserFiles() {
        val peerLine = CompanionJson.decodeFromString<Message>(
            """{"id":"peer","at":10,"role":"user","kind":"text","text":"[From @Nova · message] hello","peerAsk":{"botId":"b2","name":"Nova"}}""",
        )
        val audioOnly = CompanionJson.decodeFromString<Message>(
            """{"id":"voice","at":20,"role":"bot","kind":"text","text":"","attachments":[
                {"kind":"audio","path":"C:\\voice\\abc.mp3"}]}""",
        )
        val files = FilesIndex.collect(mapOf("t1" to listOf(peerLine, audioOnly)), emptyMap())
        assertEquals(emptyList(), files)
    }

    @Test
    fun folderListingDecodesTheServersJsonShape() {
        val listing = CompanionJson.decodeFromString<MessageFolderListing>(
            """{"name":"Reports","entries":[{"name":"report.md","bytes":1234,"mime":"text/markdown"},{"name":"data.csv","bytes":9,"mime":"text/csv"}],"truncated":true}""",
        )
        assertEquals("Reports", listing.name)
        assertEquals(2, listing.entries.size)
        assertEquals(MessageFolderEntry("report.md", 1234, "text/markdown"), listing.entries.first())
        assertTrue(listing.truncated)

        val empty = CompanionJson.decodeFromString<MessageFolderListing>("""{"name":"Empty"}""")
        assertEquals(emptyList(), empty.entries)
        assertEquals(false, empty.truncated)
    }
}
