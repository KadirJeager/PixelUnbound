package com.kadirjeager.pixelunbound.repositories

import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.kadirjeager.pixelunbound.repositories.BaseSettingsRepository.PuSetting
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/**
 * Base contract for reactive SharedPreferences-backed settings repositories.
 */
interface BaseSettingsRepository {

    val sharedPreferences: SharedPreferences

    /** Reactive, synchronous/suspend-capable typed setting wrapper. */
    interface PuSetting<T> {
        suspend fun exists(): Boolean
        fun existsSync(): Boolean
        suspend fun set(value: T)
        suspend fun get(): T
        suspend fun getOrNull(): T?
        suspend fun clear()
        fun setSync(value: T)
        fun getSync(): T
        fun asFlow(): Flow<T>
        fun asFlowNullable(): Flow<T?>
        fun key(): String
        suspend fun serialize(): String?
        suspend fun deserialize(serialized: String)
    }

    /**
     * Helper implementation of [PuSetting] backed by a [StateFlow] and [onSet] callback for
     * previews, tests, or external state bridges.
     */
    class FakePuSetting<T>(
        private val flow: StateFlow<T>,
        private val onSet: (value: T) -> Unit
    ) : PuSetting<T> {

        override fun getSync(): T = flow.value

        override fun asFlow(): Flow<T> = flow

        override fun asFlowNullable(): Flow<T?> {
            throw UnsupportedOperationException("Not implemented")
        }

        override suspend fun set(value: T) = onSet(value)

        override fun setSync(value: T) = onSet(value)

        override suspend fun get(): T = flow.value

        override suspend fun getOrNull(): T? = if (exists()) get() else null

        override suspend fun exists(): Boolean = true

        override fun existsSync(): Boolean = true

        override suspend fun clear() {
            throw UnsupportedOperationException("Not implemented")
        }

        override suspend fun serialize(): String? {
            throw UnsupportedOperationException("Not implemented")
        }

        override suspend fun deserialize(serialized: String) {
            throw UnsupportedOperationException("Not implemented")
        }

        override fun key(): String {
            throw UnsupportedOperationException("Not implemented")
        }

    }

}

/**
 * Shared SharedPreferences settings repository base that works both inside Koin and when
 * instantiated directly with a [android.content.Context] (such as inside Direct Boot providers).
 */
abstract class BaseSettingsRepositoryImpl : BaseSettingsRepository {

    private val scope = MainScope()
    private val onKeyChanged = MutableSharedFlow<String>()

