package com.example.data

private val pendingStatuses = setOf("PENDING", "PROCESSING", "REVIEW")

/** Keep only unresolved server records when reconciling the user's own submission. */
internal fun pendingSponsorIdsFromServer(
    fromCache: Boolean,
    hasError: Boolean,
    ads: List<Pair<String, Map<String, Any>>>,
    commands: List<Pair<String, Map<String, Any>>>
): Set<String> {
    if (fromCache || hasError) return emptySet()
    val ids = mutableSetOf<String>()
    ads.forEach { (id, row) ->
        val status = row["status"]?.toString()?.uppercase().orEmpty()
        val settled = row["isApproved"] == true || status in setOf("REJECTED", "REFUNDED") ||
            (row["refundedAtMillis"] as? Number)?.toLong()?.let { it > 0L } == true
        if (!settled) ids += id
    }
    commands.forEach { (id, row) ->
        val payload = row["payload"] as? Map<*, *>
        if (payload?.get("action") == "SPONSOR" && row["status"] in pendingStatuses) ids += id
    }
    return ids
}

/** A cached snapshot must never make a completed request look pending again. */
internal fun authoritativePendingRequests(
    fromCache: Boolean,
    hasError: Boolean,
    rows: List<Map<String, Any>>
): List<Map<String, Any>> = if (fromCache || hasError) emptyList()
else rows.filter { it["status"] in pendingStatuses }
