package com.fourat.masar.core.model

import kotlinx.serialization.Serializable

/**
 * The kinds of activity Masar records. Each sport carries the tuning the tracking engine needs:
 * plausible speed limits (to reject GPS jumps), auto-pause thresholds and how much the Kalman
 * filter should trust a change of velocity.
 */
@Serializable
enum class Sport(
    /** Fastest believable speed in m/s. Anything faster between two fixes is a GPS jump. */
    val maxPlausibleSpeed: Double,
    /** Below this speed (m/s) for [autoPauseDelayMs] the session auto-pauses. */
    val autoPauseSpeed: Double,
    /** Above this speed (m/s) an auto-paused session resumes (hysteresis). */
    val autoResumeSpeed: Double,
    val autoPauseDelayMs: Long,
    /** Process noise for the Kalman filter, in m/s² — how hard the athlete can accelerate. */
    val accelerationNoise: Double,
    /** Metabolic equivalent used for the calorie estimate. */
    val met: Double,
    /**
     * Minimum spacing (m) between committed track points. GPS noise zig-zags across the true line,
     * and the extra length it adds is roughly σ²/(2·step), so very short steps inflate distance.
     */
    val minStep: Double,
    /** Speed (pace) is the natural way to read this sport. */
    val showsPace: Boolean,
) {
    RUN(maxPlausibleSpeed = 11.0, autoPauseSpeed = 0.7, autoResumeSpeed = 1.3, autoPauseDelayMs = 4_000, accelerationNoise = 0.8, met = 9.8, minStep = 8.0, showsPace = true),
    RIDE(maxPlausibleSpeed = 27.0, autoPauseSpeed = 1.2, autoResumeSpeed = 2.2, autoPauseDelayMs = 4_000, accelerationNoise = 1.5, met = 7.5, minStep = 15.0, showsPace = false),
    WALK(maxPlausibleSpeed = 4.5, autoPauseSpeed = 0.35, autoResumeSpeed = 0.75, autoPauseDelayMs = 6_000, accelerationNoise = 0.5, met = 3.8, minStep = 6.0, showsPace = true),
}
