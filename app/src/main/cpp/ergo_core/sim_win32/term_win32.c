#include	<windows.h>
#include	<process.h>
#include	<crtdbg.h>
#include	<malloc.h>
#include	<stdio.h>
#include	<string.h>
#include	"CWaveOut.h"

///////////////////////////////////////////////////////////////////////////////
//                          Misc functions
///////////////////////////////////////////////////////////////////////////////

int key_scan(void)
{
	if (GetAsyncKeyState(VK_END) & 0x0001)
		return VK_END;

	if (GetAsyncKeyState(VK_NEXT) & 0x0001)
		return VK_NEXT;

	if (GetAsyncKeyState(VK_PRIOR) & 0x0001)
		return VK_PRIOR;

	if (GetAsyncKeyState(VK_SPACE) & 0x0001)
		return VK_SPACE;

	if (GetAsyncKeyState(VK_RETURN) & 0x0001)
		return VK_RETURN;

	if (GetAsyncKeyState(VK_UP) & 0x0001)
		return VK_UP;

	if (GetAsyncKeyState(VK_DOWN) & 0x0001)
		return VK_DOWN;

	if (GetAsyncKeyState(VK_LEFT) & 0x0001)
		return VK_LEFT;

	if (GetAsyncKeyState(VK_RIGHT) & 0x0001)
		return VK_RIGHT;

	if (GetAsyncKeyState(VK_ESCAPE) & 0x0001)
		return VK_ESCAPE;

	if (GetAsyncKeyState(VK_F12) & 0x0001)
		return VK_F12;

	if (GetAsyncKeyState('S') & 0x0001)
		return 'S';

	if (GetAsyncKeyState('N') & 0x0001)
		return 'N';

	if (GetAsyncKeyState('B') & 0x0001)
		return 'B';

	if (GetAsyncKeyState('P') & 0x0001)
		return 'P';

	return 0;
}

int sys_thread_start(void* proc)
{
	int h;
	unsigned int dwThreadID;

	h = (int)CreateThread(NULL, 0, (LPTHREAD_START_ROUTINE)proc, 0, 0, &dwThreadID);

	return h;
}

void sys_thread_end(int h)
{
	WaitForSingleObject((HANDLE)h, INFINITE);
	CloseHandle((HANDLE)h);
}

int sys_event_create()
{
	return (int)CreateEvent(NULL, FALSE, FALSE, NULL);
}

void sys_event_set(int h)
{
	SetEvent((HANDLE)h);
}

void sys_event_reset(int h)
{
	ResetEvent((HANDLE)h);
}

void sys_event_wait(int h)
{
	WaitForSingleObject((HANDLE)h, INFINITE);
}

void sys_event_delete(int h)
{
	CloseHandle((HANDLE)h);
}

void sys_sleep(int ms)
{
	Sleep(ms);
}

static CWaveOut wo_aux;
int sys_aux_audio_open(void)
{
	CWaveOut_Init(&wo_aux);
	CWaveOut_Open(&wo_aux, 48000, 1);
	return 0;
}

int sys_aux_audio_write(const short* buf, int sample_count)
{
	return CWaveOut_WriteNotWait(&wo_aux, buf, sample_count * 2) / 2;
}

int sys_aux_audio_drain(void)
{
	CWaveOut_Drain(&wo_aux);
	return 0;
}

int sys_aux_audio_close(void)
{
	CWaveOut_Close(&wo_aux);
	CWaveOut_Done(&wo_aux);
	return 0;
}

///////////////////////////////////////////////////////////////////////////////

#include	<DDRAW.H>

LPDIRECTDRAW lpDD = 0;					// DirectDraw??
LPDIRECTDRAWSURFACE lpDDSPrimary = 0;	// ???
LPDIRECTDRAWSURFACE lpDDSBack = 0;		// ????
HWND g_hWnd = 0;
int nPitch;

