package com.openmausbot.companion.ui

import android.net.nsd.NsdManager
import com.openmausbot.companion.audio.VoiceNoteController
import com.openmausbot.companion.audio.VoiceNoteErrorCode
import com.openmausbot.companion.audio.VoiceNotePlaybackError
import com.openmausbot.companion.audio.VoicePreviewController
import com.openmausbot.companion.audio.VoicePreviewErrorCode
import com.openmausbot.companion.avatar.AvatarImageErrorCode
import com.openmausbot.companion.avatar.AvatarImageRules
import com.openmausbot.companion.avatar.PreparedAvatar
import com.openmausbot.companion.browser.CloudDesktopBrowserErrorCode
import com.openmausbot.companion.core.APIError
import com.openmausbot.companion.core.ActivityDetail
import com.openmausbot.companion.core.AttachmentPolicy
import com.openmausbot.companion.core.AttachmentPolicyErrorCode
import com.openmausbot.companion.core.AttachmentPolicyException
import com.openmausbot.companion.core.AvatarCrop
import com.openmausbot.companion.core.CompanionEndpoint
import com.openmausbot.companion.core.CompanionEndpointKind
import com.openmausbot.companion.core.ConfigFlag
import com.openmausbot.companion.core.ConfigStatus
import com.openmausbot.companion.core.Connection
import com.openmausbot.companion.core.ConnectionAdvice
import com.openmausbot.companion.core.ConnectionFailure
import com.openmausbot.companion.core.Fleet
import com.openmausbot.companion.core.Instance
import com.openmausbot.companion.core.Message
import com.openmausbot.companion.core.MessageDestination
import com.openmausbot.companion.core.ModelCatalog
import com.openmausbot.companion.core.ModelOption
import com.openmausbot.companion.core.OptionCard
import com.openmausbot.companion.core.PendingMessageAttachment
import com.openmausbot.companion.core.ProviderSnapshot
import com.openmausbot.companion.core.QuickReply
import com.openmausbot.companion.core.Session
import com.openmausbot.companion.core.TokenStore
import com.openmausbot.companion.core.UserErrorCode
import com.openmausbot.companion.core.localizeCoreMessage
import com.openmausbot.companion.dictation.DictationErrorCode
import com.openmausbot.companion.dictation.SpeechDictation
import com.openmausbot.companion.discovery.DiscoveryErrorCode
import com.openmausbot.companion.discovery.DiscoveryRetry
import com.openmausbot.companion.discovery.DiscoveryState
import com.openmausbot.companion.sharing.TranscriptShareErrorCode
import com.openmausbot.companion.sharing.TranscriptShareFailure
import com.openmausbot.companion.storage.KeystoreErrorCode
import com.openmausbot.companion.storage.TokenStoreException
import com.openmausbot.companion.storage.localizedKeystoreError
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Issue #50: the inline Japanese copy added in Phase 1 and Phase 2.
 *
 * Every localized helper keeps its English default byte-identical to the string
 * the app shipped before, so the existing English assertions elsewhere in the
 * suite still pin the same words; these tests pin the other arm — that asking
 * for Japanese returns real Japanese text instead of the English string again,
 * and that placeholders survive both arms.
 */
class LocalizationRegressionTest {

    private fun assertJapanese(text: String, label: String = text) {
        assertTrue(text.isNotBlank(), "$label should not be blank")
        val hasJapanese = text.any { ch ->
            ch in '\u3040'..'\u30FF' || ch in '\u4E00'..'\u9FFF' || ch in '\uFF00'..'\uFFEF'
        }
        assertTrue(hasJapanese, "$label should be Japanese, was: $text")
    }

    private fun assertBoth(en: String, ja: String, label: String) {
        assertTrue(en.isNotBlank(), "$label English should not be blank")
        assertJapanese(ja, label)
        assertNotEquals(en, ja, "$label should actually be translated")
    }

    // ---- SnoozeRules -------------------------------------------------------

    @Test
    fun `snooze presets and stop label have Japanese arms`() {
        assertEquals(
            listOf("Until new activity", "Until 6 PM", "Until 9 AM tomorrow"),
            SnoozeRules.presets.map { it.label },
        )
        assertEquals(
            listOf("Until new activity", "Until 6 PM", "Until 9 AM tomorrow"),
            SnoozeRules.presets.map { it.localizedLabel(false) },
        )
        val ja = SnoozeRules.presets.map { it.localizedLabel(true) }
        assertEquals(ja.size, ja.toSet().size, "Japanese preset labels should be distinct")
        SnoozeRules.presets.forEachIndexed { index, preset ->
            assertBoth(preset.label, preset.localizedLabel(true), "preset $index")
        }
        assertEquals("Stop snoozing", SnoozeRules.stopSnoozing(false))
        assertJapanese(SnoozeRules.stopSnoozing(true))
        assertNotEquals(SnoozeRules.stopSnoozing(false), SnoozeRules.stopSnoozing(true))
    }

    // ---- SharePayload ------------------------------------------------------

    @Test
    fun `share format chooser titles have Japanese arms`() {
        assertEquals("Share as Markdown", SharePayload.chooserTitle(ShareFormat.MARKDOWN))
        assertEquals("Share as JSON", SharePayload.chooserTitle(ShareFormat.JSON))
        assertFalse(ShareFormat.MARKDOWN.labelJa == ShareFormat.MARKDOWN.label)
        assertFalse(ShareFormat.JSON.labelJa == ShareFormat.JSON.label)
        for (format in ShareFormat.entries) {
            assertBoth(format.label, SharePayload.chooserTitle(format, isJa = true), format.wire)
            assertEquals(SharePayload.chooserTitle(format, true), SharePayload.formatLabel(format, true))
        }
        // Wire names and extensions never translate.
        assertEquals("markdown", ShareFormat.MARKDOWN.wire)
        assertEquals("json", ShareFormat.JSON.wire)
    }

    // ---- ModelRules --------------------------------------------------------

    @Test
    fun `model rules copy and labels have Japanese arms`() {
        val available = Instance(
            instanceId = "codex",
            driverKind = "codex",
            snapshot = ProviderSnapshot(state = "available"),
            models = ModelCatalog(
                defaultModel = "gpt-5",
                options = listOf(ModelOption("gpt-5", "GPT-5")),
            ),
        )
        val gone = Instance(
            instanceId = "gemini",
            driverKind = "gemini",
            snapshot = ProviderSnapshot(state = "unavailable"),
            models = ModelCatalog(
                defaultModel = "pro",
                options = listOf(ModelOption("pro", "Pro")),
            ),
        )

        assertEquals("Loading models", ModelRules.loading())
        assertBoth("Loading models", ModelRules.loading(true), "loading")
        assertEquals("No model providers are available", ModelRules.noneAvailable())
        assertBoth(ModelRules.NONE_AVAILABLE, ModelRules.noneAvailable(true), "noneAvailable")
        assertEquals("Current provider (unavailable)", ModelRules.currentProviderUnavailable())
        assertBoth(
            ModelRules.CURRENT_PROVIDER_UNAVAILABLE,
            ModelRules.currentProviderUnavailable(true),
            "currentProviderUnavailable",
        )
        assertEquals("Default", ModelRules.defaultEffortLabel())
        assertBoth(ModelRules.DEFAULT_EFFORT_LABEL, ModelRules.defaultEffortLabel(true), "defaultEffort")
        assertEquals(ModelRules.FOOTER, ModelRules.footer())
        assertBoth(ModelRules.FOOTER, ModelRules.footer(true), "model footer")

        assertEquals("Stop this bot before changing its model.", ModelRules.note(true, available))
        assertBoth(
            "Stop this bot before changing its model.",
            ModelRules.note(true, available, isJa = true)!!,
            "busy note",
        )
        assertEquals(
            "Choose an available provider to change this bot's model.",
            ModelRules.note(false, gone),
        )
        assertBoth(
            "Choose an available provider to change this bot's model.",
            ModelRules.note(false, gone, isJa = true)!!,
            "unavailable note",
        )
        assertNull(ModelRules.note(false, available))
        assertNull(ModelRules.note(false, available, isJa = true))

        assertEquals("gemini (Unavailable)", ModelRules.instanceLabel(gone))
        assertEquals("gemini (Unavailable)", ModelRules.instanceLabel(gone, isJa = false))
        assertJapanese(ModelRules.instanceLabel(gone, isJa = true))
        assertTrue(ModelRules.instanceLabel(gone, isJa = true).contains("gemini"))
        assertEquals("codex", ModelRules.instanceLabel(available, isJa = true))
    }

