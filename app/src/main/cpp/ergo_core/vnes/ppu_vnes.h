//////////////////////////////////////////////////////////////////////////
//                                                                      //
//      NES PPU core                                                    //
//                                                           Norix      //
//                                               written     2001/02/22 //
//                                               last modify ----/--/-- //
//////////////////////////////////////////////////////////////////////////
#ifndef __VNES_PPU_H__
#define __VNES_PPU_H__

#define PPU_USE_VNES

#include "Typedef.h"
//#include "macro.h"

#define SCREEN_WIDTH  (256 + 16)
#define SCREEN_HEIGHT 240

#define VPPU_VARIANT_STD    0
#define VPPU_VARIANT_UM6576 1

// For VROM/VRAM/CRAM (PPU)
#define	BANKTYPE_VROM	0x00
#define	BANKTYPE_CRAM	0x01
#define	BANKTYPE_VRAM	0x80

// Mirror type
#define	VRAM_HMIRROR	0x00	// Horizontal
#define	VRAM_VMIRROR	0x01	// Virtical
#define	VRAM_MIRROR4	0x02	// All screen
#define	VRAM_MIRROR4L	0x03	// PA10 L Fixed $2000-$23FF Mirror
#define	VRAM_MIRROR4H	0x04	// PA10 H Fixed $2400-$27FF Mirror

// class prototype
//class	NES;

// PPU Control Register #1	PPU #0
#define	PPU_VBLANK_BIT		0x80
#define	PPU_SPHIT_BIT		0x40		// à·Ç§ÅH
#define	PPU_SP16_BIT		0x20
#define	PPU_BGTBL_BIT		0x10
#define	PPU_SPTBL_BIT		0x08
#define	PPU_INC32_BIT		0x04
#define	PPU_NAMETBL_BIT		0x03

// PPU Control Register #2	PPU #1
#define	PPU_BGCOLOR_BIT		0xE0
#define	PPU_SPDISP_BIT		0x10
#define	PPU_BGDISP_BIT		0x08
#define	PPU_SPCLIP_BIT		0x04
#define	PPU_BGCLIP_BIT		0x02
#define	PPU_COLORMODE_BIT	0x01

// PPU Status Register		PPU #2
#define	PPU_VBLANK_FLAG		0x80
#define	PPU_SPHIT_FLAG		0x40
#define	PPU_SPMAX_FLAG		0x20
#define	PPU_WENABLE_FLAG	0x10

// SPRITE Attribute
#define	SP_VMIRROR_BIT		0x80
#define	SP_HMIRROR_BIT		0x40
#define	SP_PRIORITY_BIT		0x20
#define	SP_COLOR_BIT		0x03

//class	PPU_STD : public PPU
//{
//public:
//	PPU_STD( NES* parent );
//	virtual	~PPU_STD();
	void	VPPU_Init();

	void	VPPU_Reset();

	void    VPPU_SetVariant( INT variant );
	void    VPPU_SwitchToStdFromUMState(void);
	void    VPPU_SetBBK2007ContextMode(BOOL enable);
	void    VPPU_GetUM6576DebugState(BYTE* reg2000, BYTE* reg2001, BYTE* pos_x, BYTE* pos_y, BYTE* reg2008);
	void    VPPU_GetStdDebugState(BYTE* reg2000, BYTE* reg2001, BYTE* reg2002, BYTE* reg2003, WORD* v, WORD* t, WORD* x);

	BYTE	VPPU_Read ( WORD addr );
	void	VPPU_Write( WORD addr, BYTE data );

	void	VPPU_DMA( BYTE data );

	void	VPPU_VBlankStart();
	void	VPPU_VBlankEnd();

	void	VPPU_FrameStart();
	void	VPPU_FrameEnd();

	void	VPPU_SetRenderScanline( INT scanline );

	void	VPPU_ScanlineStart();
	void	VPPU_ScanlineNext();

	WORD	VPPU_GetPPUADDR(void);
	WORD	VPPU_GetTILEY(void);
	BYTE	VPPU_GetControlReg0(void);

	// Scanline base render
	void	VPPU_Scanline( INT scanline, BOOL bMax, BOOL bLeftClip );
	void	VPPU_DummyScanline( INT scanline );

	// For mapper
	void	VPPU_SetExtLatchMode( BOOL bMode );
//	void	VPPU_SetChrLatchMode( BOOL bMode )	{ bChrLatch = bMode; }
//	void	VPPU_SetExtNameTableMode( BOOL bMode ) { bExtNameTable = bMode; }
//	void	VPPU_SetExtMonoMode( BOOL bMode )	{ bExtMono = bMode; }
//	BOOL	VPPU_GetExtMonoMode()				{ return bExtMono; }

	BOOL	VPPU_IsNMIEnabled();
	BOOL	VPPU_IsDispON();
	BOOL	VPPU_IsBGON();
	BOOL	VPPU_IsSPON();

	BYTE	VPPU_GetBGCOLOR();

	BOOL	VPPU_IsBGCLIP();
	BOOL	VPPU_IsSPCLIP();

	BOOL	VPPU_IsMONOCROME();

	BOOL	VPPU_IsVBLANK();
	BOOL	VPPU_IsSPHIT();
	BOOL	VPPU_IsSPMAX();
	BOOL	VPPU_IsPPUWE();

	BOOL	VPPU_IsSprite0( INT scanline );

	void	VPPU_SetScreenPtr( LPBYTE lpScn, LPBYTE lpMode );
	LPBYTE	VPPU_GetScreenPtr();

	INT		VPPU_GetScanlineNo();

	// For VS-Unisystem
	void	VPPU_SetVSMode( BOOL bMode );
	void	VPPU_SetVSSecurity( BYTE data );
	void	VPPU_SetVSColorMap( INT nColorMap );

	// 1K bank
	void	VPPU_SetVRamMem(int bank, void* mem);

	void	VPPU_SetMirroring(int nt0, int nt1, int nt2, int nt3);

	extern LPBYTE PPU_MEM_BANK[12];
	extern BYTE PPU_MEM_TYPE[12];
//protected:
//	NES*	nes;

//	BOOL	bExtLatch;	// For MMC5
//	BOOL	bChrLatch;	// For MMC2/MMC4
//	BOOL	bExtNameTable;	// For Super Monkey no Dai Bouken
//	BOOL	bExtMono;	// For Final Fantasy

//	WORD	loopy_y;
//	WORD	loopy_shift;

//	LPBYTE	lpScreen;
//	LPBYTE	lpScanline;
//	INT	ScanlineNo;
//	LPBYTE	lpColormode;

	typedef	struct	tagSPRITE {
		BYTE	y;
		BYTE	tile;
		BYTE	attr;
		BYTE	x;
	} SPRITE, *LPSPRITE;

	// Reversed bits
//	BYTE	Bit2Rev[256];

	// For VS-Unisystem
//	BOOL	bVSMode;
//	BYTE	VSSecurityData;
//	INT	nVSColorMap;
//	static	BYTE	VSColorMap[5][64];
//private:
//};

#endif
