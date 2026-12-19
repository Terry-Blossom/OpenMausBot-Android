package com.openmausbot.companion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openmausbot.companion.core.Connection
import com.openmausbot.companion.core.PairingInvite
import com.openmausbot.companion.core.PairingRouteError
import com.openmausbot.companion.core.ServerPairingRetryError
import com.openmausbot.companion.core.requiresCustomServerTransport
import com.openmausbot.companion.discovery.DiscoveredService
import com.openmausbot.companion.discovery.DiscoveryState
import com.openmausbot.companion.discovery.toConnection
import com.openmausbot.companion.storage.AppLanguage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Pairing: scan the computer's QR, confirm its identity, and connect — the port
 * of `ios/App/PairingView.swift`.
 *
 * Three ways in, because discovery is allowed to fail. NSD finds the computer by
 * name when the network cooperates; when it does not — a guest network with
 * multicast off, a responder that could not take port 5353 — the address the
 * desktop panel prints is typed instead.
 *
 * Only the first of the three is on screen to begin with. The other two live
 * behind **Other ways to connect**, and opening that is what starts a browse and
 * what asks for the nearby-devices permission a browse needs — the port of
 * `.onChange(of: showingOtherWays)` in `ios/App/PairingView.swift`. This screen
 * used to browse from the moment it existed, so someone who only ever meant to
 * scan the QR code printed on their own computer paid for a local search they
 * never looked at, and met a permission dialog to make it work.
 *
 * A scan never pairs by itself. A scanned or deep-linked invite fills the form
 * and the user confirms the computer's name and address before anything is
 * redeemed (§6).
 */
