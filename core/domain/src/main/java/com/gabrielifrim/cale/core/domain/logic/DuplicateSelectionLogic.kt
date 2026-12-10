package com.gabrielifrim.cale.core.domain.logic

import com.gabrielifrim.cale.core.domain.model.DuplicateGroup
import com.gabrielifrim.cale.core.domain.model.FsPath

/**
 * Logique pure JVM de sélection sécurisée des doublons exacts :
 * garantit qu'au moins un exemplaire est toujours conservé dans chaque groupe.
 */
object DuplicateSelectionLogic {

    fun selectRedundant(
        groups: List<DuplicateGroup>,
        keepNewest: Boolean,
    ): Set<FsPath> {
        val result = linkedSetOf<FsPath>()
        for (group in groups) {
            if (group.files.size < 2) continue
            val ordered = if (keepNewest) {
                group.files.sortedWith(
                    compareByDescending<com.gabrielifrim.cale.core.domain.model.FileNode> { it.lastModifiedEpochMs }
                        .thenBy { it.path.raw },
                )
            } else {
                group.files.sortedWith(
                    compareBy<com.gabrielifrim.cale.core.domain.model.FileNode> { it.lastModifiedEpochMs }
                        .thenBy { it.path.raw },
                )
            }
            // Conserve le 1er (le plus récent ou le plus ancien) et sélectionne tous les autres.
            ordered.drop(1).forEach { result += it.path }
        }
        return result
    }

    /** Empêche l'utilisateur de cocher tous les fichiers d'un même groupe de doublons. */
    fun canToggleOn(path: FsPath, currentlySelected: Set<FsPath>, groups: List<DuplicateGroup>): Boolean {
        val group = groups.firstOrNull { g -> g.files.any { it.path == path } } ?: return true
        val otherSelected = group.files.count { it.path != path && it.path in currentlySelected }
        return otherSelected < group.files.size - 1
    }
}
