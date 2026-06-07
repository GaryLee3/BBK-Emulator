// Portable compatibility layer for the original BBK LM5980 Win32 emulator core.
#ifndef BBK5980_STDHDR_H_
#define BBK5980_STDHDR_H_

#include <algorithm>
#include <chrono>
#include <cctype>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <thread>

using BYTE = uint8_t;
using WORD = uint16_t;
using DWORD = uint32_t;
using BOOL = int;
using TCHAR = char;
using UINT = unsigned int;
using HINSTANCE = void*;
using __int64 = long long;

#ifndef TRUE
#define TRUE 1
#endif
#ifndef FALSE
#define FALSE 0
#endif
#ifndef NULL
#define NULL 0
#endif

#define MAX_PATH 260
#define MAX_KEY_NUM 61

#define dwFlashSize     0x00200000L
#define dwFlashStartAdr 0x00200000L
#define dwFlashEndAdr   0x00400000L

#define IDS_ROM_DATA_BIN  6
#define IDS_ROM_FLASH_BIN 7

#define __forceinline inline
#define ZeroMemory(ptr, bytes) std::memset((ptr), 0, (bytes))

// The original code used MSVC structured exceptions around memory access. Native
// Android does not have SEH; invalid memory is guarded before frame copy instead.
#ifndef _MSC_VER
#define __try if (true)
#define __except(x) else
#endif

struct RECT {
    int left;
    int top;
    int right;
    int bottom;
};

inline void SetRect(RECT* r, int left, int top, int right, int bottom) {
    if (!r) return;
    r->left = left;
    r->top = top;
    r->right = right;
    r->bottom = bottom;
}

inline void Sleep(unsigned int ms) {
    std::this_thread::sleep_for(std::chrono::milliseconds(ms));
}

inline void OutputDebugString(const char*) {}

// Win32 virtual key constants used by Keyboard.cpp.
#define VK_BACK    0x08
#define VK_TAB     0x09
#define VK_RETURN  0x0D
#define VK_SHIFT   0x10
#define VK_CONTROL 0x11
#define VK_CAPITAL 0x14
#define VK_ESCAPE  0x1B
#define VK_SPACE   0x20
#define VK_PRIOR   0x21
#define VK_NEXT    0x22
#define VK_END     0x23
#define VK_HOME    0x24
#define VK_LEFT    0x25
#define VK_UP      0x26
#define VK_RIGHT   0x27
#define VK_DOWN    0x28
#define VK_INSERT  0x2D
#define VK_DELETE  0x2E
#define VK_F1      0x70
#define VK_F2      0x71
#define VK_F3      0x72
#define VK_F4      0x73
#define VK_F5      0x74
#define VK_F6      0x75
#define VK_F7      0x76
#define VK_F8      0x77
#define VK_F9      0x78
#define VK_F10     0x79
#define VK_F11     0x7A
#define VK_F12     0x7B
#define VK_NUMPAD0 0x60
#define VK_NUMPAD1 0x61
#define VK_NUMPAD2 0x62
#define VK_NUMPAD3 0x63
#define VK_NUMPAD4 0x64
#define VK_NUMPAD5 0x65
#define VK_NUMPAD6 0x66
#define VK_NUMPAD7 0x67
#define VK_NUMPAD8 0x68
#define VK_NUMPAD9 0x69

extern HINSTANCE g_hInstance;

#include "Ms37020.h"

BOOL    MEM_Init();
BOOL    MEM_LoadRom();
void    MEM_Destroy();
void    MEM_ReadByte();
void    MEM_WriteByte();
DWORD   MEM_GetPhysicalAdr(DWORD dwLogicalAdr);
void    MEM_Poke(DWORD Adr, DWORD Value);
DWORD   MEM_Peek(DWORD Adr);
void    MEM_PokeL(DWORD Adr, DWORD Value);
DWORD   MEM_PeekL(DWORD Adr);

BOOL    MAP_Init();
BOOL    MAP_Destroy();
BYTE*   MAP_Append(TCHAR* szFile, BOOL bIsWrite);
void    BBK5980_SetRomPaths(const char* dataPath, const char* flashPath);

BOOL    KBD_Init();
void    KBD_SetKey(DWORD KeyCode);
void    KBD_SetKeyIndex(int Index);

BOOL    MCU_Init();
void    MCU_Reset();
void    MCU_InitReg();
void    MCU_Execute();
void    MCU_RTCPulse();
void    MCU_SetTicks(DWORD dwTicks);
void    MCU_SetIOEntryR(DWORD IO, void(*pIOR)());
void    MCU_SetIOEntryW(DWORD IO, void(*pIOW)());
DWORD   MCU_GetBankReg(DWORD dwIndex);
DWORD   MCU_GetPhysicalPC(DWORD PC);

void    FLS_Init();
BYTE    FLS_Read(DWORD dwAddress);
void    FLS_Write(DWORD dwAddress, BYTE Value);

BOOL    SC691_Init(void (*in_rdy)(BOOL), void (*out_rdy)(BOOL));
BOOL    SC691_Destroy();
void    SC691_Reset();
BYTE    SC691_Strobe(BYTE data, BOOL data_cmd, BOOL r_w);

void    LCD_SetCommand(int nCmd);

int     LoadString(HINSTANCE instance, unsigned int id, char* out, int max);

#endif
