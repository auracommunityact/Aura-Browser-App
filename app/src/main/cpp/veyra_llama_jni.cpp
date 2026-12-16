#include <jni.h>
#include <android/log.h>

#include "llama.h"
#include "ggml.h"

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cstdint>
#include <cstring>
#include <mutex>
#include <random>
#include <string>
#include <vector>

#ifndef VEYRA_LLAMA_CPP_COMMIT
#define VEYRA_LLAMA_CPP_COMMIT "04eb4c446d22b63449d5dc41c038987d4d8cc3a6"
#endif

#define LOG_TAG "VeyraLlamaJni"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

struct EngineState {
    llama_model * model = nullptr;
    llama_context * ctx = nullptr;
    int32_t n_ctx = 2048;
    int32_t n_batch = 256;
    int32_t n_threads = 4;
    std::string architecture;
    std::string description;
    uint64_t n_params = 0;
    uint64_t model_size_bytes = 0;
};

std::mutex g_engine_mutex;
std::mutex g_error_mutex;
std::string g_last_error;
std::atomic<bool> g_backend_initialized{false};
std::atomic<bool> g_cancel_requested{false};

void set_last_error(const std::string & msg) {
    std::lock_guard<std::mutex> lock(g_error_mutex);
    g_last_error = msg;
}

std::string get_last_error() {
    std::lock_guard<std::mutex> lock(g_error_mutex);
    return g_last_error;
}

void destroy_engine_unlocked(EngineState * state) {
    if (state == nullptr) return;
    if (state->ctx != nullptr) {
        llama_free(state->ctx);
        state->ctx = nullptr;
    }
    if (state->model != nullptr) {
        llama_model_free(state->model);
        state->model = nullptr;
    }
    delete state;
}

std::string read_jstring(JNIEnv * env, jstring jstr) {
    if (jstr == nullptr) return {};
    const char * chars = env->GetStringUTFChars(jstr, nullptr);
    if (chars == nullptr) return {};
    std::string result(chars);
    env->ReleaseStringUTFChars(jstr, chars);
    return result;
}

std::string format_prompt(
    llama_model * model,
    const std::string & architecture,
    const std::string & system_prompt,
    const std::string & user_prompt
) {
    const char * tmpl = llama_model_chat_template(model, nullptr);
    const bool is_gemma4 = (architecture == "gemma4") ||
        (tmpl != nullptr && std::strstr(tmpl, "<|turn>") != nullptr);

    if (is_gemma4) {
        // Verified Gemma 4 turn format from llama.cpp common/chat.cpp & llama-vocab.cpp
        std::string out;
        if (!system_prompt.empty()) {
            out += "<|turn>system\n" + system_prompt + "<turn|>\n";
        }
        out += "<|turn>user\n" + user_prompt + "<turn|>\n<|turn>model\n";
        return out;
    }

    if (tmpl != nullptr && tmpl[0] != '\0') {
        std::vector<llama_chat_message> messages;
        if (!system_prompt.empty()) {
            messages.push_back({"system", system_prompt.c_str()});
        }
        messages.push_back({"user", user_prompt.c_str()});

        const int32_t needed = llama_chat_apply_template(
            tmpl,
            messages.data(),
            messages.size(),
            true,
            nullptr,
            0
        );
        if (needed > 0) {
            std::vector<char> buf(static_cast<size_t>(needed) + 1, '\0');
            const int32_t written = llama_chat_apply_template(
                tmpl,
                messages.data(),
                messages.size(),
                true,
                buf.data(),
                static_cast<int32_t>(buf.size())
            );
            if (written > 0) {
                return std::string(buf.data(), static_cast<size_t>(written));
            }
        }
    }

    std::string out;
    if (!system_prompt.empty()) {
        out += "<|turn>system\n" + system_prompt + "<turn|>\n";
    }
    out += "<|turn>user\n" + user_prompt + "<turn|>\n<|turn>model\n";
    return out;
}

