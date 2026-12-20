package app.omnisonic.style

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/** T8E1-101: only stacks that paint or tint with the cover ask the producer for it. */
class BackdropRequiresArtTest {

    @Test
    fun artFreePresetsDoNotRequireArt() {
        assertThat(DefaultBackdropStacks.SOLID.requiresArt()).isFalse()
        assertThat(DefaultBackdropStacks.CARD.requiresArt()).isFalse()
        assertThat(DefaultBackdropStacks.FULL_BAR.requiresArt()).isFalse()
        assertThat(DefaultBackdropStacks.GRADIENT.requiresArt()).isFalse()
    }

    @Test
    fun artTintedAndArtPresetsRequireArt() {
        assertThat(DefaultBackdropStacks.SUBTLE.requiresArt()).isTrue()
        assertThat(DefaultBackdropStacks.ART_BLURRED.requiresArt()).isTrue()
    }

    @Test
    fun aGradientWithAZeroTintDoesNotRequireArt() {
        val stack = BackdropStack(
            layers = listOf(
                SolidBackdropLayer(),
                GradientBackdropLayer(artTint = 0f),
            ),
        )

        assertThat(stack.requiresArt()).isFalse()
    }
}
