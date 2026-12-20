package com.openmausbot.companion.wear

/**
 * Wire contract shared with the Wear OS companion (`WearConnectionContract.kt`).
 *
 * These values are the boundary between two separately built apps: changing a
 * path, key or status value here without the matching change on the watch side
 * silently stops syncing. Keep this object free of Android and Play Services
 * imports so unit tests on the JVM can pin the exact strings.
 */
object WearConnectionContract {
    /** DataItem path the phone publishes the active connection to. */
    const val DATA_PATH = "/openmausbot/connection/v1"

    /** Message path the watch sends to ask the phone to publish again. */
    const val REQUEST_PATH = "/openmausbot/connection/request"

    /** Message path the phone answers a request on. */
    const val STATUS_PATH = "/openmausbot/connection/status"

    /** Payload schema version stored under [KEY_VERSION]. */
    const val PAYLOAD_VERSION = 1

    const val KEY_VERSION = "version"
    const val KEY_CONNECTION_ID = "connectionId"
    const val KEY_BASE_URL = "baseUrl"
    const val KEY_SERVER_NAME = "serverName"

    /**
     * Bearer token. This is the one secret in the contract: it must never be
     * logged, put in an exception message, included in `toString()` or committed.
     */
    const val KEY_TOKEN = "token"

    /** Epoch milliseconds when the phone produced this payload. */
    const val KEY_UPDATED_AT = "updatedAt"

    /** UTF-8 status body: connection information was (re)published. */
    const val STATUS_SYNCED = "synced"

    /** UTF-8 status body: the phone has no active pairing to sync. */
    const val STATUS_UNPAIRED = "unpaired"

    /** UTF-8 status body: the phone could not read the token or reach Play Services. */
    const val STATUS_UNAVAILABLE = "unavailable"
}
