package com.openmausbot.companion.storage

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Supported Android Connector tools that can be individually opted into
 * by the user in Settings.
 */
enum class ConnectorToolKind(val toolName: String) {
    CALENDAR("android_calendar_list"),
    CONTACTS("android_contacts_search"),
    NOTIFICATIONS("android_notifications_recent"),
    PHONE_DIAL("android_phone_dial"),
    ;

    companion object {
        fun fromToolName(name: String): ConnectorToolKind? =
            entries.firstOrNull { it.toolName == name }
    }
}

/** Snapshot of all Android Connector tool opt-in switches (all default false). */
data class DeviceConnectorConfig(
    val calendarEnabled: Boolean = false,
    val contactsEnabled: Boolean = false,
    val notificationsEnabled: Boolean = false,
    val phoneDialEnabled: Boolean = false,
) {
    fun isEnabled(kind: ConnectorToolKind): Boolean = when (kind) {
        ConnectorToolKind.CALENDAR -> calendarEnabled
        ConnectorToolKind.CONTACTS -> contactsEnabled
        ConnectorToolKind.NOTIFICATIONS -> notificationsEnabled
        ConnectorToolKind.PHONE_DIAL -> phoneDialEnabled
    }
}

/**
 * Durable opt-in toggles for Android Connector tools. All 4 tools default to
 * disabled (`false`) and must be explicitly enabled by the user.
 */
class DeviceConnectorPreferences(private val prefs: SharedPreferences) {

    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE),
    )

    private val _config = MutableStateFlow(readConfig())
    val config: StateFlow<DeviceConnectorConfig> = _config.asStateFlow()

    fun isEnabled(kind: ConnectorToolKind): Boolean = _config.value.isEnabled(kind)

    /** Persists the toggle synchronously via `commit()` and updates [config]. */
    fun setEnabled(kind: ConnectorToolKind, enabled: Boolean): Boolean {
        if (isEnabled(kind) == enabled) return true
        val saved = prefs.edit().putBoolean(keyFor(kind), enabled).commit()
        if (saved) {
            _config.value = readConfig()
        }
        return saved
    }

    private fun readConfig(): DeviceConnectorConfig = DeviceConnectorConfig(
        calendarEnabled = prefs.getBoolean(KEY_CALENDAR_ENABLED, false),
        contactsEnabled = prefs.getBoolean(KEY_CONTACTS_ENABLED, false),
        notificationsEnabled = prefs.getBoolean(KEY_NOTIFICATIONS_ENABLED, false),
        phoneDialEnabled = prefs.getBoolean(KEY_PHONE_DIAL_ENABLED, false),
    )

    private fun keyFor(kind: ConnectorToolKind): String = when (kind) {
        ConnectorToolKind.CALENDAR -> KEY_CALENDAR_ENABLED
        ConnectorToolKind.CONTACTS -> KEY_CONTACTS_ENABLED
        ConnectorToolKind.NOTIFICATIONS -> KEY_NOTIFICATIONS_ENABLED
        ConnectorToolKind.PHONE_DIAL -> KEY_PHONE_DIAL_ENABLED
    }

    companion object {
        const val NAME = "openmaus.device_connector"
        const val KEY_CALENDAR_ENABLED = "calendar_enabled"
        const val KEY_CONTACTS_ENABLED = "contacts_enabled"
        const val KEY_NOTIFICATIONS_ENABLED = "notifications_enabled"
        const val KEY_PHONE_DIAL_ENABLED = "phone_dial_enabled"
    }
}
