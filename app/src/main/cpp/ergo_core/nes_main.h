#ifndef __NES_MAIN_H
#define __NES_MAIN_H

#include "sys_types.h"

// 50Hz:
// 0 : 50   fps
// 1 : 25   fps
// 2 : 33   fps
// 3 : 37.5 fps
// 4 : 40   fps

#define NES_SKIP_FRAME		2
//#define NES_SKIP_FRAME	1 // 6502 c sim, about 33fps

#define INLINE 	static inline
#define int8 	char
#define int16 	short
#define int32 	int
#define uint8 	unsigned char
#define uint16 	unsigned short
#define uint32 	unsigned int
#define boolean uint8

#define  NES_DW 256
#define  NES_DH 240

//nes信息头结构体
typedef struct
{
	unsigned char id[3]; // 'NES'
	unsigned char ctrl_z; // control-z
	unsigned char num_16k_rom_banks;
	unsigned char num_8k_vrom_banks;
	unsigned char flags_1;
	unsigned char flags_2;
	unsigned char reserved[8];
}NES_header;

extern u8 nes_frame_cnt;		//nes帧计数器
extern int MapperNo;			//map编号
extern int NES_scanline;		//扫描线
extern NES_header *RomHeader;	//rom文件头
extern int VROM_1K_SIZE;
extern int VROM_8K_SIZE;
extern u8 cpunmi;  				//cpu中断标志  在 6502.s里面
extern u8 cpuirq;
extern int PADdata;   			//手柄1键值
extern int PADdata1;   			//手柄1键值
extern u8 lianan_biao;			//连按标志
#define  CPU_NMI  cpunmi=1;
#define  CPU_IRQ  cpuirq=1;

#define  NES_RAM_SPEED 1 	 	//1:内存占用小  0:速度快

#define IRQ_FRAMEIRQ	0x04
#define IRQ_DPCM		0x08
#define IRQ_MAPPER		0x10

void cpu6502_init(void);
void cpu6502_reset(void);
void cpu6502_hook_read(void);
void cpu6502_set_irq(int irq);
void cpu6502_clr_irq(int irq);
void cpu6502_nmi(void);
int cpu6502_run(int);

void defe_restart(int no_filter);

u8 nes_load_rom(void);
void nes_sram_free(void);
u8 nes_sram_malloc(u32 romsize);
u8 nes_load_for_fat(const char* pname);
u8 nes_load_for_ram(unsigned char *dat,int dat_len);
u8 nes_load_for_flash(int offset ,int dat_len);
void nes_set_window(void);
void nes_get_gamepadval(void);
void nes_emulate_frame(void);
void debug_6502(u16 reg0,u8 reg1);

void nes_i2s_dma_tx_callback(void);
int nes_sound_open(int samples_per_sync,int sample_rate);
void nes_sound_close(void);
void nes_apu_fill_buffer(int samples,u16* wavebuf);

extern u32 get_crc32(u8* buf, u32 len);

void mymemset(void *s,u8 c,u32 count);
void *mymalloc(int s,int size);
void myfree(int s,void * d);

int sys_thread_start(void* proc);
void sys_thread_end(int h);
int sys_event_create(void);
void sys_event_set(int h);
void sys_event_reset(int h);
void sys_event_wait(int h);
void sys_event_delete(int h);
void sys_sleep(int ms);

int sys_aux_audio_open(void);
int sys_aux_audio_write(const short* buf, int sample_count);
int sys_aux_audio_drain(void);
int sys_aux_audio_close(void);
int sys_dac_audio_open(void);
int sys_dac_audio_write(const short* buf, int sample_count);
int sys_dac_audio_drain(void);
int sys_dac_audio_close(void);

#endif
