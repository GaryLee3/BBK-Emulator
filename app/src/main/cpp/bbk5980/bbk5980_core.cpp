#include "bbk5980_core.h"
#include "stdhdr.h"

#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstring>
#include <deque>
#include <fstream>
#include <mutex>
#include <string>
#include <vector>

extern BYTE* pMemory;
extern CPU_REGISTER CPU;
extern BOOL SC691_IsSpeechStreaming();

HINSTANCE g_hInstance = nullptr;
RECT rtKey[MAX_KEY_NUM] = {};
BOOL bIsHalt = FALSE;
BOOL bIsSleep = FALSE;
DWORD dwTotalTicks = 0;
BOOL bIsLcdPowerOff = FALSE;

namespace {

constexpr int kFrameWidth = 360;
constexpr int kFrameHeight = 400;
constexpr int kLcdPanelX = 35;
constexpr int kLcdPanelY = 45;
constexpr int kLcdPanelWidth = 208;
constexpr int kLcdPanelHeight = 96;
constexpr int kLcdX = 62;
constexpr int kLcdY = 45;
constexpr int kLcdWidth = 159;
constexpr int kLcdHeight = 96;
constexpr int kAudioRate = 48000;

struct BmpImage {
    int width = 0;
    int height = 0;
    std::vector<uint32_t> pixels;

