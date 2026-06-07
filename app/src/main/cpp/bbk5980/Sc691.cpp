#include "stdhdr.h"
#include "bbk5980_core.h"

#include <chrono>
#include <condition_variable>
#include <mutex>
#include <thread>
#include <vector>

long start_decode_melp(short* output, long* p_freq);

extern BOOL bIsHalt;

namespace {

constexpr int kMaxMelpSamples = 0x80000;

std::mutex g_mutex;
std::condition_variable g_cv;
std::thread g_thread;
bool g_running = false;
bool g_byte_ready = false;
bool g_stop_decode = false;
BYTE g_stream_byte = 0;
int g_byte_high_low = 1;
int g_master_command = 0;
int g_command_level = 0;
int g_param_count = 0;
unsigned short g_melp_data = 0;
int g_bits_left = 0;
std::vector<short> g_speech;

void (*g_set_in_ready)(BOOL) = nullptr;
void (*g_set_out_ready)(BOOL) = nullptr;

void set_in_ready(BOOL value) {
    if (g_set_in_ready) g_set_in_ready(value);
}

void set_out_ready(BOOL value) {
    if (g_set_out_ready) g_set_out_ready(value);
}

void get_bits_init_locked() {
    g_bits_left = 0;
    g_melp_data = 0;
}

void decoder_loop() {
    while (true) {
        {
            std::lock_guard<std::mutex> lock(g_mutex);
            if (!g_running) break;
        }

        long freq = 0;
        long length_bytes = start_decode_melp(g_speech.data(), &freq);
        if (length_bytes > 0 && freq > 0) {
            set_in_ready(FALSE);
            BOOL mcu_halt_flag = bIsHalt;
            bIsHalt = TRUE;
            BBK5980_PushSpeechPcm(g_speech.data(),
                                  static_cast<int>(length_bytes / sizeof(short)),
                                  static_cast<int>(freq));
            long playback_ms = length_bytes * 500 / freq;
            if (playback_ms > 0) {
                std::this_thread::sleep_for(std::chrono::milliseconds(playback_ms));
            }
            bIsHalt = mcu_halt_flag;
            set_out_ready(TRUE);
        } else {
            std::unique_lock<std::mutex> lock(g_mutex);
            if (!g_running) break;
            g_cv.wait_for(lock, std::chrono::milliseconds(1));
        }
    }
}

}

short get_nbits(int bits) {
    std::unique_lock<std::mutex> lock(g_mutex);
    if (g_bits_left < bits) {
        g_melp_data <<= 8;
        set_in_ready(TRUE);
        g_cv.wait(lock, [] { return g_byte_ready || g_stop_decode || !g_running; });
        if (g_stop_decode || !g_running) {
            g_stop_decode = false;
            get_bits_init_locked();
            return -1;
        }
        g_melp_data |= g_stream_byte;
        g_bits_left += 8;
        g_byte_ready = false;
    }

    unsigned short data = static_cast<unsigned short>(g_melp_data << (16 - g_bits_left));
    data >>= 16 - bits;
    g_bits_left -= bits;
    return static_cast<short>(data);
}

void get_bits_init() {
    std::lock_guard<std::mutex> lock(g_mutex);
    get_bits_init_locked();
}

void SC691_Reset() {
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        g_byte_high_low = 1;
        g_stop_decode = true;
        g_byte_ready = false;
        g_command_level = 0;
        g_param_count = 0;
        get_bits_init_locked();
    }
    set_in_ready(TRUE);
    set_out_ready(FALSE);
    g_cv.notify_all();
}

BOOL SC691_Init(void (*in_rdy)(BOOL), void (*out_rdy)(BOOL)) {
    g_set_in_ready = in_rdy;
    g_set_out_ready = out_rdy;
    g_speech.assign(kMaxMelpSamples, 0);
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        g_running = true;
    }
    g_thread = std::thread(decoder_loop);
    SC691_Reset();
    return TRUE;
}

BOOL SC691_Destroy() {
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        g_running = false;
        g_stop_decode = true;
        g_byte_ready = true;
    }
    g_cv.notify_all();
    if (g_thread.joinable()) {
        g_thread.join();
    }
    g_speech.clear();
    g_set_in_ready = nullptr;
    g_set_out_ready = nullptr;
    return TRUE;
}

void SC691_WriteCommand(BYTE data) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_command_level == 0) {
        g_master_command = data;
        g_command_level++;
        switch (g_master_command) {
            case 1: g_param_count = 6; break;
            case 2: g_param_count = 1; break;
            case 3: g_param_count = 2; break;
            case 4: g_param_count = 1; g_stop_decode = false; break;
            case 5: g_param_count = 1; g_stop_decode = true; break;
            case 10: g_param_count = 5; break;
            default: g_param_count = 1; break;
        }
    } else if (g_param_count > 0) {
        g_param_count--;
        if (g_param_count == 0) g_command_level = 0;
    }
    g_cv.notify_all();
}

void SC691_WriteData(BYTE data) {
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        if (g_byte_high_low) {
            g_stream_byte = static_cast<BYTE>(data << 4);
            g_byte_high_low = 0;
        } else {
            g_stream_byte = static_cast<BYTE>(g_stream_byte | (data & 0x0F));
            g_byte_high_low = 1;
            g_byte_ready = true;
            set_in_ready(FALSE);
        }
    }
    g_cv.notify_all();
}

BYTE SC691_ReadData() {
    static int nibble = 0;
    static const BYTE rets[] = {0, 0, 5, 5};
    BYTE ret = rets[nibble++];
    if (nibble == 4) {
        nibble = 0;
        set_out_ready(FALSE);
    }
    return ret;
}

BYTE SC691_Strobe(BYTE data, BOOL data_cmd, BOOL r_w) {
    if (r_w) {
        return SC691_ReadData();
    }
    if (data_cmd) {
        SC691_WriteData(data);
    } else {
        SC691_WriteCommand(data);
    }
    return 0;
}
