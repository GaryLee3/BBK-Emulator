#ifndef BBK_ANDROID_SYS_UART_H
#define BBK_ANDROID_SYS_UART_H

#include <android/log.h>
#include <stdarg.h>
#include <stdio.h>

#if defined(BBK_ANDROID) && !defined(NDEBUG)
#ifdef __cplusplus
extern "C" {
#endif
void bbk_android_debug_log_write(const char* message);
#ifdef __cplusplus
}
#endif
#endif

static inline void sysprintf(const char* fmt, ...) {
    char buffer[1024];
    va_list args;
    va_start(args, fmt);
    vsnprintf(buffer, sizeof(buffer), fmt, args);
    va_end(args);
    __android_log_write(ANDROID_LOG_DEBUG, "BBKCore", buffer);
#if defined(BBK_ANDROID) && !defined(NDEBUG)
    bbk_android_debug_log_write(buffer);
#endif
}

#endif