    bool valid() const {
        return width > 0 && height > 0
               && pixels.size() == static_cast<size_t>(width * height);
    }
};

std::mutex g_mutex;
std::mutex g_audio_mutex;
std::vector<uint32_t> g_frame(kFrameWidth * kFrameHeight, 0xFF101418u);
std::deque<int16_t> g_audio_queue;
BmpImage g_skin_normal;
BmpImage g_icon;
RECT g_icon_rects[96] = {};
BYTE g_icon_map[96] = {};
bool g_loaded = false;
bool g_icon_ready = false;
uint32_t g_lcd_bg = 0xFF7C9A94u;
std::string g_last_error = "BBK5980 not loaded.";

uint32_t mix_rgb(int r, int g, int b) {
    return 0xFF000000u
           | (static_cast<uint32_t>(std::clamp(r, 0, 255)) << 16)
           | (static_cast<uint32_t>(std::clamp(g, 0, 255)) << 8)
           | static_cast<uint32_t>(std::clamp(b, 0, 255));
}

bool is_transparent_magenta(uint32_t color) {
    int r = static_cast<int>((color >> 16) & 0xFF);
    int g = static_cast<int>((color >> 8) & 0xFF);
    int b = static_cast<int>(color & 0xFF);
    return r >= 235 && g <= 45 && b >= 235;
}

void replace_transparent_magenta(BmpImage& image, uint32_t replacement) {
    if (!image.valid()) return;
    for (uint32_t& pixel : image.pixels) {
        if (is_transparent_magenta(pixel)) {
            pixel = replacement;
        }
    }
}

uint16_t read_u16(const std::vector<uint8_t>& data, size_t offset) {
    if (offset + 1 >= data.size()) return 0;
    return static_cast<uint16_t>(data[offset] | (data[offset + 1] << 8));
}

uint32_t read_u32(const std::vector<uint8_t>& data, size_t offset) {
    if (offset + 3 >= data.size()) return 0;
    return static_cast<uint32_t>(data[offset])
           | (static_cast<uint32_t>(data[offset + 1]) << 8)
           | (static_cast<uint32_t>(data[offset + 2]) << 16)
           | (static_cast<uint32_t>(data[offset + 3]) << 24);
}

int32_t read_s32(const std::vector<uint8_t>& data, size_t offset) {
    return static_cast<int32_t>(read_u32(data, offset));
}

bool load_bmp(const std::string& path, BmpImage& out) {
    std::ifstream file(path, std::ios::binary | std::ios::ate);
    if (!file) return false;
    std::streamsize size = file.tellg();
    if (size <= 54) return false;
    file.seekg(0, std::ios::beg);
    std::vector<uint8_t> bytes(static_cast<size_t>(size));
    if (!file.read(reinterpret_cast<char*>(bytes.data()), size)) return false;

    if (bytes[0] != 'B' || bytes[1] != 'M') return false;
    uint32_t pixel_offset = read_u32(bytes, 10);
    uint32_t dib_size = read_u32(bytes, 14);
    int32_t width = read_s32(bytes, 18);
    int32_t signed_height = read_s32(bytes, 22);
    uint16_t planes = read_u16(bytes, 26);
    uint16_t bpp = read_u16(bytes, 28);
    uint32_t compression = read_u32(bytes, 30);
    if (dib_size < 40 || width <= 0 || signed_height == 0 || planes != 1 || compression != 0) {
        return false;
    }
    int height = std::abs(signed_height);
    bool top_down = signed_height < 0;
    if (pixel_offset >= bytes.size()) return false;

    std::vector<uint32_t> palette;
    if (bpp <= 8) {
        size_t palette_start = 14 + dib_size;
        size_t palette_count = std::min<size_t>(1u << bpp,
                (pixel_offset > palette_start) ? (pixel_offset - palette_start) / 4 : 0);
        palette.reserve(palette_count);
        for (size_t i = 0; i < palette_count; i++) {
            size_t p = palette_start + i * 4;
            palette.push_back(mix_rgb(bytes[p + 2], bytes[p + 1], bytes[p]));
        }
    }

    size_t row_stride = ((static_cast<size_t>(width) * bpp + 31u) / 32u) * 4u;
    std::vector<uint32_t> pixels(static_cast<size_t>(width) * height, 0xFF000000u);
    for (int y = 0; y < height; y++) {
        int src_y = top_down ? y : (height - 1 - y);
        size_t row = pixel_offset + static_cast<size_t>(src_y) * row_stride;
        if (row >= bytes.size()) return false;
        for (int x = 0; x < width; x++) {
            uint32_t color = 0xFF000000u;
            if (bpp == 24) {
                size_t p = row + static_cast<size_t>(x) * 3u;
                if (p + 2 >= bytes.size()) return false;
                color = mix_rgb(bytes[p + 2], bytes[p + 1], bytes[p]);
            } else if (bpp == 8) {
                size_t p = row + x;
                if (p >= bytes.size()) return false;
                uint8_t index = bytes[p];
                if (index < palette.size()) color = palette[index];
            } else if (bpp == 4) {
                size_t p = row + x / 2;
                if (p >= bytes.size()) return false;
                uint8_t packed = bytes[p];
                uint8_t index = (x % 2 == 0) ? (packed >> 4) : (packed & 0x0F);
                if (index < palette.size()) color = palette[index];
            } else if (bpp == 1) {
                size_t p = row + x / 8;
                if (p >= bytes.size()) return false;
                uint8_t index = static_cast<uint8_t>((bytes[p] >> (7 - (x % 8))) & 1);
                if (index < palette.size()) color = palette[index];
            } else {
                return false;
            }
            pixels[static_cast<size_t>(y) * width + x] = color;
        }
    }

    out.width = width;
    out.height = height;
    out.pixels = std::move(pixels);
    return true;
}

std::string parent_dir(const char* path) {
    std::string value(path ? path : "");
    size_t slash = value.find_last_of("/\\");
    if (slash == std::string::npos) return ".";
    return value.substr(0, slash);
}

void set_icon_rect(RECT& rect, int left, int top, int right, int bottom) {
    rect.left = left;
    rect.top = top;
    rect.right = right;
    rect.bottom = bottom;
}

void init_icon_map() {
    for (int x = 0; x < 4; x++) {
        set_icon_rect(g_icon_rects[8 * x + 0], 7 * x + 2, 1, 7 * x + 4, 2);
        set_icon_rect(g_icon_rects[8 * x + 1], 7 * x + 1, 2, 7 * x + 2, 4);
        set_icon_rect(g_icon_rects[8 * x + 2], 7 * x + 4, 2, 7 * x + 5, 4);
        set_icon_rect(g_icon_rects[8 * x + 3], 7 * x + 2, 4, 7 * x + 4, 5);
        set_icon_rect(g_icon_rects[8 * x + 4], 7 * x + 1, 5, 7 * x + 2, 7);
        set_icon_rect(g_icon_rects[8 * x + 5], 7 * x + 4, 5, 7 * x + 5, 7);
        set_icon_rect(g_icon_rects[8 * x + 6], 7 * x + 2, 7, 7 * x + 4, 8);
        set_icon_rect(g_icon_rects[8 * x + 7], 7 * x + 6, 7, 7 * x + 7, 8);
    }

    set_icon_rect(g_icon_rects[32], 1, 10, 6, 13);
    for (int x = 0; x < 38; x++) {
        set_icon_rect(g_icon_rects[x + 33], 1, 2 * x + 14, 6, 2 * x + 15);
    }
    set_icon_rect(g_icon_rects[71], 1, 90, 6, 93);
    for (int x = 0; x < 8; x++) {
        set_icon_rect(g_icon_rects[x + 72], 193, 11 * x + 1, 205, 11 * x + 6);
    }
    set_icon_rect(g_icon_rects[80], 7, 9, 26, 17);
    set_icon_rect(g_icon_rects[81], 7, 18, 26, 26);
    set_icon_rect(g_icon_rects[82], 13, 3, 14, 6);
    set_icon_rect(g_icon_rects[83], 7, 27, 26, 35);
    set_icon_rect(g_icon_rects[84], 8, 36, 25, 43);
    set_icon_rect(g_icon_rects[85], 13, 44, 21, 51);
    set_icon_rect(g_icon_rects[86], 13, 52, 20, 61);
    set_icon_rect(g_icon_rects[87], 13, 62, 20, 70);
    set_icon_rect(g_icon_rects[88], 13, 71, 20, 79);
    set_icon_rect(g_icon_rects[89], 10, 88, 21, 95);
    set_icon_rect(g_icon_rects[90], 193, 88, 204, 95);
    set_icon_rect(g_icon_rects[91], 9, 80, 24, 87);
    set_icon_rect(g_icon_rects[92], 9, 80, 24, 87);
    set_icon_rect(g_icon_rects[93], 9, 80, 24, 87);

    const BYTE map[96] = {
            11, 9, 8, 10, 82, 17, 16, 18, 19, 25, 24, 26, 27, 29, 30, 28,
            23, 21, 22, 20, 15, 72, 13, 14, 80, 12, 7, 32, 5, 33, 6, 73,
            34, 4, 81, 35, 74, 3, 36, 1, 37, 38, 75, 39, 40, 83, 0, 41,
            2, 76, 42, 43, 84, 44, 45, 46, 47, 0, 0, 85, 48, 49, 50, 51,
            52, 77, 53, 54, 86, 55, 56, 57, 58, 59, 60, 61, 87, 62, 0, 63,
            64, 65, 88, 66, 67, 68, 69, 70, 71, 91, 92, 93, 78, 89, 79, 90
    };
    std::copy(map, map + 96, g_icon_map);
    g_icon_ready = true;
}

void load_skin_assets(const char* data_path) {
    const std::string dir = parent_dir(data_path);
    load_bmp(dir + "/skin_n.bmp", g_skin_normal);
    replace_transparent_magenta(g_skin_normal, mix_rgb(16, 20, 24));
    load_bmp(dir + "/icon.bmp", g_icon);
    if (!g_icon_ready) init_icon_map();
}

void fill_rect(int x, int y, int w, int h, uint32_t color) {
    const int x0 = std::max(0, x);
    const int y0 = std::max(0, y);
    const int x1 = std::min(kFrameWidth, x + w);
    const int y1 = std::min(kFrameHeight, y + h);
    for (int yy = y0; yy < y1; ++yy) {
        uint32_t* row = g_frame.data() + yy * kFrameWidth;
        for (int xx = x0; xx < x1; ++xx) row[xx] = color;
    }
}

void draw_frame_shell() {
    if (g_skin_normal.valid()
            && g_skin_normal.width == kFrameWidth
            && g_skin_normal.height == kFrameHeight) {
        std::copy(g_skin_normal.pixels.begin(), g_skin_normal.pixels.end(), g_frame.begin());
        return;
    }

    std::fill(g_frame.begin(), g_frame.end(), mix_rgb(236, 241, 238));
    fill_rect(10, 10, 340, 380, mix_rgb(226, 232, 229));
    fill_rect(20, 30, 320, 140, mix_rgb(204, 214, 210));
    fill_rect(28, 38, 304, 124, mix_rgb(174, 190, 184));
    fill_rect(36, 46, 288, 108, mix_rgb(144, 164, 158));
    fill_rect(kLcdX - 5, kLcdY - 5, kLcdWidth + 10, kLcdHeight + 10, mix_rgb(89, 109, 101));
    fill_rect(kLcdX, kLcdY, kLcdWidth, kLcdHeight, mix_rgb(182, 198, 174));
    fill_rect(24, 218, 312, 150, mix_rgb(206, 218, 212));
    for (int y = 225; y < 365; y += 24) {
        for (int x = 26; x < 330; x += 28) {
            fill_rect(x, y, 20, 17, mix_rgb(245, 248, 244));
            fill_rect(x, y + 17, 20, 2, mix_rgb(119, 137, 129));
        }
    }
}

bool icon_pixel_is_dark(uint32_t color) {
    int r = static_cast<int>((color >> 16) & 0xFF);
    int g = static_cast<int>((color >> 8) & 0xFF);
    int b = static_cast<int>(color & 0xFF);
    return r + g + b < 384;
}

void draw_icon_layer(const BYTE* bits) {
    if (!bits || !g_icon.valid() || !g_icon_ready) return;
    const uint32_t on = mix_rgb(14, 27, 21);
    for (int y = 0; y < 96; y++) {
        if ((bits[y * 20 + 19] & 1) != 0) continue;
        BYTE icon_index = g_icon_map[y];
        if (icon_index >= 96) continue;
        const RECT& src = g_icon_rects[icon_index];
        int width = src.right - src.left;
        int height = src.bottom - src.top;
        if (width <= 0 || height <= 0) continue;
        for (int yy = 0; yy < height; yy++) {
            int sy = src.top + yy;
            int dy = kLcdPanelY + src.top + yy;
            if (sy < 0 || sy >= g_icon.height || dy < 0 || dy >= kFrameHeight) continue;
            for (int xx = 0; xx < width; xx++) {
                int sx = src.left + xx;
                int dx = kLcdPanelX + src.left + xx;
                if (sx < 0 || sx >= g_icon.width || dx < 0 || dx >= kFrameWidth) continue;
                uint32_t pixel = g_icon.pixels[static_cast<size_t>(sy) * g_icon.width + sx];
                if (icon_pixel_is_dark(pixel)) {
                    g_frame[static_cast<size_t>(dy) * kFrameWidth + dx] = on;
                }
            }
        }
    }
}

void draw_lcd() {
    fill_rect(kLcdPanelX, kLcdPanelY, kLcdPanelWidth, kLcdPanelHeight, g_lcd_bg);
    if (!pMemory) return;
    BYTE* lcd = pMemory + 0x400;
    BYTE bits[20 * 96] = {};
    for (int y = 0; y < 66; ++y) {
        for (int x = 0; x < 19; ++x) {
            bits[(65 - y) * 20 + x + 1] = static_cast<BYTE>(~lcd[y * 32 + x]);
        }
    }
    for (int y = 66; y < 96; ++y) {
        for (int x = 0; x < 19; ++x) {
            bits[y * 20 + x + 1] = static_cast<BYTE>(~lcd[y * 32 + x]);
        }
    }
    for (int y = 0; y < 65; ++y) {
        bits[(64 - y) * 20] = static_cast<BYTE>(~lcd[y * 32 + 19]);
    }
    for (int y = 65; y < 95; ++y) {
        bits[(y + 1) * 20] = static_cast<BYTE>(~lcd[y * 32 + 19]);
    }
    bits[65 * 20] = static_cast<BYTE>(~lcd[0xBF3]);
    bits[65 * 20 + 1] = static_cast<BYTE>(~lcd[0xC00]);

    const uint32_t on = mix_rgb(14, 27, 21);
    for (int y = 0; y < kLcdHeight; ++y) {
        for (int x = 0; x < kLcdWidth; ++x) {
            const int byte_index = y * 20 + x / 8;
            const int bit = 7 - (x % 8);
            const bool pixel_on = ((bits[byte_index] >> bit) & 1) == 0;
            g_frame[(kLcdY + y) * kFrameWidth + (kLcdX + x)] = pixel_on ? on : g_lcd_bg;
        }
    }
    draw_icon_layer(bits);
}

void render_frame() {
    draw_frame_shell();
    draw_lcd();
}

void run_cpu_slice() {
    int pulses = 0;
    int guard = 1800000;
    const bool speech_streaming = SC691_IsSpeechStreaming() != FALSE;
    while (g_loaded && guard-- > 0) {
        const int target_pulses = bIsHalt ? 2 : (speech_streaming ? 240 : 24);
        if (pulses >= target_pulses) break;
        if (bIsHalt) {
            MCU_SetTicks(100);
            pulses++;
            continue;
        }
        MCU_Execute();
        MCU_Execute();
        if (dwTotalTicks > 40000) {
            MCU_SetTicks(100);
            dwTotalTicks = 0;
            pulses++;
        }
    }
}

}