    // ---- OverviewRules -----------------------------------------------------

    @Test
    fun `overview rules copy and section names have Japanese arms`() {
        assertEquals("What Maus does", OverviewRules.title("Maus"))
        assertJapanese(OverviewRules.title("Maus", isJa = true))
        assertTrue(OverviewRules.title("Maus", isJa = true).contains("Maus"))
        assertNotEquals(OverviewRules.title("Maus"), OverviewRules.title("Maus", isJa = true))

        assertBoth(OverviewRules.EMPTY_DOES, OverviewRules.emptyDoes(true), "empty does")
        assertBoth(OverviewRules.EMPTY_RECENT, OverviewRules.emptyRecent(true), "empty recent")
        assertBoth(OverviewRules.FAILED, OverviewRules.failed(true), "overview failed")
        assertBoth(OverviewRules.WHO, OverviewRules.who(true), "who")
        assertBoth(OverviewRules.DOES, OverviewRules.does(true), "does")
        assertBoth(OverviewRules.REACHES, OverviewRules.reaches(true), "reaches")
        assertBoth(OverviewRules.WONT, OverviewRules.wont(true), "wont")
        assertBoth(OverviewRules.RECENT, OverviewRules.recent(true), "recent")

        assertEquals(OverviewRules.EMPTY_DOES, OverviewRules.emptyDoes())
        assertEquals(OverviewRules.WHO, OverviewRules.who())
        assertEquals(OverviewRules.RECENT, OverviewRules.recent())
    }

    // ---- MausBodies --------------------------------------------------------

    @Test
    fun `mascot body display names are translated while ids and catalog names stay put`() {
        assertTrue(MausBodies.all.size >= 33, "catalog should carry the shipped bodies")
        assertEquals("cursor", MausBodies.body("cursor").id)
        assertEquals("Cursor", MausBodies.body("cursor").name)
        assertEquals("Cursor", MausBodies.displayName("cursor"))
        assertEquals("Cursor", MausBodies.displayName("cursor", isJa = false))

        val jaNames = mutableListOf<String>()
        for ((id, body) in MausBodies.all) {
            val ja = MausBodies.displayName(id, isJa = true)
            assertJapanese(ja, id)
            assertNotEquals(body.name, ja, "$id should have its own Japanese name")
            assertEquals(body.name, MausBodies.displayName(id, isJa = false), id)
            jaNames += ja
        }
        assertEquals(jaNames.size, jaNames.toSet().size, "Japanese body names should be distinct")
        assertEquals("カーソル", MausBodies.displayName("cursor", isJa = true))
        // An unknown id still resolves through the catalog's cursor fallback.
        assertEquals("カーソル", MausBodies.displayName("hexagram", isJa = true))
        assertEquals("Cursor", MausBodies.displayName("hexagram"))
    }

    // ---- ProfileRules ------------------------------------------------------

    @Test
    fun `profile rules voice and avatar copy has Japanese arms for every state`() {
        assertEquals(ProfileRules.AVATAR_FOOTER, ProfileRules.avatarFooter())
        assertBoth(ProfileRules.AVATAR_FOOTER, ProfileRules.avatarFooter(true), "avatar footer")
        assertEquals(ProfileRules.PREVIEW_REFUSED, ProfileRules.previewRefused())
        assertBoth(ProfileRules.PREVIEW_REFUSED, ProfileRules.previewRefused(true), "preview refused")

        val genReady = ConfigStatus(imageGen = ConfigFlag(configured = true))
        assertEquals(
            "Generation uses the shared image provider configured on your computer. " +
                "No provider key is sent to or stored on this phone.",
            ProfileRules.generateFooter(genReady),
        )
        assertJapanese(ProfileRules.generateFooter(genReady, true))
        assertNotEquals(ProfileRules.generateFooter(genReady), ProfileRules.generateFooter(genReady, true))
        assertEquals(
            "To generate images, configure the shared image provider in OpenMausBot on your " +
                "computer. Provider keys cannot be added from a phone.",
            ProfileRules.generateFooter(null),
        )
        assertJapanese(ProfileRules.generateFooter(null, true))
        assertNotEquals(ProfileRules.generateFooter(null), ProfileRules.generateFooter(null, true))

        assertEquals(
            "ElevenLabs is not configured",
            ProfileRules.voiceCopy(ConfigStatus(tts = ConfigFlag(configured = false))).unconfiguredNotice,
        )
        for (provider in listOf("elevenlabs", "fish", "system", "chatterbox")) {
            val unconfigured = ConfigStatus(tts = ConfigFlag(configured = false, provider = provider))
            val enCopy = ProfileRules.voiceCopy(unconfigured)
            val jaCopy = ProfileRules.voiceCopy(unconfigured, isJa = true)
            assertBoth(enCopy.unconfiguredNotice!!, jaCopy.unconfiguredNotice!!, "$provider notice")
            assertBoth(enCopy.footer, jaCopy.footer, "$provider footer")

            val noDefault = ConfigStatus(tts = ConfigFlag(configured = true, voice = " ", provider = provider))
            assertBoth(
                ProfileRules.voiceCopy(noDefault).footer,
                ProfileRules.voiceCopy(noDefault, isJa = true).footer,
                "$provider no-default footer",
            )
        }
        val speaking = ConfigStatus(tts = ConfigFlag(configured = true, voice = "shared-voice"))
        assertNull(ProfileRules.voiceCopy(speaking).unconfiguredNotice)
        assertNull(ProfileRules.voiceCopy(speaking, isJa = true).unconfiguredNotice)
        assertBoth(ProfileRules.voiceCopy(speaking).footer, ProfileRules.voiceCopy(speaking, isJa = true).footer, "ready footer")

        val blankDefault = ConfigStatus(tts = ConfigFlag(configured = true, voice = "  "))
        assertEquals(
            "Pick a voice for this agent before enabling speech.",
            ProfileRules.pickAVoiceHint(blankDefault, ""),
        )
        assertJapanese(ProfileRules.pickAVoiceHint(blankDefault, "", isJa = true)!!)
        assertNotEquals(
            ProfileRules.pickAVoiceHint(blankDefault, ""),
            ProfileRules.pickAVoiceHint(blankDefault, "", isJa = true),
        )
        assertNull(ProfileRules.pickAVoiceHint(speaking, "", isJa = true))

        assertEquals("Workspace default", ProfileRules.voiceChoices(speaking, emptyList(), "").first().label)
        assertBoth(
            "Workspace default",
            ProfileRules.voiceChoices(speaking, emptyList(), "", isJa = true).first().label,
            "workspace default row",
        )
        assertEquals(
            "Choose an agent voice",
            ProfileRules.voiceChoices(blankDefault, emptyList(), "").first().label,
        )
        assertBoth(
            "Choose an agent voice",
            ProfileRules.voiceChoices(blankDefault, emptyList(), "", isJa = true).first().label,
            "choose voice row",
        )
        val retiredEn = ProfileRules.voiceChoices(speaking, emptyList(), "retired-voice").first { it.id == "retired-voice" }
        val retiredJa = ProfileRules.voiceChoices(speaking, emptyList(), "retired-voice", isJa = true)
            .first { it.id == "retired-voice" }
        assertBoth("Current agent voice", retiredJa.label, "current voice row")
        assertEquals("retired-voice", retiredEn.id)
        assertEquals("retired-voice", retiredJa.id)

        assertEquals(
            listOf("ElevenLabs", "Fish Audio", "Built-in Mac voices", "Chatterbox (local)"),
            ProfileRules.providerChoices().map { it.label },
        )
        val jaProviders = ProfileRules.providerChoices(isJa = true)
        assertEquals(
            listOf("elevenlabs", "fish", "system", "chatterbox"),
            jaProviders.map { it.id },
            "provider ids are wire values and never change",
        )
        assertJapanese(jaProviders[2].label)
        assertJapanese(jaProviders[3].label)
        assertNotEquals("Built-in Mac voices", jaProviders[2].label)
        assertNotEquals("Chatterbox (local)", jaProviders[3].label)

        assertEquals(
            listOf("Mascot", "Circle", "Rounded", "Square"),
            AvatarCrop.entries.map(ProfileRules::cropLabel),
        )
        AvatarCrop.entries.forEach { crop ->
            val ja = ProfileRules.cropLabel(crop, isJa = true)
            assertJapanese(ja)
            assertNotEquals(ProfileRules.cropLabel(crop), ja)
        }
    }

