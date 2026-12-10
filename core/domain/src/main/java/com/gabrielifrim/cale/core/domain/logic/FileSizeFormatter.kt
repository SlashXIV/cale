package com.gabrielifrim.cale.core.domain.logic

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Formate une taille en octets selon la typographie française : virgule décimale
 * et espace insécable avant l'unité (ex. « 184,6\u00A0Go »).
 */
object FileSizeFormatter {

    private const val NBSP = '\u00A0'
    private val units = arrayOf("o", "Ko", "Mo", "Go", "To")
    private val frenchSymbols = DecimalFormatSymbols(Locale.FRENCH)

    fun format(bytes: Long): String {
        if (bytes <= 0L) return "0${NBSP}o"
        if (bytes < 1_000L) return "$bytes${NBSP}o"

        var value = bytes.toDouble()
        var unitIdx = 0
        // Seuils après arrondi : 999 960 o donne « 1,0 Mo », jamais « 1000 Ko ».
        while (value >= 999.5 && unitIdx < units.lastIndex) {
            value /= 1_000.0
            unitIdx++
        }
        val pattern = when {
            value >= 99.95 -> "0"
            else -> "0.0"
        }
        val formatted = DecimalFormat(pattern, frenchSymbols).format(value)
        return "$formatted$NBSP${units[unitIdx]}"
    }
}
