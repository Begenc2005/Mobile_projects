package tm.yakyn.ui

import android.content.Context
import android.text.format.DateFormat
import android.text.format.DateUtils
import java.util.Calendar
import java.util.Date
import java.util.Locale
import tm.yakyn.R
import tm.yakyn.core.MessageKind
import tm.yakyn.core.PeerId
import tm.yakyn.data.CallResult
import tm.yakyn.data.Message

/** A message in a few words, for lists and notifications. */
fun Context.describe(message: Message): String = when {
    message.deleted -> getString(R.string.message_deleted)
    message.kind == MessageKind.Call -> describeCall(message)
    message.text.isNotEmpty() -> message.text
    else -> describe(message.kind, message.fileName)
}

fun Context.describe(kind: MessageKind, fileName: String? = null): String = when (kind) {
    MessageKind.Image -> getString(R.string.photo)
    MessageKind.Video -> getString(R.string.video)
    MessageKind.Voice -> getString(R.string.voice_message)
    MessageKind.File -> fileName?.ifEmpty { null } ?: getString(R.string.file)
    else -> ""
}

fun Context.describeCall(message: Message): String = getString(
    when (message.callResult) {
        CallResult.Missed -> if (message.callVideo) R.string.missed_video_call else R.string.missed_call
        CallResult.Declined -> R.string.call_declined
        CallResult.Unanswered -> R.string.call_unanswered
        CallResult.Busy -> R.string.call_busy
        CallResult.Failed -> R.string.call_failed
        else -> if (message.callVideo) R.string.video_call else R.string.voice_call
    },
)

/** Puts the code of a notice into a sentence, see Messenger.notice. */
fun Context.notice(code: String, me: PeerId, name: (PeerId) -> String): String {
    val (what, by, about) = code.split('|', limit = 3).let { if (it.size == 3) it else return "" }
    val own = by == me
    val who = name(by)
    val names = about.split(',').filter { it.isNotEmpty() }
    fun people() = names.joinToString(", ") { if (it == me) getString(R.string.you_object) else name(it) }
    return when (what) {
        "created" -> if (own) getString(R.string.notice_created_own) else getString(R.string.notice_created, who)
        "added" -> if (own) getString(R.string.notice_added_own, people()) else getString(R.string.notice_added, who, people())
        "removed" -> if (own) getString(R.string.notice_removed_own, people()) else getString(R.string.notice_removed, who, people())
        "renamed" -> if (own) getString(R.string.notice_renamed_own, about) else getString(R.string.notice_renamed, who, about)
        "picture" -> if (own) getString(R.string.notice_picture_own) else getString(R.string.notice_picture, who)
        "left" -> if (own) getString(R.string.notice_left_own) else getString(R.string.notice_left, who)
        else -> ""
    }
}

private fun day(at: Long): Long = Calendar.getInstance().run {
    timeInMillis = at
    set(Calendar.HOUR_OF_DAY, 12)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
    timeInMillis
}

fun sameDay(a: Long, b: Long) = day(a) == day(b)

private fun daysAgo(at: Long) = ((day(System.currentTimeMillis()) - day(at) + DateUtils.HOUR_IN_MILLIS * 2) / DateUtils.DAY_IN_MILLIS).toInt()

fun Context.clock(at: Long): String = DateFormat.getTimeFormat(this).format(Date(at))

private fun pattern(skeleton: String, at: Long): String =
    android.icu.text.DateFormat.getInstanceForSkeleton(skeleton, Locale.getDefault()).format(Date(at))

/** The time of today, a weekday of the last days, or a date. */
fun Context.moment(at: Long): String = when (daysAgo(at)) {
    0 -> clock(at)
    1 -> getString(R.string.yesterday)
    in 2..6 -> pattern("EEE", at)
    else -> pattern(if (daysAgo(at) < 300) "dMMM" else "ddMMyy", at)
}

fun Context.dayName(at: Long): String = when (daysAgo(at)) {
    0 -> getString(R.string.today)
    1 -> getString(R.string.yesterday)
    in 2..6 -> pattern("EEEE", at)
    else -> pattern(if (daysAgo(at) < 300) "dMMMM" else "dMMMMyyyy", at)
}

fun Context.lastSeen(at: Long): String = when {
    at == 0L -> getString(R.string.not_here)
    System.currentTimeMillis() - at < 60_000 -> getString(R.string.seen_just_now)
    daysAgo(at) == 0 -> getString(R.string.seen_at, clock(at))
    daysAgo(at) == 1 -> getString(R.string.seen_yesterday, clock(at))
    else -> getString(R.string.seen_at, pattern("dMMMM", at))
}

fun duration(milliseconds: Long): String {
    val seconds = (milliseconds + 500) / 1000
    return if (seconds >= 3600) {
        String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
    } else {
        String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
    }
}

fun Context.size(bytes: Long): String = android.text.format.Formatter.formatShortFileSize(this, bytes)
