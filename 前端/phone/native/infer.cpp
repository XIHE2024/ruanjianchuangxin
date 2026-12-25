#include "llama.h"
#include <jni.h>
#include <string>
#include <vector>
#include <memory>
#include <mutex>
#include <cmath>
#include <chrono>

namespace {
    // x86 Android emulators often have only two vCPUs. Leave one for notifications and WebView.
#if defined(__x86_64__)
    constexpr int scoreThreads=1, generationThreads=1;
#else
    constexpr int scoreThreads=3, generationThreads=4;
#endif
    std::mutex gate;
    std::unique_ptr<llama_model, decltype(&llama_model_free)> model(nullptr, llama_model_free);
    void quiet(enum ggml_log_level, const char *, void *) {}
    bool loadModel(JNIEnv *env, jstring path) {
        if (model) return true;
        static std::once_flag flag;
        std::call_once(flag, [](){llama_log_set(quiet,nullptr); llama_backend_init();});
        auto opts=llama_model_default_params();
        opts.n_gpu_layers=0;
        opts.use_mmap=true;
        const char *p=env->GetStringUTFChars(path,nullptr);
        if (!p) return false;
        model.reset(llama_model_load_from_file(p,opts));
        env->ReleaseStringUTFChars(path,p);
        return bool(model);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_xihe_yitong_Detector_drop(JNIEnv *, jobject) {
    std::lock_guard<std::mutex> lock(gate);
    model.reset();
}

extern "C" JNIEXPORT jfloat JNICALL
Java_com_xihe_yitong_Detector_score(JNIEnv *env, jobject, jstring path, jbyteArray input) {
    std::lock_guard<std::mutex> lock(gate);
    try {
        if (!loadModel(env,path)) return -1;
        const auto *vocab = llama_model_get_vocab(model.get());
        std::string text(env->GetArrayLength(input), 0);
        env->GetByteArrayRegion(input, 0, text.size(), reinterpret_cast<jbyte *>(text.data()));
        std::vector<llama_token> tokens(512);
        const int n = llama_tokenize(vocab,text.data(),text.size(),tokens.data(),tokens.size(),false,true);
        llama_token yes, no;
        if (n<=0 || n>512 || llama_tokenize(vocab,"1",1,&yes,1,false,false)!=1 ||
            llama_tokenize(vocab,"0",1,&no,1,false,false)!=1) return -1;
        auto opts = llama_context_default_params();
        opts.n_ctx=512; opts.n_batch=512; opts.n_ubatch=128;
        opts.n_threads=opts.n_threads_batch=scoreThreads;
        std::unique_ptr<llama_context, decltype(&llama_free)> ctx(llama_init_from_model(model.get(),opts),llama_free);
        if (!ctx || llama_decode(ctx.get(),llama_batch_get_one(tokens.data(),n))!=0) return -1;
        const auto *logits = llama_get_logits_ith(ctx.get(),-1);
        if (!logits) return -1;
        return 1.f/(1.f+std::exp(logits[no]-logits[yes]));
    } catch (...) { return -1; }
}

// A short chat completion shares the classifier's weights but never its context or KV cache.
extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_xihe_yitong_Detector_generate(JNIEnv *env, jobject, jstring path, jbyteArray input) {
    std::lock_guard<std::mutex> lock(gate);
    try {
        if (!loadModel(env,path)) return nullptr;
        const auto *vocab=llama_model_get_vocab(model.get());
        std::string prompt(env->GetArrayLength(input),0);
        env->GetByteArrayRegion(input,0,prompt.size(),reinterpret_cast<jbyte *>(prompt.data()));
        constexpr int capacity=2048, limit=192;
        std::vector<llama_token> tokens(capacity-limit);
        int count=llama_tokenize(vocab,prompt.data(),prompt.size(),tokens.data(),tokens.size(),false,true);
        if (count<=0 || count>int(tokens.size())) return env->NewByteArray(0);
        auto opts=llama_context_default_params();
        opts.n_ctx=capacity; opts.n_batch=capacity; opts.n_ubatch=128;
        opts.n_threads=opts.n_threads_batch=generationThreads;
        std::unique_ptr<llama_context, decltype(&llama_free)> ctx(llama_init_from_model(model.get(),opts),llama_free);
        if (!ctx || llama_decode(ctx.get(),llama_batch_get_one(tokens.data(),count))!=0) return nullptr;
        std::unique_ptr<llama_sampler, decltype(&llama_sampler_free)> sampler(
            llama_sampler_chain_init(llama_sampler_chain_default_params()),llama_sampler_free);
        if (!sampler) return nullptr;
        llama_sampler_chain_add(sampler.get(),llama_sampler_init_penalties(64,1.08f,0.f,0.f));
        llama_sampler_chain_add(sampler.get(),llama_sampler_init_top_k(24));
        llama_sampler_chain_add(sampler.get(),llama_sampler_init_top_p(0.85f,1));
        llama_sampler_chain_add(sampler.get(),llama_sampler_init_temp(0.25f));
        llama_sampler_chain_add(sampler.get(),llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
        std::string output;
        const auto deadline=std::chrono::steady_clock::now()+std::chrono::seconds(65);
        for (int i=0;i<limit;++i) {
            auto token=llama_sampler_sample(sampler.get(),ctx.get(),-1);
            if (llama_vocab_is_eog(vocab,token)) break;
            char piece[1024];
            const int len=llama_token_to_piece(vocab,token,piece,sizeof(piece),0,false);
            if (len<0) return nullptr;
            output.append(piece,len);
            if (i+1==limit || std::chrono::steady_clock::now()>deadline) {
                output.append("\n…（已达本次生成上限）");
                break;
            }
            if (llama_decode(ctx.get(),llama_batch_get_one(&token,1))!=0) return nullptr;
        }
        auto result=env->NewByteArray(output.size());
        if (result) env->SetByteArrayRegion(result,0,output.size(),reinterpret_cast<const jbyte*>(output.data()));
        return result;
    } catch (...) { return nullptr; }
}
