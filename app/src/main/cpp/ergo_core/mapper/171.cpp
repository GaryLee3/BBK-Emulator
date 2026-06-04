#include <string.h>
#include <stdio.h>
#include <stdarg.h>
#include "nes_main.h"
#include "nes_mapper.h"
#ifndef WIN32
#include "sys_uart.h"
#include "sys_cfg.h"
#endif

#include "../vnes/ppu_vnes.h"
#include "../vnes/cpu_vnes.h"

#include "nes_fdc.h"
#include "LPC_D6_SYNTH.H"

#if defined(BBK_ANDROID) && !defined(NDEBUG)
extern void bbk_android_debug_log_write(const char* text);
#endif

#define LPC_ENABLE
//int dbg_dump_cpu_memory = 0;

#define INNO_CS_NONE		0
#define INNO_CS_ROM			1
#define INNO_CS_DRAM		2
#define INNO_CS_HOLTEK		3

//#define BANKTYPE_CRAM		0
#define BANKTYPE_ROM		0
#define BANKTYPE_RAM		0

#define EVRAM thiz->VRAM
#define EDRAM thiz->DRAM

typedef struct {
	unsigned char VRAM[ 32 * 1024];
	unsigned char DRAM[512 * 1024]; // 8K / Page
} MapperBBK;

#ifndef WIN32
// in main.c
extern ergo_sys_cfg_t g_ergo_sys_cfg;
#endif

extern unsigned char* romfile;
extern void* MapperContext;
extern int MapperVariant;
#ifdef BBK_ANDROID
extern void bbk_android_printer_data(unsigned char data);
extern void bbk_android_printer_control(unsigned char data);
extern unsigned char bbk_android_printer_status(void);
#endif

// inno asic
static int           bMapRam;  // FF01 D3
static int           bFF01_D4;
static unsigned char bRomSel_89AB;
static unsigned char nRegFF14; // 7 bit
static unsigned char nRegFF1C; // 6 bit
static unsigned char nRegFF24; // 6 bit
static unsigned char nRegFF2C; // 6 bit
static unsigned char nRegSPInt; // 1bit

//------------------------------------------------------------------------------

// holtek asic
static int bSplitMode;
static int bEnableIRQ;
static int nLineCount;

static int			 nNrOfSR;
static int			 nNrOfVR;
static unsigned char QueueSR[32];
static unsigned char QueueVR[32];
static int			 nQIndex;

//------------------------------------------------------------------------------

static int		nCurScanLine;
static int		bDiskAccess;
static int		nKbdLED;

//------------------------------------------------------------------------------

// for ROM and RAM
//	LPBYTE	DISK;

//------------------------------------------------------------------------------

static int thLPC;

#define SP_BUF_SIZE 16
#define SP_BUF_CAPACITY (SP_BUF_SIZE - 1)
static unsigned char nSPData[SP_BUF_SIZE];
static int           nSPReadPos;
static int           nSpWritePos;
static int           nSPCount;
static unsigned long nSPBytesWritten;
static unsigned long nSPBytesRead;
static unsigned long nSPFullWaits;
static unsigned long nSPEmptyWaits;
static unsigned long nSPResets;
static unsigned long nSPPushFails;
static unsigned long nSPMaxFill;
static unsigned long nSPSb2kStatusReads;
static unsigned long nSPSb2kStatusEndReads;
static unsigned long nSPSb2kDataWrites;
static unsigned long nSPSb2kZeroWrites;
static unsigned long nSPSb2kMaxZeroRun;
static unsigned long nSPSb2kResetWrites;
static int nSPSb2kZeroRun;
static int nSPSb2kLastStatus;

#if defined(BBK_ANDROID) && !defined(NDEBUG)
static unsigned long nSPSb2kDacOpens;
static unsigned long nSPSb2kDacWrites;
static unsigned long nSPSb2kDacOutSamples;
static unsigned long nSPSb2kDacDppDrops;
static unsigned long nSPSb2kDacDrainBytes;
static unsigned long nSPSb2kDacMaxOutCount;
static int nSPSb2kDacRate;
static int nSPSb2kDacLastDiv;
static int nSPSb2kDacLastByte;
#endif

static int nResetLPC;
static int bRunLPC;
static int reqLPC;
static int ackLPC;
static int thdLPC;

static int lpc_eos;
static int lpc_status_end;
static const int SB2K_LPC_STATUS_TAIL_MS = 90;

static unsigned char* BIOS;

FDC theFDC;

static int lpc_atomic_load_int(int* ptr)
{
	return __atomic_load_n(ptr, __ATOMIC_ACQUIRE);
}

static void lpc_atomic_store_int(int* ptr, int value)
{
	__atomic_store_n(ptr, value, __ATOMIC_RELEASE);
}

static int lpc_is_eos()
{
	return lpc_atomic_load_int(&lpc_eos);
}

static void lpc_set_eos(int value)
{
	lpc_atomic_store_int(&lpc_eos, value ? 1 : 0);
}

static int lpc_is_status_end()
{
	return lpc_atomic_load_int(&lpc_status_end);
}

static void lpc_set_status_end(int value)
{
	lpc_atomic_store_int(&lpc_status_end, value ? 1 : 0);
}

static void lpc_update_max_unsigned(unsigned long* ptr, unsigned long value)
{
	unsigned long previous = __atomic_load_n(ptr, __ATOMIC_RELAXED);
	while (value > previous &&
			!__atomic_compare_exchange_n(
					ptr, &previous, value, 0,
					__ATOMIC_RELAXED, __ATOMIC_RELAXED)) {
	}
}

