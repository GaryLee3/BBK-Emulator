#include <ctype.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <stdint.h>

#include "nes_fdc.h"
#include "LPC_PE_SYNTH.H"
#include "sys_cfg.h"
#include "../vnes/cpu_vnes.h"
#include "../vnes/ppu_vnes.h"
#if defined(BBK_ANDROID) && !defined(NDEBUG)
#include "sys_uart.h"
static int yx_misc_trace_budget;
static int yx_fdc_trace_budget;
static int yx_mouse_trace_budget;
static int yx_state_trace_budget;
static int yx_cd_trace_budget;
static int yx_bin_trace_budget;
extern unsigned char nes_frame_cnt;
extern R6502 R;
#define YX_TRACE(...) do { if (yx_misc_trace_budget-- > 0) sysprintf(__VA_ARGS__); } while (0)
#define YX_FDC_TRACE(...) do { if (yx_fdc_trace_budget-- > 0) sysprintf(__VA_ARGS__); } while (0)
#define YX_BOOT_TRACE(...) do { if (yx_fdc_trace_budget-- > 0) sysprintf(__VA_ARGS__); } while (0)
#define YX_MOUSE_TRACE(...) do { if (yx_mouse_trace_budget-- > 0) sysprintf(__VA_ARGS__); } while (0)
#define YX_STATE_TRACE(...) do { if (yx_state_trace_budget-- > 0) sysprintf(__VA_ARGS__); } while (0)
#define YX_CD_TRACE(...) do { if (yx_cd_trace_budget-- > 0) sysprintf(__VA_ARGS__); } while (0)
#define YX_BIN_TRACE(...) do { if (yx_bin_trace_budget-- > 0) sysprintf(__VA_ARGS__); } while (0)
#define YX_CPU_PC() (R.PC)
#define YX_TRACE_RESET() do { yx_misc_trace_budget = 256; yx_fdc_trace_budget = 2200; yx_mouse_trace_budget = 480; yx_state_trace_budget = 96; yx_cd_trace_budget = 320; yx_bin_trace_budget = 320; } while (0)
#else
#define YX_TRACE(...) do {} while (0)
#define YX_FDC_TRACE(...) do {} while (0)
#define YX_BOOT_TRACE(...) do {} while (0)
#define YX_MOUSE_TRACE(...) do {} while (0)
#define YX_STATE_TRACE(...) do {} while (0)
#define YX_CD_TRACE(...) do {} while (0)
#define YX_BIN_TRACE(...) do {} while (0)
#define YX_CPU_PC() 0
#define YX_TRACE_RESET() do {} while (0)
#endif

#define YX_PRG_RAM_SIZE (1024 * 1024)
#define YX_SYS_RAM_SIZE (32 * 1024)
#define YX_CHR_RAM_SIZE (512 * 1024)
#define YX_CD_MAX_SIZE  (8 * 1024 * 1024)
#define YX_BANK_ROM 0
#define YX_BANK_RAM 1
#define YX_MACHINE_VCD_PLAYER 3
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

#define YX_LPC_STREAM_MAX 8192
#define YX_LPC_SEGMENT_COUNT 4
#define YX_LPC_SEGMENT_MASK (YX_LPC_SEGMENT_COUNT - 1)
#define YX_LPC_PCM_MAX (200 * 1000)
#define YX_LPC_OUT_CHUNK 960

static int yx_lpc_thread_handle;
static unsigned char yx_lpc_stream[YX_LPC_STREAM_MAX];
static int yx_lpc_stream_len;
static unsigned char yx_lpc_segments[YX_LPC_SEGMENT_COUNT][YX_LPC_STREAM_MAX];
static int yx_lpc_segment_len[YX_LPC_SEGMENT_COUNT];
static int yx_lpc_read_pos;
static int yx_lpc_write_pos;
static int yx_lpc_count;
static int yx_lpc_running;
static int yx_lpc_read_enabled;
static int yx_lpc_nibble_count;
static unsigned char yx_lpc_data;
static short yx_lpc_pcm_buf[YX_LPC_PCM_MAX];
static short yx_lpc_out_buf[YX_LPC_OUT_CHUNK];

static int yx_lpc_atomic_load_int(int* ptr)
{
	return __atomic_load_n(ptr, __ATOMIC_ACQUIRE);
}

static void yx_lpc_atomic_store_int(int* ptr, int value)
{
	__atomic_store_n(ptr, value, __ATOMIC_RELEASE);
}

static void yx_lpc_fifo_clear(void)
{
	yx_lpc_atomic_store_int(&yx_lpc_read_pos, 0);
	yx_lpc_atomic_store_int(&yx_lpc_write_pos, 0);
	yx_lpc_atomic_store_int(&yx_lpc_count, 0);
	yx_lpc_stream_len = 0;
}

static int yx_lpc_fifo_is_running(void)
{
	return yx_lpc_atomic_load_int(&yx_lpc_running);
}

static int yx_lpc_queue_segment(const unsigned char* data, int len)
{
	while (yx_lpc_fifo_is_running()
			&& yx_lpc_atomic_load_int(&yx_lpc_count) >= YX_LPC_SEGMENT_COUNT) {
		sys_sleep(1);
	}
	if (!yx_lpc_fifo_is_running()) return 0;
	int write_pos = yx_lpc_atomic_load_int(&yx_lpc_write_pos);
	if (len > YX_LPC_STREAM_MAX) len = YX_LPC_STREAM_MAX;
	memcpy(yx_lpc_segments[write_pos], data, (size_t)len);
	yx_lpc_segment_len[write_pos] = len;
	yx_lpc_atomic_store_int(&yx_lpc_write_pos, (write_pos + 1) & YX_LPC_SEGMENT_MASK);
	__atomic_fetch_add(&yx_lpc_count, 1, __ATOMIC_RELEASE);
	return 1;
}

static unsigned char yx_lpc_pe_byte_load(unsigned char a)
{
	a = (unsigned char)((a >> 4) | (a << 4));
	a = (unsigned char)(((a & 0xCC) >> 2) | ((a & 0x33) << 2));
	a = (unsigned char)(((a & 0xAA) >> 1) | ((a & 0x55) << 1));
	return a;
}

static int yx_lpc_pe_take_bits(const unsigned char* data, int len,
		int* byte_pos, int* bits_left, unsigned short* cache, int bits, int* value)
{
	while (*bits_left < bits) {
		if (*byte_pos >= len) return 0;
		*cache = (unsigned short)((*cache << 8) | yx_lpc_pe_byte_load(data[*byte_pos]));
		(*byte_pos)++;
		*bits_left += 8;
	}
	*value = (*cache >> (*bits_left - bits)) & ((1 << bits) - 1);
	*bits_left -= bits;
	return 1;
}

static int yx_lpc_pe_stream_complete(const unsigned char* data, int len)
{
	int byte_pos = 0;
	int bits_left = 0;
	unsigned short cache = 0;
	int value;
	while (1) {
		int energy;
		int repeat;
		int pitch;
		if (!yx_lpc_pe_take_bits(data, len, &byte_pos, &bits_left, &cache, 4, &energy)) return 0;
		if (energy == 15) return 1;
		if (energy == 0) continue;
		if (!yx_lpc_pe_take_bits(data, len, &byte_pos, &bits_left, &cache, 1, &repeat)) return 0;
		if (!yx_lpc_pe_take_bits(data, len, &byte_pos, &bits_left, &cache, 6, &pitch)) return 0;
		if (!repeat) {
			if (!yx_lpc_pe_take_bits(data, len, &byte_pos, &bits_left, &cache, 5, &value)) return 0;
			if (!yx_lpc_pe_take_bits(data, len, &byte_pos, &bits_left, &cache, 5, &value)) return 0;
			if (!yx_lpc_pe_take_bits(data, len, &byte_pos, &bits_left, &cache, 4, &value)) return 0;
			if (!yx_lpc_pe_take_bits(data, len, &byte_pos, &bits_left, &cache, 4, &value)) return 0;
			if (pitch) {
				if (!yx_lpc_pe_take_bits(data, len, &byte_pos, &bits_left, &cache, 4, &value)) return 0;
				if (!yx_lpc_pe_take_bits(data, len, &byte_pos, &bits_left, &cache, 4, &value)) return 0;
				if (!yx_lpc_pe_take_bits(data, len, &byte_pos, &bits_left, &cache, 4, &value)) return 0;
				if (!yx_lpc_pe_take_bits(data, len, &byte_pos, &bits_left, &cache, 3, &value)) return 0;
				if (!yx_lpc_pe_take_bits(data, len, &byte_pos, &bits_left, &cache, 3, &value)) return 0;
				if (!yx_lpc_pe_take_bits(data, len, &byte_pos, &bits_left, &cache, 3, &value)) return 0;
			}
		}
	}
}

static void yx_lpc_write_resampled(const short* pcm, int pcm_size)
{
	int out_total = (pcm_size * 24) / 5;
	int out_index = 0;
	while (out_index < out_total && yx_lpc_fifo_is_running()) {
		int chunk = 0;
		while (chunk < YX_LPC_OUT_CHUNK && out_index < out_total) {
			int pos24 = out_index * 5;
			int src = pos24 / 24;
			int frac = pos24 % 24;
			int s0 = pcm[src];
			int s1 = pcm[(src + 1 < pcm_size) ? src + 1 : src];
			yx_lpc_out_buf[chunk++] = (short)((s0 * (24 - frac) + s1 * frac) / 24);
			out_index++;
		}
		short* out = yx_lpc_out_buf;
		while (chunk > 0 && yx_lpc_fifo_is_running()) {
			int consumed = sys_aux_audio_write(out, chunk);
			out += consumed;
			chunk -= consumed;
			if (consumed == 0) sys_sleep(10);
		}
	}
}

