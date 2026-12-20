package app.omnisonic.style

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/** T8E1-008: the full-surface grain walk stays bounded on a phone-sized grid. */
class BackdropGrainStrideTest {

    @Test
    fun aPhoneSizedGridIsWalkedInBoundedSteps() {
        val cells = (1080 / 4) * (2400 / 4)
        val stride = grainStride(cells)

        assertThat(stride).isGreaterThan(1)
        assertThat((cells + stride - 1) / stride).isAtMost(20_000)
    }

    @Test
    fun aSmallSurfaceIsWalkedCellByCell() {
        assertThat(grainStride(1_000)).isEqualTo(1)
    }
}
