package com.openmausbot.companion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openmausbot.companion.storage.AppLanguage

/**
 * The three first-run surfaces — the behavioural port of
 * `ios/App/OnboardingViews.swift`.
 *
 * What is ported is the **timing and the routing**: the app says what it is
 * before it asks for anything, offers a way to defer that leads somewhere
 * useful, and explains notifications only once a pairing has made approvals and
 * finished work real. The gradient, the hero avatar, the glass inset and the
 * `DisclosureGroup` are not ported — Material is the right idiom here, and the
 * standing policy is that behaviour mirrors iOS while painting goes native.
 */

/** The sentences these screens are made of, named so a test can look them up. */
object OnboardingCopy {
    const val WELCOME_TITLE = "Take your bots with you"
    const val WELCOME_SUBTITLE =
        "Open chats, approve actions, and send new work from your phone."
    const val WELCOME_CONNECT = "Connect my computer"
    const val NOT_NOW = "Not now"

    const val UNPAIRED_HOME_TITLE = "Connect when you're ready"
    const val UNPAIRED_HOME_BODY =
        "Pair this phone with OpenMausBot to see your chats and respond to your bots."
    const val UNPAIRED_HOME_HINT =
        "On your computer, open OpenMausBot → Settings → Phone."
    const val UNPAIRED_HOME_CONNECT = "Connect computer"

    const val NOTIFICATIONS_TITLE = "Stay in the loop"

    /**
     * The limit is stated here rather than softened, and it is the same sentence
     * Settings shows, from [SettingsPolicy.NOTIFICATIONS_FOOTER]: someone
     * deciding whether to grant this should be told what it can and cannot do
     * before the system sheet appears, not after.
     */
    const val NOTIFICATIONS_BODY = SettingsPolicy.NOTIFICATIONS_FOOTER
    const val NOTIFICATIONS_APPROVALS = "Approvals that are waiting for you"
    const val NOTIFICATIONS_FINISHED = "Finished work and important updates"
    const val NOTIFICATIONS_ENABLE = "Enable notifications"
}

/**
 * First launch. Says what the app is, then offers exactly two answers — and the
 * second one is real: "Not now" leads to [UnpairedHomeScreen], not back here.
 *
 * Nothing on this screen asks the system for anything. That is the whole point
 * of it existing.
 */
