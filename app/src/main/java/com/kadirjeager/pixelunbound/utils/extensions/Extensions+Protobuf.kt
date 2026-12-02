package com.kadirjeager.pixelunbound.utils.extensions

import java.lang.reflect.Method
import java.util.Collections

private val protoSerializers = Collections.synchronizedMap(HashMap<Class<*>, Method?>())

/**
 *  Generic Protobuf parser which takes the type of the Protobuf message and parses it using
 *  reflection.
 */
fun ByteArray.reflectParseProto(protoClass: Class<*>): Any? {
    val defaultInstance = protoClass.fields.first { it.type == protoClass }.get(null)
    val parent = protoClass.superclass
    val creator = parent.methods.first {
        it.parameterCount == 5 && it.parameterTypes.first() == parent
    }
    val defaultCreator = creator.parameterTypes.last().let {
        it.fields.first { f -> f.type == it }.get(null)
    }
    return creator.invoke(null, defaultInstance, this, 0, this.size, defaultCreator)
}

/** Serializes any protobuf-lite message instance via its zero-arg `toByteArray()` method. */
fun Any.serializeProto(): ByteArray? {
    val method = protoSerializers.getOrPut(javaClass) {
        javaClass.methods.singleOrNull {
            it.parameterCount == 0 && it.returnType == ByteArray::class.java
        }?.apply { isAccessible = true }
    } ?: return null
    return method.invoke(this) as? ByteArray
}
