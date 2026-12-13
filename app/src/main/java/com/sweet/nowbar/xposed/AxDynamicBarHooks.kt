package com.sweet.nowbar.xposed

import android.app.Notification
import android.content.Context
import android.service.notification.StatusBarNotification
import android.view.View
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers

/**
 * Hides notifications from user-selected apps ONLY on the closed lock screen
 * so they appear in NowBar without duplicate copies — while keeping the
 * phone's original notifications fully visible when the shade is expanded
 * or the device is unlocked.
 *
 * Also supports optionally hiding SystemUI's native lock icon above the camera
 * button so the camera punch-hole Face ID capsule is the single clean lock indicator.
 */
object AxDynamicBarHooks {

    @Volatile
    var allowedApps: Set<String> = emptySet()

    @Volatile
    var hideLockDuplicates: Boolean = true

    @Volatile
    var hideNativeLockIcon: Boolean = false

    @Volatile
    private var shouldHideOnClosedLockScreen: () -> Boolean = { false }

    fun install(
        classLoader: ClassLoader,
        contextProvider: () -> Context?,
        isClosedLockScreen: () -> Boolean
    ) {
        shouldHideOnClosedLockScreen = isClosedLockScreen
        hookHideLockDuplicates(classLoader)
        hookHideNativeLockIcon(classLoader)
    }

    private fun hookHideLockDuplicates(classLoader: ClassLoader) {
        val entryClass = XposedHelpers.findClassIfExists(
            "com.android.systemui.statusbar.notification.collection.NotificationEntry",
            classLoader
        ) ?: return

        // SafeHook: skips quietly if the class/method is missing, does nothing when the module
        // is switched off (system behavior stays untouched), and logs any error instead of crashing.
        SafeHook.hookMethod(
            classLoader,
            "com.android.systemui.statusbar.notification.interruption.KeyguardNotificationVisibilityProviderImpl",
            "shouldHideNotification",
            entryClass,
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (!hideLockDuplicates) return
                    // Critical fix: NEVER hide original notifications when unlocked or when shade is open
                    if (!shouldHideOnClosedLockScreen()) return
                    val entry = param.args[0] ?: return
                    val sbn = runCatching {
                        XposedHelpers.getObjectField(entry, "mSbn") as? StatusBarNotification
                    }.getOrNull() ?: return
                    // Ongoing calls only: incoming calls carry a full-screen intent and must stay.
                    val ongoingCall = sbn.notification.category == Notification.CATEGORY_CALL &&
                        sbn.notification.fullScreenIntent == null
                    if (ongoingCall || allowedApps.contains(sbn.packageName)) {
                        param.result = true
                    }
                }
            }
        )
        XposedBridge.log("NowBar: shouldHideNotification hook requested via SafeHook (lock-only)")
    }

    private fun hookHideNativeLockIcon(classLoader: ClassLoader) {
        val viewClasses = listOf(
            "com.android.keyguard.LockIconView",
            "com.android.systemui.keyguard.ui.view.LockIconView",
            "com.android.systemui.keyguard.ui.view.DeviceEntryIconView"
        )
        for (clsName in viewClasses) {
            if (XposedHelpers.findClassIfExists(clsName, classLoader) == null) continue
            SafeHook.hookAllMethods(classLoader, clsName, "setVisibility", object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (!hideNativeLockIcon) return
                    param.args[0] = View.GONE
                }
            })
            SafeHook.hookAllMethods(classLoader, clsName, "setAlpha", object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (!hideNativeLockIcon) return
                    param.args[0] = 0f
                }
            })
            XposedBridge.log("NowBar: native lock hide hooks requested via SafeHook for $clsName")
        }
    }
}
