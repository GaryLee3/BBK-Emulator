// ************************************************************************************

    //////////      //////////      ////    ////
    ////    ////    ////    ////    ////    ////
    ////    ////    ////    ////    ////  ////
    ////    ////    ////    ////    ////  ////
    //////////      //////////      ////////
    ////    ////    ////    ////    ////  ////
    ////    ////    ////    ////    ////  ////
    ////    ////    ////    ////    ////    ////
    //////////      //////////      ////    ////    E-Dict Debugger/Emulator

// ************************************************************************************

# include   "stdhdr.h"

# define    MEM_RAM_SIZE            0x00008000L         // 32K

# define    MAX_MEM_PTR             32	// 内存分段数目(512K为单位)
# define    MAX_MEM_MAP             16	// 每段可切换最大数目
# define	DATA_BIN_SIZE			20	// mask 镜象文件大小(单位M)

# define    MK_PHY_ADR(p, l)		p = (CPU.BankMap[(l) >> 12]) | ((l) & 0xFFF)

// 在 MS37020.CPP 中定义
extern      DWORD   DATABUS;        // 数据总线
extern      DWORD   PHY_ADDR;       // 物理地址总线
extern		CPU_REGISTER    CPU;

// in main.cpp
extern HINSTANCE    g_hInstance;        // 程序实例

BYTE*       pMemory;                // RAM
BYTE*       pFlash;                 // FLASH

BYTE*       gMemMap[MAX_MEM_PTR];               // 当前内存映射表
BYTE*       gMemPtr[MAX_MEM_PTR][MAX_MEM_MAP];  // 所有内存映射表

// 将 mask 镜象文件按此表打乱
const int	data_map_table[DATA_BIN_SIZE * 2] =
{
	 8, 32, 23, 18, 12, 28,  1, 17, 38,  5,
	33, 13,  3, 27, 31, 24,  6, 35,  9, 21,
	36, 19,  7, 39,  0, 20, 15, 11, 29, 34,
	 4, 26, 14, 10, 25, 37, 22, 16, 30,  2,
};

/**************************************************************************************
* 名    称: MCU_WritePB
* 功    能: 写PB口时自动调用,用于切换存储器
* 参    数: 无
* 返 回 值: 无
*
* 修改历史:
*   版本    日期     作者     改动内容和原因
*   ----------------------------------------------------
*   1.0   2004.4.8  孟凡贵    基本的功能完成
**************************************************************************************/
void MEM_Set691InRdy(BOOL bInrdy)
{
	BYTE data = GETREG(CR_PB);
	if (bInrdy)
		data &= 0xEF;
	else
		data |= 0x10;
	SETREG(CR_PB, data);
}

void MEM_Set691OutRdy(BOOL bOutrdy)
{
	BYTE data = GETREG(CR_PB);
	if (bOutrdy)
		data &= 0xFB;
	else
		data |= 0x04;
	SETREG(CR_PB, data);
}

void MCU_WritePB()
{
    int     i, j;
	static BOOL bIsSpkOn = TRUE;

	// 691
	static int  strobe  = 1;
	static int	reset   = 1;

	if (DATABUS & 0x01)
	{
		strobe = 1;
	}
	else
	{
		if (1 == strobe)
		{
			BYTE	ret;
			BYTE	data = GETREG(CR_PA);
			BOOL	data_cmd = (data & 0x10) ? TRUE : FALSE;
			BOOL	r_w = (DATABUS & 2) ? TRUE : FALSE;

			strobe = 0;
			ret = SC691_Strobe(data & 15, data_cmd, r_w);
			if (r_w)	// read
			{
				data &= 0xF0;
				data |= ret;
				SETREG(CR_PA, ret);
			}
		}
	}

	if (DATABUS & 0x08)
	{
		reset = 1;
	}
	else
	{
		if (1 == reset)
		{
			reset = 0;
			SC691_Reset();
		}
	}

	// 691 发音 PB5 开关功放
	if (DATABUS & 0x20)
	{
		// turn off
		if (bIsSpkOn) bIsSpkOn = FALSE;
	}
	else
	{
		// turn on
		if (!bIsSpkOn) bIsSpkOn = TRUE;
	}

    // MEM_CSB3: 4M ~ 8M
    // 用 PB6 PB7 切换4段,每段4M,分为8块来切换
    i = (DATABUS >> 6) & 3;
    for (j = 8; j < 16; j++)
    {
        gMemMap[j] = gMemPtr[j][i];
    }

	i = GETREG(CR_PB) & 0x14;
	DATABUS &= 0xEB;
	i |= DATABUS;
	SETREG(CR_PB, (BYTE)i);
}

