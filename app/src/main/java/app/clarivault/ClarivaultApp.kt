package app.clarivault

import android.app.Application
import app.clarivault.ai.LlamaEngine
import app.clarivault.ai.LocalAiController
import app.clarivault.data.SettingsStore
import app.clarivault.data.VaultIndexDb
import app.clarivault.data.VaultRepository
import java.io.File

class ClarivaultApp : Application() {
    lateinit var settingsStore: SettingsStore
        private set
    lateinit var vaultIndexDb: VaultIndexDb
        private set
    lateinit var vaultRepository: VaultRepository
        private set
    lateinit var aiController: LocalAiController
        private set

    override fun onCreate() {
        super.onCreate()
        installOfflineCrashLog()
        settingsStore = SettingsStore(this)
        vaultIndexDb = VaultIndexDb(this)
        vaultRepository = VaultRepository(this, vaultIndexDb)
        aiController = LocalAiController(LlamaEngine(this), vaultIndexDb)
    }

    /** Saves any unexpected crash stack trace locally so it can be inspected without ADB or internet. */
    private fun installOfflineCrashLog() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val file = File(filesDir, CRASH_LOG_FILE)
                file.writeText(
                    "Thread: ${thread.name}\n\n${throwable.stackTraceToString()}",
                    Charsets.UTF_8
                )
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun readAndClearCrashLog(): String? {
        val file = File(filesDir, CRASH_LOG_FILE)
        return if (file.exists()) {
            val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
            text
        } else null
    }

    fun clearCrashLog() {
        runCatching { File(filesDir, CRASH_LOG_FILE).delete() }
    }

    companion object {
        private const val CRASH_LOG_FILE = "last_crash.txt"
    }
}