    // ---- SharePolicy -------------------------------------------------------

    @Test
    fun `share policy messages and route labels have Japanese arms`() {
        val hosted = CompanionEndpoint.create("https://pair.example", CompanionEndpointKind.HOSTED, 0)!!
        val hostedConnection = Connection(
            id = "air",
            name = "Air",
            host = "air.local",
            port = 8810,
            activeEndpoint = hosted,
        )
        val lanConnection = Connection(id = "lan", name = "Lan", host = "10.0.0.2", port = 8810)
        assertEquals("Secure HTTPS", SharePolicy.routeLabel(hostedConnection))
        assertBoth("Secure HTTPS", SharePolicy.routeLabel(hostedConnection, isJa = true), "hosted route")
        assertEquals("Automatic", SharePolicy.routeLabel(lanConnection))
        assertBoth("Automatic", SharePolicy.routeLabel(lanConnection, isJa = true), "automatic route")
        val computers = SharePolicy.computers(listOf(hostedConnection), hostedConnection, isJa = true)
        assertJapanese(computers.single().routeLabel)

        assertBoth(SharePolicy.tooManyItems(), SharePolicy.tooManyItems(true), "too many items")
        assertBoth(SharePolicy.generic(), SharePolicy.generic(true), "generic")
        assertBoth(SharePolicy.notPaired(), SharePolicy.notPaired(true), "not paired")
        assertBoth(SharePolicy.noDestinations(), SharePolicy.noDestinations(true), "no destinations")
        assertBoth(
            SharePolicy.imageSupportUnavailable(),
            SharePolicy.imageSupportUnavailable(true),
            "image support unavailable",
        )
        assertBoth(SharePolicy.offline("Air"), SharePolicy.offline("Air", true), "offline")
        assertTrue(SharePolicy.offline("Air", true).contains("Air"))
        assertBoth(SharePolicy.nothingSupported(), SharePolicy.nothingSupported(true), "nothing supported")
        assertBoth(SharePolicy.tooMuchText(), SharePolicy.tooMuchText(true), "too much text")
        assertBoth(SharePolicy.tooLarge("big.png", 10), SharePolicy.tooLarge("big.png", 10, true), "too large")
        assertTrue(SharePolicy.tooLarge("big.png", 10, true).contains("big.png"))
        assertTrue(SharePolicy.tooLarge("big.png", 10, true).contains("10"))
        assertBoth(
            SharePolicy.unsupportedDocument("a.zip"),
            SharePolicy.unsupportedDocument("a.zip", true),
            "unsupported document",
        )
        assertTrue(SharePolicy.unsupportedDocument("a.zip", true).contains("a.zip"))
        assertBoth(SharePolicy.unreadable("a.pdf"), SharePolicy.unreadable("a.pdf", true), "unreadable")
        assertTrue(SharePolicy.unreadable("a.pdf", true).contains("a.pdf"))
        assertBoth(SharePolicy.sendTimedOut(), SharePolicy.sendTimedOut(true), "send timed out")
        assertBoth(SharePolicy.pairingExpired(), SharePolicy.pairingExpired(true), "pairing expired")
        assertBoth(SharePolicy.ignoredCaption(1), SharePolicy.ignoredCaption(1, true), "ignored one")
        assertBoth(SharePolicy.ignoredCaption(3), SharePolicy.ignoredCaption(3, true), "ignored many")
        assertTrue(SharePolicy.ignoredCaption(3, true).contains("3"))
        assertTrue(SharePolicy.ignoredCaption(1, true).contains("1"))

        val longInstruction = SharePolicy.instructionValidationMessage("x".repeat(20_001))
        assertBoth(longInstruction!!, SharePolicy.instructionValidationMessage("x".repeat(20_001), true)!!, "instruction")
        assertNull(SharePolicy.instructionValidationMessage("short", true))

        val textDestination = SharePolicy.ShareDestination(
            id = "bot:text",
            name = "Text",
            subtitle = "Bot",
            kind = SharePolicy.ShareDestination.Kind.BOT,
            latestActivity = 0.0,
            supportsImages = false,
            destination = MessageDestination.Bot("text", "thread-text"),
        )
        val imagePreview = SharePolicy.SharePreview(imageCount = 1, attachmentNames = listOf("photo.png"))
        val botWarningEn = SharePolicy.imageCompatibilityMessage(imagePreview, textDestination)!!
        val botWarningJa = SharePolicy.imageCompatibilityMessage(imagePreview, textDestination, true)!!
        assertBoth(botWarningEn, botWarningJa, "image compatibility bot")
        assertTrue(botWarningJa.contains("Text"))
        assertNull(SharePolicy.imageCompatibilityMessage(imagePreview, textDestination.copy(supportsImages = true), true))

        val channelDestination = textDestination.copy(
            id = "channel:room",
            kind = SharePolicy.ShareDestination.Kind.CHANNEL,
        )
        val channelWarningEn = SharePolicy.imageCompatibilityMessage(imagePreview, channelDestination)!!
        val channelWarningJa = SharePolicy.imageCompatibilityMessage(imagePreview, channelDestination, true)!!
        assertBoth(channelWarningEn, channelWarningJa, "image compatibility channel")

        assertEquals(
            listOf("Link", "2 text items"),
            SharePolicy.previewChip(SharePolicy.SharePreview(textCount = 2, linkCount = 1)),
        )
        assertEquals(listOf("Text"), SharePolicy.previewChip(SharePolicy.SharePreview(textCount = 1)))
        val chipsJa = SharePolicy.previewChip(SharePolicy.SharePreview(textCount = 2, linkCount = 1), isJa = true)
        assertEquals(2, chipsJa.size)
        chipsJa.forEach { assertJapanese(it) }
        assertJapanese(SharePolicy.previewChip(SharePolicy.SharePreview(textCount = 1), isJa = true).single())

        val destinationsEn = SharePolicy.destinations(
            Fleet(listOf(bot("vision")), listOf(room("room-1").copy(memberIds = emptyList()))),
            emptySet(),
        )
        val destinationsJa = SharePolicy.destinations(
            Fleet(listOf(bot("vision")), listOf(room("room-1").copy(memberIds = emptyList()))),
            emptySet(),
            isJa = true,
        )
        assertEquals(listOf("bot:vision", "channel:room-1"), destinationsJa.map { it.id })
        assertEquals(destinationsEn.map { it.id }, destinationsJa.map { it.id })
        val botEn = destinationsEn.first { it.id == "bot:vision" }
        val botJa = destinationsJa.first { it.id == "bot:vision" }
        val roomEn = destinationsEn.first { it.id == "channel:room-1" }
        val roomJa = destinationsJa.first { it.id == "channel:room-1" }
        assertBoth(botEn.subtitle, botJa.subtitle, "bot subtitle")
        assertBoth(roomEn.subtitle, roomJa.subtitle, "channel subtitle")

        val pairedExpiredEn = SharePolicy.friendlyMessage(APIError.Status(401, "revoked"), "Air")
        val pairedExpiredJa = SharePolicy.friendlyMessage(APIError.Status(401, "revoked"), "Air", isJa = true)
        assertBoth(pairedExpiredEn, pairedExpiredJa, "friendly unauthorized")
        val offlineEn = SharePolicy.friendlyMessage(APIError.Transport("timeout"), "Air")
        val offlineJa = SharePolicy.friendlyMessage(APIError.Transport("timeout"), "Air", isJa = true)
        assertBoth(offlineEn, offlineJa, "friendly transport")
        assertTrue(offlineJa.contains("Air"))
        val noComputerEn = SharePolicy.friendlyMessage(APIError.Transport("timeout"), null)
        val noComputerJa = SharePolicy.friendlyMessage(APIError.Transport("timeout"), null, isJa = true)
        assertBoth(noComputerEn, noComputerJa, "friendly transport without computer name")
    }