@Composable
private fun OnboardingLanguagePicker(
    selected: AppLanguage,
    onSelect: (AppLanguage) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Twenty autonyms stay a single compact pill showing the current choice:
    // tapping opens a scrollable menu, so the picker never pushes the welcome
    // copy off small screens and never overflows the width.
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable { expanded = true }
                .padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = selected.displayName,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Icon(
                imageVector = Icons.Filled.ArrowDropDown,
                contentDescription = null,
                tint = secondaryTint,
                modifier = Modifier.size(18.dp),
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            AppLanguage.entries.forEach { lang ->
                val active = lang == selected
                DropdownMenuItem(
                    text = {
                        Text(
                            text = lang.displayName,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    trailingIcon = if (active) {
                        { Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                    } else {
                        null
                    },
                    onClick = {
                        expanded = false
                        onSelect(lang)
                    },
                )
            }
        }
    }
}

@Composable
fun WelcomeScreen(onConnect: () -> Unit, onSkip: () -> Unit) {
    val prefs = LocalCompanion.current.chatPreferences
    val language by prefs.language.collectAsState()
    val isJa = language == AppLanguage.JA
    OnboardingLayout(
        actions = {
            Button(onClick = onConnect, modifier = Modifier.fillMaxWidth()) {
                Text(if (isJa) "コンピューターに接続" else OnboardingCopy.WELCOME_CONNECT)
            }
            TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) {
                Text(if (isJa) "あとで" else OnboardingCopy.NOT_NOW)
            }
        },
    ) {
        OnboardingLanguagePicker(
            selected = language,
            onSelect = { prefs.setLanguage(it) },
        )
        Spacer(Modifier.height(4.dp))
        OnboardingHero(Icons.AutoMirrored.Filled.Send)
        Text(
            text = if (isJa) "ボットをいつでも手元に" else OnboardingCopy.WELCOME_TITLE,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Text(
            text = if (isJa) {
                "スマートフォンからチャットを開き、承認や新しい依頼をすぐに送れます。"
            } else {
                OnboardingCopy.WELCOME_SUBTITLE
            },
            style = MaterialTheme.typography.bodyLarge,
            color = secondaryTint,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Benefit(
            icon = Icons.AutoMirrored.Filled.Send,
            title = if (isJa) "PCの会話をそのままポケットに" else "Your chats, in your pocket",
            detail = if (isJa) "コンピューターで進めていた会話をそのまま続けられます。" else "Pick up the same conversations from your computer.",
        )
        Benefit(
            icon = Icons.Filled.CheckCircle,
            title = if (isJa) "確認が必要なときにすぐ応答" else "Respond when a bot needs you",
            detail = if (isJa) "デスクに戻らなくても承認リクエストを確認できます。" else "Review approvals without going back to your desk.",
        )
        Benefit(
            icon = Icons.Filled.Lock,
            title = if (isJa) "プライバシー重視の設計" else "Private by design",
            detail = if (isJa) "信頼できる自分のコンピューターだけを選んで接続します。" else "You choose which trusted computer this phone connects to.",
        )
    }
}

/**
 * Where "Not now" leads. A home that is useful without a pairing: it says how to
 * get one, offers the way in, and — the part iOS puts in a toolbar and this puts
 * in a header — reaches Settings, so notifications can be recovered later
 * without first entering a pairing flow the person just declined.
 */
@Composable
fun UnpairedHomeScreen(onConnect: () -> Unit, onOpenSettings: () -> Unit) {
    val prefs = LocalCompanion.current.chatPreferences
    val language by prefs.language.collectAsState()
    val isJa = language == AppLanguage.JA
    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "OpenMausBot",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).padding(start = 10.dp),
                )
                ChromeButton(
                    icon = Icons.Filled.Settings,
                    contentDescription = if (isJa) "設定" else "Settings",
                    onClick = onOpenSettings,
                )
            }
            OnboardingLanguagePicker(
                selected = language,
                onSelect = { prefs.setLanguage(it) },
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        HorizontalDivider()
        OnboardingLayout(
            actions = {
                Button(onClick = onConnect, modifier = Modifier.fillMaxWidth()) {
                    Text(if (isJa) "コンピューターに接続" else OnboardingCopy.UNPAIRED_HOME_CONNECT)
                }
            },
        ) {
            OnboardingHero(Icons.Filled.Phone)
            Text(
                text = if (isJa) "準備ができたら接続しましょう" else OnboardingCopy.UNPAIRED_HOME_TITLE,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Text(
                text = if (isJa) {
                    "このスマートフォンを OpenMausBot とペアリングすると、チャットやボットへの応答ができます。"
                } else {
                    OnboardingCopy.UNPAIRED_HOME_BODY
                },
                style = MaterialTheme.typography.bodyLarge,
                color = secondaryTint,
                textAlign = TextAlign.Center,
            )
            Text(
                text = if (isJa) {
                    "PC側で「OpenMausBot → 設定 → デバイス」を開いてください。"
                } else {
                    OnboardingCopy.UNPAIRED_HOME_HINT
                },
                style = MaterialTheme.typography.bodyMedium,
                color = secondaryTint,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * The only screen in this app that asks for the notification permission, and it
 * is reached only after a first pairing has committed.
 *
 * Both buttons end the step: [onEnable] fires the system prompt through the one
 * object allowed to fire it, and "Not now" declines without one. Either way the
 * step is answered once — see the marker's lifecycle in
 * [com.openmausbot.companion.core.NotificationOnboardingPolicy].
 */
@Composable
fun NotificationOnboardingScreen(
    enabling: Boolean,
    onEnable: () -> Unit,
    onSkip: () -> Unit,
) {
    val language by LocalCompanion.current.chatPreferences.language.collectAsState()
    val isJa = language == AppLanguage.JA
    OnboardingLayout(
        actions = {
            Button(
                onClick = onEnable,
                enabled = !enabling,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (enabling) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text(if (isJa) "通知を有効にする" else OnboardingCopy.NOTIFICATIONS_ENABLE)
                }
            }
            TextButton(
                onClick = onSkip,
                enabled = !enabling,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (isJa) "あとで" else OnboardingCopy.NOT_NOW)
            }
        },
    ) {
        OnboardingHero(Icons.Filled.Notifications)
        Text(
            text = if (isJa) "大事な更新を見逃さない" else OnboardingCopy.NOTIFICATIONS_TITLE,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Text(
            text = if (isJa) {
                "アプリが接続中またはバックグラウンド維持中に、ボットの完了や承認待ちをお知らせします。"
            } else {
                OnboardingCopy.NOTIFICATIONS_BODY
            },
            style = MaterialTheme.typography.bodyMedium,
            color = secondaryTint,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Benefit(
            icon = Icons.Filled.CheckCircle,
            title = if (isJa) "あなたの承認を待っている操作" else OnboardingCopy.NOTIFICATIONS_APPROVALS,
            detail = null,
        )
        Benefit(
            icon = Icons.AutoMirrored.Filled.Send,
            title = if (isJa) "完了した作業と重要な更新" else OnboardingCopy.NOTIFICATIONS_FINISHED,
            detail = null,
        )
    }
}

/** Scrolling body, actions pinned to the bottom — the same frame for all three. */
@Composable
private fun OnboardingLayout(
    actions: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            content()
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            actions()
        }
    }
}

/**
 * A tinted disc behind one glyph. iOS draws a hero mascot here; Android draws
 * the shape Material draws, which is this.
 */
@Composable
private fun OnboardingHero(icon: ImageVector) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = CircleShape,
        modifier = Modifier.size(104.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(44.dp),
            )
        }
    }
}

@Composable
private fun Benefit(icon: ImageVector, title: String, detail: String?) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            detail?.let {
                Text(text = it, style = MaterialTheme.typography.bodyMedium, color = secondaryTint)
            }
        }
    }
}
