package com.openmausbot.companion.ui

import com.openmausbot.companion.core.Session
import com.openmausbot.companion.core.TranscriptFile

enum class FilesPhase { LOADING, ERROR, EMPTY, CONTENT }

/**
 * The Files screen's pure rules: which of the four states it is in, what the
 * offline/unpaired copy says, and how one row's second line is assembled.
 *
 * The inventory itself is [com.openmausbot.companion.core.FilesIndex], built
 * from the conversations' own attachments; this object only decides how to say
 * it. Keeping it here lets the wording and the state ordering be tested without
 * a composition or a computer.
 */
object FilesScreenPolicy {
    fun phase(fileCount: Int, status: Session.Status, refreshing: Boolean): FilesPhase = when {
        fileCount > 0 -> FilesPhase.CONTENT
        refreshing || status == Session.Status.Connecting -> FilesPhase.LOADING
        status is Session.Status.Offline ||
            status == Session.Status.Unauthorized ||
            status == Session.Status.Unpaired -> FilesPhase.ERROR
        else -> FilesPhase.EMPTY
    }

    /**
     * A banner over files that were already loaded when the computer went away.
     * Null while the connection is live or connecting, and null when there are
     * no files for the phase to show the error state instead.
     */
    fun offlineNotice(status: Session.Status, isJa: Boolean): String? = when (status) {
        is Session.Status.Offline -> if (isJa) {
            "オフラインです。表示中のファイルは前回読み込んだものです。"
        } else {
            "Offline. These files are from the last time this phone loaded the conversations."
        }
        Session.Status.Unauthorized -> if (isJa) {
            "このスマホのペアリングが解除されました。"
        } else {
            "This phone was unpaired."
        }
        Session.Status.Unpaired -> if (isJa) "コンピューターに接続していません。" else "Not connected to a computer."
        Session.Status.Live, Session.Status.Connecting -> null
    }

    fun errorMessage(status: Session.Status, isJa: Boolean): String = when (status) {
        is Session.Status.Offline -> status.message.ifBlank {
            if (isJa) "コンピューターに接続できません。" else "Couldn't reach the computer."
        }
        Session.Status.Unauthorized -> if (isJa) {
            "このスマホのペアリングが解除されました。設定から再ペアリングしてください。"
        } else {
            "This phone was unpaired. Pair it again from Settings."
        }
        Session.Status.Unpaired -> if (isJa) {
            "コンピューターに接続していません。"
        } else {
            "Not connected to a computer."
        }
        else -> if (isJa) "ファイルを読み込めませんでした。" else "Couldn't load files."
    }

    /** Where the file came from, its size once known, and when it was shared. */
    fun metaLine(
        file: TranscriptFile,
        sizeBytes: Long?,
        stamp: String,
        isJa: Boolean,
    ): String = buildList {
        add(
            if (file.fromBot) {
                if (isJa) "ボットのファイル" else "From a bot"
            } else {
                if (isJa) "あなたのファイル" else "From you"
            },
        )
        if (file.conversation.isNotBlank()) add(file.conversation)
        if (sizeBytes != null) add(AttachmentImportRules.formatBytes(sizeBytes))
        if (stamp.isNotBlank()) add(stamp)
    }.joinToString(" · ")

    fun sourceNote(isJa: Boolean): String = if (isJa) {
        "このスマホが読み込んだ会話のファイルです。フォルダ一覧はこのコンピューターのスマホ向けAPIでは提供されません。"
    } else {
        "Files from the conversations this phone has loaded. Folder browsing isn't offered by this computer's phone API."
    }

    fun emptyTitle(isJa: Boolean): String = if (isJa) "まだファイルがありません" else "No files yet"

    fun emptyDescription(isJa: Boolean): String = if (isJa) {
        "ボットがファイルを添付または生成すると、ここに表示されます。「更新」で最新の会話を読み込みます。"
    } else {
        "When a bot attaches or generates a file, it appears here. Refresh loads the latest conversations."
    }

    fun errorTitle(isJa: Boolean): String = if (isJa) "ファイルを読み込めませんでした" else "Couldn't load files"
}
