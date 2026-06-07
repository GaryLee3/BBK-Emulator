#!/usr/bin/env python3
"""Explore and generate BBK LPC D6 streams.

The emulator's D6 decoder expects hardware bytes, then bit-reverses each byte
before reading the LPC bitstream. SDOS resources appear to store the logical
bitstream form, so this tool keeps streams in that easier-to-read form and lets
`tools/lpc_d6_decode.c` reverse bytes before feeding the decoder.
"""

from __future__ import annotations

import argparse
import json
import math
import re
import struct
import wave
from dataclasses import dataclass
from pathlib import Path


DEFAULT_IMG = Path("app/src/main/assets/bbk-img-pack/8位机课堂-6502与红白机硬核原理解析.IMG")
SECTOR_SIZE = 512


@dataclass
class ResEntry:
    name: str
    offset: int
    next_offset: int

    @property
    def size(self) -> int:
        return self.next_offset - self.offset


@dataclass
class LpcCandidate:
    name: str
    resource: str
    offset: int
    logical: bytes
    frames: int
    nonzero: int
    voiced: int


class BitReader:
    def __init__(self, data: bytes) -> None:
        self.data = data
        self.bit_pos = 0

    def get(self, count: int) -> int:
        value = 0
        for _ in range(count):
            byte_pos = self.bit_pos // 8
            if byte_pos >= len(self.data):
                raise EOFError
            bit = 7 - (self.bit_pos % 8)
            value = (value << 1) | ((self.data[byte_pos] >> bit) & 1)
            self.bit_pos += 1
        return value


