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

# ifndef    _65C02_H_
# define    _65C02_H_

///////////////////////////////////////////////////////////////////////////////////////

// 寻址方式
# define    D_IMPLIED               0
# define    D_IMMEDIATE             1
# define    D_ABS                   2
# define    D_RELATIVE              3
# define    D_INDIRECT              4
# define    D_ABSX                  5
# define    D_ABSY                  6
# define    D_ZP                    7
# define    D_ZPX                   8
# define    D_ZPY                   9
# define    D_INDX                  10
# define    D_INDY                  11

///////////////////////////////////////////////////////////////////////////////////////

// 指令
# define    D_ADC                   0
# define    D_AND                   1
# define    D_ASL                   2
# define    D_ASLA                  3

// C02
# define    D_BBR0                  60
# define    D_BBR1                  61
# define    D_BBR2                  62
# define    D_BBR3                  63
# define    D_BBR4                  64
# define    D_BBR5                  65
# define    D_BBR6                  66
# define    D_BBR7                  67
# define    D_BBS0                  68
# define    D_BBS1                  69
# define    D_BBS2                  70
# define    D_BBS3                  71
# define    D_BBS4                  72
# define    D_BBS5                  73
# define    D_BBS6                  74
# define    D_BBS7                  75

# define    D_BCC                   4
# define    D_BCS                   5
# define    D_BEQ                   6
# define    D_BIT                   7
# define    D_BMI                   8
# define    D_BNE                   9
# define    D_BPL                   10

// C02
# define    D_BRA                   76

# define    D_BRK                   11
# define    D_BVC                   12
# define    D_BVS                   13
# define    D_CLC                   14
# define    D_CLD                   15
# define    D_CLI                   16
# define    D_CLV                   17
# define    D_CMP                   18
# define    D_CPX                   19
# define    D_CPY                   20

// C02
# define    D_DEA                   77

# define    D_DEC                   21
# define    D_DEX                   22
# define    D_DEY                   23
# define    D_EOR                   24

// C02
# define    D_INA                   78

# define    D_INC                   25
# define    D_INX                   26
# define    D_INY                   27
# define    D_JMP                   28
# define    D_JSR                   29
# define    D_LDA                   30
# define    D_LDX                   31
# define    D_LDY                   32
# define    D_LSR                   33
# define    D_LSRA                  34
# define    D_NOP                   35
# define    D_ORA                   36
# define    D_PHA                   37
# define    D_PHP                   38

// C02
# define    D_PHX                   79
# define    D_PHY                   80

# define    D_PLA                   39
# define    D_PLP                   40

// C02
# define    D_PLX                   81
# define    D_PLY                   82

# define    D_ROL                   41
# define    D_ROLA                  42
# define    D_ROR                   43
# define    D_RORA                  44
# define    D_RTI                   45
# define    D_RTS                   46
# define    D_SBC                   47
# define    D_SEC                   48
# define    D_SED                   49
# define    D_SEI                   50
# define    D_STA                   51
# define    D_STX                   52
# define    D_STY                   53

// C02
# define    D_STZ                   83

# define    D_TAX                   54
# define    D_TAY                   55

// C02
# define    D_TRB                   84
# define    D_TSB                   85

# define    D_TSX                   56
# define    D_TXA                   57
# define    D_TXS                   58
# define    D_TYA                   59

///////////////////////////////////////////////////////////////////////////////////////

# endif     // _65C02_H_

/**************************************************************************************
                                   END   OF  FILE
**************************************************************************************/