    // ---- ComputerPolicy ----------------------------------------------------

    @Test
    fun `computer policy copy and status have Japanese arms`() {
        val busy = bot(id = "b", busy = true)
        val idle = bot(id = "b", busy = false)

        assertBoth(ComputerPolicy.IDLE_EXPLANATION, ComputerPolicy.idleExplanation(true), "idle explanation")
        assertBoth(ComputerPolicy.CONFIRM_TITLE, ComputerPolicy.confirmTitle(true), "confirm title")
        assertBoth(ComputerPolicy.CONFIRM_MESSAGE, ComputerPolicy.confirmMessage(true), "confirm message")
        assertBoth(ComputerPolicy.VNC_NOTE, ComputerPolicy.vncNote(true), "vnc note")
        assertBoth(ComputerPolicy.OPEN_DESKTOP, ComputerPolicy.openDesktop(true), "open desktop")
        assertEquals(ComputerPolicy.IDLE_EXPLANATION, ComputerPolicy.idleExplanation())
        assertEquals(ComputerPolicy.VNC_NOTE, ComputerPolicy.vncNote())

        assertEquals("Preview", ComputerPolicy.statusLabel(busy))
        assertBoth("Preview", ComputerPolicy.statusLabel(busy, true), "preview status")
        assertEquals("Idle", ComputerPolicy.statusLabel(idle))
        assertBoth("Idle", ComputerPolicy.statusLabel(idle, true), "idle status")
        assertEquals("Waiting for a frame…", ComputerPolicy.waitingHeadline(busy))
        assertBoth("Waiting for a frame…", ComputerPolicy.waitingHeadline(busy, true), "waiting headline")
        assertEquals("Nothing to show yet", ComputerPolicy.waitingHeadline(idle))
        assertBoth("Nothing to show yet", ComputerPolicy.waitingHeadline(idle, true), "idle headline")
    }

    // ---- SettingsPolicy / AddressEdit / VoiceSettingsRules ----------------

    @Test
    fun `settings policy, notification rows and voice settings have Japanese arms`() {
        for (status in listOf(
            com.openmausbot.companion.core.Session.Status.Live,
            com.openmausbot.companion.core.Session.Status.Connecting,
            com.openmausbot.companion.core.Session.Status.Unpaired,
            com.openmausbot.companion.core.Session.Status.Unauthorized,
        )) {
            val en = SettingsPolicy.statusText(status)
            val ja = SettingsPolicy.statusText(status, isJa = true)
            assertBoth(en, ja, "session status $status")
        }
        // Offline carries the advice sentence Session built and passes it through.
        val offline = com.openmausbot.companion.core.Session.Status.Offline("You're offline.")
        assertEquals("You're offline.", SettingsPolicy.statusText(offline))
        assertEquals("You're offline.", SettingsPolicy.statusText(offline, isJa = true))

        assertBoth(SettingsPolicy.NOTIFICATIONS_FOOTER, SettingsPolicy.notificationsFooter(true), "notifications footer")
        assertBoth(SettingsPolicy.WORKSPACE_FOOTER, SettingsPolicy.workspaceFooter(true), "workspace footer")
        assertBoth(SettingsPolicy.UNPAIR_FOOTER, SettingsPolicy.unpairFooter(true), "unpair footer")
        assertBoth(SettingsPolicy.NOT_HERE, SettingsPolicy.notHere(true), "not here")
        assertBoth(SettingsPolicy.UNPAIR_CONFIRM_TITLE, SettingsPolicy.unpairConfirmTitle(true), "unpair title")
        assertBoth(
            SettingsPolicy.UNPAIR_CONFIRM_MESSAGE,
            SettingsPolicy.unpairConfirmMessage(true),
            "unpair message",
        )
        assertBoth(SettingsPolicy.EDIT_ADDRESS_MESSAGE, SettingsPolicy.editAddressMessage(true), "edit address")
        assertEquals(SettingsPolicy.UNPAIR_FOOTER, SettingsPolicy.unpairFooter())
        assertEquals(SettingsPolicy.NOT_HERE, SettingsPolicy.notHere())

        assertBoth(AddressEdit.INVALID, AddressEdit.invalid(true), "address invalid")
        assertEquals(AddressEdit.INVALID, AddressEdit.invalid())

        for (access in NotificationAccess.entries) {
            val enStatus = NotificationPermissionController.statusText(access)
            val jaStatus = NotificationPermissionController.statusText(access, isJa = true)
            assertBoth(enStatus, jaStatus, "notification status $access")
            val enButton = NotificationPermissionController.buttonText(access)
            val jaButton = NotificationPermissionController.buttonText(access, isJa = true)
            assertBoth(enButton, jaButton, "notification button $access")
        }
        assertEquals("Allowed", NotificationPermissionController.statusText(NotificationAccess.GRANTED))
        assertEquals(
            "Open notification settings",
            NotificationPermissionController.buttonText(NotificationAccess.BLOCKED),
        )

        val configured = ConfigStatus(tts = ConfigFlag(configured = true))
        val unconfigured = ConfigStatus(tts = ConfigFlag(configured = false))
        assertBoth(VoiceSettingsRules.HEADER, VoiceSettingsRules.header(true), "voice header")
        assertBoth(VoiceSettingsRules.HEADER_FOOTER, VoiceSettingsRules.headerFooter(true), "voice header footer")
        assertBoth(VoiceSettingsRules.SYSTEM_NOTE, VoiceSettingsRules.systemNote(true), "voice system note")
        assertBoth(VoiceSettingsRules.KEY_FOOTER, VoiceSettingsRules.keyFooter(true), "voice key footer")
        assertBoth(VoiceSettingsRules.SAVED, VoiceSettingsRules.saved(true), "voice saved")
        assertBoth(VoiceSettingsRules.REMOVED, VoiceSettingsRules.removed(true), "voice removed")
        assertEquals("Ready", VoiceSettingsRules.statusText(configured))
        assertBoth("Ready", VoiceSettingsRules.statusText(configured, true)!!, "voice ready")
        assertEquals("Not set up", VoiceSettingsRules.statusText(unconfigured))
        assertBoth("Not set up", VoiceSettingsRules.statusText(unconfigured, true)!!, "voice not set up")
        assertNull(VoiceSettingsRules.statusText(null, isJa = true))
        assertEquals("Replace key", VoiceSettingsRules.saveLabel(configured))
        assertBoth("Replace key", VoiceSettingsRules.saveLabel(configured, true), "voice replace key")
        assertEquals("Save key", VoiceSettingsRules.saveLabel(unconfigured))
        assertBoth("Save key", VoiceSettingsRules.saveLabel(unconfigured, true), "voice save key")
    }

