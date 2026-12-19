package com.openmausbot.companion.ui

import com.openmausbot.companion.storage.AppLanguage

/**
 * Every [AppLanguage] mapped to its [AppStrings] table.
 *
 * [AppStrings.forLanguage] reads this registry and layers a language's own
 * non-blank entries over [EN_TRANSLATIONS], so an incomplete future table
 * degrades to English rather than blank UI.
 */
internal val APP_STRINGS_TRANSLATIONS: Map<AppLanguage, Map<String, String>> = mapOf(
    AppLanguage.JA to JA_TRANSLATIONS,
    AppLanguage.EN to EN_TRANSLATIONS,
    AppLanguage.ZH_HANS to ZH_HANS_TRANSLATIONS,
    AppLanguage.ZH_HANT to ZH_HANT_TRANSLATIONS,
    AppLanguage.KO to KO_TRANSLATIONS,
    AppLanguage.ES to ES_TRANSLATIONS,
    AppLanguage.FR to FR_TRANSLATIONS,
    AppLanguage.DE to DE_TRANSLATIONS,
    AppLanguage.PT to PT_TRANSLATIONS,
    AppLanguage.IT to IT_TRANSLATIONS,
    AppLanguage.RU to RU_TRANSLATIONS,
    AppLanguage.AR to AR_TRANSLATIONS,
    AppLanguage.HI to HI_TRANSLATIONS,
    AppLanguage.ID to ID_TRANSLATIONS,
    AppLanguage.TR to TR_TRANSLATIONS,
    AppLanguage.VI to VI_TRANSLATIONS,
    AppLanguage.TH to TH_TRANSLATIONS,
    AppLanguage.NL to NL_TRANSLATIONS,
    AppLanguage.PL to PL_TRANSLATIONS,
    AppLanguage.UK to UK_TRANSLATIONS,
)
