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

// 模式
# define    FLS_MODE_NORMAL             0
# define    FLS_MODE_BYTE_PROGRAM       1
# define    FLS_MODE_SOFTWARE_ID_ENTRY  2
# define    FLS_MODE_CFI_QUERY_ENTRY    3

extern      BYTE* pFlash;               // 在MEMORY.CPP中定义

BYTE        FLS_Mode;                   // 当前模式
BYTE        FLS_Cycle;                  // 命令周期
BYTE        FLS_Param[0x35];            // FLASH 参数

/**************************************************************************************
* 名    称: FLS_Init
* 功    能: FLASH初始化
* 参    数: 无
* 返 回 值: 无
*
* 修改历史:
*   版本    日期     作者     改动内容和原因
*   ----------------------------------------------------
*   1.0   2004.4.8  孟凡贵    基本的功能完成
**************************************************************************************/
void FLS_Init()
{
    FLS_Mode  = FLS_MODE_NORMAL;
    FLS_Cycle = 1;

    FLS_Param[0x10] = 0x51;
    FLS_Param[0x11] = 0x52;
    FLS_Param[0x12] = 0x59;

    FLS_Param[0x13] = 0x01;
    FLS_Param[0x14] = 0x07;

    FLS_Param[0x15] = 0x00;
    FLS_Param[0x16] = 0x00;

    FLS_Param[0x17] = 0x00;
    FLS_Param[0x18] = 0x00;

    FLS_Param[0x19] = 0x00;
    FLS_Param[0x1A] = 0x00;

    FLS_Param[0x1B] = 0x27;
    FLS_Param[0x1C] = 0x36;
    FLS_Param[0x1D] = 0x00;
    FLS_Param[0x1E] = 0x00;
    FLS_Param[0x1F] = 0x04;
    FLS_Param[0x20] = 0x00;
    FLS_Param[0x21] = 0x04;
    FLS_Param[0x22] = 0x06;
    FLS_Param[0x23] = 0x01;
    FLS_Param[0x24] = 0x00;
    FLS_Param[0x25] = 0x01;
    FLS_Param[0x26] = 0x01;

    FLS_Param[0x27] = 0x15;         // 2M

    FLS_Param[0x28] = 0x00;
    FLS_Param[0x29] = 0x00;
    FLS_Param[0x2A] = 0x00;
    FLS_Param[0x2B] = 0x00;
    FLS_Param[0x2C] = 0x02;
    FLS_Param[0x2D] = 0xFF;
    FLS_Param[0x2E] = 0x01;
    FLS_Param[0x2F] = 0x10;
    FLS_Param[0x30] = 0x00;
    FLS_Param[0x31] = 0x1F;
    FLS_Param[0x32] = 0x00;
    FLS_Param[0x33] = 0x00;
    FLS_Param[0x34] = 0x01;
}

/**************************************************************************************
* 名    称: FLS_Read
* 功    能: 读一个字节
* 参    数: adr
* 返 回 值: 数据
*
* 修改历史:
*   版本    日期     作者     改动内容和原因
*   ----------------------------------------------------
*   1.0   2004.4.8  孟凡贵    基本的功能完成
**************************************************************************************/
BYTE FLS_Read(DWORD adr)
{
    if ((FLS_MODE_NORMAL == FLS_Mode) || (FLS_MODE_BYTE_PROGRAM == FLS_Mode))
        return  pFlash[adr];
    else
        return  FLS_Param[adr];
}

/**************************************************************************************
* 名    称: FLS_Write
* 功    能: 写一个字节
* 参    数: adr  : 地址
*           data : 数据
* 返 回 值: 无
*
* 修改历史:
*   版本    日期     作者     改动内容和原因
*   ----------------------------------------------------
*   1.0   2004.4.8  孟凡贵    基本的功能完成
**************************************************************************************/
void FLS_Write(DWORD adr, BYTE data)
{
    switch  ( FLS_Cycle )
    {
        case 1:
            if ((0x5555 == adr) && (0xAA == data)) FLS_Cycle++;
            // Soft ID Exit/CDI Exit
            if (0xF0 == data)
                FLS_Mode = FLS_MODE_NORMAL;
            break;
        case 2:
        case 5:
            if ((0x2AAA == adr) && (0x55 == data)) FLS_Cycle++;
            break;
        case 3:
            if (0x5555 != adr) break;
            switch (data)
            {
                case 0xA0:
                    FLS_Mode  = FLS_MODE_BYTE_PROGRAM;
                    break;
                case 0x90:
                    FLS_Mode  = FLS_MODE_SOFTWARE_ID_ENTRY;
                    FLS_Cycle = 0;
                    break;
                case 0x98:
                    FLS_Mode  = FLS_MODE_CFI_QUERY_ENTRY;
                    FLS_Cycle = 0;
                    break;
                case 0xF0:      // Soft ID Exit/CDI Exit
                    FLS_Mode  = FLS_MODE_NORMAL;
                    FLS_Cycle = 0;
            }
            FLS_Cycle++;
            break;
        case 4:                 // Byte Program
            if (FLS_MODE_BYTE_PROGRAM == FLS_Mode)
            {
                pFlash[adr] = data;
                FLS_Mode  = FLS_MODE_NORMAL;
                FLS_Cycle = 1;
            }
            else if ((0x5555 == adr) && (0xAA == data)) FLS_Cycle++;
            break;
        case 6:
            switch (data)
            {
                case    0x30:   // Sector Erase
                    memset(pFlash+(adr & 0x1FF000), 0xFF, 0x1000);
                    break;
                case    0x50:   // Block Erase
                    memset(pFlash+(adr & 0x1F0000), 0xFF, 0x10000);
                    break;
                case    0x10:   // Chip Erase
                    memset(pFlash, 0xFF, 0x200000);
                    break;
            }
            FLS_Mode  = FLS_MODE_NORMAL;
            FLS_Cycle = 1;
    }
}

/**************************************************************************************
                                   END   OF  FILE
**************************************************************************************/