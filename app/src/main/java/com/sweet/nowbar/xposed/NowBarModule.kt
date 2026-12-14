package com.sweet.nowbar.xposed

import android.app.ActivityManager
import android.app.ActivityOptions
import android.app.KeyguardManager
import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.hardware.camera2.CameraManager
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import com.sweet.nowbar.model.NowBarActions
import com.sweet.nowbar.model.NowBarCard
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import kotlin.math.abs

class NowBarModule : IXposedHookLoadPackage {

    companion object {
        @Volatile
        private var sModuleEnabled = true

        @JvmStatic
        fun isModuleEnabledStatic(): Boolean = sModuleEnabled
    }

    private var pillView: NowBarPillView? = null
    private var windowManager: WindowManager? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var cameraLockOverlay: android.widget.FrameLayout? = null
    private var cameraLockIcon: AppleFaceIdView? = null
    private var cameraStatusLabel: android.widget.TextView? = null
    private var cameraLockParams: WindowManager.LayoutParams? = null
    private var wasPrivacyLockedForCam = false
    private var lockIconMode = 0
    private var faceIdSizeDp = 24
    private var faceIdOffsetY = 38
    private var faceIdShowLabel = true
    private var faceHooksMatched = 0
    private val matchedHookTags = LinkedHashSet<String>()
    private var isBiometricScanning = false
    private var isShowingBiometricResult = false
    private var lastBiometricFailMs = 0L
    private var lastBiometricSuccessMs = 0L
    // Several SystemUI events report the same success (PromptViewModel, AuthContainerView, KeyguardUpdateMonitor): show it once per window
    private val faceSuccessDedupMs = 3000L
    private var isBiometricDialogVisible = false
    private var biometricDialogFailed = false
    private var canSkipBouncer = false
    private var keyguardStateControllerRef: Any? = null
    private var collapseDelaySec = 4
    private var eventHideSec = 4
    private var faceIdHideDs = 12 // deciseconds: 12 = 1.2s
    private var hideFaceText = false
    private var faceIdHaptics = true
    private var useMonetAccent = false
    private var syncRomPrivacy = true
    private var isPowerSave = false
    private var lastFaceEvent = "none"
    private var miniSizeMode = 1
    private var smartPrivacyEnabled = false
    private var isKeyguardShowing = false
    private var isDozing = false
    private var dozeAmount = 0f
    private var statusBarState = 0
    private var isKeyguardOccluded = false
    private var isBouncerShowing = false
    // Face ID capsule at the camera stays visible on the PIN screen (set to true to hide it there)
    private val faceIdHidesOnPin = false
    private val bouncerHidesFaceId: Boolean get() = isBouncerShowing && faceIdHidesOnPin
    private var isShadeExpanded = false
    private var isQsExpanded = false
    private var isShadeWinExpanded = false
    private var shadeHooksMatched = 0
    private var temporarilyHidden = false
    private var smartPeekUntilMs = 0L
    private var isCardExpanded = false
    private var isReplyFocusActive = false
    private var wasImeVisible = false
    private var hideLockContent = true
    private var statusBarPill = true
    private var aodPeek = false
    private var homeOffsetX = 0
    private var homeOffsetY = 0
    private var edgeRounding = 100
    private var maxWidthPct = 100
    private var maxTextLines = 3
    private var showAsNotch = false
    private var quickAnim = false
    private var springBouncePct = 55
    private var animSpeedPct = 100
    private var glowBorder = true
    private var autoColor = true
    private var autoExpand = false
    private var hideInFg = false
private var hideInDnd = false
    private var hideInLandscape = true
    private var alwaysShowPill = false
    private var invertTapActions = false
    private var collapseOnOutside = true
    private var sysChargingEvents = true
    private var splitPillEnabled = true
    private var pillHaptics = true
    private var lockPositionDrag = false
    private var hideOnShade = true
    private var systemEvents = true
    private var showCameraEvent = true
    private var sysBtEvents = true
    private var sysRingerEvents = true
    private var sysBatEvents = true
    private var systemEventSec = 3
    private var lastRingerEventMs = 0L
    private var hideLockApps: Set<String> = emptySet()
    private var lastRingerMode = -1
    private var lastUserActivityMs = 0L
    private var lastLpGravity = -1
    private var lastLpX = Int.MIN_VALUE
    private var lastLpY = Int.MIN_VALUE
    private var lastLpFlags = Int.MIN_VALUE
    private var lastLpCutoutMode = Int.MIN_VALUE
    private var wasChargingPlugged = false
    private var chargingOnAod = true
    private var hideRomChargingAod = true
    private var lastIndLog = ""
    private var lastChargingSig = ""
    private var lastChargingAodSig = ""
    private var lastIsAodScreen = false
    private var chargingFullDone = false
    private val chargingFullDismissRunnable = Runnable {
        chargingFullDone = true
        pillView?.removeCard("charging")
        updateVisibility()
    }
    private var lastAodChargeUpdateMs = 0L
    private var moduleEnabled: Boolean
        get() = sModuleEnabled
        set(value) { sModuleEnabled = value }
    private var showOnHome = true
    private var pillScaleCached = 1.0f
    private var pillThemeCached = 0
    private var expandStyle = 0
    private var smartProfile = 0 // 0=normal, 1=gaming(hide), 2=night(dim), 3=work(banner+silent)
    private val catKeys = arrayOf("calls", "media", "timer", "charging", "live", "maps", "download")
    private val catEnabledMap = mutableMapOf<String, Boolean>()
    private val catPlaceMap = mutableMapOf<String, Int>()
    private var testChargingActive = false
    private val testChargingDismissRunnable = Runnable {
        if (!testChargingActive) return@Runnable
        testChargingActive = false
        val v = pillView ?: return@Runnable
        if (!wasChargingPlugged) {
            v.removeCard("charging")
        } else {
            lastChargingSig = ""
        }
        updateVisibility()
    }
    private var showCustomOverlay = true
    private var lockX = 0
    private var lockY = 180
    private var homeX = 0
    private var homeY = 12
    private var homeTop = true
    private var systemContext: Context? = null
    private var lastError: String = "none"
    private var lastShouldShow: Boolean = false
    private var lastHideReason: String = "none"
    private val mainHandler by lazy(LazyThreadSafetyMode.NONE) { Handler(Looper.getMainLooper()) }
    private val smartPeekClearRunnable = Runnable { updateVisibility() }
    private val lockPrivacyPollRunnable = object : Runnable {
        override fun run() {
            val ctx = systemContext ?: return
            val view = pillView ?: return
            if (isKeyguardShowing && isDisplayInteractiveAndOn(ctx)) {
                val km = ctx.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                val kscCanDismiss = keyguardStateControllerRef?.let { ref ->
                    runCatching { XposedHelpers.callMethod(ref, "canDismissLockScreen") as? Boolean }.getOrNull()
                } ?: false
                if (kscCanDismiss && !canSkipBouncer) {
                    canSkipBouncer = true
                    onFaceUnlockResult(success = true)
                }
                val locked = (km?.isDeviceLocked ?: false) && !canSkipBouncer
                view.setPrivacyLocked(hideLockContent && locked)
                if (locked) {
                    mainHandler.postDelayed(this, if (isPowerSave) 500L else 160L)
                }
            }
        }
    }

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName == "com.sweet.nowbar") {
            runCatching {
                XposedHelpers.findAndHookMethod(
                    "com.sweet.nowbar.ui.MainActivity",
                    lpparam.classLoader,
                    "isModuleActive",
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            param.result = true
                        }
                    }
                )
            }
            return
        }
        if (lpparam.packageName != "com.android.systemui" || lpparam.processName != "com.android.systemui") return
        XposedBridge.log("NowBar: Loaded inside com.android.systemui")

        AxDynamicBarHooks.install(
            lpparam.classLoader,
            { systemContext },
            { isKeyguardShowing && !isShadeExpanded && statusBarState != 2 }
        )
        hookSystemUIStart(lpparam.classLoader)
        hookKeyguardState(lpparam.classLoader)
    }

    private fun loadPersistedModuleEnabled(ctx: Context) {
        try {
            moduleEnabled = ctx.getSharedPreferences("nowbar_pos", Context.MODE_PRIVATE)
                .getBoolean("module_enabled", true)
        } catch (t: Throwable) {
            XposedBridge.log("NowBar: could not read module_enabled, keeping default: ${t.message}")
        }
    }

    private fun hookSystemUIStart(classLoader: ClassLoader) {
        val candidates = listOf(
            "com.android.systemui.SystemUIApplication",
            "com.android.systemui.statusbar.phone.CentralSurfacesImpl"
        )
        for (className in candidates) {
            try {
                val clazz = XposedHelpers.findClassIfExists(className, classLoader) ?: continue
                val methodName = if (className.endsWith("SystemUIApplication")) "onCreate" else "start"
                XposedHelpers.findAndHookMethod(clazz, methodName, object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val ctx = when (val obj = param.thisObject) {
                            is Context -> obj
                            else -> runCatching {
                                XposedHelpers.getObjectField(obj, "mContext") as? Context
                            }.getOrNull()
                        } ?: return
                        loadPersistedModuleEnabled(ctx)
                        Handler(Looper.getMainLooper()).post {
                            attachOverlay(ctx.applicationContext)
                        }
                    }
                })
                XposedBridge.log("NowBar: Hooked $className.$methodName")
                break
            } catch (t: Throwable) {
                XposedBridge.log("NowBar: Failed hook $className: ${t.message}")
            }
        }
    }

    private fun hookKeyguardState(classLoader: ClassLoader) {
        try {
            val sbscName = "com.android.systemui.statusbar.StatusBarStateControllerImpl"
            if (XposedHelpers.findClassIfExists(sbscName, classLoader) != null) {
                SafeHook.hookMethod(classLoader, sbscName, "setDozing", Boolean::class.javaPrimitiveType, object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val dozing = param.args[0] as? Boolean ?: false
                        if (isDozing != dozing) {
                            isDozing = dozing
                            mainHandler.post { updateVisibility() }
                        }
                    }
                })
                SafeHook.hookMethod(classLoader, sbscName, "setState", Int::class.javaPrimitiveType, object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val st = param.args[0] as? Int ?: 0
                        if (statusBarState != st) {
                            statusBarState = st
                            mainHandler.post { updateVisibility() }
                        }
                    }
                })
                SafeHook.hookMethod(
                    classLoader,
                    sbscName,
                    "setDozeAmountInternal",
                    Float::class.javaPrimitiveType,
                    Boolean::class.javaPrimitiveType,
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val amt = param.args[0] as? Float ?: 0f
                            val threshold = if (chargingOnAod && wasChargingPlugged) 0.05f else 0.5f
                            val wasHigh = dozeAmount > threshold
                            dozeAmount = amt
                            if (wasHigh != (amt > threshold)) {
                                mainHandler.post { updateVisibility() }
                            }
                        }
                    }
                )
                XposedBridge.log("NowBar: StatusBarStateControllerImpl hooks requested via SafeHook (AOD/LockScreen accuracy)")
            }

            val kscName = "com.android.systemui.statusbar.policy.KeyguardStateControllerImpl"
            if (XposedHelpers.findClassIfExists(kscName, classLoader) != null) {
                SafeHook.hookMethod(
                    classLoader,
                    kscName,
                    "notifyKeyguardState",
                    Boolean::class.javaPrimitiveType,
                    Boolean::class.javaPrimitiveType,
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            keyguardStateControllerRef = param.thisObject
                            val showing = param.args[0] as? Boolean ?: false
                            val occluded = param.args[1] as? Boolean ?: false
                            if (isKeyguardShowing != showing || isKeyguardOccluded != occluded) {
                                isKeyguardShowing = showing
                                isKeyguardOccluded = occluded
                                mainHandler.post { updateVisibility() }
                            }
                        }
                    }
                )
                for (m in listOf("notifyKeyguardChanged", "setCanDismissLockScreen")) {
                    SafeHook.hookAllMethods(classLoader, kscName, m, object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            keyguardStateControllerRef = param.thisObject
                            val canDismiss = runCatching {
                                XposedHelpers.callMethod(param.thisObject, "canDismissLockScreen") as? Boolean
                            }.getOrNull() ?: false
                            if (canSkipBouncer != canDismiss) {
                                canSkipBouncer = canDismiss
                                mainHandler.post {
                                    if (canDismiss && isKeyguardShowing) {
                                        onFaceUnlockResult(success = true)
                                    }
                                    updateVisibility()
                                }
                            }
                        }
                    })
                }
                for (m in listOf("notifyPrimaryBouncerShowing", "notifyBouncerShowing")) {
                    SafeHook.hookAllMethods(classLoader, kscName, m, object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            keyguardStateControllerRef = param.thisObject
                            val showing = param.args.firstOrNull() as? Boolean ?: return
                            XposedBridge.log("NowBar: bouncer signal from KeyguardStateController: showing=$showing")
                            if (isBouncerShowing != showing) {
                                isBouncerShowing = showing
                                mainHandler.post { updateVisibility() }
                            }
                        }
                    })
                }
                XposedBridge.log("NowBar: KeyguardStateControllerImpl hooks requested via SafeHook (occlusion + unlock)")
            }

            val bouncerName = "com.android.systemui.statusbar.phone.StatusBarKeyguardViewManager"
            if (XposedHelpers.findClassIfExists(bouncerName, classLoader) != null) {
                for (method in listOf("showPrimaryBouncer", "showBouncer")) {
                    SafeHook.hookAllMethods(classLoader, bouncerName, method, object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            if (!isBouncerShowing) {
                                isBouncerShowing = true
                                mainHandler.post { updateVisibility() }
                            }
                        }
                    })
                }
                for (method in listOf("hideBouncer", "onKeyguardFadedAway", "reset")) {
                    SafeHook.hookAllMethods(classLoader, bouncerName, method, object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val showing = runCatching {
                                XposedHelpers.callMethod(param.thisObject, "primaryBouncerIsOrWillBeShowing") as? Boolean
                            }.getOrNull() ?: false
                            if (isBouncerShowing != showing) {
                                isBouncerShowing = showing
                                mainHandler.post { updateVisibility() }
                            }
                        }
                    })
                }
                XposedBridge.log("NowBar: StatusBarKeyguardViewManager hooks requested via SafeHook (PIN/Bouncer hide)")
            }

            val secContainerName = "com.android.keyguard.KeyguardSecurityContainerController"
            if (XposedHelpers.findClassIfExists(secContainerName, classLoader) != null) {
                SafeHook.hookAllMethods(classLoader, secContainerName, "startAppearAnimation", object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        if (!isBouncerShowing) {
                            isBouncerShowing = true
                            mainHandler.post { updateVisibility() }
                        }
                    }
                })
                SafeHook.hookAllMethods(classLoader, secContainerName, "startDisappearAnimation", object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        if (isBouncerShowing) {
                            isBouncerShowing = false
                            mainHandler.post { updateVisibility() }
                        }
                    }
                })
            }

            val shadeMgrName = "com.android.systemui.shade.ShadeExpansionStateManager"
            if (XposedHelpers.findClassIfExists(shadeMgrName, classLoader) != null) {
                SafeHook.hookAllMethods(classLoader, shadeMgrName, "onPanelExpansionChanged", object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val first = param.args.firstOrNull()
                        var fraction = 0f
                        var expanded = false
                        if (first is Float) {
                            fraction = first
                            expanded = (param.args.getOrNull(1) as? Boolean) ?: false
                        } else if (first != null) {
                            fraction = runCatching { XposedHelpers.getFloatField(first, "fraction") }.getOrDefault(0f)
                            expanded = runCatching { XposedHelpers.getBooleanField(first, "expanded") }.getOrDefault(false)
                        }
                        val shadeOpen = expanded || fraction > 0.04f
                        if (isShadeExpanded != shadeOpen) {
                            isShadeExpanded = shadeOpen
                            mainHandler.post { updateVisibility() }
                        }
                    }
                })
                shadeHooksMatched++
            }

            // Extra QS / Shade hooks for Android 15/16 / Infinity X / HyperOS
            val npvcName = "com.android.systemui.shade.NotificationPanelViewController"
            if (XposedHelpers.findClassIfExists(npvcName, classLoader) != null) {
                SafeHook.hookAllMethods(classLoader, npvcName, "setQsExpansion", object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val f = param.args.firstOrNull() as? Float ?: return
                        val open = f > 0.03f
                        if (isQsExpanded != open) {
                            isQsExpanded = open
                            mainHandler.post { updateVisibility() }
                        }
                    }
                })
                shadeHooksMatched++
                for (m in listOf("expandWithQs", "expandWithoutQs", "onPanelExpansionChanged")) {
                    SafeHook.hookAllMethods(classLoader, npvcName, m, object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val open = when (m) {
                                "expandWithQs" -> true
                                "expandWithoutQs" -> true
                                else -> {
                                    val first = param.args.firstOrNull()
                                    if (first is Float) first > 0.04f else isShadeExpanded
                                }
                            }
                            if (isShadeExpanded != open) {
                                isShadeExpanded = open
                                mainHandler.post { updateVisibility() }
                            }
                        }
                    })
                }
            }

            for (qsClsName in listOf("com.android.systemui.qs.QSImpl", "com.android.systemui.qs.QSFragment")) {
                if (XposedHelpers.findClassIfExists(qsClsName, classLoader) == null) continue
                SafeHook.hookAllMethods(classLoader, qsClsName, "setQsExpansion", object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val f = param.args.firstOrNull() as? Float ?: return
                        val open = f > 0.03f
                        if (isQsExpanded != open) {
                            isQsExpanded = open
                            mainHandler.post { updateVisibility() }
                        }
                    }
                })
                shadeHooksMatched++
            }

            // Extra Shade / QS window-level hooks for Android 15-17 / Infinity X (each installed via SafeHook)
            val nswciName = "com.android.systemui.shade.NotificationShadeWindowControllerImpl"
            if (XposedHelpers.findClassIfExists(nswciName, classLoader) != null) {
                SafeHook.hookAllMethods(classLoader, nswciName, "onShadeOrQsExpanded", object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val exp = param.args.firstOrNull() as? Boolean ?: return
                        if (isQsExpanded != exp) {
                            isQsExpanded = exp
                            mainHandler.post { updateVisibility() }
                        }
                    }
                })
                shadeHooksMatched++
                matchedHookTags.add("QS")
                SafeHook.hookAllMethods(classLoader, nswciName, "setKeyguardFadingAway", object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val fading = param.args.firstOrNull() as? Boolean ?: return
                        if (fading) {
                            mainHandler.post { onFaceUnlockResult(success = true) }
                        }
                    }
                })
                shadeHooksMatched++
                matchedHookTags.add("Doze")
                SafeHook.hookAllMethods(classLoader, nswciName, "apply", object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val st = param.args.firstOrNull() ?: return
                        val panelExp = runCatching { XposedHelpers.getBooleanField(st, "panelExpanded") }.getOrDefault(false)
                        val qsExp = runCatching { XposedHelpers.getBooleanField(st, "qsExpanded") }.getOrDefault(false)
                        val bouncer = runCatching { XposedHelpers.getBooleanField(st, "bouncerShowing") }.getOrDefault(false)
                        val newVal = panelExp || qsExp
                        var changed = false
                        if (isShadeWinExpanded != newVal) {
                            isShadeWinExpanded = newVal
                            changed = true
                        }
                        if (bouncer && !isBouncerShowing) {
                            isBouncerShowing = true
                            changed = true
                        }
                        if (changed) {
                            mainHandler.post { updateVisibility() }
                        }
                    }
                })
                shadeHooksMatched++
            }

            val sciName = "com.android.systemui.shade.ShadeControllerImpl"
            if (XposedHelpers.findClassIfExists(sciName, classLoader) != null) {
                for (m in listOf("makeExpandedVisible", "expandToNotifications", "expandToQs", "postAnimateExpandQs", "postOnShadeExpanded")) {
                    SafeHook.hookAllMethods(classLoader, sciName, m, object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val changed = if (m.contains("Qs", ignoreCase = true)) {
                                val c = !isQsExpanded; isQsExpanded = true; isShadeWinExpanded = true; c
                            } else {
                                val c = !isShadeWinExpanded; isShadeWinExpanded = true; c
                            }
                            if (changed) mainHandler.post { updateVisibility() }
                        }
                    })
                    shadeHooksMatched++
                    matchedHookTags.add("Shade")
                }
                for (m in listOf("makeExpandedInvisible", "closeShadeIfOpen", "collapseOnMainThread")) {
                    SafeHook.hookAllMethods(classLoader, sciName, m, object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            if (isShadeWinExpanded || isShadeExpanded || isQsExpanded) {
                                isShadeWinExpanded = false
                                isShadeExpanded = false
                                isQsExpanded = false
                                mainHandler.post { updateVisibility() }
                            }
                        }
                    })
                    shadeHooksMatched++
                }
            }

            // Real Face Unlock / Biometric hooks on KeyguardUpdateMonitor (Android 17 / Infinity-X DEX verified)
            val kumName = "com.android.keyguard.KeyguardUpdateMonitor"
            if (XposedHelpers.findClassIfExists(kumName, classLoader) != null) {
                for (m in listOf("onFaceAuthenticated", "onFingerprintAuthenticated")) {
                    SafeHook.hookAllMethods(classLoader, kumName, m, object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            mainHandler.post { onFaceUnlockResult(success = true) }
                        }
                    })
                    faceHooksMatched++
                }
                SafeHook.hookAllMethods(classLoader, kumName, "handleFaceHelp", object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        mainHandler.post { onFaceUnlockScanning() }
                    }
                })
                faceHooksMatched++
                SafeHook.hookAllMethods(classLoader, kumName, "onAlternateBouncerVisibilityChange", object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val vis = param.args.firstOrNull() as? Boolean ?: return
                        if (vis) mainHandler.post { onFaceUnlockScanning() }
                    }
                })
                faceHooksMatched++
                SafeHook.hookAllMethods(classLoader, kumName, "onTrustChanged", object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        mainHandler.post { updateVisibility() }
                    }
                })
                faceHooksMatched++
                matchedHookTags.add("KUM:Trust")
                matchedHookTags.add("KUM")
                XposedBridge.log("NowBar: KeyguardUpdateMonitor hooks requested via SafeHook ($faceHooksMatched)")
            }

            // Direct sync to KeyguardIndicationController / KeyguardIndicationTextView ("Recognizing face..." / "not recognized")
            val handleIndicationText: (String, XC_MethodHook.MethodHookParam, Boolean) -> Unit = { txt, param, isView ->
                val low = txt.lowercase()
                val isFaceScan = low.contains("recognizing") || low.contains("scanning") || low.contains("looking for") || txt.contains("جاري التعرف")
                val isFaceFail = low.contains("not recognized") || low.contains("didn't recognize") || low.contains("failed") || low.contains("try again") || txt.contains("فشل") || txt.contains("لم يتم التعرف")
                if (isFaceScan || isFaceFail) {
                    lastFaceEvent = "ind: ${txt.take(36)}"
                    mainHandler.post {
                        if (!isKeyguardShowing && !isBiometricDialogVisible) return@post
                        if (isFaceScan) onFaceUnlockScanning() else onFaceUnlockResult(success = false)
                    }
                    if (hideFaceText && isView) {
                        param.result = null
                    }
                } else if (isBiometricScanning && isKeyguardShowing && !isBiometricDialogVisible) {
                    // Exact ROM sync: indication text cleared/changed away from "Recognizing face..."
                    mainHandler.post { onFaceUnlockStopped() }
                }
            }

            val kicName = "com.android.systemui.statusbar.KeyguardIndicationController"
            if (XposedHelpers.findClassIfExists(kicName, classLoader) != null) {
                for (m in listOf("showBiometricMessage", "showTransientIndication")) {
                    SafeHook.hookAllMethods(classLoader, kicName, m, object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            val cs = param.args.firstOrNull { it is CharSequence } as? CharSequence ?: return
                            handleIndicationText(cs.toString(), param, false)
                        }
                    })
                    faceHooksMatched++
                }
            }

            val kitvName = "com.android.systemui.statusbar.phone.KeyguardIndicationTextView"
            if (XposedHelpers.findClassIfExists(kitvName, classLoader) != null) {
                val indHideHook = object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val idx = param.args.indexOfFirst { it is CharSequence }
                        if (idx < 0) return
                        val indText = (param.args[idx] as CharSequence).toString()
                        if (lastIsAodScreen && indText != lastIndLog) {
                            lastIndLog = indText
                            XposedBridge.log("NowBar/IND: [$indText]")
                        }
                        if (shouldHideRomChargingText(indText)) {
                            param.args[idx] = ""
                            return
                        }
                        if (param.method.name == "switchIndication") {
                            handleIndicationText(indText, param, true)
                        }
                    }
                }
                SafeHook.hookAllMethods(classLoader, kitvName, "switchIndication", indHideHook)
                SafeHook.hookAllMethods(classLoader, kitvName, "setText", indHideHook)
                faceHooksMatched++
            }

            // Extra biometric unlock & prompt dialog hooks (works both on lock screen AND inside apps like InstaPay)
            val bucName = "com.android.systemui.statusbar.phone.BiometricUnlockController"
            if (XposedHelpers.findClassIfExists(bucName, classLoader) != null) {
                SafeHook.hookAllMethods(classLoader, bucName, "startWakeAndUnlock", object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        mainHandler.post { onFaceUnlockResult(success = true) }
                    }
                })
            }

            val authName = "com.android.systemui.biometrics.AuthController"
            if (XposedHelpers.findClassIfExists(authName, classLoader) != null) {
                SafeHook.hookAllMethods(classLoader, authName, "showAuthenticationDialog", object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        isBiometricDialogVisible = true
                        biometricDialogFailed = false
                        mainHandler.post {
                            pillView?.removeCard("sys_cam")
                            onFaceUnlockScanning()
                        }
                    }
                })
                SafeHook.hookAllMethods(classLoader, authName, "onBiometricAuthenticated", object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        biometricDialogFailed = false
                        matchedHookTags.add("AuthCtrl")
                        mainHandler.post { onFaceUnlockResult(success = true) }
                    }
                })
                for (m in listOf("onBiometricError", "onBiometricHelp")) {
                    SafeHook.hookAllMethods(classLoader, authName, m, object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            mainHandler.post {
                                if (m == "onBiometricError") {
                                    biometricDialogFailed = true
                                    onFaceUnlockResult(success = false)
                                } else if (!biometricDialogFailed) {
                                    onFaceUnlockScanning()
                                }
                            }
                        }
                    })
                }
                for (m in listOf("hideAuthenticationDialog", "closeDialog")) {
                    SafeHook.hookAllMethods(classLoader, authName, m, object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            isBiometricDialogVisible = false
                            biometricDialogFailed = false
                            mainHandler.post { onFaceUnlockStopped() }
                        }
                    })
                }
                faceHooksMatched++
            }

            // Android 13-16 BiometricPrompt view hooks (works in ALL apps outside lock screen)
            val acvName = "com.android.systemui.biometrics.AuthContainerView"
            if (XposedHelpers.findClassIfExists(acvName, classLoader) != null) {
                for (m in listOf("onAttachedToWindow", "onDialogAnimatedIn")) {
                    SafeHook.hookAllMethods(classLoader, acvName, m, object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            isBiometricDialogVisible = true
                            lastFaceEvent = "app: dialog_show"
                            mainHandler.post {
                                pillView?.removeCard("sys_cam")
                                if (!biometricDialogFailed) onFaceUnlockScanning()
                            }
                        }
                    })
                }
                for (m in listOf("animateAway", "dismissWithoutCallback", "sendEarlyUserCanceled", "onDetachedFromWindow")) {
                    SafeHook.hookAllMethods(classLoader, acvName, m, object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            isBiometricDialogVisible = false
                            biometricDialogFailed = false
                            mainHandler.post { onFaceUnlockStopped() }
                        }
                    })
                }
                SafeHook.hookAllMethods(classLoader, acvName, "onCredentialMatched", object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        biometricDialogFailed = false
                        lastFaceEvent = "app: cred_success"
                        mainHandler.post { onFaceUnlockResult(success = true) }
                    }
                })
                faceHooksMatched++
                matchedHookTags.add("AuthCont")
            }

            val pvmName = "com.android.systemui.biometrics.ui.viewmodel.PromptViewModel"
            if (XposedHelpers.findClassIfExists(pvmName, classLoader) != null) {
                // Android 17 / Infinity-X R8 names verified directly from device SystemUI.apk DEX
                SafeHook.hookAllMethods(classLoader, pvmName, "showAuthenticating\$default", object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        isBiometricDialogVisible = true
                        biometricDialogFailed = false
                        lastFaceEvent = "pvm: scan"
                        mainHandler.post {
                            pillView?.removeCard("sys_cam")
                            onFaceUnlockScanning()
                        }
                    }
                })
                matchedHookTags.add("PVM")
                SafeHook.hookAllMethods(classLoader, pvmName, "showHelp", object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        isBiometricDialogVisible = true
                        mainHandler.post {
                            if (!biometricDialogFailed) onFaceUnlockScanning()
                        }
                    }
                })
                for (m in listOf("showAuthenticated", "confirmAuthenticated")) {
                    SafeHook.hookAllMethods(classLoader, pvmName, m, object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            biometricDialogFailed = false
                            lastFaceEvent = "pvm: success"
                            mainHandler.post { onFaceUnlockResult(success = true) }
                        }
                    })
                }
                SafeHook.hookAllMethods(classLoader, pvmName, "showTemporaryError\$default", object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        biometricDialogFailed = true
                        lastFaceEvent = "pvm: fail"
                        mainHandler.post { onFaceUnlockResult(success = false) }
                    }
                })
                SafeHook.hookAllMethods(classLoader, pvmName, "onSwitchToCredential", object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        isBiometricDialogVisible = false
                        biometricDialogFailed = false
                        mainHandler.post { onFaceUnlockStopped() }
                    }
                })
                faceHooksMatched++
            }

            // Hook IBiometricSysuiReceiver proxy onTryAgainPressed (exact event fired by "Try again" button)
            val proxyName = "android.hardware.biometrics.IBiometricSysuiReceiver\$Stub\$Proxy"
            if (XposedHelpers.findClassIfExists(proxyName, classLoader) != null) {
                SafeHook.hookAllMethods(classLoader, proxyName, "onTryAgainPressed", object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        biometricDialogFailed = false
                        lastFaceEvent = "app: try_again"
                        mainHandler.post { onFaceUnlockScanning() }
                    }
                })
                faceHooksMatched++
                matchedHookTags.add("TryAgain")
            }
        } catch (t: Throwable) {
            XposedBridge.log("NowBar: hookKeyguardState warning: ${t.message}")
        }
    }

    private fun attachOverlay(context: Context) {
        systemContext = context
        if (pillView != null) return
        try {
            val prefs = context.getSharedPreferences("nowbar_pos", Context.MODE_PRIVATE)
        showOnHome = prefs.getBoolean("show_on_home", showOnHome)
            AxDynamicBarHooks.allowedApps = prefs.getStringSet("allowed_apps", emptySet())?.toSet() ?: emptySet()
            showCustomOverlay = prefs.getBoolean("show_custom_overlay", true)
            hideLockContent = prefs.getBoolean("hide_lock_content", true)
            statusBarPill = prefs.getBoolean("status_bar_pill", true)
            aodPeek = prefs.getBoolean("aod_peek", false)
            chargingOnAod = prefs.getBoolean("charging_on_aod", true)
            hideRomChargingAod = prefs.getBoolean("hide_rom_charging_aod", true)
            homeOffsetX = prefs.getInt("home_offset_x", 0)
            homeOffsetY = prefs.getInt("home_offset_y", 0)
            edgeRounding = prefs.getInt("edge_rounding", 100)
            pillScaleCached = prefs.getFloat("pill_scale", 1.0f).coerceIn(0.80f, 1.20f)
            pillThemeCached = prefs.getInt("pill_theme", 0).coerceIn(0, 3)
            expandStyle = prefs.getInt("expand_style", 0).coerceIn(0, 1)
            smartProfile = prefs.getInt("smart_profile", 0).coerceIn(0, 3)
            for (k in catKeys) {
                catEnabledMap[k] = prefs.getBoolean("cat_$k", true)
                catPlaceMap[k] = prefs.getInt("cat_${k}_place", 0).coerceIn(0, 2)
            }
            maxWidthPct = prefs.getInt("max_width_pct", 100)
            maxTextLines = prefs.getInt("max_text_lines", 3)
            showAsNotch = prefs.getBoolean("show_as_notch", false)
            quickAnim = prefs.getBoolean("quick_anim", false)
            springBouncePct = prefs.getInt("spring_bounce", 55)
            animSpeedPct = prefs.getInt("anim_speed_pct", 100)
            glowBorder = prefs.getBoolean("glow_border", true)
            autoColor = prefs.getBoolean("auto_color", true)
            autoExpand = prefs.getBoolean("auto_expand", false)
            hideInFg = prefs.getBoolean("hide_in_fg", false)
            hideInDnd = prefs.getBoolean("hide_in_dnd", false)
            hideInLandscape = prefs.getBoolean("hide_in_landscape", true)
            alwaysShowPill = prefs.getBoolean("always_show_pill", false)
            invertTapActions = prefs.getBoolean("invert_tap_actions", false)
            collapseOnOutside = prefs.getBoolean("collapse_on_outside", true)
            sysChargingEvents = prefs.getBoolean("sys_charging_events", true)
            splitPillEnabled = prefs.getBoolean("split_pill_enabled", true)
            pillHaptics = prefs.getBoolean("pill_haptics", true)
            lockPositionDrag = prefs.getBoolean("lock_position_drag", false)
            hideOnShade = prefs.getBoolean("hide_on_shade", true)
            systemEvents = prefs.getBoolean("system_events", true)
            showCameraEvent = prefs.getBoolean("show_camera_event", true)
            sysBtEvents = prefs.getBoolean("sys_bt_events", true)
            sysRingerEvents = prefs.getBoolean("sys_ringer_events", true)
            sysBatEvents = prefs.getBoolean("sys_bat_events", true)
            systemEventSec = prefs.getInt("system_event_sec", 3).coerceIn(1, 8)
            collapseDelaySec = prefs.getInt("collapse_delay_sec", 4).coerceIn(0, 30)
            eventHideSec = prefs.getInt("event_hide_sec", 4).coerceIn(0, 30)
            faceIdHideDs = prefs.getInt("faceid_hide_ds", 12).coerceIn(5, 30)
            hideFaceText = prefs.getBoolean("hide_face_text", false)
            faceIdHaptics = prefs.getBoolean("faceid_haptics", true)
            useMonetAccent = prefs.getBoolean("use_monet_accent", false)
            syncRomPrivacy = prefs.getBoolean("sync_rom_privacy", true)
            lockIconMode = prefs.getInt("lock_icon_mode", 0)
            smartPrivacyEnabled = prefs.getBoolean("smart_privacy", false)
            AxDynamicBarHooks.hideNativeLockIcon = prefs.getBoolean("hide_native_lock", false)
            faceIdSizeDp = prefs.getInt("faceid_size_dp", 24)
            faceIdOffsetY = prefs.getInt("faceid_offset_y", 38)
            faceIdShowLabel = prefs.getBoolean("faceid_show_label", true)
            miniSizeMode = prefs.getInt("mini_size_mode", 1)
            hideLockApps = prefs.getStringSet("hide_lock_apps", emptySet())?.toSet() ?: emptySet()
            lockX = prefs.getInt("lock_x", 0)
            lockY = prefs.getInt("lock_y", 180)
            homeX = prefs.getInt("home_x", 0)
            homeY = prefs.getInt("home_y", 12)
            homeTop = prefs.getBoolean("home_top", true)

            val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val view = NowBarPillView(context).apply {
                setAllowedVisible(showCustomOverlay)
                onFocusRequested = { needsFocus ->
                    isReplyFocusActive = needsFocus
                    val lp = windowParams
                    if (lp != null) {
                        lp.flags = if (needsFocus) {
                            lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
                        } else {
                            lp.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        }
                        lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                        if (needsFocus) {
                            wasImeVisible = false
                            val imeBottom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                rootWindowInsets?.getInsets(WindowInsets.Type.ime())?.bottom ?: 0
                            } else 0
                            val fallbackLift = (context.resources.displayMetrics.heightPixels * 0.39f).toInt()
                            val targetY = if (imeBottom > 0) imeBottom + (14 * context.resources.displayMetrics.density).toInt() else fallbackLift
                            val isBottom = isKeyguardShowing || (!statusBarPill && !homeTop)
                            if (isBottom) {
                                lp.y = maxOf(lp.y, targetY)
                            }
                            runCatching { wm.updateViewLayout(this, lp) }
                        } else {
                            wasImeVisible = false
                            lastLpY = Int.MIN_VALUE
                            applyWindowPosition()
                            mainHandler.postDelayed({
                                if (!isReplyFocusActive) {
                                    lastLpY = Int.MIN_VALUE
                                    applyWindowPosition()
                                }
                            }, 240L)
                        }
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    setOnApplyWindowInsetsListener { v, insets ->
                        if (isReplyFocusActive) {
                            val imeBottom = insets.getInsets(WindowInsets.Type.ime()).bottom
                            if (imeBottom > 0) {
                                wasImeVisible = true
                                val lp = windowParams
                                val isBottom = isKeyguardShowing || (!statusBarPill && !homeTop)
                                if (lp != null && isBottom) {
                                    val desiredY = imeBottom + (14 * v.resources.displayMetrics.density).toInt()
                                    if (lp.y != desiredY) {
                                        lp.y = desiredY
                                        runCatching { wm.updateViewLayout(v, lp) }
                                    }
                                }
                            } else if (wasImeVisible) {
                                wasImeVisible = false
                                v.post { closeReplyBox() }
                            }
                        }
                        insets
                    }
                }
                onUserInteraction = {
                    val now = SystemClock.uptimeMillis()
                    if (now - lastUserActivityMs > 250L) {
                        lastUserActivityMs = now
                        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                        if (pm != null) {
                            runCatching {
                                XposedHelpers.callMethod(pm, "userActivity", now, 2, 0)
                            }
                        }
                    }
                    if (!isKeyguardShowing && (showOnHome || statusBarPill) && !isCardExpanded) {
                        runCatching {
                            val keepMs = maxOf(eventHideSec, 8) * 1000L
                            smartPeekUntilMs = maxOf(smartPeekUntilMs, SystemClock.elapsedRealtime() + keepMs)
                            mainHandler.removeCallbacks(smartPeekClearRunnable)
                            mainHandler.postDelayed(smartPeekClearRunnable, keepMs + 100L)
                        }
                    }
                }
                onExpandedChanged = { expanded ->
                    isCardExpanded = expanded
                    val lp = windowParams
                    if (lp != null) {
                        lp.flags = if (expanded) {
                            lp.flags or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                        } else {
                            lp.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON.inv()
                        }
                        runCatching { wm.updateViewLayout(this, lp) }
                    }
                    applyWindowPosition()
                    if (!isKeyguardShowing && (showOnHome || statusBarPill)) {
                        if (expanded) {
                            mainHandler.removeCallbacks(smartPeekClearRunnable)
                        } else {
                            val keepMs = maxOf(eventHideSec, 5) * 1000L
                            smartPeekUntilMs = SystemClock.elapsedRealtime() + keepMs
                            mainHandler.removeCallbacks(smartPeekClearRunnable)
                            mainHandler.postDelayed(smartPeekClearRunnable, keepMs + 100L)
                        }
                    }
                }
                onCardsChanged = { mainHandler.post { updateVisibility() } }
                onDismissRequested = {
                    temporarilyHidden = true
                    updateVisibility()
                }
                onOpenCardRequested = { pi, key, pkg ->
                    var opened = false
                    if (pi != null) {
                        opened = runCatching {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                                val opts = ActivityOptions.makeBasic()
                                    .setPendingIntentBackgroundActivityStartMode(
                                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                                    )
                                    .toBundle()
                                pi.send(context, 0, null, null, null, null, opts)
                            } else {
                                pi.send()
                            }
                            true
                        }.getOrDefault(false)
                    }
                    if (!opened) {
                        context.sendBroadcast(Intent(NowBarActions.ACTION_OPEN_LIVE_APP).apply {
                            putExtra(NowBarActions.EXTRA_NOTIF_KEY, key)
                            putExtra(NowBarActions.EXTRA_PACKAGE, pkg)
                        })
                        if (pkg.isNotBlank()) {
                            context.packageManager.getLaunchIntentForPackage(pkg)?.let { launch ->
                                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                runCatching { context.startActivity(launch) }
                            }
                        }
                    }
                }
                onPositionDragged = { dx, dy, finished ->
                    val lp = windowParams
                    if (lp != null) {
                        val density = resources.displayMetrics.density
                        lp.x += dx
                        val isBottom = isKeyguardShowing || (!statusBarPill && !homeTop)
                        lp.y = if (isBottom) lp.y - dy else lp.y + dy
                        lastLpX = lp.x
                        lastLpY = lp.y
                        runCatching { wm.updateViewLayout(this, lp) }
                        if (finished) {
                            if (isKeyguardShowing) {
                                lockX = lp.x
                                lockY = lp.y
                                prefs.edit().putInt("lock_x", lockX).putInt("lock_y", lockY).apply()
                            } else if (statusBarPill) {
                                val baseTop = if (showAsNotch) 0 else 6
                                homeOffsetX = (lp.x / density).toInt().coerceIn(-60, 60)
                                homeOffsetY = ((lp.y / density) - baseTop).toInt().coerceIn(-15, 40)
                                prefs.edit()
                                    .putInt("home_offset_x", homeOffsetX)
                                    .putInt("home_offset_y", homeOffsetY)
                                    .apply()
                            } else {
                                homeX = lp.x - (homeOffsetX * density).toInt()
                                homeY = lp.y - (homeOffsetY * density).toInt()
                                prefs.edit().putInt("home_x", homeX).putInt("home_y", homeY).apply()
                            }
                        }
                    }
                }
            }
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                2024, // TYPE_NAVIGATION_BAR_PANEL (system window inside SystemUI)
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                y = 140
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }

            wm.addView(view, lp)
            windowManager = wm
            windowParams = lp
            pillView = view
            view.setLockIconMode(lockIconMode)
            view.setMiniSizeMode(miniSizeMode)
            view.setAutoCollapseDelayMs(collapseDelaySec * 1000L)
            view.setUseMonetAccent(useMonetAccent)
            syncRomRuntimeState(context, view)
            view.setSmartPrivacy(smartPrivacyEnabled, hideLockApps)
            view.setAppearancePrefs(edgeRounding, maxWidthPct, maxTextLines, showAsNotch, quickAnim, autoColor, springBouncePct, animSpeedPct, glowBorder)
            attachCameraLockOverlay(context, wm)
            val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            isKeyguardShowing = km?.isKeyguardLocked ?: false
            applyWindowPosition()
            registerDisplayListener(context)
            registerCameraCallback(context)
            registerReceivers(context)
            updateVisibility()
            XposedBridge.log("NowBar: Overlay attached cleanly (locked=$isKeyguardShowing)")
        } catch (t: Throwable) {
            lastError = "attach: ${t.message}"
            XposedBridge.log("NowBar: Overlay attach error: ${t.message}")
        }
    }

    private fun registerReceivers(context: Context) {
        val sysFilter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_CONFIGURATION_CHANGED)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(Intent.ACTION_HEADSET_PLUG)
            addAction(Intent.ACTION_BATTERY_LOW)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
        }

        val ipcFilter = IntentFilter().apply {
            addAction(NowBarActions.ACTION_MEDIA_UPDATE)
            addAction(NowBarActions.ACTION_TIMER_UPDATE)
            addAction(NowBarActions.ACTION_CALL_UPDATE)
            addAction(NowBarActions.ACTION_LIVE_APP_UPDATE)
            addAction(NowBarActions.ACTION_ALLOWED_APPS_CHANGED)
            addAction(NowBarActions.ACTION_SETTINGS_CHANGED)
            addAction(NowBarActions.ACTION_TEST_FACE_ID)
            addAction(NowBarActions.ACTION_PING_DIAGNOSTICS)
            addAction(NowBarActions.ACTION_CLEAR_ALL_LIVE)
            addAction(NowBarActions.ACTION_TEST_CHARGING)
            addAction(NowBarActions.ACTION_TEST_SYSTEM_EVENT)
            addAction(NowBarActions.ACTION_TEST_CLEAR)
        }

        val sysReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                try {
                    val view = pillView ?: return
                    if (!moduleEnabled && intent.action != Intent.ACTION_SCREEN_OFF) return
                    when (intent.action) {
                    Intent.ACTION_SCREEN_ON,
                    Intent.ACTION_SCREEN_OFF,
                    Intent.ACTION_USER_PRESENT -> {
                        val km = ctx.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                        isKeyguardShowing = km?.isKeyguardLocked ?: false
                        if (intent.action == Intent.ACTION_SCREEN_OFF || intent.action == Intent.ACTION_USER_PRESENT || !isKeyguardShowing) {
                            isBouncerShowing = false
                            if (!isBiometricDialogVisible && !isShowingBiometricResult) {
                                onFaceUnlockStopped()
                            }
                        }
                        if (intent.action == Intent.ACTION_SCREEN_ON || intent.action == Intent.ACTION_SCREEN_OFF) {
                            isShadeExpanded = false
                            isQsExpanded = false
                            isShadeWinExpanded = false
                        }
                        if (intent.action == Intent.ACTION_SCREEN_OFF) {
                            mainHandler.removeCallbacks(testChargingDismissRunnable)
                            view.removeCardsWhere {
                                it.id.startsWith("test_") ||
                                    it.id.startsWith("live_test_") ||
                                    (it is NowBarCard.Media && it.title == "Starboy" && it.artist == "The Weeknd")
                            }
                            if (testChargingActive) {
                                testChargingActive = false
                                if (!wasChargingPlugged) view.removeCard("charging") else lastChargingSig = ""
                            }
                        }
                        if (intent.action == Intent.ACTION_SCREEN_ON) {
                            temporarilyHidden = false
                            lastChargingSig = ""
                        }
                        updateVisibility()
                    }

                    Intent.ACTION_CONFIGURATION_CHANGED,
                    PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> {
                        syncRomRuntimeState(ctx, view)
                        updateVisibility()
                    }

                    AudioManager.RINGER_MODE_CHANGED_ACTION -> {
                        if (!systemEvents || !sysRingerEvents) return
                        val mode = intent.getIntExtra(AudioManager.EXTRA_RINGER_MODE, -1)
                        if (lastRingerMode == -1) {
                            lastRingerMode = mode
                            return
                        }
                        if (mode == lastRingerMode) return
                        val nowUp = SystemClock.elapsedRealtime()
                        if (nowUp - lastRingerEventMs < 800L) return
                        lastRingerEventMs = nowUp
                        lastRingerMode = mode
                        val label = when (mode) {
                            AudioManager.RINGER_MODE_SILENT -> "وضع الصامت"
                            AudioManager.RINGER_MODE_VIBRATE -> "وضع الاهتزاز"
                            else -> "وضع الرنين"
                        }
                        showTransientSystemEvent("ringer", label, "", "ringer")
                    }

                    Intent.ACTION_HEADSET_PLUG -> {
                        if (!systemEvents || !sysBtEvents) return
                        if (intent.getIntExtra("state", 0) == 1) {
                            showTransientSystemEvent("headset", "سماعة متصلة", "", "bt")
                        }
                    }

                    BluetoothDevice.ACTION_ACL_CONNECTED -> {
                        if (!systemEvents || !sysBtEvents) return
                        val dev = runCatching {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                            } else {
                                @Suppress("DEPRECATION")
                                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                            }
                        }.getOrNull()
                        val name = runCatching { dev?.name }.getOrNull().orEmpty().ifBlank { "Bluetooth" }
                        val bat = runCatching {
                            dev?.javaClass?.getMethod("getBatteryLevel")?.invoke(dev) as? Int
                        }.getOrNull()?.takeIf { it in 0..100 }
                        val title = if (bat != null) "$name متصل · $bat%" else "$name متصل"
                        showTransientSystemEvent("bt", title, "", "bt")
                    }

                    BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                        if (!systemEvents || !sysBtEvents) return
                        val dev = runCatching {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                            } else {
                                @Suppress("DEPRECATION")
                                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                            }
                        }.getOrNull()
                        val name = runCatching { dev?.name }.getOrNull().orEmpty().ifBlank { "Bluetooth" }
                        showTransientSystemEvent("bt", "$name فصل", "", "bt")
                    }

                    Intent.ACTION_BATTERY_LOW -> {
                        if (!systemEvents || !sysBatEvents) return
                        showTransientSystemEvent("batlow", "بطارية منخفضة", "", "ringer")
                    }

                    Intent.ACTION_BATTERY_CHANGED -> {
                        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                            status == BatteryManager.BATTERY_STATUS_FULL
                        if (!isCharging || !systemEvents || !sysChargingEvents) {
                            mainHandler.removeCallbacks(chargingFullDismissRunnable)
                            chargingFullDone = false
                            val wasPlugged = wasChargingPlugged
                            wasChargingPlugged = false
                            lastChargingSig = ""
                            lastChargingAodSig = ""
                            view.removeCard("charging")
                            if (wasPlugged) updateVisibility()
                            return
                        }
                        val justPlugged = !wasChargingPlugged
                        if (justPlugged) {
                            wasChargingPlugged = true
                            chargingFullDone = false
                            mainHandler.removeCallbacks(chargingFullDismissRunnable)
                        }
                        if (chargingFullDone) return
                        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)
                        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                        val pct = (level * 100) / scale
                        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
                        val isFast = plugged == BatteryManager.BATTERY_PLUGGED_AC
                        val aodSig = "$pct|$isFast"
                        val nowMs = SystemClock.elapsedRealtime()
                        if (!justPlugged && lastIsAodScreen && aodSig == lastChargingAodSig && nowMs - lastAodChargeUpdateMs < 30_000L) return
                        lastChargingAodSig = aodSig
                        lastAodChargeUpdateMs = nowMs

                        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
                        val currentUa = abs(bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW))
                        val voltageMv = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)
                        val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)

                        val wattText = if (currentUa > 0 && voltageMv > 0) {
                            val watts = (currentUa / 1_000_000.0) * (voltageMv / 1_000.0)
                            String.format(java.util.Locale.US, "%.1fW", watts)
                        } else ""
                        val voltageText = if (voltageMv > 0) {
                            String.format(java.util.Locale.US, "%.2fV", voltageMv / 1000.0)
                        } else ""
                        val currentMaText = if (currentUa > 0) "${currentUa / 1000}mA" else ""
                        val tempText = if (tempTenths > 0) {
                            String.format(java.util.Locale.US, "%.1f°C", tempTenths / 10.0)
                        } else ""

                        val remainingMs = runCatching { bm.computeChargeTimeRemaining() }.getOrDefault(-1L)
                        val timeLeftText = if (remainingMs > 0 && pct < 100) {
                            val mins = (remainingMs / 60_000L).toInt().coerceAtLeast(1)
                            val hrs = mins / 60
                            val rem = mins % 60
                            if (hrs > 0) "باقي ${hrs}س ${rem}د" else "باقي ${mins}د"
                        } else ""

                        val text = if (pct >= 100) "Full" else if (isFast) "Turbo" else "Charging"
                        val fullSig = "$pct|$isFast|${wattText.substringBefore('.')}|${tempTenths / 10}|$timeLeftText"
                        if (!justPlugged && fullSig == lastChargingSig) return
                        lastChargingSig = fullSig
                        view.updateCard(
                            NowBarCard.Charging(
                                level = pct,
                                isCharging = true,
                                isFastCharging = isFast,
                                statusText = text,
                                wattText = wattText,
                                voltageText = voltageText,
                                currentMaText = currentMaText,
                                tempText = tempText,
                                timeLeftText = timeLeftText
                            )
                        )
                        if (pct >= 100 && !mainHandler.hasCallbacks(chargingFullDismissRunnable)) {
                            mainHandler.postDelayed(chargingFullDismissRunnable, 5000L)
                        }
                        if (justPlugged) {
                            triggerSmartPeek()
                            updateVisibility()
                        }
                    }
                }
                } catch (t: Throwable) {
                    lastError = "sysReceiver: ${t.javaClass.simpleName}: ${t.message}"
                    XposedBridge.log("NowBar: $lastError")
                }
            }
        }

        val ipcReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                try {
                    val action = intent.action ?: return
                    if (!moduleEnabled &&
                        action != NowBarActions.ACTION_SETTINGS_CHANGED &&
                        action != NowBarActions.ACTION_PING_DIAGNOSTICS
                    ) {
                        return
                    }
                    val view = pillView ?: return
                    when (action) {
                    NowBarActions.ACTION_MEDIA_UPDATE -> {
                        val active = intent.getBooleanExtra(NowBarActions.EXTRA_ACTIVE, false)
                        if (!active) {
                            view.removeCard("media")
                            return
                        }
                        if (temporarilyHidden) {
                            temporarilyHidden = false
                            mainHandler.post { updateVisibility() }
                        }
                        view.updateCard(
                            NowBarCard.Media(
                                title = intent.getStringExtra(NowBarActions.EXTRA_TITLE) ?: "",
                                artist = intent.getStringExtra(NowBarActions.EXTRA_ARTIST) ?: "",
                                isPlaying = intent.getBooleanExtra(NowBarActions.EXTRA_IS_PLAYING, false),
                                packageName = intent.getStringExtra(NowBarActions.EXTRA_PACKAGE) ?: "",
                                artBytes = intent.getByteArrayExtra(NowBarActions.EXTRA_ART_BYTES),
                                durationMs = intent.getLongExtra(NowBarActions.EXTRA_DURATION, 0L),
                                positionMs = intent.getLongExtra(NowBarActions.EXTRA_POSITION, 0L)
                            )
                        )
                        triggerSmartPeek()
                    }

                    NowBarActions.ACTION_TIMER_UPDATE -> {
                        val active = intent.getBooleanExtra(NowBarActions.EXTRA_ACTIVE, false)
                        if (!active) {
                            view.removeCard("timer")
                            return
                        }
                        if (temporarilyHidden) {
                            temporarilyHidden = false
                            mainHandler.post { updateVisibility() }
                        }
                        view.updateCard(
                            NowBarCard.Timer(
                                label = intent.getStringExtra(NowBarActions.EXTRA_LABEL) ?: "Timer",
                                remainingText = intent.getStringExtra(NowBarActions.EXTRA_REMAINING) ?: "",
                                isRunning = intent.getBooleanExtra(NowBarActions.EXTRA_IS_PLAYING, true),
                                packageName = intent.getStringExtra(NowBarActions.EXTRA_PACKAGE) ?: ""
                            )
                        )
                        triggerSmartPeek()
                    }

                    NowBarActions.ACTION_CALL_UPDATE -> {
                        val key = intent.getStringExtra(NowBarActions.EXTRA_NOTIF_KEY) ?: return
                        val active = intent.getBooleanExtra(NowBarActions.EXTRA_ACTIVE, false)
                        if (!active) {
                            view.removeCard("call_$key")
                            return
                        }
                        if (temporarilyHidden) {
                            temporarilyHidden = false
                            mainHandler.post { updateVisibility() }
                        }
                        val pi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            intent.getParcelableExtra(NowBarActions.EXTRA_CONTENT_INTENT, PendingIntent::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            intent.getParcelableExtra(NowBarActions.EXTRA_CONTENT_INTENT)
                        }
                        view.updateCard(
                            NowBarCard.Call(
                                notifKey = key,
                                callerName = intent.getStringExtra(NowBarActions.EXTRA_TITLE) ?: "مكالمة جارية",
                                statusText = intent.getStringExtra(NowBarActions.EXTRA_TEXT) ?: "مكالمة نشطة",
                                startTimeMs = intent.getLongExtra(NowBarActions.EXTRA_START_TIME, System.currentTimeMillis()),
                                packageName = intent.getStringExtra(NowBarActions.EXTRA_PACKAGE) ?: "",
                                iconBytes = intent.getByteArrayExtra(NowBarActions.EXTRA_ART_BYTES),
                                contentIntent = pi
                            )
                        )
                        triggerSmartPeek()
                    }

                    NowBarActions.ACTION_LIVE_APP_UPDATE -> {
                        val key = intent.getStringExtra(NowBarActions.EXTRA_NOTIF_KEY) ?: return
                        val pkg = intent.getStringExtra(NowBarActions.EXTRA_PACKAGE) ?: ""
                        val active = intent.getBooleanExtra(NowBarActions.EXTRA_ACTIVE, false)
                        if (!active) {
                            view.removeCard("live_$key")
                            return
                        }
                        if (temporarilyHidden) {
                            temporarilyHidden = false
                            mainHandler.post { updateVisibility() }
                        }
                        val categoryTag = intent.getStringExtra(NowBarActions.EXTRA_CATEGORY_TAG) ?: ""
                        val pi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            intent.getParcelableExtra(NowBarActions.EXTRA_CONTENT_INTENT, PendingIntent::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            intent.getParcelableExtra(NowBarActions.EXTRA_CONTENT_INTENT)
                        }
                        view.updateCard(
                            NowBarCard.LiveApp(
                                notifKey = key,
                                packageName = pkg,
                                appName = intent.getStringExtra(NowBarActions.EXTRA_APP_NAME) ?: pkg,
                                title = intent.getStringExtra(NowBarActions.EXTRA_TITLE) ?: "",
                                text = intent.getStringExtra(NowBarActions.EXTRA_TEXT) ?: "",
                                progress = intent.getIntExtra(NowBarActions.EXTRA_PROGRESS, 0),
                                maxProgress = intent.getIntExtra(NowBarActions.EXTRA_PROGRESS_MAX, 0),
                                hasReply = intent.getBooleanExtra(NowBarActions.EXTRA_HAS_REPLY, false),
                                iconBytes = intent.getByteArrayExtra(NowBarActions.EXTRA_ART_BYTES),
                                otpCode = intent.getStringExtra(NowBarActions.EXTRA_OTP_CODE) ?: "",
                                categoryTag = categoryTag,
                                postedAtMs = intent.getLongExtra(NowBarActions.EXTRA_POSTED_AT, System.currentTimeMillis()),
                                contentIntent = pi,
                                hasMarkRead = intent.getBooleanExtra(NowBarActions.EXTRA_HAS_MARK_READ, false)
                            )
                        )
                        val glow = when {
                            pkg.contains("whatsapp") -> android.graphics.Color.parseColor("#25D366")
                            pkg.contains("telegram") -> android.graphics.Color.parseColor("#2AABEE")
                            categoryTag == "maps" -> android.graphics.Color.parseColor("#34D399")
                            categoryTag == "download" -> android.graphics.Color.parseColor("#38BDF8")
                            categoryTag == "delivery" -> android.graphics.Color.parseColor("#FBBF24")
                            categoryTag == "alarm" -> android.graphics.Color.parseColor("#A78BFA")
                            else -> android.graphics.Color.parseColor("#0A84FF")
                        }
                        view.triggerEdgeGlow(glow)
                        if (autoExpand && !(isKeyguardShowing && hideLockContent && (ctx.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)?.isDeviceLocked == true)) {
                            view.expandIfCollapsed()
                        }
                        if (!isKeyguardShowing) {
                            triggerSmartPeek()
                        } else {
                            updateVisibility()
                        }
                    }

                    NowBarActions.ACTION_ALLOWED_APPS_CHANGED -> {
                        val list = intent.getStringArrayListExtra(NowBarActions.EXTRA_ALLOWED_APPS)
                        if (list != null) {
                            val set = list.toSet()
                            AxDynamicBarHooks.allowedApps = set
                            ctx.getSharedPreferences("nowbar_pos", Context.MODE_PRIVATE)
                                .edit().putStringSet("allowed_apps", set).apply()
                        }
                    }

                    NowBarActions.ACTION_SETTINGS_CHANGED -> {
                        moduleEnabled = intent.getBooleanExtra(NowBarActions.EXTRA_ENABLED, true)
                        showOnHome = intent.getBooleanExtra(NowBarActions.EXTRA_SHOW_ON_HOME, true)
                        showCustomOverlay = intent.getBooleanExtra(NowBarActions.EXTRA_SHOW_CUSTOM_OVERLAY, true)
                        AxDynamicBarHooks.hideLockDuplicates = intent.getBooleanExtra(NowBarActions.EXTRA_HIDE_LOCK_DUPLICATES, true)
                        hideLockContent = intent.getBooleanExtra(NowBarActions.EXTRA_HIDE_LOCK_CONTENT, true)
                        statusBarPill = intent.getBooleanExtra(NowBarActions.EXTRA_STATUS_BAR_PILL, true)
                        aodPeek = intent.getBooleanExtra(NowBarActions.EXTRA_AOD_PEEK, false)
                        chargingOnAod = intent.getBooleanExtra("charging_on_aod", chargingOnAod)
                        hideRomChargingAod = intent.getBooleanExtra("hide_rom_charging_aod", hideRomChargingAod)
                        homeOffsetX = intent.getIntExtra(NowBarActions.EXTRA_HOME_OFFSET_X, homeOffsetX)
                        homeOffsetY = intent.getIntExtra(NowBarActions.EXTRA_HOME_OFFSET_Y, homeOffsetY)
                        edgeRounding = intent.getIntExtra(NowBarActions.EXTRA_EDGE_ROUNDING, edgeRounding)
                        maxWidthPct = intent.getIntExtra(NowBarActions.EXTRA_MAX_WIDTH_PCT, maxWidthPct)
                        maxTextLines = intent.getIntExtra(NowBarActions.EXTRA_MAX_TEXT_LINES, maxTextLines)
                        showAsNotch = intent.getBooleanExtra(NowBarActions.EXTRA_SHOW_AS_NOTCH, showAsNotch)
                        quickAnim = intent.getBooleanExtra(NowBarActions.EXTRA_QUICK_ANIM, quickAnim)
                        springBouncePct = intent.getIntExtra(NowBarActions.EXTRA_SPRING_BOUNCE, springBouncePct)
                        animSpeedPct = intent.getIntExtra(NowBarActions.EXTRA_ANIM_SPEED_PCT, animSpeedPct)
                        glowBorder = intent.getBooleanExtra(NowBarActions.EXTRA_GLOW_BORDER, glowBorder)
                        autoColor = intent.getBooleanExtra(NowBarActions.EXTRA_AUTO_COLOR, autoColor)
                        autoExpand = intent.getBooleanExtra(NowBarActions.EXTRA_AUTO_EXPAND, autoExpand)
                        hideInFg = intent.getBooleanExtra(NowBarActions.EXTRA_HIDE_IN_FG, hideInFg)
                        hideInDnd = intent.getBooleanExtra(NowBarActions.EXTRA_HIDE_IN_DND, hideInDnd)
                        hideInLandscape = intent.getBooleanExtra(NowBarActions.EXTRA_HIDE_IN_LANDSCAPE, hideInLandscape)
                        alwaysShowPill = intent.getBooleanExtra(NowBarActions.EXTRA_ALWAYS_SHOW_PILL, alwaysShowPill)
                        invertTapActions = intent.getBooleanExtra(NowBarActions.EXTRA_INVERT_TAP_ACTIONS, invertTapActions)
                        collapseOnOutside = intent.getBooleanExtra(NowBarActions.EXTRA_COLLAPSE_ON_OUTSIDE, collapseOnOutside)
                        sysChargingEvents = intent.getBooleanExtra(NowBarActions.EXTRA_SYS_CHARGING_EVENTS, sysChargingEvents)
                        splitPillEnabled = intent.getBooleanExtra(NowBarActions.EXTRA_SPLIT_PILL_ENABLED, splitPillEnabled)
                        pillHaptics = intent.getBooleanExtra(NowBarActions.EXTRA_PILL_HAPTICS, pillHaptics)
                        lockPositionDrag = intent.getBooleanExtra(NowBarActions.EXTRA_LOCK_POSITION_DRAG, lockPositionDrag)
                        hideOnShade = intent.getBooleanExtra(NowBarActions.EXTRA_HIDE_ON_SHADE, hideOnShade)
                        homeX = intent.getIntExtra(NowBarActions.EXTRA_HOME_X, homeX)
                        systemEvents = intent.getBooleanExtra(NowBarActions.EXTRA_SYSTEM_EVENTS, systemEvents)
                        showCameraEvent = intent.getBooleanExtra(NowBarActions.EXTRA_SHOW_CAMERA_EVENT, showCameraEvent)
                        sysBtEvents = intent.getBooleanExtra(NowBarActions.EXTRA_SYS_BT_EVENTS, sysBtEvents)
                        sysRingerEvents = intent.getBooleanExtra(NowBarActions.EXTRA_SYS_RINGER_EVENTS, sysRingerEvents)
                        sysBatEvents = intent.getBooleanExtra(NowBarActions.EXTRA_SYS_BAT_EVENTS, sysBatEvents)
                        systemEventSec = intent.getIntExtra(NowBarActions.EXTRA_SYSTEM_EVENT_SEC, systemEventSec).coerceIn(1, 8)
                        collapseDelaySec = intent.getIntExtra(NowBarActions.EXTRA_COLLAPSE_DELAY_SEC, collapseDelaySec).coerceIn(0, 30)
                        eventHideSec = intent.getIntExtra(NowBarActions.EXTRA_EVENT_HIDE_SEC, eventHideSec).coerceIn(0, 30)
                        faceIdHideDs = intent.getIntExtra(NowBarActions.EXTRA_FACEID_HIDE_DS, faceIdHideDs).coerceIn(5, 30)
                        hideFaceText = intent.getBooleanExtra(NowBarActions.EXTRA_HIDE_FACE_TEXT, hideFaceText)
                        faceIdHaptics = intent.getBooleanExtra(NowBarActions.EXTRA_FACEID_HAPTICS, faceIdHaptics)
                        useMonetAccent = intent.getBooleanExtra(NowBarActions.EXTRA_USE_MONET_ACCENT, useMonetAccent)
                        syncRomPrivacy = intent.getBooleanExtra(NowBarActions.EXTRA_SYNC_ROM_PRIVACY, syncRomPrivacy)
                        lockIconMode = intent.getIntExtra(NowBarActions.EXTRA_LOCK_ICON_MODE, lockIconMode).coerceIn(0, 2)
                        smartPrivacyEnabled = intent.getBooleanExtra(NowBarActions.EXTRA_SMART_PRIVACY, smartPrivacyEnabled)
                        AxDynamicBarHooks.hideNativeLockIcon = intent.getBooleanExtra(NowBarActions.EXTRA_HIDE_NATIVE_LOCK, AxDynamicBarHooks.hideNativeLockIcon)
                        faceIdSizeDp = intent.getIntExtra(NowBarActions.EXTRA_FACEID_SIZE_DP, faceIdSizeDp).coerceIn(18, 36)
                        faceIdOffsetY = intent.getIntExtra(NowBarActions.EXTRA_FACEID_OFFSET_Y, faceIdOffsetY).coerceIn(0, 80)
                        faceIdShowLabel = intent.getBooleanExtra(NowBarActions.EXTRA_FACEID_SHOW_LABEL, faceIdShowLabel)
                        miniSizeMode = intent.getIntExtra(NowBarActions.EXTRA_MINI_SIZE_MODE, miniSizeMode).coerceIn(0, 2)
                        applyCameraOverlayAppearance()
                        intent.getStringArrayListExtra(NowBarActions.EXTRA_HIDE_LOCK_APPS)?.let {
                            hideLockApps = it.toSet()
                            ctx.getSharedPreferences("nowbar_pos", Context.MODE_PRIVATE)
                                .edit().putStringSet("hide_lock_apps", hideLockApps).apply()
                        }
                        temporarilyHidden = false
                        lockY = intent.getIntExtra(NowBarActions.EXTRA_LOCK_Y, lockY)
                        homeY = intent.getIntExtra(NowBarActions.EXTRA_HOME_Y, homeY)
                        homeTop = intent.getBooleanExtra(NowBarActions.EXTRA_HOME_TOP, homeTop)
                        ctx.getSharedPreferences("nowbar_pos", Context.MODE_PRIVATE)
                            .edit()
                            .putBoolean("module_enabled", moduleEnabled)
                            .putBoolean("show_custom_overlay", showCustomOverlay)
                            .putBoolean("hide_lock_content", hideLockContent)
                            .putBoolean("status_bar_pill", statusBarPill)
                            .putBoolean("aod_peek", aodPeek)
                            .putBoolean("charging_on_aod", chargingOnAod)
                            .putBoolean("hide_rom_charging_aod", hideRomChargingAod)
                            .putInt("home_offset_x", homeOffsetX)
                            .putInt("home_offset_y", homeOffsetY)
                            .putInt("edge_rounding", edgeRounding)
                            .putInt("max_width_pct", maxWidthPct)
                            .putInt("max_text_lines", maxTextLines)
                            .putBoolean("show_as_notch", showAsNotch)
                            .putBoolean("quick_anim", quickAnim)
                            .putInt("spring_bounce", springBouncePct)
                            .putInt("anim_speed_pct", animSpeedPct)
                            .putBoolean("glow_border", glowBorder)
                            .putBoolean("auto_color", autoColor)
                            .putBoolean("auto_expand", autoExpand)
                            .putBoolean("hide_in_fg", hideInFg)
                            .putBoolean("hide_in_dnd", hideInDnd)
                            .putBoolean("hide_in_landscape", hideInLandscape)
                            .putBoolean("always_show_pill", alwaysShowPill)
                            .putBoolean("invert_tap_actions", invertTapActions)
                            .putBoolean("collapse_on_outside", collapseOnOutside)
                            .putBoolean("sys_charging_events", sysChargingEvents)
                            .putBoolean("split_pill_enabled", splitPillEnabled)
                            .putBoolean("pill_haptics", pillHaptics)
                            .putBoolean("lock_position_drag", lockPositionDrag)
                            .putBoolean("hide_on_shade", hideOnShade)
                            .putBoolean("show_on_home", showOnHome)
                            .putFloat("pill_scale", intent.getFloatExtra(NowBarActions.EXTRA_PILL_SCALE, ctx.getSharedPreferences("nowbar_pos", Context.MODE_PRIVATE).getFloat("pill_scale", 1.0f)).coerceIn(0.80f, 1.20f))
                            .putInt("pill_theme", intent.getIntExtra(NowBarActions.EXTRA_PILL_THEME, ctx.getSharedPreferences("nowbar_pos", Context.MODE_PRIVATE).getInt("pill_theme", 0)).coerceIn(0, 3))
                            .putInt("home_x", homeX)
                            .putBoolean("system_events", systemEvents)
                            .putBoolean("show_camera_event", showCameraEvent)
                            .putBoolean("sys_bt_events", sysBtEvents)
                            .putBoolean("sys_ringer_events", sysRingerEvents)
                            .putBoolean("sys_bat_events", sysBatEvents)
                            .putInt("system_event_sec", systemEventSec)
                            .putInt("collapse_delay_sec", collapseDelaySec)
                            .putInt("event_hide_sec", eventHideSec)
                            .putInt("faceid_hide_ds", faceIdHideDs)
                            .putBoolean("hide_face_text", hideFaceText)
                            .putBoolean("faceid_haptics", faceIdHaptics)
                            .putBoolean("use_monet_accent", useMonetAccent)
                            .putBoolean("sync_rom_privacy", syncRomPrivacy)
                            .putInt("lock_icon_mode", lockIconMode)
                            .putBoolean("smart_privacy", smartPrivacyEnabled)
                            .putBoolean("hide_native_lock", AxDynamicBarHooks.hideNativeLockIcon)
                            .putInt("faceid_size_dp", faceIdSizeDp)
                            .putInt("faceid_offset_y", faceIdOffsetY)
                            .putBoolean("faceid_show_label", faceIdShowLabel)
                            .putInt("mini_size_mode", miniSizeMode)
                            .apply()
                        pillScaleCached = intent.getFloatExtra(NowBarActions.EXTRA_PILL_SCALE, ctx.getSharedPreferences("nowbar_pos", Context.MODE_PRIVATE).getFloat("pill_scale", 1.0f)).coerceIn(0.80f, 1.20f)
                        view.setPillScale(pillScaleCached)
                        pillThemeCached = intent.getIntExtra(NowBarActions.EXTRA_PILL_THEME, ctx.getSharedPreferences("nowbar_pos", Context.MODE_PRIVATE).getInt("pill_theme", 0)).coerceIn(0, 3)
                        view.setPillTheme(pillThemeCached)
                        expandStyle = intent.getIntExtra("expand_style", ctx.getSharedPreferences("nowbar_pos", Context.MODE_PRIVATE).getInt("expand_style", 0)).coerceIn(0, 1)
                        smartProfile = intent.getIntExtra("smart_profile", ctx.getSharedPreferences("nowbar_pos", Context.MODE_PRIVATE).getInt("smart_profile", 0)).coerceIn(0, 3)
                        val spEd = ctx.getSharedPreferences("nowbar_pos", Context.MODE_PRIVATE).edit()
                            .putInt("expand_style", expandStyle)
                            .putInt("smart_profile", smartProfile)
                        for (k in catKeys) {
                            val en = intent.getBooleanExtra("cat_$k", catEnabledMap[k] ?: true)
                            val pl = intent.getIntExtra("cat_${k}_place", catPlaceMap[k] ?: 0).coerceIn(0, 2)
                            catEnabledMap[k] = en
                            catPlaceMap[k] = pl
                            spEd.putBoolean("cat_$k", en).putInt("cat_${k}_place", pl)
                        }
                        spEd.apply()
                        view.setExpandStyle(if (smartProfile == 3) 1 else expandStyle)
                        view.setLockIconMode(lockIconMode)
                        view.setMiniSizeMode(miniSizeMode)
                        view.setAutoCollapseDelayMs(collapseDelaySec * 1000L)
                        view.setUseMonetAccent(useMonetAccent)
                        applyCameraOverlayAppearance()
                        syncRomRuntimeState(ctx, view)
                        view.setSmartPrivacy(smartPrivacyEnabled, hideLockApps)
                        view.setAppearancePrefs(edgeRounding, maxWidthPct, maxTextLines, showAsNotch, quickAnim, autoColor, springBouncePct, animSpeedPct, glowBorder)
                        applyWindowPosition()
                        updateVisibility()
                    }

                    NowBarActions.ACTION_CLEAR_ALL_LIVE -> {
                        val n = view.removeCardsWhere { it.id.startsWith("live_") || it.id.startsWith("call_") }
                        XposedBridge.log("NowBar/TEST: CLEAR_ALL_LIVE removed=$n")
                    }

                    NowBarActions.ACTION_TEST_CLEAR -> {
                        mainHandler.removeCallbacks(chargingFullDismissRunnable)
                        mainHandler.removeCallbacks(testChargingDismissRunnable)
                        testChargingActive = false
                        sysRuns.values.forEach { mainHandler.removeCallbacks(it) }
                        sysRuns.clear()
                        val n = view.removeCardsWhere { true }
                        temporarilyHidden = false
                        smartPeekUntilMs = 0L
                        lastChargingSig = ""
                        updateVisibility()
                        XposedBridge.log("NowBar/TEST: TEST_CLEAR removed=$n")
                    }

                    NowBarActions.ACTION_TEST_CHARGING -> {
                        val pct = intent.getIntExtra(NowBarActions.EXTRA_TEST_LEVEL, 50).coerceIn(0, 100)
                        val fast = intent.getBooleanExtra(NowBarActions.EXTRA_TEST_FAST, false)
                        val cur = if (fast) 3000 else 1000
                        temporarilyHidden = false
                        view.updateCard(
                            NowBarCard.Charging(
                                level = pct,
                                isCharging = true,
                                isFastCharging = fast,
                                statusText = if (pct >= 100) "Full" else if (fast) "Turbo" else "Charging",
                                wattText = if (fast) "33.0W" else "5.0W",
                                voltageText = "4.20V",
                                currentMaText = "${cur}mA",
                                tempText = "31.0\u00B0C",
                                timeLeftText = if (pct < 100) "\u0628\u0627\u0642\u064A 45\u062F" else ""
                            )
                        )
                        triggerSmartPeek(minSec = 10)
                        testChargingActive = true
                        mainHandler.removeCallbacks(testChargingDismissRunnable)
                        mainHandler.postDelayed(testChargingDismissRunnable, 10_000L)
                        updateVisibility()
                        XposedBridge.log("NowBar/TEST: TEST_CHARGING pct=$pct fast=$fast")
                    }

                    NowBarActions.ACTION_TEST_SYSTEM_EVENT -> {
                        val t = intent.getStringExtra(NowBarActions.EXTRA_TITLE) ?: "Test event"
                        val icon = intent.getStringExtra(NowBarActions.EXTRA_TEST_ICON) ?: "bt"
                        showTransientSystemEvent("test_$icon", t, "", icon, overrideSec = 10)
                        XposedBridge.log("NowBar/TEST: TEST_SYSTEM_EVENT icon=$icon")
                    }

                    NowBarActions.ACTION_TEST_FACE_ID -> {
                        val mode = intent.getStringExtra(NowBarActions.EXTRA_CMD) ?: "demo"
                        playCameraFaceIdDemo(mode)
                    }

                    NowBarActions.ACTION_PING_DIAGNOSTICS -> {
                        val dispState = (ctx.getSystemService(Context.DISPLAY_SERVICE) as? android.hardware.display.DisplayManager)
                            ?.getDisplay(Display.DEFAULT_DISPLAY)?.state ?: -1
                        val report = buildString {
                            append("SystemUI Hook: ACTIVE ✓\n")
                            append("Overlay Attached: ${pillView != null}\n")
                            append("Cards Count: ${view.getCardCount()}\n")
                            append("Should Show: $lastShouldShow\n")
                            append("Hide reason: $lastHideReason\n")
                            append("Keyguard: $isKeyguardShowing | Occluded: $isKeyguardOccluded\n")
                            append("Dozing: $isDozing | DozeAmt: $dozeAmount | DispState: $dispState\n")
                            append("ShadeState: $statusBarState | Expanded: $isCardExpanded\n")
                            append("ShadeOpen: $isShadeExpanded | QsOpen: $isQsExpanded | ShadeWin: $isShadeWinExpanded | Hooks: $shadeHooksMatched | FaceHooks: $faceHooksMatched | CanSkip: $canSkipBouncer\n")
                            append("LastFaceEvent: $lastFaceEvent\n")
                            append("HookMap: ${matchedHookTags.joinToString(", ").ifBlank { "default" }}\n")
                            append("Allowed Apps: ${AxDynamicBarHooks.allowedApps.size}\n")
                            append("Last Error: $lastError")
                        }
                        ctx.sendBroadcast(Intent(NowBarActions.ACTION_DIAGNOSTICS_REPLY).apply {
                            setPackage("com.sweet.nowbar")
                            putExtra(NowBarActions.EXTRA_DIAGNOSTICS_TEXT, report)
                        })
                    }
                }
                } catch (t: Throwable) {
                    lastError = "ipcReceiver: ${t.javaClass.simpleName}: ${t.message}"
                    XposedBridge.log("NowBar: $lastError")
                }
            }
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(sysReceiver, sysFilter, Context.RECEIVER_EXPORTED)
            } else {
                context.registerReceiver(sysReceiver, sysFilter)
            }
        } catch (t: Throwable) {
            lastError = "registerSysReceiver: ${t.javaClass.simpleName}: ${t.message}"
            XposedBridge.log("NowBar: $lastError")
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(
                    ipcReceiver,
                    ipcFilter,
                    NowBarActions.PERMISSION_INTERNAL_IPC,
                    null,
                    Context.RECEIVER_EXPORTED
                )
            } else {
                context.registerReceiver(ipcReceiver, ipcFilter, NowBarActions.PERMISSION_INTERNAL_IPC, null)
            }
        } catch (t: Throwable) {
            lastError = "registerIpcReceiver: ${t.javaClass.simpleName}: ${t.message}"
            XposedBridge.log("NowBar: $lastError")
        }
    }

    private fun applyWindowPosition() {
        val wm = windowManager ?: return
        val view = pillView ?: return
        val lp = windowParams ?: return
        if (isReplyFocusActive) return
        runCatching {
            if (isKeyguardShowing) {
                lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                lp.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                lp.x = lockX
                lp.y = lockY
            } else if (statusBarPill) {
                val density = view.resources.displayMetrics.density
                val cutoutRect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    view.rootWindowInsets?.displayCutout?.boundingRects?.firstOrNull()
                } else null
                val cutoutTopPx = cutoutRect?.top ?: 0
                val cutoutBottomPx = cutoutRect?.bottom ?: 0
                val cutoutCenterYPx = if (cutoutBottomPx > cutoutTopPx) {
                    ((cutoutTopPx + cutoutBottomPx) / 2f) - (view.height / 2f)
                } else null
                lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                lp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                lp.x = (homeOffsetX * density).toInt()
                val baseTopPx = cutoutCenterYPx?.toInt()?.coerceAtLeast(0)
                    ?: ((if (showAsNotch) 0 else 6) * density).toInt()
                lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
                lp.y = (baseTopPx + (homeOffsetY * density).toInt()).coerceAtLeast(0)
            } else {
                val density = view.resources.displayMetrics.density
                lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                lp.gravity = if (homeTop) {
                    Gravity.TOP or Gravity.CENTER_HORIZONTAL
                } else {
                    Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                }
                lp.x = homeX + (homeOffsetX * density).toInt()
                lp.y = homeY + (homeOffsetY * density).toInt()
            }
            val curCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) lp.layoutInDisplayCutoutMode else 0
            if (lp.gravity != lastLpGravity || lp.x != lastLpX || lp.y != lastLpY || lp.flags != lastLpFlags || curCutoutMode != lastLpCutoutMode) {
                lastLpGravity = lp.gravity
                lastLpX = lp.x
                lastLpY = lp.y
                lastLpFlags = lp.flags
                lastLpCutoutMode = curCutoutMode
                wm.updateViewLayout(view, lp)
            }
        }
    }

    private fun registerCameraCallback(context: Context) {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
        runCatching {
            cm.registerAvailabilityCallback(object : CameraManager.AvailabilityCallback() {
                override fun onCameraUnavailable(cameraId: String) {
                    if (systemEvents && showCameraEvent && !isKeyguardShowing && !isBiometricScanning && !isBiometricDialogVisible && isDisplayInteractiveAndOn(context)) {
                        mainHandler.post {
                            showTransientSystemEvent("cam", "الكاميرا نشطة", "", "cam")
                        }
                    }
                }
            }, mainHandler)
        }
    }

    private fun registerDisplayListener(context: Context) {
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return
        dm.registerDisplayListener(object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) {}
            override fun onDisplayRemoved(displayId: Int) {}
            override fun onDisplayChanged(displayId: Int) {
                if (displayId == Display.DEFAULT_DISPLAY) {
                    mainHandler.post { updateVisibility() }
                }
            }
        }, mainHandler)
    }

    private fun isDisplayInteractiveAndOn(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (pm?.isInteractive == false) return false
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val state = dm?.getDisplay(Display.DEFAULT_DISPLAY)?.state ?: Display.STATE_ON
        return state != Display.STATE_OFF &&
            state != Display.STATE_DOZE &&
            state != Display.STATE_DOZE_SUSPEND
    }

    private var lastSysSig = ""
    private var lastSysMs = 0L
    private val sysRuns = mutableMapOf<String, Runnable>()

    private fun showTransientSystemEvent(id: String, title: String, subtitle: String, iconType: String, overrideSec: Int = 0) {
        val view = pillView ?: return
        val now = SystemClock.elapsedRealtime()
        val sig = "$id:$title:$subtitle"
        if (overrideSec <= 0 && sig == lastSysSig && now - lastSysMs < 1500L) return
        lastSysSig = sig; lastSysMs = now
        val effSec = if (overrideSec > 0) overrideSec else systemEventSec
        val durMs = effSec * 1000L
        temporarilyHidden = false
        view.updateCard(NowBarCard.SystemEvent(id, title, subtitle, iconType))
        smartPeekUntilMs = now + durMs
        mainHandler.removeCallbacks(smartPeekClearRunnable)
        sysRuns.remove(id)?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable { sysRuns.remove(id); view.removeCard("sys_$id"); updateVisibility() }
        sysRuns[id] = r
        mainHandler.postDelayed(r, durMs + 100L)
        updateVisibility()
    }

    @Suppress("DEPRECATION")
    private fun isTopAppMatchingCard(ctx: Context, view: NowBarPillView): Boolean {
        if (!hideInFg) return false
        val cardPkg = view.getTopCardPackage() ?: return false
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        val topPkg = runCatching { am.getRunningTasks(1)?.firstOrNull()?.topActivity?.packageName }.getOrNull()
        return topPkg == cardPkg
    }

    private fun triggerSmartPeek(minSec: Int = 0) {
        if (!isKeyguardShowing && (showOnHome || statusBarPill)) {
            mainHandler.removeCallbacks(smartPeekClearRunnable)
            if (eventHideSec <= 0) {
                smartPeekUntilMs = Long.MAX_VALUE
            } else {
                val effSec = maxOf(eventHideSec, minSec)
                val durMs = effSec * 1000L
                smartPeekUntilMs = SystemClock.elapsedRealtime() + durMs
                mainHandler.postDelayed(smartPeekClearRunnable, durMs + 100L)
            }
            updateVisibility()
        }
    }

    private fun syncRomRuntimeState(ctx: Context, view: NowBarPillView) {
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        isPowerSave = pm?.isPowerSaveMode ?: false
        view.setPowerSaveMode(isPowerSave)
        val animScale = runCatching {
            android.provider.Settings.Global.getFloat(
                ctx.contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                1.0f
            )
        }.getOrDefault(1.0f)
        view.setRomAnimScale(animScale)
    }

    // Hides the ROM's own charging line on AOD immediately when our AOD charging card is enabled.
    private val romChargeRegex = Regex("""\b\d+(\.\d+)?\s*(w|ma|mv|°c|c)\b""", RegexOption.IGNORE_CASE)
    private fun shouldHideRomChargingText(txt: String): Boolean {
        if (!hideRomChargingAod || !chargingOnAod || !wasChargingPlugged || chargingFullDone) return false
        if (!systemEvents || !sysChargingEvents) return false
        val inAodNow = isDozing || dozeAmount > 0.05f || lastIsAodScreen
        if (!inAodNow) return false
        val low = txt.lowercase()
        return low.contains("charging") || low.contains("charged") || low.contains("full in") ||
            low.contains("until full") || low.contains("fast") || low.contains("rapid") ||
            low.contains("turbo") || low.contains("watt") || low.contains("°c") ||
            txt.contains("⚡") || txt.contains("شحن") || txt.contains("بطارية") ||
            txt.contains("واط") || txt.contains("أمبير") || txt.contains("دقيقة") ||
            txt.contains("ساعة") || txt.contains("متبقي") || romChargeRegex.containsMatchIn(low)
    }

    private fun updateVisibility() {
        val view = pillView ?: return
        val ctx = systemContext ?: view.context
        val km = ctx.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (km != null) {
            isKeyguardShowing = km.isKeyguardLocked
        }
        if (!isKeyguardShowing) {
            isBouncerShowing = false
        } else {
            val kscBouncer = keyguardStateControllerRef?.let { ref ->
                runCatching { XposedHelpers.callMethod(ref, "isPrimaryBouncerShowing") as? Boolean }.getOrNull()
            }
            if (kscBouncer == true) isBouncerShowing = true
        }
        val isLandscape = view.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val displayOn = isDisplayInteractiveAndOn(ctx)
        val dm = ctx.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val dispState = dm?.getDisplay(Display.DEFAULT_DISPLAY)?.state ?: Display.STATE_ON
        val chargingAodActive = chargingOnAod && wasChargingPlugged && systemEvents && sysChargingEvents && !chargingFullDone
        val dozeThresh = if (chargingAodActive) 0.05f else 0.5f
        val isAodScreen = isKeyguardShowing && (
            isDozing || dozeAmount > dozeThresh || (!displayOn && chargingAodActive) ||
                dispState == Display.STATE_DOZE || dispState == Display.STATE_DOZE_SUSPEND
            )
        val isAodOrOff = !displayOn || isAodScreen
        lastIsAodScreen = isAodScreen
        val allowAodPeek = chargingAodActive && isAodScreen && !isBouncerShowing && view.getCardCount() > 0 && !temporarilyHidden

        val hiddenForFg = !isKeyguardShowing && isTopAppMatchingCard(ctx, view)
        val hiddenForDnd = hideInDnd && ((ctx.getSystemService(android.app.NotificationManager::class.java)?.currentInterruptionFilter ?: 1) > 1)
        val hiddenForLockApp = isKeyguardShowing && (view.getTopCardPackage()?.let { hideLockApps.contains(it) } == true)
        val anyShadeOpen = hideOnShade && (isShadeExpanded || isQsExpanded || isShadeWinExpanded || statusBarState == 2)
        val isRealLockScreen = isKeyguardShowing && !isAodOrOff && !isKeyguardOccluded && !isBouncerShowing && !hiddenForLockApp && !anyShadeOpen && !temporarilyHidden
        val isUnlockedStatusBar = !isKeyguardShowing && !isAodOrOff && !anyShadeOpen && !hiddenForFg && !hiddenForDnd && statusBarPill && view.hasStatusBarOngoingCard() && !temporarilyHidden
        val isSmartUnlocked = !isKeyguardShowing && !isAodOrOff && !anyShadeOpen && !hiddenForFg && !hiddenForDnd && (showOnHome || statusBarPill) && !temporarilyHidden &&
            (isCardExpanded || SystemClock.elapsedRealtime() < smartPeekUntilMs)

        val isAlwaysIdlePill = alwaysShowPill && !isKeyguardShowing && !isAodOrOff && !anyShadeOpen && !temporarilyHidden
        val shouldShow = moduleEnabled && showCustomOverlay && smartProfile != 1 && !(hideInLandscape && isLandscape) &&
            (isRealLockScreen || allowAodPeek || isUnlockedStatusBar || isSmartUnlocked || isAlwaysIdlePill)
        lastShouldShow = shouldShow
        lastHideReason = when {
            shouldShow -> "visible"
            !moduleEnabled -> "module disabled"
            !showCustomOverlay -> "overlay disabled"
            smartProfile == 1 -> "smart profile: gaming"
            hideInLandscape && isLandscape -> "landscape"
            view.getCardCount() == 0 && !isAlwaysIdlePill -> "no cards"
            temporarilyHidden -> "dismissed (temporarilyHidden)"
            anyShadeOpen -> "shade/QS open"
            isKeyguardShowing && isAodOrOff -> "AOD or screen off on lock (only charging card allowed)"
            isKeyguardShowing && isBouncerShowing -> "bouncer (PIN)"
            isKeyguardShowing && isKeyguardOccluded -> "keyguard occluded"
            isKeyguardShowing && hiddenForLockApp -> "app hidden on lock"
            isKeyguardShowing -> "lock: other"
            isAodOrOff -> "screen off or AOD"
            hiddenForFg -> "hidden in foreground app"
            hiddenForDnd -> "DND"
            !showOnHome && !statusBarPill -> "home disabled (show_on_home and status_bar_pill both off)"
            statusBarPill && !view.hasStatusBarOngoingCard() && SystemClock.elapsedRealtime() >= smartPeekUntilMs ->
                "home: no ongoing card and peek expired"
            else -> "home: other (sb=$statusBarPill home=$showOnHome peek=${(smartPeekUntilMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)}ms)"
        }
        val unusedIsSmartPop = shouldShow
        view.setAodMode(allowAodPeek && !isRealLockScreen)
        view.setMiniMode(!isKeyguardShowing && !isCardExpanded)

        val kscUnlocked = keyguardStateControllerRef?.let { ref ->
            runCatching { XposedHelpers.callMethod(ref, "canDismissLockScreen") as? Boolean }.getOrNull()
        } ?: false
        if (kscUnlocked) canSkipBouncer = true
        else if (!isKeyguardShowing) canSkipBouncer = false

        val romHidesPrivate = syncRomPrivacy && runCatching {
            android.provider.Settings.Secure.getInt(ctx.contentResolver, "lock_screen_allow_private_notifications", 1) == 0
        }.getOrDefault(false)
        val deviceActuallyLocked = (km?.isDeviceLocked ?: false) && !canSkipBouncer
        val privacyLocked = isKeyguardShowing && (hideLockContent || romHidesPrivate) && deviceActuallyLocked
        view.setPrivacyLocked(privacyLocked)
        updateCameraLockOverlay(isKeyguardShowing && !isKeyguardOccluded && deviceActuallyLocked, displayOn && !isAodScreen)
        mainHandler.removeCallbacks(lockPrivacyPollRunnable)
        if (privacyLocked && displayOn) {
            mainHandler.postDelayed(lockPrivacyPollRunnable, 800L)
        }

        applyWindowPosition()
        view.setAlwaysShowPill(isAlwaysIdlePill)
        view.setInvertTapActions(invertTapActions)
        view.setCollapseOnOutside(collapseOnOutside)
        view.setSplitPillEnabled(splitPillEnabled)
        view.setPillHaptics(if (smartProfile == 3) false else pillHaptics)
        view.setLockPositionDrag(false)
        view.setPillScale(pillScaleCached)
        view.setPillTheme(pillThemeCached)
        view.setExpandStyle(if (smartProfile == 3) 1 else expandStyle)
        view.setProfileDimAlpha(if (smartProfile == 2) 0.52f else 1f)
        view.setCategoryRules(catEnabledMap, catPlaceMap, isKeyguardShowing, smartProfile == 3)
        if (!systemEvents || !sysChargingEvents) {
            view.removeCard("charging")
            wasChargingPlugged = false
            lastChargingSig = ""
            lastChargingAodSig = ""
        }
        view.setAllowedVisible(shouldShow)
        if (!shouldShow) {
            view.closeReplyBox()
        }
    }

    private fun resolveFaceIdAccentColor(context: Context): Int {
        if (useMonetAccent && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                return context.getColor(android.R.color.system_accent1_200)
            }
        }
        return android.graphics.Color.parseColor("#34D17A")
    }

    private fun attachCameraLockOverlay(context: Context, wm: WindowManager) {
        if (cameraLockOverlay != null) return
        val density = context.resources.displayMetrics.density
        val iconView = AppleFaceIdView(context).apply {
            uiScale = (faceIdSizeDp / 24f).coerceIn(0.8f, 1.45f)
            pillColor = android.graphics.Color.BLACK
            accentColor = resolveFaceIdAccentColor(context)
            compactSquareMode = false
            showStatusText = faceIdShowLabel
            setState(AppleFaceIdView.State.LOCKED)
        }
        val root = android.widget.FrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
            addView(iconView, android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_HORIZONTAL or Gravity.TOP
            ))
            visibility = View.GONE
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            2024,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (faceIdOffsetY * density).toInt()
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        runCatching {
            wm.addView(root, lp)
            cameraLockOverlay = root
            cameraLockIcon = iconView
            cameraStatusLabel = null
            cameraLockParams = lp
        }
    }

    private fun applyCameraOverlayAppearance() {
        val overlay = cameraLockOverlay ?: return
        val icon = cameraLockIcon ?: return
        val lp = cameraLockParams ?: return
        val wm = windowManager ?: return
        val density = overlay.resources.displayMetrics.density
        icon.uiScale = (faceIdSizeDp / 24f).coerceIn(0.8f, 1.45f)
        icon.accentColor = resolveFaceIdAccentColor(overlay.context)
        icon.showStatusText = faceIdShowLabel
        lp.y = (faceIdOffsetY * density).toInt()
        runCatching { wm.updateViewLayout(overlay, lp) }
    }

    private fun setCameraStatusLabel(text: String?) {
        val icon = cameraLockIcon ?: return
        icon.showStatusText = faceIdShowLabel
        icon.statusText = if (faceIdShowLabel && !text.isNullOrBlank()) text else null
    }

    private val hideCameraOverlayRunnable = Runnable {
        isShowingBiometricResult = false
        val ov = cameraLockOverlay
        if (ov != null && ov.visibility == View.VISIBLE) {
            ov.animate().cancel()
            ov.animate().alpha(0f).setDuration(180L).withEndAction {
                setCameraStatusLabel(null)
                ov.visibility = View.GONE
                ov.alpha = 1f
            }.start()
        } else {
            setCameraStatusLabel(null)
            ov?.visibility = View.GONE
        }
    }

    private fun onFaceUnlockStopped() {
        if (!isBiometricScanning || isShowingBiometricResult) return
        isBiometricScanning = false
        setCameraStatusLabel(null)
        if (isKeyguardShowing && !bouncerHidesFaceId && !canSkipBouncer) {
            cameraLockIcon?.setState(AppleFaceIdView.State.LOCKED)
            cameraLockOverlay?.visibility = View.VISIBLE
        } else {
            cameraLockOverlay?.visibility = View.GONE
        }
    }

    private fun onFaceUnlockScanning() {
        val overlay = cameraLockOverlay ?: return
        val icon = cameraLockIcon ?: return
        if (!moduleEnabled || (lockIconMode != 0 && lockIconMode != 2)) return
        // Event-driven only: no artificial timeout; strictly follows ROM lockscreen or BiometricPrompt state
        if (!isKeyguardShowing && !isBiometricDialogVisible) return
        if (bouncerHidesFaceId) return
        if (isShowingBiometricResult) return
        if (biometricDialogFailed && isBiometricDialogVisible) return
        if (SystemClock.elapsedRealtime() - lastBiometricFailMs < 500L) return
        isBiometricScanning = true
        mainHandler.removeCallbacks(hideCameraOverlayRunnable)
        overlay.animate().cancel()
        overlay.alpha = 1f
        overlay.visibility = View.VISIBLE
        setCameraStatusLabel("جاري التعرف...")
        icon.setState(AppleFaceIdView.State.SCANNING)
    }

    private fun onFaceUnlockResult(success: Boolean) {
        val overlay = cameraLockOverlay ?: return
        val icon = cameraLockIcon ?: return
        if (!moduleEnabled || (lockIconMode != 0 && lockIconMode != 2)) return
        if (success && isShowingBiometricResult) return
        if (success) {
            val nowMs = SystemClock.elapsedRealtime()
            if (nowMs - lastBiometricSuccessMs < faceSuccessDedupMs) return
            lastBiometricSuccessMs = nowMs
        }
        isBiometricScanning = false
        isShowingBiometricResult = true
        mainHandler.removeCallbacks(hideCameraOverlayRunnable)
        overlay.animate().cancel()
        overlay.alpha = 1f
        overlay.visibility = View.VISIBLE
        if (success) {
            wasPrivacyLockedForCam = false
            lastFaceEvent = "result: SUCCESS"
            setCameraStatusLabel("تم الفتح")
            icon.setState(AppleFaceIdView.State.SUCCESS)
            if (faceIdHaptics) overlay.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
            mainHandler.postDelayed(hideCameraOverlayRunnable, faceIdHideDs * 100L)
        } else {
            lastBiometricFailMs = SystemClock.elapsedRealtime()
            lastFaceEvent = "result: FAILURE"
            lastBiometricSuccessMs = 0L
            setCameraStatusLabel("فشل التعرف")
            icon.setState(AppleFaceIdView.State.FAILURE)
            if (faceIdHaptics) overlay.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            mainHandler.postDelayed({
                isShowingBiometricResult = false
                if (isKeyguardShowing && !isBiometricScanning) {
                    setCameraStatusLabel(null)
                    icon.setState(AppleFaceIdView.State.LOCKED)
                } else if (!isKeyguardShowing) {
                    setCameraStatusLabel(null)
                    overlay.visibility = View.GONE
                }
            }, 900L)
        }
    }

    private fun updateCameraLockOverlay(privacyLocked: Boolean, screenAwake: Boolean) {
        val overlay = cameraLockOverlay ?: return
        val icon = cameraLockIcon ?: return
        val showAtCamera = lockIconMode == 0 || lockIconMode == 2
        if (!showAtCamera || !moduleEnabled) {
            wasPrivacyLockedForCam = privacyLocked
            isShowingBiometricResult = false
            setCameraStatusLabel(null)
            overlay.visibility = View.GONE
            return
        }
        // If user switched to PIN bouncer, immediately clear any stuck scanning label
        if (bouncerHidesFaceId && isBiometricScanning) {
            isBiometricScanning = false
            setCameraStatusLabel(null)
        }
        // Critical fix: NEVER let polling overwrite an active SCANNING/SUCCESS/FAILURE animation
        if (isBiometricScanning || isShowingBiometricResult) return

        mainHandler.removeCallbacks(hideCameraOverlayRunnable)
        if (privacyLocked && screenAwake && isKeyguardShowing && !bouncerHidesFaceId) {
            wasPrivacyLockedForCam = true
            setCameraStatusLabel(null)
            overlay.visibility = View.VISIBLE
            icon.setState(AppleFaceIdView.State.LOCKED)
        } else if (bouncerHidesFaceId) {
            setCameraStatusLabel(null)
            overlay.visibility = View.GONE
        } else if (wasPrivacyLockedForCam && !privacyLocked && screenAwake) {
            onFaceUnlockResult(success = true)
        } else if (!privacyLocked) {
            setCameraStatusLabel(null)
            overlay.visibility = View.GONE
        }
    }

    private fun playCameraFaceIdDemo(mode: String = "demo") {
        val overlay = cameraLockOverlay ?: return
        val icon = cameraLockIcon ?: return
        mainHandler.removeCallbacks(hideCameraOverlayRunnable)
        overlay.visibility = View.VISIBLE
        when (mode) {
            "scan" -> {
                setCameraStatusLabel("جاري الفحص...")
                icon.setState(AppleFaceIdView.State.SCANNING)
                mainHandler.postDelayed(hideCameraOverlayRunnable, 2200L)
            }
            "success" -> {
                setCameraStatusLabel("تم الفتح")
                icon.setState(AppleFaceIdView.State.SUCCESS)
                mainHandler.postDelayed(hideCameraOverlayRunnable, 1800L)
            }
            "failure" -> {
                setCameraStatusLabel("فشل التعرف")
                icon.setState(AppleFaceIdView.State.FAILURE)
                mainHandler.postDelayed(hideCameraOverlayRunnable, 1400L)
            }
            else -> {
                setCameraStatusLabel(null)
                icon.setState(AppleFaceIdView.State.LOCKED)
                mainHandler.postDelayed({
                    setCameraStatusLabel("جاري الفحص...")
                    icon.setState(AppleFaceIdView.State.SCANNING)
                }, 550L)
                mainHandler.postDelayed({
                    setCameraStatusLabel("تم الفتح")
                    icon.setState(AppleFaceIdView.State.SUCCESS)
                }, 1650L)
                mainHandler.postDelayed({
                    setCameraStatusLabel("فشل التعرف")
                    icon.setState(AppleFaceIdView.State.FAILURE)
                }, 2850L)
                mainHandler.postDelayed(hideCameraOverlayRunnable, 4100L)
            }
        }
    }
}