void LCD_SetCommand(int command) {
    if (command >= 0xC0) {
        int voltage = 63 - (command & 0x3F);
        float scale = std::clamp(static_cast<float>(voltage) / 32.0f, 0.70f, 1.35f);
        int r = static_cast<int>(0x7C * scale);
        int g = static_cast<int>(0x9A * scale);
        int b = static_cast<int>(0x94 * scale);
        g_lcd_bg = mix_rgb(r, g, b);
    }
}

void BBK5980_PushSpeechPcm(const short* samples, int sample_count, int sample_rate) {
    if (!samples || sample_count <= 0 || sample_rate <= 0) return;
    const int output_count = std::max(1, static_cast<int>(
            std::llround(static_cast<double>(sample_count) * kAudioRate / sample_rate)));
    const double step = static_cast<double>(sample_rate) / kAudioRate;
    std::vector<int16_t> converted;
    converted.reserve(static_cast<size_t>(output_count));
    for (int i = 0; i < output_count; ++i) {
        const double src = i * step;
        const int index = static_cast<int>(src);
        if (index >= sample_count) break;
        const int next = std::min(index + 1, sample_count - 1);
        const double frac = src - index;
        const double mixed = samples[index] + (samples[next] - samples[index]) * frac;
        converted.push_back(static_cast<int16_t>(std::clamp(
                static_cast<int>(std::lround(mixed)),
                static_cast<int>(INT16_MIN),
                static_cast<int>(INT16_MAX))));
    }
    std::lock_guard<std::mutex> lock(g_audio_mutex);
    g_audio_queue.insert(g_audio_queue.end(), converted.begin(), converted.end());
}

