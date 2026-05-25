#define SB2K_MCLK_1_MS 1663
#define SB2K_RESPONSE_DELAY (SB2K_MCLK_1_MS * 2)
#define SB2K_KBD_ACK 0xFA
#define SB2K_KBD_REPORT_INTERVAL (SB2K_MCLK_1_MS * 20)
#define SB2K_MOUSE_REPORT_INTERVAL (SB2K_MCLK_1_MS * 150)
#define SB2K_DAC_PRE_BUF_SIZE 2048
#define SB2K_DAC_FADE_THRESHOLD 512
#define SB2K_DMA_MEM_SIZE (512 * 1024)
#define SB2K_DMA_MEM_MASK (SB2K_DMA_MEM_SIZE - 1)

extern u8* NES_RAM;
extern u8* NES_SRAM;
extern volatile unsigned char key_bitmap[32];
extern unsigned char mouse_key;
extern signed short mouse_delta_x;
extern signed short mouse_delta_y;

typedef struct {
	unsigned char kbd_tx_data;
	int kbd_rsp_delay;
	int kbd_data_ready;
	int kbd_ret_delay;
	int kbd_ret_delay_reload;
	int kbd_ret_index;
	int kbd_ret_length;
	unsigned char kbd_ret_data[64];
	unsigned char kbd_cmd;
	int kbd_rx_option;
	unsigned char kbd_led_status;
	unsigned char kbd_scan_code_set;
	int kbd_report_timer;
	int kbd_initialized;
	unsigned char kbd_key_status[256];
	unsigned char kbd_key_changed[256];

	int mouse_report_timer;
	int mouse_initialized;
	unsigned char mouse_tx_data;
	int mouse_data_ready;
	int mouse_ret_delay;
	int mouse_ret_delay_reload;
	int mouse_ret_index;
	int mouse_ret_length;
	unsigned char mouse_ret_data[64];
	unsigned char last_mouse_key;
} SB2KExpad;

typedef struct {
	int holds;
	int init;
	int repeat;
	int dir;
	int peak;
	int r_pos;
	unsigned char prev_data;
	unsigned char buf[SB2K_DAC_PRE_BUF_SIZE];
} SB2KDacPreProc;

typedef struct {
	unsigned char EPRAM[512 * 1024];
	unsigned char EVRAM[512 * 1024];
	unsigned char CRAM[32 * 1024];
	unsigned char* cpu_bank_8k[4];
	unsigned char* BIOS;

	int mode6576;
	unsigned char ebank;
	unsigned char c3_sel;
	unsigned char c3_reg[8];
	unsigned char c3_irq_enable;
	unsigned char c3_irq_request;
	unsigned char c3_irq_latch;
	unsigned char c3_irq_counter;
	unsigned char c3_irq_preset;
	unsigned char c3_irq_preset_vbl;
	int ram_boot;

	unsigned char vbank;
	unsigned char pbank[8];
	unsigned char dma_reg[8];
	unsigned char timing_setting_control;
	unsigned char reg_kbd_in;
	unsigned char reg_kbd_out;
	unsigned char reg4022;
	unsigned char reg4023;
	unsigned char reg4024;
	unsigned char reg4026;
	unsigned char reg4032;
	unsigned char reg4033;
	unsigned char reg4034;
	unsigned char reg4035;
	unsigned char reg4036;
	unsigned char timer_prescale_cnt;
	int kbd_send_irq_delay;
	int dac_on;
	int dac_rate;
	int dac_resample_accum;
	SB2KDacPreProc dac_dpp;
	int disk_access;
	int speech_end;
	int speech_padding;
	SB2KExpad expad;
} MapperSB2K;

static void sb2k_dpp_init(SB2KDacPreProc* dpp);

static unsigned char sb2k_dma_read_byte(MapperSB2K* thiz, int src_from_ram, int addr)
{
	addr &= SB2K_DMA_MEM_MASK;
	return src_from_ram ? thiz->EPRAM[addr] : thiz->BIOS[addr];
}

static void sb2k_dma_copy_wrapped(
	MapperSB2K* thiz,
	unsigned char* dst,
	int dst_size,
	int dst_addr,
	int src_from_ram,
	int src_addr,
	int len)
{
	int d;

	if (!dst || dst_size <= 0 || len <= 0) {
		return;
	}

	d = dst_addr % dst_size;
	if (d < 0) {
		d += dst_size;
	}

	while (len > 0) {
		dst[d++] = sb2k_dma_read_byte(thiz, src_from_ram, src_addr++);
		if (d >= dst_size) {
			d = 0;
		}
		len--;
	}
}

static const unsigned char sb2k_mouse_pnp_id[] = {
	0x4D, 0x33, 0x08, 0x01, 0x24, 0x28, 0x34, 0x2B,
	0x10, 0x10, 0x10, 0x11, 0x3C, 0x3C, 0x2D, 0x2F,
	0x35, 0x33, 0x25, 0x3C, 0x30, 0x2E, 0x30, 0x10,
	0x26, 0x10, 0x23, 0x19, 0x12, 0x09
};

static int sb2k_key_down_hid(int hid)
{
	if (hid < 0 || hid >= 256) return 0;
	return (key_bitmap[hid / 8] & (1 << (hid & 7))) != 0;
}

