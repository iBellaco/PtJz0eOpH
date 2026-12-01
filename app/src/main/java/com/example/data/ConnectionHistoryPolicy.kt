package com.example.data

import com.google.firebase.Timestamp
import java.util.Date

/** Compact, bounded session history stored with the account for staff support. */
object ConnectionHistoryPolicy {
    const val MAX_ENTRIES = 20

    fun entries(value: Any?): List<Long> = (value as? List<*>)
        .orEmpty()
        .mapNotNull(::millis)
        .filter { it > 0L }
        .distinct()
        .sortedDescending()
        .take(MAX_ENTRIES)

    fun append(value: Any?, atMillis: Long): List<Long> =
        (listOf(atMillis) + entries(value))
            .filter { it > 0L }
            .distinct()
            .sortedDescending()
            .take(MAX_ENTRIES)

    private fun millis(value: Any?): Long? = when (value) {
        is Number -> value.toLong()
        is Timestamp -> value.toDate().time
        is Date -> value.time
        is String -> value.toLongOrNull()
        else -> null
    }
}
