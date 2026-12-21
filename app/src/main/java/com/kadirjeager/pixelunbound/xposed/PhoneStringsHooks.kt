package com.kadirjeager.pixelunbound.xposed

import android.content.Context
import android.content.res.Resources
import android.content.res.TypedArray
import android.text.Html
import android.util.SparseArray
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_PHONE
import com.kadirjeager.pixelunbound.phonestrings.ArscStringTable
import com.kadirjeager.pixelunbound.phonestrings.PhoneStrings
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.io.File
import java.util.Locale

/**
 * Replaces Phone's English-only strings with bundled translations from [PhoneStrings] across
 * `Resources` and `TypedArray` text accessors.
 *
 * Resource IDs are cached per Dialer version/update in `noBackupFilesDir` and resolved
 * asynchronously on cache miss so Dialer's UI thread never blocks on `Resources.getIdentifier`.
 */
internal object PhoneStringsHooks {

    private const val TAG = "PhoneHooks"
    private const val APP_PACKAGE_ID = 0x7f
    private const val CACHE_FILE_NAME = "pixelunbound_phone_strings_cache.txt"
    private const val CACHE_VERSION = 2

    fun install(context: Context) {
        val locales = context.resources.configuration.locales
        val phoneLocale = if (!locales.isEmpty) locales.get(0) else Locale.getDefault()
        val strings = try {
            PhoneStrings.forLocale(phoneLocale, ::openAsset)
        } catch (error: Exception) {
            log("Phone strings unreadable: $error")
            return
        } ?: run {
            log("No Phone strings for ${phoneLocale.toLanguageTag()}")
            return
        }

        val cacheKey = buildCacheKey(context, strings)
        val cacheFile = runCatching { File(context.noBackupFilesDir, CACHE_FILE_NAME) }.getOrNull()
        val cached = cacheFile?.let { loadCachedTable(it, cacheKey, strings) }
        if (cached != null && cached.size() == 0) {
            log("Phone strings skipped for ${strings.locale.toLanguageTag()} (0 cached IDs)")
            return
        }
        val table = Table(strings, context.resources, cached)

        try {
            if (cached != null) {
                hookTextLookups(table)
                log("Phone strings installed for ${strings.locale.toLanguageTag()} (${cached.size()} cached)")
            } else {
                log("Phone strings resolving ${strings.strings.size} IDs async for ${strings.locale.toLanguageTag()}")
                Thread({
                    runCatching {
                        val built = buildAndSave(context, strings, cacheFile, cacheKey)
                        if (built.table.size() > 0) {
                            table.update(built.table)
                            hookTextLookups(table)
                            log(
                                "Phone strings installed for ${strings.locale.toLanguageTag()} " +
                                    "(${built.table.size()} resolved: ${built.byName} by name, ${built.byArsc} by arsc)"
                            )
                        } else {
                            log("Phone strings: 0/${strings.strings.size} IDs resolved (resource names collapsed); skipped")
                        }
                    }.onFailure { error ->
                        log("Async Phone strings resolution failed: $error")
                    }
                }, "PixelUnbound-PhoneStrings").apply {
                    isDaemon = true
                    start()
                }
            }
        } catch (error: Throwable) {
            log("Phone strings unavailable: $error")
        }
    }

