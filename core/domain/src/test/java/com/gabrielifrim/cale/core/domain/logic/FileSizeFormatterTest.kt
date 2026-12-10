package com.gabrielifrim.cale.core.domain.logic

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FileSizeFormatterTest {

    @Test
    fun `formate en francais avec virgule decimale et espace insecable`() {
        assertThat(FileSizeFormatter.format(0L)).isEqualTo("0\u00A0o")
        assertThat(FileSizeFormatter.format(512L)).isEqualTo("512\u00A0o")
        assertThat(FileSizeFormatter.format(14_200L)).isEqualTo("14,2\u00A0Ko")
        assertThat(FileSizeFormatter.format(48_400_000L)).isEqualTo("48,4\u00A0Mo")
        assertThat(FileSizeFormatter.format(184_600_000_000L)).isEqualTo("185\u00A0Go")
        assertThat(FileSizeFormatter.format(12_600_000_000L)).isEqualTo("12,6\u00A0Go")
    }
}
