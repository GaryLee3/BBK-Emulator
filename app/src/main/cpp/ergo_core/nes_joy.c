#ifdef WIN32
#include	<windows.h>
#endif
#include <stdio.h>
#if defined(BBK_ANDROID) && !defined(NDEBUG)
#include "sys_uart.h"
#endif

#define MOUSE_ENABLE

#define EM_CMD_SET_REMOTE_MODE	0xF0
#define EM_CMD_READ_DATA		0xEB
#define EM_CMD_RESPONSE			0xFA

enum EM_STATE
{
	EMS_IDLE = 0,
	EMS_RX_COMMAND,
	EMS_TX_DATA
};

// in ch9350_input.c
extern unsigned char mouse_key;
extern signed short  mouse_delta_x;
extern signed short  mouse_delta_y;

static int				bOut;
static unsigned char	ScanNo;
static int				bMouseActived;
static unsigned char	nPrev$4016;
static int				nRead$4016Count;
static int				nRead$4017Count;
static int				nEM84502_State;
static int				nEM84502_Command;
static unsigned char	nEM84502_BitCount;
static int				nEM84502_TxData;
static unsigned char	nEM84502_TxCount;
static unsigned char	nEM84502_Data[3];
static int				bJoyLatch;

static unsigned char	nJoy1Status;
static unsigned char	nJoy2Status;

static int MouseGenTxData(unsigned char data);

// joy stick
extern int joy1_status;
extern int joy2_status;
extern unsigned char key_bitmap[32];
extern int MapperVariant;
extern int bbk_android_machine_type;
extern int sb2k_std_joy_enabled;

#ifdef BBK_ANDROID
extern void bbk_android_note_mouse_requested(void);
extern void bbk_android_printer_control(unsigned char data);
#if !defined(NDEBUG)
extern void bbk_android_debug_log_write(const char* text);
#endif
#define JOY_NOTE_MOUSE_REQUESTED() do { bbk_android_note_mouse_requested(); } while (0)
#define JOY_PRINTER_CONTROL(data) do { bbk_android_printer_control(data); } while (0)
#else
#define JOY_NOTE_MOUSE_REQUESTED() do {} while (0)
#define JOY_PRINTER_CONTROL(data) do {} while (0)
#endif

#define KEY_SCODE(c) (key_bitmap[(c) / 8] & 1 << ((c) % 8))
#define JOY_IS_SB2K_MACHINE() (bbk_android_machine_type == 1 && MapperVariant == 1)
#define JOY_IS_SB2K_COMPUTER() (bbk_android_machine_type == 1 && MapperVariant == 1 && !sb2k_std_joy_enabled)

#if defined(BBK_ANDROID) && !defined(NDEBUG)
static int joy_trace_budget;
#define JOY_TRACE_RESET() do { joy_trace_budget = 500; } while (0)
#define JOY_TRACE(...) do { \
	if ((bbk_android_machine_type == 0 || JOY_IS_SB2K_MACHINE()) \
			&& (joy_trace_budget-- > 0 || joy1_status || joy2_status || nJoy1Status || nJoy2Status)) { \
		char joy_line[256]; \
		snprintf(joy_line, sizeof(joy_line), __VA_ARGS__); \
		joy_line[sizeof(joy_line) - 1] = '\0'; \
		sysprintf("%s", joy_line); \
		bbk_android_debug_log_write(joy_line); \
	} \
} while (0)
#else
#define JOY_TRACE_RESET() do {} while (0)
#define JOY_TRACE(...) do {} while (0)
#endif

void Joy_Reset()
{
	JOY_TRACE_RESET();
	bOut = 0;
	ScanNo = 0;
	bJoyLatch = 0;

	bMouseActived = 0;

	nPrev$4016        = 0;
	nRead$4016Count   = 0;
	nRead$4017Count   = 0;

	nEM84502_State    = 0;
	nEM84502_Command  = 0;
	nEM84502_BitCount = 0;
	nEM84502_TxData   = 0;
	nEM84502_TxCount  = 0;
	nEM84502_Data[0]  = 0;
	nEM84502_Data[1]  = 0;
	nEM84502_Data[2]  = 0;
	JOY_TRACE("JOY reset: machine=%d mapperVariant=%d sb2kStdJoy=%d", bbk_android_machine_type, MapperVariant, sb2k_std_joy_enabled);
}

