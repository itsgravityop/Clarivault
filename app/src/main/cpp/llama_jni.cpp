#include <jni.h>
#include <android/log.h>
#include <unistd.h>
#include <cstdio>
#include <atomic>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>

#include "llama.h"

#define LOG_TAG "ClarivaultLlama"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {
std::mutex g_mutex;
llama_model* g_model = nullptr;
llama_context* g_ctx = nullptr;
FILE* g_file = nullptr;
std::string g_lastError;
std::string g_modelDesc;
std::atomic<bool> g_cancel{false};
std::atomic<bool> g_backendInited{false};

void unload_locked() {
    if (g_ctx != nullptr) {
        llama_free(g_ctx);
        g_ctx = nullptr;
    }
    if (g_model != nullptr) {
        llama_model_free(g_model);
        g_model = nullptr;
    }
    if (g_file != nullptr) {
        std::fclose(g_file);
        g_file = nullptr;
    }
    g_modelDesc.clear();
}

void ensure_backend() {
    if (!g_backendInited.exchange(true)) {
        llama_backend_init();
    }
}

bool create_context_locked(int nCtx, int nThreads) {
    llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx = static_cast<uint32_t>(nCtx >= 512 ? nCtx : 4096);
    cparams.n_threads = nThreads > 0 ? nThreads : 4;
    cparams.n_threads_batch = cparams.n_threads;
    cparams.n_batch = 256;

    g_ctx = llama_init_from_model(g_model, cparams);
    if (!g_ctx) {
        g_lastError = "Loaded weights, but failed to allocate context (try lowering context size or closing background apps).";
        LOGE("%s", g_lastError.c_str());
        return false;
    }

    char desc[256] = {0};
    if (llama_model_desc(g_model, desc, sizeof(desc)) > 0) {
        g_modelDesc = desc;
    } else {
        g_modelDesc = "GGUF model";
    }
    LOGI("Model ready: %s (ctx=%d, threads=%d)", g_modelDesc.c_str(), cparams.n_ctx, cparams.n_threads);
    return true;
}

std::string to_std_string(JNIEnv* env, jstring jstr) {
    if (!jstr) return "";
    const char* chars = env->GetStringUTFChars(jstr, nullptr);
    if (!chars) return "";
    std::string out(chars);
    env->ReleaseStringUTFChars(jstr, chars);
    return out;
}

// Returns the number of trailing bytes (0..3) that belong to an incomplete UTF-8 sequence.
size_t utf8_incomplete_tail_len(const std::string& s) {
    const size_t n = s.size();
    if (n == 0) return 0;
    size_t back = 0;
    while (back < n && back < 3) {
        const unsigned char b = static_cast<unsigned char>(s[n - 1 - back]);
        if ((b & 0xC0) == 0x80) {
            ++back;
        } else {
            break;
        }
    }
    if (back == n) return 0;
    const size_t leadIdx = n - 1 - back;
    const unsigned char lead = static_cast<unsigned char>(s[leadIdx]);
    size_t expected = 1;
    if ((lead & 0xE0) == 0xC0) expected = 2;
    else if ((lead & 0xF0) == 0xE0) expected = 3;
    else if ((lead & 0xF8) == 0xF0) expected = 4;
    else if ((lead & 0x80) == 0x00) expected = 1;
    else return 0; // stray continuation or invalid lead byte — let UTF-8 decoder replace it

    const size_t have = back + 1;
    return have < expected ? have : 0;
}

// Builds a java.lang.String via String(byte[], "UTF-8") instead of NewStringUTF(),
// preventing Android ART CheckJNI SIGABRT crashes on 4-byte emojis, smart symbols, or split UTF-8.
jstring new_java_utf8_string(
    JNIEnv* env,
    const char* data,
    size_t len,
    jclass cachedStringClass = nullptr,
    jmethodID cachedCtor = nullptr,
    jstring cachedCharset = nullptr
) {
    if (len == 0) return env->NewStringUTF("");
    jbyteArray bytes = env->NewByteArray(static_cast<jsize>(len));
    if (!bytes) {
        if (env->ExceptionCheck()) env->ExceptionClear();
        return env->NewStringUTF("");
    }
    env->SetByteArrayRegion(bytes, 0, static_cast<jsize>(len), reinterpret_cast<const jbyte*>(data));

    jclass stringClass = cachedStringClass ? cachedStringClass : env->FindClass("java/lang/String");
    jmethodID ctor = (cachedCtor && stringClass)
        ? cachedCtor
        : (stringClass ? env->GetMethodID(stringClass, "<init>", "([BLjava/lang/String;)V") : nullptr);
    jstring charset = cachedCharset ? cachedCharset : env->NewStringUTF("UTF-8");

    jstring result = nullptr;
    if (stringClass && ctor && charset) {
        result = static_cast<jstring>(env->NewObject(stringClass, ctor, bytes, charset));
    }
    if (!cachedCharset && charset) env->DeleteLocalRef(charset);
    if (!cachedStringClass && stringClass) env->DeleteLocalRef(stringClass);
    env->DeleteLocalRef(bytes);

    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        return env->NewStringUTF("");
    }
    return result ? result : env->NewStringUTF("");
}

