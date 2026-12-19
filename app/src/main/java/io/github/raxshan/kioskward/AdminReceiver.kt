package io.github.raxshan.kioskward

import android.app.admin.DeviceAdminReceiver

/**
 * The device admin component. Make it the device owner with:
 * adb shell dpm set-device-owner io.github.raxshan.kioskward/.AdminReceiver
 */
class AdminReceiver : DeviceAdminReceiver()