    // ---- PairingCopy -------------------------------------------------------

    @Test
    fun `pairing confirmation copy has Japanese arms for every step`() {
        assertBoth(PairingCopy.CONFIRM_HTTPS, PairingCopy.CONFIRM_HTTPS_JA, "confirm https")
        assertBoth(PairingCopy.CONFIRM_SCAN, PairingCopy.CONFIRM_SCAN_JA, "confirm scan")
        assertBoth(PairingCopy.ENTER_CODE, PairingCopy.ENTER_CODE_JA, "enter code")
        assertBoth(PairingCopy.RESCAN, PairingCopy.RESCAN_JA, "rescan")
        assertBoth(
            PairingCopy.CUSTOM_TRANSPORT_WARNING,
            PairingCopy.CUSTOM_TRANSPORT_WARNING_JA,
            "custom transport warning",
        )

        assertEquals(
            PairingCopy.CONFIRM_HTTPS,
            PairingCopy.notice(usesHttps = true, step = PairingConfirmation.Step.Confirm("code")),
        )
        assertEquals(
            PairingCopy.CONFIRM_SCAN,
            PairingCopy.notice(usesHttps = false, step = PairingConfirmation.Step.Confirm("code")),
        )
        assertEquals(
            PairingCopy.CONFIRM_HTTPS_JA,
            PairingCopy.notice(usesHttps = true, step = PairingConfirmation.Step.Confirm("code"), isJa = true),
        )
        assertEquals(
            PairingCopy.CONFIRM_SCAN_JA,
            PairingCopy.notice(usesHttps = false, step = PairingConfirmation.Step.Confirm("code"), isJa = true),
        )
        assertEquals(
            PairingCopy.ENTER_CODE,
            PairingCopy.notice(usesHttps = false, step = PairingConfirmation.Step.EnterCode),
        )
        assertEquals(
            PairingCopy.ENTER_CODE_JA,
            PairingCopy.notice(usesHttps = false, step = PairingConfirmation.Step.EnterCode, isJa = true),
        )
        assertEquals(
            PairingCopy.RESCAN,
            PairingCopy.notice(usesHttps = false, step = PairingConfirmation.Step.Rescan),
        )
        assertEquals(
            PairingCopy.RESCAN_JA,
            PairingCopy.notice(usesHttps = false, step = PairingConfirmation.Step.Rescan, isJa = true),
        )
        assertFalse(PairingCopy.CONFIRM_SCAN_JA.contains("ElevenLabs"))
    }

    // ---- Composer / attachments / HUDs ------------------------------------

    @Test
    fun `composer placeholder and attachment messages have Japanese arms`() {
        assertEquals(
            "Sending…",
            ComposerPromise.placeholder("Maus", busy = true, engineCanSteer = false, sending = true, listening = false),
        )
        assertJapanese(
            ComposerPromise.placeholder("Maus", busy = true, engineCanSteer = false, sending = true, listening = false, isJa = true),
        )
        assertEquals(
            "Listening…",
            ComposerPromise.placeholder("Maus", busy = true, engineCanSteer = false, sending = false, listening = true),
        )
        assertJapanese(
            ComposerPromise.placeholder("Maus", busy = true, engineCanSteer = false, sending = false, listening = true, isJa = true),
        )
        assertEquals(
            "Ask Maus",
            ComposerPromise.placeholder("Maus", busy = false, engineCanSteer = false, sending = false, listening = false),
        )
        val askJa = ComposerPromise.placeholder("Maus", busy = false, engineCanSteer = false, sending = false, listening = false, isJa = true)
        assertJapanese(askJa)
        assertTrue(askJa.contains("Maus"), "the bot name must survive translation: $askJa")
        assertEquals(
            "Sends into this turn",
            ComposerPromise.placeholder("Maus", busy = true, engineCanSteer = true, sending = false, listening = false),
        )
        assertJapanese(
            ComposerPromise.placeholder("Maus", busy = true, engineCanSteer = true, sending = false, listening = false, isJa = true),
        )
        assertEquals(
            "Sends after this turn",
            ComposerPromise.placeholder("Maus", busy = true, engineCanSteer = false, sending = false, listening = false),
        )
        assertJapanese(
            ComposerPromise.placeholder("Maus", busy = true, engineCanSteer = false, sending = false, listening = false, isJa = true),
        )

        assertEquals(
            "Send up to 4 items at a time.",
            AttachmentImportRules.tooMany(),
        )
        assertEquals(AttachmentImportRules.TOO_MANY, AttachmentImportRules.tooMany())
        assertBoth(
            AttachmentImportRules.TOO_MANY,
            AttachmentImportRules.tooMany(true),
            "attachment too many",
        )
        assertBoth(AttachmentImportRules.unreadable("a.pdf"), AttachmentImportRules.unreadable("a.pdf", true), "attachment unreadable")
        assertTrue(AttachmentImportRules.unreadable("a.pdf", true).contains("a.pdf"))
        assertBoth(
            AttachmentImportRules.unsupported("a.zip"),
            AttachmentImportRules.unsupported("a.zip", true),
            "attachment unsupported",
        )
        assertTrue(AttachmentImportRules.unsupported("a.zip", true).contains("a.zip"))
        val tooLargeEn = AttachmentImportRules.tooLarge("big.png", 1_000_000)
        val tooLargeJa = AttachmentImportRules.tooLarge("big.png", 1_000_000, true)
        assertBoth(tooLargeEn, tooLargeJa, "attachment too large")
        assertTrue(tooLargeJa.contains("big.png"))
        assertTrue(tooLargeJa.contains("1.0 MB"))
    }

    // ---- ChatPolicy / MessageRow helpers ----------------------------------

    @Test
    fun `chat policy header subtitle and search hit roles have Japanese arms`() {
        assertEquals("Studio · connected", RosterLayout.headerSubtitle("Studio", Session.Status.Live))
        assertBoth(
            "Studio · connected",
            RosterLayout.headerSubtitle("Studio", Session.Status.Live, isJa = true),
            "live header subtitle",
        )
        assertEquals(
            "Studio · connecting…",
            RosterLayout.headerSubtitle("Studio", Session.Status.Connecting),
        )
        assertBoth(
            "Studio · connecting…",
            RosterLayout.headerSubtitle("Studio", Session.Status.Connecting, isJa = true),
            "connecting header subtitle",
        )
        assertEquals(
            "Studio · offline",
            RosterLayout.headerSubtitle("Studio", Session.Status.Offline("No route to the computer")),
        )
        assertBoth(
            "Studio · offline",
            RosterLayout.headerSubtitle("Studio", Session.Status.Offline("No route to the computer"), isJa = true),
            "offline header subtitle",
        )
        assertEquals("Studio · unpaired", RosterLayout.headerSubtitle("Studio", Session.Status.Unauthorized))
        assertBoth(
            "Studio · unpaired",
            RosterLayout.headerSubtitle("Studio", Session.Status.Unauthorized, isJa = true),
            "unauthorized header subtitle",
        )
        assertEquals("Not paired", RosterLayout.headerSubtitle("Studio", Session.Status.Unpaired))
        assertBoth(
            "Not paired",
            RosterLayout.headerSubtitle("Studio", Session.Status.Unpaired, isJa = true),
            "unpaired header subtitle",
        )
        assertEquals(
            "Not paired · offline",
            RosterLayout.headerSubtitle(null, Session.Status.Offline("No route to the computer")),
        )
        assertBoth(
            "Not paired · offline",
            RosterLayout.headerSubtitle(null, Session.Status.Offline("No route to the computer"), isJa = true),
            "offline header subtitle without a name",
        )

        assertEquals("Your message", SearchHitRole.contentDescription(Message.Role.USER, "Scout"))
        assertBoth(
            "Your message",
            SearchHitRole.contentDescription(Message.Role.USER, "Scout", isJa = true),
            "user search-hit role",
        )
        assertEquals("Message from Scout", SearchHitRole.contentDescription(Message.Role.BOT, "Scout"))
        val jaBotRole = SearchHitRole.contentDescription(Message.Role.BOT, "Scout", isJa = true)
        assertBoth("Message from Scout", jaBotRole, "bot search-hit role")
        assertTrue(jaBotRole.contains("Scout"), "bot search-hit role should keep the sender name: $jaBotRole")
    }

