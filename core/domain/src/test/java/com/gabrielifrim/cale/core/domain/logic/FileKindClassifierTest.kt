package com.gabrielifrim.cale.core.domain.logic

import com.gabrielifrim.cale.core.domain.model.FileKind
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FileKindClassifierTest {

    @Test
    fun `classe les formats modernes hors MimeTypeMap standard`() {
        assertThat(FileKindClassifier.classify("leica_01.DNG", false)).isEqualTo(FileKind.IMAGE)
        assertThat(FileKindClassifier.classify("pack.tar.zst", false)).isEqualTo(FileKind.ARCHIVE)
        assertThat(FileKindClassifier.classify("dromos.apks", false)).isEqualTo(FileKind.APK)
        assertThat(FileKindClassifier.classify("notes.md", false)).isEqualTo(FileKind.DOCUMENT)
        assertThat(FileKindClassifier.classify("Download", true)).isEqualTo(FileKind.FOLDER)
    }
}
