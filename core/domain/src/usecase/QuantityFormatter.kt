package com.wojtek.jagiellonskie.domain.usecase

import kotlin.math.abs
import kotlin.math.roundToLong

object QuantityFormatter {
    fun format(amount: Double?, unit: String?): String {
        val formattedAmount = amount?.let(::formatNumber)
        val cleanUnit = unit?.trim()?.takeIf { it.isNotEmpty() }
        return when {
            formattedAmount != null && cleanUnit != null -> "$formattedAmount $cleanUnit"
            formattedAmount != null -> formattedAmount
            cleanUnit != null -> cleanUnit
            else -> ""
        }
    }

    fun formatNumber(value: Double): String {
        val rounded = value.roundToLong()
        if (abs(value - rounded.toDouble()) < 1e-6) {
            return rounded.toString()
        }
        val hundredths = (value * 100.0).roundToLong()
        val whole = hundredths / 100
        val frac = abs(hundredths % 100)
        if (frac == 0L) return whole.toString()
        val fracStr = frac.toString().padStart(2, '0').trimEnd('0')
        val sign = if (value < 0 && whole == 0L) "-" else ""
        return "$sign$whole,$fracStr"
    }

    fun parseAmount(raw: String?): Double? {
        val normalized = raw?.trim()?.replace(',', '.') ?: return null
        if (normalized.isEmpty()) return null
        return normalized.toDoubleOrNull()?.takeIf { it > 0.0 }
    }
}
