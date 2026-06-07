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

# include       "stdhdr.h"

# define        MK_PHY_ADR(p, l)    p = (CPU.BankMap[(l) >> 12]) | ((l) & 0xFFF)

void            MCU_LoadCode();
void            MCU_ReadByte();
void            MCU_WriteByte();
void            MCU_CheckInterrupt();

DWORD           DATABUS;                    // 数据总线
DWORD           LOG_ADDR;                   // 逻辑地址总线
DWORD           PHY_ADDR;                   // 物理地址总线
DWORD           CODE;                       // 操作码
DWORD           bMapIndex;                  // BANK 索引

// TIMER 计数器
DWORD           CNT_ST1  = 255;
DWORD           CNT_ST2  = 255;
DWORD           CNT_ST3  = 255;
DWORD           CNT_ST4  = 255;
DWORD           CNT_CT   = 255;
//DWORD			CNT_GTL  = 0;

BOOL            bWantInt      = FALSE;      // 有中断标志

CPU_REGISTER    CPU;

DWORD           ticks[256];

// 函数指针
void            (*AdrMode[256])();          // 寻址方式
void            (*Opcode[256])();           // 操作指令
void            (*IORead[0x300])();         // 读IO
void            (*IOWrite[0x300])();        // 写IO
void            (*ToggleCheckInt[2])();     // 检查中断
void            (*TogglePreCode[2])();      // 取指令

// 在 MEMORY.CPP 中定义
extern  BYTE*   pMemory;                    // RAM
extern  BYTE*   gMemMap[32];                // 内存映射表

// in main.cpp
extern  BOOL    bIsHalt;                    // 挂起标志
extern	BOOL	bIsSleep;					// 休眠标志
extern	DWORD   dwTotalTicks;               // 运行总周期数

// in lcd.cpp
extern	BOOL	bIsLcdPowerOff;				// LCD 开关

///////////////////////////////////////////////////////////////////////////////////////
///////////////////////////////////////////////////////////////////////////////////////
///////////////////////////////////////////////////////////////////////////////////////
///////////////////////////////////////////////////////////////////////////////////////

// 寻址方式

void    A_IMPLIED()
{
}

void    A_IMMEDIATE()
{
    LOG_ADDR = CPU.PC++;
}

void    A_ABS()
{
    DWORD           PHY_ADDR;
    MK_PHY_ADR(PHY_ADDR, CPU.PC);
    CPU.PC  += 2;
    LOG_ADDR = *(WORD*)CONV_ADR(PHY_ADDR);
}

void    A_RELATIVE()
{
    LOG_ADDR = CPU.PC++;
}

void    A_INDIRECT()
{
    DWORD           PHY_ADDR;
    MK_PHY_ADR(PHY_ADDR, CPU.PC);
    DATABUS  = *(WORD*)CONV_ADR(PHY_ADDR);
    MK_PHY_ADR(PHY_ADDR, DATABUS);
	LOG_ADDR = *(WORD*)CONV_ADR(PHY_ADDR);
}

void    A_ABSX()
{
    DWORD           PHY_ADDR;
    MK_PHY_ADR(PHY_ADDR, CPU.PC);
    CPU.PC   += 2;
    LOG_ADDR  = *(WORD*)CONV_ADR(PHY_ADDR);
    LOG_ADDR += CPU.X;
}

void    A_ABSY()
{
    DWORD           PHY_ADDR;
    MK_PHY_ADR(PHY_ADDR, CPU.PC);
    CPU.PC   += 2;
    LOG_ADDR  = *(WORD*)CONV_ADR(PHY_ADDR);
    LOG_ADDR += CPU.Y;
}

void    A_ZP()
{
    DWORD           PHY_ADDR;
    MK_PHY_ADR(PHY_ADDR, CPU.PC);
    CPU.PC++;
    LOG_ADDR = *CONV_ADR(PHY_ADDR);
}

void    A_ZPX()
{
    DWORD           PHY_ADDR;
    MK_PHY_ADR(PHY_ADDR, CPU.PC);
    CPU.PC++;
    LOG_ADDR  = *CONV_ADR(PHY_ADDR);
    LOG_ADDR += CPU.X;
    LOG_ADDR &= 0xFF;
}

void    A_ZPY()
{
    DWORD           PHY_ADDR;
    MK_PHY_ADR(PHY_ADDR, CPU.PC);
    CPU.PC++;
    LOG_ADDR  = *CONV_ADR(PHY_ADDR);
    LOG_ADDR += CPU.Y;
    LOG_ADDR &= 0xFF;
}

void    A_INDX()
{
    DWORD           PHY_ADDR;
    MK_PHY_ADR(PHY_ADDR, CPU.PC);
    CPU.PC++;
    LOG_ADDR  = *CONV_ADR(PHY_ADDR);
    LOG_ADDR += CPU.X;
    LOG_ADDR &= 0xFF;
    LOG_ADDR  = *(WORD*)(pMemory + LOG_ADDR);
}

void    A_INDY()
{
    DWORD           PHY_ADDR;
    MK_PHY_ADR(PHY_ADDR, CPU.PC);
    CPU.PC++;
    LOG_ADDR  = *CONV_ADR(PHY_ADDR);
    LOG_ADDR  = *(WORD*)(pMemory + LOG_ADDR);
    LOG_ADDR += CPU.Y;
}

///////////////////////////////////////////////////////////////////////////////////////
///////////////////////////////////////////////////////////////////////////////////////

// 操作指令

void    A_ADC()
{
    int     SUM;
    MCU_ReadByte();
    SUM  = CPU.A;
    SUM += DATABUS;
    SUM += CPU.P & 1;
    if (SUM > 0xFF) CPU.P |= 0x40;      else    CPU.P &= 0xBF;
    if (SUM > 0xFF) CPU.P |= 0x01;      else    CPU.P &= 0xFE;
    CPU.A = (BYTE)SUM;
    if (CPU.P & 0x08)   // 10进制
    {
        CPU.P &= 0xFE;
        if ((CPU.A & 0x0F) > 0x09) CPU.A += 0x06;
            if ((CPU.A & 0xF0) > 0x90)
            {
                CPU.A += 0x60;
                CPU.P |= 0x01;
            }
    }
    if (CPU.A) CPU.P &= 0xFD;           else CPU.P |= 0x02;
    if (CPU.A & 0x80) CPU.P |= 0x80;    else CPU.P &= 0x7F;
}

void    A_AND()
{
    MCU_ReadByte();
    CPU.A &= DATABUS;
    if (CPU.A) CPU.P &= 0xFD;           else CPU.P |= 0x02;
    if (CPU.A & 0x80) CPU.P |= 0x80;    else CPU.P &= 0x7F;
}

void    A_ASL()
{
    MCU_ReadByte();
    CPU.P = (CPU.P & 0xFE) | ((DATABUS >> 7) & 0x01);
    DATABUS <<= 1;
    DATABUS  &= 0xFF;
    MCU_WriteByte();
    if (DATABUS) CPU.P &= 0xFD;         else CPU.P |= 0x02;
    if (DATABUS & 0x80) CPU.P |= 0x80;  else CPU.P &= 0x7F;
}

void    A_ASLA()
{
    CPU.P  = (CPU.P & 0xFE) | ((CPU.A >> 7) & 0x01);
    CPU.A  = CPU.A << 1;
    CPU.A &= 0xFF;
    if (CPU.A) CPU.P &= 0xFD;           else CPU.P |= 0x02;
    if (CPU.A & 0x80) CPU.P |= 0x80;    else CPU.P &= 0x7F;
}

void    A_BBR0()
{
    DWORD   tmp;
    MCU_ReadByte();
    tmp     = *(DWORD*)(pMemory + DATABUS);
    MCU_ReadByte();
    if (!(tmp & 0x01))
    {
        CPU.PC += DATABUS;
        if (DATABUS > 0x7F) CPU.PC -= 0x100;
    }
}

void    A_BBR1()
{
    DWORD   tmp;
    MCU_ReadByte();
    tmp     = *(DWORD*)(pMemory + DATABUS);
    MCU_ReadByte();
    if (!(tmp & 0x02))
    {
        CPU.PC += DATABUS;
        if (DATABUS > 0x7F) CPU.PC -= 0x100;
    }
}

void    A_BBR2()
{
    DWORD   tmp;
    MCU_ReadByte();
    tmp     = *(DWORD*)(pMemory + DATABUS);
    MCU_ReadByte();
    if (!(tmp & 0x04))
    {
        CPU.PC += DATABUS;
        if (DATABUS > 0x7F) CPU.PC -= 0x100;
    }
}

void    A_BBR3()
{
    DWORD   tmp;
    MCU_ReadByte();
    tmp     = *(DWORD*)(pMemory + DATABUS);
    MCU_ReadByte();
    if (!(tmp & 0x08))
    {
        CPU.PC += DATABUS;
        if (DATABUS > 0x7F) CPU.PC -= 0x100;
    }
}

void    A_BBR4()
{
    DWORD   tmp;
    MCU_ReadByte();
    tmp     = *(DWORD*)(pMemory + DATABUS);
    MCU_ReadByte();
    if (!(tmp & 0x10))
    {
        CPU.PC += DATABUS;
        if (DATABUS > 0x7F) CPU.PC -= 0x100;
    }
}

void    A_BBR5()
{
    DWORD   tmp;
    MCU_ReadByte();
    tmp     = *(DWORD*)(pMemory + DATABUS);
    MCU_ReadByte();
    if (!(tmp & 0x20))
    {
        CPU.PC += DATABUS;
        if (DATABUS > 0x7F) CPU.PC -= 0x100;
    }
}

void    A_BBR6()
{
    DWORD   tmp;
    MCU_ReadByte();
    tmp     = *(DWORD*)(pMemory + DATABUS);
    MCU_ReadByte();
    if (!(tmp & 0x40))
    {
        CPU.PC += DATABUS;
        if (DATABUS > 0x7F) CPU.PC -= 0x100;
    }
}

void    A_BBR7()
{
    DWORD   tmp;
    MCU_ReadByte();
    tmp     = *(DWORD*)(pMemory + DATABUS);
    MCU_ReadByte();
    if (!(tmp & 0x80))
    {
        CPU.PC += DATABUS;
        if (DATABUS > 0x7F) CPU.PC -= 0x100;
    }
}

void    A_BBS0()
{
    DWORD   tmp;
    MCU_ReadByte();
    tmp     = *(DWORD*)(pMemory + DATABUS);
    MCU_ReadByte();
    if (tmp & 0x01)
    {
        CPU.PC += DATABUS;
        if (DATABUS > 0x7F) CPU.PC -= 0x100;
    }
}

void    A_BBS1()
{
    DWORD   tmp;
    MCU_ReadByte();
    tmp     = *(DWORD*)(pMemory + DATABUS);
    MCU_ReadByte();
    if (tmp & 0x02)
    {
        CPU.PC += DATABUS;
        if (DATABUS > 0x7F) CPU.PC -= 0x100;
    }
}

void    A_BBS2()
{
    DWORD   tmp;
    MCU_ReadByte();
    tmp     = *(DWORD*)(pMemory + DATABUS);
    MCU_ReadByte();
    if (tmp & 0x04)
    {
        CPU.PC += DATABUS;
        if (DATABUS > 0x7F) CPU.PC -= 0x100;
    }
}

void    A_BBS3()
{
    DWORD   tmp;
    MCU_ReadByte();
    tmp     = *(DWORD*)(pMemory + DATABUS);
    MCU_ReadByte();
    if (tmp & 0x08)
    {
        CPU.PC += DATABUS;
        if (DATABUS > 0x7F) CPU.PC -= 0x100;
    }
}

void    A_BBS4()
{
    DWORD   tmp;
    MCU_ReadByte();
    tmp     = *(DWORD*)(pMemory + DATABUS);
    MCU_ReadByte();
    if (tmp & 0x10)
    {
        CPU.PC += DATABUS;
        if (DATABUS > 0x7F) CPU.PC -= 0x100;
    }
}

void    A_BBS5()
{
    DWORD   tmp;
    MCU_ReadByte();
    tmp     = *(DWORD*)(pMemory + DATABUS);
    MCU_ReadByte();
    if (tmp & 0x20)
    {
        CPU.PC += DATABUS;
        if (DATABUS > 0x7F) CPU.PC -= 0x100;
    }
}

void    A_BBS6()
{
    DWORD   tmp;
    MCU_ReadByte();
    tmp     = *(DWORD*)(pMemory + DATABUS);
    MCU_ReadByte();
    if (tmp & 0x40)
    {
        CPU.PC += DATABUS;
        if (DATABUS > 0x7F) CPU.PC -= 0x100;
    }
}

void    A_BBS7()
{
    DWORD   tmp;
    MCU_ReadByte();
    tmp     = *(DWORD*)(pMemory + DATABUS);
    MCU_ReadByte();
    if (tmp & 0x80)
    {
        CPU.PC += DATABUS;
        if (DATABUS > 0x7F) CPU.PC -= 0x100;
    }
}

void    A_BCC()
{
    if (0 == (CPU.P & 0x01))
    {
        MCU_ReadByte();
        CPU.PC += DATABUS;
        if (DATABUS > 0x7F) CPU.PC -= 0x100;
    }
}

