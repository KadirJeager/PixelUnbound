package com.kadirjeager.pixelunbound.repositories

import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 *  Shared root shell using `FLAG_MOUNT_MASTER` so voice pack repositories,
 *  property setters and [PcsStatusRepository] can inspect root-owned paths safely.
 */
class RootShell {

    @Volatile
    private var _shell: Shell? = null

    private val shell: Shell
        @Synchronized
        get() = _shell ?: Shell.Builder.create().setFlags(Shell.FLAG_MOUNT_MASTER).build().also {
            _shell = it
        }

    suspend fun isRootAvailable(): Boolean = withContext(Dispatchers.IO) {
        val current = shell
        val result = ArrayList<String>()
        current.newJob().add("whoami").to(result).exec()
        val isRoot = current.isRoot || result.firstOrNull()?.trim() == "root"
        if (!isRoot) {
            synchronized(this@RootShell) {
                runCatching { _shell?.close() }
                _shell = null
            }
        }
        isRoot
    }

    /** Runs [command] and collects stdout into the result. */
    fun run(command: String): Shell.Result =
        shell.newJob().add(command).to(ArrayList()).exec()

    /** Copies a file only root can read into [workDirectory] to read it. */
    fun read(path: String, workDirectory: File): ByteArray {
        val copy = File(workDirectory.apply { mkdirs() }, "read.tmp")
        copy.delete()
        val result = run("cat ${q(path)} > ${q(copy.path)} && chmod 644 ${q(copy.path)}")
        if (!result.isSuccess || !copy.isFile) error("Unable to read $path")
        return copy.readBytes().also { copy.delete() }
    }

    companion object {
        fun q(value: String) = "'" + value.replace("'", "'\\''") + "'"
    }

}
