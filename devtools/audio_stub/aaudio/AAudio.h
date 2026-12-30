#pragma once
// A stand-in for Android's AAudio, so devtools/audio_out_test.cpp can run the real audio_out.cpp on a PC. No sound comes out:
// the test calls the callback itself.
#include <cstdint>
struct AAudioStream{}; struct AAudioStreamBuilder{}; typedef int32_t aaudio_result_t; typedef int32_t aaudio_data_callback_result_t; typedef int32_t aaudio_stream_state_t; typedef int32_t aaudio_performance_mode_t; typedef int32_t aaudio_sharing_mode_t;
enum { AAUDIO_CALLBACK_RESULT_CONTINUE=0, AAUDIO_CALLBACK_RESULT_STOP, AAUDIO_OK=0, AAUDIO_ERROR_TIMEOUT=-885, AAUDIO_ERROR_DISCONNECTED=-899, AAUDIO_CONTENT_TYPE_SONIFICATION=4, AAUDIO_FORMAT_PCM_FLOAT=2, AAUDIO_PERFORMANCE_MODE_LOW_LATENCY=12, AAUDIO_PERFORMANCE_MODE_NONE=10, AAUDIO_SHARING_MODE_EXCLUSIVE=0, AAUDIO_STREAM_STATE_UNINITIALIZED=0, AAUDIO_STREAM_STATE_UNKNOWN=1, AAUDIO_STREAM_STATE_OPEN=2, AAUDIO_STREAM_STATE_DISCONNECTED=13, AAUDIO_STREAM_STATE_STARTING=3, AAUDIO_STREAM_STATE_STARTED=4, AAUDIO_STREAM_STATE_PAUSING=5, AAUDIO_USAGE_GAME=14 };
typedef aaudio_data_callback_result_t (*AAudioStream_dataCallback)(AAudioStream*,void*,void*,int32_t); typedef void (*AAudioStream_errorCallback)(AAudioStream*,void*,aaudio_result_t);
extern AAudioStream g_as; extern AAudioStreamBuilder g_ab; extern AAudioStream_dataCallback g_cb; extern void* g_user; extern bool g_run; extern int64_t g_out;
#define F inline int32_t
F AAudio_createStreamBuilder(AAudioStreamBuilder**b){*b=&g_ab;return 0;}
inline void AAudioStreamBuilder_setChannelCount(AAudioStreamBuilder*,int){} inline void AAudioStreamBuilder_setFormat(AAudioStreamBuilder*,int){} inline void AAudioStreamBuilder_setPerformanceMode(AAudioStreamBuilder*,int){} inline void AAudioStreamBuilder_setUsage(AAudioStreamBuilder*,int){} inline void AAudioStreamBuilder_setContentType(AAudioStreamBuilder*,int){} inline void AAudioStreamBuilder_setSharingMode(AAudioStreamBuilder*,int){}
inline void AAudioStreamBuilder_setDataCallback(AAudioStreamBuilder*,AAudioStream_dataCallback c,void*u){g_cb=c;g_user=u;} inline void AAudioStreamBuilder_setErrorCallback(AAudioStreamBuilder*,AAudioStream_errorCallback,void*){}
inline int g_openResult = 0;
inline void (*g_beforeOpen)() = nullptr;
F AAudioStreamBuilder_openStream(AAudioStreamBuilder*,AAudioStream**s){if(g_beforeOpen)g_beforeOpen();*s=g_openResult?nullptr:&g_as;return g_openResult;} F AAudioStreamBuilder_delete(AAudioStreamBuilder*){return 0;}
F AAudioStream_close(AAudioStream*){g_run=false;return 0;} F AAudioStream_getBufferCapacityInFrames(AAudioStream*){return 3072;} F AAudioStream_getBufferSizeInFrames(AAudioStream*){return 192;} F AAudioStream_getFramesPerBurst(AAudioStream*){return 96;}
inline int64_t AAudioStream_getFramesWritten(AAudioStream*){return g_out;} F AAudioStream_getPerformanceMode(AAudioStream*){return 12;} F AAudioStream_getSampleRate(AAudioStream*){return 48000;} F AAudioStream_getSharingMode(AAudioStream*){return 0;}
F AAudioStream_getDeviceId(AAudioStream*){return 1;} F AAudioStream_getState(AAudioStream*){return 4;} F AAudioStream_getTimestamp(AAudioStream*,int,int64_t*,int64_t*){return -1;} F AAudioStream_getXRunCount(AAudioStream*){return 0;} F AAudioStream_requestPause(AAudioStream*){return 0;}
F AAudioStream_requestStart(AAudioStream*){g_run=true;return 0;} F AAudioStream_requestStop(AAudioStream*){return 0;} F AAudioStream_setBufferSizeInFrames(AAudioStream*,int n){return n;}
F AAudioStream_waitForStateChange(AAudioStream*,int,int32_t*s,int64_t){if(s)*s=4;return 0;} inline const char* AAudio_convertResultToText(int){return "";}
