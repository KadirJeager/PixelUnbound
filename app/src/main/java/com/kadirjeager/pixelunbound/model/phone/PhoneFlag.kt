package com.kadirjeager.pixelunbound.model.phone

import com.kadirjeager.pixelunbound.model.FlagPackage

/**
 * Mendel / Phenotype flags tracked or overridden in Google Phone.
 *
 * Flags marked [isPcsManaged] are owned by official PCS (`com.kieronquinn.app.pcs`) in Path B:
 * Pixel Unbound still isolates their holders before PCS registers them so shared defaults never
 * leak, and selectively inspects or layers on top of specific values (e.g. `XATU_MODELS`,
 * `DOBBY_DUPLEX_FILES`, `DOBBY_IS_USER_IN_*`) without overriding PCS's base enable gates.
 */
enum class PhoneFlag(
    val flagPackage: FlagPackage,
    val flag: String,
    val isPcsManaged: Boolean = false
) {
    DOBBY_DUPLEX_FILES(FlagPackage.DIALER_DIRECTBOOT, "45381883", isPcsManaged = true),
    DOBBY_MODELS(FlagPackage.DIALER, "CallScreenI18n__default_manifest_file_flag"),
    DOBBY_DOWNLOAD_PATH(FlagPackage.DIALER_DIRECTBOOT, "45628211", isPcsManaged = true),
    DOBBY_IS_USER_IN_US(FlagPackage.DIALER_DIRECTBOOT, "45628184", isPcsManaged = true),
    DOBBY_IS_USER_IN_UK(FlagPackage.DIALER_DIRECTBOOT, "45628185", isPcsManaged = true),
    DOBBY_IS_USER_IN_JP(FlagPackage.DIALER_DIRECTBOOT, "45633861", isPcsManaged = true),
    DOBBY_IS_USER_IN_CA(FlagPackage.DIALER_DIRECTBOOT, "45645737", isPcsManaged = true), // Uses US
    DOBBY_IS_USER_IN_IE(FlagPackage.DIALER_DIRECTBOOT, "45667116", isPcsManaged = true), // Uses UK
    DOBBY_IS_USER_IN_AU(FlagPackage.DIALER_DIRECTBOOT, "45667117", isPcsManaged = true),
    DOBBY_IS_USER_IN_IN(FlagPackage.DIALER_DIRECTBOOT, "45667118", isPcsManaged = true),
    DOBBY_ENABLE_V57_INDIA(FlagPackage.DIALER_DIRECTBOOT, "45740943", isPcsManaged = true),
    DOBBY_INDIA_PB_FIX(FlagPackage.DIALER_DIRECTBOOT, "45748547", isPcsManaged = true),
    ATLAS_MODELS(FlagPackage.DIALER_DIRECTBOOT, "45413189", isPcsManaged = true),
    BEESLY_MODEL_FILENAME_US(FlagPackage.DIALER_DIRECTBOOT, "45698934", isPcsManaged = true),
    BEESLY_MODEL_FILENAME_UK(FlagPackage.DIALER_DIRECTBOOT, "45727034", isPcsManaged = true),
    BEESLY_IS_USER_IN_US(FlagPackage.DIALER_DIRECTBOOT, "45667177", isPcsManaged = true),
    BEESLY_IS_USER_IN_CA(FlagPackage.DIALER_DIRECTBOOT, "45676588", isPcsManaged = true), // Uses US
    BEESLY_IS_USER_IN_UK(FlagPackage.DIALER_DIRECTBOOT, "45676586", isPcsManaged = true),
    BEESLY_IS_USER_IN_IE(FlagPackage.DIALER_DIRECTBOOT, "45676587", isPcsManaged = true), // Uses US
    BEESLY_IS_USER_IN_AU(FlagPackage.DIALER_DIRECTBOOT, "45676589", isPcsManaged = true), // Uses US
    XATU_MODELS(FlagPackage.DIALER_DIRECTBOOT, "45417183", isPcsManaged = true),
    SHARPIE_ENABLED(FlagPackage.DIALER_DIRECTBOOT, "45684804", isPcsManaged = true),
    DOBBY_ENABLED(FlagPackage.DIALER_DIRECTBOOT, "45624401", isPcsManaged = true), // enableModeSupportsAutoAndManualScreeningInUs
    DOBBY_AGENTIC_ENABLED(FlagPackage.DIALER_DIRECTBOOT, "45770994"),
    DOBBY_GACS_MANUAL_ENABLED(FlagPackage.DIALER_DIRECTBOOT, "45788921"),
    DOBBY_GACS_MANUAL_PROMPT(FlagPackage.DIALER_DIRECTBOOT, "45839370"), // enableGacsManualScreenPrompt (Dialer 248+)
    DOBBY_GACS_FALLBACK_TO_NGCS(FlagPackage.DIALER_DIRECTBOOT, "45882673"), // enableGacsFallbackToNgcs (Dialer 248+)
    ATLAS_ENABLED(FlagPackage.DIALER_DIRECTBOOT, "45413174", isPcsManaged = true),
    BEESLY_ENABLED(FlagPackage.DIALER_DIRECTBOOT, "45629794", isPcsManaged = true),
    BEESLY_ACTIONS_ENABLED(FlagPackage.DIALER_DIRECTBOOT, "45684179", isPcsManaged = true),
    BEESLY_GREETING_ENABLED(FlagPackage.DIALER_DIRECTBOOT, "45722860", isPcsManaged = true),
    NAUTILUS_ENABLED(FlagPackage.DIALER_DIRECTBOOT, "45665235", isPcsManaged = true),
    NAUTILUS_BYPASS_DISCLAIMER_AVAILABILITY(FlagPackage.DIALER_DIRECTBOOT, "45740811"), // enableBypassDisclaimerAvailabilityCheck
    SONIC_ENABLED(FlagPackage.DIALER_DIRECTBOOT, "45408594", isPcsManaged = true),
    XATU_ENABLED(FlagPackage.DIALER_DIRECTBOOT, "45417169", isPcsManaged = true),
    XATU_SODA_LOCALE(FlagPackage.DIALER_DIRECTBOOT, "45417194"), // xatu_soda_locale
    XATU_CONFIDENCE_MAPPING(FlagPackage.DIALER_DIRECTBOOT, "45417195"), // enableConfidenceMappingConfiguration
    XATU_SUPPORTED_SPEECH_VERSIONS(FlagPackage.DIALER_DIRECTBOOT, "45417216"), // lpPreferences
    ATLAS_ALLOWLISTED_PREFIXES(FlagPackage.DIALER_DIRECTBOOT, "45413214"), // <COUNTRY>_<prefix>
    XATU_ALLOWLISTED_PREFIXES(FlagPackage.DIALER_DIRECTBOOT, "45629950"), // xatu_allowlisted_non_tfn_prefixes_per_country
    CALLER_TAG_EXPERIMENT_ID(FlagPackage.DIALER, "caller_tag_experiment_id", isPcsManaged = true),
    FERMAT_ENABLED(FlagPackage.DIALER_DIRECTBOOT, "45661721", isPcsManaged = true),
    FERMAT_GEOFENCE(FlagPackage.DIALER_DIRECTBOOT, "45731943", isPcsManaged = true),
    FERMAT_SUMMARY_LOW_CONFIDENCE_THRESHOLD(FlagPackage.DIALER_DIRECTBOOT, "45741150"), // summaryLowConfidenceThreshold
    FERMAT_LOW_CONFIDENCE_UTTERANCES_THRESHOLD(FlagPackage.DIALER_DIRECTBOOT, "45741151"), // lowConfidenceUtterancesThreshold
    EXPRESSO_ENABLED(FlagPackage.DIALER_DIRECTBOOT, "45664158", isPcsManaged = true),
    EXPRESSO_UI_ENABLED(FlagPackage.DIALER_DIRECTBOOT, "45740418"),
    EXPRESSO_CONTROLLER_ENABLED(FlagPackage.DIALER_DIRECTBOOT, "45776460"),
    PATRICK_ENABLED(FlagPackage.DIALER_DIRECTBOOT, "45727673", isPcsManaged = true),
    PATRICK_PHASE_ONE_ENABLED(FlagPackage.DIALER_DIRECTBOOT, "45661436", isPcsManaged = true),
    PATRICK_PHASE_TWO_ENABLED(FlagPackage.DIALER_DIRECTBOOT, "45684622", isPcsManaged = true),
    PATRICK_PHASE_TWO_ENABLE_REPOSITORY(FlagPackage.DIALER_DIRECTBOOT, "45728331", isPcsManaged = true),
    PATRICK_CONTACTS_YOUR_INFO(FlagPackage.DIALER_DIRECTBOOT, "45767914"), // enableContactsYourInfoFeatureRequestChanges
    CALL_RECORDING_OVERRIDE_ENABLED(FlagPackage.DIALER, "G__use_call_recording_geofence_overrides", isPcsManaged = true),
    CALL_RECORDING_ENABLED(FlagPackage.DIALER, "G__enable_call_recording", isPcsManaged = true),
    CALL_RECORDING_FORCE_OVERRIDE_ENABLED(FlagPackage.DIALER, "G__force_within_call_recording_geofence_value", isPcsManaged = true),
    CALL_RECORDING_CROSBY_ENABLED(FlagPackage.DIALER, "G__force_within_crosby_geofence_value", isPcsManaged = true),
    CALL_RECORDING_FERMAT_DISABLE(FlagPackage.DIALER_DIRECTBOOT, "45730953", isPcsManaged = true),
    CALL_RECORDING_BEEP_AVAILABLE(FlagPackage.DIALER_DIRECTBOOT, "45415795"), // withinBeepSoundAvailableCountriesGeofence
    CALL_SCREEN_I18N_TIDEPODS(FlagPackage.DIALER, "enable_call_screen_i18n_tidepods"),
    ;

    companion object {
        /** Resolves a Dialer flag lookup by package/name, falling back across packages for named flags. */
        fun getOrNull(flagPackage: String, flag: String): PhoneFlag? {
            entries.firstOrNull {
                it.flagPackage.packageName == flagPackage && it.flag == flag
            }?.let { return it }
            // Named flags (`CallScreenI18n__default_manifest_file_flag`, `G__enable_call_recording`,
            // ...) belong to a single experiment, but Dialer reads them from a variety of packages
            // (the Direct Boot and shared variants), so fall back to matching on the name alone.
            // Numeric flags are excluded as their IDs are only unique within a package.
            if (flag.any { it.isLetter() }) {
                return entries.firstOrNull { it.flag == flag }
            }
            return null
        }
    }
}