void    A_BCS()
{
    if (CPU.P & 0x01)
    {
        MCU_ReadByte();
        CPU.PC += DATABUS;
        if (DATABUS > 0x7F) CPU.PC -= 0x100;
    }
}

void    A_BEQ()
{
    if (CPU.P & 0x02)
    {
        MCU_ReadByte();
        CPU.PC += DATABUS;
        if (DATABUS > 0x7F) CPU.PC -= 0x100;
    }
}

void    A_BIT()
{
    MCU_ReadByte();
    if (DATABUS & CPU.A) CPU.P &= 0xFD; else CPU.P |= 0x02;
    CPU.P = (CPU.P & 0x3F) | (DATABUS & 0xC0);
}

void    A_BMI()
{
    if (CPU.P & 0x80)
    {
        MCU_ReadByte();
        CPU.PC += DATABUS;
        if (DATABUS > 0x7F) CPU.PC -= 0x100;
    }
}

void    A_BNE()
{
    if (0 == (CPU.P & 0x02))
    {
        MCU_ReadByte();
        CPU.PC += DATABUS;
        if (DATABUS > 0x7F) CPU.PC -= 0x100;
    }
}

void    A_BPL()
{
    if (0 == (CPU.P & 0x80))
    {
        MCU_ReadByte();
        CPU.PC += DATABUS;
        if (DATABUS > 0x7F) CPU.PC -= 0x100;
    }
}

void    A_BRA()
{
    MCU_ReadByte();
    CPU.PC += DATABUS;
    if (DATABUS > 0x7F) CPU.PC -= 0x100;
}

void    A_BRK()
{
//    char    szErrMsg[128];

    CPU.PC--;
    MK_PHY_ADR(CPU.PPC, CPU.PC);
//    sprintf(szErrMsg, "PC=%04X(%06X) PB=%02X", CPU.PC, CPU.PPC, GETREG(CR_PB));
//    MessageBox(NULL, szErrMsg, "程序跑飞!",MB_OK);
    MCU_Reset();
}

void    A_BVC()
{
    if (0 == (CPU.P & 0x40))
    {
        MCU_ReadByte();
        CPU.PC += DATABUS;
        if (DATABUS > 0x7F) CPU.PC -= 0x100;
    }
}

void    A_BVS()
{
    if (CPU.P & 0x40)
    {
        MCU_ReadByte();
        CPU.PC += DATABUS;
        if (DATABUS > 0x7F) CPU.PC -= 0x100;
    }
}

void    A_CLC()
{
    CPU.P &= 0xFE;
}

void    A_CLD()
{
    CPU.P &= 0xF7;
}

void    A_CLI()
{
    CPU.P &= 0xFB;
}

void    A_CLV()
{
    CPU.P &= 0xBF;
}

void    A_CMP()
{
    MCU_ReadByte();
    if (CPU.A + 0x100 - DATABUS > 0xFF) CPU.P |= 0x01; else CPU.P &= 0xFE;
    DATABUS = (CPU.A + 0x100 - DATABUS) & 0xFF;
    if (DATABUS) CPU.P &= 0xFD;         else CPU.P |= 0x02;
    if (DATABUS & 0x80) CPU.P |= 0x80;  else CPU.P &= 0x7F;
}

void    A_CPX()
{
    MCU_ReadByte();
    if (CPU.X + 0x100 - DATABUS > 0xFF) CPU.P |= 0x01; else CPU.P &= 0xFE;
    DATABUS = (CPU.X + 0x100 - DATABUS) & 0xFF;
    if (DATABUS) CPU.P &= 0xFD;         else CPU.P |= 0x02;
    if (DATABUS & 0x80) CPU.P |= 0x80;  else CPU.P &= 0x7F;
}

void    A_CPY()
{
    MCU_ReadByte();
    if (CPU.Y + 0x100 - DATABUS > 0xFF) CPU.P |= 0x01; else CPU.P &= 0xFE;
    DATABUS = (CPU.Y + 0x100 - DATABUS) & 0xFF;
    if (DATABUS) CPU.P &= 0xFD;         else CPU.P |= 0x02;
    if (DATABUS & 0x80) CPU.P |= 0x80;  else CPU.P &= 0x7F;
}

void    A_DEA()
{
    CPU.A--;
    CPU.A &= 0xFF;
    if (CPU.A) CPU.P &= 0xFD;           else CPU.P |= 0x02;
    if (CPU.A & 0x80) CPU.P |= 0x80;    else CPU.P &= 0x7F;
}

void    A_DEC()
{
    MCU_ReadByte();
    DATABUS--;
    MCU_WriteByte();
    if (DATABUS) CPU.P &= 0xFD;         else CPU.P |= 0x02;
    if (DATABUS & 0x80) CPU.P |= 0x80;  else CPU.P &= 0x7F;
}

void    A_DEX()
{
    CPU.X--;
    CPU.X &= 0xFF;
    if (CPU.X) CPU.P &= 0xFD;           else CPU.P |= 0x02;
    if (CPU.X & 0x80) CPU.P |= 0x80;    else CPU.P &= 0x7F;
}

void    A_DEY()
{
    CPU.Y--;
    CPU.Y &= 0xFF;
    if (CPU.Y) CPU.P &= 0xFD;           else CPU.P |= 0x02;
    if (CPU.Y & 0x80) CPU.P |= 0x80;    else CPU.P &= 0x7F;
}

void    A_EOR()
{
    MCU_ReadByte();
    CPU.A ^= DATABUS;
    if (CPU.A) CPU.P &= 0xFD;           else CPU.P |= 0x02;
    if (CPU.A & 0x80) CPU.P |= 0x80;    else CPU.P &= 0x7F;
}

void    A_INA()
{
    CPU.A++;
    CPU.A &= 0xFF;
    if (CPU.A) CPU.P &= 0xFD;           else CPU.P |= 0x02;
    if (CPU.A & 0x80) CPU.P |= 0x80;    else CPU.P &= 0x7F;
}

void    A_INC()
{
    MCU_ReadByte();
    DATABUS++;
    DATABUS &= 0xFF;
    MCU_WriteByte();
    if (DATABUS) CPU.P &= 0xFD;         else CPU.P |= 0x02;
    if (DATABUS & 0x80) CPU.P |= 0x80;  else CPU.P &= 0x7F;
}

void    A_INX()
{
    CPU.X++;
    CPU.X &= 0xFF;
    if (CPU.X) CPU.P &= 0xFD;           else CPU.P |= 0x02;
    if (CPU.X & 0x80) CPU.P |= 0x80;    else CPU.P &= 0x7F;
}

void    A_INY()
{
    CPU.Y++;
    CPU.Y &= 0xFF;
    if (CPU.Y) CPU.P &= 0xFD;           else CPU.P |= 0x02;
    if (CPU.Y & 0x80) CPU.P |= 0x80;    else CPU.P &= 0x7F;
}

void    A_JMP()
{
    CPU.PC = LOG_ADDR;
}

void    A_JSR()
{
    DWORD   TMP_ADDR = CPU.PC;
    CPU.PC = LOG_ADDR;
    TMP_ADDR--;
    CPU.S -= 2;
    *(WORD*)(pMemory + CPU.S + 1) = (WORD)TMP_ADDR;
}

void    A_LDA()
{
    MCU_ReadByte();
    CPU.A = DATABUS;
    if (CPU.A) CPU.P &= 0xFD;           else CPU.P |= 0x02;
    if (CPU.A & 0x80) CPU.P |= 0x80;    else CPU.P &= 0x7F;
}

void    A_LDX()
{
    MCU_ReadByte();
    CPU.X = DATABUS;
    if (CPU.X) CPU.P &= 0xFD;           else CPU.P |= 0x02;
    if (CPU.X & 0x80) CPU.P |= 0x80;    else CPU.P &= 0x7F;
}

void    A_LDY()
{
    MCU_ReadByte();
    CPU.Y = DATABUS;
    if (CPU.Y) CPU.P &= 0xFD;           else CPU.P |= 0x02;
    if (CPU.Y & 0x80) CPU.P |= 0x80;    else CPU.P &= 0x7F;
}

void    A_LSR()
{
    MCU_ReadByte();
    CPU.P = (CPU.P & 0xFE) | (DATABUS & 0x01);
    DATABUS >>= 1;
    MCU_WriteByte();
    if (DATABUS) CPU.P &= 0xFD;         else CPU.P |= 0x02;
    if (DATABUS & 0x80) CPU.P |= 0x80;  else CPU.P &= 0x7F;
}

void    A_LSRA()
{
    CPU.P = (CPU.P & 0xFE) | (CPU.A & 0x01);
    CPU.A >>= 1;
    if (CPU.A) CPU.P &= 0xFD;           else CPU.P |= 0x02;
    if (CPU.A & 0x80) CPU.P |= 0x80;    else CPU.P &= 0x7F;
}

void    A_NOP()
{
}

void    A_ORA()
{
    MCU_ReadByte();
    CPU.A |= DATABUS;
    if (CPU.A) CPU.P &= 0xFD;           else CPU.P |= 0x02;
    if (CPU.A & 0x80) CPU.P |= 0x80;    else CPU.P &= 0x7F;
}

void    A_PHA()
{
    *(pMemory + CPU.S--) = (BYTE)CPU.A;
}

void    A_PHP()
{
    *(pMemory + CPU.S--) = (BYTE)CPU.P;
}

void    A_PHX()
{
    *(pMemory + CPU.S--) = (BYTE)CPU.X;
}

void    A_PHY()
{
    *(pMemory + CPU.S--) = (BYTE)CPU.Y;
}

void    A_PLA()
{
    CPU.S++;
    CPU.A    = *(pMemory + CPU.S);
    if (CPU.A) CPU.P &= 0xFD;           else CPU.P |= 0x02;
    if (CPU.A & 0x80) CPU.P |= 0x80;    else CPU.P &= 0x7F;
}

void    A_PLP()
{
    CPU.S++;
    CPU.P = *(pMemory + CPU.S);// | 0x20;
}

void    A_PLX()
{
    CPU.S++;
    CPU.X    = *(pMemory + CPU.S);
    if (CPU.X) CPU.P &= 0xFD;           else CPU.P |= 0x02;
    if (CPU.X & 0x80) CPU.P |= 0x80;    else CPU.P &= 0x7F;
}

void    A_PLY()
{
    CPU.S++;
    CPU.Y    = *(pMemory + CPU.S);
    if (CPU.Y) CPU.P &= 0xFD;           else CPU.P |= 0x02;
    if (CPU.Y & 0x80) CPU.P |= 0x80;    else CPU.P &= 0x7F;
}

void    A_ROL()
{
    DWORD   TMP_DATA;
    MCU_ReadByte();
    TMP_DATA  = CPU.P & 0x01;
    CPU.P     = (CPU.P & 0xFE) | ((DATABUS >> 7) & 0x01);
    DATABUS <<= 1;
    DATABUS  |= TMP_DATA;
    MCU_WriteByte();
    if (DATABUS) CPU.P &= 0xFD;         else CPU.P |= 0x02;
    if (DATABUS & 0x80) CPU.P |= 0x80;  else CPU.P &= 0x7F;
}

void    A_ROLA()
{
    DWORD   TMP_DATA;
    TMP_DATA = CPU.P & 0x01;
    CPU.P    = (CPU.P & 0xFE) | ((CPU.A >> 7) & 0x01);
    CPU.A  <<= 1;
    CPU.A   &= 0xFF;
    CPU.A   |= TMP_DATA;
    if (CPU.A) CPU.P &= 0xFD;           else CPU.P |= 0x02;
    if (CPU.A & 0x80) CPU.P |= 0x80;    else CPU.P &= 0x7F;
}

void    A_ROR()
{
    DWORD   TMP_DATA;
    MCU_ReadByte();
    TMP_DATA  = (CPU.P & 0x01);
    CPU.P     = (CPU.P & 0xFE) | (DATABUS & 0x01);
    DATABUS >>= 1;
    if (TMP_DATA) DATABUS |= 0x80;
    MCU_WriteByte();
    if (DATABUS) CPU.P &= 0xFD;         else CPU.P |= 0x02;
    if (DATABUS & 0x80) CPU.P |= 0x80;  else CPU.P &= 0x7F;
}

void    A_RORA()
{
    DWORD   TMP_DATA;
    TMP_DATA = (CPU.P & 0x01);
    CPU.P    = (CPU.P & 0xFE) | (CPU.A & 0x01);
    CPU.A  >>= 1;
    if (TMP_DATA) CPU.A |= 0x80;
    if (CPU.A) CPU.P &= 0xFD;           else CPU.P |= 0x02;
    if (CPU.A & 0x80) CPU.P |= 0x80;    else CPU.P &= 0x7F;
}

void    A_RTI()
{
    DWORD   TMP_DATA;
    TMP_DATA = *(DWORD*)(pMemory + CPU.S + 1);
    CPU.P    = (BYTE)TMP_DATA;
    CPU.PC   = (WORD)(TMP_DATA >> 8);
    CPU.S   += 3;
}

void    A_RTS()
{
    CPU.PC = *(WORD*)(pMemory + CPU.S + 1) + 1;
    CPU.S += 2;
}

