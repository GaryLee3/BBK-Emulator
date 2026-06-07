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

# ifndef    _MS37020_H_
# define    _MS37020_H_

# include   "65C02.h"

// Interrupt
# define    INT_NMI                 0x00        // NMI,non-maskable interrupt
# define    INT_BRK                 0x01        // BRK,software break interrupt
# define    INT_PIFLG               0x02        // PI transition interrupt
# define    INT_ST1OF               0x03        // speech timer 1 overflow interrupt
# define    INT_ST2OF               0x04        // speech timer 2 overflow interrupt
# define    INT_ST3OF               0x05        // speech timer 3 overflow interrupt
# define    INT_ST4OF               0x06        // speech timer 4 overflow interrupt
# define    INT_SMCCOMD             0x07        // transmitting Command interrupt for serial memory card interface
# define    INT_SMCRSPD             0x08        // receiving Response interrupt for serial memory card interface
# define    INT_SMCDATAOUT          0x09        // transmitting Dada out interrupt for serial memory card interface
# define    INT_SMCDATAIN           0x0A        // receiving Data in interrupt for serial memory card interface
# define    INT_TXD                 0x0B        // transmission ready interrupt for USART
# define    INT_RXD                 0x0C        // receiving data interrupt for USART
# define    INT_FIFOTRGD            0x0D        // reaching FIFO trigger level interrupt for USART
# define    INT_UARTER              0x0E        // Full or shift error or parity check error interrupt for USART
# define    INT_GTLOF               0x0F        // general timer L overflow interrupt
# define    INT_GTHOF               0x10        // general timer H overflow interrupt
# define    INT_MTOF                0x11        // melody timer overflow interrupt
# define    INT_CTOF                0x12        // clock timer overflow interrupt
# define    INT_ALM                 0x13        // alarm interrupt
# define    INT_RESET               0x14        // system reset interrupt

# define    INT_ENTRY               0x0300
# define    INT_NULL                0xFF

// Control Registers
# define    CR_DATA1                0x0000
# define    CR_DATA2                0x0001
# define    CR_DATA3                0x0002
# define    CR_DATA4                0x0003
# define    CR_ISR                  0x0004
# define    CR_TISR                 0x0005
# define    CR_SPH1LH               0x0006
# define    CR_SPH2LH               0x0007
# define    CR_SBUF                 0x0008
# define    CR_URISR                0x0009
# define    CR_SMCDATA              0x000A
# define    CR_SMCISR               0x000B
# define    CR_BKSEL                0x000C
# define    CR_BKADRL               0x000D
# define    CR_BKADRH               0x000E
# define    CR_BDMCTL               0x000F

# define    CR_MACPT1L              0x0010
# define    CR_MACPT2L              0x0011
# define    CR_ACCUH                0x0012
# define    CR_ACCUM                0x0013
# define    CR_ACCUL                0x0014
# define    CR_ACCU16L1             0x0015
# define    CR_ACCU16L2             0x0016
# define    CR_DATA1LG              0x0017
# define    CR_DATA2LG              0x0018
# define    CR_MACPT1H              0x0019
# define    CR_MACPT2H              0x001A
# define    CR_IRCNT                0x001B
# define    CR_IRCRCL               0x001C
# define    CR_IRCRCH               0x001D
# define    CR_SPH3LH               0x001E
# define    CR_SPH4LH               0x001F

