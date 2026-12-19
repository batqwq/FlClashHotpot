package be.mygod.vpnhotspot.net

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MacUsbModeTest {
    @Test
    fun shouldPromoteUsbToNcmOnlyWhenOverrideAndNcmActive() {
        assertTrue(MacUsbMode.shouldPromoteUsbToNcm(overrideActive = true, ncmActive = true))
        assertFalse(MacUsbMode.shouldPromoteUsbToNcm(overrideActive = true, ncmActive = false))
        assertFalse(MacUsbMode.shouldPromoteUsbToNcm(overrideActive = false, ncmActive = true))
        assertFalse(MacUsbMode.shouldPromoteUsbToNcm(overrideActive = false, ncmActive = false))
    }

    @Test
    fun shouldRecoverOverrideOnlyWhenInactiveAndNotTetheredAsNcm() {
        assertTrue(MacUsbMode.shouldRecoverOverride(hasOverride = true, active = false, ncmTetherActive = false))
        assertFalse(MacUsbMode.shouldRecoverOverride(hasOverride = true, active = false, ncmTetherActive = true))
        assertFalse(MacUsbMode.shouldRecoverOverride(hasOverride = true, active = true, ncmTetherActive = false))
        assertFalse(MacUsbMode.shouldRecoverOverride(hasOverride = false, active = false, ncmTetherActive = false))
    }
}