static int sb2k_hid_for_dik(int dik)
{
	switch (dik) {
		case 0x01: return 0x29;
		case 0x02: return 0x1E;
		case 0x03: return 0x1F;
		case 0x04: return 0x20;
		case 0x05: return 0x21;
		case 0x06: return 0x22;
		case 0x07: return 0x23;
		case 0x08: return 0x24;
		case 0x09: return 0x25;
		case 0x0A: return 0x26;
		case 0x0B: return 0x27;
		case 0x0C: return 0x2D;
		case 0x0D: return 0x2E;
		case 0x0E: return 0x2A;
		case 0x0F: return 0x2B;
		case 0x10: return 0x14;
		case 0x11: return 0x1A;
		case 0x12: return 0x08;
		case 0x13: return 0x15;
		case 0x14: return 0x17;
		case 0x15: return 0x1C;
		case 0x16: return 0x18;
		case 0x17: return 0x0C;
		case 0x18: return 0x12;
		case 0x19: return 0x13;
		case 0x1A: return 0x2F;
		case 0x1B: return 0x30;
		case 0x1C: return 0x28;
		case 0x1D: return 0xE0;
		case 0x1E: return 0x04;
		case 0x1F: return 0x16;
		case 0x20: return 0x07;
		case 0x21: return 0x09;
		case 0x22: return 0x0A;
		case 0x23: return 0x0B;
		case 0x24: return 0x0D;
		case 0x25: return 0x0E;
		case 0x26: return 0x0F;
		case 0x27: return 0x33;
		case 0x28: return 0x34;
		case 0x29: return 0x35;
		case 0x2A: return 0xE1;
		case 0x2B: return 0x31;
		case 0x2C: return 0x1D;
		case 0x2D: return 0x1B;
		case 0x2E: return 0x06;
		case 0x2F: return 0x19;
		case 0x30: return 0x05;
		case 0x31: return 0x11;
		case 0x32: return 0x10;
		case 0x33: return 0x36;
		case 0x34: return 0x37;
		case 0x35: return 0x38;
		case 0x36: return 0xE5;
		case 0x37: return 0x55;
		case 0x38: return 0xE2;
		case 0x39: return 0x2C;
		case 0x3B: return 0x3A;
		case 0x3C: return 0x3B;
		case 0x3D: return 0x3C;
		case 0x3E: return 0x3D;
		case 0x3F: return 0x3E;
		case 0x40: return 0x3F;
		case 0x41: return 0x40;
		case 0x42: return 0x41;
		case 0x43: return 0x42;
		case 0x44: return 0x43;
		case 0x45: return 0x53;
		case 0x47: return 0x5F;
		case 0x48: return 0x60;
		case 0x49: return 0x61;
		case 0x4A: return 0x56;
		case 0x4B: return 0x5C;
		case 0x4C: return 0x5D;
		case 0x4D: return 0x5E;
		case 0x4E: return 0x57;
		case 0x4F: return 0x59;
		case 0x50: return 0x5A;
		case 0x51: return 0x5B;
		case 0x52: return 0x62;
		case 0x53: return 0x63;
		case 0x57: return 0x44;
		case 0x58: return 0x45;
		case 0x9C: return 0x28;
		case 0x9D: return 0xE4;
		case 0xB5: return 0x54;
		case 0xB8: return 0xE6;
		case 0xC7: return 0x4A;
		case 0xC8: return 0x52;
		case 0xC9: return 0x4B;
		case 0xCB: return 0x50;
		case 0xCD: return 0x4F;
		case 0xCF: return 0x4D;
		case 0xD0: return 0x51;
		case 0xD1: return 0x4E;
		case 0xD2: return 0x49;
		case 0xD3: return 0x4C;
		default: return -1;
	}
}

static int sb2k_key_down_dik(int dik)
{
	int hid = sb2k_hid_for_dik(dik);
	if (hid < 0) return 0;
	return sb2k_key_down_hid(hid);
}

static void sb2k_expad_reset(SB2KExpad* expad)
{
	memset(expad, 0, sizeof(*expad));
	expad->kbd_tx_data = 0xFF;
	expad->kbd_scan_code_set = 2;
}

static void sb2k_expad_keyboard_proc(SB2KExpad* expad, int cycles)
{
	if (expad->kbd_initialized) expad->kbd_report_timer += cycles;
	if (expad->kbd_data_ready) return;

	if (expad->kbd_rsp_delay) {
		if (expad->kbd_rsp_delay <= cycles) {
			expad->kbd_rsp_delay = 0;
			expad->kbd_data_ready = 1;
		} else {
			expad->kbd_rsp_delay -= cycles;
		}
		return;
	}

	if (expad->kbd_ret_delay) {
		if (expad->kbd_ret_delay <= cycles) {
			expad->kbd_tx_data = expad->kbd_ret_data[expad->kbd_ret_index];
			expad->kbd_data_ready = 1;
			expad->kbd_ret_index++;
			if (expad->kbd_ret_index == expad->kbd_ret_length) {
				expad->kbd_ret_delay = 0;
			} else {
				expad->kbd_ret_delay = expad->kbd_ret_delay_reload;
			}
		} else {
			expad->kbd_ret_delay -= cycles;
		}
		return;
	}

	if (expad->kbd_initialized && expad->kbd_report_timer >= SB2K_KBD_REPORT_INTERVAL) {
		int first_key = -1;
		for (int i = 0; i < 256; ++i) {
			unsigned char down = sb2k_key_down_dik(i) ? 1 : 0;
			if (down ^ expad->kbd_key_status[i]) {
				if (first_key < 0) first_key = i;
				expad->kbd_key_changed[i] |= down ? 1 : 2;
			}
			expad->kbd_key_status[i] = down;
		}

		if (first_key >= 0) {
			if (first_key < 128) {
				if (expad->kbd_key_changed[first_key] & 1) {
					expad->kbd_ret_data[0] = first_key;
				} else {
					expad->kbd_ret_data[0] = first_key | 0x80;
				}
				expad->kbd_key_changed[first_key] = 0;
				expad->kbd_ret_index = 0;
				expad->kbd_ret_length = 1;
				expad->kbd_ret_delay = 1;
			} else {
				expad->kbd_ret_data[0] = 0xE0;
				if (expad->kbd_key_changed[first_key] & 1) {
					expad->kbd_ret_data[1] = first_key & 0x7F;
				} else {
					expad->kbd_ret_data[1] = first_key;
				}
				expad->kbd_key_changed[first_key] = 0;
				expad->kbd_ret_index = 0;
				expad->kbd_ret_length = 2;
				expad->kbd_ret_delay = 1;
				expad->kbd_ret_delay_reload = SB2K_MCLK_1_MS;
			}
		}
		expad->kbd_report_timer = 0;
	}
}