unsigned char mouse_key;
signed short  mouse_delta_x;
signed short  mouse_delta_y;

LRESULT CALLBACK DD_WndProc(HWND hWnd, UINT iMsg, WPARAM wParam, LPARAM lParam)
{
	switch (iMsg)
	{
		case WM_KEYDOWN:
			//KBD_AddKey(wParam);
			return 0;
		case WM_TIMER:
			//TimerProc(wParam);
			break;
		case WM_NCPAINT:
			break;
		case WM_ERASEBKGND:
			break;
		case WM_LBUTTONDOWN:
			break;
		case WM_MOUSEMOVE:
			break;
		case WM_SIZE:
			break;
		case WM_DESTROY:
			if (g_hWnd)
				PostQuitMessage(0);
			break;
	}

	return DefWindowProc(hWnd, iMsg, wParam, lParam);
}

void DD_CreateWindow(int nWidth, int nHeight)
{
	int			w, h;
	WNDCLASSEX  wndclass;

	mouse_key = 0;
	mouse_delta_x = 0;
	mouse_delta_y = 0;

	wndclass.cbSize         = sizeof(wndclass);
	wndclass.style          = CS_HREDRAW | CS_VREDRAW | CS_DBLCLKS;
	wndclass.lpfnWndProc    = DD_WndProc;
	wndclass.cbClsExtra     = 0;
	wndclass.cbWndExtra     = 0;
	wndclass.hInstance      = 0;
	wndclass.hIcon          = 0;
	wndclass.hCursor        = LoadCursor(0, IDC_ARROW);
	wndclass.hbrBackground  = 0;
	wndclass.lpszMenuName   = 0;
	wndclass.lpszClassName  = "WIN32_DDRAW";
	wndclass.hIconSm        = 0;

	RegisterClassEx(&wndclass);

	// 使创建的窗口客户区为: nWidth nHeight
	w = GetSystemMetrics(SM_CXFIXEDFRAME) * 2 + nWidth;
	h = GetSystemMetrics(SM_CYFIXEDFRAME) * 2 + GetSystemMetrics(SM_CYCAPTION) + nHeight;

	g_hWnd = CreateWindowEx(WS_EX_ACCEPTFILES & ~WS_EX_APPWINDOW,
					"WIN32_DDRAW", "NES Test",
					WS_OVERLAPPEDWINDOW,// & ~WS_MAXIMIZEBOX,// & ~WS_SIZEBOX,
					(GetSystemMetrics(SM_CXSCREEN) - w) >> 1,
					(GetSystemMetrics(SM_CYSCREEN) - h) >> 1,
					//0,0,
					w, h, 0, 0, 0, 0);

	ShowWindow(g_hWnd, SW_NORMAL);
	UpdateWindow(g_hWnd);
}

void DD_DestroyWindow(void)
{
	if (g_hWnd)
	{
		HWND hWnd = g_hWnd;

		g_hWnd = 0;

		DestroyWindow(hWnd);
	}
}

void vo_destroy(void)
{
	KillTimer(g_hWnd, 0);

	if (lpDD)
	{
		if (lpDDSPrimary)
		{
			IDirectDraw_Release(lpDDSPrimary);
			lpDDSPrimary = 0;
		}

		if (lpDDSBack)
		{
			IDirectDraw_Release(lpDDSBack);
			lpDDSBack = 0;
		}

		IDirectDraw_Release(lpDD);

		lpDD = 0;
	}

	DD_DestroyWindow();
}

