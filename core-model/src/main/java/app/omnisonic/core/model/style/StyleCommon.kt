package app.omnisonic.core.model.style

/**
 * A role-based colour with an optional portable hex override
 * (`docs/omnisonic/style/style-schema.md` §1.5). [customHex] is only valid
 * when [role] is [StyleColorRole.CUSTOM].
 */
data class StyleColorChoice(
    val role: StyleColorRole = StyleColorRole.ON_SURFACE,
    val customHex: String? = null,
)

enum class StyleColorRole { ON_SURFACE, ON_SURFACE_VARIANT, PRIMARY, SECONDARY, TERTIARY, ERROR, CUSTOM }

data class StyleInsets(
    val top: Float = 0f,
    val start: Float = 0f,
    val end: Float = 0f,
    val bottom: Float = 0f,
)
