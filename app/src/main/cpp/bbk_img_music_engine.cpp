#include <algorithm>
#include <array>
#include <cctype>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <fstream>
#include <initializer_list>
#include <iterator>
#include <mutex>
#include <sstream>
#include <string>
#include <vector>

extern "C" {
#include "ergo_core/MCS6502/MCS6502.h"
}

namespace {

constexpr double kCpuClock = 1789772.7272727273;
constexpr int kSampleRate = 48000;
constexpr int kSamplesPerTick = kSampleRate / 50;
constexpr uint16_t kRoutineReturnAddress = 0x5000;
constexpr int kMaxRoutineCycles = 600000;
constexpr size_t kDramSize = 512 * 1024;
constexpr int kWaveformChannels = 4;
constexpr int kWaveformFrames = 4096;
constexpr int kAudibleProbeTicks = 150;
constexpr int kAudibleWindowSamples = kSampleRate / 4;

const int kLengthTable[32] = {
        10, 254, 20, 2, 40, 4, 80, 6, 160, 8, 60, 10, 14, 12, 26, 14,
        12, 16, 24, 18, 48, 20, 96, 22, 192, 24, 72, 26, 16, 28, 32, 30
};

const int kNoisePeriod[16] = {
        4, 8, 16, 32, 64, 96, 128, 160, 202, 254, 380, 508, 762, 1016, 2034, 4068
};

const int kTriangleWave[32] = {
        15, 14, 13, 12, 11, 10, 9, 8, 7, 6, 5, 4, 3, 2, 1, 0,
        0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15
};

struct Envelope {
    bool start = false;
    int divider = 0;
    int decay = 0;

    void clock(uint8_t control) {
        const int period = control & 0x0F;
        const bool loop = (control & 0x20) != 0;
        if (start) {
            start = false;
            decay = 15;
            divider = period;
            return;
        }
        if (divider > 0) {
            divider--;
            return;
        }
        divider = period;
        if (decay > 0) {
            decay--;
        } else if (loop) {
            decay = 15;
        }
    }

    int volume(uint8_t control) const {
        return (control & 0x10) ? (control & 0x0F) : decay;
    }
};

struct PulseChannel {
    uint8_t regs[4] = {};
    Envelope envelope;
    int length = 0;
    double phase = 0.0;

    int timer() const {
        return ((regs[3] & 0x07) << 8) | regs[2];
    }

    bool halt() const {
        return (regs[0] & 0x20) != 0;
    }

    void clockEnvelope() {
        envelope.clock(regs[0]);
    }

    void clockLength(bool enabled) {
        if (!enabled) {
            length = 0;
            return;
        }
        if (!halt() && length > 0) {
            length--;
        }
    }

    int output(bool enabled) {
        const int t = timer();
        if (!enabled || length <= 0 || t < 8) return 0;
        const int duty = (regs[0] >> 6) & 0x03;
        static const int table[4][8] = {
                {0, 1, 0, 0, 0, 0, 0, 0},
                {0, 1, 1, 0, 0, 0, 0, 0},
                {0, 1, 1, 1, 1, 0, 0, 0},
                {1, 0, 0, 1, 1, 1, 1, 1}
        };
        const double freq = kCpuClock / (16.0 * (t + 1));
        phase += freq / kSampleRate;
        phase -= std::floor(phase);
        const int step = static_cast<int>(phase * 8.0) & 0x07;
        const int vol = envelope.volume(regs[0]);
        return table[duty][step] ? vol : -vol;
    }
};

struct TriangleChannel {
    uint8_t regs[3] = {};
    int length = 0;
    int linear = 0;
    bool linearReload = false;
    double phase = 0.0;

    int timer() const {
        return ((regs[2] & 0x07) << 8) | regs[1];
    }

    bool control() const {
        return (regs[0] & 0x80) != 0;
    }

    void clockLinear() {
        if (linearReload) {
            linear = regs[0] & 0x7F;
        } else if (linear > 0) {
            linear--;
        }
        if (!control()) {
            linearReload = false;
        }
    }

    void clockLength(bool enabled) {
        if (!enabled) {
            length = 0;
            return;
        }
        if (!control() && length > 0) {
            length--;
        }
    }

    int output(bool enabled) {
        const int t = timer();
        if (!enabled || length <= 0 || linear <= 0 || t < 2) return 0;
        const double freq = kCpuClock / (32.0 * (t + 1));
        phase += freq / kSampleRate;
        phase -= std::floor(phase);
        const int step = static_cast<int>(phase * 32.0) & 0x1F;
        return kTriangleWave[step] - 8;
    }
};

struct NoiseChannel {
    uint8_t regs[3] = {};
    Envelope envelope;
    int length = 0;
    uint16_t shift = 1;
    double timer = 0.0;
    int current = 0;

    bool halt() const {
        return (regs[0] & 0x20) != 0;
    }

    void clockEnvelope() {
        envelope.clock(regs[0]);
    }

    void clockLength(bool enabled) {
        if (!enabled) {
            length = 0;
            return;
        }
        if (!halt() && length > 0) {
            length--;
        }
    }

    int output(bool enabled) {
        if (!enabled || length <= 0) return 0;
        const int period = kNoisePeriod[regs[1] & 0x0F];
        timer += kCpuClock / (period * static_cast<double>(kSampleRate));
        while (timer >= 1.0) {
            timer -= 1.0;
            const int tap = (regs[1] & 0x80) ? 6 : 1;
            const uint16_t feedback = static_cast<uint16_t>((shift & 1) ^ ((shift >> tap) & 1));
            shift = static_cast<uint16_t>((shift >> 1) | (feedback << 14));
            current = (shift & 1) ? -1 : 1;
        }
        return current * envelope.volume(regs[0]);
    }
};

struct DmcChannel {
    uint8_t regs[4] = {};
    int outputLevel = 0;

    int output(bool enabled) const {
        if (!enabled) return 0;
        return (outputLevel - 64) / 4;
    }
};

struct Apu2A03 {
    PulseChannel pulse[2];
    TriangleChannel triangle;
    NoiseChannel noise;
    DmcChannel dmc;
    uint8_t status = 0;
    int quarterCounter = kSampleRate / 240;
    int halfCounter = kSampleRate / 120;

    void reset() {
        *this = Apu2A03();
    }

    void write(uint16_t address, uint8_t value) {
        switch (address) {
            case 0x4000:
            case 0x4001:
            case 0x4002:
                pulse[0].regs[address - 0x4000] = value;
                break;
            case 0x4003:
                pulse[0].regs[3] = value;
                pulse[0].length = kLengthTable[(value >> 3) & 0x1F];
                pulse[0].envelope.start = true;
                pulse[0].phase = 0.0;
                break;
            case 0x4004:
            case 0x4005:
            case 0x4006:
                pulse[1].regs[address - 0x4004] = value;
                break;
            case 0x4007:
                pulse[1].regs[3] = value;
                pulse[1].length = kLengthTable[(value >> 3) & 0x1F];
                pulse[1].envelope.start = true;
                pulse[1].phase = 0.0;
                break;
            case 0x4008:
                triangle.regs[0] = value;
                break;
            case 0x400A:
                triangle.regs[1] = value;
                break;
            case 0x400B:
                triangle.regs[2] = value;
                triangle.length = kLengthTable[(value >> 3) & 0x1F];
                triangle.linearReload = true;
                break;
            case 0x400C:
                noise.regs[0] = value;
                break;
            case 0x400E:
                noise.regs[1] = value;
                break;
            case 0x400F:
                noise.regs[2] = value;
                noise.length = kLengthTable[(value >> 3) & 0x1F];
                noise.envelope.start = true;
                break;
            case 0x4010:
            case 0x4012:
            case 0x4013:
                dmc.regs[address - 0x4010] = value;
                break;
            case 0x4011:
                dmc.regs[1] = value;
                dmc.outputLevel = value & 0x7F;
                break;
            case 0x4015:
                status = value & 0x1F;
                if ((status & 0x01) == 0) pulse[0].length = 0;
                if ((status & 0x02) == 0) pulse[1].length = 0;
                if ((status & 0x04) == 0) triangle.length = 0;
                if ((status & 0x08) == 0) noise.length = 0;
                break;
            case 0x4017:
                break;
            default:
                break;
        }
    }

    uint8_t read4015() const {
        uint8_t value = 0;
        if (pulse[0].length > 0) value |= 0x01;
        if (pulse[1].length > 0) value |= 0x02;
        if (triangle.length > 0) value |= 0x04;
        if (noise.length > 0) value |= 0x08;
        if ((status & 0x10) != 0) value |= 0x10;
        return value;
    }

    int16_t renderOne(int16_t* channels = nullptr, int mutedChannels = 0) {
        if (--quarterCounter <= 0) {
            quarterCounter += kSampleRate / 240;
            pulse[0].clockEnvelope();
            pulse[1].clockEnvelope();
            triangle.clockLinear();
            noise.clockEnvelope();
        }
        if (--halfCounter <= 0) {
            halfCounter += kSampleRate / 120;
            pulse[0].clockLength((status & 0x01) != 0);
            pulse[1].clockLength((status & 0x02) != 0);
            triangle.clockLength((status & 0x04) != 0);
            noise.clockLength((status & 0x08) != 0);
        }

        const int p1 = pulse[0].output((status & 0x01) != 0) * 760;
        const int p2 = pulse[1].output((status & 0x02) != 0) * 760;
        const int tri = triangle.output((status & 0x04) != 0) * 900;
        const int noi = noise.output((status & 0x08) != 0) * 520;
        const int dmcSample = dmc.output((status & 0x10) != 0) * 400;
        if (channels) {
            channels[0] = static_cast<int16_t>(std::clamp(p1, -32768, 32767));
            channels[1] = static_cast<int16_t>(std::clamp(p2, -32768, 32767));
            channels[2] = static_cast<int16_t>(std::clamp(tri, -32768, 32767));
            channels[3] = static_cast<int16_t>(std::clamp(noi, -32768, 32767));
        }
        const int mixP1 = (mutedChannels & 0x01) ? 0 : p1;
        const int mixP2 = (mutedChannels & 0x02) ? 0 : p2;
        const int mixTri = (mutedChannels & 0x04) ? 0 : tri;
        const int mixNoi = (mutedChannels & 0x08) ? 0 : noi;
        int sample = mixP1 + mixP2 + mixTri + mixNoi + dmcSample;
        sample = std::clamp(sample, -32768, 32767);
        return static_cast<int16_t>(sample);
    }

