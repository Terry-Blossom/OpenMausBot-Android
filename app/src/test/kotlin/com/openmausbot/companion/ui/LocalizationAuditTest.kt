package com.openmausbot.companion.ui

import com.openmausbot.companion.storage.AppLanguage
import java.io.File
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalizationAuditTest {

    private val stringFields: List<java.lang.reflect.Field> =
        AppStrings::class.java.declaredFields.filter { it.type == String::class.java }.onEach { it.isAccessible = true }

    @Test
    fun `AppLanguage catalogue lists exactly the twenty issue 56 languages`() {
        assertEquals(
            listOf(
                "ja", "en", "zh-Hans", "zh-Hant", "ko", "es", "fr", "de", "pt", "it",
                "ru", "ar", "hi", "id", "tr", "vi", "th", "nl", "pl", "uk",
            ),
            AppLanguage.entries.map { it.code },
        )
        assertEquals(
            listOf(
                "日本語", "English", "简体中文", "繁體中文", "한국어", "Español", "Français", "Deutsch",
                "Português", "Italiano", "Русский", "العربية", "हिन्दी", "Bahasa Indonesia", "Türkçe",
                "Tiếng Việt", "ไทย", "Nederlands", "Polski", "Українська",
            ),
            AppLanguage.entries.map { it.displayName },
        )
        assertEquals(20, AppLanguage.entries.size)
        assertTrue(AppLanguage.AR.isRtl)
        assertTrue("Only Arabic is right-to-left", AppLanguage.entries.filter { it.isRtl } == listOf(AppLanguage.AR))
    }

    @Test
    fun `all twenty languages resolve non-blank strings and populated raw tables`() {
        val instanceFields = AppStrings::class.java.declaredFields.filter {
            !java.lang.reflect.Modifier.isStatic(it.modifiers) && !it.isSynthetic && !it.name.contains("$")
        }
        val expectedKeys = instanceFields
            .map { it.name }
            .filter { it != "isJa" }
            .toSet() + "pairedCount.zero"
        val expectedStringCount = stringFields.size
        assertEquals(142, expectedStringCount)

        assertEquals(
            "Translation registry must cover every AppLanguage",
            AppLanguage.entries.toSet(),
            APP_STRINGS_TRANSLATIONS.keys,
        )

        for (lang in AppLanguage.entries) {
            val strings = AppStrings.forLanguage(lang)
            assertEquals("isJa is true only for JA ($lang)", lang == AppLanguage.JA, strings.isJa)

            // Raw table: complete key coverage, no blank values, and registered
            // tables themselves declare every key (so fallback is not masking gaps).
            val raw = AppStrings.rawValues(lang)
            assertEquals("resolved key coverage for $lang", expectedKeys, raw.keys)
            for ((key, value) in raw) {
                assertTrue("$lang.$key should not be blank", value.isNotBlank())
            }
            assertEquals("registered table keys for $lang", expectedKeys, APP_STRINGS_TRANSLATIONS.getValue(lang).keys)

            var auditedStrings = 0
            for (field in instanceFields) {
                field.isAccessible = true
                when {
                    field.type == String::class.java -> {
                        auditedStrings++
                        val value = field.get(strings) as String
                        assertTrue("$lang string ${field.name} should not be blank", value.isNotBlank())
                    }
                    field.type == Function1::class.java && field.name == "pairedCount" -> {
                        @Suppress("UNCHECKED_CAST")
                        val fn = field.get(strings) as (Int) -> String
                        assertTrue("$lang pairedCount(0) blank", fn(0).isNotBlank())
                        val many = fn(7)
                        assertTrue("$lang pairedCount(7) blank", many.isNotBlank())
                        assertTrue("$lang pairedCount(7) should contain the count: $many", many.contains("7"))
                    }
                    field.type == Function1::class.java -> {
                        @Suppress("UNCHECKED_CAST")
                        val fn = field.get(strings) as (String) -> String
                        val filled = fn("TestBot")
                        assertTrue("$lang ${field.name} blank", filled.isNotBlank())
                        assertTrue("$lang ${field.name} should inject the name: $filled", filled.contains("TestBot"))
                    }
                    else -> Unit // isJa checked above
                }
            }
            assertEquals("String fields audited for $lang", expectedStringCount, auditedStrings)
        }
    }

    @Test
    fun `Japanese and English values are unchanged`() {
        val ja = AppStrings.forLanguage(AppLanguage.JA)
        val en = AppStrings.forLanguage(AppLanguage.EN)

        assertTrue(ja.isJa)
        assertFalse(en.isJa)

        // Japanese (historical literals).
        assertEquals("受信トレイ", ja.inbox)
        assertEquals("設定", ja.settings)
        assertEquals("設定を検索", ja.searchSettings)
        assertEquals("検索", ja.search)
        assertEquals("言語", ja.language)
        assertEquals("メイン", ja.mainLabel)
        assertEquals("★ メイン", ja.mainThreadBadge)
        assertEquals("閉じる", ja.closeLabel)
        assertEquals("2 台ペアリング済み", ja.pairedCount(2))
        assertEquals("未接続", ja.pairedCount(0))
        assertEquals("Mausとの新しいスレッドを開始", ja.plusNewThreadBotSubtitle("Maus"))
        assertEquals("開発で新しい会話を開始", ja.plusNewThreadRoomSubtitle("開発"))
        assertEquals("Macの操作をライブ表示", ja.plusWatchComputerSubtitle("Mac"))

        // English (historical literals).
        assertEquals("Inbox", en.inbox)
        assertEquals("Settings", en.settings)
        assertEquals("Search settings", en.searchSettings)
        assertEquals("Search", en.search)
        assertEquals("Language", en.language)
        assertEquals("Main", en.mainLabel)
        assertEquals("★ Main", en.mainThreadBadge)
        assertEquals("Close", en.closeLabel)
        assertEquals("2 paired", en.pairedCount(2))
        assertEquals("Not paired", en.pairedCount(0))
        assertEquals("Start a fresh thread with Maus", en.plusNewThreadBotSubtitle("Maus"))
        assertEquals("Start a fresh conversation in Room", en.plusNewThreadRoomSubtitle("Room"))
        assertEquals("Live view of what Mac is doing", en.plusWatchComputerSubtitle("Mac"))

        // The pre-existing audit assertions still hold.
        assertNotEquals(ja.settings, en.settings)
        assertNotEquals(ja.mainLabel, en.mainLabel)
    }

    @Test
    fun `every non-English language translates representative labels and most strings`() {
        val en = AppStrings.forLanguage(AppLanguage.EN)
        val enValues = stringFields.associateWith { it.get(en) as String }

        for (lang in AppLanguage.entries.filter { it != AppLanguage.EN }) {
            val strings = AppStrings.forLanguage(lang)
            assertNotEquals("$lang settings", en.settings, strings.settings)
            assertNotEquals("$lang language", en.language, strings.language)
            assertNotEquals("$lang search", en.search, strings.search)
            assertNotEquals("$lang save", en.save, strings.save)
            assertNotEquals("$lang delete", en.delete, strings.delete)
            assertNotEquals("$lang inbox", en.inbox, strings.inbox)
            assertNotEquals("$lang cancel", en.cancel, strings.cancel)
            assertNotEquals("$lang backLabel", en.backLabel, strings.backLabel)
            assertNotEquals("$lang pairedCount(3)", en.pairedCount(3), strings.pairedCount(3))
            assertNotEquals("$lang plusNewThreadBotSubtitle", en.plusNewThreadBotSubtitle("Maus"), strings.plusNewThreadBotSubtitle("Maus"))
            assertNotEquals("$lang plusWatchComputerSubtitle", en.plusWatchComputerSubtitle("Mac"), strings.plusWatchComputerSubtitle("Mac"))

            val translated = stringFields.count { field ->
                field.get(strings) != enValues.getValue(field)
            }
            assertTrue(
                "$lang should translate most AppStrings labels, only $translated of ${stringFields.size} differ from English",
                translated >= 100,
            )

            // No language may ship a translated table that is just English copied.
            val rawSameAsEnglish = AppStrings.rawValues(lang).count { (key, value) ->
                key != "pairedCount.zero" && value == AppStrings.rawValues(AppLanguage.EN)[key]
            }
            assertTrue("$lang looks untranslated: $rawSameAsEnglish entries equal English", rawSameAsEnglish < 20)
        }
    }

    @Test
    fun `fromCode accepts all codes legacy names autonyms and language tags`() {
        for (lang in AppLanguage.entries) {
            assertEquals(lang, AppLanguage.fromCode(lang.code, Locale.US))
            assertEquals(lang, AppLanguage.fromCode(lang.code.uppercase(Locale.ROOT), Locale.US))
            assertEquals(lang, AppLanguage.fromCode(lang.code.lowercase(Locale.ROOT), Locale.US))
            assertEquals(lang, AppLanguage.fromCode(" ${lang.code} ", Locale.US))
            // Enum names ("JA", "ZH_HANS") are accepted for older preference writers.
            assertEquals(lang, AppLanguage.fromCode(lang.name, Locale.US))
            assertEquals(lang, AppLanguage.fromCode(lang.name.lowercase(Locale.ROOT), Locale.US))
            // Autonyms resolve too ("English", "日本語", "简体中文", ...).
            assertEquals(lang, AppLanguage.fromCode(lang.displayName, Locale.US))
        }

        // Common BCP-47/Android tags and legacy Java codes.
        assertEquals(AppLanguage.ZH_HANS, AppLanguage.fromCode("zh", Locale.US))
        assertEquals(AppLanguage.ZH_HANS, AppLanguage.fromCode("zh-CN", Locale.US))
        assertEquals(AppLanguage.ZH_HANS, AppLanguage.fromCode("zh-Hans-CN", Locale.US))
        assertEquals(AppLanguage.ZH_HANT, AppLanguage.fromCode("zh-TW", Locale.US))
        assertEquals(AppLanguage.ZH_HANT, AppLanguage.fromCode("zh-HK", Locale.US))
        assertEquals(AppLanguage.ZH_HANT, AppLanguage.fromCode("zh-Hant", Locale.US))
        assertEquals(AppLanguage.ZH_HANT, AppLanguage.fromCode("zh_Hant_TW", Locale.US))
        assertEquals(AppLanguage.PT, AppLanguage.fromCode("pt-BR", Locale.US))
        assertEquals(AppLanguage.PT, AppLanguage.fromCode("pt_PT", Locale.US))
        assertEquals(AppLanguage.ID, AppLanguage.fromCode("in", Locale.US))
        assertEquals(AppLanguage.ID, AppLanguage.fromCode("id-ID", Locale.US))
        assertEquals(AppLanguage.EN, AppLanguage.fromCode("en-US", Locale.US))
        assertEquals(AppLanguage.JA, AppLanguage.fromCode("ja-JP", Locale.US))
        assertEquals(AppLanguage.UK, AppLanguage.fromCode("uk-UA", Locale.US))
    }

    @Test
    fun `fromCode falls back to the device locale language when supported and to English otherwise`() {
        assertEquals(AppLanguage.EN, AppLanguage.fromCode(null, Locale.US))
        assertEquals(AppLanguage.JA, AppLanguage.fromCode(null, Locale.JAPAN))
        assertEquals(AppLanguage.DE, AppLanguage.fromCode(null, Locale.GERMANY))
        assertEquals(AppLanguage.FR, AppLanguage.fromCode(null, Locale.FRANCE))
        assertEquals(AppLanguage.PT, AppLanguage.fromCode(null, Locale.forLanguageTag("pt-BR")))
        assertEquals(AppLanguage.ZH_HANS, AppLanguage.fromCode(null, Locale.forLanguageTag("zh-CN")))
        assertEquals(AppLanguage.ZH_HANS, AppLanguage.fromCode(null, Locale.forLanguageTag("zh")))
        assertEquals(AppLanguage.ZH_HANT, AppLanguage.fromCode(null, Locale.forLanguageTag("zh-TW")))
        assertEquals(AppLanguage.ZH_HANT, AppLanguage.fromCode(null, Locale.forLanguageTag("zh-Hant")))
        assertEquals(AppLanguage.ID, AppLanguage.fromCode(null, Locale.forLanguageTag("id-ID")))
        assertEquals(AppLanguage.AR, AppLanguage.fromCode(null, Locale.forLanguageTag("ar")))
        assertEquals(AppLanguage.EN, AppLanguage.fromCode(null, Locale.ROOT))
        // Unsupported device locales fall back to English.
        assertEquals(AppLanguage.EN, AppLanguage.fromCode(null, Locale.forLanguageTag("sv-SE")))

        // Unknown/blank stored values fall back to the device language when it
        // is supported, otherwise English - never crashing or returning junk.
        assertEquals(AppLanguage.EN, AppLanguage.fromCode("", Locale.US))
        assertEquals(AppLanguage.EN, AppLanguage.fromCode("   ", Locale.US))
        assertEquals(AppLanguage.EN, AppLanguage.fromCode("klingon", Locale.US))
        assertEquals(AppLanguage.EN, AppLanguage.fromCode("xx-YY", Locale.US))
        assertEquals(AppLanguage.JA, AppLanguage.fromCode("xx-YY", Locale.JAPAN))
        assertEquals(AppLanguage.ZH_HANS, AppLanguage.fromCode("xx-YY", Locale.forLanguageTag("zh-CN")))
        assertEquals(AppLanguage.AR, AppLanguage.fromCode("xx-YY", Locale.forLanguageTag("ar")))
    }

    @Test
    fun `every localized values folder declares the same string keys as values`() {
        val resDir = listOf(
            File("src/main/res"),
            File("app/src/main/res"),
        ).firstOrNull { it.isDirectory } ?: return
        fun keys(file: File): Set<String> =
            Regex("<string\\s+name=\"([^\"]+)\"").findAll(file.readText())
                .map { it.groupValues[1] }
                .toSet()
        val en = keys(File(resDir, "values/strings.xml"))
        assertTrue("values/strings.xml should declare strings", en.isNotEmpty())
        assertEquals("values-ja must declare same keys as values", en, keys(File(resDir, "values-ja/strings.xml")))

        // Issue #56: every other language ships translated Android resources too.
        val localizedDirs = resDir.listFiles()
            ?.filter { it.isDirectory && it.name.startsWith("values-") && it.name != "values-night" }
            ?.filter { File(it, "strings.xml").isFile }
            ?: emptyList()
        assertTrue("Expected localized values folders beyond values-ja, found ${localizedDirs.size}", localizedDirs.size >= 18)
        for (dir in localizedDirs) {
            val other = keys(File(dir, "strings.xml"))
            assertEquals("${dir.name} must declare same keys as values; missing=${en - other} extra=${other - en}", en, other)
        }
    }

    @Test
    fun `UI sources do not use fragile mainLabel string comparison for language detection`() {
        val uiDir = listOf(
            File("src/main/kotlin/com/openmausbot/companion/ui"),
            File("app/src/main/kotlin/com/openmausbot/companion/ui"),
        ).firstOrNull { it.isDirectory } ?: return

        val offenders = uiDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { it.readText().contains("mainLabel ==") }
            .map { it.name }
            .toList()

        assertTrue(
            "Found fragile language check using mainLabel == in: $offenders",
            offenders.isEmpty(),
        )
    }
}