static int sb2k_mouse_key_pc(void)
{
	int key = 0;
	if (mouse_key & 0x01) key |= 0x04; // Android left -> SB2K left
	if (mouse_key & 0x02) key |= 0x01; // Android right -> SB2K right
	if (mouse_key & 0x04) key |= 0x02; // Android middle -> SB2K middle
	return key;
}

static int sb2k_clamp_mouse_delta(int value)
{
	if (value > 255) return 255;
	if (value < -255) return -255;
	return value;
}

static void sb2k_expad_mouse_proc(SB2KExpad* expad, int cycles)
{
	if (expad->mouse_data_ready) return;

	if (expad->mouse_ret_delay) {
		if (expad->mouse_ret_delay <= cycles) {
			expad->mouse_tx_data = expad->mouse_ret_data[expad->mouse_ret_index];
			expad->mouse_data_ready = 1;
			expad->mouse_ret_index++;
			if (expad->mouse_ret_index == expad->mouse_ret_length) {
				expad->mouse_ret_delay = 0;
			} else {
				expad->mouse_ret_delay = expad->mouse_ret_delay_reload;
			}
		} else {
			expad->mouse_ret_delay -= cycles;
		}
		return;
	}

	if (!expad->mouse_initialized) return;

	int key = sb2k_mouse_key_pc();
	if (mouse_delta_x || mouse_delta_y || key != expad->last_mouse_key) {
		expad->mouse_report_timer = SB2K_MOUSE_REPORT_INTERVAL;
	}

	if (expad->mouse_report_timer >= SB2K_MOUSE_REPORT_INTERVAL) {
		int dx = sb2k_clamp_mouse_delta(mouse_delta_x);
		int dy = sb2k_clamp_mouse_delta(mouse_delta_y);
		mouse_delta_x = 0;
		mouse_delta_y = 0;
		expad->last_mouse_key = (unsigned char)key;

		expad->mouse_ret_index = 0;
		expad->mouse_ret_length = 3;
		expad->mouse_ret_data[0] = 0x40 | ((key & 1) << 4) |
			((key & 4) << 3) | ((dy & 0xC0) >> 4) | ((dx & 0xC0) >> 6);
		expad->mouse_ret_data[1] = dx & 0x3F;
		expad->mouse_ret_data[2] = dy & 0x3F;
		expad->mouse_ret_delay = 1;
		expad->mouse_ret_delay_reload = SB2K_MCLK_1_MS * 5;
		expad->mouse_report_timer = 0;
	}
}

static void sb2k_expad_clock(SB2KExpad* expad, int cycles)
{
	sb2k_expad_keyboard_proc(expad, cycles);
	sb2k_expad_mouse_proc(expad, cycles);
}

static void sb2k_expad_write(SB2KExpad* expad, int code, int data)
{
	if (code == 0) {
		if (expad->kbd_rx_option) {
			switch (expad->kbd_cmd) {
				case 0xED: expad->kbd_led_status = data; break;
				case 0xF0:
					if (data != 0) {
						expad->kbd_scan_code_set = data;
						expad->kbd_initialized = 1;
					}
					break;
				default:
					break;
			}
			expad->kbd_rx_option = 0;
			expad->kbd_tx_data = SB2K_KBD_ACK;
			expad->kbd_rsp_delay = SB2K_RESPONSE_DELAY;
			return;
		}

		switch (data) {
			case 0xED:
			case 0xF0:
			case 0xF3:
			case 0xFB:
			case 0xFC:
			case 0xFD:
				expad->kbd_cmd = data;
				expad->kbd_rx_option = 1;
				expad->kbd_tx_data = SB2K_KBD_ACK;
				expad->kbd_rsp_delay = SB2K_RESPONSE_DELAY;
				break;
			case 0xF2:
				expad->kbd_tx_data = SB2K_KBD_ACK;
				expad->kbd_rsp_delay = SB2K_RESPONSE_DELAY;
				expad->kbd_ret_index = 0;
				expad->kbd_ret_length = 2;
				expad->kbd_ret_data[0] = 0x12;
				expad->kbd_ret_data[1] = 0x34;
				expad->kbd_ret_delay_reload = SB2K_MCLK_1_MS;
				expad->kbd_ret_delay = expad->kbd_ret_delay_reload;
				break;
			case 0xFF:
				expad->kbd_tx_data = SB2K_KBD_ACK;
				expad->kbd_rsp_delay = SB2K_RESPONSE_DELAY;
				expad->kbd_ret_index = 0;
				expad->kbd_ret_length = 1;
				expad->kbd_ret_data[0] = 0xAA;
				expad->kbd_ret_delay_reload = SB2K_MCLK_1_MS * 100;
				expad->kbd_ret_delay = expad->kbd_ret_delay_reload;
				break;
			default:
				expad->kbd_tx_data = SB2K_KBD_ACK;
				expad->kbd_rsp_delay = SB2K_RESPONSE_DELAY;
				break;
		}
	} else if (code == 1 && data == 0) {
		expad->mouse_ret_index = 0;
		expad->mouse_ret_length = sizeof(sb2k_mouse_pnp_id);
		memcpy(expad->mouse_ret_data, sb2k_mouse_pnp_id, sizeof(sb2k_mouse_pnp_id));
		expad->mouse_ret_delay = SB2K_MCLK_1_MS * 15;
		expad->mouse_ret_delay_reload = SB2K_MCLK_1_MS * 5;
		expad->mouse_initialized = 1;
	}
}

