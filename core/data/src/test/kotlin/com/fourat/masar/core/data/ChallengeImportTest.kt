package com.fourat.masar.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.fourat.masar.core.data.challenge.ChallengeRepository
import com.fourat.masar.core.data.challenge.ChallengeRepository.Imported
import com.fourat.masar.core.data.db.MasarDatabase
import com.fourat.masar.core.model.Challenge
import com.fourat.masar.core.model.ChallengeMember
import com.fourat.masar.core.model.ChallengeMetric
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Links arrive from anyone: valid ones join, malformed or oversized ones are refused without a crash. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChallengeImportTest {
    private lateinit var db: MasarDatabase
    private lateinit var repo: ChallengeRepository
    private val now = 1_765_000_000_000L

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), MasarDatabase::class.java).allowMainThreadQueries().build()
        repo = ChallengeRepository(db)
    }

    @After fun tearDown() = db.close()

    private fun challenge(members: Int) = Challenge(
        id = "c1", title = "50 km", metric = ChallengeMetric.entries.first(), target = 50_000.0,
        weekStartMs = now, weekEndMs = now + 7 * 86_400_000L, createdBy = "Amira",
        members = (0 until members).map { ChallengeMember("friend$it", it * 100.0, now) },
    )

    @Test fun aFriendsInvite_joinsWithMeAdded() = runBlocking<Unit> {
        val link = repo.inviteLink(challenge(members = 2))
        val result = repo.import(link, me = "Fourat", nowMs = now)
        assertThat(result).isInstanceOf(Imported.Joined::class.java)
        val joined = (result as Imported.Joined).challenge
        assertThat(joined.members.map { it.name }).containsExactly("friend0", "friend1", "Fourat")
        assertThat(joined.members.single { it.isMe }.name).isEqualTo("Fourat")
    }

    @Test fun anInviteWithHundredsOfMembers_isRefused() = runBlocking<Unit> {
        val result = repo.import(repo.inviteLink(challenge(members = ChallengeRepository.MAX_MEMBERS + 1)), "Fourat", now)
        assertThat(result).isEqualTo(Imported.Invalid)
        assertThat(repo.get("c1")).isNull()
    }

    @Test fun progressForAChallengeIDontHave_isReportedNotSaved() = runBlocking<Unit> {
        val card = repo.progressLink(challenge(1), ChallengeMember("friend0", 1234.0, now))
        assertThat(repo.import(card, "Fourat", now)).isEqualTo(Imported.UnknownChallenge)
    }

    @Test fun malformedLinks_areInvalid() = runBlocking<Unit> {
        val bad = listOf(
            "masar://challenge/",
            "masar://challenge/%%%not-base64%%%",
            "masar://challenge/" + ChallengeRepository.pack("{\"id\":"),
            "masar://challenge/" + ChallengeRepository.pack("[1,2,3]"),
            "masar://somethingelse/" + ChallengeRepository.pack("{}"),
            "masar://progress/" + ChallengeRepository.pack("""{"challengeId":"c1","name":"x","value":-5.0,"updatedAtMs":1}"""),
        )
        bad.forEach { assertThat(repo.import(it, "Fourat", now)).isEqualTo(Imported.Invalid) }
    }
}
