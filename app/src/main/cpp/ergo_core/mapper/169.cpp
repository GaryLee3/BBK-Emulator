#include <ctype.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "nes_fdc.h"
#include "sys_cfg.h"
#include "../vnes/ppu_vnes.h"

#define YX_PRG_RAM_SIZE (1024 * 1024)
#define YX_SYS_RAM_SIZE (32 * 1024)
#define YX_CHR_RAM_SIZE (512 * 1024)
#define YX_CD_MAX_SIZE  (8 * 1024 * 1024)
#define YX_BANK_ROM 0
#define YX_BANK_RAM 1
#define YX_USAGE_VCD_COMPUTER 0xF0
#define YX_USAGE_VCD_MENU_EXIT 0xF1
#define YX_USAGE_VCD_HELP 0xF2

extern unsigned char* romfile;
extern void* MapperContext;
extern u32 NESrom_crc32;
extern int bbk_android_machine_type;
extern int yuxing_cdv_mode;
extern unsigned char yuxing_cdv_header[0x800];
extern unsigned char yuxing_cdv_trainer[0x2000];
extern int yuxing_cdv_trainer_size;
extern volatile unsigned char key_bitmap[32];
extern unsigned char mouse_key;
extern signed short mouse_delta_x;
extern signed short mouse_delta_y;
extern ergo_sys_cfg_t g_ergo_sys_cfg;
extern FDC theFDC;

void Joy_Write4016(unsigned char data);
unsigned char Joy_Read4016(void);
unsigned char Joy_Read4017(void);

#ifdef BBK_ANDROID
void bbk_android_note_mouse_requested(void);
#endif

#define KEY_SCODE(c) (key_bitmap[(c) / 8] & (1 << ((c) % 8)))

typedef struct {
	unsigned char* buf;
	int file_size;
	int read_complete;
	unsigned char cmd[20];
	unsigned char base_sector[3];
	unsigned char reg4016[0x100];
	unsigned char port4016;
	unsigned char key_byte_index;
	unsigned char write_byte;
	unsigned char read4016;
	unsigned short key_send;
	unsigned short key_init;
	const unsigned char* active_cmd;
	int buf_pos;
	int buf_base;
	int buf_seek;
	int cmd_index;
	int key_send_bit;
	int move;
	int reading;
	int can_read_data;
	int success;
	int cd_read;
	int keyboard_active;
} YXCD;

typedef struct {
	unsigned char bits[64];
	int bit_count;
	int bit_pos;
	int mouse_clock;
	int selected;
} YXMouse;

typedef struct {
	unsigned char prg_ram[YX_PRG_RAM_SIZE];
	unsigned char sys_ram[YX_SYS_RAM_SIZE];
	unsigned char chr_ram[YX_CHR_RAM_SIZE];
	unsigned char* cpu_page[8];
	unsigned char cpu_type[8];
	unsigned char reg[8];
	unsigned char cmd4800_6;
	unsigned char cmd4800_7;
	unsigned char cmd4800_8;
	unsigned char cmd5500_3;
	unsigned char cmd5500_8;
	unsigned char cmd5501_8;
	unsigned char mmc3_mode;
	unsigned char mmc3_reg;
	unsigned char mmc3_prg0;
	unsigned char mmc3_prg1;
	unsigned char mmc3_chr4;
	unsigned char mmc3_chr5;
	unsigned char mmc3_chr6;
	unsigned char mmc3_chr7;
	unsigned char yx_type;
	unsigned char pram_mask;
	unsigned char cram_mask;
	unsigned char cram1_mask;
	unsigned char nt_data;
	unsigned char a3;
	int key_map_row;
	int disk_access;
	int disk_access_pulse;
	int kbd_led;
	int is_vcd;
	int bin_mode;
	unsigned char* bios;
	int bios_size;
	YXCD cd;
	YXMouse mouse;
} Mapper169;

static const unsigned char YX_CD_CMDS[][3] = {
	{0x00, 1, 0x01},
	{0x96, 1, 0x69},
	{0xAA, 1, 0x06},
	{0x06, 1, 0x00},
	{0x15, 1, 0x00},
	{0xA5, 6, 0x06},
};

static const unsigned char YX_KEY_MAP[14][8] = {
	{0x29, 0x42, 0x24, 0x15, 0x04, 0x00, 0x00, 0xE1},
	{0x00, 0x58, 0x00, 0x55, 0x54, 0x52, 0x2A, 0x45},
	{0x00, 0x00, 0x00, 0x57, 0x53, 0x50, 0x51, 0x4F},
	{0x00, 0x5F, 0x60, 0x56, 0x61, 0x44, 0x4D, 0x4E},
	{0x41, 0x23, 0x08, 0x30, 0x0F, 0x1D, 0x11, 0x2C},
	{0x40, 0x22, 0x1A, 0x2F, 0x0E, 0x4C, 0x05, 0x38},
	{0x3F, 0x21, 0x14, 0x13, 0x0D, 0x31, 0x19, 0x37},
	{0x3E, 0x20, 0x2E, 0x12, 0x0B, 0x34, 0x06, 0x36},
	{0x3D, 0x1F, 0x2D, 0x0C, 0x0A, 0x33, 0x1B, 0x10},
	{0x3C, 0x1E, 0x27, 0x18, 0x09, 0x39, 0xE3, 0x00},
	{0x3B, 0x35, 0x26, 0x1C, 0x07, 0xE0, 0xE2, 0x47},
	{0x3A, 0x28, 0x25, 0x17, 0x16, 0x00, 0xE7, 0x65},
	{0x63, 0x43, 0x5C, 0x5E, 0x5D, 0x49, 0x4A, 0x4B},
	{0x00, 0x62, 0x59, 0x5B, 0x5A, 0x46, 0x2B, 0x48},
};

