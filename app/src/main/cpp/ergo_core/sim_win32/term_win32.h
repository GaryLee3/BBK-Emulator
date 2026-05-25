#ifndef		_TERM_WIN32_H_
#define		_TERM_WIN32_H_

#define		RENDER_WIDTH		256
#define		RENDER_HEIGHT		240

#define		MK_COLOR(r, g, b)	((b) | ((g) << 8) | ((r) << 16))

int   vo_create(int width, int height, int scale);
void  vo_destroy(void);
void* vo_get_frame(void);
int   vo_get_pitch(void);
void  vo_set_frame(void);
int   ev_poll(void* p);
int   key_scan(void);
void  vo_delay(unsigned long ms);

#endif