    // This listener needs to stay strongly referenced so SharedPreferences does not GC it.
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        scope.launch {
            delay(100L)
            onKeyChanged.emit(key ?: return@launch)
        }
    }

    @Suppress("UNNECESSARY_SAFE_CALL")
    private val onPrefsChange = callbackFlow {
        sharedPreferences?.registerOnSharedPreferenceChangeListener(listener)
        launch {
            onKeyChanged.collect { key ->
                trySend(key)
            }
        }
        awaitClose {
            sharedPreferences?.unregisterOnSharedPreferenceChangeListener(listener)
        }
        // Start only when an observer subscribes, after the subclass initializes its prefs store.
    }.shareIn(scope, SharingStarted.WhileSubscribed())

    fun boolean(key: String, default: Boolean, onChanged: MutableSharedFlow<String>? = null) =
        PuSettingImpl(
            key,
            default,
            SettingsConverters.SHARED_BOOLEAN,
            onChanged,
            SettingsConverters::serializeDefault,
            SettingsConverters.DESERIALIZE_BOOLEAN
        )

    fun string(key: String, default: String, onChanged: MutableSharedFlow<String>? = null) =
        PuSettingImpl(
            key,
            default,
            SettingsConverters.SHARED_STRING,
            onChanged,
            SettingsConverters::serializeDefault,
            SettingsConverters.DESERIALIZE_STRING
        )

    fun stringSet(key: String, default: Set<String>, onChanged: MutableSharedFlow<String>? = null) =
        PuSettingImpl(
            key,
            default,
            SettingsConverters.SHARED_STRING_SET,
            onChanged,
            SettingsConverters::serializeJson,
            SettingsConverters.DESERIALIZE_STRING_SET
        )

    fun long(key: String, default: Long, onChanged: MutableSharedFlow<String>? = null) =
        PuSettingImpl(
            key,
            default,
            SettingsConverters.SHARED_LONG,
            onChanged,
            SettingsConverters::serializeDefault,
            SettingsConverters.DESERIALIZE_LONG
        )

    fun double(key: String, default: Double, onChanged: MutableSharedFlow<String>? = null) =
        PuSettingImpl(
            key,
            default,
            SettingsConverters.SHARED_DOUBLE,
            onChanged,
            SettingsConverters::serializeDefault,
            SettingsConverters.DESERIALIZE_DOUBLE
        )

    fun float(key: String, default: Float, onChanged: MutableSharedFlow<String>? = null) =
        PuSettingImpl(
            key,
            default,
            SettingsConverters.SHARED_FLOAT,
            onChanged,
            SettingsConverters::serializeDefault,
            SettingsConverters.DESERIALIZE_FLOAT
        )

    fun int(key: String, default: Int, onChanged: MutableSharedFlow<String>? = null) =
        PuSettingImpl(
            key,
            default,
            SettingsConverters.SHARED_INT,
            onChanged,
            SettingsConverters::serializeDefault,
            SettingsConverters.DESERIALIZE_INT
        )

    inline fun <reified T : Enum<T>> enum(
        key: String,
        default: T,
        onChanged: MutableSharedFlow<String>? = null
    ) = PuSettingImpl(
        key,
        default,
        { _, enumKey, enumDefault -> sharedEnum(enumKey, enumDefault) },
        onChanged,
        SettingsConverters::serializeEnum,
        SettingsConverters::deserializeEnum
    )

    private fun shared(key: String, default: Boolean) = readWriteProperty({
        sharedPreferences.getBoolean(key, default)
    }, {
        sharedPreferences.edit().putBoolean(key, it).commit()
    })

    private fun shared(key: String, default: String) = readWriteProperty({
        sharedPreferences.getString(key, default) ?: default
    }, {
        sharedPreferences.edit().putString(key, it).commit()
    })

    private fun shared(key: String, default: Int) = readWriteProperty({
        sharedPreferences.getInt(key, default)
    }, {
        sharedPreferences.edit().putInt(key, it).commit()
    })

    private fun shared(key: String, default: Float) = readWriteProperty({
        sharedPreferences.getFloat(key, default)
    }, {
        sharedPreferences.edit().putFloat(key, it).commit()
    })

    private fun shared(key: String, default: Long) = readWriteProperty({
        sharedPreferences.getLong(key, default)
    }, {
        sharedPreferences.edit().putLong(key, it).commit()
    })

    private fun shared(key: String, default: Double) = readWriteProperty({
        sharedPreferences.getString(key, default.toString())?.toDoubleOrNull() ?: default
    }, {
        sharedPreferences.edit().putString(key, it.toString()).commit()
    })

    private fun shared(key: String, default: Set<String>) = readWriteProperty({
        sharedPreferences.getStringSet(key, default) ?: default
    }, {
        sharedPreferences.edit().putStringSet(key, it).commit()
    })

    object SettingsConverters {
        private val gson: Gson by lazy { Gson() }

        internal val SHARED_INT: (BaseSettingsRepositoryImpl, String, Int) -> ReadWriteProperty<Any?, Int> =
            BaseSettingsRepositoryImpl::shared
        internal val SHARED_STRING: (BaseSettingsRepositoryImpl, String, String) -> ReadWriteProperty<Any?, String> =
            BaseSettingsRepositoryImpl::shared
        internal val SHARED_STRING_SET: (BaseSettingsRepositoryImpl, String, Set<String>) -> ReadWriteProperty<Any?, Set<String>> =
            BaseSettingsRepositoryImpl::shared
        internal val SHARED_BOOLEAN: (BaseSettingsRepositoryImpl, String, Boolean) -> ReadWriteProperty<Any?, Boolean> =
            BaseSettingsRepositoryImpl::shared
        internal val SHARED_FLOAT: (BaseSettingsRepositoryImpl, String, Float) -> ReadWriteProperty<Any?, Float> =
            BaseSettingsRepositoryImpl::shared
        internal val SHARED_LONG: (BaseSettingsRepositoryImpl, String, Long) -> ReadWriteProperty<Any?, Long> =
            BaseSettingsRepositoryImpl::shared
        internal val SHARED_DOUBLE: (BaseSettingsRepositoryImpl, String, Double) -> ReadWriteProperty<Any?, Double> =
            BaseSettingsRepositoryImpl::shared

        internal val DESERIALIZE_INT = { input: String -> input.toIntOrNull() }
        internal val DESERIALIZE_STRING = { input: String -> input }
        internal val DESERIALIZE_STRING_SET = { input: String ->
            val typeToken = object : TypeToken<Set<String>>() {}.type
            gson.fromJson<Set<String>>(input, typeToken)
        }
        internal val DESERIALIZE_BOOLEAN = { input: String -> input.toBooleanStrictOrNull() }
        internal val DESERIALIZE_FLOAT = { input: String -> input.toFloatOrNull() }
        internal val DESERIALIZE_LONG = { input: String -> input.toLongOrNull() }
        internal val DESERIALIZE_DOUBLE = { input: String -> input.toDoubleOrNull() }

        internal fun <T> serializeDefault(value: T?): String? = value?.toString()

        internal fun <T> serializeJson(value: T?): String? = gson.toJson(value)

        inline fun <reified T : Enum<T>> serializeEnum(value: T?): String? = value?.name

        inline fun <reified T : Enum<T>> deserializeEnum(value: String): T? = try {
            enumValueOf<T>(value)
        } catch (_: Exception) {
            null
        }
    }

    inner class PuSettingImpl<T>(
        private val key: String,
        private val default: T,
        shared: (BaseSettingsRepositoryImpl, String, T) -> ReadWriteProperty<Any?, T>,
        private val onChange: MutableSharedFlow<String>? = null,
        private val serializeImpl: (T?) -> String?,
        private val deserializeImpl: (String) -> T?
    ) : PuSetting<T> {

        private var rawSetting by shared(this@BaseSettingsRepositoryImpl, key, default)

        override suspend fun exists(): Boolean = withContext(Dispatchers.IO) {
            sharedPreferences.contains(key)
        }

        /** Should only be used when suspending is unavailable (e.g. ContentProvider calls). */
        override fun existsSync(): Boolean = runBlocking { exists() }

        override suspend fun set(value: T) {
            withContext(Dispatchers.IO) {
                rawSetting = value
                onChange?.emit(key)
            }
        }

        override fun setSync(value: T) {
            rawSetting = value
            onChange?.tryEmit(key)
        }

        override suspend fun get(): T = withContext(Dispatchers.IO) {
            rawSetting ?: default
        }

        override suspend fun getOrNull(): T? = if (exists()) get() else null

        /** Should only be used when suspending is unavailable (e.g. ContentProvider calls). */
        override fun getSync(): T = runBlocking { get() }

        override suspend fun clear() {
            withContext(Dispatchers.IO) {
                sharedPreferences.edit().remove(key).commit()
            }
        }

        override fun asFlow(): Flow<T> = onPrefsChange
            .onSubscription { emit(key) }
            .mapNotNull { changedKey ->
                if (changedKey == key) rawSetting ?: default else null
            }.flowOn(Dispatchers.IO)

        override fun asFlowNullable(): Flow<T?> = onPrefsChange
            .onSubscription { if (exists()) emit(key) }
            .mapNotNull { changedKey ->
                if (changedKey == key) rawSetting ?: default else null
            }.flowOn(Dispatchers.IO)

        override fun key(): String = key

        override suspend fun serialize(): String? {
            val value = if (exists()) get() else null
            return serializeImpl(value)
        }

        override suspend fun deserialize(serialized: String) {
            val value = deserializeImpl(serialized)
            if (value != null) {
                set(value)
            }
        }

    }

    inline fun <reified T : Enum<T>> sharedEnum(
        key: String,
        default: T
    ): ReadWriteProperty<Any?, T> {
        return object : ReadWriteProperty<Any?, T> {
            override operator fun getValue(thisRef: Any?, property: KProperty<*>): T {
                val stored = sharedPreferences.getString(key, default.name) ?: return default
                return enumValues<T>().firstOrNull { it.name == stored } ?: default
            }

            override operator fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
                sharedPreferences.edit().putString(key, value.name).commit()
            }
        }
    }

    protected inline fun <T> readWriteProperty(
        crossinline getValue: () -> T,
        crossinline setValue: (T) -> Unit
    ): ReadWriteProperty<Any?, T> {
        return object : ReadWriteProperty<Any?, T> {
            override operator fun getValue(thisRef: Any?, property: KProperty<*>): T = getValue.invoke()

            override operator fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
                setValue.invoke(value)
            }
        }
    }

}

suspend fun PuSetting<Boolean>.invert() {
    set(!get())
}

suspend fun PuSetting<Int>.increment(by: Int = 1) {
    set(get() + by)
}
