package com.gabrielifrim.cale.core.domain.logic

import com.gabrielifrim.cale.core.domain.model.FileKind
import com.gabrielifrim.cale.core.domain.model.FileNode
import com.gabrielifrim.cale.core.domain.model.FsPath
import com.gabrielifrim.cale.core.domain.model.SortDirection
import com.gabrielifrim.cale.core.domain.model.SortField
import com.gabrielifrim.cale.core.domain.model.SortSpec
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class NaturalFileComparatorTest {

    private fun node(
        name: String,
        isDir: Boolean = false,
        size: Long = 0L,
        mtime: Long = 0L,
    ) = FileNode(
        path = FsPath("/storage/emulated/0/$name"),
        name = name,
        kind = FileKindClassifier.classify(name, isDir),
        isDirectory = isDir,
        isSymlink = false,
        isHidden = name.startsWith("."),
        sizeBytes = size,
        lastModifiedEpochMs = mtime,
        extension = if (isDir) "" else FileKindClassifier.extractExtension(name),
    )

    @Test
    fun `tri naturel place 2 avant 10 et respecte les accents francais`() {
        val input = listOf(
            node("photo_10.dng"),
            node("photo_2.dng"),
            node("Été_2026.jpg"),
            node("ete_2025.jpg"),
            node("photo_1.dng"),
        )
        val sorted = input.sortedWith(NaturalFileComparator.comparator(SortSpec(SortField.NAME, SortDirection.ASC)))
        assertThat(sorted.map { it.name }).containsExactly(
            "ete_2025.jpg",
            "Été_2026.jpg",
            "photo_1.dng",
            "photo_2.dng",
            "photo_10.dng",
        ).inOrder()
    }

    @Test
    fun `dossiers en premier reste actif meme en tri decroissant`() {
        val input = listOf(
            node("z_fichier.txt", size = 500L),
            node("a_dossier", isDir = true),
            node("b_dossier", isDir = true),
        )
        val sorted = input.sortedWith(
            NaturalFileComparator.comparator(SortSpec(SortField.NAME, SortDirection.DESC, foldersFirst = true)),
        )
        assertThat(sorted.map { it.name }).containsExactly("b_dossier", "a_dossier", "z_fichier.txt").inOrder()
    }

    @Test
    fun `tri par date decroissante place le plus recent en tete`() {
        val input = listOf(
            node("ancien.zip", mtime = 1_000L),
            node("recent.zip", mtime = 9_000L),
            node("moyen.zip", mtime = 5_000L),
        )
        val sorted = input.sortedWith(NaturalFileComparator.comparator(SortSpec(SortField.DATE, SortDirection.DESC)))
        assertThat(sorted.map { it.name }).containsExactly("recent.zip", "moyen.zip", "ancien.zip").inOrder()
    }
}