extern "C" int bbk5980_load(const char* data_path, const char* flash_path) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_loaded) {
        MEM_Destroy();
        g_loaded = false;
    }
    if (!data_path || !data_path[0] || !flash_path || !flash_path[0]) {
        g_last_error = "BBK5980 requires data.bin and fls.bin.";
        return 1;
    }
    load_skin_assets(data_path);
    BBK5980_SetRomPaths(data_path, flash_path);
    if (!MCU_Init()) {
        g_last_error = "BBK5980 MCU init failed.";
        return 2;
    }
    if (!MEM_Init()) {
        g_last_error = "BBK5980 memory init failed.";
        return 3;
    }
    if (!MEM_LoadRom()) {
        MEM_Destroy();
        g_last_error = "BBK5980 ROM/Flash load failed.";
        return 4;
    }
    FLS_Init();
    KBD_Init();
    MCU_Reset();
    dwTotalTicks = 0;
    bIsLcdPowerOff = FALSE;
    {
        std::lock_guard<std::mutex> audio_lock(g_audio_mutex);
        g_audio_queue.clear();
    }
    g_loaded = true;
    render_frame();
    g_last_error = "BBK5980 loaded.";
    return 0;
}

extern "C" void bbk5980_unload() {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_loaded) {
        MEM_Destroy();
        g_loaded = false;
    }
    {
        std::lock_guard<std::mutex> audio_lock(g_audio_mutex);
        g_audio_queue.clear();
    }
    g_last_error = "BBK5980 unloaded.";
}

