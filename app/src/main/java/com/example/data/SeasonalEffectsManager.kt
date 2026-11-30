package com.example.data

import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import java.util.Calendar

enum class SeasonalEffect { CHRISTMAS, NEW_YEAR }
enum class SeasonalGreeting { CHRISTMAS, NEW_YEAR }

/** A month/day range evaluated in each device's local time zone. */
data class SeasonalDate(val month: Int, val day: Int) : Comparable<SeasonalDate> {
    init {
        require(month in 1..12)
        require(day in 1..daysInMonth(month))
    }

    override fun compareTo(other: SeasonalDate): Int =
        (month * 100 + day).compareTo(other.month * 100 + other.day)

    fun asText(): String = "%02d-%02d".format(java.util.Locale.ROOT, month, day)

    companion object {
        fun parse(value: String): SeasonalDate? {
            val match = Regex("^(\\d{2})-(\\d{2})$").matchEntire(value.trim()) ?: return null
            val month = match.groupValues[1].toIntOrNull() ?: return null
            val day = match.groupValues[2].toIntOrNull() ?: return null
            return runCatching { SeasonalDate(month, day) }.getOrNull()
        }

        fun daysInMonth(month: Int): Int = when (month) {
            2 -> 29
            4, 6, 9, 11 -> 30
            else -> 31
        }
    }
}

/** Device-local wall-clock time for a seasonal start or end. */
data class SeasonalTime(val hour: Int, val minute: Int) : Comparable<SeasonalTime> {
    init {
        require(hour in 0..23)
        require(minute in 0..59)
    }

    override fun compareTo(other: SeasonalTime): Int =
        (hour * 60 + minute).compareTo(other.hour * 60 + other.minute)

    fun asText(): String = "%02d:%02d".format(java.util.Locale.ROOT, hour, minute)

    companion object {
        fun parse(value: String): SeasonalTime? {
            val match = Regex("^(\\d{2}):(\\d{2})$").matchEntire(value.trim()) ?: return null
            val hour = match.groupValues[1].toIntOrNull() ?: return null
            val minute = match.groupValues[2].toIntOrNull() ?: return null
            return runCatching { SeasonalTime(hour, minute) }.getOrNull()
        }
    }
}

/** A recurring calendar instant with no server time zone dependency. */
data class SeasonalMoment(
    val date: SeasonalDate,
    val time: SeasonalTime
) : Comparable<SeasonalMoment> {
    private val order: Int
        get() = (((date.month * 32) + date.day) * 24 + time.hour) * 60 + time.minute

    override fun compareTo(other: SeasonalMoment): Int = order.compareTo(other.order)
}

data class SeasonalEventSettings(
    val enabled: Boolean = false,
    val scheduled: Boolean = true,
    val start: SeasonalDate,
    val end: SeasonalDate,
    val startTime: SeasonalTime = SeasonalTime(0, 0),
    val endTime: SeasonalTime = SeasonalTime(23, 59)
) {
    /**
     * Checks a device-local instant. A range that crosses New Year stays active
     * from its start instant through the first end instant in the next year.
     */
    fun isActiveAt(localMoment: SeasonalMoment): Boolean {
        if (!enabled) return false
        if (!scheduled) return true
        val first = SeasonalMoment(start, startTime)
        val last = SeasonalMoment(end, endTime)
        return if (first <= last) {
            localMoment >= first && localMoment <= last
        } else {
            localMoment >= first || localMoment <= last
        }
    }

    /** Kept for existing callers that only need day-level schedule checks. */
    fun isActiveOn(localDate: SeasonalDate): Boolean {
        if (!enabled) return false
        if (!scheduled) return true
        return if (start <= end) localDate in start..end else localDate >= start || localDate <= end
    }
}