    @Test
    fun `slash command descriptions and predictive chips have Japanese arms`() {
        assertEquals(SlashCommands.ALL, SlashCommands.localized(SlashCommands.ALL, isJa = false))
        val jaCommands = SlashCommands.localized(SlashCommands.ALL, isJa = true)
        assertEquals(SlashCommands.ALL.map { it.id }, jaCommands.map { it.id })
        assertEquals(SlashCommands.ALL.map { it.title }, jaCommands.map { it.title })
        assertEquals(SlashCommands.ALL.map { it.effect }, jaCommands.map { it.effect })
        jaCommands.forEachIndexed { index, command ->
            assertBoth(SlashCommands.ALL[index].description, command.description, "slash command ${command.id}")
        }
        val jaRoom = SlashCommands.localized(SlashCommands.IN_ROOM, isJa = true)
        assertEquals(SlashCommands.IN_ROOM.map { it.id }, jaRoom.map { it.id })
        assertEquals(SlashCommands.IN_ROOM.map { it.title }, jaRoom.map { it.title })
        jaRoom.forEach { command ->
            assertJapanese(command.description, "room slash command ${command.id}")
        }
        assertEquals(
            SlashCommands.IN_LEGACY_ROOM,
            SlashCommands.localized(SlashCommands.IN_LEGACY_ROOM, isJa = false),
        )

        assertEquals(PredictiveChips.ALL, PredictiveChips.all(isJa = false))
        val jaChips = PredictiveChips.all(isJa = true)
        assertEquals(PredictiveChips.ALL.size, jaChips.size)
        jaChips.forEachIndexed { index, chip ->
            assertBoth(PredictiveChips.ALL[index].title, chip.title, "predictive chip $index title")
            assertBoth(PredictiveChips.ALL[index].prompt, chip.prompt, "predictive chip $index prompt")
            assertEquals(PredictiveChips.ALL[index].icon, chip.icon)
        }
    }

    // ---- CallRules / RoutineRules / ModelRules effort ---------------------

    @Test
    fun `call announcements routine notes and effort labels have Japanese arms`() {
        val permissionEn = "Scout is asking for permission. Open the chat to answer it."
        assertEquals(permissionEn, CallRules.announcement("Scout", isPermission = true))
        assertBoth(permissionEn, CallRules.announcement("Scout", isPermission = true, isJa = true), "permission announcement")
        val questionEn = "Scout has a question. Open the chat to answer it."
        assertEquals(questionEn, CallRules.announcement("Scout", isPermission = false))
        assertBoth(questionEn, CallRules.announcement("Scout", isPermission = false, isJa = true), "question announcement")
        assertTrue(CallRules.announcement("Scout", true, isJa = true).contains("Scout"))

        val pending = Message(
            id = "m-card",
            role = Message.Role.BOT,
            kind = Message.Kind.OPTIONS,
            at = 1.0,
            card = OptionCard("Allow?", "", listOf("Allow", "Deny"), requestId = "req-1", tool = "bash"),
        )
        val announcedEn = CallRules.react(
            "Scout", emptyList(), pending, emptySet(), CallPhase.LISTENING, busy = false, speakerSpeaking = false,
        )
        val announcedJa = CallRules.react(
            "Scout", emptyList(), pending, emptySet(), CallPhase.LISTENING, busy = false, speakerSpeaking = false,
            isJa = true,
        )
        assertEquals(CallAction.Announce(permissionEn), announcedEn)
        assertBoth(
            permissionEn,
            (announcedJa as CallAction.Announce).text,
            "react announcement",
        )

        assertEquals(RoutineRules.WAITING_ON_YOU, RoutineRules.waitingOnYou())
        assertBoth(RoutineRules.WAITING_ON_YOU, RoutineRules.waitingOnYou(isJa = true), "routine waiting note")
        assertEquals(RoutineRules.UNSUPPORTED_SCHEDULE_ERROR, RoutineRules.unsupportedScheduleError())
        assertBoth(
            RoutineRules.UNSUPPORTED_SCHEDULE_ERROR,
            RoutineRules.unsupportedScheduleError(isJa = true),
            "unsupported schedule error",
        )

        assertEquals("Low", ModelRules.effortLabel("low"))
        assertEquals("Medium", ModelRules.effortLabel("medium"))
        assertEquals("High", ModelRules.effortLabel("high"))
        assertEquals("X-High", ModelRules.effortLabel("xhigh"))
        assertBoth("Low", ModelRules.effortLabel("low", isJa = true), "low effort label")
        assertBoth("Medium", ModelRules.effortLabel("medium", isJa = true), "medium effort label")
        assertBoth("High", ModelRules.effortLabel("high", isJa = true), "high effort label")
        assertEquals("X-High", ModelRules.effortLabel("xhigh", isJa = true))
        assertEquals("Medium", ModelRules.defaultEffortDisplay())
        assertBoth("Medium", ModelRules.defaultEffortDisplay(isJa = true), "default effort display")
    }

    // ---- Static guards -----------------------------------------------------

    @Test
    fun `previously raw English UI literals are gone from their composables`() {
        val uiDir = listOf(
            File("src/main/kotlin/com/openmausbot/companion/ui"),
            File("app/src/main/kotlin/com/openmausbot/companion/ui"),
        ).firstOrNull { it.isDirectory } ?: return

        val banned = mapOf(
            "QrScannerScreen.kt" to listOf(
                "text = \"Scan QR Code\"",
                "title = \"Scanner unavailable\"",
                "title = \"Requesting camera access…\"",
                "title = \"Camera access needed\"",
            ),
            "WidgetCard.kt" to listOf(
                "contentDescription = \"Selected\"",
                "text = if (expanded) \"Hide details\" else \"Details\"",
                "placeholder = { Text(\"Enter custom value...\") }",
                "label = confirm.label.ifBlank { \"Confirm\" }",
            ),
            "BotThreadTree.kt" to listOf(
                "Text(\"Threads\"",
                "contentDescription = \"New thread with",
                "contentDescription = \"Manage ",
            ),
            "QueuedSendRow.kt" to listOf(
                "contentDescription = \"Edit this queued message\"",
                "contentDescription = \"Delete this queued message\"",
                "text = if (steering) \"Steering…\" else \"Steer\"",
            ),
            "CommandHud.kt" to listOf(
                "text = \"SLASH COMMANDS\"",
                "contentDescription = \"Close slash commands\"",
            ),
            "MentionPickerHud.kt" to listOf(
                "text = \"MENTION\"",
            ),
        )
        for ((name, literals) in banned) {
            val file = File(uiDir, name)
            assertTrue(file.isFile, "expected UI source $name at ${file.path}")
            val source = file.readText()
            for (literal in literals) {
                assertFalse(
                    source.contains(literal),
                    "$name still contains an unguarded literal (missing isJa branch?): $literal",
                )
            }
        }
    }

    // ---- Batch D: non-UI :app typed error codes ----------------------------