static Mapper169* yx_ctx(void)
{
	return (Mapper169*)MapperContext;
}

static void yx_note_disk_access(Mapper169* thiz)
{
	if (!thiz) return;
	thiz->disk_access = 1;
	thiz->disk_access_pulse = 4;
}

static int yx_has_suffix(const char* path, const char* suffix)
{
	size_t plen;
	size_t slen;
	if (!path || !suffix) return 0;
	plen = strlen(path);
	slen = strlen(suffix);
	if (plen < slen) return 0;
	path += plen - slen;
	while (*path && *suffix) {
		if (tolower((unsigned char)*path) != tolower((unsigned char)*suffix)) return 0;
		path++;
		suffix++;
	}
	return 1;
}

static unsigned char yx_clamp_bank(unsigned char bank, int count)
{
	if (count <= 0) return 0;
	return (unsigned char)(bank % count);
}

static void yx_update_cram1_mask(Mapper169* thiz)
{
	int count = (thiz->cram_mask + 1) * 8;
	if (count < 1) count = 1;
	if (count > YX_CHR_RAM_SIZE / 0x400) count = YX_CHR_RAM_SIZE / 0x400;
	if (count > 256) count = 256;
	thiz->cram1_mask = (unsigned char)(count - 1);
}

static void yx_set_cpu_page(Mapper169* thiz, int page, unsigned char* mem, unsigned char type)
{
	if (page < 0 || page >= 8) return;
	thiz->cpu_page[page] = mem;
	thiz->cpu_type[page] = type;
	switch (page) {
		case 2: set_CPU_bank2_mem(mem); break;
		case 3: set_CPU_bank3_mem(mem); break;
		case 4: set_CPU_bank4_mem(mem); break;
		case 5: set_CPU_bank5_mem(mem); break;
		case 6: set_CPU_bank6_mem(mem); break;
		case 7: set_CPU_bank7_mem(mem); break;
		default: break;
	}
}

static void yx_set_ram8(Mapper169* thiz, int page, unsigned char bank)
{
	int count = (thiz->pram_mask + 1) * 2;
	bank = yx_clamp_bank(bank, count);
	yx_set_cpu_page(thiz, page, thiz->prg_ram + bank * 0x2000, YX_BANK_RAM);
}

static void yx_set_ram16(Mapper169* thiz, int page, unsigned char bank)
{
	int count = thiz->pram_mask + 1;
	bank = yx_clamp_bank(bank, count);
	yx_set_cpu_page(thiz, page, thiz->prg_ram + bank * 0x4000, YX_BANK_RAM);
	yx_set_cpu_page(thiz, page + 1, thiz->prg_ram + bank * 0x4000 + 0x2000, YX_BANK_RAM);
}

static void yx_set_sysram8(Mapper169* thiz, int page, unsigned char bank)
{
	int count = YX_SYS_RAM_SIZE / 0x2000;
	bank = yx_clamp_bank(bank, count);
	yx_set_cpu_page(thiz, page, thiz->sys_ram + bank * 0x2000, YX_BANK_RAM);
}

static void yx_set_rom32(Mapper169* thiz, unsigned char bank)
{
	int count = thiz->bios_size / 0x8000;
	int base;
	if (count <= 0) count = 1;
	bank = yx_clamp_bank(bank, count);
	base = bank * 0x8000;
	yx_set_cpu_page(thiz, 4, thiz->bios + base + 0x0000, YX_BANK_ROM);
	yx_set_cpu_page(thiz, 5, thiz->bios + base + 0x2000, YX_BANK_ROM);
	yx_set_cpu_page(thiz, 6, thiz->bios + base + 0x4000, YX_BANK_ROM);
	yx_set_cpu_page(thiz, 7, thiz->bios + base + 0x6000, YX_BANK_ROM);
}

static void yx_set_vram1(Mapper169* thiz, int page, unsigned char bank)
{
	bank = yx_clamp_bank(bank, thiz->cram1_mask + 1);
	VPPU_SetVRamMem(page & 7, thiz->chr_ram + bank * 0x400);
}

static void yx_set_vram4(Mapper169* thiz, int page, unsigned char bank)
{
	int base = (bank & 0x1F) * 4;
	for (int i = 0; i < 4; ++i) yx_set_vram1(thiz, page + i, (unsigned char)(base + i));
}

static void yx_set_vram8(Mapper169* thiz, unsigned char bank)
{
	int base = (bank & thiz->cram_mask) * 8;
	for (int i = 0; i < 8; ++i) yx_set_vram1(thiz, i, (unsigned char)(base + i));
}

static int yx_split_2scr(Mapper169* thiz)
{
	return thiz && (thiz->reg[1] & 0x80) && !(thiz->reg[2] & 0x80);
}

static int yx_split_4scr(Mapper169* thiz)
{
	return thiz && (thiz->reg[1] & 0x80) && (thiz->reg[2] & 0x80);
}

static void yx_configure_memory_type(Mapper169* thiz)
{
	thiz->yx_type = 0;
	thiz->pram_mask = 0x3F;
	thiz->cram_mask = 0x0F;
	switch (NESrom_crc32) {
		case 0xCEAC04C7: /* YX_V4.0 */
			thiz->yx_type = 7;
			thiz->pram_mask = 0x01;
			thiz->cram_mask = 0x03;
			break;
		case 0x3B02AF09: /* YX_V5.0 */
		case 0x871254E8: /* YX_V5.0 + WuBi */
			thiz->yx_type = 1;
			thiz->pram_mask = 0x01;
			thiz->cram_mask = 0x03;
			break;
		case 0x3DF65263: /* YX_V7.0 */
			thiz->yx_type = 2;
			thiz->pram_mask = 0x07;
			thiz->cram_mask = 0x03;
			break;
		case 0x6BA6BD80: /* YX_V8.0-C */
			thiz->yx_type = 3;
			thiz->pram_mask = 0x07;
			thiz->cram_mask = 0x03;
			break;
		case 0x2B1B969E: /* YX_V8.2-D */
		case 0xA70FD0F3: /* YX_V8.3-D */
			thiz->yx_type = 4;
			thiz->pram_mask = 0x07;
			thiz->cram_mask = 0x03;
			break;
		case 0x6085FEE8: /* YX_V9.0-98 */
			thiz->yx_type = 5;
			thiz->pram_mask = 0x3F;
			thiz->cram_mask = 0x0F;
			break;
		case 0x2A1E4D89: /* YX_V9.2-98 */
		case 0x5C6CE13E: /* YX_V9.2-F */
		case 0x011D8EBC: /* YuxingVCD315 */
			thiz->yx_type = 6;
			thiz->pram_mask = 0x3F;
			thiz->cram_mask = 0x1F;
			break;
		default:
			break;
	}
	yx_update_cram1_mask(thiz);
}