void Joy_Write4016(unsigned char data)
{
	int sb2k_std_joy = JOY_IS_SB2K_MACHINE() && sb2k_std_joy_enabled;

	JOY_TRACE("JOY W4016 data=%02X machine=%d mapperVariant=%d sb2kStdJoy=%d joy1=%02X joy2=%02X",
		data, bbk_android_machine_type, MapperVariant, sb2k_std_joy_enabled,
		joy1_status & 0xFF, joy2_status & 0xFF);
	if (JOY_IS_SB2K_COMPUTER()) {
		return;
	}

	nRead$4016Count = 0;

	if (sb2k_std_joy) {
		bMouseActived = 0;
		nEM84502_State = EMS_IDLE;
		if (data & 1) {
			bJoyLatch = 1;
		} else {
			nJoy1Status = joy1_status;
			nJoy2Status = joy2_status;
			bJoyLatch = 0;
			JOY_TRACE("JOY latch W4016=%02X latched1=%02X latched2=%02X sb2kStdJoy=%d",
				data, nJoy1Status, nJoy2Status, sb2k_std_joy_enabled);
		}
		return;
	}

	// mouse
	if (bMouseActived) {
		switch (nEM84502_State) {
			case EMS_IDLE:
				if (data == 0x05) {
					nRead$4017Count = 0;
					nEM84502_Command = 0;
					nEM84502_BitCount = 0;
					nEM84502_State = EMS_RX_COMMAND;
					JOY_TRACE("BBK mouse rx begin: write4016=%02X", data);
				}
				break;
			case EMS_RX_COMMAND:
				if (data & 4) {
					nEM84502_Command |= (data & 1) ? 0 : (1 << nEM84502_BitCount);
					nEM84502_BitCount++;

					if (22 == nEM84502_BitCount) {
						// command end
						unsigned char cmd;

						cmd = nEM84502_Command & 0xFF;

						nEM84502_TxData = MouseGenTxData(EM_CMD_RESPONSE);

						if (EM_CMD_SET_REMOTE_MODE == cmd) {
							nEM84502_TxCount = 1;
							JOY_NOTE_MOUSE_REQUESTED();
							JOY_TRACE("BBK mouse cmd SET_REMOTE_MODE: cmd=%02X", cmd);
						} else if (EM_CMD_READ_DATA == cmd) {
							unsigned char flag;
							int dx, dy;

							// rev X dir
							dx = -mouse_delta_x;
							dy =  mouse_delta_y;

							mouse_delta_x = 0;
							mouse_delta_y = 0;

							flag = 0;
							if (dx < 0) flag |= 0x20;
							if (dy < 0) flag |= 0x10;

							if (dx > 255 || dx < -256) {
								flag |= 0x80;
								dx = 0;
							}

							if (dy > 255 || dy < -256) {
								flag |= 0x40;
								dy = 0;
							}

							// Key: MRL -> LMR
							nEM84502_Data[0] = ((mouse_key >> 1) | ((mouse_key & 1) << 2)) | flag;
							nEM84502_Data[1] = dy;
							nEM84502_Data[2] = dx;
							nEM84502_TxCount = 4;
							JOY_NOTE_MOUSE_REQUESTED();
							JOY_TRACE("BBK mouse cmd READ_DATA: key=%02X flag=%02X dx=%d dy=%d out=%02X,%02X,%02X",
								mouse_key, flag, dx, dy,
								nEM84502_Data[0], nEM84502_Data[1], nEM84502_Data[2]);
						} else {
//							assert(0);
							JOY_TRACE("BBK mouse cmd unknown: cmd=%02X raw=%06X", cmd, nEM84502_Command);
						}

						nRead$4017Count = 0;
						nEM84502_BitCount = 0;
						nEM84502_State = EMS_TX_DATA;
					}
				}
				break;
			case EMS_TX_DATA:
				break;
		}
	} else {
		if (data & 1) {
			bJoyLatch = 1;
		} else if (bJoyLatch) {
			nJoy1Status = joy1_status;
			nJoy2Status = joy2_status;
			bJoyLatch = 0;
			JOY_TRACE("JOY latch fall W4016=%02X latched1=%02X latched2=%02X sb2kStdJoy=%d",
				data, nJoy1Status, nJoy2Status, sb2k_std_joy_enabled);
		}
	}

	if (data & 4) {
		// keyboard pooling
		if (data == 0x05) {
			bOut = 0;
			ScanNo = 0;
		} else if (data == 0x04) {
			if (++ScanNo > 13)
				ScanNo = 0;
			bOut = !bOut;
		} else if (data == 0x06) {
			bOut = !bOut;
		}
	}
}

