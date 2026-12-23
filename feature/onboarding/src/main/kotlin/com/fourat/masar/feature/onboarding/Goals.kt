package com.fourat.masar.feature.onboarding

import com.fourat.masar.core.designsystem.format.Formatters
import com.fourat.masar.core.model.UnitSystem
import kotlin.math.abs

/** Miles where roads are signed in miles; kilometres everywhere else. */
internal fun defaultUnits(country: String): UnitSystem = if (country in setOf("US", "GB", "LR", "MM")) UnitSystem.IMPERIAL else UnitSystem.METRIC

internal fun weeklyGoals(units: UnitSystem): List<Double> =
    if (units == UnitSystem.METRIC) listOf(10, 20, 30, 50).map { it * 1000.0 } else listOf(5, 10, 20, 30).map { it * Formatters.METERS_PER_MILE }

/** The goal in the same place of the other unit's list, so switching units keeps a goal selected. */
internal fun matchingGoal(goal: Double, from: UnitSystem, to: UnitSystem): Double =
    weeklyGoals(to)[weeklyGoals(from).indexOfFirst { abs(it - goal) < 1 }.takeIf { it >= 0 } ?: 1]
