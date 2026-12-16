package com.kadirjeager.pixelunbound.health

/**
 * Constants and preference XML patching helpers for unlocking Pixel Thermometer's
 * Body Temperature Sensor (BTS) in unsupported countries.
 */
object ThermometerBts {

    const val PACKAGE_NAME = "com.google.android.apps.pixel.health"
    const val BTS_ACTIVITY = "$PACKAGE_NAME.thermometer.bts.BTSActivity"
    const val BTS_COMPONENT = "$PACKAGE_NAME/$BTS_ACTIVITY"

    const val DEVICE_CONFIG_NAMESPACE = "device_personalization_services"
    const val FLAG_BTS_ENABLED = "Thermometer__bts_enabled"
    const val STAND_IN_SIM_COUNTRY = "us"

    const val PREFS_PATH = "/data/data/$PACKAGE_NAME/shared_prefs/thermometer.xml"
    const val PREF_KEY_BTS_ACTIVATED = "is_bts_activated"

    private val EXISTING_ENTRY_REGEX = Regex(
        """<boolean\s+name\s*=\s*"$PREF_KEY_BTS_ACTIVATED"\s+value\s*=\s*"(?:true|false)"\s*/>"""
    )
    private val SELF_CLOSING_MAP_REGEX = Regex("""<map\s*/>""")
    private val CLOSING_MAP_REGEX = Regex("""</map>""")

    fun shouldForceBtsEnabled(namespace: String?, name: String?): Boolean =
        namespace == DEVICE_CONFIG_NAMESPACE && name == FLAG_BTS_ENABLED

    /**
     * Updates or inserts `<boolean name="is_bts_activated" value="..." />` inside
     * Pixel Thermometer's `thermometer.xml` SharedPreferences file while preserving
     * any other existing entries.
     */
    fun patchThermometerPrefsXml(existingXml: String?, activated: Boolean): String {
        val entry = """<boolean name="$PREF_KEY_BTS_ACTIVATED" value="$activated" />"""
        val trimmed = existingXml?.trim()
        if (trimmed.isNullOrEmpty() || !trimmed.contains("<map")) {
            return buildDefaultXml(entry)
        }
        if (EXISTING_ENTRY_REGEX.containsMatchIn(trimmed)) {
            return EXISTING_ENTRY_REGEX.replace(trimmed, entry) + "\n"
        }
        if (SELF_CLOSING_MAP_REGEX.containsMatchIn(trimmed)) {
            return SELF_CLOSING_MAP_REGEX.replaceFirst(trimmed, "<map>\n    $entry\n</map>") + "\n"
        }
        if (CLOSING_MAP_REGEX.containsMatchIn(trimmed)) {
            return CLOSING_MAP_REGEX.replaceFirst(trimmed, "    $entry\n</map>") + "\n"
        }
        return buildDefaultXml(entry)
    }

    private fun buildDefaultXml(entry: String): String =
        "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    $entry\n</map>\n"

}
