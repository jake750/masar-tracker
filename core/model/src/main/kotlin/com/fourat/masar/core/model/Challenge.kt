package com.fourat.masar.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class ChallengeMetric { DISTANCE, MOVING_TIME, ELEVATION, ACTIVITIES }

/**
 * A friendly weekly challenge. Masar is local-first: a challenge travels between friends as a
 * compact, unsigned share link (see ChallengeRepository in core:data), and each friend sends back
 * a progress card that is merged into the leaderboard.
 */
@Serializable
data class Challenge(
    val id: String,
    val title: String,
    val metric: ChallengeMetric,
    val target: Double,
    val sport: Sport? = null,
    val weekStartMs: Long,
    val weekEndMs: Long,
    val createdBy: String,
    val members: List<ChallengeMember> = emptyList(),
)

@Serializable
data class ChallengeMember(
    val name: String,
    val value: Double,
    val updatedAtMs: Long,
    val isMe: Boolean = false,
)
