package com.openmausbot.companion.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.openmausbot.companion.core.APIError
import com.openmausbot.companion.core.EmailDraftCardData
import com.openmausbot.companion.core.EmailDraftEdit
import kotlin.test.assertEquals
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h1600dp-xhdpi")
class EmailDraftCardViewTest {
    @get:Rule
    val compose = createComposeRule()

    private val draft = EmailDraftCardData(
        app = "gmail",
        draftId = "r-123",
        botId = "b1",
        to = listOf("ana@example.com"),
        cc = listOf("cy@example.com"),
        bcc = emptyList(),
        subject = "Launch",
        body = "Ready to go.",
        url = "https://mail.google.com/mail/#drafts?compose=m-1",
    )

    private fun show(
        card: EmailDraftCardData = draft,
        threadId: String? = "t1",
        viewOnly: Boolean = false,
        isJa: Boolean = false,
        onSend: suspend () -> Result<Unit> = { Result.success(Unit) },
        onSave: suspend (EmailDraftEdit, EmailDraftEdit) -> Result<Unit> = { _, _ -> Result.success(Unit) },
        onOpenUrl: (String) -> Unit = {},
    ) {
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize()) {
                    EmailDraftCardView(
                        messageId = "card-1",
                        card = card,
                        threadId = threadId,
                        isJa = isJa,
                        onSend = onSend,
                        onSave = onSave,
                        onOpenUrl = onOpenUrl,
                        viewOnly = viewOnly,
                    )
                }
            }
        }
    }

    @Test
    fun `shows the draft with Send, Edit and Open in Gmail`() {
        var opened: String? = null
        show(onOpenUrl = { opened = it })

        compose.onNodeWithText("Gmail draft").assertIsDisplayed()
        compose.onNodeWithText("ana@example.com").assertIsDisplayed()
        compose.onNodeWithText("cy@example.com").assertIsDisplayed()
        compose.onNodeWithText("Launch").assertIsDisplayed()
        compose.onNodeWithText("Ready to go.").assertIsDisplayed()
        compose.onNodeWithText("Send").assertIsDisplayed()
        compose.onNodeWithText("Edit").assertIsDisplayed()
        compose.onNodeWithText("Open in Gmail").assertIsDisplayed()
        compose.onNodeWithText("Bcc").assertDoesNotExist()

        compose.onNodeWithText("Open in Gmail").performClick()
        compose.waitForIdle()
        assertEquals(draft.url, opened)
    }

    @Test
    fun `empty recipient and subject fall back to their placeholder copy`() {
        show(draft.copy(to = emptyList(), subject = "", cc = emptyList()))
        compose.onNodeWithText("No recipient yet").assertIsDisplayed()
        compose.onNodeWithText("(no subject)").assertIsDisplayed()
        compose.onNodeWithText("Cc").assertDoesNotExist()
    }

    @Test
    fun `sends the draft and disables actions while sending`() {
        var sends = 0
        val gate = CompletableDeferred<Unit>()
        show(onSend = {
            sends += 1
            gate.await()
            Result.success(Unit)
        })

        compose.onNodeWithText("Send").performClick()
        compose.waitUntil(5_000) { sends == 1 }
        compose.onNodeWithText("Sending…").assertIsDisplayed()
        compose.onNodeWithText("Sending…").assertIsNotEnabled()
        compose.onNodeWithText("Edit").assertIsNotEnabled()

        gate.complete(Unit)
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Send")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Send").assertIsEnabled()
        compose.onNodeWithText("Edit").assertIsEnabled()
        assertEquals(1, sends)
        compose.onNodeWithText("Ready to go.").assertIsDisplayed()
    }

    @Test
    fun `saves an edit with each address on its own and the snapshot it started from`() {
        var savedBase: EmailDraftEdit? = null
        var savedDraft: EmailDraftEdit? = null
        show(onSave = { base, edited ->
            savedBase = base
            savedDraft = edited
            Result.success(Unit)
        })

        compose.onNodeWithText("Edit").performClick()
        compose.onNodeWithText("ana@example.com").performTextReplacement("ana@example.com, ben@example.com")
        compose.onNodeWithText("Launch").performTextReplacement("Launch (final)")
        compose.onNodeWithText("Save").performClick()
        compose.waitUntil(5_000) { savedDraft != null }
        compose.waitForIdle()

        assertEquals(
            EmailDraftEdit(
                to = listOf("ana@example.com"),
                cc = listOf("cy@example.com"),
                bcc = emptyList(),
                subject = "Launch",
                body = "Ready to go.",
            ),
            savedBase,
        )
        assertEquals(
            EmailDraftEdit(
                to = listOf("ana@example.com", "ben@example.com"),
                cc = listOf("cy@example.com"),
                bcc = emptyList(),
                subject = "Launch (final)",
                body = "Ready to go.",
            ),
            savedDraft,
        )
        compose.onNodeWithText("Message").assertDoesNotExist()
        compose.onNodeWithText("Save").assertDoesNotExist()
        compose.onNodeWithText("Edit").assertIsDisplayed()
    }

    @Test
    fun `locks the fields while Save runs`() {
        var saves = 0
        val gate = CompletableDeferred<Unit>()
        show(onSave = { _, _ ->
            saves += 1
            gate.await()
            Result.success(Unit)
        })

        compose.onNodeWithText("Edit").performClick()
        compose.onNodeWithText("Save").performClick()
        compose.waitUntil(5_000) { saves == 1 }
        compose.onNodeWithText("Saving…").assertIsDisplayed()
        compose.onNodeWithText("Saving…").assertIsNotEnabled()
        compose.onNodeWithText("Cancel").assertIsNotEnabled()

        gate.complete(Unit)
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Edit")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Message").assertDoesNotExist()
    }

    @Test
    fun `closes the editor when the draft changed in Gmail and shows the refusal inline`() {
        val changed = "This draft changed in Gmail since you started editing, so nothing was saved."
        show(onSave = { _, _ -> Result.failure(APIError.Status(409, changed, "serverError.emailDraft.changed")) })

        compose.onNodeWithText("Edit").performClick()
        compose.onNodeWithText("Save").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText(changed)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(changed).assertIsDisplayed()
        compose.onNodeWithText("Message").assertDoesNotExist()
        compose.onNodeWithText("Save").assertDoesNotExist()
    }

    @Test
    fun `any other refusal keeps what was typed and the editor open`() {
        var fail = true
        show(onSave = { _, _ ->
            if (fail) Result.failure(APIError.Status(502, "Gmail refused: busy")) else Result.success(Unit)
        })

        compose.onNodeWithText("Edit").performClick()
        compose.onNodeWithText("Launch").performTextReplacement("Launch (final)")
        compose.onNodeWithText("Save").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText("Gmail refused: busy")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Gmail refused: busy").assertIsDisplayed()
        compose.onNodeWithText("Launch (final)").assertIsDisplayed()
        compose.onNodeWithText("Save").assertIsDisplayed()
    }

    @Test
    fun `keeps the card usable when Send fails, with the refusal inline`() {
        show(onSend = { Result.failure(APIError.Status(502, "Gmail refused: busy")) })

        compose.onNodeWithText("Send").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText("Gmail refused: busy")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Gmail refused: busy").assertIsDisplayed()
        compose.onNodeWithText("Send").assertIsEnabled()
        compose.onNodeWithText("Ready to go.").assertIsDisplayed()
    }

    @Test
    fun `offers no Send or Edit for an HTML draft whose body shows as text`() {
        show(draft.copy(html = true, body = "<p>Hello <b>Ana</b></p><script>x()</script>"))
        compose.onNodeWithText("Hello Ana").assertIsDisplayed()
        compose.onNodeWithText("Send").assertDoesNotExist()
        compose.onNodeWithText("Edit").assertDoesNotExist()
        compose.onNodeWithText("Open in Gmail").assertIsDisplayed()
    }

    @Test
    fun `a sent copy folds to one line and reopens its read-only details`() {
        show(draft.copy(sentAt = 5.0))
        compose.onNodeWithText("Sent from Gmail").assertIsDisplayed()
        compose.onNodeWithText("ana@example.com").assertIsDisplayed()
        compose.onNodeWithText("Launch").assertDoesNotExist()
        compose.onNodeWithText("Ready to go.").assertDoesNotExist()
        compose.onNodeWithText("Send").assertDoesNotExist()
        compose.onNodeWithText("Edit").assertDoesNotExist()
        compose.onNodeWithText("Open in Gmail").assertDoesNotExist()

        compose.onNodeWithText("Sent from Gmail").performClick()
        compose.onNodeWithText("Launch").assertIsDisplayed()
        compose.onNodeWithText("cy@example.com").assertIsDisplayed()
        compose.onNodeWithText("Ready to go.").assertIsDisplayed()
        compose.onNodeWithText("Send").assertDoesNotExist()
        compose.onNodeWithText("Edit").assertDoesNotExist()
        compose.onNodeWithText("Open in Gmail").assertDoesNotExist()

        compose.onNodeWithText("Sent from Gmail").performClick()
        compose.onNodeWithText("Ready to go.").assertDoesNotExist()
    }

    @Test
    fun `a view-only copy keeps Open in Gmail but offers no Send or Edit`() {
        show(viewOnly = true)
        compose.onNodeWithText("Ready to go.").assertIsDisplayed()
        compose.onNodeWithText("Send").assertDoesNotExist()
        compose.onNodeWithText("Edit").assertDoesNotExist()
        compose.onNodeWithText("Open in Gmail").assertIsDisplayed()
    }

    @Test
    fun `a card with no thread is view-only`() {
        show(threadId = null)
        compose.onNodeWithText("Send").assertDoesNotExist()
        compose.onNodeWithText("Edit").assertDoesNotExist()
        compose.onNodeWithText("Open in Gmail").assertIsDisplayed()
    }

    @Test
    fun `drops the editor when the draft is sent meanwhile`() {
        var current by mutableStateOf(draft)
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize()) {
                    EmailDraftCardView(
                        messageId = "card-1",
                        card = current,
                        threadId = "t1",
                        isJa = false,
                        onSend = { Result.success(Unit) },
                        onSave = { _, _ -> Result.success(Unit) },
                        onOpenUrl = {},
                    )
                }
            }
        }
        compose.onNodeWithText("Edit").performClick()
        compose.onNodeWithText("Message").assertIsDisplayed()

        compose.runOnIdle { current = draft.copy(sentAt = 5.0) }
        compose.waitForIdle()
        compose.onNodeWithText("Message").assertDoesNotExist()
        compose.onNodeWithText("Save").assertDoesNotExist()
        compose.onNodeWithText("Ready to go.").assertDoesNotExist()
        compose.onNodeWithText("Sent from Gmail").assertIsDisplayed()
    }

    @Test
    fun `Japanese strings follow the app language`() {
        show(isJa = true)
        compose.onNodeWithText("Gmail の下書き").assertIsDisplayed()
        compose.onNodeWithText("宛先").assertIsDisplayed()
        compose.onNodeWithText("件名").assertIsDisplayed()
        compose.onNodeWithText("送信").assertIsDisplayed()
        compose.onNodeWithText("編集").assertIsDisplayed()
        compose.onNodeWithText("Gmail で開く").assertIsDisplayed()
    }
}