#if defined(BBK_ANDROID) && !defined(NDEBUG)
static void sb2k_dac_debug_reset()
{
	__atomic_store_n(&nSPSb2kDacOpens, 0UL, __ATOMIC_RELAXED);
	__atomic_store_n(&nSPSb2kDacWrites, 0UL, __ATOMIC_RELAXED);
	__atomic_store_n(&nSPSb2kDacOutSamples, 0UL, __ATOMIC_RELAXED);
	__atomic_store_n(&nSPSb2kDacDppDrops, 0UL, __ATOMIC_RELAXED);
	__atomic_store_n(&nSPSb2kDacDrainBytes, 0UL, __ATOMIC_RELAXED);
	__atomic_store_n(&nSPSb2kDacMaxOutCount, 0UL, __ATOMIC_RELAXED);
	lpc_atomic_store_int(&nSPSb2kDacRate, 48000);
	lpc_atomic_store_int(&nSPSb2kDacLastDiv, 0);
	lpc_atomic_store_int(&nSPSb2kDacLastByte, 0);
}

static void sb2k_dac_debug_record_open(int rate, int div)
{
	__atomic_fetch_add(&nSPSb2kDacOpens, 1UL, __ATOMIC_RELAXED);
	lpc_atomic_store_int(&nSPSb2kDacRate, rate);
	lpc_atomic_store_int(&nSPSb2kDacLastDiv, div);
}

static void sb2k_dac_debug_record_write(int data)
{
	__atomic_fetch_add(&nSPSb2kDacWrites, 1UL, __ATOMIC_RELAXED);
	lpc_atomic_store_int(&nSPSb2kDacLastByte, data & 0xFF);
}

static void sb2k_dac_debug_record_drop()
{
	__atomic_fetch_add(&nSPSb2kDacDppDrops, 1UL, __ATOMIC_RELAXED);
}

static void sb2k_dac_debug_record_output(int data, int out_count)
{
	__atomic_fetch_add(&nSPSb2kDacOutSamples, (unsigned long)out_count, __ATOMIC_RELAXED);
	lpc_update_max_unsigned(&nSPSb2kDacMaxOutCount, (unsigned long)out_count);
	lpc_atomic_store_int(&nSPSb2kDacLastByte, data & 0xFF);
}

static void sb2k_dac_debug_record_drain()
{
	__atomic_fetch_add(&nSPSb2kDacDrainBytes, 1UL, __ATOMIC_RELAXED);
}

static void sb2k_dac_debug_append(char* buffer, int buffer_size, int* offset)
{
	if (!offset || *offset >= buffer_size) return;
	*offset += snprintf(buffer + *offset, buffer_size - *offset,
			"sb2k_dac{open=%lu,rate=%d,div=%d,w=%lu,out=%lu,drop=%lu,drain=%lu,maxout=%lu,last=%02X} ",
			__atomic_load_n(&nSPSb2kDacOpens, __ATOMIC_RELAXED),
			lpc_atomic_load_int(&nSPSb2kDacRate),
			lpc_atomic_load_int(&nSPSb2kDacLastDiv),
			__atomic_load_n(&nSPSb2kDacWrites, __ATOMIC_RELAXED),
			__atomic_load_n(&nSPSb2kDacOutSamples, __ATOMIC_RELAXED),
			__atomic_load_n(&nSPSb2kDacDppDrops, __ATOMIC_RELAXED),
			__atomic_load_n(&nSPSb2kDacDrainBytes, __ATOMIC_RELAXED),
			__atomic_load_n(&nSPSb2kDacMaxOutCount, __ATOMIC_RELAXED),
			lpc_atomic_load_int(&nSPSb2kDacLastByte));
}
#else
static void sb2k_dac_debug_reset() {}
static void sb2k_dac_debug_record_open(int rate, int div) { (void)rate; (void)div; }
static void sb2k_dac_debug_record_write(int data) { (void)data; }
static void sb2k_dac_debug_record_drop() {}
static void sb2k_dac_debug_record_output(int data, int out_count) { (void)data; (void)out_count; }
static void sb2k_dac_debug_record_drain() {}
static void sb2k_dac_debug_append(char* buffer, int buffer_size, int* offset) { (void)buffer; (void)buffer_size; (void)offset; }
#endif

static void lpc_fifo_clear()
{
	lpc_atomic_store_int(&nSPReadPos, 0);
	lpc_atomic_store_int(&nSpWritePos, 0);
	lpc_atomic_store_int(&nSPCount, 0);
}

static void lpc_fifo_reset_state()
{
	lpc_atomic_store_int(&nResetLPC, 0);
	lpc_fifo_clear();
	lpc_set_eos(1);
	lpc_set_status_end(1);
}

static void lpc_fifo_start()
{
	lpc_fifo_reset_state();
	lpc_atomic_store_int(&bRunLPC, 1);
}

static int lpc_fifo_is_running()
{
	return lpc_atomic_load_int(&bRunLPC);
}

static void lpc_fifo_request_reset()
{
	lpc_fifo_clear();
	lpc_set_eos(0);
	lpc_set_status_end(0);
	lpc_atomic_store_int(&nResetLPC, 1);
	__atomic_fetch_add(&nSPResets, 1UL, __ATOMIC_RELAXED);
}

static int lpc_fifo_take_reset()
{
	if (!lpc_atomic_load_int(&nResetLPC)) return 0;
	lpc_atomic_store_int(&nResetLPC, 0);
	lpc_fifo_clear();
	lpc_set_eos(0);
	lpc_set_status_end(0);
	return 1;
}

static int lpc_fifo_is_full()
{
	return lpc_atomic_load_int(&nSPCount) >= SP_BUF_CAPACITY;
}

