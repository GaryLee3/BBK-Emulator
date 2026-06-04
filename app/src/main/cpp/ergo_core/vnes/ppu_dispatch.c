#include <string.h>

#include "cpu_vnes.h"
#include "ppu_vnes.h"
#include "../nes_mapper.h"

void VPPU_Std_Init(void);
void VPPU_Std_Reset(void);
BYTE VPPU_Std_Read(WORD addr);
void VPPU_Std_Write(WORD addr, BYTE data);
void VPPU_Std_DMA(BYTE data);
void VPPU_Std_VBlankStart(void);
void VPPU_Std_VBlankEnd(void);
void VPPU_Std_FrameStart(void);
void VPPU_Std_FrameEnd(void);
void VPPU_Std_SetRenderScanline(INT scanline);
void VPPU_Std_ScanlineStart(void);
void VPPU_Std_ScanlineNext(void);
void VPPU_Std_Scanline(INT scanline, BOOL bMax, BOOL bLeftClip);
void VPPU_Std_DummyScanline(INT scanline);
BOOL VPPU_Std_IsNMIEnabled(void);
BOOL VPPU_Std_IsDispON(void);
BOOL VPPU_Std_IsBGON(void);
BOOL VPPU_Std_IsSPON(void);
BYTE VPPU_Std_GetBGCOLOR(void);
BOOL VPPU_Std_IsBGCLIP(void);
BOOL VPPU_Std_IsSPCLIP(void);
BOOL VPPU_Std_IsMONOCROME(void);
BOOL VPPU_Std_IsVBLANK(void);
BOOL VPPU_Std_IsSPHIT(void);
BOOL VPPU_Std_IsSPMAX(void);
BOOL VPPU_Std_IsPPUWE(void);
BOOL VPPU_Std_IsSprite0(INT scanline);
void VPPU_Std_SetScreenPtr(LPBYTE lpScn, LPBYTE lpMode);
LPBYTE VPPU_Std_GetScreenPtr(void);
INT VPPU_Std_GetScanlineNo(void);
void VPPU_Std_SetVSMode(BOOL bMode);
void VPPU_Std_SetVSSecurity(BYTE data);
void VPPU_Std_SetVSColorMap(INT nColorMap);
void VPPU_Std_SetVRamMem(int bank, void* mem);
void VPPU_Std_SetMirroring(int nt0, int nt1, int nt2, int nt3);
void VPPU_Std_GetDebugState(BYTE* reg2000, BYTE* reg2001, BYTE* reg2002, BYTE* reg2003, WORD* v, WORD* t, WORD* x);
void VPPU_Std_SetVariant(INT variant);
void VPPU_Std_SetBBK2007ContextMode(BOOL enable);

static INT s_variant = VPPU_VARIANT_STD;

static BYTE um_spram[0x100];
static BYTE um_palette[0x40];
static WORD um_ga;
static BYTE um_vram_reg;
static BOOL um_w2005_toggle;
static BOOL um_w2006_toggle;
static BYTE um_pos_x;
static BYTE um_pos_y;
static BYTE um_reg2000;
static BYTE um_reg2001;
static BYTE um_reg2002;
static BYTE um_reg2003;
static BYTE um_reg2008;
static LPBYTE um_screen;
static LPBYTE um_scanline;
static LPBYTE um_colormode;
static INT um_scanline_no;

static BYTE um_mapper_read(WORD addr) {
    if (NES_Mapper && NES_Mapper->PPURead) {
        return NES_Mapper->PPURead(addr);
    }
    return 0;
}

static void um_mapper_write(WORD addr, BYTE data) {
    if (NES_Mapper && NES_Mapper->PPUWrite) {
        NES_Mapper->PPUWrite(addr, data);
    }
}

