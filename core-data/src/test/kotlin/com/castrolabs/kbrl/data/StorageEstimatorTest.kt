package com.castrolabs.kbrl.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StorageEstimatorTest {
    @Test
    fun `full log size is reported before enabling it`() {
        val full = StorageEstimator.estimateBytes(StorageMode.FULL, 10_000_000)
        assertEquals(4_096L + 180_000_000L, full)
        assertTrue(StorageEstimator.estimateBytes(StorageMode.SUMMARY, 10_000_000) < 10_000)
        assertTrue(StorageEstimator.estimateBytes(StorageMode.SAMPLED, 10_000_000) < full / 100)
    }
}
