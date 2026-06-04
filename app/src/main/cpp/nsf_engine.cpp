#include <algorithm>
#include <array>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <fstream>
#include <iterator>
#include <mutex>
#include <string>
#include <vector>

extern "C" {
#include "ergo_core/MCS6502/MCS6502.h"
}

namespace {

constexpr double kCpuClock = 1789772.7272727273;
constexpr int kNsfSampleRate = 48000;
constexpr size_t kNsfHeaderSize = 128;
constexpr uint16_t kRoutineReturnAddress = 0x5000;
constexpr int kMaxRoutineCycles = 400000;
constexpr int kWaveformChannels = 4;
constexpr int kWaveformFrames = 4096;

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

int16_t softLimitSample(int sample) {
    const double limited = std::tanh(sample / 32768.0) * 30000.0;
    return static_cast<int16_t>(std::clamp(static_cast<int>(std::lround(limited)),
                                           -32768, 32767));
}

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
        phase += freq / kNsfSampleRate;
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
        phase += freq / kNsfSampleRate;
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
        timer += kCpuClock / (period * static_cast<double>(kNsfSampleRate));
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
    int quarterCounter = kNsfSampleRate / 240;
    int halfCounter = kNsfSampleRate / 120;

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
            quarterCounter += kNsfSampleRate / 240;
            pulse[0].clockEnvelope();
            pulse[1].clockEnvelope();
            triangle.clockLinear();
            noise.clockEnvelope();
        }
        if (--halfCounter <= 0) {
            halfCounter += kNsfSampleRate / 120;
            pulse[0].clockLength((status & 0x01) != 0);
            pulse[1].clockLength((status & 0x02) != 0);
            triangle.clockLength((status & 0x04) != 0);
            noise.clockLength((status & 0x08) != 0);
        }

        const int p1 = pulse[0].output((status & 0x01) != 0) * 700;
        const int p2 = pulse[1].output((status & 0x02) != 0) * 700;
        const int tri = triangle.output((status & 0x04) != 0) * 840;
        const int noi = noise.output((status & 0x08) != 0) * 480;
        const int dmcSample = dmc.output((status & 0x10) != 0) * 300;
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
        return softLimitSample(sample);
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

struct NsfState {
    std::mutex mutex;
    std::vector<uint8_t> raw;
    std::vector<uint8_t> program;
    std::array<uint8_t, 65536> memory = {};
    std::array<uint8_t, 8> banks = {};
    MCS6502ExecutionContext cpu = {};
    Apu2A03 apu;
    std::string path;
    std::string title;
    int songs = 0;
    int startSong = 1;
    int currentTrack = 1;
    int loadAddress = 0;
    int initAddress = 0;
    int playAddress = 0;
    int speedUs = 16639;
    int samplesPerPlay = 798;
    int samplesUntilPlay = 0;
    uint8_t region = 0;
    uint8_t expansion = 0;
    bool usesBanks = false;
    int nesRipMapper = 0;
    int nesRipPrgBanks = 0;
    int nesRipPrgDataOffset = 0;
    int nesRipPrgBank16 = 0;
    int nesRipPrgBank32 = 0;
    uint8_t nesRipMapper1Shift = 0x10;
    uint8_t nesRipMapper1Control = 0x0C;
    uint8_t nesRipMapper1Prg = 0;
    uint8_t nesRipMapper4BankSelect = 0;
    std::array<uint8_t, 8> nesRipMapper4Regs = {};
    bool loaded = false;
    bool playing = false;
    std::string lastError = "NSF engine idle.";
    std::array<int16_t, kWaveformFrames * kWaveformChannels> waveform = {};
    int waveformWrite = 0;
    bool waveformFilled = false;
    int mutedChannels = 0;
};

NsfState g_nsf;

uint16_t le16(const uint8_t* data, int offset) {
    return static_cast<uint16_t>(data[offset] | (data[offset + 1] << 8));
}

