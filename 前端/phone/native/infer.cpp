#include "llama.h"
#include <jni.h>
#include <string>
#include <vector>
#include <memory>
#include <mutex>
#include <cmath>

namespace {
    std::mutex gate;
    std::unique_ptr<llama_model, decltype(&llama_model_free)> model(nullptr, llama_model_free);
    void quiet(enum ggml_log_level, const char *, void *) {}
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
        if (!model) {
            static std::once_flag flag;
            std::call_once(flag, [](){llama_log_set(quiet, nullptr); llama_backend_init();});
            auto options = llama_model_default_params();
            options.n_gpu_layers = 0;
            options.use_mmap = true;
            const char *p = env->GetStringUTFChars(path, nullptr);
            model.reset(llama_model_load_from_file(p, options));
            env->ReleaseStringUTFChars(path, p);
            if (!model) return -1;
        }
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
        opts.n_threads=3; opts.n_threads_batch=3;
        std::unique_ptr<llama_context, decltype(&llama_free)> ctx(llama_init_from_model(model.get(),opts),llama_free);
        if (!ctx || llama_decode(ctx.get(),llama_batch_get_one(tokens.data(),n))!=0) return -1;
        const auto *logits = llama_get_logits_ith(ctx.get(),-1);
        if (!logits) return -1;
        return 1.f/(1.f+std::exp(logits[no]-logits[yes]));
    } catch (...) { return -1; }
}
