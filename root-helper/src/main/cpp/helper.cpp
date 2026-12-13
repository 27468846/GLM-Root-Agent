#include <jni.h>
#include <string>

// 第一版占位：后续只暴露固定动作，不接收自由 shell 命令。
// 动作协议：check_root / read_file / backup_file / write_file / restore_backup。
extern "C" JNIEXPORT jstring JNICALL
Java_com_example_roothelper_RootHelperBridge_execute(
    JNIEnv* env,
    jobject /*thiz*/,
    jstring requestJson) {
    const char* input = env->GetStringUTFChars(requestJson, nullptr);
    std::string untouched = "implement_signed_action_parser";
    env->ReleaseStringUTFChars(requestJson, input);
    return env->NewStringUTF(untouched.c_str());
}