std::string nsfText(const uint8_t* data, int offset, int length) {
    int end = offset;
    const int limit = offset + length;
    while (end < limit && data[end] != 0) {
        end++;
    }
    std::string text(reinterpret_cast<const char*>(data + offset), end - offset);
    while (!text.empty() && text.back() == ' ') {
        text.pop_back();
    }
    return text;
}

void setErrorLocked(const std::string& error) {
    g_nsf.lastError = error;
}

void clearWaveformLocked() {
    std::fill(g_nsf.waveform.begin(), g_nsf.waveform.end(), 0);
    g_nsf.waveformWrite = 0;
    g_nsf.waveformFilled = false;
}

void pushWaveformLocked(const int16_t* channels) {
    const int base = g_nsf.waveformWrite * kWaveformChannels;
    for (int channel = 0; channel < kWaveformChannels; channel++) {
        g_nsf.waveform[base + channel] = channels[channel];
    }
    g_nsf.waveformWrite++;
    if (g_nsf.waveformWrite >= kWaveformFrames) {
        g_nsf.waveformWrite = 0;
        g_nsf.waveformFilled = true;
    }
}

int nesRipBank16Offset(const NsfState* state, int bank16, uint16_t offset) {
    const int bankCount = std::max(1, state->nesRipPrgBanks);
    const int bank = ((bank16 % bankCount) + bankCount) % bankCount;
    return state->nesRipPrgDataOffset + bank * 0x4000 + (offset & 0x3FFF);
}

int nesRipBank32Offset(const NsfState* state, int bank32, uint16_t offset) {
    const int bankCount32 = std::max(1, state->nesRipPrgBanks / 2);
    const int bank = ((bank32 % bankCount32) + bankCount32) % bankCount32;
    return state->nesRipPrgDataOffset + bank * 0x8000 + (offset & 0x7FFF);
}

int nesRipBank8Offset(const NsfState* state, int bank8, uint16_t offset) {
    const int bankCount8 = std::max(1, state->nesRipPrgBanks * 2);
    const int bank = ((bank8 % bankCount8) + bankCount8) % bankCount8;
    return state->nesRipPrgDataOffset + bank * 0x2000 + (offset & 0x1FFF);
}

uint8_t nesRipReadPrg(const NsfState* state, uint16_t address) {
    if (!state || state->nesRipMapper == 0 || address < 0x8000) return 0;
    int offset = 0;
    if (state->nesRipMapper == 1 && state->nesRipPrgBanks > 1) {
        const int mode = (state->nesRipMapper1Control >> 2) & 0x03;
        const int prg = state->nesRipMapper1Prg & 0x0F;
        if (mode <= 1) {
            offset = nesRipBank32Offset(state, prg >> 1, address - 0x8000);
        } else if (mode == 2) {
            offset = address < 0xC000
                    ? nesRipBank16Offset(state, 0, address - 0x8000)
                    : nesRipBank16Offset(state, prg, address - 0xC000);
        } else {
            offset = address < 0xC000
                    ? nesRipBank16Offset(state, prg, address - 0x8000)
                    : nesRipBank16Offset(state, state->nesRipPrgBanks - 1, address - 0xC000);
        }
    } else if (state->nesRipMapper == 2 && state->nesRipPrgBanks > 1) {
        offset = address < 0xC000
                ? nesRipBank16Offset(state, state->nesRipPrgBank16, address - 0x8000)
                : nesRipBank16Offset(state, state->nesRipPrgBanks - 1, address - 0xC000);
    } else if (state->nesRipMapper == 4 && state->nesRipPrgBanks > 1) {
        const int last8 = state->nesRipPrgBanks * 2 - 1;
        const int secondLast8 = std::max(0, last8 - 1);
        const bool prgMode = (state->nesRipMapper4BankSelect & 0x40) != 0;
        int bank = 0;
        if (address < 0xA000) {
            bank = prgMode ? secondLast8 : (state->nesRipMapper4Regs[6] & 0x3F);
        } else if (address < 0xC000) {
            bank = state->nesRipMapper4Regs[7] & 0x3F;
        } else if (address < 0xE000) {
            bank = prgMode ? (state->nesRipMapper4Regs[6] & 0x3F) : secondLast8;
        } else {
            bank = last8;
        }
        offset = nesRipBank8Offset(state, bank, address - 0x8000);
    } else if ((state->nesRipMapper == 7 || state->nesRipMapper == 66)
            && state->nesRipPrgBanks > 1) {
        offset = nesRipBank32Offset(state, state->nesRipPrgBank32, address - 0x8000);
    } else {
        offset = state->nesRipPrgDataOffset + (address - 0x8000);
        if (state->nesRipPrgBanks == 1) offset = state->nesRipPrgDataOffset + (address & 0x3FFF);
    }
    if (offset < 0 || offset >= static_cast<int>(state->program.size())) return 0;
    return state->program[offset];
}

