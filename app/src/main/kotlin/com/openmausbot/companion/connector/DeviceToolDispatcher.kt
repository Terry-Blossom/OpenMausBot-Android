package com.openmausbot.companion.connector

import android.content.Context
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.openmausbot.companion.core.DeviceToolResult
import com.openmausbot.companion.core.Frame
import com.openmausbot.companion.permissions.CompanionPermissions
import com.openmausbot.companion.storage.ConnectorToolKind
import com.openmausbot.companion.storage.DeviceConnectorPreferences
import kotlinx.serialization.json.JsonObject

interface DeviceToolExecutor {
    suspend fun calendarList(args: JsonObject): JsonObject
    suspend fun contactsSearch(args: JsonObject): JsonObject
    suspend fun notificationsRecent(args: JsonObject): JsonObject
    suspend fun phoneDial(args: JsonObject): JsonObject
}

/**
 * Dispatches [Frame.DeviceToolRequest] frames to the corresponding Android
 * tool provider after verifying tool name, opt-in toggle state, and foreground
 * BAL constraints. Never logs arguments or personal data.
 */
class DeviceToolDispatcher(
    private val isToolEnabled: (ConnectorToolKind) -> Boolean,
    private val isAppInForeground: () -> Boolean,
    private val executor: DeviceToolExecutor,
) {
    constructor(
        context: Context,
        preferences: DeviceConnectorPreferences,
        permissions: CompanionPermissions,
    ) : this(
        isToolEnabled = preferences::isEnabled,
        isAppInForeground = {
            ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        },
        executor = AndroidDeviceTools(context.applicationContext, permissions),
    )

    suspend fun dispatch(request: Frame.DeviceToolRequest): DeviceToolResult {
        val kind = ConnectorToolKind.fromToolName(request.tool)
            ?: return DeviceToolResult(
                requestId = request.requestId,
                ok = false,
                error = "Unknown tool: ${request.tool}",
            )

        if (!isToolEnabled(kind)) {
            return DeviceToolResult(
                requestId = request.requestId,
                ok = false,
                error = "Tool '${request.tool}' is disabled in Android settings",
            )
        }

        if (kind == ConnectorToolKind.PHONE_DIAL && !isAppInForeground()) {
            return DeviceToolResult(
                requestId = request.requestId,
                ok = false,
                error = "Cannot open dialer while app is in background",
            )
        }

        return try {
            val result = when (kind) {
                ConnectorToolKind.CALENDAR -> executor.calendarList(request.args)
                ConnectorToolKind.CONTACTS -> executor.contactsSearch(request.args)
                ConnectorToolKind.NOTIFICATIONS -> executor.notificationsRecent(request.args)
                ConnectorToolKind.PHONE_DIAL -> executor.phoneDial(request.args)
            }
            DeviceToolResult(
                requestId = request.requestId,
                ok = true,
                result = result,
            )
        } catch (_: SecurityException) {
            DeviceToolResult(
                requestId = request.requestId,
                ok = false,
                error = "Permission denied for ${request.tool}",
            )
        } catch (e: IllegalArgumentException) {
            DeviceToolResult(
                requestId = request.requestId,
                ok = false,
                error = e.message ?: "Invalid arguments for ${request.tool}",
            )
        } catch (_: Throwable) {
            DeviceToolResult(
                requestId = request.requestId,
                ok = false,
                error = "Tool '${request.tool}' failed",
            )
        }
    }
}
