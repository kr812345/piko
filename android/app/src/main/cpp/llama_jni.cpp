#include "chat.h"
#include "llama.h"

#include <android/log.h>
#include <jni.h>

#include <algorithm>
#include <cctype>
#include <cstdint>
#include <cstdio>
#include <exception>
#include <mutex>
#include <sstream>
#include <stdexcept>
#include <string>
#include <vector>

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "piko-llama", __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "piko-llama", __VA_ARGS__)

namespace {

struct Session {
    llama_model * model = nullptr;
    llama_context * ctx = nullptr;
    common_chat_templates * templates = nullptr;
    const llama_vocab * vocab = nullptr;
};

std::mutex g_mu;
Session * g_session = nullptr;
bool g_backend = false;

void throw_runtime(JNIEnv * env, const std::string & message) {
    LOGE("%s", message.c_str());
    jclass type = env->FindClass("java/lang/RuntimeException");
    if (type != nullptr) {
        env->ThrowNew(type, message.c_str());
    }
}

void destroy_session(Session * session) {
    if (session == nullptr) {
        return;
    }
    if (session->templates != nullptr) {
        common_chat_templates_free(session->templates);
    }
    if (session->ctx != nullptr) {
        llama_free(session->ctx);
    }
    if (session->model != nullptr) {
        llama_model_free(session->model);
    }
    delete session;
}

std::string json_escape(const std::string & in) {
    std::string out;
    out.reserve(in.size() + 8);
    for (unsigned char c : in) {
        switch (c) {
            case '"': out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\n': out += "\\n"; break;
            case '\r': out += "\\r"; break;
            case '\t': out += "\\t"; break;
            default:
                if (c < 0x20) {
                    char buf[8];
                    snprintf(buf, sizeof(buf), "\\u%04x", c);
                    out += buf;
                } else {
                    out += static_cast<char>(c);
                }
        }
    }
    return out;
}

std::string strip_think(const std::string & raw) {
    std::string out = raw;
    const std::string open = "<think>";
    const std::string close = "</think>";
    for (;;) {
        const auto start = out.find(open);
        if (start == std::string::npos) {
            break;
        }
        const auto end = out.find(close, start + open.size());
        if (end == std::string::npos) {
            out.erase(start);
            break;
        }
        out.erase(start, end + close.size() - start);
    }
    const auto first = out.find_first_not_of(" \n\r\t");
    if (first == std::string::npos) {
        return "";
    }
    const auto last = out.find_last_not_of(" \n\r\t");
    return out.substr(first, last - first + 1);
}

bool looks_like_json(const std::string & value) {
    for (unsigned char c : value) {
        if (!std::isspace(c)) {
            return c == '{' || c == '[';
        }
    }
    return false;
}

bool json_parses(const std::string & value) {
    if (value.empty()) {
        return false;
    }
    try {
        common_json::parse(value);
        return true;
    } catch (...) {
        return false;
    }
}

std::string jstring_to_std(JNIEnv * env, jstring value) {
    if (value == nullptr) {
        return "";
    }
    const char * chars = env->GetStringUTFChars(value, nullptr);
    if (chars == nullptr) {
        return "";
    }
    std::string out(chars);
    env->ReleaseStringUTFChars(value, chars);
    return out;
}

bool tokenize(const llama_vocab * vocab, const std::string & text, std::vector<llama_token> & out) {
    const int counted = llama_tokenize(vocab, text.c_str(), static_cast<int32_t>(text.size()), nullptr, 0, false, true);
    if (counted == INT32_MIN || counted == 0) {
        return false;
    }
    const int n = counted < 0 ? -counted : counted;
    out.resize(static_cast<size_t>(n));
    const int wrote = llama_tokenize(
        vocab, text.c_str(), static_cast<int32_t>(text.size()), out.data(), n, false, true);
    if (wrote < 0) {
        return false;
    }
    out.resize(static_cast<size_t>(wrote));
    return wrote > 0;
}

bool decode_tokens(
    llama_context * ctx,
    llama_batch_ext * batch,
    const llama_token * tokens,
    int n_tokens,
    int pos,
    bool logits_last) {
    constexpr int chunk = 512;
    for (int off = 0; off < n_tokens; off += chunk) {
        const int n_this = std::min(chunk, n_tokens - off);
        const bool last = off + n_this == n_tokens;
        llama_batch_ext_clear(batch);
        for (int i = 0; i < n_this; ++i) {
            const int32_t idx = llama_batch_ext_add_token(batch, 0, tokens[off + i]);
            if (idx < 0) {
                return false;
            }
            const llama_pos p = pos + off + i;
            if (!llama_batch_ext_set_pos(batch, idx, &p)) {
                return false;
            }
            if (logits_last && last && i == n_this - 1) {
                llama_batch_ext_set_output_logits(batch, idx, true);
            }
        }
        if (llama_process(ctx, LLAMA_PROCESS_TYPE_DECODE, batch) != 0) {
            return false;
        }
    }
    return true;
}

std::string token_piece(const llama_vocab * vocab, llama_token token) {
    char buf[256];
    const int n = llama_token_to_piece(vocab, token, buf, sizeof(buf), 0, true);
    if (n < 0) {
        return "";
    }
    return std::string(buf, buf + n);
}

std::string generate_reply(Session * session, const std::string & messages_json, const std::string & tools_json, int max_tokens, bool think) {
    llama_memory_clear(llama_get_memory(session->ctx), true);

    common_chat_templates_inputs inputs;
    inputs.messages = common_chat_msgs_parse_oaicompat(common_json::parse(messages_json));
    inputs.tools = common_chat_tools_parse_oaicompat(common_json::parse(tools_json.empty() ? "[]" : tools_json));
    inputs.add_generation_prompt = true;
    inputs.use_jinja = true;
    inputs.parallel_tool_calls = false;
    inputs.enable_thinking = think;
    inputs.reasoning_format = COMMON_REASONING_FORMAT_DEEPSEEK;

    common_chat_params chat_params;
    try {
        chat_params = common_chat_templates_apply(session->templates, inputs);
    } catch (const std::exception & first) {
        LOGI("template with thinking failed: %s", first.what());
        inputs.enable_thinking = false;
        chat_params = common_chat_templates_apply(session->templates, inputs);
    }

    const std::string prompt = chat_params.prompt.str();
    std::vector<llama_token> prompt_tokens;
    if (!tokenize(session->vocab, prompt, prompt_tokens)) {
        throw std::runtime_error("failed to tokenize the prompt");
    }

    const int n_ctx = static_cast<int>(llama_n_ctx(session->ctx));
    if (static_cast<int>(prompt_tokens.size()) + 8 >= n_ctx) {
        throw std::runtime_error("the prompt does not fit in the context");
    }

    llama_batch_ext * batch = llama_batch_ext_init(session->ctx);
    if (batch == nullptr) {
        throw std::runtime_error("failed to create a batch");
    }

    llama_sampler * sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(sampler, llama_sampler_init_min_p(0.05f, 1));
    llama_sampler_chain_add(sampler, llama_sampler_init_temp(0.3f));
    llama_sampler_chain_add(sampler, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

    std::string raw;
    try {
        if (!decode_tokens(session->ctx, batch, prompt_tokens.data(), static_cast<int>(prompt_tokens.size()), 0, true)) {
            throw std::runtime_error("failed to read the prompt");
        }
        int pos = static_cast<int>(prompt_tokens.size());
        const int limit = std::max(1, std::min(max_tokens, 512));
        for (int i = 0; i < limit; ++i) {
            if (pos + 1 >= n_ctx) {
                break;
            }
            const llama_token next = llama_sampler_sample(sampler, session->ctx, -1);
            if (llama_vocab_is_eog(session->vocab, next)) {
                break;
            }
            raw += token_piece(session->vocab, next);
            if (!decode_tokens(session->ctx, batch, &next, 1, pos, true)) {
                throw std::runtime_error("failed while writing the reply");
            }
            pos += 1;
        }
    } catch (...) {
        llama_sampler_free(sampler);
        llama_batch_ext_free(batch);
        throw;
    }
    llama_sampler_free(sampler);
    llama_batch_ext_free(batch);

    common_chat_parser_params parser_params(chat_params);
    parser_params.parser = chat_params.parser;
    const common_chat_msg parsed = common_chat_parse(common_chat_input(raw), false, parser_params);

    std::string text = parsed.content.empty() && parsed.tool_calls.empty() ? strip_think(raw) : parsed.content;
    std::ostringstream out;
    out << "{\"text\":\"" << json_escape(text) << "\"";
    if (!parsed.tool_calls.empty()) {
        const auto & call = parsed.tool_calls.front();
        const std::string args = call.arguments.empty() ? "{}" : call.arguments;
        out << ",\"tool\":\"" << json_escape(call.name) << "\",\"arguments\":";
        if (looks_like_json(args) && json_parses(args)) {
            out << args;
        } else {
            out << "\"" << json_escape(args) << "\"";
        }
    } else {
        out << ",\"tool\":null,\"arguments\":null";
    }
    out << "}";
    return out.str();
}

}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_krishna_piko_brain_LlamaNative_load(JNIEnv * env, jobject, jstring path, jint n_ctx, jint n_threads) {
    const std::string model_path = jstring_to_std(env, path);
    std::lock_guard<std::mutex> lock(g_mu);
    try {
        if (!g_backend) {
            llama_backend_init();
            g_backend = true;
        }
        destroy_session(g_session);
        g_session = nullptr;

        Session * session = new Session();
        llama_model_params model_params = llama_model_default_params();
        model_params.n_gpu_layers = 0;
        session->model = llama_model_load_from_file(model_path.c_str(), model_params);
        if (session->model == nullptr) {
            delete session;
            throw std::runtime_error("unable to load the GGUF model");
        }
        session->vocab = llama_model_get_vocab(session->model);

        llama_context_params ctx_params = llama_context_default_params();
        ctx_params.n_ctx = n_ctx > 0 ? static_cast<uint32_t>(n_ctx) : 2048;
        ctx_params.n_batch = 512;
        ctx_params.n_ubatch = 512;
        const int threads = n_threads > 0 ? n_threads : 2;
        ctx_params.n_threads = threads;
        ctx_params.n_threads_batch = threads;
        session->ctx = llama_init_from_model(session->model, ctx_params);
        if (session->ctx == nullptr) {
            destroy_session(session);
            throw std::runtime_error("unable to create the model context");
        }

        auto templates = common_chat_templates_init(session->model, "");
        if (!templates) {
            destroy_session(session);
            throw std::runtime_error("this model has no chat template");
        }
        session->templates = templates.release();
        g_session = session;
        LOGI("loaded %s", model_path.c_str());
        return reinterpret_cast<jlong>(session);
    } catch (const std::exception & error) {
        throw_runtime(env, error.what());
        return 0;
    }
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_krishna_piko_brain_LlamaNative_generate(
    JNIEnv * env,
    jobject,
    jlong handle,
    jstring messages_json,
    jstring tools_json,
    jint max_tokens,
    jboolean think) {
    std::lock_guard<std::mutex> lock(g_mu);
    auto * session = reinterpret_cast<Session *>(handle);
    if (session == nullptr || session != g_session) {
        throw_runtime(env, "the on-device brain is not loaded");
        return nullptr;
    }
    try {
        const std::string reply = generate_reply(
            session,
            jstring_to_std(env, messages_json),
            jstring_to_std(env, tools_json),
            max_tokens,
            think == JNI_TRUE);
        return env->NewStringUTF(reply.c_str());
    } catch (const std::exception & error) {
        throw_runtime(env, error.what());
        return nullptr;
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_krishna_piko_brain_LlamaNative_free(JNIEnv *, jobject, jlong handle) {
    std::lock_guard<std::mutex> lock(g_mu);
    auto * session = reinterpret_cast<Session *>(handle);
    if (session != nullptr && session == g_session) {
        destroy_session(g_session);
        g_session = nullptr;
    }
}
