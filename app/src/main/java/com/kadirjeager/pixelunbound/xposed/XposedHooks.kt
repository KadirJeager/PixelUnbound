package com.kadirjeager.pixelunbound.xposed

import android.util.Log
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam
import java.lang.reflect.Member

interface XposedHooks {

    val tag: String

    fun hook(loadPackageParam: LoadPackageParam)

    fun log(message: String) {
        Log.d(tag, message)
        XposedBridge.log("$tag: $message")
    }

    /**
     *  Runs [member] in the interpreter so small methods it calls are invoked rather than
     *  inlined, ensuring hooks on those methods still fire.
     *
     *  Supports both LSPosed's `boolean deoptimizeMethod(Member)` and forks such as Vector
     *  that expose `void deoptimizeMethod(Member)`.
     */
    fun deoptimize(member: Member) {
        if (!invokeDeoptimizeMethod(XposedBridge::class.java, member)) {
            log("Unable to deoptimize $member")
        }
    }

    fun getCallingInformation(offset: Int = 0): Triple<String, String, List<String>>? {
        val stackTrace = Thread.currentThread().stackTrace
        val classList = stackTrace.map { it.className }
        val callerIndex = (stackTrace.indexOfFirst {
            it.fileName == "PG"
        }.takeIf { it >= 0 } ?: return null) + offset
        val caller = stackTrace.getOrNull(callerIndex) ?: return null
        return Triple(caller.className, caller.methodName, classList)
    }

}

internal fun invokeDeoptimizeMethod(bridgeClass: Class<*>, member: Member): Boolean =
    runCatching {
        val method = bridgeClass.getMethod("deoptimizeMethod", Member::class.java)
        val result = method.invoke(null, member)
        when (method.returnType) {
            Void.TYPE -> true
            Boolean::class.javaPrimitiveType, Boolean::class.javaObjectType -> result == true
            else -> false
        }
    }.getOrDefault(false)