static int lpc_fifo_push(unsigned char data)
{
	lpc_set_eos(0);
	lpc_set_status_end(0);
	while (lpc_fifo_is_running() &&
			!lpc_atomic_load_int(&nResetLPC) &&
			lpc_atomic_load_int(&nSPCount) >= SP_BUF_CAPACITY) {
		__atomic_fetch_add(&nSPFullWaits, 1UL, __ATOMIC_RELAXED);
		sys_sleep(1);
	}
	if (!lpc_fifo_is_running() || lpc_atomic_load_int(&nResetLPC)) {
		__atomic_fetch_add(&nSPPushFails, 1UL, __ATOMIC_RELAXED);
		return 0;
	}
	int write_pos = lpc_atomic_load_int(&nSpWritePos);
	nSPData[write_pos] = data;
	lpc_atomic_store_int(&nSpWritePos, (write_pos + 1) & (SP_BUF_SIZE - 1));
	int fill = __atomic_fetch_add(&nSPCount, 1, __ATOMIC_RELEASE) + 1;
	lpc_update_max_unsigned(&nSPMaxFill, (unsigned long)fill);
	__atomic_fetch_add(&nSPBytesWritten, 1UL, __ATOMIC_RELAXED);
	return 1;
}

static int lpc_fifo_pop(unsigned char* data)
{
	while (lpc_fifo_is_running() &&
			!lpc_atomic_load_int(&nResetLPC) &&
			lpc_atomic_load_int(&nSPCount) == 0) {
		__atomic_fetch_add(&nSPEmptyWaits, 1UL, __ATOMIC_RELAXED);
		sys_sleep(lpc_is_eos() ? 5 : 1);
	}
	if (!lpc_fifo_is_running()) return LPC_CMD_STOP;
	if (lpc_fifo_take_reset()) return LPC_CMD_RESET;
	int read_pos = lpc_atomic_load_int(&nSPReadPos);
	*data = nSPData[read_pos];
	lpc_atomic_store_int(&nSPReadPos, (read_pos + 1) & (SP_BUF_SIZE - 1));
	__atomic_fetch_sub(&nSPCount, 1, __ATOMIC_RELEASE);
	__atomic_fetch_add(&nSPBytesRead, 1UL, __ATOMIC_RELAXED);
	return LPC_CMD_PAYLOAD;
}

static void lpc_fifo_stop()
{
	lpc_atomic_store_int(&bRunLPC, 0);
}

void MAP171_GetLpcDebugStats(char* buffer, int buffer_size)
{
	if (!buffer || buffer_size <= 0) return;
	int offset = snprintf(buffer, buffer_size,
			"lpc_fifo{fill=%d,hi=%lu,w=%lu,r=%lu,full_wait=%lu,empty_wait=%lu,reset=%lu,fail=%lu,eos=%d,end=%d} "
			"sb2k_lpc{status=%lu,end_reads=%lu,data=%lu,zero=%lu,zero_run=%d,zero_max=%lu,rst=%lu,last=%02X} ",
			lpc_atomic_load_int(&nSPCount),
			__atomic_load_n(&nSPMaxFill, __ATOMIC_RELAXED),
			__atomic_load_n(&nSPBytesWritten, __ATOMIC_RELAXED),
			__atomic_load_n(&nSPBytesRead, __ATOMIC_RELAXED),
			__atomic_load_n(&nSPFullWaits, __ATOMIC_RELAXED),
			__atomic_load_n(&nSPEmptyWaits, __ATOMIC_RELAXED),
			__atomic_load_n(&nSPResets, __ATOMIC_RELAXED),
			__atomic_load_n(&nSPPushFails, __ATOMIC_RELAXED),
			lpc_is_eos(),
			lpc_is_status_end(),
			__atomic_load_n(&nSPSb2kStatusReads, __ATOMIC_RELAXED),
			__atomic_load_n(&nSPSb2kStatusEndReads, __ATOMIC_RELAXED),
			__atomic_load_n(&nSPSb2kDataWrites, __ATOMIC_RELAXED),
			__atomic_load_n(&nSPSb2kZeroWrites, __ATOMIC_RELAXED),
			lpc_atomic_load_int(&nSPSb2kZeroRun),
			__atomic_load_n(&nSPSb2kMaxZeroRun, __ATOMIC_RELAXED),
			__atomic_load_n(&nSPSb2kResetWrites, __ATOMIC_RELAXED),
			lpc_atomic_load_int(&nSPSb2kLastStatus));
	if (offset < 0) offset = 0;
	if (offset > buffer_size) offset = buffer_size;
	sb2k_dac_debug_append(buffer, buffer_size, &offset);
	buffer[buffer_size - 1] = '\0';
}

#undef EVRAM
#undef EDRAM
#if defined(BBK_ANDROID) && !defined(NDEBUG)
static void sb2k_android_trace(const char* format, ...)
{
	char line[1536];
	va_list args;
	va_start(args, format);
	vsnprintf(line, sizeof(line), format, args);
	va_end(args);
	line[sizeof(line) - 1] = '\0';
	sysprintf("%s", line);
	bbk_android_debug_log_write(line);
}
#endif
#include "171_sb2k.inc"
#define EVRAM thiz->VRAM
#define EDRAM thiz->DRAM

//==============================================================================

int FeedLPC(void* host, unsigned char* food)
{
	int ret = lpc_fifo_pop(food);
	if (LPC_CMD_PAYLOAD != ret) {
		sys_event_set(ackLPC);
	}
	return ret;
}

static short pcmBuf[4096]; // should be enough

