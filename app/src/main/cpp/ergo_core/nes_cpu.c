#ifdef WIN32
#define _CRT_SECURE_NO_WARNINGS
#include <stdio.h>
//#define DUMP_CPU_LOG
#endif
#include <stdint.h>

//#define CPU_USE_MCS
#define CPU_USE_VNES
//#define CPU_USE_REDCODE

#include "nes_ppu.h"
#include "nes_apu.h"
#include "nes_mapper.h"
#if defined(BBK_ANDROID) && !defined(NDEBUG)
#include "sys_uart.h"
#endif

#ifdef CPU_USE_MCS
#include "MCS6502/MCS6502.h"
#endif

#ifdef CPU_USE_VNES
#include "vnes/cpu_vnes.h"
#endif
#include "vnes/ppu_vnes.h"

#ifdef CPU_USE_REDCODE
#define CPU_6502_DEPENDENCIES_H
#include "redcode/6502.h"
#endif

#if 0
K6502_Read (referred from nes_apu.o).
clocks (referred from nes_apu.o).

//cpu6502_init (referred from nes_main.o).
//cpunmi (referred from nes_main.o).
//run6502 (referred from nes_main.o).

//cpu6502_hook_read (referred from nes_mapper.o).
//map67_ (referred from nes_mapper.o).
//map67_offset (referred from nes_mapper.o).
//map89_ (referred from nes_mapper.o).
//mapAB_ (referred from nes_mapper.o).
//mapCD_ (referred from nes_mapper.o).
//mapEF_ (referred from nes_mapper.o).
#endif

extern unsigned char* NES_RAM; // 2K RAM, or 8K for SB2K.
extern unsigned char* romfile;
extern u8*            spr_ram; // 256 bytes
extern int MapperVariant;
extern int bbk_android_machine_type;
extern u8 nes_frame_cnt;

u8 cpunmi;
u8 cpuirq;
int clocks;
u8* rombase_p;

#if defined(BBK_ANDROID) && !defined(NDEBUG)
#ifdef CPU_USE_VNES
extern R6502 R;
#endif

static int yx_apu_trace_budget = 300;
static int yx_401x_trace_budget = 180;
static int yx_trace_last_frame = -1;

static void yx_trace_refresh_budget(void)
{
	yx_trace_last_frame = nes_frame_cnt;
}

void yx_trace_reset_boot_budgets(void)
{
	yx_apu_trace_budget = 300;
	yx_401x_trace_budget = 180;
	yx_trace_last_frame = -1;
}

static unsigned short yx_trace_cpu_pc(void)
{
#ifdef CPU_USE_VNES
	return R.PC;
#else
	return 0;
#endif
}

static void yx_trace_apu_write(uint16 addr, uint8 data)
{
	yx_trace_refresh_budget();
	if ((bbk_android_machine_type != 2 && bbk_android_machine_type != 3) || MapperNo != 169
			|| nes_frame_cnt >= 240 || yx_apu_trace_budget <= 0) return;
	if (addr == 0x400C || addr == 0x400E || addr == 0x400F
			|| addr == 0x4010 || addr == 0x4011 || addr == 0x4012
			|| addr == 0x4013 || addr == 0x4015) {
		yx_apu_trace_budget--;
		sysprintf("YX boot APU W f=%u pc=%04X addr=%04X data=%02X clocks=%d",
				nes_frame_cnt, yx_trace_cpu_pc(), addr, data, clocks);
	}
}

static void yx_trace_apu_filter(uint16 addr, uint8 old_data, uint8 new_data, int skipped)
{
	if ((bbk_android_machine_type != 2 && bbk_android_machine_type != 3) || MapperNo != 169
			|| nes_frame_cnt >= 240 || yx_apu_trace_budget <= 0) return;
	yx_apu_trace_budget--;
	sysprintf("YX boot APU noise filter f=%u pc=%04X addr=%04X old=%02X new=%02X skip=%d",
			nes_frame_cnt, yx_trace_cpu_pc(), addr, old_data, new_data, skipped);
}

