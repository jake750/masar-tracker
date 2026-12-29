package com.fourat.masar.feature.record

import com.fourat.masar.feature.record.location.ProviderChooser
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Field report: no fix for minutes on a weak connection. The GPS chip must be heard when Google's provider is not. */
class ProviderChooserTest {
    private val chooser = ProviderChooser(silenceMs = 6_000)

    @Test fun `GPS alone is enough when the fused provider never answers`() {
        assertThat(chooser.needsGps(0)).isTrue()
        for (t in 1L..30L) assertThat(chooser.offer(fromFused = false, fixMs = t * 1000, accuracy = 8f, nowMs = t * 1000)).isTrue()
        assertThat(chooser.needsGps(30_000)).isTrue()
    }

    @Test fun `a working fused provider is the only one used`() {
        assertThat(chooser.offer(true, 1_000, 8f, 1_000)).isTrue()
        assertThat(chooser.needsGps(1_500)).isFalse()
        assertThat(chooser.offer(false, 1_500, 5f, 1_500)).isFalse()
    }

    @Test fun `GPS takes over when the fused provider falls silent, and hands back`() {
        chooser.offer(true, 1_000, 8f, 1_000)
        assertThat(chooser.needsGps(7_000)).isFalse()
        assertThat(chooser.needsGps(7_001)).isTrue()
        assertThat(chooser.offer(false, 8_000, 8f, 8_000)).isTrue()
        assertThat(chooser.offer(true, 9_000, 8f, 9_000)).isTrue()
        assertThat(chooser.offer(false, 9_500, 8f, 9_500)).isFalse()
    }

    @Test fun `a network position a kilometre wide does not talk over a good GPS fix`() {
        // Nothing better yet: the rough position is still worth showing on the map.
        assertThat(chooser.offer(true, 1_000, 1_500f, 1_000)).isTrue()
        assertThat(chooser.needsGps(1_000)).isTrue()
        assertThat(chooser.offer(false, 2_000, 12f, 2_000)).isTrue()
        assertThat(chooser.offer(true, 3_000, 1_500f, 3_000)).isFalse()
    }

    @Test fun `an old cached fix does not count as a working provider`() {
        chooser.offer(true, fixMs = 1_000, accuracy = 5f, nowMs = 3_600_000)
        assertThat(chooser.needsGps(3_600_000)).isTrue()
    }

    @Test fun `the same moment is never passed on twice`() {
        assertThat(chooser.offer(false, 5_000, 8f, 5_000)).isTrue()
        assertThat(chooser.offer(true, 5_000, 8f, 5_100)).isFalse()
        assertThat(chooser.offer(true, 4_000, 8f, 5_200)).isFalse()
        assertThat(chooser.offer(true, 6_000, 8f, 6_000)).isTrue()
    }
}