static void um_reset(void) {
    um_ga = 0;
    um_vram_reg = 0;
    um_w2005_toggle = FALSE;
    um_w2006_toggle = FALSE;
    um_pos_x = 0;
    um_pos_y = 0;
    um_reg2000 = 0;
    um_reg2001 = 0;
    um_reg2002 = 0;
    um_reg2003 = 0;
    um_reg2008 = 0;
    um_scanline_no = 0;
    memset(um_spram, 0, sizeof(um_spram));
    memset(um_palette, 0, sizeof(um_palette));
    if (um_screen) {
        memset(um_screen, 0x3F, SCREEN_WIDTH * SCREEN_HEIGHT);
    }
    if (um_colormode) {
        memset(um_colormode, 0, SCREEN_HEIGHT);
    }
}

static BYTE um_read(WORD addr) {
    BYTE ret = 0;

    switch (addr) {
        case 0x2002:
            ret = um_reg2002;
            um_reg2002 &= 0x7F;
            um_w2005_toggle = FALSE;
            um_w2006_toggle = FALSE;
            break;
        case 0x2004:
            ret = um_spram[um_reg2003++];
            break;
        case 0x2007:
            ret = um_vram_reg;
            um_vram_reg = um_mapper_read(um_ga);
            um_ga = (WORD)(um_ga + ((um_reg2000 & 4) ? 32 : 1));
            break;
        case 0x2008:
            ret = um_reg2008;
            break;
        default:
            if (addr >= 0x2040 && addr < 0x2080) {
                ret = um_palette[addr & 0x3F];
            }
            break;
    }

    return ret;
}

static void um_write(WORD addr, BYTE data) {
    switch (addr) {
        case 0x2000:
            um_reg2000 = data;
            break;
        case 0x2001:
            um_reg2001 = data;
            break;
        case 0x2003:
            um_reg2003 = data;
            break;
        case 0x2004:
            um_spram[um_reg2003++] = data;
            break;
        case 0x2005:
            if (um_w2005_toggle) {
                um_pos_y = data;
            } else {
                um_pos_x = data;
            }
            um_w2005_toggle = !um_w2005_toggle;
            break;
        case 0x2006:
            if (um_w2006_toggle) {
                um_ga = (WORD)((um_ga & 0xFF00) | data);
            } else {
                um_ga = (WORD)((um_ga & 0x00FF) | ((WORD)data << 8));
            }
            um_w2006_toggle = !um_w2006_toggle;
            break;
        case 0x2007:
            um_mapper_write(um_ga, data);
            um_ga = (WORD)(um_ga + ((um_reg2000 & 4) ? 32 : 1));
            break;
        case 0x2008:
            um_reg2008 = data;
            break;
        default:
            if (addr >= 0x2040 && addr < 0x2080) {
                um_palette[addr & 0x3F] = data;
            }
            break;
    }
}

static void um_dma(BYTE data) {
    WORD addr = (WORD)data << 8;
    for (INT i = 0; i < 256; ++i) {
        um_spram[i] = VCPU_RD6502((WORD)(addr + i));
    }
}

static void um_set_render_scanline(INT scanline) {
    um_scanline_no = scanline;
    if (scanline < 240 && um_screen) {
        um_scanline = um_screen + SCREEN_WIDTH * scanline;
    } else {
        um_scanline = 0;
    }
}