unsigned char Joy_Read4016(void)
{
	unsigned char data = 0;
	int sb2k_std_joy = JOY_IS_SB2K_MACHINE() && sb2k_std_joy_enabled;

	if (JOY_IS_SB2K_COMPUTER()) {
		JOY_TRACE("JOY R4016 computer-mode ret=00 joy1=%02X sb2kStdJoy=%d",
			joy1_status & 0xFF, sb2k_std_joy_enabled);
		return 0;
	}

#ifdef MOUSE_ENABLE
	if (!sb2k_std_joy && !bMouseActived) {
		nRead$4016Count++;
		if (9 == nRead$4016Count) {
			// start mouse reading
			bMouseActived = 1;
			nEM84502_State = EMS_IDLE;
			JOY_TRACE("BBK mouse activated: read4016Count=%d", nRead$4016Count);
		}
	}
#endif

	// joy stick 1
	data = nJoy1Status & 1;
	nJoy1Status >>= 1;
	if (sb2k_std_joy) {
		data |= 0x40;
	}
	JOY_TRACE("JOY R4016 ret=%02X remain1=%02X joy1=%02X readCount=%d sb2kStdJoy=%d",
		data, nJoy1Status, joy1_status & 0xFF, nRead$4016Count, sb2k_std_joy_enabled);

	return data;
}

// generate raw wave format
static int MouseGenTxData(unsigned char data)
{
	int i;
	int txd;
	int mask;
	int parity;

	// start 4 bits
	txd = 0x0B; // 4'b1011

	// 3'b10d x 8
	mask = 0x10;
	parity = 0;
	for (i = 0; i < 8; i++) {
		if (0 == (data & 1)) {
			txd |= mask;
			parity ^= 1;
		}

		txd |= mask << 2;
		mask <<= 3;
		data >>= 1;
	}

	// 3'b10p
	if (parity) txd |= mask;
	mask <<= 2;
	txd |= mask;

	// 1'b0

// final format:
// 010p10d10d10d10d10d10d10d10d1011

	return txd;
}

