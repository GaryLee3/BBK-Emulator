#!/usr/bin/env python3
"""Generate the BBK Gary demo disk image.

The generated CMD uses the BBK-compatible convention observed in the official
BASM/EDIT/DEBUG developer samples: little-endian load address followed by 6502
code loaded at $8000. The IMG is built from a fresh FAT12 layout and only
copies the needed BBGDOS/BBGCDOS boot files from the read-only developer-system
image. Existing source images are never modified in-place.
"""

from __future__ import annotations

import argparse
import hashlib
import struct
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont


SCREEN_W = 256
SCREEN_H = 240
SECTOR_SIZE = 512
MAX_UNIQUE_TILES = 256
VOLUME_LABEL = b"GARY DEMO  "


FONT_CANDIDATES = [
    "/System/Library/Fonts/Hiragino Sans GB.ttc",
    "/System/Library/Fonts/STHeiti Medium.ttc",
    "/Library/Fonts/Arial Unicode.ttf",
    "/System/Library/Fonts/Supplemental/Arial Unicode.ttf",
]
FONT_EN_CANDIDATES = [
    "/System/Library/Fonts/Menlo.ttc",
    "/System/Library/Fonts/Supplemental/Arial Unicode.ttf",
    "/Library/Fonts/Arial Unicode.ttf",
]


class Asm6502:
    def __init__(self, origin: int) -> None:
        self.origin = origin
        self.data = bytearray()
        self.labels: dict[str, int] = {}
        self.fixups: list[tuple[int, str, str]] = []

    @property
    def pc(self) -> int:
        return self.origin + len(self.data)

    def label(self, name: str) -> None:
        self.labels[name] = self.pc

    def byte(self, *values: int) -> None:
        self.data.extend(value & 0xFF for value in values)

    def word(self, *values: int) -> None:
        for value in values:
            self.data.extend(struct.pack("<H", value & 0xFFFF))

    def bytes(self, values: bytes | bytearray | list[int]) -> None:
        self.data.extend(values)

    def abs_fixup(self, label: str) -> None:
        pos = len(self.data)
        self.word(0)
        self.fixups.append((pos, label, "abs"))

    def rel_fixup(self, label: str) -> None:
        pos = len(self.data)
        self.byte(0)
        self.fixups.append((pos, label, "rel"))

    def lo_fixup(self, label: str) -> None:
        pos = len(self.data) - 1
        self.fixups.append((pos, label, "lo"))

    def hi_fixup(self, label: str) -> None:
        pos = len(self.data) - 1
        self.fixups.append((pos, label, "hi"))

    def resolve(self) -> bytes:
        for pos, label, kind in self.fixups:
            if label not in self.labels:
                raise ValueError(f"undefined label: {label}")
            target = self.labels[label]
            if kind == "abs":
                self.data[pos : pos + 2] = struct.pack("<H", target & 0xFFFF)
            elif kind == "lo":
                self.data[pos] = target & 0xFF
            elif kind == "hi":
                self.data[pos] = (target >> 8) & 0xFF
            elif kind == "rel":
                branch_from = self.origin + pos + 1
                rel = target - branch_from
                if not -128 <= rel <= 127:
                    raise ValueError(f"branch to {label} out of range: {rel}")
                self.data[pos] = rel & 0xFF
            else:
                raise ValueError(kind)
        return bytes(self.data)

    def sei(self) -> None: self.byte(0x78)
    def cld(self) -> None: self.byte(0xD8)
    def txs(self) -> None: self.byte(0x9A)
    def lda_imm(self, value: int) -> None: self.byte(0xA9, value)
    def ldx_imm(self, value: int) -> None: self.byte(0xA2, value)
    def ldy_imm(self, value: int) -> None: self.byte(0xA0, value)
    def lda_zp(self, addr: int) -> None: self.byte(0xA5, addr)
    def ldx_zp(self, addr: int) -> None: self.byte(0xA6, addr)
    def ldy_zp(self, addr: int) -> None: self.byte(0xA4, addr)
    def lda_abs_x_label(self, label: str) -> None: self.byte(0xBD); self.abs_fixup(label)
    def lda_ind_y(self, addr: int) -> None: self.byte(0xB1, addr)
    def sta_zp(self, addr: int) -> None: self.byte(0x85, addr)
    def stx_zp(self, addr: int) -> None: self.byte(0x86, addr)
    def sty_zp(self, addr: int) -> None: self.byte(0x84, addr)
    def sta_abs(self, addr: int) -> None: self.byte(0x8D); self.word(addr)
    def jsr_label(self, label: str) -> None: self.byte(0x20); self.abs_fixup(label)
    def jsr_abs(self, addr: int) -> None: self.byte(0x20); self.word(addr)
    def rts(self) -> None: self.byte(0x60)
    def jmp_label(self, label: str) -> None: self.byte(0x4C); self.abs_fixup(label)
    def bit_abs(self, addr: int) -> None: self.byte(0x2C); self.word(addr)
    def bpl(self, label: str) -> None: self.byte(0x10); self.rel_fixup(label)
    def bne(self, label: str) -> None: self.byte(0xD0); self.rel_fixup(label)
    def beq(self, label: str) -> None: self.byte(0xF0); self.rel_fixup(label)
    def inx(self) -> None: self.byte(0xE8)
    def iny(self) -> None: self.byte(0xC8)
    def inc_zp(self, addr: int) -> None: self.byte(0xE6, addr)
    def dec_zp(self, addr: int) -> None: self.byte(0xC6, addr)
    def and_imm(self, value: int) -> None: self.byte(0x29, value)
    def cmp_imm(self, value: int) -> None: self.byte(0xC9, value)
    def cpx_imm(self, value: int) -> None: self.byte(0xE0, value)
    def dex(self) -> None: self.byte(0xCA)
    def tax(self) -> None: self.byte(0xAA)