bool contains_ci(const std::string& haystack, const char* needle) {
    if (!needle || !*needle) return false;
    std::string lowerH = haystack;
    for (char& c : lowerH) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    std::string lowerN = needle;
    for (char& c : lowerN) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    return lowerH.find(lowerN) != std::string::npos;
}

std::string format_prompt_for_model(
    const std::string& systemPrompt,
    const std::vector<std::pair<std::string, std::string>>& history,
    const std::string& userPrompt,
    bool disableThinking
) {
    const char* tmpl = g_model ? llama_model_chat_template(g_model, nullptr) : nullptr;
    const std::string tmplStr = tmpl ? std::string(tmpl) : "";

    const bool isGemma = contains_ci(tmplStr, "start_of_turn") || contains_ci(g_modelDesc, "gemma");
    const bool isQwenThinking = !isGemma && (contains_ci(tmplStr, "<think>") || contains_ci(g_modelDesc, "qwen3") || contains_ci(g_modelDesc, "qwen 3"));

    // Keep owned strings alive while llama_chat_message pointers reference them
    std::vector<std::pair<std::string, std::string>> owned;
    if (isGemma) {
        // Gemma 3 / Gemma 2 chat templates fold the system prompt into the first user turn
        bool attachedSystem = false;
        for (const auto& [role, content] : history) {
            std::string mappedRole = (role == "assistant") ? "model" : "user";
            std::string body = content;
            if (!attachedSystem && mappedRole == "user" && !systemPrompt.empty()) {
                body = systemPrompt + "\n\n" + body;
                attachedSystem = true;
            }
            owned.emplace_back(mappedRole, body);
        }
        std::string lastUser = (!attachedSystem && !systemPrompt.empty())
            ? (systemPrompt + "\n\n" + userPrompt)
            : userPrompt;
        owned.emplace_back("user", lastUser);
    } else {
        if (!systemPrompt.empty()) owned.emplace_back("system", systemPrompt);
        for (const auto& [role, content] : history) {
            owned.emplace_back(role == "assistant" ? "assistant" : "user", content);
        }
        owned.emplace_back("user", userPrompt);
    }

    std::vector<llama_chat_message> msgs;
    msgs.reserve(owned.size());
    size_t totalChars = 0;
    for (const auto& [r, c] : owned) {
        msgs.push_back({r.c_str(), c.c_str()});
        totalChars += r.size() + c.size() + 16;
    }

    std::string out;
    if (tmpl != nullptr) {
        std::vector<char> buf(totalChars * 2 + 512, 0);
        int32_t n = llama_chat_apply_template(tmpl, msgs.data(), msgs.size(), true, buf.data(), static_cast<int32_t>(buf.size()));
        if (n > static_cast<int32_t>(buf.size())) {
            buf.resize(static_cast<size_t>(n) + 16, 0);
            n = llama_chat_apply_template(tmpl, msgs.data(), msgs.size(), true, buf.data(), static_cast<int32_t>(buf.size()));
        }
        if (n > 0) {
            out.assign(buf.data(), static_cast<size_t>(n));
        }
    }

    if (out.empty()) {
        if (isGemma) {
            for (const auto& [r, c] : owned) {
                out += "<start_of_turn>" + r + "\n" + c + "<end_of_turn>\n";
            }
            out += "<start_of_turn>model\n";
        } else {
            for (const auto& [r, c] : owned) {
                out += "<|im_start|>" + r + "\n" + c + "<|im_end|>\n";
            }
            out += "<|im_start|>assistant\n";
        }
    }

    // For Qwen 3 / Qwen 3.5 thinking models, prefill an empty think block so casual chat
    // and direct questions emit the final answer immediately instead of stopping mid-thought.
    if (disableThinking && isQwenThinking) {
        if (out.size() >= 8 && out.compare(out.size() - 8, 8, "<think>\n") == 0) {
            out += "\n</think>\n\n";
        } else if (out.size() >= 7 && out.compare(out.size() - 7, 7, "<think>") == 0) {
            out += "\n\n</think>\n\n";
        } else if (!contains_ci(out.substr(out.size() > 32 ? out.size() - 32 : 0), "</think>")) {
            out += "<think>\n\n</think>\n\n";
        }
    }
    return out;
}
} // namespace