static unsigned char yx_last_8k_bank(Mapper169* thiz, int offset_from_end)
{
	int count = (thiz->pram_mask + 1) * 2;
	if (count <= 0) return 0;
	if (offset_from_end >= count) return 0;
	return (unsigned char)(count - 1 - offset_from_end);
}

static void yx_apply_cdv_tail_patch(Mapper169* thiz, int prg_size)
{
	static const unsigned char marker[8] = {0x08, 0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x0E, 0x0F};
	if (prg_size < 16) return;
	if (memcmp(thiz->prg_ram + prg_size - 8, marker, sizeof(marker)) == 0) {
		memcpy(thiz->prg_ram + prg_size - 16, yuxing_cdv_header + 0x3F0, 16);
	}
}

static int yx_setup_bin_mode(Mapper169* thiz)
{
	int prg_size;
	int chr_size;
	int prg_16k_count;
	int chr_8k_count;
	if (!yuxing_cdv_mode || !romfile || !RomHeader) return 0;

	prg_size = RomHeader->num_16k_rom_banks * 0x4000;
	chr_size = RomHeader->num_8k_vrom_banks * 0x2000;
	if (prg_size <= 0) return 0;
	if (prg_size > YX_PRG_RAM_SIZE) prg_size = YX_PRG_RAM_SIZE;
	if (chr_size > YX_CHR_RAM_SIZE) chr_size = YX_CHR_RAM_SIZE;

	memset(thiz->prg_ram, 0, sizeof(thiz->prg_ram));
	memset(thiz->chr_ram, 0, sizeof(thiz->chr_ram));
	memcpy(thiz->prg_ram, romfile + 16, (size_t)prg_size);
	if (chr_size > 0) {
		memcpy(thiz->chr_ram, romfile + 16 + RomHeader->num_16k_rom_banks * 0x4000,
				(size_t)chr_size);
	}
	memset(thiz->sys_ram, 0, sizeof(thiz->sys_ram));
	if (yuxing_cdv_trainer_size > 0) {
		int copy = yuxing_cdv_trainer_size;
		if (copy > YX_SYS_RAM_SIZE) copy = YX_SYS_RAM_SIZE;
		memcpy(thiz->sys_ram, yuxing_cdv_trainer, (size_t)copy);
	}
	yx_apply_cdv_tail_patch(thiz, prg_size);

	prg_16k_count = prg_size / 0x4000;
	if (prg_16k_count < 1) prg_16k_count = 1;
	chr_8k_count = chr_size / 0x2000;
	thiz->bin_mode = 1;
	thiz->bios = thiz->prg_ram;
	thiz->bios_size = prg_size;
	thiz->pram_mask = (unsigned char)(prg_16k_count - 1);
	thiz->cram_mask = (unsigned char)((chr_8k_count > 0 ? chr_8k_count : 0x20) - 1);
	yx_update_cram1_mask(thiz);

	yx_set_sysram8(thiz, 3, 0);
	yx_set_vram8(thiz, 0);
	if (yuxing_cdv_header[3] & 0x08) {
		VPPU_SetMirroring(0, 0, 1, 1);
	} else {
		VPPU_SetMirroring(0, 1, 0, 1);
	}
	VPPU_SetExtLatchMode(0);

	switch (yuxing_cdv_header[3] & 0x07) {
		case 1:
			thiz->mmc3_mode = 1;
			thiz->mmc3_prg0 = 0;
			thiz->mmc3_prg1 = 1;
			yx_set_ram8(thiz, 4, thiz->mmc3_prg0);
			yx_set_ram8(thiz, 5, thiz->mmc3_prg1);
			yx_set_ram8(thiz, 6, yx_last_8k_bank(thiz, 1));
			yx_set_ram8(thiz, 7, yx_last_8k_bank(thiz, 0));
			break;
		case 2:
		case 3:
			thiz->reg[1] = 0x20;
			thiz->reg[2] = 0x04;
			thiz->cmd4800_6 = 0x20;
			thiz->cmd5500_3 = 0x04;
			yx_set_ram16(thiz, 4, 0);
			yx_set_ram16(thiz, 6, thiz->pram_mask);
			break;
		default:
			yx_set_ram16(thiz, 4, 0);
			yx_set_ram16(thiz, 6, thiz->pram_mask);
			break;
	}
	return 1;
}

static const unsigned char* yx_cd_find_cmd(unsigned char cmd)
{
	for (int i = 0; i < (int)(sizeof(YX_CD_CMDS) / sizeof(YX_CD_CMDS[0])); ++i) {
		if (YX_CD_CMDS[i][0] == cmd) return YX_CD_CMDS[i];
	}
	return 0;
}

