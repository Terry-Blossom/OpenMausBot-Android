package com.openmausbot.companion.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.IntentCompat

/**
 * Receives `PackageInstaller.Session.commit` status callbacks for in-app APK
 * updates. Registered with `android:exported="false"` so only this app and the
 * system installer can deliver status broadcasts.
 */
class ApkInstallStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ApkInstaller.ACTION_INSTALL_STATUS) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val statusMessage = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        val sessionId = if (intent.hasExtra(PackageInstaller.EXTRA_SESSION_ID)) {
            intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1).takeIf { it >= 0 }
        } else {
            null
        }
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent = IntentCompat.getParcelableExtra(
                    intent,
                    Intent.EXTRA_INTENT,
                    Intent::class.java,
                )
                if (confirmIntent == null) {
                    ApkInstaller.emitStatus(
                        InstallStatusEvent.Failed("Installer confirmation screen was unavailable."),
                        sessionId,
                    )
                    return
                }
                val error = ApkInstaller.launchConfirmationIntent(context, confirmIntent)
                if (error != null) {
                    ApkInstaller.emitStatus(InstallStatusEvent.Failed(error), sessionId)
                }
            }

            PackageInstaller.STATUS_SUCCESS -> {
                ApkInstaller.emitStatus(InstallStatusEvent.Success, sessionId)
            }

            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                ApkInstaller.emitStatus(InstallStatusEvent.Cancelled, sessionId)
            }

            else -> {
                ApkInstaller.emitStatus(
                    InstallStatusEvent.Failed(formatFailureMessage(status, statusMessage)),
                    sessionId,
                )
            }
        }
    }

    internal companion object {
        fun formatFailureMessage(status: Int, statusMessage: String?): String {
            val label = when (status) {
                PackageInstaller.STATUS_FAILURE_BLOCKED -> "STATUS_FAILURE_BLOCKED"
                PackageInstaller.STATUS_FAILURE_ABORTED -> "STATUS_FAILURE_ABORTED"
                PackageInstaller.STATUS_FAILURE_INVALID -> "STATUS_FAILURE_INVALID"
                PackageInstaller.STATUS_FAILURE_CONFLICT -> "STATUS_FAILURE_CONFLICT"
                PackageInstaller.STATUS_FAILURE_STORAGE -> "STATUS_FAILURE_STORAGE"
                PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "STATUS_FAILURE_INCOMPATIBLE"
                else -> "STATUS_FAILURE($status)"
            }
            val detail = statusMessage?.trim()?.takeIf { it.isNotEmpty() }
            return if (detail != null) "$label: $detail" else label
        }
    }
}