void    A_SBC()
{
    int     SUM;
    DWORD   TMP_DATA;
    MCU_ReadByte();
    DATABUS ^= 0xFF;
    TMP_DATA = (CPU.P & 0x01);
    SUM      = ((char) CPU.A) + ((char)DATABUS) + (TMP_DATA << 4);
    if ((SUM > 0x7F) || (SUM < -0x80)) CPU.P |= 0x40; else CPU.P &= 0xBF;
    SUM      = CPU.A + DATABUS + TMP_DATA;
    if (SUM > 0xFF) CPU.P |= 0x01;      else CPU.P &= 0xFE;
    CPU.A    = (BYTE)SUM;
    if (CPU.P & 0x08)
    {
        CPU.A -= 0x66;
        CPU.A &= 0xFF;
        CPU.P &= 0xFE;
        if ((CPU.A & 0x0F) > 0x09) CPU.A += 0x06;
        if ((CPU.A & 0xF0) > 0x90)
        {
            CPU.A += 0x60;
            CPU.A &= 0xFF;
            CPU.P |= 0x01;
        }
    }
    if (CPU.A) CPU.P &= 0xFD;           else CPU.P |= 0x02;
    if (CPU.A & 0x80) CPU.P |= 0x80;    else CPU.P &= 0x7F;
}

void    A_SEC()
{
    CPU.P |= 0x01;
}

void    A_SED()
{
    CPU.P |= 0x08;
}

void    A_SEI()
{
    CPU.P |= 0x04;
}

void    A_STA()
{
    DATABUS = CPU.A;
    MCU_WriteByte();
}

void    A_STX()
{
    DATABUS = CPU.X;
    MCU_WriteByte();
}

void    A_STY()
{
    DATABUS = CPU.Y;
    MCU_WriteByte();
}

void    A_STZ()
{
    DATABUS = 0;
    MCU_WriteByte();
}

void    A_TAX()
{
    CPU.X = CPU.A;
    if (CPU.X) CPU.P &= 0xFD;           else CPU.P |= 0x02;
    if (CPU.X & 0x80) CPU.P |= 0x80;    else CPU.P &= 0x7F;
}

void    A_TAY()
{
    CPU.Y = CPU.A;
    if (CPU.Y) CPU.P &= 0xFD;           else CPU.P |= 0x02;
    if (CPU.Y & 0x80) CPU.P |= 0x80;    else CPU.P &= 0x7F;
}

void    A_TSX()
{
    CPU.X = CPU.S & 0xFF;
    if (CPU.X) CPU.P &= 0xFD;           else CPU.P |= 0x02;
    if (CPU.X & 0x80) CPU.P |= 0x80;    else CPU.P &= 0x7F;
}

void    A_TXA()
{
    CPU.A = CPU.X;
    if (CPU.A) CPU.P &= 0xFD;           else CPU.P |= 0x02;
    if (CPU.A & 0x80) CPU.P |= 0x80;    else CPU.P &= 0x7F;
}

void    A_TXS()
{
    CPU.S = CPU.X | 0x100;
}

void    A_TYA()
{
    CPU.A = CPU.Y;
    if (CPU.Y) CPU.P &= 0xFD;           else CPU.P |= 0x02;
    if (CPU.Y & 0x80) CPU.P |= 0x80;    else CPU.P &= 0x7F;
}

///////////////////////////////////////////////////////////////////////////////////////
///////////////////////////////////////////////////////////////////////////////////////

// IO 读操作

void    R_DEFAULT()
{
    DATABUS = *CONV_ADR(PHY_ADDR);
}

void    R_DATA1()
{
    DWORD   adr = *(DWORD*)(pMemory + CR_ADDR1L) & 0x00FFFFFF;

// 读 FLASH
///////////////////////////////////////////////////////////////////////////////////////
    if (adr < dwFlashEndAdr && adr >= dwFlashStartAdr)
        DATABUS = FLS_Read(adr - dwFlashStartAdr);
///////////////////////////////////////////////////////////////////////////////////////
    else
        DATABUS = *CONV_ADR(adr);

    if (0 == GETBIT(CR_INCR, BT_INC1)) return;
    GETREG(CR_ADDR1L)++;
    if (0 == GETREG(CR_ADDR1L))
    {
        GETREG(CR_ADDR1M)++;
        if (0 == GETREG(CR_ADDR1M))
            GETREG(CR_ADDR1H)++;
    }
}

void    R_DATA2()
{
    DWORD   adr = *(DWORD*)(pMemory + CR_ADDR2L) & 0x00FFFFFF;

// 读 FLASH
///////////////////////////////////////////////////////////////////////////////////////
    if (adr < dwFlashEndAdr && adr >= dwFlashStartAdr)
        DATABUS = FLS_Read(adr - dwFlashStartAdr);
///////////////////////////////////////////////////////////////////////////////////////
    else
        DATABUS = *CONV_ADR(adr);

    if (0 == GETBIT(CR_INCR, BT_INC2)) return;
    GETREG(CR_ADDR2L)++;
    if (0 == GETREG(CR_ADDR2L))
    {
        GETREG(CR_ADDR2M)++;
        if (0 == GETREG(CR_ADDR2M))
            GETREG(CR_ADDR2H)++;
    }
}

void    R_DATA3()
{
    DWORD   adr = *(DWORD*)(pMemory + CR_ADDR3L) & 0x00FFFFFF;

// 读 FLASH
///////////////////////////////////////////////////////////////////////////////////////
    if (adr < dwFlashEndAdr && adr >= dwFlashStartAdr)
        DATABUS = FLS_Read(adr - dwFlashStartAdr);
///////////////////////////////////////////////////////////////////////////////////////
    else
        DATABUS = *CONV_ADR(adr);

    if (0 == GETBIT(CR_INCR, BT_INC3)) return;
    GETREG(CR_ADDR3L)++;
    if (0 == GETREG(CR_ADDR3L))
    {
        GETREG(CR_ADDR3M)++;
        if (0 == GETREG(CR_ADDR4M))
            GETREG(CR_ADDR3H)++;
    }
}

void    R_DATA4()
{
    DWORD   adr = *(DWORD*)(pMemory + CR_ADDR4L) & 0x00FFFFFF;

// 读 FLASH
///////////////////////////////////////////////////////////////////////////////////////
    if (adr < dwFlashEndAdr && adr >= dwFlashStartAdr)
        DATABUS = FLS_Read(adr - dwFlashStartAdr);
///////////////////////////////////////////////////////////////////////////////////////
    else
        DATABUS = *CONV_ADR(adr);

    if (0 == GETBIT(CR_INCR, BT_INC4)) return;
    GETREG(CR_ADDR4L)++;
    if (0 == GETREG(CR_ADDR4L))
    {
        GETREG(CR_ADDR4M)++;
        if (0 == GETREG(CR_ADDR4M))
            GETREG(CR_ADDR4H)++;
    }
}

void    R_BKSEL()
{
    DATABUS = bMapIndex;
}

void    R_BKADRL()
{
    DATABUS  = CPU.BankMap[bMapIndex] >> 12;
    DATABUS &= 0xFF;
}

void    R_BKADRH()
{
    DATABUS  = CPU.BankMap[bMapIndex] >> 20;
    DATABUS &= 0xFF;
}

// 2004.9.24  不读Halt 标志
void    R_SYSCON()
{
    DATABUS = *CONV_ADR(PHY_ADDR) & 0xF7;
}

void    R_UCON1()
{
    DATABUS = *CONV_ADR(PHY_ADDR);
}

void    R_SBUF()
{
    DATABUS = *CONV_ADR(PHY_ADDR);
}

///////////////////////////////////////////////////////////////////////////////////////
///////////////////////////////////////////////////////////////////////////////////////
// IO 写操作

void    W_DEFAULT()
{
	SETREG(PHY_ADDR, (BYTE)DATABUS);
}

void    W_DATA1()
{
    DWORD   adr = *(DWORD*)(pMemory + CR_ADDR1L) & 0x00FFFFFF;

// 写 FLASH
///////////////////////////////////////////////////////////////////////////////////////
    if (adr < dwFlashEndAdr && adr >= dwFlashStartAdr)
        FLS_Write(adr - dwFlashStartAdr, (BYTE)DATABUS);
///////////////////////////////////////////////////////////////////////////////////////
    else
        *CONV_ADR(adr) = (BYTE)DATABUS;

    if (0 == GETBIT(CR_INCR, BT_INC1)) return;
    GETREG(CR_ADDR1L)++;
    if (0 == GETREG(CR_ADDR1L))
    {
        GETREG(CR_ADDR1M)++;
        if (0 == GETREG(CR_ADDR1M))
            GETREG(CR_ADDR1H)++;
    }
}

void    W_DATA2()
{
    DWORD   adr = *(DWORD*)(pMemory + CR_ADDR2L) & 0x00FFFFFF;

// 写 FLASH
///////////////////////////////////////////////////////////////////////////////////////
	if (adr < dwFlashEndAdr && adr >= dwFlashStartAdr)
		FLS_Write(adr - dwFlashStartAdr, (BYTE)DATABUS);
///////////////////////////////////////////////////////////////////////////////////////
    else
        *CONV_ADR(adr) = (BYTE)DATABUS;

    if (0 == GETBIT(CR_INCR, BT_INC2)) return;
    GETREG(CR_ADDR2L)++;
    if (0 == GETREG(CR_ADDR2L))
    {
        GETREG(CR_ADDR2M)++;
        if (0 == GETREG(CR_ADDR2M))
            GETREG(CR_ADDR2H)++;
    }
}

void    W_DATA3()
{
    DWORD   adr = *(DWORD*)(pMemory + CR_ADDR3L) & 0x00FFFFFF;

// 写 FLASH
///////////////////////////////////////////////////////////////////////////////////////
    if (adr < dwFlashEndAdr && adr >= dwFlashStartAdr)
        FLS_Write(adr - dwFlashStartAdr, (BYTE)DATABUS);
///////////////////////////////////////////////////////////////////////////////////////
    else
        *CONV_ADR(adr) = (BYTE)DATABUS;

    if (0 == GETBIT(CR_INCR, BT_INC3)) return;
    GETREG(CR_ADDR3L)++;
    if (0 == GETREG(CR_ADDR3L))
    {
        GETREG(CR_ADDR3M)++;
        if (0 == GETREG(CR_ADDR4M))
            GETREG(CR_ADDR3H)++;
    }
}

void    W_DATA4()
{
    DWORD   adr = *(DWORD*)(pMemory + CR_ADDR4L) & 0x00FFFFFF;

// 写 FLASH
///////////////////////////////////////////////////////////////////////////////////////
    if (adr < dwFlashEndAdr && adr >= dwFlashStartAdr)
        FLS_Write(adr - dwFlashStartAdr, (BYTE)DATABUS);
///////////////////////////////////////////////////////////////////////////////////////
    else
        *CONV_ADR(adr) = (BYTE)DATABUS;

    if (0 == GETBIT(CR_INCR, BT_INC4)) return;
    GETREG(CR_ADDR4L)++;
    if (0 == GETREG(CR_ADDR4L))
    {
        GETREG(CR_ADDR4M)++;
        if (0 == GETREG(CR_ADDR4M))
            GETREG(CR_ADDR4H)++;
    }
}

void    W_BKSEL()
{
    bMapIndex = DATABUS;
}

void    W_BKADRL()
{
    DATABUS &= 0xFF;
    CPU.BankMap[bMapIndex] &= 0x00F00000;
    CPU.BankMap[bMapIndex] |= DATABUS << 12;
}

void    W_BKADRH()
{
    DATABUS &= 0xF;
    CPU.BankMap[bMapIndex] &= 0x000FF000;
    CPU.BankMap[bMapIndex] |= DATABUS << 20;
}

void    W_ISR()
{
    *(pMemory + PHY_ADDR) &= (BYTE) DATABUS;
}

void    W_TISR()
{
    *(pMemory + PHY_ADDR) &= (BYTE) DATABUS;
}

void    W_SYSCON()
{
    if (DATABUS & 0x08) // halt
        bIsHalt = TRUE;
	if (DATABUS & 0x40)	// OSCSTP
		bIsSleep = TRUE;
	else
		bIsSleep = FALSE;

	SETREG(CR_SYSCON, (BYTE)DATABUS);
}

void	W_LCDCON()
{
	if (DATABUS & 0x80)
	{
		bIsLcdPowerOff = FALSE;
	}
	else
	{
		bIsLcdPowerOff = TRUE;
	}
	SETREG(CR_LCDCON, (BYTE)DATABUS);
}

void    W_UCON1()
{
    W_DEFAULT();
}

void    W_SBUF()
{
    W_DEFAULT();
}

///////////////////////////////////////////////////////////////////////////////////////
///////////////////////////////////////////////////////////////////////////////////////
///////////////////////////////////////////////////////////////////////////////////////
///////////////////////////////////////////////////////////////////////////////////////

void    Junk()
{
}

