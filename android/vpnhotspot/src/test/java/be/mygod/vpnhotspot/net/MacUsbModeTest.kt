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
    fun shouldRecoverOverrideOnlyWhenInactiveUntetheredAndModeDisabled() {
        assertTrue(
            MacUsbMode.shouldRecoverOverride(
                hasOverride = true,
                active = false,
                ncmTetherActive = false,
                macWiredMode = false,
            ),
        )
        assertFalse(
            MacUsbMode.shouldRecoverOverride(
                hasOverride = true,
                active = false,
                ncmTetherActive = false,
                macWiredMode = true,
            ),
        )
        assertFalse(
            MacUsbMode.shouldRecoverOverride(
                hasOverride = true,
                active = false,
                ncmTetherActive = true,
                macWiredMode = false,
            ),
        )
        assertFalse(
            MacUsbMode.shouldRecoverOverride(
                hasOverride = true,
                active = true,
                ncmTetherActive = false,
                macWiredMode = false,
            ),
        )
        assertFalse(
            MacUsbMode.shouldRecoverOverride(
                hasOverride = false,
                active = false,
                ncmTetherActive = false,
                macWiredMode = false,
            ),
        )
    }

    @Test
    fun autoStartPolicyReappliesAcrossRepeatedUnplugReplugCycles() {
        val policy = MacUsbAutoStartPolicy(failureCooldownMs = 10_000L)
        val ncmUp = UsbGadgetState(connected = true, configured = true, ncm = true)
        val unpluggedFromNcm = UsbGadgetState(connected = false, configured = false, ncm = true)
        val replugEnumerating = UsbGadgetState(connected = true, configured = false, ncm = false)
        val replugAdbOnly = UsbGadgetState(connected = true, configured = true, ncm = false)
        val unpluggedAdbOnly = UsbGadgetState(connected = false, configured = false, ncm = false)

        assertFalse(policy.shouldStart(true, ncmUp, ncmTetherActive = true, usbTetherActive = false, nowMs = 1_000L))
        assertFalse(policy.shouldStart(true, unpluggedFromNcm, ncmTetherActive = false, usbTetherActive = false, nowMs = 2_000L))
        assertFalse(policy.shouldStart(true, replugEnumerating, ncmTetherActive = false, usbTetherActive = false, nowMs = 4_200L))
        assertTrue(policy.shouldStart(true, replugAdbOnly, ncmTetherActive = false, usbTetherActive = false, nowMs = 4_211L))
        assertFalse(policy.shouldStart(true, replugAdbOnly, ncmTetherActive = false, usbTetherActive = false, nowMs = 4_500L))
        assertFalse(policy.shouldStart(true, ncmUp, ncmTetherActive = false, usbTetherActive = false, nowMs = 4_600L))

        assertFalse(policy.shouldStart(true, unpluggedFromNcm, ncmTetherActive = false, usbTetherActive = false, nowMs = 20_000L))
        assertTrue(policy.shouldStart(true, replugAdbOnly, ncmTetherActive = false, usbTetherActive = false, nowMs = 22_000L))
        assertFalse(policy.shouldStart(true, unpluggedAdbOnly, ncmTetherActive = false, usbTetherActive = false, nowMs = 22_500L))
        assertFalse(policy.shouldStart(true, replugAdbOnly, ncmTetherActive = false, usbTetherActive = false, nowMs = 23_000L))
    }

    @Test
    fun autoStartPolicyPreventsLoopOnFailureAndRetriesAfterCooldownDisconnect() {
        val policy = MacUsbAutoStartPolicy(failureCooldownMs = 10_000L)
        val unplugged = UsbGadgetState(connected = false, configured = false, ncm = false)
        val adbOnly = UsbGadgetState(connected = true, configured = true, ncm = false)

        assertTrue(policy.shouldStart(true, adbOnly, ncmTetherActive = false, usbTetherActive = false, nowMs = 1_000L))
        assertFalse(policy.shouldStart(true, unplugged, ncmTetherActive = false, usbTetherActive = false, nowMs = 1_500L))
        assertFalse(policy.shouldStart(true, adbOnly, ncmTetherActive = false, usbTetherActive = false, nowMs = 2_000L))
        assertFalse(policy.shouldStart(true, adbOnly, ncmTetherActive = false, usbTetherActive = false, nowMs = 20_000L))
        assertFalse(policy.shouldStart(true, unplugged, ncmTetherActive = false, usbTetherActive = false, nowMs = 20_500L))
        assertTrue(policy.shouldStart(true, adbOnly, ncmTetherActive = false, usbTetherActive = false, nowMs = 21_000L))
    }

    @Test
    fun autoStartPolicyRespectsDisabledModeConflictsActiveUsbAndExternalStart() {
        val policy = MacUsbAutoStartPolicy(failureCooldownMs = 10_000L)
        val adbOnly = UsbGadgetState(connected = true, configured = true, ncm = false)
        val mtp = UsbGadgetState(connected = true, configured = true, hasConflictingFunction = true)
        val ncmUp = UsbGadgetState(connected = true, configured = true, ncm = true)

        assertFalse(policy.shouldStart(false, adbOnly, ncmTetherActive = false, usbTetherActive = false, nowMs = 1_000L))
        assertFalse(policy.shouldStart(true, mtp, ncmTetherActive = false, usbTetherActive = false, nowMs = 1_000L))
        assertFalse(policy.shouldStart(true, adbOnly, ncmTetherActive = false, usbTetherActive = true, nowMs = 1_000L))
        assertTrue(policy.shouldStart(true, adbOnly, ncmTetherActive = false, usbTetherActive = false, nowMs = 1_000L))

        policy.reset()
        policy.noteAttempt(2_000L)
        assertFalse(policy.shouldStart(true, adbOnly, ncmTetherActive = false, usbTetherActive = false, nowMs = 2_100L))
        assertFalse(policy.shouldStart(true, ncmUp, ncmTetherActive = false, usbTetherActive = false, nowMs = 2_400L))
        assertTrue(policy.shouldStart(true, adbOnly, ncmTetherActive = false, usbTetherActive = false, nowMs = 3_000L))
    }
}