class BitWriter:
    def __init__(self) -> None:
        self.bits: list[int] = []

    def put(self, value: int, count: int) -> None:
        for bit in range(count - 1, -1, -1):
            self.bits.append((value >> bit) & 1)

    def bytes(self) -> bytes:
        out = bytearray((len(self.bits) + 7) // 8)
        for index, value in enumerate(self.bits):
            if value:
                out[index // 8] |= 1 << (7 - (index % 8))
        return bytes(out)


def bit_reverse(value: int) -> int:
    value = ((value >> 4) | (value << 4)) & 0xFF
    value = ((value & 0xCC) >> 2) | ((value & 0x33) << 2)
    value = ((value & 0xAA) >> 1) | ((value & 0x55) << 1)
    return value


def root_name(name: str, ext: str) -> bytes:
    return name.upper().encode("ascii").ljust(8, b" ")[:8] + ext.upper().encode("ascii").ljust(3, b" ")[:3]


def get_fat12(fat: bytes, cluster: int) -> int:
    offset = cluster + cluster // 2
    if cluster & 1:
        return ((fat[offset] >> 4) | (fat[offset + 1] << 4)) & 0xFFF
    return (fat[offset] | ((fat[offset + 1] & 0x0F) << 8)) & 0xFFF


def fat_geometry(image: bytes) -> tuple[int, int, int, int, int, int, int, int, int]:
    bps = image[11] | (image[12] << 8)
    spc = image[13]
    reserved = image[14] | (image[15] << 8)
    fat_count = image[16]
    root_entries = image[17] | (image[18] << 8)
    total_sectors = image[19] | (image[20] << 8)
    spf = image[22] | (image[23] << 8)
    root_offset = (reserved + fat_count * spf) * bps
    root_size = ((root_entries * 32 + bps - 1) // bps) * bps
    data_offset = root_offset + root_size
    return bps, spc, reserved, fat_count, root_entries, total_sectors, spf, root_offset, data_offset


def extract_file(image: bytes, name: str, ext: str) -> tuple[bytes, int]:
    bps, spc, reserved, _fat_count, root_entries, _total, spf, root_offset, data_offset = fat_geometry(image)
    if bps != SECTOR_SIZE:
        raise RuntimeError(f"unsupported sector size: {bps}")
    cluster_size = spc * bps
    fat_offset = reserved * bps
    fat = image[fat_offset : fat_offset + spf * bps]
    target = root_name(name, ext)

    for index in range(root_entries):
        off = root_offset + index * 32
        first = image[off]
        if first == 0x00:
            break
        if first == 0xE5:
            continue
        if bytes(image[off : off + 11]) != target:
            continue

        attr = image[off + 11]
        cluster = image[off + 26] | (image[off + 27] << 8)
        size = int.from_bytes(image[off + 28 : off + 32], "little")
        out = bytearray()
        while 2 <= cluster < 0xFF8:
            data_off = data_offset + (cluster - 2) * cluster_size
            out.extend(image[data_off : data_off + cluster_size])
            cluster = get_fat12(fat, cluster)
        return bytes(out[:size]), attr
    raise FileNotFoundError(f"{name}.{ext}")


def load_res(img_path: Path) -> tuple[bytes, str]:
    image = img_path.read_bytes()
    res, _attr = extract_file(image, "SDOS", "RES")
    dsp, _attr = extract_file(image, "SDOS", "DSP")
    return res, dsp.decode("gbk", "replace")


def parse_res_entries(res: bytes) -> list[ResEntry]:
    raw: list[tuple[str, int]] = []
    for off in range(0, min(4096, len(res)), 16):
        name_bytes = res[off : off + 12].split(b"\0", 1)[0]
        if not name_bytes:
            break
        if any(byte < 32 or byte > 126 for byte in name_bytes):
            break
        name = name_bytes.decode("ascii", "replace")
        offset = int.from_bytes(res[off + 13 : off + 16], "little")
        if offset <= 0 or offset >= len(res):
            break
        raw.append((name, offset))

    sorted_offsets = sorted({offset for _name, offset in raw} | {len(res)})
    entries: list[ResEntry] = []
    for name, offset in raw:
        next_offset = min(candidate for candidate in sorted_offsets if candidate > offset)
        entries.append(ResEntry(name, offset, next_offset))
    return entries


def parse_speaks(dsp: str) -> dict[str, list[int]]:
    result: dict[str, list[int]] = {}
    for src, word in re.findall(r'<speak\s+src="([^"]+)",word=(\d+)>', dsp):
        result.setdefault(src, []).append(int(word))
    return result


def parse_lpc_logical(data: bytes, *, max_frames: int = 1000) -> dict[str, object]:
    reader = BitReader(data)
    frames: list[dict[str, int]] = []
    try:
        magic = reader.get(8)
        if magic != 0x6B:
            return {"magic": magic, "status": "bad_magic", "frames": frames, "bits": reader.bit_pos}
        while len(frames) < max_frames:
            energy = reader.get(4)
            if energy == 15:
                return {"magic": magic, "status": "eos", "frames": frames, "bits": reader.bit_pos}
            if energy == 0:
                frames.append({"energy": energy, "repeat": 0, "pitch": 0})
                continue
            repeat = reader.get(1)
            pitch = reader.get(7)
            frame = {"energy": energy, "repeat": repeat, "pitch": pitch}
            if not repeat:
                frame["k1"] = reader.get(6)
                frame["k2"] = reader.get(6)
                frame["k3"] = reader.get(5)
                frame["k4"] = reader.get(5)
                if pitch:
                    frame["k5"] = reader.get(4)
                    frame["k6"] = reader.get(4)
                    frame["k7"] = reader.get(4)
                    frame["k8"] = reader.get(3)
                    frame["k9"] = reader.get(3)
                    frame["k10"] = reader.get(3)
            frames.append(frame)
        return {"magic": magic, "status": "max_frames", "frames": frames, "bits": reader.bit_pos}
    except EOFError:
        return {"magic": 0x6B, "status": "eof", "frames": frames, "bits": reader.bit_pos}


def emit_lpc_frame(writer: BitWriter, frame: dict[str, int]) -> None:
    energy = frame.get("energy", 0)
    writer.put(energy, 4)
    if energy == 0 or energy == 15:
        return

    repeat = frame.get("repeat", 0)
    pitch = frame.get("pitch", 0)
    writer.put(repeat, 1)
    writer.put(pitch, 7)
    if repeat:
        return

    writer.put(frame["k1"], 6)
    writer.put(frame["k2"], 6)
    writer.put(frame["k3"], 5)
    writer.put(frame["k4"], 5)
    if pitch:
        writer.put(frame["k5"], 4)
        writer.put(frame["k6"], 4)
        writer.put(frame["k7"], 4)
        writer.put(frame["k8"], 3)
        writer.put(frame["k9"], 3)
        writer.put(frame["k10"], 3)


def frames_from_stream(logical: bytes) -> list[dict[str, int]]:
    parsed = parse_lpc_logical(logical)
    if parsed["status"] != "eos":
        raise ValueError(f"LPC stream did not end cleanly: {parsed['status']}")
    frames = parsed["frames"]
    if not isinstance(frames, list):
        raise ValueError("bad frame list")
    return [dict(frame) for frame in frames if isinstance(frame, dict)]


def stream_from_frames(frames: list[dict[str, int]]) -> bytes:
    writer = BitWriter()
    writer.put(0x6B, 8)
    for frame in frames:
        emit_lpc_frame(writer, frame)
    writer.put(15, 4)
    return writer.bytes()


def silence_frames(count: int) -> list[dict[str, int]]:
    return [{"energy": 0, "repeat": 0, "pitch": 0} for _ in range(max(0, count))]


def build_phrase_stream(words: list[bytes], *, pause_frames: int = 3) -> bytes:
    """Pack several logical word streams into one byte-aligned D6 utterance.

    The TSP50Cxx design manual describes SPEAK as a table-driven word/phrase
    indirection layer, while the BBK emulator receives a byte FIFO at FF18.
    Repacking frames here preserves bit alignment across word boundaries.
    """
    frames: list[dict[str, int]] = []
    for index, word in enumerate(words):
        if index:
            frames.extend(silence_frames(pause_frames))
        frames.extend(frames_from_stream(word))
    return stream_from_frames(frames)


def find_lpc_candidates(block: bytes) -> list[dict[str, object]]:
    candidates: list[dict[str, object]] = []
    for offset, value in enumerate(block):
        if value != 0x6B:
            continue
        parsed = parse_lpc_logical(block[offset:])
        frames = parsed["frames"]
        if not isinstance(frames, list):
            continue
        voiced = sum(1 for frame in frames if isinstance(frame, dict) and frame.get("pitch", 0))
        nonzero = sum(1 for frame in frames if isinstance(frame, dict) and frame.get("energy", 0))
        candidates.append({
            "offset": offset,
            "status": parsed["status"],
            "frames": len(frames),
            "bytes": (int(parsed["bits"]) + 7) // 8,
            "nonzero": nonzero,
            "voiced": voiced,
        })
    return candidates


def load_lpc_candidates(
    img_path: Path,
    resource_names: list[str],
    *,
    min_frames: int = 20,
    include_silent: bool = False,
) -> list[LpcCandidate]:
    res, _dsp = load_res(img_path)
    entries = {entry.name: entry for entry in parse_res_entries(res)}
    loaded: list[LpcCandidate] = []
    for resource_name in resource_names:
        entry = entries.get(resource_name)
        if not entry:
            continue
        block = res[entry.offset : entry.next_offset]
        good_index = 0
        for candidate in find_lpc_candidates(block):
            if candidate["status"] != "eos":
                continue
            if int(candidate["frames"]) < min_frames:
                continue
            if not include_silent and int(candidate["nonzero"]) == 0:
                continue
            offset = int(candidate["offset"])
            size = int(candidate["bytes"])
            loaded.append(LpcCandidate(
                name=f"{resource_name}_{good_index}",
                resource=resource_name,
                offset=offset,
                logical=block[offset : offset + size],
                frames=int(candidate["frames"]),
                nonzero=int(candidate["nonzero"]),
                voiced=int(candidate["voiced"]),
            ))
            good_index += 1
    return loaded


LPC_SAMPLE_RATE = 10000
LPC_FRAME_SAMPLES = 200
LPC_WAV_MAX_SECONDS = 20
LPC_ORDER = 10

LPC_PITCH_TABLE = [
    0x0000, 0x0100, 0x0104, 0x0108, 0x0110, 0x0114, 0x0118, 0x011C,
    0x0124, 0x0128, 0x012C, 0x0134, 0x0138, 0x0140, 0x0144, 0x014C,
    0x0150, 0x0158, 0x015C, 0x0164, 0x016C, 0x0170, 0x0178, 0x0180,
    0x0184, 0x018C, 0x0194, 0x019C, 0x01A4, 0x01AC, 0x01B4, 0x01BC,
    0x01C4, 0x01CC, 0x01D4, 0x01DC, 0x01E4, 0x01F0, 0x01F8, 0x0200,
    0x020C, 0x0214, 0x021C, 0x0228, 0x0230, 0x023C, 0x0248, 0x0250,
    0x025C, 0x0268, 0x0274, 0x0280, 0x028C, 0x0298, 0x02A4, 0x02B0,
    0x02BC, 0x02C8, 0x02D4, 0x02E4, 0x02F0, 0x0300, 0x030C, 0x031C,
    0x0328, 0x0338, 0x0348, 0x0358, 0x0368, 0x0378, 0x0388, 0x0398,
    0x03A8, 0x03BC, 0x03CC, 0x03DC, 0x03F0, 0x0404, 0x0414, 0x0428,
    0x043C, 0x0450, 0x0464, 0x0478, 0x0490, 0x04A4, 0x04BC, 0x04D0,
    0x04E8, 0x0500, 0x0514, 0x052C, 0x0548, 0x0560, 0x0578, 0x0594,
    0x05AC, 0x05C8, 0x05E4, 0x0600, 0x061C, 0x0638, 0x0654, 0x0674,
    0x0690, 0x06B0, 0x06D0, 0x06F0, 0x0710, 0x0734, 0x0754, 0x0778,
    0x079C, 0x07C0, 0x07E4, 0x0808, 0x082C, 0x0854, 0x087C, 0x08A4,
    0x08CC, 0x08F8, 0x0920, 0x094C, 0x0978, 0x09A4, 0x09D0, 0x0A00,
]

LPC_K_TABLES_HEX = [
    [
        0x8100, 0x8240, 0x8340, 0x8480, 0x85C0, 0x8700, 0x8840, 0x89C0,
        0x8B40, 0x8CC0, 0x8E40, 0x9000, 0x91C0, 0x9380, 0x9580, 0x9740,
        0x9980, 0x9B80, 0x9D80, 0x9FC0, 0xA200, 0xA440, 0xA6C0, 0xA940,
        0xAB80, 0xAE00, 0xB0C0, 0xB380, 0xB640, 0xB900, 0xBC00, 0xBF40,
        0xC240, 0xC580, 0xC8C0, 0xCC40, 0xCFC0, 0xD380, 0xD780, 0xDB40,
        0xDF40, 0xE380, 0xE7C0, 0xEC00, 0xF040, 0xF4C0, 0xF9C0, 0xFEC0,
        0x0440, 0x09C0, 0x0F40, 0x1580, 0x1C80, 0x2380, 0x2AC0, 0x3280,
        0x3A80, 0x42C0, 0x4B80, 0x5400, 0x5C40, 0x6500, 0x6E00, 0x7880,
    ],
    [
        0x8A00, 0x9800, 0xA3C0, 0xADC0, 0xB480, 0xBA80, 0xC000, 0xC500,
        0xC9C0, 0xCE40, 0xD2C0, 0xD6C0, 0xDAC0, 0xDE80, 0xE200, 0xE5C0,
        0xE940, 0xECC0, 0xF000, 0xF340, 0xF680, 0xF9C0, 0xFD00, 0x0000,
        0x0340, 0x0640, 0x0940, 0x0C40, 0x0F40, 0x1280, 0x1580, 0x1880,
        0x1B80, 0x1E80, 0x2180, 0x24C0, 0x27C0, 0x2AC0, 0x2DC0, 0x30C0,
        0x3400, 0x3700, 0x3A40, 0x3D00, 0x4000, 0x4300, 0x4600, 0x4900,
        0x4C00, 0x4F40, 0x5240, 0x5540, 0x5840, 0x5B40, 0x5E00, 0x6100,
        0x63C0, 0x6680, 0x6940, 0x6C00, 0x6F00, 0x7200, 0x7640, 0x7C00,
    ],
    [
        0x8B00, 0x9A00, 0xA200, 0xA900, 0xAF00, 0xB500, 0xBB00, 0xC000,
        0xC500, 0xCA00, 0xCF00, 0xD400, 0xD900, 0xDE00, 0xE200, 0xE700,
        0xEC00, 0xF100, 0xF600, 0xFB00, 0x0100, 0x0700, 0x0D00, 0x1400,
        0x1A00, 0x2200, 0x2900, 0x3200, 0x3B00, 0x4500, 0x5300, 0x6D00,
    ],
    [
        0x9400, 0xB000, 0xC200, 0xCB00, 0xD300, 0xD900, 0xDF00, 0xE500,
        0xEA00, 0xEF00, 0xF400, 0xF900, 0xFE00, 0x0300, 0x0700, 0x0C00,
        0x1100, 0x1500, 0x1A00, 0x1F00, 0x2400, 0x2900, 0x2E00, 0x3300,
        0x3800, 0x3E00, 0x4400, 0x4B00, 0x5300, 0x5A00, 0x6400, 0x7400,
    ],
    [
        0xA300, 0xC500, 0xD400, 0xE000, 0xEA00, 0xF300, 0xFC00, 0x0400,
        0x0C00, 0x1500, 0x1E00, 0x2700, 0x3100, 0x3D00, 0x4C00, 0x6600,
    ],
    [
        0xAA00, 0xD700, 0xE700, 0xF200, 0xFC00, 0x0500, 0x0D00, 0x1400,
        0x1C00, 0x2400, 0x2D00, 0x3600, 0x4000, 0x4A00, 0x5500, 0x6A00,
    ],
    [
        0xA300, 0xC800, 0xD700, 0xE300, 0xED00, 0xF500, 0xFD00, 0x0500,
        0x0D00, 0x1400, 0x1D00, 0x2600, 0x3100, 0x3C00, 0x4B00, 0x6700,
    ],
    [0xC500, 0xE400, 0xF600, 0x0500, 0x1400, 0x2700, 0x3E00, 0x5800],
    [0xB900, 0xDC00, 0xEC00, 0xF900, 0x0400, 0x1000, 0x1F00, 0x4500],
    [0xC300, 0xE600, 0xF300, 0xFD00, 0x0600, 0x1100, 0x1E00, 0x4300],
]


def q15_to_float(value: int) -> float:
    if value & 0x8000:
        value -= 0x10000
    return value / 32768.0


LPC_K_TABLES = [[q15_to_float(value) for value in table] for table in LPC_K_TABLES_HEX]

VOWEL_FORMANTS = {
    "a": [(850, 90), (1500, 120), (2800, 180), (3600, 240), (4500, 300)],
    "o": [(500, 80), (900, 110), (2600, 180), (3500, 240), (4500, 300)],
    "e": [(520, 80), (1350, 120), (2500, 180), (3500, 240), (4500, 300)],
    "i": [(300, 70), (2300, 130), (3100, 180), (3900, 260), (4550, 300)],
    "ih": [(360, 80), (1750, 160), (2650, 200), (3600, 260), (4500, 300)],
    "u": [(350, 70), (850, 110), (2200, 190), (3300, 250), (4500, 300)],
    "v": [(320, 70), (1700, 130), (2600, 190), (3600, 250), (4500, 300)],
    "n": [(260, 90), (1150, 180), (2400, 240), (3500, 300), (4500, 350)],
    "ng": [(240, 90), (1000, 180), (2300, 250), (3400, 300), (4400, 350)],
    "m": [(250, 90), (950, 180), (2200, 250), (3300, 300), (4300, 350)],
    "l": [(390, 90), (1300, 140), (2600, 220), (3600, 280), (4500, 330)],
    "r": [(420, 100), (1450, 180), (2100, 220), (3300, 280), (4400, 330)],
    "s": [(3200, 420), (4300, 600), (4700, 700), (4900, 850), (4950, 900)],
    "sh": [(1900, 360), (2900, 520), (4100, 700), (4700, 850), (4950, 900)],
    "x": [(2500, 360), (3600, 520), (4500, 700), (4850, 850), (4950, 900)],
    "f": [(1200, 330), (2500, 550), (3800, 750), (4650, 850), (4950, 900)],
    "h": [(900, 260), (1800, 420), (3100, 650), (4300, 800), (4900, 900)],
    "burst": [(1800, 500), (3000, 700), (4200, 850), (4800, 900), (4950, 950)],
    "velar": [(950, 300), (2100, 520), (3300, 720), (4400, 850), (4900, 900)],
}

PINYIN_PHRASES = {
    "我是盖瑞同学，你也喜欢步步高么？":
        "wo3 shi4 gai4 rui4 tong2 xue2 ni3 ye3 xi3 huan1 bu4 bu4 gao1 ma1",
    "我是盖瑞同学，你也喜欢步步高么":
        "wo3 shi4 gai4 rui4 tong2 xue2 ni3 ye3 xi3 huan1 bu4 bu4 gao1 ma1",
}

PINYIN_INITIALS = [
    "zh", "ch", "sh",
    "b", "p", "m", "f", "d", "t", "n", "l",
    "g", "k", "h", "j", "q", "x", "r", "z", "c", "s", "y", "w",
]

FINAL_UNITS = {
    "a": [("a", 6)],
    "o": [("o", 6)],
    "e": [("e", 6)],
    "i": [("i", 6)],
    "u": [("u", 6)],
    "v": [("v", 6)],
    "ü": [("v", 6)],
    "ai": [("a", 3), ("i", 4)],
    "ei": [("e", 3), ("i", 4)],
    "ao": [("a", 3), ("o", 4)],
    "ou": [("o", 3), ("u", 4)],
    "an": [("a", 5), ("n", 3)],
    "en": [("e", 5), ("n", 3)],
    "ang": [("a", 5), ("ng", 4)],
    "eng": [("e", 5), ("ng", 4)],
    "ong": [("o", 4), ("ng", 4)],
    "er": [("e", 3), ("r", 4)],
    "ia": [("i", 2), ("a", 5)],
    "ian": [("i", 2), ("a", 4), ("n", 3)],
    "iang": [("i", 2), ("a", 4), ("ng", 4)],
    "iao": [("i", 2), ("a", 3), ("o", 4)],
    "ie": [("i", 2), ("e", 5)],
    "in": [("i", 5), ("n", 3)],
    "ing": [("i", 5), ("ng", 4)],
    "iong": [("i", 2), ("o", 3), ("ng", 4)],
    "iu": [("i", 3), ("u", 4)],
    "ua": [("u", 2), ("a", 5)],
    "uai": [("u", 2), ("a", 3), ("i", 4)],
    "uan": [("u", 2), ("a", 4), ("n", 3)],
    "uang": [("u", 2), ("a", 4), ("ng", 4)],
    "ue": [("v", 2), ("e", 5)],
    "ui": [("u", 2), ("e", 2), ("i", 4)],
    "un": [("u", 4), ("n", 3)],
    "uo": [("u", 2), ("o", 5)],
}


def convolve(left: list[float], right: list[float]) -> list[float]:
    out = [0.0] * (len(left) + len(right) - 1)
    for i, lv in enumerate(left):
        for j, rv in enumerate(right):
            out[i + j] += lv * rv
    return out


def formants_to_reflections(formants: list[tuple[float, float]]) -> list[float]:
    poly = [1.0]
    for freq, bandwidth in formants:
        freq = max(80.0, min(float(freq), (LPC_SAMPLE_RATE / 2.0) - 60.0))
        bandwidth = max(40.0, float(bandwidth))
        radius = math.exp(-math.pi * bandwidth / LPC_SAMPLE_RATE)
        theta = 2.0 * math.pi * freq / LPC_SAMPLE_RATE
        poly = convolve(poly, [1.0, -2.0 * radius * math.cos(theta), radius * radius])

    if len(poly) < 11:
        poly += [0.0] * (11 - len(poly))
    poly = poly[:11]

    # Step-down recursion: direct all-pole coefficients -> PARCOR/reflection K.
    work = poly[:]
    reflections = [0.0] * 10
    for order in range(10, 0, -1):
        k = max(-0.96, min(0.96, work[order]))
        reflections[order - 1] = k
        denom = max(1.0e-6, 1.0 - k * k)
        previous = [0.0] * order
        previous[0] = 1.0
        for i in range(1, order):
            previous[i] = (work[i] - k * work[order - i]) / denom
        work = previous + [0.0] * (11 - len(previous))
    return reflections


def nearest_index(values: list[float] | list[int], target: float) -> int:
    return min(range(len(values)), key=lambda index: abs(float(values[index]) - target))


def pitch_index_for_hz(hz: float) -> int:
    if hz <= 0:
        return 0
    period_samples = LPC_SAMPLE_RATE / hz
    target = period_samples * 16.0
    return max(1, nearest_index(LPC_PITCH_TABLE, target))


def quantized_k_for_formant(name: str) -> dict[str, int]:
    reflections = formants_to_reflections(VOWEL_FORMANTS[name])
    frame = {}
    for index, value in enumerate(reflections):
        frame[f"k{index + 1}"] = nearest_index(LPC_K_TABLES[index], value)
    return frame


K_CACHE = {name: quantized_k_for_formant(name) for name in VOWEL_FORMANTS}


def full_frame(formant: str, *, energy: int, pitch_hz: float = 0.0) -> dict[str, int]:
    frame = {
        "energy": max(0, min(14, energy)),
        "repeat": 0,
        "pitch": pitch_index_for_hz(pitch_hz),
    }
    coeffs = K_CACHE[formant]
    for key in ("k1", "k2", "k3", "k4"):
        frame[key] = coeffs[key]
    if frame["pitch"]:
        for key in ("k5", "k6", "k7", "k8", "k9", "k10"):
            frame[key] = coeffs[key]
    return frame


def repeat_frame(*, energy: int, pitch_hz: float = 0.0) -> dict[str, int]:
    return {
        "energy": max(0, min(14, energy)),
        "repeat": 1,
        "pitch": pitch_index_for_hz(pitch_hz),
    }


def normalize_pinyin_text(text: str) -> str:
    return PINYIN_PHRASES.get(text.strip(), text).lower().replace("ü", "v")


def split_pinyin_token(token: str) -> tuple[str, str, int]:
    token = token.strip().lower().replace("ü", "v")
    match = re.fullmatch(r"([a-zv]+)([1-5]?)", token)
    if not match:
        raise ValueError(f"unsupported pinyin token: {token}")
    body = match.group(1)
    tone = int(match.group(2) or "5")
    initial = ""
    final = body
    for candidate in PINYIN_INITIALS:
        if body.startswith(candidate):
            initial = candidate
            final = body[len(candidate):]
            break
    if initial == "w" and final == "o":
        final = "uo"
    if initial == "y" and final == "ue":
        final = "ue"
    if initial == "y" and final == "u":
        final = "v"
    if initial in {"zh", "ch", "sh", "r", "z", "c", "s"} and final == "i":
        final = "ih"
    return initial, final, tone


def tone_pitch_hz(tone: int, index: int, total: int) -> float:
    if total <= 1:
        pos = 0.0
    else:
        pos = index / (total - 1)
    if tone == 1:
        return 188.0
    if tone == 2:
        return 145.0 + 58.0 * pos
    if tone == 3:
        if pos < 0.55:
            return 155.0 - 35.0 * (pos / 0.55)
        return 120.0 + 42.0 * ((pos - 0.55) / 0.45)
    if tone == 4:
        return 215.0 - 78.0 * pos
    return 155.0


def initial_units(initial: str) -> list[tuple[str, int, int, bool]]:
    if not initial:
        return []
    if initial in {"b", "d"}:
        return [("silence", 1, 0, False), ("burst", 1, 7, False)]
    if initial == "g":
        return [("silence", 1, 0, False), ("velar", 1, 7, False)]
    if initial in {"p", "t"}:
        return [("silence", 1, 0, False), ("burst", 1, 7, False), ("h", 2, 5, False)]
    if initial == "k":
        return [("silence", 1, 0, False), ("velar", 1, 7, False), ("h", 2, 5, False)]
    if initial in {"z", "c"}:
        extra = [("s", 1, 6, False)] if initial == "c" else []
        return [("burst", 1, 7, False), ("s", 2, 6, False)] + extra
    if initial in {"zh", "ch"}:
        extra = [("sh", 1, 6, False)] if initial == "ch" else []
        return [("burst", 1, 7, False), ("sh", 2, 6, False)] + extra
    if initial in {"j", "q"}:
        extra = [("x", 1, 6, False)] if initial == "q" else []
        return [("burst", 1, 7, False), ("x", 2, 6, False)] + extra
    if initial in {"f", "h", "s", "sh", "x"}:
        return [(initial, 3, 6, False)]
    if initial in {"m", "n", "l", "r"}:
        return [(initial, 2, 6, True)]
    if initial == "y":
        return [("i", 2, 6, True)]
    if initial == "w":
        return [("u", 2, 6, True)]
    return []


def final_units(initial: str, final: str) -> list[tuple[str, int, int, bool]]:
    if final == "ih":
        return [("ih", 5, 8, True)]
    if final not in FINAL_UNITS:
        return [("a", 5, 8, True)]
    return [(name, frames, 8, True) for name, frames in FINAL_UNITS[final]]


def units_to_frames(units: list[tuple[str, int, int, bool]], tone: int) -> list[dict[str, int]]:
    frames: list[dict[str, int]] = []
    voiced_total = sum(count for _name, count, _energy, voiced in units if voiced)
    voiced_index = 0
    previous_formant: str | None = None
    for formant, count, energy, voiced in units:
        for frame_index in range(count):
            if formant == "silence" or energy <= 0:
                frames.append({"energy": 0, "repeat": 0, "pitch": 0})
                previous_formant = None
                continue
            pitch_hz = tone_pitch_hz(tone, voiced_index, voiced_total) if voiced else 0.0
            if voiced:
                voiced_index += 1
            if previous_formant == formant and frame_index > 0:
                frames.append(repeat_frame(energy=energy, pitch_hz=pitch_hz))
            else:
                frames.append(full_frame(formant, energy=energy, pitch_hz=pitch_hz))
                previous_formant = formant
    return frames


def synth_pinyin_phrase(text: str) -> bytes:
    normalized = normalize_pinyin_text(text)
    tokens = re.findall(r"[a-zv]+[1-5]?", normalized)
    if not tokens:
        return stream_from_frames(silence_frames(10))
    frames: list[dict[str, int]] = []
    for token in tokens:
        initial, final, tone = split_pinyin_token(token)
        units = initial_units(initial) + final_units(initial, final)
        frames.extend(units_to_frames(units, tone))
        frames.extend(silence_frames(2 if tone != 5 else 1))
    return stream_from_frames(frames)


def synth_stream(text: str) -> bytes:
    """Generate a rule-based Mandarin LPC stream from pinyin or known text."""
    return synth_pinyin_phrase(text)


def normalize_tts_pcm_for_lpc(samples: list[float]) -> list[float]:
    if not samples:
        return samples
    mean = sum(samples) / len(samples)
    energy = sum((value - mean) * (value - mean) for value in samples)
    rms = math.sqrt(energy / max(1, len(samples)))
    if rms < 1.0e-6:
        return samples
    gain = max(1.0, min(6.0, 0.20 / rms))
    clip_den = math.tanh(1.35)
    return [math.tanh((value - mean) * gain * 1.35) / clip_den for value in samples]


def read_pcm16_wav(path: Path, *, max_seconds: int = LPC_WAV_MAX_SECONDS) -> tuple[int, list[float]]:
    with wave.open(str(path), "rb") as wav:
        channels = wav.getnchannels()
        sample_width = wav.getsampwidth()
        sample_rate = wav.getframerate()
        frame_count = min(wav.getnframes(), sample_rate * max_seconds)
        if sample_width != 2 or channels < 1 or channels > 2:
            raise ValueError("only PCM 16-bit mono/stereo WAV is supported")
        raw = wav.readframes(frame_count)
    out: list[float] = []
    step = channels * 2
    for off in range(0, len(raw) - step + 1, step):
        left = struct.unpack_from("<h", raw, off)[0]
        sample = left
        if channels == 2:
            right = struct.unpack_from("<h", raw, off + 2)[0]
            sample = (left + right) // 2
        out.append(sample / 32768.0)
    return sample_rate, out


def resample_pcm_to_10k(samples: list[float], sample_rate: int) -> list[float]:
    if sample_rate == LPC_SAMPLE_RATE:
        return samples
    if sample_rate <= 0 or not samples:
        return []
    out_count = max(1, int(len(samples) * LPC_SAMPLE_RATE / sample_rate))
    out: list[float] = []
    for index in range(out_count):
        source_pos = index * sample_rate / LPC_SAMPLE_RATE
        base = int(source_pos)
        frac = source_pos - base
        a = samples[base] if base < len(samples) else 0.0
        b = samples[base + 1] if base + 1 < len(samples) else a
        out.append(a + (b - a) * frac)
    return out


def nearest_pitch_index_for_target(target: float) -> int:
    best = 1
    best_diff = float("inf")
    for index, value in enumerate(LPC_PITCH_TABLE[1:], 1):
        diff = abs(value - target)
        if diff < best_diff:
            best = index
            best_diff = diff
    return best


def pitch_index_for_lag(lag: int) -> int:
    return nearest_pitch_index_for_target(lag * 16.0)


def nearest_k_index_q15(table: list[int], target: float) -> int:
    target_q15 = round(max(-0.98, min(0.98, target)) * 32768.0)
    best = 0
    best_diff = 1 << 30
    for index, value in enumerate(table):
        signed = value - 0x10000 if value & 0x8000 else value
        diff = abs(signed - target_q15)
        if diff < best_diff:
            best = index
            best_diff = diff
    return best


def estimate_pcm_pitch(samples: list[float], offset: int) -> tuple[int, float]:
    best_lag = 64
    best = 0.0
    base_energy = 0.0
    for index in range(LPC_FRAME_SAMPLES):
        pos = offset + index
        value = samples[pos] if pos < len(samples) else 0.0
        base_energy += value * value
    if base_energy <= 1.0e-9:
        return best_lag, 0.0
    for lag in range(25, 141):
        corr = 0.0
        lag_energy = 0.0
        for index in range(LPC_FRAME_SAMPLES - lag):
            pos = offset + index
            a = samples[pos] if pos < len(samples) else 0.0
            b = samples[pos + lag] if pos + lag < len(samples) else 0.0
            corr += a * b
            lag_energy += b * b
        norm = corr / math.sqrt(max(1.0e-12, base_energy * lag_energy))
        if norm > best:
            best = norm
            best_lag = lag
    return best_lag, best


def quantize_pcm_reflection_coefficients(frame: list[float]) -> list[int]:
    r = [0.0] * (LPC_ORDER + 1)
    for lag in range(LPC_ORDER + 1):
        total = 0.0
        for index in range(LPC_FRAME_SAMPLES - lag):
            total += frame[index] * frame[index + lag]
        r[lag] = total
    if r[0] <= 1.0e-9:
        return [K_CACHE["a"][f"k{index}"] for index in range(1, 11)]
    a = [0.0] * (LPC_ORDER + 1)
    reflection = [0.0] * LPC_ORDER
    error = r[0]
    for order in range(1, LPC_ORDER + 1):
        acc = r[order]
        for index in range(1, order):
            acc += a[index] * r[order - index]
        k = -acc / max(1.0e-12, error)
        k = max(-0.96, min(0.96, k))
        reflection[order - 1] = k
        next_a = a[:]
        next_a[order] = k
        for index in range(1, order):
            next_a[index] = a[index] + k * a[order - index]
        a = next_a
        error *= max(0.02, 1.0 - k * k)
    return [
        nearest_k_index_q15(LPC_K_TABLES_HEX[index], reflection[index])
        for index in range(LPC_ORDER)
    ]


def pcm_lpc_frame(samples: list[float], offset: int) -> dict[str, int]:
    frame: list[float] = []
    energy_sum = 0.0
    zero_cross = 0
    prev = 0.0
    for index in range(LPC_FRAME_SAMPLES):
        pos = offset + index
        raw = samples[pos] if pos < len(samples) else 0.0
        sample = raw - 0.92 * prev
        prev = raw
        window = 0.54 - 0.46 * math.cos(2.0 * math.pi * index / (LPC_FRAME_SAMPLES - 1))
        value = sample * window
        frame.append(value)
        energy_sum += value * value
        if index > 0 and ((frame[index - 1] < 0 <= value) or (frame[index - 1] >= 0 > value)):
            zero_cross += 1
    rms = math.sqrt(energy_sum / LPC_FRAME_SAMPLES)
    if rms < 0.0025:
        return {"energy": 0, "repeat": 0, "pitch": 0}
    lag, correlation = estimate_pcm_pitch(samples, offset)
    voiced = correlation > 0.28 and zero_cross < 48
    energy = max(1, min(14, 1 + round(math.log10(1.0 + rms * 120.0) * 8.5)))
    k_values = quantize_pcm_reflection_coefficients(frame)
    out = {
        "energy": energy,
        "repeat": 0,
        "pitch": pitch_index_for_lag(lag) if voiced else 0,
    }
    for index, value in enumerate(k_values, 1):
        out[f"k{index}"] = value
    return out


def is_voiced_frame(frame: dict[str, int] | None) -> bool:
    return bool(frame and 0 < frame.get("energy", 0) < 15 and frame.get("pitch", 0) > 0)


def is_noise_frame(frame: dict[str, int] | None) -> bool:
    return bool(frame and 0 < frame.get("energy", 0) < 15
                and frame.get("pitch", 0) == 0 and frame.get("energy", 0) <= 10)


def is_quiet_frame(frame: dict[str, int] | None) -> bool:
    return frame is None or frame.get("energy", 0) == 0 or frame.get("energy", 0) <= 2


def smooth_pcm_encoded_frames(frames: list[dict[str, int]]) -> None:
    if len(frames) < 4:
        return
    index = 1
    while index < len(frames) - 1:
        if not is_noise_frame(frames[index]):
            index += 1
            continue
        start = index
        while index < len(frames) and is_noise_frame(frames[index]):
            index += 1
        end = index
        length = end - start
        prev = frames[start - 1] if start > 0 else None
        next_frame = frames[end] if end < len(frames) else None
        if length <= 2 and is_voiced_frame(prev) and is_voiced_frame(next_frame):
            assert prev is not None and next_frame is not None
            energy = max(1, (prev["energy"] + next_frame["energy"]) // 2 - 1)
            pitch = prev["pitch"] or next_frame["pitch"]
            for pos in range(start, end):
                frames[pos] = {"energy": energy, "repeat": 1, "pitch": pitch}
        elif length <= 4 and is_voiced_frame(prev) and (next_frame is None or is_quiet_frame(next_frame)):
            assert prev is not None
            for pos in range(start, end):
                if pos == start:
                    frames[pos] = {"energy": max(1, prev["energy"] - 3),
                                   "repeat": 1, "pitch": prev["pitch"]}
                else:
                    frames[pos] = {"energy": 0, "repeat": 0, "pitch": 0}


def encode_pcm_to_stream(samples: list[float], sample_rate: int, *, normalize: bool = True) -> bytes:
    if normalize:
        samples = normalize_tts_pcm_for_lpc(samples)
    resampled = resample_pcm_to_10k(samples, sample_rate)
    max_samples = min(len(resampled), LPC_SAMPLE_RATE * LPC_WAV_MAX_SECONDS)
    frame_count = max(1, max_samples // LPC_FRAME_SAMPLES)
    frames = [pcm_lpc_frame(resampled, frame * LPC_FRAME_SAMPLES) for frame in range(frame_count)]
    smooth_pcm_encoded_frames(frames)
    frames.extend(silence_frames(4))
    return stream_from_frames(frames)


def encode_wav_to_stream(path: Path, *, normalize: bool = True) -> bytes:
    sample_rate, samples = read_pcm16_wav(path)
    return encode_pcm_to_stream(samples, sample_rate, normalize=normalize)


def cmd_scan(args: argparse.Namespace) -> int:
    res, dsp = load_res(args.img)
    entries = parse_res_entries(res)
    speaks = parse_speaks(dsp)
    print("speak calls:")
    for src, words in speaks.items():
        print(f"  {src}: count={len(words)} unique={sorted(set(words))}")
    print("\nresources:")
    for entry in entries:
        if args.name and entry.name != args.name:
            continue
        block = res[entry.offset : entry.next_offset]
        candidates = find_lpc_candidates(block)
        suffix = ""
        if candidates:
            suffix = " lpc=" + json.dumps(candidates[:8], ensure_ascii=False)
        print(f"  {entry.name:<10} off=0x{entry.offset:05x} size={entry.size}{suffix}")
    return 0


def cmd_extract(args: argparse.Namespace) -> int:
    res, _dsp = load_res(args.img)
    entries = {entry.name: entry for entry in parse_res_entries(res)}
    if args.name not in entries:
        raise SystemExit(f"resource not found: {args.name}")
    entry = entries[args.name]
    block = res[entry.offset : entry.next_offset]
    start = args.offset
    if start is None:
        candidates = find_lpc_candidates(block)
        if not candidates:
            raise SystemExit(f"no 0x6B LPC candidate in {args.name}")
        start = int(candidates[0]["offset"])
    parsed = parse_lpc_logical(block[start:])
    size = (int(parsed["bits"]) + 7) // 8
    if size <= 0:
        raise SystemExit("candidate did not parse")
    payload = block[start : start + size]
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_bytes(payload)
    print(json.dumps({
        "resource": args.name,
        "offset": start,
        "status": parsed["status"],
        "frames": len(parsed["frames"]),
        "bytes": len(payload),
        "out": str(args.out),
    }, ensure_ascii=False))
    return 0


def cmd_synth(args: argparse.Namespace) -> int:
    payload = synth_stream(args.text)
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_bytes(payload)
    parsed = parse_lpc_logical(payload)
    print(json.dumps({
        "text": args.text,
        "status": parsed["status"],
        "frames": len(parsed["frames"]),
        "bytes": len(payload),
        "out": str(args.out),
    }, ensure_ascii=False))
    return 0


def cmd_catalog(args: argparse.Namespace) -> int:
    candidates = load_lpc_candidates(args.img, args.resources, min_frames=args.min_frames)
    print(json.dumps([
        {
            "name": candidate.name,
            "resource": candidate.resource,
            "offset": candidate.offset,
            "frames": candidate.frames,
            "bytes": len(candidate.logical),
            "nonzero": candidate.nonzero,
            "voiced": candidate.voiced,
        }
        for candidate in candidates
    ], ensure_ascii=False, indent=2))
    return 0


def cmd_phrase(args: argparse.Namespace) -> int:
    vocabulary = {item.name: item.logical for item in load_lpc_candidates(args.img, args.resources)}
    for text in args.synth:
        vocabulary[f"synth:{text}"] = synth_stream(text)

    missing = [name for name in args.words if name not in vocabulary]
    if missing:
        raise SystemExit(f"missing LPC words: {', '.join(missing)}")

    payload = build_phrase_stream([vocabulary[name] for name in args.words], pause_frames=args.pause_frames)
    parsed = parse_lpc_logical(payload)
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_bytes(payload)
    print(json.dumps({
        "words": args.words,
        "status": parsed["status"],
        "frames": len(parsed["frames"]),
        "bytes": len(payload),
        "out": str(args.out),
    }, ensure_ascii=False))
    return 0


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="BBK LPC D6 lab")
    sub = parser.add_subparsers(dest="cmd", required=True)

    scan = sub.add_parser("scan")
    scan.add_argument("--img", type=Path, default=DEFAULT_IMG)
    scan.add_argument("--name")
    scan.set_defaults(func=cmd_scan)

    extract = sub.add_parser("extract")
    extract.add_argument("--img", type=Path, default=DEFAULT_IMG)
    extract.add_argument("--name", required=True)
    extract.add_argument("--offset", type=lambda value: int(value, 0))
    extract.add_argument("--out", type=Path, required=True)
    extract.set_defaults(func=cmd_extract)

    synth = sub.add_parser("synth")
    synth.add_argument("--text", required=True)
    synth.add_argument("--out", type=Path, required=True)
    synth.set_defaults(func=cmd_synth)

    catalog = sub.add_parser("catalog")
    catalog.add_argument("--img", type=Path, default=DEFAULT_IMG)
    catalog.add_argument("--resources", nargs="+", default=["word1", "word0"])
    catalog.add_argument("--min-frames", type=int, default=20)
    catalog.set_defaults(func=cmd_catalog)

    phrase = sub.add_parser("phrase")
    phrase.add_argument("--img", type=Path, default=DEFAULT_IMG)
    phrase.add_argument("--resources", nargs="+", default=["word1", "word0"])
    phrase.add_argument("--words", nargs="+", required=True)
    phrase.add_argument("--synth", nargs="*", default=[])
    phrase.add_argument("--pause-frames", type=int, default=3)
    phrase.add_argument("--out", type=Path, required=True)
    phrase.set_defaults(func=cmd_phrase)

    return parser.parse_args()


def main() -> int:
    args = parse_args()
    return int(args.func(args) or 0)


if __name__ == "__main__":
    raise SystemExit(main())
