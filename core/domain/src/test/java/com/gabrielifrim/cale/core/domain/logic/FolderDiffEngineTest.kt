package com.gabrielifrim.cale.core.domain.logic

import com.gabrielifrim.cale.core.domain.model.FileKind
import com.gabrielifrim.cale.core.domain.model.FileNode
import com.gabrielifrim.cale.core.domain.model.FolderDiffStatus
import com.gabrielifrim.cale.core.domain.model.FsPath
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FolderDiffEngineTest {

    private fun file(name: String, size: Long, mtime: Long, isDir: Boolean = false) = FileNode(
        path = FsPath("/tmp/$name"),
        name = name,
        kind = if (isDir) FileKind.FOLDER else FileKind.DOCUMENT,
        isDirectory = isDir,
        isSymlink = false,
        isHidden = false,
        sizeBytes = size,
        lastModifiedEpochMs = mtime,
    )

    @Test
    fun `classe correctement gauche droite different et identique avec tolerance 2s`() {
        val left = listOf(
            file("identique.txt", 100, 10_000L),
            file("modifie.txt", 120, 10_000L),
            file("gauche.txt", 50, 10_000L),
        )
        val right = listOf(
            file("identique.txt", 100, 11_500L),
            file("modifie.txt", 140, 10_000L),
            file("droite.txt", 80, 10_000L),
        )
        val diff = FolderDiffEngine.compare(left, right)
        assertThat(diff.onlyLeftCount).isEqualTo(1)
        assertThat(diff.onlyRightCount).isEqualTo(1)
        assertThat(diff.differentCount).isEqualTo(1)
        assertThat(diff.identicalCount).isEqualTo(1)
        // Les différences apparaissent avant l'identique.
        assertThat(diff.entries.last().name).isEqualTo("identique.txt")
        assertThat(diff.entries.last().status).isEqualTo(FolderDiffStatus.IDENTICAL)
    }
}
