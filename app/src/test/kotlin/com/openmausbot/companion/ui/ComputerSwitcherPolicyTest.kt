package com.openmausbot.companion.ui

import com.openmausbot.companion.core.Connection
import com.openmausbot.companion.core.Session
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ComputerSwitcherPolicyTest {
    private val air = Connection(id = "air", name = "MacBook Air", host = "air.local", port = 8810)
    private val pro = Connection(id = "pro", name = "MacBook Pro", host = "pro.local", port = 8810)

    @Test
    fun `the chip shows whenever a computer is actively paired`() {
        assertTrue(ComputerSwitcherPolicy.visible(air, listOf(air)))
        assertTrue(ComputerSwitcherPolicy.visible(air, listOf(air, pro)))
        assertFalse(ComputerSwitcherPolicy.visible(null, listOf(air, pro)))
        assertFalse(ComputerSwitcherPolicy.visible(air, emptyList()))
    }

    @Test
    fun `the active computer comes first and the rest keep their saved order`() {
        val entries = ComputerSwitcherPolicy.entries(
            connections = listOf(air, pro),
            activeId = pro.id,
            status = Session.Status.Live,
        )
        assertEquals(listOf("pro", "air"), entries.map { it.id })
        assertTrue(entries.first().active)
        assertFalse(entries.last().active)
        assertEquals("MacBook Pro", entries.first().name)
        assertEquals("pro.local", entries.first().address)
        assertEquals(SwitcherState.LIVE, entries.first().state)
        // A saved computer that is not active makes no reachability claim.
        assertEquals(SwitcherState.SAVED, entries.last().state)
    }

    @Test
    fun `an unnamed saved computer falls back to its address`() {
        val unnamed = air.copy(name = "   ")
        val entry = ComputerSwitcherPolicy.entries(listOf(unnamed), unnamed.id, Session.Status.Live).single()
        assertEquals("air.local", entry.name)
    }

    @Test
    fun `the active row carries the connection state and only the active row does`() {
        assertEquals(SwitcherState.LIVE, ComputerSwitcherPolicy.stateFor("air", "air", Session.Status.Live))
        assertEquals(SwitcherState.CONNECTING, ComputerSwitcherPolicy.stateFor("air", "air", Session.Status.Connecting))
        assertEquals(
            SwitcherState.OFFLINE,
            ComputerSwitcherPolicy.stateFor("air", "air", Session.Status.Offline("No route")),
        )
        assertEquals(SwitcherState.NEEDS_PAIRING, ComputerSwitcherPolicy.stateFor("air", "air", Session.Status.Unauthorized))
        assertEquals(SwitcherState.NOT_CONNECTED, ComputerSwitcherPolicy.stateFor("air", "air", Session.Status.Unpaired))
        assertEquals(
            SwitcherState.SAVED,
            ComputerSwitcherPolicy.stateFor("pro", "air", Session.Status.Offline("No route")),
        )
    }

    @Test
    fun `state labels are localized and cover every state`() {
        assertEquals("Connected", ComputerSwitcherPolicy.stateLabel(SwitcherState.LIVE, isJa = false))
        assertEquals("接続済み", ComputerSwitcherPolicy.stateLabel(SwitcherState.LIVE, isJa = true))
        assertEquals("Connecting…", ComputerSwitcherPolicy.stateLabel(SwitcherState.CONNECTING, isJa = false))
        assertEquals("Offline", ComputerSwitcherPolicy.stateLabel(SwitcherState.OFFLINE, isJa = false))
        assertEquals("Needs pairing again", ComputerSwitcherPolicy.stateLabel(SwitcherState.NEEDS_PAIRING, isJa = false))
        assertEquals("Not connected", ComputerSwitcherPolicy.stateLabel(SwitcherState.NOT_CONNECTED, isJa = false))
        assertEquals("Saved on this phone", ComputerSwitcherPolicy.stateLabel(SwitcherState.SAVED, isJa = false))
        assertEquals("このスマホに保存済み", ComputerSwitcherPolicy.stateLabel(SwitcherState.SAVED, isJa = true))
    }

    @Test
    fun `a switch cannot be started for the active row or while another is running`() {
        val entries = ComputerSwitcherPolicy.entries(listOf(air, pro), air.id, Session.Status.Live)
        assertFalse(ComputerSwitcherPolicy.canChoose(entries.first(), switchingId = null))
        assertTrue(ComputerSwitcherPolicy.canChoose(entries.last(), switchingId = null))
        assertFalse(ComputerSwitcherPolicy.canChoose(entries.last(), switchingId = pro.id))
    }
}
