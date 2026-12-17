package com.fourat.masar.feature.challenges

import com.fourat.masar.core.data.challenge.ChallengeRepository
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Challenge links carry their payload in the URL, so packing must round-trip and stay link-safe. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChallengeLinkTest {
    private val payload = """{"id":"c1","title":"Ramadan 50 km","metric":"DISTANCE","target":50000.0,"members":[{"name":"فرات","value":12345.6}]}"""

    @Test fun packUnpack_roundTripsIncludingArabic() {
        assertThat(ChallengeRepository.unpack(ChallengeRepository.pack(payload))).isEqualTo(payload)
    }

    @Test fun packedText_isUrlSafe() {
        assertThat(ChallengeRepository.pack(payload)).matches("[A-Za-z0-9_-]+")
    }

    @Test fun compressionBomb_isRefusedBeforeItInflates() {
        // A few hundred bytes of link that would inflate to 1 MB.
        val bomb = ChallengeRepository.pack("0".repeat(1_000_000))
        assertThat(bomb.length).isLessThan(ChallengeRepository.MAX_PAYLOAD_BYTES)
        assertThat(ChallengeRepository.unpack(bomb)).isNull()
    }

    @Test fun oversizedLink_isRefused() {
        assertThat(ChallengeRepository.unpack("A".repeat(ChallengeRepository.MAX_PAYLOAD_BYTES + 1))).isNull()
    }

    @Test fun garbage_isRejectedNotCrashing() {
        assertThat(ChallengeRepository.unpack("not a link!!")).isNull()
    }
}
