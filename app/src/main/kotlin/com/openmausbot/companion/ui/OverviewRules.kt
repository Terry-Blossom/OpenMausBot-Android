package com.openmausbot.companion.ui

/**
 * "What this bot does", as rules — the copy behind [BotOverviewScreen].
 *
 * Everything the screen shows is server-authored prose (`who`, `does`,
 * `reaches`, `wont`, `recent`): there is nothing here to validate or compute,
 * only what to say. Section names and the empty-state copy for `does` and
 * `recent` match `ios/App/BotOverviewView.swift` — `reaches` and `wont` carry
 * no empty-state copy there either, so an empty list there is simply a header
 * with nothing under it, on both phones.
 */
object OverviewRules {
    fun title(name: String, isJa: Boolean = false): String =
        if (isJa) "${name} がしていること" else "What $name does"

    const val EMPTY_DOES: String = "Nothing scheduled or learned yet."
    const val EMPTY_RECENT: String = "No changes recorded yet."
    const val FAILED: String = "Couldn't load the overview."

    const val WHO: String = "Who"
    const val DOES: String = "Does"
    const val REACHES: String = "Can reach"
    const val WONT: String = "Won't"
    const val RECENT: String = "Recent changes"

    const val EMPTY_DOES_JA: String = "予定されていることや学習したことはまだありません。"
    const val EMPTY_RECENT_JA: String = "記録された変更はまだありません。"
    const val FAILED_JA: String = "概要を読み込めませんでした。"

    const val WHO_JA: String = "誰が"
    const val DOES_JA: String = "すること"
    const val REACHES_JA: String = "アクセスできる範囲"
    const val WONT_JA: String = "しないこと"
    const val RECENT_JA: String = "最近の変更"

    fun emptyDoes(isJa: Boolean = false): String = if (isJa) EMPTY_DOES_JA else EMPTY_DOES

    fun emptyRecent(isJa: Boolean = false): String = if (isJa) EMPTY_RECENT_JA else EMPTY_RECENT

    fun failed(isJa: Boolean = false): String = if (isJa) FAILED_JA else FAILED

    fun who(isJa: Boolean = false): String = if (isJa) WHO_JA else WHO

    fun does(isJa: Boolean = false): String = if (isJa) DOES_JA else DOES

    fun reaches(isJa: Boolean = false): String = if (isJa) REACHES_JA else REACHES

    fun wont(isJa: Boolean = false): String = if (isJa) WONT_JA else WONT

    fun recent(isJa: Boolean = false): String = if (isJa) RECENT_JA else RECENT
}
