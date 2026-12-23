package com.fourat.masar.feature.onboarding

import com.fourat.masar.core.model.UnitSystem
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class GoalsTest {
    @Test fun switchingUnits_keepsAGoalSelected() {
        val km = weeklyGoals(UnitSystem.METRIC)
        val miles = weeklyGoals(UnitSystem.IMPERIAL)
        km.forEachIndexed { i, goal ->
            assertThat(matchingGoal(goal, UnitSystem.METRIC, UnitSystem.IMPERIAL)).isEqualTo(miles[i])
            assertThat(matchingGoal(miles[i], UnitSystem.IMPERIAL, UnitSystem.METRIC)).isEqualTo(goal)
        }
    }

    @Test fun phoneRegion_choosesTheFirstUnit() {
        assertThat(defaultUnits("US")).isEqualTo(UnitSystem.IMPERIAL)
        for (country in listOf("TN", "SA", "FR", "")) assertThat(defaultUnits(country)).isEqualTo(UnitSystem.METRIC)
    }
}