data class SeasonalEffectsConfig(
    val christmas: SeasonalEventSettings = SeasonalEventSettings(
        enabled = true,
        start = SeasonalDate(12, 19),
        end = SeasonalDate(12, 26)
    ),
    val newYear: SeasonalEventSettings = SeasonalEventSettings(
        enabled = true,
        start = SeasonalDate(12, 31),
        end = SeasonalDate(1, 1)
    ),
    val christmasGreeting: SeasonalEventSettings = SeasonalEventSettings(
        enabled = true,
        start = SeasonalDate(12, 25),
        end = SeasonalDate(12, 25)
    ),
    val newYearGreeting: SeasonalEventSettings = SeasonalEventSettings(
        enabled = true,
        start = SeasonalDate(1, 1),
        end = SeasonalDate(1, 1)
    )
) {
    fun activeEffectsAt(localDate: SeasonalDate): Set<SeasonalEffect> = buildSet {
        if (christmas.isActiveOn(localDate)) add(SeasonalEffect.CHRISTMAS)
        if (newYear.isActiveOn(localDate)) add(SeasonalEffect.NEW_YEAR)
    }

    fun activeEffectsAt(localMoment: SeasonalMoment): Set<SeasonalEffect> = buildSet {
        if (christmas.isActiveAt(localMoment)) add(SeasonalEffect.CHRISTMAS)
        if (newYear.isActiveAt(localMoment)) add(SeasonalEffect.NEW_YEAR)
    }

    fun activeGreetingsAt(localDate: SeasonalDate): Set<SeasonalGreeting> = buildSet {
        if (christmasGreeting.isActiveOn(localDate)) add(SeasonalGreeting.CHRISTMAS)
        if (newYearGreeting.isActiveOn(localDate)) add(SeasonalGreeting.NEW_YEAR)
    }

    fun activeGreetingsAt(localMoment: SeasonalMoment): Set<SeasonalGreeting> = buildSet {
        if (christmasGreeting.isActiveAt(localMoment)) add(SeasonalGreeting.CHRISTMAS)
        if (newYearGreeting.isActiveAt(localMoment)) add(SeasonalGreeting.NEW_YEAR)
    }

    fun asFirestoreMap(): Map<String, Any> = mapOf(
        "christmasEnabled" to christmas.enabled,
        "christmasScheduled" to christmas.scheduled,
        "christmasStartMonth" to christmas.start.month,
        "christmasStartDay" to christmas.start.day,
        "christmasStartHour" to christmas.startTime.hour,
        "christmasStartMinute" to christmas.startTime.minute,
        "christmasEndMonth" to christmas.end.month,
        "christmasEndDay" to christmas.end.day,
        "christmasEndHour" to christmas.endTime.hour,
        "christmasEndMinute" to christmas.endTime.minute,
        "newYearEnabled" to newYear.enabled,
        "newYearScheduled" to newYear.scheduled,
        "newYearStartMonth" to newYear.start.month,
        "newYearStartDay" to newYear.start.day,
        "newYearStartHour" to newYear.startTime.hour,
        "newYearStartMinute" to newYear.startTime.minute,
        "newYearEndMonth" to newYear.end.month,
        "newYearEndDay" to newYear.end.day,
        "newYearEndHour" to newYear.endTime.hour,
        "newYearEndMinute" to newYear.endTime.minute,
        "christmasGreetingEnabled" to christmasGreeting.enabled,
        "christmasGreetingScheduled" to christmasGreeting.scheduled,
        "christmasGreetingStartMonth" to christmasGreeting.start.month,
        "christmasGreetingStartDay" to christmasGreeting.start.day,
        "christmasGreetingStartHour" to christmasGreeting.startTime.hour,
        "christmasGreetingStartMinute" to christmasGreeting.startTime.minute,
        "christmasGreetingEndMonth" to christmasGreeting.end.month,
        "christmasGreetingEndDay" to christmasGreeting.end.day,
        "christmasGreetingEndHour" to christmasGreeting.endTime.hour,
        "christmasGreetingEndMinute" to christmasGreeting.endTime.minute,
        "newYearGreetingEnabled" to newYearGreeting.enabled,
        "newYearGreetingScheduled" to newYearGreeting.scheduled,
        "newYearGreetingStartMonth" to newYearGreeting.start.month,
        "newYearGreetingStartDay" to newYearGreeting.start.day,
        "newYearGreetingStartHour" to newYearGreeting.startTime.hour,
        "newYearGreetingStartMinute" to newYearGreeting.startTime.minute,
        "newYearGreetingEndMonth" to newYearGreeting.end.month,
        "newYearGreetingEndDay" to newYearGreeting.end.day,
        "newYearGreetingEndHour" to newYearGreeting.endTime.hour,
        "newYearGreetingEndMinute" to newYearGreeting.endTime.minute
    )

    companion object {
        private fun Map<String, Any?>.bool(name: String, default: Boolean): Boolean =
            this[name] as? Boolean ?: default
        private fun Map<String, Any?>.number(name: String, default: Int): Int =
            (this[name] as? Number)?.toInt() ?: default
        private fun Map<String, Any?>.date(prefix: String, fallback: SeasonalDate): SeasonalDate = runCatching {
            SeasonalDate(number(prefix + "Month", fallback.month), number(prefix + "Day", fallback.day))
        }.getOrDefault(fallback)
        private fun Map<String, Any?>.time(prefix: String, fallback: SeasonalTime): SeasonalTime = runCatching {
            SeasonalTime(number(prefix + "Hour", fallback.hour), number(prefix + "Minute", fallback.minute))
        }.getOrDefault(fallback)
        private fun Map<String, Any?>.hasSettings(prefix: String): Boolean = keys.any { key ->
            key == prefix + "Enabled" || key == prefix + "Scheduled" || key.startsWith(prefix + "Start") || key.startsWith(prefix + "End")
        }
        private fun Map<String, Any?>.settings(prefix: String, fallback: SeasonalEventSettings): SeasonalEventSettings =
            SeasonalEventSettings(
                enabled = bool(prefix + "Enabled", fallback.enabled),
                scheduled = bool(prefix + "Scheduled", fallback.scheduled),
                start = date(prefix + "Start", fallback.start),
                end = date(prefix + "End", fallback.end),
                startTime = time(prefix + "Start", fallback.startTime),
                endTime = time(prefix + "End", fallback.endTime)
            )

        fun fromFirestore(data: Map<String, Any?>?): SeasonalEffectsConfig {
            if (data == null) return SeasonalEffectsConfig()
            val defaults = SeasonalEffectsConfig()
            val christmas = data.settings("christmas", defaults.christmas)
            val newYear = data.settings("newYear", defaults.newYear)
            return SeasonalEffectsConfig(
                christmas = christmas,
                newYear = newYear,
                christmasGreeting = if (data.hasSettings("christmasGreeting")) {
                    data.settings("christmasGreeting", defaults.christmasGreeting)
                } else if (data.hasSettings("christmas")) {
                    // Preserve the behaviour of an existing published schedule
                    // until it is saved once with its new independent greeting.
                    christmas
                } else defaults.christmasGreeting,
                newYearGreeting = if (data.hasSettings("newYearGreeting")) {
                    data.settings("newYearGreeting", defaults.newYearGreeting)
                } else if (data.hasSettings("newYear")) {
                    newYear
                } else defaults.newYearGreeting
            )
        }
    }
}