static int sb2k_expad_read(SB2KExpad* expad, int code)
{
	switch (code) {
		case 0:
			return expad->kbd_data_ready;
		case 1:
			expad->kbd_data_ready = 0;
			return expad->kbd_tx_data;
		case 2:
			return expad->mouse_data_ready;
		case 3:
			expad->mouse_data_ready = 0;
			return ~expad->mouse_tx_data;
		default:
			return -1;
	}
}

static MapperSB2K* sb2k_ctx(void)
{
	return (MapperSB2K*)MapperContext;
}

static void sb2k_set_cpu_8k(MapperSB2K* thiz, int slot, unsigned char* mem)
{
	if (slot >= 4 && slot <= 7) {
		thiz->cpu_bank_8k[slot - 4] = mem;
	}
}

static unsigned char* sb2k_bank_ptr(MapperSB2K* thiz, unsigned char bank)
{
	if (bank < 0x80) return thiz->BIOS + bank * 0x1000;
	return thiz->EPRAM + (bank & 0x7F) * 0x1000;
}

static void sb2k_mmc3_remap(MapperSB2K* thiz)
{
	unsigned char* vbase = thiz->EVRAM + thiz->ebank * 0x20000;
	unsigned char* pbase = thiz->EPRAM + thiz->ebank * 0x20000;

	if (thiz->c3_sel & 0x80) {
		VPPU_SetVRamMem(0, vbase + (thiz->c3_reg[2] & 0x7F) * 0x400);
		VPPU_SetVRamMem(1, vbase + (thiz->c3_reg[3] & 0x7F) * 0x400);
		VPPU_SetVRamMem(2, vbase + (thiz->c3_reg[4] & 0x7F) * 0x400);
		VPPU_SetVRamMem(3, vbase + (thiz->c3_reg[5] & 0x7F) * 0x400);
		VPPU_SetVRamMem(4, vbase + (thiz->c3_reg[0] & 0x7E) * 0x400);
		VPPU_SetVRamMem(5, vbase + (thiz->c3_reg[0] & 0x7E) * 0x400 + 0x400);
		VPPU_SetVRamMem(6, vbase + (thiz->c3_reg[1] & 0x7E) * 0x400);
		VPPU_SetVRamMem(7, vbase + (thiz->c3_reg[1] & 0x7E) * 0x400 + 0x400);
	} else {
		VPPU_SetVRamMem(0, vbase + (thiz->c3_reg[0] & 0x7E) * 0x400);
		VPPU_SetVRamMem(1, vbase + (thiz->c3_reg[0] & 0x7E) * 0x400 + 0x400);
		VPPU_SetVRamMem(2, vbase + (thiz->c3_reg[1] & 0x7E) * 0x400);
		VPPU_SetVRamMem(3, vbase + (thiz->c3_reg[1] & 0x7E) * 0x400 + 0x400);
		VPPU_SetVRamMem(4, vbase + (thiz->c3_reg[2] & 0x7F) * 0x400);
		VPPU_SetVRamMem(5, vbase + (thiz->c3_reg[3] & 0x7F) * 0x400);
		VPPU_SetVRamMem(6, vbase + (thiz->c3_reg[4] & 0x7F) * 0x400);
		VPPU_SetVRamMem(7, vbase + (thiz->c3_reg[5] & 0x7F) * 0x400);
	}

	if (thiz->c3_sel & 0x40) {
		sb2k_set_cpu_8k(thiz, 4, pbase + 0x20000 - 0x4000);
		sb2k_set_cpu_8k(thiz, 5, pbase + (thiz->c3_reg[7] & 0x0F) * 0x2000);
		sb2k_set_cpu_8k(thiz, 6, pbase + (thiz->c3_reg[6] & 0x0F) * 0x2000);
	} else {
		sb2k_set_cpu_8k(thiz, 4, pbase + (thiz->c3_reg[6] & 0x0F) * 0x2000);
		sb2k_set_cpu_8k(thiz, 5, pbase + (thiz->c3_reg[7] & 0x0F) * 0x2000);
		sb2k_set_cpu_8k(thiz, 6, pbase + 0x20000 - 0x4000);
	}
	sb2k_set_cpu_8k(thiz, 7, pbase + 0x20000 - 0x2000);
}

static void sb2k_timer_tick(MapperSB2K* thiz, int tick)
{
	if (thiz->dac_on) {
		tick = (tick * 3) / 2;
	}

	if (tick >= thiz->timer_prescale_cnt) {
		int pre_period;
		int cycles;
		tick -= thiz->timer_prescale_cnt;
		pre_period = (thiz->reg4034 & 15) + 1;
		cycles = (tick / pre_period) + 1;
		thiz->timer_prescale_cnt = pre_period - (tick % pre_period);
		if (cycles > thiz->reg4036) {
			if ((thiz->reg4032 & 0x80) == 0) {
				thiz->reg4033 |= 0x80;
				cpu6502_set_irq(IRQ_MAPPER);
			}
			thiz->reg4036 = (thiz->reg4034 & 0x40) ? thiz->reg4035 : 0;
		} else {
			thiz->reg4036 -= cycles;
		}
	} else {
		thiz->timer_prescale_cnt -= tick;
	}
}