static int yx_lpc_thread_proc(void* param)
{
	param = param;
	sys_aux_audio_open();

	while (yx_lpc_fifo_is_running()) {
		if (yx_lpc_atomic_load_int(&yx_lpc_count) <= 0) {
			sys_sleep(2);
			continue;
		}
		int read_pos = yx_lpc_atomic_load_int(&yx_lpc_read_pos);
		int len = yx_lpc_segment_len[read_pos];
		yx_lpc_atomic_store_int(&yx_lpc_read_pos, (read_pos + 1) & YX_LPC_SEGMENT_MASK);
		__atomic_fetch_sub(&yx_lpc_count, 1, __ATOMIC_RELEASE);
		int pcm_size = 0;
		if (len > 0) {
			lpc_pe_synth_do(yx_lpc_pcm_buf, &pcm_size,
					yx_lpc_segments[read_pos], len, 0);
			if (pcm_size > 0 && pcm_size <= YX_LPC_PCM_MAX) {
				yx_lpc_write_resampled(yx_lpc_pcm_buf, pcm_size);
			}
		}
	}

	sys_aux_audio_drain();
	sys_aux_audio_close();
	return 0;
}

static void yx_lpc_start(void)
{
	if (yx_lpc_fifo_is_running()) return;
	yx_lpc_fifo_clear();
	yx_lpc_read_enabled = 0;
	yx_lpc_nibble_count = 0;
	yx_lpc_data = 0;
	yx_lpc_atomic_store_int(&yx_lpc_running, 1);
	yx_lpc_thread_handle = sys_thread_start(yx_lpc_thread_proc);
	if (!yx_lpc_thread_handle) {
		yx_lpc_atomic_store_int(&yx_lpc_running, 0);
	}
}

static void yx_lpc_stop(void)
{
	yx_lpc_atomic_store_int(&yx_lpc_running, 0);
	if (yx_lpc_thread_handle) {
		sys_thread_end(yx_lpc_thread_handle);
		yx_lpc_thread_handle = 0;
	}
	yx_lpc_fifo_clear();
	yx_lpc_read_enabled = 0;
	yx_lpc_nibble_count = 0;
	yx_lpc_data = 0;
}

static void yx_lpc_reset_stream(void)
{
	yx_lpc_read_enabled = 0;
	yx_lpc_nibble_count = 0;
	yx_lpc_data = 0;
	yx_lpc_stream_len = 0;
}

static void yx_lpc_start_stream(void)
{
	yx_lpc_start();
	yx_lpc_read_enabled = 1;
	yx_lpc_nibble_count = 0;
	yx_lpc_data = 0;
	yx_lpc_stream_len = 0;
}

static void yx_lpc_write_port(unsigned char data)
{
	if (data == 0x00) {
		yx_lpc_reset_stream();
		return;
	}
	if (data == 0xFF) {
		yx_lpc_start_stream();
		return;
	}
	if ((data & 0xF0) == 0xC0 && yx_lpc_read_enabled) {
		yx_lpc_nibble_count++;
		if (yx_lpc_nibble_count == 1) {
			yx_lpc_data = data & 0x0F;
		} else {
			yx_lpc_data |= (unsigned char)(data << 4);
			if (yx_lpc_stream_len < YX_LPC_STREAM_MAX) {
				yx_lpc_stream[yx_lpc_stream_len++] = (unsigned char)(yx_lpc_data ^ 0x41);
				if (yx_lpc_pe_stream_complete(yx_lpc_stream, yx_lpc_stream_len)) {
					yx_lpc_queue_segment(yx_lpc_stream, yx_lpc_stream_len);
					yx_lpc_read_enabled = 0;
					yx_lpc_stream_len = 0;
				}
			} else {
				yx_lpc_reset_stream();
			}
			yx_lpc_nibble_count = 0;
		}
	}
}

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
	int use_mouse;
	int capture_enabled;
	unsigned char last_buttons;
	unsigned char read_times;
	unsigned char cur_bit;
	unsigned int mouse_data;
	unsigned short init;
	int read_trace_budget;
	int vcd_mouse_clock;
	unsigned char vcd_buttons;
	int vcd_x;
	int vcd_y;
	unsigned char vcd_bits[27];
	int vcd_bit_count;
	int vcd_bit_pos;
} YXMouse;

#define YX_FDC_CMD_NONE -1
#define YX_FDC_MODE_NONE 0
#define YX_FDC_MODE_READ 1
#define YX_FDC_MODE_WRITE 2
#define YX_FDC_MODE_FORMAT 3
#define YX_FDC_PHASE_COMMAND 0
#define YX_FDC_PHASE_RESULT 1
#define YX_FDC_PHASE_READ 2
#define YX_FDC_PHASE_WRITE 3
#define YX_FDC_PHASE_FORMAT 4
#define YX_FDC_DISK_1440K (1440 * 1024)
#define YX_FDC_DOR_SELECT_DRIVE 0x03
#define YX_FDC_DOR_NOT_RESET 0x04
#define YX_FDC_DOR_MOTOR_A 0x10
#define YX_FDC_MS_BUSY 0x10
#define YX_FDC_MS_NO_DMA 0x20
#define YX_FDC_SRA_IRQ 0x80
typedef struct {
	unsigned char main_status;
	unsigned char dor;
	unsigned char sra;
	unsigned char st0;
	unsigned char st1;
	unsigned char st2;
	unsigned char config;
	unsigned char latch;
	unsigned char commands[0x10];
	unsigned char results[0x10];
	unsigned char format_bytes[4];
	int active_cmd;
	int write_length;
	int read_length;
	int write_index;
	int result_index;
	int result_count;
	int phase;
	int data_mode;
	int data_remaining;
	int format_index;
	int status_poll_count;
	int fdc_status;
	int head;
	int cylinder;
	int record;
	int number;
	int sector_size;
	int drive_cylinder;
	int drive_sides;
	int drive_sectors;
	int drive_cylinders;
	int drive_rate;
	int data_rate;
	int drive_running;
	int drive_inserted;
	int drive_changed;
	int write_protected;
	int use_dma;
	int result_data_count;
	unsigned char* data_ptr;
} YXFDC;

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
	int vcd_mode;
	int cd_loaded;
	unsigned char reg5002;
	int bin_mode;
	unsigned char* bios;
	int bios_size;
	YXCD cd;
	YXMouse mouse;
	YXFDC fdc;
#if defined(BBK_ANDROID) && !defined(NDEBUG)
	unsigned char* exe_monitor_last_page3;
	unsigned char exe_monitor_last_type3;
	int exe_monitor_write_count;
	int exe_monitor_min_offset;
	int exe_monitor_max_offset;
	int exe_monitor_log_budget;
	int exe_monitor_signature_logged;
	int exe_monitor_last_signature_len;
	int exe_monitor_expected_span_logged;
#endif
} Mapper169;

#if defined(BBK_ANDROID) && !defined(NDEBUG)
#define YX_CAI_EXE_SIZE 6977
static const unsigned char YX_CAI_EXE_SIGNATURE[] = {
	0x4C, 0x25, 0x60, 0x20, 0xD4, 0xA3, 0xD0, 0xCB,
	0xBC, 0xD3, 0xD4, 0xD8, 0x56, 0x31, 0x2E, 0x31
};

static void yx_exe_monitor_range_reset(Mapper169* thiz)
{
	if (!thiz) return;
	thiz->exe_monitor_write_count = 0;
	thiz->exe_monitor_min_offset = 0x2000;
	thiz->exe_monitor_max_offset = -1;
	thiz->exe_monitor_signature_logged = 0;
	thiz->exe_monitor_last_signature_len = 0;
	thiz->exe_monitor_expected_span_logged = 0;
}

static void yx_exe_monitor_reset(Mapper169* thiz)
{
	if (!thiz) return;
	thiz->exe_monitor_last_page3 = 0;
	thiz->exe_monitor_last_type3 = 0xFF;
	thiz->exe_monitor_log_budget = 120;
	yx_exe_monitor_range_reset(thiz);
	sysprintf("YX EXE mon reset f=%u pc=%04X media=%s",
			nes_frame_cnt, YX_CPU_PC(), g_ergo_sys_cfg.str);
}

static void yx_exe_monitor_page_desc(Mapper169* thiz, char* out, int out_size)
{
	uintptr_t ptr;
	uintptr_t begin;
	uintptr_t end;
	const char* source = "unknown";
	unsigned long offset = 0;
	if (!out || out_size <= 0) return;
	out[0] = 0;
	if (!thiz || !thiz->cpu_page[3]) {
		snprintf(out, (size_t)out_size, "null");
		return;
	}
	ptr = (uintptr_t)thiz->cpu_page[3];
	begin = (uintptr_t)thiz->prg_ram;
	end = begin + sizeof(thiz->prg_ram);
	if (ptr >= begin && ptr < end) {
		source = "prg_ram";
		offset = (unsigned long)(ptr - begin);
	} else {
		begin = (uintptr_t)thiz->sys_ram;
		end = begin + sizeof(thiz->sys_ram);
		if (ptr >= begin && ptr < end) {
			source = "sys_ram";
			offset = (unsigned long)(ptr - begin);
		} else {
			begin = (uintptr_t)thiz->chr_ram;
			end = begin + sizeof(thiz->chr_ram);
			if (ptr >= begin && ptr < end) {
				source = "chr_ram";
				offset = (unsigned long)(ptr - begin);
			} else if (thiz->bios) {
				begin = (uintptr_t)thiz->bios;
				end = begin + (uintptr_t)thiz->bios_size;
				if (ptr >= begin && ptr < end) {
					source = "bios";
					offset = (unsigned long)(ptr - begin);
				}
			}
		}
	}
	snprintf(out, (size_t)out_size, "%s+%05lX %s",
			source, offset, thiz->cpu_type[3] == YX_BANK_RAM ? "RAM" : "ROM");
}

