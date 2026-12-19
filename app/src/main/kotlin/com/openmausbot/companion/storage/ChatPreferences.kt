package com.openmausbot.companion.storage

import android.content.Context
import android.content.SharedPreferences
import com.openmausbot.companion.core.Chat
import com.openmausbot.companion.core.forTask
import com.openmausbot.companion.core.ActivityDetail
import com.openmausbot.companion.core.QuickReply
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AppThemeMode(val wireValue: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromWire(value: String?): AppThemeMode =
            entries.firstOrNull { it.wireValue == value?.lowercase() } ?: SYSTEM
    }
}

/**
 * A colour preset from the PC app's skin catalog (`src/lib/skins.ts`).
 *
 * Only four of the fifteen PC skins ship on Android — the representative
 * quartet named in issue #49. [DEFAULT] is the pre-existing neutral
 * System/Light/Dark look and keeps the old theme selector authoritative; any
 * other value pins its own dark/light ground and overrides the theme mode.
 * Stored as its PC id so the values line up with the desktop's `omb-skin`.
 */
enum class AppSkin(
    val wireValue: String,
    val displayName: String,
    val tagline: String,
) {
    DEFAULT("default", "Default", "Follows the theme."),
    MIDNIGHT("midnight", "Midnight", "The original. Cool and dark."),
    DAYLIGHT("daylight", "Daylight", "Midnight in reverse. Near-white, ink-black bubbles."),
    GRAPHITE("graphite", "Graphite", "Quiet charcoal and softened steel blue."),
    LINEN("linen", "Linen", "Clean daylight with a restrained navy accent.");

    companion object {
        fun fromWire(value: String?): AppSkin =
            entries.firstOrNull { it.wireValue == value?.lowercase() } ?: DEFAULT
    }
}

/**
 * The accent hue for the person's own message bubble (PC's user-bubble colour
 * preference), limited to a handful of named choices. [DEFAULT] keeps the
 * skin's own `bubble-user` pair — neutral ink on the stock look — so an
 * untouched install renders exactly as it did before this setting existed.
 */
enum class BubbleAccent(
    val wireValue: String,
    val displayName: String,
) {
    DEFAULT("default", "Default"),
    BLUE("blue", "Blue"),
    GREEN("green", "Green"),
    PURPLE("purple", "Purple"),
    ORANGE("orange", "Orange"),
    PINK("pink", "Pink");

    companion object {
        fun fromWire(value: String?): BubbleAccent =
            entries.firstOrNull { it.wireValue == value?.lowercase() } ?: DEFAULT
    }
}

enum class ChatFontSize(val wireValue: String, val fontSp: Int, val lineHeightSp: Int) {
    SMALL("small", 13, 20),
    MEDIUM("medium", 15, 22),
    LARGE("large", 17, 24);

    companion object {
        fun fromWire(value: String?): ChatFontSize =
            entries.firstOrNull { it.wireValue == value?.lowercase() } ?: MEDIUM
    }
}

/**
 * The twenty major UI languages OpenMausBot ships (issue #56 / #50).
 *
 * [code] is the persisted BCP-47-ish tag written by [ChatPreferences.setLanguage]
 * and the stable key used by per-language quick replies. [displayName] is the
 * language's own autonym, shown untranslated in every picker.
 */
enum class AppLanguage(val code: String, val displayName: String) {
    JA("ja", "日本語"),
    EN("en", "English"),
    ZH_HANS("zh-Hans", "简体中文"),
    ZH_HANT("zh-Hant", "繁體中文"),
    KO("ko", "한국어"),
    ES("es", "Español"),
    FR("fr", "Français"),
    DE("de", "Deutsch"),
    PT("pt", "Português"),
    IT("it", "Italiano"),
    RU("ru", "Русский"),
    AR("ar", "العربية"),
    HI("hi", "हिन्दी"),
    ID("id", "Bahasa Indonesia"),
    TR("tr", "Türkçe"),
    VI("vi", "Tiếng Việt"),
    TH("th", "ไทย"),
    NL("nl", "Nederlands"),
    PL("pl", "Polski"),
    UK("uk", "Українська");