static void yx_cd_reset(YXCD* cd)
{
	unsigned char* buf = cd->buf;
	int file_size = cd->file_size;
	memset(cd, 0, sizeof(*cd));
	cd->buf = buf;
	cd->file_size = file_size;
	cd->base_sector[2] = 0xFF;
	cd->reg4016[2] = 0x0F;
	cd->reg4016[6] = 0x0F;
	cd->cd_read = 1;
	cd->active_cmd = yx_cd_find_cmd(0);
	cd->read4016 = cd->active_cmd ? cd->active_cmd[2] : 0;
}

static void yx_cd_unload(YXCD* cd)
{
	if (cd->buf) free(cd->buf);
	cd->buf = 0;
	cd->file_size = 0;
}

static int yx_cd_load(YXCD* cd, const char* path)
{
	FILE* fp;
	long len;
	if (!yx_has_suffix(path, ".bin")) return 0;
	fp = fopen(path, "rb");
	if (!fp) return 0;
	fseek(fp, 0, SEEK_END);
	len = ftell(fp);
	fseek(fp, 0, SEEK_SET);
	if (len <= 0 || len > YX_CD_MAX_SIZE) {
		fclose(fp);
		return 0;
	}
	yx_cd_unload(cd);
	cd->buf = (unsigned char*)malloc((size_t)len);
	if (!cd->buf) {
		fclose(fp);
		return 0;
	}
	if (fread(cd->buf, 1, (size_t)len, fp) != (size_t)len) {
		fclose(fp);
		yx_cd_unload(cd);
		return 0;
	}
	fclose(fp);
	cd->file_size = (int)len;
	yx_cd_reset(cd);
	return 1;
}

static int yx_key_pressed(unsigned char usage)
{
	if (!usage) return 0;
	return KEY_SCODE(usage) ? 1 : 0;
}

static unsigned char yx_current_serial_key(void)
{
	unsigned char key = 0;
	if (yx_key_pressed(YX_USAGE_VCD_COMPUTER)) return (unsigned char)~0x50;
	if (yx_key_pressed(YX_USAGE_VCD_MENU_EXIT)) return (unsigned char)~0x7E;
	if (yx_key_pressed(YX_USAGE_VCD_HELP)) return (unsigned char)~0x58;
	for (int r = 0; r < 14; ++r) {
		for (int i = 0; i < 8; ++i) {
			unsigned char usage = YX_KEY_MAP[r][i];
			if (yx_key_pressed(usage)
					|| (usage == 0xE1 && yx_key_pressed(0xE5))
					|| (usage == 0xE0 && yx_key_pressed(0xE4))
					|| (usage == 0xE2 && yx_key_pressed(0xE6))) {
				key = (unsigned char)~((r << 3) | i);
			}
		}
	}
	return key;
}

static void yx_cd_key_write(YXCD* cd, unsigned char data)
{
	unsigned char key;
	unsigned char mod = 0;
	cd->key_init = (unsigned short)((cd->key_init << 8) | data);
	if (cd->key_init != 0xFFFE) return;
	cd->keyboard_active = 1;
	if (cd->key_byte_index) return;
	cd->key_byte_index = 1;
	key = yx_current_serial_key();
	if (yx_key_pressed(0xE0) || yx_key_pressed(0xE4)) mod |= 1 << 6;
	if (yx_key_pressed(0xE1) || yx_key_pressed(0xE5)) mod |= 1 << 5;
	if (yx_key_pressed(0xE2) || yx_key_pressed(0xE6)) mod |= 1 << 7;
	cd->key_send = (unsigned short)(
			((((((key >> 2) & 0x18) | 3) | ((~mod) & 0xE0)) & (key ? 0xFF : 0xFC)) << 8)
			| (((key << 3) | 3) & 0xFB));
	cd->key_send_bit = 16;
}

static unsigned char yx_cd_key_read(YXCD* cd)
{
	if (--cd->key_send_bit <= 0) cd->keyboard_active = 0;
	return (unsigned char)((cd->key_send >> cd->key_send_bit) & 1);
}

static void yx_cd_update_status(YXCD* cd)
{
	cd->cmd[cd->cmd_index] = cd->write_byte;
	if (!cd->cmd_index) {
		cd->active_cmd = yx_cd_find_cmd(cd->write_byte);
		if (cd->active_cmd) cd->read4016 = cd->active_cmd[2];
	}
	if (!cd->active_cmd) {
		cd->cmd_index = 0;
		return;
	}
	if (++cd->cmd_index >= cd->active_cmd[1]) {
		cd->cmd_index = 0;
		switch (cd->active_cmd[0]) {
			case 0x06:
				if (cd->base_sector[2] == 0xFE) {
					memcpy(cd->base_sector, &cd->cmd[1], 3);
					cd->buf_base = cd->buf_seek;
				}
				cd->success = 1;
				break;
			case 0x15:
				cd->buf_seek = cd->success ? 0x4800 : cd->buf_seek + 0x800;
				cd->success = 0;
				if (cd->buf_seek + 0x800 > cd->file_size) cd->buf_seek = 0;
				cd->buf_pos = cd->buf_seek;
				break;
			case 0xA5:
				if (cd->base_sector[2] == 0xFF) {
					cd->base_sector[2] = 0xFE;
					cd->buf_pos = 0xC800;
					if (cd->file_size > 0x12 && cd->buf[0x10] == 0x46 && cd->buf[0x11] == 0xFC) {
						cd->buf_pos = 0x8800;
					}
					if (cd->file_size > 0x12 && cd->buf[0x10] == 0x15 && cd->buf[0x11] == 0xDF) {
						cd->buf_pos = 0x9000;
					}
				} else {
					int sec = ((cd->cmd[2] - cd->base_sector[1]
							+ ((cd->cmd[1] - cd->base_sector[0]) & 1) * 0x3C) * 0x4B)
							+ cd->cmd[3] - cd->base_sector[2];
					cd->buf_pos = sec * 0x800 + cd->buf_base;
					if (cd->buf_pos < 0) cd->buf_pos = 0;
				}
				if (cd->buf_pos >= cd->file_size) cd->buf_pos = 0;
				cd->buf_seek = cd->buf_pos;
				break;
			default:
				break;
		}
	}
}

