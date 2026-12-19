package be.mygod.vpnhotspot.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MacUsbModeTest {
    @Test
    fun resolveTetherTypePromotesUsbWhenOverrideAndNcmActive() {
        assertEquals(
            TetherType.NCM,
            MacUsbMode.resolveTetherType(TetherType.USB, overrideActive = true, ncmActive = true),
        )
    }

    @Test
    fun resolveTetherTypeKeepsUsbWhenNcmNotYetActive() {
        assertEquals(
            TetherType.USB,
            MacUsbMode.resolveTetherType(TetherType.USB, overrideActive = true, ncmActive = false),
        )
        assertEquals(
            TetherType.USB,
            MacUsbMode.resolveTetherType(TetherType.USB, overrideActive = false, ncmActive = true),
        )
    }

    @Test
    fun resolveTetherTypeLeavesNonUsbInterfacesUnchanged() {
        assertEquals(
            TetherType.WIFI,
            MacUsbMode.resolveTetherType(TetherType.WIFI, overrideActive = true, ncmActive = true),
        )
        assertEquals(
            TetherType.NCM,
            MacUsbMode.resolveTetherType(TetherType.NCM, overrideActive = false, ncmActive = false),
        )
    }

    @Test
    fun shouldRecoverOverrideOnlyWhenInactiveAndNotTetheredAsNcm() {
        assertTrue(MacUsbMode.shouldRecoverOverride(hasOverride = true, active = false, ncmTetherActive = false))
        assertFalse(MacUsbMode.shouldRecoverOverride(hasOverride = true, active = false, ncmTetherActive = true))
        assertFalse(MacUsbMode.shouldRecoverOverride(hasOverride = true, active = true, ncmTetherActive = false))
        assertFalse(MacUsbMode.shouldRecoverOverride(hasOverride = false, active = false, ncmTetherActive = false))
    }
}