int LPCThreadProc(void* lpParam)
{
	void* synLPC;

	sys_aux_audio_open();

	synLPC = lpc_d6_synth_new(FeedLPC, 0, MapperVariant == 1 ? LPC_STD_VARIANT_SB2K : LPC_STD_VARIANT_BBK);

	while (lpc_fifo_is_running()) {
		int pcm_size;
		int eos;
		int reset_seen = 0;

		short* pcm;

		eos = lpc_d6_synth_do(synLPC, pcmBuf, &pcm_size, 0);
		lpc_set_eos(eos);

		pcm = pcmBuf;
		//pcm_size *= sizeof(short);

		while (pcm_size > 0) {
			int consumed;

			consumed = sys_aux_audio_write(pcm, pcm_size);
			pcm += consumed;// / 2;
			pcm_size -= consumed;

			// command response
			if (!lpc_fifo_is_running()) {
				sys_event_set(ackLPC);
				break;
			}

			if (lpc_fifo_take_reset()) {
				reset_seen = 1;
				lpc_d6_synth_reset(synLPC);
				sys_event_set(ackLPC);
			}

			if (0 == consumed) {
				//sysprintf("+");
				sys_sleep(10);
			}
		}

		if (eos && !reset_seen) {
			if (0 == sys_aux_audio_drain() &&
				lpc_fifo_is_running() &&
				!lpc_atomic_load_int(&nResetLPC)) {
				if (MapperVariant == 1) {
					sys_sleep(SB2K_LPC_STATUS_TAIL_MS);
				}
				lpc_set_status_end(1);
			}
		}
	}

	lpc_d6_synth_delete(synLPC);

	sys_aux_audio_drain();
	sys_aux_audio_close();
	sys_event_set(ackLPC);

	return 0;
}
 
//==============================================================================

static void SetPROM_Bank(int index, void* p, int dummy)
{
	// 8K
	switch (index) {
		case 0:
		case 1:
			break;
		case 2: // 45
			set_CPU_bank2_mem(p);
			break;
		case 3: // 67
			set_CPU_bank3_mem(p);
			break;
		case 4: // 89
			set_CPU_bank4_mem(p);
			break;
		case 5: // AB
			set_CPU_bank5_mem(p);
			break;
		case 6: // CD
			set_CPU_bank6_mem(p);
			break;
		case 7: // EF
			set_CPU_bank7_mem(p);
			break;
		default:
			break;
	}
}

static void SetVROM_Bank(int index, void* p, int dummy)
{
	VPPU_SetVRamMem(index & 7, p);
}

//------------------------------------------------------------------------------

extern unsigned char VRAM[];

void MAP171_Reset()
{
	MapperBBK* thiz = MapperContext;

	cpu6502_hook_read();

	BIOS = romfile + 16;

	// 6000-7FFF
	set_CPU_bank3_mem(EDRAM + 0x7A000);

	// 4xxx - 7xxx: Fixed Map
	SetPROM_Bank(2, EDRAM + 0x78000, 0); // 8K
	SetPROM_Bank(3, EDRAM + 0x7A000, 0); // 8K

	// 8xxx - Bxxx
	SetPROM_Bank(4, EDRAM + 0x0000, 0); // 8K
	SetPROM_Bank(5, EDRAM + 0x2000, 0); // 8K

	// Cxxx - Fxxx
	SetPROM_Bank(6, BIOS + 0x1C000, 0); // 8K
	SetPROM_Bank(7, BIOS + 0x1E000, 0); // 8K

	VPPU_SetMirroring(0, 1, 0, 1); // VRAM_VMIRROR

	// inno asic
	bMapRam   = 0;
	nRegFF14  = 0;
	nRegFF1C  = 0;
	nRegFF24  = 0;
	nRegFF2C  = 0;
	nRegSPInt = 0;

	bRomSel_89AB = 0;

//------------------------------------------------------------------------------

	// holtek asic
	bSplitMode = 0;

	bEnableIRQ = 0;

	nLineCount = 0;

	nNrOfSR = nNrOfVR = 0;

	nQIndex = 0;

	memset(QueueSR, 0, sizeof(QueueSR));
	memset(QueueVR, 0, sizeof(QueueVR));

	nCurScanLine = 0;
	bDiskAccess  = 0;

//------------------------------------------------------------------------------

	lpc_fifo_reset_state();
}

//------------------------------------------------------------------------------

static int CheckIRQ()
{
	if (254 == nLineCount && bSplitMode) {
		if (nQIndex == nNrOfSR) {
			if (bEnableIRQ) {
//				nes->cpu->SetIRQ(IRQ_MAPPER);
				cpu6502_set_irq(IRQ_MAPPER);
				return 1;
			}
		}
	}

	if (254 == nLineCount && !bSplitMode) {
		if (bEnableIRQ) {
//			nes->cpu->SetIRQ(IRQ_MAPPER);
			cpu6502_set_irq(IRQ_MAPPER);
			return 1;
		}
	}

//	nes->cpu->ClrIRQ(IRQ_MAPPER);
	cpu6502_clr_irq(IRQ_MAPPER);

	return 0;
}

