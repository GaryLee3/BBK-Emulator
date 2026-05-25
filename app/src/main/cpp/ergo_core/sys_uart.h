#ifndef BBK_ANDROID_SYS_UART_H
#define BBK_ANDROID_SYS_UART_H

#include <android/log.h>
#include <stdarg.h>
#include <stdio.h>

static inline void sysprintf(const char* fmt, ...) {
    char buffer[1024];
    va_list args;
    va_start(args, fmt);
    vsnprintf(buffer, sizeof(buffer), fmt, args);
    va_end(args);
    __android_log_write(ANDROID_LOG_DEBUG, "BBKCore", buffer);
}

#endif