extern "C" int bbk5980_step_frame() {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_loaded) return 0;
    run_cpu_slice();
    render_frame();
    return 1;
}

extern "C" int bbk5980_copy_frame(uint32_t* target, int pixel_count) {
    if (!target || pixel_count < kFrameWidth * kFrameHeight) return 0;
    std::lock_guard<std::mutex> lock(g_mutex);
    std::memcpy(target, g_frame.data(), g_frame.size() * sizeof(uint32_t));
    return g_loaded ? 1 : 0;
}

extern "C" int bbk5980_frame_width() {
    return kFrameWidth;
}

extern "C" int bbk5980_frame_height() {
    return kFrameHeight;
}

extern "C" int bbk5980_is_loaded() {
    std::lock_guard<std::mutex> lock(g_mutex);
    return g_loaded ? 1 : 0;
}

extern "C" void bbk5980_set_key(int usage, int pressed) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_loaded || !pressed) return;
    if (usage == 60) {
        MCU_Reset();
        return;
    }
    if (usage >= 0 && usage < MAX_KEY_NUM) {
        KBD_SetKeyIndex(usage);
    }
}

extern "C" int bbk5980_audio_sample_rate() {
    return kAudioRate;
}

extern "C" int bbk5980_read_audio(short* out, int max_samples) {
    if (!out || max_samples <= 0) return 0;
    std::lock_guard<std::mutex> lock(g_audio_mutex);
    int count = 0;
    while (count < max_samples && !g_audio_queue.empty()) {
        out[count++] = g_audio_queue.front();
        g_audio_queue.pop_front();
    }
    return count;
}

extern "C" const char* bbk5980_last_error() {
    std::lock_guard<std::mutex> lock(g_mutex);
    return g_last_error.c_str();
}