void nesRipWriteMapper(NsfState* state, uint16_t address, uint8_t value) {
    if (!state || state->nesRipMapper == 0 || address < 0x8000) return;
    switch (state->nesRipMapper) {
        case 1:
            if ((value & 0x80) != 0) {
                state->nesRipMapper1Shift = 0x10;
                state->nesRipMapper1Control |= 0x0C;
            } else {
                const bool complete = (state->nesRipMapper1Shift & 0x01) != 0;
                state->nesRipMapper1Shift = static_cast<uint8_t>(
                        (state->nesRipMapper1Shift >> 1) | ((value & 0x01) << 4));
                if (complete) {
                    const uint8_t reg = (address >> 13) & 0x03;
                    const uint8_t data = state->nesRipMapper1Shift & 0x1F;
                    if (reg == 0) {
                        state->nesRipMapper1Control = data;
                    } else if (reg == 3) {
                        state->nesRipMapper1Prg = data;
                        state->nesRipPrgBank16 = data % std::max(1, state->nesRipPrgBanks);
                        state->nesRipPrgBank32 = (data >> 1) % std::max(1, state->nesRipPrgBanks / 2);
                    }
                    state->nesRipMapper1Shift = 0x10;
                }
            }
            break;
        case 2:
            state->nesRipPrgBank16 = value % std::max(1, state->nesRipPrgBanks);
            break;
        case 4:
            if ((address & 0xE001) == 0x8000) {
                state->nesRipMapper4BankSelect = value;
            } else if ((address & 0xE001) == 0x8001) {
                state->nesRipMapper4Regs[state->nesRipMapper4BankSelect & 0x07] = value;
            }
            break;
        case 7:
            state->nesRipPrgBank32 = value & 0x07;
            state->nesRipPrgBank16 = (state->nesRipPrgBank32 * 2) % std::max(1, state->nesRipPrgBanks);
            break;
        case 66:
            state->nesRipPrgBank32 = (value >> 4) & 0x03;
            state->nesRipPrgBank16 = (state->nesRipPrgBank32 * 2) % std::max(1, state->nesRipPrgBanks);
            break;
        default:
            break;
    }
}

uint8_t nsfRead(uint16_t address, void* context) {
    NsfState* state = static_cast<NsfState*>(context);
    if (address < 0x2000) {
        return state->memory[address & 0x07FF];
    }
    if (address >= 0x2000 && address < 0x4000) {
        const uint16_t reg = static_cast<uint16_t>(0x2000 + (address & 0x07));
        if (reg == 0x2002) return 0x80;
        return state->memory[reg];
    }
    if (address == 0x4015) {
        return state->apu.read4015();
    }
    if (address >= 0x5FF8 && address <= 0x5FFF) {
        return state->banks[address - 0x5FF8];
    }
    if (state->nesRipMapper != 0 && address >= 0x8000) {
        return nesRipReadPrg(state, address);
    }
    if (state->usesBanks && address >= 0x8000) {
        const int slot = (address - 0x8000) >> 12;
        const int offset = state->banks[slot] * 0x1000 + (address & 0x0FFF);
        if (offset >= 0 && offset < static_cast<int>(state->program.size())) {
            return state->program[offset];
        }
        return 0;
    }
    return state->memory[address];
}

