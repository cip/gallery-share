package at.cip.galleryshare

import android.content.Context
import at.cip.galleryshare.data.ShareFailure
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** One explanation per cause, shared by setup, photo checks and link creation. */
internal fun ShareFailure.text(): Int = when (this) {
    ShareFailure.SETUP -> R.string.link_setup
    ShareFailure.SIGN_IN -> R.string.failure_sign_in
    ShareFailure.OFFLINE -> R.string.failure_offline
    ShareFailure.CERTIFICATE -> R.string.failure_certificate
    ShareFailure.NOT_NEXTCLOUD -> R.string.failure_not_nextcloud
    ShareFailure.UNAVAILABLE -> R.string.failure_unavailable
    ShareFailure.EMPTY -> R.string.unsupported
    ShareFailure.LIMIT -> R.string.link_limit
    ShareFailure.DENIED -> R.string.failure_denied
    ShareFailure.SOURCE_MISSING -> R.string.failure_source_missing
    ShareFailure.SOURCE_FOLDER -> R.string.failure_source_folder
    ShareFailure.TOO_MANY_MATCHES -> R.string.failure_too_many_matches
    ShareFailure.DESTINATION_MISSING -> R.string.link_destination_missing
    ShareFailure.DESTINATION_FOREIGN -> R.string.failure_destination_foreign
    ShareFailure.NO_SPACE -> R.string.link_no_space
    ShareFailure.SOURCE_CHANGED -> R.string.link_source_changed
    ShareFailure.INCOMPLETE -> R.string.link_incomplete
    ShareFailure.LINK_DENIED -> R.string.link_denied
    ShareFailure.DURATION -> R.string.link_duration
    ShareFailure.NOT_PUBLIC -> R.string.link_not_public
    ShareFailure.NETWORK -> R.string.link_network
    ShareFailure.CANCELLED -> R.string.link_cancelled
}

/** Adds the technical cause where the explanation alone cannot name it. */
internal fun Context.withDetail(message: Int, detail: String): String =
    if (detail.isEmpty()) getString(message) else getString(message) + "\n" + getString(R.string.technical_detail, detail)

internal fun shortDate(day: LocalDate): String = day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))

/** Whether messages mention this app. Chosen in the share sheet and kept. */
internal fun Context.creditEnabled(): Boolean =
    getSharedPreferences("share_options", Context.MODE_PRIVATE).getBoolean("credit", true)
