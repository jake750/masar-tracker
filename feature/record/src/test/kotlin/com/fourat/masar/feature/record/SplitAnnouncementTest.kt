package com.fourat.masar.feature.record

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.fourat.masar.core.model.Split
import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.model.UnitSystem
import com.fourat.masar.feature.record.service.splitAnnouncement
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What the voice says at each split: whole words with correct plurals and a unit. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SplitAnnouncementTest {
    private val app: Application = ApplicationProvider.getApplicationContext()

    @Test fun aRunSplit_saysThePaceInWords() {
        val text = splitAnnouncement(app, Split(3, 1000.0, 301_000), Sport.RUN, UnitSystem.METRIC)
        assertThat(text).contains("Kilometre 3")
        assertThat(text).contains("5 minutes")
        assertThat(text).contains("1 second")
        assertThat(text).doesNotContain("1 seconds")
    }

    @Test fun aRideSplit_saysTheUnitOfItsSpeed() {
        assertThat(splitAnnouncement(app, Split(2, 1000.0, 144_000), Sport.RIDE, UnitSystem.METRIC)).contains("25.0 kilometres per hour")
        assertThat(splitAnnouncement(app, Split(2, 1609.344, 240_000), Sport.RIDE, UnitSystem.IMPERIAL)).contains("15.0 miles per hour")
    }

    @Test @Config(sdk = [34], qualifiers = "ar") fun inArabic_theCountedNounFollowsTheNumber() {
        // 5 takes the plural "دقائق"; 11 takes the singular "ثانية".
        val text = splitAnnouncement(app, Split(3, 1000.0, 311_000), Sport.RUN, UnitSystem.METRIC)
        assertThat(text).contains("دقائق")
        assertThat(text).contains("ثانية")
    }
}