def choose_font(paths: list[str]) -> str:
    for path in paths:
        if Path(path).exists():
            return path
    raise FileNotFoundError("no usable system font found")


def draw_centered_text(layer: Image.Image, text: str, y: int, font_path: str, size: int) -> None:
    mask = Image.new("L", layer.size, 0)
    draw = ImageDraw.Draw(mask)
    font = ImageFont.truetype(font_path, size)
    bbox = draw.textbbox((0, 0), text, font=font)
    x = (SCREEN_W - (bbox[2] - bbox[0])) // 2
    draw.text((x, y), text, font=font, fill=255)

    pixels = layer.load()
    mask_pixels = mask.load()
    for yy in range(SCREEN_H):
        for xx in range(SCREEN_W):
            if mask_pixels[xx, yy] >= 128:
                pixels[xx, yy] = 3
            else:
                outline = False
                for ox, oy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    nx, ny = xx + ox, yy + oy
                    if 0 <= nx < SCREEN_W and 0 <= ny < SCREEN_H and mask_pixels[nx, ny] >= 128:
                        outline = True
                        break
                if outline and pixels[xx, yy] < 2:
                    pixels[xx, yy] = 2


def make_art() -> tuple[bytes, bytes, Image.Image]:
    image = Image.new("L", (SCREEN_W, SCREEN_H), 0)
    pixels = image.load()

    for ty in range(30):
        for tx in range(32):
            if (tx * 5 + ty * 3) % 11 != 0:
                continue
            x0 = tx * 8
            y0 = ty * 8
            for x, y in ((3, 1), (2, 2), (3, 2), (4, 2), (3, 3)):
                pixels[x0 + x, y0 + y] = 1

    draw = ImageDraw.Draw(image)
    draw.rectangle((8, 18, 247, 213), outline=2)
    draw.rectangle((12, 22, 243, 209), outline=1)
    draw.rectangle((24, 58, 232, 112), fill=0, outline=1)
    draw.rectangle((20, 118, 236, 164), fill=0, outline=1)
    for i, x in enumerate(range(36, 224, 12)):
        height = [10, 18, 26, 14, 22, 30, 16, 24][i % 8]
        draw.rectangle((x, 190 - height, x + 5, 190), fill=2 if i & 1 else 3)

    draw_centered_text(image, "Gary.Lee", 70, choose_font(FONT_EN_CANDIDATES), 36)
    draw_centered_text(image, "我是盖瑞同学", 126, choose_font(FONT_CANDIDATES), 28)

    tile_map: list[int] = []
    tiles: list[bytes] = []
    seen: dict[bytes, int] = {}
    blank = bytes([0] * 64)
    seen[blank] = 0
    tiles.append(blank)

    for ty in range(30):
        for tx in range(32):
            raw = bytearray()
            for y in range(8):
                for x in range(8):
                    raw.append(pixels[tx * 8 + x, ty * 8 + y] & 3)
            key = bytes(raw)
            if key not in seen:
                if len(tiles) >= MAX_UNIQUE_TILES:
                    raise RuntimeError(f"too many unique tiles: {len(tiles)}")
                seen[key] = len(tiles)
                tiles.append(key)
            tile_map.append(seen[key])

    def encode_tile(tile: bytes) -> bytes:
        out = bytearray()
        for plane in (0, 1):
            for y in range(8):
                row = 0
                for x in range(8):
                    bit = 7 - x
                    row |= ((tile[y * 8 + x] >> plane) & 1) << bit
                out.append(row)
        return bytes(out)

    patterns = b"".join(encode_tile(tile) for tile in tiles)
    nametable = bytes(tile_map) + bytes([0] * 64)
    return patterns, nametable, image


def emit_label_ptr(asm: Asm6502, label: str, zp_addr: int) -> None:
    asm.lda_imm(0)
    asm.lo_fixup(label)
    asm.sta_zp(zp_addr)
    asm.lda_imm(0)
    asm.hi_fixup(label)
    asm.sta_zp(zp_addr + 1)