void nsfWrite(uint16_t address, uint8_t value, void* context) {
    NsfState* state = static_cast<NsfState*>(context);
    if (address < 0x2000) {
        state->memory[address & 0x07FF] = value;
        return;
    }
    if (address >= 0x2000 && address < 0x4000) {
        state->memory[0x2000 + (address & 0x07)] = value;
        return;
    }
    if (address >= 0x4000 && address <= 0x4017) {
        state->apu.write(address, value);
        return;
    }
    if (address >= 0x5FF8 && address <= 0x5FFF) {
        state->banks[address - 0x5FF8] = value;
        return;
    }
    if (state->nesRipMapper != 0 && address >= 0x8000) {
        nesRipWriteMapper(state, address, value);
        return;
    }
    if (address < 0x8000) {
        state->memory[address] = value;
    }
}

void resetCpuForRoutine(NsfState& state, uint16_t address) {
    state.cpu.a = static_cast<uint8_t>(state.currentTrack - 1);
    state.cpu.x = state.region;
    state.cpu.y = 0;
    state.cpu.p = 0x24;
    state.cpu.sp = 0xFD;
    state.cpu.pc = address;
    state.cpu.pendingTiming = 0;
    state.cpu.timingForLastOperation = 0;
    state.cpu.irqPending = false;
    state.cpu.nmiPending = false;
    const uint16_t ret = kRoutineReturnAddress - 1;
    state.memory[0x01FE] = ret & 0xFF;
    state.memory[0x01FF] = (ret >> 8) & 0xFF;
}

bool runRoutineLocked(uint16_t address) {
    if (address == 0) {
        setErrorLocked("NSF routine address is empty.");
        return false;
    }
    resetCpuForRoutine(g_nsf, address);
    int cycles = 0;
    while (cycles < kMaxRoutineCycles) {
        MCS6502ExecResult result = MCS6502ExecNext(&g_nsf.cpu);
        if (result == MCS6502ExecResultInvalidOperation) {
            char message[128];
            std::snprintf(message, sizeof(message),
                          "NSF CPU hit unsupported opcode near $%04X.", g_nsf.cpu.pc);
            setErrorLocked(message);
            return false;
        }
        cycles += static_cast<int>(g_nsf.cpu.timingForLastOperation);
        if (g_nsf.cpu.pc == kRoutineReturnAddress) {
            return true;
        }
    }
    char message[128];
    std::snprintf(message, sizeof(message),
                  "NSF routine timed out at $%04X.", g_nsf.cpu.pc);
    setErrorLocked(message);
    return false;
}

