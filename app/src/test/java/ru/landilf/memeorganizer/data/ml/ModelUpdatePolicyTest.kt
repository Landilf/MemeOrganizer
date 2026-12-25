package ru.landilf.memeorganizer.data.ml

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelUpdatePolicyTest {
    private val current = "v1.0.0-mobile"
    private val patch = "v1.0.1-mobile"

    private fun skip(
        now: Long = 150,
        lastCheck: Long? = 100,
        installed: String? = current,
        manual: Boolean = false,
        pending: Boolean = false,
    ) = canSkipModelCheck(manual, installed, pending, lastCheck, now, intervalMillis = 100)

    @Test
    fun automaticCheckResumesExactlyAtIntervalBoundary() {
        assertTrue(skip(now = 199))
        assertFalse(skip(now = 200))
    }

    @Test
    fun manualCheckBypassesInterval() {
        assertFalse(skip(manual = true))
    }

    @Test
    fun missedOfflineCheckIsRetriedWithoutWaiting() {
        assertFalse(skip(pending = true))
    }

    @Test
    fun missingModelOrLastSuccessForcesCheck() {
        assertFalse(skip(installed = null))
        assertFalse(skip(lastCheck = null))
    }

    @Test
    fun movingClockBackwardsDoesNotSuppressChecks() {
        assertFalse(skip(now = 99))
    }

    @Test
    fun dismissedPatchRemainsAvailableManually() {
        assertFalse(shouldOfferModel(patch, current, patch, manual = false))
        assertTrue(shouldOfferModel(patch, current, patch, manual = true))
    }

    @Test
    fun dismissalDoesNotSuppressNextVersion() {
        assertTrue(shouldOfferModel("v1.0.2-mobile", current, patch, manual = false))
    }

    @Test
    fun evenManualUpdateDoesNotOfferDowngradeOrReinstall() {
        assertFalse(shouldOfferModel(current, patch, null, manual = true))
        assertFalse(shouldOfferModel(current, current, null, manual = true))
    }

    @Test
    fun firstInstallCanBeOfferedAutomatically() {
        assertTrue(shouldOfferModel(current, null, null, manual = false))
    }
}