static void yx_trace_401x_io(const char* op, uint16 addr, uint8 data, int mapper_handled)
{
	yx_trace_refresh_budget();
	if ((bbk_android_machine_type != 2 && bbk_android_machine_type != 3) || MapperNo != 169
			|| nes_frame_cnt >= 240 || yx_401x_trace_budget <= 0) return;
	yx_401x_trace_budget--;
	sysprintf("YX boot 401x %s f=%u pc=%04X addr=%04X data=%02X mapper=%d",
			op, nes_frame_cnt, yx_trace_cpu_pc(), addr, data, mapper_handled);
}
#else
#define yx_trace_apu_write(addr, data) do {} while (0)
#define yx_trace_apu_filter(addr, old_data, new_data, skipped) do {} while (0)
#define yx_trace_401x_io(op, addr, data, mapper_handled) do {} while (0)
#endif

#if !defined(BBK_ANDROID) || defined(NDEBUG)
void yx_trace_reset_boot_budgets(void) {}
#endif

#ifdef CPU_USE_MCS
static MCS6502ExecutionContext context;
#endif
#ifdef CPU_USE_REDCODE
static M6502 m6502;
#endif

unsigned char* mem_map_cpu[8];

static int Nes_CpuRamMask(void)
{
	return (bbk_android_machine_type == 1 && MapperVariant == 1) ? 0x1FFF : 0x07FF;
}

void map67_(signed char page){}
void map89_(signed char page){}
void mapAB_(signed char page){}
void mapCD_(signed char page){}
void mapEF_(signed char page){}

void map45_offset(intptr_t offset_to_mem){ mem_map_cpu[2] = (unsigned char*)offset_to_mem; }
void map67_offset(intptr_t offset_to_mem){ mem_map_cpu[3] = (unsigned char*)offset_to_mem; }
void map89_offset(intptr_t offset_to_mem){ mem_map_cpu[4] = (unsigned char*)offset_to_mem; }
void mapAB_offset(intptr_t offset_to_mem){ mem_map_cpu[5] = (unsigned char*)offset_to_mem; }
void mapCD_offset(intptr_t offset_to_mem){ mem_map_cpu[6] = (unsigned char*)offset_to_mem; }
void mapEF_offset(intptr_t offset_to_mem){ mem_map_cpu[7] = (unsigned char*)offset_to_mem; }

// nes_joy.c
extern void Joy_Write4016(uint8 data);
extern uint8 Joy_Read4016(void);
extern uint8 Joy_Read4017(void);

uint8 readBytesFunction(uint16 addr, void* readWriteContext)
{
	int page;
	uint8 data = 0;

	page = addr >> 13;

	if (0 == page) {
		data = NES_RAM[addr & Nes_CpuRamMask()];
	} else if (addr < 0x4000) {
		data = VPPU_Read(addr);
	} else if (addr < 0x4018) {
		switch (addr) {
			case 0x4015:
				data = Apu_Read4015(addr);
				break;
			case 0x4016:
				if (MapperNo == 169 && MAP169_Read401x(addr, &data)) {
					yx_trace_401x_io("R", addr, data, 1);
					break;
				}
				data = Joy_Read4016();
				yx_trace_401x_io("R", addr, data, 0);
				break;
			case 0x4017:
				if (MapperNo == 169 && MAP169_Read401x(addr, &data)) {
					yx_trace_401x_io("R", addr, data, 1);
					break;
				}
				data = Joy_Read4017();
				yx_trace_401x_io("R", addr, data, 0);
				break;
			default:
				data = 0;
				break;
		}
	} else if (addr < 0x8000) {
		data = asm_Mapper_ReadLow(addr);
	} else {
		data = asm_Mapper_Read(addr);
	}

	return data;
}

