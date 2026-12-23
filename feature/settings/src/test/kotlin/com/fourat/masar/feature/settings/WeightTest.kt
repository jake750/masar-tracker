package com.fourat.masar.feature.settings

import com.fourat.masar.core.model.UnitSystem
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class WeightTest {
    @Test fun arabicAndCommaNumbers_areNumbers() {
        assertThat(parseWeight("٧٠٫٥", UnitSystem.METRIC)).isEqualTo(70.5)
        assertThat(parseWeight(" 70,5 ", UnitSystem.METRIC)).isEqualTo(70.5)
    }

    @Test fun pounds_goThereAndBack() {
        val kg = parseWeight("154", UnitSystem.IMPERIAL)!!
        assertThat(kg).isWithin(0.01).of(69.85)
        assertThat(weightText(kg, UnitSystem.IMPERIAL)).isEqualTo("154")
        assertThat(weightText(70.5, UnitSystem.METRIC)).isEqualTo("70.5")
    }

    @Test fun impossibleWeights_areRefused() {
        for (bad in listOf("", "abc", "7", "700", "NaN", "Infinity")) assertThat(parseWeight(bad, UnitSystem.METRIC)).isNull()
    }
}