void MAP171_HSync(int nScanline)
{
	MapperBBK* thiz = MapperContext;

	nCurScanLine = nScanline;

	// auto start while IRQ pending
	if (0 == nScanline && bSplitMode) {
		unsigned char page;

		// continue use settings of last frame
		nQIndex = 0;

		nLineCount = QueueSR[nQIndex];

		page = QueueVR[nQIndex] & 15;	// 2K
		SetVROM_Bank(0, EVRAM + page * 0x0800 + 0x0000, BANKTYPE_CRAM);
		SetVROM_Bank(1, EVRAM + page * 0x0800 + 0x0400, BANKTYPE_CRAM);
		
		page = (QueueVR[nQIndex] >> 4) & 15;	// 2K
		SetVROM_Bank(2, EVRAM + page * 0x0800 + 0x0000, BANKTYPE_CRAM);
		SetVROM_Bank(3, EVRAM + page * 0x0800 + 0x0400, BANKTYPE_CRAM);
		
		nQIndex++;
	}

	if (nScanline >= 240)
		return;

	CheckIRQ();

	if (255 == nLineCount) {
		if (nQIndex != nNrOfSR) {
			unsigned char page;

			nLineCount = QueueSR[nQIndex];

			page = QueueVR[nQIndex] & 15;	// 2K
			SetVROM_Bank(0, EVRAM + page * 0x0800 + 0x0000, BANKTYPE_CRAM);
			SetVROM_Bank(1, EVRAM + page * 0x0800 + 0x0400, BANKTYPE_CRAM);
			
			page = (QueueVR[nQIndex] >> 4) & 15;	// 2K
			SetVROM_Bank(2, EVRAM + page * 0x0800 + 0x0000, BANKTYPE_CRAM);
			SetVROM_Bank(3, EVRAM + page * 0x0800 + 0x0400, BANKTYPE_CRAM);

			nQIndex++;
		}
	} else if (bSplitMode || bEnableIRQ) {
		nLineCount++;
	}
}

void MAP171_VSync(void)
{
}

//------------------------------------------------------------------------------

static int MapAddr(int addr, int* cs_type, int is_write)
{
	int phy_addr;

	int type;

	phy_addr = 0;
	type = INNO_CS_NONE;

	switch (addr >> 13) {
//		case 0: // 01
		case 1: // 23
			if (!(addr & 2) && bMapRam && !bFF01_D4 && is_write) {
				type = INNO_CS_DRAM;
				phy_addr = 0x7A000 + (addr & 0x1FFF);
			}
			break;
		case 2: // 45
		case 3: // 67
			type = INNO_CS_DRAM;
			phy_addr = 0x78000 + (addr & 0x3FFF);
			break;
		case 4: // 89
			if (nRegFF14 & 0x40) {
				type = INNO_CS_DRAM;
				phy_addr = (nRegFF14 & 0x3F) * 0x2000 + (addr & 0x1FFF);
			} else if (!is_write) {
				type = INNO_CS_ROM;
				phy_addr = (nRegFF14 & 0xF) * 0x2000 + (addr & 0x1FFF);
			}
			break;
		case 5: // AB
			if (nRegFF14 & 0x40) {
				type = INNO_CS_DRAM;
				phy_addr = (nRegFF1C & 0x3F) * 0x2000 + (addr & 0x1FFF);
			} else if (!is_write) {
				type = INNO_CS_ROM;
				phy_addr = (nRegFF1C & 0xF) * 0x2000 + (addr & 0x1FFF);
			}
			break;
		case 6: // CD
			if (bMapRam) {
				type = INNO_CS_DRAM;
				phy_addr = (nRegFF24 & 0x3F) * 0x2000 + (addr & 0x1FFF);
			} else if (!is_write) {
				type = INNO_CS_ROM;
				phy_addr = 0x1C000 + (addr & 0x1FFF);
			}
			break;
		case 7: // EF
			if (addr < 0xFF00) {
				if (bMapRam) {
					type = INNO_CS_DRAM;
					phy_addr = (nRegFF2C & 0x3F) * 0x2000 + (addr & 0x1FFF);
				} else if (!is_write) {
					type = INNO_CS_ROM;
					phy_addr = 0x1E000 + (addr & 0x1FFF);
				}
			} else if (is_write) { // FF00-FFFF
				// IO
				type = INNO_CS_HOLTEK;
				phy_addr = addr & 0xFF;
			} else if (bMapRam) {
				// Read
				type = INNO_CS_DRAM;
				phy_addr = (nRegFF2C & 0x3F) * 0x2000 + (addr & 0x1FFF);
			} else if (0 == (addr & 7)) { // Map to ROM
				// Read IO
				type = INNO_CS_HOLTEK;
				phy_addr = addr & 0xFF;
			} else {
				type = INNO_CS_ROM;
				phy_addr = 0x1E000 + (addr & 0x1FFF);
			}
			break;
		default:
			type = INNO_CS_NONE;
			break;
	}

	if (cs_type) *cs_type = type;

	return phy_addr;
}

//------------------------------------------------------------------------------

// 4018-5FFF
uint8 MAP171_ReadLow(uint16 addr)
{
	MapperBBK* thiz = MapperContext;

//	return EDRAM[0x78000 + (addr & 0x1FFF)];
	int cs_type;
	int phy_addr;

	phy_addr = MapAddr(addr, &cs_type, 0);

	if (INNO_CS_ROM == cs_type)
		return BIOS[phy_addr];

	if (INNO_CS_DRAM == cs_type) {
		unsigned char data;

		data = EDRAM[phy_addr];

		return data;
	}

	return 0;
}

// 8000-FFFF
uint8 MAP171_Read(uint16 addr)
{
	uint8 data;
	int cs_type;
	int phy_addr;
	MapperBBK* thiz = MapperContext;

	phy_addr = MapAddr(addr, &cs_type, 0);

//	sysprintf("R %04X:%08X %d\r\n", addr, phy_addr, cs_type);

	if (INNO_CS_ROM == cs_type)
		return BIOS[phy_addr];

	if (INNO_CS_DRAM == cs_type) {
		unsigned char data;

		data = EDRAM[phy_addr];

//		if ((addr & 0xFF00) == 0x9A00) {
//			sysprintf("r %04X:%08X -> %02X\r\n", addr, phy_addr, data);
//		}

		return data;
	}

	// FDC
	if (addr >= 0xFF80 && addr <= 0xFFB8) {
		unsigned char nPort;

		nPort = (addr >> 3) & 7;

		data = FdcRead(&theFDC, nPort);

		bDiskAccess = 1;

		return data;
	}

	bDiskAccess = 0;

	switch (addr) {
		case 0xFF40:
			return 0;
		case 0xFF48:
#ifdef BBK_ANDROID
			return bbk_android_printer_status();
#else
			return 0;
#endif
		case 0xFF50:
			// PC Card
			return 0;

//------------------------------------------------------------------------------

		case 0xFF18:
#ifdef LPC_ENABLE
			if (lpc_fifo_is_full())
				data = 0x00; // buffer full, busy
			else
#endif
				data = 0x8F; // idle
			return data;

//------------------------------------------------------------------------------

		default:
		//	DEBUGOUT("Read %02X\n", addr);
			break;
	}

	return 0;
}