void MAP171_SB2K_Reset(void)
{
	MapperSB2K* thiz = sb2k_ctx();
	thiz->BIOS = romfile + 16;

	memset(thiz->EPRAM, 0, sizeof(thiz->EPRAM));
	memset(thiz->EVRAM, 0, sizeof(thiz->EVRAM));
	memset(thiz->CRAM, 0, sizeof(thiz->CRAM));

	for (int i = 0; i < 8; ++i) {
		thiz->pbank[i] = i;
	}
	thiz->vbank = 0;
	thiz->ram_boot = 0;
	thiz->mode6576 = 0;
	thiz->ebank = 0;
	thiz->c3_sel = 0;
	memset(thiz->c3_reg, 0, sizeof(thiz->c3_reg));
	thiz->c3_irq_enable = 0;
	thiz->c3_irq_request = 0;
	thiz->c3_irq_latch = 0;
	thiz->c3_irq_counter = 0;
	thiz->c3_irq_preset = 0;
	thiz->c3_irq_preset_vbl = 0;

	sb2k_set_cpu_8k(thiz, 4, thiz->BIOS + 0x0000);
	sb2k_set_cpu_8k(thiz, 5, thiz->BIOS + 0x2000);
	sb2k_set_cpu_8k(thiz, 6, thiz->BIOS + 0x4000);
	sb2k_set_cpu_8k(thiz, 7, thiz->BIOS + 0x6000);

	for (int i = 0; i < 8; ++i) {
		VPPU_SetVRamMem(i, thiz->EVRAM + i * 0x400);
	}
	VPPU_SetVRamMem(8, thiz->CRAM + 0x2000);
	VPPU_SetVRamMem(9, thiz->CRAM + 0x2400);
	VPPU_SetVRamMem(10, thiz->CRAM + 0x2000);
	VPPU_SetVRamMem(11, thiz->CRAM + 0x2400);
	VPPU_SetVariant(VPPU_VARIANT_UM6576);

	thiz->reg_kbd_in = 0xFF;
	thiz->reg_kbd_out = 0x00;
	thiz->reg4022 = 0x00;
	thiz->reg4023 = 0x00;
	thiz->reg4024 = 0x00;
	thiz->reg4026 = 0x00;
	thiz->reg4032 = 0xFF;
	thiz->reg4033 = 0x00;
	thiz->reg4034 = 0x00;
	thiz->reg4035 = 0x00;
	thiz->reg4036 = 0x00;
	thiz->timer_prescale_cnt = 1;
	thiz->kbd_send_irq_delay = 0;
	thiz->dac_on = 0;
	thiz->dac_rate = 48000;
	thiz->dac_resample_accum = 0;
	sb2k_dpp_init(&thiz->dac_dpp);
	thiz->disk_access = 0;
	thiz->speech_end = 0;
	thiz->speech_padding = 0;
	nResetLPC = 0;
	nSPReadPos = nSpWritePos = 0;

	sb2k_expad_reset(&thiz->expad);
	FdcHardReset(&theFDC);
}

static unsigned char MAP171_SB2K_ExRead(uint16 addr)
{
	MapperSB2K* thiz = sb2k_ctx();
	unsigned char data = 0;
	switch (addr) {
		case 0x4020: data = thiz->reg_kbd_in; break;
		case 0x4022: data = thiz->reg4022; break;
		case 0x4023: data = thiz->reg4023 & 1; break;
		case 0x4024: data = thiz->reg4024; break;
		case 0x4026: data = thiz->reg4026 | 0x38; break;
		case 0x4032: data = thiz->reg4032; break;
		case 0x4033: data = thiz->reg4033; break;
		case 0x4034: data = thiz->reg4034; break;
		case 0x4036: data = thiz->reg4036; break;
		default:
			if (addr >= 0x4040 && addr < 0x4048) data = thiz->pbank[addr & 7];
			else if (addr >= 0x4048 && addr < 0x4050) data = thiz->dma_reg[addr & 7];
			break;
	}
	return data;
}

uint8 MAP171_SB2K_ReadLow(uint16 addr)
{
	MapperSB2K* thiz = sb2k_ctx();
	thiz->disk_access = 0;

	if (addr >= 0x4018 && addr < 0x4100) return MAP171_SB2K_ExRead(addr);
	if (addr < 0x4400) {
		if (addr >= 0x4200 && addr < 0x4208) {
			thiz->disk_access = 1;
			return FdcRead(&theFDC, addr & 7);
		}
		if (addr == 0x4302) {
			unsigned char data = (((nSpWritePos + 1) & (SP_BUF_SIZE - 1)) == nSPReadPos) ? 0x00 : 0x80;
			data |= thiz->speech_end ? 0x0F : 0;
			return data;
		}
		return 0;
	}
	if (addr < 0x5000) return addr >> 8;
	if (addr < 0x6000) return NES_RAM[addr & 0x7FF];
	return NES_SRAM[addr & 0x1FFF];
}

uint8 MAP171_SB2K_Read(uint16 addr)
{
	MapperSB2K* thiz = sb2k_ctx();
	if (thiz->mode6576 == 0 || thiz->ram_boot) {
		unsigned char* bank = thiz->cpu_bank_8k[((addr >> 13) & 3)];
		return bank ? bank[addr & 0x1FFF] : 0;
	}

	unsigned char bank_no = thiz->pbank[(addr >> 12) & 7];
	return sb2k_bank_ptr(thiz, bank_no)[addr & 0x0FFF];
}

static int sb2k_nearest_dac_rate(int rate)
{
	static const int rate_table[] = { 8000, 11025, 16000, 22050, 32000, 44100, 48000 };
	int best = rate_table[0];
	int best_diff = rate > best ? rate - best : best - rate;

	for (int i = 1; i < (int)(sizeof(rate_table) / sizeof(rate_table[0])); ++i) {
		int diff = rate > rate_table[i] ? rate - rate_table[i] : rate_table[i] - rate;
		if (diff < best_diff) {
			best = rate_table[i];
			best_diff = diff;
		}
	}

	return best;
}

static void sb2k_dpp_init(SB2KDacPreProc* dpp)
{
	dpp->holds = 0;
	dpp->init = 1;
	dpp->repeat = 0;
	dpp->prev_data = 0;
	dpp->dir = 0;
	dpp->peak = 0;
	dpp->r_pos = 0;
}

static int sb2k_dpp_put_data(SB2KDacPreProc* dpp, unsigned char data)
{
	if (dpp->holds == SB2K_DAC_PRE_BUF_SIZE) return -1;
	if (dpp->peak) return -2;

	dpp->buf[dpp->holds] = data;
	if (dpp->init) {
		dpp->init = 0;
		dpp->repeat = 0;
	} else if (data == dpp->prev_data) {
		dpp->repeat++;
	} else {
		int new_dir = data > dpp->prev_data ? 1 : -1;
		if (dpp->dir == 0) {
			dpp->dir = new_dir;
		} else if (dpp->dir != new_dir) {
			dpp->dir = new_dir;
			dpp->peak = 1;
			dpp->r_pos = 0;
		}
		dpp->repeat = 0;
	}

	dpp->prev_data = data;
	dpp->holds++;
	return 0;
}