/**************************************************************************************
* 名    称: MCU_SetIOEntryR
* 功    能: 设置读IO入口
* 参    数: IO   : IO 地址
*           pIOR : 函数指针
* 返 回 值: 无
*
* 修改历史:
*   版本    日期     作者     改动内容和原因
*   ----------------------------------------------------
*   1.0   2004.4.8  孟凡贵    基本的功能完成
**************************************************************************************/
void    MCU_SetIOEntryR(DWORD IO, void(*pIOR)())
{
    IORead[IO] = pIOR;
}

/**************************************************************************************
* 名    称: MCU_SetIOEntryW
* 功    能: 设置写IO入口
* 参    数: IO   : IO 地址
*           pIOW : 函数指针
* 返 回 值: 无
*
* 修改历史:
*   版本    日期     作者     改动内容和原因
*   ----------------------------------------------------
*   1.0   2004.4.8  孟凡贵    基本的功能完成
**************************************************************************************/
void    MCU_SetIOEntryW(DWORD IO, void(*pIOW)())
{
    IOWrite[IO] = pIOW;
}

/**************************************************************************************
* 名    称: MCU_LoadCode
* 功    能: 初始化指令表
* 参    数: 无
* 返 回 值: 无
*
* 修改历史:
*   版本    日期     作者     改动内容和原因
*   ----------------------------------------------------
*   1.0   2004.4.8  孟凡贵    基本的功能完成
**************************************************************************************/
void MCU_LoadCode()
{
    ToggleCheckInt[0] = Junk;
    ToggleCheckInt[1] = MCU_CheckInterrupt;

    ticks[0x00] = 7; Opcode[0x00] = A_BRK;  AdrMode[0x00] = A_IMPLIED;
    ticks[0x01] = 6; Opcode[0x01] = A_ORA;  AdrMode[0x01] = A_INDX;
    ticks[0x02] = 2; Opcode[0x02] = A_BRK;  AdrMode[0x02] = A_IMPLIED;
    ticks[0x03] = 2; Opcode[0x03] = A_BRK;  AdrMode[0x03] = A_IMPLIED;
    ticks[0x04] = 3; Opcode[0x04] = A_BRK;  AdrMode[0x04] = A_IMPLIED;
    ticks[0x05] = 3; Opcode[0x05] = A_ORA;  AdrMode[0x05] = A_ZP;
    ticks[0x06] = 5; Opcode[0x06] = A_ASL;  AdrMode[0x06] = A_ZP;
    ticks[0x07] = 2; Opcode[0x07] = A_BRK;  AdrMode[0x07] = A_IMPLIED;
    ticks[0x08] = 3; Opcode[0x08] = A_PHP;  AdrMode[0x08] = A_IMPLIED;
    ticks[0x09] = 3; Opcode[0x09] = A_ORA;  AdrMode[0x09] = A_IMMEDIATE;
    ticks[0x0A] = 2; Opcode[0x0A] = A_ASLA; AdrMode[0x0A] = A_IMPLIED;
    ticks[0x0B] = 2; Opcode[0x0B] = A_BRK;  AdrMode[0x0B] = A_IMPLIED;
    ticks[0x0C] = 4; Opcode[0x0C] = A_BRK;  AdrMode[0x0C] = A_IMPLIED;
    ticks[0x0D] = 4; Opcode[0x0D] = A_ORA;  AdrMode[0x0D] = A_ABS;
    ticks[0x0E] = 6; Opcode[0x0E] = A_ASL;  AdrMode[0x0E] = A_ABS;
    ticks[0x0F] = 2; Opcode[0x0F] = A_BBR0; AdrMode[0x0F] = A_RELATIVE;
    ticks[0x10] = 2; Opcode[0x10] = A_BPL;  AdrMode[0x10] = A_RELATIVE;
    ticks[0x11] = 5; Opcode[0x11] = A_ORA;  AdrMode[0x11] = A_INDY;
    ticks[0x12] = 3; Opcode[0x12] = A_BRK;  AdrMode[0x12] = A_IMPLIED;
    ticks[0x13] = 2; Opcode[0x13] = A_BRK;  AdrMode[0x13] = A_IMPLIED;
    ticks[0x14] = 3; Opcode[0x14] = A_BRK;  AdrMode[0x14] = A_IMPLIED;
    ticks[0x15] = 4; Opcode[0x15] = A_ORA;  AdrMode[0x15] = A_ZPX;
    ticks[0x16] = 6; Opcode[0x16] = A_ASL;  AdrMode[0x16] = A_ZPX;
    ticks[0x17] = 2; Opcode[0x17] = A_BRK;  AdrMode[0x17] = A_IMPLIED;
    ticks[0x18] = 2; Opcode[0x18] = A_CLC;  AdrMode[0x18] = A_IMPLIED;
    ticks[0x19] = 4; Opcode[0x19] = A_ORA;  AdrMode[0x19] = A_ABSY;
    ticks[0x1A] = 2; Opcode[0x1A] = A_INA;  AdrMode[0x1A] = A_IMPLIED;
    ticks[0x1B] = 2; Opcode[0x1B] = A_BRK;  AdrMode[0x1B] = A_IMPLIED;
    ticks[0x1C] = 4; Opcode[0x1C] = A_BRK;  AdrMode[0x1C] = A_IMPLIED;
    ticks[0x1D] = 4; Opcode[0x1D] = A_ORA;  AdrMode[0x1D] = A_ABSX;
    ticks[0x1E] = 7; Opcode[0x1E] = A_ASL;  AdrMode[0x1E] = A_ABSX;
    ticks[0x1F] = 2; Opcode[0x1F] = A_BBR1; AdrMode[0x1F] = A_RELATIVE;
    ticks[0x20] = 6; Opcode[0x20] = A_JSR;  AdrMode[0x20] = A_ABS;
    ticks[0x21] = 6; Opcode[0x21] = A_AND;  AdrMode[0x21] = A_INDX;
    ticks[0x22] = 2; Opcode[0x22] = A_BRK;  AdrMode[0x22] = A_IMPLIED;
    ticks[0x23] = 2; Opcode[0x23] = A_BRK;  AdrMode[0x23] = A_IMPLIED;
    ticks[0x24] = 3; Opcode[0x24] = A_BIT;  AdrMode[0x24] = A_ZP;
    ticks[0x25] = 3; Opcode[0x25] = A_AND;  AdrMode[0x25] = A_ZP;
    ticks[0x26] = 5; Opcode[0x26] = A_ROL;  AdrMode[0x26] = A_ZP;
    ticks[0x27] = 2; Opcode[0x27] = A_BRK;  AdrMode[0x27] = A_IMPLIED;
    ticks[0x28] = 4; Opcode[0x28] = A_PLP;  AdrMode[0x28] = A_IMPLIED;
    ticks[0x29] = 3; Opcode[0x29] = A_AND;  AdrMode[0x29] = A_IMMEDIATE;
    ticks[0x2A] = 2; Opcode[0x2A] = A_ROLA; AdrMode[0x2A] = A_IMPLIED;
    ticks[0x2B] = 2; Opcode[0x2B] = A_BRK;  AdrMode[0x2B] = A_IMPLIED;
    ticks[0x2C] = 4; Opcode[0x2C] = A_BIT;  AdrMode[0x2C] = A_ABS;
    ticks[0x2D] = 4; Opcode[0x2D] = A_AND;  AdrMode[0x2D] = A_ABS;
    ticks[0x2E] = 6; Opcode[0x2E] = A_ROL;  AdrMode[0x2E] = A_ABS;
    ticks[0x2F] = 2; Opcode[0x2F] = A_BBR2; AdrMode[0x2F] = A_RELATIVE;
    ticks[0x30] = 2; Opcode[0x30] = A_BMI;  AdrMode[0x30] = A_RELATIVE;
    ticks[0x31] = 5; Opcode[0x31] = A_AND;  AdrMode[0x31] = A_INDY;
    ticks[0x32] = 3; Opcode[0x32] = A_BRK;  AdrMode[0x32] = A_IMPLIED;
    ticks[0x33] = 2; Opcode[0x33] = A_BRK;  AdrMode[0x33] = A_IMPLIED;
    ticks[0x34] = 4; Opcode[0x34] = A_BIT;  AdrMode[0x34] = A_ZPX;
    ticks[0x35] = 4; Opcode[0x35] = A_AND;  AdrMode[0x35] = A_ZPX;
    ticks[0x36] = 6; Opcode[0x36] = A_ROL;  AdrMode[0x36] = A_ZPX;
    ticks[0x37] = 2; Opcode[0x37] = A_BRK;  AdrMode[0x37] = A_IMPLIED;
    ticks[0x38] = 2; Opcode[0x38] = A_SEC;  AdrMode[0x38] = A_IMPLIED;
    ticks[0x39] = 4; Opcode[0x39] = A_AND;  AdrMode[0x39] = A_ABSY;
    ticks[0x3A] = 2; Opcode[0x3A] = A_DEA;  AdrMode[0x3A] = A_IMPLIED;
    ticks[0x3B] = 2; Opcode[0x3B] = A_BRK;  AdrMode[0x3B] = A_IMPLIED;
    ticks[0x3C] = 4; Opcode[0x3C] = A_BIT;  AdrMode[0x3C] = A_ABSX;
    ticks[0x3D] = 4; Opcode[0x3D] = A_AND;  AdrMode[0x3D] = A_ABSX;
    ticks[0x3E] = 7; Opcode[0x3E] = A_ROL;  AdrMode[0x3E] = A_ABSX;
    ticks[0x3F] = 2; Opcode[0x3F] = A_BBR3; AdrMode[0x3F] = A_RELATIVE;
    ticks[0x40] = 6; Opcode[0x40] = A_RTI;  AdrMode[0x40] = A_IMPLIED;
    ticks[0x41] = 6; Opcode[0x41] = A_EOR;  AdrMode[0x41] = A_INDX;
    ticks[0x42] = 2; Opcode[0x42] = A_BRK;  AdrMode[0x42] = A_IMPLIED;
    ticks[0x43] = 2; Opcode[0x43] = A_BRK;  AdrMode[0x43] = A_IMPLIED;
    ticks[0x44] = 2; Opcode[0x44] = A_BRK;  AdrMode[0x44] = A_IMPLIED;
    ticks[0x45] = 3; Opcode[0x45] = A_EOR;  AdrMode[0x45] = A_ZP;
    ticks[0x46] = 5; Opcode[0x46] = A_LSR;  AdrMode[0x46] = A_ZP;
    ticks[0x47] = 2; Opcode[0x47] = A_BRK;  AdrMode[0x47] = A_IMPLIED;
    ticks[0x48] = 3; Opcode[0x48] = A_PHA;  AdrMode[0x48] = A_IMPLIED;
    ticks[0x49] = 3; Opcode[0x49] = A_EOR;  AdrMode[0x49] = A_IMMEDIATE;
    ticks[0x4A] = 2; Opcode[0x4A] = A_LSRA; AdrMode[0x4A] = A_IMPLIED;
    ticks[0x4B] = 2; Opcode[0x4B] = A_BRK;  AdrMode[0x4B] = A_IMPLIED;
    ticks[0x4C] = 3; Opcode[0x4C] = A_JMP;  AdrMode[0x4C] = A_ABS;
    ticks[0x4D] = 4; Opcode[0x4D] = A_EOR;  AdrMode[0x4D] = A_ABS;
    ticks[0x4E] = 6; Opcode[0x4E] = A_LSR;  AdrMode[0x4E] = A_ABS;
    ticks[0x4F] = 2; Opcode[0x4F] = A_BBR4; AdrMode[0x4F] = A_RELATIVE;
    ticks[0x50] = 2; Opcode[0x50] = A_BVC;  AdrMode[0x50] = A_RELATIVE;
    ticks[0x51] = 5; Opcode[0x51] = A_EOR;  AdrMode[0x51] = A_INDY;
    ticks[0x52] = 3; Opcode[0x52] = A_BRK;  AdrMode[0x52] = A_IMPLIED;
    ticks[0x53] = 2; Opcode[0x53] = A_BRK;  AdrMode[0x53] = A_IMPLIED;
    ticks[0x54] = 2; Opcode[0x54] = A_BRK;  AdrMode[0x54] = A_IMPLIED;
    ticks[0x55] = 4; Opcode[0x55] = A_EOR;  AdrMode[0x55] = A_ZPX;
    ticks[0x56] = 6; Opcode[0x56] = A_LSR;  AdrMode[0x56] = A_ZPX;
    ticks[0x57] = 2; Opcode[0x57] = A_BRK;  AdrMode[0x57] = A_IMPLIED;
    ticks[0x58] = 2; Opcode[0x58] = A_CLI;  AdrMode[0x58] = A_IMPLIED;
    ticks[0x59] = 4; Opcode[0x59] = A_EOR;  AdrMode[0x59] = A_ABSY;
    ticks[0x5A] = 3; Opcode[0x5A] = A_PHY;  AdrMode[0x5A] = A_IMPLIED;
    ticks[0x5B] = 2; Opcode[0x5B] = A_BRK;  AdrMode[0x5B] = A_IMPLIED;
    ticks[0x5C] = 2; Opcode[0x5C] = A_BRK;  AdrMode[0x5C] = A_IMPLIED;
    ticks[0x5D] = 4; Opcode[0x5D] = A_EOR;  AdrMode[0x5D] = A_ABSX;
    ticks[0x5E] = 7; Opcode[0x5E] = A_LSR;  AdrMode[0x5E] = A_ABSX;
    ticks[0x5F] = 2; Opcode[0x5F] = A_BBR5; AdrMode[0x5F] = A_RELATIVE;
    ticks[0x60] = 6; Opcode[0x60] = A_RTS;  AdrMode[0x60] = A_IMPLIED;
    ticks[0x61] = 6; Opcode[0x61] = A_ADC;  AdrMode[0x61] = A_INDX;
    ticks[0x62] = 2; Opcode[0x62] = A_BRK;  AdrMode[0x62] = A_IMPLIED;
    ticks[0x63] = 2; Opcode[0x63] = A_BRK;  AdrMode[0x63] = A_IMPLIED;
    ticks[0x64] = 3; Opcode[0x64] = A_STZ;  AdrMode[0x64] = A_ZP;
    ticks[0x65] = 3; Opcode[0x65] = A_ADC;  AdrMode[0x65] = A_ZP;
    ticks[0x66] = 5; Opcode[0x66] = A_ROR;  AdrMode[0x66] = A_ZP;
    ticks[0x67] = 2; Opcode[0x67] = A_BRK;  AdrMode[0x67] = A_IMPLIED;
    ticks[0x68] = 4; Opcode[0x68] = A_PLA;  AdrMode[0x68] = A_IMPLIED;
    ticks[0x69] = 3; Opcode[0x69] = A_ADC;  AdrMode[0x69] = A_IMMEDIATE;
    ticks[0x6A] = 2; Opcode[0x6A] = A_RORA; AdrMode[0x6A] = A_IMPLIED;
    ticks[0x6B] = 2; Opcode[0x6B] = A_BRK;  AdrMode[0x6B] = A_IMPLIED;
    ticks[0x6C] = 5; Opcode[0x6C] = A_JMP;  AdrMode[0x6C] = A_INDIRECT;
    ticks[0x6D] = 4; Opcode[0x6D] = A_ADC;  AdrMode[0x6D] = A_ABS;
    ticks[0x6E] = 6; Opcode[0x6E] = A_ROR;  AdrMode[0x6E] = A_ABS;
    ticks[0x6F] = 2; Opcode[0x6F] = A_BBR6; AdrMode[0x6F] = A_RELATIVE;
    ticks[0x70] = 2; Opcode[0x70] = A_BVS;  AdrMode[0x70] = A_RELATIVE;
    ticks[0x71] = 5; Opcode[0x71] = A_ADC;  AdrMode[0x71] = A_INDY;
    ticks[0x72] = 3; Opcode[0x72] = A_BRK;  AdrMode[0x72] = A_IMPLIED;
    ticks[0x73] = 2; Opcode[0x73] = A_BRK;  AdrMode[0x73] = A_IMPLIED;
    ticks[0x74] = 4; Opcode[0x74] = A_STZ;  AdrMode[0x74] = A_ZPX;
    ticks[0x75] = 4; Opcode[0x75] = A_ADC;  AdrMode[0x75] = A_ZPX;
    ticks[0x76] = 6; Opcode[0x76] = A_ROR;  AdrMode[0x76] = A_ZPX;
    ticks[0x77] = 2; Opcode[0x77] = A_BRK;  AdrMode[0x77] = A_IMPLIED;
    ticks[0x78] = 2; Opcode[0x78] = A_SEI;  AdrMode[0x78] = A_IMPLIED;
    ticks[0x79] = 4; Opcode[0x79] = A_ADC;  AdrMode[0x79] = A_ABSY;
    ticks[0x7A] = 4; Opcode[0x7A] = A_PLY;  AdrMode[0x7A] = A_IMPLIED;
    ticks[0x7B] = 2; Opcode[0x7B] = A_BRK;  AdrMode[0x7B] = A_IMPLIED;
    ticks[0x7C] = 6; Opcode[0x7C] = A_BRK;  AdrMode[0x7C] = A_IMPLIED;
    ticks[0x7D] = 4; Opcode[0x7D] = A_ADC;  AdrMode[0x7D] = A_ABSX;
    ticks[0x7E] = 7; Opcode[0x7E] = A_ROR;  AdrMode[0x7E] = A_ABSX;
    ticks[0x7F] = 2; Opcode[0x7F] = A_BBR7; AdrMode[0x7F] = A_RELATIVE;
    ticks[0x80] = 3; Opcode[0x80] = A_BRA;  AdrMode[0x80] = A_RELATIVE;
    ticks[0x81] = 6; Opcode[0x81] = A_STA;  AdrMode[0x81] = A_INDX;
    ticks[0x82] = 2; Opcode[0x82] = A_BRK;  AdrMode[0x82] = A_IMPLIED;
    ticks[0x83] = 2; Opcode[0x83] = A_BRK;  AdrMode[0x83] = A_IMPLIED;
    ticks[0x84] = 2; Opcode[0x84] = A_STY;  AdrMode[0x84] = A_ZP;
    ticks[0x85] = 2; Opcode[0x85] = A_STA;  AdrMode[0x85] = A_ZP;
    ticks[0x86] = 2; Opcode[0x86] = A_STX;  AdrMode[0x86] = A_ZP;
    ticks[0x87] = 2; Opcode[0x87] = A_BRK;  AdrMode[0x87] = A_IMPLIED;
    ticks[0x88] = 2; Opcode[0x88] = A_DEY;  AdrMode[0x88] = A_IMPLIED;
    ticks[0x89] = 2; Opcode[0x89] = A_BIT;  AdrMode[0x89] = A_IMMEDIATE;
    ticks[0x8A] = 2; Opcode[0x8A] = A_TXA;  AdrMode[0x8A] = A_IMPLIED;
    ticks[0x8B] = 2; Opcode[0x8B] = A_BRK;  AdrMode[0x8B] = A_IMPLIED;
    ticks[0x8C] = 4; Opcode[0x8C] = A_STY;  AdrMode[0x8C] = A_ABS;
    ticks[0x8D] = 4; Opcode[0x8D] = A_STA;  AdrMode[0x8D] = A_ABS;
    ticks[0x8E] = 4; Opcode[0x8E] = A_STX;  AdrMode[0x8E] = A_ABS;
    ticks[0x8F] = 2; Opcode[0x8F] = A_BBS0; AdrMode[0x8F] = A_RELATIVE;
    ticks[0x90] = 2; Opcode[0x90] = A_BCC;  AdrMode[0x90] = A_RELATIVE;
    ticks[0x91] = 6; Opcode[0x91] = A_STA;  AdrMode[0x91] = A_INDY;
    ticks[0x92] = 3; Opcode[0x92] = A_BRK;  AdrMode[0x92] = A_IMPLIED;
    ticks[0x93] = 2; Opcode[0x93] = A_BRK;  AdrMode[0x93] = A_IMPLIED;
    ticks[0x94] = 4; Opcode[0x94] = A_STY;  AdrMode[0x94] = A_ZPX;
    ticks[0x95] = 4; Opcode[0x95] = A_STA;  AdrMode[0x95] = A_ZPX;
    ticks[0x96] = 4; Opcode[0x96] = A_STX;  AdrMode[0x96] = A_ZPY;
    ticks[0x97] = 2; Opcode[0x97] = A_BRK;  AdrMode[0x97] = A_IMPLIED;
    ticks[0x98] = 2; Opcode[0x98] = A_TYA;  AdrMode[0x98] = A_IMPLIED;
    ticks[0x99] = 5; Opcode[0x99] = A_STA;  AdrMode[0x99] = A_ABSY;
    ticks[0x9A] = 2; Opcode[0x9A] = A_TXS;  AdrMode[0x9A] = A_IMPLIED;
    ticks[0x9B] = 2; Opcode[0x9B] = A_BRK;  AdrMode[0x9B] = A_IMPLIED;
    ticks[0x9C] = 4; Opcode[0x9C] = A_STZ;  AdrMode[0x9C] = A_ABS;
    ticks[0x9D] = 5; Opcode[0x9D] = A_STA;  AdrMode[0x9D] = A_ABSX;
    ticks[0x9E] = 5; Opcode[0x9E] = A_STZ;  AdrMode[0x9E] = A_ABSX;
    ticks[0x9F] = 2; Opcode[0x9F] = A_BBS1; AdrMode[0x9F] = A_RELATIVE;
    ticks[0xA0] = 3; Opcode[0xA0] = A_LDY;  AdrMode[0xA0] = A_IMMEDIATE;
    ticks[0xA1] = 6; Opcode[0xA1] = A_LDA;  AdrMode[0xA1] = A_INDX;
    ticks[0xA2] = 3; Opcode[0xA2] = A_LDX;  AdrMode[0xA2] = A_IMMEDIATE;
    ticks[0xA3] = 2; Opcode[0xA3] = A_BRK;  AdrMode[0xA3] = A_IMPLIED;
    ticks[0xA4] = 3; Opcode[0xA4] = A_LDY;  AdrMode[0xA4] = A_ZP;
    ticks[0xA5] = 3; Opcode[0xA5] = A_LDA;  AdrMode[0xA5] = A_ZP;
    ticks[0xA6] = 3; Opcode[0xA6] = A_LDX;  AdrMode[0xA6] = A_ZP;
    ticks[0xA7] = 2; Opcode[0xA7] = A_BRK;  AdrMode[0xA7] = A_IMPLIED;
    ticks[0xA8] = 2; Opcode[0xA8] = A_TAY;  AdrMode[0xA8] = A_IMPLIED;
    ticks[0xA9] = 3; Opcode[0xA9] = A_LDA;  AdrMode[0xA9] = A_IMMEDIATE;
    ticks[0xAA] = 2; Opcode[0xAA] = A_TAX;  AdrMode[0xAA] = A_IMPLIED;
    ticks[0xAB] = 2; Opcode[0xAB] = A_BRK;  AdrMode[0xAB] = A_IMPLIED;
    ticks[0xAC] = 4; Opcode[0xAC] = A_LDY;  AdrMode[0xAC] = A_ABS;
    ticks[0xAD] = 4; Opcode[0xAD] = A_LDA;  AdrMode[0xAD] = A_ABS;
    ticks[0xAE] = 4; Opcode[0xAE] = A_LDX;  AdrMode[0xAE] = A_ABS;
    ticks[0xAF] = 2; Opcode[0xAF] = A_BBS2; AdrMode[0xAF] = A_RELATIVE;
    ticks[0xB0] = 2; Opcode[0xB0] = A_BCS;  AdrMode[0xB0] = A_RELATIVE;
    ticks[0xB1] = 5; Opcode[0xB1] = A_LDA;  AdrMode[0xB1] = A_INDY;
    ticks[0xB2] = 3; Opcode[0xB2] = A_BRK;  AdrMode[0xB2] = A_IMPLIED;
    ticks[0xB3] = 2; Opcode[0xB3] = A_BRK;  AdrMode[0xB3] = A_IMPLIED;
    ticks[0xB4] = 4; Opcode[0xB4] = A_LDY;  AdrMode[0xB4] = A_ZPX;
    ticks[0xB5] = 4; Opcode[0xB5] = A_LDA;  AdrMode[0xB5] = A_ZPX;
    ticks[0xB6] = 4; Opcode[0xB6] = A_LDX;  AdrMode[0xB6] = A_ZPY;
    ticks[0xB7] = 2; Opcode[0xB7] = A_BRK;  AdrMode[0xB7] = A_IMPLIED;
    ticks[0xB8] = 2; Opcode[0xB8] = A_CLV;  AdrMode[0xB8] = A_IMPLIED;
    ticks[0xB9] = 4; Opcode[0xB9] = A_LDA;  AdrMode[0xB9] = A_ABSY;
    ticks[0xBA] = 2; Opcode[0xBA] = A_TSX;  AdrMode[0xBA] = A_IMPLIED;
    ticks[0xBB] = 2; Opcode[0xBB] = A_BRK;  AdrMode[0xBB] = A_IMPLIED;
    ticks[0xBC] = 4; Opcode[0xBC] = A_LDY;  AdrMode[0xBC] = A_ABSX;
    ticks[0xBD] = 4; Opcode[0xBD] = A_LDA;  AdrMode[0xBD] = A_ABSX;
    ticks[0xBE] = 4; Opcode[0xBE] = A_LDX;  AdrMode[0xBE] = A_ABSY;
    ticks[0xBF] = 2; Opcode[0xBF] = A_BBS3; AdrMode[0xBF] = A_RELATIVE;
    ticks[0xC0] = 3; Opcode[0xC0] = A_CPY;  AdrMode[0xC0] = A_IMMEDIATE;
    ticks[0xC1] = 6; Opcode[0xC1] = A_CMP;  AdrMode[0xC1] = A_INDX;
    ticks[0xC2] = 2; Opcode[0xC2] = A_BRK;  AdrMode[0xC2] = A_IMPLIED;
    ticks[0xC3] = 2; Opcode[0xC3] = A_BRK;  AdrMode[0xC3] = A_IMPLIED;
    ticks[0xC4] = 3; Opcode[0xC4] = A_CPY;  AdrMode[0xC4] = A_ZP;
    ticks[0xC5] = 3; Opcode[0xC5] = A_CMP;  AdrMode[0xC5] = A_ZP;
    ticks[0xC6] = 5; Opcode[0xC6] = A_DEC;  AdrMode[0xC6] = A_ZP;
    ticks[0xC7] = 2; Opcode[0xC7] = A_BRK;  AdrMode[0xC7] = A_IMPLIED;
    ticks[0xC8] = 2; Opcode[0xC8] = A_INY;  AdrMode[0xC8] = A_IMPLIED;
    ticks[0xC9] = 3; Opcode[0xC9] = A_CMP;  AdrMode[0xC9] = A_IMMEDIATE;
    ticks[0xCA] = 2; Opcode[0xCA] = A_DEX;  AdrMode[0xCA] = A_IMPLIED;
    ticks[0xCB] = 2; Opcode[0xCB] = A_BRK;  AdrMode[0xCB] = A_IMPLIED;
    ticks[0xCC] = 4; Opcode[0xCC] = A_CPY;  AdrMode[0xCC] = A_ABS;
    ticks[0xCD] = 4; Opcode[0xCD] = A_CMP;  AdrMode[0xCD] = A_ABS;
    ticks[0xCE] = 6; Opcode[0xCE] = A_DEC;  AdrMode[0xCE] = A_ABS;
    ticks[0xCF] = 2; Opcode[0xCF] = A_BBS4; AdrMode[0xCF] = A_RELATIVE;
    ticks[0xD0] = 2; Opcode[0xD0] = A_BNE;  AdrMode[0xD0] = A_RELATIVE;
    ticks[0xD1] = 5; Opcode[0xD1] = A_CMP;  AdrMode[0xD1] = A_INDY;
    ticks[0xD2] = 3; Opcode[0xD2] = A_BRK;  AdrMode[0xD2] = A_IMPLIED;
    ticks[0xD3] = 2; Opcode[0xD3] = A_BRK;  AdrMode[0xD3] = A_IMPLIED;
    ticks[0xD4] = 2; Opcode[0xD4] = A_BRK;  AdrMode[0xD4] = A_IMPLIED;
    ticks[0xD5] = 4; Opcode[0xD5] = A_CMP;  AdrMode[0xD5] = A_ZPX;
    ticks[0xD6] = 6; Opcode[0xD6] = A_DEC;  AdrMode[0xD6] = A_ZPX;
    ticks[0xD7] = 2; Opcode[0xD7] = A_BRK;  AdrMode[0xD7] = A_IMPLIED;
    ticks[0xD8] = 2; Opcode[0xD8] = A_CLD;  AdrMode[0xD8] = A_IMPLIED;
    ticks[0xD9] = 4; Opcode[0xD9] = A_CMP;  AdrMode[0xD9] = A_ABSY;
    ticks[0xDA] = 3; Opcode[0xDA] = A_PHX;  AdrMode[0xDA] = A_IMPLIED;
    ticks[0xDB] = 2; Opcode[0xDB] = A_BRK;  AdrMode[0xDB] = A_IMPLIED;
    ticks[0xDC] = 2; Opcode[0xDC] = A_BRK;  AdrMode[0xDC] = A_IMPLIED;
    ticks[0xDD] = 4; Opcode[0xDD] = A_CMP;  AdrMode[0xDD] = A_ABSX;
    ticks[0xDE] = 7; Opcode[0xDE] = A_DEC;  AdrMode[0xDE] = A_ABSX;
    ticks[0xDF] = 2; Opcode[0xDF] = A_BBS5; AdrMode[0xDF] = A_RELATIVE;
    ticks[0xE0] = 3; Opcode[0xE0] = A_CPX;  AdrMode[0xE0] = A_IMMEDIATE;
    ticks[0xE1] = 6; Opcode[0xE1] = A_SBC;  AdrMode[0xE1] = A_INDX;
    ticks[0xE2] = 2; Opcode[0xE2] = A_BRK;  AdrMode[0xE2] = A_IMPLIED;
    ticks[0xE3] = 2; Opcode[0xE3] = A_BRK;  AdrMode[0xE3] = A_IMPLIED;
    ticks[0xE4] = 3; Opcode[0xE4] = A_CPX;  AdrMode[0xE4] = A_ZP;
    ticks[0xE5] = 3; Opcode[0xE5] = A_SBC;  AdrMode[0xE5] = A_ZP;
    ticks[0xE6] = 5; Opcode[0xE6] = A_INC;  AdrMode[0xE6] = A_ZP;
    ticks[0xE7] = 2; Opcode[0xE7] = A_BRK;  AdrMode[0xE7] = A_IMPLIED;
    ticks[0xE8] = 2; Opcode[0xE8] = A_INX;  AdrMode[0xE8] = A_IMPLIED;
    ticks[0xE9] = 3; Opcode[0xE9] = A_SBC;  AdrMode[0xE9] = A_IMMEDIATE;
    ticks[0xEA] = 2; Opcode[0xEA] = A_NOP;  AdrMode[0xEA] = A_IMPLIED;
    ticks[0xEB] = 2; Opcode[0xEB] = A_BRK;  AdrMode[0xEB] = A_IMPLIED;
    ticks[0xEC] = 4; Opcode[0xEC] = A_CPX;  AdrMode[0xEC] = A_ABS;
    ticks[0xED] = 4; Opcode[0xED] = A_SBC;  AdrMode[0xED] = A_ABS;
    ticks[0xEE] = 6; Opcode[0xEE] = A_INC;  AdrMode[0xEE] = A_ABS;
    ticks[0xEF] = 2; Opcode[0xEF] = A_BBS6; AdrMode[0xEF] = A_RELATIVE;
    ticks[0xF0] = 2; Opcode[0xF0] = A_BEQ;  AdrMode[0xF0] = A_RELATIVE;
    ticks[0xF1] = 5; Opcode[0xF1] = A_SBC;  AdrMode[0xF1] = A_INDY;
    ticks[0xF2] = 3; Opcode[0xF2] = A_BRK;  AdrMode[0xF2] = A_IMPLIED;
    ticks[0xF3] = 2; Opcode[0xF3] = A_BRK;  AdrMode[0xF3] = A_IMPLIED;
    ticks[0xF4] = 2; Opcode[0xF4] = A_BRK;  AdrMode[0xF4] = A_IMPLIED;
    ticks[0xF5] = 4; Opcode[0xF5] = A_SBC;  AdrMode[0xF5] = A_ZPX;
    ticks[0xF6] = 6; Opcode[0xF6] = A_INC;  AdrMode[0xF6] = A_ZPX;
    ticks[0xF7] = 2; Opcode[0xF7] = A_BRK;  AdrMode[0xF7] = A_IMPLIED;
    ticks[0xF8] = 2; Opcode[0xF8] = A_SED;  AdrMode[0xF8] = A_IMPLIED;
    ticks[0xF9] = 4; Opcode[0xF9] = A_SBC;  AdrMode[0xF9] = A_ABSY;
    ticks[0xFA] = 4; Opcode[0xFA] = A_PLX;  AdrMode[0xFA] = A_IMPLIED;
    ticks[0xFB] = 2; Opcode[0xFB] = A_BRK;  AdrMode[0xFB] = A_IMPLIED;
    ticks[0xFC] = 2; Opcode[0xFC] = A_BRK;  AdrMode[0xFC] = A_IMPLIED;
    ticks[0xFD] = 4; Opcode[0xFD] = A_SBC;  AdrMode[0xFD] = A_ABSX;
    ticks[0xFE] = 7; Opcode[0xFE] = A_INC;  AdrMode[0xFE] = A_ABSX;
    ticks[0xFF] = 2; Opcode[0xFF] = A_BBS7; AdrMode[0xFF] = A_RELATIVE;

    for (int lp = 0; lp < 0x300; lp++)
    {
        IORead[lp]  = R_DEFAULT;
        IOWrite[lp] = W_DEFAULT;
    }

    IORead[CR_DATA1      ] = R_DATA1;
    IORead[CR_DATA2      ] = R_DATA2;
    IORead[CR_DATA3      ] = R_DATA3;
    IORead[CR_DATA4      ] = R_DATA4;
    IORead[CR_ISR        ] = R_DEFAULT;
    IORead[CR_TISR       ] = R_DEFAULT;
    IORead[CR_SPH1LH     ] = R_DEFAULT;
    IORead[CR_SPH2LH     ] = R_DEFAULT;
    IORead[CR_SBUF       ] = R_SBUF;
    IORead[CR_URISR      ] = R_DEFAULT;
    IORead[CR_SMCDATA    ] = R_DEFAULT;
    IORead[CR_SMCISR     ] = R_DEFAULT;
    IORead[CR_BKSEL      ] = R_BKSEL;
    IORead[CR_BKADRL     ] = R_BKADRL;
    IORead[CR_BKADRH     ] = R_BKADRH;
    IORead[CR_BDMCTL     ] = R_DEFAULT;

    IORead[CR_MACPT1L    ] = R_DEFAULT;
    IORead[CR_MACPT2L    ] = R_DEFAULT;
    IORead[CR_ACCUH      ] = R_DEFAULT;
    IORead[CR_ACCUM      ] = R_DEFAULT;
    IORead[CR_ACCUL      ] = R_DEFAULT;
    IORead[CR_ACCU16L1   ] = R_DEFAULT;
    IORead[CR_ACCU16L2   ] = R_DEFAULT;
    IORead[CR_DATA1LG    ] = R_DEFAULT;
    IORead[CR_DATA2LG    ] = R_DEFAULT;
    IORead[CR_MACPT1H    ] = R_DEFAULT;
    IORead[CR_MACPT2H    ] = R_DEFAULT;
    IORead[CR_IRCNT      ] = R_DEFAULT;
    IORead[CR_IRCRCL     ] = R_DEFAULT;
    IORead[CR_IRCRCH     ] = R_DEFAULT;
    IORead[CR_SPH3LH     ] = R_DEFAULT;
    IORead[CR_SPH4LH     ] = R_DEFAULT;

    IORead[CR_SYSCON     ] = R_SYSCON;
    IORead[CR_CPUCLK     ] = R_DEFAULT;
    IORead[CR_OSCK       ] = R_DEFAULT;
    IORead[CR_GLBCTL     ] = R_DEFAULT;
    IORead[CR_KEYCON2    ] = R_DEFAULT;
    IORead[CR_DACVOL     ] = R_DEFAULT;
    IORead[CR_RESERVED0  ] = R_DEFAULT;
    IORead[CR_INCR       ] = R_DEFAULT;
    IORead[CR_ADDR1L     ] = R_DEFAULT;
    IORead[CR_ADDR1M     ] = R_DEFAULT;
    IORead[CR_ADDR1H     ] = R_DEFAULT;
    IORead[CR_ADDR2L     ] = R_DEFAULT;
    IORead[CR_ADDR2M     ] = R_DEFAULT;
    IORead[CR_ADDR2H     ] = R_DEFAULT;
    IORead[CR_ADDR3L     ] = R_DEFAULT;
    IORead[CR_ADDR3M     ] = R_DEFAULT;
    IORead[CR_ADDR3H     ] = R_DEFAULT;
    IORead[CR_ADDR4L     ] = R_DEFAULT;
    IORead[CR_ADDR4M     ] = R_DEFAULT;
    IORead[CR_ADDR4H     ] = R_DEFAULT;
    IORead[CR_PI         ] = R_DEFAULT;
    IORead[CR_PIR        ] = R_DEFAULT;
    IORead[CR_PIWK       ] = R_DEFAULT;
    IORead[CR_PIMODE     ] = R_DEFAULT;
    IORead[CR_PA         ] = R_DEFAULT;
    IORead[CR_PAR        ] = R_DEFAULT;
    IORead[CR_PADR       ] = R_DEFAULT;
    IORead[CR_PB         ] = R_DEFAULT;
    IORead[CR_PBR        ] = R_DEFAULT;
    IORead[CR_PBDR       ] = R_DEFAULT;
    IORead[CR_PO         ] = R_DEFAULT;
    IORead[CR_LCDCON     ] = R_DEFAULT;
    IORead[CR_LCDBRT     ] = R_DEFAULT;
    IORead[CR_LCDMODE    ] = R_DEFAULT;
    IORead[CR_LCDRES     ] = R_DEFAULT;
    IORead[CR_GTCON      ] = R_DEFAULT;
    IORead[CR_GTCTL      ] = R_DEFAULT;
    IORead[CR_GTCTH      ] = R_DEFAULT;
    IORead[CR_STCON      ] = R_DEFAULT;
    IORead[CR_ST1LD      ] = R_DEFAULT;
    IORead[CR_ST2LD      ] = R_DEFAULT;
    IORead[CR_ST3LD      ] = R_DEFAULT;
    IORead[CR_ST4LD      ] = R_DEFAULT;
    IORead[CR_MTLD       ] = R_DEFAULT;
    IORead[CR_ML1D       ] = R_DEFAULT;
    IORead[CR_ML2D       ] = R_DEFAULT;
    IORead[CR_STCTCON    ] = R_DEFAULT;
    IORead[CR_CTLD       ] = R_DEFAULT;
    IORead[CR_ALMMIN     ] = R_DEFAULT;
    IORead[CR_ALMHR      ] = R_DEFAULT;
    IORead[CR_ALMDAYL    ] = R_DEFAULT;
    IORead[CR_ALMDAYH    ] = R_DEFAULT;
    IORead[CR_RTCSEC     ] = R_DEFAULT;
    IORead[CR_RTCMIN     ] = R_DEFAULT;
    IORead[CR_RTCHR      ] = R_DEFAULT;
    IORead[CR_RTCDAYL    ] = R_DEFAULT;
    IORead[CR_RTCDAYH    ] = R_DEFAULT;
    IORead[CR_PIIE       ] = R_DEFAULT;
    IORead[CR_IER        ] = R_DEFAULT;
    IORead[CR_TIER       ] = R_DEFAULT;
    IORead[CR_EXTAC1     ] = R_DEFAULT;
    IORead[CR_EXTAC2     ] = R_DEFAULT;
    IORead[CR_PWMVOL     ] = R_DEFAULT;
    IORead[CR_AUDCON     ] = R_DEFAULT;
    IORead[CR_LBCTL1     ] = R_DEFAULT;
    IORead[CR_LBCTL2     ] = R_DEFAULT;
    IORead[CR_BRLDL      ] = R_DEFAULT;
    IORead[CR_BRLDH      ] = R_DEFAULT;
    IORead[CR_URCON1     ] = R_UCON1;
    IORead[CR_URCON2     ] = R_DEFAULT;
    IORead[CR_SMCCLK0    ] = R_DEFAULT;
    IORead[CR_SMCBLK1    ] = R_DEFAULT;
    IORead[CR_SMCCON1    ] = R_DEFAULT;
    IORead[CR_SMCCON2    ] = R_DEFAULT;
    IORead[CR_SMCCON3    ] = R_DEFAULT;
    IORead[CR_SMCCLK     ] = R_DEFAULT;
    IORead[CR_SMCCMRP    ] = R_DEFAULT;
    IORead[CR_KEYCON1    ] = R_DEFAULT;
    IORead[CR_KEYCODE    ] = R_DEFAULT;
    IORead[CR_TEST       ] = R_DEFAULT;

    IORead[CR_MACPT1L_2  ] = R_DEFAULT;
    IORead[CR_MACPT2L_2  ] = R_DEFAULT;
    IORead[CR_ACCH16H1_2 ] = R_DEFAULT;
    IORead[CR_ACCH16H_2  ] = R_DEFAULT;
    IORead[CR_ACCH_2     ] = R_DEFAULT;
    IORead[CR_ACCM_2     ] = R_DEFAULT;
    IORead[CR_ACCL_2     ] = R_DEFAULT;
    IORead[CR_DATA1LG_2  ] = R_DEFAULT;
    IORead[CR_DATA2LG_2  ] = R_DEFAULT;
    IORead[CR_MACPT1H_2  ] = R_DEFAULT;
    IORead[CR_MACPT2H_2  ] = R_DEFAULT;
    IORead[CR_IRCNT_2    ] = R_DEFAULT;
    IORead[CR_IRCRCL_2   ] = R_DEFAULT;
    IORead[CR_IRCRCH_2   ] = R_DEFAULT;
    IORead[CR_SPH3LH_2   ] = R_DEFAULT;
    IORead[CR_SPH4LH_2   ] = R_DEFAULT;

    IORead[CR_MACCTL     ] = R_DEFAULT;
    IORead[CR_MACRPT     ] = R_DEFAULT;
    IORead[CR_PH1PH2     ] = R_DEFAULT;

    IOWrite[CR_DATA1     ] = W_DATA1;
    IOWrite[CR_DATA2     ] = W_DATA2;
    IOWrite[CR_DATA3     ] = W_DATA3;
    IOWrite[CR_DATA4     ] = W_DATA4;
    IOWrite[CR_ISR       ] = W_ISR;
    IOWrite[CR_TISR      ] = W_TISR;
    IOWrite[CR_SPH1LH    ] = W_DEFAULT;
    IOWrite[CR_SPH2LH    ] = W_DEFAULT;
    IOWrite[CR_SBUF      ] = W_SBUF;
    IOWrite[CR_URISR     ] = W_DEFAULT;
    IOWrite[CR_SMCDATA   ] = W_DEFAULT;
    IOWrite[CR_SMCISR    ] = W_DEFAULT;
    IOWrite[CR_BKSEL     ] = W_BKSEL;
    IOWrite[CR_BKADRL    ] = W_BKADRL;
    IOWrite[CR_BKADRH    ] = W_BKADRH;
    IOWrite[CR_BDMCTL    ] = W_DEFAULT;

    IOWrite[CR_MACPT1L   ] = W_DEFAULT;
    IOWrite[CR_MACPT2L   ] = W_DEFAULT;
    IOWrite[CR_ACCUH     ] = W_DEFAULT;
    IOWrite[CR_ACCUM     ] = W_DEFAULT;
    IOWrite[CR_ACCUL     ] = W_DEFAULT;
    IOWrite[CR_ACCU16L1  ] = W_DEFAULT;
    IOWrite[CR_ACCU16L2  ] = W_DEFAULT;
    IOWrite[CR_DATA1LG   ] = W_DEFAULT;
    IOWrite[CR_DATA2LG   ] = W_DEFAULT;
    IOWrite[CR_MACPT1H   ] = W_DEFAULT;
    IOWrite[CR_MACPT2H   ] = W_DEFAULT;
    IOWrite[CR_IRCNT     ] = W_DEFAULT;
    IOWrite[CR_IRCRCL    ] = W_DEFAULT;
    IOWrite[CR_IRCRCH    ] = W_DEFAULT;
    IOWrite[CR_SPH3LH    ] = W_DEFAULT;
    IOWrite[CR_SPH4LH    ] = W_DEFAULT;

    IOWrite[CR_SYSCON    ] = W_SYSCON;
    IOWrite[CR_CPUCLK    ] = W_DEFAULT;
    IOWrite[CR_OSCK      ] = W_DEFAULT;
    IOWrite[CR_GLBCTL    ] = W_DEFAULT;
    IOWrite[CR_KEYCON2   ] = W_DEFAULT;
    IOWrite[CR_DACVOL    ] = W_DEFAULT;
    IOWrite[CR_RESERVED0 ] = W_DEFAULT;
    IOWrite[CR_INCR      ] = W_DEFAULT;
    IOWrite[CR_ADDR1L    ] = W_DEFAULT;
    IOWrite[CR_ADDR1M    ] = W_DEFAULT;
    IOWrite[CR_ADDR1H    ] = W_DEFAULT;
    IOWrite[CR_ADDR2L    ] = W_DEFAULT;
    IOWrite[CR_ADDR2M    ] = W_DEFAULT;
    IOWrite[CR_ADDR2H    ] = W_DEFAULT;
    IOWrite[CR_ADDR3L    ] = W_DEFAULT;
    IOWrite[CR_ADDR3M    ] = W_DEFAULT;
    IOWrite[CR_ADDR3H    ] = W_DEFAULT;
    IOWrite[CR_ADDR4L    ] = W_DEFAULT;
    IOWrite[CR_ADDR4M    ] = W_DEFAULT;
    IOWrite[CR_ADDR4H    ] = W_DEFAULT;
    IOWrite[CR_PI        ] = W_DEFAULT;
    IOWrite[CR_PIR       ] = W_DEFAULT;
    IOWrite[CR_PIWK      ] = W_DEFAULT;
    IOWrite[CR_PIMODE    ] = W_DEFAULT;
    IOWrite[CR_PA        ] = W_DEFAULT;
    IOWrite[CR_PAR       ] = W_DEFAULT;
    IOWrite[CR_PADR      ] = W_DEFAULT;
    IOWrite[CR_PB        ] = W_DEFAULT;
    IOWrite[CR_PBR       ] = W_DEFAULT;
    IOWrite[CR_PBDR      ] = W_DEFAULT;
    IOWrite[CR_PO        ] = W_DEFAULT;
    IOWrite[CR_LCDCON    ] = W_LCDCON;
    IOWrite[CR_LCDBRT    ] = W_DEFAULT;
    IOWrite[CR_LCDMODE   ] = W_DEFAULT;
    IOWrite[CR_LCDRES    ] = W_DEFAULT;
    IOWrite[CR_GTCON     ] = W_DEFAULT;
    IOWrite[CR_GTCTL     ] = W_DEFAULT;
    IOWrite[CR_GTCTH     ] = W_DEFAULT;
    IOWrite[CR_STCON     ] = W_DEFAULT;
    IOWrite[CR_ST1LD     ] = W_DEFAULT;
    IOWrite[CR_ST2LD     ] = W_DEFAULT;
    IOWrite[CR_ST3LD     ] = W_DEFAULT;
    IOWrite[CR_ST4LD     ] = W_DEFAULT;
    IOWrite[CR_MTLD      ] = W_DEFAULT;
    IOWrite[CR_ML1D      ] = W_DEFAULT;
    IOWrite[CR_ML2D      ] = W_DEFAULT;
    IOWrite[CR_STCTCON   ] = W_DEFAULT;
    IOWrite[CR_CTLD      ] = W_DEFAULT;
    IOWrite[CR_ALMMIN    ] = W_DEFAULT;
    IOWrite[CR_ALMHR     ] = W_DEFAULT;
    IOWrite[CR_ALMDAYL   ] = W_DEFAULT;
    IOWrite[CR_ALMDAYH   ] = W_DEFAULT;
    IOWrite[CR_RTCSEC    ] = W_DEFAULT;
    IOWrite[CR_RTCMIN    ] = W_DEFAULT;
    IOWrite[CR_RTCHR     ] = W_DEFAULT;
    IOWrite[CR_RTCDAYL   ] = W_DEFAULT;
    IOWrite[CR_RTCDAYH   ] = W_DEFAULT;
    IOWrite[CR_PIIE      ] = W_DEFAULT;
    IOWrite[CR_IER       ] = W_DEFAULT;
    IOWrite[CR_TIER      ] = W_DEFAULT;
    IOWrite[CR_EXTAC1    ] = W_DEFAULT;
    IOWrite[CR_EXTAC2    ] = W_DEFAULT;
    IOWrite[CR_PWMVOL    ] = W_DEFAULT;
    IOWrite[CR_AUDCON    ] = W_DEFAULT;
    IOWrite[CR_LBCTL1    ] = W_DEFAULT;
    IOWrite[CR_LBCTL2    ] = W_DEFAULT;
    IOWrite[CR_BRLDL     ] = W_DEFAULT;
    IOWrite[CR_BRLDH     ] = W_DEFAULT;
    IOWrite[CR_URCON1    ] = W_UCON1;
    IOWrite[CR_URCON2    ] = W_DEFAULT;
    IOWrite[CR_SMCCLK0   ] = W_DEFAULT;
    IOWrite[CR_SMCBLK1   ] = W_DEFAULT;
    IOWrite[CR_SMCCON1   ] = W_DEFAULT;
    IOWrite[CR_SMCCON2   ] = W_DEFAULT;
    IOWrite[CR_SMCCON3   ] = W_DEFAULT;
    IOWrite[CR_SMCCLK    ] = W_DEFAULT;
    IOWrite[CR_SMCCMRP   ] = W_DEFAULT;
    IOWrite[CR_KEYCON1   ] = W_DEFAULT;
    IOWrite[CR_KEYCODE   ] = W_DEFAULT;
    IOWrite[CR_TEST      ] = W_DEFAULT;

    IOWrite[CR_MACPT1L_2 ] = W_DEFAULT;
    IOWrite[CR_MACPT2L_2 ] = W_DEFAULT;
    IOWrite[CR_ACCH16H1_2] = W_DEFAULT;
    IOWrite[CR_ACCH16H_2 ] = W_DEFAULT;
    IOWrite[CR_ACCH_2    ] = W_DEFAULT;
    IOWrite[CR_ACCM_2    ] = W_DEFAULT;
    IOWrite[CR_ACCL_2    ] = W_DEFAULT;
    IOWrite[CR_DATA1LG_2 ] = W_DEFAULT;
    IOWrite[CR_DATA2LG_2 ] = W_DEFAULT;
    IOWrite[CR_MACPT1H_2 ] = W_DEFAULT;
    IOWrite[CR_MACPT2H_2 ] = W_DEFAULT;
    IOWrite[CR_IRCNT_2   ] = W_DEFAULT;
    IOWrite[CR_IRCRCL_2  ] = W_DEFAULT;
    IOWrite[CR_IRCRCH_2  ] = W_DEFAULT;
    IOWrite[CR_SPH3LH_2  ] = W_DEFAULT;
    IOWrite[CR_SPH4LH_2  ] = W_DEFAULT;

    IOWrite[CR_MACCTL    ] = W_DEFAULT;
    IOWrite[CR_MACRPT    ] = W_DEFAULT;
    IOWrite[CR_PH1PH2    ] = W_DEFAULT;
}

