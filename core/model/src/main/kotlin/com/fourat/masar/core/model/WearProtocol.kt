package com.fourat.masar.core.model

import kotlinx.serialization.Serializable

/** Paths and payloads shared by the phone and the Wear OS app over the Data Layer. */
object WearProtocol {
    /** Phone → watch: DataItem with the latest live session (urgent, replaces the previous one). */
    const val PATH_LIVE = "/masar/live"

    /** Watch → phone: MessageClient command (start, pause, resume, finish). */
    const val PATH_COMMAND = "/masar/command"

    /** Watch → phone: batched heart-rate samples measured on the wrist. */
    const val PATH_HEART_RATE = "/masar/heart-rate"

    /** Watch → phone: a full workout recorded on the watch alone, sent as a ChannelClient stream. */
    const val PATH_WATCH_WORKOUT = "/masar/watch-workout"

    /** Capability the phone app advertises so the watch can find it. */
    const val CAPABILITY_PHONE = "masar_phone"

    /** Declared by the watch app; the phone only pushes fast updates while one is reachable. */
    const val CAPABILITY_WATCH = "masar_watch"
    const val KEY_PAYLOAD = "payload"
}

@Serializable
sealed interface WearCommand {
    @Serializable data class Start(val sport: Sport) : WearCommand

    @Serializable data object Pause : WearCommand

    @Serializable data object Resume : WearCommand

    @Serializable data object Finish : WearCommand
}

@Serializable
data class HeartRateBatch(val samples: List<HeartRateSample>)