void cpu_dump_memory()
{
#ifdef WIN32
	FILE* fp;

	fp = fopen("cpu_mem.bin", "wb");
	if (fp) {
		int page;
		fwrite(NES_RAM, 2048, 1, fp);
		fseek(fp, 0x4000, SEEK_SET);
		for (page = 2; page < 8; page++) {
			unsigned char* buf = mem_map_cpu[page] + page * 0x2000;
			fwrite(buf, 8192, 1, fp);
		}
		fclose(fp);
	}
#endif
}

// for APU
uint8 K6502_Read(uint16 addr)
{
	// 8000-FFFF
	return rombase_p[addr & 0x7FFF];
}

void Dma_Write4014(uint8 data)
{
	VPPU_DMA(data);

	apu_sync(514);

#ifdef CPU_USE_MCS
	context.timingForLastOperation += 514;
#endif

#ifdef CPU_USE_REDCODE
	m6502.cycles += 514;
#endif

#ifdef CPU_USE_VNES
	VCPU_DMA(514);
#endif
}

static int yx_is_mapper169_machine(void)
{
	return bbk_android_machine_type == 2 && MapperNo == 169;
}

static int yx_filter_apu_noise_write(uint16 addr, uint8* data)
{
	uint8 old_data;
	if (!data || !yx_is_mapper169_machine()) return 0;
	old_data = *data;
	if (addr == 0x400C || addr == 0x400E || addr == 0x400F) {
		yx_trace_apu_filter(addr, old_data, old_data, 1);
		return 1;
	}
	if (addr == 0x4015 && (old_data & 0x08)) {
		*data = (uint8)(old_data & ~0x08);
		yx_trace_apu_filter(addr, old_data, *data, 0);
	}
	return 0;
}

void writeBytesFunction(uint16 addr, uint8 data, void* readWriteContext)
{
	if (addr < 0x2000) {
		NES_RAM[addr & Nes_CpuRamMask()] = data;
	} else if (addr < 0x4000) {
		VPPU_Write(addr, data);
		asm_Mapper_WriteLow(data, addr); // Mapper 171
	} else if (addr < 0x4014) {
		yx_trace_apu_write(addr, data);
		if (yx_filter_apu_noise_write(addr, &data)) return;
		Apu_Write(data, addr);
	} else if (addr < 0x4018) {
		switch (addr) {
			case 0x4014:
				Dma_Write4014(data);
				break;
			case 0x4015:
				yx_trace_apu_write(addr, data);
				yx_filter_apu_noise_write(addr, &data);
				Apu_Write4015(data, addr);
				break;
			case 0x4016:
				if (MapperNo == 169 && MAP169_Write401x(addr, data)) {
					yx_trace_401x_io("W", addr, data, 1);
					break;
				}
				yx_trace_401x_io("W", addr, data, 0);
				Joy_Write4016(data);
				break;
			case 0x4017:
				if (MapperNo == 169 && MAP169_Write401x(addr, data)) {
					yx_trace_401x_io("W", addr, data, 1);
					break;
				}
				yx_trace_401x_io("W", addr, data, 0);
				Apu_Write4017(data, addr);
				break;
		}
	} else if (addr < 0x8000) {
		asm_Mapper_WriteLow(data, addr);
	} else {
		asm_Mapper_Write(data, addr);
	}
}

#ifdef CPU_USE_REDCODE
unsigned char m6502_read(void* zcontext, unsigned short address)
{
	return readBytesFunction(address, zcontext);
}

void m6502_write(void* zcontext, unsigned short address, unsigned char value)
{
	writeBytesFunction(address, value, zcontext);
}
#endif

unsigned char VCPU_RD6502(unsigned short addr)
{
	return readBytesFunction(addr, 0);
}

unsigned short VCPU_RD6502W(unsigned short addr)
{
	return VCPU_RD6502(addr) + VCPU_RD6502(addr + 1) * 256;
}

// メモリライト
void VCPU_WR6502(unsigned short addr, unsigned char data)
{
	writeBytesFunction(addr, data, 0);
}