    int pulseTimerForTelemetry(int channel) const {
        if (channel < 0 || channel > 1) return -1;
        const PulseChannel& p = pulse[channel];
        const int t = p.timer();
        if ((status & (channel == 0 ? 0x01 : 0x02)) == 0 || p.length <= 0 || t < 8) {
            return -1;
        }
        return t;
    }

    int triangleTimerForTelemetry() const {
        const int t = triangle.timer();
        if ((status & 0x04) == 0 || triangle.length <= 0 || triangle.linear <= 0 || t < 2) {
            return -1;
        }
        return t;
    }

    int noiseInfoForTelemetry() const {
        if ((status & 0x08) == 0 || noise.length <= 0) {
            return -1;
        }
        const int mode = (noise.regs[1] & 0x80) ? 0x100 : 0;
        return mode | (noise.regs[1] & 0x0F);
    }
};

struct Fat12Layout {
    int bytesPerSector = 0;
    int sectorsPerCluster = 0;
    int fatCount = 0;
    int rootEntryCount = 0;
    int totalSectors = 0;
    int fatSectors = 0;
    int fatOffset = 0;
    int rootDirOffset = 0;
    int rootDirBytes = 0;
    int dataOffset = 0;
    int clusterBytes = 0;
};

struct FatFile {
    std::string name;
    int cluster = 0;
    int size = 0;
};

struct LoaderRecord {
    std::string name;
    int page = 0;
    int address = 0;
};

struct LoaderCandidate {
    std::string name;
    std::vector<LoaderRecord> records;
};

struct LoadedRange {
    int physical = 0;
    int address = 0;
    int size = 0;
};

enum class MusicMode {
    None,
    BbkProfile,
    GenericCmd,
    DirectProgram
};

struct GenericCmdCandidate {
    std::string name;
    std::vector<uint8_t> bytes;
};

struct ProgramImageInfo {
    uint16_t loadAddress = 0x8000;
    int payloadOffset = 0;
    int payloadSize = 0;
    int accessibleSize = 0;
};

struct GenericHostTrack {
    std::string name;
    std::string hostName;
    std::vector<uint8_t> hostBytes;
    uint16_t entry = 0x0000;
};

struct DirectProgramTrack {
    std::string name;
    std::string hostName;
    std::vector<uint8_t> hostBytes;
    uint16_t entry = 0x0000;
};

struct BbkImgMusicState {
    std::mutex mutex;
    std::array<uint8_t, kDramSize> dram = {};
    std::array<uint8_t, 2048> ram = {};
    MCS6502ExecutionContext cpu = {};
    Apu2A03 apu;
    std::string path;
    std::string lastError = "BBK IMG music engine idle.";
    int ff14 = 0x08;
    int ff1c = 0x09;
    int ff24 = 0x3E;
    int ff2c = 0x3F;
    bool mapRam = true;
    bool loaded = false;
    bool playing = false;
    MusicMode mode = MusicMode::None;
    int currentTrack = 1;
    int samplesUntilTick = 0;
    int objectCount = 0;
    int trackCount = 0;
    int musicBasePage = 0x08;
    int driverBasePage = 0x3E;
    int value054a = 0x00;
    int value0547 = 0xC9;
    int value0546 = 0xC9;
    int value0548 = 0x01;
    int voiceTable = 0xA744;
    int selectorTable = 0xA122;
    uint16_t clearRoutine = 0xC20A;
    uint16_t startRoutine = 0xC17B;
    uint16_t tickRoutine = 0xC231;
    uint16_t genericInitRoutine = 0x8000;
    uint16_t genericTickRoutine = 0x0000;
    int apuWriteCount = 0;
    std::vector<LoadedRange> loadedRanges;
    std::vector<GenericCmdCandidate> genericCandidates;
    std::vector<uint8_t> genericDriverBytes;
    std::vector<GenericHostTrack> genericTracks;
    std::vector<DirectProgramTrack> directTracks;
    std::string loaderName;
    std::array<int16_t, kWaveformFrames * kWaveformChannels> waveform = {};
    int waveformWrite = 0;
    bool waveformFilled = false;
    int mutedChannels = 0;
};

BbkImgMusicState g_bbk_img_music;

uint16_t le16(const std::vector<uint8_t>& data, int offset) {
    return static_cast<uint16_t>(static_cast<uint16_t>(data[offset])
            | (static_cast<uint16_t>(data[offset + 1]) << 8));
}

uint32_t le32(const std::vector<uint8_t>& data, int offset) {
    return static_cast<uint32_t>(data[offset])
            | (static_cast<uint32_t>(data[offset + 1]) << 8)
            | (static_cast<uint32_t>(data[offset + 2]) << 16)
            | (static_cast<uint32_t>(data[offset + 3]) << 24);
}

void setErrorLocked(const std::string& error) {
    g_bbk_img_music.lastError = error;
}

bool parseFat12(const std::vector<uint8_t>& image, Fat12Layout& layout) {
    if (image.size() < 512) return false;
    layout.bytesPerSector = le16(image, 11);
    layout.sectorsPerCluster = image[13];
    const int reservedSectors = le16(image, 14);
    layout.fatCount = image[16];
    layout.rootEntryCount = le16(image, 17);
    layout.totalSectors = le16(image, 19);
    if (layout.totalSectors == 0) {
        layout.totalSectors = static_cast<int>(le32(image, 32));
    }
    layout.fatSectors = le16(image, 22);
    if (layout.bytesPerSector < 128 || layout.bytesPerSector > 4096
            || layout.sectorsPerCluster <= 0 || reservedSectors <= 0
            || layout.fatCount <= 0 || layout.rootEntryCount <= 0
            || layout.totalSectors <= 0 || layout.fatSectors <= 0) {
        return false;
    }
    layout.fatOffset = reservedSectors * layout.bytesPerSector;
    layout.rootDirBytes = layout.rootEntryCount * 32;
    const int rootDirSectors = (layout.rootDirBytes + layout.bytesPerSector - 1)
            / layout.bytesPerSector;
    layout.rootDirOffset = layout.fatOffset
            + layout.fatCount * layout.fatSectors * layout.bytesPerSector;
    layout.dataOffset = layout.rootDirOffset + rootDirSectors * layout.bytesPerSector;
    layout.clusterBytes = layout.bytesPerSector * layout.sectorsPerCluster;
    return layout.dataOffset > 0 && layout.dataOffset < static_cast<int>(image.size());
}

std::string trimAscii(std::string text) {
    while (!text.empty() && text.back() == ' ') text.pop_back();
    size_t start = 0;
    while (start < text.size() && text[start] == ' ') start++;
    return text.substr(start);
}

std::string fatShortName(const std::vector<uint8_t>& image, int offset) {
    std::string base(reinterpret_cast<const char*>(image.data() + offset), 8);
    std::string ext(reinterpret_cast<const char*>(image.data() + offset + 8), 3);
    base = trimAscii(base);
    ext = trimAscii(ext);
    if (base.empty()) return "";
    return ext.empty() ? base : base + "." + ext;
}

std::vector<FatFile> listRootFiles(const std::vector<uint8_t>& image, const Fat12Layout& layout) {
    std::vector<FatFile> files;
    const int end = layout.rootDirOffset + layout.rootDirBytes;
    if (layout.rootDirOffset < 0 || end > static_cast<int>(image.size())) return files;
    for (int pos = layout.rootDirOffset; pos + 32 <= end; pos += 32) {
        const int first = image[pos] & 0xFF;
        if (first == 0x00) break;
        if (first == 0xE5) continue;
        const int attr = image[pos + 11] & 0xFF;
        if (attr == 0x0F || (attr & 0x08) != 0 || (attr & 0x10) != 0) continue;
        FatFile file;
        file.name = fatShortName(image, pos);
        for (char& ch : file.name) {
            ch = static_cast<char>(std::toupper(static_cast<unsigned char>(ch)));
        }
        file.cluster = le16(image, pos + 26);
        file.size = static_cast<int>(le32(image, pos + 28));
        if (!file.name.empty() && file.cluster >= 2 && file.size > 0) {
            files.push_back(file);
        }
    }
    return files;
}

int nextCluster(const std::vector<uint8_t>& image, const Fat12Layout& layout, int cluster) {
    const int pos = layout.fatOffset + (cluster * 3) / 2;
    if (pos + 1 >= static_cast<int>(image.size())) return 0xFFF;
    const int value = image[pos] | (image[pos + 1] << 8);
    return (cluster & 1) ? (value >> 4) : (value & 0x0FFF);
}

bool readFatFile(const std::vector<uint8_t>& image, const Fat12Layout& layout,
                 const FatFile& file, std::vector<uint8_t>& out) {
    out.clear();
    out.reserve(static_cast<size_t>(file.size));
    int cluster = file.cluster;
    int remaining = file.size;
    std::vector<int> visited;
    while (cluster >= 2 && cluster < 0xFF8 && remaining > 0) {
        if (std::find(visited.begin(), visited.end(), cluster) != visited.end()) break;
        visited.push_back(cluster);
        const int offset = layout.dataOffset + (cluster - 2) * layout.clusterBytes;
        if (offset < 0 || offset >= static_cast<int>(image.size())) break;
        const int count = std::min({layout.clusterBytes, remaining,
                                    static_cast<int>(image.size()) - offset});
        if (count <= 0) break;
        out.insert(out.end(), image.begin() + offset, image.begin() + offset + count);
        remaining -= count;
        cluster = nextCluster(image, layout, cluster);
    }
    return static_cast<int>(out.size()) == file.size;
}

const FatFile* findFile(const std::vector<FatFile>& files, const std::string& name) {
    for (const FatFile& file : files) {
        if (file.name == name) return &file;
    }
    return nullptr;
}

bool endsWith(const std::string& text, const std::string& suffix) {
    return text.size() >= suffix.size()
            && text.compare(text.size() - suffix.size(), suffix.size(), suffix) == 0;
}

std::vector<const FatFile*> findLoaderFiles(const std::vector<FatFile>& files) {
    std::vector<const FatFile*> loaders;
    for (const FatFile& file : files) {
        if (endsWith(file.name, ".CMD")) loaders.push_back(&file);
    }
    std::sort(loaders.begin(), loaders.end(), [](const FatFile* a, const FatFile* b) {
        if (a->name == "DEMO.CMD") return true;
        if (b->name == "DEMO.CMD") return false;
        return a->name < b->name;
    });
    return loaders;
}

std::vector<LoaderRecord> parseLoaderRecords(const std::vector<uint8_t>& demoCmd) {
    std::string text;
    text.reserve(demoCmd.size());
    for (uint8_t value : demoCmd) {
        text.push_back((value >= 32 && value < 127) ? static_cast<char>(value) : '\n');
    }

    std::vector<LoaderRecord> records;
    std::istringstream in(text);
    std::string line;
    while (std::getline(in, line)) {
        char file[32] = {};
        unsigned int page = 0;
        unsigned int address = 0;
        if (std::sscanf(line.c_str(), " %31s %x %x", file, &page, &address) == 3) {
            std::string name(file);
            for (char& ch : name) {
                ch = static_cast<char>(std::toupper(static_cast<unsigned char>(ch)));
            }
            if (name.find('.') != std::string::npos
                    && address >= 0x8000 && address <= 0xA000) {
                records.push_back({name, static_cast<int>(page), static_cast<int>(address)});
            }
        }
    }
    return records;
}

int countApuRegisterStores(const std::vector<uint8_t>& data) {
    int count = 0;
    for (size_t i = 0; i + 2 < data.size(); i++) {
        if ((data[i] == 0x8D || data[i] == 0x8E || data[i] == 0x8C
                || data[i] == 0x9D || data[i] == 0x99)
                && data[i + 2] == 0x40) {
            const uint8_t reg = data[i + 1];
            if (reg == 0x00 || reg == 0x01 || reg == 0x02 || reg == 0x03
                    || reg == 0x04 || reg == 0x05 || reg == 0x06 || reg == 0x07
                    || reg == 0x08 || reg == 0x0A || reg == 0x0B
                    || reg == 0x0C || reg == 0x0E || reg == 0x0F
                    || reg == 0x10 || reg == 0x11 || reg == 0x12
                    || reg == 0x13 || reg == 0x15 || reg == 0x17) {
                count++;
            }
        }
    }
    return count;
}

bool isGenericCmdName(const std::string& name) {
    return name == "MUSIC.CMD"
            || name == "MUSIS.CMD"
            || name == "INSTALL.CMD"
            || name == "AUY";
}

bool isBbkSystemUtilityName(const std::string& name) {
    return name == "MOUSE.CMD"
            || name == "BBGCDOS.CMD"
            || name == "SMCDOS.CMD"
            || name == "PINYIN.CMD"
            || name == "PINYIN.EXC"
            || name == "SAVETIME.CMD"
            || name == "LOADTEMP.CMD"
            || name == "LOADTIME.CMD"
            || name == "KEYTEST.CMD";
}

bool programImageInfo(const std::vector<uint8_t>& data, ProgramImageInfo& info) {
    if (data.empty()) return false;
    info.loadAddress = 0x8000;
    info.payloadOffset = 0;
    if (data.size() >= 2) {
        const uint16_t headerAddress = static_cast<uint16_t>(data[0] | (data[1] << 8));
        if (headerAddress >= 0x4000 && headerAddress < 0xC000) {
            info.loadAddress = headerAddress;
            info.payloadOffset = 2;
        }
    }
    info.payloadSize = static_cast<int>(data.size()) - info.payloadOffset;
    if (info.payloadSize <= 0) return false;
    info.accessibleSize = std::min(info.payloadSize, 0x10000 - static_cast<int>(info.loadAddress));
    return info.accessibleSize > 0;
}

int cpuAddressForProgramOffset(const ProgramImageInfo& info, int offset) {
    const int delta = offset - info.payloadOffset;
    if (delta < 0 || delta >= info.accessibleSize) return -1;
    const int address = static_cast<int>(info.loadAddress) + delta;
    return address >= 0 && address <= 0xFFFF ? address : -1;
}

bool hasGenericDriverReturnCall(const std::vector<uint8_t>& data) {
    for (size_t i = 0; i + 2 < data.size(); i++) {
        if (data[i] == 0x20 && data[i + 1] == 0x0C && data[i + 2] == 0x58) {
            return true;
        }
    }
    return false;
}

bool isGenericDriverInstaller(const FatFile& file, const std::vector<uint8_t>& data) {
    return isGenericCmdName(file.name)
            && countApuRegisterStores(data) >= 2
            && hasGenericDriverReturnCall(data);
}

void addGenericHostTrack(std::vector<GenericHostTrack>& tracks,
                         std::vector<std::string>& keys,
                         const FatFile& file,
                         const std::vector<uint8_t>& bytes,
                         uint16_t entry,
                         const char* method) {
    char key[160];
    std::snprintf(key, sizeof(key), "%s:%04X", file.name.c_str(), entry);
    if (std::find(keys.begin(), keys.end(), key) != keys.end()) return;
    keys.push_back(key);

    char name[192];
    std::snprintf(name, sizeof(name), "%s $%04X %s", file.name.c_str(), entry, method);
    tracks.push_back({name, file.name, bytes, entry});
}

bool programAddressInRange(const ProgramImageInfo& info, uint16_t address) {
    return address >= info.loadAddress
            && address < static_cast<uint16_t>(info.loadAddress + info.accessibleSize);
}

int programOffsetForAddress(const ProgramImageInfo& info, uint16_t address) {
    if (!programAddressInRange(info, address)) return -1;
    return info.payloadOffset + (address - info.loadAddress);
}

bool hasApuStoreNearProgramAddress(const std::vector<uint8_t>& bytes,
                                   const ProgramImageInfo& info,
                                   uint16_t address,
                                   int window) {
    const int offset = programOffsetForAddress(info, address);
    if (offset < 0) return false;
    const int end = std::min(static_cast<int>(bytes.size()), offset + window);
    for (int i = offset; i + 2 < end; i++) {
        const uint8_t op = bytes[i];
        const uint8_t reg = bytes[i + 1];
        if ((op == 0x8D || op == 0x8E || op == 0x8C || op == 0x9D || op == 0x99)
                && bytes[i + 2] == 0x40
                && ((reg <= 0x13) || reg == 0x15 || reg == 0x17)) {
            return true;
        }
    }
    return false;
}

bool isDirectApuProgramName(const std::string& name) {
    return endsWith(name, ".CMD") || endsWith(name, ".EXC")
            || endsWith(name, ".OBJ") || endsWith(name, ".BIN")
            || endsWith(name, ".GAM");
}

bool isDirectApuExcludedName(const std::string& name) {
    return name == "BBGCDOS.CMD" || name == "COMMAND.CMD" || name == "CCLIB16"
            || name == "MOUSE.CMD" || name == "KEYTEST.CMD"
            || name == "FORMAT.CMD" || name == "DISKCOPY.CMD"
            || name == "ATTRIB.CMD";
}

void addDirectProgramTrack(std::vector<DirectProgramTrack>& tracks,
                           std::vector<std::string>& keys,
                           const FatFile& file,
                           const std::vector<uint8_t>& bytes,
                           uint16_t entry,
                           const char* method) {
    if (tracks.size() >= 96) return;
    char key[160];
    std::snprintf(key, sizeof(key), "%s:%04X", file.name.c_str(), entry);
    if (std::find(keys.begin(), keys.end(), key) != keys.end()) return;
    keys.push_back(key);

    char name[192];
    std::snprintf(name, sizeof(name), "%s $%04X %s", file.name.c_str(), entry, method);
    tracks.push_back({name, file.name, bytes, entry});
}

void scanDirectApuTracks(const FatFile& file,
                         const std::vector<uint8_t>& bytes,
                         std::vector<DirectProgramTrack>& tracks,
                         std::vector<std::string>& keys) {
    if (!isDirectApuProgramName(file.name) || isDirectApuExcludedName(file.name)) return;
    if (countApuRegisterStores(bytes) < 3) return;
    ProgramImageInfo info;
    if (!programImageInfo(bytes, info)) return;

    addDirectProgramTrack(tracks, keys, file, bytes, info.loadAddress, "entry");
    for (int i = info.payloadOffset; i + 2 < info.payloadOffset + info.accessibleSize; i++) {
        if (bytes[i] != 0x20) continue;
        const uint16_t target = static_cast<uint16_t>(bytes[i + 1] | (bytes[i + 2] << 8));
        if (!programAddressInRange(info, target)) continue;
        if (!hasApuStoreNearProgramAddress(bytes, info, target, 384)) continue;
        addDirectProgramTrack(tracks, keys, file, bytes, target, "apu-sub");
        if (tracks.size() >= 96) break;
    }
}

struct ParamWrapper {
    uint16_t entry = 0x0000;
};

void scanParamGenericTracks(const FatFile& file,
                            const std::vector<uint8_t>& bytes,
                            std::vector<GenericHostTrack>& tracks,
                            std::vector<std::string>& keys) {
    ProgramImageInfo info;
    if (!programImageInfo(bytes, info)) return;
    const int end = info.payloadOffset + info.accessibleSize;
    std::vector<ParamWrapper> wrappers;
    for (int p = info.payloadOffset; p + 33 <= end; p++) {
        if (bytes[p] != 0x8E || bytes[p + 3] != 0x8C
                || bytes[p + 6] != 0x20 || bytes[p + 7] != 0x15 || bytes[p + 8] != 0x45
                || bytes[p + 9] != 0x20 || bytes[p + 10] != 0x2E || bytes[p + 11] != 0x45
                || bytes[p + 12] != 0xA5 || bytes[p + 13] != 0xCC
                || bytes[p + 14] != 0x8D || bytes[p + 15] != 0xC0 || bytes[p + 16] != 0x44
                || bytes[p + 17] != 0xA5 || bytes[p + 18] != 0xCD
                || bytes[p + 19] != 0x8D || bytes[p + 20] != 0x05 || bytes[p + 21] != 0x44
                || bytes[p + 22] != 0xA2 || bytes[p + 24] != 0xA0
                || bytes[p + 26] != 0x86 || bytes[p + 27] != 0xCD
                || bytes[p + 28] != 0x84 || bytes[p + 29] != 0xCC
                || bytes[p + 30] != 0x20 || bytes[p + 31] != 0x07 || bytes[p + 32] != 0x45) {
            continue;
        }

        int start = p;
        const int back = std::max(info.payloadOffset, p - 40);
        for (int pos = p - 1; pos >= back; pos--) {
            if (pos + 2 < p && bytes[pos] == 0x8D
                    && bytes[pos + 1] == 0x02 && bytes[pos + 2] == 0x44) {
                start = pos;
                break;
            }
        }
        const int entry = cpuAddressForProgramOffset(info, start);
        if (entry >= 0) wrappers.push_back({static_cast<uint16_t>(entry)});
    }

    std::vector<uint16_t> seenWrappers;
    for (const ParamWrapper& wrapper : wrappers) {
        if (std::find(seenWrappers.begin(), seenWrappers.end(), wrapper.entry)
                != seenWrappers.end()) {
            continue;
        }
        seenWrappers.push_back(wrapper.entry);
        const uint8_t lo = static_cast<uint8_t>(wrapper.entry & 0xFF);
        const uint8_t hi = static_cast<uint8_t>((wrapper.entry >> 8) & 0xFF);
        for (int i = info.payloadOffset; i + 2 < end; i++) {
            if (bytes[i] != 0x20 || bytes[i + 1] != lo || bytes[i + 2] != hi) continue;
            const int call = cpuAddressForProgramOffset(info, i);
            if (call < 0 || call == wrapper.entry) continue;
            addGenericHostTrack(tracks, keys, file, bytes, static_cast<uint16_t>(call),
                                "callsite");
        }
    }
}

bool configureGenericBbkMusicLocked(const std::vector<uint8_t>& image,
                                    const Fat12Layout& layout,
                                    const std::vector<FatFile>& files) {
    g_bbk_img_music.genericCandidates.clear();
    g_bbk_img_music.genericTracks.clear();
    g_bbk_img_music.genericDriverBytes.clear();
    std::vector<std::string> keys;
    for (const FatFile& file : files) {
        std::vector<uint8_t> bytes;
        if (!readFatFile(image, layout, file, bytes)) continue;
        if (g_bbk_img_music.genericDriverBytes.empty()
                && isGenericDriverInstaller(file, bytes)) {
            g_bbk_img_music.genericDriverBytes = bytes;
            continue;
        }
    }
    if (g_bbk_img_music.genericDriverBytes.empty()) {
        setErrorLocked("BBK IMG generic music driver was not found.");
        return false;
    }
    for (const FatFile& file : files) {
        if (isBbkSystemUtilityName(file.name) || isGenericCmdName(file.name)) continue;
        std::vector<uint8_t> bytes;
        if (!readFatFile(image, layout, file, bytes)) continue;
        scanParamGenericTracks(file, bytes, g_bbk_img_music.genericTracks, keys);
        if (g_bbk_img_music.genericTracks.size() >= 96) break;
    }
    if (g_bbk_img_music.genericTracks.empty()) {
        setErrorLocked("BBK IMG generic music track entry was not found.");
        return false;
    }
    std::fill(g_bbk_img_music.dram.begin(), g_bbk_img_music.dram.end(), 0);
    g_bbk_img_music.loadedRanges.clear();
    g_bbk_img_music.mode = MusicMode::GenericCmd;
    g_bbk_img_music.trackCount = static_cast<int>(g_bbk_img_music.genericTracks.size());
    g_bbk_img_music.objectCount = g_bbk_img_music.trackCount;
    g_bbk_img_music.loaderName = "GENERIC-CMD";
    g_bbk_img_music.musicBasePage = 0x00;
    g_bbk_img_music.driverBasePage = 0x3E;
    g_bbk_img_music.genericInitRoutine = 0x8000;
    g_bbk_img_music.genericTickRoutine = 0x0000;
    return true;
}

bool configureDirectApuProgramsLocked(const std::vector<uint8_t>& image,
                                      const Fat12Layout& layout,
                                      const std::vector<FatFile>& files) {
    (void) image;
    (void) layout;
    g_bbk_img_music.directTracks.clear();
    std::vector<std::string> keys;
    for (const FatFile& file : files) {
        std::vector<uint8_t> bytes;
        if (!readFatFile(image, layout, file, bytes)) continue;
        scanDirectApuTracks(file, bytes, g_bbk_img_music.directTracks, keys);
        if (g_bbk_img_music.directTracks.size() >= 96) break;
    }
    if (g_bbk_img_music.directTracks.empty()) {
        setErrorLocked("BBK IMG direct APU program was not found.");
        return false;
    }
    std::fill(g_bbk_img_music.dram.begin(), g_bbk_img_music.dram.end(), 0);
    g_bbk_img_music.loadedRanges.clear();
    g_bbk_img_music.mode = MusicMode::DirectProgram;
    g_bbk_img_music.trackCount = static_cast<int>(g_bbk_img_music.directTracks.size());
    g_bbk_img_music.objectCount = g_bbk_img_music.trackCount;
    g_bbk_img_music.loaderName = "DIRECT-APU";
    g_bbk_img_music.musicBasePage = 0x00;
    g_bbk_img_music.driverBasePage = 0x3E;
    g_bbk_img_music.genericTickRoutine = 0x0000;
    return true;
}

bool loadObjectsToDramLocked(const std::vector<uint8_t>& image, const Fat12Layout& layout,
                             const std::vector<FatFile>& files,
                             const std::vector<LoaderRecord>& records) {
    std::fill(g_bbk_img_music.dram.begin(), g_bbk_img_music.dram.end(), 0);
    g_bbk_img_music.loadedRanges.clear();
    int loaded = 0;
    for (const LoaderRecord& record : records) {
        const FatFile* file = findFile(files, record.name);
        if (!file) continue;
        std::vector<uint8_t> bytes;
        if (!readFatFile(image, layout, *file, bytes)) continue;
        const int physical = (record.page & 0x1F) * 0x4000 + (record.address - 0x8000);
        if (physical < 0 || physical >= static_cast<int>(g_bbk_img_music.dram.size())) continue;
        const int copy = std::min(static_cast<int>(bytes.size()),
                                  static_cast<int>(g_bbk_img_music.dram.size()) - physical);
        if (copy <= 0) continue;
        std::copy(bytes.begin(), bytes.begin() + copy, g_bbk_img_music.dram.begin() + physical);
        g_bbk_img_music.loadedRanges.push_back({physical, record.address, copy});
        loaded++;
    }
    g_bbk_img_music.objectCount = loaded;
    return loaded > 0;
}

bool matchDramBytes(int offset, std::initializer_list<int> values) {
    if (offset < 0 || offset + static_cast<int>(values.size())
            > static_cast<int>(g_bbk_img_music.dram.size())) {
        return false;
    }
    int i = 0;
    for (int value : values) {
        if ((g_bbk_img_music.dram[offset + i] & 0xFF) != value) return false;
        i++;
    }
    return true;
}

int findBbkMusicSetupLocked() {
    const int size = static_cast<int>(g_bbk_img_music.dram.size());
    for (int pos = 0; pos + 38 <= size; pos++) {
        if ((g_bbk_img_music.dram[pos] & 0xFF) == 0xA9
                && matchDramBytes(pos + 2, {0x8D, 0x4A, 0x05, 0xA9})
                && matchDramBytes(pos + 7, {0x8D, 0xFE, 0x05, 0xA9})
                && matchDramBytes(pos + 12, {0x8D, 0xFF, 0x05, 0xA9})
                && matchDramBytes(pos + 17, {0x8D, 0x47, 0x05, 0xA9})
                && matchDramBytes(pos + 22, {0x8D, 0x46, 0x05, 0xA9})
                && matchDramBytes(pos + 27, {0x8D, 0x48, 0x05, 0xA9})
                && matchDramBytes(pos + 32, {0x85, 0xCC, 0xA9})
                && matchDramBytes(pos + 36, {0x85, 0xCD})) {
            return pos;
        }
    }
    return -1;
}

int findBbkMusicClearRoutineLocked() {
    const int size = static_cast<int>(g_bbk_img_music.dram.size());
    for (int pos = 0; pos + 13 <= size; pos++) {
        if (matchDramBytes(pos, {0xA0, 0x00, 0x8C, 0x15, 0x40, 0x8C, 0xFA, 0x05,
                                 0xA9, 0xFF, 0x99, 0x4E, 0x05})) {
            return pos;
        }
    }
    return -1;
}

int cpuAddressForPhysicalLocked(int physical) {
    for (const LoadedRange& range : g_bbk_img_music.loadedRanges) {
        if (physical >= range.physical && physical < range.physical + range.size) {
            return range.address + (physical - range.physical);
        }
    }
    return -1;
}

int readMusicCpuByteLocked(int musicBasePage, int address) {
    int physical = -1;
    if (address >= 0x8000 && address < 0xA000) {
        physical = musicBasePage * 0x2000 + (address & 0x1FFF);
    } else if (address >= 0xA000 && address < 0xC000) {
        physical = (musicBasePage + 1) * 0x2000 + (address & 0x1FFF);
    }
    if (physical < 0 || physical >= static_cast<int>(g_bbk_img_music.dram.size())) return -1;
    return g_bbk_img_music.dram[physical] & 0xFF;
}

bool isValidMusicVoiceEntryLocked(int musicBasePage, int address) {
    const int slot = readMusicCpuByteLocked(musicBasePage, address);
    const int flags = readMusicCpuByteLocked(musicBasePage, address + 1);
    const int lo = readMusicCpuByteLocked(musicBasePage, address + 2);
    const int hi = readMusicCpuByteLocked(musicBasePage, address + 3);
    const int pointer = lo | (hi << 8);
    return slot >= 0x40 && slot <= 0xA8
            && flags >= 0 && flags <= 0x03
            && pointer >= 0x8000 && pointer < 0xC000;
}

int countMusicTracksLocked(int musicBasePage, int selectorTable, int voiceTable) {
    int tracks = 0;
    for (int i = 0; i < 64; i++) {
        const int channelCount = readMusicCpuByteLocked(musicBasePage, selectorTable + i * 2);
        const int voiceIndex = readMusicCpuByteLocked(musicBasePage, selectorTable + i * 2 + 1);
        if (channelCount < 0 || voiceIndex < 0 || channelCount > 3) break;
        bool valid = true;
        for (int channel = 0; channel <= channelCount; channel++) {
            if (!isValidMusicVoiceEntryLocked(musicBasePage,
                                              voiceTable + (voiceIndex + channel) * 4)) {
                valid = false;
                break;
            }
        }
        if (!valid) break;
        tracks++;
    }
    return tracks;
}

bool configureBbkImgMusicProfileLocked() {
    const int setupPhysical = findBbkMusicSetupLocked();
    const int clearPhysical = findBbkMusicClearRoutineLocked();
    if (setupPhysical < 0 || clearPhysical < 0) {
        setErrorLocked("BBK IMG music driver signature was not found.");
        return false;
    }

    const int setupCpu = cpuAddressForPhysicalLocked(setupPhysical);
    if (setupCpu < 0x8000 || setupCpu >= 0xC000) {
        setErrorLocked("BBK IMG music driver mapping is unsupported.");
        return false;
    }

    const int setupSegment = (setupCpu - 0x8000) / 0x2000;
    const int musicBasePage = setupPhysical / 0x2000 - setupSegment;
    const int driverBasePage = clearPhysical / 0x2000;
    const int clearCpu = 0xC000 + (clearPhysical & 0x1FFF);
    if (musicBasePage < 0 || musicBasePage + 1 >= 64
            || driverBasePage < 0 || driverBasePage + 1 >= 64
            || clearCpu < 0xC089 || clearCpu + 0x27 > 0xFFFF) {
        setErrorLocked("BBK IMG music driver pages are unsupported.");
        return false;
    }

    const int voiceTable = (g_bbk_img_music.dram[setupPhysical + 6] & 0xFF)
            | ((g_bbk_img_music.dram[setupPhysical + 11] & 0xFF) << 8);
    const int selectorTable = (g_bbk_img_music.dram[setupPhysical + 31] & 0xFF)
            | ((g_bbk_img_music.dram[setupPhysical + 35] & 0xFF) << 8);
    const int trackCount = countMusicTracksLocked(musicBasePage, selectorTable, voiceTable);
    if (trackCount <= 0) {
        setErrorLocked("BBK IMG music track table is empty.");
        return false;
    }

    g_bbk_img_music.trackCount = trackCount;
    g_bbk_img_music.mode = MusicMode::BbkProfile;
    g_bbk_img_music.musicBasePage = musicBasePage;
    g_bbk_img_music.driverBasePage = driverBasePage;
    g_bbk_img_music.value054a = g_bbk_img_music.dram[setupPhysical + 1] & 0xFF;
    g_bbk_img_music.voiceTable = voiceTable;
    g_bbk_img_music.value0547 = g_bbk_img_music.dram[setupPhysical + 16] & 0xFF;
    g_bbk_img_music.value0546 = g_bbk_img_music.dram[setupPhysical + 21] & 0xFF;
    g_bbk_img_music.value0548 = g_bbk_img_music.dram[setupPhysical + 26] & 0xFF;
    g_bbk_img_music.selectorTable = selectorTable;
    g_bbk_img_music.clearRoutine = static_cast<uint16_t>(clearCpu);
    g_bbk_img_music.startRoutine = static_cast<uint16_t>(clearCpu - 0x89);
    g_bbk_img_music.tickRoutine = static_cast<uint16_t>(clearCpu + 0x27);
    return true;
}

int mappedDramOffset(uint16_t address, bool isWrite) {
    if (address >= 0x4000 && address < 0x8000) {
        return 0x78000 + (address & 0x3FFF);
    }
    if (address >= 0x8000 && address < 0xA000) {
        return (g_bbk_img_music.ff14 & 0x3F) * 0x2000 + (address & 0x1FFF);
    }
    if (address >= 0xA000 && address < 0xC000) {
        return (g_bbk_img_music.ff1c & 0x3F) * 0x2000 + (address & 0x1FFF);
    }
    if (address >= 0xC000 && address < 0xE000) {
        if (g_bbk_img_music.mapRam) {
            return (g_bbk_img_music.ff24 & 0x3F) * 0x2000 + (address & 0x1FFF);
        }
        return isWrite ? -1 : 0;
    }
    if (address >= 0xE000 && address < 0xFF00) {
        if (g_bbk_img_music.mapRam) {
            return (g_bbk_img_music.ff2c & 0x3F) * 0x2000 + (address & 0x1FFF);
        }
        return isWrite ? -1 : 0;
    }
    if (address >= 0xFF00 && !isWrite && g_bbk_img_music.mapRam) {
        return (g_bbk_img_music.ff2c & 0x3F) * 0x2000 + (address & 0x1FFF);
    }
    return -1;
}

void writeRam(uint16_t address, uint8_t value) {
    g_bbk_img_music.ram[address & 0x07FF] = value;
}

uint8_t readRam(uint16_t address) {
    return g_bbk_img_music.ram[address & 0x07FF];
}

uint8_t bbkImgMusicRead(uint16_t address, void*) {
    if (address < 0x2000) {
        return readRam(address);
    }
    if (address == 0x2002) {
        return 0x80;
    }
    if (address == 0x4015) {
        return g_bbk_img_music.apu.read4015();
    }
    if (address == 0xFF18) {
        return 0x8F;
    }
    const int physical = mappedDramOffset(address, false);
    if (physical >= 0 && physical < static_cast<int>(g_bbk_img_music.dram.size())) {
        return g_bbk_img_music.dram[physical];
    }
    return 0;
}

void applyMapperWrite(uint16_t address, uint8_t value) {
    switch (address) {
        case 0xFF01:
            g_bbk_img_music.mapRam = (value & 0x08) != 0;
            break;
        case 0xFF04:
            g_bbk_img_music.ff14 = (value & 0x20) ? (((value << 1) & 0x7F) | 0x40)
                                           : ((value << 1) & 0x7F);
            g_bbk_img_music.ff1c = ((value << 1) & 0x3F) | 1;
            break;
        case 0xFF14:
            g_bbk_img_music.ff14 = (value & 0x3F) | 0x40;
            break;
        case 0xFF1C:
            g_bbk_img_music.ff1c = value & 0x3F;
            break;
        case 0xFF24:
            g_bbk_img_music.ff24 = value & 0x3F;
            break;
        case 0xFF2C:
            g_bbk_img_music.ff2c = value & 0x3F;
            break;
        default:
            break;
    }
}

void bbkImgMusicWrite(uint16_t address, uint8_t value, void*) {
    if (address < 0x2000) {
        writeRam(address, value);
        return;
    }
    if (address >= 0x4000 && address <= 0x4017) {
        g_bbk_img_music.apuWriteCount++;
        g_bbk_img_music.apu.write(address, value);
        return;
    }
    if (address >= 0xFF00) {
        applyMapperWrite(address, value);
    }
    const int physical = mappedDramOffset(address, true);
    if (physical >= 0 && physical < static_cast<int>(g_bbk_img_music.dram.size())) {
        g_bbk_img_music.dram[physical] = value;
    }
}

void resetCpuForRoutine(uint16_t address, uint8_t a, uint8_t x, uint8_t y) {
    g_bbk_img_music.cpu.a = a;
    g_bbk_img_music.cpu.x = x;
    g_bbk_img_music.cpu.y = y;
    g_bbk_img_music.cpu.p = 0x24;
    g_bbk_img_music.cpu.sp = 0xFD;
    g_bbk_img_music.cpu.pc = address;
    g_bbk_img_music.cpu.pendingTiming = 0;
    g_bbk_img_music.cpu.timingForLastOperation = 0;
    g_bbk_img_music.cpu.irqPending = false;
    g_bbk_img_music.cpu.nmiPending = false;
    const uint16_t ret = kRoutineReturnAddress - 1;
    writeRam(0x01FE, ret & 0xFF);
    writeRam(0x01FF, (ret >> 8) & 0xFF);
}

bool returnFromJsrLocked() {
    const uint8_t sp = g_bbk_img_music.cpu.sp;
    const uint8_t lo = readRam(static_cast<uint16_t>(0x0100 + ((sp + 1) & 0xFF)));
    const uint8_t hi = readRam(static_cast<uint16_t>(0x0100 + ((sp + 2) & 0xFF)));
    const uint16_t returnAddress = static_cast<uint16_t>(lo | (hi << 8));
    g_bbk_img_music.cpu.sp = static_cast<uint8_t>(sp + 2);
    g_bbk_img_music.cpu.pc = static_cast<uint16_t>(returnAddress + 1);
    return true;
}

bool genericCopyFromParamsLocked(uint8_t param) {
    const uint16_t source = static_cast<uint16_t>(
            readRam(static_cast<uint16_t>(param + 1))
                    | (readRam(static_cast<uint16_t>(param + 2)) << 8));
    const uint16_t target = static_cast<uint16_t>(
            readRam(static_cast<uint16_t>(param + 4))
                    | (readRam(static_cast<uint16_t>(param + 5)) << 8));
    const int length = readRam(static_cast<uint16_t>(param + 6))
            | (readRam(static_cast<uint16_t>(param + 7)) << 8);
    if (length <= 0 || length > 0x4000) {
        setErrorLocked("BBK generic CMD copy request is invalid.");
        return false;
    }
    for (int i = 0; i < length; i++) {
        const uint8_t value = bbkImgMusicRead(static_cast<uint16_t>(source + i), nullptr);
        bbkImgMusicWrite(static_cast<uint16_t>(target + i), value, nullptr);
    }
    return true;
}

bool handleGenericSystemCallLocked() {
    constexpr uint16_t kOldVectorStub = 0x5010;
    switch (g_bbk_img_music.cpu.a) {
        case 0x0C:
            if (!genericCopyFromParamsLocked(g_bbk_img_music.cpu.x)) return false;
            break;
        case 0x17:
            // The BBK hook installer patches a JSR target for the previous timer vector.
            // A tiny RTS stub keeps the standalone Tools engine independent from the OS.
            bbkImgMusicWrite(kOldVectorStub, 0x60, nullptr);
            g_bbk_img_music.cpu.x = static_cast<uint8_t>((kOldVectorStub >> 8) & 0xFF);
            g_bbk_img_music.cpu.y = static_cast<uint8_t>(kOldVectorStub & 0xFF);
            break;
        case 0x16: {
            const uint16_t hook = static_cast<uint16_t>(
                    (g_bbk_img_music.cpu.x << 8) | g_bbk_img_music.cpu.y);
            g_bbk_img_music.genericTickRoutine = hook;
            break;
        }
        case 0x02:
            g_bbk_img_music.cpu.a = static_cast<uint8_t>(g_bbk_img_music.ff14 & 0xFF);
            break;
        case 0x01:
            g_bbk_img_music.ff14 = g_bbk_img_music.cpu.x & 0x3F;
            g_bbk_img_music.ff1c = (g_bbk_img_music.ff14 + 1) & 0x3F;
            break;
        default:
            break;
    }
    return returnFromJsrLocked();
}

bool runRoutineLocked(uint16_t address, uint8_t a = 0, uint8_t x = 0, uint8_t y = 0) {
    resetCpuForRoutine(address, a, x, y);
    int cycles = 0;
    while (cycles < kMaxRoutineCycles) {
        if (g_bbk_img_music.mode == MusicMode::GenericCmd
                && g_bbk_img_music.cpu.pc == 0x580C) {
            return true;
        }
        if (g_bbk_img_music.mode == MusicMode::DirectProgram
                && (g_bbk_img_music.cpu.pc == 0x5800
                    || g_bbk_img_music.cpu.pc == 0x5803
                    || g_bbk_img_music.cpu.pc == 0x5809
                    || g_bbk_img_music.cpu.pc == 0x580C
                    || g_bbk_img_music.cpu.pc == 0x5818
                    || g_bbk_img_music.cpu.pc == 0x581B
                    || g_bbk_img_music.cpu.pc == 0x5820
                    || g_bbk_img_music.cpu.pc == 0x5830
                    || g_bbk_img_music.cpu.pc == 0x5845)) {
            returnFromJsrLocked();
            continue;
        }
        if (g_bbk_img_music.mode == MusicMode::GenericCmd
                && g_bbk_img_music.cpu.pc == 0x5800) {
            if (!handleGenericSystemCallLocked()) return false;
            continue;
        }
        MCS6502ExecResult result = MCS6502ExecNext(&g_bbk_img_music.cpu);
        if (result == MCS6502ExecResultInvalidOperation) {
            char message[128];
            std::snprintf(message, sizeof(message),
                          "BBK IMG CPU hit unsupported opcode near $%04X.", g_bbk_img_music.cpu.pc);
            setErrorLocked(message);
            return false;
        }
        cycles += static_cast<int>(g_bbk_img_music.cpu.timingForLastOperation);
        if (g_bbk_img_music.cpu.pc == kRoutineReturnAddress) {
            return true;
        }
    }
    char message[128];
    std::snprintf(message, sizeof(message),
                  "BBK IMG routine timed out at $%04X.", g_bbk_img_music.cpu.pc);
    setErrorLocked(message);
    return false;
}

void clearWaveformLocked() {
    std::fill(g_bbk_img_music.waveform.begin(), g_bbk_img_music.waveform.end(), 0);
    g_bbk_img_music.waveformWrite = 0;
    g_bbk_img_music.waveformFilled = false;
}

void pushWaveformLocked(const int16_t* channels) {
    const int base = g_bbk_img_music.waveformWrite * kWaveformChannels;
    for (int channel = 0; channel < kWaveformChannels; channel++) {
        g_bbk_img_music.waveform[base + channel] = channels[channel];
    }
    g_bbk_img_music.waveformWrite++;
    if (g_bbk_img_music.waveformWrite >= kWaveformFrames) {
        g_bbk_img_music.waveformWrite = 0;
        g_bbk_img_music.waveformFilled = true;
    }
}

void setupBbkImgMusicMemoryLocked() {
    std::fill(g_bbk_img_music.ram.begin(), g_bbk_img_music.ram.end(), 0);
    g_bbk_img_music.ff14 = g_bbk_img_music.musicBasePage;
    g_bbk_img_music.ff1c = g_bbk_img_music.musicBasePage + 1;
    g_bbk_img_music.ff24 = g_bbk_img_music.driverBasePage;
    g_bbk_img_music.ff2c = g_bbk_img_music.driverBasePage + 1;
    g_bbk_img_music.mapRam = true;
    g_bbk_img_music.apuWriteCount = 0;

    writeRam(0x054A, static_cast<uint8_t>(g_bbk_img_music.value054a));
    writeRam(0x05FE, static_cast<uint8_t>(g_bbk_img_music.voiceTable & 0xFF));
    writeRam(0x05FF, static_cast<uint8_t>((g_bbk_img_music.voiceTable >> 8) & 0xFF));
    writeRam(0x0547, static_cast<uint8_t>(g_bbk_img_music.value0547));
    writeRam(0x0546, static_cast<uint8_t>(g_bbk_img_music.value0546));
    writeRam(0x0548, static_cast<uint8_t>(g_bbk_img_music.value0548));
    writeRam(0x00CC, static_cast<uint8_t>(g_bbk_img_music.selectorTable & 0xFF));
    writeRam(0x00CD, static_cast<uint8_t>((g_bbk_img_music.selectorTable >> 8) & 0xFF));
}

void setupGenericCmdMemoryLocked() {
    std::fill(g_bbk_img_music.dram.begin(), g_bbk_img_music.dram.end(), 0);
    std::fill(g_bbk_img_music.ram.begin(), g_bbk_img_music.ram.end(), 0);
    g_bbk_img_music.ff14 = 0x00;
    g_bbk_img_music.ff1c = 0x01;
    g_bbk_img_music.ff24 = 0x3E;
    g_bbk_img_music.ff2c = 0x3F;
    g_bbk_img_music.mapRam = true;
    g_bbk_img_music.genericTickRoutine = 0x0000;
    g_bbk_img_music.apuWriteCount = 0;
    bbkImgMusicWrite(0x5010, 0x60, nullptr);
}

void setupDirectProgramMemoryLocked() {
    std::fill(g_bbk_img_music.dram.begin(), g_bbk_img_music.dram.end(), 0);
    std::fill(g_bbk_img_music.ram.begin(), g_bbk_img_music.ram.end(), 0);
    g_bbk_img_music.ff14 = 0x00;
    g_bbk_img_music.ff1c = 0x01;
    g_bbk_img_music.ff24 = 0x3E;
    g_bbk_img_music.ff2c = 0x3F;
    g_bbk_img_music.mapRam = true;
    g_bbk_img_music.genericTickRoutine = 0x0000;
    g_bbk_img_music.apuWriteCount = 0;
    bbkImgMusicWrite(0x5010, 0x60, nullptr);
}

bool loadProgramToMemoryLocked(const std::vector<uint8_t>& bytes, const char* label) {
    ProgramImageInfo info;
    if (!programImageInfo(bytes, info)) {
        setErrorLocked(std::string("BBK generic program payload is invalid: ") + label);
        return false;
    }
    for (int i = 0; i < info.accessibleSize; i++) {
        bbkImgMusicWrite(static_cast<uint16_t>(info.loadAddress + i),
                         bytes[info.payloadOffset + i], nullptr);
    }
    g_bbk_img_music.genericInitRoutine = info.loadAddress;
    return true;
}

bool prepareGenericCmdTrackLocked(const GenericHostTrack& candidate) {
    setupGenericCmdMemoryLocked();
    g_bbk_img_music.apu.reset();
    clearWaveformLocked();
    if (!loadProgramToMemoryLocked(g_bbk_img_music.genericDriverBytes, "driver")) {
        return false;
    }
    MCS6502Init(&g_bbk_img_music.cpu, bbkImgMusicRead, bbkImgMusicWrite, &g_bbk_img_music);
    if (!runRoutineLocked(g_bbk_img_music.genericInitRoutine)) {
        g_bbk_img_music.playing = false;
        return false;
    }
    if (g_bbk_img_music.genericTickRoutine == 0
            && bbkImgMusicRead(0x44C1, nullptr) == 0x20) {
        g_bbk_img_music.genericTickRoutine = 0x44C1;
    }
    if (g_bbk_img_music.genericTickRoutine == 0) {
        setErrorLocked("BBK generic CMD did not install an APU tick routine.");
        g_bbk_img_music.playing = false;
        return false;
    }
    if (!loadProgramToMemoryLocked(candidate.hostBytes, candidate.hostName.c_str())) {
        g_bbk_img_music.playing = false;
        return false;
    }
    bbkImgMusicWrite(0x4CFF, 0xFF, nullptr);
    g_bbk_img_music.apuWriteCount = 0;
    if (!runRoutineLocked(candidate.entry)) {
        g_bbk_img_music.playing = false;
        return false;
    }
    return true;
}

bool validateCurrentMusicAudibleLocked(const char* label, uint16_t tickRoutine, int writesBefore) {
    int totalPeak = 0;
    int activeWindows = 0;
    int windowPeak = 0;
    long long windowEnergy = 0;
    int windowSamples = 0;
    auto finishWindow = [&]() {
        if (windowSamples <= 0) return;
        const int average = static_cast<int>(windowEnergy / windowSamples);
        if (windowPeak >= 128 && average >= 8) {
            activeWindows++;
        }
        windowPeak = 0;
        windowEnergy = 0;
        windowSamples = 0;
    };

    for (int tick = 0; tick < kAudibleProbeTicks; tick++) {
        if (!runRoutineLocked(tickRoutine)) {
            g_bbk_img_music.playing = false;
            return false;
        }
        for (int i = 0; i < kSamplesPerTick; i++) {
            int16_t channels[kWaveformChannels] = {};
            const int sample = g_bbk_img_music.apu.renderOne(channels);
            int magnitude = std::abs(sample);
            for (int channel = 0; channel < kWaveformChannels; channel++) {
                magnitude = std::max(magnitude, std::abs(static_cast<int>(channels[channel])));
            }
            totalPeak = std::max(totalPeak, magnitude);
            windowPeak = std::max(windowPeak, magnitude);
            windowEnergy += magnitude;
            windowSamples++;
            if (windowSamples >= kAudibleWindowSamples) finishWindow();
        }
    }
    finishWindow();

    const int writesAfter = g_bbk_img_music.apuWriteCount - writesBefore;
    if (writesAfter <= 1 || activeWindows < 3 || totalPeak < 128) {
        char message[224];
        std::snprintf(message, sizeof(message),
                      "%s has no sustained BBK APU music activity.",
                      label ? label : "BBK IMG track");
        setErrorLocked(message);
        g_bbk_img_music.playing = false;
        return false;
    }
    return true;
}

bool validateCurrentApuSustainLocked(const char* label, int writesBefore) {
    int totalPeak = 0;
    int activeWindows = 0;
    int windowPeak = 0;
    long long windowEnergy = 0;
    int windowSamples = 0;
    auto finishWindow = [&]() {
        if (windowSamples <= 0) return;
        const int average = static_cast<int>(windowEnergy / windowSamples);
        if (windowPeak >= 128 && average >= 8) {
            activeWindows++;
        }
        windowPeak = 0;
        windowEnergy = 0;
        windowSamples = 0;
    };
    const int totalSamples = kSampleRate * 2;
    for (int i = 0; i < totalSamples; i++) {
        int16_t channels[kWaveformChannels] = {};
        const int sample = g_bbk_img_music.apu.renderOne(channels);
        int magnitude = std::abs(sample);
        for (int channel = 0; channel < kWaveformChannels; channel++) {
            magnitude = std::max(magnitude, std::abs(static_cast<int>(channels[channel])));
        }
        totalPeak = std::max(totalPeak, magnitude);
        windowPeak = std::max(windowPeak, magnitude);
        windowEnergy += magnitude;
        windowSamples++;
        if (windowSamples >= kAudibleWindowSamples) finishWindow();
    }
    finishWindow();

    const int writesAfter = g_bbk_img_music.apuWriteCount - writesBefore;
    if (writesAfter <= 0 || activeWindows < 2 || totalPeak < 128) {
        char message[224];
        std::snprintf(message, sizeof(message),
                      "%s has no sustained direct APU activity.",
                      label ? label : "BBK direct APU track");
        setErrorLocked(message);
        g_bbk_img_music.playing = false;
        return false;
    }
    return true;
}

bool prepareDirectProgramTrackLocked(const DirectProgramTrack& candidate) {
    setupDirectProgramMemoryLocked();
    g_bbk_img_music.apu.reset();
    clearWaveformLocked();
    if (!loadProgramToMemoryLocked(candidate.hostBytes, candidate.hostName.c_str())) {
        g_bbk_img_music.playing = false;
        return false;
    }
    MCS6502Init(&g_bbk_img_music.cpu, bbkImgMusicRead, bbkImgMusicWrite, &g_bbk_img_music);
    if (!runRoutineLocked(candidate.entry)) {
        g_bbk_img_music.playing = false;
        return false;
    }
    return true;
}

bool startDirectProgramLocked(int track) {
    if (track < 1 || track > static_cast<int>(g_bbk_img_music.directTracks.size())) {
        setErrorLocked("BBK direct APU track index is out of range.");
        return false;
    }
    const DirectProgramTrack& candidate = g_bbk_img_music.directTracks[track - 1];
    if (!prepareDirectProgramTrackLocked(candidate)) {
        return false;
    }
    if (!validateCurrentApuSustainLocked(candidate.name.c_str(), 0)) {
        return false;
    }
    if (!prepareDirectProgramTrackLocked(candidate)) {
        return false;
    }
    g_bbk_img_music.tickRoutine = 0x0000;
    g_bbk_img_music.currentTrack = track;
    g_bbk_img_music.samplesUntilTick = 0;
    g_bbk_img_music.playing = true;
    char message[192];
    std::snprintf(message, sizeof(message),
                  "BBK direct APU playing %s (%d/%d).",
                  candidate.name.c_str(), track,
                  static_cast<int>(g_bbk_img_music.directTracks.size()));
    setErrorLocked(message);
    return true;
}

bool startGenericCmdLocked(int track) {
    if (track < 1 || track > static_cast<int>(g_bbk_img_music.genericTracks.size())) {
        setErrorLocked("BBK generic CMD track index is out of range.");
        return false;
    }
    const GenericHostTrack& candidate = g_bbk_img_music.genericTracks[track - 1];
    if (!prepareGenericCmdTrackLocked(candidate)) {
        return false;
    }
    const int writesBefore = g_bbk_img_music.apuWriteCount;
    if (!validateCurrentMusicAudibleLocked(candidate.name.c_str(),
                                          g_bbk_img_music.genericTickRoutine,
                                          writesBefore)) {
        return false;
    }
    if (!prepareGenericCmdTrackLocked(candidate)) {
        return false;
    }
    g_bbk_img_music.tickRoutine = g_bbk_img_music.genericTickRoutine;
    g_bbk_img_music.currentTrack = track;
    g_bbk_img_music.samplesUntilTick = 0;
    g_bbk_img_music.playing = true;
    char message[192];
    std::snprintf(message, sizeof(message),
                  "BBK generic CMD playing %s (%d/%d), tick=$%04X.",
                  candidate.name.c_str(), track,
                  static_cast<int>(g_bbk_img_music.genericTracks.size()),
                  g_bbk_img_music.genericTickRoutine);
    setErrorLocked(message);
    return true;
}

bool prepareBbkProfileTrackLocked(int track) {
    setupBbkImgMusicMemoryLocked();
    g_bbk_img_music.apu.reset();
    clearWaveformLocked();
    MCS6502Init(&g_bbk_img_music.cpu, bbkImgMusicRead, bbkImgMusicWrite, &g_bbk_img_music);
    if (!runRoutineLocked(g_bbk_img_music.clearRoutine)) {
        g_bbk_img_music.playing = false;
        return false;
    }
    if (!runRoutineLocked(g_bbk_img_music.startRoutine, static_cast<uint8_t>(track - 1))) {
        g_bbk_img_music.playing = false;
        return false;
    }
    return true;
}

}  // namespace

