package com.fourat.masar.core.tracking

import com.fourat.masar.core.model.Sport
import kotlin.math.roundToInt

object Calories {
    /** MET-based estimate: kcal = MET × kg × hours, nudged by speed for runs and rides. */
    fun estimate(sport: Sport, movingMs: Long, distanceMeters: Double, weightKg: Double = 70.0): Int {
        val hours = movingMs / 3_600_000.0
        if (hours <= 0) return 0
        val kmh = distanceMeters / 1000.0 / hours
        val met = when (sport) {
            Sport.RUN -> (kmh * 1.0).coerceIn(6.0, 16.0)
            Sport.RIDE -> (kmh / 2.5).coerceIn(4.0, 14.0)
            Sport.WALK -> (kmh * 0.75).coerceIn(2.5, 5.5)
        }
        return (met * weightKg * hours).roundToInt()
    }
}
