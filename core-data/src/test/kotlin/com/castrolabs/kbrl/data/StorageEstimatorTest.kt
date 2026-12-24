package com.castrolabs.kbrl.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StorageEstimatorTest {
    @Test
    fun `full log size is reported before enabling it`() {
        val full = StorageEstimator.estimateBytes(ExperimentKind.MASS_SPINS, StorageMode.FULL, 10_000_000)
        assertEquals(4_096L + 80_000_000L, full)
        assertTrue(StorageEstimator.estimateBytes(ExperimentKind.MASS_SPINS, StorageMode.SUMMARY, 10_000_000) < 10_000)
        assertTrue(StorageEstimator.estimateBytes(ExperimentKind.MASS_SPINS, StorageMode.SAMPLED, 10_000_000) < full / 100)
        assertEquals(5, StorageEstimator.rows(StorageMode.SAMPLED, 9, 2))
        assertEquals(500, StorageEstimator.defaultSampleEvery(1_000_000))
    }

    @Test
    fun `tags are normalised`() {
        assertEquals(setOf("martingala", "prueba"), ExperimentRecord.parseTags(" martingala, Martingala ;prueba,, "))
    }
}