static void um_scanline_draw(INT scanline) {
    if (!um_scanline) return;

    if (um_reg2001 & 0x08) {
        int tile_y = (scanline + um_pos_y) / 8;
        int tile_base = (um_reg2000 & 3) * 2048;
        int dst_x = 8;

        if (tile_y >= 32) {
            tile_y -= 32;
            if (um_reg2000 & 2) {
                tile_base -= 4096;
            } else {
                tile_base += 4096;
            }
        }

        for (int i = 0; i < 33; ++i) {
            int tile_x = (um_pos_x / 8) + i;
            int tile_addr;
            int tile_name;
            int tile_bank;
            int tile_offset;
            int tile_width;
            int y = (scanline + um_pos_y) & 7;
            int mask;
            BYTE plane[4];

            if (tile_x & 0x20) {
                tile_addr = tile_base + 2048 + tile_y * 32 * 2 + (tile_x & 31) * 2;
            } else {
                tile_addr = tile_base + tile_y * 32 * 2 + tile_x * 2;
            }

            tile_name = um_mapper_read((WORD)(tile_addr + 1)) * 256 + um_mapper_read((WORD)tile_addr);
            mask = i ? 0x80 : (0x80 >> (um_pos_x & 7));
            if (i == 0) {
                tile_width = 8 - (um_pos_x & 7);
            } else if (i == 32) {
                tile_width = um_pos_x & 7;
            } else {
                tile_width = 8;
            }

            if (um_reg2008 & 0x80) {
                tile_bank = (tile_name >> 12) & 0x0C;
                tile_offset = (tile_name & 0xFFE) * 16;
                plane[0] = um_mapper_read((WORD)(tile_offset + 0 + y));
                plane[1] = um_mapper_read((WORD)(tile_offset + 8 + y));
                plane[2] = um_mapper_read((WORD)(tile_offset + 16 + y));
                plane[3] = um_mapper_read((WORD)(tile_offset + 24 + y));

                for (int x = 0; x < tile_width && dst_x < SCREEN_WIDTH; ++x) {
                    int index = 0;
                    if (plane[0] & mask) index |= 1;
                    if (plane[1] & mask) index |= 2;
                    if (plane[2] & mask) index |= 4;
                    if (plane[3] & mask) index |= 8;
                    um_scanline[dst_x++] = um_palette[tile_bank * 4 + index];
                    mask >>= 1;
                }
            } else {
                tile_bank = tile_name >> 12;
                tile_offset = (tile_name & 0xFFF) * 16;
                plane[0] = um_mapper_read((WORD)(tile_offset + 0 + y));
                plane[1] = um_mapper_read((WORD)(tile_offset + 8 + y));

                for (int x = 0; x < tile_width && dst_x < SCREEN_WIDTH; ++x) {
                    int index = 0;
                    if (plane[0] & mask) index |= 1;
                    if (plane[1] & mask) index |= 2;
                    um_scanline[dst_x++] = um_palette[tile_bank * 4 + index];
                    mask >>= 1;
                }
            }
        }
    } else {
        memset(um_scanline, 0, SCREEN_WIDTH);
    }

    um_reg2002 &= (BYTE)~0x20;
    if (scanline > 239 || !(um_reg2001 & 0x10)) return;

    LPSPRITE sp = (LPSPRITE)um_spram;
    sp += 63;
    int sp_h = (um_reg2000 & 0x20) ? 16 : 8;
    for (int i = 0; i < 64; ++i) {
        int sp_y = sp->y + 1;
        if (scanline < sp_y || scanline >= sp_y + sp_h || (sp->attr & 0x20)) {
            sp--;
            continue;
        }

        int y = scanline - sp_y;
        int tile_base = ((um_reg2008 >> 2) & 3) << 12;
        int tile_offset = tile_base + sp->tile * 16;
        if (um_reg2000 & 0x20) {
            if (y < 8) {
                tile_offset -= 16;
            } else {
                y -= 8;
            }
        }

        BYTE plane0 = um_mapper_read((WORD)(tile_offset + y));
        BYTE plane1 = um_mapper_read((WORD)(tile_offset + 8 + y));
        int mask = 0x80;
        for (int x = 0; x < 8; ++x) {
            int dst = sp->x + 8 + x;
            int index = 0;
            if (plane0 & mask) index |= 1;
            if (plane1 & mask) index |= 2;
            if (index && dst >= 0 && dst < SCREEN_WIDTH) {
                index = (sp->attr & 3) * 4 + index;
                um_scanline[dst] = um_palette[16 + index];
            }
            mask >>= 1;
        }
        sp--;
    }
}