static void yx_exe_monitor_head_hex(Mapper169* thiz, char* out, int out_size)
{
	int pos = 0;
	if (!out || out_size <= 0) return;
	out[0] = 0;
	if (!thiz || !thiz->cpu_page[3]) return;
	for (int i = 0; i < 64 && pos + 4 < out_size; ++i) {
		pos += snprintf(out + pos, (size_t)(out_size - pos),
				i == 0 ? "%02X" : " %02X", thiz->cpu_page[3][i]);
	}
}

static void yx_exe_monitor_dump(Mapper169* thiz, const char* reason)
{
	char page_desc[80];
	char head_hex[256];
	int range_start;
	int range_end;
	if (!thiz || thiz->exe_monitor_log_budget <= 0) return;
	thiz->exe_monitor_log_budget--;
	yx_exe_monitor_page_desc(thiz, page_desc, sizeof(page_desc));
	yx_exe_monitor_head_hex(thiz, head_hex, sizeof(head_hex));
	range_start = thiz->exe_monitor_min_offset <= 0x1FFF
			? 0x6000 + thiz->exe_monitor_min_offset : 0;
	range_end = thiz->exe_monitor_max_offset >= 0
			? 0x6000 + thiz->exe_monitor_max_offset : 0;
	sysprintf("YX EXE mon %s f=%u pc=%04X writes=%d range=$%04X-$%04X page3=%s head64=%s",
			reason ? reason : "dump", nes_frame_cnt, YX_CPU_PC(),
			thiz->exe_monitor_write_count, range_start, range_end, page_desc, head_hex);
}

static int yx_exe_monitor_cai_prefix_len(Mapper169* thiz)
{
	int count = 0;
	if (!thiz || !thiz->cpu_page[3]) return 0;
	while (count < (int)sizeof(YX_CAI_EXE_SIGNATURE)
			&& thiz->cpu_page[3][count] == YX_CAI_EXE_SIGNATURE[count]) {
		count++;
	}
	return count;
}

static void yx_exe_monitor_page3_changed(Mapper169* thiz, int page)
{
	char page_desc[80];
	if (!thiz || page != 3) return;
	if (thiz->exe_monitor_last_page3 == thiz->cpu_page[3]
			&& thiz->exe_monitor_last_type3 == thiz->cpu_type[3]) {
		return;
	}
	thiz->exe_monitor_last_page3 = thiz->cpu_page[3];
	thiz->exe_monitor_last_type3 = thiz->cpu_type[3];
	yx_exe_monitor_range_reset(thiz);
	if (thiz->exe_monitor_log_budget <= 0) return;
	thiz->exe_monitor_log_budget--;
	yx_exe_monitor_page_desc(thiz, page_desc, sizeof(page_desc));
	sysprintf("YX EXE mon map $6000-$7FFF f=%u pc=%04X page3=%s",
			nes_frame_cnt, YX_CPU_PC(), page_desc);
}

static void yx_exe_monitor_write(Mapper169* thiz, unsigned short addr, unsigned char data)
{
	int offset;
	int prefix_len;
	if (!thiz || !thiz->cpu_page[3] || thiz->cpu_type[3] != YX_BANK_RAM) return;
	if (addr < 0x6000 || addr >= 0x8000) return;
	offset = addr & 0x1FFF;
	if (offset < thiz->exe_monitor_min_offset) thiz->exe_monitor_min_offset = offset;
	if (offset > thiz->exe_monitor_max_offset) thiz->exe_monitor_max_offset = offset;
	thiz->exe_monitor_write_count++;
	if (thiz->exe_monitor_write_count <= 16 && thiz->exe_monitor_log_budget > 0) {
		thiz->exe_monitor_log_budget--;
		sysprintf("YX EXE mon W f=%u pc=%04X addr=%04X data=%02X writes=%d",
				nes_frame_cnt, YX_CPU_PC(), addr, data, thiz->exe_monitor_write_count);
	} else if ((thiz->exe_monitor_write_count & 0x1FF) == 0) {
		yx_exe_monitor_dump(thiz, "progress");
	}
	if (offset < (int)sizeof(YX_CAI_EXE_SIGNATURE)) {
		prefix_len = yx_exe_monitor_cai_prefix_len(thiz);
		if (prefix_len > thiz->exe_monitor_last_signature_len
				&& (prefix_len >= 4 || prefix_len == (int)sizeof(YX_CAI_EXE_SIGNATURE))) {
			thiz->exe_monitor_last_signature_len = prefix_len;
			if (prefix_len == (int)sizeof(YX_CAI_EXE_SIGNATURE)
					&& !thiz->exe_monitor_signature_logged) {
				thiz->exe_monitor_signature_logged = 1;
				yx_exe_monitor_dump(thiz, "CAI.EXE signature matched at $6000");
			} else if (thiz->exe_monitor_log_budget > 0) {
				thiz->exe_monitor_log_budget--;
				sysprintf("YX EXE mon CAI.EXE prefix f=%u pc=%04X len=%d/%d",
						nes_frame_cnt, YX_CPU_PC(), prefix_len,
						(int)sizeof(YX_CAI_EXE_SIGNATURE));
			}
		}
	}
	if (!thiz->exe_monitor_expected_span_logged
			&& thiz->exe_monitor_signature_logged
			&& thiz->exe_monitor_min_offset == 0
			&& thiz->exe_monitor_max_offset >= YX_CAI_EXE_SIZE - 1) {
		thiz->exe_monitor_expected_span_logged = 1;
		yx_exe_monitor_dump(thiz, "CAI.EXE expected 6977-byte span reached");
	}
}

#else
#define yx_exe_monitor_reset(thiz) do {} while (0)
#define yx_exe_monitor_page3_changed(thiz, page) do {} while (0)
#define yx_exe_monitor_write(thiz, addr, data) do {} while (0)
#endif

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

