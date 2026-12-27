#pragma once
#define ANDROID_LOG_INFO 4
#define ANDROID_LOG_WARN 5
#define ANDROID_LOG_ERROR 6
static inline int __android_log_print(int pri, const char *tag, const char *fmt, ...) {(void)pri;(void)tag;(void)fmt;return 0;}
typedef int android_LogPriority;
#define ANDROID_LOG_FATAL 7
#define ANDROID_LOG_DEBUG 3