static int yx_cd_read(YXCD* cd, unsigned short addr, unsigned char* data)
{
	if (!cd->buf) return 0;
	switch (addr) {
		case 0x4016:
			if (cd->keyboard_active) {
				if (cd->key_byte_index != 1 && cd->key_byte_index != 2) return 0;
				cd->key_byte_index = 2;
				*data = yx_cd_key_read(cd);
				return 1;
			}
			if (!cd->cd_read) return 0;
			*data = (cd->read4016 & 1) ? 0 : 0x0F;
			cd->reading = 0;
			return 1;
		case 0x4017:
			if (cd->keyboard_active) {
				if (cd->key_byte_index != 2 && cd->key_byte_index) {
					cd->key_byte_index = 0;
					return 0;
				}
				*data = yx_cd_key_read(cd);
				cd->key_byte_index = 0;
				return 1;
			}
			if (!cd->cd_read) return 0;
			*data = cd->reg4016[cd->port4016];
			cd->can_read_data = 1;
			return 1;
		case 0x4207:
			if (!cd->can_read_data || !cd->cd_read) return 0;
			cd->can_read_data = 0;
			if (cd->buf_pos < 0 || cd->buf_pos >= cd->file_size) {
				*data = 0;
				cd->read_complete = 1;
				return 1;
			}
			*data = cd->buf[cd->buf_pos++];
			if (cd->buf_pos >= cd->file_size) cd->read_complete = 1;
			return 1;
		default:
			return 0;
	}
}

static int yx_cd_write(YXCD* cd, unsigned short addr, unsigned char data)
{
	if (!cd->buf) return 0;
	switch (addr) {
		case 0x4202:
		case 0x4203:
		case 0x4302:
		case 0x4303:
			cd->can_read_data = 0;
			return 0;
		case 0x4016:
			if (cd->move) {
				cd->move = 0;
				cd->port4016 = data;
				if (data == 0 || data == 4) {
					cd->write_byte = (unsigned char)((cd->write_byte >> 1) | (data << 5));
					return 1;
				}
			}
			if (data == 0 || data == 1) {
				cd->cd_read = 0;
				Joy_Write4016(data);
				return 1;
			}
			if (data == 0xFF || data == 0xFE) {
				cd->cd_read = 0;
				yx_cd_key_write(cd, data);
				return 1;
			}
			switch (data) {
				case 2:
					cd->move = 1;
					cd->reading = 0;
					break;
				case 4:
					cd->read4016 >>= 1;
					cd->reading = 1;
					break;
				case 6:
					if (!cd->reading) yx_cd_update_status(cd);
					break;
				default:
					return 0;
			}
			cd->cd_read = 1;
			cd->port4016 = data;
			return 1;
		default:
			return 0;
	}
}

static void yx_mouse_reset(YXMouse* mouse)
{
	memset(mouse, 0, sizeof(*mouse));
}

static void yx_mouse_add_byte(YXMouse* mouse, unsigned char data)
{
	if (mouse->bit_count + 9 >= (int)sizeof(mouse->bits)) return;
	mouse->bits[mouse->bit_count++] = 0;
	for (int i = 0; i < 7; ++i) {
		mouse->bits[mouse->bit_count++] = (data & 0x40) ? 1 : 0;
		data <<= 1;
	}
	mouse->bits[mouse->bit_count++] = 1;
}

static int yx_clamp_delta(int value)
{
	if (value < -127) return -127;
	if (value > 127) return 127;
	return value;
}

static void yx_mouse_load_packet(YXMouse* mouse)
{
	int dx = yx_clamp_delta(mouse_delta_x);
	int dy = yx_clamp_delta(mouse_delta_y);
	unsigned char ux = (unsigned char)dx;
	unsigned char uy = (unsigned char)dy;
	unsigned char buttons = mouse_key;
	mouse_delta_x = 0;
	mouse_delta_y = 0;
	yx_mouse_add_byte(mouse, (unsigned char)((buttons & 1 ? 0x60 : 0x40)
			| (buttons & 2 ? 0x50 : 0x40)
			| ((ux >> 4) & 0x0C)
			| ((uy >> 6) & 0x03)));
	yx_mouse_add_byte(mouse, (unsigned char)(uy & 0x3F));
	yx_mouse_add_byte(mouse, (unsigned char)(ux & 0x3F));
#ifdef BBK_ANDROID
	bbk_android_note_mouse_requested();
#endif
}

static int yx_mouse_write(YXMouse* mouse, unsigned char data)
{
	int yx_mouse_select = (data == 0xFE || data == 0xFF);
	if (yx_mouse_select) {
		mouse->selected = 1;
		data &= 1;
	}
	if (!(mouse->selected || mouse->mouse_clock || mouse->bit_pos < mouse->bit_count)) {
		return 0;
	}
	if ((~data & 4) && !mouse->mouse_clock && (data & 1)) {
		if (mouse->bit_pos >= mouse->bit_count) {
			mouse->bit_pos = 0;
			mouse->bit_count = 0;
			yx_mouse_load_packet(mouse);
		} else {
			mouse->bit_pos++;
		}
	}
	mouse->mouse_clock = (data & 1) ? 1 : 0;
	return mouse->selected || mouse->bit_pos < mouse->bit_count;
}

static int yx_mouse_read(YXMouse* mouse, unsigned char* data)
{
	unsigned char outbit = 0x40;
	if (!(mouse->selected || mouse->mouse_clock || mouse->bit_pos < mouse->bit_count)) return 0;
	if (mouse->mouse_clock && mouse->bit_pos < mouse->bit_count) {
		outbit |= (unsigned char)(mouse->bits[mouse->bit_pos] ^ 1);
	}
	*data = (unsigned char)((outbit << 3) & 0xFF);
	return 1;
}