/**************************************************************************************
* 名    称: MCU_InitReg
* 功    能: 初始化各控制寄存器
* 参    数: 无
* 返 回 值: 无
*
* 修改历史:
*   版本    日期     作者     改动内容和原因
*   ----------------------------------------------------
*   1.0   2004.4.8  孟凡贵    基本的功能完成
**************************************************************************************/
void MCU_InitReg()
{
    SETBIT(CR_IRCNT,    BT_PULSEDIV0);
    SETBIT(CR_IRCNT,    BT_PULSEDIV1);
    SETBIT(CR_IRCNT,    BT_PULSEDIV2);
    SETREG(CR_OSCK,     0x6C);
    SETBIT(CR_GLBCTL,   BT_PG0SWH);
    SETBIT(CR_INCR,     BT_INC1);
    SETBIT(CR_INCR,     BT_INC2);
    SETBIT(CR_INCR,     BT_INC3);
    SETBIT(CR_INCR,     BT_INC4);
    SETREG(CR_PIR,      0xFF);
    SETREG(CR_PAR,      0xFF);
    SETREG(CR_PBR,      0xFF);
    SETREG(CR_LCDBRT,   0x08);
    SETBIT(CR_LCDRES,   BT_SRES2);
    SETBIT(CR_LCDRES,   BT_CRES2);
    SETBIT(CR_STCTCON,  BT_CT_RTCCLK);
    CLRBIT(CR_STCTCON,  BT_ALMEN);
    SETBIT(CR_SMCCLK,   BT_CLKPR0);
    SETBIT(CR_SMCCLK,   BT_CLKPR2);
    SETBIT(CR_IRCNT_2,  BT_PULSEDIV0);
    SETBIT(CR_IRCNT_2,  BT_PULSEDIV1);
    SETBIT(CR_IRCNT_2,  BT_PULSEDIV2);
}