static int sb2k_dpp_get_data(SB2KDacPreProc* dpp, unsigned char* data)
{
	if (dpp->peak == 0) return -1;

	if (dpp->holds > SB2K_DAC_FADE_THRESHOLD) {
		dpp->peak = 0;
		dpp->holds = 0;
		dpp->r_pos = 0;
		return -2;
	}

	if (dpp->r_pos >= SB2K_DAC_PRE_BUF_SIZE) dpp->r_pos = dpp->r_pos;

	*data = dpp->buf[dpp->r_pos++];
	if (dpp->holds == 1) {
		dpp->peak = 0;
	} else if (dpp->r_pos == dpp->holds - 1) {
		dpp->buf[0] = dpp->buf[dpp->holds - 1];
		dpp->peak = 0;
		dpp->holds = 1;
		dpp->r_pos = 0;
	}
	return 0;
}

static int sb2k_dpp_drain(SB2KDacPreProc* dpp, unsigned char* data)
{
	if (dpp->holds == 0) return -1;

	if (dpp->holds > SB2K_DAC_FADE_THRESHOLD) {
		dpp->peak = 0;
		dpp->holds = 0;
		dpp->r_pos = 0;
		return -2;
	}

	*data = dpp->buf[dpp->r_pos++];
	if (dpp->r_pos == dpp->holds) {
		dpp->peak = 0;
		dpp->holds = 0;
		dpp->r_pos = 0;
	}
	return 0;
}

static void sb2k_open_dac(MapperSB2K* thiz)
{
	int div = ((thiz->reg4034 & 15) + 1) * (thiz->reg4035 + 1);
	if (div <= 0) div = 1;
	thiz->dac_rate = sb2k_nearest_dac_rate(1662607 / div);
	thiz->dac_resample_accum = 0;
	sb2k_dpp_init(&thiz->dac_dpp);
	thiz->dac_on = 1;
	sys_dac_audio_open();
}

static void sb2k_push_dac_output_byte(MapperSB2K* thiz, unsigned char data)
{
	short sample = ((short)data - 128) << 8;
	short out[8];
	int out_count;

	if (thiz->dac_rate <= 0) {
		thiz->dac_rate = 48000;
	}

	thiz->dac_resample_accum += 48000;
	out_count = thiz->dac_resample_accum / thiz->dac_rate;
	thiz->dac_resample_accum %= thiz->dac_rate;
	if (out_count <= 0) return;

	while (out_count > 0) {
		int chunk = out_count > (int)(sizeof(out) / sizeof(out[0]))
				? (int)(sizeof(out) / sizeof(out[0]))
				: out_count;
		for (int i = 0; i < chunk; ++i) out[i] = sample;
		sys_dac_audio_write(out, chunk);
		out_count -= chunk;
	}
}

static void sb2k_push_dac_sample(MapperSB2K* thiz, unsigned char data)
{
	unsigned char out;

	if (!thiz->dac_on) {
		sb2k_open_dac(thiz);
	}

	if (sb2k_dpp_put_data(&thiz->dac_dpp, data) != 0) return;

	while (sb2k_dpp_get_data(&thiz->dac_dpp, &out) == 0) {
		sb2k_push_dac_output_byte(thiz, out);
	}
}

static void sb2k_close_dac(MapperSB2K* thiz)
{
	unsigned char out;

	while (sb2k_dpp_drain(&thiz->dac_dpp, &out) == 0) {
		sb2k_push_dac_output_byte(thiz, out);
	}
	thiz->dac_on = 0;
	sys_dac_audio_drain();
	sys_dac_audio_close();
}

