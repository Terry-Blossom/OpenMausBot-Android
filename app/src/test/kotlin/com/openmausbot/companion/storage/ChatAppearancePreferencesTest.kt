package com.openmausbot.companion.storage

import android.content.Context
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Issue #49 Tier 2-7 persistence: the skin preset and bubble accent share the
 * existing chat-preferences file and StateFlow/setter pattern, survive a new
 * instance (process restart), default to the untouched pre-existing look, and
 * fall back safely on values written by a newer or unknown build.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChatAppearancePreferencesTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    private fun store(name: String): ChatPreferences = ChatPreferences(
        context.getSharedPreferences(name, Context.MODE_PRIVATE),
    )

    @Test
    fun `fresh preferences keep the untouched default look`() {
        val prefs = store("chat-appearance-defaults")
        assertEquals(AppSkin.DEFAULT, prefs.skin.value)
        assertEquals(BubbleAccent.DEFAULT, prefs.bubbleAccent.value)
        // Migration guarantee: the pre-existing theme/font settings still start
        // at their old defaults; the new keys are simply absent.
        assertEquals(AppThemeMode.SYSTEM, prefs.themeMode.value)
        assertEquals(ChatFontSize.MEDIUM, prefs.chatFontSize.value)
        assertFalse(prefs.skin.value == AppSkin.MIDNIGHT)
    }

    @Test
    fun `skin choice survives a new preferences instance and leaves theme mode alone`() {
        val name = "chat-appearance-skin"
        val prefs = store(name)
        prefs.setThemeMode(AppThemeMode.DARK)
        prefs.setSkin(AppSkin.LINEN)

        val restored = store(name)
        assertEquals(AppSkin.LINEN, restored.skin.value)
        assertEquals(AppThemeMode.DARK, restored.themeMode.value)
        // Selecting a skin must not rewrite the theme mode behind the person's back.
        assertEquals("dark", context.getSharedPreferences(name, Context.MODE_PRIVATE)
            .getString("companion.prefs.themeMode", null))

        restored.setSkin(AppSkin.MIDNIGHT)
        assertEquals(AppSkin.MIDNIGHT, store(name).skin.value)
        restored.setSkin(AppSkin.DEFAULT)
        assertEquals(AppSkin.DEFAULT, store(name).skin.value)
    }

    @Test
    fun `bubble accent survives a new preferences instance`() {
        val name = "chat-appearance-accent"
        val prefs = store(name)
        prefs.setBubbleAccent(BubbleAccent.ORANGE)
        assertEquals(BubbleAccent.ORANGE, store(name).bubbleAccent.value)
        assertEquals(BubbleAccent.ORANGE, prefs.bubbleAccent.value)

        prefs.setBubbleAccent(BubbleAccent.PINK)
        assertEquals(BubbleAccent.PINK, store(name).bubbleAccent.value)

        prefs.setBubbleAccent(BubbleAccent.DEFAULT)
        assertEquals(BubbleAccent.DEFAULT, store(name).bubbleAccent.value)
        // Bubble accent is independent of the skin preference.
        assertEquals(AppSkin.DEFAULT, store(name).skin.value)
    }

    @Test
    fun `unknown or differently cased stored values resolve safely`() {
        val name = "chat-appearance-unknown"
        context.getSharedPreferences(name, Context.MODE_PRIVATE).edit()
            .putString("companion.prefs.skin", "atelier") // a real PC skin Android doesn't ship
            .putString("companion.prefs.bubbleAccent", "chartreuse")
            .commit()
        val unknown = store(name)
        assertEquals(AppSkin.DEFAULT, unknown.skin.value)
        assertEquals(BubbleAccent.DEFAULT, unknown.bubbleAccent.value)

        context.getSharedPreferences(name, Context.MODE_PRIVATE).edit()
            .putString("companion.prefs.skin", "Graphite")
            .putString("companion.prefs.bubbleAccent", "PURPLE")
            .commit()
        val cased = store(name)
        assertEquals(AppSkin.GRAPHITE, cased.skin.value)
        assertEquals(BubbleAccent.PURPLE, cased.bubbleAccent.value)
    }

    @Test
    fun `skin and accent wire values match the PC skin ids and stable names`() {
        assertEquals("midnight", AppSkin.MIDNIGHT.wireValue)
        assertEquals("daylight", AppSkin.DAYLIGHT.wireValue)
        assertEquals("graphite", AppSkin.GRAPHITE.wireValue)
        assertEquals("linen", AppSkin.LINEN.wireValue)
        assertEquals("default", AppSkin.DEFAULT.wireValue)
        assertEquals(AppSkin.DAYLIGHT, AppSkin.fromWire("daylight"))
        assertEquals(AppSkin.DEFAULT, AppSkin.fromWire(null))
        assertEquals(BubbleAccent.BLUE, BubbleAccent.fromWire("blue"))
        assertEquals(BubbleAccent.DEFAULT, BubbleAccent.fromWire(null))
        assertEquals(
            listOf("default", "blue", "green", "purple", "orange", "pink"),
            BubbleAccent.entries.map { it.wireValue },
        )
    }
}
