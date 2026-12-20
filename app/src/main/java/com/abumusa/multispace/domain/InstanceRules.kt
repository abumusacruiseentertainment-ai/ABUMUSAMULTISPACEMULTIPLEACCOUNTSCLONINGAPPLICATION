package com.abumusa.multispace.domain

import java.util.Locale

/** Admin-configurable cloning limits (persisted in the policy table). */
data class LimitConfig(
    val maxInstancesPerApp: Int = 4,
    val globalMaxInstances: Int = 20
)

sealed interface LimitCheck {
    data object Allowed : LimitCheck
    data object CloningDisabled : LimitCheck
    data class PerAppLimitReached(val max: Int) : LimitCheck
    data class GlobalLimitReached(val max: Int) : LimitCheck
}

/**
 * Pure account / naming / limit rules. Kept free of Android types so it is unit-testable on the JVM.
 */
object InstanceRules {

    const val MAX_NAME_LENGTH = 40
    const val MAX_ACCOUNT_LABEL_LENGTH = 40
    const val MAX_PIN_ATTEMPTS = 5

    fun checkLimits(
        cloningEnabled: Boolean,
        existingForApp: Int,
        totalInstances: Int,
        config: LimitConfig
    ): LimitCheck = when {
        !cloningEnabled -> LimitCheck.CloningDisabled
        existingForApp >= config.maxInstancesPerApp -> LimitCheck.PerAppLimitReached(config.maxInstancesPerApp)
        totalInstances >= config.globalMaxInstances -> LimitCheck.GlobalLimitReached(config.globalMaxInstances)
        else -> LimitCheck.Allowed
    }

    /**
     * Builds the next unused label such as "WhatsApp Account 3".
     * Uses the lowest free index above the highest existing one so deleted accounts are not silently recycled.
     */
    fun nextAccountLabel(appLabel: String, existingLabels: List<String>): String {
        val base = appLabel.trim().ifEmpty { "App" }
        val used = existingLabels.map { it.trim().lowercase(Locale.ROOT) }.toSet()
        var index = existingLabels.size + 1
        while (true) {
            val candidate = "$base Account $index"
            if (candidate.lowercase(Locale.ROOT) !in used) return candidate
            index++
        }
    }

    fun sanitizeName(input: String, maxLength: Int = MAX_NAME_LENGTH): String {
        val collapsed = input.trim().replace(Regex("\\s+"), " ")
        return if (collapsed.length <= maxLength) collapsed else collapsed.take(maxLength).trim()
    }

    fun isValidInstanceName(name: String): Boolean {
        val trimmed = name.trim()
        return trimmed.isNotEmpty() && trimmed.length <= MAX_NAME_LENGTH
    }

    /**
     * Multi-token, case-insensitive search across the given fields. An empty query matches everything.
     */
    fun matchesQuery(query: String, vararg fields: String?): Boolean {
        val tokens = query.trim().lowercase(Locale.ROOT).split(" ").filter { it.isNotBlank() }
        if (tokens.isEmpty()) return true
        val haystack = fields.filterNotNull().joinToString(" ").lowercase(Locale.ROOT)
        return tokens.all { haystack.contains(it) }
    }

    fun formatBytes(bytes: Long?): String {
        if (bytes == null || bytes < 0) return "Not available"
        if (bytes < 1024) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var value = bytes.toDouble() / 1024.0
        var unitIndex = 0
        while (value >= 1024.0 && unitIndex < units.lastIndex) {
            value /= 1024.0
            unitIndex++
        }
        return if (value >= 100) {
            String.format(Locale.US, "%.0f %s", value, units[unitIndex])
        } else {
            String.format(Locale.US, "%.1f %s", value, units[unitIndex])
        }
    }

    /** Deterministic accent palette so cloned cards stay visually distinguishable. */
    private val ACCENTS = longArrayOf(
        0xFF22D3EE, 0xFF6366F1, 0xFFF59E0B, 0xFF10B981,
        0xFFEC4899, 0xFF8B5CF6, 0xFFEF4444, 0xFF14B8A6
    )

    fun accentForIndex(index: Int): Long {
        val safe = if (index < 0) 0 else index
        return ACCENTS[safe % ACCENTS.size]
    }

    fun normalizedAccent(value: Long): Long {
        if (value == 0L) return ACCENTS[0]
        return ACCENTS.firstOrNull { it == value } ?: ACCENTS[0]
    }

    fun remainingAttempts(attempts: Int): Int = (MAX_PIN_ATTEMPTS - attempts).coerceAtLeast(0)

    fun isLockedOut(attempts: Int): Boolean = attempts >= MAX_PIN_ATTEMPTS
}