@Composable
fun PairingScreen(onCancel: () -> Unit) {
    val environment = LocalCompanion.current
    val session = environment.session
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // `PairingView.swift` fires `Haptics.selection()` on every one of these:
    // scanning, picking a discovered computer, taking a typed address, both
    // submits, and going back to the list.
    val haptics = rememberHaptics()

    val secrets = PairingSecrets
    LaunchedEffect(context) { UiPreferences.init(context) }
    val allowCustomInSettings by UiPreferences.allowCustomServerTransport.collectAsState()
    val language by environment.chatPreferences.language.collectAsState()
    val isJa = language == AppLanguage.JA

    // Kept in process memory only (not `rememberSaveable`), because users may paste full
    // pairing URLs containing one-time credentials that must never enter savedInstanceState (§6).
    var manualAddress by remember { mutableStateOf("") }
    // Persist only an explicit per-screen checkbox override so Settings changes in either
    // direction take effect while an explicit user uncheck survives rotation.
    var allowCustomUrlOverride by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val allowCustomUrl = allowCustomUrlOverride ?: allowCustomInSettings
    // Saved instance state holds the computer and a handle, never a secret. A
    // rotation keeps the same process, so PairingSecrets still has the scanned
    // credential and the typed digits; a restore after the system killed the app
    // gets an empty store, and the confirm step asks for a rescan rather than
    // replaying a token that may already have been redeemed (§6).
    var pending by rememberSaveable(stateSaver = PendingPairingSaver) {
        mutableStateOf<PendingPairing?>(null)
    }
    // A pending pairing restored after a process restart carries a handle this
    // store never minted, so writes to it would go nowhere and the next rotation
    // would find the code field empty again. Give a typed pairing a fresh slot
    // before it accepts input; a scanned one stays orphaned, which is the rescan
    // case.
    LaunchedEffect(pending?.handle) {
        val current = pending ?: return@LaunchedEffect
        val rebound = current.rebindingIfOrphaned(secrets)
        if (rebound !== current) pending = rebound
    }
    // Read back out of the process-scoped store, so a rotation does not lose the
    // digits and a process restart does.
    var code by remember(pending?.handle) { mutableStateOf(secrets.code(pending?.handle)) }
    // Presentational only: the spinner and the disabled buttons. Whether an
    // attempt is in flight is the secret store's answer, not this flag's —
    // `PairingSecrets` is the one object that can refuse to replace the slot.
    var pairing by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<PairingFailure?>(null) }
    var showingScanner by remember { mutableStateOf(false) }
    // "Looking…" forever is not an answer. After a few seconds with nothing
    // found, say the thing that is almost always true.
    var searchedLongEnough by remember { mutableStateOf(false) }
    // Closed to begin with, so the QR path — the one the desktop points at — is
    // the whole screen until somebody asks for more.
    var showingOtherWays by rememberSaveable { mutableStateOf(false) }

    val permissionSnapshot by environment.permissions.snapshot.collectAsState()

    LaunchedEffect(showingOtherWays) {
        searchedLongEnough = false
        if (!showingOtherWays) return@LaunchedEffect
        // Nearby devices, and on API 37 the local network, are asked for here
        // and nowhere else in the app. This is the first moment the app has any
        // use for them, and the person has just said what that use is.
        val missing = environment.permissions.discoveryPermissions()
        if (missing.isNotEmpty()) environment.requestPermissions(missing)
        delay(8_000)
        searchedLongEnough = true
    }

    // The credential goes to the process-scoped store; only the handle is ever
    // held by composition state, and the handle is minted with the computer it
    // belongs to, so this screen never has two halves to line up.
    fun openPending(connection: Connection, fromScan: Boolean, credential: String? = null) {
        val opened = PendingPairing.opening(secrets, connection, fromScan, credential) ?: return
        pending = opened
        code = ""
        failure = null
    }

    val invite by session.pairingInvite.collectAsState()
    // One key, and it is the invite. `takeInvite` refuses while a redemption
    // holds the slot, and what brings the refused invitation back is not a
    // second key on this effect but `endAttemptTaking` in submit's `finally` —
    // releasing the slot is the retry. Opening the confirmation and emptying
    // the queue are one transaction on the other side of the boundary, which is
    // what `accept(_:)` in `ios/App/PairingView.swift` expresses as
    // `guard submission.allowsNavigation`.
    LaunchedEffect(invite) {
        val accepted = invite ?: return@LaunchedEffect
        val next = secrets.takeInvite(pending, accepted, session::consumePairingInvite)
        if (next !== pending) {
            pending = next
            code = ""
            failure = null
        }
    }

    // Session raises pairing problems through actionError; on this screen they
    // belong next to the form rather than in a modal on top of it.
    val actionError by session.actionErrorFlow.collectAsState()
    LaunchedEffect(actionError) {
        val message = actionError ?: return@LaunchedEffect
        failure = PairingFailure(message)
        session.actionError = null
    }

    // Cold, and collected only while the panel is open: collecting is what
    // starts the browse, and cancelling the collection is what stops it. The key
    // is the panel, so closing it tears the browse down the way `.onDisappear`
    // does on iOS — and entering this screen starts nothing at all.
    val discovery by produceState<DiscoveryState>(DiscoveryState.Idle, showingOtherWays) {
        if (!showingOtherWays) {
            value = DiscoveryState.Idle
            return@produceState
        }
        environment.discovery.discover().collect { value = it }
    }

    if (showingScanner) {
        QrScannerScreen(
            onCancel = { showingScanner = false },
            validate = { payload ->
                if (PairingInvite.parse(payload, allowCustomServerTransport = allowCustomInSettings) == null) {
                    if (!allowCustomInSettings &&
                        PairingInvite.parse(payload, allowCustomServerTransport = true) != null
                    ) {
                        if (isJa) {
                            "このペアリング QR はカスタム非 HTTPS アドレスを使用しています。信頼できるネットワークの場合は、先に「設定 → カスタム接続 → 任意の URL / IP を許可（QR・手動入力）」を有効にしてください。"
                        } else {
                            "This pairing QR uses a custom non-HTTPS address. Enable \"Allow custom server URLs & IPs\" in Settings first if you trust this network."
                        }
                    } else {
                        if (isJa) {
                            "OpenMausBot のペアリング QR コードではありません。"
                        } else {
                            "That isn't an OpenMausBot pairing QR code."
                        }
                    }
                } else {
                    // Session decides whether this invite may be accepted at all
                    // (already paired, credential already burned) and publishes
                    // it as `pairingInvite` for the confirm step above.
                    session.receivePairingURL(
                        payload,
                        allowCustomServerTransport = allowCustomInSettings,
                    )
                    showingScanner = false
                    null
                }
            },
        )
        return
    }

    fun submit(connection: Connection, credential: String, cameFromScanner: Boolean) {
        val selectedHandle = pending?.handle
        val pairRequestId = secrets.pairRequestId(selectedHandle) ?: return
        // Claims the slot for this redemption. It refuses a second submit, and
        // from here the store will not open a slot for an arriving deep link,
        // so the credential being redeemed cannot be replaced under it.
        if (!secrets.beginAttempt(selectedHandle)) return
        pairing = true
        failure = null
        scope.launch {
            try {
                session.pair(connection, credential, pairRequestId)
                // Every cleanup below names the handle this attempt owns. The
                // slot may already belong to a newer invite, and erasing that
                // one would cost the user a trip back to the computer (§6).
                secrets.clear(selectedHandle)
            } catch (error: Throwable) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                val primary = session.actionError ?: error.message ?: "Pairing failed."
                val detail = (error as? ServerPairingRetryError)
                    ?.cause
                    ?.message
                    ?.let(::sanitizeDiagnosticDetail)
                    ?.takeIf { it != primary }
                failure = PairingFailure(primary, detail)
                session.actionError = null
                when (pairingFailureDisposition(error, cameFromScanner)) {
                    PairingFailureDisposition.RETAIN_ATTEMPT -> {
                        // Neither the credential nor its request id leaves memory: Retry is the
                        // same idempotent logical request, possibly recovering a lost response.
                    }
                    PairingFailureDisposition.DROP_SCANNED_ATTEMPT -> {
                        if (pending?.handle == selectedHandle) pending = null
                        secrets.clear(selectedHandle)
                    }
                    PairingFailureDisposition.RESET_TYPED_ATTEMPT -> {
                        if (pending?.handle == selectedHandle) code = ""
                        secrets.resetAttempt(selectedHandle)
                    }
                }
            } finally {
                // Releasing the slot is also the retry. An invite that landed in
                // the window before Session marked this attempt was published
                // rather than deferred, and refused above; this is where it is
                // finally taken, in the same step that frees the slot.
                val next = secrets.endAttemptTaking(
                    handle = selectedHandle,
                    current = pending,
                    invite = session.pairingInvite.value,
                    consume = session::consumePairingInvite,
                )
                if (next !== pending) {
                    pending = next
                    code = ""
                    failure = null
                }
                pairing = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (isJa) "コンピューターとペアリング" else "Pair with a computer",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            // The way back out, which the first run needs and which iOS puts in
            // the same place. Refused while a redemption is in flight, because a
            // credential that may already have reached the computer must not be
            // abandoned halfway (§6) — the port of `.disabled(!allowsNavigation)`.
            TextButton(onClick = onCancel, enabled = !pairing) { Text(if (isJa) "あとで" else "Not now") }
        }

        val selected = pending
        if (selected != null) {
            CodeSection(
                isJa = isJa,
                confirmation = PairingConfirmation.of(selected, secrets),
                code = code,
                onCodeChange = { value ->
                    val normalized = value.uppercase(java.util.Locale.ROOT)
                        .filter { it in 'A'..'Z' || it in '0'..'9' }.take(12)
                    code = normalized
                    secrets.setCode(selected.handle, normalized)
                },
                pairing = pairing,
                onSubmit = { credential ->
                    haptics.play(HapticCue.SELECT)
                    submit(selected.connection, credential, selected.fromScan)
                },
                onCancel = {
                    haptics.play(HapticCue.SELECT)
                    pending = null
                    code = ""
                    secrets.clear(selected.handle)
                    failure = null
                },
            )
        } else {
            SetupSection(
                isJa = isJa,
                onScan = {
                    haptics.play(HapticCue.SELECT)
                    failure = null
                    showingScanner = true
                },
            )
            OtherWaysSection(
                isJa = isJa,
                expanded = showingOtherWays,
                onToggle = {
                    haptics.play(HapticCue.SELECT)
                    showingOtherWays = !showingOtherWays
                },
            ) {
                DiscoverySection(
                    isJa = isJa,
                    discovery = discovery,
                    searchedLongEnough = searchedLongEnough,
                    onChoose = { service ->
                        haptics.play(HapticCue.SELECT)
                        failure = null
                        val connection = service.toConnection()
                        if (connection == null) {
                            failure = PairingFailure(
                                if (isJa) {
                                    "そのコンピューターからアドレスが返されませんでした。PC 側の「設定 → デバイス」に表示されているアドレスを入力してください。"
                                } else {
                                    "That computer did not answer with an address. " +
                                        "Enter the address shown in Phone settings instead."
                                },
                            )
                        } else {
                            openPending(connection, fromScan = false)
                        }
                    },
                )
                // Next to the list it makes empty, and only once the search it
                // describes is the thing on screen.
                if (permissionSnapshot.discoveryNeedsRequest) {
                    Text(
                        text = if (isJa) {
                            "このネットワークの検索には ${permissionSnapshot.missingDiscovery.joinToString()} の許可が必要です。オフのままでも QR コードや下のアドレス入力から接続できます。"
                        } else {
                            "Searching this network needs " +
                                "${permissionSnapshot.missingDiscovery.joinToString()}, which is " +
                                "still off. The QR code and the address below work without it."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = secondaryTint,
                    )
                }
                ManualSection(
                    isJa = isJa,
                    address = manualAddress,
                    onAddressChange = {
                        manualAddress = it
                        failure = null
                    },
                    allowCustomUrl = allowCustomUrl,
                    onAllowCustomUrlChange = { checked ->
                        allowCustomUrlOverride = checked
                        failure = null
                    },
                    onContinue = {
                        haptics.play(HapticCue.SELECT)
                        failure = null
                        val trimmed = manualAddress.trim()
                        val invite = PairingInvite.parse(
                            trimmed,
                            allowCustomServerTransport = allowCustomUrl,
                        )
                        if (invite != null) {
                            // Clear immediately so the credential does not linger in the field
                            // and route through Session so spent-credential checks and inviteLock
                            // apply identically to QR scans and deep links (§6).
                            manualAddress = ""
                            session.receivePairingURL(
                                trimmed,
                                allowCustomServerTransport = allowCustomUrl,
                            )
                        } else if (!allowCustomUrl &&
                            PairingInvite.parse(trimmed, allowCustomServerTransport = true) != null
                        ) {
                            failure = PairingFailure(
                                if (isJa) {
                                    "リモートアドレスでの HTTP はデフォルトでブロックされています。https:// を使うか、信頼できるネットワークの場合は上の「任意の URL / IP を許可する」にチェックを入れてください。"
                                } else {
                                    "HTTP is blocked for remote addresses by default. Use https://, or check \"Allow any custom URL or IP\" above if you trust this network."
                                },
                            )
                        } else {
                            val connection = Connection.parse(trimmed)
                            if (connection == null) {
                                failure = PairingFailure(
                                    if (isJa) "有効なアドレスを入力してください。" else AddressEdit.INVALID,
                                )
                            } else {
                                val configured = if (allowCustomUrl && connection.requiresCustomServerTransport) {
                                    connection.copy(allowCustomServerTransport = true)
                                } else {
                                    connection
                                }
                                openPending(configured, fromScan = false)
                            }
                        }
                    },
                )
            }
        }

        failure?.let { currentFailure ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = currentFailure.message,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
                currentFailure.detail?.let { detail ->
                    Text(
                        text = detail,
                        color = secondaryTint,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * The QR code is the way in; this is everything else, folded away until asked
 * for. Opening it is a decision with a cost — a local search, and the permission
 * that search needs — so it is a decision the person makes, not one the screen
 * makes for them.
 */
@Composable
private fun OtherWaysSection(
    isJa: Boolean = false,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TextButton(onClick = onToggle, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (isJa) "その他の接続方法" else "Other ways to connect",
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Start,
                    fontWeight = FontWeight.SemiBold,
                )
                Icon(
                    imageVector = if (expanded) {
                        Icons.Filled.KeyboardArrowUp
                    } else {
                        Icons.Filled.KeyboardArrowDown
                    },
                    contentDescription = null,
                )
            }
        }
        if (expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(24.dp)) { content() }
        }
    }
}

internal enum class PairingFailureDisposition {
    RETAIN_ATTEMPT,
    DROP_SCANNED_ATTEMPT,
    RESET_TYPED_ATTEMPT,
}

/** Route ambiguity and retryable server refusals keep the same logical request alive. */
internal fun pairingFailureDisposition(
    error: Throwable,
    cameFromScanner: Boolean,
): PairingFailureDisposition = when {
    error is PairingRouteError || error is ServerPairingRetryError -> PairingFailureDisposition.RETAIN_ATTEMPT
    cameFromScanner -> PairingFailureDisposition.DROP_SCANNED_ATTEMPT
    else -> PairingFailureDisposition.RESET_TYPED_ATTEMPT
}

@Composable
private fun SetupSection(isJa: Boolean = false, onScan: () -> Unit) {
    SectionCard(title = if (isJa) "コンピューター側での操作" else "On your computer") {
        Text(
            if (isJa) "1.  OpenMausBot → 設定 → デバイス を開く" else "1.  Open OpenMausBot → Settings → Phone",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            if (isJa) "2.  「スマートフォンを設定」を選ぶ" else "2.  Choose Set up a phone",
            style = MaterialTheme.typography.bodyMedium,
        )
        Button(onClick = onScan, modifier = Modifier.fillMaxWidth()) {
            Text(if (isJa) "QR コードをスキャン" else "Scan QR Code")
        }
        Text(
            text = if (isJa) {
                "QR コードをスキャンしてコンピューター名を確認するだけで、アドレスと認証情報が安全に入力されます。"
            } else {
                "Scan the QR code, check the computer name, and confirm. The address and " +
                    "one-time credential are filled securely for you."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = secondaryTint,
        )
    }
}

@Composable
private fun DiscoverySection(
    isJa: Boolean = false,
    discovery: DiscoveryState,
    searchedLongEnough: Boolean,
    onChoose: (DiscoveredService) -> Unit,
) {
    val active = discovery as? DiscoveryState.Active
    SectionCard(title = if (isJa) "同じネットワーク上" else "On this network") {
        val problem = active?.failure
        when {
            problem != null -> Text(problem, style = MaterialTheme.typography.bodyMedium, color = secondaryTint)

            active == null || active.found.isEmpty() -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text(if (isJa) "検索中…" else "Looking…", color = secondaryTint, style = MaterialTheme.typography.bodyMedium)
                }
                if (searchedLongEnough) {
                    // NSD is multicast: it does not cross subnets, and guest
                    // networks usually block it between clients even within one.
                    // Different Wi-Fi on the two devices is by far the most
                    // common reason this list stays empty.
                    Text(
                        text = if (isJa) {
                            "まだ見つかりません。スマートフォンとコンピューターが同じ Wi-Fi ネットワークに接続されているか確認してください（ゲストネットワークでは端末同士の通信がブロックされることがあります）。下のアドレス入力から直接接続することもできます。"
                        } else {
                            "Nothing found yet. Check that this phone and your computer are on " +
                                "the same Wi-Fi network — a guest network often blocks them from seeing " +
                                "each other. You can always enter the address below instead."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = secondaryTint,
                    )
                    // The honest answer when a network refuses to cooperate.
                    Text(
                        text = if (isJa) {
                            "見つからない場合は、両方の端末に Tailscale をインストールして同じアカウントでサインインすると、「設定 → デバイス」に表示される .ts.net のアドレスで接続できます。"
                        } else {
                            "If it never appears, install Tailscale on both and sign in to the " +
                                "same account — Phone settings will then show a name ending in " +
                                ".ts.net to enter below."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = secondaryTint,
                    )
                }
            }

            else -> Unit
        }

        active?.found?.forEach { service ->
            TextButton(
                onClick = { onChoose(service) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(service.name, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start)
            }
        }
    }
}

@Composable
private fun ManualSection(
    isJa: Boolean = false,
    address: String,
    onAddressChange: (String) -> Unit,
    allowCustomUrl: Boolean,
    onAllowCustomUrlChange: (Boolean) -> Unit,
    onContinue: () -> Unit,
) {
    SectionCard(title = if (isJa) "またはアドレス／ペアリング URL を入力" else "Or enter the address or pairing link") {
        OutlinedTextField(
            value = address,
            onValueChange = onAddressChange,
            placeholder = {
                Text(
                    if (isJa) {
                        "https://mac.example/pair#code=... または 192.168.1.42:8810"
                    } else {
                        "https://mac.example/pair#code=... or 192.168.1.42:8810"
                    },
                )
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
        )
        CustomTransportOptInRow(
            isJa = isJa,
            checked = allowCustomUrl,
            onCheckedChange = onAllowCustomUrlChange,
        )
        Button(
            onClick = onContinue,
            enabled = address.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (isJa) "続ける" else "Continue")
        }
        Text(
            text = if (isJa) {
                "PC 側の「設定 → デバイス」に表示されているアドレス、フルのペアリング URL（.../pair#code=...）、ローカル IP、または macbook.tail1234.ts.net:8810 などを入力してください。"
            } else {
                "Whatever Phone settings on your computer shows — a full pairing link " +
                    "(.../pair#code=...), a secure https:// address, an address on this " +
                    "network, or a Tailscale name like macbook.tail1234.ts.net:8810."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = secondaryTint,
        )
    }
}

private data class PairingFailure(
    val message: String,
    val detail: String? = null,
)

/** Strip control/bidi characters, collapse whitespace, and cap diagnostic detail length. */
internal fun sanitizeDiagnosticDetail(raw: String): String? = raw
    .map { ch ->
        when {
            ch == '\n' || ch == '\r' || ch == '\t' -> ' '
            ch.isISOControl() || Character.getType(ch) == Character.FORMAT.toInt() -> null
            else -> ch
        }
    }
    .filterNotNull()
    .joinToString("")
    .replace(Regex("\\s+"), " ")
    .trim()
    .take(200)
    .takeIf { it.isNotEmpty() }

@Composable
internal fun CustomTransportOptInRow(
    isJa: Boolean,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = MIN_TOUCH_TARGET)
                .clip(RoundedCornerShape(10.dp))
                .toggleable(
                    value = checked,
                    role = Role.Checkbox,
                    onValueChange = onCheckedChange,
                )
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Checkbox(
                checked = checked,
                onCheckedChange = null,
            )
            Text(
                text = if (isJa) {
                    "任意の URL / IP（暗号化されていない HTTP を含む）を許可する"
                } else {
                    "Allow any custom URL or IP (including unencrypted HTTP)"
                },
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
        }
        if (checked) {
            CustomTransportWarningBanner(isJa = isJa)
        }
    }
}

@Composable
internal fun CustomTransportWarningBanner(isJa: Boolean) {
    Text(
        text = if (isJa) PairingCopy.CUSTOM_TRANSPORT_WARNING_JA else PairingCopy.CUSTOM_TRANSPORT_WARNING,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.errorContainer)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    )
}

@Composable
private fun CodeSection(
    isJa: Boolean = false,
    confirmation: PairingConfirmation,
    code: String,
    onCodeChange: (String) -> Unit,
    pairing: Boolean,
    onSubmit: (String) -> Unit,
    onCancel: () -> Unit,
) {
    SectionCard(title = if (isJa) "コンピューターの確認" else "Confirm computer") {
        // Name and address sit above the branch, as they do in `PairingView.swift`:
        // the user is confirming which computer at which address, and that is the
        // same question whether the credential came from a QR code or the six
        // digits are about to be typed.
        Text(confirmation.name, style = MaterialTheme.typography.titleMedium)
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(if (isJa) "アドレス" else "Address", color = secondaryTint, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.weight(1f))
            Text(confirmation.address, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
        }
        val localizedNotice = if (!isJa) {
            confirmation.notice
        } else {
            when (confirmation.step) {
                is PairingConfirmation.Step.Confirm ->
                    "今スキャンした QR コードのコンピューターである場合のみ続行してください。信頼できる Wi-Fi ネットワークまたは Tailnet を使用してください。"
                PairingConfirmation.Step.EnterCode ->
                    "PC またはサーバーに表示されているペアリングコードを入力してください："
                PairingConfirmation.Step.Rescan ->
                    "アプリが再起動されたため、もう一度 QR コードをスキャンしてください。"
            }
        }
        Text(localizedNotice, style = MaterialTheme.typography.bodyMedium, color = secondaryTint)
        if (confirmation.customTransportWarning != null) {
            CustomTransportWarningBanner(isJa = isJa)
        }

        when (val step = confirmation.step) {
            is PairingConfirmation.Step.Confirm -> Button(
                onClick = { onSubmit(step.credential) },
                enabled = !pairing,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (pairing) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text(if (isJa) "このコンピューターとペアリング" else "Pair with this computer")
                }
            }

            PairingConfirmation.Step.EnterCode -> {
                OutlinedTextField(
                    value = code,
                    onValueChange = onCodeChange,
                    placeholder = { Text(if (isJa) "6桁または ABCD-EFGH-JKLM のコード" else "6-digit or ABCD-EFGH-JKLM code") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    textStyle = MaterialTheme.typography.headlineSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        textAlign = TextAlign.Center,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = { onSubmit(code) },
                    enabled = PairingInvite.isPairingCode(code) && !pairing,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (pairing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text(if (isJa) "接続" else "Connect")
                    }
                }
            }

            // The app was restarted between the scan and the confirmation. The
            // token may already have reached the computer, and §6 is absolute
            // about never sending one twice, so there is nothing to retry here —
            // only the computer's name and address, and the way back.
            PairingConfirmation.Step.Rescan -> Unit
        }

        OutlinedButton(onClick = onCancel, enabled = !pairing, modifier = Modifier.fillMaxWidth()) {
            Text(if (isJa) "別のコンピューターを選択" else "Choose a different computer")
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = secondaryTint,
        )
        HorizontalDivider()
        Spacer(Modifier.height(2.dp))
        content()
    }
}
