package com.kadirjeager.pixelunbound.voicepack

import android.content.Context
import android.content.res.Resources
import java.security.MessageDigest
import java.util.Locale

/** Loads voice pack translation JSON assets shipped under `assets/<feature>/`. */
object VoicePackTranslations {

    class Asset(val name: String, val translation: VoicePackTranslation, val hash: String)

    fun phoneLocale(): Locale =
        Resources.getSystem().configuration.locales.takeIf { !it.isEmpty }?.get(0) ?: Locale.getDefault()

    fun forPhone(context: Context, pack: VoicePack): Asset? = forPhone(context, pack.assetDirectory)

    fun forPhone(context: Context, directory: String): Asset? = forLocale(context, directory, phoneLocale())

    fun forLocale(context: Context, pack: VoicePack, locale: Locale): Asset? =
        forLocale(context, pack.assetDirectory, locale)

    /** Returns the translation asset matching [locale] under `assets/[directory]`, or null. */
    fun forLocale(context: Context, directory: String, locale: Locale): Asset? {
        val names = context.assets.list(directory).orEmpty().filter { it.endsWith(".json") }
        val name = listOf("${locale.toLanguageTag()}.json", "${locale.language}.json")
            .firstOrNull { it in names } ?: return null
        val bytes = context.assets.open("$directory/$name").use { it.readBytes() }
        val translation = VoicePackTranslation.parse(bytes.inputStream().reader(Charsets.UTF_8))
        if (translation.locale.language != locale.language) return null
        return Asset(name, translation, sha256(bytes))
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

}
