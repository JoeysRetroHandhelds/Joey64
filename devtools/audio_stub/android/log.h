#pragma once
// A stand-in for Android's log (devtools/audio_out_test.cpp, joeylog_test.cpp).
#define ANDROID_LOG_VERBOSE 2
#define ANDROID_LOG_DEBUG 3
#define ANDROID_LOG_INFO 4
#define ANDROID_LOG_WARN 5
#define ANDROID_LOG_ERROR 6
#define ANDROID_LOG_FATAL 7
static inline int __android_log_write(int, const char*, const char*) { return 0; }