# define    CR_SYSCON               0x0200
# define    CR_CPUCLK               0x0201
# define    CR_OSCK                 0x0202
# define    CR_GLBCTL               0x0203
# define    CR_KEYCON2              0x0204
# define    CR_DACVOL               0x0205
# define    CR_RESERVED0            0x0206
# define    CR_INCR                 0x0207
# define    CR_ADDR1L               0x0208
# define    CR_ADDR1M               0x0209
# define    CR_ADDR1H               0x020A
# define    CR_ADDR2L               0x020B
# define    CR_ADDR2M               0x020C
# define    CR_ADDR2H               0x020D
# define    CR_ADDR3L               0x020E
# define    CR_ADDR3M               0x020F
# define    CR_ADDR3H               0x0210
# define    CR_ADDR4L               0x0211
# define    CR_ADDR4M               0x0212
# define    CR_ADDR4H               0x0213
# define    CR_PI                   0x0214
# define    CR_PIR                  0x0215
# define    CR_PIWK                 0x0216
# define    CR_PIMODE               0x0217
# define    CR_PA                   0x0218
# define    CR_PAR                  0x0219
# define    CR_PADR                 0x021A
# define    CR_PB                   0x021B
# define    CR_PBR                  0x021C
# define    CR_PBDR                 0x021D
# define    CR_PO                   0x021E
# define    CR_LCDCON               0x021F
# define    CR_LCDBRT               0x0220
# define    CR_LCDMODE              0x0221
# define    CR_LCDRES               0x0222
# define    CR_GTCON                0x0223
# define    CR_GTCTL                0x0224
# define    CR_GTCTH                0x0225
# define    CR_STCON                0x0226
# define    CR_ST1LD                0x0227
# define    CR_ST2LD                0x0228
# define    CR_ST3LD                0x0229
# define    CR_ST4LD                0x022A
# define    CR_MTLD                 0x022B
# define    CR_ML1D                 0x022C
# define    CR_ML2D                 0x022D
# define    CR_STCTCON              0x022E
# define    CR_CTLD                 0x022F
# define    CR_ALMMIN               0x0230
# define    CR_ALMHR                0x0231
# define    CR_ALMDAYL              0x0232
# define    CR_ALMDAYH              0x0233
# define    CR_RTCSEC               0x0234
# define    CR_RTCMIN               0x0235
# define    CR_RTCHR                0x0236
# define    CR_RTCDAYL              0x0237
# define    CR_RTCDAYH              0x0238
# define    CR_PIIE                 0x0239
# define    CR_IER                  0x023A
# define    CR_TIER                 0x023B
# define    CR_EXTAC1               0x023C
# define    CR_EXTAC2               0x023D
# define    CR_PWMVOL               0x023E
# define    CR_AUDCON               0x023F
# define    CR_LBCTL1               0x0240
# define    CR_LBCTL2               0x0241
# define    CR_BRLDL                0x0242
# define    CR_BRLDH                0x0243
# define    CR_URCON1               0x0244
# define    CR_URCON2               0x0245
# define    CR_SMCCLK0              0x0246
# define    CR_SMCBLK1              0x0247
# define    CR_SMCCON1              0x0248
# define    CR_SMCCON2              0x0249
# define    CR_SMCCON3              0x024A
# define    CR_SMCCLK               0x024B
# define    CR_SMCCMRP              0x024C
# define    CR_KEYCON1              0x024D
# define    CR_KEYCODE              0x024E
# define    CR_TEST                 0x024F

# define    CR_MACPT1L_2            0x0250
# define    CR_MACPT2L_2            0x0251
# define    CR_ACCH16H1_2           0x0252
# define    CR_ACCH16H_2            0x0253
# define    CR_ACCH_2               0x0254
# define    CR_ACCM_2               0x0255
# define    CR_ACCL_2               0x0256
# define    CR_DATA1LG_2            0x0257
# define    CR_DATA2LG_2            0x0258
# define    CR_MACPT1H_2            0x0259
# define    CR_MACPT2H_2            0x025A
# define    CR_IRCNT_2              0x025B
# define    CR_IRCRCL_2             0x025C
# define    CR_IRCRCH_2             0x025D
# define    CR_SPH3LH_2             0x025E
# define    CR_SPH4LH_2             0x025F

# define    CR_MACCTL               0x0260
# define    CR_MACRPT               0x0261
# define    CR_PH1PH2               0x0262

