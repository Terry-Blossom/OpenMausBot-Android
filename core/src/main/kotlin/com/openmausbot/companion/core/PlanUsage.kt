package com.openmausbot.companion.core

import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

@Serializable
data class PlanUsageSlot(
    val available: Boolean = false,
    val usedPercent: Double? = null,
    val remainingPercent: Double? = null,
    val resetsAt: String? = null,
)

@Serializable
data class PlanUsageExtraLine(
    val label: String = "",
    val usedPercent: Double = 0.0,
    val remainingPercent: Double? = null,
    val resetsAt: String? = null,
)

@Serializable
data class PlanUsageModelWindowEntry(
    val label: String = "",
    val usedPercent: Double = 0.0,
    val remainingPercent: Double? = null,
    val resetsAt: String? = null,
)

@Serializable
data class PlanUsageModelEntry(
    val name: String = "",
    val windows: List<PlanUsageModelWindowEntry> = emptyList(),
)

@Serializable
data class PlanUsageProvider(
    val id: String = "",
    val name: String = "",
    val driver: String = "",
    val ok: Boolean = false,
    val error: String? = null,
    val fetchedAt: Double? = null,
    val plan: String? = null,
    val fiveHour: PlanUsageSlot? = null,
    val weekly: PlanUsageSlot? = null,
    val extra: List<PlanUsageExtraLine> = emptyList(),
    val models: List<PlanUsageModelEntry> = emptyList(),
)

@Serializable
data class PlanUsageReport(
    val fetchedAt: Double? = null,
    val grokPending: Boolean = false,
    val providers: List<PlanUsageProvider> = emptyList(),
)

enum class UsageTone {
    PLENTY,
    LOW,
    OUT,
}

data class PlanUsageDisplayWindow(
    val label: String,
    val labelJa: String,
    val usedPercent: Int,
    val remainingPercent: Int,
    val resetsAt: String? = null,
    val tone: UsageTone,
)

private fun buildDisplayWindow(
    label: String,
    labelJa: String,
    rawUsedPercent: Double,
    rawRemainingPercent: Double?,
    resetsAt: String?,
): PlanUsageDisplayWindow {
    // A server can report NaN or +/-Infinity; roundToInt() throws on NaN and
    // rounds unbounded infinities, so non-finite input falls back to a safe
    // baseline instead of crashing the usage view.
    val used = rawUsedPercent.takeIf { it.isFinite() }?.roundToInt()?.coerceIn(0, 100) ?: 0
    val remaining = (rawRemainingPercent?.takeIf { it.isFinite() }?.roundToInt() ?: (100 - used))
        .coerceIn(0, 100)
    val tone = when {
        remaining <= 0 -> UsageTone.OUT
        remaining <= 20 -> UsageTone.LOW
        else -> UsageTone.PLENTY
    }
    return PlanUsageDisplayWindow(
        label = label,
        labelJa = labelJa,
        usedPercent = used,
        remainingPercent = remaining,
        resetsAt = resetsAt,
        tone = tone,
    )
}

fun PlanUsageProvider.displayWindows(): List<PlanUsageDisplayWindow> = buildList {
    val five = fiveHour
    if (five != null && five.available && five.usedPercent != null) {
        add(
            buildDisplayWindow(
                label = "5-hour",
                labelJa = "5時間枠",
                rawUsedPercent = five.usedPercent,
                rawRemainingPercent = five.remainingPercent,
                resetsAt = five.resetsAt,
            ),
        )
    }
    val week = weekly
    if (week != null && week.available && week.usedPercent != null) {
        add(
            buildDisplayWindow(
                label = "Weekly",
                labelJa = "週間枠",
                rawUsedPercent = week.usedPercent,
                rawRemainingPercent = week.remainingPercent,
                resetsAt = week.resetsAt,
            ),
        )
    }
    extra.forEach { line ->
        val label = line.label.trim()
        if (label.isNotEmpty()) {
            add(
                buildDisplayWindow(
                    label = label,
                    labelJa = label,
                    rawUsedPercent = line.usedPercent,
                    rawRemainingPercent = line.remainingPercent,
                    resetsAt = line.resetsAt,
                ),
            )
        }
    }
}

fun PlanUsageReport.forInstance(instanceId: String): PlanUsageProvider? =
    providers.firstOrNull { it.id == instanceId && it.ok }
