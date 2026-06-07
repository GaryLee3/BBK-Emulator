#ifndef BBK5980_CORE_H_
#define BBK5980_CORE_H_

#include <cstdint>

extern "C" {

int bbk5980_load(const char* data_path, const char* flash_path);
void bbk5980_unload();
int bbk5980_step_frame();
int bbk5980_copy_frame(uint32_t* target, int pixel_count);
int bbk5980_frame_width();
int bbk5980_frame_height();
int bbk5980_is_loaded();
void bbk5980_set_key(int usage, int pressed);
int bbk5980_audio_sample_rate();
int bbk5980_read_audio(short* out, int max_samples);
const char* bbk5980_last_error();

}

void BBK5980_PushSpeechPcm(const short* samples, int sample_count, int sample_rate);

#endif
