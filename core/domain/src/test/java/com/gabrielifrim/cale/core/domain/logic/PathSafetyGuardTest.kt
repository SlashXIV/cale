package com.gabrielifrim.cale.core.domain.logic

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PathSafetyGuardTest {

    @Test
    fun `detecte la copie d un dossier dans lui meme ou un sous dossier`() {
        assertThat(PathSafetyGuard.isSelfOrDescendant("/sdcard/Download", "/sdcard/Download")).isTrue()
        assertThat(PathSafetyGuard.isSelfOrDescendant("/sdcard/Download", "/sdcard/Download/sub")).isTrue()
        assertThat(PathSafetyGuard.isSelfOrDescendant("/sdcard/Download", "/sdcard/Download2")).isFalse()
    }

    @Test
    fun `bloque zip slip hors du dossier cible`() {
        assertThat(PathSafetyGuard.isSafeExtractedPath("/sdcard/Download/out", "/sdcard/Download/out/a.txt")).isTrue()
        assertThat(PathSafetyGuard.isSafeExtractedPath("/sdcard/Download/out", "/sdcard/Download/out2/a.txt")).isFalse()
        assertThat(PathSafetyGuard.isSafeExtractedPath("/sdcard/Download/out", "/sdcard/evil.txt")).isFalse()
    }

    @Test
    fun `valide les noms de fichiers interdits`() {
        assertThat(PathSafetyGuard.isValidEntryName("notes.md")).isTrue()
        assertThat(PathSafetyGuard.isValidEntryName("")).isFalse()
        assertThat(PathSafetyGuard.isValidEntryName("..")).isFalse()
        assertThat(PathSafetyGuard.isValidEntryName("a/b")).isFalse()
    }

    @Test
    fun `extraction intelligente evite la double imbrication`() {
        assertThat(PathSafetyGuard.shouldWrapExtractionInSubfolder(listOf("pack/a.txt", "pack/b.txt"))).isFalse()
        assertThat(PathSafetyGuard.shouldWrapExtractionInSubfolder(listOf("a.txt", "b.txt"))).isTrue()
        assertThat(PathSafetyGuard.shouldWrapExtractionInSubfolder(listOf("seul.txt"))).isTrue()
    }
}
