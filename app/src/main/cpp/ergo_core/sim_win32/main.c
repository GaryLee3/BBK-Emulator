#define _CRT_SECURE_NO_WARNINGS
#include <stdio.h>
#include <windows.h>
#include <process.h>

#include "sys_types.h"
#include "term_win32.h"

#include "../nes_apu.h"
#include "../nes_ppu.h"
#include "../nes_mapper.h"
#include "../nes_main.h"
#include "../vnes/ppu_vnes.h"

#include "CWaveOut.h"

/*****************************************************************************/

#define NES_VER_DENDY

#ifdef NES_VER_DENDY

#define SCAN_LINE_NMI        291
#define SCAN_LINE_TOTAL      312

#define CYCLES_FETCH           8
#define CYCLES_PER_SCANLINE 1364
#define CYCLES_H_DRAW       1024
#define CYCLES_H_BLANK       338
#define CYCLES_END             2

//#elif defined(NES_VER_NTSC)
#else
// default is NTSC
#define SCAN_LINE_NMI   241
#define SCAN_LINE_TOTAL 262

#define CYCLES_FETCH           8
#define CYCLES_PER_SCANLINE 1364
#define CYCLES_H_DRAW       1024
#define CYCLES_H_BLANK       338
#define CYCLES_END             2
#endif

/*****************************************************************************/

#define SRAMIN 0

apu_t* apu; 			// apu指针
u16* wave_buffers;
u8* spr_ram;			// 精灵RAM,256字节
ppu_data* ppu;			// ppu指针
u8* NES_RAM;			// 2K 保持1024字节对齐
u8* romfile;			// nes文件指针, 指向整个nes文件的起始地址.

u8* NES_SRAM; // 8K map to 6000-7FFF?
u8* NES_RAM_Alloced;

u16* i2sbuf1; 			//音频缓冲帧,占用内存数 367*4 字节@22050Hz
u16* i2sbuf2; 			//音频缓冲帧,占用内存数 367*4 字节@22050Hz

u8 nes_frame_cnt;		//nes帧计数器
int NES_scanline;		//nes扫描线

int MapperNo;			// map编号
int VROM_1K_SIZE;
int VROM_8K_SIZE;
u8* VROM_banks;
u8* VROM_tiles;
u32 NESrom_crc32;

int emu_disk_led_show = 1;

NES_header* RomHeader;	// rom文件头
MAPPER* NES_Mapper;
MapperCommRes* MAPx;
void* MapperContext;	// general mapper

volatile u8 system_task_return = 0; // 任务强制返回标志.

int PADdata0;
int PADdata1;

/*****************************************************************************/

CWaveOut wo;

/*****************************************************************************/

int nes_sound_open(int samples_per_sync, int sample_rate)
{
	CWaveOut_Init(&wo);
	CWaveOut_Open(&wo, 48000, 1);
	return 1;
}

//NES关闭音频输出
void nes_sound_close(void)
{
	CWaveOut_Close(&wo);
	CWaveOut_Done(&wo);
}

void nes_apu_fill_buffer(int samples, u16* wavebuf)
{
	CWaveOut_Write(&wo, wavebuf, samples * 2);
//	owa_write_mono((const short*)wavebuf, samples);
}

int joy1_status = 0;
int joy2_status = 0;
unsigned char key_bitmap[32];

void nes_get_key(void)
{
	// Right7 Left6 Down5 Up4 Start3 Select2 B1 A0
	PADdata0 = (GetAsyncKeyState(VK_SPACE) & 1) ? 4 : 0;
	PADdata1 = (GetAsyncKeyState(VK_SPACE) & 1) ? 4 : 0;
}

void mymemset(void *s, u8 c, u32 count)
{
	u8* xs = s;
	while (count--) *xs++ = c;
}

void* mymalloc(int s, int size)
{
	void* o;

	o = malloc(size);

	if (!o) {
		printf("malloc %d err.\r\n", size);
	} else {
		printf("malloc %d -> %08X.\r\n", size, (unsigned int)o);
	}

	if ((unsigned int)o & 0x3) {
		printf("malloc err...\r\n");
	}

	return o;
}

