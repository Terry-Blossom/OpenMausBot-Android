package com.openmausbot.companion.ui

import com.openmausbot.companion.core.Connection
import com.openmausbot.companion.core.Session

/** What the switcher can honestly say about one saved computer. */
enum class SwitcherState {
    /** The active computer is live. */
    LIVE,

    /** The active computer is dialing right now. */
    CONNECTING,

    /** The active computer is unreachable; other saved computers are not checked until selected. */
    OFFLINE,

    /** The active pairing was revoked or the phone's token is gone. */
    NEEDS_PAIRING,

    /** The active computer is not connected at all. */
    NOT_CONNECTED,

    /** A saved computer that is not active. Its reachability is unknown until it is selected. */
    SAVED,
}

/** One row of the switcher sheet. */
data class SwitcherComputer(
    val id: String,
    val name: String,
    val address: String,
    val active: Boolean,
    val state: SwitcherState,
)

/**
 * The rules of the quick computer switcher, kept out of the composable so the
 * 2-tap promise and the wording can be pinned without a device.
 *
 * There is only one live runtime in [Session] at a time, so non-active saved
 * computers make no availability claim: naming one as "offline" would be a
 * guess, and the desktop rail's per-place reach is not sent to this phone.
 */
object ComputerSwitcherPolicy {
    /** How long the sheet waits for a switch before saying it did not complete. */
    const val SWITCH_TIMEOUT_MILLIS: Long = 10_000L

    /**
     * The chip appears whenever the phone is paired to at least one computer.
     * With one computer it still names where this phone is connected and opens a
     * sheet that can pair another; with several it is the quick switch. Without an
     * active pairing there is nothing to switch between, so no chip.
     */
    fun visible(active: Connection?, connections: List<Connection>): Boolean =
        active != null && connections.isNotEmpty()

    fun stateFor(connectionId: String, activeId: String?, status: Session.Status): SwitcherState {
        if (connectionId != activeId) return SwitcherState.SAVED
        return when (status) {
            Session.Status.Live -> SwitcherState.LIVE
            Session.Status.Connecting -> SwitcherState.CONNECTING
            is Session.Status.Offline -> SwitcherState.OFFLINE
            Session.Status.Unauthorized -> SwitcherState.NEEDS_PAIRING
            Session.Status.Unpaired -> SwitcherState.NOT_CONNECTED
        }
    }

    /** The current computer first, the rest in the order they were saved. */
    fun entries(connections: List<Connection>, activeId: String?, status: Session.Status): List<SwitcherComputer> {
        val active = connections.firstOrNull { it.id == activeId }
        val ordered = if (active == null) connections else listOf(active) + connections.filterNot { it.id == active.id }
        return ordered.map { connection ->
            SwitcherComputer(
                id = connection.id,
                name = connection.name.trim().ifEmpty { connection.displayAddress },
                address = connection.displayAddress,
                active = connection.id == activeId,
                state = stateFor(connection.id, activeId, status),
            )
        }
    }

    fun stateLabel(state: SwitcherState, isJa: Boolean): String = when (state) {
        SwitcherState.LIVE -> if (isJa) "接続済み" else "Connected"
        SwitcherState.CONNECTING -> if (isJa) "接続しています…" else "Connecting…"
        SwitcherState.OFFLINE -> if (isJa) "オフライン" else "Offline"
        SwitcherState.NEEDS_PAIRING -> if (isJa) "再ペアリングが必要" else "Needs pairing again"
        SwitcherState.NOT_CONNECTED -> if (isJa) "未接続" else "Not connected"
        SwitcherState.SAVED -> if (isJa) "このスマホに保存済み" else "Saved on this phone"
    }

    /** A row can be chosen when it is not already active and no other switch is running. */
    fun canChoose(entry: SwitcherComputer, switchingId: String?): Boolean =
        !entry.active && switchingId == null
}