def emit_blob_len(asm: Asm6502, length: int, zp_pages: int, zp_rem: int) -> None:
    asm.lda_imm(length // 256)
    asm.sta_zp(zp_pages)
    asm.lda_imm(length % 256)
    asm.sta_zp(zp_rem)


def emit_print_at(asm: Asm6502, row: int, col: int, label: str) -> None:
    asm.ldx_imm(row)
    asm.ldy_imm(col)
    asm.jsr_label("setxy")
    asm.ldx_imm(0)
    asm.lo_fixup(label)
    asm.ldy_imm(0)
    asm.hi_fixup(label)
    asm.jsr_label("print_z")


def emit_text(asm: Asm6502, label: str, text: str, *, gbk: bool = False) -> None:
    asm.label(label)
    asm.bytes(text.encode("gbk" if gbk else "ascii") + b"\x00")


def emit_ptr_table(asm: Asm6502, label: str, labels: list[str], kind: str) -> None:
    asm.label(label)
    for item in labels:
        asm.byte(0)
        if kind == "lo":
            asm.lo_fixup(item)
        elif kind == "hi":
            asm.hi_fixup(item)
        else:
            raise ValueError(kind)


def timer_lo(values: list[int]) -> list[int]:
    return [value & 0xFF for value in values]


def timer_hi(values: list[int], prefix: int) -> list[int]:
    return [prefix | ((value >> 8) & 0x07) for value in values]


def emit_action_music_tables(asm: Asm6502) -> None:
    n = {
        "B2": 0x38E, "C3": 0x356, "D3": 0x2FA, "E3": 0x2A6, "F3": 0x280, "G3": 0x23E, "A3": 0x1FC, "B3": 0x1C7,
        "C4": 0x1AB, "D4": 0x17C, "E4": 0x153, "F4": 0x140, "G4": 0x11F, "A4": 0x0FD, "B4": 0x0E2,
        "C5": 0x0D5, "D5": 0x0BE, "E5": 0x0A9, "F5": 0x09F, "G5": 0x08E, "A5": 0x07E, "B5": 0x071,
        "C6": 0x06A, "D6": 0x05E, "E6": 0x054,
    }
    melody_names = [
        "E5", "E5", "G5", "B5", "E6", "B5", "G5", "E5",
        "D5", "D5", "F5", "A5", "D6", "A5", "F5", "D5",
        "C5", "E5", "G5", "C6", "B5", "G5", "E5", "C5",
        "B4", "D5", "F5", "B5", "A5", "F5", "D5", "B4",
        "E5", "G5", "B5", "E6", "D6", "B5", "G5", "E5",
        "G5", "A5", "B5", "D6", "E6", "D6", "B5", "G5",
        "A5", "C6", "E6", "C6", "A5", "G5", "E5", "D5",
        "E5", "G5", "B5", "G5", "E5", "D5", "B4", "E5",
    ]
    harmony_names = [
        "B4", "E5", "B4", "G5", "B4", "E5", "B4", "G5",
        "A4", "D5", "A4", "F5", "A4", "D5", "A4", "F5",
        "G4", "C5", "G4", "E5", "G4", "C5", "G4", "E5",
        "F4", "B4", "F4", "D5", "F4", "B4", "F4", "D5",
    ] * 2
    bass_names = [
        "E3", "E3", "B2", "E3", "G3", "E3", "B2", "E3",
        "D3", "D3", "A3", "D3", "F3", "D3", "A3", "D3",
        "C3", "C3", "G3", "C3", "E3", "C3", "G3", "C3",
        "B2", "B2", "F3", "B2", "D3", "B2", "F3", "B2",
    ] * 2
    notes = [n[name] for name in melody_names]
    notes2 = [n[name] for name in harmony_names]
    tri = [n[name] for name in bass_names]
    note_tables = [
        ("pulse1_lo", timer_lo(notes)),
        ("pulse1_hi", timer_hi(notes, 0x08)),
        ("pulse2_lo", timer_lo(notes2)),
        ("pulse2_hi", timer_hi(notes2, 0x18)),
        ("tri_lo", timer_lo(tri)),
        ("tri_hi", timer_hi(tri, 0x80)),
        ("noise_vol", [0x1F, 0x11, 0x13, 0x11, 0x1C, 0x11, 0x15, 0x11] * 8),
        ("noise_period", [0x0E, 0x04, 0x06, 0x04, 0x08, 0x04, 0x06, 0x04] * 8),
    ]
    for label, values in note_tables:
        asm.label(label)
        asm.bytes(bytes(values))


def build_safe_program() -> bytes:
    zp_ptr = 0x00
    zp_idx = 0x02
    zp_frame = 0x04
    zp_note = 0x05
    zp_temp = 0x06
    zp_anim = 0x07

    asm = Asm6502(0x8000)
    asm.sei()
    asm.cld()
    asm.ldx_imm(0xFF)
    asm.txs()
    asm.jsr_label("clear_screen")
    asm.jsr_label("init_apu")
    asm.jsr_label("draw_static")
    asm.lda_imm(0)
    asm.sta_zp(zp_frame)
    asm.sta_zp(zp_note)
    asm.sta_zp(zp_anim)

    asm.label("main_loop")
    asm.jsr_label("wait_vblank")
    asm.inc_zp(zp_frame)
    asm.lda_zp(zp_frame)
    asm.and_imm(0x03)
    asm.bne("skip_music")
    asm.jsr_label("update_music")
    asm.label("skip_music")
    asm.lda_zp(zp_frame)
    asm.and_imm(0x07)
    asm.bne("skip_anim")
    asm.jsr_label("update_animation")
    asm.label("skip_anim")
    asm.jmp_label("main_loop")

    asm.label("wait_vblank")
    asm.label("vblank_poll")
    asm.bit_abs(0x2002)
    asm.bpl("vblank_poll")
    asm.rts()

    asm.label("clear_screen")
    asm.lda_imm(0x09)
    asm.jsr_abs(0x580C)
    asm.rts()

    asm.label("setxy")
    asm.lda_imm(0x1C)
    asm.jsr_abs(0x5800)
    asm.rts()

    asm.label("putc")
    asm.tax()
    asm.lda_imm(0x02)
    asm.jsr_abs(0x580C)
    asm.rts()

    asm.label("print_z")
    asm.stx_zp(zp_ptr)
    asm.sty_zp(zp_ptr + 1)
    asm.lda_imm(0)
    asm.sta_zp(zp_idx)
    asm.label("print_loop")
    asm.ldy_zp(zp_idx)
    asm.lda_ind_y(zp_ptr)
    asm.beq("print_done")
    asm.jsr_label("putc")
    asm.inc_zp(zp_idx)
    asm.bne("print_loop")
    asm.inc_zp(zp_ptr + 1)
    asm.jmp_label("print_loop")
    asm.label("print_done")
    asm.rts()

    asm.label("draw_static")
    emit_print_at(asm, 1, 2, "line_top")
    emit_print_at(asm, 2, 2, "logo_1")
    emit_print_at(asm, 3, 2, "logo_2")
    emit_print_at(asm, 4, 2, "logo_3")
    emit_print_at(asm, 5, 2, "logo_4")
    emit_print_at(asm, 6, 2, "logo_5")
    emit_print_at(asm, 8, 8, "title_cn")
    emit_print_at(asm, 10, 4, "subtitle")
    emit_print_at(asm, 12, 2, "line_wave_c")
    emit_print_at(asm, 13, 2, "line_wave_b")
    emit_print_at(asm, 14, 2, "line_wave_a")
    emit_print_at(asm, 16, 2, "bar_static")
    emit_print_at(asm, 18, 2, "line_bottom")
    asm.rts()

    asm.label("init_apu")
    asm.lda_imm(0xC0)
    asm.sta_abs(0x4017)
    asm.lda_imm(0x0F)
    asm.sta_abs(0x4015)
    asm.lda_imm(0x3F)
    asm.sta_abs(0x4000)
    asm.lda_imm(0x00)
    asm.sta_abs(0x4001)
    asm.lda_imm(0x76)
    asm.sta_abs(0x4004)
    asm.lda_imm(0x00)
    asm.sta_abs(0x4005)
    asm.lda_imm(0xFF)
    asm.sta_abs(0x4008)
    asm.lda_imm(0x16)
    asm.sta_abs(0x400C)
    asm.lda_imm(0x04)
    asm.sta_abs(0x400E)
    asm.rts()

    asm.label("update_music")
    asm.ldx_zp(zp_note)
    asm.lda_abs_x_label("pulse1_lo")
    asm.sta_abs(0x4002)
    asm.lda_abs_x_label("pulse1_hi")
    asm.sta_abs(0x4003)
    asm.lda_abs_x_label("pulse2_lo")
    asm.sta_abs(0x4006)
    asm.lda_abs_x_label("pulse2_hi")
    asm.sta_abs(0x4007)
    asm.lda_abs_x_label("tri_lo")
    asm.sta_abs(0x400A)
    asm.lda_abs_x_label("tri_hi")
    asm.sta_abs(0x400B)
    asm.lda_abs_x_label("noise_vol")
    asm.sta_abs(0x400C)
    asm.lda_abs_x_label("noise_period")
    asm.sta_abs(0x400E)
    asm.lda_imm(0x18)
    asm.sta_abs(0x400F)
    asm.inx()
    asm.cpx_imm(64)
    asm.bne("store_note")
    asm.ldx_imm(0)
    asm.label("store_note")
    asm.stx_zp(zp_note)
    asm.rts()

    asm.label("update_animation")
    asm.inc_zp(zp_anim)
    asm.lda_zp(zp_anim)
    asm.and_imm(0x07)
    asm.sta_zp(zp_temp)
    asm.ldx_zp(zp_temp)
    asm.lda_abs_x_label("title_lo")
    asm.sta_zp(zp_ptr)
    asm.lda_abs_x_label("title_hi")
    asm.sta_zp(zp_ptr + 1)
    asm.ldx_imm(6)
    asm.ldy_imm(7)
    asm.jsr_label("setxy")
    asm.ldx_zp(zp_ptr)
    asm.ldy_zp(zp_ptr + 1)
    asm.jsr_label("print_z")

    asm.ldx_zp(zp_temp)
    asm.lda_abs_x_label("bar_lo")
    asm.sta_zp(zp_ptr)
    asm.lda_abs_x_label("bar_hi")
    asm.sta_zp(zp_ptr + 1)
    asm.ldx_imm(16)
    asm.ldy_imm(2)
    asm.jsr_label("setxy")
    asm.ldx_zp(zp_ptr)
    asm.ldy_zp(zp_ptr + 1)
    asm.jsr_label("print_z")
    asm.rts()

    emit_text(asm, "line_top", "+--------------------------+")
    emit_text(asm, "line_bottom", "+--------------------------+")
    emit_text(asm, "logo_1", "  ###   ###  #### #   # ")
    emit_text(asm, "logo_2", " #     #   # #  #  # #  ")
    emit_text(asm, "logo_3", " #  ## ##### ####   #   ")
    emit_text(asm, "logo_4", " #   # #   # # #    #   ")
    emit_text(asm, "logo_5", "  ###  #   # #  #   #   ")
    emit_text(asm, "line_wave_a", "|  <>  []  <>  []  <>   |")
    emit_text(asm, "line_wave_b", "| []  <>  []  <>  []    |")
    emit_text(asm, "line_wave_c", "| /\\/\\/\\/  BBK ACTION  |")
    emit_text(asm, "title_a", "  ###   ###  #### #   # ")
    emit_text(asm, "title_b", "  ***   ***  **** *   * ")
    emit_text(asm, "title_c", "  ===   ===  ==== =   = ")
    emit_text(asm, "title_d", "  ###   ###  #### #   # ")
    emit_text(asm, "title_cn", "我是盖瑞同学", gbk=True)
    emit_text(asm, "subtitle", "ORIGINAL ACTION BGM")
    emit_text(asm, "bar_static", "[==##====##====##====##==]")

    bar_labels = []
    bars = [
        "[#===##====###===##=====]",
        "[=##===###====##===###==]",
        "[==###====####====###===]",
        "[===####===##===####====]",
        "[====###===####===###===]",
        "[===##====###====##===##]",
        "[==####==##==####==##===]",
        "[#==##==####==##==####=]",
    ]
    for index, text in enumerate(bars):
        label = f"bar_{index}"
        bar_labels.append(label)
        emit_text(asm, label, text)
    title_labels = ["title_a", "title_b", "title_c", "title_d", "title_a", "title_c", "title_b", "title_d"]
    emit_ptr_table(asm, "bar_lo", bar_labels, "lo")
    emit_ptr_table(asm, "bar_hi", bar_labels, "hi")
    emit_ptr_table(asm, "title_lo", title_labels, "lo")
    emit_ptr_table(asm, "title_hi", title_labels, "hi")

    emit_action_music_tables(asm)

    program = asm.resolve()
    if len(program) > 0x3F00:
        raise RuntimeError(f"demo program too large for $8000-$BFFF: {len(program)} bytes")
    return struct.pack("<H", 0x8000) + program


def build_cool_program(patterns: bytes, nametable: bytes, *, diagnostic: bool = False) -> bytes:
    zp_ptr = 0x00
    zp_pages = 0x02
    zp_rem = 0x03
    zp_frame = 0x04
    zp_note = 0x05
    zp_temp = 0x06
    zp_mode = 0x07

    asm = Asm6502(0x8000)
    asm.sei()
    asm.cld()
    asm.ldx_imm(0xFF)
    asm.txs()
    asm.lda_imm(0x00)
    asm.sta_abs(0x2000)
    asm.sta_abs(0x2001)
    asm.sta_abs(0x4015)
    asm.jsr_label("wait_vblank")
    asm.jsr_label("wait_vblank")
    asm.jsr_label("init_apu")
    asm.lda_imm(0)
    asm.sta_zp(zp_frame)
    asm.sta_zp(zp_note)
    asm.sta_zp(zp_mode)
    if diagnostic:
        asm.jsr_label("draw_current_mode")
    else:
        asm.jsr_label("draw_final_cool")

    asm.label("main_loop")
    asm.jsr_label("wait_vblank")
    asm.jsr_label("update_scroll")
    asm.inc_zp(zp_frame)
    if diagnostic:
        asm.lda_zp(zp_frame)
        asm.and_imm(0x7F)
        asm.bne("skip_mode_switch")
        asm.inc_zp(zp_mode)
        asm.lda_zp(zp_mode)
        asm.and_imm(0x03)
        asm.sta_zp(zp_mode)
        asm.jsr_label("draw_current_mode")
        asm.label("skip_mode_switch")
    else:
        asm.lda_zp(zp_frame)
        asm.and_imm(0x07)
        asm.bne("skip_palette_anim")
        asm.jsr_label("animate_palette")
        asm.label("skip_palette_anim")
    asm.lda_zp(zp_frame)
    asm.and_imm(0x03)
    asm.bne("skip_music")
    asm.jsr_label("update_music")
    asm.label("skip_music")
    asm.jmp_label("main_loop")

    asm.label("wait_vblank")
    asm.label("vblank_poll")
    asm.bit_abs(0x2002)
    asm.bpl("vblank_poll")
    asm.rts()

    asm.label("display_off")
    asm.lda_imm(0x00)
    asm.sta_abs(0x2001)
    asm.sta_abs(0x2000)
    asm.rts()

    asm.label("reset_mapper_video")
    asm.lda_imm(0x00)
    asm.sta_abs(0xFF01)
    asm.sta_abs(0xFF12)
    asm.sta_abs(0xFF02)
    asm.sta_abs(0xFF06)
    asm.sta_abs(0xFF0A)
    asm.sta_abs(0xFF1A)
    asm.sta_abs(0xFF22)
    asm.rts()

    asm.label("setup_video_1k")
    asm.lda_imm(0x00)
    asm.sta_abs(0xFF23)
    asm.lda_imm(0x01)
    asm.sta_abs(0xFF2B)
    asm.lda_imm(0x02)
    asm.sta_abs(0xFF33)
    asm.lda_imm(0x03)
    asm.sta_abs(0xFF3B)
    asm.lda_imm(0x04)
    asm.sta_abs(0xFF43)
    asm.lda_imm(0x05)
    asm.sta_abs(0xFF4B)
    asm.lda_imm(0x06)
    asm.sta_abs(0xFF53)
    asm.lda_imm(0x07)
    asm.sta_abs(0xFF5B)
    asm.rts()

    asm.label("setup_video_2k")
    asm.lda_imm(0x00)
    asm.sta_abs(0xFF03)
    asm.lda_imm(0x01)
    asm.sta_abs(0xFF0B)
    asm.lda_imm(0x02)
    asm.sta_abs(0xFF13)
    asm.lda_imm(0x03)
    asm.sta_abs(0xFF1B)
    asm.rts()

    asm.label("draw_current_mode")
    asm.lda_zp(zp_mode)
    asm.and_imm(0x03)
    asm.beq("draw_mode0")
    asm.cmp_imm(0x01)
    asm.beq("draw_mode1")
    asm.cmp_imm(0x02)
    asm.beq("draw_mode2")
    asm.jmp_label("draw_mode3")

    asm.label("draw_mode0")
    asm.jsr_label("display_off")
    asm.jsr_label("reset_mapper_video")
    asm.jsr_label("setup_video_1k")
    asm.jsr_label("write_palette0")
    asm.jsr_label("write_patterns0")
    asm.jsr_label("write_nametable20")
    asm.jsr_label("finish_display0")
    asm.rts()

    asm.label("draw_mode1")
    asm.jsr_label("display_off")
    asm.jsr_label("reset_mapper_video")
    asm.lda_imm(0x01)
    asm.sta_abs(0xFF01)
    asm.jsr_label("setup_video_1k")
    asm.jsr_label("write_palette1")
    asm.jsr_label("write_patterns0")
    asm.jsr_label("write_nametable_all")
    asm.jsr_label("finish_display0")
    asm.rts()

    asm.label("draw_mode2")
    asm.jsr_label("display_off")
    asm.jsr_label("reset_mapper_video")
    asm.jsr_label("setup_video_2k")
    asm.jsr_label("write_palette2")
    asm.jsr_label("write_patterns0")
    asm.jsr_label("write_patterns1")
    asm.jsr_label("write_nametable_all")
    asm.jsr_label("finish_display_bg1000")
    asm.rts()

    asm.label("draw_mode3")
    asm.jsr_label("display_off")
    asm.jsr_label("reset_mapper_video")
    asm.lda_imm(0x02)
    asm.sta_abs(0xFF01)
    asm.jsr_label("setup_video_1k")
    asm.jsr_label("write_palette3")
    asm.jsr_label("write_patterns0")
    asm.jsr_label("write_nametable24")
    asm.jsr_label("finish_display_nt1")
    asm.rts()

    asm.label("draw_final_cool")
    asm.jsr_label("display_off")
    asm.jsr_label("reset_mapper_video")
    asm.lda_imm(0x01)
    asm.sta_abs(0xFF01)
    asm.jsr_label("setup_video_1k")
    asm.jsr_label("write_palette0")
    asm.jsr_label("write_patterns0")
    asm.jsr_label("write_patterns1")
    asm.jsr_label("write_nametable_all")
    asm.jsr_label("finish_display0")
    asm.rts()

    asm.label("copy_blob")
    asm.ldy_imm(0x00)
    asm.lda_zp(zp_pages)
    asm.beq("copy_remainder")
    asm.label("copy_page")
    asm.lda_ind_y(zp_ptr)
    asm.sta_abs(0x2007)
    asm.iny()
    asm.bne("copy_page")
    asm.inc_zp(zp_ptr + 1)
    asm.dec_zp(zp_pages)
    asm.bne("copy_page")
    asm.label("copy_remainder")
    asm.ldx_zp(zp_rem)
    asm.beq("copy_done")
    asm.ldy_imm(0x00)
    asm.label("copy_remainder_loop")
    asm.lda_ind_y(zp_ptr)
    asm.sta_abs(0x2007)
    asm.iny()
    asm.dex()
    asm.bne("copy_remainder_loop")
    asm.label("copy_done")
    asm.rts()

    def emit_write_palette_routine(name: str, palette_label: str) -> None:
        asm.label(name)
        asm.bit_abs(0x2002)
        asm.lda_imm(0x3F)
        asm.sta_abs(0x2006)
        asm.lda_imm(0x00)
        asm.sta_abs(0x2006)
        emit_label_ptr(asm, palette_label, zp_ptr)
        emit_blob_len(asm, 32, zp_pages, zp_rem)
        asm.jsr_label("copy_blob")
        asm.rts()

    emit_write_palette_routine("write_palette0", "palette0")
    emit_write_palette_routine("write_palette1", "palette1")
    emit_write_palette_routine("write_palette2", "palette2")
    emit_write_palette_routine("write_palette3", "palette3")

    asm.label("write_patterns0")
    asm.bit_abs(0x2002)
    asm.lda_imm(0x00)
    asm.sta_abs(0x2006)
    asm.sta_abs(0x2006)
    emit_label_ptr(asm, "patterns", zp_ptr)
    emit_blob_len(asm, len(patterns), zp_pages, zp_rem)
    asm.jsr_label("copy_blob")
    asm.rts()

    asm.label("write_patterns1")
    asm.bit_abs(0x2002)
    asm.lda_imm(0x10)
    asm.sta_abs(0x2006)
    asm.lda_imm(0x00)
    asm.sta_abs(0x2006)
    emit_label_ptr(asm, "patterns", zp_ptr)
    emit_blob_len(asm, len(patterns), zp_pages, zp_rem)
    asm.jsr_label("copy_blob")
    asm.rts()

    def emit_write_nametable_routine(name: str, high: int, low: int = 0x00) -> None:
        asm.label(name)
        asm.bit_abs(0x2002)
        asm.lda_imm(high)
        asm.sta_abs(0x2006)
        asm.lda_imm(low)
        asm.sta_abs(0x2006)
        emit_label_ptr(asm, "nametable", zp_ptr)
        emit_blob_len(asm, len(nametable), zp_pages, zp_rem)
        asm.jsr_label("copy_blob")
        asm.rts()

    emit_write_nametable_routine("write_nametable20", 0x20)
    emit_write_nametable_routine("write_nametable24", 0x24)
    emit_write_nametable_routine("write_nametable28", 0x28)
    emit_write_nametable_routine("write_nametable2c", 0x2C)

    asm.label("write_nametable_all")
    asm.jsr_label("write_nametable20")
    asm.jsr_label("write_nametable24")
    asm.jsr_label("write_nametable28")
    asm.jsr_label("write_nametable2c")
    asm.rts()

    asm.label("finish_display0")
    asm.bit_abs(0x2002)
    asm.lda_imm(0x00)
    asm.sta_abs(0x2005)
    asm.sta_abs(0x2005)
    asm.sta_abs(0x2000)
    asm.lda_imm(0x1E)
    asm.sta_abs(0x2001)
    asm.rts()

    asm.label("finish_display_nt1")
    asm.bit_abs(0x2002)
    asm.lda_imm(0x00)
    asm.sta_abs(0x2005)
    asm.sta_abs(0x2005)
    asm.lda_imm(0x01)
    asm.sta_abs(0x2000)
    asm.lda_imm(0x1E)
    asm.sta_abs(0x2001)
    asm.rts()

    asm.label("finish_display_bg1000")
    asm.bit_abs(0x2002)
    asm.lda_imm(0x00)
    asm.sta_abs(0x2005)
    asm.sta_abs(0x2005)
    asm.lda_imm(0x10)
    asm.sta_abs(0x2000)
    asm.lda_imm(0x1E)
    asm.sta_abs(0x2001)
    asm.rts()

    asm.label("legacy_write_palette")
    asm.lda_imm(0x3F)
    asm.sta_abs(0x2006)
    asm.lda_imm(0x00)
    asm.sta_abs(0x2006)
    emit_label_ptr(asm, "palette", zp_ptr)
    emit_blob_len(asm, 32, zp_pages, zp_rem)
    asm.jsr_label("copy_blob")
    asm.rts()

    asm.label("init_apu")
    asm.lda_imm(0xC0)
    asm.sta_abs(0x4017)
    asm.lda_imm(0x0F)
    asm.sta_abs(0x4015)
    asm.lda_imm(0x3F)
    asm.sta_abs(0x4000)
    asm.lda_imm(0x00)
    asm.sta_abs(0x4001)
    asm.lda_imm(0x76)
    asm.sta_abs(0x4004)
    asm.lda_imm(0x00)
    asm.sta_abs(0x4005)
    asm.lda_imm(0xFF)
    asm.sta_abs(0x4008)
    asm.lda_imm(0x16)
    asm.sta_abs(0x400C)
    asm.lda_imm(0x04)
    asm.sta_abs(0x400E)
    asm.rts()

    asm.label("update_music")
    asm.ldx_zp(zp_note)
    asm.lda_abs_x_label("pulse1_lo")
    asm.sta_abs(0x4002)
    asm.lda_abs_x_label("pulse1_hi")
    asm.sta_abs(0x4003)
    asm.lda_abs_x_label("pulse2_lo")
    asm.sta_abs(0x4006)
    asm.lda_abs_x_label("pulse2_hi")
    asm.sta_abs(0x4007)
    asm.lda_abs_x_label("tri_lo")
    asm.sta_abs(0x400A)
    asm.lda_abs_x_label("tri_hi")
    asm.sta_abs(0x400B)
    asm.lda_abs_x_label("noise_vol")
    asm.sta_abs(0x400C)
    asm.lda_abs_x_label("noise_period")
    asm.sta_abs(0x400E)
    asm.lda_imm(0x18)
    asm.sta_abs(0x400F)
    asm.inx()
    asm.cpx_imm(64)
    asm.bne("store_note")
    asm.ldx_imm(0)
    asm.label("store_note")
    asm.stx_zp(zp_note)
    asm.rts()

    asm.label("animate_palette")
    asm.lda_zp(zp_frame)
    asm.and_imm(0x07)
    asm.sta_zp(zp_temp)
    asm.ldx_zp(zp_temp)
    asm.lda_imm(0x3F)
    asm.sta_abs(0x2006)
    asm.lda_imm(0x02)
    asm.sta_abs(0x2006)
    asm.lda_abs_x_label("palette_cycle_a")
    asm.sta_abs(0x2007)
    asm.lda_imm(0x3F)
    asm.sta_abs(0x2006)
    asm.lda_imm(0x03)
    asm.sta_abs(0x2006)
    asm.lda_abs_x_label("palette_cycle_b")
    asm.sta_abs(0x2007)
    asm.rts()

    asm.label("update_scroll")
    asm.lda_zp(zp_frame)
    asm.and_imm(0x1F)
    asm.sta_zp(zp_temp)
    asm.ldx_zp(zp_temp)
    asm.lda_abs_x_label("scroll_wave")
    asm.sta_abs(0x2005)
    asm.lda_imm(0x00)
    asm.sta_abs(0x2005)
    asm.rts()

    asm.label("palette")
    asm.label("palette0")
    asm.bytes(bytes([
        0x0F, 0x01, 0x27, 0x30,
        0x0F, 0x12, 0x28, 0x30,
        0x0F, 0x16, 0x26, 0x37,
        0x0F, 0x02, 0x21, 0x31,
        0x0F, 0x30, 0x27, 0x01,
        0x0F, 0x30, 0x16, 0x28,
        0x0F, 0x30, 0x11, 0x21,
        0x0F, 0x30, 0x27, 0x16,
    ]))
    asm.label("palette1")
    asm.bytes(bytes([
        0x0F, 0x0A, 0x1A, 0x30,
        0x0F, 0x19, 0x29, 0x30,
        0x0F, 0x0B, 0x1B, 0x30,
        0x0F, 0x02, 0x12, 0x30,
        0x0F, 0x30, 0x1A, 0x0A,
        0x0F, 0x30, 0x29, 0x19,
        0x0F, 0x30, 0x1B, 0x0B,
        0x0F, 0x30, 0x12, 0x02,
    ]))
    asm.label("palette2")
    asm.bytes(bytes([
        0x0F, 0x11, 0x21, 0x30,
        0x0F, 0x17, 0x27, 0x30,
        0x0F, 0x16, 0x26, 0x37,
        0x0F, 0x01, 0x31, 0x30,
        0x0F, 0x30, 0x21, 0x11,
        0x0F, 0x30, 0x27, 0x17,
        0x0F, 0x30, 0x26, 0x16,
        0x0F, 0x30, 0x31, 0x01,
    ]))
    asm.label("palette3")
    asm.bytes(bytes([
        0x0F, 0x06, 0x16, 0x30,
        0x0F, 0x15, 0x25, 0x30,
        0x0F, 0x05, 0x15, 0x30,
        0x0F, 0x07, 0x27, 0x30,
        0x0F, 0x30, 0x16, 0x06,
        0x0F, 0x30, 0x25, 0x15,
        0x0F, 0x30, 0x15, 0x05,
        0x0F, 0x30, 0x27, 0x07,
    ]))
    asm.label("palette_cycle_a")
    asm.bytes(bytes([0x27, 0x28, 0x37, 0x30, 0x38, 0x27, 0x17, 0x28]))
    asm.label("palette_cycle_b")
    asm.bytes(bytes([0x30, 0x37, 0x27, 0x28, 0x30, 0x38, 0x27, 0x16]))
    asm.label("scroll_wave")
    asm.bytes(bytes([0, 1, 2, 3, 4, 5, 4, 3, 2, 1, 0, 255, 254, 253, 252, 251,
                     252, 253, 254, 255, 0, 1, 2, 3, 2, 1, 0, 255, 254, 255, 0, 0]))

    emit_action_music_tables(asm)

    asm.label("patterns")
    asm.bytes(patterns)
    asm.label("nametable")
    asm.bytes(nametable)

    program = asm.resolve()
    if len(program) > 0x3F00:
        raise RuntimeError(f"cool demo program too large for $8000-$BFFF: {len(program)} bytes")
    return struct.pack("<H", 0x8000) + program


def get_fat12(fat: bytes | bytearray, cluster: int) -> int:
    pos = cluster + cluster // 2
    if cluster & 1:
        return ((fat[pos] >> 4) | (fat[pos + 1] << 4)) & 0x0FFF
    return (fat[pos] | ((fat[pos + 1] & 0x0F) << 8)) & 0x0FFF


def set_fat12(fat: bytearray, cluster: int, value: int) -> None:
    pos = cluster + cluster // 2
    value &= 0x0FFF
    if cluster & 1:
        fat[pos] = (fat[pos] & 0x0F) | ((value << 4) & 0xF0)
        fat[pos + 1] = (value >> 4) & 0xFF
    else:
        fat[pos] = value & 0xFF
        fat[pos + 1] = (fat[pos + 1] & 0xF0) | ((value >> 8) & 0x0F)


def root_name(name: str, ext: str) -> bytes:
    return name.upper().encode("ascii").ljust(8, b" ") + ext.upper().encode("ascii").ljust(3, b" ")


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


def write_root_entry(root: bytearray, index: int, name: str, ext: str, attr: int, cluster: int, size: int) -> None:
    off = index * 32
    root[off : off + 11] = root_name(name, ext)
    root[off + 11] = attr & 0xFF
    root[off + 26 : off + 28] = struct.pack("<H", cluster)
    root[off + 28 : off + 32] = struct.pack("<I", size)


def build_standalone_image(source: bytes, cmd: bytes, *, load_chinese: bool = True) -> bytes:
    bps, spc, reserved, fat_count, root_entries, total_sectors, spf, root_offset, data_offset = fat_geometry(source)
    if bps != SECTOR_SIZE:
        raise RuntimeError(f"unsupported sector size: {bps}")
    cluster_size = spc * bps
    image = bytearray([0xF6] * (total_sectors * bps))
    boot = bytearray(source[:bps])
    boot[43:54] = VOLUME_LABEL
    image[:bps] = boot

    files = [
        ("BBGDOS", "SYS", *extract_file(source, "BBGDOS", "SYS")),
        ("COMMAND", "CMD", *extract_file(source, "COMMAND", "CMD")),
    ]
    if load_chinese:
        files.extend([
            ("BBGCDOS", "CMD", *extract_file(source, "BBGCDOS", "CMD")),
            ("CCLIB16", "", *extract_file(source, "CCLIB16", "")),
            ("AUTOEXEC", "BAT", b"bbgcdos/z3\r\ngarydemo\r\n", 0x20),
        ])
    else:
        files.append(("AUTOEXEC", "BAT", b"garydemo\r\n", 0x20))
    files.append(("GARYDEMO", "CMD", cmd, 0x20))

    fat = bytearray(spf * bps)
    fat[0:3] = bytes([source[21], 0xFF, 0xFF])
    root = bytearray(root_entries * 32)
    next_cluster = 2

    for index, (name, ext, data, attr) in enumerate(files):
        clusters_needed = max(1, (len(data) + cluster_size - 1) // cluster_size)
        first_cluster = next_cluster
        for i in range(clusters_needed):
            cluster = next_cluster + i
            set_fat12(fat, cluster, 0xFFF if i == clusters_needed - 1 else cluster + 1)
            off = data_offset + (cluster - 2) * cluster_size
            chunk = data[i * cluster_size : (i + 1) * cluster_size]
            image[off : off + cluster_size] = bytes([0]) * cluster_size
            image[off : off + len(chunk)] = chunk
        write_root_entry(root, index, name, ext, attr, first_cluster, len(data))
        next_cluster += clusters_needed

    for fat_index in range(fat_count):
        off = (reserved + fat_index * spf) * bps
        image[off : off + len(fat)] = fat
    image[root_offset : root_offset + len(root)] = root

    return bytes(image)


def save_preview(image: Image.Image, path: Path) -> None:
    preview = image.convert("P")
    palette = [
        0, 0, 0,
        56, 92, 200,
        244, 128, 24,
        248, 248, 248,
    ] + [0, 0, 0] * 252
    preview.putpalette(palette)
    preview.save(path)


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Generate BBK Gary demo image")
    parser.add_argument("--source", type=Path, default=Path("bbk-img/步步高开发系统BASM_EDIT_DEBUG.IMG"))
    parser.add_argument("--variant", choices=("safe", "cool", "cool-diagnostic"), default="safe")
    parser.add_argument("--out", type=Path, action="append", required=True)
    parser.add_argument("--preview", type=Path)
    return parser.parse_args()


def main() -> int:
    args = parse_args()
    patterns, nametable, preview = make_art()
    if args.variant == "safe":
        cmd = build_safe_program()
    else:
        cmd = build_cool_program(patterns, nametable, diagnostic=args.variant == "cool-diagnostic")
    image = build_standalone_image(args.source.read_bytes(), cmd, load_chinese=args.variant == "safe")
    for out in args.out:
        out.parent.mkdir(parents=True, exist_ok=True)
        out.write_bytes(image)
        print(f"wrote {out} variant={args.variant} sha1={hashlib.sha1(image).hexdigest()} cmd_size={len(cmd)}")
    if args.preview:
        args.preview.parent.mkdir(parents=True, exist_ok=True)
        save_preview(preview, args.preview)
        print(f"preview {args.preview}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
