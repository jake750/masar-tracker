package com.fourat.masar.feature.challenges

import android.content.res.Resources
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** The message sent with a link. A title is typed by anyone ("100%"), so it is never a format itself. */
internal fun shareText(resources: Resources, message: ChallengeEvent.Share): String =
    resources.getString(if (message.invite) R.string.invite_message else R.string.progress_message, message.title, message.link)

/** The Masar link inside a pasted chat message, without the punctuation or invisible marks around it. */
internal fun findLink(text: String): String? = Regex("masar://(challenge|progress)/[A-Za-z0-9_-]+").find(text)?.value

/** Calendar days after today, so "1 day left" means tomorrow is the last one whatever the hour. */
internal fun daysLeft(endMs: Long, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Int {
    fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    return ChronoUnit.DAYS.between(day(nowMs), day(endMs - 1)).toInt()
}