void VPPU_Init(void) {
    s_variant = VPPU_VARIANT_STD;
    VPPU_Std_Init();
    um_reset();
}

void VPPU_Reset(void) {
    s_variant = VPPU_VARIANT_STD;
    VPPU_Std_Reset();
    um_reset();
}

void VPPU_SetVariant(INT variant) {
    s_variant = variant;
    if (variant == VPPU_VARIANT_STD) {
        VPPU_Std_SetVariant(VPPU_VARIANT_STD);
    }
}

void VPPU_SwitchToStdFromUMState(void) {
    s_variant = VPPU_VARIANT_STD;
    VPPU_Std_Reset();
    VPPU_Std_SetVariant(VPPU_VARIANT_STD);
    VPPU_Std_SetBBK2007ContextMode(TRUE);
}

void VPPU_SetBBK2007ContextMode(BOOL enable) {
    VPPU_Std_SetBBK2007ContextMode(enable);
}

void VPPU_GetUM6576DebugState(BYTE* reg2000, BYTE* reg2001, BYTE* pos_x, BYTE* pos_y, BYTE* reg2008) {
    if (reg2000) *reg2000 = um_reg2000;
    if (reg2001) *reg2001 = um_reg2001;
    if (pos_x) *pos_x = um_pos_x;
    if (pos_y) *pos_y = um_pos_y;
    if (reg2008) *reg2008 = um_reg2008;
}

void VPPU_GetStdDebugState(BYTE* reg2000, BYTE* reg2001, BYTE* reg2002, BYTE* reg2003, WORD* v, WORD* t, WORD* x) {
    VPPU_Std_GetDebugState(reg2000, reg2001, reg2002, reg2003, v, t, x);
}

BYTE VPPU_Read(WORD addr) {
    return s_variant == VPPU_VARIANT_UM6576 ? um_read(addr) : VPPU_Std_Read(addr);
}

void VPPU_Write(WORD addr, BYTE data) {
    if (s_variant == VPPU_VARIANT_UM6576) {
        um_write(addr, data);
    } else {
        VPPU_Std_Write(addr, data);
    }
}

void VPPU_DMA(BYTE data) {
    if (s_variant == VPPU_VARIANT_UM6576) {
        um_dma(data);
    } else {
        VPPU_Std_DMA(data);
    }
}

void VPPU_VBlankStart(void) {
    if (s_variant == VPPU_VARIANT_UM6576) {
        um_reg2002 |= 0x80;
    } else {
        VPPU_Std_VBlankStart();
    }
}

void VPPU_VBlankEnd(void) {
    if (s_variant == VPPU_VARIANT_UM6576) {
        um_reg2002 &= 0x7F;
    } else {
        VPPU_Std_VBlankEnd();
    }
}

void VPPU_FrameStart(void) {
    if (s_variant == VPPU_VARIANT_UM6576) return;
    VPPU_Std_FrameStart();
}

void VPPU_FrameEnd(void) {
    if (s_variant == VPPU_VARIANT_UM6576) return;
    VPPU_Std_FrameEnd();
}

void VPPU_SetRenderScanline(INT scanline) {
    if (s_variant == VPPU_VARIANT_UM6576) {
        um_set_render_scanline(scanline);
    } else {
        VPPU_Std_SetRenderScanline(scanline);
    }
}

void VPPU_ScanlineStart(void) {
    if (s_variant == VPPU_VARIANT_UM6576) return;
    VPPU_Std_ScanlineStart();
}

void VPPU_ScanlineNext(void) {
    if (s_variant == VPPU_VARIANT_UM6576) return;
    VPPU_Std_ScanlineNext();
}

void VPPU_Scanline(INT scanline, BOOL bMax, BOOL bLeftClip) {
    if (s_variant == VPPU_VARIANT_UM6576) {
        um_scanline_draw(scanline);
    } else {
        VPPU_Std_Scanline(scanline, bMax, bLeftClip);
    }
}

