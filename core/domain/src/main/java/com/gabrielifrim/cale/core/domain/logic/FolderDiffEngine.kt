package com.gabrielifrim.cale.core.domain.logic

import com.gabrielifrim.cale.core.domain.model.FileNode
import com.gabrielifrim.cale.core.domain.model.FolderDiffEntry
import com.gabrielifrim.cale.core.domain.model.FolderDiffStatus
import com.gabrielifrim.cale.core.domain.model.FolderDiffSummary
import kotlin.math.abs

/**
 * Comparateur pur JVM de deux dossiers (gauche ↔ droite) :
 * - classe chaque nom en ONLY_LEFT, ONLY_RIGHT, DIFFERENT ou IDENTICAL ;
 * - tolère 2 s d'écart d'horodatage (FAT32 / MTP) pour les fichiers de même taille ;
 * - place les différences avant les éléments identiques.
 */
object FolderDiffEngine {

    private const val MTIME_TOLERANCE_MS = 2_000L

    fun compare(leftNodes: List<FileNode>, rightNodes: List<FileNode>): FolderDiffSummary {
        val leftByName = leftNodes.associateBy { it.name }
        val rightByName = rightNodes.associateBy { it.name }
        val allNames = (leftByName.keys + rightByName.keys).sortedWith(NaturalFileComparator::compareNatural)

        var onlyLeft = 0
        var onlyRight = 0
        var different = 0
        var identical = 0

        val entries = allNames.map { name ->
            val l = leftByName[name]
            val r = rightByName[name]
            val status = when {
                l != null && r == null -> {
                    onlyLeft++
                    FolderDiffStatus.ONLY_LEFT
                }
                l == null && r != null -> {
                    onlyRight++
                    FolderDiffStatus.ONLY_RIGHT
                }
                l != null && r != null -> {
                    val isSame = if (l.isDirectory && r.isDirectory) {
                        true
                    } else if (l.isDirectory != r.isDirectory) {
                        false
                    } else {
                        l.sizeBytes == r.sizeBytes && abs(l.lastModifiedEpochMs - r.lastModifiedEpochMs) <= MTIME_TOLERANCE_MS
                    }
                    if (isSame) {
                        identical++
                        FolderDiffStatus.IDENTICAL
                    } else {
                        different++
                        FolderDiffStatus.DIFFERENT
                    }
                }
                else -> FolderDiffStatus.IDENTICAL
            }
            FolderDiffEntry(
                name = name,
                isDirectory = (l?.isDirectory == true) || (r?.isDirectory == true),
                leftNode = l,
                rightNode = r,
                status = status,
            )
        }.sortedWith(
            compareBy<FolderDiffEntry> { if (it.status == FolderDiffStatus.IDENTICAL) 1 else 0 }
                .thenBy { if (it.isDirectory) 0 else 1 }
                .thenComparator { a, b -> NaturalFileComparator.compareNatural(a.name, b.name) },
        )

        return FolderDiffSummary(
            entries = entries,
            onlyLeftCount = onlyLeft,
            onlyRightCount = onlyRight,
            differentCount = different,
            identicalCount = identical,
        )
    }
}