void myfree(int s, void * d)
{
	free(d);
}

void Defe_conversion_buff(unsigned int buff[][NES_DH][NES_DW + 64])
{
#ifndef PPU_USE_VNES
	unsigned int* bit = vo_get_frame();

	memcpy(bit, buff, (256 + 64) * 240 * 4);

	vo_set_frame();
#endif
}

void Enable_Layer_Video()
{
}

int Read_time_ms()
{
	return GetTickCount();
}

/*****************************************************************************/

//加载ROM
//返回值:0,成功
//    1,内存错误
//    3,map错误
u8 nes_load_rom(void)
{
	u8* p;
	u8 i;
	u8 res = 0;

	PADdata0 = 0;
	PADdata0 = 1;

	joy1_status = 0;
	joy2_status = 0;
	memset(key_bitmap, 0, sizeof(key_bitmap));

	p = (u8*)romfile;
	if (strncmp((const char*)p, "NES", 3) == 0) {
		RomHeader->ctrl_z            = p[3];
		RomHeader->num_16k_rom_banks = p[4];
		RomHeader->num_8k_vrom_banks = p[5];
		RomHeader->flags_1           = p[6];
		RomHeader->flags_2           = p[7];

		if (RomHeader->flags_1 & 4) p += 512;	//有512字节的trainer:
		if (RomHeader->num_8k_vrom_banks > 0) {	//存在VROM,进行预解码
			VROM_banks = p + 16 + (RomHeader->num_16k_rom_banks * 0x4000);
#if	NES_RAM_SPEED==1	//1:内存占用小 0:速度快
			VROM_tiles = VROM_banks;
#else
			VROM_tiles = mymalloc(SRAMIN, RomHeader->num_8k_vrom_banks * 8 * 1024);//这里可能申请多达1MB内存!!!
			if (VROM_tiles == 0)
				VROM_tiles = VROM_banks;//内存不够用的情况下,尝试VROM_titles与VROM_banks共用内存
			compile(RomHeader->num_8k_vrom_banks * 8 * 1024 / 16, VROM_banks, VROM_tiles);
#endif
		} else {
			VROM_banks = mymalloc(SRAMIN, 8 * 1024);
			VROM_tiles = mymalloc(SRAMIN, 8 * 1024);
			if (!VROM_banks || !VROM_tiles)
				res = 1;
		}

		VROM_1K_SIZE = RomHeader->num_8k_vrom_banks * 8;
		VROM_8K_SIZE = RomHeader->num_8k_vrom_banks;

		MapperNo = (RomHeader->flags_1 >> 4) | (RomHeader->flags_2 & 0xF0);
		if (RomHeader->flags_2 & 0x0E)
			MapperNo = RomHeader->flags_1 >> 4;//忽略高四位，如果头看起来很糟糕

		sysprintf("use map:%d\r\n", MapperNo);

		for (i = 0; i < 255; i++) { // 查找支持的Mapper号
			if (MapTab[i] == MapperNo)
				break;

			if (MapTab[i] == -1) {
				res = 3;
				break;
			}
		}

		if (res == 0) {
			switch (MapperNo) {
				case 1:
//					MAP1 = mymalloc(SRAMIN, sizeof(Mapper1Res));
//					if (!MAP1) res = 1;
					break;
				case 4:
				case 6:
				case 16:
				case 17:
				case 18:
				case 19:
				case 21:
				case 23:
				case 24:
				case 25:
				case 64:
				case 65:
				case 67:
				case 69:
				case 85:
				case 189:
					MAPx = mymalloc(SRAMIN, sizeof(MapperCommRes));
					if (!MAPx) res = 1;
					break;
				case 171:
					MapperContext = MAP171_New();
					if (!MapperContext) res = 1;
					break;
				default:
					break;
			}
		}
	}

	return res;	//返回执行结果
}