static void MAP171_SB2K_ExWrite(uint16 addr, uint8 data)
{
	MapperSB2K* thiz = sb2k_ctx();
	switch (addr) {
		case 0x4020:
			thiz->timing_setting_control = data;
			break;
		case 0x4021:
			thiz->reg_kbd_out = data;
			break;
		case 0x4022:
			if ((thiz->reg4022 ^ data) & 0x80) {
				if (!(thiz->reg4022 & 0x80) && (data & 1)) {
					sb2k_expad_write(&thiz->expad, 0, thiz->reg_kbd_out);
					if (data & 4) thiz->kbd_send_irq_delay = SB2K_MCLK_1_MS;
				}
			}
			thiz->reg4022 = data;
			break;
		case 0x4023:
			thiz->reg4023 = data & 1;
			break;
		case 0x4026:
			if (((thiz->reg4026 ^ data) & 0x02) && (data & 0x02)) {
				sb2k_expad_write(&thiz->expad, 1, 0);
			}
			if (((thiz->reg4026 ^ data) & 0x40) && (data & 0x40)) {
				nSPReadPos = nSpWritePos = 0;
				nResetLPC = 1;
				sys_event_wait(ackLPC);
				thiz->speech_end = 0;
			}
			thiz->reg4026 = data & 0x7F;
			break;
		case 0x4027:
			sb2k_push_dac_sample(thiz, data);
			break;
		case 0x4031:
			if (thiz->mode6576 == 0) {
				if (data == 0x65) thiz->mode6576 = 1;
			} else if (thiz->mode6576 == 1) {
				if (data == 0x76) {
					thiz->mode6576 = 2;
					VPPU_SetVariant(VPPU_VARIANT_UM6576);
				} else {
					thiz->mode6576 = 0;
				}
			}
			break;
		case 0x4032:
			thiz->reg4032 = data;
			thiz->reg4033 &= ~data;
			if (thiz->reg4033 == 0) cpu6502_clr_irq(IRQ_MAPPER);
			break;
		case 0x4034:
			if (((thiz->reg4034 ^ data) & 0x80) && !(data & 0x80)) {
				if (thiz->dac_on) sb2k_close_dac(thiz);
			}
			thiz->reg4034 = data;
			thiz->timer_prescale_cnt = (data & 15) + 1;
			break;
		case 0x4035:
			thiz->reg4035 = data;
			thiz->reg4036 = data;
			break;
		default:
			if (addr >= 0x4040 && addr < 0x4048) {
				thiz->pbank[addr & 7] = data;
			} else if (addr >= 0x4048 && addr < 0x4050) {
				thiz->dma_reg[addr & 7] = data;
				if (addr == 0x4048 && (data & 0x80)) {
					int src_addr = ((thiz->dma_reg[1] & 15) << 15) |
						((thiz->dma_reg[3] & 0x7F) << 8) | thiz->dma_reg[2];
					int src_from_ram = (thiz->dma_reg[1] & 0x10) ? 1 : 0;
					int dst_addr = (thiz->dma_reg[5] << 8) | thiz->dma_reg[4];
					int len = ((thiz->dma_reg[7] << 8) | thiz->dma_reg[6]);
					if (len & 1) len++;
					if (thiz->dma_reg[0] & 0x20) {
						while (len > 0) {
							VCPU_WR6502((WORD)dst_addr++, sb2k_dma_read_byte(thiz, src_from_ram, src_addr++));
							len--;
						}
					} else {
						if (dst_addr & 0x8000) {
							sb2k_dma_copy_wrapped(
								thiz,
								thiz->EVRAM + thiz->vbank * 0x8000,
								0x8000,
								dst_addr & 0x7FFF,
								src_from_ram,
								src_addr,
								len);
						} else {
							sb2k_dma_copy_wrapped(
								thiz,
								thiz->CRAM,
								sizeof(thiz->CRAM),
								dst_addr & 0x7FFF,
								src_from_ram,
								src_addr,
								len);
						}
					}
				}
			}
			break;
	}
}

void MAP171_SB2K_WriteLow(uint16 addr, uint8 data)
{
	MapperSB2K* thiz = sb2k_ctx();
	thiz->disk_access = 0;

	if (addr >= 0x4018 && addr < 0x4100) {
		MAP171_SB2K_ExWrite(addr, data);
		return;
	}
	if (addr < 0x4000) return;
	if (addr < 0x4400) {
		if (addr >= 0x4200 && addr < 0x4208) {
			thiz->disk_access = 1;
			FdcWrite(&theFDC, addr & 7, data);
			if (theFDC.bFdcIrq && ((thiz->reg4032 & 0x08) == 0)) {
				thiz->reg4033 |= 0x08;
				cpu6502_set_irq(IRQ_MAPPER);
			}
			return;
		}
		if (addr == 0x4300) {
			thiz->vbank = data & 15;
		} else if (addr == 0x4301 && data == 0x55) {
			thiz->mode6576 = 0;
			thiz->ram_boot = 1;
			thiz->c3_irq_enable = 0;
			thiz->c3_irq_request = 0;
			thiz->c3_irq_latch = 0;
			thiz->c3_irq_counter = 0;
			thiz->c3_irq_preset = 0;
			thiz->c3_irq_preset_vbl = 0;
			thiz->reg_kbd_in = 0xFF;
			thiz->reg_kbd_out = 0;
			thiz->reg4022 = 0;
			thiz->reg4023 = 0;
			thiz->reg4024 = 0;
			thiz->reg4026 = 0;
			thiz->reg4032 = 0xFF;
			thiz->reg4033 = 0;
			thiz->reg4034 = 0;
			thiz->reg4035 = 0;
			thiz->reg4036 = 0;
			thiz->timer_prescale_cnt = 1;
			thiz->dac_on = 0;
			thiz->dac_rate = 48000;
			thiz->dac_resample_accum = 0;
			sb2k_expad_reset(&thiz->expad);
			VPPU_SetVariant(VPPU_VARIANT_UM6576);
		} else if (addr == 0x4302) {
			while (((nSpWritePos + 1) & (SP_BUF_SIZE - 1)) == nSPReadPos) {
				sys_sleep(10);
			}
			nSPData[nSpWritePos] = data;
			nSpWritePos = (nSpWritePos + 1) & (SP_BUF_SIZE - 1);
			if (data == 0) {
				thiz->speech_padding++;
				if (thiz->speech_padding > 32) thiz->speech_end = 1;
			} else {
				thiz->speech_padding = 0;
				thiz->speech_end = 0;
			}
		}
		return;
	}
	if (addr < 0x5000) {
		return;
	}
	if (addr < 0x6000) {
		if (addr == 0x5006) {
			thiz->ebank = ((data >> 2) & 2) | ((data >> 1) & 1);
			thiz->c3_irq_enable = 0;
			cpu6502_clr_irq(IRQ_MAPPER);
			sb2k_mmc3_remap(thiz);
		}
		NES_RAM[addr & 0x7FF] = data;
	} else {
		NES_SRAM[addr & 0x1FFF] = data;
	}
}