    /** Arabic is the right-to-left language in this catalogue. */
    val isRtl: Boolean get() = this == AR

    companion object {
        /**
         * Resolve a stored or user-entered language.
         *
         * Accepts every [code] case-insensitively (`"zh-Hans"`, `"ZH-HANS"`,
         * `"zh-hans"`), legacy enum `name` values (`"ZH_HANS"`), autonyms
         * (`"Français"`), and common language tags (`"pt-BR"` -> [PT], `"zh"` ->
         * [ZH_HANS], `"zh-TW"` -> [ZH_HANT], legacy Java `"in"` -> [ID]).
         * Null or unrecognised input falls back to [locale]'s language when it is
         * supported, otherwise to English — the historical default.
         */
        fun fromCode(code: String?, locale: Locale = Locale.getDefault()): AppLanguage =
            fromCodeOrNull(code) ?: fromLocale(locale) ?: EN

        private fun fromCodeOrNull(raw: String?): AppLanguage? {
            val normalized = raw?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
            entries.firstOrNull { it.code.lowercase(Locale.ROOT) == normalized }?.let { return it }
            // Preferences from builds that stored enum names ("JA", "ZH_HANS").
            entries.firstOrNull { it.name.lowercase(Locale.ROOT) == normalized }?.let { return it }
            entries.firstOrNull { it.displayName.lowercase(Locale.ROOT) == normalized }?.let { return it }
            return fromLanguageTag(normalized)
        }

        private fun fromLanguageTag(tag: String): AppLanguage? {
            val parts = tag.split('-', '_').filter { it.isNotEmpty() }
            if (parts.isEmpty()) return null
            val base = parts[0]
            if (base == "zh") {
                val traditional = parts.drop(1).any { it == "hant" || it == "tw" || it == "hk" || it == "mo" }
                return if (traditional) ZH_HANT else ZH_HANS
            }
            if (base == "id" || base == "in") return ID
            return entries.firstOrNull { it.code.substringBefore('-').lowercase(Locale.ROOT) == base }
        }

        private fun fromLocale(locale: Locale): AppLanguage? {
            val language = locale.language?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
            if (language == "zh") {
                val script = locale.script?.lowercase(Locale.ROOT).orEmpty()
                val country = locale.country?.uppercase(Locale.ROOT).orEmpty()
                return if (script == "hant" || country == "TW" || country == "HK" || country == "MO") {
                    ZH_HANT
                } else {
                    ZH_HANS
                }
            }
            if (language == "in" || language == "id") return ID
            return entries.firstOrNull { it.code.substringBefore('-').lowercase(Locale.ROOT) == language }
        }
    }
}

/**
 * Phone-local controls for how a conversation is presented.
 *
 * These are intentionally separate from pairing and from the encrypted token
 * store: they are presentation choices, not capabilities of the paired
 * computer. One instance is placed in [CompanionEnvironment], so Settings and
 * an already-open chat observe the same values immediately.
 */