/**************************************************************************************
* 名    称: MCU_WritePA
* 功    能: 写PA口时自动调用,用于调节LCD亮度
* 参    数: 无
* 返 回 值: 无
*
* 修改历史:
*   版本    日期     作者     改动内容和原因
*   ----------------------------------------------------
*   1.0   2004.9.24  孟凡贵    基本的功能完成
**************************************************************************************/
// in lcd.cpp
void LCD_SetCommand(int nCmd);
void MCU_WritePA()
{
	static int  SCL      = 1;
	static int  SDA      = 1;
	static int	nDataCnt = 0;
	static BYTE DATA     = 0;
	static BOOL bIsStart = FALSE;

	if (bIsStart)
	{
		if (DATABUS & 0x40)
		{
			if (0 == SCL)
			{
				//          __
				// SCL : __|
				// Send data
				SCL = 1;
				if (DATABUS & 0x80)
					DATA |= 0x01;
				else
					DATA &= 0xFE;

				if (7 == nDataCnt)
				{
					LCD_SetCommand(DATA);
					nDataCnt = 0;
				}
				else
				{
					DATA <<= 1;
					nDataCnt++;
				}
			}
		}
		else
		{
			//       __
			// SCL :   |__
			// Prepare data
			if (1 == SCL) SCL = 0;
		}
	}
	else	// FALSE == bIsStart
	{
		if (DATABUS & 0x80)
		{
			if (0 == SDA)
			{
				//          __
				// SDA : __|
				// End
				SDA = 1;
				bIsStart = FALSE;
			}
		}
		else
		{
			if (1 == SDA)
			{
				//       __
				// SDA :   |__
				// Start
				SDA = 0;
				bIsStart = TRUE;
			}
		}
	}

	SETREG(CR_PA, (BYTE)DATABUS);
}

/**************************************************************************************
* 名    称: MEM_Init
* 功    能: 初始化内存
* 参    数: 无
* 返 回 值: TRUE  : 成功
*           FALSE : 失败
*
* 修改历史:
*   版本    日期     作者     改动内容和原因
*   ----------------------------------------------------
*   1.0   2004.4.8  孟凡贵    基本的功能完成
**************************************************************************************/
BOOL MEM_Init()
{
    ZeroMemory(gMemMap, MAX_MEM_PTR * sizeof(BYTE*));
    ZeroMemory(gMemPtr, MAX_MEM_MAP * MAX_MEM_PTR * sizeof(BYTE*));

    pMemory = new BYTE[MEM_RAM_SIZE];       // RAM 直接申请

    if (NULL == pMemory) return FALSE;

    ZeroMemory(pMemory, MEM_RAM_SIZE);
    gMemMap[0]  = pMemory;

    // 初始化MCU控制寄存器
    MCU_InitReg();

    // 设置IO入口
    MCU_SetIOEntryW(CR_PA, MCU_WritePA);
    MCU_SetIOEntryW(CR_PB, MCU_WritePB);

	SC691_Init(MEM_Set691InRdy, MEM_Set691OutRdy);
    // 初始化映射管理模块
    return MAP_Init();
}

/**************************************************************************************
* 名    称: MEM_LoadRom
* 功    能: 加载BIN文件
* 参    数: 无
* 返 回 值: TRUE  : 成功
*           FALSE : 失败
*
* 修改历史:
*   版本    日期     作者     改动内容和原因
*   ----------------------------------------------------
*   1.0   2004.4.8  孟凡贵    基本的功能完成
**************************************************************************************/

