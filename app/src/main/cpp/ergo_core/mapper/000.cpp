#include "nes_mapper.h"

extern unsigned char* romfile;

void MAP0_Reset()
{
	set_CPU_bank4_mem(romfile + 0x0010);
	set_CPU_bank5_mem(romfile + 0x2010);
	set_CPU_bank6_mem(romfile + 0x4010);
	set_CPU_bank7_mem(romfile + 0x6010);

	set_PPU_banks(0, 1, 2, 3, 4, 5, 6, 7);
}

void MAP0_Init(void)
{
	NES_Mapper->Reset = MAP0_Reset;
}
















