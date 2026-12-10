package com.gabrielifrim.cale.core.domain.logic

import com.gabrielifrim.cale.core.domain.model.FsPath
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class StorageTreeBuilderTest {

    @Test
    fun `agrege les tailles et trie par poids decroissant`() {
        val tree = StorageTreeBuilder.build(
            rootPath = FsPath("/storage/emulated/0"),
            rootName = "Interne",
            entries = listOf(
                StorageTreeBuilder.ScannedEntry("DCIM/img1.jpg", 500),
                StorageTreeBuilder.ScannedEntry("DCIM/img2.jpg", 700),
                StorageTreeBuilder.ScannedEntry("Download/video.mp4", 4000),
                StorageTreeBuilder.ScannedEntry("notes.txt", 100),
            ),
        )
        assertThat(tree.totalBytes).isEqualTo(5300)
        assertThat(tree.fileCount).isEqualTo(4)
        assertThat(tree.children.map { it.name }).containsExactly("Download", "DCIM", "notes.txt").inOrder()
        assertThat(tree.children[1].totalBytes).isEqualTo(1200)
        assertThat(tree.children[1].fileCount).isEqualTo(2)
    }
}