void MAP171_SB2K_Write(uint16 addr, uint8 data)
{
	MapperSB2K* thiz = sb2k_ctx();
	if (thiz->mode6576 == 0) {
		switch ((addr >> 13) & 3) {
			case 0:
				if (addr & 1) {
					thiz->c3_reg[thiz->c3_sel & 7] = data;
					sb2k_mmc3_remap(thiz);
				} else {
					thiz->c3_sel = data;
				}
				break;
			case 1:
				if (!(addr & 1)) {
					if (data & 1) VPPU_SetMirroring(0, 0, 1, 1);
					else VPPU_SetMirroring(0, 1, 0, 1);
				}
				break;
			case 2:
				if (addr & 1) {
					thiz->c3_irq_counter |= 0x80;
					if (NES_scanline < 240) {
						thiz->c3_irq_preset = 0xFF;
					} else {
						thiz->c3_irq_preset_vbl = 0xFF;
						thiz->c3_irq_preset = 0;
					}
				} else {
					thiz->c3_irq_latch = data;
				}
				break;
			case 3:
				if (addr & 1) {
					thiz->c3_irq_request = 0;
					thiz->c3_irq_enable = 1;
				} else {
					thiz->c3_irq_enable = 0;
					thiz->c3_irq_request = 0;
					cpu6502_clr_irq(IRQ_MAPPER);
				}
				break;
		}
		return;
	}

	unsigned char bank = thiz->pbank[(addr >> 12) & 7];
	if (bank >= 0x80) {
		thiz->EPRAM[(bank & 0x7F) * 0x1000 + (addr & 0x0FFF)] = data;
	}
}

uint8 MAP171_SB2K_PPURead(uint16 addr)
{
	MapperSB2K* thiz = sb2k_ctx();
	if (addr < 0x8000) return thiz->CRAM[addr & 0x7FFF];
	return thiz->EVRAM[thiz->vbank * 0x8000 + (addr & 0x7FFF)];
}

void MAP171_SB2K_PPUWrite(uint16 addr, uint8 data)
{
	MapperSB2K* thiz = sb2k_ctx();
	if (addr < 0x8000) thiz->CRAM[addr & 0x7FFF] = data;
	else thiz->EVRAM[thiz->vbank * 0x8000 + (addr & 0x7FFF)] = data;
}

void MAP171_SB2K_Clock(int cycles)
{
	MapperSB2K* thiz = sb2k_ctx();
	if ((thiz->reg4034 & 0xA0) == 0x80) {
		sb2k_timer_tick(thiz, cycles);
	}

	if (thiz->kbd_send_irq_delay) {
		if (thiz->kbd_send_irq_delay <= cycles) {
			thiz->kbd_send_irq_delay = 0;
			if ((thiz->reg4032 & 0x20) == 0) {
				thiz->reg4033 |= 0x20;
				cpu6502_set_irq(IRQ_MAPPER);
			}
		} else {
			thiz->kbd_send_irq_delay -= cycles;
		}
	}

	sb2k_expad_clock(&thiz->expad, cycles);

	if (sb2k_expad_read(&thiz->expad, 0) == 1) {
		thiz->reg_kbd_in = sb2k_expad_read(&thiz->expad, 1);
		if ((thiz->reg4032 & 0x20) == 0) {
			thiz->reg4033 |= 0x20;
			cpu6502_set_irq(IRQ_MAPPER);
		}
	}
	if (sb2k_expad_read(&thiz->expad, 2) == 1) {
		unsigned char data = sb2k_expad_read(&thiz->expad, 3);
		if (thiz->reg4023 & 1) {
			thiz->reg4024 = data;
			if ((thiz->reg4032 & 0x40) == 0) {
				thiz->reg4033 |= 0x40;
				cpu6502_set_irq(IRQ_MAPPER);
			}
		}
	}
}

void MAP171_SB2K_HSync(int scanline)
{
	MapperSB2K* thiz = sb2k_ctx();
	if ((thiz->reg4034 & 0xA0) == 0xA0) {
		sb2k_timer_tick(thiz, 1);
	}

	if (thiz->mode6576 == 0) {
		if (scanline >= 0 && scanline < 240 && VPPU_IsDispON()) {
			if (thiz->c3_irq_preset_vbl) {
				thiz->c3_irq_counter = thiz->c3_irq_latch;
				thiz->c3_irq_preset_vbl = 0;
			}
			if (thiz->c3_irq_preset) {
				thiz->c3_irq_counter = thiz->c3_irq_latch;
				thiz->c3_irq_preset = 0;
			} else if (thiz->c3_irq_counter > 0) {
				thiz->c3_irq_counter--;
			}
			if (thiz->c3_irq_counter == 0) {
				if (thiz->c3_irq_enable) {
					thiz->c3_irq_request = 0xFF;
					cpu6502_set_irq(IRQ_MAPPER);
				}
				thiz->c3_irq_preset = 0xFF;
			}
		}
	}
}

void MAP171_SB2K_VSync(void)
{
}

int MAP171_SB2K_Get(int index)
{
	MapperSB2K* thiz = sb2k_ctx();
	if (index == MGI_DISK_ACCESS) return thiz->disk_access;
	if (index == MGI_KBD_LED) return thiz->expad.kbd_led_status;
	return 0;
}

void MAP171_SB2K_Set(int index, int value)
{
}

void* MAP171_SB2K_New(void)
{
	MapperSB2K* thiz = (MapperSB2K*)mymalloc(0, sizeof(MapperSB2K));
	if (!thiz) return 0;
	memset(thiz, 0, sizeof(MapperSB2K));
	FdcInit(&theFDC);
	FdcLoadDiskImage(&theFDC, g_ergo_sys_cfg.str);
	return thiz;
}

void MAP171_SB2K_Init(void)
{
	NES_Mapper->Reset    = MAP171_SB2K_Reset;
	NES_Mapper->ReadLow  = MAP171_SB2K_ReadLow;
	NES_Mapper->WriteLow = MAP171_SB2K_WriteLow;
	NES_Mapper->Read     = MAP171_SB2K_Read;
	NES_Mapper->Write    = MAP171_SB2K_Write;
	NES_Mapper->HSync    = MAP171_SB2K_HSync;
	NES_Mapper->VSync    = MAP171_SB2K_VSync;
	NES_Mapper->Clock    = MAP171_SB2K_Clock;
	NES_Mapper->PPURead  = MAP171_SB2K_PPURead;
	NES_Mapper->PPUWrite = MAP171_SB2K_PPUWrite;
	NES_Mapper->Get      = MAP171_SB2K_Get;
	NES_Mapper->Set      = MAP171_SB2K_Set;
}