/**************************************************************************************
* 名    称: MCU_Reset
* 功    能: MCU 复位
* 参    数: 无
* 返 回 值: 无
*
* 修改历史:
*   版本    日期     作者     改动内容和原因
*   ----------------------------------------------------
*   1.0   2004.4.8  孟凡贵    基本的功能完成
**************************************************************************************/
void MCU_Reset()
{
    CPU.A   = 0;
    CPU.X   = 0;
    CPU.Y   = 0;
    CPU.P   = 0x20;
    CPU.S   = 0x01FF;
    CPU.PC  = 0x0350;

    CNT_ST1 = 0;
    CNT_ST2 = 0;
    CNT_ST3 = 0;
    CNT_ST4 = 0;

    bIsHalt  = FALSE;
	bIsSleep = FALSE;
}

/**************************************************************************************
* 名    称: MCU_Init
* 功    能: MCU 初始化
* 参    数: 无
* 返 回 值: 无
*
* 修改历史:
*   版本    日期     作者     改动内容和原因
*   ----------------------------------------------------
*   1.0   2004.4.8  孟凡贵    基本的功能完成
**************************************************************************************/
BOOL    MCU_Init()
{
    MCU_LoadCode();
    MCU_Reset();
    return TRUE;
}

/**************************************************************************************
* 名    称: MCU_ReadByte
* 功    能: 读内存
* 参    数: 无,地址为   PHY_ADDR
* 返 回 值: 无,数据放在 DATABUS
*
* 修改历史:
*   版本    日期     作者     改动内容和原因
*   ----------------------------------------------------
*   1.0   2004.4.8  孟凡贵    基本的功能完成
**************************************************************************************/
__forceinline
void    MCU_ReadByte()
{
    MK_PHY_ADR(PHY_ADDR, LOG_ADDR);

    if (PHY_ADDR < 0x300)
    {
        IORead[PHY_ADDR]();
        return;
    }
    MEM_ReadByte();
}