void loadProgramLocked() {
    std::fill(g_nsf.memory.begin(), g_nsf.memory.end(), 0);
    std::fill(g_nsf.banks.begin(), g_nsf.banks.end(), 0);
    g_nsf.program.clear();
    g_nsf.usesBanks = false;
    g_nsf.nesRipPrgDataOffset = 0;
    g_nsf.nesRipPrgBank16 = 0;
    g_nsf.nesRipPrgBank32 = 0;
    g_nsf.nesRipMapper1Shift = 0x10;
    g_nsf.nesRipMapper1Control = 0x0C;
    g_nsf.nesRipMapper1Prg = 0;
    g_nsf.nesRipMapper4BankSelect = 0;
    g_nsf.nesRipMapper4Regs.fill(0);
    g_nsf.nesRipMapper4Regs[6] = 0;
    g_nsf.nesRipMapper4Regs[7] = 1;
    for (int i = 0; i < 8; i++) {
        if (g_nsf.raw[0x70 + i] != 0) {
            g_nsf.usesBanks = true;
            break;
        }
    }

    const uint8_t* payload = g_nsf.raw.data() + kNsfHeaderSize;
    const int payloadSize = static_cast<int>(g_nsf.raw.size() - kNsfHeaderSize);
    if (g_nsf.usesBanks) {
        const int pad = g_nsf.loadAddress & 0x0FFF;
        g_nsf.program.assign(pad, 0);
        g_nsf.program.insert(g_nsf.program.end(), payload, payload + payloadSize);
        if (g_nsf.loadAddress < 0x8000) {
            const int lowerCopy = std::min(payloadSize, 0x8000 - g_nsf.loadAddress);
            if (lowerCopy > 0) {
                std::copy(payload, payload + lowerCopy,
                          g_nsf.memory.begin() + g_nsf.loadAddress);
            }
        }
        g_nsf.nesRipPrgDataOffset = pad + std::max(0, 0x8000 - g_nsf.loadAddress);
        for (int i = 0; i < 8; i++) {
            g_nsf.banks[i] = g_nsf.raw[0x70 + i];
        }
    } else {
        const int copySize = std::min(payloadSize, 65536 - g_nsf.loadAddress);
        if (copySize > 0) {
            std::copy(payload, payload + copySize, g_nsf.memory.begin() + g_nsf.loadAddress);
        }
    }
}

}  // namespace

extern "C" int bbk_nsf_sample_rate(void) {
    return kNsfSampleRate;
}

extern "C" int bbk_nsf_load_path(const char* path) {
    if (!path || !path[0]) {
        std::lock_guard<std::mutex> lock(g_nsf.mutex);
        g_nsf.loaded = false;
        g_nsf.playing = false;
        setErrorLocked("NSF path is empty.");
        return 0;
    }

    std::ifstream in(path, std::ios::binary);
    if (!in) {
        std::lock_guard<std::mutex> lock(g_nsf.mutex);
        g_nsf.loaded = false;
        g_nsf.playing = false;
        setErrorLocked("Cannot open NSF file.");
        return 0;
    }
    std::vector<uint8_t> bytes((std::istreambuf_iterator<char>(in)),
                               std::istreambuf_iterator<char>());
    if (bytes.size() < kNsfHeaderSize
            || bytes[0] != 'N' || bytes[1] != 'E' || bytes[2] != 'S'
            || bytes[3] != 'M' || bytes[4] != 0x1A) {
        std::lock_guard<std::mutex> lock(g_nsf.mutex);
        g_nsf.loaded = false;
        g_nsf.playing = false;
        setErrorLocked("Invalid NSF header.");
        return 0;
    }

    std::lock_guard<std::mutex> lock(g_nsf.mutex);
    g_nsf.raw = std::move(bytes);
    g_nsf.path = path;
    g_nsf.title = nsfText(g_nsf.raw.data(), 0x0E, 32);
    if (g_nsf.title.empty()) {
        g_nsf.title = "NSF";
    }
    g_nsf.songs = std::max(1, static_cast<int>(g_nsf.raw[6]));
    g_nsf.startSong = std::clamp(static_cast<int>(g_nsf.raw[7]), 1, g_nsf.songs);
    g_nsf.currentTrack = g_nsf.startSong;
    g_nsf.loadAddress = le16(g_nsf.raw.data(), 0x08);
    g_nsf.initAddress = le16(g_nsf.raw.data(), 0x0A);
    g_nsf.playAddress = le16(g_nsf.raw.data(), 0x0C);
    const int ntscSpeed = le16(g_nsf.raw.data(), 0x6E);
    const int palSpeed = le16(g_nsf.raw.data(), 0x78);
    const uint8_t regionFlags = g_nsf.raw[0x7A];
    const bool palOnly = (regionFlags & 0x03) == 0x02;
    g_nsf.region = palOnly ? 1 : 0;
    g_nsf.speedUs = palOnly ? (palSpeed > 0 ? palSpeed : 19997)
                            : (ntscSpeed > 0 ? ntscSpeed : 16639);
    g_nsf.samplesPerPlay = std::max(1, static_cast<int>(
            std::lround(kNsfSampleRate * (g_nsf.speedUs / 1000000.0))));
    g_nsf.expansion = g_nsf.raw[0x7B];
    if (g_nsf.raw[0x7C] == 'B' && g_nsf.raw[0x7D] == 'R') {
        g_nsf.nesRipMapper = g_nsf.raw[0x7E] & 0xFF;
        g_nsf.nesRipPrgBanks = std::max(1, static_cast<int>(g_nsf.raw[0x7F] & 0xFF));
    } else {
        g_nsf.nesRipMapper = 0;
        g_nsf.nesRipPrgBanks = 0;
    }
    g_nsf.apu.reset();
    clearWaveformLocked();
    loadProgramLocked();
    MCS6502Init(&g_nsf.cpu, nsfRead, nsfWrite, &g_nsf);
    g_nsf.loaded = true;
    g_nsf.playing = false;
    char message[256];
    std::snprintf(message, sizeof(message),
                  "NSF loaded: %s, tracks=%d, load=$%04X init=$%04X play=$%04X.",
                  g_nsf.title.c_str(), g_nsf.songs, g_nsf.loadAddress,
                  g_nsf.initAddress, g_nsf.playAddress);
    setErrorLocked(message);
    return 1;
}

