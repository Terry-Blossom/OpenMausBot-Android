package com.openmausbot.companion.ui

import com.openmausbot.companion.core.EmailDraftCardData
import com.openmausbot.companion.core.EmailDraftEdit
import com.openmausbot.companion.core.splitAddresses
import kotlin.test.Test
import kotlin.test.assertEquals

class EmailDraftCardPolicyTest {
    private fun card(
        to: List<String> = listOf("ana@example.com"),
        cc: List<String> = listOf("cy@example.com"),
        bcc: List<String> = emptyList(),
        subject: String = "Launch",
        body: String = "Ready to go.",
        html: Boolean = false,
    ) = EmailDraftCardData(
        draftId = "r-123",
        botId = "b1",
        to = to,
        cc = cc,
        bcc = bcc,
        subject = subject,
        body = body,
        html = html,
    )

    @Test
    fun `plain bodies stay exactly as written`() {
        assertEquals("Plain\n  text", draftBodyText(card(body = "Plain\n  text")))
        assertEquals("<b>not markup when plain</b>", draftBodyText(card(body = "<b>not markup when plain</b>", html = false)))
    }

    @Test
    fun `html bodies show their text with paragraphs and line breaks and never markup`() {
        assertEquals(
            "Hello\n\nAna\nReady?\n\nOne\nTwo",
            draftBodyText(
                card(
                    html = true,
                    body = "<p>Hello</p>\n  <p>Ana<br>Ready?</p><ul><li>One</li><li>Two</li></ul>",
                ),
            ),
        )
        assertEquals("Hello\n\nAna", draftBodyText(card(html = true, body = "<div>Hello<p>Ana</p></div>")))
        assertEquals("Hello Ana", draftBodyText(card(html = true, body = "<p>Hello <b>Ana</b></p><script>x()</script>")))
        assertEquals(
            "Tom & Jerry <3 😀\nNext",
            draftBodyText(card(html = true, body = "<p>Tom &amp; Jerry &lt;3 &#x1F600;<br>Next</p>")),
        )
        assertEquals("Body", draftBodyText(card(html = true, body = "<html><head><title>T</title><style>.x{}</style></head><body><p>Body</p></body></html>")))
        assertEquals("a   b", draftBodyText(card(html = true, body = "<pre>a   b</pre>")))
        assertEquals("safe", draftBodyText(card(html = true, body = "<p>safe</p><script>alert(1)</script><style>p{color:red}</style>")))
    }

    @Test
    fun `editing fields round-trip joined lists through splitAddresses`() {
        val original = card(bcc = listOf("dee@example.com"), subject = "Launch")
        val fields = emailDraftFields(original)
        assertEquals("ana@example.com", fields.to)
        assertEquals("cy@example.com", fields.cc)
        assertEquals("dee@example.com", fields.bcc)
        assertEquals("Launch", fields.subject)
        assertEquals("Ready to go.", fields.body)

        val base = emailDraftBase(original)
        assertEquals(EmailDraftEdit(original.to, original.cc, original.bcc, original.subject, original.body), base)

        val edited = emailDraftEdit(fields.copy(to = "ana@example.com, ben@example.com", subject = "Launch (final)"))
        assertEquals(listOf("ana@example.com", "ben@example.com"), edited.to)
        assertEquals(listOf("cy@example.com"), edited.cc)
        assertEquals(listOf("dee@example.com"), edited.bcc)
        assertEquals("Launch (final)", edited.subject)
        assertEquals("Ready to go.", edited.body)
        assertEquals(base, emailDraftBase(original))

        assertEquals(listOf("one@example.com", "two@example.com", "three@example.com"), splitAddresses("one@example.com; two@example.com\n three@example.com"))
    }
}