extern "C" int bbk_bbk_img_music_sample_rate(void) {
    return kSampleRate;
}

extern "C" int bbk_bbk_img_music_load_path(const char* path) {
    if (!path || !path[0]) {
        std::lock_guard<std::mutex> lock(g_bbk_img_music.mutex);
        g_bbk_img_music.loaded = false;
        g_bbk_img_music.playing = false;
        setErrorLocked("BBK IMG image path is empty.");
        return 0;
    }

    std::ifstream in(path, std::ios::binary);
    if (!in) {
        std::lock_guard<std::mutex> lock(g_bbk_img_music.mutex);
        g_bbk_img_music.loaded = false;
        g_bbk_img_music.playing = false;
        setErrorLocked("Cannot open BBK IMG image.");
        return 0;
    }
    std::vector<uint8_t> image((std::istreambuf_iterator<char>(in)),
                               std::istreambuf_iterator<char>());
    Fat12Layout layout;
    if (!parseFat12(image, layout)) {
        std::lock_guard<std::mutex> lock(g_bbk_img_music.mutex);
        g_bbk_img_music.loaded = false;
        g_bbk_img_music.playing = false;
        setErrorLocked("BBK IMG FAT12 layout is invalid.");
        return 0;
    }
    std::vector<FatFile> files = listRootFiles(image, layout);
    std::vector<const FatFile*> loaderFiles = findLoaderFiles(files);
    std::vector<LoaderCandidate> candidates;
    for (const FatFile* loaderFile : loaderFiles) {
        std::vector<uint8_t> bytes;
        if (!readFatFile(image, layout, *loaderFile, bytes)) continue;
        std::vector<LoaderRecord> records = parseLoaderRecords(bytes);
        if (!records.empty()) {
            candidates.push_back({loaderFile->name, records});
        }
    }

    std::lock_guard<std::mutex> lock(g_bbk_img_music.mutex);
    g_bbk_img_music.path = path;
    g_bbk_img_music.loaded = false;
    g_bbk_img_music.playing = false;
    g_bbk_img_music.mode = MusicMode::None;
    g_bbk_img_music.trackCount = 0;
    g_bbk_img_music.loaderName.clear();
    g_bbk_img_music.genericCandidates.clear();
    g_bbk_img_music.genericDriverBytes.clear();
    g_bbk_img_music.genericTracks.clear();
    g_bbk_img_music.directTracks.clear();
    bool configured = false;
    for (const LoaderCandidate& candidate : candidates) {
        if (!loadObjectsToDramLocked(image, layout, files, candidate.records)) {
            continue;
        }
        if (configureBbkImgMusicProfileLocked()) {
            g_bbk_img_music.loaderName = candidate.name;
            configured = true;
            break;
        }
    }
    if (!configured) {
        configured = configureDirectApuProgramsLocked(image, layout, files);
    }
    if (!configured) {
        configured = configureGenericBbkMusicLocked(image, layout, files);
    }
    if (!configured) return 0;
    if (g_bbk_img_music.mode == MusicMode::BbkProfile) {
        setupBbkImgMusicMemoryLocked();
    }
    MCS6502Init(&g_bbk_img_music.cpu, bbkImgMusicRead, bbkImgMusicWrite, &g_bbk_img_music);
    g_bbk_img_music.apu.reset();
    clearWaveformLocked();
    g_bbk_img_music.loaded = true;
    char message[160];
    if (g_bbk_img_music.mode == MusicMode::GenericCmd) {
        std::snprintf(message, sizeof(message),
                      "BBK IMG image loaded: generic CMD candidates=%d, dedicated Tools engine ready.",
                      g_bbk_img_music.trackCount);
    } else if (g_bbk_img_music.mode == MusicMode::DirectProgram) {
        std::snprintf(message, sizeof(message),
                      "BBK IMG image loaded: direct APU candidates=%d, dedicated Tools engine ready.",
                      g_bbk_img_music.trackCount);
    } else {
        std::snprintf(message, sizeof(message),
                      "BBK IMG image loaded: loader=%s, objects=%d, tracks=%d, dedicated Tools engine ready.",
                      g_bbk_img_music.loaderName.c_str(),
                      g_bbk_img_music.objectCount, g_bbk_img_music.trackCount);
    }
    setErrorLocked(message);
    return 1;
}