    private fun hookTextLookups(table: Table) {
        val text = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val id = param.args[0] as Int
                if (id ushr 24 != APP_PACKAGE_ID) return
                table.lookup(param.thisObject as Resources, id)?.let { param.result = it }
            }
        }
        XposedBridge.hookMethod(Resources::class.java.getDeclaredMethod("getText", Int::class.java), text)
        XposedBridge.hookMethod(
            Resources::class.java.getDeclaredMethod("getText", Int::class.java, CharSequence::class.java),
            text
        )
        XposedBridge.hookMethod(
            Resources::class.java.getDeclaredMethod("getString", Int::class.java),
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val id = param.args[0] as Int
                    if (id ushr 24 != APP_PACKAGE_ID) return
                    table.lookup(param.thisObject as Resources, id)
                        ?.let { param.result = it.toString() }
                }
            }
        )
        XposedBridge.hookMethod(
            Resources::class.java.getDeclaredMethod("getString", Int::class.java, Array<Any>::class.java),
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val id = param.args[0] as Int
                    if (id ushr 24 != APP_PACKAGE_ID) return
                    val resources = param.thisObject as Resources
                    val value = table.lookup(resources, id) ?: return
                    val arguments = param.args[1] as? Array<*> ?: emptyArray<Any?>()
                    val locales = resources.configuration.locales
                    val locale = if (!locales.isEmpty) locales.get(0) else Locale.getDefault()
                    param.result = String.format(locale, value.toString(), *arguments)
                }
            }
        )
        val typedArray = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val array = param.thisObject as TypedArray
                val resId = array.getResourceId(param.args[0] as Int, 0)
                if (resId ushr 24 != APP_PACKAGE_ID) return
                val translated = table.lookup(array.resources, resId) ?: return
                param.result = if (param.method.name == "getString") translated.toString() else translated
            }
        }
        XposedBridge.hookMethod(TypedArray::class.java.getDeclaredMethod("getText", Int::class.java), typedArray)
        XposedBridge.hookMethod(TypedArray::class.java.getDeclaredMethod("getString", Int::class.java), typedArray)
    }

    private fun buildCacheKey(context: Context, strings: PhoneStrings): String {
        val pkgInfo = runCatching {
            context.packageManager.getPackageInfo(PACKAGE_NAME_PHONE, 0)
        }.getOrNull()
        val versionCode = pkgInfo?.longVersionCode ?: 0L
        val lastUpdate = pkgInfo?.lastUpdateTime ?: 0L
        return "v=$CACHE_VERSION|vc=$versionCode|ut=$lastUpdate|loc=${strings.locale.toLanguageTag()}|n=${strings.strings.size}"
    }

    private fun loadCachedTable(
        cacheFile: File,
        expectedKey: String,
        strings: PhoneStrings
    ): SparseArray<CharSequence>? {
        if (!cacheFile.isFile) return null
        return runCatching {
            val lines = cacheFile.readLines(Charsets.UTF_8)
            if (lines.firstOrNull() != expectedKey) return null
            val array = SparseArray<CharSequence>(lines.size)
            for (i in 1 until lines.size) {
                val line = lines[i]
                val sep = line.indexOf('=')
                if (sep <= 0) continue
                val id = line.substring(0, sep).toIntOrNull() ?: continue
                val name = line.substring(sep + 1)
                val value = strings.strings[name] ?: continue
                array.put(id, styled(value))
            }
            array
        }.getOrNull()
    }

    private class BuildResult(
        val table: SparseArray<CharSequence>,
        val byName: Int,
        val byArsc: Int
    )

    private fun openAsset(path: String) =
        PhoneStringsHooks::class.java.classLoader?.getResourceAsStream("assets/$path")

    private fun buildAndSave(
        context: Context,
        strings: PhoneStrings,
        cacheFile: File?,
        cacheKey: String
    ): BuildResult {
        val resources = context.resources
        var missing = ArrayList<String>()
        val array = SparseArray<CharSequence>(strings.strings.size)
        val mappedIds = HashSet<Int>(strings.strings.size)
        val cacheLines = ArrayList<String>(strings.strings.size + 1).apply { add(cacheKey) }
        strings.strings.forEach { (name, value) ->
            val id = resources.getIdentifier(name, "string", PACKAGE_NAME_PHONE)
            if (id == 0) {
                missing += name
            } else if (mappedIds.add(id)) {
                array.put(id, styled(value))
                cacheLines.add("$id=$name")
            }
        }
        val byName = array.size()
        var byArsc = 0

        if (missing.isNotEmpty()) {
            val englishSource = runCatching { PhoneStrings.englishSource(::openAsset) }.getOrNull()
            val sourceDir = context.applicationInfo?.sourceDir
            val arscByValue = if (englishSource != null && !sourceDir.isNullOrEmpty()) {
                ArscStringTable.fromApk(File(sourceDir), APP_PACKAGE_ID)
            } else {
                emptyMap()
            }
            if (englishSource != null && arscByValue.isNotEmpty()) {
                val stillMissing = ArrayList<String>()
                for (name in missing) {
                    val englishValue = englishSource.strings[name]
                    val candidates = englishValue?.let { arscByValue[it] }
                    if (englishValue == null || candidates.isNullOrEmpty()) {
                        stillMissing += name
                        continue
                    }
                    val selected = ArscStringTable.selectCandidateIds(candidates, englishValue) { id ->
                        runCatching { resources.getString(id) }.getOrNull()
                    }
                    if (selected.isEmpty()) {
                        stillMissing += name
                        continue
                    }
                    val translated = styled(strings.strings[name] ?: continue)
                    for (id in selected) {
                        if (mappedIds.add(id)) {
                            array.put(id, translated)
                            cacheLines.add("$id=$name")
                            byArsc++
                        }
                    }
                }
                missing = stillMissing
            }
        }

        if (array.size() > 0 && missing.isNotEmpty()) {
            log("Phone has no string ${missing.joinToString()}; left out")
        }
        if (cacheFile != null) {
            runCatching {
                cacheFile.parentFile?.mkdirs()
                val tmp = File(cacheFile.parentFile, "${cacheFile.name}.tmp")
                tmp.writeText(cacheLines.joinToString("\n"), Charsets.UTF_8)
                if (!tmp.renameTo(cacheFile)) {
                    cacheFile.writeText(cacheLines.joinToString("\n"), Charsets.UTF_8)
                    tmp.delete()
                }
            }
        }
        return BuildResult(array, byName, byArsc)
    }

    private fun styled(value: String): CharSequence =
        if ('<' in value) Html.fromHtml(value, Html.FROM_HTML_MODE_LEGACY) else value

    private class Table(
        private val strings: PhoneStrings,
        private val appResources: Resources,
        initial: SparseArray<CharSequence>?
    ) {

        @Volatile
        private var ids: SparseArray<CharSequence>? = initial

        fun update(resolved: SparseArray<CharSequence>) {
            ids = resolved
        }

        fun lookup(resources: Resources, id: Int): CharSequence? {
            val table = ids ?: return null
            val translated = table.get(id) ?: return null
            val locales = resources.configuration.locales
            val locale = if (!locales.isEmpty) locales.get(0) else return null
            if (locale.language != strings.locale.language) return null
            if (resources === appResources) return translated
            return translated.takeIf { packageOf(resources, id) == PACKAGE_NAME_PHONE }
        }

        private fun packageOf(resources: Resources, id: Int): String? = try {
            resources.getResourcePackageName(id)
        } catch (_: Resources.NotFoundException) {
            null
        }
    }

    private fun log(message: String) = XposedBridge.log("$TAG: $message")

}
