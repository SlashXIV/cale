package com.gabrielifrim.cale.core.domain.logic

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ConflictNameResolverTest {

    @Test
    fun `incremente avant l extension simple`() {
        val taken = setOf("photo.dng", "photo (1).dng")
        val resolved = ConflictNameResolver.resolveUniqueName("photo.dng", isDirectory = false) { it in taken }
        assertThat(resolved).isEqualTo("photo (2).dng")
    }

    @Test
    fun `preserve l extension composee tar zst`() {
        val taken = setOf("backup.tar.zst")
        val resolved = ConflictNameResolver.resolveUniqueName("backup.tar.zst", isDirectory = false) { it in taken }
        assertThat(resolved).isEqualTo("backup (1).tar.zst")
    }

    @Test
    fun `ne decoupe pas un nom de dossier contenant un point`() {
        val taken = setOf("v1.8.0")
        val resolved = ConflictNameResolver.resolveUniqueName("v1.8.0", isDirectory = true) { it in taken }
        assertThat(resolved).isEqualTo("v1.8.0 (1)")
    }
}