// Control Registers Bits
# define    BT_ALMOF                0x01        // CR_ISR
# define    BT_CTOF                 0x02
# define    BT_PIFLG                0x80
# define    BT_ST1OF                0x01        // CR_TISR
# define    BT_ST2OF                0x02
# define    BT_ST3OF                0x04
# define    BT_ST4OF                0x08
# define    BT_MTOF                 0x20
# define    BT_GTLOF                0x40
# define    BT_GTHOF                0x80
# define    BT_SFTER                0x01        // CR_URISR
# define    BT_OVERER               0x02
# define    BT_PARER                0x04
# define    BT_TXD                  0x20
# define    BT_RXD                  0x40
# define    BT_FIFOTRGFLG           0x80
# define    BT_SMCDATAIND           0x10        // CR_SMCISR
# define    BT_SMCDATAOUTD          0x20
# define    BT_SMCRSPD              0x40
# define    BT_SMCCOMD              0x80
# define    BT_AUFOFF               0x40
# define    BT_TIMEROFF             0x80
# define    BT_IRDAEN               0x01        // CR_IRCNT
# define    BT_PUSETYPE             0x02
# define    BT_CRCSTR               0x04
# define    BT_RCVTYPE              0x08
# define    BT_PULSEDIV0            0x20
# define    BT_PULSEDIV1            0x40
# define    BT_PULSEDIV2            0x80
# define    BT_CKSEL0               0x01        // CR_SYSCON
# define    BT_CKSEL1               0x02
# define    BT_CKSEL2               0x04
# define    BT_HALT                 0x08
# define    BT_STOP                 0x10
# define    BT_OSCSTP               0x40
# define    BT_CPUCK1               0x01        // CR_CPUCLK
# define    BT_CPUCK2               0x02
# define    BT_OSCK8                0x80
# define    BT_X_Y                  0x01        // CR_GLBCTL
# define    BT_ACCSHF               0x10
# define    BT_VCTRSWH              0x20
# define    BT_PG0SWH               0x40
# define    BT_INC1                 0x01        // CR_INCR
# define    BT_INC2                 0x02
# define    BT_INC3                 0x04
# define    BT_INC4                 0x08
# define    BT_LMOD0                0x01        // CR_LCDMODE
# define    BT_LMOD1                0x02
# define    BT_COM0CON              0x04
# define    BT_SQC_MOD              0x08
# define    BT_P_SB                 0x80
# define    BT_SRES0                0x01        // CR_LCDRES
# define    BT_SRES1                0x02
# define    BT_SRES2                0x04
# define    BT_CRES0                0x10
# define    BT_CRES1                0x20
# define    BT_CRES2                0x40
# define    BT_GTPR0                0x01        // CR_GTCON
# define    BT_GTPR1                0x02
# define    BT_GTPR2                0x04
# define    BT_GTLEN                0x08
# define    BT_GTHEN                0x10
# define    BT_GTM0                 0x20
# define    BT_GTM1                 0x40
# define    BT_ST1EN                0x01        // CR_STCON
# define    BT_ST2EN                0x02
# define    BT_ST3EN                0x04
# define    BT_ST4EN                0x08
# define    BT_BYPS1                0x10
# define    BT_BYPS2                0x20
# define    BT_BYPS3                0x40
# define    BT_BYPS4                0x80
# define    BT_CT_RTCCLK            0x01        // CR_STCTCON
# define    BT_ST3ST4MODE           0x02
# define    BT_ST1ST2MODE           0x04
# define    BT_CTEN                 0x10
# define    BT_ALMEN                0x20
# define    BT_RTCEN                0x40
# define    BT_IEALM                0x01        // CR_IER
# define    BT_IECT                 0x02
# define    BT_IEPI                 0x80
# define    BT_IEST1                0x01        // CR_TIER
# define    BT_IEST2                0x02
# define    BT_IEST3                0x04
# define    BT_IEST4                0x08
# define    BT_IEMT                 0x20
# define    BT_IEGTL                0x40
# define    BT_IEGTH                0x80
# define    BT_CSB2MOD0             0x01        // CR_EXT_AC1
# define    BT_CSB2MOD1             0x02
# define    BT_CSB2EN               0x08
# define    BT_CSB1MOD0             0x10
# define    BT_CSB1MOD1             0x20
# define    BT_CSB1EN               0x80
# define    BT_CSB4MOD0             0x01        // CR_EXT_AC2
# define    BT_CSB4MOD1             0x02
# define    BT_CSB4EN               0x08
# define    BT_CSB3MOD0             0x10
# define    BT_CSB3MOD1             0x20
# define    BT_CSB3EN               0x80
# define    BT_SP1EN                0x01        // CR_AUDCON
# define    BT_SP2EN                0x02
# define    BT_SP3EN                0x04
# define    BT_SP4EN                0x08
# define    BT_AUDMOD2              0x10
# define    BT_AUDMOD1              0x20
# define    BT_ML1EN                0x40
# define    BT_ML2EN                0x80
# define    BT_BATCTL0              0x01        // CR_LBCTL1
# define    BT_BATCTL1              0x02
# define    BT_BATCTL2              0x04
# define    BT_LBBGN                0x08
# define    BT_LBVS                 0x10
# define    BT_LBEN                 0x01        // CR_LBCTL2
# define    BT_BATLF                0x02
# define    BT_BATNMI               0x04
# define    BT_FIFOEMPT             0x01        // CR_URCON1
# define    BT_RXEN                 0x02
# define    BT_TXIE                 0x20
# define    BT_RXIE                 0x40
# define    BT_FIFOTRGIE            0x80
# define    BT_CLKCON0              0x01        // CR_URCON1
# define    BT_CLKCON1              0x02
# define    BT_PARMODE0             0x40
# define    BT_PARMODE1             0x80
# define    BT_SMEN                 0x01        // CR_SMCCON1
# define    BT_CRCDATAER            0x02
# define    BT_CRCRSPER             0x04
# define    BT_WRITEBUSYFLG         0x08
# define    BT_SMDATAINIE           0x10
# define    BT_SMDATAOUTIE          0x20
# define    BT_SMRSPIE              0x40
# define    BT_SMCMDIE              0x80
# define    BT_RSPCON0              0x01        // CR_SMCCON2
# define    BT_RSPCON1              0x02
# define    BT_RSPCON2              0x04
# define    BT_SMCTRSEND            0x10
# define    BT_DATACON0             0x01        // CR_SMCCON3
# define    BT_DATACON1             0x02
# define    BT_DATACON2             0x04
# define    BT_CLKPR0               0x01        // CR_SMCCLK
# define    BT_CLKPR1               0x02
# define    BT_CLKPR2               0x04
# define    BT_DEBN0                0x01        // CR_KEYCON1
# define    BT_DEBN1                0x02
# define    BT_REPEN                0x04
# define    BT_ENSCAN               0x08
# define    BT_SCANFLG              0x80        // CR_KEYCODE
# define    BT_OPSTR                0x01        // CR_MACCTL
# define    BT_UNSIGNEN             0x02
# define    BT_PT2MD2               0x04
# define    BT_PT2MD1               0x08
# define    BT_PT1FX                0x10
# define    BT_ACCCLR               0x20
# define    BT_MACMODE              0x40
# define    BT_ENABLE               0x80        // CR_PH1PH2

// 操作控制寄存器
# define    GETBIT(addr, bit)		(*(DWORD*)(pMemory + addr) & (DWORD)bit)
# define    SETBIT(addr, bit)		*(DWORD*)(pMemory + addr)  |=  (DWORD)bit
# define    CLRBIT(addr, bit)		*(DWORD*)(pMemory + addr)  &= (DWORD)~bit
# define    GETREG(addr)			(*(pMemory + addr))
# define    SETREG(addr, val)		*(pMemory + addr)   =  val

// 映射地址转换
// 每段512K
# define    CONV_ADR(addr)			((BYTE*)gMemMap[(addr) >> 19] + ((addr) & 0x7FFFF))

// MCU 寄存器结构
typedef struct
{
    DWORD       A;
    DWORD       S;
    DWORD       X;
    DWORD       Y;
    DWORD       P;
    DWORD       PC;                 // 逻辑 PC
    DWORD       PPC;                // 物理 PC

    WORD*       pSP;                // C 堆栈指针
    DWORD       BankMap[16];        // BANK 映射寄存器
} CPU_REGISTER;

# endif     // _MS37020_H_

/**************************************************************************************
                                   END   OF  FILE
**************************************************************************************/