static int yx_keyboard_read(Mapper169* thiz, unsigned short addr, unsigned char* data)
{
	if (addr != 0x4207) return 0;
	*data = 0;
	for (int r = 0; r < 14; ++r) {
		if (!(thiz->key_map_row & (1 << r))) continue;
		for (int i = 0; i < 8; ++i) {
			unsigned char usage = YX_KEY_MAP[r][i];
			if (thiz->yx_type == 4
					&& ((r == 9 && i == 6) || (r == 11 && i == 6) || (r == 11 && i == 7))) {
				continue;
			}
			if (yx_key_pressed(usage)
					|| (r == 0 && i == 7 && yx_key_pressed(0xE5))
					|| (r == 10 && i == 5 && yx_key_pressed(0xE4))
					|| (r == 10 && i == 6 && yx_key_pressed(0xE6))) {
				*data |= (unsigned char)(1 << i);
			}
		}
	}
	return 1;
}

static int yx_keyboard_write(Mapper169* thiz, unsigned short addr, unsigned char data)
{
	switch (addr) {
		case 0x4202:
			thiz->key_map_row = (thiz->key_map_row & 0xFF00) | data;
			return 1;
		case 0x4203:
		case 0x4303:
			thiz->key_map_row = (thiz->key_map_row & 0x00FF) | ((data & 0x3F) << 8);
			return 1;
		default:
			return 0;
	}
}

static void yx_set_bank_cpu(Mapper169* thiz)
{
	if (thiz->cmd5500_3) {
		if (!thiz->mmc3_mode) {
			if (thiz->reg[2] & 0x40) {
				unsigned char bank32 = (unsigned char)((thiz->reg[5] & thiz->pram_mask) >> 1);
				yx_set_ram16(thiz, 4, (unsigned char)(bank32 * 2));
				yx_set_ram16(thiz, 6, (unsigned char)(bank32 * 2 + 1));
			} else {
				yx_set_ram16(thiz, 4, (unsigned char)(thiz->reg[5] & thiz->pram_mask));
				yx_set_ram16(thiz, 6, thiz->pram_mask);
			}
		}
	} else if (thiz->bin_mode) {
		yx_set_ram16(thiz, 4, 0);
		yx_set_ram16(thiz, 6, thiz->pram_mask);
	} else {
		yx_set_rom32(thiz, (unsigned char)(thiz->reg[1] & 0x1F));
	}

	if (thiz->reg[2] & 0x08) {
		VPPU_SetMirroring(0, 0, 1, 1);
	} else {
		VPPU_SetMirroring(0, 1, 0, 1);
	}

	if (thiz->bin_mode) {
		return;
	}

	if ((thiz->reg[2] & 3) == 0) {
		if (thiz->yx_type != 1) {
			yx_set_ram8(thiz, 3, (unsigned char)(0x3C & thiz->pram_mask));
		}
	} else {
		yx_set_sysram8(thiz, 3, (unsigned char)(thiz->reg[2] & 3));
	}
}

static void yx_mmc3_set_bank_cpu(Mapper169* thiz)
{
	yx_set_ram8(thiz, 4, thiz->mmc3_prg0);
	yx_set_ram8(thiz, 5, thiz->mmc3_prg1);
	yx_set_ram8(thiz, 6, yx_last_8k_bank(thiz, 1));
	yx_set_ram8(thiz, 7, yx_last_8k_bank(thiz, 0));
}

static void yx_mmc3_set_bank_ppu(Mapper169* thiz)
{
	unsigned char mask = thiz->bin_mode ? thiz->cram1_mask : 0x0F;
	yx_set_vram1(thiz, 4, (unsigned char)(thiz->mmc3_chr4 & mask));
	yx_set_vram1(thiz, 5, (unsigned char)(thiz->mmc3_chr5 & mask));
	yx_set_vram1(thiz, 6, (unsigned char)(thiz->mmc3_chr6 & mask));
	yx_set_vram1(thiz, 7, (unsigned char)(thiz->mmc3_chr7 & mask));
}

static int yx_mmc3_write(Mapper169* thiz, unsigned short addr, unsigned char data)
{
	switch (addr) {
		case 0x8000:
			thiz->mmc3_reg = data;
			yx_mmc3_set_bank_cpu(thiz);
			yx_mmc3_set_bank_ppu(thiz);
			return 1;
		case 0x8001:
			switch (thiz->mmc3_reg & 7) {
				case 2: thiz->mmc3_chr4 = data; yx_mmc3_set_bank_ppu(thiz); break;
				case 3: thiz->mmc3_chr5 = data; yx_mmc3_set_bank_ppu(thiz); break;
				case 4: thiz->mmc3_chr6 = data; yx_mmc3_set_bank_ppu(thiz); break;
				case 5: thiz->mmc3_chr7 = data; yx_mmc3_set_bank_ppu(thiz); break;
				case 6: thiz->mmc3_prg0 = data; yx_mmc3_set_bank_cpu(thiz); break;
				case 7: thiz->mmc3_prg1 = data; yx_mmc3_set_bank_cpu(thiz); break;
				default: break;
			}
			return 1;
		default:
			return 0;
	}
}