int vo_create(int width, int height, int scale)
{
	DWORD dwFlags;
	HRESULT ddrval;
	DDSURFACEDESC ddsd;

	DD_CreateWindow(width * scale, height * scale);
	if (0 == g_hWnd) return -1;

	// 创建DirectDraw对象
	ddrval = DirectDrawCreate(NULL, &lpDD, NULL);

	// 设置协作级别
	dwFlags = DDSCL_NORMAL;// | DDSCL_FULLSCREEN | DDSCL_EXCLUSIVE;
	ddrval  = IDirectDraw_SetCooperativeLevel(lpDD, g_hWnd, dwFlags);

	// 创建主页面
	// !!注意,我的显示器设置为32位真彩,创建出的DirectDraw对象的一个像素占4byte,
	ZeroMemory(&ddsd, sizeof(ddsd));

	ddsd.dwSize         = sizeof(ddsd);
	ddsd.dwFlags        = DDSD_CAPS;
	ddsd.ddsCaps.dwCaps = DDSCAPS_PRIMARYSURFACE;

	ddrval = IDirectDraw_CreateSurface(lpDD, &ddsd, &lpDDSPrimary, 0);
	if (ddrval != DD_OK)
	{
		vo_destroy();
		return -1;
	}

	//创建缓冲页面
	ZeroMemory(&ddsd, sizeof(ddsd));

	ddsd.dwSize         = sizeof(ddsd);
	ddsd.dwFlags        = DDSD_CAPS | DDSD_WIDTH | DDSD_HEIGHT;
	ddsd.ddsCaps.dwCaps = DDSCAPS_OFFSCREENPLAIN | DDSCAPS_VIDEOMEMORY;
	ddsd.dwWidth        = width;
	ddsd.dwHeight       = height;

	ddrval = IDirectDraw_CreateSurface(lpDD, &ddsd, &lpDDSBack, 0);
	if (ddrval != DD_OK)
	{
		vo_destroy();
		return -1;
	}

	SetTimer(g_hWnd, 0, 1, 0);

	return 0;
}

void* vo_get_frame(void)
{
	DDSURFACEDESC ddsd;

	ZeroMemory(&ddsd, sizeof(ddsd));
	ddsd.dwSize = sizeof(ddsd);

	IDirectDrawSurface_Lock(lpDDSBack, 0, &ddsd,
			DDLOCK_WRITEONLY | DDLOCK_SURFACEMEMORYPTR | DDLOCK_WAIT,
			0);

	nPitch = ddsd.lPitch;

	return ddsd.lpSurface;
}

int vo_get_pitch(void)
{
	return nPitch;
}

void vo_set_frame(void)
{
	RECT	rt;
	POINT	pt;

	IDirectDrawSurface_Unlock(lpDDSBack, 0);

	if (0 == g_hWnd) return;

//	if (0 == ShowWindow(hWnd, SW_SHOWNA)) return;

	pt.x = pt.y = 0;
	GetClientRect(g_hWnd, &rt);
	ClientToScreen(g_hWnd, &pt);
	OffsetRect(&rt, pt.x, pt.y);

	if (IDirectDrawSurface_Blt(lpDDSPrimary, &rt, lpDDSBack, 0, 0, 0) == DDERR_SURFACELOST)
	{
		IDirectDrawSurface_Restore(lpDDSPrimary);
		IDirectDrawSurface_Restore(lpDDSBack);
	}
}

