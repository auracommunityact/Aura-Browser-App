#include <jni.h>
#include <android/log.h>

#include "llama.h"
#include "ggml.h"
#include "mtmd.h"
#include "mtmd-helper.h"

#include <algorithm>
#include <atomic>
#include <cctype>
#include <cerrno>
#include <chrono>
#include <cstdint>
#include <cstring>
#include <mutex>
#include <new>
#include <random>
#include <string>
#include <unordered_set>
#include <vector>

#ifndef VEYRA_LLAMA_CPP_COMMIT
#define VEYRA_LLAMA_CPP_COMMIT "04eb4c446d22b63449d5dc41c038987d4d8cc3a6"
#endif

#define LOG_TAG "VeyraLlamaJni"
#define LLAMA_CORE_LOG_TAG "VeyraLlamaCpp"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

struct EngineState {
    llama_model * model = nullptr;
    llama_context * ctx = nullptr;
    mtmd_context * mtmd_ctx = nullptr;
    std::string loaded_mmproj_path;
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
std::mutex g_llama_log_mutex;
std::string g_last_error;
std::vector<std::string> g_recent_llama_errors;
std::unordered_set<EngineState *> g_active_states;
std::atomic<bool> g_backend_initialized{false};
std::atomic<bool> g_cancel_requested{false};

std::string trim_ascii(const std::string & input) {
    size_t start = 0;
    while (start < input.size() && std::isspace(static_cast<unsigned char>(input[start]))) {
        start++;
    }
    size_t end = input.size();
    while (end > start && std::isspace(static_cast<unsigned char>(input[end - 1]))) {
        end--;
    }
    return input.substr(start, end - start);
}

void clear_recent_llama_errors() {
    std::lock_guard<std::mutex> lock(g_llama_log_mutex);
    g_recent_llama_errors.clear();
}

std::string get_recent_llama_errors_summary() {
    std::lock_guard<std::mutex> lock(g_llama_log_mutex);
    if (g_recent_llama_errors.empty()) return {};
    std::string out;
    for (const auto & line : g_recent_llama_errors) {
        if (!out.empty()) out += " | ";
        out += line;
    }
    return out;
}

bool contains_oom_hint(const std::string & text) {
    std::string lower;
    lower.reserve(text.size());
    for (unsigned char c : text) {
        lower.push_back(static_cast<char>(std::tolower(c)));
    }
    return lower.find("out of memory") != std::string::npos ||
        lower.find("not enough") != std::string::npos ||
        lower.find("insufficient") != std::string::npos ||
        lower.find("failed to allocate") != std::string::npos ||
        lower.find("cannot allocate") != std::string::npos ||
        lower.find("enomem") != std::string::npos ||
        lower.find("bad_alloc") != std::string::npos ||
        lower.find("mmap") != std::string::npos;
}

void veyra_llama_log_callback(ggml_log_level level, const char * text, void * /*user_data*/) {
    if (text == nullptr || text[0] == '\0') return;

    std::string msg(text);
    while (!msg.empty() && (msg.back() == '\n' || msg.back() == '\r')) {
        msg.pop_back();
    }
    if (msg.empty()) return;

    switch (level) {
        case GGML_LOG_LEVEL_ERROR:
            __android_log_print(ANDROID_LOG_ERROR, LLAMA_CORE_LOG_TAG, "%s", msg.c_str());
            {
                std::lock_guard<std::mutex> lock(g_llama_log_mutex);
                if (g_recent_llama_errors.size() >= 6) {
                    g_recent_llama_errors.erase(g_recent_llama_errors.begin());
                }
                g_recent_llama_errors.push_back(msg);
            }
            break;
        case GGML_LOG_LEVEL_WARN:
            __android_log_print(ANDROID_LOG_WARN, LLAMA_CORE_LOG_TAG, "%s", msg.c_str());
            break;
        case GGML_LOG_LEVEL_INFO:
            __android_log_print(ANDROID_LOG_INFO, LLAMA_CORE_LOG_TAG, "%s", msg.c_str());
            break;
        case GGML_LOG_LEVEL_DEBUG:
        case GGML_LOG_LEVEL_CONT:
        default:
            __android_log_print(ANDROID_LOG_DEBUG, LLAMA_CORE_LOG_TAG, "%s", msg.c_str());
            break;
    }
}

void set_last_error(const std::string & msg) {
    std::lock_guard<std::mutex> lock(g_error_mutex);
    g_last_error = msg;
}

std::string get_last_error() {
    std::lock_guard<std::mutex> lock(g_error_mutex);
    return g_last_error;
}

void destroy_mtmd_unlocked(EngineState * state) {
    if (state == nullptr) return;
    if (state->mtmd_ctx != nullptr) {
        mtmd_free(state->mtmd_ctx);
        state->mtmd_ctx = nullptr;
    }
    state->loaded_mmproj_path.clear();
}

void destroy_engine_unlocked(EngineState * state) {
    if (state == nullptr) return;
    if (g_active_states.erase(state) == 0) {
        LOGW("Ignoring unload for unknown or already-freed engine handle");
        return;
    }
    destroy_mtmd_unlocked(state);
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

    const std::string clean_sys = trim_ascii(system_prompt);
    const std::string clean_user = trim_ascii(user_prompt);

    if (is_gemma4) {
        // Aligned with llama.cpp models/templates/google-gemma-4-31B-it.jinja (non-thinking mode):
        // <|turn>system\n...<turn|>\n<|turn>user\n...<turn|>\n<|turn>model\n<|channel>thought\n<channel|>
        std::string out;
        if (!clean_sys.empty()) {
            out += "<|turn>system\n" + clean_sys + "<turn|>\n";
        }
        out += "<|turn>user\n" + clean_user + "<turn|>\n<|turn>model\n<|channel>thought\n<channel|>";
        return out;
    }

    if (tmpl != nullptr && tmpl[0] != '\0') {
        std::vector<llama_chat_message> messages;
        if (!clean_sys.empty()) {
            messages.push_back({"system", clean_sys.c_str()});
        }
        messages.push_back({"user", clean_user.c_str()});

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
    if (!clean_sys.empty()) {
        out += "<|turn>system\n" + clean_sys + "<turn|>\n";
    }
    out += "<|turn>user\n" + clean_user + "<turn|>\n<|turn>model\n<|channel>thought\n<channel|>";
    return out;
}

bool emit_token_bytes(JNIEnv * env, jobject callback, jmethodID on_token_method, const std::string & piece) {
    if (piece.empty() || callback == nullptr || on_token_method == nullptr) return true;
    jbyteArray arr = env->NewByteArray(static_cast<jsize>(piece.size()));
    if (arr == nullptr) return false;
    env->SetByteArrayRegion(arr, 0, static_cast<jsize>(piece.size()), reinterpret_cast<const jbyte *>(piece.data()));
    env->CallVoidMethod(callback, on_token_method, arr);
    env->DeleteLocalRef(arr);
    if (env->ExceptionCheck()) {
        LOGW("Java exception thrown inside TokenStreamCallback.onTokenBytes");
        return false;
    }
    return true;
}

std::string decode_token_piece_special(const llama_vocab * vocab, llama_token token) {
    char piece_buf[256];
    int32_t piece_len = llama_token_to_piece(vocab, token, piece_buf, sizeof(piece_buf), 0, true);
    if (piece_len < 0) {
        std::vector<char> large_buf(static_cast<size_t>(-piece_len));
        piece_len = llama_token_to_piece(vocab, token, large_buf.data(), static_cast<int32_t>(large_buf.size()), 0, true);
        if (piece_len > 0) {
            return std::string(large_buf.data(), static_cast<size_t>(piece_len));
        }
        return {};
    }
    if (piece_len > 0) {
        return std::string(piece_buf, static_cast<size_t>(piece_len));
    }
    return {};
}

/**
 * Stateful native stream sanitizer:
 * Decodes with special=true so Gemma 4 channel/thought delimiters (<|channel>thought ... <channel|>,
 * <|thought|>, <think>...</think>, <turn|>) are caught right at token emission time rather than
 * being silently erased while leaking internal thought tokens to the UI.
 */
struct NativeStreamSanitizer {
    bool in_thought = false;
    bool skip_leading_newlines = false;
    std::string pending;

    static bool is_stop_piece(const std::string & piece) {
        return piece == "<turn|>" || piece == "<|eot_id|>" || piece == "<|endoftext|>" || piece == "<eos>";
    }

    template <typename EmitFn>
    bool push(const std::string & piece, EmitFn && emit, bool * out_should_stop) {
        if (out_should_stop != nullptr) *out_should_stop = false;
        if (piece.empty()) return true;

        // Fast stop if the special token itself is a turn terminator
        if (is_stop_piece(piece)) {
            if (out_should_stop != nullptr) *out_should_stop = true;
            return true;
        }

        pending += piece;

        while (!pending.empty()) {
            if (!in_thought) {
                if (skip_leading_newlines) {
                    size_t first_non_nl = 0;
                    while (first_non_nl < pending.size() &&
                           (pending[first_non_nl] == '\n' || pending[first_non_nl] == '\r')) {
                        first_non_nl++;
                    }
                    if (first_non_nl > 0) {
                        pending.erase(0, first_non_nl);
                    }
                    if (!pending.empty()) {
                        skip_leading_newlines = false;
                    } else {
                        break;
                    }
                }

                // Check for turn stop inside accumulated buffer
                size_t turn_pos = pending.find("<turn|>");
                if (turn_pos != std::string::npos) {
                    if (turn_pos > 0) {
                        std::string clean = strip_stray_control_tags(pending.substr(0, turn_pos));
                        if (!clean.empty() && !emit(clean)) return false;
                    }
                    pending.clear();
                    if (out_should_stop != nullptr) *out_should_stop = true;
                    return true;
                }

                static const char * OPEN_TAGS[] = {
                    "<|channel>thought",
                    "<|channel>\nthought",
                    "<|thought|>",
                    "<thought>",
                    "<think>",
                    "<|thinking|>"
                };
                size_t best_pos = std::string::npos;
                size_t best_len = 0;
                for (const char * tag : OPEN_TAGS) {
                    size_t pos = pending.find(tag);
                    if (pos != std::string::npos && (best_pos == std::string::npos || pos < best_pos)) {
                        best_pos = pos;
                        best_len = std::strlen(tag);
                    }
                }
                if (best_pos != std::string::npos) {
                    if (best_pos > 0) {
                        std::string before = strip_stray_control_tags(pending.substr(0, best_pos));
                        if (!before.empty() && !emit(before)) return false;
                    }
                    pending.erase(0, best_pos + best_len);
                    in_thought = true;
                    continue;
                }

                // Hold back only if pending ends with '<' or partial prefix of an opening/control tag
                size_t lt = pending.rfind('<');
                if (lt != std::string::npos && (pending.size() - lt) <= 24) {
                    if (lt > 0) {
                        std::string safe_prefix = strip_stray_control_tags(pending.substr(0, lt));
                        if (!safe_prefix.empty() && !emit(safe_prefix)) return false;
                        pending.erase(0, lt);
                    }
                    break;
                }

                std::string safe = strip_stray_control_tags(pending);
                pending.clear();
                if (!safe.empty() && !emit(safe)) return false;
            } else {
                // Inside thinking channel: discard until closing delimiter
                static const char * CLOSE_TAGS[] = {
                    "<channel|>",
                    "<|/thought|>",
                    "</|thought|>",
                    "</thought>",
                    "</think>",
                    "</|thinking|>",
                    "<|channel>final",
                    "<|channel>model"
                };
                size_t best_pos = std::string::npos;
                size_t best_len = 0;
                for (const char * tag : CLOSE_TAGS) {
                    size_t pos = pending.find(tag);
                    if (pos != std::string::npos && (best_pos == std::string::npos || pos < best_pos)) {
                        best_pos = pos;
                        best_len = std::strlen(tag);
                    }
                }
                if (best_pos != std::string::npos) {
                    pending.erase(0, best_pos + best_len);
                    in_thought = false;
                    skip_leading_newlines = true;
                    continue;
                }

                // Keep only tail >= last '<' up to 24 chars so split closing tags are still matched
                size_t lt = pending.rfind('<');
                if (lt != std::string::npos && (pending.size() - lt) <= 24) {
                    pending.erase(0, lt);
                } else {
                    pending.clear();
                }
                break;
            }
        }
        return true;
    }

    template <typename EmitFn>
    bool finish(EmitFn && emit) {
        if (!in_thought && !pending.empty()) {
            std::string clean = strip_stray_control_tags(pending);
            pending.clear();
            if (!clean.empty()) {
                return emit(clean);
            }
        }
        pending.clear();
        return true;
    }

    static std::string strip_stray_control_tags(std::string text) {
        static const char * STRAY_TAGS[] = {
            "<|channel>final",
            "<|channel>model",
            "<|channel>",
            "<channel|>",
            "<|turn>model",
            "<|turn>user",
            "<|turn>",
            "<turn|>",
            "<|think|>",
            "<bos>",
            "<eos>"
        };
        for (const char * tag : STRAY_TAGS) {
            const size_t len = std::strlen(tag);
            size_t pos = 0;
            while ((pos = text.find(tag, pos)) != std::string::npos) {
                text.erase(pos, len);
            }
        }
        return text;
    }
};

} // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_example_ai_nativebridge_VeyraLlamaNative_nativeInitBackend(JNIEnv * /*env*/, jobject /*thiz*/) {
    bool expected = false;
    if (g_backend_initialized.compare_exchange_strong(expected, true)) {
        llama_log_set(veyra_llama_log_callback, nullptr);
        mtmd_helper_log_set(veyra_llama_log_callback, nullptr);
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
    clear_recent_llama_errors();

    if (!g_backend_initialized.load()) {
        llama_log_set(veyra_llama_log_callback, nullptr);
        mtmd_helper_log_set(veyra_llama_log_callback, nullptr);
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
    errno = 0;
    llama_model * model = nullptr;
    try {
        model = llama_model_load_from_file(model_path.c_str(), mparams);
    } catch (const std::bad_alloc &) {
        set_last_error("[OOM] Native bad_alloc while loading GGUF model.");
        LOGE("std::bad_alloc during llama_model_load_from_file");
        return 0L;
    } catch (const std::exception & e) {
        set_last_error(std::string("Exception loading GGUF model: ") + e.what());
        LOGE("Exception during llama_model_load_from_file: %s", e.what());
        return 0L;
    }

    if (model == nullptr) {
        const std::string detail = get_recent_llama_errors_summary();
        const int err_no = errno;
        std::string msg;
        if (contains_oom_hint(detail) || err_no == ENOMEM) {
            msg = "[OOM] ";
        }
        msg += "llama_model_load_from_file failed.";
        if (!detail.empty()) {
            msg += " Detail: " + detail;
        } else if (err_no != 0) {
            msg += std::string(" OS error: ") + std::strerror(err_no);
        }
        LOGE("%s", msg.c_str());
        set_last_error(msg);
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

    clear_recent_llama_errors();
    llama_context * ctx = nullptr;
    try {
        ctx = llama_init_from_model(model, cparams);
    } catch (const std::bad_alloc &) {
        llama_model_free(model);
        set_last_error("[OOM] Insufficient RAM while allocating llama_context / KV cache.");
        LOGE("std::bad_alloc during llama_init_from_model");
        return 0L;
    } catch (const std::exception & e) {
        llama_model_free(model);
        set_last_error(std::string("Exception initializing llama_context: ") + e.what());
        LOGE("Exception during llama_init_from_model: %s", e.what());
        return 0L;
    }

    if (ctx == nullptr) {
        llama_model_free(model);
        const std::string detail = get_recent_llama_errors_summary();
        std::string msg = "[OOM] llama_init_from_model failed (insufficient RAM for KV cache / context n_ctx=" +
            std::to_string(safe_ctx) + ").";
        if (!detail.empty()) {
            msg += " Detail: " + detail;
        }
        LOGE("%s", msg.c_str());
        set_last_error(msg);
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
    g_active_states.insert(state);

    LOGI("Loaded model arch='%s' desc='%s' size_bytes=%llu n_ctx=%d threads=%d",
         state->architecture.c_str(),
         state->description.c_str(),
         static_cast<unsigned long long>(state->model_size_bytes),
         safe_ctx,
         safe_threads);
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
    if (state == nullptr || g_active_states.count(state) == 0 || state->model == nullptr) {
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
    clear_recent_llama_errors();
    g_cancel_requested.store(false);

    auto * state = reinterpret_cast<EngineState *>(handle);
    if (state == nullptr || g_active_states.count(state) == 0 || state->model == nullptr || state->ctx == nullptr) {
        set_last_error("Model is not loaded.");
        return -1;
    }
    if (callback == nullptr) {
        set_last_error("Token callback is null.");
        return -2;
    }

    jclass cb_cls = env->GetObjectClass(callback);
    if (cb_cls == nullptr) {
        set_last_error("Failed resolving TokenCallback class.");
        return -3;
    }
    jmethodID on_token_method = env->GetMethodID(cb_cls, "onTokenBytes", "([B)V");
    jmethodID on_stats_method = env->GetMethodID(cb_cls, "onGenerationStats", "(IIJJ)V");
    env->DeleteLocalRef(cb_cls);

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
        set_last_error("Prompt exceeds configured " + std::to_string(state->n_ctx) + "-token context budget.");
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

    llama_memory_t mem = llama_get_memory(state->ctx);
    if (mem != nullptr) {
        llama_memory_clear(mem, true);
    }

    const auto t_prefill_start = std::chrono::steady_clock::now();

    for (int32_t offset = 0; offset < prompt_len; offset += state->n_batch) {
        if (g_cancel_requested.load() || env->ExceptionCheck()) {
            return 1; // cancelled
        }
        const int32_t chunk = std::min(state->n_batch, prompt_len - offset);
        llama_batch batch = llama_batch_get_one(prompt_tokens.data() + offset, chunk);
        const int32_t rc = llama_decode(state->ctx, batch);
        if (rc != 0) {
            const std::string detail = get_recent_llama_errors_summary();
            std::string msg = "llama_decode failed during prompt prefill (rc=" + std::to_string(rc) + ").";
            if (!detail.empty()) msg += " Detail: " + detail;
            LOGE("%s", msg.c_str());
            set_last_error(msg);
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
    NativeStreamSanitizer sanitizer;
    auto emit_cb = [&](const std::string & chunk) -> bool {
        return emit_token_bytes(env, callback, on_token_method, chunk);
    };

    while (generated < max_budget) {
        if (g_cancel_requested.load() || env->ExceptionCheck()) {
            sanitizer.finish(emit_cb);
            llama_sampler_free(smpl);
            const auto t_now = std::chrono::steady_clock::now();
            const int64_t decode_ms = std::chrono::duration_cast<std::chrono::milliseconds>(t_now - t_decode_start).count();
            env->CallVoidMethod(callback, on_stats_method, prompt_len, generated, static_cast<jlong>(prefill_ms), static_cast<jlong>(decode_ms));
            LOGI("Generation cancelled after %d tokens (prefill=%lldms, decode=%lldms)",
                 generated, static_cast<long long>(prefill_ms), static_cast<long long>(decode_ms));
            return 1; // cancelled
        }

        const llama_token next_token = llama_sampler_sample(smpl, state->ctx, -1);
        if (llama_vocab_is_eog(vocab, next_token)) {
            break;
        }

        const std::string raw_piece = decode_token_piece_special(vocab, next_token);
        bool should_stop = false;
        if (!sanitizer.push(raw_piece, emit_cb, &should_stop)) {
            llama_sampler_free(smpl);
            set_last_error("Stream callback aborted with JVM error.");
            return -11;
        }
        generated++;
        if (should_stop) {
            break;
        }

        llama_token token_copy = next_token;
        llama_batch next_batch = llama_batch_get_one(&token_copy, 1);
        const int32_t rc = llama_decode(state->ctx, next_batch);
        if (rc != 0) {
            sanitizer.finish(emit_cb);
            llama_sampler_free(smpl);
            const std::string detail = get_recent_llama_errors_summary();
            std::string msg = "llama_decode failed during token generation (rc=" + std::to_string(rc) + ").";
            if (!detail.empty()) msg += " Detail: " + detail;
            LOGE("%s", msg.c_str());
            set_last_error(msg);
            return -10;
        }
    }

    if (!sanitizer.finish(emit_cb)) {
        llama_sampler_free(smpl);
        set_last_error("Stream callback aborted with JVM error.");
        return -11;
    }
    llama_sampler_free(smpl);
    const auto t_decode_end = std::chrono::steady_clock::now();
    const int64_t decode_ms = std::chrono::duration_cast<std::chrono::milliseconds>(t_decode_end - t_decode_start).count();
    env->CallVoidMethod(callback, on_stats_method, prompt_len, generated, static_cast<jlong>(prefill_ms), static_cast<jlong>(decode_ms));
    LOGI("Generation completed: prompt=%d tok (%lldms), generated=%d tok (%lldms)",
         prompt_len, static_cast<long long>(prefill_ms), generated, static_cast<long long>(decode_ms));
    return 0;
}

JNIEXPORT jint JNICALL
Java_com_example_ai_nativebridge_VeyraLlamaNative_nativeGenerateWithImage(
    JNIEnv * env,
    jobject /*thiz*/,
    jlong handle,
    jstring mmproj_path_j,
    jbyteArray rgb_bytes_j,
    jint image_width,
    jint image_height,
    jstring system_prompt_j,
    jstring user_prompt_j,
    jint max_tokens,
    jfloat temperature,
    jboolean keep_mmproj_loaded,
    jobject callback
) {
    std::lock_guard<std::mutex> lock(g_engine_mutex);
    set_last_error("");
    clear_recent_llama_errors();
    g_cancel_requested.store(false);

    auto * state = reinterpret_cast<EngineState *>(handle);
    if (state == nullptr || g_active_states.count(state) == 0 || state->model == nullptr || state->ctx == nullptr) {
        set_last_error("Model is not loaded.");
        return -1;
    }
    if (callback == nullptr) {
        set_last_error("Token callback is null.");
        return -2;
    }
    const std::string mmproj_path = read_jstring(env, mmproj_path_j);
    if (mmproj_path.empty()) {
        set_last_error("Vision projector path (mmproj) is empty.");
        return -20;
    }
    if (rgb_bytes_j == nullptr || image_width <= 0 || image_height <= 0) {
        set_last_error("Invalid RGB image payload.");
        return -21;
    }
    const jsize rgb_len = env->GetArrayLength(rgb_bytes_j);
    const jsize expected_len = static_cast<jsize>(static_cast<int64_t>(image_width) * static_cast<int64_t>(image_height) * 3L);
    if (rgb_len <= 0 || rgb_len != expected_len) {
        set_last_error("Image RGB buffer size does not match width * height * 3.");
        return -21;
    }

    jclass cb_cls = env->GetObjectClass(callback);
    if (cb_cls == nullptr) {
        set_last_error("Failed resolving TokenCallback class.");
        return -3;
    }
    jmethodID on_token_method = env->GetMethodID(cb_cls, "onTokenBytes", "([B)V");
    jmethodID on_stats_method = env->GetMethodID(cb_cls, "onGenerationStats", "(IIJJ)V");
    env->DeleteLocalRef(cb_cls);

    if (on_token_method == nullptr || on_stats_method == nullptr) {
        set_last_error("TokenCallback methods not found.");
        return -3;
    }

    if (state->mtmd_ctx == nullptr || state->loaded_mmproj_path != mmproj_path) {
        destroy_mtmd_unlocked(state);
        mtmd_context_params mparams = mtmd_context_params_default();
        mparams.use_gpu = false;
        mparams.print_timings = false;
        mparams.n_threads = state->n_threads;
        mparams.warmup = false;
        clear_recent_llama_errors();
        errno = 0;
        try {
            state->mtmd_ctx = mtmd_init_from_file(mmproj_path.c_str(), state->model, mparams);
        } catch (const std::bad_alloc &) {
            destroy_mtmd_unlocked(state);
            set_last_error("[OOM] Out of memory loading Gemma 4 vision projector (mmproj).");
            return -22;
        } catch (const std::exception & e) {
            destroy_mtmd_unlocked(state);
            set_last_error(std::string("Exception loading Gemma 4 vision projector: ") + e.what());
            return -22;
        }
        if (state->mtmd_ctx == nullptr) {
            const std::string detail = get_recent_llama_errors_summary();
            std::string msg = contains_oom_hint(detail) || errno == ENOMEM ? "[OOM] " : "";
            msg += "Failed initializing Gemma 4 vision projector (mmproj).";
            if (!detail.empty()) msg += " Detail: " + detail;
            set_last_error(msg);
            return -22;
        }
        if (!mtmd_support_vision(state->mtmd_ctx)) {
            destroy_mtmd_unlocked(state);
            set_last_error("Loaded mmproj does not report vision support.");
            return -23;
        }
        state->loaded_mmproj_path = mmproj_path;
    }

    auto release_mmproj_if_transient = [&]() {
        if (keep_mmproj_loaded != JNI_TRUE) {
            destroy_mtmd_unlocked(state);
        }
    };

    jbyte * rgb_ptr = env->GetByteArrayElements(rgb_bytes_j, nullptr);
    if (rgb_ptr == nullptr) {
        release_mmproj_if_transient();
        set_last_error("[OOM] Failed pinning image RGB buffer.");
        return -24;
    }
    mtmd::bitmap bmp(
        mtmd_bitmap_init(
            static_cast<uint32_t>(image_width),
            static_cast<uint32_t>(image_height),
            reinterpret_cast<const unsigned char *>(rgb_ptr)
        )
    );
    env->ReleaseByteArrayElements(rgb_bytes_j, rgb_ptr, JNI_ABORT);
    if (bmp.ptr == nullptr) {
        release_mmproj_if_transient();
        set_last_error("[OOM] Failed allocating native image bitmap.");
        return -24;
    }

    const std::string system_prompt = read_jstring(env, system_prompt_j);
    std::string user_prompt = read_jstring(env, user_prompt_j);
    const char * marker = mtmd_default_marker();
    if (user_prompt.find(marker) == std::string::npos) {
        user_prompt = std::string(marker) + "\n" + user_prompt;
    }
    const std::string prompt = format_prompt(state->model, state->architecture, system_prompt, user_prompt);

    mtmd_input_text inp_text {
        prompt.c_str(),
        true,
        true
    };
    mtmd::input_chunks chunks(mtmd_input_chunks_init());
    const mtmd_bitmap * bmp_arr[1] = { bmp.ptr.get() };
    const int32_t tok_rc = mtmd_tokenize(state->mtmd_ctx, chunks.ptr.get(), &inp_text, bmp_arr, 1);
    if (tok_rc != 0) {
        release_mmproj_if_transient();
        set_last_error("mtmd_tokenize failed for image prompt (rc=" + std::to_string(tok_rc) + ").");
        return -25;
    }

    const int32_t prompt_len = static_cast<int32_t>(mtmd_helper_get_n_tokens(chunks.ptr.get()));
    if (prompt_len <= 0) {
        release_mmproj_if_transient();
        set_last_error("Multimodal tokenization produced zero tokens.");
        return -25;
    }
    if (prompt_len >= state->n_ctx - 16) {
        release_mmproj_if_transient();
        set_last_error("Image + prompt exceeds configured " + std::to_string(state->n_ctx) + "-token context budget (" + std::to_string(prompt_len) + " tokens).");
        return -6;
    }

    const llama_vocab * vocab = llama_model_get_vocab(state->model);
    if (vocab == nullptr) {
        release_mmproj_if_transient();
        set_last_error("Failed to acquire model vocabulary.");
        return -4;
    }

    llama_memory_t mem = llama_get_memory(state->ctx);
    if (mem != nullptr) {
        llama_memory_clear(mem, true);
    }

    const auto t_prefill_start = std::chrono::steady_clock::now();
    llama_pos n_past = 0;
    const size_t n_chunks = mtmd_input_chunks_size(chunks.ptr.get());
    for (size_t i = 0; i < n_chunks; i++) {
        if (g_cancel_requested.load() || env->ExceptionCheck()) {
            release_mmproj_if_transient();
            return 1;
        }
        const bool logits_last = (i == n_chunks - 1);
        const mtmd_input_chunk * chunk = mtmd_input_chunks_get(chunks.ptr.get(), i);
        llama_pos next_n_past = n_past;
        const int32_t eval_rc = mtmd_helper_eval_chunk_single(
            state->mtmd_ctx,
            state->ctx,
            chunk,
            n_past,
            0,
            state->n_batch,
            logits_last,
            &next_n_past
        );
        if (eval_rc != 0) {
            release_mmproj_if_transient();
            const std::string detail = get_recent_llama_errors_summary();
            std::string msg = "Vision/text chunk evaluation failed (rc=" + std::to_string(eval_rc) + ").";
            if (!detail.empty()) msg += " Detail: " + detail;
            set_last_error(msg);
            return -26;
        }
        n_past = next_n_past;
    }

    // Free vision encoder weights immediately after encoding on memory-constrained devices
    release_mmproj_if_transient();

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

    llama_batch decode_batch = llama_batch_init(1, 0, 1);
    const int32_t max_budget = std::min(static_cast<int32_t>(max_tokens), state->n_ctx - prompt_len - 1);
    int32_t generated = 0;
    const auto t_decode_start = std::chrono::steady_clock::now();
    NativeStreamSanitizer sanitizer;
    auto emit_cb = [&](const std::string & chunk) -> bool {
        return emit_token_bytes(env, callback, on_token_method, chunk);
    };

    while (generated < max_budget) {
        if (g_cancel_requested.load() || env->ExceptionCheck()) {
            sanitizer.finish(emit_cb);
            llama_batch_free(decode_batch);
            llama_sampler_free(smpl);
            const auto t_now = std::chrono::steady_clock::now();
            const int64_t decode_ms = std::chrono::duration_cast<std::chrono::milliseconds>(t_now - t_decode_start).count();
            env->CallVoidMethod(callback, on_stats_method, prompt_len, generated, static_cast<jlong>(prefill_ms), static_cast<jlong>(decode_ms));
            return 1;
        }

        const llama_token next_token = llama_sampler_sample(smpl, state->ctx, -1);
        if (llama_vocab_is_eog(vocab, next_token)) {
            break;
        }

        const std::string raw_piece = decode_token_piece_special(vocab, next_token);
        bool should_stop = false;
        if (!sanitizer.push(raw_piece, emit_cb, &should_stop)) {
            llama_batch_free(decode_batch);
            llama_sampler_free(smpl);
            set_last_error("Stream callback aborted with JVM error.");
            return -11;
        }
        generated++;
        if (should_stop) {
            break;
        }

        decode_batch.n_tokens = 1;
        decode_batch.token[0] = next_token;
        decode_batch.pos[0] = n_past++;
        decode_batch.n_seq_id[0] = 1;
        decode_batch.seq_id[0][0] = 0;
        decode_batch.logits[0] = true;

        const int32_t rc = llama_decode(state->ctx, decode_batch);
        if (rc != 0) {
            sanitizer.finish(emit_cb);
            llama_batch_free(decode_batch);
            llama_sampler_free(smpl);
            const std::string detail = get_recent_llama_errors_summary();
            std::string msg = "llama_decode failed during multimodal generation (rc=" + std::to_string(rc) + ").";
            if (!detail.empty()) msg += " Detail: " + detail;
            set_last_error(msg);
            return -10;
        }
    }

    if (!sanitizer.finish(emit_cb)) {
        llama_batch_free(decode_batch);
        llama_sampler_free(smpl);
        set_last_error("Stream callback aborted with JVM error.");
        return -11;
    }
    llama_batch_free(decode_batch);
    llama_sampler_free(smpl);
    const auto t_decode_end = std::chrono::steady_clock::now();
    const int64_t decode_ms = std::chrono::duration_cast<std::chrono::milliseconds>(t_decode_end - t_decode_start).count();
    env->CallVoidMethod(callback, on_stats_method, prompt_len, generated, static_cast<jlong>(prefill_ms), static_cast<jlong>(decode_ms));
    LOGI("Multimodal generation completed: prompt=%d tok (%lldms), generated=%d tok (%lldms)",
         prompt_len, static_cast<long long>(prefill_ms), generated, static_cast<long long>(decode_ms));
    return 0;
}

JNIEXPORT void JNICALL
Java_com_example_ai_nativebridge_VeyraLlamaNative_nativeUnloadVisionProjector(JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {
    std::lock_guard<std::mutex> lock(g_engine_mutex);
    auto * state = reinterpret_cast<EngineState *>(handle);
    if (state != nullptr && g_active_states.count(state) != 0) {
        destroy_mtmd_unlocked(state);
    }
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
    LOGI("Unloaded model handle cleanly");
}

} // extern "C"
