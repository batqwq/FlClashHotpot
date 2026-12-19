package be.mygod.vpnhotspot.net

import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import be.mygod.librootkotlinx.ParcelableBoolean
import be.mygod.librootkotlinx.RootCommand
import be.mygod.vpnhotspot.App.Companion.app
import be.mygod.vpnhotspot.root.RootManager
import be.mygod.vpnhotspot.root.SettingsGlobalPut
import be.mygod.vpnhotspot.root.TetheringCommands
import be.mygod.vpnhotspot.util.broadcastReceiver
import be.mygod.vpnhotspot.util.ensureReceiverUnregistered
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.parcelize.Parcelize
import timber.log.Timber
import java.io.IOException

internal object MacUsbMode {
    private const val ACTION_USB_STATE = "android.hardware.usb.action.USB_STATE"
    private const val FORCE_USB_FUNCTION = "tether_force_usb_functions"
    private const val OVERRIDE_PENDING = "service.hotspot.macUsbOverridePending"
    private const val PREVIOUS_FUNCTION = "service.hotspot.macUsbPreviousFunction"
    private const val NCM = "1"

    val supported get() = Build.VERSION.SDK_INT >= 34
    val hasOverride get() = app.pref.getBoolean(OVERRIDE_PENDING, false)
    private fun isNcmGadgetActive(intent: Intent?) = intent?.getBooleanExtra("ncm", false) == true
    private val ncmGadgetActive get() = isNcmGadgetActive(
        app.registerReceiver(null, IntentFilter(ACTION_USB_STATE)),
    )
    val ncmGadgetActiveFlow: Flow<Boolean> get() = channelFlow {
        var registered = false
        val receiver = broadcastReceiver { _, intent ->
            trySend(isNcmGadgetActive(intent))
        }
        try {
            val sticky = ContextCompat.registerReceiver(
                app,
                receiver,
                IntentFilter(ACTION_USB_STATE),
                ContextCompat.RECEIVER_EXPORTED,
            )
            registered = true
            trySend(isNcmGadgetActive(sticky))
        } catch (e: SecurityException) {
            Timber.w(e)
            trySend(false)
        }
        awaitClose {
            if (registered) app.ensureReceiverUnregistered(receiver)
        }
    }.distinctUntilChanged().buffer(Channel.UNLIMITED)

    @Volatile
    var active = false
        private set

    fun markActive() {
        active = true
    }

    internal fun shouldPromoteUsbToNcm(overrideActive: Boolean, ncmActive: Boolean) =
        overrideActive && ncmActive

    internal fun shouldRecoverOverride(hasOverride: Boolean, active: Boolean, ncmTetherActive: Boolean) =
        hasOverride && !active && !ncmTetherActive

    fun tetherType(iface: String): TetherType {
        val systemType = TetherType.ofInterface(iface)
        return if (systemType == TetherType.USB && shouldPromoteUsbToNcm(active || hasOverride, ncmGadgetActive)) {
            TetherType.NCM
        } else systemType
    }

    @RequiresApi(30)
    suspend fun start() = withContext(Dispatchers.IO) {
        val previous = Settings.Global.getString(app.contentResolver, FORCE_USB_FUNCTION)
        check(app.pref.edit().putBoolean(OVERRIDE_PENDING, true).putString(PREVIOUS_FUNCTION, previous).commit())
        try {
            if (previous != NCM) writeFunction(NCM)
            val accepted = withTimeoutOrNull(5000) {
                RootManager.use { server ->
                    while (!server.execute(PlatformUsesNcm()).value) delay(200)
                }
                true
            } ?: false
            if (!accepted) throw IOException("Android did not accept the USB NCM compatibility setting")
            RootManager.use { it.execute(TetheringCommands.Start(TetheringManagerCompat.TETHERING_USB, true)) }
            active = true
        } catch (e: Exception) {
            try {
                restore()
            } catch (cleanup: Exception) {
                e.addSuppressed(cleanup)
            }
            throw e
        }
    }

    @RequiresApi(30)
    suspend fun stop() {
        try {
            if (active && Settings.Global.getString(app.contentResolver, FORCE_USB_FUNCTION) == NCM) {
                RootManager.use { it.execute(TetheringCommands.Stop(TetheringManagerCompat.TETHERING_USB)) }
            }
        } finally {
            restore()
        }
    }

    suspend fun restore() = withContext(NonCancellable + Dispatchers.IO) {
        if (!hasOverride) return@withContext
        val previous = app.pref.getString(PREVIOUS_FUNCTION, null)
        if (previous != NCM && Settings.Global.getString(app.contentResolver, FORCE_USB_FUNCTION) == NCM) {
            writeFunction(previous)
            check(Settings.Global.getString(app.contentResolver, FORCE_USB_FUNCTION) == previous) {
                "Could not restore the previous Android USB tethering setting"
            }
        }
        check(app.pref.edit().remove(OVERRIDE_PENDING).remove(PREVIOUS_FUNCTION).commit())
        active = false
    }

    private suspend fun writeFunction(value: String?) {
        RootManager.use { it.execute(SettingsGlobalPut(FORCE_USB_FUNCTION, value)) }
    }

    @Parcelize
    private class PlatformUsesNcm : RootCommand<ParcelableBoolean> {
        override suspend fun execute() = withContext(Dispatchers.IO) {
            val process = ProcessBuilder("/system/bin/dumpsys", "-t", "1", "tethering")
                .redirectErrorStream(true).start()
            try {
                val found = process.inputStream.bufferedReader().useLines { lines ->
                    lines.fold(false) { matched, line -> matched || line.trim() == "mUsbTetheringFunction: NCM" }
                }
                ParcelableBoolean(process.waitFor() == 0 && found)
            } finally {
                process.destroy()
            }
        }
    }
}
