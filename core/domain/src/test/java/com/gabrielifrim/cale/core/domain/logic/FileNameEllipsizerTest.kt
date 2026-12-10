package com.gabrielifrim.cale.core.domain.logic

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FileNameEllipsizerTest {

    @Test
    fun `preserve l extension simple sur un nom long`() {
        val res = FileNameEllipsizer.ellipsizePreservingExtension(
            "20261210_184512_Leica_Vibrant_RAW.dng",
            maxChars = 24,
        )
        assertThat(res.length).isAtMost(24)
        assertThat(res).endsWith(".dng")
        assertThat(res).contains("…")
    }

    @Test
    fun `preserve une extension composee tar zst`() {
        val res = FileNameEllipsizer.ellipsizePreservingExtension(
            "sauvegarde-complete-dromos-decembre-2026.tar.zst",
            maxChars = 26,
        )
        assertThat(res.length).isAtMost(26)
        assertThat(res).endsWith(".tar.zst")
        assertThat(res).contains("…")
    }

    @Test
    fun `laisse intact un nom plus court que le budget`() {
        val res = FileNameEllipsizer.ellipsizePreservingExtension("ROADMAP.md", maxChars = 24)
        assertThat(res).isEqualTo("ROADMAP.md")
    }
}