//释放内存
void nes_sram_free(void)
{
	myfree(SRAMIN,(void *)NES_RAM_Alloced);
	myfree(SRAMIN,(void *)NES_SRAM);
	myfree(SRAMIN,RomHeader);
	myfree(SRAMIN,NES_Mapper);
	myfree(SRAMIN,(void *)spr_ram);
	myfree(SRAMIN,ppu);
	myfree(SRAMIN,apu);
	myfree(SRAMIN,(void *)wave_buffers);
	myfree(SRAMIN,(void *)i2sbuf1);
	myfree(SRAMIN,(void *)i2sbuf2);
	myfree(SRAMIN,(void *)romfile);
	if((VROM_tiles!=VROM_banks)&&VROM_banks&&VROM_tiles)//如果分别为VROM_banks和VROM_tiles申请了内存,则释放
	{
		myfree(SRAMIN,(void *)VROM_banks);
		myfree(SRAMIN,(void *)VROM_tiles);
	}

	switch (MapperNo) {//释放map内存
		case 1: 			//释放内存
//			myfree(SRAMIN, MAP1);
			break;
		case 4:
		case 6:
		case 16:
		case 17:
		case 18:
		case 19:
		case 21:
		case 23:
		case 24:
		case 25:
		case 64:
		case 65:
		case 67:
		case 69:
		case 85:
		case 189:
			myfree(SRAMIN, MAPx);
			break;	 		//释放内存
		default:
			break;
	}

	NES_RAM_Alloced = 0;
	NES_SRAM = 0;
	RomHeader = 0;
	NES_Mapper = 0;
	spr_ram = 0;
	ppu = 0;
	apu = 0;
	wave_buffers = 0;
	i2sbuf1 = 0;
	i2sbuf2 = 0;
	romfile = 0;
	VROM_banks = 0;
	VROM_tiles = 0;
//	MAP1 = 0;
	MAPx = 0;
}

//为NES运行申请内存
//romsize:nes文件大小
//返回值:0,申请成功
//       1,申请失败
u8 nes_sram_malloc(u32 romsize)
{
	NES_RAM_Alloced = mymalloc(SRAMIN, 0xC00);

	NES_SRAM     = mymalloc(SRAMIN, 0x2000);
	RomHeader    = mymalloc(SRAMIN, sizeof(NES_header));
	NES_Mapper   = mymalloc(SRAMIN, sizeof(MAPPER));
	spr_ram      = mymalloc(SRAMIN, 0x100);
	ppu          = mymalloc(SRAMIN, sizeof(ppu_data));
	apu          = mymalloc(SRAMIN, sizeof(apu_t));		//sizeof(apu_t)=  12588
	wave_buffers = mymalloc(SRAMIN, APU_PCMBUF_SIZE * 2);
	i2sbuf1      = mymalloc(SRAMIN, APU_PCMBUF_SIZE * 2);
	i2sbuf2      = mymalloc(SRAMIN, APU_PCMBUF_SIZE * 2);
	romfile      = mymalloc(SRAMIN, romsize);			//申请游戏rom空间,等于nes文件大小

	if (!NES_RAM_Alloced || !NES_SRAM || !RomHeader || !NES_Mapper ||
		!spr_ram || !ppu || !apu || !wave_buffers
		|| !i2sbuf1 || !i2sbuf2 || !romfile) {
		sysprintf("err\r\n");
		nes_sram_free();
		return 1;
	}

	// alligned to 1024 byte
	NES_RAM = (u8*)(((u32)NES_RAM_Alloced + 1024) & ~1023);

	printf("NES_RAM %08X aligned to %08X.\r\n", (int)NES_RAM_Alloced, (int)NES_RAM);

	memset(NES_RAM_Alloced, 0, 0xC00);		//清零
	memset(NES_SRAM,0,0x2000);				//清零
	memset(RomHeader,0,sizeof(NES_header));	//清零
	memset(NES_Mapper,0,sizeof(MAPPER));	//清零
	memset(spr_ram,0,0x100);				//清零
	memset(ppu,0,sizeof(ppu_data));			//清零
	memset(apu,0,sizeof(apu_t));			//清零
	memset(wave_buffers,0,APU_PCMBUF_SIZE*2);//清零
	memset(i2sbuf1,0,APU_PCMBUF_SIZE*2);	//清零
	memset(i2sbuf2,0,APU_PCMBUF_SIZE*2);	//清零
	memset(romfile,0,romsize);				//清零

	return 0;
}

