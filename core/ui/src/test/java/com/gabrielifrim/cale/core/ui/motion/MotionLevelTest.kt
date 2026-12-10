package com.gabrielifrim.cale.core.ui.motion

import com.gabrielifrim.cale.core.domain.model.MotionPreference
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MotionLevelTest {

    @Test
    fun `supprimer les animations systeme gagne toujours`() {
        assertThat(CaleMotion.resolveLevel(MotionPreference.EXPRESSIVE, 0f)).isEqualTo(MotionLevel.NONE)
        assertThat(CaleMotion.resolveLevel(MotionPreference.SOBRE, 0f)).isEqualTo(MotionLevel.NONE)
    }

    @Test
    fun `ambiance expressive et sobre se mappent quand les animations sont actives`() {
        assertThat(CaleMotion.resolveLevel(MotionPreference.EXPRESSIVE, 1f)).isEqualTo(MotionLevel.FULL)
        assertThat(CaleMotion.resolveLevel(MotionPreference.SOBRE, 1f)).isEqualTo(MotionLevel.REDUCED)
    }
}