void emit_token_bytes(JNIEnv * env, jobject callback, jmethodID on_token_method, const std::string & piece) {
    if (piece.empty() || callback == nullptr || on_token_method == nullptr) return;
    jbyteArray arr = env->NewByteArray(static_cast<jsize>(piece.size()));
    if (arr == nullptr) return;
    env->SetByteArrayRegion(arr, 0, static_cast<jsize>(piece.size()), reinterpret_cast<const jbyte *>(piece.data()));
    env->CallVoidMethod(callback, on_token_method, arr);
    env->DeleteLocalRef(arr);
}

} // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_example_ai_nativebridge_VeyraLlamaNative_nativeInitBackend(JNIEnv * /*env*/, jobject /*thiz*/) {
    bool expected = false;
    if (g_backend_initialized.compare_exchange_strong(expected, true)) {
        llama_backend_init();
        LOGI("llama_backend_init succeeded (commit %s)", VEYRA_LLAMA_CPP_COMMIT);
    }
    return JNI_TRUE;
}

JNIEXPORT jstring JNICALL
Java_com_example_ai_nativebridge_VeyraLlamaNative_nativeGetRuntimeInfo(JNIEnv * env, jobject /*thiz*/) {
    if (!g_backend_initialized.load()) {
        Java_com_example_ai_nativebridge_VeyraLlamaNative_nativeInitBackend(env, nullptr);
    }
    const char * sys_info = llama_print_system_info();
    std::string info = "llama.cpp commit: ";
    info += VEYRA_LLAMA_CPP_COMMIT;
    info += "\npage_size_alignment: 16KB";
    info += "\nsystem_info: ";
    info += (sys_info != nullptr ? sys_info : "unavailable");
    return env->NewStringUTF(info.c_str());
}

JNIEXPORT jstring JNICALL
Java_com_example_ai_nativebridge_VeyraLlamaNative_nativeGetLastError(JNIEnv * env, jobject /*thiz*/) {
    return env->NewStringUTF(get_last_error().c_str());
}

JNIEXPORT jlong JNICALL
Java_com_example_ai_nativebridge_VeyraLlamaNative_nativeLoadModel(
    JNIEnv * env,
    jobject /*thiz*/,
    jstring model_path_j,
    jint n_ctx,
    jint n_batch,
    jint n_threads,
    jboolean use_mmap
) {
    std::lock_guard<std::mutex> lock(g_engine_mutex);
    set_last_error("");

    if (!g_backend_initialized.load()) {
        llama_backend_init();
        g_backend_initialized.store(true);
    }

    const std::string model_path = read_jstring(env, model_path_j);
    if (model_path.empty()) {
        set_last_error("Model file path is empty.");
        return 0L;
    }

    llama_model_params mparams = llama_model_default_params();
    mparams.n_gpu_layers = 0; // CPU-only safe baseline in Phase 1
    mparams.use_mmap = (use_mmap == JNI_TRUE);
    mparams.use_mlock = false;

    LOGI("Loading GGUF model from %s (mmap=%d)", model_path.c_str(), mparams.use_mmap ? 1 : 0);
    llama_model * model = llama_model_load_from_file(model_path.c_str(), mparams);
    if (model == nullptr) {
        set_last_error("llama_model_load_from_file failed. Verify the file is a valid GGUF and supported by llama.cpp.");
        return 0L;
    }

    char arch_buf[128] = {0};
    llama_model_meta_val_str(model, "general.architecture", arch_buf, sizeof(arch_buf));

    char desc_buf[256] = {0};
    llama_model_desc(model, desc_buf, sizeof(desc_buf));

    const int32_t safe_ctx = std::clamp(static_cast<int32_t>(n_ctx), 512, 4096);
    const int32_t safe_batch = std::clamp(static_cast<int32_t>(n_batch), 64, 512);
    const int32_t safe_threads = std::clamp(static_cast<int32_t>(n_threads), 1, 8);

    llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx = static_cast<uint32_t>(safe_ctx);
    cparams.n_batch = static_cast<uint32_t>(safe_batch);
    cparams.n_ubatch = static_cast<uint32_t>(std::min(safe_batch, 256));
    cparams.n_threads = safe_threads;
    cparams.n_threads_batch = safe_threads;
    cparams.no_perf = false;

    llama_context * ctx = llama_init_from_model(model, cparams);
    if (ctx == nullptr) {
        llama_model_free(model);
        set_last_error("llama_init_from_model failed (insufficient RAM for KV cache / context).");
        return 0L;
    }

    auto * state = new EngineState();
    state->model = model;
    state->ctx = ctx;
    state->n_ctx = safe_ctx;
    state->n_batch = safe_batch;
    state->n_threads = safe_threads;
    state->architecture = arch_buf;
    state->description = desc_buf;
    state->n_params = llama_model_n_params(model);
    state->model_size_bytes = llama_model_size(model);

    LOGI("Loaded model arch='%s' desc='%s' n_ctx=%d threads=%d",
         state->architecture.c_str(), state->description.c_str(), safe_ctx, safe_threads);
    return reinterpret_cast<jlong>(state);
}