/*****************************************************************************/

/*
	Drawing sequence
	0			Dummy scan line (do not draw)
	1 - 239		Draw
	240			Dummy scan line, VBLANK flag ON
	241			VINT period, NMI occurrence
	242-261		VINT period
	261			VINT period, VBLANK flag OFF
*/

#if 0
void emu_cpu_clocks(int clocks)
{
	int req_cycles;

	req_cycles = (int)(clocks / 12);
	delta_clocks += clocks % 12;
	if (delta_clocks >= 12) {
		req_cycles++;
		delta_clocks -= 12;
	}
	req_cycles += delta_cycles;

	if (req_cycles > 0) {
		int emu_cycles;
		emu_cycles = VCPU_EXEC(req_cycles);
		apu_sync(emu_cycles);
		delta_cycles = req_cycles - emu_cycles;
	}
}
#endif

unsigned int NES_Palette_argb8888[64];

unsigned char VPPU_FB[(256 + 16) * 240];

//变换颜色缓存RGB565到ARGB8888
void NES_Palette_to_argb8888(void)
{
	int i = 0;
	for (i = 0; i < 64; i++) {
#if 0
		NES_Palette_argb8888[i] =
			((u64_t)0xFF << 24) |//A
			((((NES_Palette[i] >> 11) & 0x1F) << 3) << 16) | //R
			((((NES_Palette[i] >> 5) & 0x3F) << 2) << 8) | //G
			((((NES_Palette[i] >> 0) & 0x1F) << 3) << 0);  //B
#else
		NES_Palette_argb8888[i] = 0xFF000000 |
			(NES_Palette[i * 3 + 0] << 16) |
			(NES_Palette[i * 3 + 1] << 8) |
			(NES_Palette[i * 3 + 2] << 0);
#endif
	}
}

void VPPU_CommitFrame()
{
	int x, y;

	unsigned int* bit = vo_get_frame();

	for (y = 0; y < 240; y++) {
		for (x = 0; x < 256; x++)
		{
			bit[y * (256+64) + x + 32] = NES_Palette_argb8888[VPPU_FB[y * (256 + 16) + x + 8]];
		}
	}
//	memcpy(bit, VPPU_FB, (256 + 64) * 240 * 4);

	vo_set_frame();
}

typedef struct tagNESCONFIG {
	FLOAT	BaseClock;		// NTSC:21477270.0  PAL:21281364.0
	FLOAT	CpuClock;		// NTSC: 1789772.5  PAL: 1773447.0

	INT	TotalScanlines;		// NTSC: 262  PAL: 312
	INT VBlankLine;			// NTSC: 241  PAL: 291

	INT	ScanlineCycles;		// NTSC:1364  PAL:1362

	INT	HDrawCycles;		// NTSC:1024  PAL:1024
	INT	HBlankCycles;		// NTSC: 340  PAL: 338
	INT	ScanlineEndCycles;	// NTSC:   4  PAL:   2

	INT	FrameCycles;		// NTSC:29829.52  PAL:35468.94
	INT	FrameIrqCycles;		// NTSC:29829.52  PAL:35468.94

	INT	FrameRate;			// NTSC:60(59.94) PAL:50
	FLOAT	FramePeriod;	// NTSC:16.683    PAL:20.0
} NESCONFIG, * LPNESCONFIG;

