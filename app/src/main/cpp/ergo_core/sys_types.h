#ifndef BBK_ANDROID_SYS_TYPES_H
#define BBK_ANDROID_SYS_TYPES_H

#include <stdint.h>

typedef int8_t s8;
typedef uint8_t u8;
typedef int16_t s16;
typedef uint16_t u16;
typedef int32_t s32;
typedef uint32_t u32;
typedef int64_t s64;
typedef uint64_t u64;

typedef float FLOAT;
typedef int INT;
typedef uint8_t BYTE;
typedef int BOOL;

#ifndef TRUE
#define TRUE 1
#endif

#ifndef FALSE
#define FALSE 0
#endif

#ifndef NULL
#ifdef __cplusplus
#define NULL 0
#else
#define NULL ((void*)0)
#endif
#endif

#ifndef __align
#define __align(n) __attribute__((aligned(n)))
#endif

#endif
