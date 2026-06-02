#include <chrono>
#include <condition_variable>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <algorithm>
#include <atomic>
#include <mutex>
#include <string>
#include <thread>
#include <unordered_map>

extern "C" {
#include "nes_apu.h"
#include "nes_fdc.h"
#include "nes_main.h"
#include "nes_mapper.h"
#include "nes_ppu.h"
#include "sys_cfg.h"
#include "vnes/ppu_vnes.h"
}

extern FDC theFDC;
extern "C" void MAP171_GetLpcDebugStats(char* buffer, int buffer_size);

extern "C" {

void Joy_Reset(void);
void yx_trace_reset_boot_budgets(void);
void yx_apu_trace_reset_boot_budget(void);

unsigned char kbd_led_ctl = 0;
volatile unsigned char key_bitmap[32] = {};
int joy1_status = 0;
int joy2_status = 0;
int sb2k_std_joy_enabled = 0;
unsigned char mouse_key = 0;
signed short mouse_delta_x = 0;
signed short mouse_delta_y = 0;

int is_emu_running = 0;
volatile int event_gui_done = 0;
int emu_hard_reset = 0;
int emu_video_filter = 1;
int emu_disk_led_show = 1;

ergo_sys_cfg_t g_ergo_sys_cfg = {};

u8 frame = 0;
u8 nes_frame_cnt = 0;
int MapperNo = 0;
int MapperVariant = 0;
int bbk_android_machine_type = 0;
int yuxing_cdv_mode = 0;
unsigned char yuxing_cdv_header[0x800] = {};
unsigned char yuxing_cdv_trainer[0x2000] = {};
int yuxing_cdv_trainer_size = 0;
int NES_scanline = 0;
int VROM_1K_SIZE = 0;
int VROM_8K_SIZE = 0;
u32 NESrom_crc32 = 0;

int PADdata0 = 0;
int PADdata1 = 0;
int PADdata = 0;
u8 lianan_biao = 0;

u8* NES_RAM_Alloced = nullptr;
u8* NES_RAM = nullptr;
u8* NES_SRAM = nullptr;
NES_header* RomHeader = nullptr;
MAPPER* NES_Mapper = nullptr;
Mapper1Res* MAP1 = nullptr;
MapperCommRes* MAPx = nullptr;
void* MapperContext = nullptr;

u8* spr_ram = nullptr;
ppu_data* ppu = nullptr;
u8* VROM_banks = nullptr;
u8* VROM_tiles = nullptr;
uint8* PPU_VRAM_banks[12] = {};
uint8* PPU_tile_banks[8] = {};
uint8* PPU_patterntables = nullptr;
int FX = 0;

apu_t* apu = nullptr;
u16* wave_buffers = nullptr;
u16* i2sbuf1 = nullptr;
u16* i2sbuf2 = nullptr;

u8* romfile = nullptr;
unsigned int NES_Palette_argb8888[64] = {};
unsigned char VPPU_FB[SCREEN_WIDTH * SCREEN_HEIGHT] = {};

void* mymalloc(int, int size) {
    return std::calloc(1, static_cast<size_t>(size));
}

void myfree(int, void* d) {
    std::free(d);
}

void mymemset(void* s, u8 c, u32 count) {
    std::memset(s, c, count);
}

void defe_restart(int) {}

u8 nes_load_for_flash(int, int) { return 2; }
void nes_set_window(void) {}
void nes_get_gamepadval(void) {}
void nes_emulate_frame(void) {}
void debug_6502(u16, u8) {}

void nes_i2s_dma_tx_callback(void) {}
int nes_sound_open(int, int) { return 0; }
void nes_sound_close(void) {}

void bbk_android_set_disk_image_path(const char* path) {
    if (!path) {
        g_ergo_sys_cfg.str[0] = '\0';
        return;
    }
    std::strncpy(g_ergo_sys_cfg.str, path, sizeof(g_ergo_sys_cfg.str) - 1);
    g_ergo_sys_cfg.str[sizeof(g_ergo_sys_cfg.str) - 1] = '\0';
}

const char* bbk_android_core_summary(void) {
    return "BBK core linked: VNES CPU, VNES PPU, APU, joystick/keyboard matrix, "
           "mapper 0/169/171, FDC, Yuxing VCD media, and LPC D6 speech synth. Native APIs now support "
           "path-based ROM loading, single-frame stepping, and ARGB framebuffer export.";
}

}

#if defined(BBK_ANDROID) && !defined(NDEBUG)
extern "C" void bbk_android_debug_log_write(const char* text);
#endif