NESCONFIG NESCONFIG_DENDY = {
	26601712.0f,	// Base clock
	1773447.0f,		// Cpu clock

	312,			// Total scanlines
	291,			// VBlank start line

	1364,			// Scanline total cycles(15.625KHz)

	1028,			// H-Draw cycles
	338,			// H-Blank cycles
	2,				// End cycles

	1364 * 312,		// Frame cycles
	35464,			// FrameIRQ cycles

	50,				// Frame rate(Hz)
	1000.0f / 50.0f	// Frame period(ms)
};

#define	FETCH_CYCLES	8

#define PPU_LEFT_CLIP	0

int delta_clocks = 0;
int delta_cycles = 0;

//__int64 base_cycles = 0;
//__int64 emul_cycles = 0;

void EmulationCPU(INT clocks)
{
#if 0
	INT	cycles;

	base_cycles += clocks;
	cycles = (INT)((base_cycles / 12) - emul_cycles);
	if (cycles > 0) {
		emul_cycles += cpu6502_run(cycles);
	}
#else
	int req_cycles;

	req_cycles = (int)(clocks / 12);
	delta_clocks += clocks % 12;

	if (delta_clocks >= 12) {
		req_cycles++;
		delta_clocks -= 12;
	}

	req_cycles += delta_cycles;

	if (req_cycles > 0) {
		int emu_cycles;
		emu_cycles = cpu6502_run(req_cycles);
		delta_cycles = req_cycles - emu_cycles;
	}
#endif
}

void  VNES_EmulateFrame(BOOL bDraw)
{
	INT	scanline = 0;

	const LPNESCONFIG nescfg = &NESCONFIG_DENDY;

	// NSFプレイヤの時
	//
	NES_scanline = scanline;

	while (TRUE) {
		VPPU_SetRenderScanline(scanline);

		if (scanline == 0) {
			// Dummy scan line
			EmulationCPU(nescfg->HDrawCycles);
			VPPU_FrameStart();
			VPPU_ScanlineNext();
			NES_Mapper->HSync(scanline);
			EmulationCPU(FETCH_CYCLES * 32);
			VPPU_ScanlineStart();
			EmulationCPU(FETCH_CYCLES * 10 + nescfg->ScanlineEndCycles);
		}
		else if (scanline < 240) {
			if (bDraw) {
				VPPU_Scanline(scanline, 1, PPU_LEFT_CLIP);
			}
			else {
				if (!VPPU_IsSprite0(scanline)) {
					VPPU_DummyScanline(scanline);
				}
				else {
					VPPU_Scanline(scanline, 1, PPU_LEFT_CLIP);
				}
			}

			EmulationCPU(nescfg->HDrawCycles);
			VPPU_ScanlineNext();
			NES_Mapper->HSync(scanline);
			EmulationCPU(FETCH_CYCLES * 32);
			VPPU_ScanlineStart();
			EmulationCPU(FETCH_CYCLES * 10 + nescfg->ScanlineEndCycles);
		}
		else if (scanline == 240) {
			NES_Mapper->VSync();
			EmulationCPU(nescfg->HDrawCycles);
			NES_Mapper->HSync(scanline);
			EmulationCPU(nescfg->HBlankCycles);
		}
		else if (scanline <= nescfg->TotalScanlines - 1) {
			//pad->VSync();
			// VBLANK期間
			if (scanline == nescfg->TotalScanlines - 1) {
				VPPU_VBlankEnd();
			}

			if (scanline == nescfg->VBlankLine) {
				VPPU_VBlankStart();
				if (VPPU_IsNMIEnabled()) {
					cpu6502_nmi();
				}
			}

			EmulationCPU(nescfg->HDrawCycles);
			NES_Mapper->HSync(scanline);
			EmulationCPU(nescfg->HBlankCycles);

			if (scanline == nescfg->TotalScanlines - 1) {
				break;
			}
		}

		scanline++;
		NES_scanline = scanline;
	}
}

