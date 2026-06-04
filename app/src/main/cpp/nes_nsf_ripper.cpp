#include <algorithm>
#include <array>
#include <cstdint>
#include <cstdio>
#include <fstream>
#include <initializer_list>
#include <iterator>
#include <map>
#include <mutex>
#include <string>
#include <vector>

extern "C" {
#include "ergo_core/MCS6502/MCS6502.h"
}

namespace {

constexpr size_t kMaxNesBytes = 8 * 1024 * 1024;
constexpr uint16_t kWrapperLoad = 0x5000;
constexpr uint16_t kInitAddress = 0x5000;
constexpr uint16_t kPlayAddress = 0x5200;
constexpr uint16_t kDirectSongTableAddress = 0x5280;
constexpr uint16_t kRamSnapshotAddress = 0x5400;
constexpr int kRamSize = 0x0800;
constexpr int kSramSize = 0x2000;
constexpr int kFrameCycles = 29780;
constexpr int kResetCycles = kFrameCycles * 3;
constexpr int kNmiCycleLimit = 12000;
constexpr int kTraceFrames = 600;
constexpr int kMaxApuEvents = 24;

enum class TracePhase {
    Reset,
    Nmi,
    Frame
};

struct ApuWriteEvent {
    uint16_t pc = 0;
    uint16_t address = 0;
    uint8_t value = 0;
    TracePhase phase = TracePhase::Frame;
    int frame = 0;
};

struct CpuSnapshot {
    uint8_t a = 0;
    uint8_t x = 0;
    uint8_t y = 0;
    uint8_t p = 0x24;
    uint8_t sp = 0xFD;
};

struct CallFrame {
    uint16_t target = 0;
    CpuSnapshot entry = {};
};

struct RoutineTraceStats {
    int soundWrites = 0;
    int returns = 0;
    int nmiSoundWrites = 0;
    int frameSoundWrites = 0;
    int resetSoundWrites = 0;
    int nmiReturns = 0;
    int frameReturns = 0;
    int nmiFramesWithSound = 0;
    int frameFramesWithSound = 0;
    int lastNmiFrame = -1;
    int lastFrameFrame = -1;
    int firstDepth = 0;
    bool hasEntry = false;
    CpuSnapshot entry = {};
};

struct NesImage {
    std::vector<uint8_t> raw;
    std::vector<uint8_t> prg;
    int mapper = 0;
    int prgBanks = 0;
    int chrBanks = 0;
    bool trainer = false;
    bool nes20 = false;
    bool dirtyHeaderFixed = false;
    bool directSongMode = false;
    std::vector<uint8_t> directSongs;
    uint16_t directInitAddress = 0;
    uint16_t directPlayAddress = 0;
    std::string directProfileName;
    uint16_t nmiVector = 0;
    uint16_t resetVector = 0;
    uint16_t irqVector = 0;
};

struct TraceState {
    NesImage image;
    std::array<uint8_t, kRamSize> ram = {};
    std::array<uint8_t, kSramSize> sram = {};
    std::array<uint8_t, 8> ppu = {};
    MCS6502ExecutionContext cpu = {};
    TracePhase phase = TracePhase::Reset;
    int ppuStatusReads = 0;
    int currentPrgBank16 = 0;
    int currentPrgBank32 = 0;
    int firstAudioPrgBank16 = 0;
    int firstAudioPrgBank32 = 0;
    uint8_t mapper1Shift = 0x10;
    uint8_t mapper1Control = 0x0C;
    uint8_t mapper1Chr0 = 0;
    uint8_t mapper1Chr1 = 0;
    uint8_t mapper1Prg = 0;
    uint8_t mapper4BankSelect = 0;
    std::array<uint8_t, 8> mapper4Regs = {};
    int frame = 0;
    int apuWrites = 0;
    int soundWrites = 0;
    int resetApuWrites = 0;
    int nmiApuWrites = 0;
    int frameApuWrites = 0;
    int resetSoundWrites = 0;
    int nmiSoundWrites = 0;
    int frameSoundWrites = 0;
    int nmiFramesWithAudio = 0;
    int nmiFramesWithSound = 0;
    int firstAudioFrame = -1;
    bool invalidOpcode = false;
    uint16_t invalidPc = 0;
    std::map<uint16_t, int> writePcHistogram;
    std::vector<ApuWriteEvent> events;
    std::array<uint8_t, 0x18> apuRegs = {};
    std::array<bool, 0x18> apuRegValid = {};
    std::array<uint8_t, kRamSize> detectedRam = {};
    std::array<uint8_t, 0x18> detectedApuRegs = {};
    std::array<bool, 0x18> detectedApuRegValid = {};
    std::vector<CallFrame> callStack;
    std::map<uint16_t, RoutineTraceStats> routineStats;
    uint16_t selectedPlayAddress = 0;
    CpuSnapshot selectedPlayEntry = {};
    bool selectedPlayFromNmi = false;
};

std::mutex g_error_mutex;
std::string g_last_error = "NES NSF ripper idle.";

uint16_t le16(const uint8_t* data, size_t offset) {
    return static_cast<uint16_t>(data[offset] | (data[offset + 1] << 8));
}

CpuSnapshot captureCpu(const MCS6502ExecutionContext& cpu) {
    return {cpu.a, cpu.x, cpu.y, cpu.p, cpu.sp};
}

void setLastError(const std::string& error) {
    std::lock_guard<std::mutex> lock(g_error_mutex);
    g_last_error = error;
}

bool readFile(const char* path, std::vector<uint8_t>* out) {
    if (!path || !path[0] || !out) return false;
    std::ifstream in(path, std::ios::binary);
    if (!in) return false;
    std::vector<uint8_t> bytes((std::istreambuf_iterator<char>(in)),
                               std::istreambuf_iterator<char>());
    if (bytes.size() > kMaxNesBytes) return false;
    *out = std::move(bytes);
    return true;
}

bool writeFile(const char* path, const std::vector<uint8_t>& bytes) {
    if (!path || !path[0]) return false;
    std::ofstream out(path, std::ios::binary);
    if (!out) return false;
    out.write(reinterpret_cast<const char*>(bytes.data()),
              static_cast<std::streamsize>(bytes.size()));
    return out.good();
}

bool hasDiskDudeHeaderJunk(const std::vector<uint8_t>& raw) {
    if (raw.size() < 16) return false;
    const char marker[] = "DiskDude!";
    for (int i = 0; i < 9; i++) {
        if (raw[7 + i] != static_cast<uint8_t>(marker[i])) return false;
    }
    return true;
}

bool isSoundApuRegister(uint16_t address) {
    return (address >= 0x4000 && address <= 0x4013)
            || address == 0x4015
            || address == 0x4017;
}

void recordRoutineSoundWrite(TraceState* state) {
    if (!state || state->callStack.empty()) return;
    for (size_t i = 0; i < state->callStack.size(); i++) {
        const CallFrame& frame = state->callStack[i];
        if (frame.target < 0x8000) continue;
        RoutineTraceStats& stats = state->routineStats[frame.target];
        stats.soundWrites++;
        if (!stats.hasEntry) {
            stats.hasEntry = true;
            stats.entry = frame.entry;
            stats.firstDepth = static_cast<int>(i);
        }
        if (state->phase == TracePhase::Nmi) {
            stats.nmiSoundWrites++;
            if (stats.lastNmiFrame != state->frame) {
                stats.lastNmiFrame = state->frame;
                stats.nmiFramesWithSound++;
            }
        } else if (state->phase == TracePhase::Frame) {
            stats.frameSoundWrites++;
            if (stats.lastFrameFrame != state->frame) {
                stats.lastFrameFrame = state->frame;
                stats.frameFramesWithSound++;
            }
        } else {
            stats.resetSoundWrites++;
        }
    }
}

bool matchPrgBytes(const NesImage& image, int bank16, uint16_t cpuAddress,
                   std::initializer_list<int> values) {
    if (bank16 < 0 || bank16 >= image.prgBanks || cpuAddress < 0x8000 || cpuAddress >= 0xC000) {
        return false;
    }
    const int offset = bank16 * 0x4000 + (cpuAddress - 0x8000);
    if (offset < 0 || offset + static_cast<int>(values.size())
            > static_cast<int>(image.prg.size())) {
        return false;
    }
    int i = 0;
    for (int value : values) {
        if ((image.prg[offset + i] & 0xFF) != value) return false;
        i++;
    }
    return true;
}

bool detectRedFortressMapper2Profile(NesImage* image) {
    if (!image || image->mapper != 2 || image->prgBanks != 8
            || image->resetVector != 0xC23D || image->nmiVector != 0xC292) {
        return false;
    }
    if (!matchPrgBytes(*image, 0, 0x8008,
                       {0xAD, 0x29, 0x01, 0xC9, 0x34, 0xD0})
            || !matchPrgBytes(*image, 0, 0x8687,
                              {0x8D, 0xBD, 0x01, 0xC9, 0x34, 0xD0})
            || !matchPrgBytes(*image, 0, 0x85E0,
                              {0xA9, 0x30, 0x8D, 0x00, 0x40})) {
        return false;
    }
    image->directSongMode = true;
    image->directSongs.clear();
    for (int song = 0x30; song <= 0x58; song++) {
        image->directSongs.push_back(static_cast<uint8_t>(song));
    }
    image->directInitAddress = 0x8687;
    image->directPlayAddress = 0x8008;
    image->directProfileName = "red-fortress-mapper2";
    return true;
}

bool parseNesImage(const char* path, NesImage* image, std::string* error) {
    if (!image) return false;
    std::vector<uint8_t> raw;
    if (!readFile(path, &raw)) {
        if (error) *error = "cannot read NES file";
        return false;
    }
    if (raw.size() < 16 || raw[0] != 'N' || raw[1] != 'E'
            || raw[2] != 'S' || raw[3] != 0x1A) {
        if (error) *error = "invalid iNES header";
        return false;
    }

    const int prgBanks = raw[4];
    const int chrBanks = raw[5];
    const int flags6 = raw[6];
    int flags7 = raw[7];
    const bool dirtyHeaderFixed = hasDiskDudeHeaderJunk(raw);
    if (dirtyHeaderFixed) {
        flags7 = 0;
    }
    const bool trainer = (flags6 & 0x04) != 0;
    const int mapper = (flags6 >> 4) | (flags7 & 0xF0);
    const bool nes20 = (flags7 & 0x0C) == 0x08;
    const int prgOffset = 16 + (trainer ? 512 : 0);
    const int prgBytes = prgBanks * 16 * 1024;
    if (prgBanks <= 0 || prgBytes <= 0
            || prgOffset < 0
            || prgOffset + prgBytes > static_cast<int>(raw.size())) {
        if (error) *error = "invalid PRG layout";
        return false;
    }

    image->raw = std::move(raw);
    image->prg.assign(image->raw.begin() + prgOffset,
                      image->raw.begin() + prgOffset + prgBytes);
    image->mapper = mapper;
    image->prgBanks = prgBanks;
    image->chrBanks = chrBanks;
    image->trainer = trainer;
    image->nes20 = nes20;
    image->dirtyHeaderFixed = dirtyHeaderFixed;
    const uint8_t* vectorBase = image->prg.data() + image->prg.size() - 6;
    image->nmiVector = le16(vectorBase, 0);
    image->resetVector = le16(vectorBase, 2);
    image->irqVector = le16(vectorBase, 4);
    detectRedFortressMapper2Profile(image);
    return true;
}

int prgBankOffset(const NesImage& image, int bank16, uint16_t offset) {
    if (image.prgBanks <= 0 || image.prg.empty()) return -1;
    const int bank = ((bank16 % image.prgBanks) + image.prgBanks) % image.prgBanks;
    return bank * 0x4000 + (offset & 0x3FFF);
}

int prgBank32Offset(const NesImage& image, int bank32, uint16_t offset) {
    const int bankCount32 = std::max(1, image.prgBanks / 2);
    const int bank = ((bank32 % bankCount32) + bankCount32) % bankCount32;
    return bank * 0x8000 + (offset & 0x7FFF);
}

int prgBank8Offset(const NesImage& image, int bank8, uint16_t offset) {
    const int bankCount8 = std::max(1, image.prgBanks * 2);
    const int bank = ((bank8 % bankCount8) + bankCount8) % bankCount8;
    return bank * 0x2000 + (offset & 0x1FFF);
}

uint8_t readPrgByte(const TraceState& state, uint16_t address) {
    const NesImage& image = state.image;
    if (address < 0x8000 || image.prg.empty()) return 0;
    int offset = 0;
    if (image.mapper == 1 && image.prgBanks > 1) {
        const int mode = (state.mapper1Control >> 2) & 0x03;
        const int prg = state.mapper1Prg & 0x0F;
        if (mode <= 1) {
            offset = prgBank32Offset(image, prg >> 1, address - 0x8000);
        } else if (mode == 2) {
            offset = address < 0xC000
                    ? prgBankOffset(image, 0, address - 0x8000)
                    : prgBankOffset(image, prg, address - 0xC000);
        } else {
            offset = address < 0xC000
                    ? prgBankOffset(image, prg, address - 0x8000)
                    : prgBankOffset(image, image.prgBanks - 1, address - 0xC000);
        }
    } else if (image.mapper == 2 && image.prgBanks > 1) {
        if (address < 0xC000) {
            const int bank = std::clamp(state.currentPrgBank16, 0, image.prgBanks - 1);
            offset = prgBankOffset(image, bank, address - 0x8000);
        } else {
            offset = prgBankOffset(image, image.prgBanks - 1, address - 0xC000);
        }
    } else if (image.mapper == 4 && image.prgBanks > 1) {
        const int last8 = image.prgBanks * 2 - 1;
        const int secondLast8 = std::max(0, last8 - 1);
        const bool prgMode = (state.mapper4BankSelect & 0x40) != 0;
        int bank = 0;
        if (address < 0xA000) {
            bank = prgMode ? secondLast8 : (state.mapper4Regs[6] & 0x3F);
        } else if (address < 0xC000) {
            bank = state.mapper4Regs[7] & 0x3F;
        } else if (address < 0xE000) {
            bank = prgMode ? (state.mapper4Regs[6] & 0x3F) : secondLast8;
        } else {
            bank = last8;
        }
        offset = prgBank8Offset(image, bank, address - 0x8000);
    } else if ((image.mapper == 7 || image.mapper == 66) && image.prgBanks > 1) {
        offset = prgBank32Offset(image, state.currentPrgBank32, address - 0x8000);
    } else {
        offset = address - 0x8000;
        if (image.prg.size() == 16 * 1024) {
            offset &= 0x3FFF;
        } else {
            offset &= 0x7FFF;
        }
    }
    if (offset < 0 || offset >= static_cast<int>(image.prg.size())) return 0;
    return image.prg[offset];
}

uint8_t traceRead(uint16_t address, void* context) {
    TraceState* state = static_cast<TraceState*>(context);
    if (address < 0x2000) {
        return state->ram[address & 0x07FF];
    }
    if (address < 0x4000) {
        const uint16_t reg = static_cast<uint16_t>(0x2000 + (address & 0x07));
        if (reg == 0x2002) {
            const bool vblank = state->phase == TracePhase::Nmi
                    || ((state->ppuStatusReads++ & 0x03) == 0x03);
            return vblank ? 0x80 : 0x00;
        }
        return state->ppu[address & 0x07];
    }
    if (address == 0x4015) {
        return 0x0F;
    }
    if (address == 0x4016 || address == 0x4017) {
        return 0;
    }
    if (address >= 0x6000 && address < 0x8000) {
        return state->sram[address - 0x6000];
    }
    if (address >= 0x8000) {
        return readPrgByte(*state, address);
    }
    return 0;
}

void traceWrite(uint16_t address, uint8_t value, void* context) {
    TraceState* state = static_cast<TraceState*>(context);
    if (address < 0x2000) {
        state->ram[address & 0x07FF] = value;
        return;
    }
    if (address < 0x4000) {
        state->ppu[address & 0x07] = value;
        return;
    }
    if (address >= 0x4000 && address <= 0x4017) {
        if (state->apuWrites == 0) {
            state->firstAudioPrgBank16 = state->currentPrgBank16;
            state->firstAudioPrgBank32 = state->currentPrgBank32;
        }
        const int apuIndex = address - 0x4000;
        state->apuRegs[apuIndex] = value;
        state->apuRegValid[apuIndex] = true;
        state->apuWrites++;
        const bool sound = isSoundApuRegister(address);
        if (sound) state->soundWrites++;
        if (sound) recordRoutineSoundWrite(state);
        if (state->phase == TracePhase::Reset) {
            state->resetApuWrites++;
            if (sound) state->resetSoundWrites++;
        } else if (state->phase == TracePhase::Nmi) {
            state->nmiApuWrites++;
            if (sound) state->nmiSoundWrites++;
        } else {
            state->frameApuWrites++;
            if (sound) state->frameSoundWrites++;
        }
        const uint16_t pc = state->cpu.pc;
        state->writePcHistogram[pc]++;
        if (state->events.size() < kMaxApuEvents) {
            state->events.push_back({pc, address, value, state->phase, state->frame});
        }
        return;
    }
    if (address >= 0x6000 && address < 0x8000) {
        state->sram[address - 0x6000] = value;
        return;
    }
    if (address >= 0x8000 && state->image.prgBanks > 1) {
        switch (state->image.mapper) {
            case 1:
                if ((value & 0x80) != 0) {
                    state->mapper1Shift = 0x10;
                    state->mapper1Control |= 0x0C;
                } else {
                    const bool complete = (state->mapper1Shift & 0x01) != 0;
                    state->mapper1Shift = static_cast<uint8_t>(
                            (state->mapper1Shift >> 1) | ((value & 0x01) << 4));
                    if (complete) {
                        const uint8_t reg = (address >> 13) & 0x03;
                        const uint8_t data = state->mapper1Shift & 0x1F;
                        if (reg == 0) {
                            state->mapper1Control = data;
                        } else if (reg == 1) {
                            state->mapper1Chr0 = data;
                        } else if (reg == 2) {
                            state->mapper1Chr1 = data;
                        } else {
                            state->mapper1Prg = data;
                            state->currentPrgBank16 = data % state->image.prgBanks;
                            state->currentPrgBank32 = (data >> 1) % std::max(1, state->image.prgBanks / 2);
                        }
                        state->mapper1Shift = 0x10;
                    }
                }
                break;
            case 2:
                state->currentPrgBank16 = value % state->image.prgBanks;
                break;
            case 4:
                if ((address & 0xE001) == 0x8000) {
                    state->mapper4BankSelect = value;
                } else if ((address & 0xE001) == 0x8001) {
                    state->mapper4Regs[state->mapper4BankSelect & 0x07] = value;
                    if ((state->mapper4BankSelect & 0x07) == 6) {
                        state->currentPrgBank16 = (value >> 1) % state->image.prgBanks;
                    }
                }
                break;
            case 7:
                state->currentPrgBank32 = value & 0x07;
                state->currentPrgBank16 = (state->currentPrgBank32 * 2) % state->image.prgBanks;
                break;
            case 66:
                state->currentPrgBank32 = (value >> 4) & 0x03;
                state->currentPrgBank16 = (state->currentPrgBank32 * 2) % state->image.prgBanks;
                break;
            default:
                break;
        }
    }
}

bool execOne(TraceState* state) {
    const uint16_t pc = state->cpu.pc;
    const uint8_t opcode = traceRead(pc, state);
    const uint16_t operand = static_cast<uint16_t>(
            traceRead(static_cast<uint16_t>(pc + 1), state)
            | (traceRead(static_cast<uint16_t>(pc + 2), state) << 8));
    const CpuSnapshot entry = captureCpu(state->cpu);
    const MCS6502ExecResult result = MCS6502ExecNext(&state->cpu);
    if (result == MCS6502ExecResultInvalidOperation) {
        state->invalidOpcode = true;
        state->invalidPc = state->cpu.pc;
        return false;
    }
    if (opcode == 0x20 && operand >= 0x8000) {
        state->callStack.push_back({operand, entry});
    } else if (opcode == 0x60) {
        if (!state->callStack.empty()) {
            RoutineTraceStats& stats = state->routineStats[state->callStack.back().target];
            stats.returns++;
            if (state->phase == TracePhase::Nmi) {
                stats.nmiReturns++;
            } else if (state->phase == TracePhase::Frame) {
                stats.frameReturns++;
            }
            state->callStack.pop_back();
        }
    } else if (opcode == 0x40) {
        state->callStack.clear();
    }
    return true;
}

void runCycles(TraceState* state, int maxCycles, bool stopAfterRti) {
    int cycles = 0;
    int haltRepeats = 0;
    while (cycles < maxCycles && !state->invalidOpcode) {
        const uint16_t pc = state->cpu.pc;
        const uint8_t opcode = traceRead(pc, state);
        if (!execOne(state)) break;
        cycles += static_cast<int>(std::max(1u, state->cpu.timingForLastOperation));
        if (stopAfterRti && opcode == 0x40) {
            break;
        }
        if (state->cpu.pc == pc) {
            haltRepeats++;
            if (haltRepeats > 32 && !stopAfterRti) break;
        } else {
            haltRepeats = 0;
        }
    }
}

bool runTrace(TraceState* state) {
    if (!state) return false;
    state->ppuStatusReads = 0;
    state->currentPrgBank16 = 0;
    state->currentPrgBank32 = 0;
    state->firstAudioPrgBank16 = 0;
    state->firstAudioPrgBank32 = 0;
    state->mapper1Shift = 0x10;
    state->mapper1Control = 0x0C;
    state->mapper1Chr0 = 0;
    state->mapper1Chr1 = 0;
    state->mapper1Prg = 0;
    state->mapper4BankSelect = 0;
    state->mapper4Regs = {};
    state->mapper4Regs[6] = 0;
    state->mapper4Regs[7] = 1;
    state->callStack.clear();
    state->routineStats.clear();
    state->selectedPlayAddress = 0;
    state->selectedPlayEntry = {};
    state->selectedPlayFromNmi = false;
    MCS6502Init(&state->cpu, traceRead, traceWrite, state);
    MCS6502Reset(&state->cpu);
    state->phase = TracePhase::Reset;
    runCycles(state, kResetCycles, false);
    if (state->invalidOpcode) return false;

    int lastNmiWrites = state->nmiApuWrites;
    for (int frame = 0; frame < kTraceFrames && !state->invalidOpcode; frame++) {
        state->frame = frame;
        state->phase = TracePhase::Nmi;
        state->callStack.clear();
        const int soundBeforeFrame = state->nmiSoundWrites;
        MCS6502NMI(&state->cpu);
        runCycles(state, kNmiCycleLimit, true);
        const int writesThisNmi = state->nmiApuWrites - lastNmiWrites;
        if (writesThisNmi > 0) {
            state->nmiFramesWithAudio++;
            if (state->firstAudioFrame < 0) {
                state->firstAudioFrame = frame;
                state->detectedRam = state->ram;
                state->detectedApuRegs = state->apuRegs;
                state->detectedApuRegValid = state->apuRegValid;
            }
        }
        if (state->nmiSoundWrites > soundBeforeFrame) {
            state->nmiFramesWithSound++;
        }
        lastNmiWrites = state->nmiApuWrites;
        state->phase = TracePhase::Frame;
        state->callStack.clear();
        runCycles(state, kFrameCycles, false);
    }
    state->detectedRam = state->ram;
    state->detectedApuRegs = state->apuRegs;
    state->detectedApuRegValid = state->apuRegValid;
    return !state->invalidOpcode;
}

void selectPlayRoutine(TraceState* state) {
    if (!state || state->routineStats.empty()) return;
    uint16_t best = 0;
    int bestScore = -1;
    bool bestFromNmi = false;
    for (const auto& item : state->routineStats) {
        const uint16_t address = item.first;
        const RoutineTraceStats& stats = item.second;
        if (address < 0x8000 || !stats.hasEntry) continue;
        const bool nmiCandidate = stats.nmiFramesWithSound >= 2
                && stats.nmiSoundWrites >= 2
                && stats.nmiReturns > 0;
        const bool frameCandidate = stats.frameFramesWithSound >= 1
                && stats.frameSoundWrites >= 2
                && stats.frameReturns > 0;
        if (!nmiCandidate && !frameCandidate) continue;
        const int phaseFrames = nmiCandidate
                ? stats.nmiFramesWithSound
                : stats.frameFramesWithSound;
        const int phaseWrites = nmiCandidate
                ? stats.nmiSoundWrites
                : stats.frameSoundWrites;
        int score = phaseFrames * 100000 + phaseWrites * 100
                + stats.soundWrites - stats.firstDepth;
        if (!nmiCandidate) {
            score -= 250000;
        }
        if (address == state->image.nmiVector) {
            score -= 50000;
        }
        if (score > bestScore) {
            bestScore = score;
            best = address;
            bestFromNmi = nmiCandidate;
        }
    }
    if (best != 0) {
        state->selectedPlayAddress = best;
        state->selectedPlayEntry = state->routineStats[best].entry;
        state->selectedPlayFromNmi = bestFromNmi;
    }
}

void appendByte(std::vector<uint8_t>* out, uint8_t value) {
    out->push_back(value);
}

void appendWord(std::vector<uint8_t>* out, uint16_t value) {
    out->push_back(static_cast<uint8_t>(value & 0xFF));
    out->push_back(static_cast<uint8_t>((value >> 8) & 0xFF));
}

void appendLdaAbsX(std::vector<uint8_t>* out, uint16_t address) {
    appendByte(out, 0xBD);
    appendWord(out, address);
}

void appendStaAbsX(std::vector<uint8_t>* out, uint16_t address) {
    appendByte(out, 0x9D);
    appendWord(out, address);
}

void appendLdaImm(std::vector<uint8_t>* out, uint8_t value) {
    appendByte(out, 0xA9);
    appendByte(out, value);
}

void appendLdxImm(std::vector<uint8_t>* out, uint8_t value) {
    appendByte(out, 0xA2);
    appendByte(out, value);
}

void appendLdxAbs(std::vector<uint8_t>* out, uint16_t address) {
    appendByte(out, 0xAE);
    appendWord(out, address);
}

void appendLdyImm(std::vector<uint8_t>* out, uint8_t value) {
    appendByte(out, 0xA0);
    appendByte(out, value);
}

void appendStxAbs(std::vector<uint8_t>* out, uint16_t address) {
    appendByte(out, 0x8E);
    appendWord(out, address);
}

void appendStaAbs(std::vector<uint8_t>* out, uint16_t address) {
    appendByte(out, 0x8D);
    appendWord(out, address);
}

void appendRestoreCpuSnapshot(std::vector<uint8_t>* out, const CpuSnapshot& snapshot) {
    appendLdaImm(out, snapshot.p);
    appendByte(out, 0x48);  // PHA
    appendByte(out, 0x28);  // PLP
    appendLdaImm(out, snapshot.a);
    appendLdxImm(out, snapshot.x);
    appendLdyImm(out, snapshot.y);
}

void appendCallSelectedPlay(std::vector<uint8_t>* out, const TraceState& state) {
    constexpr uint16_t kSavedSpAddress = kRamSnapshotAddress - 1;
    appendByte(out, 0xBA);  // TSX
    appendStxAbs(out, kSavedSpAddress);
    appendLdxImm(out, state.selectedPlayEntry.sp);
    appendByte(out, 0x9A);  // TXS
    appendRestoreCpuSnapshot(out, state.selectedPlayEntry);
    appendByte(out, 0x20);  // JSR selected clean-room Play routine
    appendWord(out, state.selectedPlayAddress);
    appendLdaImm(out, static_cast<uint8_t>((kWrapperLoad - 1) & 0xFF));
    appendStaAbs(out, 0x01FE);
    appendLdaImm(out, static_cast<uint8_t>(((kWrapperLoad - 1) >> 8) & 0xFF));
    appendStaAbs(out, 0x01FF);
    appendLdxAbs(out, kSavedSpAddress);
    appendByte(out, 0x9A);  // TXS
    appendByte(out, 0x60);
}

void patchRelative(std::vector<uint8_t>* out, size_t branchOffset, uint16_t branchPc,
                   uint16_t targetPc) {
    const int relative = static_cast<int>(targetPc) - static_cast<int>(branchPc + 2);
    (*out)[branchOffset] = static_cast<uint8_t>(relative & 0xFF);
}

void appendMapper1SerialWrite(std::vector<uint8_t>* out, uint16_t address, uint8_t value) {
    for (int i = 0; i < 5; i++) {
        appendLdaImm(out, static_cast<uint8_t>((value >> i) & 0x01));
        appendStaAbs(out, address);
    }
}

void appendMapperRestore(std::vector<uint8_t>* out, const TraceState& state) {
    if (!out) return;
    switch (state.image.mapper) {
        case 1: {
            appendLdaImm(out, 0x80);
            appendStaAbs(out, 0x8000);
            appendMapper1SerialWrite(out, 0x8000, state.mapper1Control);
            const uint8_t prg = state.mapper1Prg != 0
                    ? state.mapper1Prg
                    : static_cast<uint8_t>(state.firstAudioPrgBank16 & 0x0F);
            appendMapper1SerialWrite(out, 0xE000, prg);
            break;
        }
        case 2:
            appendLdaImm(out, static_cast<uint8_t>(state.firstAudioPrgBank16 & 0xFF));
            appendStaAbs(out, 0x8000);
            break;
        case 4:
            appendLdaImm(out, static_cast<uint8_t>(0x06 | (state.mapper4BankSelect & 0x40)));
            appendStaAbs(out, 0x8000);
            appendLdaImm(out, state.mapper4Regs[6]);
            appendStaAbs(out, 0x8001);
            appendLdaImm(out, static_cast<uint8_t>(0x07 | (state.mapper4BankSelect & 0x40)));
            appendStaAbs(out, 0x8000);
            appendLdaImm(out, state.mapper4Regs[7]);
            appendStaAbs(out, 0x8001);
            appendLdaImm(out, state.mapper4BankSelect);
            appendStaAbs(out, 0x8000);
            break;
        case 7:
            appendLdaImm(out, static_cast<uint8_t>(state.firstAudioPrgBank32 & 0x07));
            appendStaAbs(out, 0x8000);
            break;
        case 66:
            appendLdaImm(out, static_cast<uint8_t>((state.firstAudioPrgBank32 & 0x03) << 4));
            appendStaAbs(out, 0x8000);
            break;
        default:
            break;
    }
}

void appendPrgRange(std::vector<uint8_t>* payload, const NesImage& image,
                    int offset, int length) {
    if (!payload || length <= 0 || image.prg.empty()) return;
    for (int i = 0; i < length; i++) {
        const int source = offset + i;
        payload->push_back(source >= 0 && source < static_cast<int>(image.prg.size())
                ? image.prg[source]
                : 0);
    }
}

void appendPrg16(std::vector<uint8_t>* payload, const NesImage& image, int bank16) {
    appendPrgRange(payload, image, prgBankOffset(image, bank16, 0), 0x4000);
}

void appendPrg32(std::vector<uint8_t>* payload, const NesImage& image, int bank32) {
    appendPrgRange(payload, image, prgBank32Offset(image, bank32, 0), 0x8000);
}

void appendPrg8(std::vector<uint8_t>* payload, const NesImage& image, int bank8) {
    appendPrgRange(payload, image, prgBank8Offset(image, bank8, 0), 0x2000);
}

void appendMappedPrgWindow(std::vector<uint8_t>* payload, const TraceState& state) {
    const NesImage& image = state.image;
    if (image.mapper == 1 || image.mapper == 2 || image.mapper == 3
            || image.mapper == 4 || image.mapper == 7 || image.mapper == 66) {
        payload->insert(payload->end(), image.prg.begin(), image.prg.end());
        return;
    }
    if (image.mapper == 1 && image.prgBanks > 1) {
        const int mode = (state.mapper1Control >> 2) & 0x03;
        const int prg = state.mapper1Prg & 0x0F;
        if (mode <= 1) {
            appendPrg32(payload, image, prg >> 1);
        } else if (mode == 2) {
            appendPrg16(payload, image, 0);
            appendPrg16(payload, image, prg);
        } else {
            appendPrg16(payload, image, prg);
            appendPrg16(payload, image, image.prgBanks - 1);
        }
    } else if (image.mapper == 2 && image.prgBanks > 1) {
        const int playBank = std::clamp(state.firstAudioPrgBank16, 0, image.prgBanks - 1);
        appendPrg16(payload, image, playBank);
        appendPrg16(payload, image, image.prgBanks - 1);
    } else if (image.mapper == 4 && image.prgBanks > 1) {
        const int last8 = image.prgBanks * 2 - 1;
        const int secondLast8 = std::max(0, last8 - 1);
        const bool prgMode = (state.mapper4BankSelect & 0x40) != 0;
        appendPrg8(payload, image, prgMode ? secondLast8 : (state.mapper4Regs[6] & 0x3F));
        appendPrg8(payload, image, state.mapper4Regs[7] & 0x3F);
        appendPrg8(payload, image, prgMode ? (state.mapper4Regs[6] & 0x3F) : secondLast8);
        appendPrg8(payload, image, last8);
    } else if ((image.mapper == 7 || image.mapper == 66) && image.prgBanks > 1) {
        appendPrg32(payload, image, state.firstAudioPrgBank32);
    } else if (image.prg.size() == 16 * 1024) {
        payload->insert(payload->end(), image.prg.begin(), image.prg.end());
        payload->insert(payload->end(), image.prg.begin(), image.prg.end());
    } else if (image.prg.size() >= 32 * 1024) {
        payload->insert(payload->end(), image.prg.begin(), image.prg.begin() + 32 * 1024);
    } else {
        payload->insert(payload->end(), image.prg.begin(), image.prg.end());
        while (payload->size() < 0x8000) {
            appendByte(payload, 0);
        }
    }
}

std::vector<uint8_t> buildWrapperPayload(const TraceState& state) {
    std::vector<uint8_t> payload;
    payload.reserve(0x9000);

    if (state.image.directSongMode) {
        appendByte(&payload, 0xAA);  // TAX, NSF A is zero-based track index.
        appendMapperRestore(&payload, state);
        appendByte(&payload, 0xBD);  // LDA songTable,X
        appendWord(&payload, kDirectSongTableAddress);
        appendByte(&payload, 0x20);  // JSR init
        appendWord(&payload, state.image.directInitAddress);
        appendByte(&payload, 0xA9);
        appendByte(&payload, 0x00);
        appendByte(&payload, 0x85);  // STA $25
        appendByte(&payload, 0x25);
        appendByte(&payload, 0xA9);  // LDA #$FF
        appendByte(&payload, 0xFF);
        appendByte(&payload, 0x8D);
        appendWord(&payload, 0x019B);
        appendByte(&payload, 0xA9);  // LDA #$0F
        appendByte(&payload, 0x0F);
        appendByte(&payload, 0x8D);
        appendWord(&payload, 0x4015);
        appendByte(&payload, 0x60);
    } else {
        appendMapperRestore(&payload, state);
        appendByte(&payload, 0xA2);  // LDX #$00
        appendByte(&payload, 0x00);
        const uint16_t copyLoop = static_cast<uint16_t>(kWrapperLoad + payload.size());
        const int ramPagesToCopy[] = {0, 2, 3, 4, 5, 6, 7};
        for (int page : ramPagesToCopy) {
            appendLdaAbsX(&payload, static_cast<uint16_t>(kRamSnapshotAddress + page * 0x100));
            appendStaAbsX(&payload, static_cast<uint16_t>(page * 0x100));
        }
        appendByte(&payload, 0xE8);  // INX
        appendByte(&payload, 0xD0);  // BNE copyLoop
        const size_t branchOffset = payload.size();
        appendByte(&payload, 0x00);
        patchRelative(&payload, branchOffset,
                      static_cast<uint16_t>(kWrapperLoad + branchOffset - 1), copyLoop);
        appendByte(&payload, 0xA9);  // LDA #$0F
        appendByte(&payload, 0x0F);
        appendByte(&payload, 0x8D);  // STA $4015
        appendWord(&payload, 0x4015);
        for (int reg = 0; reg <= 0x17; reg++) {
            if (!state.detectedApuRegValid[reg] || reg == 0x14 || reg == 0x16) continue;
            if (reg == 0x15) continue;
            appendByte(&payload, 0xA9);
            appendByte(&payload, state.detectedApuRegs[reg]);
            appendByte(&payload, 0x8D);
            appendWord(&payload, static_cast<uint16_t>(0x4000 + reg));
        }
        if (state.detectedApuRegValid[0x15]) {
            appendByte(&payload, 0xA9);
            appendByte(&payload, state.detectedApuRegs[0x15]);
            appendByte(&payload, 0x8D);
            appendWord(&payload, 0x4015);
        }
        appendByte(&payload, 0x60);  // RTS
    }

    while (payload.size() < static_cast<size_t>(kPlayAddress - kWrapperLoad)) {
        appendByte(&payload, 0xEA);
    }

    if (state.image.directSongMode) {
        appendByte(&payload, 0x20);  // JSR play
        appendWord(&payload, state.image.directPlayAddress);
        appendByte(&payload, 0x60);
        while (payload.size() < static_cast<size_t>(kDirectSongTableAddress - kWrapperLoad)) {
            appendByte(&payload, 0xEA);
        }
        payload.insert(payload.end(), state.image.directSongs.begin(), state.image.directSongs.end());
    } else if (state.selectedPlayAddress >= 0x8000) {
        appendMapperRestore(&payload, state);
        appendCallSelectedPlay(&payload, state);
    } else {
        const uint16_t afterRti = static_cast<uint16_t>(kPlayAddress + 10);
        appendByte(&payload, 0xA9);  // LDA #>afterRti
        appendByte(&payload, static_cast<uint8_t>((afterRti >> 8) & 0xFF));
        appendByte(&payload, 0x48);  // PHA
        appendByte(&payload, 0xA9);  // LDA #<afterRti
        appendByte(&payload, static_cast<uint8_t>(afterRti & 0xFF));
        appendByte(&payload, 0x48);  // PHA
        appendByte(&payload, 0x08);  // PHP
        appendByte(&payload, 0x4C);  // JMP NMI
        appendWord(&payload, state.image.nmiVector);
        appendByte(&payload, 0x60);  // RTS after fake RTI
    }

    while (payload.size() < static_cast<size_t>(kRamSnapshotAddress - kWrapperLoad)) {
        appendByte(&payload, 0xEA);
    }
    payload.insert(payload.end(), state.detectedRam.begin(), state.detectedRam.end());

    const size_t prgStartOffset = 0x8000 - kWrapperLoad;
    while (payload.size() < prgStartOffset) {
        appendByte(&payload, 0x00);
    }
    appendMappedPrgWindow(&payload, state);
    return payload;
}

void writeAsciiPadded(std::vector<uint8_t>* bytes, size_t offset, size_t length,
                      const char* text) {
    for (size_t i = 0; i < length; i++) {
        (*bytes)[offset + i] = 0;
    }
    if (!text) return;
    for (size_t i = 0; i < length && text[i]; i++) {
        const unsigned char ch = static_cast<unsigned char>(text[i]);
        (*bytes)[offset + i] = (ch >= 0x20 && ch < 0x7F) ? ch : '_';
    }
}

std::vector<uint8_t> buildNsf(const TraceState& state, const char* title) {
    std::vector<uint8_t> payload = buildWrapperPayload(state);
    std::vector<uint8_t> nsf(128, 0);
    nsf[0] = 'N';
    nsf[1] = 'E';
    nsf[2] = 'S';
    nsf[3] = 'M';
    nsf[4] = 0x1A;
    nsf[5] = 1;
    nsf[6] = state.image.directSongMode && !state.image.directSongs.empty()
            ? static_cast<uint8_t>(std::min<size_t>(255, state.image.directSongs.size()))
            : 1;
    nsf[7] = 1;
    nsf[8] = static_cast<uint8_t>(kWrapperLoad & 0xFF);
    nsf[9] = static_cast<uint8_t>((kWrapperLoad >> 8) & 0xFF);
    nsf[10] = static_cast<uint8_t>(kInitAddress & 0xFF);
    nsf[11] = static_cast<uint8_t>((kInitAddress >> 8) & 0xFF);
    nsf[12] = static_cast<uint8_t>(kPlayAddress & 0xFF);
    nsf[13] = static_cast<uint8_t>((kPlayAddress >> 8) & 0xFF);
    writeAsciiPadded(&nsf, 0x0E, 32, title ? title : "NES Clean Room Rip");
    writeAsciiPadded(&nsf, 0x2E, 32, "Clean Room Trace");
    writeAsciiPadded(&nsf, 0x4E, 32, "BBK APU Player");
    nsf[0x6E] = 0x1A;  // 16666 us, close to NTSC frame cadence.
    nsf[0x6F] = 0x41;
    for (int i = 0; i < 8; i++) {
        nsf[0x70 + i] = static_cast<uint8_t>(3 + i);
    }
    nsf[0x7C] = 'B';
    nsf[0x7D] = 'R';
    nsf[0x7E] = static_cast<uint8_t>(state.image.mapper & 0xFF);
    nsf[0x7F] = static_cast<uint8_t>(state.image.prgBanks & 0xFF);
    nsf.insert(nsf.end(), payload.begin(), payload.end());
    return nsf;
}

std::string phaseName(TracePhase phase) {
    switch (phase) {
        case TracePhase::Reset:
            return "RESET";
        case TracePhase::Nmi:
            return "NMI";
        default:
            return "FRAME";
    }
}

std::string buildReport(const TraceState& state, bool generated) {
    char head[320];
    std::snprintf(head, sizeof(head),
                  "trace %s; mapper=%d; prg=%dKB; reset=$%04X; nmi=$%04X; "
                  "apu=%d sound=%d reset=%d/%d nmi=%d/%d frame=%d/%d; "
                  "audioFrames=%d soundFrames=%d firstFrame=%d; bank=%d%s%s",
                  state.invalidOpcode ? "invalid" : "ok",
                  state.image.mapper,
                  state.image.prgBanks * 16,
                  state.image.resetVector,
                  state.image.nmiVector,
                  state.apuWrites,
                  state.soundWrites,
                  state.resetApuWrites,
                  state.resetSoundWrites,
                  state.nmiApuWrites,
                  state.nmiSoundWrites,
                  state.frameApuWrites,
                  state.frameSoundWrites,
                  state.nmiFramesWithAudio,
                  state.nmiFramesWithSound,
                  state.firstAudioFrame,
                  state.firstAudioPrgBank16,
                  state.image.dirtyHeaderFixed ? "; dirtyHeaderFixed=DiskDude" : "",
                  state.image.directSongMode
                          ? ("; directProfile=" + state.image.directProfileName).c_str()
                          : "");
    std::string report = head;
    if (state.image.directSongMode) {
        char direct[80];
        std::snprintf(direct, sizeof(direct), "; directTracks=%d",
                      static_cast<int>(state.image.directSongs.size()));
        report += direct;
    }
    if (state.selectedPlayAddress >= 0x8000) {
        const auto statsIt = state.routineStats.find(state.selectedPlayAddress);
        char play[160];
        if (statsIt != state.routineStats.end()) {
            const RoutineTraceStats& stats = statsIt->second;
            std::snprintf(play, sizeof(play),
                          "; play=$%04X/%s nmi=%d/%d r%d frame=%d/%d r%d",
                          state.selectedPlayAddress,
                          state.selectedPlayFromNmi ? "nmi" : "frame",
                          stats.nmiSoundWrites, stats.nmiFramesWithSound,
                          stats.nmiReturns,
                          stats.frameSoundWrites, stats.frameFramesWithSound,
                          stats.frameReturns);
        } else {
            std::snprintf(play, sizeof(play), "; play=$%04X",
                          state.selectedPlayAddress);
        }
        report += play;
    }
    if (state.invalidOpcode) {
        char invalid[64];
        std::snprintf(invalid, sizeof(invalid), "; invalidPc=$%04X", state.invalidPc);
        report += invalid;
    }
    if (!state.events.empty()) {
        report += "; samples=";
        const int count = std::min(6, static_cast<int>(state.events.size()));
        for (int i = 0; i < count; i++) {
            const ApuWriteEvent& event = state.events[i];
            char item[80];
            std::snprintf(item, sizeof(item), "%s:$%04X->$%04X=#%02X@%d",
                          phaseName(event.phase).c_str(),
                          event.pc, event.address, event.value, event.frame);
            if (i > 0) report += ",";
            report += item;
        }
    }
    report += generated ? "; nsf=generated" : "; nsf=not-generated";
    return report;
}

void copyReport(const std::string& report, char* out, int outBytes) {
    if (!out || outBytes <= 0) return;
    const int copy = std::min(outBytes - 1, static_cast<int>(report.size()));
    if (copy > 0) {
        std::copy(report.begin(), report.begin() + copy, out);
    }
    out[copy] = '\0';
}

bool canGenerateNsf(const TraceState& state) {
    if (state.image.directSongMode) {
        return !state.invalidOpcode
                && state.image.mapper == 2
                && state.image.prgBanks >= 2
                && !state.image.directSongs.empty()
                && state.image.directInitAddress >= 0x8000
                && state.image.directPlayAddress >= 0x8000;
    }
    if (state.invalidOpcode
            || state.image.nmiVector < 0x8000
            || state.image.resetVector < 0x8000
            || state.selectedPlayAddress < 0x8000) {
        return false;
    }
    const auto statsIt = state.routineStats.find(state.selectedPlayAddress);
    if (statsIt == state.routineStats.end()) return false;
    const RoutineTraceStats& stats = statsIt->second;
    const bool stableNmiPlay = stats.nmiFramesWithSound >= 2
            && stats.nmiSoundWrites >= 2
            && stats.nmiReturns > 0;
    const bool framePlay = stats.frameFramesWithSound >= 1
            && stats.frameSoundWrites >= 2
            && stats.frameReturns > 0;
    if (!stableNmiPlay && !framePlay) return false;
    if (state.image.mapper == 0) {
        return true;
    }
    if (state.image.mapper == 2) {
        return state.image.prgBanks >= 2;
    }
    if (state.image.mapper == 1 || state.image.mapper == 3
            || state.image.mapper == 4 || state.image.mapper == 7
            || state.image.mapper == 66) {
        return state.image.prgBanks >= 1;
    }
    return false;
}

bool isTraceMapperSupported(int mapper) {
    switch (mapper) {
        case 0:
        case 1:
        case 2:
        case 3:
        case 4:
        case 7:
        case 66:
            return true;
        default:
            return false;
    }
}

}  // namespace

