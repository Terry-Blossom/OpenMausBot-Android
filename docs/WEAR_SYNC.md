# Wear OS connection-info auto-sync (phone → watch)

This document describes the **sender** half of OpenMausBot's Wear OS companion
sync. The phone app publishes its active connection information over the Google
Play Services Wearable Data Layer so a paired watch can skip typing a server
address and 6-digit code by hand. Manual pairing on the watch stays available.

> Scope: this is **connection-info auto-sync only**. Automatically installing
> the phone app or the Wear app is a Google Play delivery feature and is **out
> of scope** here. Only the phone-side sender lives in this repository; the
> watch-side receiver is in the Wear OS companion app.

## Shared wire contract

`WearConnectionContract` (`app/src/main/kotlin/com/openmausbot/companion/wear/WearConnectionContract.kt`)
is the single source of the strings below and must match the Wear companion's
`WearConnectionContract.kt` exactly.

| Constant | Value |
| --- | --- |
| `DATA_PATH` | `/openmausbot/connection/v1` |
| `REQUEST_PATH` | `/openmausbot/connection/request` |
| `STATUS_PATH` | `/openmausbot/connection/status` |
| `PAYLOAD_VERSION` | `1` |
| `KEY_VERSION` | `version` (Int = `1`) |
| `KEY_CONNECTION_ID` | `connectionId` (String, phone `Connection.id`) |
| `KEY_BASE_URL` | `baseUrl` (String, normalized server origin) |
| `KEY_SERVER_NAME` | `serverName` (String, display name) |
| `KEY_TOKEN` | `token` (String, bearer token — secret) |
| `KEY_UPDATED_AT` | `updatedAt` (Long, epoch milliseconds) |

Status bodies are UTF-8 strings sent on `STATUS_PATH`:

| Constant | Value | Meaning |
| --- | --- | --- |
| `STATUS_SYNCED` | `synced` | The active connection (and token) was just published |
| `STATUS_UNPAIRED` | `unpaired` | The phone has no active connection; the DataItem was deleted |
| `STATUS_UNAVAILABLE` | `unavailable` | The token could not be read, the payload was invalid, or Play Services failed |

### DataItem (phone → watch)

- Path: `/openmausbot/connection/v1`, created with
  `PutDataMapRequest.create(DATA_PATH)` and marked urgent with `setUrgent()`.
- `DataClient.putDataItem(...)` writes a map with exactly the keys and types in
  the table above (`version` is always `1`).
- The watch stores the token only when it is non-empty and only as its
  `PHONE_SYNC` source; deleting this DataItem makes the watch clear `PHONE_SYNC`
  while leaving a manually entered connection alone.
- Clear/delete: `DataClient.deleteDataItems(Uri.parse("wear://*/openmausbot/connection/v1"))`.
  The `wear://*/<path>` wildcard host removes the phone-created item at this
  path regardless of which watch node is attached. The phone issues this delete
  when there is no active connection or the session becomes `Unpaired`.

### Message (watch → phone, and the reply)

- Sync request: `REQUEST_PATH = "/openmausbot/connection/request"`, empty
  payload, sent by the watch via `MessageClient`.
- `WearConnectionRequestService` (`WearableListenerService`) receives it. The
  manifest registers `com.google.android.gms.wearable.MESSAGE_RECEIVED` with
  `<data android:scheme="wear" android:host="*" android:pathPrefix="/openmausbot/connection/request" />`.
  Messages on any other path are ignored.
- The service hands the work to the Application's process scope, waits for
  `Session.awaitRestored()` (so a cold-start service never syncs a half-restored
  state), then reads the active connection, the session `Unpaired` status and
  the token from the shared `TokenStore`.
- Status reply: `MessageClient.sendMessage(nodeId, STATUS_PATH, status.toByteArray(UTF_8))`
  with one of `synced` / `unpaired` / `unavailable`.

Request handling matrix:

| Phone state | Action | Status reply |
| --- | --- | --- |
| Active connection, token `Found`, publish succeeds | Re-publish DataItem with `force = true` | `synced` |
| Active connection, publish fails / Play Services unavailable | None | `unavailable` |
| Active connection, token `Missing` or `Unavailable` | None | `unavailable` |
| No active connection (`connection == null`) | `clear()` (delete DataItem) | `unpaired` |
| Session status is `Session.Status.Unpaired` | `clear()` (delete DataItem even if a connection object is present) | `unpaired` |
| Any unexpected non-cancellation error | Best-effort `unavailable` reply | `unavailable` |

`CancellationException` is always rethrown; it is never converted to a status.

## Payload validation, normalization and dedupe

`WearConnectionPayload` is pure Kotlin (no Android/Play Services imports) and
JVM-testable. `create(...)` / `fromConnection(connection, token, updatedAt)`
return `null` instead of throwing when the data is unusable:

- `connectionId` is trimmed and must not be blank.
- `token` must not be blank and is otherwise kept exactly as stored. It is
  never included in `toString()`, exception messages, logs or return values.
- `baseUrl` must be an absolute `http` or `https` URI (case-insensitive
  scheme), with a non-empty host, no userinfo/query/fragment, a path that is
  empty or exactly `/`, a valid port if present, and no whitespace or control
  characters. This mirrors the phone's `CompanionEndpoint.normalizedUrl` rules.
  It is trimmed and normalized to `scheme://host[:port]` with a lowercase
  scheme and host and an explicit port preserved when supplied. A trailing `/`
  is dropped.
- `serverName` is trimmed; when blank it falls back to the normalized host
  (the watch also performs its own host fallback).
- `version` is always the contract's `1`.
- `updatedAt` is supplied by the publisher clock and is epoch milliseconds.