void MAP169_Reset(void)
{
	Mapper169* thiz = yx_ctx();
	if (!thiz) return;
	thiz->bios = romfile + 16;
	thiz->bios_size = RomHeader->num_16k_rom_banks * 0x4000;
	yx_configure_memory_type(thiz);
	memset(thiz->reg, 0, sizeof(thiz->reg));
	thiz->reg[0] = 0xFF;
	thiz->reg[7] = 0x01;
	thiz->cmd4800_6 = 0;
	thiz->cmd4800_7 = 0;
	thiz->cmd4800_8 = 0;
	thiz->cmd5500_3 = 0;
	thiz->cmd5500_8 = 0;
	thiz->cmd5501_8 = 0;
	thiz->mmc3_mode = 0;
	thiz->nt_data = 0;
	thiz->a3 = 0;
	thiz->key_map_row = 0;
	thiz->disk_access = 0;
	thiz->disk_access_pulse = 0;
	thiz->kbd_led = 0;
	thiz->bin_mode = 0;
	yx_cd_reset(&thiz->cd);
	yx_mouse_reset(&thiz->mouse);
	FdcHardReset(&theFDC);
	if (yx_setup_bin_mode(thiz)) return;
	yx_set_vram8(thiz, 0);
	yx_set_rom32(thiz, 0);
	yx_set_ram8(thiz, 3, 0x3C);
	VPPU_SetMirroring(0, 1, 0, 1);
	VPPU_SetExtLatchMode(1);
}

uint8 MAP169_ReadLow(uint16 addr)
{
	Mapper169* thiz = yx_ctx();
	unsigned char data = 0;
	if (!thiz) return 0;
	if (thiz->is_vcd && addr == 0x4207 && !thiz->cd.read_complete
			&& yx_cd_read(&thiz->cd, addr, &data)) {
		yx_note_disk_access(thiz);
		return data;
	}
	if (thiz->is_vcd && addr != 0x4207 && yx_cd_read(&thiz->cd, addr, &data)) return data;
	if (yx_keyboard_read(thiz, addr, &data)) return data;
	switch (addr) {
		case 0x4304:
			yx_note_disk_access(thiz);
			return FdcRead(&theFDC, 4);
		case 0x4305:
			yx_note_disk_access(thiz);
			return FdcRead(&theFDC, 5);
		case 0x5002:
			return thiz->is_vcd ? 0x00 : 0xFF;
		default:
			break;
	}
	if (addr >= 0x6000 && addr < 0x8000 && thiz->cpu_page[3]) {
		return thiz->cpu_page[3][addr & 0x1FFF];
	}
	return 0;
}

void MAP169_WriteLow(uint16 addr, uint8 data)
{
	Mapper169* thiz = yx_ctx();
	if (!thiz) return;
	if (thiz->is_vcd && yx_cd_write(&thiz->cd, addr, data)) return;
	if (yx_keyboard_write(thiz, addr, data)) return;
	switch (addr) {
		case 0x4200:
			yx_note_disk_access(thiz);
			FdcWrite(&theFDC, 7, data);
			return;
		case 0x4201:
			yx_note_disk_access(thiz);
			FdcWrite(&theFDC, 2, data);
			return;
		case 0x4205:
			yx_note_disk_access(thiz);
			FdcWrite(&theFDC, 5, data);
			return;
		case 0x4800:
			thiz->reg[1] = data;
			thiz->cmd4800_6 = data & 0x20;
			thiz->cmd4800_7 = data & 0x40;
			thiz->cmd4800_8 = data & 0x80;
			yx_set_bank_cpu(thiz);
			return;
		case 0x5500:
			thiz->reg[2] = data;
			thiz->cmd5500_3 = data & 0x04;
			thiz->cmd5500_8 = data & 0x80;
			yx_set_bank_cpu(thiz);
			return;
		case 0x5501:
			thiz->reg[3] = data;
			thiz->cmd5501_8 = data & 0x80;
			yx_set_vram8(thiz, (unsigned char)(data & 0x7F));
			if (thiz->cmd5501_8) {
				thiz->mmc3_mode = 1;
				yx_set_ram16(thiz, 6, 0x1F);
			} else {
				thiz->mmc3_mode = 0;
			}
			return;
		default:
			break;
	}
	if (addr >= 0x6000 && addr < 0x8000 && thiz->cpu_page[3]
			&& thiz->cpu_type[3] == YX_BANK_RAM) {
		thiz->cpu_page[3][addr & 0x1FFF] = data;
	}
}

uint8 MAP169_Read(uint16 addr)
{
	Mapper169* thiz = yx_ctx();
	int page = addr >> 13;
	if (!thiz || page < 0 || page >= 8 || !thiz->cpu_page[page]) return 0;
	return thiz->cpu_page[page][addr & 0x1FFF];
}

void MAP169_Write(uint16 addr, uint8 data)
{
	Mapper169* thiz = yx_ctx();
	int page = addr >> 13;
	if (!thiz) return;
	if (thiz->mmc3_mode && yx_mmc3_write(thiz, addr, data)) return;
	if (thiz->cmd5500_3) {
		if (thiz->yx_type == 1) {
			thiz->reg[5] = data & 0x07;
			yx_set_bank_cpu(thiz);
		} else if (thiz->cmd4800_6) {
			thiz->reg[5] = data & thiz->pram_mask;
			yx_set_bank_cpu(thiz);
		}
	}
	if (thiz->is_vcd && thiz->cmd5500_3 && thiz->cmd4800_6 && ((addr >> 14) & 3) == 2) {
		thiz->reg[5] = data & thiz->pram_mask;
		yx_set_bank_cpu(thiz);
	}
	if (page >= 0 && page < 8 && thiz->cpu_page[page] && thiz->cpu_type[page] == YX_BANK_RAM) {
		thiz->cpu_page[page][addr & 0x1FFF] = data;
	}
}

void MAP169_PPULatch(uint16 addr)
{
	Mapper169* thiz = yx_ctx();
	if (!thiz) return;
	switch (addr >> 12) {
		case 0:
		case 1:
			if (yx_split_4scr(thiz)) yx_set_vram8(thiz, (unsigned char)(thiz->reg[3] & thiz->cram_mask));
			break;
		case 2:
			thiz->nt_data = (unsigned char)((addr >> 8) & 0x03);
			if (yx_split_4scr(thiz)) {
				yx_set_vram4(thiz, 4,
						(unsigned char)((thiz->nt_data << 3) | ((thiz->reg[3] & 0x03) << 1) | 1));
			}
			break;
		default:
			break;
	}
}

