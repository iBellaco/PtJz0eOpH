package com.example

import com.example.data.ConnectionHistoryPolicy
import org.junit.Assert.assertEquals
import org.junit.Test

class ConnectionHistoryPolicyTest {
    @Test fun addsNewestConnectionFirstAndKeepsHistoryBounded() {
        val history = (1L..25L).toList()
        val appended = ConnectionHistoryPolicy.append(history, 30L)

        assertEquals(20, appended.size)
        assertEquals(30L, appended.first())
        assertEquals(7L, appended.last())
    }

    @Test fun normalizesLegacyValuesAndRemovesDuplicates() {
        val values = listOf(20L, "10", 20L, -1L, "bad")
        assertEquals(listOf(20L, 10L), ConnectionHistoryPolicy.entries(values))
    }
}
