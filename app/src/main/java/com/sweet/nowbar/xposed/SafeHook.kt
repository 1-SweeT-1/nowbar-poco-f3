package com.sweet.nowbar.xposed

import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers

/**
 * SafeHook helper for safely installing Xposed hooks with robust error handling,
 * class/method presence checks, and moduleEnabled state validation.
 */
object SafeHook {

    /**
     * Safely finds a class and method, installs a hook with try/catch,
     * checks moduleEnabled state and wraps callback execution in try/catch.
     */
    fun hookMethod(
        classLoader: ClassLoader,
        className: String,
        methodName: String,
        vararg parameterTypesAndCallback: Any?
    ) {
        try {
            val clazz = XposedHelpers.findClassIfExists(className, classLoader) ?: return
            
            // Extract the callback object which is expected to be the last argument if it's an XC_MethodHook,
            // or we can wrap all method arguments / handle findAndHookMethod signature.
            // XposedHelpers.findAndHookMethod takes (class, methodName, ...parameterTypes, callback)
            if (parameterTypesAndCallback.isEmpty()) return
            val callbackArg = parameterTypesAndCallback.last()
            if (callbackArg !is XC_MethodHook) {
                // If standard findAndHookMethod is used directly with types
                XposedHelpers.findAndHookMethod(clazz, methodName, *parameterTypesAndCallback)
                return
            }

            val originalCallback = callbackArg
            val wrappedCallback = object : XC_MethodHook(originalCallback.priority) {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    try {
                        if (!NowBarModule.isModuleEnabledStatic()) return
                        XposedHelpers.callMethod(originalCallback, "beforeHookedMethod", param)
                    } catch (t: Throwable) {
                        XposedBridge.log("NowBar: SafeHook error in beforeHookedMethod for $className.$methodName: ${t.message}")
                    }
                }

                override fun afterHookedMethod(param: MethodHookParam) {
                    try {
                        if (!NowBarModule.isModuleEnabledStatic()) return
                        XposedHelpers.callMethod(originalCallback, "afterHookedMethod", param)
                    } catch (t: Throwable) {
                        XposedBridge.log("NowBar: SafeHook error in afterHookedMethod for $className.$methodName: ${t.message}")
                    }
                }
            }

            val types = parameterTypesAndCallback.copyOfRange(0, parameterTypesAndCallback.size - 1)
            val finalArgs = arrayOfNulls<Any>(types.size + 1)
            System.arraycopy(types, 0, finalArgs, 0, types.size)
            finalArgs[finalArgs.size - 1] = wrappedCallback

            XposedHelpers.findAndHookMethod(clazz, methodName, *finalArgs)
        } catch (t: Throwable) {
            XposedBridge.log("NowBar: SafeHook install error for $className.$methodName: ${t.message}")
        }
    }

    /**
     * Safely hooks all methods matching methodName on a class.
     */
    fun hookAllMethods(
        classLoader: ClassLoader,
        className: String,
        methodName: String,
        callback: XC_MethodHook
    ) {
        try {
            val clazz = XposedHelpers.findClassIfExists(className, classLoader) ?: return
            val wrappedCallback = object : XC_MethodHook(callback.priority) {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    try {
                        if (!NowBarModule.isModuleEnabledStatic()) return
                        XposedHelpers.callMethod(callback, "beforeHookedMethod", param)
                    } catch (t: Throwable) {
                        XposedBridge.log("NowBar: SafeHook error in beforeHookedMethod for all methods $className.$methodName: ${t.message}")
                    }
                }

                override fun afterHookedMethod(param: MethodHookParam) {
                    try {
                        if (!NowBarModule.isModuleEnabledStatic()) return
                        XposedHelpers.callMethod(callback, "afterHookedMethod", param)
                    } catch (t: Throwable) {
                        XposedBridge.log("NowBar: SafeHook error in afterHookedMethod for all methods $className.$methodName: ${t.message}")
                    }
                }
            }
            XposedBridge.hookAllMethods(clazz, methodName, wrappedCallback)
        } catch (t: Throwable) {
            XposedBridge.log("NowBar: SafeHook install all methods error for $className.$methodName: ${t.message}")
        }
    }
}
