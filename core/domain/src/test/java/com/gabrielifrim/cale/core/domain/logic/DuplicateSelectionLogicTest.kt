package com.gabrielifrim.cale.core.domain.logic

import com.gabrielifrim.cale.core.domain.model.DuplicateGroup
import com.gabrielifrim.cale.core.domain.model.FileKind
import com.gabrielifrim.cale.core.domain.model.FileNode
import com.gabrielifrim.cale.core.domain.model.FsPath
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DuplicateSelectionLogicTest {

    private fun node(path: String, mtime: Long) = FileNode(
        path = FsPath(path),
        name = path.substringAfterLast('/'),
        kind = FileKind.IMAGE,
        isDirectory = false,
        isSymlink = false,
        isHidden = false,
        sizeBytes = 1024L,
        lastModifiedEpochMs = mtime,
    )

    @Test
    fun `conserve toujours au moins un exemplaire par groupe`() {
        val oldest = node("/a/old.jpg", 1000L)
        val mid = node("/b/mid.jpg", 2000L)
        val newest = node("/c/new.jpg", 3000L)
        val groups = listOf(DuplicateGroup("abc", 1024L, listOf(oldest, mid, newest)))

        val keepNewest = DuplicateSelectionLogic.selectRedundant(groups, keepNewest = true)
        assertThat(keepNewest).containsExactly(oldest.path, mid.path)
        assertThat(DuplicateSelectionLogic.canToggleOn(newest.path, keepNewest, groups)).isFalse()

        val keepOldest = DuplicateSelectionLogic.selectRedundant(groups, keepNewest = false)
        assertThat(keepOldest).containsExactly(mid.path, newest.path)
    }
}