extern "C" int bbk_bbk_img_music_start(int track) {
    std::lock_guard<std::mutex> lock(g_bbk_img_music.mutex);
    if (!g_bbk_img_music.loaded) {
        setErrorLocked("No BBK IMG image is loaded.");
        return 0;
    }
    if (track < 1 || track > g_bbk_img_music.trackCount) {
        setErrorLocked("BBK IMG track index is out of range.");
        return 0;
    }
    if (g_bbk_img_music.mode == MusicMode::GenericCmd) {
        return startGenericCmdLocked(track) ? 1 : 0;
    }
    if (g_bbk_img_music.mode == MusicMode::DirectProgram) {
        return startDirectProgramLocked(track) ? 1 : 0;
    }
    if (g_bbk_img_music.mode != MusicMode::BbkProfile) {
        setErrorLocked("BBK IMG music engine mode is not ready.");
        return 0;
    }

    if (!prepareBbkProfileTrackLocked(track)) return 0;
    const int writesBefore = g_bbk_img_music.apuWriteCount;
    if (!validateCurrentMusicAudibleLocked("BBK IMG track",
                                           g_bbk_img_music.tickRoutine,
                                           writesBefore)) {
        return 0;
    }
    if (!prepareBbkProfileTrackLocked(track)) return 0;
    g_bbk_img_music.currentTrack = track;
    g_bbk_img_music.samplesUntilTick = 0;
    g_bbk_img_music.playing = true;
    char message[160];
    std::snprintf(message, sizeof(message),
                  "BBK IMG playing track %d/%d at %d Hz, tick=%d samples.",
                  track, g_bbk_img_music.trackCount, kSampleRate, kSamplesPerTick);
    setErrorLocked(message);
    return 1;
}