void MAP169_PPUExtLatchX(int x)
{
	Mapper169* thiz = yx_ctx();
	if (!thiz) return;
	thiz->a3 = (unsigned char)((x & 1) << 3);
}

void MAP169_PPUExtLatch(uint16 ntbladr, uint8* chr_l, uint8* chr_h, uint8* attr)
{
	Mapper169* thiz = yx_ctx();
	int loopy_v;
	int loopy_y;
	int tileofs;
	int attradr;
	int attrsft;
	int ntbl_x;
	int tileadr;
	unsigned char* pNTBL;
	if (!thiz || !chr_l || !chr_h || !attr) return;
	loopy_v = VPPU_GetPPUADDR();
	loopy_y = VPPU_GetTILEY();
	tileofs = (VPPU_GetControlReg0() & PPU_BGTBL_BIT) << 8;
	attradr = 0x23C0 + (loopy_v & 0x0C00) + ((loopy_v & 0x0380) >> 4);
	attrsft = (ntbladr & 0x0040) >> 4;
	ntbl_x = ntbladr & 0x001F;
	attradr &= 0x03FF;
	pNTBL = PPU_MEM_BANK[ntbladr >> 10];
	*attr = (unsigned char)(((pNTBL[attradr + (ntbl_x >> 2)] >> ((ntbl_x & 2) + attrsft)) & 3) << 2);
	tileadr = tileofs + pNTBL[ntbladr & 0x03FF] * 0x10 + loopy_y;
	if (yx_split_2scr(thiz)) {
		if (thiz->nt_data & 0x02) tileadr |= 0x1000;
		else tileadr &= ~0x1000;
		tileadr = (tileadr & 0xFFF7) | thiz->a3;
		*chr_l = PPU_MEM_BANK[tileadr >> 10][tileadr & 0x03FF];
		*chr_h = *chr_l;
	} else {
		*chr_l = PPU_MEM_BANK[tileadr >> 10][tileadr & 0x03FF];
		*chr_h = PPU_MEM_BANK[tileadr >> 10][(tileadr & 0x03FF) + 8];
	}
}

uint8 MAP169_PPUExtLatchSP(void)
{
	Mapper169* thiz = yx_ctx();
	return yx_split_2scr(thiz) ? 2 : 0;
}

void MAP169_PPUHook(uint16 addr)
{
	MAP169_PPULatch(addr);
}

int MAP169_Read401x(uint16 addr, uint8* data)
{
	Mapper169* thiz = yx_ctx();
	if (!thiz || !data) return 0;
	if (thiz->is_vcd && yx_cd_read(&thiz->cd, addr, data)) return 1;
	if (yx_mouse_read(&thiz->mouse, data)) return 1;
	return 0;
}

int MAP169_Write401x(uint16 addr, uint8 data)
{
	Mapper169* thiz = yx_ctx();
	int handled = 0;
	if (!thiz || addr != 0x4016) return 0;
	if (thiz->is_vcd) handled = yx_cd_write(&thiz->cd, addr, data);
	if (yx_mouse_write(&thiz->mouse, data)) handled = 1;
	return handled;
}

int MAP169_Get(int index)
{
	Mapper169* thiz = yx_ctx();
	if (!thiz) return 0;
	if (index == MGI_DISK_ACCESS) {
		int active = thiz->disk_access_pulse > 0;
		if (thiz->disk_access_pulse > 0) thiz->disk_access_pulse--;
		if (thiz->disk_access_pulse <= 0) thiz->disk_access = 0;
		return active || thiz->disk_access;
	}
	if (index == MGI_KBD_LED) return thiz->kbd_led;
	return 0;
}

void MAP169_Set(int index, int value)
{
	index = index;
	value = value;
}

void* MAP169_New(void)
{
	Mapper169* thiz = (Mapper169*)mymalloc(0, sizeof(Mapper169));
	int is_floppy = yx_has_suffix(g_ergo_sys_cfg.str, ".img")
			|| yx_has_suffix(g_ergo_sys_cfg.str, ".ima");
	int is_bin = yx_has_suffix(g_ergo_sys_cfg.str, ".bin");
	if (!thiz) return 0;
	memset(thiz, 0, sizeof(*thiz));
	FdcInit(&theFDC);
	if (is_floppy) {
		FdcLoadDiskImage(&theFDC, g_ergo_sys_cfg.str);
	} else if (is_bin) {
		if (!yx_cd_load(&thiz->cd, g_ergo_sys_cfg.str)) {
			FdcDone(&theFDC);
			myfree(0, thiz);
			return 0;
		}
		thiz->is_vcd = 1;
	}
	return thiz;
}

void MAP169_Delete(void)
{
	Mapper169* thiz = yx_ctx();
	if (thiz) yx_cd_unload(&thiz->cd);
	FdcDone(&theFDC);
}

void MAP169_Init(void)
{
	NES_Mapper->Reset    = MAP169_Reset;
	NES_Mapper->ReadLow  = MAP169_ReadLow;
	NES_Mapper->WriteLow = MAP169_WriteLow;
	NES_Mapper->Read     = MAP169_Read;
	NES_Mapper->Write    = MAP169_Write;
	NES_Mapper->PPULatch = MAP169_PPULatch;
	NES_Mapper->PPUExtLatchX = MAP169_PPUExtLatchX;
	NES_Mapper->PPUExtLatch = MAP169_PPUExtLatch;
	NES_Mapper->PPUExtLatchSP = MAP169_PPUExtLatchSP;
	NES_Mapper->Delete   = MAP169_Delete;
	NES_Mapper->Get      = MAP169_Get;
	NES_Mapper->Set      = MAP169_Set;
}
