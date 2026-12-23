package com.fourat.masar.core.designsystem

import com.fourat.masar.core.designsystem.format.Formatters
import com.fourat.masar.core.designsystem.format.numerals
import com.fourat.masar.core.designsystem.theme.ArabicMasarType
import com.fourat.masar.core.designsystem.theme.ArabicTypography
import com.google.common.truth.Truth.assertThat
import java.text.Bidi
import org.junit.Test

class ArabicTextTest {
    /** True when the sign and its number form one left-to-right run inside a right-to-left line. */
    private fun signStaysInFront(text: String): Boolean {
        val bidi = Bidi(text, Bidi.DIRECTION_RIGHT_TO_LEFT)
        val sign = text.indexOfFirst { it == '+' || it == '-' }
        return bidi.getLevelAt(sign) == bidi.getLevelAt(sign + 1)
    }

    @Test fun plusSign_staysInFrontOfTheNumber() {
        assertThat(signStaysInFront("+29")).isFalse() // what went wrong
        assertThat(signStaysInFront(Formatters.signed("29"))).isTrue()
        assertThat(signStaysInFront(Formatters.change(0.45) + " عن الأسبوع الماضي")).isTrue()
        assertThat(Formatters.change(-0.256)).endsWith("-26%")
    }

    @Test fun minusSign_staysInFrontOfTheNumber() {
        assertThat(signStaysInFront(Formatters.whole(-3.2) + " م")).isTrue()
        assertThat(Formatters.whole(15.4)).isEqualTo("15")
    }

    @Test fun arabicUnits_useTheAppsArabicFace() {
        val text = numerals("1س 34د")
        assertThat(text.text).isEqualTo("1س 34د")
        assertThat(text.spanStyles.map { text.text.substring(it.start, it.end) }).containsExactly("س", "د").inOrder()
        assertThat(numerals("5:18 /km").spanStyles).isEmpty()
    }

    @Test fun arabicText_isNeverTracked() {
        val t = ArabicTypography
        for (style in listOf(t.displayLarge, t.displayMedium, t.displaySmall, t.headlineLarge, t.headlineMedium, ArabicMasarType.overline)) {
            assertThat(style.letterSpacing.value).isWithin(0f).of(0f)
        }
    }
}