extern "C" int bbk_bbk_img_music_track_count(void) {
    std::lock_guard<std::mutex> lock(g_bbk_img_music.mutex);
    return g_bbk_img_music.loaded ? g_bbk_img_music.trackCount : 0;
}

extern "C" const char* bbk_bbk_img_music_track_label(int track) {
    static thread_local std::string label;
    std::lock_guard<std::mutex> lock(g_bbk_img_music.mutex);
    label.clear();
    if (!g_bbk_img_music.loaded || track < 1 || track > g_bbk_img_music.trackCount) {
        return label.c_str();
    }
    if (g_bbk_img_music.mode == MusicMode::GenericCmd
            && track <= static_cast<int>(g_bbk_img_music.genericTracks.size())) {
        label = g_bbk_img_music.genericTracks[track - 1].name;
    } else if (g_bbk_img_music.mode == MusicMode::DirectProgram
            && track <= static_cast<int>(g_bbk_img_music.directTracks.size())) {
        label = g_bbk_img_music.directTracks[track - 1].name;
    } else {
        char fallback[32];
        std::snprintf(fallback, sizeof(fallback), "track %02d", track);
        label = fallback;
    }
    return label.c_str();
}

extern "C" void bbk_bbk_img_music_stop(void) {
    std::lock_guard<std::mutex> lock(g_bbk_img_music.mutex);
    g_bbk_img_music.playing = false;
}