extern "C" int bbk_nsf_select_track(int track) {
    std::lock_guard<std::mutex> lock(g_nsf.mutex);
    if (!g_nsf.loaded) {
        setErrorLocked("No NSF file is loaded.");
        return 0;
    }
    if (track < 1 || track > g_nsf.songs) {
        setErrorLocked("NSF track index is out of range.");
        return 0;
    }
    g_nsf.currentTrack = track;
    g_nsf.playing = false;
    return 1;
}

extern "C" int bbk_nsf_start(void) {
    std::lock_guard<std::mutex> lock(g_nsf.mutex);
    if (!g_nsf.loaded) {
        setErrorLocked("No NSF file is loaded.");
        return 0;
    }
    if (g_nsf.expansion != 0) {
        char message[128];
        std::snprintf(message, sizeof(message),
                      "This NSF uses expansion chip mask 0x%02X; only standard 2A03 is supported now.",
                      g_nsf.expansion);
        setErrorLocked(message);
        return 0;
    }
    g_nsf.apu.reset();
    clearWaveformLocked();
    loadProgramLocked();
    MCS6502Init(&g_nsf.cpu, nsfRead, nsfWrite, &g_nsf);
    if (!runRoutineLocked(static_cast<uint16_t>(g_nsf.initAddress))) {
        g_nsf.playing = false;
        return 0;
    }
    g_nsf.samplesUntilPlay = 0;
    g_nsf.playing = true;
    char message[160];
    std::snprintf(message, sizeof(message),
                  "NSF playing track %d/%d at %d Hz, interval=%d samples.",
                  g_nsf.currentTrack, g_nsf.songs, kNsfSampleRate, g_nsf.samplesPerPlay);
    setErrorLocked(message);
    return 1;
}

extern "C" void bbk_nsf_stop(void) {
    std::lock_guard<std::mutex> lock(g_nsf.mutex);
    g_nsf.playing = false;
}

extern "C" void bbk_nsf_release(void) {
    std::lock_guard<std::mutex> lock(g_nsf.mutex);
    g_nsf.raw.clear();
    g_nsf.program.clear();
    std::fill(g_nsf.memory.begin(), g_nsf.memory.end(), 0);
    g_nsf.path.clear();
    g_nsf.title.clear();
    g_nsf.songs = 0;
    g_nsf.startSong = 1;
    g_nsf.currentTrack = 1;
    g_nsf.loadAddress = 0;
    g_nsf.initAddress = 0;
    g_nsf.playAddress = 0;
    g_nsf.expansion = 0;
    g_nsf.nesRipMapper = 0;
    g_nsf.nesRipPrgBanks = 0;
    g_nsf.nesRipPrgDataOffset = 0;
    g_nsf.loaded = false;
    g_nsf.playing = false;
    g_nsf.apu.reset();
    clearWaveformLocked();
    setErrorLocked("NSF engine released.");
}

