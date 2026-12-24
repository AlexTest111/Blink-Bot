package com.blinkbot.wear.kiosk

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.Build

object KioskController {
    fun adminComponent(context: Context): ComponentName =
        ComponentName(context, BlinkDeviceAdminReceiver::class.java)

    fun isDeviceOwner(context: Context): Boolean {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        return dpm.isDeviceOwnerApp(context.packageName)
    }

    fun enableLockTask(activity: Activity) {
        val dpm = activity.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val admin = adminComponent(activity)
        if (dpm.isDeviceOwnerApp(activity.packageName)) {
            dpm.setLockTaskPackages(admin, arrayOf(activity.packageName))
            if (Build.VERSION.SDK_INT >= 28) {
                dpm.setLockTaskFeatures(admin, DevicePolicyManager.LOCK_TASK_FEATURE_NONE)
            }
        }
        try {
            activity.startLockTask()
        } catch (_: Exception) {
        }
    }

    fun disableLockTask(activity: Activity) {
        try {
            activity.stopLockTask()
        } catch (_: Exception) {
        }
    }
}