object SeasonalEffectsManager {
    private const val COLLECTION = "system_config"
    private const val DOCUMENT = "seasonal_effects"

    private val _config = MutableStateFlow(SeasonalEffectsConfig())
    val config: StateFlow<SeasonalEffectsConfig> = _config.asStateFlow()

    @Volatile private var listener: ListenerRegistration? = null

    /** Starts one shared listener so a published schedule reaches every device. */
    fun initialize() {
        if (listener != null) return
        synchronized(this) {
            if (listener != null) return
            listener = runCatching {
                FirebaseFirestore.getInstance().collection(COLLECTION).document(DOCUMENT)
                    .addSnapshotListener { snapshot, error ->
                        if (error == null) _config.value = SeasonalEffectsConfig.fromFirestore(snapshot?.data)
                    }
            }.getOrNull()
        }
    }

    suspend fun save(updated: SeasonalEffectsConfig) {
        FirebaseFirestore.getInstance().collection(COLLECTION).document(DOCUMENT)
            .set(updated.asFirestoreMap() + mapOf("updatedAt" to Timestamp.now()), SetOptions.merge())
            .await()
        _config.value = updated
    }

    fun localDate(calendar: Calendar = Calendar.getInstance()): SeasonalDate = localMoment(calendar).date

    fun localMoment(calendar: Calendar = Calendar.getInstance()): SeasonalMoment = SeasonalMoment(
        date = SeasonalDate(calendar.get(Calendar.MONTH) + 1, calendar.get(Calendar.DAY_OF_MONTH)),
        time = SeasonalTime(calendar.get(Calendar.HOUR_OF_DAY), calendar.get(Calendar.MINUTE))
    )
}
