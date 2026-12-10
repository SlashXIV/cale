package com.gabrielifrim.cale.core.domain.logic

import com.gabrielifrim.cale.core.domain.model.FileNode
import com.gabrielifrim.cale.core.domain.model.SortDirection
import com.gabrielifrim.cale.core.domain.model.SortField
import com.gabrielifrim.cale.core.domain.model.SortSpec
import java.text.Normalizer
import java.util.Locale

/**
 * Comparateur naturel de fichiers : place « photo_2.dng » avant « photo_10.dng »,
 * ignore la casse et les accents français dans le tri alphabétique, et maintient un ordre
 * déterministe (tie-breaker sur le chemin).
 */
object NaturalFileComparator {

    fun comparator(spec: SortSpec): Comparator<FileNode> = Comparator { a, b ->
        if (spec.foldersFirst && a.isDirectory != b.isDirectory) {
            return@Comparator if (a.isDirectory) -1 else 1
        }
        val base = when (spec.field) {
            SortField.NAME -> compareNatural(a.name, b.name)
            SortField.DATE -> a.lastModifiedEpochMs.compareTo(b.lastModifiedEpochMs)
            SortField.SIZE -> {
                if (a.isDirectory && b.isDirectory) {
                    (a.childCount ?: 0).compareTo(b.childCount ?: 0)
                } else {
                    a.sizeBytes.compareTo(b.sizeBytes)
                }
            }
            SortField.TYPE -> {
                val byExt = compareNatural(a.extension, b.extension)
                if (byExt != 0) byExt else compareNatural(a.name, b.name)
            }
        }
        val directed = if (spec.direction == SortDirection.ASC) base else -base
        if (directed != 0) directed else compareNatural(a.name, b.name)
    }

    fun compareNatural(left: String, right: String): Int {
        val a = foldFrench(left)
        val b = foldFrench(right)
        var ia = 0
        var ib = 0
        while (ia < a.length && ib < b.length) {
            val ca = a[ia]
            val cb = b[ib]
            if (ca.isDigit() && cb.isDigit()) {
                val startA = ia
                while (ia < a.length && a[ia].isDigit()) ia++
                val startB = ib
                while (ib < b.length && b[ib].isDigit()) ib++
                val cmpNum = compareNumericSlices(a, startA, ia, b, startB, ib)
                if (cmpNum != 0) return cmpNum
            } else {
                if (ca != cb) return ca.compareTo(cb)
                ia++
                ib++
            }
        }
        val lenCmp = (a.length - ia).compareTo(b.length - ib)
        if (lenCmp != 0) return lenCmp
        return left.compareTo(right)
    }

    private fun compareNumericSlices(
        a: String,
        startA: Int,
        endA: Int,
        b: String,
        startB: Int,
        endB: Int,
    ): Int {
        var sa = startA
        while (sa < endA - 1 && a[sa] == '0') sa++
        var sb = startB
        while (sb < endB - 1 && b[sb] == '0') sb++
        val lenA = endA - sa
        val lenB = endB - sb
        if (lenA != lenB) return lenA.compareTo(lenB)
        for (k in 0 until lenA) {
            val diff = a[sa + k].compareTo(b[sb + k])
            if (diff != 0) return diff
        }
        // À valeur égale (ex. « 02 » vs « 2 »), le plus court passe devant.
        return (endA - startA).compareTo(endB - startB)
    }

    private fun foldFrench(input: String): String {
        val normalized = Normalizer.normalize(input, Normalizer.Form.NFD)
        val sb = StringBuilder(normalized.length)
        for (ch in normalized) {
            if (Character.getType(ch) != Character.NON_SPACING_MARK.toInt()) {
                sb.append(ch.lowercaseChar())
            }
        }
        return sb.toString().lowercase(Locale.FRENCH)
    }
}