static int yx_load_floppy_image(FDC* fdc, const char* path)
{
	FILE* fp;
	long file_size;
	int read_size;
	int alloc_size;

	if (!fdc || !path || !path[0]) return 0;
	fp = fopen(path, "rb");
	if (!fp) return 0;
	fseek(fp, 0, SEEK_END);
	file_size = ftell(fp);
	fseek(fp, 0, SEEK_SET);
	if (file_size <= 0) {
		fclose(fp);
		return 0;
	}

	read_size = (int)(file_size & ~511L);
	if (read_size <= 0) read_size = (int)file_size;
	if (read_size > 0x200000) read_size = 0x200000;
	alloc_size = read_size;
	if (alloc_size < YX_FDC_DISK_1440K) alloc_size = YX_FDC_DISK_1440K;

	if (fdc->pDiskImage) free(fdc->pDiskImage);
	fdc->pDiskImage = (unsigned char*)malloc((size_t)alloc_size);
	if (!fdc->pDiskImage) {
		fclose(fp);
		fdc->nDiskSize = 0;
		return 0;
	}
	memset(fdc->pDiskImage, 0, (size_t)alloc_size);
	if (fread(fdc->pDiskImage, (size_t)read_size, 1, fp) != 1) {
		free(fdc->pDiskImage);
		fdc->pDiskImage = 0;
		fdc->nDiskSize = 0;
		fclose(fp);
		return 0;
	}
	fclose(fp);
	fdc->nDiskSize = alloc_size;
	fdc->bDirty = 0;
	strncpy(fdc->szDiskName, path, sizeof(fdc->szDiskName) - 1);
	fdc->szDiskName[sizeof(fdc->szDiskName) - 1] = 0;
	YX_FDC_TRACE("YX FDC disk load f=%u pc=%04X size=%d read=%d path=%s",
			nes_frame_cnt, YX_CPU_PC(), fdc->nDiskSize, read_size, path);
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
	yx_exe_monitor_page3_changed(thiz, page);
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

static int yx_is_vcd_player_machine(void)
{
	return bbk_android_machine_type == YX_MACHINE_VCD_PLAYER;
}

static int yx_is_vcd_bios(Mapper169* thiz)
{
	return thiz && yx_is_vcd_player_machine() && thiz->yx_type == 6;
}

static int yx_vcd_media_loaded(Mapper169* thiz)
{
	return thiz && thiz->cd_loaded && thiz->cd.buf;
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
	if (prg_size >= 6) {
		unsigned int nmi_vector = (unsigned int)thiz->prg_ram[prg_size - 6]
				| ((unsigned int)thiz->prg_ram[prg_size - 5] << 8);
		unsigned int reset_vector = (unsigned int)thiz->prg_ram[prg_size - 4]
				| ((unsigned int)thiz->prg_ram[prg_size - 3] << 8);
		unsigned int irq_vector = (unsigned int)thiz->prg_ram[prg_size - 2]
				| ((unsigned int)thiz->prg_ram[prg_size - 1] << 8);
		YX_BIN_TRACE("YX BIN setup f=%u pc=%04X h=%02X %02X %02X %02X prg=%d chr=%d trainer=%d mode=%02X nmi=%04X reset=%04X irq=%04X",
				nes_frame_cnt, YX_CPU_PC(), yuxing_cdv_header[0], yuxing_cdv_header[1],
				yuxing_cdv_header[2], yuxing_cdv_header[3], prg_size, chr_size,
				yuxing_cdv_trainer_size, yuxing_cdv_header[3], nmi_vector, reset_vector,
				irq_vector);
	} else {
		YX_BIN_TRACE("YX BIN setup f=%u pc=%04X h=%02X %02X %02X %02X prg=%d chr=%d trainer=%d mode=%02X",
				nes_frame_cnt, YX_CPU_PC(), yuxing_cdv_header[0], yuxing_cdv_header[1],
				yuxing_cdv_header[2], yuxing_cdv_header[3], prg_size, chr_size,
				yuxing_cdv_trainer_size, yuxing_cdv_header[3]);
	}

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
			YX_BIN_TRACE("YX BIN mode1 mmc3 f=%u pc=%04X last8=%02X pram=%02X cram=%02X",
					nes_frame_cnt, YX_CPU_PC(), yx_last_8k_bank(thiz, 0),
					thiz->pram_mask, thiz->cram_mask);
			break;
		case 2:
		case 3:
			thiz->reg[1] = 0x20;
			thiz->reg[2] = 0x04;
			thiz->cmd4800_6 = 0x20;
			thiz->cmd5500_3 = 0x04;
			yx_set_ram16(thiz, 4, 0);
			yx_set_ram16(thiz, 6, thiz->pram_mask);
			YX_BIN_TRACE("YX BIN mode2 f=%u pc=%04X bank4=00 bank6=%02X reg4800=%02X reg5500=%02X",
					nes_frame_cnt, YX_CPU_PC(), thiz->pram_mask,
					thiz->cmd4800_6, thiz->cmd5500_3);
			break;
		default:
			yx_set_ram16(thiz, 4, 0);
			yx_set_ram16(thiz, 6, thiz->pram_mask);
			YX_BIN_TRACE("YX BIN mode0 f=%u pc=%04X bank4=00 bank6=%02X",
					nes_frame_cnt, YX_CPU_PC(), thiz->pram_mask);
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
				YX_CD_TRACE("YX CD cmd15 f=%u pc=%04X pos=%d seek=%d base=%d size=%d",
						nes_frame_cnt, YX_CPU_PC(), cd->buf_pos, cd->buf_seek,
						cd->buf_base, cd->file_size);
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
				YX_CD_TRACE("YX CD cmdA5 f=%u pc=%04X cmd=%02X %02X %02X %02X %02X %02X pos=%d base=%d seek=%d size=%d oob=%d",
						nes_frame_cnt, YX_CPU_PC(), cd->cmd[0], cd->cmd[1],
						cd->cmd[2], cd->cmd[3], cd->cmd[4], cd->cmd[5],
						cd->buf_pos, cd->buf_base, cd->buf_seek,
						cd->file_size, cd->buf_pos >= cd->file_size);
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
			if (!cd->cd_read) {
				*data = 0;
				return 1;
			}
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
			if (!cd->cd_read) {
				*data = 0;
				return 1;
			}
			*data = cd->reg4016[cd->port4016];
			cd->can_read_data = 1;
			return 1;
		case 0x4207:
			if (!cd->can_read_data || !cd->cd_read) return 0;
			cd->can_read_data = 0;
			if (cd->buf_pos < 0 || cd->buf_pos >= cd->file_size) {
				YX_CD_TRACE("YX CD read oob f=%u pc=%04X pos=%d size=%d complete=%d",
						nes_frame_cnt, YX_CPU_PC(), cd->buf_pos,
						cd->file_size, cd->read_complete);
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

static void yx_fdc_reset(YXFDC* fdc)
{
	memset(fdc, 0, sizeof(*fdc));
	fdc->main_status = FDC_MS_RQM;
	fdc->active_cmd = YX_FDC_CMD_NONE;
	fdc->phase = YX_FDC_PHASE_COMMAND;
	fdc->data_rate = 500;
	fdc->drive_inserted = theFDC.pDiskImage != 0;
	fdc->drive_cylinders = 80;
	fdc->drive_sides = 2;
	fdc->drive_sectors = 18;
	fdc->drive_rate = 500;
}

static int yx_fdc_cmd_length(unsigned char cmd)
{
	switch (cmd & FDC_CC_MASK) {
		case FDC_CC_READ_TRACK:
		case FDC_CC_WRITE_DELETED_DATA:
		case FDC_CC_READ_DELETED_DATA:
		case FDC_CC_SCAN_EQUAL:
		case FDC_CC_SCAN_LOW_OR_EQUAL:
		case FDC_CC_SCAN_HIGH_OR_EQUAL:
			return 9;
		case FDC_CC_SPECIFY:
			return 3;
		case FDC_CC_SENSE_DRIVE_STATUS:
			return 2;
		case FDC_CC_WRITE_DATA:
		case FDC_CC_READ_DATA:
			return 9;
		case FDC_CC_RECALIBRATE:
			return 2;
		case FDC_CC_SENSE_INTERRUPT_STATUS:
			return 1;
		case FDC_CC_READ_ID:
			return 2;
		case FDC_CC_FORMAT_TRACK:
			return 6;
		case FDC_CC_SEEK:
			return 3;
		case 0x13:
			return 4;
		default:
			return 1;
	}
}

static int yx_fdc_cmd_known(unsigned char cmd)
{
	switch (cmd & FDC_CC_MASK) {
		case FDC_CC_SPECIFY:
		case FDC_CC_SENSE_DRIVE_STATUS:
		case FDC_CC_WRITE_DATA:
		case FDC_CC_READ_DATA:
		case FDC_CC_RECALIBRATE:
		case FDC_CC_SENSE_INTERRUPT_STATUS:
		case FDC_CC_READ_ID:
		case FDC_CC_FORMAT_TRACK:
		case FDC_CC_SEEK:
		case 0x13:
			return 1;
		default:
			return 0;
	}
}

static void yx_fdc_set_geometry(YXFDC* fdc)
{
	int size = theFDC.nDiskSize;
	fdc->drive_inserted = theFDC.pDiskImage != 0 && size > 0;
	fdc->drive_cylinders = 80;
	fdc->drive_sides = 2;
	fdc->drive_sectors = 18;
	fdc->drive_rate = 500;
	switch (size) {
		case 160 * 1024:
			fdc->drive_cylinders = 40;
			fdc->drive_sides = 1;
			fdc->drive_sectors = 8;
			fdc->drive_rate = 250;
			break;
		case 180 * 1024:
			fdc->drive_cylinders = 40;
			fdc->drive_sides = 1;
			fdc->drive_sectors = 9;
			fdc->drive_rate = 250;
			break;
		case 320 * 1024:
			fdc->drive_cylinders = 40;
			fdc->drive_sides = 2;
			fdc->drive_sectors = 8;
			fdc->drive_rate = 250;
			break;
		case 360 * 1024:
			fdc->drive_cylinders = 40;
			fdc->drive_sides = 2;
			fdc->drive_sectors = 9;
			fdc->drive_rate = 250;
			break;
		case 720 * 1024:
			fdc->drive_cylinders = 80;
			fdc->drive_sides = 2;
			fdc->drive_sectors = 9;
			fdc->drive_rate = 250;
			break;
		case 1200 * 1024:
			fdc->drive_cylinders = 80;
			fdc->drive_sides = 2;
			fdc->drive_sectors = 15;
			fdc->drive_rate = 500;
			break;
		case 2880 * 1024:
			fdc->drive_cylinders = 80;
			fdc->drive_sides = 2;
			fdc->drive_sectors = 36;
			fdc->drive_rate = 1000;
			break;
		default:
			break;
	}
}

static int yx_fdc_lba(YXFDC* fdc, int c, int h, int r)
{
	(void)fdc;
	return h * 18 + c * 36 + (r - 1);
}

static void yx_fdc_advance_chrn(YXFDC* fdc, int* c, int* h, int* r)
{
	int sectors = 18;
	int sides = 2;
	int cylinders = 80;
	(void)fdc;
	(*r)++;
	if (*r > sectors) {
		*r = 1;
		(*h)++;
		if (*h >= sides) {
			*h = 0;
			(*c)++;
			if (*c >= cylinders) *c = 0;
		}
	}
}

static void yx_fdc_finish_command(YXFDC* fdc)
{
	fdc->phase = YX_FDC_PHASE_COMMAND;
	fdc->active_cmd = YX_FDC_CMD_NONE;
	fdc->write_length = 0;
	fdc->read_length = 0;
	fdc->write_index = 0;
	fdc->result_index = 0;
	fdc->result_count = 0;
	fdc->result_data_count = 0;
	fdc->data_ptr = 0;
	fdc->data_remaining = 0;
	fdc->data_mode = YX_FDC_MODE_NONE;
	fdc->main_status = FDC_MS_RQM;
}

static void yx_fdc_clear_command(YXFDC* fdc)
{
	yx_fdc_finish_command(fdc);
	memset(fdc->commands, 0, sizeof(fdc->commands));
	memset(fdc->results, 0, sizeof(fdc->results));
}

static void yx_fdc_end_command(YXFDC* fdc, int raise_irq, int count,
		unsigned char r0, unsigned char r1, unsigned char r2, unsigned char r3,
		unsigned char r4, unsigned char r5, unsigned char r6)
{
	if (raise_irq) fdc->sra |= YX_FDC_SRA_IRQ;
	if (count <= 0) {
		yx_fdc_finish_command(fdc);
		return;
	}
	fdc->results[0] = r0;
	fdc->results[1] = r1;
	fdc->results[2] = r2;
	fdc->results[3] = r3;
	fdc->results[4] = r4;
	fdc->results[5] = r5;
	fdc->results[6] = r6;
	YX_FDC_TRACE("YX FDC result f=%u pc=%04X cmd=%02X count=%d st=%02X/%02X/%02X C=%02X H=%02X R=%02X N=%02X",
			nes_frame_cnt, YX_CPU_PC(), fdc->active_cmd & 0xFF, count,
			r0, r1, r2, r3, r4, r5, r6);
	fdc->result_count = count;
	fdc->result_index = 0;
	fdc->result_data_count = count;
	fdc->phase = YX_FDC_PHASE_RESULT;
	fdc->main_status = FDC_MS_RQM | FDC_MS_DATA_IN;
}

static int yx_fdc_drive_ready(YXFDC* fdc)
{
	yx_fdc_set_geometry(fdc);
	return fdc->drive_inserted;
}

static void yx_fdc_finish_sector_result(YXFDC* fdc)
{
	int c = fdc->cylinder;
	int h = fdc->head;
	int r = fdc->record;
	int n = fdc->number;
	yx_fdc_advance_chrn(fdc, &c, &h, &r);
	YX_FDC_TRACE("YX FDC sector done f=%u pc=%04X cmd=%02X C=%d H=%d R=%d N=%d nextC=%d nextH=%d nextR=%d",
			nes_frame_cnt, YX_CPU_PC(), fdc->active_cmd & 0xFF,
			fdc->cylinder, fdc->head, fdc->record, n, c, h, r);
	fdc->cylinder = c;
	fdc->head = h;
	fdc->record = r;
	fdc->number = n;
	fdc->drive_cylinder = c;
	/* Match the YuXing/fanoble BIOS-compatible READ DATA result layout. */
	yx_fdc_end_command(fdc, 1, 7, 0, 0, (unsigned char)c,
			(unsigned char)h, (unsigned char)r, (unsigned char)n,
			(unsigned char)r);
}

static int yx_fdc_next_sector(YXFDC* fdc)
{
	int lba;
	if (!fdc->data_ptr) {
		fdc->cylinder = fdc->commands[2];
		fdc->head = fdc->commands[3];
		fdc->record = fdc->commands[4];
		fdc->number = fdc->commands[5];
		fdc->sector_size = 128 << fdc->number;
		if (fdc->sector_size > 8192) fdc->sector_size = 8192;
	}

	if (!yx_fdc_drive_ready(fdc)
			|| fdc->cylinder >= fdc->drive_cylinders
			|| fdc->head >= fdc->drive_sides
			|| fdc->record < 1
			|| fdc->record > fdc->drive_sectors
			|| fdc->sector_size != 512) {
		fdc->st0 |= FDC_S0_IC0;
		fdc->st1 |= FDC_S1_MA | FDC_S1_ND;
		yx_fdc_end_command(fdc, 1, 7, fdc->st0, fdc->st1, fdc->st2,
				(unsigned char)fdc->cylinder, (unsigned char)fdc->head,
				(unsigned char)fdc->record, fdc->commands[5]);
		return 0;
	}

	lba = yx_fdc_lba(fdc, fdc->cylinder, fdc->head, fdc->record);
	if (lba < 0 || lba * fdc->sector_size + fdc->sector_size > theFDC.nDiskSize) {
		fdc->st0 |= FDC_S0_IC0;
		fdc->st1 |= FDC_S1_MA | FDC_S1_ND;
		yx_fdc_end_command(fdc, 1, 7, fdc->st0, fdc->st1, fdc->st2,
				(unsigned char)fdc->cylinder, (unsigned char)fdc->head,
				(unsigned char)fdc->record, fdc->commands[5]);
		return 0;
	}
	fdc->data_ptr = theFDC.pDiskImage + lba * fdc->sector_size;
	fdc->data_remaining = fdc->sector_size;
	YX_FDC_TRACE("YX FDC sector f=%u pc=%04X C=%d H=%d R=%d N=%d LBA=%d",
			nes_frame_cnt, YX_CPU_PC(), fdc->cylinder, fdc->head, fdc->record, fdc->number, lba);
	return 1;
}

static void yx_fdc_queue_result(YXFDC* fdc)
{
	if ((fdc->main_status & FDC_MS_RQM) || fdc->phase != YX_FDC_PHASE_RESULT) return;
	if (fdc->result_index >= fdc->result_count) {
		yx_fdc_finish_command(fdc);
		return;
	}
	fdc->latch = fdc->results[fdc->result_index++];
	fdc->main_status = FDC_MS_RQM | FDC_MS_DATA_IN;
}

static void yx_fdc_queue_read_byte(YXFDC* fdc)
{
	if ((fdc->main_status & FDC_MS_RQM) || fdc->phase != YX_FDC_PHASE_READ) return;
	if (fdc->data_ptr && fdc->data_remaining <= 0) {
		yx_fdc_finish_sector_result(fdc);
		return;
	}
	if (fdc->data_remaining <= 0 && !yx_fdc_next_sector(fdc)) return;
	fdc->latch = fdc->data_ptr ? *fdc->data_ptr++ : 0;
	fdc->data_remaining--;
	fdc->main_status = FDC_MS_RQM | FDC_MS_DATA_IN;
	fdc->sra |= YX_FDC_SRA_IRQ;
}

static void yx_fdc_queue_write_request(YXFDC* fdc)
{
	int wrote = 0;
	if ((fdc->main_status & FDC_MS_RQM) || fdc->phase != YX_FDC_PHASE_WRITE) return;
	if (fdc->data_ptr && fdc->data_remaining > 0) {
		*fdc->data_ptr++ = fdc->latch;
		fdc->data_remaining--;
		theFDC.bDirty = 1;
		wrote = 1;
	}
	if (wrote && fdc->data_remaining <= 0) {
		yx_fdc_finish_sector_result(fdc);
		return;
	}
	if (fdc->data_remaining <= 0 && !yx_fdc_next_sector(fdc)) return;
	fdc->main_status = FDC_MS_BUSYRW | FDC_MS_EXECUTION | FDC_MS_RQM;
	fdc->sra |= YX_FDC_SRA_IRQ;
}

static void yx_fdc_queue_format_request(YXFDC* fdc)
{
	if ((fdc->main_status & FDC_MS_RQM) || fdc->phase != YX_FDC_PHASE_FORMAT) return;
	if (fdc->data_remaining > 0 && fdc->format_index > 0) {
		fdc->format_bytes[(fdc->format_index - 1) & 3] = fdc->latch;
		if ((fdc->format_index & 3) == 0) {
			int lba = yx_fdc_lba(fdc, fdc->format_bytes[0],
					fdc->format_bytes[1], fdc->format_bytes[2]);
			if (theFDC.pDiskImage && lba >= 0
					&& lba * 512 + 512 <= theFDC.nDiskSize) {
				memset(theFDC.pDiskImage + lba * 512, fdc->commands[5], 512);
				theFDC.bDirty = 1;
			}
		}
		fdc->data_remaining--;
	}
	if (fdc->data_remaining <= 0) {
		yx_fdc_end_command(fdc, 1, 7, 0, FDC_S1_EN, 0,
				fdc->commands[1], fdc->commands[2], 1, fdc->commands[4]);
		return;
	}
	fdc->format_index++;
	fdc->main_status = FDC_MS_BUSYRW | FDC_MS_EXECUTION | FDC_MS_RQM;
	fdc->sra |= YX_FDC_SRA_IRQ;
}

static void yx_fdc_execute_command(YXFDC* fdc)
{
	unsigned char cmd = fdc->commands[0] & FDC_CC_MASK;
	memset(fdc->results, 0, sizeof(fdc->results));
	fdc->result_index = 0;
	fdc->result_count = 0;
	fdc->data_ptr = 0;
	fdc->data_remaining = 0;
	if (cmd != FDC_CC_SENSE_INTERRUPT_STATUS) {
		fdc->st0 = fdc->commands[1] & 7;
		fdc->st1 = 0;
		fdc->st2 = 0;
	}
	YX_FDC_TRACE("YX FDC exec f=%u pc=%04X cmd=%02X bytes=%02X %02X %02X %02X %02X %02X %02X %02X %02X",
			nes_frame_cnt, YX_CPU_PC(), cmd,
			fdc->commands[0], fdc->commands[1], fdc->commands[2],
			fdc->commands[3], fdc->commands[4], fdc->commands[5],
			fdc->commands[6], fdc->commands[7], fdc->commands[8]);

	switch (cmd) {
		case FDC_CC_SPECIFY:
			fdc->use_dma = !(fdc->commands[2] & 1);
			yx_fdc_finish_command(fdc);
			break;
		case FDC_CC_SENSE_DRIVE_STATUS:
			yx_fdc_end_command(fdc, 0, 1, 0, 0, 0, 0, 0, 0, 0);
			break;
		case FDC_CC_WRITE_DATA:
			fdc->phase = YX_FDC_PHASE_WRITE;
			fdc->data_mode = YX_FDC_MODE_WRITE;
			fdc->main_status = FDC_MS_BUSYRW;
			yx_fdc_queue_write_request(fdc);
			break;
		case FDC_CC_READ_DATA:
			fdc->phase = YX_FDC_PHASE_READ;
			fdc->data_mode = YX_FDC_MODE_READ;
			if (yx_fdc_next_sector(fdc)) {
				fdc->main_status = FDC_MS_RQM | FDC_MS_DATA_IN;
			}
			break;
		case FDC_CC_RECALIBRATE:
			fdc->cylinder = 0;
			fdc->drive_cylinder = 0;
			fdc->st0 = FDC_S0_SE;
			yx_fdc_end_command(fdc, 1, 0, 0, 0, 0, 0, 0, 0, 0);
			break;
		case FDC_CC_SENSE_INTERRUPT_STATUS:
			fdc->sra &= (unsigned char)~YX_FDC_SRA_IRQ;
			yx_fdc_end_command(fdc, 0, 2, FDC_S0_SE, 0, 0, 0, 0, 0, 0);
			break;
		case FDC_CC_READ_ID:
			yx_fdc_end_command(fdc, 1, 7, 0, 0, 0, 0, 0, 0, 0);
			break;
		case FDC_CC_FORMAT_TRACK:
			fdc->phase = YX_FDC_PHASE_FORMAT;
			fdc->data_mode = YX_FDC_MODE_FORMAT;
			fdc->data_remaining = fdc->commands[3] * 4;
			fdc->format_index = 0;
			fdc->main_status = FDC_MS_BUSYRW;
			yx_fdc_queue_format_request(fdc);
			break;
		case FDC_CC_SEEK:
			fdc->head = (fdc->commands[1] >> 2) & 1;
			fdc->cylinder = fdc->commands[2];
			fdc->drive_cylinder = fdc->commands[2];
			fdc->st0 = FDC_S0_SE;
			yx_fdc_end_command(fdc, 1, 0, 0, 0, 0, 0, 0, 0, 0);
			break;
		case 0x13:
			fdc->config = fdc->commands[2];
			yx_fdc_finish_command(fdc);
			break;
		default:
			fdc->st0 |= FDC_S0_IC1;
			yx_fdc_end_command(fdc, 0, 1, fdc->st0, 0, 0, 0, 0, 0, 0);
			break;
	}
}

static void yx_fdc_run(YXFDC* fdc)
{
	switch (fdc->phase) {
		case YX_FDC_PHASE_COMMAND:
			if (fdc->main_status & FDC_MS_RQM) return;
			if (fdc->write_index == 0) {
				fdc->write_length = yx_fdc_cmd_length(fdc->latch);
				fdc->active_cmd = fdc->latch & FDC_CC_MASK;
				memset(fdc->commands, 0, sizeof(fdc->commands));
			}
			fdc->commands[fdc->write_index++] = fdc->latch;
			if (fdc->write_index >= fdc->write_length) {
				yx_fdc_execute_command(fdc);
			} else {
				fdc->main_status |= FDC_MS_RQM;
			}
			break;
		case YX_FDC_PHASE_RESULT:
			yx_fdc_queue_result(fdc);
			break;
		case YX_FDC_PHASE_READ:
			yx_fdc_queue_read_byte(fdc);
			break;
		case YX_FDC_PHASE_WRITE:
			yx_fdc_queue_write_request(fdc);
			break;
		case YX_FDC_PHASE_FORMAT:
			yx_fdc_queue_format_request(fdc);
			break;
		default:
			break;
	}
}

static unsigned char yx_fdc_read_status(YXFDC* fdc)
{
	int trace_status;
	yx_fdc_run(fdc);
	if (++fdc->status_poll_count > 20) {
		fdc->main_status = FDC_MS_RQM;
	}
	if (fdc->status_poll_count > 40) {
		YX_BOOT_TRACE("YX boot FDC poll timeout f=%u pc=%04X phase=%d cmd=%02X",
				nes_frame_cnt, YX_CPU_PC(), fdc->phase, fdc->active_cmd & 0xFF);
		yx_fdc_clear_command(fdc);
		fdc->status_poll_count = 0;
	}
	trace_status = fdc->phase != YX_FDC_PHASE_READ
			|| fdc->data_remaining >= fdc->sector_size - 8
			|| fdc->data_remaining < 8
			|| fdc->status_poll_count > 1;
	if (trace_status) {
		YX_BOOT_TRACE("YX boot FDC R4304 f=%u pc=%04X st=%02X phase=%d cmd=%02X poll=%d",
				nes_frame_cnt, YX_CPU_PC(), fdc->main_status, fdc->phase,
				fdc->active_cmd & 0xFF, fdc->status_poll_count);
	}
	return fdc->main_status;
}

static unsigned char yx_fdc_read_data(YXFDC* fdc)
{
	unsigned char data = 0x00;
	int trace_byte;
	fdc->status_poll_count = 0;
	if (fdc->phase == YX_FDC_PHASE_READ && (fdc->active_cmd & FDC_CC_MASK) == FDC_CC_READ_DATA) {
		if (fdc->data_remaining <= 0 && !fdc->data_ptr && !yx_fdc_next_sector(fdc)) {
			return 0;
		}
		if (fdc->data_remaining > 0 && fdc->data_ptr) {
			data = *fdc->data_ptr++;
			fdc->data_remaining--;
			if (fdc->data_remaining <= 0) {
				yx_fdc_finish_sector_result(fdc);
			} else {
				fdc->main_status = FDC_MS_RQM | FDC_MS_DATA_IN;
			}
		}
		trace_byte = fdc->phase != YX_FDC_PHASE_READ
				|| fdc->data_remaining >= fdc->sector_size - 8
				|| fdc->data_remaining < 8;
		if (trace_byte) {
			YX_BOOT_TRACE("YX boot FDC R4305 f=%u pc=%04X data=%02X phase=%d cmd=%02X left=%d ri=%d/%d",
					nes_frame_cnt, YX_CPU_PC(), data, fdc->phase, fdc->active_cmd & 0xFF,
					fdc->data_remaining, fdc->result_index, fdc->result_count);
		}
		return data;
	}
	if (fdc->phase == YX_FDC_PHASE_RESULT && fdc->result_index < fdc->result_count) {
		data = fdc->results[fdc->result_index++];
		if (fdc->result_index >= fdc->result_count) {
			yx_fdc_finish_command(fdc);
		} else {
			fdc->main_status = FDC_MS_RQM | FDC_MS_DATA_IN;
		}
		YX_BOOT_TRACE("YX boot FDC R4305 f=%u pc=%04X data=%02X phase=%d cmd=%02X left=%d ri=%d/%d",
				nes_frame_cnt, YX_CPU_PC(), data, fdc->phase, fdc->active_cmd & 0xFF,
				fdc->data_remaining, fdc->result_index, fdc->result_count);
		return data;
	}
	yx_fdc_run(fdc);
	if ((fdc->main_status & FDC_MS_RQM)
			&& (fdc->main_status & FDC_MS_DATA_IN)
			&& (fdc->phase == YX_FDC_PHASE_READ || fdc->phase == YX_FDC_PHASE_RESULT)) {
		data = fdc->latch;
		fdc->main_status &= (unsigned char)~FDC_MS_RQM;
		fdc->sra &= (unsigned char)~YX_FDC_SRA_IRQ;
		yx_fdc_run(fdc);
	}
	trace_byte = fdc->phase != YX_FDC_PHASE_READ
			|| fdc->data_remaining >= fdc->sector_size - 8
			|| fdc->data_remaining < 8;
	if (trace_byte) {
		YX_BOOT_TRACE("YX boot FDC R4305 f=%u pc=%04X data=%02X phase=%d cmd=%02X left=%d ri=%d/%d",
				nes_frame_cnt, YX_CPU_PC(), data, fdc->phase, fdc->active_cmd & 0xFF,
				fdc->data_remaining, fdc->result_index, fdc->result_count);
	}
	return data;
}

static void yx_fdc_write_control(YXFDC* fdc, unsigned char data)
{
	YX_FDC_TRACE("YX FDC ctrl f=%u pc=%04X data=%02X", nes_frame_cnt, YX_CPU_PC(), data);
	fdc->status_poll_count = 0;
	if (data & 0x80) {
		yx_fdc_clear_command(fdc);
		fdc->main_status = FDC_MS_RQM;
		fdc->sra = 0;
	}
	fdc->dor = data;
	fdc->drive_running = (data & YX_FDC_DOR_MOTOR_A) ? 1 : 0;
	yx_fdc_set_geometry(fdc);
}

static void yx_fdc_write_rate(YXFDC* fdc, unsigned char data)
{
	static const int rates[4] = {500, 300, 250, 1000};
	fdc->data_rate = rates[data & 3];
	YX_BOOT_TRACE("YX boot FDC W4200 f=%u pc=%04X data=%02X rate=%d",
			nes_frame_cnt, YX_CPU_PC(), data, fdc->data_rate);
}

static void yx_fdc_write_data(YXFDC* fdc, unsigned char data)
{
	fdc->status_poll_count = 0;
	YX_BOOT_TRACE("YX boot FDC W4205 f=%u pc=%04X data=%02X phase=%d cmd=%02X wi=%d/%d",
			nes_frame_cnt, YX_CPU_PC(), data, fdc->phase, fdc->active_cmd & 0xFF,
			fdc->write_index, fdc->write_length);
	if (fdc->phase == YX_FDC_PHASE_READ || fdc->phase == YX_FDC_PHASE_RESULT) {
		return;
	}
	fdc->latch = data;
	fdc->sra &= (unsigned char)~YX_FDC_SRA_IRQ;
	if (fdc->phase == YX_FDC_PHASE_WRITE) {
		fdc->main_status &= (unsigned char)~FDC_MS_RQM;
		yx_fdc_queue_write_request(fdc);
		return;
	}
	if (fdc->phase == YX_FDC_PHASE_FORMAT) {
		fdc->main_status &= (unsigned char)~FDC_MS_RQM;
		yx_fdc_queue_format_request(fdc);
		return;
	}
	if (fdc->active_cmd != YX_FDC_CMD_NONE
			&& fdc->phase == YX_FDC_PHASE_COMMAND
			&& fdc->write_index < fdc->write_length) {
		fdc->commands[fdc->write_index++] = data;
	} else {
		memset(fdc->commands, 0, sizeof(fdc->commands));
		fdc->active_cmd = data & FDC_CC_MASK;
		fdc->write_length = yx_fdc_cmd_length(data);
		fdc->write_index = 0;
		fdc->result_index = 0;
		fdc->result_count = 0;
		fdc->data_remaining = 0;
		fdc->data_ptr = 0;
		fdc->phase = YX_FDC_PHASE_COMMAND;
		fdc->commands[fdc->write_index++] = data;
		if (!yx_fdc_cmd_known(data)) {
			fdc->fdc_status = FDC_S0_IC1;
			yx_fdc_finish_command(fdc);
			return;
		}
	}
	if (fdc->write_index >= fdc->write_length) {
		yx_fdc_execute_command(fdc);
	} else {
		fdc->main_status = FDC_MS_RQM;
	}
}

static void yx_mouse_reset(YXMouse* mouse)
{
	memset(mouse, 0, sizeof(*mouse));
	mouse->read_times = 0xFF;
}

static int yx_mouse_take_axis(signed short* axis)
{
	int raw = *axis;
	*axis = 0;
	if (raw > 255) raw = 255;
	if (raw < -255) raw = -255;
	return raw;
}

static void yx_mouse_begin_frame(YXMouse* mouse, int vcd_mode)
{
	mouse->read_times = 0;
	if (vcd_mode) {
		mouse->vcd_x = yx_mouse_take_axis(&mouse_delta_x);
		mouse->vcd_y = yx_mouse_take_axis(&mouse_delta_y);
		mouse->vcd_buttons = mouse_key;
		if (mouse->vcd_x || mouse->vcd_y || mouse->last_buttons != mouse->vcd_buttons) {
			YX_MOUSE_TRACE("YX VCD mouse sync f=%u pc=%04X buttons=%02X raw=%d,%d",
					nes_frame_cnt, YX_CPU_PC(),
					mouse->vcd_buttons, mouse->vcd_x, mouse->vcd_y);
		}
	}
}

static int yx_mouse_has_input(YXMouse* mouse)
{
	return mouse_key || mouse_delta_x || mouse_delta_y
			|| (mouse && mouse->last_buttons != mouse_key);
}

static void yx_mouse_load_packet(YXMouse* mouse)
{
	int raw_x = yx_mouse_take_axis(&mouse_delta_x);
	int raw_y = yx_mouse_take_axis(&mouse_delta_y);
	int dx = -raw_x - 1;
	int dy = -raw_y - 1;
	unsigned char ux = (unsigned char)dx;
	unsigned char uy = (unsigned char)dy;
	unsigned char buttons = mouse_key;
	mouse->last_buttons = buttons;

	mouse->mouse_data = (unsigned int)(
			((buttons & 1 ? 0 : 1) << 29)
			| ((buttons & 2 ? 0 : 1) << 28)
			| (((unsigned int)uy & 0xC0) << 18)
			| (((unsigned int)ux & 0xC0) << 20)
			| (((unsigned int)uy & 0x7F) << 16)
			| (((unsigned int)ux & 0x7F) << 8));
	mouse->mouse_data <<= 1;
	mouse->cur_bit = 0;
	mouse->read_trace_budget = 12;
	YX_MOUSE_TRACE("YX mouse packet f=%u pc=%04X buttons=%02X raw=%d,%d dx=%d dy=%d data=%08X",
			nes_frame_cnt, YX_CPU_PC(),
			buttons, raw_x, raw_y, dx, dy, mouse->mouse_data);
#ifdef BBK_ANDROID
	bbk_android_note_mouse_requested();
#endif
}

static int yx_mouse_write(YXMouse* mouse, unsigned char data)
{
	mouse->use_mouse = 0;
	if (data != 0xFE && data != 0xFF && data != 0x00 && data != 0x01) {
		return 0;
	}
	mouse->init = (unsigned short)((mouse->init << 8) | data);
	if (mouse->init != 0xFEFF && mouse->init != 0x0001) {
		return 0;
	}
	int has_input = yx_mouse_has_input(mouse);
	YX_MOUSE_TRACE("YX mouse request f=%u pc=%04X data=%02X init=%04X input=%d capture=%d read_times=%u",
			nes_frame_cnt, YX_CPU_PC(), data, mouse->init, has_input,
			mouse->capture_enabled, mouse->read_times);
#ifdef BBK_ANDROID
	bbk_android_note_mouse_requested();
#endif
	if (!mouse->capture_enabled) {
		if (!has_input) return 0;
		mouse->capture_enabled = 1;
		YX_MOUSE_TRACE("YX mouse capture f=%u pc=%04X buttons=%02X delta=%d,%d",
				nes_frame_cnt, YX_CPU_PC(), mouse_key, mouse_delta_x, mouse_delta_y);
	}
	mouse->use_mouse = 1;
	if (mouse->read_times == 0) {
		mouse->read_times++;
		yx_mouse_load_packet(mouse);
	}
	YX_MOUSE_TRACE("YX mouse write f=%u pc=%04X data=%02X init=%04X input=%d capture=%d read_times=%u",
			nes_frame_cnt, YX_CPU_PC(), data, mouse->init, has_input,
			mouse->capture_enabled, mouse->read_times);
	return 1;
}

static void yx_mouse_trace_read(YXMouse* mouse, unsigned char data)
{
#if defined(BBK_ANDROID) && !defined(NDEBUG)
	if (mouse->read_trace_budget > 0) {
		mouse->read_trace_budget--;
		YX_MOUSE_TRACE("YX mouse read f=%u pc=%04X rt=%u bit=%u data=%02X",
				nes_frame_cnt, YX_CPU_PC(), mouse->read_times, mouse->cur_bit, data);
	}
#else
	(void)mouse;
	(void)data;
#endif
}

static void yx_mouse_vcd_add_bit(YXMouse* mouse, int bit)
{
	if (mouse->vcd_bit_count >= (int)(sizeof(mouse->vcd_bits) / sizeof(mouse->vcd_bits[0]))) return;
	mouse->vcd_bits[mouse->vcd_bit_count++] = bit ? 1 : 0;
}

static void yx_mouse_vcd_add_byte(YXMouse* mouse, unsigned char data)
{
	yx_mouse_vcd_add_bit(mouse, 0);
	for (int i = 0; i < 7; ++i) {
		yx_mouse_vcd_add_bit(mouse, data & 0x40);
		data <<= 1;
	}
	yx_mouse_vcd_add_bit(mouse, 1);
}

static void yx_mouse_vcd_load_packet(YXMouse* mouse)
{
	int raw_x = mouse->vcd_x;
	int raw_y = mouse->vcd_y;
	unsigned char x = (unsigned char)raw_x;
	unsigned char y = (unsigned char)raw_y;
	unsigned char buttons = mouse->vcd_buttons;
	unsigned char header = (unsigned char)(
			(buttons & 1 ? 0x60 : 0x40)
			| (buttons & 2 ? 0x50 : 0x40)
			| ((x >> 4) & 0x0C)
			| ((y >> 6) & 0x03));
	mouse->last_buttons = buttons;
	mouse->vcd_bit_count = 0;
	mouse->vcd_bit_pos = 0;
	yx_mouse_vcd_add_byte(mouse, header);
	yx_mouse_vcd_add_byte(mouse, y & 0x3F);
	yx_mouse_vcd_add_byte(mouse, x & 0x3F);
	mouse->read_trace_budget = 12;
	YX_MOUSE_TRACE("YX VCD mouse packet f=%u pc=%04X buttons=%02X raw=%d,%d header=%02X",
			nes_frame_cnt, YX_CPU_PC(), buttons, raw_x, raw_y, header);
#ifdef BBK_ANDROID
	bbk_android_note_mouse_requested();
#endif
}

static int yx_mouse_vcd_write(YXMouse* mouse, unsigned char data)
{
	if (data == 0xFE || data == 0xFF) data &= 1;
	if (!(data & 4) && !mouse->vcd_mouse_clock && (data & 1)) {
		if (mouse->vcd_bit_pos >= mouse->vcd_bit_count) {
			yx_mouse_vcd_load_packet(mouse);
		} else {
			mouse->vcd_bit_pos++;
		}
		mouse->vcd_mouse_clock = !!(data & 1);
		return 1;
	}
	mouse->vcd_mouse_clock = !!(data & 1);
	return 0;
}

static int yx_mouse_vcd_read(YXMouse* mouse, unsigned char* data)
{
	if (!mouse->vcd_mouse_clock || mouse->vcd_bit_pos >= mouse->vcd_bit_count) return 0;
	*data = mouse->vcd_bits[mouse->vcd_bit_pos] ? 0x00 : 0x08;
	yx_mouse_trace_read(mouse, *data);
	return 1;
}

static int yx_mouse_read(YXMouse* mouse, unsigned char* data)
{
	if (!mouse->use_mouse) return 0;
	if (mouse->read_times == 1) {
		*data = 0xFF;
		mouse->read_times++;
		mouse->cur_bit = 0;
		yx_mouse_trace_read(mouse, *data);
		return 1;
	}
	if (mouse->cur_bit == 7) {
		mouse->cur_bit++;
		*data = 0;
		yx_mouse_trace_read(mouse, *data);
		return 1;
	}
	if (mouse->cur_bit == 8) {
		mouse->cur_bit = 0;
		*data = 0xFF;
		mouse->mouse_data <<= 1;
		yx_mouse_trace_read(mouse, *data);
		return 1;
	}
	if (mouse->read_times++ <= 26) {
		mouse->cur_bit++;
		*data = (mouse->mouse_data & 0x80000000) ? 0xFF : 0;
		mouse->mouse_data <<= 1;
		yx_mouse_trace_read(mouse, *data);
		return 1;
	}
	*data = 8;
	yx_mouse_trace_read(mouse, *data);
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
		yx_set_ram8(thiz, 3, (unsigned char)(thiz->reg[2] & 3));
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
	YX_TRACE_RESET();
	thiz->bios = romfile + 16;
	thiz->bios_size = RomHeader->num_16k_rom_banks * 0x4000;
	yx_configure_memory_type(thiz);
	YX_STATE_TRACE("YX boot mapper reset f=%u pc=%04X crc=%08X yx_type=%d pram=%02X cram=%02X media=%s",
			nes_frame_cnt, YX_CPU_PC(), NESrom_crc32, thiz->yx_type,
			thiz->pram_mask, thiz->cram_mask, g_ergo_sys_cfg.str);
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
	thiz->vcd_mode = 0;
	thiz->reg5002 = 0x02;
	thiz->bin_mode = 0;
	yx_cd_reset(&thiz->cd);
	yx_mouse_reset(&thiz->mouse);
	yx_fdc_reset(&thiz->fdc);
	FdcHardReset(&theFDC);
	yx_exe_monitor_reset(thiz);
	if (yx_setup_bin_mode(thiz)) return;
	if (yx_is_vcd_bios(thiz)) {
		thiz->vcd_mode = 1;
		thiz->reg5002 = 0x00;
	}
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
	if (yx_vcd_media_loaded(thiz) && addr == 0x4207 && !thiz->cd.read_complete
			&& yx_cd_read(&thiz->cd, addr, &data)) {
		yx_note_disk_access(thiz);
		return data;
	}
	if (yx_vcd_media_loaded(thiz) && addr != 0x4207
			&& yx_cd_read(&thiz->cd, addr, &data)) return data;
	if (yx_keyboard_read(thiz, addr, &data)) return data;
	switch (addr) {
		case 0x4304:
			yx_note_disk_access(thiz);
			return yx_fdc_read_status(&thiz->fdc);
		case 0x4305:
			yx_note_disk_access(thiz);
			return yx_fdc_read_data(&thiz->fdc);
		case 0x4701:
			return (yx_lpc_atomic_load_int(&yx_lpc_count) < YX_LPC_SEGMENT_COUNT) ? 0x00 : 0x80;
		case 0x5002:
			data = thiz->vcd_mode ? thiz->reg5002 : 0xFF;
			YX_STATE_TRACE("YX boot state R5002 f=%u pc=%04X data=%02X vcd=%d cd=%d yx_type=%d",
					nes_frame_cnt, YX_CPU_PC(), data, thiz->vcd_mode,
					thiz->cd_loaded, thiz->yx_type);
			return data;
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
	if (yx_vcd_media_loaded(thiz) && yx_cd_write(&thiz->cd, addr, data)) return;
	if (yx_keyboard_write(thiz, addr, data)) return;
	switch (addr) {
		case 0x4200:
			yx_note_disk_access(thiz);
			yx_fdc_write_rate(&thiz->fdc, data);
			return;
		case 0x4201:
			yx_note_disk_access(thiz);
			yx_fdc_write_control(&thiz->fdc, data);
			return;
		case 0x4205:
			yx_note_disk_access(thiz);
			yx_fdc_write_data(&thiz->fdc, data);
			return;
		case 0x4700:
			yx_lpc_write_port(data);
			return;
		case 0x4800:
			thiz->reg[1] = data;
			thiz->cmd4800_6 = data & 0x20;
			thiz->cmd4800_7 = data & 0x40;
			thiz->cmd4800_8 = data & 0x80;
			YX_STATE_TRACE("YX boot state W4800 f=%u pc=%04X data=%02X",
					nes_frame_cnt, YX_CPU_PC(), data);
			yx_set_bank_cpu(thiz);
			return;
		case 0x5500:
			thiz->reg[2] = data;
			thiz->cmd5500_3 = data & 0x04;
			thiz->cmd5500_8 = data & 0x80;
			YX_STATE_TRACE("YX boot state W5500 f=%u pc=%04X data=%02X",
					nes_frame_cnt, YX_CPU_PC(), data);
			yx_set_bank_cpu(thiz);
			return;
		case 0x5501:
			thiz->reg[3] = data;
			thiz->cmd5501_8 = data & 0x80;
			YX_STATE_TRACE("YX boot state W5501 f=%u pc=%04X data=%02X",
					nes_frame_cnt, YX_CPU_PC(), data);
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
		yx_exe_monitor_write(thiz, addr, data);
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
	if (thiz->bin_mode) {
		YX_BIN_TRACE("YX BIN write f=%u pc=%04X addr=%04X data=%02X page=%d type=%d reg4800=%02X reg5500=%02X bank=%02X mmc3=%d",
				nes_frame_cnt, YX_CPU_PC(), addr, data, page,
				(page >= 0 && page < 8) ? thiz->cpu_type[page] : -1,
				thiz->reg[1], thiz->reg[2], thiz->reg[5], thiz->mmc3_mode);
	}
	if (thiz->mmc3_mode && yx_mmc3_write(thiz, addr, data)) return;
	if (thiz->cmd5500_3) {
		if (thiz->yx_type == 1) {
			thiz->reg[5] = data & 0x07;
			yx_set_bank_cpu(thiz);
			return;
		} else if (thiz->cmd4800_6) {
			thiz->reg[5] = data & thiz->pram_mask;
			yx_set_bank_cpu(thiz);
			return;
		}
	}
	if (page >= 0 && page < 8 && thiz->cpu_page[page] && thiz->cpu_type[page] == YX_BANK_RAM) {
		thiz->cpu_page[page][addr & 0x1FFF] = data;
		if (page == 3) yx_exe_monitor_write(thiz, addr, data);
	}
	if (thiz->bin_mode && !thiz->mmc3_mode) {
		yx_set_bank_cpu(thiz);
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

void MAP169_VSync(void)
{
	Mapper169* thiz = yx_ctx();
	if (!thiz) return;
	yx_mouse_begin_frame(&thiz->mouse, thiz->vcd_mode);
}

void MAP169_PPUHook(uint16 addr)
{
	MAP169_PPULatch(addr);
}

void MAP169_Clock(int cycles)
{
	cycles = cycles;
}

int MAP169_Read401x(uint16 addr, uint8* data)
{
	Mapper169* thiz = yx_ctx();
	if (!thiz || !data) return 0;
	if (yx_vcd_media_loaded(thiz)) {
		unsigned char cd_data = 0;
		unsigned char mouse_data = 0;
		int cd_used = yx_cd_read(&thiz->cd, addr, &cd_data);
		int mouse_used = yx_mouse_vcd_read(&thiz->mouse, &mouse_data);
		if (cd_used || mouse_used) {
			*data = (unsigned char)((cd_used ? cd_data : 0) | (mouse_used ? mouse_data : 0));
			return 1;
		}
	}
	if (yx_mouse_read(&thiz->mouse, data)) return 1;
	return 0;
}

int MAP169_Write401x(uint16 addr, uint8 data)
{
	Mapper169* thiz = yx_ctx();
	if (!thiz || (addr != 0x4016 && addr != 0x4017)) return 0;
	if (yx_vcd_media_loaded(thiz)) {
		int cd_used = yx_cd_write(&thiz->cd, addr, data);
		if (addr == 0x4016) yx_mouse_vcd_write(&thiz->mouse, data);
		return cd_used;
	}
	yx_mouse_write(&thiz->mouse, data);
	return 0;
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
	if (index == MGI_KBD_LED) {
		return thiz->kbd_led;
	}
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
	YX_TRACE_RESET();
	YX_STATE_TRACE("YX boot mapper new f=%u pc=%04X media=%s floppy=%d bin=%d",
			nes_frame_cnt, YX_CPU_PC(), g_ergo_sys_cfg.str, is_floppy, is_bin);
	FdcInit(&theFDC);
	if (is_floppy) {
		yx_load_floppy_image(&theFDC, g_ergo_sys_cfg.str);
	} else if (is_bin) {
		if (!yx_cd_load(&thiz->cd, g_ergo_sys_cfg.str)) {
			FdcDone(&theFDC);
			myfree(0, thiz);
			return 0;
		}
		thiz->is_vcd = 1;
		thiz->cd_loaded = 1;
	}
	return thiz;
}

void MAP169_Delete(void)
{
	Mapper169* thiz = yx_ctx();
	yx_lpc_stop();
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
	NES_Mapper->VSync    = MAP169_VSync;
	NES_Mapper->Clock    = 0;
	NES_Mapper->Delete   = MAP169_Delete;
	NES_Mapper->Get      = MAP169_Get;
	NES_Mapper->Set      = MAP169_Set;
}
