package com.example.data

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Per-account quota for the two internal evidence channels.
 *
 * The reservation lives in the user's cloud document, so a second phone does
 * not reset the daily allowance.  Missing settings deliberately resolve to one
 * send per local calendar day for every account tier.
 */
object EvidenceSubmissionQuota {
    const val DEFAULT_DAILY_LIMIT = 1
    const val MAX_CONFIGURABLE_DAILY_LIMIT = 10

    enum class Channel(
        internal val limitField: String,
        private val dateField: String,
        private val tokensField: String
    ) {
        COORDINATES(
            limitField = "coordinateEvidenceDailyLimit",
            dateField = "coordinateEvidenceQuotaDate",
            tokensField = "coordinateEvidenceQuotaTokens"
        ),
        DIAGNOSTIC(
            limitField = "diagnosticEvidenceDailyLimit",
            dateField = "diagnosticEvidenceQuotaDate",
            tokensField = "diagnosticEvidenceQuotaTokens"
        );

        internal fun dateField() = dateField
        internal fun tokensField() = tokensField
    }

    data class Usage(val used: Int, val limit: Int) {
        val remaining: Int get() = (limit - used).coerceAtLeast(0)
    }

    data class Reservation internal constructor(
        internal val uid: String,
        internal val channel: Channel,
        internal val day: String,
        internal val token: String,
        val usage: Usage
    )

    fun normalizeLimit(value: Any?): Int = when (value) {
        is Number -> value.toInt()
        is String -> value.toIntOrNull()
        else -> null
    }?.coerceIn(DEFAULT_DAILY_LIMIT, MAX_CONFIGURABLE_DAILY_LIMIT) ?: DEFAULT_DAILY_LIMIT

    /**
     * Reads an account's effective usage for the local calendar day.
     *
     * Keeping this calculation here makes the management surface show exactly
     * the same allowance that [reserve] will enforce for the account.  A
     * counter from a previous day is deliberately displayed as zero.
     */
    fun usage(
        channel: Channel,
        values: Map<String, Any?>,
        day: String = localDay()
    ): Usage {
        val limit = normalizeLimit(values[channel.limitField])
        val tokens = if (values[channel.dateField()] == day) {
            tokenList(values[channel.tokensField()])
        } else {
            emptyList()
        }
        return Usage(used = tokens.size, limit = limit)
    }

    /**
     * Produces a replacement counter for an administrator adjustment.
     *
     * These opaque tokens reserve the selected number of sends for today in
     * the same format as a real submission.  Setting the count to zero frees
     * today's allowance; increasing the daily limit can grant more sends.
     */
    fun managedUsagePayload(
        channel: Channel,
        used: Int,
        day: String = localDay()
    ): Map<String, Any> {
        val normalizedUsed = used.coerceIn(0, MAX_CONFIGURABLE_DAILY_LIMIT)
        val tokens = List(normalizedUsed) {
            "managed-${channel.name.lowercase(Locale.ROOT)}-${UUID.randomUUID()}"
        }
        return mapOf(
            channel.dateField() to day,
            channel.tokensField() to tokens
        )
    }

    /** Atomically reserves one slot for the signed-in account, or returns null at its limit. */
    suspend fun reserve(channel: Channel): Reservation? {
        val account = FirebaseAuth.getInstance().currentUser
            ?: throw IllegalStateException("Inicia sesión para enviar evidencia")
        val uid = account.uid
        val day = localDay()
        val token = UUID.randomUUID().toString()
        val reference = FirebaseFirestore.getInstance().collection("users").document(uid)
        return FirebaseFirestore.getInstance().runTransaction { transaction ->
            val snapshot = transaction.get(reference)
            val values = snapshot.data.orEmpty()
            val current = usage(channel, values, day)
            val limit = current.limit
            val tokens = if (snapshot.getString(channel.dateField()) == day) {
                tokenList(snapshot.get(channel.tokensField()))
            } else {
                emptyList()
            }
            if (tokens.size >= limit) {
                null
            } else {
                val next = (tokens + token).distinct().take(MAX_CONFIGURABLE_DAILY_LIMIT)
                transaction.set(reference, mapOf(
                    channel.dateField() to day,
                    channel.tokensField() to next
                ), SetOptions.merge())
                Reservation(uid, channel, day, token, Usage(next.size, limit))
            }
        }.await()
    }

    /** Releases only this request's reservation when the report could not be sent. */
    suspend fun rollback(reservation: Reservation) {
        val reference = FirebaseFirestore.getInstance().collection("users").document(reservation.uid)
        FirebaseFirestore.getInstance().runTransaction { transaction ->
            val snapshot = transaction.get(reference)
            if (snapshot.getString(reservation.channel.dateField()) == reservation.day) {
                val tokens = tokenList(snapshot.get(reservation.channel.tokensField()))
                if (reservation.token in tokens) {
                    transaction.set(reference, mapOf(
                        reservation.channel.tokensField() to tokens.filterNot { it == reservation.token }
                    ), SetOptions.merge())
                }
            }
        }.await()
    }

    private fun tokenList(value: Any?): List<String> = (value as? List<*>)
        .orEmpty()
        .mapNotNull { it as? String }
        .distinct()
        .take(MAX_CONFIGURABLE_DAILY_LIMIT)

    private fun localDay(): String = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())
}
