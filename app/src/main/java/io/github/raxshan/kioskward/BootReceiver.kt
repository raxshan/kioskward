package io.github.raxshan.kioskward

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * After a restart (or an app update) the kiosk locks itself again. As device owner the app is
 * also the home screen, so Android opens it anyway; this covers devices where it isn't.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = Prefs(context)
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) prefs.pausedUntilReboot = false
        if (!prefs.isConfigured || prefs.pausedUntilReboot) return
        Kiosk.applyPolicies(context, prefs)
        runCatching {
            context.startActivity(
                Intent(context, KioskActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}
