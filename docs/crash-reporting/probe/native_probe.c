// Only bundled by the isolated probe init script. No arguments or file access.
#include <jni.h>
#include <android/set_abort_message.h>
#include <stdlib.h>

JNIEXPORT void JNICALL
Java_com_joeysretro_joey64_CrashProbeActivity_syntheticAbort(JNIEnv *env, jobject activity) {
    (void)env;
    (void)activity;
    android_set_abort_message("probe abort /storage/emulated/0/probeSensitive.z64");
    abort();
}