//------------------------------------------------------------------------------

// 4018-5FFF
void MAP171_WriteLow(uint16 addr, uint8 data)
{
	MapperBBK* thiz = MapperContext;

//	EDRAM[0x78000 + (addr & 0x1FFF)] = data;

	int cs_type;
	int phy_addr;

	phy_addr = MapAddr(addr, &cs_type, 1);

	if (INNO_CS_DRAM == cs_type) {
		EDRAM[phy_addr] = data;
		return;
	}
}

// 8000-FFFF
void MAP171_Write(uint16 addr, uint8 data)
{
	int bPrevSplitMode;
	int bPrevbEnableIRQ;

	int cs_type;
	int phy_addr;

	MapperBBK* thiz = MapperContext;

	phy_addr = MapAddr(addr, &cs_type, 1);

	if (INNO_CS_DRAM == cs_type) {
		// fix IRQ handler for mine.cmd
		if (phy_addr == 0x7FFFE && data == 0x9B)
			data = 0x96;

//		if ((addr & 0xFFF0) == 0x9A00) {
//			sysprintf("w %04X:%08X -> %02X\r\n", addr, phy_addr, data);
//		}

		EDRAM[phy_addr] = data;
		return;
	}

	// FDC
	if (addr >= 0xFF80 && addr <= 0xFFB8) {
		unsigned char nPort;

		nPort = (addr >> 3) & 7;

		bDiskAccess = 1;

		FdcWrite(&theFDC, nPort, data);
		return;
	}

	bDiskAccess = 0;

	switch (addr) {
		case 0xFF00:	// KeyBoardLEDPort
			// D2: !CapsLock
			// D1: !NumLock
			nKbdLED = ((data >> 1) & 3) ^ 3;
			break;

		case 0xFF01:	// VideoCtrlPort
			// D6 : [holtek] bSplitMode : Mode
			// D4 : [ inno ] PPU Reg Shadow
			// D3 : [ inno ] C000-FFFF map to EDRAM/-ROM
			// D2 : [holtek] INT count/-load : Work
			// D[1:0] : [holtek] 6116's AV10 connection
			//          00: AV10
			//          01: AV11
			//          10: 0
			//          11: 1
//			DEBUGOUT("Write VideoCtrlPort %02X -> [%04X]\n", data, addr);
//			DEBUGOUT("Write %02X -> [%04X]\n", data, addr);
			switch (data & 3) {
				case 0: VPPU_SetMirroring(0, 1, 0, 1); break; // VRAM_VMIRROR
				case 1: VPPU_SetMirroring(0, 0, 1, 1); break; // VRAM_HMIRROR
				case 2: VPPU_SetMirroring(0, 0, 0, 0); break; // VRAM_MIRROR4L
				case 3: VPPU_SetMirroring(1, 1, 1, 1); break; // VRAM_MIRROR4H
			}

			bPrevSplitMode = bSplitMode;
			bSplitMode = (data & 0x40) ? 1 : 0;

			bPrevbEnableIRQ = bEnableIRQ;
			bEnableIRQ = (data & 4) ? 1 : 0;

			if (bEnableIRQ ^ bPrevbEnableIRQ) {
				if (bEnableIRQ)
					bEnableIRQ = 1;
			}

			CheckIRQ();

			bFF01_D4 = !!(data & 0x10);

			if (data & 8) {
				// map C000-FFF to EDRAM, page truncated to 512K
				SetPROM_Bank(6, EDRAM + nRegFF24 * 0x2000, BANKTYPE_RAM);
				SetPROM_Bank(7, EDRAM + nRegFF2C * 0x2000, BANKTYPE_RAM);

				bMapRam = 1;
			} else {
				// map C000-FFF to ROM
				SetPROM_Bank(6, BIOS + 0x1C000, BANKTYPE_ROM);
				SetPROM_Bank(7, BIOS + 0x1E000, BANKTYPE_ROM);

				bMapRam = 0;
			}
			break;

		case 0xFF02:	// IntCountPortL
			// D[3:0] : counter
//			nLineCount &= 0xF0;
//			nLineCount |= data & 0x0F;
			nLineCount = data;
			break;

		case 0xFF06:	// IntCountPortH
			// D[3:0] : counter
			nLineCount &= 0x0F;
			nLineCount |= (data & 0x0F) << 4;
			break;

//------------------------------------------------------------------------------

		case 0xFF04:	// DRAMPagePort
//			DEBUGOUT("Write %02X -> [%04X]\n", data, addr);

			nRegFF14 = (data << 1) & 0x7F;
			nRegFF1C = ((data << 1) & 0x3F) | 1;

			bRomSel_89AB = !(data & 0x20);

			if (bRomSel_89AB) {
				// ROM
				data &= 0x07;	//  128K
				SetPROM_Bank(4, BIOS + data * 0x4000 + 0x0000, BANKTYPE_ROM); // 8000 - 9FFF : 8K
				SetPROM_Bank(5, BIOS + data * 0x4000 + 0x2000, BANKTYPE_ROM); // A000 - BFFF : 8K
			} else {
				// DRAM
				data &= 0x1F;	//  512K
				SetPROM_Bank(4, EDRAM + data * 0x4000 + 0x0000, BANKTYPE_RAM); // 8000 - 9FFF : 8K
				SetPROM_Bank(5, EDRAM + data * 0x4000 + 0x2000, BANKTYPE_RAM); // A000 - BFFF : 8K
			}
			break;

		case 0xFF14:
//			DEBUGOUT("Write %02X -> [%04X]\n", data, addr);
			data &= 0x3F;	//  512K
			nRegFF14 = data | 0x40;
			bRomSel_89AB = 0;

			SetPROM_Bank(4, EDRAM + data * 0x2000, BANKTYPE_RAM);
			break;
		case 0xFF1C:
//			DEBUGOUT("Write %02X -> [%04X]\n", data, addr);
			nRegFF1C = data & 0x3F;
			bRomSel_89AB = 0;

			SetPROM_Bank(5, EDRAM + nRegFF1C * 0x2000, BANKTYPE_RAM);
			break;
		case 0xFF24:	// DRAMPagePortCD : 6
//			DEBUGOUT("Write %02X -> [%04X]\n", data, addr);
			nRegFF24 = data & 0x3F; 

			if (bMapRam)
				SetPROM_Bank(6, EDRAM + nRegFF24 * 0x2000, BANKTYPE_RAM);
			break;
		case 0xFF2C:	// DRAMPagePortEF : 7
//			DEBUGOUT("Write %02X -> [%04X]\n", data, addr);
			nRegFF2C = data & 0x3F; 
			if (bMapRam)
				SetPROM_Bank(7, EDRAM + nRegFF2C * 0x2000, BANKTYPE_RAM);
			break;

//------------------------------------------------------------------------------

		case 0xFF12: // Init
			if (!bEnableIRQ) {
				nNrOfSR = 0;
				nNrOfVR = 0;

				if (bSplitMode)
					nQIndex = 0;
			}
			CheckIRQ();
			break;
		case 0xFF0A: // Scanline
			QueueSR[nNrOfSR] = data;
			if (bEnableIRQ)
				nNrOfSR = 0;
			else
				nNrOfSR++;
			CheckIRQ();
			break;
		case 0xFF1A: // VideoBank
			QueueVR[nNrOfVR] = data;
			if (bEnableIRQ)
				nNrOfVR = 0;
			else
				nNrOfVR++;
			CheckIRQ();
			break;
		case 0xFF22: // Start
			if (bSplitMode) {
				unsigned char page;

				if (!bEnableIRQ) {
					nQIndex = 0;//nNrOfSR;
					nLineCount = 0;
				}

				nLineCount = QueueSR[nQIndex];

				page = QueueVR[nQIndex] & 15;	// 2K
				SetVROM_Bank(0, EVRAM + page * 0x0800 + 0x0000, BANKTYPE_CRAM);
				SetVROM_Bank(1, EVRAM + page * 0x0800 + 0x0400, BANKTYPE_CRAM);

				page = (QueueVR[nQIndex] >> 4) & 15;	// 2K
				SetVROM_Bank(2, EVRAM + page * 0x0800 + 0x0000, BANKTYPE_CRAM);
				SetVROM_Bank(3, EVRAM + page * 0x0800 + 0x0400, BANKTYPE_CRAM);

				nQIndex++;
			}

			CheckIRQ();
			break;

		case 0xFF03:	// VideoDataPort0
			data &= 0x0F;	// 2K
			SetVROM_Bank(0, EVRAM + data * 0x0800 + 0x0000, BANKTYPE_CRAM);
			SetVROM_Bank(1, EVRAM + data * 0x0800 + 0x0400, BANKTYPE_CRAM);
			break;

		case 0xFF0B:	// VideoDataPort1
			data &= 0x0F;	// 2K
			SetVROM_Bank(2, EVRAM + data * 0x0800 + 0x0000, BANKTYPE_CRAM);
			SetVROM_Bank(3, EVRAM + data * 0x0800 + 0x0400, BANKTYPE_CRAM);
			break;

		case 0xFF13:	// VideoDataPort2
			data &= 0x0F;	// 2K
			SetVROM_Bank(4, EVRAM + data * 0x0800 + 0x0000, BANKTYPE_CRAM);
			SetVROM_Bank(5, EVRAM + data * 0x0800 + 0x0400, BANKTYPE_CRAM);
			break;

		case 0xFF1B:	// VideoDataPort3
			data &= 0x0F;	// 2K
			SetVROM_Bank(6, EVRAM + data * 0x0800 + 0x0000, BANKTYPE_CRAM);
			SetVROM_Bank(7, EVRAM + data * 0x0800 + 0x0400, BANKTYPE_CRAM);
			break;

		case 0xFF23:
			data &= 0x1F;	// 1K
			SetVROM_Bank(0, EVRAM + data * 0x0400, BANKTYPE_CRAM);
			break;

		case 0xFF2B:
			data &= 0x1F;	// 1K
			SetVROM_Bank(1, EVRAM + data * 0x0400, BANKTYPE_CRAM);
			break;

		case 0xFF33:
			data &= 0x1F;	// 1K
			SetVROM_Bank(2, EVRAM + data * 0x0400, BANKTYPE_CRAM);
			break;

		case 0xFF3B:
			data &= 0x1F;	// 1K
			SetVROM_Bank(3, EVRAM + data * 0x0400, BANKTYPE_CRAM);
			break;

		case 0xFF43:
			data &= 0x1F;	// 1K
			SetVROM_Bank(4, EVRAM + data * 0x0400, BANKTYPE_CRAM);
			break;

		case 0xFF4B:
			data &= 0x1F;	// 1K
			SetVROM_Bank(5, EVRAM + data * 0x0400, BANKTYPE_CRAM);
			break;

		case 0xFF53:
			data &= 0x1F;	// 1K
			SetVROM_Bank(6, EVRAM + data * 0x0400, BANKTYPE_CRAM);
			break;

		case 0xFF5B:
			data &= 0x1F;	// 1K
			SetVROM_Bank(7, EVRAM + data * 0x0400, BANKTYPE_CRAM);
			break;

//------------------------------------------------------------------------------

		case 0xFF10:	// SoundPort0/SpeakInitPort
			if (0 == nRegSPInt && (data & 1)) {
				lpc_fifo_request_reset();
				//if (dbg_dump_cpu_memory)
				//	cpu_dump_memory();
#ifdef LPC_ENABLE
//				::WaitForSingleObject(ackLPC, INFINITE);
				//sysprintf("Reset LPC...");
				sys_event_wait(ackLPC);
				//sysprintf("done\r\n");
#endif
			}

			nRegSPInt = data & 1;
			break;
		case 0xFF18:	// SoundPort1/SpeakDataPort
			//sys_sleep(1);
#ifdef LPC_ENABLE
			lpc_fifo_push(data);
#endif
			break;

//------------------------------------------------------------------------------

		case 0xFF40:	// PCDaCtPortO/PCCDataPort
			// D4 : Signal to PC's ERROR
			// D[3:0] : Output PC data
#ifdef BBK_ANDROID
			bbk_android_printer_data(data);
#endif
			break;
		case 0xFF48:	// PCCtrlPortI/PCCStatsPortI/PCDataPortIH
			// D[7:4] : PC input data
			// D3 : Signal of PC's pin STB
			data = data;
			break;
		case 0xFF50:	// PCDataPortIL/PCCCtrlPoutO
			// D[3:0] : PC input data
#ifdef BBK_ANDROID
			bbk_android_printer_control(data);
#endif
			break;

//------------------------------------------------------------------------------

//		case 0xFF09:
//		case 0xFF17:
//			data = data;
//			break;

		default:
//			DEBUGOUT("Write %02X -> [%04X]\n", data, addr);
			break;
	}
}