extern "C" int bbk_nes_nsf_rip_path(const char* nes_path, const char* nsf_output_path,
                                    char* report, int report_bytes) {
    TraceState state;
    std::string error;
    if (!parseNesImage(nes_path, &state.image, &error)) {
        const std::string message = "NES rip parse failed: " + error;
        setLastError(message);
        copyReport(message, report, report_bytes);
        return 0;
    }
    if (!isTraceMapperSupported(state.image.mapper)) {
        char message[160];
        std::snprintf(message, sizeof(message),
                      "trace pending; mapper=%d is not implemented by clean-room runner yet",
                      state.image.mapper);
        setLastError(message);
        copyReport(message, report, report_bytes);
        return 0;
    }

    runTrace(&state);
    selectPlayRoutine(&state);
    const bool generated = canGenerateNsf(state);
    const std::string traceReport = buildReport(state, generated);
    if (!generated) {
        setLastError(traceReport);
        copyReport(traceReport, report, report_bytes);
        return 0;
    }

    std::vector<uint8_t> nsf = buildNsf(state, "NES Clean Room Rip");
    if (!writeFile(nsf_output_path, nsf)) {
        const std::string message = traceReport + "; write failed";
        setLastError(message);
        copyReport(message, report, report_bytes);
        return 0;
    }
    setLastError(traceReport);
    copyReport(traceReport, report, report_bytes);
    return 1;
}

extern "C" const char* bbk_nes_nsf_last_error(void) {
    static thread_local std::string lastError;
    std::lock_guard<std::mutex> lock(g_error_mutex);
    lastError = g_last_error;
    return lastError.c_str();
}
