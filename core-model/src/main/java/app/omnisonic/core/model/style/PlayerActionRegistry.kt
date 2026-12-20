package app.omnisonic.core.model.style

/** D-89: values accepted by semantic import and available to the player UI. */
object PlayerActionRegistry {
    val SUPPORTED_ACTIONS: Set<PlayerAction> = linkedSetOf(
        PlayerAction.NONE,
        PlayerAction.PLAY_PAUSE,
        PlayerAction.PREVIOUS,
        PlayerAction.NEXT,
        PlayerAction.SHUFFLE,
        PlayerAction.REPEAT,
        PlayerAction.SEEK_BACK_10,
        PlayerAction.SEEK_FORWARD_10,
        PlayerAction.OPEN_QUEUE,
        PlayerAction.OPEN_LYRICS,
        PlayerAction.STOP,
    )

    fun isSupported(action: PlayerAction): Boolean = action in SUPPORTED_ACTIONS
}
