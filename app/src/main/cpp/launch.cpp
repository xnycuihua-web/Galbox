#include <jni.h>
#include <dlfcn.h>
#include <android/log.h>

// 1.4.4 ARM64 uses GNU strings. The engine constructs and retains the
// single launch path for the lifetime of this isolated game process.
struct EngineString {
    void* data;
    ~EngineString() {}
};

extern "C" JNIEXPORT jboolean JNICALL
Java_cn_galbox_GameActivity_startProject(JNIEnv* env, jclass, jbyteArray path) {
    void* lib = dlopen("libkrkr2.so", RTLD_NOW);
    if (!lib) return JNI_FALSE;
    using Scene = void* (*)();
    using Format = EngineString (*)(const char*, ...);
    using Start = bool (*)(void*, const EngineString&);
    auto scene = reinterpret_cast<Scene>(dlsym(lib, "_ZN12TVPMainScene11GetInstanceEv"));
    auto format = reinterpret_cast<Format>(dlsym(lib, "_ZN7cocos2d11StringUtils6formatEPKcz"));
    auto start = reinterpret_cast<Start>(dlsym(lib, "_ZN12TVPMainScene11startupFromERKSs"));
    if (!scene || !format || !start) return JNI_FALSE;
    void* instance = scene();
    if (!instance) return JNI_FALSE;
    auto bytes = env->GetByteArrayElements(path, nullptr);
    if (!bytes) return JNI_FALSE;
    EngineString filename = format("%s", reinterpret_cast<const char*>(bytes));
    env->ReleaseByteArrayElements(path, bytes, JNI_ABORT);
    bool ok = start(instance, filename);
    __android_log_print(ANDROID_LOG_INFO, "GalBox", "startupFrom accepted=%d", ok);
    return ok;
}