BOOL MEM_LoadRom()
{
	BYTE*	p;
	int		i;

	TCHAR	szROM_DataBin[MAX_PATH];
	TCHAR	szROM_FlashBin[MAX_PATH];

	LoadString(g_hInstance, IDS_ROM_DATA_BIN,  szROM_DataBin,  MAX_PATH);
	LoadString(g_hInstance, IDS_ROM_FLASH_BIN, szROM_FlashBin, MAX_PATH);

	// Flash 镜象
	p = MAP_Append(szROM_FlashBin, TRUE);
	if (NULL == p) return FALSE;

	pFlash = p;

	// 2M ~ 4M 空间
	for (i = 4; i < 8; i++)
	{
		gMemPtr[i][0] = p;
		gMemMap[i]    = p;
		p += 0x80000;
	}

	// mask 镜象
	p = MAP_Append(szROM_DataBin, FALSE);
	if (NULL == p) return FALSE;

	// 4M ~ 8M 空间
	i = 8;
	while (i < 16)
	{
		gMemPtr[i][0] = p + data_map_table[i -  8] * 0x80000;
		gMemPtr[i][1] = p + data_map_table[i     ] * 0x80000;
		gMemPtr[i][2] = p + data_map_table[i +  8] * 0x80000;
		gMemPtr[i][3] = p + data_map_table[i + 16] * 0x80000;
		gMemMap[i]    = gMemPtr[i][0];
		i++;
	}

	// 8M ~ 12M, 12M ~ 16M 空间
	while (i < 24)
	{
		gMemPtr[i + 8][0] = gMemPtr[i][0] = p + data_map_table[i + 16] * 0x80000;
		gMemMap[i + 8]    = gMemMap[i]    = gMemPtr[i][0];
		i++;
	}

    // 复制启动代码
	memcpy(pMemory + 0x300, CONV_ADR(0xFFFF00), 0x100);

	return TRUE;
}

/**************************************************************************************
* 名    称: MEM_Destroy
* 功    能: 销毁内存
* 参    数: 无
* 返 回 值: 无
*
* 修改历史:
*   版本    日期     作者     改动内容和原因
*   ----------------------------------------------------
*   1.0   2004.4.8  孟凡贵    基本的功能完成
**************************************************************************************/
void MEM_Destroy()
{
	SC691_Destroy();
    MAP_Destroy();
    if (pMemory)
    {
        delete pMemory;
        pMemory = NULL;
    }
}
/**************************************************************************************
* 名    称: MEM_ReadByte
* 功    能: 读内存
* 参    数: 无,地址为   PHY_ADDR
* 返 回 值: 无,数据放在 DATABUS
*
* 修改历史:
*   版本    日期     作者     改动内容和原因
*   ----------------------------------------------------
*   1.0   2004.4.8  孟凡贵    基本的功能完成
**************************************************************************************/
//__forceinline
void MEM_ReadByte()
{
    __try
    {
// 读 FLASH
///////////////////////////////////////////////////////////////////////////////////////
        if (PHY_ADDR < dwFlashEndAdr && PHY_ADDR >= dwFlashStartAdr)
            DATABUS = FLS_Read(PHY_ADDR - dwFlashStartAdr);
///////////////////////////////////////////////////////////////////////////////////////
        else
            DATABUS = *CONV_ADR(PHY_ADDR);
    }

    __except(1)
    {
# ifdef		_DEBUG
        char    szErrMsg[128];
        MK_PHY_ADR(CPU.PPC, CPU.PC);
        sprintf(szErrMsg, "读无效地址:%08X\nPC=%04X(%06X) PB=%02X",
                PHY_ADDR,
                CPU.PC, CPU.PPC, GETREG(CR_PB));
		OutputDebugString(szErrMsg);
# endif
		DATABUS = 0;
    }
}

/**************************************************************************************
* 名    称: MEM_WriteByte
* 功    能: 写内存
* 参    数: 无,地址为 PHY_ADDR,数据放在 DATABUS
* 返 回 值: 无
*
* 修改历史:
*   版本    日期     作者     改动内容和原因
*   ----------------------------------------------------
*   1.0   2004.4.8  孟凡贵    基本的功能完成
**************************************************************************************/
//__forceinline
void MEM_WriteByte()
{
    __try
    {
// 写 FLASH
///////////////////////////////////////////////////////////////////////////////////////
		if (PHY_ADDR < dwFlashEndAdr && PHY_ADDR >= dwFlashStartAdr)
			FLS_Write(PHY_ADDR - dwFlashStartAdr, (BYTE)DATABUS);
///////////////////////////////////////////////////////////////////////////////////////
		else
			*CONV_ADR(PHY_ADDR) = (BYTE)DATABUS;
    }

    __except(1)
	{
        char    szErrMsg[128];
        MK_PHY_ADR(CPU.PPC, CPU.PC);
        sprintf(szErrMsg,
                "写无效地址:%08X\nPC=%04X(%06X) PB=%02X",
                PHY_ADDR,
                CPU.PC, CPU.PPC, GETREG(CR_PB));
		OutputDebugString(szErrMsg);
	}
}

/**************************************************************************************
                                   END   OF  FILE
**************************************************************************************/
