package com.gabrielifrim.cale.core.domain.logic

import com.gabrielifrim.cale.core.domain.model.FsPath
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FsUriSchemeTest {

    @Test
    fun `construit et parse un chemin archive et son parent`() {
        val root = FsUriScheme.buildArchivePath("/storage/emulated/0/Download/pack.7z")
        assertThat(FsUriScheme.isArchivePath(root)).isTrue()
        val parsedRoot = FsUriScheme.parseArchivePath(root)!!
        assertThat(parsedRoot.archiveLocalPath).isEqualTo("/storage/emulated/0/Download/pack.7z")
        assertThat(parsedRoot.internalPath).isEmpty()
        assertThat(FsUriScheme.archiveParent(root)).isEqualTo(FsPath("/storage/emulated/0/Download"))

        val nested = FsUriScheme.buildArchivePath("/storage/emulated/0/Download/pack.7z", "docs/images")
        assertThat(FsUriScheme.archiveParent(nested))
            .isEqualTo(FsUriScheme.buildArchivePath("/storage/emulated/0/Download/pack.7z", "docs"))
    }

    @Test
    fun `un point d'exclamation dans un dossier ne coupe pas le chemin`() {
        val path = FsUriScheme.buildArchivePath("/storage/emulated/0/Wow!/pack.zip", "a!b/c.txt")
        val loc = FsUriScheme.parseArchivePath(path)!!
        assertThat(loc.archiveLocalPath).isEqualTo("/storage/emulated/0/Wow!/pack.zip")
        assertThat(loc.internalPath).isEqualTo("a!b/c.txt")
        assertThat(FsUriScheme.parseArchivePath(FsUriScheme.buildArchivePath("/x/Wow!/pack.zip"))!!.archiveLocalPath)
            .isEqualTo("/x/Wow!/pack.zip")
        assertThat(FsUriScheme.isBrowsableArchiveName("app-debug.apk")).isFalse()
    }

    @Test
    fun `repere les chemins que la corbeille ne peut pas recevoir`() {
        assertThat(FsUriScheme.isTrashBypassPath(FsPath("/storage/emulated/0/Android/data/com.jeu/save"))).isTrue()
        assertThat(FsUriScheme.isTrashBypassPath(FsUriScheme.buildSafPath("content://usb", "doc"))).isTrue()
        assertThat(FsUriScheme.isTrashBypassPath(FsPath("/storage/emulated/0/Android/media/x"))).isFalse()
        assertThat(FsUriScheme.isTrashBypassPath(FsPath("/storage/emulated/0/Download/a.txt"))).isFalse()
    }

    @Test
    fun `reconnait les extensions d'archives et les racines de volumes`() {
        assertThat(FsUriScheme.isBrowsableArchiveName("sauvegarde.tar.gz")).isTrue()
        assertThat(FsUriScheme.isBrowsableArchiveName("pack.7z")).isTrue()
        assertThat(FsUriScheme.isBrowsableArchiveName("album.rar")).isTrue()
        assertThat(FsUriScheme.isBrowsableArchiveName("photo.dng")).isFalse()

        assertThat(FsUriScheme.isStorageVolumeRoot(FsPath("/storage/emulated/0"))).isTrue()
        assertThat(FsUriScheme.isStorageVolumeRoot(FsPath("/storage/1234-ABCD"))).isTrue()
        assertThat(FsUriScheme.isStorageVolumeRoot(FsPath("/storage/1234-ABCD/DCIM"))).isFalse()
    }

    @Test
    fun `formate un chemin archive sans prefixe technique`() {
        val inside = FsUriScheme.buildArchivePath("/storage/emulated/0/Download/pack.zip", "docs/note.txt")
        assertThat(FsUriScheme.displayPath(inside)).isEqualTo("/storage/emulated/0/Download/pack.zip › docs/note.txt")
    }
}