`fingerprint()` is the SHA-256 hex digest of the canonical content
(`version`, `connectionId`, `baseUrl`, `serverName`, `token`, length-prefixed)
and deliberately **excludes `updatedAt`**. `differsFrom(other)` compares
fingerprints. Any change to the token, base URL, connection id or server name
changes the fingerprint; a timestamp-only change does not. `toString()` always
renders the token as `<redacted>`.

## Publisher behavior (`WearConnectionPublisher`)

The publisher is pure logic over an injectable `WearConnectionTransport` and a
clock; production uses `PlayServicesWearTransport(context)`, which wraps
`Wearable.getDataClient(context)` / `Wearable.getMessageClient(context)`. JVM
unit tests inject a fake transport instead. One `Mutex` serializes all state
changes and transport calls:

- **Publish / dedupe:** the first publish calls `put` with the exact payload.
  Repeating `publish(connection, token)` with the same content fingerprint
  returns `SKIPPED_UNCHANGED` without calling `put`, even when the clock (and
  therefore `updatedAt`) advanced or the session status changed
  (`Connecting` → `Live` → `Offline`).
- **Changed content:** a new token, connection id, base URL or server name
  publishes again with a fresh `updatedAt`.
- **Failed put:** a failed or exception-throwing `put` returns `FAILED` and does
  not record the new fingerprint, so a later emission can retry. A failed
  *forced* put also forgets the old fingerprint because the watch may no longer
  hold the item.
- **Clear / delete:** `clear()` calls `delete` at least once (including the
  startup emission of an unpaired phone), suppresses consecutive clears while
  nothing has been published since, and a failed delete does not mark the state
  cleared. A clear after a publish deletes again; after a clear the same
  content publishes again.
- **Force:** `publish(connection, token, force = true)` bypasses the dedupe
  check even for unchanged content. `WearConnectionRequestService` uses this
  for every watch request because the watch may have lost its DataItem.
- **Errors:** non-cancellation exceptions from the transport (Play Services
  missing, Task failure/canceled, no watch node) become `false` / `FAILED`
  outcomes without crashing. `CancellationException` is always rethrown. Task
  awaiting uses `suspendCancellableCoroutine` + listeners; no extra
  `kotlin-coroutines-play-services` dependency and no blocking of the main
  thread.

## Application wiring

`OpenMausApp.onCreate()`:

- Creates one `KeystoreTokenStore(this)` and shares it between `Session` and the
  Wear service (`tokenStore`), so the service reads the same encrypted token the
  session paired with. Existing session behavior is unchanged.
- Initializes `wearConnectionPublisher = WearConnectionPublisher(this)`; its
  Play Services clients are created lazily, so startup does not touch the Data
  Layer.
- After `session.awaitRestored()`, subscribes to `combine(session.connection, session.status)`:
  - `connection == null` or `status is Session.Status.Unpaired` → `publisher.clear()`
  - otherwise reads the token for `connection.id`: `Found` → `publisher.publish(connection, token)`;
    `Missing` / `Unavailable` → no publish (nothing is logged).
  - non-cancellation exceptions are swallowed to keep the collector alive;
    `CancellationException` is rethrown.

## Dependency and shrinking

`app/build.gradle.kts` adds:

```kotlin
implementation("com.google.android.gms:play-services-wearable:19.0.0")
```

`app/proguard-rules.pro` already keeps the Play Services surface
(`-keep class com.google.android.gms.** { *; }` and
`-dontwarn com.google.android.gms.**`); those rules must stay so the release
build's R8 pass does not strip the Wearable APIs. Existing UI, preview build
type and tests are untouched. `applicationId` stays
`com.terryblossom.openmausbot`.

## Platform constraint: same app id and signing key

Android's Wearable Data Layer only connects apps that share the **same
`applicationId`** (`com.terryblossom.openmausbot`) and are signed with the
**same signing key** on the phone and Wear OS builds. The OS enforces this
match; the phone cannot sync to a differently signed watch build.

- Never commit signing keys, keystores, `keystore.properties`, `local.properties`,
  store/key passwords, pairing codes or tokens. Release signing material is
  supplied outside version control (environment secrets or the gitignored
  properties file); the watch build must be signed with the matching key.
- The local `debug` build uses the local debug signing key; a `release` build
  uses the maintainer's key. Phone and watch must use the same variant/key to
  see each other.
- The existing `preview` build type keeps its `.preview` `applicationIdSuffix`
  and is therefore a separate package: it does not participate in Data Layer
  sync with the watch app. Its behavior is intentionally unchanged.

## Verification status

Covered by JVM unit tests in
`app/src/test/kotlin/com/openmausbot/companion/wear/`:

- exact contract constants, payload conversion for LAN `http` and hosted
  `https`, validation/normalization, fingerprint/diff behavior and redacted
  `toString()`;
- publisher dedupe, changed-content republish, failed-put retry, clear
  suppression/ordering, force republish, cancellation rethrow and
  non-cancellation failure mapping, status reply bytes/path/node;
- request-handler matrix (`synced` / `unpaired` / `unavailable`, force publish,
  token errors, delete/publish failures, no token in any output).

**Not verified here (needs real devices):**

- actual Play Services Data Layer delivery between a real phone and a real
  Wear OS watch/emulator;
- the same-`applicationId` + same-signing-key OS handshake in practice;
- runtime behavior when Google Play Services is absent or outdated on a phone
  (the code catches failures, but this has not been exercised on such a
  device);
- cold-start `WearableListenerService` delivery, background/OEM restrictions,
  and the watch's receiver behavior (`PHONE_SYNC` vs `MANUAL` clearing);
- the minified release build at runtime (keep rules are present but only
  `assembleDebug` / JVM tests are verified in this change);
- `PlayServicesWearTransport`'s `setUrgent()` / wildcard delete path against
  live Play Services.