extern "C" void bbk_bbk_img_music_release(void) {
    std::lock_guard<std::mutex> lock(g_bbk_img_music.mutex);
    g_bbk_img_music.playing = false;
    g_bbk_img_music.loaded = false;
    g_bbk_img_music.mode = MusicMode::None;
    g_bbk_img_music.path.clear();
    std::fill(g_bbk_img_music.dram.begin(), g_bbk_img_music.dram.end(), 0);
    std::fill(g_bbk_img_music.ram.begin(), g_bbk_img_music.ram.end(), 0);
    g_bbk_img_music.apu.reset();
    g_bbk_img_music.objectCount = 0;
    g_bbk_img_music.trackCount = 0;
    g_bbk_img_music.loadedRanges.clear();
    g_bbk_img_music.genericCandidates.clear();
    g_bbk_img_music.genericDriverBytes.clear();
    g_bbk_img_music.genericTracks.clear();
    g_bbk_img_music.directTracks.clear();
    g_bbk_img_music.loaderName.clear();
    g_bbk_img_music.apuWriteCount = 0;
    clearWaveformLocked();
    setErrorLocked("BBK IMG music engine released.");
}

extern "C" int bbk_bbk_img_music_read_audio(short* out, int max_samples) {
    if (!out || max_samples <= 0) return 0;
    std::lock_guard<std::mutex> lock(g_bbk_img_music.mutex);
    if (!g_bbk_img_music.loaded || !g_bbk_img_music.playing) return 0;

    int produced = 0;
    while (produced < max_samples && g_bbk_img_music.playing) {
        if (g_bbk_img_music.mode == MusicMode::DirectProgram
                && g_bbk_img_music.tickRoutine == 0) {
            g_bbk_img_music.samplesUntilTick = max_samples - produced;
        } else if (g_bbk_img_music.samplesUntilTick <= 0) {
            if (!runRoutineLocked(g_bbk_img_music.tickRoutine)) {
                g_bbk_img_music.playing = false;
                break;
            }
            g_bbk_img_music.samplesUntilTick += kSamplesPerTick;
        }
        const int count = std::min(max_samples - produced, g_bbk_img_music.samplesUntilTick);
        for (int i = 0; i < count; i++) {
            int16_t channels[kWaveformChannels] = {};
            out[produced + i] = g_bbk_img_music.apu.renderOne(
                    channels, g_bbk_img_music.mutedChannels);
            pushWaveformLocked(channels);
        }
        produced += count;
        g_bbk_img_music.samplesUntilTick -= count;
    }
    return produced;
}

