package com.gabrielifrim.cale.core.domain.logic

import java.util.Locale

/**
 * Tronque un nom de fichier long au milieu tout en préservant systématiquement son
 * extension (y compris les extensions composées comme .tar.gz ou .tar.zst).
 * Indispensable à 520 dpi et police 200 %.
 */
object FileNameEllipsizer {

    private val compoundSuffixes = listOf(
        ".tar.zst",
        ".tar.gz",
        ".tar.xz",
        ".tar.bz2",
        ".tar.lz4",
    )

    fun ellipsizePreservingExtension(name: String, maxChars: Int, isDirectory: Boolean = false): String {
        if (maxChars <= 0 || name.length <= maxChars) return name
        if (maxChars <= 3) return name.take(maxChars)

        val suffix = if (isDirectory) "" else extractProtectedSuffix(name)
        val stem = if (suffix.isNotEmpty()) name.dropLast(suffix.length) else name

        // Si l'extension seule est presque aussi longue que le budget, troncature simple au milieu.
        val availableForStem = maxChars - suffix.length - 1
        if (availableForStem < 4) {
            val head = (maxChars - 1) / 2
            val tail = maxChars - 1 - head
            return name.take(head) + "…" + name.takeLast(tail)
        }

        val headLen = ((availableForStem * 0.65).toInt()).coerceAtLeast(2)
        val tailLen = (availableForStem - headLen).coerceAtLeast(1)
        return stem.take(headLen) + "…" + stem.takeLast(tailLen) + suffix
    }

    private fun extractProtectedSuffix(name: String): String {
        val lower = name.lowercase(Locale.ROOT)
        for (compound in compoundSuffixes) {
            if (lower.endsWith(compound) && name.length > compound.length + 1) {
                return name.takeLast(compound.length)
            }
        }
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.lastIndex) return ""
        val extLen = name.length - dot
        return if (extLen <= 8) name.substring(dot) else ""
    }
}
