package com.gabrielifrim.cale.core.domain.logic

import com.gabrielifrim.cale.core.domain.model.BatchCaseMode
import com.gabrielifrim.cale.core.domain.model.BatchRenameSpec
import com.gabrielifrim.cale.core.domain.model.FileKind
import com.gabrielifrim.cale.core.domain.model.FileNode
import com.gabrielifrim.cale.core.domain.model.FsPath
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BatchRenameEngineTest {

    private fun node(name: String, isDir: Boolean = false) = FileNode(
        path = FsPath("/tmp/$name"),
        name = name,
        kind = if (isDir) FileKind.FOLDER else FileKind.DOCUMENT,
        isDirectory = isDir,
        isSymlink = false,
        isHidden = false,
        sizeBytes = 10L,
        lastModifiedEpochMs = 0L,
    )

    @Test
    fun `applique prefixe numerotation et casse en preservant l'extension composee`() {
        val nodes = listOf(node("rapport alpha.tar.gz"), node("rapport beta.txt"))
        val plan = BatchRenameEngine.preview(
            selectedNodes = nodes,
            existingNamesInFolder = setOf("rapport alpha.tar.gz", "rapport beta.txt"),
            spec = BatchRenameSpec(
                search = "rapport ",
                replace = "",
                prefix = "2026_",
                addNumbering = true,
                startNumber = 1,
                numberPadding = 2,
                caseMode = BatchCaseMode.LOWER,
            ),
        )
        assertThat(plan.hasErrors).isFalse()
        assertThat(plan.items.map { it.newName }).containsExactly("2026_alpha_01.tar.gz", "2026_beta_02.txt").inOrder()
    }

    @Test
    fun `detecte collision interne et externe ainsi que regex invalide`() {
        val nodes = listOf(node("a.txt"), node("b.txt"))
        val dup = BatchRenameEngine.preview(
            selectedNodes = nodes,
            existingNamesInFolder = setOf("a.txt", "b.txt", "cible.txt"),
            spec = BatchRenameSpec(search = "[ab]", replace = "cible", useRegex = true),
        )
        assertThat(dup.hasErrors).isTrue()
        assertThat(dup.items.all { it.hasCollision }).isTrue()

        val badRegex = BatchRenameEngine.preview(
            selectedNodes = nodes,
            existingNamesInFolder = setOf("a.txt", "b.txt"),
            spec = BatchRenameSpec(search = "[unclosed", useRegex = true),
        )
        assertThat(badRegex.regexInvalid).isTrue()
        assertThat(badRegex.hasErrors).isTrue()
    }
}