//==============================================================================

void* MAP171_New()
{
	if (MapperVariant == 1) return MAP171_SB2K_New();

	MapperBBK* thiz;

	thiz = (MapperBBK*)mymalloc(0, sizeof(MapperBBK));

	memset(thiz, 0, sizeof(MapperBBK));

	FdcInit(&theFDC);

#ifdef WIN32
//	FdcLoadDiskImage(&theFDC, "C:\\Emulator\\ROM\\001.IMG");
//	FdcLoadDiskImage(&theFDC, "C:\\Emulator\\ROM\\GUNNAC.IMG");
//	FdcLoadDiskImage(&theFDC, "C:\\Emulator\\ROM\\BBGWIN.IMG");
	FdcLoadDiskImage(&theFDC, "C:\\Emulator\\vnes_bbk_fd1\\003.img");
//	FdcLoadDiskImage(&theFDC, "C:\\Emulator\\ROM\\000_CMD.img");
//	FdcLoadDiskImage(&theFDC, "C:\\Emulator\\vnes_bbk_fd1\\006.img");
#else
//	FdcLoadDiskImage(&theFDC, "0:000.img");
//	FdcLoadDiskImage(&theFDC, "0:003.img");
//	FdcLoadDiskImage(&theFDC, "0:004.img"); // ÇáÇáËÉËÉÑ§DOS V2.0
//	FdcLoadDiskImage(&theFDC, "0:021.img"); // ÉñÆæ»­±Ê(V2.0)
//	FdcLoadDiskImage(&theFDC, "0:043.img"); // ³ÇÊÐÓ¢Óï
//	FdcLoadDiskImage(&theFDC, "0:BBGWIN.img");
	FdcLoadDiskImage(&theFDC, g_ergo_sys_cfg.str);
#endif

	return thiz;
}

