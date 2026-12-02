package com.kadirjeager.pixelunbound.providers

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import androidx.core.net.toUri
import androidx.core.os.bundleOf
import com.kadirjeager.pixelunbound.BuildConfig
import com.kadirjeager.pixelunbound.utils.extensions.callSafely
import kotlin.system.exitProcess

class XposedStateProvider : ContentProvider() {

    companion object {
        private const val METHOD_GET = "get"
        private const val EXTRA_ENABLED = "enabled"

        private val URI_XPOSED_STATE = "content://${BuildConfig.APPLICATION_ID}.xposedstate".toUri()

        fun getXposedEnabled(context: Context): Boolean {
            return try {
                context.contentResolver
                    .callSafely(URI_XPOSED_STATE, METHOD_GET, null, null)
                    ?.getBoolean(EXTRA_ENABLED, false)
            } catch (_: Exception) {
                null
            } ?: false
        }
    }

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        return when (method) {
            METHOD_GET -> bundleOf(EXTRA_ENABLED to isEnabled())
            else -> null
        }.also {
            killAfterDelay()
        }
    }

    private fun isEnabled(): Boolean = false

    private fun killAfterDelay() = Thread {
        Thread.sleep(500L)
        exitProcess(0)
    }.start()

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0

}