extern "C" JNIEXPORT jboolean JNICALL
Java_app_clarivault_ai_LlamaNativeBridge_nativeLoadFromFd(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint fd,
    jint nCtx,
    jint nThreads,
    jboolean useMmap
) {
    std::lock_guard<std::mutex> lock(g_mutex);
    unload_locked();
    g_lastError.clear();
    ensure_backend();

    if (fd < 0) {
        g_lastError = "Invalid file descriptor.";
        return JNI_FALSE;
    }

    int dupFd = ::dup(fd);
    if (dupFd < 0) {
        g_lastError = "Failed to duplicate file descriptor.";
        return JNI_FALSE;
    }

    // Seek to beginning in case Java read magic bytes on the same open file description
    ::lseek(dupFd, 0, SEEK_SET);
    g_file = ::fdopen(dupFd, "rb");
    if (!g_file) {
        ::close(dupFd);
        g_lastError = "Failed to open GGUF stream.";
        return JNI_FALSE;
    }

    llama_model_params mparams = llama_model_default_params();
    mparams.load_mode = (useMmap == JNI_TRUE) ? LLAMA_LOAD_MODE_MMAP : LLAMA_LOAD_MODE_NONE;
    mparams.n_gpu_layers = 0;

    g_model = llama_model_load_from_file_ptr(g_file, mparams);
    if (!g_model && mparams.load_mode == LLAMA_LOAD_MODE_MMAP) {
        // Retry without mmap on filesystems/FDs that reject mmap
        LOGI("Retrying GGUF load with LLAMA_LOAD_MODE_NONE...");
        std::fseek(g_file, 0, SEEK_SET);
        mparams.load_mode = LLAMA_LOAD_MODE_NONE;
        g_model = llama_model_load_from_file_ptr(g_file, mparams);
    }

    if (!g_model) {
        g_lastError = "llama.cpp rejected this GGUF file (corrupt file, vision-only mmproj, or unsupported quantization/architecture).";
        LOGE("%s", g_lastError.c_str());
        unload_locked();
        return JNI_FALSE;
    }

    if (!create_context_locked(nCtx, nThreads)) {
        unload_locked();
        return JNI_FALSE;
    }
    return JNI_TRUE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_app_clarivault_ai_LlamaNativeBridge_nativeLoad(
    JNIEnv* env,
    jobject /* thiz */,
    jstring jModelPath,
    jint nCtx,
    jint nThreads,
    jboolean useMmap
) {
    std::lock_guard<std::mutex> lock(g_mutex);
    unload_locked();
    g_lastError.clear();
    ensure_backend();

    const std::string path = to_std_string(env, jModelPath);
    if (path.empty()) {
        g_lastError = "No GGUF model path provided.";
        return JNI_FALSE;
    }

    llama_model_params mparams = llama_model_default_params();
    mparams.load_mode = (useMmap == JNI_TRUE) ? LLAMA_LOAD_MODE_MMAP : LLAMA_LOAD_MODE_NONE;
    mparams.n_gpu_layers = 0;

    g_model = llama_model_load_from_file(path.c_str(), mparams);
    if (!g_model && mparams.load_mode == LLAMA_LOAD_MODE_MMAP) {
        mparams.load_mode = LLAMA_LOAD_MODE_NONE;
        g_model = llama_model_load_from_file(path.c_str(), mparams);
    }
    if (!g_model) {
        g_lastError = "llama.cpp failed to load model from path.";
        LOGE("%s (%s)", g_lastError.c_str(), path.c_str());
        return JNI_FALSE;
    }

    if (!create_context_locked(nCtx, nThreads)) {
        unload_locked();
        return JNI_FALSE;
    }
    return JNI_TRUE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_app_clarivault_ai_LlamaNativeBridge_nativeGetLastError(JNIEnv* env, jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(g_mutex);
    return new_java_utf8_string(env, g_lastError.data(), g_lastError.size());
}

extern "C" JNIEXPORT jstring JNICALL
Java_app_clarivault_ai_LlamaNativeBridge_nativeGetModelDesc(JNIEnv* env, jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(g_mutex);
    return new_java_utf8_string(env, g_modelDesc.data(), g_modelDesc.size());
}

extern "C" JNIEXPORT void JNICALL
Java_app_clarivault_ai_LlamaNativeBridge_nativeUnload(JNIEnv* /* env */, jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(g_mutex);
    unload_locked();
    LOGI("Model unloaded — RAM released");
}

extern "C" JNIEXPORT void JNICALL
Java_app_clarivault_ai_LlamaNativeBridge_nativeCancel(JNIEnv* /* env */, jobject /* thiz */) {
    g_cancel.store(true);
}

extern "C" JNIEXPORT jstring JNICALL
Java_app_clarivault_ai_LlamaNativeBridge_nativeGenerate(
    JNIEnv* env,
    jobject /* thiz */,
    jstring jSystemPrompt,
    jobjectArray jHistory,
    jstring jUserPrompt,
    jstring jGrammar,
    jint maxTokens,
    jobject callback
) {
    try {
        std::lock_guard<std::mutex> lock(g_mutex);
        if (!g_model || !g_ctx) {
            return env->NewStringUTF("ERROR: Model not loaded");
        }

        g_cancel.store(false);

        const std::string systemPrompt = to_std_string(env, jSystemPrompt);
        const std::string userPrompt = to_std_string(env, jUserPrompt);
        const std::string grammarStr = to_std_string(env, jGrammar);

        std::vector<std::pair<std::string, std::string>> history;
        if (jHistory != nullptr) {
            const jsize len = env->GetArrayLength(jHistory);
            for (jsize i = 0; i + 1 < len; i += 2) {
                auto jRole = static_cast<jstring>(env->GetObjectArrayElement(jHistory, i));
                auto jContent = static_cast<jstring>(env->GetObjectArrayElement(jHistory, i + 1));
                std::string role = to_std_string(env, jRole);
                std::string content = to_std_string(env, jContent);
                if (jRole) env->DeleteLocalRef(jRole);
                if (jContent) env->DeleteLocalRef(jContent);
                if (!content.empty()) history.emplace_back(role, content);
            }
        }

        const std::string prompt = format_prompt_for_model(systemPrompt, history, userPrompt, true);

        const llama_vocab* vocab = llama_model_get_vocab(g_model);
        const int nPromptTokens = -llama_tokenize(
            vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()),
            nullptr, 0, true, true
        );
        if (nPromptTokens <= 0) {
            return env->NewStringUTF("ERROR: Tokenization failed");
        }

        std::vector<llama_token> tokens(static_cast<size_t>(nPromptTokens));
        const int actualTokens = llama_tokenize(
            vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()),
            tokens.data(), static_cast<int32_t>(tokens.size()), true, true
        );
        if (actualTokens <= 0) {
            return env->NewStringUTF("ERROR: Tokenization failed");
        }
        tokens.resize(static_cast<size_t>(actualTokens));

        const int nCtx = static_cast<int>(llama_n_ctx(g_ctx));
        if (static_cast<int>(tokens.size()) > nCtx - 64) {
            const int keepInt = std::max(64, nCtx - 128);
            const size_t keep = static_cast<size_t>(keepInt);
            if (tokens.size() > keep) {
                tokens.erase(tokens.begin(), tokens.end() - static_cast<ptrdiff_t>(keep));
            }
        }

        llama_memory_clear(llama_get_memory(g_ctx), true);

        // Decode prompt in safe chunks of 256 tokens
        const size_t chunkSize = 256;
        for (size_t offset = 0; offset < tokens.size(); offset += chunkSize) {
            if (g_cancel.load()) break;
            const int32_t nChunk = static_cast<int32_t>(std::min(chunkSize, tokens.size() - offset));
            llama_batch batch = llama_batch_get_one(tokens.data() + offset, nChunk);
            if (llama_decode(g_ctx, batch) != 0) {
                return env->NewStringUTF("ERROR: Prefill decode failed");
            }
        }

        llama_sampler* smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
        if (!grammarStr.empty()) {
            llama_sampler* grammarSmpl = llama_sampler_init_grammar(vocab, grammarStr.c_str(), "root");
            if (grammarSmpl) llama_sampler_chain_add(smpl, grammarSmpl);
            // Greedy decoding avoids hallucinated tags/fields during structured JSON extraction.
            llama_sampler_chain_add(smpl, llama_sampler_init_greedy());
        } else {
            llama_sampler_chain_add(smpl, llama_sampler_init_temp(0.6f));
            llama_sampler_chain_add(smpl, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
        }

        jclass cbClass = callback ? env->GetObjectClass(callback) : nullptr;
        jmethodID onTokenMethod = cbClass ? env->GetMethodID(cbClass, "onToken", "(Ljava/lang/String;)V") : nullptr;

        // Cache java.lang.String(byte[], "UTF-8") lookup once for fast, crash-proof UTF-8 conversion
        jclass stringClass = env->FindClass("java/lang/String");
        jmethodID stringCtor = stringClass ? env->GetMethodID(stringClass, "<init>", "([BLjava/lang/String;)V") : nullptr;
        jstring utf8Charset = env->NewStringUTF("UTF-8");

        std::string output;
        std::string pendingUtf8;
        char buf[256];
        const int remainingCtx = std::max(1, nCtx - static_cast<int>(tokens.size()) - 8);
        const int requestedLimit = maxTokens > 0 ? maxTokens : 512;
        const int limit = std::min(requestedLimit, remainingCtx);

        auto emitPiece = [&](const std::string& bytes) -> bool {
            if (!onTokenMethod || !callback || bytes.empty()) return true;
            jstring jPiece = new_java_utf8_string(env, bytes.data(), bytes.size(), stringClass, stringCtor, utf8Charset);
            env->CallVoidMethod(callback, onTokenMethod, jPiece);
            env->DeleteLocalRef(jPiece);
            if (env->ExceptionCheck()) {
                env->ExceptionDescribe();
                env->ExceptionClear();
                return false;
            }
            return true;
        };

        for (int i = 0; i < limit && !g_cancel.load(); ++i) {
            const llama_token next = llama_sampler_sample(smpl, g_ctx, -1);
            if (llama_vocab_is_eog(vocab, next)) break;

            int len = llama_token_to_piece(vocab, next, buf, sizeof(buf), 0, true);
            std::string piece;
            if (len > 0) {
                piece.assign(buf, static_cast<size_t>(len));
            } else if (len < 0) {
                const size_t needed = static_cast<size_t>(-len);
                std::vector<char> big(needed);
                const int len2 = llama_token_to_piece(vocab, next, big.data(), static_cast<int32_t>(needed), 0, true);
                if (len2 > 0) piece.assign(big.data(), static_cast<size_t>(len2));
            }

            if (!piece.empty()) {
                output += piece;
                pendingUtf8 += piece;
                const size_t tail = utf8_incomplete_tail_len(pendingUtf8);
                if (pendingUtf8.size() > tail) {
                    const size_t readyLen = pendingUtf8.size() - tail;
                    const std::string ready = pendingUtf8.substr(0, readyLen);
                    pendingUtf8.erase(0, readyLen);
                    if (!emitPiece(ready)) break;
                }
            }

            llama_token nextArr = next;
            llama_batch batch = llama_batch_get_one(&nextArr, 1);
            if (llama_decode(g_ctx, batch) != 0) break;
        }

        if (!pendingUtf8.empty() && !g_cancel.load()) {
            emitPiece(pendingUtf8);
            pendingUtf8.clear();
        }

        llama_sampler_free(smpl);
        jstring finalResult = new_java_utf8_string(env, output.data(), output.size(), stringClass, stringCtor, utf8Charset);
        if (utf8Charset) env->DeleteLocalRef(utf8Charset);
        if (stringClass) env->DeleteLocalRef(stringClass);
        if (cbClass) env->DeleteLocalRef(cbClass);
        return finalResult;
    } catch (const std::exception& e) {
        LOGE("nativeGenerate exception: %s", e.what());
        const std::string err = std::string("ERROR: ") + e.what();
        return new_java_utf8_string(env, err.data(), err.size());
    } catch (...) {
        LOGE("nativeGenerate unknown exception");
        return env->NewStringUTF("ERROR: Unexpected native generation error");
    }
}
