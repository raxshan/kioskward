package io.github.raxshan.kioskward

import android.app.Activity
import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import android.util.Log

/**
 * Device-owner powers, in one place. Without device owner every call here is a no-op and the
 * app falls back to plain screen pinning.
 *
 * On purpose this never blocks USB debugging (adb): a kiosk you can't reach over USB can only
 * be fixed with a factory reset.
 */
object Kiosk {
    private const val TAG = "Kioskward"

    /** Android's own Settings app, let into lock task only while the PIN-protected settings are open. */
    private const val SETTINGS_PACKAGE = "com.android.settings"

    fun admin(context: Context) = ComponentName(context, AdminReceiver::class.java)

    private fun dpm(context: Context) =
        context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager

    fun isDeviceOwner(context: Context) = dpm(context).isDeviceOwnerApp(context.packageName)

    /**
     * Makes the device a kiosk: this app is the only one allowed in lock task, it is the home
     * screen, the lock screen and status bar are off, and the screen stays on while charging.
     * Safe to call again and again.
     */
    fun applyPolicies(context: Context, prefs: Prefs) {
        if (!isDeviceOwner(context)) return
        val dpm = dpm(context)
        val admin = admin(context)
        runCatching {
            dpm.setLockTaskPackages(admin, arrayOf(context.packageName))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                // No Home, Overview, notifications or status bar info while locked.
                dpm.setLockTaskFeatures(admin, DevicePolicyManager.LOCK_TASK_FEATURE_NONE)
            }
            setAsHome(context)
            dpm.setKeyguardDisabled(admin, true)
            dpm.setStatusBarDisabled(admin, true)
            val plugged = if (prefs.keepScreenOn) {
                BatteryManager.BATTERY_PLUGGED_AC or BatteryManager.BATTERY_PLUGGED_USB or
                    BatteryManager.BATTERY_PLUGGED_WIRELESS
            } else 0
            dpm.setGlobalSetting(admin, Settings.Global.STAY_ON_WHILE_PLUGGED_IN, plugged.toString())
        }.onFailure { Log.w(TAG, "Couldn't apply every kiosk policy", it) }
    }

    /** Undoes [applyPolicies] for "Exit kiosk until restart", without giving up device owner. */
    fun releasePolicies(context: Context) {
        if (!isDeviceOwner(context)) return
        val dpm = dpm(context)
        val admin = admin(context)
        runCatching {
            dpm.clearPackagePersistentPreferredActivities(admin, context.packageName)
            dpm.setKeyguardDisabled(admin, false)
            dpm.setStatusBarDisabled(admin, false)
        }.onFailure { Log.w(TAG, "Couldn't release every kiosk policy", it) }
    }

    /** Lets Android's Settings app run inside lock task, for Wi-Fi changes behind the PIN. */
    fun allowSettingsApp(context: Context, allow: Boolean) {
        if (!isDeviceOwner(context)) return
        val packages = if (allow) arrayOf(context.packageName, SETTINGS_PACKAGE) else arrayOf(context.packageName)
        runCatching { dpm(context).setLockTaskPackages(admin(context), packages) }
            .onFailure { Log.w(TAG, "Couldn't change lock task packages", it) }
    }

    /** Gives up device owner so the app can be uninstalled. Can't be undone without adb. */
    fun removeDeviceOwner(context: Context) {
        if (!isDeviceOwner(context)) return
        releasePolicies(context)
        runCatching {
            dpm(context).setGlobalSetting(admin(context), Settings.Global.STAY_ON_WHILE_PLUGGED_IN, "0")
        }
        @Suppress("DEPRECATION")
        dpm(context).clearDeviceOwnerApp(context.packageName)
    }

    private fun setAsHome(context: Context) {
        val filter = IntentFilter(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addCategory(Intent.CATEGORY_DEFAULT)
        }
        dpm(context).addPersistentPreferredActivity(
            admin(context),
            filter,
            ComponentName(context, KioskActivity::class.java),
        )
    }

    fun isInLockTask(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return am.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE
    }

    /** Enters lock task: full lock as device owner, screen pinning (asks the user) otherwise. */
    fun startLockTask(activity: Activity) {
        if (isInLockTask(activity)) return
        runCatching { activity.startLockTask() }
            .onFailure { Log.w(TAG, "Couldn't start lock task", it) }
    }

    fun stopLockTask(activity: Activity) {
        if (!isInLockTask(activity)) return
        runCatching { activity.stopLockTask() }
            .onFailure { Log.w(TAG, "Couldn't stop lock task", it) }
    }
}