/**************************************************************************************
* 名    称: MCU_WriteByte
* 功    能: 写内存
* 参    数: 无,地址为 PHY_ADDR,数据放在 DATABUS
* 返 回 值: 无
*
* 修改历史:
*   版本    日期     作者     改动内容和原因
*   ----------------------------------------------------
*   1.0   2004.4.8  孟凡贵    基本的功能完成
**************************************************************************************/
__forceinline
void    MCU_WriteByte()
{
    MK_PHY_ADR(PHY_ADDR, LOG_ADDR);

    if (PHY_ADDR < 0x300)
    {
        IOWrite[PHY_ADDR]();
        return;
    }
    MEM_WriteByte();
}

/**************************************************************************************
* 名    称: MCU_Execute
* 功    能: MCU 执行一条指令
* 参    数: 无
* 返 回 值: 无
*
* 修改历史:
*   版本    日期     作者     改动内容和原因
*   ----------------------------------------------------
*   1.0   2004.4.8  孟凡贵    基本的功能完成
**************************************************************************************/
void MCU_Execute()
{
    DWORD           PHY_ADDR;
    MK_PHY_ADR(PHY_ADDR, CPU.PC);
    CODE = *CONV_ADR(PHY_ADDR);
    CPU.PC++;

    dwTotalTicks += ticks[CODE];

    // 寻址
    (*AdrMode[CODE])();
    // 执行指令
    (*Opcode[CODE])();

    // 检查中断
    (*ToggleCheckInt[bWantInt])();
}