    @Test
    fun `non-UI app error codes preserve English defaults and return Japanese`() {
        // NsdDiscovery
        assertEquals(DiscoveryRetry.RETRYING, DiscoveryRetry.retrying(false))
        assertBoth(DiscoveryRetry.RETRYING, DiscoveryRetry.retrying(true), "discovery retry")
        assertEquals(DiscoveryErrorCode.INTERNAL_ERROR, DiscoveryErrorCode.fromErrorCode(NsdManager.FAILURE_INTERNAL_ERROR))
        assertEquals(DiscoveryErrorCode.MAX_LIMIT_EXHAUSTED, DiscoveryErrorCode.fromErrorCode(NsdManager.FAILURE_MAX_LIMIT))
        assertEquals(DiscoveryErrorCode.PERMISSION_DENIED, DiscoveryErrorCode.fromErrorCode(NsdManager.FAILURE_ALREADY_ACTIVE))
        for (code in DiscoveryErrorCode.entries) {
            assertBoth(code.message(false), code.message(true), "discovery $code")
            assertEquals(code, DiscoveryErrorCode.fromMessage(code.message(false)))
            assertEquals(code.message(true), DiscoveryErrorCode.localize(code.message(false), isJa = true))
        }
        val active = DiscoveryState.Active(
            browsing = false,
            found = emptyList(),
            failure = DiscoveryErrorCode.PERMISSION_DENIED.message(false),
            failureCode = DiscoveryErrorCode.PERMISSION_DENIED,
        )
        assertEquals(DiscoveryErrorCode.PERMISSION_DENIED.message(false), active.localizedFailure(false))
        assertEquals(DiscoveryErrorCode.PERMISSION_DENIED.message(true), active.localizedFailure(true))
        val customDiscovery = DiscoveryState.Active(browsing = false, found = emptyList(), failure = "custom detail")
        assertEquals("custom detail", customDiscovery.localizedFailure(true))

        // SpeechDictation
        assertEquals(SpeechDictation.MIC_DENIED_MESSAGE, DictationErrorCode.MIC_DENIED.message(false))
        assertEquals(SpeechDictation.NO_RECOGNIZER_MESSAGE, DictationErrorCode.NO_RECOGNIZER.message(false))
        assertEquals(SpeechDictation.START_FAILED_MESSAGE, DictationErrorCode.START_FAILED.message(false))
        assertEquals(SpeechDictation.TRANSCRIBE_FAILED_MESSAGE, DictationErrorCode.TRANSCRIBE_FAILED.message(false))
        for (code in DictationErrorCode.entries) {
            assertBoth(code.message(false), code.message(true), "dictation $code")
            assertEquals(code, DictationErrorCode.fromMessage(code.message(false)))
            assertEquals(code.message(true), DictationErrorCode.localize(code.message(false), isJa = true))
        }
        assertEquals("other", DictationErrorCode.localize("other", isJa = true))

        // KeystoreTokenStore
        for (code in KeystoreErrorCode.entries) {
            assertBoth(code.message(false), code.message(true), "keystore $code")
        }
        val unavailable = TokenStore.ReadResult.Unavailable(
            locked = true,
            message = KeystoreErrorCode.SECURE_STORAGE_UNAVAILABLE.message(false),
            errorCode = UserErrorCode.TOKEN_STORE_UNAVAILABLE,
        )
        assertEquals(KeystoreErrorCode.SECURE_STORAGE_UNAVAILABLE.message(false), localizedKeystoreError(unavailable, false))
        assertEquals(KeystoreErrorCode.SECURE_STORAGE_LOCKED.message(true), localizedKeystoreError(unavailable, true))
        assertEquals(UserErrorCode.TOKEN_STORE_UNAVAILABLE.message(true), unavailable.localizedMessage(true))
        val writeFailure = TokenStoreException(
            locked = false,
            cause = IllegalStateException(KeystoreErrorCode.TOKEN_WRITE_FAILED.message(false)),
        )
        assertEquals(KeystoreErrorCode.TOKEN_WRITE_FAILED, writeFailure.errorCode)
        assertEquals("The device token write did not land.", writeFailure.localizedMessage(false))
        assertJapanese(writeFailure.localizedMessage(true), "token write failure")
        val customStore = TokenStore.ReadResult.Unavailable(locked = true, message = "keystore is locked")
        assertEquals("keystore is locked", localizedKeystoreError(customStore, true))

        // TranscriptSharing
        val prepareEn = TranscriptShareErrorCode.PREPARE_FAILED.message(false)
        assertEquals("Could not prepare the transcript for sharing.", prepareEn)
        assertBoth(prepareEn, TranscriptShareErrorCode.localize(prepareEn, isJa = true), "transcript prepare")
        val shareEn = TranscriptShareErrorCode.SHARE_FAILED.format("IOException", isJa = false)
        assertEquals("Could not share the transcript: IOException", shareEn)
        val shareJa = TranscriptShareErrorCode.localize(shareEn, isJa = true)
        assertBoth(shareEn, shareJa, "transcript share")
        assertTrue(shareJa.contains("IOException"), "detail must survive translation: $shareJa")
        assertEquals(
            TranscriptShareErrorCode.SHARE_FAILED.format("boom", isJa = true),
            TranscriptShareFailure(TranscriptShareErrorCode.SHARE_FAILED, "boom").message(true),
        )

        // AvatarImageRules
        assertEquals(AvatarImageRules.TYPE_ERROR, AvatarImageErrorCode.INVALID_TYPE.message(false))
        assertEquals(AvatarImageRules.SIZE_ERROR, AvatarImageErrorCode.TOO_LARGE.message(false))
        val typeRejected = PreparedAvatar.Rejected(AvatarImageRules.TYPE_ERROR)
        val sizeRejected = PreparedAvatar.Rejected(AvatarImageRules.SIZE_ERROR)
        assertEquals(AvatarImageErrorCode.INVALID_TYPE, typeRejected.code)
        assertEquals(AvatarImageErrorCode.TOO_LARGE, sizeRejected.code)
        assertBoth(AvatarImageRules.TYPE_ERROR, typeRejected.localizedMessage(true), "avatar type")
        assertBoth(AvatarImageRules.SIZE_ERROR, sizeRejected.localizedMessage(true), "avatar size")

        // VoiceNotePlayer & VoicePreviewPlayer
        assertEquals(VoiceNoteController.PLAYBACK_ERROR, VoiceNoteController.localizedPlaybackError(false))
        assertBoth(VoiceNoteController.PLAYBACK_ERROR, VoiceNoteController.localizedPlaybackError(true), "voice note")
        assertEquals(VoiceNoteErrorCode.PLAYBACK_FAILED, VoiceNotePlaybackError("k").code)
        assertBoth(VoiceNoteController.PLAYBACK_ERROR, VoiceNotePlaybackError("k").localizedMessage(true), "voice note error")
        assertEquals(VoicePreviewController.PLAYBACK_ERROR, VoicePreviewController.localizedPlaybackError(false))
        assertBoth(VoicePreviewController.PLAYBACK_ERROR, VoicePreviewController.localizedPlaybackError(true), "voice preview")
        assertEquals(
            VoicePreviewErrorCode.PLAYBACK_FAILED.message(true),
            VoicePreviewErrorCode.localize(VoicePreviewController.PLAYBACK_ERROR, isJa = true),
        )

        // CloudDesktopBrowser
        val browserEn = CloudDesktopBrowserErrorCode.NO_BROWSER.message(false)
        assertEquals("This phone has no browser available to open the cloud desktop.", browserEn)
        assertBoth(browserEn, CloudDesktopBrowserErrorCode.localize(browserEn, isJa = true), "cloud desktop browser")
    }

    // ---- Batch D: :core typed error codes & preferences --------------------