namespace {

struct EventState {
    std::mutex mutex;
    std::condition_variable cv;
    bool signaled = false;
};

std::mutex g_runtime_mutex;
std::unordered_map<int, EventState*> g_events;
std::unordered_map<int, std::thread*> g_threads;
int g_next_handle = 1;

constexpr int kFrameWidth = NES_DW;
constexpr int kFrameHeight = NES_DH;
constexpr int kFetchCycles = 8;
constexpr int kAudioSourceApu = 0;
constexpr int kAudioSourceSpeech = 1;
constexpr int kAudioSourceDac = 2;
constexpr int kAudioCapacity = APU_SAMPLE_RATE * 2;
constexpr int kDacAudioTargetFill = APU_SAMPLE_RATE / 4;
constexpr int kDacAudioBackpressureWaitMs = 2;
constexpr int kMachineBbk = 0;
constexpr int kMachineSb2k = 1;
constexpr int kMachineYuxing98 = 2;
constexpr int kMachineYuxingVcdPlayer = 3;
constexpr int kPrinterEventData = 1;
constexpr int kPrinterEventSb2kReset = 2;
constexpr int kPrinterEventCapacity = 32768;
#if defined(BBK_ANDROID) && !defined(NDEBUG)
constexpr bool kEnableSb2kVirtualPrinter = true;
#else
constexpr bool kEnableSb2kVirtualPrinter = false;
#endif

struct VideoTiming {
    const char* name;
    int scan_line_nmi;
    int scan_line_total;
    int h_draw_cycles;
    int h_blank_cycles;
    int scanline_end_cycles;
};

constexpr VideoTiming kDendyTiming = {"dendy", 291, 312, 1028, 338, 2};
constexpr VideoTiming kNtscTiming = {"ntsc", 241, 262, 1024, 340, 4};

std::mutex g_core_mutex;
bool g_core_loaded = false;
bool g_mapper_initialized = false;
std::string g_last_error = "No ROM loaded.";
uint32_t g_frame_argb[kFrameWidth * kFrameHeight] = {};
VideoTiming g_video_timing = kDendyTiming;

struct AudioRing {
    std::mutex mutex;
    std::condition_variable cv;
    int16_t samples[kAudioCapacity] = {};
    int read = 0;
    int write = 0;
    int count = 0;
    uint64_t pushed = 0;
    uint64_t read_samples = 0;
    uint64_t dropped = 0;
    uint64_t overwritten = 0;
    uint64_t read_calls = 0;
    uint64_t empty_reads = 0;
    uint64_t short_reads = 0;
    int high_water = 0;
};

AudioRing g_apu_audio;
AudioRing g_speech_audio;
AudioRing g_dac_audio;
std::mutex g_debug_stats_mutex;
std::atomic<long long> g_frame_count{0};
std::atomic<long long> g_frame_overruns{0};
std::atomic<long long> g_frame_us_total{0};
std::atomic<long long> g_frame_us_max{0};
std::atomic<long long> g_frame_copy_skips{0};
std::atomic<int> g_mouse_requested{0};
std::atomic<int> g_printer_trace_budget{0};
std::atomic<int> g_printer_port_trace_budget{0};
std::atomic<int> g_printer_sb2k_eio_trace_budget{0};
std::atomic<int> g_printer_sb2k_joy_trace_budget{0};
std::mutex g_debug_log_mutex;
std::string g_debug_log_path;
constexpr long kDebugLogMaxBytes = 4L * 1024L * 1024L;

struct PrinterEventRing {
    std::mutex mutex;
    uint8_t bytes[kPrinterEventCapacity] = {};
    int read = 0;
    int write = 0;
    int count = 0;
    uint64_t dropped = 0;
};

PrinterEventRing g_printer_events;

struct PrinterPortState {
    std::mutex mutex;
    uint8_t data_latch = 0;
    bool has_data_latch = false;
    bool data_latch_accepted = false;
    bool select = true;
    bool paper_out = false;
    bool error = false;
    bool ack = true;
    bool busy_n = true;
    bool strobe_n = true;
    bool line_feed_n = true;
    bool reset = false;
    int busy_ticks = 0;
    int ack_ticks = 0;
    uint64_t data_writes = 0;
    uint64_t control_writes = 0;
    uint64_t status_reads = 0;
    uint64_t sb2k_eio_status_reads = 0;
    uint64_t sb2k_joy_status_reads = 0;
    uint64_t strobe_edges = 0;
    uint64_t strobe_no_data = 0;
    uint64_t accepted_bytes = 0;
};

PrinterPortState g_printer_port;

AudioRing* audio_ring_for_source(int source) {
    if (source == kAudioSourceApu) return &g_apu_audio;
    if (source == kAudioSourceSpeech) return &g_speech_audio;
    if (source == kAudioSourceDac) return &g_dac_audio;
    return nullptr;
}

bool is_yuxing_vcd_direct_bin_machine() {
    return bbk_android_machine_type == kMachineYuxingVcdPlayer;
}

bool should_report_mouse_request() {
    return bbk_android_machine_type == kMachineBbk
            || bbk_android_machine_type == kMachineYuxing98
            || bbk_android_machine_type == kMachineYuxingVcdPlayer;
}

void audio_flush(AudioRing& ring) {
    std::lock_guard<std::mutex> lock(ring.mutex);
    ring.read = 0;
    ring.write = 0;
    ring.count = 0;
    ring.cv.notify_all();
}

void audio_clear(AudioRing& ring) {
    std::lock_guard<std::mutex> lock(ring.mutex);
    ring.read = 0;
    ring.write = 0;
    ring.count = 0;
    ring.pushed = 0;
    ring.read_samples = 0;
    ring.dropped = 0;
    ring.overwritten = 0;
    ring.read_calls = 0;
    ring.empty_reads = 0;
    ring.short_reads = 0;
    ring.high_water = 0;
    ring.cv.notify_all();
}

void audio_clear_all() {
    audio_clear(g_apu_audio);
    audio_clear(g_speech_audio);
    audio_clear(g_dac_audio);
    g_frame_count.store(0);
    g_frame_overruns.store(0);
    g_frame_us_total.store(0);
    g_frame_us_max.store(0);
    g_frame_copy_skips.store(0);
}

void printer_reset_events() {
    {
        std::lock_guard<std::mutex> lock(g_printer_events.mutex);
        g_printer_events.read = 0;
        g_printer_events.write = 0;
        g_printer_events.count = 0;
        g_printer_events.dropped = 0;
    }
    {
        std::lock_guard<std::mutex> lock(g_printer_port.mutex);
        g_printer_port.data_latch = 0;
        g_printer_port.has_data_latch = false;
        g_printer_port.data_latch_accepted = false;
        g_printer_port.select = true;
        g_printer_port.paper_out = false;
        g_printer_port.error = false;
        g_printer_port.ack = true;
        g_printer_port.busy_n = true;
        g_printer_port.strobe_n = true;
        g_printer_port.line_feed_n = true;
        g_printer_port.reset = false;
        g_printer_port.busy_ticks = 0;
        g_printer_port.ack_ticks = 0;
        g_printer_port.data_writes = 0;
        g_printer_port.control_writes = 0;
        g_printer_port.status_reads = 0;
        g_printer_port.sb2k_eio_status_reads = 0;
        g_printer_port.sb2k_joy_status_reads = 0;
        g_printer_port.strobe_edges = 0;
        g_printer_port.strobe_no_data = 0;
        g_printer_port.accepted_bytes = 0;
    }
    g_printer_trace_budget.store(64);
    g_printer_port_trace_budget.store(160);
    g_printer_sb2k_eio_trace_budget.store(96);
    g_printer_sb2k_joy_trace_budget.store(96);
}

void printer_push_byte_locked(uint8_t value) {
    if (g_printer_events.count == kPrinterEventCapacity) {
        g_printer_events.read = (g_printer_events.read + 1) % kPrinterEventCapacity;
        g_printer_events.count--;
        g_printer_events.dropped++;
    }
    g_printer_events.bytes[g_printer_events.write] = value;
    g_printer_events.write = (g_printer_events.write + 1) % kPrinterEventCapacity;
    g_printer_events.count++;
}

void printer_push_event(uint8_t type, uint8_t value) {
    std::lock_guard<std::mutex> lock(g_printer_events.mutex);
    while (g_printer_events.count > kPrinterEventCapacity - 2) {
        g_printer_events.read = (g_printer_events.read + 1) % kPrinterEventCapacity;
        g_printer_events.count--;
        g_printer_events.dropped++;
    }
    printer_push_byte_locked(type);
    printer_push_byte_locked(value);
}

int printer_read_events(uint8_t* target, int max_bytes) {
    if (!target || max_bytes <= 1) return 0;
    if ((max_bytes & 1) != 0) max_bytes--;
    std::lock_guard<std::mutex> lock(g_printer_events.mutex);
    int n = std::min(max_bytes, g_printer_events.count);
    if ((n & 1) != 0) n--;
    for (int i = 0; i < n; ++i) {
        target[i] = g_printer_events.bytes[g_printer_events.read];
        g_printer_events.read = (g_printer_events.read + 1) % kPrinterEventCapacity;
    }
    g_printer_events.count -= n;
    return n;
}

void printer_mark_sb2k_ready_locked() {
    g_printer_port.select = true;
    g_printer_port.paper_out = false;
    g_printer_port.error = false;
    g_printer_port.busy_ticks = 0;
    g_printer_port.ack_ticks = 0;
    g_printer_port.busy_n = true;
    g_printer_port.ack = true;
}

void printer_mark_bbk_ready_locked() {
    g_printer_port.paper_out = false;
    g_printer_port.error = false;
    g_printer_port.busy_ticks = 0;
    g_printer_port.ack_ticks = 0;
    g_printer_port.busy_n = true;
    g_printer_port.ack = true;
}

void printer_step_locked() {
    if (bbk_android_machine_type == kMachineSb2k) {
        printer_mark_sb2k_ready_locked();
        return;
    }
    if (g_printer_port.busy_ticks > 0) {
        g_printer_port.busy_ticks--;
        g_printer_port.busy_n = false;
        g_printer_port.ack = true;
        if (g_printer_port.busy_ticks == 0) {
            g_printer_port.busy_n = true;
            g_printer_port.ack_ticks = 2;
        }
        return;
    }
    if (g_printer_port.ack_ticks > 0) {
        g_printer_port.ack_ticks--;
        g_printer_port.busy_n = true;
        g_printer_port.ack = false;
        if (g_printer_port.ack_ticks == 0) {
            g_printer_port.ack = true;
        }
        return;
    }
    g_printer_port.busy_n = true;
    g_printer_port.ack = true;
}

bool printer_accept_bbk_byte_locked(uint8_t data, uint8_t* accepted) {
    if (!accepted) return false;
    g_printer_port.data_writes++;
    g_printer_port.data_latch = data;
    g_printer_port.has_data_latch = true;
    g_printer_port.data_latch_accepted = true;
    printer_mark_bbk_ready_locked();
    g_printer_port.accepted_bytes++;
    *accepted = data;
    return true;
}

bool printer_accept_sb2k_byte_locked(uint8_t data, uint8_t* accepted) {
    if (!accepted) return false;
    g_printer_port.data_writes++;
    g_printer_port.data_latch = data;
    g_printer_port.has_data_latch = true;
    g_printer_port.data_latch_accepted = true;
    printer_mark_sb2k_ready_locked();
    g_printer_port.accepted_bytes++;
    *accepted = data;
    return true;
}

bool printer_set_bbk_lines_locked(
        bool strobe_n, bool line_feed_n, bool reset, bool select_n, uint8_t* accepted) {
    const bool old_strobe_n = g_printer_port.strobe_n;
    bool has_event = false;
    g_printer_port.control_writes++;
    g_printer_port.strobe_n = strobe_n;
    g_printer_port.line_feed_n = line_feed_n;
    g_printer_port.reset = reset;
    g_printer_port.select = !select_n;
    if (old_strobe_n && !strobe_n) {
        g_printer_port.strobe_edges++;
        if (accepted && g_printer_port.has_data_latch && !g_printer_port.data_latch_accepted) {
            printer_mark_bbk_ready_locked();
            g_printer_port.accepted_bytes++;
            g_printer_port.data_latch_accepted = true;
            *accepted = g_printer_port.data_latch;
            has_event = true;
        } else if (!g_printer_port.has_data_latch) {
            g_printer_port.strobe_no_data++;
        }
    }
    if (reset) {
        g_printer_port.has_data_latch = false;
        g_printer_port.data_latch_accepted = false;
    }
    printer_mark_bbk_ready_locked();
    return has_event;
}

void printer_set_sb2k_lines_locked(
        bool strobe_n, bool line_feed_n, bool reset, bool select_n) {
    const bool old_strobe_n = g_printer_port.strobe_n;
    g_printer_port.control_writes++;
    g_printer_port.strobe_n = strobe_n;
    g_printer_port.line_feed_n = line_feed_n;
    g_printer_port.reset = reset;
    (void) select_n;
    if (old_strobe_n && !strobe_n) {
        g_printer_port.strobe_edges++;
    }
    printer_mark_sb2k_ready_locked();
}

uint8_t printer_bbk_status_locked() {
    g_printer_port.status_reads++;
    printer_step_locked();
    uint8_t status = 0;
    if (!g_printer_port.error) status |= 0x08;
    status |= 0x10;
    if (g_printer_port.paper_out) status |= 0x20;
    if (!g_printer_port.ack) status |= 0x40;
    if (g_printer_port.busy_n) status |= 0x80;
    return status;
}

uint8_t printer_sb2k_eio_pc_status_locked(uint8_t reg4026);
uint8_t printer_sb2k_eio_ready_status_locked(uint8_t reg4026);

uint8_t printer_sb2k_eio_status_locked(uint8_t reg4026) {
    g_printer_port.status_reads++;
    g_printer_port.sb2k_eio_status_reads++;
    printer_mark_sb2k_ready_locked();
    return printer_sb2k_eio_pc_status_locked(reg4026);
}

uint8_t printer_sb2k_eio_pc_status_locked(uint8_t reg4026) {
    uint8_t status = reg4026;
    if (!g_printer_port.ack) status &= static_cast<uint8_t>(~0x08u);
    if (!g_printer_port.paper_out) status &= static_cast<uint8_t>(~0x10u);
    if (!g_printer_port.select) status &= static_cast<uint8_t>(~0x20u);
    return status;
}

uint8_t printer_sb2k_eio_ready_status_locked(uint8_t reg4026) {
    uint8_t status = reg4026 & static_cast<uint8_t>(~0x38u);
    if (g_printer_port.ack) status |= 0x08;
    if (g_printer_port.paper_out) status |= 0x10;
    if (g_printer_port.select) status |= 0x20;
    return status;
}

uint8_t printer_sb2k_joy_status_locked() {
    g_printer_port.status_reads++;
    g_printer_port.sb2k_joy_status_reads++;
    printer_mark_sb2k_ready_locked();
    uint8_t status = 0;
    if (g_printer_port.error) status |= 0x04;
    if (g_printer_port.busy_n) status |= 0x08;
    return status;
}

void record_frame_time(long long elapsed_us) {
    if (bbk_android_machine_type != 1) return;
    g_frame_count.fetch_add(1);
    g_frame_us_total.fetch_add(elapsed_us);
    if (elapsed_us > 20000) {
        g_frame_overruns.fetch_add(1);
    }
    long long previous = g_frame_us_max.load();
    while (elapsed_us > previous &&
            !g_frame_us_max.compare_exchange_weak(previous, elapsed_us)) {
    }
}

int audio_push(AudioRing& ring, const int16_t* samples, int sample_count, bool overwrite) {
    if (!samples || sample_count <= 0) return 0;
    std::lock_guard<std::mutex> lock(ring.mutex);
    int accepted = 0;
    for (int i = 0; i < sample_count; ++i) {
        if (ring.count == kAudioCapacity) {
            if (!overwrite) {
                ring.dropped += static_cast<uint64_t>(sample_count - i);
                break;
            }
            ring.read = (ring.read + 1) % kAudioCapacity;
            ring.count--;
            ring.overwritten++;
        }
        ring.samples[ring.write] = samples[i];
        ring.write = (ring.write + 1) % kAudioCapacity;
        ring.count++;
        accepted++;
    }
    ring.pushed += static_cast<uint64_t>(accepted);
    if (ring.count > ring.high_water) {
        ring.high_water = ring.count;
    }
    ring.cv.notify_all();
    return accepted;
}

int audio_read(AudioRing& ring, int16_t* out, int max_samples) {
    if (!out || max_samples <= 0) return 0;
    std::lock_guard<std::mutex> lock(ring.mutex);
    const int n = std::min(max_samples, ring.count);
    ring.read_calls++;
    if (n == 0) {
        ring.empty_reads++;
    } else if (n < max_samples) {
        ring.short_reads++;
    }
    for (int i = 0; i < n; ++i) {
        out[i] = ring.samples[ring.read];
        ring.read = (ring.read + 1) % kAudioCapacity;
    }
    ring.count -= n;
    ring.read_samples += static_cast<uint64_t>(n);
    ring.cv.notify_all();
    return n;
}

int audio_wait_until_drained(AudioRing& ring, int timeout_ms) {
    std::unique_lock<std::mutex> lock(ring.mutex);
    if (ring.count == 0) return 0;
    const bool drained = ring.cv.wait_for(lock,
            std::chrono::milliseconds(timeout_ms),
            [&ring]() { return ring.count == 0; });
    return drained ? 0 : -1;
}

void audio_wait_until_below(AudioRing& ring, int target_samples, int timeout_ms) {
    std::unique_lock<std::mutex> lock(ring.mutex);
    if (ring.count <= target_samples) return;
    ring.cv.wait_for(lock,
            std::chrono::milliseconds(timeout_ms),
            [&ring, target_samples]() { return ring.count <= target_samples; });
}

void append_audio_stats(char* buffer, int buffer_size, int& offset,
        const char* name, AudioRing& ring) {
    if (offset >= buffer_size) return;
    std::lock_guard<std::mutex> lock(ring.mutex);
    offset += std::snprintf(buffer + offset, static_cast<size_t>(buffer_size - offset),
            "%s{fill=%d,hi=%d,push=%llu,read=%llu,reject=%llu,ow=%llu,empty=%llu,short=%llu} ",
            name,
            ring.count,
            ring.high_water,
            static_cast<unsigned long long>(ring.pushed),
            static_cast<unsigned long long>(ring.read_samples),
            static_cast<unsigned long long>(ring.dropped),
            static_cast<unsigned long long>(ring.overwritten),
            static_cast<unsigned long long>(ring.empty_reads),
            static_cast<unsigned long long>(ring.short_reads));
}

void append_printer_stats(char* buffer, int buffer_size, int& offset) {
    if (offset >= buffer_size) return;
    std::lock_guard<std::mutex> lock(g_printer_port.mutex);
    offset += std::snprintf(buffer + offset, static_cast<size_t>(buffer_size - offset),
            "printer{lat=%02X,stbN=%d,busyN=%d,ack=%d,data=%llu,acc=%llu,ctl=%llu,stat=%llu,edge=%llu,nodata=%llu} ",
            g_printer_port.data_latch,
            g_printer_port.strobe_n ? 1 : 0,
            g_printer_port.busy_n ? 1 : 0,
            g_printer_port.ack ? 1 : 0,
            static_cast<unsigned long long>(g_printer_port.data_writes),
            static_cast<unsigned long long>(g_printer_port.accepted_bytes),
            static_cast<unsigned long long>(g_printer_port.control_writes),
            static_cast<unsigned long long>(g_printer_port.status_reads),
            static_cast<unsigned long long>(g_printer_port.strobe_edges),
            static_cast<unsigned long long>(g_printer_port.strobe_no_data));
}

int next_handle() {
    std::lock_guard<std::mutex> lock(g_runtime_mutex);
    return g_next_handle++;
}

void palette_to_argb8888() {
    for (int i = 0; i < 64; ++i) {
        NES_Palette_argb8888[i] = 0xFF000000u |
                (NES_Palette[i * 3 + 0] << 16) |
                (NES_Palette[i * 3 + 1] << 8) |
                NES_Palette[i * 3 + 2];
    }
}

void prepare_frame() {
    VPPU_SetScreenPtr(VPPU_FB, nullptr);
}

void set_video_timing(bool direct_yuxing_cdv_bin) {
    g_video_timing = direct_yuxing_cdv_bin ? kNtscTiming : kDendyTiming;
}

#if defined(BBK_ANDROID) && !defined(NDEBUG)
void trace_video_timing(bool direct_yuxing_cdv_bin) {
    char line[192];
    std::snprintf(
            line,
            sizeof(line),
            "YX video timing=%s direct_cdv=%d total=%d nmi=%d hdraw=%d hblank=%d end=%d\n",
            g_video_timing.name,
            direct_yuxing_cdv_bin ? 1 : 0,
            g_video_timing.scan_line_total,
            g_video_timing.scan_line_nmi,
            g_video_timing.h_draw_cycles,
            g_video_timing.h_blank_cycles,
            g_video_timing.scanline_end_cycles);
    bbk_android_debug_log_write(line);
}

void trace_frame_top_rows() {
    static long long trace_frame = 0;
    trace_frame++;
    if (trace_frame % 180 != 0) return;

    int row0_changes = 0;
    int row1_changes = 0;
    int row2_changes = 0;
    for (int x = 1; x < kFrameWidth; ++x) {
        if (g_frame_argb[x] != g_frame_argb[x - 1]) row0_changes++;
        if (g_frame_argb[kFrameWidth + x] != g_frame_argb[kFrameWidth + x - 1]) row1_changes++;
        if (g_frame_argb[kFrameWidth * 2 + x] != g_frame_argb[kFrameWidth * 2 + x - 1]) row2_changes++;
    }

    const bool row0_row1_equal = std::memcmp(
            g_frame_argb,
            g_frame_argb + kFrameWidth,
            kFrameWidth * sizeof(uint32_t)) == 0;
    const bool row1_row2_equal = std::memcmp(
            g_frame_argb + kFrameWidth,
            g_frame_argb + kFrameWidth * 2,
            kFrameWidth * sizeof(uint32_t)) == 0;
    char line[384];
    std::snprintf(
            line,
            sizeof(line),
            "FRAME top_rows: machine=%d frame=%lld y0=%08X,%08X,%08X chg=%d y1=%08X,%08X,%08X chg=%d y2=%08X,%08X,%08X chg=%d eq01=%d eq12=%d\n",
            bbk_android_machine_type,
            trace_frame,
            static_cast<unsigned int>(g_frame_argb[0]),
            static_cast<unsigned int>(g_frame_argb[kFrameWidth / 2]),
            static_cast<unsigned int>(g_frame_argb[kFrameWidth - 1]),
            row0_changes,
            static_cast<unsigned int>(g_frame_argb[kFrameWidth]),
            static_cast<unsigned int>(g_frame_argb[kFrameWidth + kFrameWidth / 2]),
            static_cast<unsigned int>(g_frame_argb[kFrameWidth * 2 - 1]),
            row1_changes,
            static_cast<unsigned int>(g_frame_argb[kFrameWidth * 2]),
            static_cast<unsigned int>(g_frame_argb[kFrameWidth * 2 + kFrameWidth / 2]),
            static_cast<unsigned int>(g_frame_argb[kFrameWidth * 3 - 1]),
            row2_changes,
            row0_row1_equal ? 1 : 0,
            row1_row2_equal ? 1 : 0);
    bbk_android_debug_log_write(line);

    if (bbk_android_machine_type == kMachineYuxingVcdPlayer) {
        BYTE reg2000 = 0;
        BYTE reg2001 = 0;
        BYTE reg2002 = 0;
        BYTE reg2003 = 0;
        WORD loopy_v = 0;
        WORD loopy_t = 0;
        WORD loopy_x = 0;
        VPPU_GetStdDebugState(&reg2000, &reg2001, &reg2002, &reg2003,
                &loopy_v, &loopy_t, &loopy_x);
        char ppu_line[192];
        std::snprintf(
                ppu_line,
                sizeof(ppu_line),
                "FRAME ppu_state: machine=%d frame=%lld p2000=%02X p2001=%02X p2002=%02X p2003=%02X v=%04X t=%04X x=%04X bg=%02X\n",
                bbk_android_machine_type,
                trace_frame,
                reg2000,
                reg2001,
                reg2002,
                reg2003,
                loopy_v,
                loopy_t,
                loopy_x,
                VPPU_GetBGCOLOR());
        bbk_android_debug_log_write(ppu_line);
    }
}
#else
void trace_video_timing(bool) {}
#endif

void commit_frame() {
    for (int y = 0; y < kFrameHeight; ++y) {
        for (int x = 0; x < kFrameWidth; ++x) {
            const uint8_t palette_index = VPPU_FB[y * SCREEN_WIDTH + x + 8] & 0x3F;
            g_frame_argb[y * kFrameWidth + x] = NES_Palette_argb8888[palette_index];
        }
    }
#if defined(BBK_ANDROID) && !defined(NDEBUG)
    trace_frame_top_rows();
#endif
}

void apply_default_mirroring() {
    if (!RomHeader) return;
    if (RomHeader->flags_1 & 0x01) {
        VPPU_SetMirroring(0, 1, 0, 1);
    } else {
        VPPU_SetMirroring(0, 0, 1, 1);
    }
}

void free_core_allocations() {
    const bool vrom_is_chr_ram = RomHeader && RomHeader->num_8k_vrom_banks == 0;
    myfree(0, NES_RAM_Alloced);
    myfree(0, NES_SRAM);
    myfree(0, RomHeader);
    myfree(0, NES_Mapper);
    myfree(0, spr_ram);
    myfree(0, ppu);
    myfree(0, apu);
    myfree(0, wave_buffers);
    myfree(0, i2sbuf1);
    myfree(0, i2sbuf2);
    myfree(0, romfile);

    if (VROM_tiles != VROM_banks) {
        myfree(0, VROM_banks);
        myfree(0, VROM_tiles);
    } else if (vrom_is_chr_ram) {
        myfree(0, VROM_banks);
    }

    if ((MapperNo == 169 || MapperNo == 171) && MapperContext) {
        myfree(0, MapperContext);
    }
    myfree(0, MAPx);
    myfree(0, MAP1);

    NES_RAM_Alloced = nullptr;
    NES_RAM = nullptr;
    NES_SRAM = nullptr;
    RomHeader = nullptr;
    NES_Mapper = nullptr;
    MAP1 = nullptr;
    MAPx = nullptr;
    MapperContext = nullptr;
    spr_ram = nullptr;
    ppu = nullptr;
    apu = nullptr;
    wave_buffers = nullptr;
    i2sbuf1 = nullptr;
    i2sbuf2 = nullptr;
    romfile = nullptr;
    VROM_banks = nullptr;
    VROM_tiles = nullptr;
    VROM_1K_SIZE = 0;
    VROM_8K_SIZE = 0;
}

void unload_core_locked() {
    if (g_mapper_initialized && NES_Mapper && NES_Mapper->Delete) {
        Mapper_Done();
    }
    g_mapper_initialized = false;
    g_core_loaded = false;
    free_core_allocations();
    std::memset(g_frame_argb, 0, sizeof(g_frame_argb));
    for (unsigned char i = 0; i < sizeof(key_bitmap); ++i) {
        key_bitmap[i] = 0;
    }
    joy1_status = 0;
    joy2_status = 0;
    sb2k_std_joy_enabled = 0;
    mouse_key = 0;
    mouse_delta_x = 0;
    mouse_delta_y = 0;
    g_mouse_requested.store(0);
    audio_clear_all();
    printer_reset_events();
}

bool read_file(const char* path, uint8_t** out_data, size_t* out_size) {
    *out_data = nullptr;
    *out_size = 0;
    if (!path || !path[0]) {
        g_last_error = "ROM path is empty.";
        return false;
    }

    FILE* fp = std::fopen(path, "rb");
    if (!fp) {
        g_last_error = "Unable to open ROM path.";
        return false;
    }
    std::fseek(fp, 0, SEEK_END);
    const long len = std::ftell(fp);
    std::fseek(fp, 0, SEEK_SET);
    if (len <= 16) {
        std::fclose(fp);
        g_last_error = "ROM is too small.";
        return false;
    }

    uint8_t* data = static_cast<uint8_t*>(std::malloc(static_cast<size_t>(len)));
    if (!data) {
        std::fclose(fp);
        g_last_error = "Out of memory reading ROM.";
        return false;
    }
    const size_t read = std::fread(data, 1, static_cast<size_t>(len), fp);
    std::fclose(fp);
    if (read != static_cast<size_t>(len)) {
        std::free(data);
        g_last_error = "Failed to read complete ROM.";
        return false;
    }

    *out_data = data;
    *out_size = static_cast<size_t>(len);
    return true;
}

bool has_suffix_ci(const char* path, const char* suffix) {
    if (!path || !suffix) return false;
    const size_t path_len = std::strlen(path);
    const size_t suffix_len = std::strlen(suffix);
    if (path_len < suffix_len) return false;
    path += path_len - suffix_len;
    for (size_t i = 0; i < suffix_len; ++i) {
        char a = path[i];
        char b = suffix[i];
        if (a >= 'A' && a <= 'Z') a = static_cast<char>(a - 'A' + 'a');
        if (b >= 'A' && b <= 'Z') b = static_cast<char>(b - 'A' + 'a');
        if (a != b) return false;
    }
    return true;
}

void clear_yuxing_cdv_mode() {
    yuxing_cdv_mode = 0;
    std::memset(yuxing_cdv_header, 0, sizeof(yuxing_cdv_header));
    std::memset(yuxing_cdv_trainer, 0, sizeof(yuxing_cdv_trainer));
    yuxing_cdv_trainer_size = 0;
}

bool build_yuxing_cdv_rom(const uint8_t* data,
                          size_t size,
                          uint8_t** out_data,
                          size_t* out_size) {
    *out_data = nullptr;
    *out_size = 0;
    if (!data || size < sizeof(yuxing_cdv_header)) return false;

    const int prg_pages = static_cast<int>(data[0]) + 1;
    const int chr_pages = data[1] == 0xFF ? 0 : (static_cast<int>(data[1]) << 1);
    if (prg_pages <= 0 || chr_pages < 0) return false;

    size_t prg_offset = sizeof(yuxing_cdv_header);
    int trainer_size = 0;
    if (data[2] == 1) {
        trainer_size = sizeof(yuxing_cdv_trainer);
        prg_offset += static_cast<size_t>(trainer_size);
    }

    const size_t prg_size = static_cast<size_t>(prg_pages) * 0x4000;
    const size_t chr_size = static_cast<size_t>(chr_pages) * 0x2000;
    if (prg_offset > size) return false;
    const size_t expected_size = prg_offset + prg_size + chr_size;
    if (expected_size != size) return false;

    const size_t rom_size = 16 + prg_size + chr_size;
    uint8_t* rom = static_cast<uint8_t*>(std::malloc(rom_size));
    if (!rom) {
        g_last_error = "Out of memory converting YuXing BIN.";
        return false;
    }
    std::memset(rom, 0, rom_size);
    rom[0] = 'N';
    rom[1] = 'E';
    rom[2] = 'S';
    rom[3] = 0x1A;
    rom[4] = static_cast<uint8_t>(prg_pages);
    rom[5] = static_cast<uint8_t>(chr_pages);
    rom[6] = 0x90;
    rom[7] = 0xA0;
    std::memcpy(rom + 16, data + prg_offset, prg_size);
    if (chr_size > 0) {
        std::memcpy(rom + 16 + prg_size, data + prg_offset + prg_size, chr_size);
    }

    std::memcpy(yuxing_cdv_header, data, sizeof(yuxing_cdv_header));
    yuxing_cdv_trainer_size = trainer_size;
    if (trainer_size > 0) {
        std::memcpy(yuxing_cdv_trainer, data + sizeof(yuxing_cdv_header),
                    static_cast<size_t>(trainer_size));
    } else {
        std::memset(yuxing_cdv_trainer, 0, sizeof(yuxing_cdv_trainer));
    }
    yuxing_cdv_mode = 1;

    *out_data = rom;
    *out_size = rom_size;
    return true;
}

int emulation_cpu(int clocks_to_run) {
    static int delta_clocks = 0;
    static int delta_cycles = 0;

    int req_cycles = clocks_to_run / 12;
    delta_clocks += clocks_to_run % 12;
    if (delta_clocks >= 12) {
        req_cycles++;
        delta_clocks -= 12;
    }

    req_cycles += delta_cycles;
    if (req_cycles <= 0) return 0;

    const int emu_cycles = cpu6502_run(req_cycles);
    if (!(bbk_android_machine_type == 1 && MapperVariant == 1)
            && NES_Mapper && NES_Mapper->Clock) {
        NES_Mapper->Clock(emu_cycles);
    }
    delta_cycles = req_cycles - emu_cycles;
    return emu_cycles;
}

void emulate_frame(bool draw) {
    const VideoTiming timing = g_video_timing;
    for (int scanline = 0;; ++scanline) {
        NES_scanline = scanline;
        VPPU_SetRenderScanline(scanline);

        if (scanline == 0) {
            emulation_cpu(timing.h_draw_cycles);
            VPPU_FrameStart();
            VPPU_ScanlineNext();
            NES_Mapper->HSync(scanline);
            emulation_cpu(kFetchCycles * 32);
            VPPU_ScanlineStart();
            emulation_cpu(kFetchCycles * 10 + timing.scanline_end_cycles);
        } else if (scanline < 240) {
            if (draw || VPPU_IsSprite0(scanline)) {
                VPPU_Scanline(scanline, TRUE, FALSE);
            } else {
                VPPU_DummyScanline(scanline);
            }

            emulation_cpu(timing.h_draw_cycles);
            VPPU_ScanlineNext();
            NES_Mapper->HSync(scanline);
            emulation_cpu(kFetchCycles * 32);
            VPPU_ScanlineStart();
            emulation_cpu(kFetchCycles * 10 + timing.scanline_end_cycles);
        } else if (scanline == 240) {
            NES_Mapper->VSync();
            emulation_cpu(timing.h_draw_cycles);
            NES_Mapper->HSync(scanline);
            emulation_cpu(timing.h_blank_cycles);
        } else if (scanline <= timing.scan_line_total - 1) {
            if (scanline == timing.scan_line_total - 1) {
                VPPU_VBlankEnd();
            }

            if (scanline == timing.scan_line_nmi) {
                VPPU_VBlankStart();
                if (VPPU_IsNMIEnabled()) {
                    cpu6502_nmi();
                }
            }

            emulation_cpu(timing.h_draw_cycles);
            NES_Mapper->HSync(scanline);
            emulation_cpu(timing.h_blank_cycles);

            if (scanline == timing.scan_line_total - 1) {
                break;
            }
        }
    }
}

}  // namespace

