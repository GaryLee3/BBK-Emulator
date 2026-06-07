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
# include   "Keytable.h"

// 在 MEMORY.CPP 中定义
extern      BYTE*   pMemory;    // RAM
// 在 MAIN.CPP 中定义
extern      BOOL    bIsHalt;    // 休眠标志
extern		RECT	rtKey[MAX_KEY_NUM];

// 在 MS37020.CPP 中定义
extern      BOOL    bWantInt;   // 中断产生标志

BYTE        KeyMap[256];        // 键盘映射表
BYTE        KeyMap2[MAX_KEY_NUM];// 屏幕键盘映射表

void KBD_SetKey(DWORD KeyCode)
{
    bIsHalt         = FALSE;
    bWantInt        = TRUE;
    SETREG(CR_KEYCODE, 0x80 | KeyMap[KeyCode]);
    SETBIT(CR_ISR, BT_PIFLG);
}

void KBD_SetKeyIndex(int Index)
{
    bIsHalt         = FALSE;
    bWantInt        = TRUE;
    SETREG(CR_KEYCODE, 0x80 | KeyMap2[Index]);
    SETBIT(CR_ISR, BT_PIFLG);
}

BOOL KBD_Init()
{
    memset(KeyMap, 255, 256);

    KeyMap[VK_BACK      ] = KEY_LEFT;
    KeyMap[VK_TAB       ] = KEY_SEARCH;
    KeyMap[VK_RETURN    ] = KEY_ENTER;
    KeyMap[VK_SHIFT     ] = KEY_SHIFT;
    KeyMap[VK_CONTROL   ] = KEY_ZY;
    KeyMap[VK_CAPITAL   ] = KEY_INPUT;
    KeyMap[VK_ESCAPE    ] = KEY_EXIT;
    KeyMap[VK_SPACE     ] = KEY_SPACE;
    KeyMap[VK_PRIOR     ] = KEY_PGUP;
    KeyMap[VK_NEXT      ] = KEY_PGDN;
    KeyMap[VK_HOME      ] = KEY_MODIFY;
    KeyMap[VK_LEFT      ] = KEY_LEFT;
    KeyMap[VK_UP        ] = KEY_UP;
    KeyMap[VK_RIGHT     ] = KEY_RIGHT;
    KeyMap[VK_DOWN      ] = KEY_DOWN;
    KeyMap[VK_INSERT    ] = KEY_INSERT;
    KeyMap[VK_DELETE    ] = KEY_DEL;

    KeyMap['0'          ] = KEY_NUM_0;
    KeyMap['1'          ] = KEY_NUM_1;
    KeyMap['2'          ] = KEY_NUM_2;
    KeyMap['3'          ] = KEY_NUM_3;
    KeyMap['4'          ] = KEY_NUM_4;
    KeyMap['5'          ] = KEY_NUM_5;
    KeyMap['6'          ] = KEY_NUM_6;
    KeyMap['7'          ] = KEY_NUM_7;
    KeyMap['8'          ] = KEY_NUM_8;
    KeyMap['9'          ] = KEY_NUM_9;

    KeyMap['A'          ] = KEY_A;
    KeyMap['B'          ] = KEY_B;
    KeyMap['C'          ] = KEY_C;
    KeyMap['D'          ] = KEY_D;
    KeyMap['E'          ] = KEY_E;
    KeyMap['F'          ] = KEY_F;
    KeyMap['G'          ] = KEY_G;
    KeyMap['H'          ] = KEY_H;
    KeyMap['I'          ] = KEY_I;
    KeyMap['J'          ] = KEY_J;
    KeyMap['K'          ] = KEY_K;
    KeyMap['L'          ] = KEY_L;
    KeyMap['M'          ] = KEY_M;
    KeyMap['N'          ] = KEY_N;
    KeyMap['O'          ] = KEY_O;
    KeyMap['P'          ] = KEY_P;
    KeyMap['Q'          ] = KEY_Q;
    KeyMap['R'          ] = KEY_R;
    KeyMap['S'          ] = KEY_S;
    KeyMap['T'          ] = KEY_T;
    KeyMap['U'          ] = KEY_U;
    KeyMap['V'          ] = KEY_V;
    KeyMap['W'          ] = KEY_W;
    KeyMap['X'          ] = KEY_X;
    KeyMap['Y'          ] = KEY_Y;
    KeyMap['Z'          ] = KEY_Z;

    KeyMap[VK_NUMPAD0   ] = KEY_NUM_0;
    KeyMap[VK_NUMPAD1   ] = KEY_NUM_1;
    KeyMap[VK_NUMPAD2   ] = KEY_NUM_2;
    KeyMap[VK_NUMPAD3   ] = KEY_NUM_3;
    KeyMap[VK_NUMPAD4   ] = KEY_NUM_4;
    KeyMap[VK_NUMPAD5   ] = KEY_NUM_5;
    KeyMap[VK_NUMPAD6   ] = KEY_NUM_6;
    KeyMap[VK_NUMPAD7   ] = KEY_NUM_7;
    KeyMap[VK_NUMPAD8   ] = KEY_NUM_8;
    KeyMap[VK_NUMPAD9   ] = KEY_NUM_9;
    KeyMap[VK_F1        ] = KEY_HELP;
    KeyMap[VK_F3        ] = KEY_EC_SJ;
    KeyMap[VK_F4        ] = KEY_EC_SW;
    KeyMap[VK_F5        ] = KEY_CE;
    KeyMap[VK_F6        ] = KEY_ON_OFF;
    KeyMap[VK_F7        ] = KEY_AMR_TONE;
    KeyMap[VK_F8        ] = KEY_ENG_TONE;
    KeyMap[VK_F12       ] = KEY_HOME_MENU;

	KeyMap2[ 0] = KEY_ON_OFF;
	KeyMap2[ 1] = KEY_HOME_MENU;
	KeyMap2[ 2] = KEY_EC_SJ;
	KeyMap2[ 3] = KEY_EC_SW;
	KeyMap2[ 4] = KEY_CE;
	KeyMap2[ 5] = KEY_DOWNLOAD;
	KeyMap2[ 6] = KEY_AMR_TONE;
	KeyMap2[ 7] = KEY_ENG_TONE;

	KeyMap2[ 8] = KEY_NUM_1;
	KeyMap2[ 9] = KEY_NUM_2;
	KeyMap2[10] = KEY_NUM_3;
	KeyMap2[11] = KEY_NUM_4;
	KeyMap2[12] = KEY_NUM_5;
	KeyMap2[13] = KEY_NUM_6;
	KeyMap2[14] = KEY_NUM_7;
	KeyMap2[15] = KEY_NUM_8;
	KeyMap2[16] = KEY_NUM_9;
	KeyMap2[17] = KEY_NUM_0;

	KeyMap2[18] = KEY_Q;
	KeyMap2[19] = KEY_W;
	KeyMap2[20] = KEY_E;
	KeyMap2[21] = KEY_R;
	KeyMap2[22] = KEY_T;
	KeyMap2[23] = KEY_Y;
	KeyMap2[24] = KEY_U;
	KeyMap2[25] = KEY_I;
	KeyMap2[26] = KEY_O;
	KeyMap2[27] = KEY_P;
	KeyMap2[28] = KEY_SPACE;

	KeyMap2[29] = KEY_A;
	KeyMap2[30] = KEY_S;
	KeyMap2[31] = KEY_D;
	KeyMap2[32] = KEY_F;
	KeyMap2[33] = KEY_G;
	KeyMap2[34] = KEY_H;
	KeyMap2[35] = KEY_J;
	KeyMap2[36] = KEY_K;
	KeyMap2[37] = KEY_L;

	KeyMap2[38] = KEY_INPUT;
	KeyMap2[39] = KEY_Z;
	KeyMap2[40] = KEY_X;
	KeyMap2[41] = KEY_C;
	KeyMap2[42] = KEY_V;
	KeyMap2[43] = KEY_B;
	KeyMap2[44] = KEY_N;
	KeyMap2[45] = KEY_M;

	KeyMap2[46] = KEY_ZY;
	KeyMap2[47] = KEY_HELP;
	KeyMap2[48] = KEY_SEARCH;
	KeyMap2[49] = KEY_INSERT;
	KeyMap2[50] = KEY_MODIFY;
	KeyMap2[51] = KEY_DEL;
	KeyMap2[52] = KEY_EXIT;
	KeyMap2[53] = KEY_ENTER;
	KeyMap2[54] = KEY_LEFT;
	KeyMap2[55] = KEY_RIGHT;
	KeyMap2[56] = KEY_UP;
	KeyMap2[57] = KEY_DOWN;
	KeyMap2[58] = KEY_PGUP;
	KeyMap2[59] = KEY_PGDN;

	int i;
	// hot keys
	for (i = 0; i < 8; i++)
		SetRect(&rtKey[i], 31 * i + 54, 225, 31 * i + 76, 243);
	// 1 ~ 0
	for (i = 8; i < 18; i++)
		SetRect(&rtKey[i], 31 * (i - 8) + 25, 249, 31 * (i - 8) + 45, 270);
	// Q ~ Exp
	for (i = 18; i < 29; i++)
		SetRect(&rtKey[i], 28 * (i - 18) + 21, 271, 28 * (i - 18) + 47, 291);
	// A ~ K
	for (i = 29; i < 37; i++)
		SetRect(&rtKey[i], 27 * (i - 29) + 22, 296, 27 * (i - 29) + 49, 315);

	// L
	SetRect(&rtKey[37], 241, 295, 266, 314);

	// Caps ~ M
	for (i = 38; i < 46; i++)
		SetRect(&rtKey[i], 29 * (i - 38) + 21, 320, 29 * (i - 38) + 47, 339);
	// Shift ~ Del
	for (i = 46; i < 52; i++)
		SetRect(&rtKey[i], 27 * (i - 46) + 21, 345, 27 * (i - 46) + 49, 364);

	// Esc
	SetRect(&rtKey[52], 189, 345, 217, 364);

	// Enter
	SetRect(&rtKey[53], 216, 343, 268, 364);

	// Left
	SetRect(&rtKey[54], 252, 319, 277, 340);

	// Right
	SetRect(&rtKey[55], 289, 318, 315, 340);

	// Up
	SetRect(&rtKey[56], 272, 294, 292, 320);

	// Down
	SetRect(&rtKey[57], 272, 338, 294, 363);

	// PageUp
	SetRect(&rtKey[58], 307, 294, 327, 320);

	// PageDown
	SetRect(&rtKey[59], 307, 338, 327, 363);

	// Reset
	SetRect(&rtKey[60], 311, 236, 317, 241);

    return TRUE;
}

/**************************************************************************************
                                   END   OF  FILE
**************************************************************************************/
