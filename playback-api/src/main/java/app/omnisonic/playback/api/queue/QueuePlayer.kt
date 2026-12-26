package app.omnisonic.playback.api.queue

import kotlinx.coroutines.flow.StateFlow

/**
 * Queue machine. Owns entries + play order + repeat semantics; commands an
 * [app.omnisonic.playback.api.player.OmniPlayer] per current entry. Emissions
 * of queue-structure events (track changed / finished / skipped / scrobble
 * point) belong here; transport events (started/paused/resumed) belong to the
 * controller layer wiring.
 */
interface QueuePlayer {
    val state: StateFlow<QueueState>

    /**
     * Replaces the queue and starts [startEntriesIndex]. With [startShuffled]
     * the queue starts shuffled at the head of a fresh unanchored shuffle
     * order; [startEntriesIndex] is ignored so the first track is not pinned
     * to the first list row.
     */
    fun setQueue(
        entries: List<PlaybackQueueEntry>,
        startEntriesIndex: Int = 0,
        sourceType: String? = null,
        sourceData: String? = null,
        startShuffled: Boolean = false,
    )
    fun append(entries: List<PlaybackQueueEntry>, sourceType: String? = null, sourceData: String? = null)
    fun prependNext(entry: PlaybackQueueEntry)
    fun removeEntry(queueItemId: Long)
    fun moveEntry(queueItemId: Long, toEntriesIndex: Int)

    /**
     * Splices [entry] back into the queue without touching transport: an undo
     * of [removeEntry] must never start, seek or change the current track.
     * [entriesIndex] is the stable-entries slot (clamped to `0..entries.size`),
     * [orderIndex] the effective-order slot used when shuffled (clamped to
     * `0..playOrder.size`); unshuffled the play order rebuilds from entries. A
     * duplicate id is a no-op. With no current entry (the removal emptied the
     * queue) the restored entry becomes the pointer target while playback
     * stays idle.
     */
    fun insertEntry(entry: PlaybackQueueEntry, entriesIndex: Int, orderIndex: Int)
    fun jumpToEntry(orderIndex: Int)
    fun clearQueue(keepCurrent: Boolean)
    fun restack()

    fun skipNext(manual: Boolean)
    fun skipPrevious()

    /**
     * Starts the current queue slot again from its pending resume position.
     * Used when playback is idle (restored queue, queue end, explicit stop)
     * but the pointer still addresses the slot to replay.
     */
    fun replayCurrent()

    /**
     * Tells the queue machine whether transport is paused. While paused, a
     * pending stream start must not begin playback and engine error/finish
     * advances must not start audio. Pausing cancels a pending start and
     * returns true when no stream for the current slot reached the engine, so
     * the controller must replay on resume instead of fading in.
     */
    fun setTransportPaused(paused: Boolean): Boolean = false

    /**
     * D-61: re-requests the current entry's stream at its current position
     * after the effective stream profile changed mid-track (network change or
     * transcode-settings edit). The queue position and the entry are untouched.
     * A no-op when released, idle, not playing, radio, or when the current
     * stream is a direct URI (downloaded file / local content), so offline
     * playback is never restarted.
     */
    fun replanCurrentStream()

    /** Seeks inside the current entry and records the new resume point. */
    fun seekTo(positionMs: Long)

    fun setShuffleEnabled(enabled: Boolean)
    fun reshuffle(seed: Long)
    fun setRepeatMode(mode: RepeatMode)
    fun cycleRepeatMode()
    fun setPlaybackSpeed(scale: Float)
    fun setPlaybackPitch(pitch: Float)

    /** Guarded restore for queue persistence consumers. */
    fun restore(snapshot: QueueState)

    /** Wire-up for engine-observed state moving through the controller. */
    fun onEngineFinishedCurrent()
    fun onEngineError()

    /**
     * The engine advanced to the prepared next entry on its own. The queue
     * machine validates the entry against its expected next, adopts it without
     * resolving or replaying, and prepares the following entry.
     */
    fun onEngineAutoAdvanced(entry: PlaybackQueueEntry)
    fun onPositionTick(positionMs: Long)

    fun release()
}