extern "C" int bbk_nsf_read_audio(short* out, int max_samples) {
    if (!out || max_samples <= 0) return 0;
    std::lock_guard<std::mutex> lock(g_nsf.mutex);
    if (!g_nsf.loaded || !g_nsf.playing) return 0;

    int produced = 0;
    while (produced < max_samples && g_nsf.playing) {
        if (g_nsf.samplesUntilPlay <= 0) {
            if (!runRoutineLocked(static_cast<uint16_t>(g_nsf.playAddress))) {
                g_nsf.playing = false;
                break;
            }
            g_nsf.samplesUntilPlay += g_nsf.samplesPerPlay;
        }
        const int count = std::min(max_samples - produced, g_nsf.samplesUntilPlay);
        for (int i = 0; i < count; i++) {
            int16_t channels[kWaveformChannels] = {};
            out[produced + i] = g_nsf.apu.renderOne(channels, g_nsf.mutedChannels);
            pushWaveformLocked(channels);
        }
        produced += count;
        g_nsf.samplesUntilPlay -= count;
    }
    return produced;
}

extern "C" int bbk_nsf_read_waveform(short* out, int max_frames) {
    if (!out || max_frames <= 0) return 0;
    std::lock_guard<std::mutex> lock(g_nsf.mutex);
    const int available = g_nsf.waveformFilled
            ? kWaveformFrames
            : g_nsf.waveformWrite;
    const int frames = std::min(max_frames, available);
    if (frames <= 0) return 0;
    int start = g_nsf.waveformWrite - frames;
    if (start < 0) start += kWaveformFrames;
    for (int frame = 0; frame < frames; frame++) {
        const int sourceFrame = (start + frame) % kWaveformFrames;
        const int source = sourceFrame * kWaveformChannels;
        const int target = frame * kWaveformChannels;
        for (int channel = 0; channel < kWaveformChannels; channel++) {
            out[target + channel] = g_nsf.waveform[source + channel];
        }
    }
    return frames;
}

extern "C" int bbk_nsf_read_pulse_timers(int* out, int max_count) {
    if (!out || max_count <= 0) return 0;
    std::lock_guard<std::mutex> lock(g_nsf.mutex);
    const int count = std::min(max_count, 2);
    for (int i = 0; i < count; i++) {
        out[i] = g_nsf.apu.pulseTimerForTelemetry(i);
    }
    return count;
}

extern "C" int bbk_nsf_read_apu_telemetry(int* out, int max_count) {
    if (!out || max_count <= 0) return 0;
    std::lock_guard<std::mutex> lock(g_nsf.mutex);
    const int count = std::min(max_count, kWaveformChannels);
    for (int i = 0; i < count; i++) {
        if (i < 2) {
            out[i] = g_nsf.apu.pulseTimerForTelemetry(i);
        } else if (i == 2) {
            out[i] = g_nsf.apu.triangleTimerForTelemetry();
        } else {
            out[i] = g_nsf.apu.noiseInfoForTelemetry();
        }
    }
    return count;
}

extern "C" void bbk_nsf_set_muted_channels(int mask) {
    std::lock_guard<std::mutex> lock(g_nsf.mutex);
    g_nsf.mutedChannels = mask & 0x0F;
}

extern "C" const char* bbk_nsf_last_error(void) {
    static thread_local std::string lastError;
    std::lock_guard<std::mutex> lock(g_nsf.mutex);
    lastError = g_nsf.lastError;
    return lastError.c_str();
}