/**************************************************************************************
* 名    称: MCU_CheckInterrupt
* 功    能: MCU 检查中断
* 参    数: 无
* 返 回 值: 无
*
* 修改历史:
*   版本    日期     作者     改动内容和原因
*   ----------------------------------------------------
*   1.0   2004.4.8  孟凡贵    基本的功能完成
**************************************************************************************/
void MCU_CheckInterrupt()
{
    if (CPU.P & 0x04) return;

    bWantInt = FALSE;

    int         nIntNo = INT_NULL;

    // Speech Timer 4
    if (GETBIT(CR_TISR, BT_ST4OF))
    {
        if (GETBIT(CR_TIER, BT_IEST4))
            nIntNo = INT_ST4OF;
    }

    // Speech Timer 3
    if (GETBIT(CR_TISR, BT_ST3OF))
    {
        if (GETBIT(CR_TIER, BT_IEST3))
            nIntNo = INT_ST3OF;
    }

    // Speech Timer 2
    if (GETBIT(CR_TISR, BT_ST2OF))
    {
        if (GETBIT(CR_TIER, BT_IEST2))
            nIntNo = INT_ST2OF;
    }

    // Speech Timer 1
    if (GETBIT(CR_TISR, BT_ST1OF))
    {
        if (GETBIT(CR_TIER, BT_IEST1))
            nIntNo = INT_ST1OF;
    }

	// General-purpose timer L
    if (GETBIT(CR_TISR, BT_GTLOF))
    {
        if (GETBIT(CR_TIER, BT_IEGTL))
            nIntNo = INT_GTLOF;
    }

    // Clock Timer
    if (GETBIT(CR_ISR, BT_CTOF))
    {
        if (GETBIT(CR_IER, BT_IECT))
            nIntNo = INT_CTOF;
    }

    // UART
    if (GETBIT(CR_URISR, BT_RXD))
    {
        nIntNo = INT_RXD;
    }

    // Alarm
    if (GETBIT(CR_ISR, BT_ALMOF))
    {
        if (GETBIT(CR_IER, BT_IEALM))
            nIntNo = INT_ALM;
    }

    // Key
    if (GETBIT(CR_ISR, BT_PIFLG))
    {
        if (GETBIT(CR_IER, BT_IEPI))
            nIntNo = INT_PIFLG;
    }

    if (INT_NULL == nIntNo) return;

    // 转到中断入口
    CPU.S -= 3;
    *(DWORD*)(pMemory + CPU.S) = (CPU.PC << 16) | (CPU.P << 8);
    CPU.PC = INT_ENTRY + nIntNo * 4;
    CPU.P |= 0x04;
}

/**************************************************************************************
* 名    称: MCU_SetTicks
* 功    能: MCU 设置TIMER
* 参    数: dwTicks : 增加的周期
* 返 回 值: 无
*
* 修改历史:
*   版本    日期     作者     改动内容和原因
*   ----------------------------------------------------
*   1.0   2004.4.8  孟凡贵    基本的功能完成
**************************************************************************************/
void MCU_SetTicks(DWORD dwTicks)
{
	// General-purpose timer L
	if (GETBIT(CR_GTCON, BT_GTLEN))
	{
		GETREG(CR_GTCTL) += (BYTE)(dwTicks / 2);
        if (GETREG(CR_GTCTL) >= 200)
        {
            if (GETBIT(CR_TIER, BT_IEGTL))
            {
                // 置中断标志
                SETBIT(CR_TISR, BT_GTLOF);
                bWantInt = TRUE;
                bIsHalt  = FALSE;
            }
            GETREG(CR_GTCTL) = GETREG(CR_GTCTH);
        }
	}

    // Speech Timer 1
    if (GETBIT(CR_STCON, BT_ST1EN))
    {
        CNT_ST1 += dwTicks;
        if (CNT_ST1 >= 0x100)
        {
            if (GETBIT(CR_TIER, BT_IEST1))
            {
                // 置中断标志
                SETBIT(CR_TISR, BT_ST1OF);
                bWantInt = TRUE;
                bIsHalt  = FALSE;
            }
            CNT_ST1 = GETREG(CR_ST1LD);
        }
    }

    // Speech Timer 2
    if (GETBIT(CR_STCON, BT_ST2EN))
    {
        CNT_ST2 += dwTicks;
        if (CNT_ST2 >= 0x100)
        {
            if (GETBIT(CR_TIER, BT_IEST2))
            {
                // 置中断标志
                SETBIT(CR_TISR, BT_ST2OF);
                bWantInt = TRUE;
                bIsHalt  = FALSE;
            }
            CNT_ST2 = GETREG(CR_ST2LD);
        }
    }

    // Speech Timer 3
    if (GETBIT(CR_STCON, BT_ST3EN))
    {
        CNT_ST3 += dwTicks;
        if (CNT_ST3 >= 0x100)
        {
            if (GETBIT(CR_TIER, BT_IEST3))
            {
                // 置中断标志
                SETBIT(CR_TISR, BT_ST3OF);
                bWantInt = TRUE;
                bIsHalt  = FALSE;
            }
            CNT_ST3 = GETREG(CR_ST3LD);
        }
    }

    // Speech Timer 4
    if (GETBIT(CR_STCON, BT_ST4EN))
    {
        CNT_ST4 += dwTicks;
        if (CNT_ST4 >= 0x100)
        {
            if (GETBIT(CR_TIER, BT_IEST4))
            {
                // 置中断标志
                SETBIT(CR_TISR, BT_ST4OF);
                bWantInt = TRUE;
                bIsHalt  = FALSE;
            }
            CNT_ST4 = GETREG(CR_ST4LD);
        }
    }
}

/**************************************************************************************
* 名    称: MCU_RTCPulse
* 功    能: MCU 更新RTC 2Hz
* 参    数: 无
* 返 回 值: 无
*
* 修改历史:
*   版本    日期     作者     改动内容和原因
*   ----------------------------------------------------
*   1.0   2004.4.8  孟凡贵    基本的功能完成
**************************************************************************************/
void MCU_RTCPulse()
{
	static int rtc_pulse_cnt = 0;

	rtc_pulse_cnt++;

	if (2 == rtc_pulse_cnt)
		rtc_pulse_cnt = 0;

    // Clock Timer
    if (GETBIT(CR_STCTCON, BT_CTEN))
    {
        CNT_CT++;
        if (CNT_CT >= 0x100)
        {
            if (GETBIT(CR_IER, BT_IECT))
            {
                // 置中断标志
                SETBIT(CR_ISR, BT_CTOF);
                bWantInt = TRUE;
                bIsHalt  = FALSE;
            }
			// 2 Hz -> 16 Hz
            CNT_CT = 256 - (256 - GETREG(CR_CTLD)) / 8;
        }
    }

	// 2 Hz -> 1 Hz
	if (rtc_pulse_cnt) return;

    if (0 == GETBIT(CR_STCTCON, BT_RTCEN)) return;
    if (59 == GETREG(CR_RTCSEC)++)
    {
        SETREG(CR_RTCSEC, 0);
        if (59 == GETREG(CR_RTCMIN)++)
        {
            SETREG(CR_RTCMIN, 0);
            if (23 == GETREG(CR_RTCHR)++)
            {
                SETREG(CR_RTCHR, 0);
                if (255 == GETREG(CR_RTCDAYL)++)
                {
                    if (1 == GETREG(CR_RTCDAYH)++)
                    {
                        SETREG(CR_RTCDAYH, 0);
                    }
                }
            }
        }
    }

    if (0 == GETBIT(CR_STCTCON, BT_ALMEN)) return;

    // 判断 Alarm
    if (GETREG(CR_RTCMIN) == GETREG(CR_ALMMIN))
    {
        if (GETREG(CR_RTCHR) == GETREG(CR_ALMHR))
        {
            if (GETREG(CR_ALMDAYL) == GETREG(CR_ALMDAYL))
            {
                if (GETREG(CR_ALMDAYH) == GETREG(CR_ALMDAYH))
                {
                    // 置中断标志
                    SETBIT(CR_ISR, BT_ALMOF);
                    //CLRBIT(CR_STCTCON, BT_ALMEN);
                }
            }
        }
    }
}

///////////////////////////////////////////////////////////////////////////////////////
///////////////////////////////////////////////////////////////////////////////////////

/**************************************************************************************
                                   END   OF  FILE
**************************************************************************************/
