package com.fourat.masar.core.data.challenge

import android.util.Base64
import androidx.room.withTransaction
import com.fourat.masar.core.data.db.ChallengeEntity
import com.fourat.masar.core.data.db.MasarDatabase
import com.fourat.masar.core.data.repo.Weeks
import com.fourat.masar.core.model.Challenge
import com.fourat.masar.core.model.ChallengeMember
import com.fourat.masar.core.model.ChallengeMetric
import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.model.Workout
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Local-first weekly challenges between friends, with no account and no server.
 *
 * A challenge travels as a link (masar://challenge/<code>); a friend who opens it joins, and each
 * person sends their progress back as another link (masar://progress/<code>). Links are gzip'd
 * JSON in URL-safe Base64, small enough for any chat app. A server can replace the links later
 * without touching the screens: only this repository knows how challenges travel.
 */
@Singleton
class ChallengeRepository @Inject constructor(private val db: MasarDatabase) {
    private val dao = db.challenges()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun observe(): Flow<List<Challenge>> = dao.observeAll().map { l -> l.mapNotNull { decode(it.json) } }.flowOn(Dispatchers.Default)

    suspend fun get(id: String): Challenge? = dao.get(id)?.let { decode(it.json) }

    suspend fun create(title: String, metric: ChallengeMetric, target: Double, sport: Sport?, me: String, nowMs: Long): Challenge {
        val week = Weeks.weekRangeMs(nowMs)
        val c = Challenge(
            id = UUID.randomUUID().toString().take(8),
            title = title.trim().ifEmpty { "Weekly challenge" }.take(40),
            metric = metric, target = target, sport = sport,
            weekStartMs = week.first, weekEndMs = week.last + 1,
            createdBy = me,
            members = listOf(ChallengeMember(me, 0.0, nowMs, isMe = true)),
        )
        save(c)
        return c
    }

    suspend fun save(c: Challenge) = dao.upsert(ChallengeEntity(c.id, json.encodeToString(Challenge.serializer(), c), c.weekEndMs))

    suspend fun delete(id: String) = dao.delete(id)

    fun myValue(c: Challenge, workouts: List<Workout>): Double {
        val inWeek = workouts.filter { it.startTimeMs in c.weekStartMs until c.weekEndMs && (c.sport == null || it.sport == c.sport) }
        return when (c.metric) {
            ChallengeMetric.DISTANCE -> inWeek.sumOf { it.distanceMeters }
            ChallengeMetric.MOVING_TIME -> inWeek.sumOf { it.movingTimeMs }.toDouble()
            ChallengeMetric.ELEVATION -> inWeek.sumOf { it.elevationGain }
            ChallengeMetric.ACTIVITIES -> inWeek.size.toDouble()
        }
    }

    /** Stores my own value on the challenge as it is now, whatever arrived since [c] was read. */
    suspend fun updateMine(c: Challenge, value: Double, me: String, nowMs: Long): Challenge = db.withTransaction {
        val latest = get(c.id) ?: c
        val updated = latest.copy(members = latest.members.filterNot { it.isMe } + ChallengeMember(me, value, nowMs, isMe = true))
        save(updated)
        updated
    }

    // ---- Share links ----

    @Serializable
    data class ProgressCard(val challengeId: String, val name: String, val value: Double, val updatedAtMs: Long)

    fun inviteLink(c: Challenge): String {
        // Invites carry everyone's latest numbers but no "me" flags.
        val clean = c.copy(members = c.members.map { it.copy(isMe = false) })
        return "masar://challenge/" + pack(json.encodeToString(Challenge.serializer(), clean))
    }

    fun progressLink(c: Challenge, me: ChallengeMember): String =
        "masar://progress/" + pack(json.encodeToString(ProgressCard.serializer(), ProgressCard(c.id, me.name, me.value, me.updatedAtMs)))

    sealed interface Imported {
        data class Joined(val challenge: Challenge) : Imported
        data class Progress(val challenge: Challenge, val from: String) : Imported
        data object UnknownChallenge : Imported
        data object Invalid : Imported
    }

    /** Opens a masar:// link: joins a challenge or merges a friend's progress (newest value wins). */
    suspend fun import(link: String, me: String, nowMs: Long): Imported {
        val path = link.removePrefix("masar://")
        val kind = path.substringBefore('/')
        val payload = unpack(path.substringAfter('/', "")) ?: return Imported.Invalid
        // Two links opened in a row must not overwrite each other: read, merge and save as one step.
        return when (kind) {
            "challenge" -> {
                val incoming = runCatching { json.decodeFromString(Challenge.serializer(), payload) }.getOrNull()?.takeIf(::makesSense) ?: return Imported.Invalid
                db.withTransaction { join(incoming, me, nowMs) }
            }
            "progress" -> {
                val card = runCatching { json.decodeFromString(ProgressCard.serializer(), payload) }.getOrNull() ?: return Imported.Invalid
                val member = ChallengeMember(card.name, card.value, card.updatedAtMs.coerceAtMost(nowMs)).takeIf(::makesSense) ?: return Imported.Invalid
                db.withTransaction { addProgress(card.challengeId, member, me) }
            }
            else -> Imported.Invalid
        }
    }

    private suspend fun join(incoming: Challenge, me: String, nowMs: Long): Imported {
        val existing = get(incoming.id)
        // A friend's clock may run ahead: "newest wins" would then freeze their number for good.
        val friends = incoming.members.filter { it.name != me && makesSense(it) }.map { it.copy(updatedAtMs = it.updatedAtMs.coerceAtMost(nowMs)) }
        val merged = merge(existing?.members.orEmpty(), friends).filterNot { it.isMe }
        if (merged.size >= MAX_MEMBERS) return Imported.Invalid
        val mine = existing?.members?.firstOrNull { it.isMe } ?: ChallengeMember(me, 0.0, nowMs, isMe = true)
        val c = (existing ?: incoming).copy(members = merged + mine)
        save(c)
        return Imported.Joined(c)
    }

    private suspend fun addProgress(challengeId: String, member: ChallengeMember, me: String): Imported {
        val c = get(challengeId) ?: return Imported.UnknownChallenge
        if (member.name == me) return Imported.Progress(c, member.name)
        val merged = merge(c.members, listOf(member))
        if (merged.size > MAX_MEMBERS) return Imported.Invalid
        val updated = c.copy(members = merged)
        save(updated)
        return Imported.Progress(updated, member.name)
    }

    /** A link is typed by anyone: a goal of zero or a week that ends before it starts cannot be shown. */
    private fun makesSense(c: Challenge) = c.id.isNotBlank() && c.id.length <= 64 && c.title.length <= 80 && c.target.isFinite() && c.target > 0 &&
        c.weekEndMs > c.weekStartMs && c.weekEndMs - c.weekStartMs <= MAX_LENGTH_MS && c.members.size <= MAX_MEMBERS

    private fun makesSense(m: ChallengeMember) = m.name.isNotBlank() && m.name.length <= 40 && m.value.isFinite() && m.value >= 0

    private fun merge(a: List<ChallengeMember>, b: List<ChallengeMember>): List<ChallengeMember> =
        (a + b).groupBy { it.name }.map { (_, list) -> list.maxBy { it.updatedAtMs }.let { m -> m.copy(isMe = list.any { it.isMe }) } }

    private fun decode(s: String): Challenge? = runCatching { json.decodeFromString(Challenge.serializer(), s) }.getOrNull()

    companion object {
        fun pack(s: String): String {
            val bytes = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(s.toByteArray()) } }.toByteArray()
            return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        }

        /** Largest decompressed payload accepted from a link: a real one is well under 2 KB. */
        const val MAX_PAYLOAD_BYTES = 64 * 1024
        const val MAX_MEMBERS = 50

        /** Challenges last a week; a month leaves room for other lengths later. */
        private const val MAX_LENGTH_MS = 31L * 86_400_000L

        /**
         * Decodes a link payload. Links come from anyone, so the input is capped before and after
         * decompression: a small "zip bomb" link cannot inflate into memory.
         */
        fun unpack(s: String): String? = runCatching {
            if (s.length > MAX_PAYLOAD_BYTES) return null
            val bytes = Base64.decode(s, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            GZIPInputStream(ByteArrayInputStream(bytes)).use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(4096)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > MAX_PAYLOAD_BYTES) return null
                }
                out.toByteArray().decodeToString()
            }
        }.getOrNull()
    }
}
