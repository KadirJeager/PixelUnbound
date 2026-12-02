package com.kadirjeager.pixelunbound.callscreen

import com.kadirjeager.pixelunbound.utils.extensions.serializeProto
import com.kadirjeager.pixelunbound.voicepack.ProtoWire
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy
import java.util.concurrent.Future

/**
 * Preserves the native `ListenableFuture` contract for `dobby-duplex-files`, while treating an
 * empty MDD `ClientFileGroup` (no field `2` `files` entries) as missing.
 */
internal object CallScreenModelFiles {

    const val GROUP = "dobby-duplex-files"

    /** MDD ClientFileGroup.file (repeated bytes / DataFile) */
    private const val FIELD_FILES = 2

    /** Returns true when [bytes] decodes as a protobuf message containing at least one file entry. */
    fun hasFiles(bytes: ByteArray): Boolean =
        ProtoWire.parseOrNull(bytes)?.any {
            it.number == FIELD_FILES && it.wireType == ProtoWire.LENGTH_DELIMITED
        } == true

    /** Wraps [original] in a dynamic proxy implementing [futureType] that nulls empty groups. */
    fun guard(futureType: Class<*>, original: Future<*>, onEmpty: () -> Unit): Any {
        require(futureType.isInterface && Future::class.java.isAssignableFrom(futureType))
        return Proxy.newProxyInstance(futureType.classLoader, arrayOf(futureType)) { proxy, method, args ->
            when {
                method.name == "equals" -> proxy === args?.firstOrNull()
                method.name == "hashCode" -> System.identityHashCode(proxy)
                else -> {
                    val result = try {
                        method.invoke(original, *args.orEmpty())
                    } catch (error: InvocationTargetException) {
                        throw error.targetException
                    }
                    if (method.name != "get" || result == null) {
                        result
                    } else {
                        val bytes = result.serializeProto()
                            ?: error("Unable to serialize ${result.javaClass.name}")
                        if (hasFiles(bytes)) {
                            result
                        } else {
                            onEmpty()
                            null
                        }
                    }
                }
            }
        }
    }

}
