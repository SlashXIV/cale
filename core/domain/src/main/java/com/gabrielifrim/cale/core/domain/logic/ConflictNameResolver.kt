package com.gabrielifrim.cale.core.domain.logic

import java.util.Locale

/**
 * Résout un nom libre lors d'un conflit (« photo (1).dng », « sauvegarde (2).tar.zst »)
 * en préservant toujours les extensions simples et composées.
 */
object ConflictNameResolver {

    private val compoundSuffixes = listOf(
        ".tar.zst",
        ".tar.gz",
        ".tar.xz",
        ".tar.bz2",
        ".tar.lz4",
    )

    fun resolveUniqueName(
        desiredName: String,
        isDirectory: Boolean,
        exists: (String) -> Boolean,
    ): String {
        if (!exists(desiredName)) return desiredName
        val (stem, ext) = splitName(desiredName, isDirectory)
        var counter = 1
        while (counter < 10_000) {
            val candidate = "$stem ($counter)$ext"
            if (!exists(candidate)) return candidate
            counter++
        }
        return "${stem}_${System.currentTimeMillis()}$ext"
    }

    internal fun splitName(name: String, isDirectory: Boolean): Pair<String, String> {
        if (isDirectory) return name to ""
        val lower = name.lowercase(Locale.ROOT)
        for (compound in compoundSuffixes) {
            if (lower.endsWith(compound) && name.length > compound.length + 1) {
                return name.dropLast(compound.length) to name.takeLast(compound.length)
            }
        }
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.lastIndex) return name to ""
        return name.substring(0, dot) to name.substring(dot)
    }
}
