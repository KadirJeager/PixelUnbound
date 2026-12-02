package com.kadirjeager.pixelunbound.utils.extensions

import android.annotation.SuppressLint

@SuppressLint("PrivateApi")
fun SystemProperties_getBoolean(key: String, defaultValue: Boolean): Boolean {
    return runCatching {
        val systemProperties = Class.forName("android.os.SystemProperties")
        systemProperties.getMethod("getBoolean", String::class.java, Boolean::class.java)
            .invoke(null, key, defaultValue) as? Boolean ?: defaultValue
    }.getOrDefault(defaultValue)
}

@SuppressLint("PrivateApi")
fun SystemProperties_get(key: String): String? {
    return runCatching {
        val systemProperties = Class.forName("android.os.SystemProperties")
        systemProperties.getMethod("get", String::class.java)
            .invoke(null, key) as? String
    }.getOrNull()
}