void MAP171_Delete()
{
//	MapperBBK* thiz = ctx;
	lpc_fifo_stop();

	sys_event_wait(ackLPC);

	sys_thread_end(thLPC);

	sys_event_delete(reqLPC);
	sys_event_delete(ackLPC);

	// destruct
	FdcDone(&theFDC);
}

int MAP171_Get(int index)
{
	if (MGI_DISK_ACCESS == index)
		return bDiskAccess;

	if (MGI_KBD_LED == index)
		return nKbdLED;

	return 0;
}

void MAP171_Set(int index, int value)
{
}

void MAP171_Init(void)
{
	if (MapperVariant == 1) {
		MAP171_SB2K_Init();
	} else {
	NES_Mapper->Reset    = MAP171_Reset;
	NES_Mapper->ReadLow  = MAP171_ReadLow;
	NES_Mapper->WriteLow = MAP171_WriteLow;
	NES_Mapper->Read     = MAP171_Read;
	NES_Mapper->Write    = MAP171_Write;
	NES_Mapper->HSync    = MAP171_HSync;
	NES_Mapper->VSync    = MAP171_VSync;
	NES_Mapper->Delete   = MAP171_Delete;
	NES_Mapper->Get      = MAP171_Get;
	NES_Mapper->Set      = MAP171_Set;
	}

	NES_Mapper->Delete   = MAP171_Delete;

	reqLPC = sys_event_create();
	ackLPC = sys_event_create();

	sys_event_reset(reqLPC);
	sys_event_reset(ackLPC);

	nKbdLED = 0;

	lpc_fifo_start();
	lpc_set_eos(1);
	lpc_set_status_end(1);
#ifdef LPC_ENABLE
	thLPC = sys_thread_start(LPCThreadProc);
#endif
}

//==============================================================================
