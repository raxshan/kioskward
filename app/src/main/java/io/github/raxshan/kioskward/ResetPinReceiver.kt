package io.github.raxshan.kioskward

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * The way back in if the PIN is forgotten, from a computer with USB debugging allowed:
 *
 * adb shell am broadcast -a io.github.raxshan.kioskward.RESET_PIN -n io.github.raxshan.kioskward/.ResetPinReceiver
 *
 * The receiver is guarded by the DUMP permission, which adb's shell has and ordinary apps
 * can't get, so nothing on the device itself can call it.
 */
class ResetPinReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        Prefs(context).clearPin()
        context.startActivity(
            Intent(context, KioskActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    companion object {
        const val ACTION = "io.github.raxshan.kioskward.RESET_PIN"
    }
}