void cpu6502_init(void)
{
	cpunmi = 0;
	cpuirq = 0;
	clocks = 0;
	rombase_p = romfile + 16; // skip header

	mem_map_cpu[0] = NES_RAM;

	asm_Mapper_Reset(0);

#if defined(CPU_USE_MCS)
	MCS6502Init(&context, readBytesFunction, writeBytesFunction, 0);
	MCS6502Reset(&context);
#endif

#ifdef CPU_USE_REDCODE
	m6502.read = m6502_read;
	m6502.write = m6502_write;
	m6502_power(&m6502, 1);
	m6502_reset(&m6502);
#endif

#ifdef CPU_USE_VNES
	VCPU_Init();
	VCPU_Reset();
#endif
}

void cpu6502_reset(void)
{
	cpunmi = 0;
	cpuirq = 0;

#if defined(CPU_USE_MCS)
	MCS6502Reset(&context);
#endif

#ifdef CPU_USE_REDCODE
	m6502_reset(&m6502);
#endif

#ifdef CPU_USE_VNES
	VCPU_Reset();
#endif
}

void cpu6502_hook_read(void)
{
}

#ifdef DUMP_CPU_LOG
FILE* fp_dump = 0;
#endif

void cpu6502_nmi()
{
	cpunmi = 1;
	VCPU_NMI();
}

void cpu6502_set_irq(int irq)
{
	cpuirq |= irq;

#ifdef CPU_USE_REDCODE
	m6502_irq(&m6502, 1);
#endif

#ifdef CPU_USE_VNES
	VCPU_SetIRQ(irq);
#endif
}

void cpu6502_clr_irq(int irq)
{
	cpuirq &= ~irq;

#ifdef CPU_USE_REDCODE
	if (!cpuirq)
		m6502_irq(&m6502, 0);
#endif

#ifdef CPU_USE_VNES
	VCPU_ClrIRQ(irq);
#endif
}

int cpu6502_run(int ticks)
{
	int run_cycles = 0;
//------------------------------------------------------------------------------
#if defined(CPU_USE_MCS)
	MCS6502ExecResult r;

#ifdef DUMP_CPU_LOG
	if (!fp_dump)
		fp_dump = fopen("cpu_log.txt", "w");
#endif
	apu_sync(ticks);

	while (ticks > 0) {
		r = MCS6502ExecNext(&context);
#ifdef DUMP_CPU_LOG
		if (fp_dump) {
			fprintf(fp_dump, "[%04X] A:%02X X:%02X Y:%02X SP:%02X P:%02X\n",
				context.pc,
				context.a,
				context.x,
				context.y,
				context.sp,
				context.p
			);
		}
#endif

		if (MCS6502ExecResultInvalidOperation == r) {
#ifdef DUMP_CPU_LOG
			if (fp_dump) {
				fclose(fp_dump);
				fp_dump = 0;
			}
#endif
			sysprintf("error @ PC=%04X\r\n", context.pc);
		}

		ticks -= context.timingForLastOperation;
		clocks += context.timingForLastOperation;

		run_cycles += context.timingForLastOperation;

		if (cpunmi) {
			cpunmi = 0;
			MCS6502NMI(&context);
//		} else if (cpuirq) {
//			MCS6502IRQ(&context);
		}
	}
#endif
//------------------------------------------------------------------------------
#ifdef CPU_USE_VNES
	run_cycles = VCPU_EXEC(ticks);
	apu_sync(run_cycles);
#endif
//------------------------------------------------------------------------------
#ifdef CPU_USE_REDCODE

	apu_sync(ticks);

	while (ticks > 0) {
		int cycles;

		cycles = m6502_run(&m6502, 1);

		ticks -= cycles;
		clocks += cycles;
		run_cycles += cycles;

		if (cpunmi) {
			cpunmi = 0;
			m6502_nmi(&m6502);
		}
	}
#endif
//------------------------------------------------------------------------------

	return run_cycles;
}