JNIEXPORT jstring JNICALL
Java_com_example_ai_nativebridge_VeyraLlamaNative_nativeGetLoadedModelInfo(
    JNIEnv * env,
    jobject /*thiz*/,
    jlong handle
) {
    std::lock_guard<std::mutex> lock(g_engine_mutex);
    auto * state = reinterpret_cast<EngineState *>(handle);
    if (state == nullptr || state->model == nullptr) {
        return env->NewStringUTF("");
    }
    std::string summary = "architecture=" + (state->architecture.empty() ? "unknown" : state->architecture) +
        "\ndescription=" + state->description +
        "\nparams=" + std::to_string(state->n_params) +
        "\nsize_bytes=" + std::to_string(state->model_size_bytes) +
        "\nn_ctx=" + std::to_string(state->n_ctx) +
        "\nn_threads=" + std::to_string(state->n_threads);
    return env->NewStringUTF(summary.c_str());
}

JNIEXPORT jint JNICALL
Java_com_example_ai_nativebridge_VeyraLlamaNative_nativeGenerateText(
    JNIEnv * env,
    jobject /*thiz*/,
    jlong handle,
    jstring system_prompt_j,
    jstring user_prompt_j,
    jint max_tokens,
    jfloat temperature,
    jobject callback
) {
    std::lock_guard<std::mutex> lock(g_engine_mutex);
    set_last_error("");
    g_cancel_requested.store(false);

    auto * state = reinterpret_cast<EngineState *>(handle);
    if (state == nullptr || state->model == nullptr || state->ctx == nullptr) {
        set_last_error("Model is not loaded.");
        return -1;
    }
    if (callback == nullptr) {
        set_last_error("Token callback is null.");
        return -2;
    }

    jclass cb_cls = env->GetObjectClass(callback);
    jmethodID on_token_method = env->GetMethodID(cb_cls, "onTokenBytes", "([B)V");
    jmethodID on_stats_method = env->GetMethodID(cb_cls, "onGenerationStats", "(IIJJ)V");
    if (on_token_method == nullptr || on_stats_method == nullptr) {
        set_last_error("TokenCallback methods not found.");
        return -3;
    }

    const std::string system_prompt = read_jstring(env, system_prompt_j);
    const std::string user_prompt = read_jstring(env, user_prompt_j);
    const std::string prompt = format_prompt(state->model, state->architecture, system_prompt, user_prompt);

    const llama_vocab * vocab = llama_model_get_vocab(state->model);
    if (vocab == nullptr) {
        set_last_error("Failed to acquire model vocabulary.");
        return -4;
    }

    const int32_t token_count_neg = llama_tokenize(
        vocab,
        prompt.c_str(),
        static_cast<int32_t>(prompt.size()),
        nullptr,
        0,
        true,
        true
    );
    const int32_t prompt_len = -token_count_neg;
    if (prompt_len <= 0) {
        set_last_error("Failed to tokenize prompt.");
        return -5;
    }
    if (prompt_len >= state->n_ctx - 16) {
        set_last_error("Prompt exceeds configured 2048-token context budget.");
        return -6;
    }

    std::vector<llama_token> prompt_tokens(static_cast<size_t>(prompt_len));
    if (llama_tokenize(
            vocab,
            prompt.c_str(),
            static_cast<int32_t>(prompt.size()),
            prompt_tokens.data(),
            prompt_len,
            true,
            true) < 0) {
        set_last_error("Prompt tokenization returned error.");
        return -7;
    }

    // Reset KV/memory cache cleanly for this diagnostic turn
    llama_memory_t mem = llama_get_memory(state->ctx);
    if (mem != nullptr) {
        llama_memory_clear(mem, true);
    }

    const auto t_prefill_start = std::chrono::steady_clock::now();

    // Evaluate prompt in bounded n_batch chunks so cancellation stays responsive
    for (int32_t offset = 0; offset < prompt_len; offset += state->n_batch) {
        if (g_cancel_requested.load() || env->ExceptionCheck()) {
            return 1; // cancelled
        }
        const int32_t chunk = std::min(state->n_batch, prompt_len - offset);
        llama_batch batch = llama_batch_get_one(prompt_tokens.data() + offset, chunk);
        if (llama_decode(state->ctx, batch) != 0) {
            set_last_error("llama_decode failed during prompt prefill.");
            return -8;
        }
    }

    const auto t_prefill_end = std::chrono::steady_clock::now();
    const int64_t prefill_ms = std::chrono::duration_cast<std::chrono::milliseconds>(t_prefill_end - t_prefill_start).count();

    auto sparams = llama_sampler_chain_default_params();
    llama_sampler * smpl = llama_sampler_chain_init(sparams);
    if (smpl == nullptr) {
        set_last_error("Failed to allocate sampler chain.");
        return -9;
    }

    if (temperature <= 0.0f) {
        llama_sampler_chain_add(smpl, llama_sampler_init_greedy());
    } else {
        const uint32_t seed = static_cast<uint32_t>(std::random_device{}());
        llama_sampler_chain_add(smpl, llama_sampler_init_top_k(40));
        llama_sampler_chain_add(smpl, llama_sampler_init_top_p(0.95f, 1));
        llama_sampler_chain_add(smpl, llama_sampler_init_temp(temperature));
        llama_sampler_chain_add(smpl, llama_sampler_init_dist(seed));
    }

    const int32_t max_budget = std::min(static_cast<int32_t>(max_tokens), state->n_ctx - prompt_len - 1);
    int32_t generated = 0;
    const auto t_decode_start = std::chrono::steady_clock::now();

    while (generated < max_budget) {
        if (g_cancel_requested.load() || env->ExceptionCheck()) {
            llama_sampler_free(smpl);
            const auto t_now = std::chrono::steady_clock::now();
            const int64_t decode_ms = std::chrono::duration_cast<std::chrono::milliseconds>(t_now - t_decode_start).count();
            env->CallVoidMethod(callback, on_stats_method, prompt_len, generated, static_cast<jlong>(prefill_ms), static_cast<jlong>(decode_ms));
            return 1; // cancelled
        }

        const llama_token next_token = llama_sampler_sample(smpl, state->ctx, -1);
        if (llama_vocab_is_eog(vocab, next_token)) {
            break;
        }

        char piece_buf[256];
        int32_t piece_len = llama_token_to_piece(vocab, next_token, piece_buf, sizeof(piece_buf), 0, false);
        if (piece_len < 0) {
            std::vector<char> large_buf(static_cast<size_t>(-piece_len));
            piece_len = llama_token_to_piece(vocab, next_token, large_buf.data(), static_cast<int32_t>(large_buf.size()), 0, false);
            if (piece_len > 0) {
                emit_token_bytes(env, callback, on_token_method, std::string(large_buf.data(), static_cast<size_t>(piece_len)));
            }
        } else if (piece_len > 0) {
            emit_token_bytes(env, callback, on_token_method, std::string(piece_buf, static_cast<size_t>(piece_len)));
        }

        generated++;

        llama_token token_copy = next_token;
        llama_batch next_batch = llama_batch_get_one(&token_copy, 1);
        if (llama_decode(state->ctx, next_batch) != 0) {
            llama_sampler_free(smpl);
            set_last_error("llama_decode failed during token generation.");
            return -10;
        }
    }

    llama_sampler_free(smpl);
    const auto t_decode_end = std::chrono::steady_clock::now();
    const int64_t decode_ms = std::chrono::duration_cast<std::chrono::milliseconds>(t_decode_end - t_decode_start).count();
    env->CallVoidMethod(callback, on_stats_method, prompt_len, generated, static_cast<jlong>(prefill_ms), static_cast<jlong>(decode_ms));
    return 0;
}

JNIEXPORT void JNICALL
Java_com_example_ai_nativebridge_VeyraLlamaNative_nativeCancelGeneration(JNIEnv * /*env*/, jobject /*thiz*/) {
    g_cancel_requested.store(true);
}

JNIEXPORT void JNICALL
Java_com_example_ai_nativebridge_VeyraLlamaNative_nativeUnloadModel(JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {
    g_cancel_requested.store(true);
    std::lock_guard<std::mutex> lock(g_engine_mutex);
    destroy_engine_unlocked(reinterpret_cast<EngineState *>(handle));
}

} // extern "C"