class ChatPreferences(
    private val prefs: SharedPreferences,
) {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE),
    )

    private val _activityDetail = MutableStateFlow(
        prefs.getString(ACTIVITY_DETAIL, null)?.let(ActivityDetail::fromWire)
            ?: ActivityDetail.HIDDEN,
    )
    val activityDetail: StateFlow<ActivityDetail> = _activityDetail.asStateFlow()

    private val _language = MutableStateFlow(AppLanguage.fromCode(prefs.getString(LANGUAGE, null)))
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    private val _themeMode = MutableStateFlow(AppThemeMode.fromWire(prefs.getString(THEME_MODE, null)))
    val themeMode: StateFlow<AppThemeMode> = _themeMode.asStateFlow()

    private val _skin = MutableStateFlow(AppSkin.fromWire(prefs.getString(SKIN, null)))
    val skin: StateFlow<AppSkin> = _skin.asStateFlow()

    private val _bubbleAccent = MutableStateFlow(BubbleAccent.fromWire(prefs.getString(BUBBLE_ACCENT, null)))
    val bubbleAccent: StateFlow<BubbleAccent> = _bubbleAccent.asStateFlow()

    private val _chatFontSize = MutableStateFlow(ChatFontSize.fromWire(prefs.getString(CHAT_FONT_SIZE, null)))
    val chatFontSize: StateFlow<ChatFontSize> = _chatFontSize.asStateFlow()

    private val _sendOnlyWithShiftEnter = MutableStateFlow(prefs.getBoolean(SEND_ONLY_WITH_SHIFT_ENTER, false))
    val sendOnlyWithShiftEnter: StateFlow<Boolean> = _sendOnlyWithShiftEnter.asStateFlow()

    private val _quickReplies = MutableStateFlow(loadQuickReplies(_language.value))
    val quickReplies: StateFlow<List<QuickReply>> = _quickReplies.asStateFlow()

    private fun loadQuickReplies(lang: AppLanguage): List<QuickReply> {
        val raw = prefs.getString(quickRepliesKey(lang), null)
        if (raw != null) return QuickReply.decode(raw)
        val legacy = prefs.getString(QUICK_REPLIES, null)
        if (legacy != null && lang == AppLanguage.EN) return QuickReply.decode(legacy)
        return defaultQuickReplies(lang)
    }

    fun setLanguage(lang: AppLanguage) {
        if (_language.value == lang && prefs.contains(LANGUAGE)) return
        prefs.edit().putString(LANGUAGE, lang.code).apply()
        _language.value = lang
        _quickReplies.value = loadQuickReplies(lang)
    }

    fun setActivityDetail(detail: ActivityDetail) {
        if (_activityDetail.value == detail && prefs.contains(ACTIVITY_DETAIL)) return
        prefs.edit().putString(ACTIVITY_DETAIL, detail.wireValue).apply()
        _activityDetail.value = detail
    }

    fun setThemeMode(mode: AppThemeMode) {
        if (_themeMode.value == mode && prefs.contains(THEME_MODE)) return
        prefs.edit().putString(THEME_MODE, mode.wireValue).apply()
        _themeMode.value = mode
    }

    fun setSkin(skin: AppSkin) {
        if (_skin.value == skin && prefs.contains(SKIN)) return
        prefs.edit().putString(SKIN, skin.wireValue).apply()
        _skin.value = skin
    }

    fun setBubbleAccent(accent: BubbleAccent) {
        if (_bubbleAccent.value == accent && prefs.contains(BUBBLE_ACCENT)) return
        prefs.edit().putString(BUBBLE_ACCENT, accent.wireValue).apply()
        _bubbleAccent.value = accent
    }

    fun setChatFontSize(size: ChatFontSize) {
        if (_chatFontSize.value == size && prefs.contains(CHAT_FONT_SIZE)) return
        prefs.edit().putString(CHAT_FONT_SIZE, size.wireValue).apply()
        _chatFontSize.value = size
    }

    fun setSendOnlyWithShiftEnter(enabled: Boolean) {
        if (_sendOnlyWithShiftEnter.value == enabled && prefs.contains(SEND_ONLY_WITH_SHIFT_ENTER)) return
        prefs.edit().putBoolean(SEND_ONLY_WITH_SHIFT_ENTER, enabled).apply()
        _sendOnlyWithShiftEnter.value = enabled
    }

    fun setQuickReplies(replies: List<QuickReply>) {
        // An encoded empty list is meaningful: it hides the chip row. Do not
        // turn it into an absent key, which QuickReply.decode correctly treats
        // as a first-run default.
        val lang = _language.value
        val key = quickRepliesKey(lang)
        val encoded = QuickReply.encode(replies)
        if (_quickReplies.value == replies && prefs.getString(key, null) == encoded) return
        val editor = prefs.edit().putString(key, encoded)
        if (lang == AppLanguage.EN) {
            editor.putString(QUICK_REPLIES, encoded)
        }
        editor.apply()
        _quickReplies.value = replies
    }

    fun resetQuickReplies() = setQuickReplies(defaultQuickReplies(_language.value))

    fun lastShareDestination(connectionId: String): String? =
        prefs.getString(destinationKey(connectionId), null)?.takeIf(String::isNotBlank)

    fun setLastShareDestination(connectionId: String, destinationId: String) {
        val key = destinationKey(connectionId)
        if (prefs.getString(key, null) == destinationId) return
        prefs.edit().putString(key, destinationId).apply()
    }

    /** Only a generic roster tap restores this preference; explicit links keep their target. */
    fun restoringThread(chat: Chat, connectionId: String?): Chat {
        if (chat !is Chat.BotChat || connectionId == null) return chat
        val threadId = prefs.getString(threadKey(connectionId, chat.id), null) ?: return chat
        return chat.bot.forTask(threadId)?.let(Chat::BotChat) ?: chat
    }

    fun rememberThread(chat: Chat, connectionId: String?) {
        if (chat !is Chat.BotChat || connectionId == null) return
        val key = threadKey(connectionId, chat.id)
        if (prefs.getString(key, null) != chat.threadId) {
            prefs.edit().putString(key, chat.threadId).apply()
        }
    }

    fun threadDraft(threadId: String): String =
        prefs.getString(threadDraftKey(threadId), null).orEmpty()

    fun saveThreadDraft(threadId: String, text: String) {
        val key = threadDraftKey(threadId)
        if (text.isEmpty()) {
            if (prefs.contains(key)) {
                prefs.edit().remove(key).apply()
            }
            return
        }
        if (prefs.getString(key, null) == text) return
        prefs.edit().putString(key, text).apply()
    }

    companion object {
        const val NAME = "openmaus.chat-preferences"
        const val FILE = "$NAME.xml"
        private const val ACTIVITY_DETAIL = "companion.prefs.activityDetail"
        private const val QUICK_REPLIES = "companion.prefs.quickReplies"
        private const val LANGUAGE = "companion.prefs.language"
        private const val THEME_MODE = "companion.prefs.themeMode"
        private const val SKIN = "companion.prefs.skin"
        private const val BUBBLE_ACCENT = "companion.prefs.bubbleAccent"
        private const val CHAT_FONT_SIZE = "companion.prefs.chatFontSize"
        private const val SEND_ONLY_WITH_SHIFT_ENTER = "companion.prefs.sendOnlyWithShiftEnter"

        val JAPANESE_DEFAULT_QUICK_REPLIES: List<QuickReply> = listOf(
            QuickReply("default.ja.continue", "続けて", "続けてください", "next"),
            QuickReply("default.ja.summary", "要約して", "ここまでの内容を要約してください", "explain"),
            QuickReply("default.ja.diff", "差分を表示", "最新の git diff を表示してください", "diff"),
            QuickReply("default.ja.tests", "テスト実行", "自動テストを実行してください", "tests"),
        )

        fun defaultQuickReplies(lang: AppLanguage): List<QuickReply> = when (lang) {
            AppLanguage.JA -> JAPANESE_DEFAULT_QUICK_REPLIES
            // Every non-Japanese language starts from the English defaults until
            // a localized quick-reply set is authored; the editor saves edits
            // under the language's own key.
            else -> QuickReply.DEFAULTS
        }

        private fun quickRepliesKey(lang: AppLanguage): String = "$QUICK_REPLIES.${lang.code}"

        private fun threadKey(connectionId: String, botId: String): String =
            "thread.last-opened.${connectionId.length}:$connectionId$botId"

        private fun threadDraftKey(threadId: String): String =
            "thread.draft.$threadId"

        private fun destinationKey(connectionId: String): String =
            "share.last-destination.$connectionId"
    }
}
