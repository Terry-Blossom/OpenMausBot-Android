package com.openmausbot.companion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openmausbot.companion.core.ConfigStatus
import com.openmausbot.companion.core.VoiceProvider
import kotlinx.coroutines.launch

/** What Settings → Voice says and offers — the decisions of `ios/App/VoiceSettingsView.swift`. */
object VoiceSettingsRules {
    const val HEADER: String = "Calls and spoken replies"
    const val HEADER_FOOTER: String = "Calls use the voice set up on your computer. Each bot's voice is chosen on its profile."
    const val SYSTEM_NOTE: String = "This computer is using its built-in voices. Switch to ElevenLabs to use a key from here."
    const val KEY_FOOTER: String =
        "The key is checked and stored on your computer, never on this phone. Get one at elevenlabs.io → Settings → API Keys."
    const val SAVED: String = "Key saved. Calls are ready."
    const val REMOVED: String = "Key removed."

    const val HEADER_JA: String = "通話と読み上げ"
    const val HEADER_FOOTER_JA: String =
        "通話にはコンピューターで設定した音声を使用します。各ボットの音声はプロフィールで選択します。"
    const val SYSTEM_NOTE_JA: String =
        "このコンピューターは内蔵の音声を使用しています。ここからキーを使うには ElevenLabs に切り替えてください。"
    const val KEY_FOOTER_JA: String =
        "キーはコンピューター上で検証・保存され、このスマートフォンには保存されません。" +
            "elevenlabs.io → Settings → API Keys で取得できます。"
    const val SAVED_JA: String = "キーを保存しました。通話の準備ができました。"
    const val REMOVED_JA: String = "キーを削除しました。"

    fun header(isJa: Boolean = false): String = if (isJa) HEADER_JA else HEADER

    fun headerFooter(isJa: Boolean = false): String = if (isJa) HEADER_FOOTER_JA else HEADER_FOOTER

    fun systemNote(isJa: Boolean = false): String = if (isJa) SYSTEM_NOTE_JA else SYSTEM_NOTE

    fun keyFooter(isJa: Boolean = false): String = if (isJa) KEY_FOOTER_JA else KEY_FOOTER

    fun saved(isJa: Boolean = false): String = if (isJa) SAVED_JA else SAVED

    fun removed(isJa: Boolean = false): String = if (isJa) REMOVED_JA else REMOVED

    fun statusText(status: ConfigStatus?, isJa: Boolean = false): String? = status?.let {
        if (it.isTTSConfigured) {
            if (isJa) "準備完了" else "Ready"
        } else {
            if (isJa) "未設定" else "Not set up"
        }
    }

    fun usesSystemVoices(status: ConfigStatus?): Boolean = status?.voiceProvider == VoiceProvider.SYSTEM

    /** The key section is drawn only under ElevenLabs; the built-in engine has no key to enter. */
    fun showsKeyField(status: ConfigStatus?): Boolean = !usesSystemVoices(status)

    fun saveLabel(status: ConfigStatus?, isJa: Boolean = false): String =
        if (status?.isTTSConfigured == true) {
            if (isJa) "キーを置き換える" else "Replace key"
        } else {
            if (isJa) "キーを保存" else "Save key"
        }

    fun canSave(key: String, saving: Boolean): Boolean = !saving && key.isNotBlank()

    fun canRemove(status: ConfigStatus?, saving: Boolean): Boolean = !saving && status?.isTTSConfigured == true
}

/**
 * Voice: the key that lets a bot talk, set from the phone — the port of
 * `ios/App/VoiceSettingsView.swift`.
 *
 * The desktop has this under App Settings → Voice. The credential lives on
 * the computer, in the same config the desktop writes, so entering it here is
 * the same as entering it there: one PUT, the server checks the key against
 * ElevenLabs before saving, and the key never comes back in any response.
 * What the phone shows afterwards is only whether one is on file.
 */
@Composable
fun VoiceSettingsScreen(onBack: () -> Unit) {
    val session = LocalCompanion.current.session
    val isJa = LocalAppStrings.current.isJa
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<ConfigStatus?>(null) }
    var key by rememberSaveable { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var messageIsError by remember { mutableStateOf(false) }

    suspend fun refresh() {
        status = session.configStatus()
    }

    LaunchedEffect(Unit) { refresh() }

    fun run(action: suspend () -> String?, success: String?) {
        scope.launch {
            saving = true
            message = null
            try {
                val error = action()
                if (error != null) {
                    message = error
                    messageIsError = true
                    return@launch
                }
                message = success
                messageIsError = false
                refresh()
            } finally {
                saving = false
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = if (isJa) "戻る" else "Back")
            }
            Text(if (isJa) "音声" else "Voice", style = MaterialTheme.typography.titleMedium)
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(VoiceSettingsRules.header(isJa).uppercase(), style = MaterialTheme.typography.labelMedium, color = secondaryTint)
                HorizontalDivider()
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (isJa) "ステータス" else "Status", style = MaterialTheme.typography.bodyMedium, color = secondaryTint, modifier = Modifier.weight(1f))
                    val text = VoiceSettingsRules.statusText(status, isJa)
                    if (text == null) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text(
                            text = text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (status?.isTTSConfigured == true) AppColors.status.success else secondaryTint,
                        )
                    }
                }
                if (VoiceSettingsRules.usesSystemVoices(status)) {
                    Text(VoiceSettingsRules.systemNote(isJa), style = MaterialTheme.typography.bodyMedium, color = secondaryTint)
                    ActionRow(text = if (isJa) "ElevenLabs を使う" else "Use ElevenLabs", enabled = !saving) {
                        run({ session.updateVoiceProvider("elevenlabs") }, success = null)
                    }
                }
                Text(VoiceSettingsRules.headerFooter(isJa), style = MaterialTheme.typography.bodyMedium, color = secondaryTint)
            }

            if (VoiceSettingsRules.showsKeyField(status)) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("ELEVENLABS", style = MaterialTheme.typography.labelMedium, color = secondaryTint)
                    HorizontalDivider()
                    OutlinedTextField(
                        value = key,
                        onValueChange = { key = it },
                        label = { Text(if (isJa) "ElevenLabs API キー" else "ElevenLabs API key") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.weight(1f)) {
                            ActionRow(
                                text = VoiceSettingsRules.saveLabel(status, isJa),
                                enabled = VoiceSettingsRules.canSave(key, saving),
                            ) {
                                val entered = key
                                run(
                                    {
                                        val error = session.updateVoiceKey(entered)
                                        if (error == null) key = ""
                                        error
                                    },
                                    success = VoiceSettingsRules.saved(isJa),
                                )
                            }
                        }
                        if (saving) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    }
                    if (VoiceSettingsRules.canRemove(status, saving = false)) {
                        ActionRow(text = if (isJa) "キーを削除" else "Remove key", enabled = !saving, destructive = true) {
                            run({ session.updateVoiceKey("") }, success = VoiceSettingsRules.removed(isJa))
                        }
                    }
                    message?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (messageIsError) MaterialTheme.colorScheme.error else AppColors.status.success,
                        )
                    }
                    Text(VoiceSettingsRules.keyFooter(isJa), style = MaterialTheme.typography.bodyMedium, color = secondaryTint)
                }
            } else {
                message?.let { Text(text = it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}
