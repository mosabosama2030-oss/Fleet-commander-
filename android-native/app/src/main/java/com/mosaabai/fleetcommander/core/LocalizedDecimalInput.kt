package com.mosaabai.fleetcommander.core

/**
 * Parses driver-entered decimal values without silently treating a thousands separator
 * as a decimal separator. Supports Arabic-Indic digits and Arabic decimal/group markers.
 */
object LocalizedDecimalInput {
    fun parse(raw: String): Double? {
        if (raw.isBlank()) return null
        val normalized = buildString(raw.length) {
            raw.trim().forEach { char ->
                when (char) {
                    in '٠'..'٩' -> append('0' + (char - '٠'))
                    in '۰'..'۹' -> append('0' + (char - '۰'))
                    '٫' -> append('.')
                    '٬' -> append(',')
                    ' ', '\u00A0' -> Unit
                    else -> append(char)
                }
            }
        }
        if (normalized.isBlank()) return null

        val dots = normalized.count { it == '.' }
        val commas = normalized.count { it == ',' }
        val canonical = when {
            dots > 1 -> return null
            dots == 1 && commas > 0 -> {
                val integerPart = normalized.substringBefore('.')
                val fractionPart = normalized.substringAfter('.')
                if (!fractionPart.all(Char::isDigit) || fractionPart.isEmpty()) return null
                if (!isGroupedInteger(integerPart)) return null
                integerPart.replace(",", "") + "." + fractionPart
            }
            commas == 1 -> {
                val left = normalized.substringBefore(',')
                val right = normalized.substringAfter(',')
                if (left.isEmpty() || right.isEmpty() || !left.removePrefix("+").removePrefix("-").all(Char::isDigit) || !right.all(Char::isDigit)) {
                    return null
                }
                when {
                    right.length in 1..2 -> "$left.$right"
                    right.length == 3 && left.removePrefix("+").removePrefix("-").length in 1..3 -> left + right
                    else -> return null
                }
            }
            commas > 1 -> {
                if (!isGroupedInteger(normalized)) return null
                normalized.replace(",", "")
            }
            else -> normalized
        }

        return canonical.toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    private fun isGroupedInteger(value: String): Boolean {
        val unsigned = value.removePrefix("+").removePrefix("-")
        val groups = unsigned.split(',')
        return groups.isNotEmpty() &&
            groups.first().length in 1..3 &&
            groups.first().all(Char::isDigit) &&
            groups.drop(1).all { group -> group.length == 3 && group.all(Char::isDigit) }
    }
}