extern "C" {

void bbk_android_set_debug_log_path(const char* path) {
    std::lock_guard<std::mutex> lock(g_debug_log_mutex);
    g_debug_log_path = path ? path : "";
    if (!g_debug_log_path.empty()) {
        FILE* fp = std::fopen(g_debug_log_path.c_str(), "ab");
        if (fp) std::fclose(fp);
    }
}

void bbk_android_debug_log_write(const char* text) {
    if (!text || !text[0]) return;
    std::lock_guard<std::mutex> lock(g_debug_log_mutex);
    if (g_debug_log_path.empty()) return;

    FILE* fp = std::fopen(g_debug_log_path.c_str(), "ab+");
    if (!fp) return;

    std::fseek(fp, 0, SEEK_END);
    long size = std::ftell(fp);
    if (size > kDebugLogMaxBytes) {
        std::fclose(fp);
        fp = std::fopen(g_debug_log_path.c_str(), "wb");
        if (!fp) return;
        std::fprintf(fp, "NATIVE debug log truncated at %ld bytes\n", kDebugLogMaxBytes);
    }

    const auto now = std::chrono::system_clock::now();
    const auto millis = std::chrono::duration_cast<std::chrono::milliseconds>(
            now.time_since_epoch()).count();
    std::fprintf(fp, "%lld NATIVE %s", static_cast<long long>(millis), text);
    const size_t len = std::strlen(text);
    if (len == 0 || (text[len - 1] != '\n' && text[len - 1] != '\r')) {
        std::fputc('\n', fp);
    }
    std::fclose(fp);
}

void trace_printer_accepted_byte(
        const char* port_name, uint8_t data, uint64_t data_writes, uint64_t accepted_bytes) {
#if defined(BBK_ANDROID) && !defined(NDEBUG)
    int budget = g_printer_trace_budget.load();
    while (budget > 0
            && !g_printer_trace_budget.compare_exchange_weak(budget, budget - 1)) {
    }
    if (budget <= 0) return;
    char line[160];
    std::snprintf(line, sizeof(line),
            "printer %s accepted byte=%02X data=%llu acc=%llu\n",
            port_name,
            data,
            static_cast<unsigned long long>(data_writes),
            static_cast<unsigned long long>(accepted_bytes));
    bbk_android_debug_log_write(line);
#else
    (void) port_name;
    (void) data;
    (void) data_writes;
    (void) accepted_bytes;
#endif
}

void trace_printer_sb2k_port(
        const char* op,
        uint8_t value,
        bool strobe_n,
        bool busy_n,
        bool ack,
        uint64_t data_writes,
        uint64_t accepted_bytes,
        uint64_t control_writes,
        uint64_t status_reads,
        uint64_t strobe_edges) {
#if defined(BBK_ANDROID) && !defined(NDEBUG)
    int budget = g_printer_port_trace_budget.load();
    while (budget > 0
            && !g_printer_port_trace_budget.compare_exchange_weak(budget, budget - 1)) {
    }
    if (budget <= 0) return;
    char line[224];
    std::snprintf(line, sizeof(line),
            "printer sb2k port %s=%02X stbN=%d busyN=%d ack=%d data=%llu acc=%llu ctl=%llu stat=%llu edge=%llu\n",
            op,
            value,
            strobe_n ? 1 : 0,
            busy_n ? 1 : 0,
            ack ? 1 : 0,
            static_cast<unsigned long long>(data_writes),
            static_cast<unsigned long long>(accepted_bytes),
            static_cast<unsigned long long>(control_writes),
            static_cast<unsigned long long>(status_reads),
            static_cast<unsigned long long>(strobe_edges));
    bbk_android_debug_log_write(line);
#else
    (void) op;
    (void) value;
    (void) strobe_n;
    (void) busy_n;
    (void) ack;
    (void) data_writes;
    (void) accepted_bytes;
    (void) control_writes;
    (void) status_reads;
    (void) strobe_edges;
#endif
}

void trace_printer_sb2k_eio_read(
        uint8_t raw,
        uint8_t returned_status,
        uint8_t pc_status,
        uint8_t ready_status,
        bool strobe_n,
        bool busy_n,
        bool ack,
        bool select,
        bool paper_out,
        uint64_t data_writes,
        uint64_t accepted_bytes,
        uint64_t control_writes,
        uint64_t status_reads,
        uint64_t strobe_edges) {
#if defined(BBK_ANDROID) && !defined(NDEBUG)
    int budget = g_printer_sb2k_eio_trace_budget.load();
    while (budget > 0
            && !g_printer_sb2k_eio_trace_budget.compare_exchange_weak(budget, budget - 1)) {
    }
    if (budget <= 0) return;
    char line[320];
    std::snprintf(line, sizeof(line),
            "printer sb2k eio R4026 raw=%02X ret=%02X pc=%02X ready=%02X stbN=%d busyN=%d ack=%d sel=%d pout=%d data=%llu acc=%llu ctl=%llu stat=%llu edge=%llu\n",
            raw,
            returned_status,
            pc_status,
            ready_status,
            strobe_n ? 1 : 0,
            busy_n ? 1 : 0,
            ack ? 1 : 0,
            select ? 1 : 0,
            paper_out ? 1 : 0,
            static_cast<unsigned long long>(data_writes),
            static_cast<unsigned long long>(accepted_bytes),
            static_cast<unsigned long long>(control_writes),
            static_cast<unsigned long long>(status_reads),
            static_cast<unsigned long long>(strobe_edges));
    bbk_android_debug_log_write(line);
#else
    (void) raw;
    (void) returned_status;
    (void) pc_status;
    (void) ready_status;
    (void) strobe_n;
    (void) busy_n;
    (void) ack;
    (void) select;
    (void) paper_out;
    (void) data_writes;
    (void) accepted_bytes;
    (void) control_writes;
    (void) status_reads;
    (void) strobe_edges;
#endif
}

void trace_printer_sb2k_joy_read(
        uint8_t status,
        bool strobe_n,
        bool busy_n,
        bool ack,
        uint64_t data_writes,
        uint64_t accepted_bytes,
        uint64_t control_writes,
        uint64_t status_reads,
        uint64_t strobe_edges) {
#if defined(BBK_ANDROID) && !defined(NDEBUG)
    int budget = g_printer_sb2k_joy_trace_budget.load();
    while (budget > 0
            && !g_printer_sb2k_joy_trace_budget.compare_exchange_weak(budget, budget - 1)) {
    }
    if (budget <= 0) return;
    char line[224];
    std::snprintf(line, sizeof(line),
            "printer sb2k joy R4017=%02X stbN=%d busyN=%d ack=%d data=%llu acc=%llu ctl=%llu stat=%llu edge=%llu\n",
            status,
            strobe_n ? 1 : 0,
            busy_n ? 1 : 0,
            ack ? 1 : 0,
            static_cast<unsigned long long>(data_writes),
            static_cast<unsigned long long>(accepted_bytes),
            static_cast<unsigned long long>(control_writes),
            static_cast<unsigned long long>(status_reads),
            static_cast<unsigned long long>(strobe_edges));
    bbk_android_debug_log_write(line);
#else
    (void) status;
    (void) strobe_n;
    (void) busy_n;
    (void) ack;
    (void) data_writes;
    (void) accepted_bytes;
    (void) control_writes;
    (void) status_reads;
    (void) strobe_edges;
#endif
}

void trace_printer_bbk_port(
        const char* op,
        uint8_t value,
        bool strobe_n,
        bool busy_n,
        bool ack,
        uint64_t data_writes,
        uint64_t accepted_bytes,
        uint64_t control_writes,
        uint64_t status_reads,
        uint64_t strobe_edges) {
#if defined(BBK_ANDROID) && !defined(NDEBUG)
    int budget = g_printer_port_trace_budget.load();
    while (budget > 0
            && !g_printer_port_trace_budget.compare_exchange_weak(budget, budget - 1)) {
    }
    if (budget <= 0) return;
    char line[224];
    std::snprintf(line, sizeof(line),
            "printer bbk port %s=%02X stbN=%d busyN=%d ack=%d data=%llu acc=%llu ctl=%llu stat=%llu edge=%llu\n",
            op,
            value,
            strobe_n ? 1 : 0,
            busy_n ? 1 : 0,
            ack ? 1 : 0,
            static_cast<unsigned long long>(data_writes),
            static_cast<unsigned long long>(accepted_bytes),
            static_cast<unsigned long long>(control_writes),
            static_cast<unsigned long long>(status_reads),
            static_cast<unsigned long long>(strobe_edges));
    bbk_android_debug_log_write(line);
#else
    (void) op;
    (void) value;
    (void) strobe_n;
    (void) busy_n;
    (void) ack;
    (void) data_writes;
    (void) accepted_bytes;
    (void) control_writes;
    (void) status_reads;
    (void) strobe_edges;
#endif
}

void bbk_android_printer_data(unsigned char data) {
    if (bbk_android_machine_type != kMachineBbk
            && bbk_android_machine_type != kMachineSb2k) return;
    if (bbk_android_machine_type == kMachineSb2k && !kEnableSb2kVirtualPrinter) return;
    uint8_t accepted = 0;
    bool has_event = false;
    uint64_t data_writes = 0;
    uint64_t accepted_bytes = 0;
    uint64_t control_writes = 0;
    uint64_t status_reads = 0;
    uint64_t strobe_edges = 0;
    bool strobe_n = true;
    bool busy_n = true;
    bool ack = true;
    {
        std::lock_guard<std::mutex> lock(g_printer_port.mutex);
        if (bbk_android_machine_type == kMachineSb2k) {
            has_event = printer_accept_sb2k_byte_locked(static_cast<uint8_t>(data), &accepted);
        } else {
            has_event = printer_accept_bbk_byte_locked(static_cast<uint8_t>(data), &accepted);
        }
        data_writes = g_printer_port.data_writes;
        accepted_bytes = g_printer_port.accepted_bytes;
        control_writes = g_printer_port.control_writes;
        status_reads = g_printer_port.status_reads;
        strobe_edges = g_printer_port.strobe_edges;
        strobe_n = g_printer_port.strobe_n;
        busy_n = g_printer_port.busy_n;
        ack = g_printer_port.ack;
    }
    if (has_event) {
        printer_push_event(kPrinterEventData, accepted);
        trace_printer_accepted_byte(
                bbk_android_machine_type == kMachineSb2k ? "sb2k" : "bbk",
                accepted,
                data_writes,
                accepted_bytes);
        if (bbk_android_machine_type == kMachineSb2k) {
            trace_printer_sb2k_port("W4025", accepted, strobe_n, busy_n, ack,
                                    data_writes, accepted_bytes, control_writes,
                                    status_reads, strobe_edges);
        } else {
            trace_printer_bbk_port("WFF40", accepted, strobe_n, busy_n, ack,
                                   data_writes, accepted_bytes, control_writes,
                                   status_reads, strobe_edges);
        }
    }
}

void bbk_android_printer_control(unsigned char data) {
    if (bbk_android_machine_type != kMachineBbk) return;
    uint8_t accepted = 0;
    bool has_event = false;
    uint64_t data_writes = 0;
    uint64_t accepted_bytes = 0;
    uint64_t control_writes = 0;
    uint64_t status_reads = 0;
    uint64_t strobe_edges = 0;
    bool strobe_n = true;
    bool busy_n = true;
    bool ack = true;
    {
        std::lock_guard<std::mutex> lock(g_printer_port.mutex);
        has_event = printer_set_bbk_lines_locked((data & 0x01) == 0,
                                                 (data & 0x02) == 0,
                                                 (data & 0x04) == 0,
                                                 (data & 0x08) == 0,
                                                 &accepted);
        data_writes = g_printer_port.data_writes;
        accepted_bytes = g_printer_port.accepted_bytes;
        control_writes = g_printer_port.control_writes;
        status_reads = g_printer_port.status_reads;
        strobe_edges = g_printer_port.strobe_edges;
        strobe_n = g_printer_port.strobe_n;
        busy_n = g_printer_port.busy_n;
        ack = g_printer_port.ack;
    }
    if (has_event) {
        printer_push_event(kPrinterEventData, accepted);
        trace_printer_accepted_byte("bbk", accepted, data_writes, accepted_bytes);
    }
    trace_printer_bbk_port("WFF50", data, strobe_n, busy_n, ack,
                           data_writes, accepted_bytes, control_writes,
                           status_reads, strobe_edges);
}

void bbk_android_printer_sb2k_eio_control(unsigned char data) {
    if (bbk_android_machine_type != kMachineSb2k) return;
    uint64_t data_writes = 0;
    uint64_t accepted_bytes = 0;
    uint64_t control_writes = 0;
    uint64_t status_reads = 0;
    uint64_t strobe_edges = 0;
    bool strobe_n = true;
    bool busy_n = true;
    bool ack = true;
    {
        std::lock_guard<std::mutex> lock(g_printer_port.mutex);
        printer_set_sb2k_lines_locked((data & 0x04) != 0,
                                      g_printer_port.line_feed_n,
                                      g_printer_port.reset,
                                      false);
        data_writes = g_printer_port.data_writes;
        accepted_bytes = g_printer_port.accepted_bytes;
        control_writes = g_printer_port.control_writes;
        status_reads = g_printer_port.status_reads;
        strobe_edges = g_printer_port.strobe_edges;
        strobe_n = g_printer_port.strobe_n;
        busy_n = g_printer_port.busy_n;
        ack = g_printer_port.ack;
    }
    trace_printer_sb2k_port("W4026", data, strobe_n, busy_n, ack,
                            data_writes, accepted_bytes, control_writes,
                            status_reads, strobe_edges);
}

void bbk_android_printer_sb2k_out_control(unsigned char data) {
    if (bbk_android_machine_type != kMachineSb2k) return;
    bool reset_started = false;
    uint64_t data_writes = 0;
    uint64_t accepted_bytes = 0;
    uint64_t control_writes = 0;
    uint64_t status_reads = 0;
    uint64_t strobe_edges = 0;
    bool strobe_n = true;
    bool busy_n = true;
    bool ack = true;
    {
        std::lock_guard<std::mutex> lock(g_printer_port.mutex);
        reset_started = !g_printer_port.reset && ((data & 0x04) != 0);
        printer_set_sb2k_lines_locked(g_printer_port.strobe_n,
                                      (data & 0x02) != 0,
                                      (data & 0x04) != 0,
                                      (data & 0x01) != 0);
        data_writes = g_printer_port.data_writes;
        accepted_bytes = g_printer_port.accepted_bytes;
        control_writes = g_printer_port.control_writes;
        status_reads = g_printer_port.status_reads;
        strobe_edges = g_printer_port.strobe_edges;
        strobe_n = g_printer_port.strobe_n;
        busy_n = g_printer_port.busy_n;
        ack = g_printer_port.ack;
    }
    trace_printer_sb2k_port("W4016", data, strobe_n, busy_n, ack,
                            data_writes, accepted_bytes, control_writes,
                            status_reads, strobe_edges);
    if (reset_started && kEnableSb2kVirtualPrinter) {
        printer_push_event(kPrinterEventSb2kReset, 0);
    }
}

unsigned char bbk_android_printer_status(void) {
    if (bbk_android_machine_type != kMachineBbk) return 0;
    uint8_t status = 0;
    uint64_t data_writes = 0;
    uint64_t accepted_bytes = 0;
    uint64_t control_writes = 0;
    uint64_t status_reads = 0;
    uint64_t strobe_edges = 0;
    bool strobe_n = true;
    bool busy_n = true;
    bool ack = true;
    {
        std::lock_guard<std::mutex> lock(g_printer_port.mutex);
        status = printer_bbk_status_locked();
        data_writes = g_printer_port.data_writes;
        accepted_bytes = g_printer_port.accepted_bytes;
        control_writes = g_printer_port.control_writes;
        status_reads = g_printer_port.status_reads;
        strobe_edges = g_printer_port.strobe_edges;
        strobe_n = g_printer_port.strobe_n;
        busy_n = g_printer_port.busy_n;
        ack = g_printer_port.ack;
    }
    if (status_reads <= 32 || data_writes > 0 || control_writes > 0) {
        trace_printer_bbk_port("RFF48", status, strobe_n, busy_n, ack,
                               data_writes, accepted_bytes, control_writes,
                               status_reads, strobe_edges);
    }
    return status;
}

unsigned char bbk_android_printer_sb2k_eio_status(unsigned char reg4026) {
    if (bbk_android_machine_type != kMachineSb2k) return reg4026;
    uint8_t status = 0;
    uint8_t pc_status = 0;
    uint8_t ready_status = 0;
    uint64_t data_writes = 0;
    uint64_t accepted_bytes = 0;
    uint64_t control_writes = 0;
    uint64_t eio_status_reads = 0;
    uint64_t strobe_edges = 0;
    bool strobe_n = true;
    bool busy_n = true;
    bool ack = true;
    bool select = true;
    bool paper_out = false;
    {
        std::lock_guard<std::mutex> lock(g_printer_port.mutex);
        status = printer_sb2k_eio_status_locked(reg4026);
        pc_status = printer_sb2k_eio_pc_status_locked(reg4026);
        ready_status = printer_sb2k_eio_ready_status_locked(reg4026);
        data_writes = g_printer_port.data_writes;
        accepted_bytes = g_printer_port.accepted_bytes;
        control_writes = g_printer_port.control_writes;
        eio_status_reads = g_printer_port.sb2k_eio_status_reads;
        strobe_edges = g_printer_port.strobe_edges;
        strobe_n = g_printer_port.strobe_n;
        busy_n = g_printer_port.busy_n;
        ack = g_printer_port.ack;
        select = g_printer_port.select;
        paper_out = g_printer_port.paper_out;
    }
    if ((data_writes > 0 || strobe_edges > 0 || control_writes > 0)
            && (eio_status_reads <= 64 || (eio_status_reads % 512) == 0)) {
        trace_printer_sb2k_eio_read(reg4026, status, pc_status, ready_status, strobe_n,
                                    busy_n, ack, select, paper_out, data_writes,
                                    accepted_bytes, control_writes, eio_status_reads,
                                    strobe_edges);
    }
    return status;
}

unsigned char bbk_android_printer_sb2k_joy_status(void) {
    if (bbk_android_machine_type != kMachineSb2k) return 0;
    uint8_t status = 0;
    uint64_t data_writes = 0;
    uint64_t accepted_bytes = 0;
    uint64_t control_writes = 0;
    uint64_t joy_status_reads = 0;
    uint64_t strobe_edges = 0;
    bool strobe_n = true;
    bool busy_n = true;
    bool ack = true;
    {
        std::lock_guard<std::mutex> lock(g_printer_port.mutex);
        status = printer_sb2k_joy_status_locked();
        data_writes = g_printer_port.data_writes;
        accepted_bytes = g_printer_port.accepted_bytes;
        control_writes = g_printer_port.control_writes;
        joy_status_reads = g_printer_port.sb2k_joy_status_reads;
        strobe_edges = g_printer_port.strobe_edges;
        strobe_n = g_printer_port.strobe_n;
        busy_n = g_printer_port.busy_n;
        ack = g_printer_port.ack;
    }
    if ((data_writes > 0 || strobe_edges > 0 || control_writes > 0)
            && (joy_status_reads <= 64 || (joy_status_reads % 512) == 0)) {
        trace_printer_sb2k_joy_read(status, strobe_n, busy_n, ack, data_writes,
                                    accepted_bytes, control_writes, joy_status_reads,
                                    strobe_edges);
    }
    return status;
}

int bbk_android_read_printer_events(unsigned char* target, int max_bytes) {
    return printer_read_events(reinterpret_cast<uint8_t*>(target), max_bytes);
}

u8 nes_sram_malloc(u32 romsize) {
    NES_RAM_Alloced = static_cast<u8*>(mymalloc(0, 0x2400));
    NES_SRAM = static_cast<u8*>(mymalloc(0, 0x2000));
    RomHeader = static_cast<NES_header*>(mymalloc(0, sizeof(NES_header)));
    NES_Mapper = static_cast<MAPPER*>(mymalloc(0, sizeof(MAPPER)));
    spr_ram = static_cast<u8*>(mymalloc(0, 0x100));
    ppu = static_cast<ppu_data*>(mymalloc(0, sizeof(ppu_data)));
    apu = static_cast<apu_t*>(mymalloc(0, sizeof(apu_t)));
    wave_buffers = static_cast<u16*>(mymalloc(0, APU_PCMBUF_SIZE * sizeof(u16)));
    i2sbuf1 = static_cast<u16*>(mymalloc(0, APU_PCMBUF_SIZE * sizeof(u16)));
    i2sbuf2 = static_cast<u16*>(mymalloc(0, APU_PCMBUF_SIZE * sizeof(u16)));
    romfile = static_cast<u8*>(mymalloc(0, romsize));

    if (!NES_RAM_Alloced || !NES_SRAM || !RomHeader || !NES_Mapper || !spr_ram ||
        !ppu || !apu || !wave_buffers || !i2sbuf1 || !i2sbuf2 || !romfile) {
        free_core_allocations();
        return 1;
    }

    NES_RAM = reinterpret_cast<u8*>((reinterpret_cast<uintptr_t>(NES_RAM_Alloced) + 1024) & ~static_cast<uintptr_t>(1023));
    return 0;
}

void nes_sram_free(void) {
    free_core_allocations();
}

u8 nes_load_rom(void) {
    if (!romfile || !RomHeader) return 1;

    u8* p = romfile;
    if (std::strncmp(reinterpret_cast<const char*>(p), "NES", 3) != 0) {
        return 2;
    }

    RomHeader->ctrl_z = p[3];
    RomHeader->num_16k_rom_banks = p[4];
    RomHeader->num_8k_vrom_banks = p[5];
    RomHeader->flags_1 = p[6];
    RomHeader->flags_2 = p[7];
    std::memcpy(RomHeader->reserved, p + 8, sizeof(RomHeader->reserved));

    if (RomHeader->flags_1 & 4) p += 512;
    if (RomHeader->num_8k_vrom_banks > 0) {
        VROM_banks = p + 16 + (RomHeader->num_16k_rom_banks * 0x4000);
        VROM_tiles = VROM_banks;
    } else {
        VROM_banks = static_cast<u8*>(mymalloc(0, 8 * 1024));
        VROM_tiles = VROM_banks;
        if (!VROM_banks) return 1;
    }

    if (RomHeader->num_8k_vrom_banks > 0) {
        VROM_1K_SIZE = RomHeader->num_8k_vrom_banks * 8;
        VROM_8K_SIZE = RomHeader->num_8k_vrom_banks;
    } else {
        VROM_1K_SIZE = 8;
        VROM_8K_SIZE = 1;
    }

    MapperNo = (RomHeader->flags_1 >> 4) | (RomHeader->flags_2 & 0xF0);
    if (RomHeader->flags_2 & 0x0E) {
        MapperNo = RomHeader->flags_1 >> 4;
    }
    MapperVariant = RomHeader->reserved[1] >> 1;

    bool supported = false;
    for (int i = 0; MapTab[i] != -1; ++i) {
        if (MapTab[i] == MapperNo) {
            supported = true;
            break;
        }
    }
    if (!supported) return 3;

    if (MapperNo == 169) {
        MapperContext = MAP169_New();
        if (!MapperContext) return 1;
    } else if (MapperNo == 171) {
        MapperContext = MAP171_New();
        if (!MapperContext) return 1;
    }

    return 0;
}

static u8 nes_load_for_ram_internal(unsigned char* data, int data_len, bool keep_yuxing_cdv_mode) {
    if (!data || data_len <= 16) return 2;
    std::lock_guard<std::mutex> lock(g_core_mutex);

    if (!keep_yuxing_cdv_mode) clear_yuxing_cdv_mode();
    unload_core_locked();
    audio_clear_all();
    set_video_timing(keep_yuxing_cdv_mode);
    trace_video_timing(keep_yuxing_cdv_mode);
    nes_frame_cnt = 0;
    yx_trace_reset_boot_budgets();
    yx_apu_trace_reset_boot_budget();

    u8 res = nes_sram_malloc(static_cast<u32>(data_len));
    if (res != 0) {
        g_last_error = "Failed to allocate emulator memory.";
        return res;
    }

    std::memcpy(romfile, data, static_cast<size_t>(data_len));
    NESrom_crc32 = get_crc32(romfile + 16, static_cast<u32>(data_len - 16));

    res = nes_load_rom();
    if (res != 0) {
        g_last_error = "ROM parsing failed with code " + std::to_string(res) + ".";
        unload_core_locked();
        return res;
    }

    VPPU_Init();
    VPPU_Reset();
    apply_default_mirroring();
    Mapper_Init();
    g_mapper_initialized = true;
    Joy_Reset();
    cpu6502_init();
    apu_init();
    palette_to_argb8888();
    prepare_frame();
    g_core_loaded = true;
    g_last_error = "ROM loaded. Mapper " + std::to_string(MapperNo)
            + ", variant " + std::to_string(MapperVariant) + ".";
    return 0;
}

u8 nes_load_for_ram(unsigned char* data, int data_len) {
    return nes_load_for_ram_internal(data, data_len, false);
}

u8 nes_load_for_fat(const char* path) {
    uint8_t* data = nullptr;
    size_t size = 0;
    if (!read_file(path, &data, &size)) return 2;

    u8 res;
    if (is_yuxing_vcd_direct_bin_machine() && has_suffix_ci(path, ".bin")) {
        uint8_t* rom_data = nullptr;
        size_t rom_size = 0;
        clear_yuxing_cdv_mode();
        if (!build_yuxing_cdv_rom(data, size, &rom_data, &rom_size)) {
            std::free(data);
            g_last_error = "YuXing BIN parsing failed.";
            return 2;
        }
        res = nes_load_for_ram_internal(rom_data, static_cast<int>(rom_size), true);
        std::free(rom_data);
    } else {
        res = nes_load_for_ram_internal(data, static_cast<int>(size), false);
    }
    std::free(data);
    return res;
}

int bbk_android_load_rom_path(const char* rom_path, const char* disk_path) {
    bbk_android_set_disk_image_path(disk_path);
    return nes_load_for_fat(rom_path);
}

int bbk_android_load_machine_path(int machine, const char* rom_path, const char* disk_path) {
    bbk_android_machine_type = machine;
    g_mouse_requested.store(0);
    return bbk_android_load_rom_path(rom_path, disk_path);
}

int bbk_android_swap_disk_image(const char* disk_path) {
    std::lock_guard<std::mutex> lock(g_core_mutex);
    if (!g_core_loaded || !NES_Mapper) {
        g_last_error = "No emulator is running.";
        return 0;
    }
    if (bbk_android_machine_type != kMachineBbk && bbk_android_machine_type != kMachineSb2k) {
        g_last_error = "Hot disk swap is only available for BBK and SB2K.";
        return 0;
    }
    if (!disk_path || !disk_path[0]) {
        g_last_error = "Disk image path is empty.";
        return 0;
    }
    if (!FdcLoadDiskImage(&theFDC, disk_path)) {
        g_last_error = "Failed to load disk image.";
        return 0;
    }
    bbk_android_set_disk_image_path(disk_path);
    FdcHardReset(&theFDC);
    FdcMarkDiskChanged(&theFDC);
    g_last_error = "Disk image swapped.";
    return 1;
}

void bbk_android_unload(void) {
    std::lock_guard<std::mutex> lock(g_core_mutex);
    unload_core_locked();
    g_last_error = "No ROM loaded.";
}

int bbk_android_step_frame(void) {
    std::lock_guard<std::mutex> lock(g_core_mutex);
    if (!g_core_loaded || !NES_Mapper) return 0;

    const auto frame_start = std::chrono::steady_clock::now();
    prepare_frame();
    emulate_frame(true);
    apu_soundoutput();
    commit_frame();
    kbd_led_ctl = static_cast<unsigned char>(NES_Mapper->Get(MGI_KBD_LED));
    nes_frame_cnt++;
    const auto frame_end = std::chrono::steady_clock::now();
    record_frame_time(std::chrono::duration_cast<std::chrono::microseconds>(
            frame_end - frame_start).count());
    return 1;
}

const uint32_t* bbk_android_framebuffer(void) {
    return g_frame_argb;
}

int bbk_android_copy_frame(uint32_t* target, int pixel_count) {
    if (!target || pixel_count < kFrameWidth * kFrameHeight) return 0;
    std::unique_lock<std::mutex> lock(g_core_mutex, std::try_to_lock);
    if (!lock.owns_lock()) {
        if (bbk_android_machine_type == 1) {
            g_frame_copy_skips.fetch_add(1);
        }
        return 0;
    }
    std::memcpy(target, g_frame_argb, sizeof(g_frame_argb));
    return 1;
}

int bbk_android_frame_width(void) {
    return kFrameWidth;
}

int bbk_android_frame_height(void) {
    return kFrameHeight;
}

int bbk_android_is_loaded(void) {
    std::lock_guard<std::mutex> lock(g_core_mutex);
    return g_core_loaded ? 1 : 0;
}

void bbk_android_set_joypad(int player, int mask) {
    std::lock_guard<std::mutex> lock(g_core_mutex);
    if (player == 0) {
        joy1_status = mask & 0xFF;
    } else if (player == 1) {
        joy2_status = mask & 0xFF;
    }
}

void bbk_android_set_key(int usage, int pressed) {
    if (usage < 0 || usage >= 256) return;
    std::lock_guard<std::mutex> lock(g_core_mutex);
    const unsigned char bit = static_cast<unsigned char>(1u << (usage % 8));
    volatile unsigned char* slot = &key_bitmap[usage / 8];
    if (pressed) {
        *slot = static_cast<unsigned char>(*slot | bit);
    } else {
        *slot = static_cast<unsigned char>(*slot & ~bit);
    }
}

void bbk_android_set_mouse(int buttons, int dx, int dy) {
    std::lock_guard<std::mutex> lock(g_core_mutex);
    mouse_key = static_cast<unsigned char>(buttons & 0x07);
    mouse_delta_x = static_cast<signed short>(
            std::clamp<int>(mouse_delta_x + dx, -32768, 32767));
    mouse_delta_y = static_cast<signed short>(
            std::clamp<int>(mouse_delta_y + dy, -32768, 32767));
}

void bbk_android_note_mouse_requested(void) {
    if (should_report_mouse_request()) {
        g_mouse_requested.store(1);
    }
}

int bbk_android_mouse_requested(void) {
    return g_mouse_requested.load() ? 1 : 0;
}

int bbk_android_audio_sample_rate(void) {
    return APU_SAMPLE_RATE;
}

int bbk_android_read_audio(int source, short* out, int max_samples) {
    AudioRing* ring = audio_ring_for_source(source);
    if (!ring) return 0;
    return audio_read(*ring, reinterpret_cast<int16_t*>(out), max_samples);
}

const char* bbk_android_debug_stats(void) {
    static char stats[1536];
    std::lock_guard<std::mutex> lock(g_debug_stats_mutex);

    const long long frames = g_frame_count.load();
    const long long avg_us = frames > 0 ? g_frame_us_total.load() / frames : 0;
    int offset = std::snprintf(stats, sizeof(stats),
            "machine=%d frame{count=%lld,avg_us=%lld,max_us=%lld,over=%lld,copy_skip=%lld} ",
            bbk_android_machine_type,
            frames,
            avg_us,
            g_frame_us_max.load(),
            g_frame_overruns.load(),
            g_frame_copy_skips.load());
    append_audio_stats(stats, sizeof(stats), offset, "apu", g_apu_audio);
    append_audio_stats(stats, sizeof(stats), offset, "lpc", g_speech_audio);
    append_audio_stats(stats, sizeof(stats), offset, "dac", g_dac_audio);
    append_printer_stats(stats, sizeof(stats), offset);
    if (offset < static_cast<int>(sizeof(stats))) {
        MAP171_GetLpcDebugStats(stats + offset, static_cast<int>(sizeof(stats) - offset));
    }
    stats[sizeof(stats) - 1] = '\0';
    return stats;
}

long long bbk_android_frame_serial(void) {
    return g_frame_count.load();
}

int bbk_android_disk_access(void) {
    std::lock_guard<std::mutex> lock(g_core_mutex);
    if (!g_core_loaded || !NES_Mapper) return 0;
    return NES_Mapper->Get(MGI_DISK_ACCESS) ? 1 : 0;
}

int bbk_android_disk_dirty(void) {
    std::lock_guard<std::mutex> lock(g_core_mutex);
    if (!g_core_loaded || !theFDC.pDiskImage || theFDC.nDiskSize <= 0) return 0;
    return FdcIsDirty(&theFDC) ? 1 : 0;
}

int bbk_android_save_disk_image(void) {
    std::lock_guard<std::mutex> lock(g_core_mutex);
    if (!g_core_loaded || !theFDC.pDiskImage || theFDC.nDiskSize <= 0) {
        g_last_error = "No writable disk image is loaded.";
        return 0;
    }
    if (!FdcIsDirty(&theFDC)) {
        g_last_error = "Disk image has no pending changes.";
        return 1;
    }
    if (!FdcSaveDiskImage(&theFDC)) {
        g_last_error = "Failed to save disk image.";
        return 0;
    }
    g_last_error = "Disk image saved.";
    return 1;
}

const char* bbk_android_last_error(void) {
    return g_last_error.c_str();
}

void nes_apu_fill_buffer(int samples, u16* wavebuf) {
    audio_push(g_apu_audio, reinterpret_cast<const int16_t*>(wavebuf), samples, true);
}

int sys_aux_audio_open(void) {
    audio_flush(g_speech_audio);
    return 0;
}

int sys_aux_audio_write(const short* pcm, int sample_count) {
    return audio_push(g_speech_audio, reinterpret_cast<const int16_t*>(pcm),
            sample_count, false);
}

int sys_aux_audio_drain(void) { return audio_wait_until_drained(g_speech_audio, 2500); }
int sys_aux_audio_close(void) { return 0; }

int sys_dac_audio_open(void) {
    audio_flush(g_dac_audio);
    return 0;
}

int sys_dac_audio_write(const short* pcm, int sample_count) {
    audio_wait_until_below(g_dac_audio, kDacAudioTargetFill, kDacAudioBackpressureWaitMs);
    return audio_push(g_dac_audio, reinterpret_cast<const int16_t*>(pcm),
            sample_count, false);
}

int sys_dac_audio_drain(void) { return 0; }
int sys_dac_audio_close(void) { return 0; }

int sys_thread_start(void* proc) {
    if (!proc) return 0;
    const int handle = next_handle();
    auto entry = reinterpret_cast<int (*)(void*)>(proc);
    auto* thread = new std::thread([entry]() { entry(nullptr); });
    {
        std::lock_guard<std::mutex> lock(g_runtime_mutex);
        g_threads[handle] = thread;
    }
    return handle;
}

void sys_thread_end(int h) {
    std::thread* thread = nullptr;
    {
        std::lock_guard<std::mutex> lock(g_runtime_mutex);
        auto it = g_threads.find(h);
        if (it != g_threads.end()) {
            thread = it->second;
            g_threads.erase(it);
        }
    }
    if (thread) {
        if (thread->joinable()) thread->join();
        delete thread;
    }
}

int sys_event_create(void) {
    const int handle = next_handle();
    auto* event = new EventState();
    {
        std::lock_guard<std::mutex> lock(g_runtime_mutex);
        g_events[handle] = event;
    }
    return handle;
}

void sys_event_set(int h) {
    EventState* event = nullptr;
    {
        std::lock_guard<std::mutex> lock(g_runtime_mutex);
        auto it = g_events.find(h);
        if (it != g_events.end()) event = it->second;
    }
    if (!event) return;
    {
        std::lock_guard<std::mutex> lock(event->mutex);
        event->signaled = true;
    }
    event->cv.notify_all();
}

void sys_event_reset(int h) {
    EventState* event = nullptr;
    {
        std::lock_guard<std::mutex> lock(g_runtime_mutex);
        auto it = g_events.find(h);
        if (it != g_events.end()) event = it->second;
    }
    if (!event) return;
    std::lock_guard<std::mutex> lock(event->mutex);
    event->signaled = false;
}

void sys_event_wait(int h) {
    EventState* event = nullptr;
    {
        std::lock_guard<std::mutex> lock(g_runtime_mutex);
        auto it = g_events.find(h);
        if (it != g_events.end()) event = it->second;
    }
    if (!event) return;
    std::unique_lock<std::mutex> lock(event->mutex);
    event->cv.wait(lock, [event]() { return event->signaled; });
    event->signaled = false;
}

void sys_event_delete(int h) {
    EventState* event = nullptr;
    {
        std::lock_guard<std::mutex> lock(g_runtime_mutex);
        auto it = g_events.find(h);
        if (it != g_events.end()) {
            event = it->second;
            g_events.erase(it);
        }
    }
    delete event;
}

void sys_sleep(int ms) {
    if (ms <= 0) return;
    std::this_thread::sleep_for(std::chrono::milliseconds(ms));
}

}
