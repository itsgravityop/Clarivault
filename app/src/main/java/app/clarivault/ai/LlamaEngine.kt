package app.clarivault.ai

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import app.clarivault.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun interface LlamaTokenCallback {
    fun onToken(piece: String)
}

/**
 * Low-level JNI bridge matching `app/src/main/cpp/llama_jni.cpp`.
 */
object LlamaNativeBridge {
    val isAvailable: Boolean = runCatching {
        if (!BuildConfig.LLAMA_NATIVE_ENABLED) return@runCatching false
        System.loadLibrary("clarivault_llama")
        true
    }.getOrDefault(false)

    external fun nativeLoadFromFd(fd: Int, nCtx: Int, nThreads: Int, useMmap: Boolean): Boolean
    external fun nativeLoad(modelPath: String, nCtx: Int, nThreads: Int, useMmap: Boolean): Boolean
    external fun nativeGetLastError(): String
    external fun nativeGetModelDesc(): String
    external fun nativeUnload()
    external fun nativeCancel()
    external fun nativeGenerate(
        systemPrompt: String,
        history: Array<String>,
        userPrompt: String,
        grammar: String?,
        maxTokens: Int,
        callback: LlamaTokenCallback?
    ): String
}

/**
 * High-level Kotlin facade over llama.cpp JNI.
 * Opens Android SAF `content://` URIs directly via ParcelFileDescriptor (no duplicate 3 GB copy!).
 */
class LlamaEngine(private val context: Context) {
    val isNativeReady: Boolean get() = LlamaNativeBridge.isAvailable

    var activeModelDesc: String = ""
        private set

    fun validateGgufUri(uri: Uri): Result<Unit> = runCatching {
        val header = ByteArray(4)
        val read = context.contentResolver.openInputStream(uri)?.use { it.read(header) } ?: -1
        if (read < 4 || String(header, Charsets.US_ASCII) != "GGUF") {
            throw IllegalArgumentException("Selected file does not have a valid GGUF header.")
        }
    }

    suspend fun loadModelUri(
        modelUriString: String,
        contextTokens: Int = 4096,
        useMmap: Boolean = true
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!isNativeReady) {
            return@withContext Result.failure(
                IllegalStateException("Native llama.cpp engine is not enabled in this build.")
            )
        }
        if (modelUriString.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Pick a .gguf model file in Settings first.")
            )
        }
        val uri = Uri.parse(modelUriString)
        val threads = (Runtime.getRuntime().availableProcessors() - 2).coerceIn(2, 6)

        val ok = if (uri.scheme == "content") {
            val pfd: ParcelFileDescriptor = context.contentResolver.openFileDescriptor(uri, "r")
                ?: return@withContext Result.failure(
                    IllegalStateException("Cannot open GGUF file. Please pick it again in Settings.")
                )
            pfd.use {
                // nativeLoadFromFd duplicates the fd and owns the duplicated FILE* until unload().
                LlamaNativeBridge.nativeLoadFromFd(it.fd, contextTokens, threads, useMmap)
            }
        } else {
            val path = uri.path ?: modelUriString
            LlamaNativeBridge.nativeLoad(path, contextTokens, threads, useMmap)
        }

        if (ok) {
            activeModelDesc = LlamaNativeBridge.nativeGetModelDesc()
            Result.success(activeModelDesc)
        } else {
            val err = LlamaNativeBridge.nativeGetLastError().ifBlank {
                "Could not load GGUF model."
            }
            Result.failure(IllegalStateException(err))
        }
    }

    suspend fun generate(
        systemPrompt: String,
        history: List<Pair<String, String>> = emptyList(),
        userPrompt: String,
        grammar: String? = null,
        maxTokens: Int = 512,
        onToken: (String) -> Unit
    ): String = withContext(Dispatchers.IO) {
        if (!isNativeReady) return@withContext ""
        val flatHistory = history.flatMap { listOf(it.first, it.second) }.toTypedArray()
        LlamaNativeBridge.nativeGenerate(
            systemPrompt = systemPrompt,
            history = flatHistory,
            userPrompt = userPrompt,
            grammar = grammar,
            maxTokens = maxTokens,
            callback = LlamaTokenCallback { piece -> onToken(piece) }
        )
    }

    fun cancel() {
        if (isNativeReady) LlamaNativeBridge.nativeCancel()
    }

    fun unload() {
        activeModelDesc = ""
        if (isNativeReady) LlamaNativeBridge.nativeUnload()
    }
}