void VPPU_DummyScanline(INT scanline) {
    if (s_variant == VPPU_VARIANT_UM6576) return;
    VPPU_Std_DummyScanline(scanline);
}

BOOL VPPU_IsNMIEnabled(void) {
    return s_variant == VPPU_VARIANT_UM6576 ? (um_reg2000 & 0x80) : VPPU_Std_IsNMIEnabled();
}

BOOL VPPU_IsDispON(void) {
    return s_variant == VPPU_VARIANT_UM6576 ? (um_reg2001 & 0x18) : VPPU_Std_IsDispON();
}

BOOL VPPU_IsBGON(void) {
    return s_variant == VPPU_VARIANT_UM6576 ? (um_reg2001 & 0x08) : VPPU_Std_IsBGON();
}

BOOL VPPU_IsSPON(void) {
    return s_variant == VPPU_VARIANT_UM6576 ? (um_reg2001 & 0x10) : VPPU_Std_IsSPON();
}

BYTE VPPU_GetBGCOLOR(void) {
    return s_variant == VPPU_VARIANT_UM6576 ? 0 : VPPU_Std_GetBGCOLOR();
}

BOOL VPPU_IsBGCLIP(void) { return s_variant == VPPU_VARIANT_UM6576 ? FALSE : VPPU_Std_IsBGCLIP(); }
BOOL VPPU_IsSPCLIP(void) { return s_variant == VPPU_VARIANT_UM6576 ? FALSE : VPPU_Std_IsSPCLIP(); }
BOOL VPPU_IsMONOCROME(void) { return s_variant == VPPU_VARIANT_UM6576 ? FALSE : VPPU_Std_IsMONOCROME(); }
BOOL VPPU_IsVBLANK(void) { return s_variant == VPPU_VARIANT_UM6576 ? (um_reg2002 & 0x80) : VPPU_Std_IsVBLANK(); }
BOOL VPPU_IsSPHIT(void) { return s_variant == VPPU_VARIANT_UM6576 ? FALSE : VPPU_Std_IsSPHIT(); }
BOOL VPPU_IsSPMAX(void) { return s_variant == VPPU_VARIANT_UM6576 ? FALSE : VPPU_Std_IsSPMAX(); }
BOOL VPPU_IsPPUWE(void) { return s_variant == VPPU_VARIANT_UM6576 ? FALSE : VPPU_Std_IsPPUWE(); }
BOOL VPPU_IsSprite0(INT scanline) { return s_variant == VPPU_VARIANT_UM6576 ? FALSE : VPPU_Std_IsSprite0(scanline); }

void VPPU_SetScreenPtr(LPBYTE lpScn, LPBYTE lpMode) {
    um_screen = lpScn;
    um_colormode = lpMode;
    VPPU_Std_SetScreenPtr(lpScn, lpMode);
}

LPBYTE VPPU_GetScreenPtr(void) {
    return s_variant == VPPU_VARIANT_UM6576 ? um_screen : VPPU_Std_GetScreenPtr();
}

INT VPPU_GetScanlineNo(void) {
    return s_variant == VPPU_VARIANT_UM6576 ? um_scanline_no : VPPU_Std_GetScanlineNo();
}

void VPPU_SetVSMode(BOOL bMode) { VPPU_Std_SetVSMode(bMode); }
void VPPU_SetVSSecurity(BYTE data) { VPPU_Std_SetVSSecurity(data); }
void VPPU_SetVSColorMap(INT nColorMap) { VPPU_Std_SetVSColorMap(nColorMap); }
void VPPU_SetVRamMem(int bank, void* mem) { VPPU_Std_SetVRamMem(bank, mem); }
void VPPU_SetMirroring(int nt0, int nt1, int nt2, int nt3) { VPPU_Std_SetMirroring(nt0, nt1, nt2, nt3); }
