package com.fourat.masar.feature.challenges

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UnknownFormatConversionException
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChallengeTextTest {
    private val resources = ApplicationProvider.getApplicationContext<Application>().resources
    private val zone = ZoneId.of("Africa/Tunis")
    private fun ms(date: String) = LocalDateTime.parse(date).atZone(zone).toInstant().toEpochMilli()

    @Test fun titleWithAPercentSign_canBeShared() {
        // What the screen did: the title became part of a format string and crashed the app.
        assertThrows(UnknownFormatConversionException::class.java) {
            resources.getString(R.string.invite_message, "100%", "%s").format("masar://challenge/abc")
        }
        val text = shareText(resources, ChallengeEvent.Share(invite = true, "100%", "masar://challenge/abc"))
        assertThat(text).contains("“100%”")
        assertThat(findLink(text)).isEqualTo("masar://challenge/abc")
    }

    @Test fun link_isFoundWithoutTheTextAroundIt() {
        assertThat(findLink("انضم: masar://progress/H4sI-_a1\u200f. شكرًا")).isEqualTo("masar://progress/H4sI-_a1")
        assertThat(findLink("https://example.com")).isNull()
        assertThat(findLink("masar://record?start=1")).isNull()
    }

    @Test fun daysLeft_countsCalendarDays() {
        val end = ms("2026-12-28T00:00") // the week ends as Monday begins
        assertThat(daysLeft(end, ms("2026-12-27T00:30"), zone)).isEqualTo(0)
        assertThat(daysLeft(end, ms("2026-12-26T23:30"), zone)).isEqualTo(1)
        assertThat(daysLeft(end, ms("2026-12-21T08:00"), zone)).isEqualTo(6)
    }
}
