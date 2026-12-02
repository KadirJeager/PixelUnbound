package com.kadirjeager.pixelunbound.directmycall

import com.kadirjeager.pixelunbound.voicepack.ProtoWire
import com.kadirjeager.pixelunbound.voicepack.ProtoWire.Field
import com.kadirjeager.pixelunbound.voicepack.ProtoWire.LENGTH_DELIMITED
import com.kadirjeager.pixelunbound.voicepack.ProtoWire.VARINT

/**
 * Direct My Call flag transformations that let it listen in the phone's language. Values are
 * rewritten on the protobuf wire format, keeping every other field unchanged.
 */
object DirectMyCallFlags {

    /** DataFileGroup.locale: the languages the model group may be used for. */
    private const val GROUP_LOCALE = 25

    /** SupportedVersions.version: a range of speech pack versions. */
    private const val SUPPORTED_VERSION = 1
    private const val MIN_VERSION = 1
    private const val MAX_VERSION = 2

    /**
     * Returns [group] with [languageTag] added to its supported locales. Phone downloads the group
     * for en-US only and refuses it for a session in another language.
     */
    fun groupWithLocale(group: ByteArray, languageTag: String): ByteArray {
        val fields = ProtoWire.parse(group)
        val present = fields.any {
            it.number == GROUP_LOCALE &&
                it.wireType == LENGTH_DELIMITED &&
                String(it.bytes, Charsets.UTF_8) == languageTag
        }
        if (present) return group
        return ProtoWire.encode(fields + Field(GROUP_LOCALE, LENGTH_DELIMITED, languageTag.toByteArray(Charsets.UTF_8)))
    }

    /**
     * Returns [supported] with an all-versions range `[0, Int.MAX_VALUE]` added. The server lists
     * only English pack versions; packs for other languages can fall outside them and cause
     * `FAILURE_MODELS_NOT_AVAILABLE`.
     */
    fun supportedVersionsWithAny(supported: ByteArray): ByteArray {
        val any = ProtoWire.encode(
            listOf(
                Field(MIN_VERSION, VARINT, 0L),
                Field(MAX_VERSION, VARINT, Int.MAX_VALUE.toLong())
            )
        )
        val fields = ProtoWire.parse(supported)
        if (fields.any {
                it.number == SUPPORTED_VERSION &&
                    it.wireType == LENGTH_DELIMITED &&
                    it.bytes.contentEquals(any)
            }
        ) {
            return supported
        }
        return ProtoWire.encode(fields + Field(SUPPORTED_VERSION, LENGTH_DELIMITED, any))
    }

}