    @Test
    fun `core user error codes localizeConnectionAdvice APIError attachments and preferences`() {
        for (code in UserErrorCode.entries) {
            assertBoth(code.message(false), code.message(true), "UserErrorCode.$code")
        }

        // Failover ConnectionAdvice
        val dnsEn = ConnectionAdvice.message(ConnectionFailure.CANNOT_FIND_HOST, "mac.ts.net", 8810, tryingNext = "192.168.1.2")
        val dnsJa = ConnectionAdvice.message(ConnectionFailure.CANNOT_FIND_HOST, "mac.ts.net", 8810, tryingNext = "192.168.1.2", isJa = true)
        assertBoth(dnsEn, dnsJa, "dns advice")
        assertTrue(dnsJa.contains("mac.ts.net"))
        assertTrue(dnsJa.contains("192.168.1.2"))
        assertEquals(dnsJa, localizeCoreMessage(dnsEn, isJa = true))
        assertEquals(dnsEn, localizeCoreMessage(dnsEn, isJa = false))

        val refusedEn = ConnectionAdvice.message(ConnectionFailure.CANNOT_CONNECT_TO_HOST, "10.0.0.2", 8810)
        val refusedJa = ConnectionAdvice.message(ConnectionFailure.CANNOT_CONNECT_TO_HOST, "10.0.0.2", 8810, isJa = true)
        assertBoth(refusedEn, refusedJa, "refused advice")
        assertTrue(refusedJa.contains("8810"))
        assertEquals(refusedJa, localizeCoreMessage(refusedEn, isJa = true))

        val gatewayEn = ConnectionAdvice.message(502, "https://mac.example", tryingNext = "tail.ts.net")
        val gatewayJa = ConnectionAdvice.message(502, "https://mac.example", tryingNext = "tail.ts.net", isJa = true)
        assertBoth(gatewayEn, gatewayJa, "gateway advice")
        assertTrue(gatewayJa.contains("502"))
        assertTrue(gatewayJa.contains("tail.ts.net"))
        assertEquals(gatewayJa, localizeCoreMessage(gatewayEn, isJa = true))

        assertEquals(UserErrorCode.NOT_CONNECTED_TO_INTERNET, ConnectionAdvice.errorCode(ConnectionFailure.NOT_CONNECTED_TO_INTERNET))
        assertEquals(UserErrorCode.GATEWAY_UNAVAILABLE, ConnectionAdvice.errorCode(APIError.Status(503)))

        // APIError
        for (status in listOf(401, 403, 404, 409, 500)) {
            val err = APIError.Status(status)
            assertEquals(UserErrorCode.fromHttpStatus(status), err.errorCode)
            assertBoth(err.localizedError(false), err.localizedError(true), "HTTP $status")
            assertEquals(err.localizedError(true), localizeCoreMessage(err.message.orEmpty(), isJa = true))
        }
        val serverMsg = APIError.Status(409, serverMessage = "Custom server text")
        assertNull(serverMsg.errorCode)
        assertEquals("Custom server text", serverMsg.localizedError(true))
        assertEquals(UserErrorCode.API_BAD_URL, APIError.BadUrl.errorCode)
        assertBoth(APIError.BadUrl.localizedError(false), APIError.BadUrl.localizedError(true), "BadUrl")

        // SSE & ServerTransport
        assertBoth(
            UserErrorCode.SSE_EMPTY_STREAM.message(false),
            localizeCoreMessage(UserErrorCode.SSE_EMPTY_STREAM.message(false), true),
            "SSE empty stream",
        )
        assertBoth(
            UserErrorCode.SERVER_TRANSPORT_BLOCKED.message(false),
            localizeCoreMessage(UserErrorCode.SERVER_TRANSPORT_BLOCKED.message(false), true),
            "server transport blocked",
        )
        assertEquals("Unknown server error", localizeCoreMessage("Unknown server error", true))

        // AttachmentPolicy
        val exType = assertFailsWith<AttachmentPolicyException> {
            AttachmentPolicy.validate(
                listOf(PendingMessageAttachment(data = byteArrayOf(1), name = "archive.zip", mime = "application/zip", kind = PendingMessageAttachment.Kind.FILE)),
            )
        }
        assertEquals(AttachmentPolicyErrorCode.UNSUPPORTED_TYPE, exType.errorCode)
        assertBoth(exType.localizedError(false), exType.localizedError(true), "unsupported attachment")
        assertTrue(exType.localizedError(true).contains("archive.zip"))
        assertEquals(exType.localizedError(true), localizeCoreMessage(exType.message.orEmpty(), true))

        val exSize = assertFailsWith<AttachmentPolicyException> {
            AttachmentPolicy.validate(
                listOf(PendingMessageAttachment(data = ByteArray(AttachmentPolicy.MAXIMUM_IMAGE_BYTES + 1), name = "huge.png", mime = "image/png", kind = PendingMessageAttachment.Kind.IMAGE)),
            )
        }
        assertEquals(AttachmentPolicyErrorCode.ITEM_TOO_LARGE, exSize.errorCode)
        assertBoth(exSize.localizedError(false), exSize.localizedError(true), "oversized attachment")
        assertTrue(exSize.localizedError(true).contains("huge.png"))
        assertTrue(exSize.localizedError(true).contains("10"))
        assertEquals(exSize.localizedError(true), localizeCoreMessage(exSize.message.orEmpty(), true))

        // ActivityDetail & QuickReply
        for (detail in ActivityDetail.entries) {
            assertEquals(detail.label, detail.localizedLabel(false))
            assertEquals(detail.caption, detail.localizedCaption(false))
            assertBoth(detail.label, detail.localizedLabel(true), "ActivityDetail.$detail label")
            assertBoth(detail.caption, detail.localizedCaption(true), "ActivityDetail.$detail caption")
        }
        val defaultRepliesEn = QuickReply.defaults(false)
        val defaultRepliesJa = QuickReply.defaults(true)
        assertEquals(QuickReply.DEFAULTS, defaultRepliesEn)
        assertEquals(defaultRepliesEn.map { it.id }, defaultRepliesJa.map { it.id })
        QuickReply.DEFAULTS.forEachIndexed { index, reply ->
            assertEquals(reply.title, reply.localizedTitle(false))
            assertEquals(reply.prompt, reply.localizedPrompt(false))
            assertBoth(reply.title, reply.localizedTitle(true), "QuickReply ${reply.id} title")
            assertBoth(reply.prompt, reply.localizedPrompt(true), "QuickReply ${reply.id} prompt")
            assertEquals(reply.localizedTitle(true), defaultRepliesJa[index].title)
            assertEquals(reply.localizedPrompt(true), defaultRepliesJa[index].prompt)
        }
        val customized = QuickReply.DEFAULTS.first().copy(title = "My custom diff", prompt = "Custom prompt")
        assertEquals("My custom diff", customized.localizedTitle(true))
        assertEquals("Custom prompt", customized.localizedPrompt(true))
    }

    @Test
    fun `AgentProfileSheet effort fallback is localized and device tool protocol stays English`() {
        val mainDir = listOf(
            File("src/main/kotlin/com/openmausbot/companion"),
            File("app/src/main/kotlin/com/openmausbot/companion"),
        ).firstOrNull { it.isDirectory } ?: return

        val profile = File(mainDir, "ui/AgentProfileSheet.kt").readText()
        assertFalse(profile.contains("?: \"Medium\""), "AgentProfileSheet should use ModelRules.defaultEffortDisplay(isJa)")
        assertFalse(profile.contains("ModelRules.effortLabel(it)"), "AgentProfileSheet should pass isJa to ModelRules.effortLabel")

        // Device tool errors are protocol strings sent back to the bot/server and stay English.
        val hasJa: (String) -> Boolean = { text ->
            text.any { ch -> ch in '\u3040'..'\u30FF' || ch in '\u4E00'..'\u9FFF' }
        }
        for (name in listOf("connector/DeviceToolDispatcher.kt", "connector/AndroidDeviceTools.kt")) {
            val source = File(mainDir, name).readText()
            assertFalse(hasJa(source), "$name contains Japanese characters; protocol errors must stay English")
        }
    }
}