void nes_emulate_frame(void)
{
	int nmi_count;
	int frame_count = 0, time=0;
	u8 nes_frame = 0;

	nes_sound_open(0, 0);

	time = Read_time_ms();

	VPPU_SetScreenPtr(VPPU_FB, 0);

	for (;;) {
		BOOL bDraw;

		bDraw = (NES_SKIP_FRAME == 0) || (nes_frame != 0);

		VNES_EmulateFrame(bDraw);
		VPPU_CommitFrame();
//		apu_soundoutput();//输出游戏声音

		if (system_task_return)
			return;//TPAD返回

		nes_frame_cnt++;
		frame_count++;

		if (NES_SKIP_FRAME) {
			nes_frame++;
			if (nes_frame > NES_SKIP_FRAME)
				nes_frame = 0;//跳帧
		}

		if (system_task_return)
			break;//TPAD返回

		//显示帧数
		if ((Read_time_ms() - time) > 1000) {
//			sysprintf("FPS:%d\r\n", frame_count);
			frame_count = 0;
			time = Read_time_ms();
		}
	}
}

u8 nes_load_for_fat(const char* pname)
{
	FILE* fp;
	int file_size;
	u8 res = 0;

	//defe初始化+16位色变32位色
//	defe_color_init();
	NES_Palette_to_argb8888();

	fp = fopen(pname, "rb");
	if (!fp) {	//打开文件失败
		return 2;
	}

	fseek(fp, 0, SEEK_END);
	file_size = ftell(fp);
	fseek(fp, 0, SEEK_SET);

	res = nes_sram_malloc(file_size);			//申请内存 ?
	if (res == 0) {
		fread(romfile, file_size, 1, fp);
		fclose(fp);

		NESrom_crc32 = get_crc32(romfile + 16, file_size - 16);//获取CRC32的值

		res = nes_load_rom();						//加载ROM
		if (res == 0) {
			Mapper_Init();						//map初始化
			cpu6502_init();						//初始化6502,并复位
			VPPU_Init();
			VPPU_Reset();
			apu_init(); 						//apu初始化

			nes_emulate_frame();				//进入NES模拟器主循环

			Mapper_Done();
			nes_sound_close();					//关闭声音输出
		}
	} else {
		fclose(fp);
	}

	nes_sram_free();	//释放内存
	return res;
}

/*****************************************************************************/

void nes_emu_proc(void* p)
{
	(void)p;

	//nes_load_for_fat("D:\\AllWinner\\ErGo\\assets\\smb.nes");
	nes_load_for_fat("C:\\Emulator\\ROM\\bbk_bios10.nes");
}

HANDLE th_nes_loop;

int nes_init()
{
	system_task_return = 0;

	th_nes_loop = _beginthread(nes_emu_proc, 0, 0);

	return 0;
}

int nes_done()
{
	system_task_return = 1;

	WaitForSingleObject(th_nes_loop, INFINITE);

	return 0;
}

/*****************************************************************************/

int main(int argc, char* argv[])
{
	int run = 1;

	vo_create(RENDER_WIDTH + 64, RENDER_HEIGHT, 2);

	nes_init();

	while (run) {
		MSG Msg;

		int r = ev_poll(&Msg);
		int key;

		if (WM_QUIT == r) {
			run = 0;
			break;
		}

		switch (r) {
			case WM_NULL:
				Sleep(60);
				break;
			case WM_TIMER:
				break;
			case WM_PAINT:
				//vo_get_frame();
				//vo_set_frame();
				break;
		}

		key = key_scan();

		switch (key) {
//			case VK_END:
//			case VK_ESCAPE:
//				run = 0;
//				break;

			case VK_SPACE:
				break;

			case VK_F12:
				cpu_dump_memory();
				printf("cpu memory dump.\r\n");
				break;

			case 'S':
				break;

			case 'P':
				break;

			case VK_LEFT:
				break;
			case VK_RIGHT:
				break;
			case VK_UP:
				break;
			case VK_DOWN:
				break;
		}
	}

	nes_done();

	vo_destroy();

	return 0;
}

/*******************************************************************************
 *                               END OF FILE
 ******************************************************************************/