unsigned char Joy_Read4017(void)
{
	unsigned char data = 0xFE; // KBD
//	unsigned char data = 0; // JOY Only(for mario)

	nRead$4016Count = 0;

	if (JOY_IS_SB2K_MACHINE() && sb2k_std_joy_enabled) {
		data = (nJoy2Status & 1) | 0x40;
		nJoy2Status >>= 1;
		JOY_TRACE("JOY R4017 sb2k-std ret=%02X remain2=%02X joy2=%02X",
			data, nJoy2Status, joy2_status & 0xFF);
		return data;
	}

	if (JOY_IS_SB2K_COMPUTER()) {
		data = 0;
		JOY_TRACE("JOY R4017 computer-mode ret=%02X sb2kStdJoy=%d", data, sb2k_std_joy_enabled);
		return data;
	}

	if (bMouseActived) {
		// mouse
		switch (nEM84502_State) {
			case EMS_IDLE:
				data |= 0x01;
				break;
			case EMS_RX_COMMAND:
				if (0 == (nRead$4017Count & 1))
					data |= 0x01;
				nRead$4017Count++;
				break;
			case EMS_TX_DATA:
				if (nRead$4017Count < 32) {
					if (nEM84502_TxData & (1 << nRead$4017Count))
						data |= 0x01;
					nRead$4017Count++;
				} else {
					nRead$4017Count = 0;
					nEM84502_TxCount--;
					if (nEM84502_TxCount > 0) {
						// load next byte
						unsigned char byte;

						// 3 2 1
						byte = nEM84502_Data[3 - nEM84502_TxCount];

						nEM84502_TxData = MouseGenTxData(byte);
					} else {
						bMouseActived = 0;
						nEM84502_State = EMS_IDLE;
						JOY_TRACE("BBK mouse tx complete");
					}
				}
				break;
		}
	} else {
		// joy stick 2
		data |= nJoy2Status & 1;
		nJoy2Status >>= 1;
		JOY_TRACE("JOY R4017 ret=%02X remain2=%02X joy2=%02X readCount=%d sb2kStdJoy=%d",
			data, nJoy2Status, joy2_status & 0xFF, nRead$4017Count, sb2k_std_joy_enabled);
	}

#ifdef WIN32
	switch (ScanNo) {
		case 1:
			if (bOut) {
				if (GetAsyncKeyState('4') & 1) data &= ~0x02;
				if (GetAsyncKeyState('G') & 1) data &= ~0x04;
				if (GetAsyncKeyState('F') & 1) data &= ~0x08;
				if (GetAsyncKeyState('C') & 1) data &= ~0x10;
			} else {
				if (GetAsyncKeyState(VK_F2) & 1) data &= ~0x02;
				if (GetAsyncKeyState('E') & 1) data &= ~0x04;
				if (GetAsyncKeyState('5') & 1) data &= ~0x08;
				if (GetAsyncKeyState('V') & 1) data &= ~0x10;
			}
			break;
		case 2:
			if (bOut) {
				if (GetAsyncKeyState('2') & 1) data &= ~0x02; // 2
				if (GetAsyncKeyState('D') & 1) data &= ~0x04; // D
				if (GetAsyncKeyState('S') & 1) data &= ~0x08; // S
				if (GetAsyncKeyState(VK_END) & 1) data &= ~0x10; // END
			}
			else {
				if (GetAsyncKeyState(VK_F1) & 1) data &= ~0x02; // F1
				if (GetAsyncKeyState('W') & 1) data &= ~0x04; // W
				if (GetAsyncKeyState('3') & 1) data &= ~0x08; // 3
				if (GetAsyncKeyState('X') & 1) data &= ~0x10; // X
			}
			break;
		case 3:
			if (bOut) {
				if (KEY_SCODE(0x49)) data &= ~0x02; // INSERT
				if (GetAsyncKeyState(VK_BACK) & 1) data &= ~0x04; // BACK
				if (KEY_SCODE(0x4E)) data &= ~0x08; // NEXT
				if (GetAsyncKeyState(VK_RIGHT) & 1) data &= ~0x10; // RIGHT
			} else {
				if (KEY_SCODE(0x41)) data &= ~0x02; // F8
				if (KEY_SCODE(0x4B)) data &= ~0x04; // PRIOR
				if (KEY_SCODE(0x4C)) data &= ~0x08; // DELETE
				if (KEY_SCODE(0x4A)) data &= ~0x10; // HOME
			}
			break;
		case 4:
			if (bOut) {
				if (GetAsyncKeyState('9') & 1) data &= ~0x02; // 9
				if (GetAsyncKeyState('I') & 1) data &= ~0x04; // I
				if (GetAsyncKeyState('L') & 1) data &= ~0x08; // L
				if (GetAsyncKeyState(VK_OEM_COMMA) & 1) data &= ~0x10; // COMMA
			}
			else {
				//if (GetAsyncKeyState(VK_F5) & 1) data &= ~0x02; // F5
				if (GetAsyncKeyState('O') & 1) data &= ~0x04; // O
				if (GetAsyncKeyState('0') & 1) data &= ~0x08; // 0
				if (GetAsyncKeyState(VK_OEM_PERIOD) & 1) data &= ~0x10; // PERIOD
			}
			break;
		case 5:
			if (bOut) {
				if (KEY_SCODE(0x30)) data &= ~0x02; // RBRACKET
				if (GetAsyncKeyState(VK_RETURN) & 1) data &= ~0x04; // RETURN
				if (GetAsyncKeyState(VK_UP) & 1) data &= ~0x08; // UP
				if (GetAsyncKeyState(VK_LEFT) & 1) data &= ~0x10; // LEFT
			} else {
				if (KEY_SCODE(0x40)) data &= ~0x02; // F7
				if (KEY_SCODE(0x2F)) data &= ~0x04; // LBRACKET
				if (GetAsyncKeyState(VK_OEM_5) & 1) data &= ~0x08; // BACKSLASH
				if (GetAsyncKeyState(VK_DOWN) & 1) data &= ~0x10; // DOWN
			}
			break;
		case 6:
			if (bOut) {
				if (GetAsyncKeyState('Q') & 1) data &= ~0x02; // Q
				if (KEY_SCODE(0x39)) data &= ~0x04; // CAPITAL
				if (GetAsyncKeyState('Z') & 1) data &= ~0x08; // Z
				if (KEY_SCODE(0x48)) data &= ~0x10; // Break
			} else {
				if (GetAsyncKeyState(VK_ESCAPE) & 1) data &= ~0x02; // ESCAPE
				if (GetAsyncKeyState('A') & 1) data &= ~0x04; // A
				if (GetAsyncKeyState('1') & 1) data &= ~0x08; // 1
				if (KEY_SCODE(0xE4) ||
					KEY_SCODE(0xE0)) data &= ~0x10; // LCONTROL
			}
			break;
		case 7:
			if (bOut) {
				if (GetAsyncKeyState('7') & 1) data &= ~0x02; // 7
				if (GetAsyncKeyState('Y') & 1) data &= ~0x04; // Y
				if (GetAsyncKeyState('K') & 1) data &= ~0x08; // K
				if (GetAsyncKeyState('M') & 1) data &= ~0x10; // M
			} else {
				if (GetAsyncKeyState(VK_F4) & 1) data &= ~0x02; // F4
				if (GetAsyncKeyState('U') & 1) data &= ~0x04; // U
				if (GetAsyncKeyState('8') & 1) data &= ~0x08; // 8
				if (GetAsyncKeyState('J') & 1) data &= ~0x10; // J
			}
			break;
		case 8:
			if (bOut) {
				if (KEY_SCODE(0x2D)) data &= ~0x02; // MINUS
				if (GetAsyncKeyState(186) & 1) data &= ~0x04; // SEMICOLON
				if (KEY_SCODE(0x34)) data &= ~0x08; // APOSTROPHE
				if (GetAsyncKeyState(VK_OEM_2) & 1) data &= ~0x10; // SLASH
			} else {
				if (KEY_SCODE(0x3F)) data &= ~0x02; // F6
				if (GetAsyncKeyState('P') & 1) data &= ~0x04; // P
				if (KEY_SCODE(0x2E)) data &= ~0x08; // EQUALS
				if (GetKeyState(VK_SHIFT) & 0x8000) data &= ~0x10; // SHIFT
			}
			break;
		case 9:
			if (bOut) {
				if (GetAsyncKeyState('T') & 1) data &= ~0x02; // T
				if (GetAsyncKeyState('H') & 1) data &= ~0x04; // H
				if (GetAsyncKeyState('N') & 1) data &= ~0x08; // N
				if (GetAsyncKeyState(VK_SPACE) & 1) data &= ~0x10; // Space
			}
			else {
				if (GetAsyncKeyState(VK_F3) & 1) data &= ~0x02; // F3
				if (GetAsyncKeyState('R') & 1) data &= ~0x04; // R
				if (GetAsyncKeyState('6') & 1) data &= ~0x08; // 6
				if (GetAsyncKeyState('B') & 1) data &= ~0x10; // B
			}
			break;
		case 10:
			if (bOut) {
			} else {
				data &= ~0x02;
			}
			break;
		case 11:
			if (bOut) {
		//		if (KEY_SCODE(0xXX)) data &= ~0x02; // LMENU
				if (KEY_SCODE(0x5C)) data &= ~0x04; // NUMPAD4
				if (KEY_SCODE(0x5F)) data &= ~0x08; // NUMPAD7
				if (KEY_SCODE(0x44)) data &= ~0x10; // F11
			} else {
				if (KEY_SCODE(0x45)) data &= ~0x02; // F12
				if (KEY_SCODE(0x59)) data &= ~0x04; // NUMPAD1
				if (KEY_SCODE(0x5A)) data &= ~0x08; // NUMPAD2
				if (KEY_SCODE(0x60)) data &= ~0x10; // NUMPAD8
			}
			break;
		case 12:
			if (bOut) {
				if (KEY_SCODE(0x56)) data &= ~0x02; // SUBTRACT
				if (KEY_SCODE(0x57)) data &= ~0x04; // ADD
				if (KEY_SCODE(0x55)) data &= ~0x08; // MULTIPLY
				if (KEY_SCODE(0x61)) data &= ~0x10; // NUMPAD9
			} else {
				if (KEY_SCODE(0x43)) data &= ~0x02; // F10
				if (KEY_SCODE(0x5D)) data &= ~0x04; // NUMPAD5
				if (KEY_SCODE(0x54)) data &= ~0x08; // DIVIDE
				if (KEY_SCODE(0x53)) data &= ~0x10; // NUMLOCK
			}
			break;
		case 13:
			if (bOut) {
				if (KEY_SCODE(0x35)) data &= ~0x02; // GRAVE
				if (KEY_SCODE(0x5E)) data &= ~0x04; // NUMPAD6
				if (KEY_SCODE(0xE2) ||			    // LALT
					KEY_SCODE(0xE6)) data &= ~0x08; // RALT
				if (KEY_SCODE(0x2C)) data &= ~0x10; // TAB
			} else {
				if (KEY_SCODE(0x42)) data &= ~0x02; // F9
				if (KEY_SCODE(0x5B)) data &= ~0x04; // NUMPAD3
				if (KEY_SCODE(0x63)) data &= ~0x08; // DECIMAL
				if (KEY_SCODE(0x62)) data &= ~0x10; // NUMPAD0
			}
			break;
	}
#else
	switch (ScanNo) {
		case 1:
			if (bOut) {
				if (KEY_SCODE(0x21)) data &= ~0x02; // 4
				if (KEY_SCODE(0x0A)) data &= ~0x04; // G
				if (KEY_SCODE(0x09)) data &= ~0x08; // F
				if (KEY_SCODE(0x06)) data &= ~0x10; // C
			} else {
				if (KEY_SCODE(0x3B)) data &= ~0x02; // F2
				if (KEY_SCODE(0x08)) data &= ~0x04; // E
				if (KEY_SCODE(0x22)) data &= ~0x08; // 5
				if (KEY_SCODE(0x19)) data &= ~0x10; // V
			}
			break;
		case 2:
			if (bOut) {
				if (KEY_SCODE(0x1F)) data &= ~0x02; // 2
				if (KEY_SCODE(0x07)) data &= ~0x04; // D
				if (KEY_SCODE(0x16)) data &= ~0x08; // S
				if (KEY_SCODE(0x4D)) data &= ~0x10; // END
			} else {
				if (KEY_SCODE(0x3A)) data &= ~0x02; // F1
				if (KEY_SCODE(0x1A)) data &= ~0x04; // W
				if (KEY_SCODE(0x20)) data &= ~0x08; // 3
				if (KEY_SCODE(0x1B)) data &= ~0x10; // X
			}
			break;
		case 3:
			if (bOut) {
				if (KEY_SCODE(0x49)) data &= ~0x02; // INSERT
				if (KEY_SCODE(0x2A)) data &= ~0x04; // BACK
				if (KEY_SCODE(0x4E)) data &= ~0x08; // NEXT
				if (KEY_SCODE(0x4F)) data &= ~0x10; // RIGHT
			} else {
				if (KEY_SCODE(0x41)) data &= ~0x02; // F8
				if (KEY_SCODE(0x4B)) data &= ~0x04; // PRIOR
				if (KEY_SCODE(0x4C)) data &= ~0x08; // DELETE
				if (KEY_SCODE(0x4A)) data &= ~0x10; // HOME
			}
			break;
		case 4:
			if (bOut) {
				if (KEY_SCODE(0x26)) data &= ~0x02; // 9
				if (KEY_SCODE(0x0C)) data &= ~0x04; // I
				if (KEY_SCODE(0x0F)) data &= ~0x08; // L
				if (KEY_SCODE(0x36)) data &= ~0x10; // COMMA
			} else {
				if (KEY_SCODE(0x3E)) data &= ~0x02; // F5
				if (KEY_SCODE(0x12)) data &= ~0x04; // O
				if (KEY_SCODE(0x27)) data &= ~0x08; // 0
				if (KEY_SCODE(0x37)) data &= ~0x10; // PERIOD
			}
			break;
		case 5:
			if (bOut) {
				if (KEY_SCODE(0x30)) data &= ~0x02; // RBRACKET
				if (KEY_SCODE(0x28) ||
					KEY_SCODE(0x58)) data &= ~0x04; // RETURN
				if (KEY_SCODE(0x52)) data &= ~0x08; // UP
				if (KEY_SCODE(0x50)) data &= ~0x10; // LEFT
			} else {
				if (KEY_SCODE(0x40)) data &= ~0x02; // F7
				if (KEY_SCODE(0x2F)) data &= ~0x04; // LBRACKET
				if (KEY_SCODE(0x31) ||
					KEY_SCODE(0x32)) data &= ~0x08; // BACKSLASH
				if (KEY_SCODE(0x51)) data &= ~0x10; // DOWN
			}
			break;
		case 6:
			if (bOut) {
				if (KEY_SCODE(0x14)) data &= ~0x02; // Q
				if (KEY_SCODE(0x39)) data &= ~0x04; // CAPITAL
				if (KEY_SCODE(0x1D)) data &= ~0x08; // Z
				if (KEY_SCODE(0x48)) data &= ~0x10; // Break
			} else {
				if (KEY_SCODE(0x29)) data &= ~0x02; // ESCAPE
				if (KEY_SCODE(0x04)) data &= ~0x04; // A
				if (KEY_SCODE(0x1E)) data &= ~0x08; // 1
				if (KEY_SCODE(0xE4) ||
					KEY_SCODE(0xE0)) data &= ~0x10; // LCONTROL
			}
			break;
		case 7:
			if (bOut) {
				if (KEY_SCODE(0x24)) data &= ~0x02; // 7
				if (KEY_SCODE(0x1C)) data &= ~0x04; // Y
				if (KEY_SCODE(0x0E)) data &= ~0x08; // K
				if (KEY_SCODE(0x10)) data &= ~0x10; // M
			} else {
				if (KEY_SCODE(0x3D)) data &= ~0x02; // F4
				if (KEY_SCODE(0x18)) data &= ~0x04; // U
				if (KEY_SCODE(0x25)) data &= ~0x08; // 8
				if (KEY_SCODE(0x0D)) data &= ~0x10; // J
			}
			break;
		case 8:
			if (bOut) {
				if (KEY_SCODE(0x2D)) data &= ~0x02; // MINUS
				if (KEY_SCODE(0x33)) data &= ~0x04; // SEMICOLON
				if (KEY_SCODE(0x34)) data &= ~0x08; // APOSTROPHE
				if (KEY_SCODE(0x38)) data &= ~0x10; // SLASH
			} else {
				if (KEY_SCODE(0x3F)) data &= ~0x02; // F6
				if (KEY_SCODE(0x13)) data &= ~0x04; // P
				if (KEY_SCODE(0x2E)) data &= ~0x08; // EQUALS
				if (KEY_SCODE(0xE1) ||				// LSHIFT
					KEY_SCODE(0xE5)) data &= ~0x10; // RSHIFT
			}
			break;
		case 9:
			if (bOut) {
				if (KEY_SCODE(0x17)) data &= ~0x02; // T
				if (KEY_SCODE(0x0B)) data &= ~0x04; // H
				if (KEY_SCODE(0x11)) data &= ~0x08; // N
				if (KEY_SCODE(0x2C)) data &= ~0x10; // Space
			} else {
				if (KEY_SCODE(0x3C)) data &= ~0x02; // F3
				if (KEY_SCODE(0x15)) data &= ~0x04; // R
				if (KEY_SCODE(0x23)) data &= ~0x08; // 6
				if (KEY_SCODE(0x05)) data &= ~0x10; // B
			}
			break;
		case 10:
			if (bOut) {
			} else {
				data &= ~0x02;
			}
			break;
		case 11:
			if (bOut) {
		//		if (KEY_SCODE(0xXX)) data &= ~0x02; // LMENU
				if (KEY_SCODE(0x5C)) data &= ~0x04; // NUMPAD4
				if (KEY_SCODE(0x5F)) data &= ~0x08; // NUMPAD7
				if (KEY_SCODE(0x44)) data &= ~0x10; // F11
			} else {
				if (KEY_SCODE(0x45)) data &= ~0x02; // F12
				if (KEY_SCODE(0x59)) data &= ~0x04; // NUMPAD1
				if (KEY_SCODE(0x5A)) data &= ~0x08; // NUMPAD2
				if (KEY_SCODE(0x60)) data &= ~0x10; // NUMPAD8
			}
			break;
		case 12:
			if (bOut) {
				if (KEY_SCODE(0x56)) data &= ~0x02; // SUBTRACT
				if (KEY_SCODE(0x57)) data &= ~0x04; // ADD
				if (KEY_SCODE(0x55)) data &= ~0x08; // MULTIPLY
				if (KEY_SCODE(0x61)) data &= ~0x10; // NUMPAD9
			} else {
				if (KEY_SCODE(0x43)) data &= ~0x02; // F10
				if (KEY_SCODE(0x5D)) data &= ~0x04; // NUMPAD5
				if (KEY_SCODE(0x54)) data &= ~0x08; // DIVIDE
				if (KEY_SCODE(0x53)) data &= ~0x10; // NUMLOCK
			}
			break;
		case 13:
			if (bOut) {
				if (KEY_SCODE(0x35)) data &= ~0x02; // GRAVE
				if (KEY_SCODE(0x5E)) data &= ~0x04; // NUMPAD6
				if (KEY_SCODE(0xE2) ||			    // LALT
					KEY_SCODE(0xE6)) data &= ~0x08; // RALT
				if (KEY_SCODE(0x2B)) data &= ~0x10; // TAB
			} else {
				if (KEY_SCODE(0x42)) data &= ~0x02; // F9
				if (KEY_SCODE(0x5B)) data &= ~0x04; // NUMPAD3
				if (KEY_SCODE(0x63)) data &= ~0x08; // DECIMAL
				if (KEY_SCODE(0x62)) data &= ~0x10; // NUMPAD0
			}
			break;
	}
#endif

	return data;
}