extern "C" int bbk_bbk_img_music_read_waveform(short* out, int max_frames) {
    if (!out || max_frames <= 0) return 0;
    std::lock_guard<std::mutex> lock(g_bbk_img_music.mutex);
    const int available = g_bbk_img_music.waveformFilled
            ? kWaveformFrames
            : g_bbk_img_music.waveformWrite;
    const int frames = std::min(max_frames, available);
    if (frames <= 0) return 0;
    int start = g_bbk_img_music.waveformWrite - frames;
    if (start < 0) start += kWaveformFrames;
    for (int frame = 0; frame < frames; frame++) {
        const int sourceFrame = (start + frame) % kWaveformFrames;
        const int source = sourceFrame * kWaveformChannels;
        const int target = frame * kWaveformChannels;
        for (int channel = 0; channel < kWaveformChannels; channel++) {
            out[target + channel] = g_bbk_img_music.waveform[source + channel];
        }
    }
    return frames;
}

extern "C" int bbk_bbk_img_music_read_pulse_timers(int* out, int max_count) {
    if (!out || max_count <= 0) return 0;
    std::lock_guard<std::mutex> lock(g_bbk_img_music.mutex);
    const int count = std::min(max_count, 2);
    for (int i = 0; i < count; i++) {
        out[i] = g_bbk_img_music.apu.pulseTimerForTelemetry(i);
    }
    return count;
}

extern "C" int bbk_bbk_img_music_read_apu_telemetry(int* out, int max_count) {
    if (!out || max_count <= 0) return 0;
    std::lock_guard<std::mutex> lock(g_bbk_img_music.mutex);
    const int count = std::min(max_count, kWaveformChannels);
    for (int i = 0; i < count; i++) {
        if (i < 2) {
            out[i] = g_bbk_img_music.apu.pulseTimerForTelemetry(i);
        } else if (i == 2) {
            out[i] = g_bbk_img_music.apu.triangleTimerForTelemetry();
        } else {
            out[i] = g_bbk_img_music.apu.noiseInfoForTelemetry();
        }
    }
    return count;
}

extern "C" void bbk_bbk_img_music_set_muted_channels(int mask) {
    std::lock_guard<std::mutex> lock(g_bbk_img_music.mutex);
    g_bbk_img_music.mutedChannels = mask & 0x0F;
}

extern "C" const char* bbk_bbk_img_music_last_error(void) {
    static thread_local std::string lastError;
    std::lock_guard<std::mutex> lock(g_bbk_img_music.mutex);
    lastError = g_bbk_img_music.lastError;
    return lastError.c_str();
}