int ev_poll(void* p)
{
	MSG		msg;
	static BOOL m_bCaptured = FALSE;

	if (PeekMessage(&msg, 0, WM_TIMER, WM_TIMER, PM_REMOVE))
	{
		TranslateMessage(&msg);
		DispatchMessage(&msg);

		if (p)
		{
			PMSG pMsg = p;

			*pMsg = msg;
		}

		return msg.message;
	}

	if (PeekMessage(&msg, 0, 0, 0, PM_REMOVE))
	{
		if (WM_QUIT == msg.message)
			return WM_QUIT;

		TranslateMessage(&msg);

		switch (msg.message) {
			int nKey;
//			int m_nMouseKey;
		case WM_LBUTTONDOWN:
		case WM_LBUTTONDBLCLK:
		case WM_MBUTTONDOWN:
		case WM_MBUTTONDBLCLK:
		case WM_RBUTTONDOWN:
		case WM_RBUTTONDBLCLK:
		case WM_LBUTTONUP:
		case WM_MBUTTONUP:
		case WM_RBUTTONUP:
//		case WM_MOUSEMOVE:
			// M R L
			nKey  = (msg.wParam & MK_RBUTTON) ? 2 : 0;
			nKey |= (msg.wParam & MK_MBUTTON) ? 4 : 0;
			nKey |= (msg.wParam & MK_LBUTTON) ? 1 : 0;

//			m_nMouseKey |= nKey;
			mouse_key = nKey;
			//printf("%d", mouse_key & 1);
			break;
		}

		if (WM_LBUTTONDOWN == msg.message)
		{
			if (!m_bCaptured) {
				SetCapture(g_hWnd);
				ShowCursor(FALSE);
				m_bCaptured = TRUE;
			}
		}
		else if (WM_RBUTTONDBLCLK == msg.message)
		{
			if (m_bCaptured) {
				ReleaseCapture();
				ShowCursor(TRUE);
				m_bCaptured = FALSE;
			}
		}
		else if (WM_MOUSEMOVE == msg.message)
		{
			if (m_bCaptured) {
				INT nKey;
				INT nFlags;
				POINT ptMouse;
				INT nMouseDeltaX;
				INT nMouseDeltaY;
				static POINT m_ptPrevMouse = { 0,0 };

				ptMouse.x = LOWORD(msg.lParam);
				ptMouse.y = HIWORD(msg.lParam);

				RECT rtClient;
				GetClientRect(msg.hwnd, &rtClient);

				POINT ptClient;
				RECT rtScreen;

				ptClient.x = 0;
				ptClient.y = 0;

				ClientToScreen(msg.hwnd, &ptClient);

				rtScreen.left = ptClient.x;
				rtScreen.top = ptClient.y;
				rtScreen.right = ptClient.x + rtClient.right - rtClient.left;
				rtScreen.bottom = ptClient.y + rtClient.bottom - rtClient.top;

				nMouseDeltaX = 0;
				nMouseDeltaY = 0;

				if (PtInRect(&rtClient, ptMouse)) {
					ptMouse.x = (ptMouse.x - rtClient.left) * 256 / (rtClient.right - rtClient.left);
					ptMouse.y = (ptMouse.y - rtClient.top) * 240 / (rtClient.bottom - rtClient.top);

					nMouseDeltaX = ptMouse.x - m_ptPrevMouse.x;
					nMouseDeltaY = ptMouse.y - m_ptPrevMouse.y;

					m_ptPrevMouse.x = ptMouse.x;
					m_ptPrevMouse.y = ptMouse.y;
				}
				else {
					ptMouse.x = (rtScreen.left + rtScreen.right) / 2;
					ptMouse.y = (rtScreen.top + rtScreen.bottom) / 2;

					SetCursorPos(ptMouse.x, ptMouse.y);

					nMouseDeltaX = 0;
					nMouseDeltaY = 0;

					m_ptPrevMouse.x = 256 / 2;
					m_ptPrevMouse.y = 240 / 2;
				}

				if (nMouseDeltaX > 255) nMouseDeltaX = 255;
				if (nMouseDeltaY > 255) nMouseDeltaY = 255;
				if (nMouseDeltaX < -255) nMouseDeltaX = -255;
				if (nMouseDeltaY < -255) nMouseDeltaY = -255;

				mouse_delta_x = nMouseDeltaX;
				mouse_delta_y = nMouseDeltaY;
			}
		}

		DispatchMessage(&msg);

		if (p)
		{
			PMSG pMsg = p;

			*pMsg = msg;
		}

		return msg.message;
	}

	return WM_NULL;
}

void vo_delay(unsigned long ms)
{
	Sleep(ms);
}

/******************************************************************************
                               END  OF  FILE
******************************************************************************/
