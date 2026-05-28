#!/usr/bin/env python3
"""
Generate SB2K diagnostic FAT12 images.

The produced image contains AUTOEXEC.BAT and GAME.EXE. GAME.EXE is a small
6502 program loaded at $8000 by the SB2K BIOS. It emits debug markers through
$4303. The basic variant crosses the $4301 handoff, then exercises standard
PPU and C3 writes. The nmi-irq variant additionally installs fixed-bank
NMI/IRQ handlers and tests C3 scanline IRQ delivery. The prg-bank variant
tests C3 PRG bank switching for reg6/reg7 and bit6 bank-swap mode. The
chr-irq variant stresses scanline IRQ driven CHR bank switching during
rendering.
"""

from __future__ import annotations

import argparse
import pathlib
import struct
from dataclasses import dataclass


IMAGE_SIZE = 1440 * 1024
SECTOR_SIZE = 512
TOTAL_SECTORS = IMAGE_SIZE // SECTOR_SIZE
FAT_SECTORS = 9
ROOT_ENTRIES = 224
ROOT_SECTORS = 14
DATA_SECTOR = 1 + FAT_SECTORS * 2 + ROOT_SECTORS
DATA_OFFSET = DATA_SECTOR * SECTOR_SIZE
MEDIA_DESCRIPTOR = 0xF0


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

    def pad_to(self, address: int, value: int = 0x00) -> None:
        if address < self.pc:
            raise ValueError(f"cannot pad backwards from ${self.pc:04X} to ${address:04X}")
        self.data.extend([value & 0xFF] * (address - self.pc))

    def abs_fixup(self, label: str) -> None:
        pos = len(self.data)
        self.word(0)
        self.fixups.append((pos, label, "abs"))

    def rel_fixup(self, label: str) -> None:
        pos = len(self.data)
        self.byte(0)
        self.fixups.append((pos, label, "rel"))

    def resolve(self) -> bytes:
        for pos, label, kind in self.fixups:
            if label not in self.labels:
                raise ValueError(f"undefined label {label}")
            target = self.labels[label]
            if kind == "abs":
                self.data[pos : pos + 2] = struct.pack("<H", target & 0xFFFF)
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
    def cli(self) -> None: self.byte(0x58)
    def cld(self) -> None: self.byte(0xD8)
    def jmp_abs(self, addr: int) -> None: self.byte(0x4C); self.word(addr)
    def jmp_label(self, label: str) -> None: self.byte(0x4C); self.abs_fixup(label)
    def jsr_abs(self, addr: int) -> None: self.byte(0x20); self.word(addr)
    def jsr_label(self, label: str) -> None: self.byte(0x20); self.abs_fixup(label)
    def rts(self) -> None: self.byte(0x60)
    def rti(self) -> None: self.byte(0x40)
    def pha(self) -> None: self.byte(0x48)
    def pla(self) -> None: self.byte(0x68)
    def lda_imm(self, value: int) -> None: self.byte(0xA9, value)
    def lda_abs(self, addr: int) -> None: self.byte(0xAD); self.word(addr)
    def ldx_imm(self, value: int) -> None: self.byte(0xA2, value)
    def ldy_imm(self, value: int) -> None: self.byte(0xA0, value)
    def lda_abs_x_label(self, label: str) -> None: self.byte(0xBD); self.abs_fixup(label)
    def sta_abs(self, addr: int) -> None: self.byte(0x8D); self.word(addr)
    def sta_abs_x(self, addr: int) -> None: self.byte(0x9D); self.word(addr)
    def stx_abs(self, addr: int) -> None: self.byte(0x8E); self.word(addr)
    def sty_abs(self, addr: int) -> None: self.byte(0x8C); self.word(addr)
    def inx(self) -> None: self.byte(0xE8)
    def dey(self) -> None: self.byte(0x88)
    def inc_abs(self, addr: int) -> None: self.byte(0xEE); self.word(addr)
    def txa(self) -> None: self.byte(0x8A)
    def and_imm(self, value: int) -> None: self.byte(0x29, value)
    def clc(self) -> None: self.byte(0x18)
    def adc_imm(self, value: int) -> None: self.byte(0x69, value)
    def cmp_imm(self, value: int) -> None: self.byte(0xC9, value)
    def cpx_imm(self, value: int) -> None: self.byte(0xE0, value)
    def bcs(self, label: str) -> None: self.byte(0xB0); self.rel_fixup(label)
    def bne(self, label: str) -> None: self.byte(0xD0); self.rel_fixup(label)


def emit_marker(asm: Asm6502, value: int) -> None:
    asm.lda_imm(value)
    asm.sta_abs(0x4303)


def emit_set_c3_reg(asm: Asm6502, selector: int, value: int) -> None:
    asm.lda_imm(selector)
    asm.sta_abs(0x8000)
    asm.lda_imm(value)
    asm.sta_abs(0x8001)


def emit_wait(asm: Asm6502, name: str, outer: int) -> None:
    asm.ldx_imm(0x00)
    asm.label(f"{name}_outer")
    asm.ldy_imm(0x00)
    asm.label(f"{name}_inner")
    asm.dey()
    asm.bne(f"{name}_inner")
    asm.inx()
    asm.cpx_imm(outer)
    asm.bne(f"{name}_outer")


def emit_copy_payload(
    asm: Asm6502,
    name: str,
    pbank_index: int,
    pbank_value: int,
    dest_addr: int,
    payload_label: str,
    payload_len: int,
) -> None:
    if not 0 <= pbank_index <= 7:
        raise ValueError("pbank_index must be 0..7")
    if not 0 < payload_len <= 255:
        raise ValueError("payload_len must fit one X-indexed copy loop")
    asm.lda_imm(pbank_value)
    asm.sta_abs(0x4040 + pbank_index)
    asm.ldx_imm(0x00)
    asm.label(f"{name}_copy_loop")
    asm.lda_abs_x_label(payload_label)
    asm.sta_abs_x(dest_addr)
    asm.inx()
    asm.cpx_imm(payload_len)
    asm.bne(f"{name}_copy_loop")


def build_game_exe() -> bytes:
    asm = Asm6502(0x8000)
    asm.jmp_abs(0x804F)
    asm.word(0x55AA)
    asm.pad_to(0x804F)

    asm.label("start")
    asm.sei()
    asm.cld()
    emit_marker(asm, 0x01)
    asm.lda_imm(0x00)
    asm.sta_abs(0x2000)
    asm.lda_imm(0x1E)
    asm.sta_abs(0x2001)
    emit_marker(asm, 0x02)

    asm.lda_imm(0x55)
    asm.sta_abs(0x5006)
    emit_marker(asm, 0x03)

    asm.lda_imm(0x55)
    asm.sta_abs(0x4301)
    emit_marker(asm, 0x10)

    asm.lda_imm(0x00)
    asm.sta_abs(0x2000)
    asm.sta_abs(0x2001)
    asm.jsr_label("write_palette")
    emit_marker(asm, 0x11)
    asm.jsr_label("write_patterns")
    emit_marker(asm, 0x12)
    asm.jsr_label("write_nametable")
    emit_marker(asm, 0x13)

    emit_set_c3_reg(asm, 0x00, 0x00)
    emit_set_c3_reg(asm, 0x01, 0x02)
    emit_set_c3_reg(asm, 0x02, 0x90)
    emit_set_c3_reg(asm, 0x03, 0x91)
    emit_set_c3_reg(asm, 0x04, 0x92)
    emit_set_c3_reg(asm, 0x05, 0x93)
    emit_set_c3_reg(asm, 0x06, 0x00)
    emit_set_c3_reg(asm, 0x07, 0x01)
    emit_marker(asm, 0x20)

    asm.lda_imm(0x80)
    asm.sta_abs(0x8000)
    emit_marker(asm, 0x21)
    asm.lda_imm(0x00)
    asm.sta_abs(0xE000)
    emit_marker(asm, 0x22)

    asm.lda_imm(0x00)
    asm.sta_abs(0x2000)
    asm.lda_imm(0x1E)
    asm.sta_abs(0x2001)
    emit_marker(asm, 0x30)

    asm.label("forever")
    asm.jmp_label("forever")

    asm.label("write_palette")
    asm.lda_imm(0x3F)
    asm.sta_abs(0x2006)
    asm.lda_imm(0x00)
    asm.sta_abs(0x2006)
    asm.ldx_imm(0x00)
    asm.label("palette_loop")
    asm.lda_abs_x_label("palette")
    asm.sta_abs(0x2007)
    asm.inx()
    asm.cpx_imm(0x20)
    asm.bne("palette_loop")
    asm.rts()

    asm.label("write_patterns")
    asm.lda_imm(0x00)
    asm.sta_abs(0x2006)
    asm.sta_abs(0x2006)
    asm.ldx_imm(0x00)
    asm.label("pattern_loop")
    asm.lda_abs_x_label("patterns")
    asm.sta_abs(0x2007)
    asm.inx()
    asm.cpx_imm(0x40)
    asm.bne("pattern_loop")
    asm.rts()

    asm.label("write_nametable")
    asm.lda_imm(0x20)
    asm.sta_abs(0x2006)
    asm.lda_imm(0x00)
    asm.sta_abs(0x2006)
    asm.ldy_imm(0x04)
    asm.label("nt_page_loop")
    asm.ldx_imm(0x00)
    asm.label("nt_byte_loop")
    asm.txa()
    asm.and_imm(0x01)
    asm.clc()
    asm.adc_imm(0x01)
    asm.sta_abs(0x2007)
    asm.inx()
    asm.bne("nt_byte_loop")
    asm.dey()
    asm.bne("nt_page_loop")
    asm.rts()

    asm.label("palette")
    asm.bytes(bytes([
        0x0F, 0x30, 0x21, 0x11, 0x0F, 0x16, 0x27, 0x38,
        0x0F, 0x01, 0x21, 0x31, 0x0F, 0x06, 0x16, 0x26,
        0x0F, 0x30, 0x21, 0x11, 0x0F, 0x16, 0x27, 0x38,
        0x0F, 0x01, 0x21, 0x31, 0x0F, 0x06, 0x16, 0x26,
    ]))

    asm.label("patterns")
    asm.bytes(bytes([
        # tile 0: blank
        0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
        0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
        # tile 1: vertical stripes
        0xAA, 0x55, 0xAA, 0x55, 0xAA, 0x55, 0xAA, 0x55,
        0x00, 0xFF, 0x00, 0xFF, 0x00, 0xFF, 0x00, 0xFF,
        # tile 2: horizontal bars
        0xFF, 0xFF, 0x00, 0x00, 0xFF, 0xFF, 0x00, 0x00,
        0x00, 0x00, 0xFF, 0xFF, 0x00, 0x00, 0xFF, 0xFF,
        # tile 3: checker
        0xCC, 0x33, 0xCC, 0x33, 0xCC, 0x33, 0xCC, 0x33,
        0x33, 0xCC, 0x33, 0xCC, 0x33, 0xCC, 0x33, 0xCC,
    ]))

    game = asm.resolve()
    if len(game) < 4096:
        game += bytes([0x00]) * (4096 - len(game))
    return game


def build_nmi_irq_handlers() -> bytes:
    asm = Asm6502(0xE100)

    asm.label("nmi")
    asm.pha()
    asm.lda_abs(0x6000)
    asm.cmp_imm(0x03)
    asm.bcs("nmi_skip_marker")
    asm.clc()
    asm.adc_imm(0x40)
    asm.sta_abs(0x4303)
    asm.label("nmi_skip_marker")
    asm.inc_abs(0x6000)
    asm.pla()
    asm.rti()

    asm.pad_to(0xE120, 0xEA)

    asm.label("irq")
    asm.pha()
    asm.lda_abs(0x6001)
    asm.cmp_imm(0x03)
    asm.bcs("irq_skip_marker")
    asm.clc()
    asm.adc_imm(0x50)
    asm.sta_abs(0x4303)
    asm.label("irq_skip_marker")
    asm.inc_abs(0x6001)
    asm.lda_imm(0x00)
    asm.sta_abs(0xE000)
    asm.pla()
    asm.rti()

    return asm.resolve()


def build_nmi_irq_game_exe() -> bytes:
    handlers = build_nmi_irq_handlers()
    if len(handlers) > 0x100:
        raise ValueError("NMI/IRQ handler payload must fit in one indexed copy page")

    asm = Asm6502(0x8000)
    asm.jmp_abs(0x804F)
    asm.word(0x55AA)
    asm.pad_to(0x804F)

    asm.label("start")
    asm.sei()
    asm.cld()
    emit_marker(asm, 0x01)
    asm.lda_imm(0x00)
    asm.sta_abs(0x2000)
    asm.sta_abs(0x2001)

    asm.lda_imm(0x9E)
    asm.sta_abs(0x4046)
    asm.lda_imm(0x9F)
    asm.sta_abs(0x4047)
    asm.ldx_imm(0x00)
    asm.label("copy_handler_loop")
    asm.lda_abs_x_label("handler_payload")
    asm.sta_abs_x(0xE100)
    asm.inx()
    asm.cpx_imm(len(handlers))
    asm.bne("copy_handler_loop")

    asm.lda_imm(0x00)
    asm.sta_abs(0xFFFA)
    asm.lda_imm(0xE1)
    asm.sta_abs(0xFFFB)
    asm.lda_imm(0x00)
    asm.sta_abs(0xFFFC)
    asm.lda_imm(0xE1)
    asm.sta_abs(0xFFFD)
    asm.lda_imm(0x20)
    asm.sta_abs(0xFFFE)
    asm.lda_imm(0xE1)
    asm.sta_abs(0xFFFF)
    emit_marker(asm, 0x02)

    asm.lda_imm(0x55)
    asm.sta_abs(0x5006)
    emit_marker(asm, 0x03)

    asm.lda_imm(0x55)
    asm.sta_abs(0x4301)
    emit_marker(asm, 0x10)

    asm.lda_imm(0x00)
    asm.sta_abs(0x6000)
    asm.sta_abs(0x6001)
    asm.sta_abs(0x2000)
    asm.sta_abs(0x2001)
    asm.jsr_label("write_palette")
    asm.jsr_label("write_patterns")
    asm.jsr_label("write_nametable")
    emit_marker(asm, 0x11)

    emit_marker(asm, 0x31)
    asm.lda_imm(0x80)
    asm.sta_abs(0x2000)
    asm.lda_imm(0x1E)
    asm.sta_abs(0x2001)
    emit_wait(asm, "wait_nmi", 0x40)
    emit_marker(asm, 0x32)

    asm.sei()
    asm.lda_imm(0x04)
    asm.sta_abs(0xC000)
    asm.lda_imm(0x00)
    asm.sta_abs(0xC001)
    asm.sta_abs(0xE000)
    asm.sta_abs(0xC001)
    asm.sta_abs(0xE001)
    asm.cli()
    emit_marker(asm, 0x51)
    emit_wait(asm, "wait_irq", 0x60)
    asm.sei()
    emit_marker(asm, 0x52)

    asm.label("forever")
    asm.jmp_label("forever")

    asm.label("write_palette")
    asm.lda_imm(0x3F)
    asm.sta_abs(0x2006)
    asm.lda_imm(0x00)
    asm.sta_abs(0x2006)
    asm.ldx_imm(0x00)
    asm.label("palette_loop")
    asm.lda_abs_x_label("palette")
    asm.sta_abs(0x2007)
    asm.inx()
    asm.cpx_imm(0x20)
    asm.bne("palette_loop")
    asm.rts()

    asm.label("write_patterns")
    asm.lda_imm(0x00)
    asm.sta_abs(0x2006)
    asm.sta_abs(0x2006)
    asm.ldx_imm(0x00)
    asm.label("pattern_loop")
    asm.lda_abs_x_label("patterns")
    asm.sta_abs(0x2007)
    asm.inx()
    asm.cpx_imm(0x40)
    asm.bne("pattern_loop")
    asm.rts()

    asm.label("write_nametable")
    asm.lda_imm(0x20)
    asm.sta_abs(0x2006)
    asm.lda_imm(0x00)
    asm.sta_abs(0x2006)
    asm.ldy_imm(0x04)
    asm.label("nt_page_loop")
    asm.ldx_imm(0x00)
    asm.label("nt_byte_loop")
    asm.txa()
    asm.and_imm(0x03)
    asm.sta_abs(0x2007)
    asm.inx()
    asm.bne("nt_byte_loop")
    asm.dey()
    asm.bne("nt_page_loop")
    asm.rts()

    asm.label("palette")
    asm.bytes(bytes([
        0x0F, 0x30, 0x21, 0x11, 0x0F, 0x16, 0x27, 0x38,
        0x0F, 0x01, 0x21, 0x31, 0x0F, 0x06, 0x16, 0x26,
        0x0F, 0x30, 0x21, 0x11, 0x0F, 0x16, 0x27, 0x38,
        0x0F, 0x01, 0x21, 0x31, 0x0F, 0x06, 0x16, 0x26,
    ]))

    asm.label("patterns")
    asm.bytes(bytes([
        0x00, 0x00, 0x00, 0x00, 0xFF, 0xFF, 0xFF, 0xFF,
        0x00, 0x00, 0x00, 0x00, 0xFF, 0xFF, 0xFF, 0xFF,
        0x81, 0x42, 0x24, 0x18, 0x18, 0x24, 0x42, 0x81,
        0x00, 0x3C, 0x7E, 0xFF, 0xFF, 0x7E, 0x3C, 0x00,
        0xAA, 0x55, 0xAA, 0x55, 0xAA, 0x55, 0xAA, 0x55,
        0x55, 0xAA, 0x55, 0xAA, 0x55, 0xAA, 0x55, 0xAA,
        0xFF, 0x81, 0xBD, 0xA5, 0xA5, 0xBD, 0x81, 0xFF,
        0x00, 0x7E, 0x42, 0x5A, 0x5A, 0x42, 0x7E, 0x00,
    ]))

    asm.label("handler_payload")
    asm.bytes(handlers)

    game = asm.resolve()
    if len(game) < 4096:
        game += bytes([0x00]) * (4096 - len(game))
    return game


def build_marker_jump_stub(origin: int, marker: int, target: int) -> bytes:
    asm = Asm6502(origin)
    emit_marker(asm, marker)
    asm.jmp_abs(target)
    return asm.resolve()


def build_prg_restore_stub(origin: int) -> bytes:
    asm = Asm6502(origin)
    asm.lda_imm(0x06)
    asm.sta_abs(0x8000)
    asm.lda_imm(0x00)
    asm.sta_abs(0x8001)
    asm.rts()
    return asm.resolve()


def build_prg_swap_controller() -> bytes:
    asm = Asm6502(0xE100)

    emit_marker(asm, 0x60)
    emit_set_c3_reg(asm, 0x06, 0x01)
    asm.jsr_abs(0x8300)
    emit_marker(asm, 0x69)

    emit_set_c3_reg(asm, 0x07, 0x02)
    asm.jsr_abs(0xA300)
    emit_marker(asm, 0x79)

    emit_marker(asm, 0x80)
    asm.lda_imm(0x46)
    asm.sta_abs(0x8000)
    asm.lda_imm(0x03)
    asm.sta_abs(0x8001)
    asm.jsr_abs(0xC300)
    emit_marker(asm, 0x88)
    asm.rts()
    asm.pad_to(0xE180, 0xEA)
    asm.bytes(build_prg_restore_stub(0xE180))
    return asm.resolve()


def build_prg_bank_game_exe() -> bytes:
    bank1_stub = build_marker_jump_stub(0x8300, 0x61, 0xC000)
    bank2_stub = build_marker_jump_stub(0xA300, 0x72, 0xC000)
    bank3_stub = build_marker_jump_stub(0xC300, 0x83, 0xE180)
    restore_c000 = build_prg_restore_stub(0xC000)
    swap_controller = build_prg_swap_controller()

    asm = Asm6502(0x8000)
    asm.jmp_abs(0x804F)
    asm.word(0x55AA)
    asm.pad_to(0x804F)

    asm.label("start")
    asm.sei()
    asm.cld()
    emit_marker(asm, 0x01)
    asm.lda_imm(0x00)
    asm.sta_abs(0x2000)
    asm.sta_abs(0x2001)

    emit_copy_payload(asm, "bank1", 2, 0x82, 0xA300, "bank1_stub", len(bank1_stub))
    emit_copy_payload(asm, "bank2", 2, 0x84, 0xA300, "bank2_stub", len(bank2_stub))
    emit_copy_payload(asm, "bank3", 2, 0x86, 0xA300, "bank3_stub", len(bank3_stub))
    emit_copy_payload(asm, "restore_c000", 4, 0x9C, 0xC000, "restore_c000", len(restore_c000))
    emit_copy_payload(asm, "swap_e100", 6, 0x9E, 0xE100, "swap_controller", len(swap_controller))
    emit_marker(asm, 0x02)

    asm.lda_imm(0x55)
    asm.sta_abs(0x5006)
    emit_marker(asm, 0x03)

    asm.lda_imm(0x55)
    asm.sta_abs(0x4301)
    emit_marker(asm, 0x10)

    asm.jsr_abs(0xE100)
    emit_marker(asm, 0x89)

    asm.lda_imm(0x00)
    asm.sta_abs(0x2000)
    asm.sta_abs(0x2001)
    asm.jsr_label("write_palette")
    asm.jsr_label("write_patterns")
    asm.jsr_label("write_nametable")
    asm.lda_imm(0x1E)
    asm.sta_abs(0x2001)
    emit_marker(asm, 0x90)

    asm.label("forever")
    asm.jmp_label("forever")

    asm.label("write_palette")
    asm.lda_imm(0x3F)
    asm.sta_abs(0x2006)
    asm.lda_imm(0x00)
    asm.sta_abs(0x2006)
    asm.ldx_imm(0x00)
    asm.label("palette_loop")
    asm.lda_abs_x_label("palette")
    asm.sta_abs(0x2007)
    asm.inx()
    asm.cpx_imm(0x20)
    asm.bne("palette_loop")
    asm.rts()

    asm.label("write_patterns")
    asm.lda_imm(0x00)
    asm.sta_abs(0x2006)
    asm.sta_abs(0x2006)
    asm.ldx_imm(0x00)
    asm.label("pattern_loop")
    asm.lda_abs_x_label("patterns")
    asm.sta_abs(0x2007)
    asm.inx()
    asm.cpx_imm(0x40)
    asm.bne("pattern_loop")
    asm.rts()

    asm.label("write_nametable")
    asm.lda_imm(0x20)
    asm.sta_abs(0x2006)
    asm.lda_imm(0x00)
    asm.sta_abs(0x2006)
    asm.ldy_imm(0x04)
    asm.label("nt_page_loop")
    asm.ldx_imm(0x00)
    asm.label("nt_byte_loop")
    asm.txa()
    asm.and_imm(0x03)
    asm.sta_abs(0x2007)
    asm.inx()
    asm.bne("nt_byte_loop")
    asm.dey()
    asm.bne("nt_page_loop")
    asm.rts()

    asm.label("palette")
    asm.bytes(bytes([
        0x0F, 0x30, 0x21, 0x11, 0x0F, 0x16, 0x27, 0x38,
        0x0F, 0x01, 0x21, 0x31, 0x0F, 0x06, 0x16, 0x26,
        0x0F, 0x30, 0x21, 0x11, 0x0F, 0x16, 0x27, 0x38,
        0x0F, 0x01, 0x21, 0x31, 0x0F, 0x06, 0x16, 0x26,
    ]))

    asm.label("patterns")
    asm.bytes(bytes([
        0xFE, 0x82, 0xBA, 0xAA, 0xBA, 0x82, 0xFE, 0x00,
        0x00, 0x7C, 0x44, 0x54, 0x44, 0x7C, 0x00, 0x00,
        0x18, 0x3C, 0x7E, 0xDB, 0x18, 0x18, 0x18, 0x18,
        0x00, 0x18, 0x24, 0x66, 0x7E, 0x18, 0x18, 0x00,
        0xAA, 0xAA, 0x55, 0x55, 0xAA, 0xAA, 0x55, 0x55,
        0x55, 0x55, 0xAA, 0xAA, 0x55, 0x55, 0xAA, 0xAA,
        0xFF, 0x81, 0xA5, 0xBD, 0xBD, 0xA5, 0x81, 0xFF,
        0x00, 0x7E, 0x5A, 0x42, 0x42, 0x5A, 0x7E, 0x00,
    ]))

    asm.label("bank1_stub")
    asm.bytes(bank1_stub)
    asm.label("bank2_stub")
    asm.bytes(bank2_stub)
    asm.label("bank3_stub")
    asm.bytes(bank3_stub)
    asm.label("restore_c000")
    asm.bytes(restore_c000)
    asm.label("swap_controller")
    asm.bytes(swap_controller)

    game = asm.resolve()
    if len(game) < 4096:
        game += bytes([0x00]) * (4096 - len(game))
    return game


def build_chr_irq_handler() -> bytes:
    asm = Asm6502(0xE100)

    asm.label("irq")
    asm.pha()
    asm.lda_abs(0x6001)
    asm.cmp_imm(0x08)
    asm.bcs("irq_done")
    asm.clc()
    asm.adc_imm(0xA0)
    asm.sta_abs(0x4303)

    asm.lda_imm(0x00)
    asm.sta_abs(0x8000)
    asm.lda_abs(0x6001)
    asm.and_imm(0x01)
    asm.bne("irq_odd_chr")
    asm.lda_imm(0x00)
    asm.jmp_label("irq_set_chr")
    asm.label("irq_odd_chr")
    asm.lda_imm(0x02)
    asm.label("irq_set_chr")
    asm.sta_abs(0x8001)

    asm.inc_abs(0x6001)
    asm.lda_imm(0x00)
    asm.sta_abs(0xC001)
    asm.sta_abs(0xE001)
    asm.pla()
    asm.rti()

    asm.label("irq_done")
    emit_marker(asm, 0xAF)
    asm.lda_imm(0x00)
    asm.sta_abs(0xE000)
    asm.pla()
    asm.rti()

    asm.pad_to(0xE180, 0xEA)
    asm.rti()
    return asm.resolve()


def build_chr_irq_game_exe() -> bytes:
    handler = build_chr_irq_handler()
    if len(handler) > 0x100:
        raise ValueError("CHR/IRQ handler payload must fit in one indexed copy page")

    asm = Asm6502(0x8000)
    asm.jmp_abs(0x804F)
    asm.word(0x55AA)
    asm.pad_to(0x804F)

    asm.label("start")
    asm.sei()
    asm.cld()
    emit_marker(asm, 0x01)
    asm.lda_imm(0x00)
    asm.sta_abs(0x2000)
    asm.sta_abs(0x2001)

    asm.lda_imm(0x9E)
    asm.sta_abs(0x4046)
    asm.lda_imm(0x9F)
    asm.sta_abs(0x4047)
    asm.ldx_imm(0x00)
    asm.label("copy_chr_irq_handler_loop")
    asm.lda_abs_x_label("handler_payload")
    asm.sta_abs_x(0xE100)
    asm.inx()
    asm.cpx_imm(len(handler))
    asm.bne("copy_chr_irq_handler_loop")

    asm.lda_imm(0x80)
    asm.sta_abs(0xFFFA)
    asm.lda_imm(0xE1)
    asm.sta_abs(0xFFFB)
    asm.lda_imm(0x80)
    asm.sta_abs(0xFFFC)
    asm.lda_imm(0xE1)
    asm.sta_abs(0xFFFD)
    asm.lda_imm(0x00)
    asm.sta_abs(0xFFFE)
    asm.lda_imm(0xE1)
    asm.sta_abs(0xFFFF)
    emit_marker(asm, 0x02)

    asm.lda_imm(0x55)
    asm.sta_abs(0x5006)
    emit_marker(asm, 0x03)

    asm.lda_imm(0x55)
    asm.sta_abs(0x4301)
    emit_marker(asm, 0x10)

    asm.lda_imm(0x00)
    asm.sta_abs(0x6001)
    asm.sta_abs(0x2000)
    asm.sta_abs(0x2001)
    asm.jsr_label("write_palette")

    emit_set_c3_reg(asm, 0x00, 0x00)
    asm.jsr_label("write_chr_bank0")
    emit_marker(asm, 0x11)

    emit_set_c3_reg(asm, 0x00, 0x02)
    asm.jsr_label("write_chr_bank2")
    emit_marker(asm, 0x12)

    emit_set_c3_reg(asm, 0x00, 0x00)
    asm.jsr_label("write_nametable")
    emit_marker(asm, 0x13)

    asm.lda_imm(0x00)
    asm.sta_abs(0x2000)
    asm.lda_imm(0x1E)
    asm.sta_abs(0x2001)
    emit_marker(asm, 0x90)

    asm.sei()
    asm.lda_imm(0x10)
    asm.sta_abs(0xC000)
    asm.lda_imm(0x00)
    asm.sta_abs(0xC001)
    asm.sta_abs(0xE000)
    asm.sta_abs(0xC001)
    asm.sta_abs(0xE001)
    emit_marker(asm, 0x91)
    asm.cli()
    emit_wait(asm, "wait_chr_irq", 0x80)
    asm.sei()
    asm.lda_imm(0x00)
    asm.sta_abs(0xE000)
    emit_marker(asm, 0x92)

    asm.label("forever")
    asm.jmp_label("forever")

    asm.label("write_palette")
    asm.lda_imm(0x3F)
    asm.sta_abs(0x2006)
    asm.lda_imm(0x00)
    asm.sta_abs(0x2006)
    asm.ldx_imm(0x00)
    asm.label("chr_irq_palette_loop")
    asm.lda_abs_x_label("palette")
    asm.sta_abs(0x2007)
    asm.inx()
    asm.cpx_imm(0x20)
    asm.bne("chr_irq_palette_loop")
    asm.rts()

    asm.label("write_chr_bank0")
    asm.lda_imm(0x00)
    asm.sta_abs(0x2006)
    asm.sta_abs(0x2006)
    asm.ldx_imm(0x00)
    asm.label("chr0_loop")
    asm.lda_abs_x_label("chr0_patterns")
    asm.sta_abs(0x2007)
    asm.inx()
    asm.cpx_imm(0x80)
    asm.bne("chr0_loop")
    asm.rts()

    asm.label("write_chr_bank2")
    asm.lda_imm(0x00)
    asm.sta_abs(0x2006)
    asm.sta_abs(0x2006)
    asm.ldx_imm(0x00)
    asm.label("chr2_loop")
    asm.lda_abs_x_label("chr2_patterns")
    asm.sta_abs(0x2007)
    asm.inx()
    asm.cpx_imm(0x80)
    asm.bne("chr2_loop")
    asm.rts()

    asm.label("write_nametable")
    asm.lda_imm(0x20)
    asm.sta_abs(0x2006)
    asm.lda_imm(0x00)
    asm.sta_abs(0x2006)
    asm.ldy_imm(0x04)
    asm.label("chr_irq_nt_page_loop")
    asm.ldx_imm(0x00)
    asm.label("chr_irq_nt_byte_loop")
    asm.txa()
    asm.and_imm(0x07)
    asm.sta_abs(0x2007)
    asm.inx()
    asm.bne("chr_irq_nt_byte_loop")
    asm.dey()
    asm.bne("chr_irq_nt_page_loop")
    asm.rts()

    asm.label("palette")
    asm.bytes(bytes([
        0x0F, 0x30, 0x21, 0x11, 0x0F, 0x16, 0x27, 0x38,
        0x0F, 0x01, 0x21, 0x31, 0x0F, 0x06, 0x16, 0x26,
        0x0F, 0x30, 0x21, 0x11, 0x0F, 0x16, 0x27, 0x38,
        0x0F, 0x01, 0x21, 0x31, 0x0F, 0x06, 0x16, 0x26,
    ]))

    asm.label("chr0_patterns")
    asm.bytes(bytes([
        0xFF, 0x81, 0xBD, 0xA5, 0xA5, 0xBD, 0x81, 0xFF,
        0x00, 0x7E, 0x42, 0x5A, 0x5A, 0x42, 0x7E, 0x00,
        0xAA, 0x55, 0xAA, 0x55, 0xAA, 0x55, 0xAA, 0x55,
        0x00, 0xFF, 0x00, 0xFF, 0x00, 0xFF, 0x00, 0xFF,
        0x18, 0x3C, 0x7E, 0xDB, 0x18, 0x18, 0x18, 0x18,
        0x00, 0x18, 0x24, 0x66, 0x7E, 0x18, 0x18, 0x00,
        0xC3, 0x66, 0x3C, 0x18, 0x18, 0x3C, 0x66, 0xC3,
        0x00, 0x99, 0xC3, 0xE7, 0xE7, 0xC3, 0x99, 0x00,
        0xF0, 0xF0, 0x0F, 0x0F, 0xF0, 0xF0, 0x0F, 0x0F,
        0x0F, 0x0F, 0xF0, 0xF0, 0x0F, 0x0F, 0xF0, 0xF0,
        0x80, 0xC0, 0xE0, 0xF0, 0xF8, 0xFC, 0xFE, 0xFF,
        0x7F, 0x3F, 0x1F, 0x0F, 0x07, 0x03, 0x01, 0x00,
        0x11, 0x22, 0x44, 0x88, 0x11, 0x22, 0x44, 0x88,
        0x88, 0x44, 0x22, 0x11, 0x88, 0x44, 0x22, 0x11,
        0x7E, 0x81, 0xA5, 0x81, 0xBD, 0x99, 0x81, 0x7E,
        0x00, 0x7E, 0x5A, 0x7E, 0x42, 0x66, 0x7E, 0x00,
    ]))

    asm.label("chr2_patterns")
    asm.bytes(bytes([
        0x00, 0x7E, 0x42, 0x5A, 0x5A, 0x42, 0x7E, 0x00,
        0xFF, 0x81, 0xBD, 0xA5, 0xA5, 0xBD, 0x81, 0xFF,
        0x55, 0xAA, 0x55, 0xAA, 0x55, 0xAA, 0x55, 0xAA,
        0xFF, 0x00, 0xFF, 0x00, 0xFF, 0x00, 0xFF, 0x00,
        0x00, 0x18, 0x24, 0x66, 0x7E, 0x18, 0x18, 0x00,
        0x18, 0x3C, 0x7E, 0xDB, 0x18, 0x18, 0x18, 0x18,
        0x00, 0x99, 0xC3, 0xE7, 0xE7, 0xC3, 0x99, 0x00,
        0xC3, 0x66, 0x3C, 0x18, 0x18, 0x3C, 0x66, 0xC3,
        0x0F, 0x0F, 0xF0, 0xF0, 0x0F, 0x0F, 0xF0, 0xF0,
        0xF0, 0xF0, 0x0F, 0x0F, 0xF0, 0xF0, 0x0F, 0x0F,
        0x7F, 0x3F, 0x1F, 0x0F, 0x07, 0x03, 0x01, 0x00,
        0x80, 0xC0, 0xE0, 0xF0, 0xF8, 0xFC, 0xFE, 0xFF,
        0x88, 0x44, 0x22, 0x11, 0x88, 0x44, 0x22, 0x11,
        0x11, 0x22, 0x44, 0x88, 0x11, 0x22, 0x44, 0x88,
        0x00, 0x7E, 0x5A, 0x7E, 0x42, 0x66, 0x7E, 0x00,
        0x7E, 0x81, 0xA5, 0x81, 0xBD, 0x99, 0x81, 0x7E,
    ]))

    asm.label("handler_payload")
    asm.bytes(handler)

    game = asm.resolve()
    if len(game) < 4096:
        game += bytes([0x00]) * (4096 - len(game))
    return game


def build_vbank_chr_game_exe() -> bytes:
    asm = Asm6502(0x8000)
    asm.jmp_abs(0x804F)
    asm.word(0x55AA)
    asm.pad_to(0x804F)

    asm.label("start")
    asm.sei()
    asm.cld()
    emit_marker(asm, 0x01)
    asm.lda_imm(0x00)
    asm.sta_abs(0x2000)
    asm.sta_abs(0x2001)

    asm.lda_imm(0x00)
    asm.sta_abs(0x4300)
    asm.jsr_label("write_um_chr_a")
    emit_marker(asm, 0x14)

    asm.lda_imm(0x0F)
    asm.sta_abs(0x4300)
    asm.jsr_label("write_um_chr_b")
    emit_marker(asm, 0x15)

    asm.lda_imm(0x55)
    asm.sta_abs(0x5006)
    emit_marker(asm, 0x03)

    asm.lda_imm(0x55)
    asm.sta_abs(0x4301)
    emit_marker(asm, 0x10)

    asm.lda_imm(0x00)
    asm.sta_abs(0x2000)
    asm.sta_abs(0x2001)
    asm.jsr_label("write_palette")
    asm.jsr_label("write_nametable")

    emit_set_c3_reg(asm, 0x00, 0x00)
    emit_set_c3_reg(asm, 0x01, 0x02)
    emit_marker(asm, 0x90)

    asm.lda_imm(0x00)
    asm.sta_abs(0x2000)
    asm.lda_imm(0x1E)
    asm.sta_abs(0x2001)
    emit_marker(asm, 0x91)

    asm.label("forever")
    asm.jmp_label("forever")

    asm.label("write_um_chr_a")
    asm.lda_imm(0x80)
    asm.sta_abs(0x2006)
    asm.lda_imm(0x00)
    asm.sta_abs(0x2006)
    asm.ldx_imm(0x00)
    asm.label("um_chr_a_loop")
    asm.lda_abs_x_label("chr_a_patterns")
    asm.sta_abs(0x2007)
    asm.inx()
    asm.cpx_imm(0x80)
    asm.bne("um_chr_a_loop")
    asm.rts()

    asm.label("write_um_chr_b")
    asm.lda_imm(0x80)
    asm.sta_abs(0x2006)
    asm.lda_imm(0x00)
    asm.sta_abs(0x2006)
    asm.ldx_imm(0x00)
    asm.label("um_chr_b_loop")
    asm.lda_abs_x_label("chr_b_patterns")
    asm.sta_abs(0x2007)
    asm.inx()
    asm.cpx_imm(0x80)
    asm.bne("um_chr_b_loop")
    asm.rts()

    asm.label("write_palette")
    asm.lda_imm(0x3F)
    asm.sta_abs(0x2006)
    asm.lda_imm(0x00)
    asm.sta_abs(0x2006)
    asm.ldx_imm(0x00)
    asm.label("vbank_palette_loop")
    asm.lda_abs_x_label("palette")
    asm.sta_abs(0x2007)
    asm.inx()
    asm.cpx_imm(0x20)
    asm.bne("vbank_palette_loop")
    asm.rts()

    asm.label("write_nametable")
    asm.lda_imm(0x20)
    asm.sta_abs(0x2006)
    asm.lda_imm(0x00)
    asm.sta_abs(0x2006)
    asm.ldy_imm(0x04)
    asm.label("vbank_nt_page_loop")
    asm.ldx_imm(0x00)
    asm.label("vbank_nt_byte_loop")
    asm.txa()
    asm.and_imm(0x07)
    asm.sta_abs(0x2007)
    asm.inx()
    asm.bne("vbank_nt_byte_loop")
    asm.dey()
    asm.bne("vbank_nt_page_loop")
    asm.rts()

    asm.label("palette")
    asm.bytes(bytes([
        0x0F, 0x30, 0x21, 0x11, 0x0F, 0x16, 0x27, 0x38,
        0x0F, 0x01, 0x21, 0x31, 0x0F, 0x06, 0x16, 0x26,
        0x0F, 0x30, 0x21, 0x11, 0x0F, 0x16, 0x27, 0x38,
        0x0F, 0x01, 0x21, 0x31, 0x0F, 0x06, 0x16, 0x26,
    ]))

    asm.label("chr_a_patterns")
    asm.bytes(bytes([
        0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
        0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
        0xAA, 0x55, 0xAA, 0x55, 0xAA, 0x55, 0xAA, 0x55,
        0x00, 0xFF, 0x00, 0xFF, 0x00, 0xFF, 0x00, 0xFF,
        0xFF, 0xFF, 0x00, 0x00, 0xFF, 0xFF, 0x00, 0x00,
        0x00, 0x00, 0xFF, 0xFF, 0x00, 0x00, 0xFF, 0xFF,
        0xCC, 0x33, 0xCC, 0x33, 0xCC, 0x33, 0xCC, 0x33,
        0x33, 0xCC, 0x33, 0xCC, 0x33, 0xCC, 0x33, 0xCC,
        0xF0, 0xF0, 0x0F, 0x0F, 0xF0, 0xF0, 0x0F, 0x0F,
        0x0F, 0x0F, 0xF0, 0xF0, 0x0F, 0x0F, 0xF0, 0xF0,
        0x80, 0xC0, 0xE0, 0xF0, 0xF8, 0xFC, 0xFE, 0xFF,
        0x7F, 0x3F, 0x1F, 0x0F, 0x07, 0x03, 0x01, 0x00,
        0x11, 0x22, 0x44, 0x88, 0x11, 0x22, 0x44, 0x88,
        0x88, 0x44, 0x22, 0x11, 0x88, 0x44, 0x22, 0x11,
        0x7E, 0x81, 0xA5, 0x81, 0xBD, 0x99, 0x81, 0x7E,
        0x00, 0x7E, 0x5A, 0x7E, 0x42, 0x66, 0x7E, 0x00,
    ]))

    asm.label("chr_b_patterns")
    asm.bytes(bytes([
        0xFF, 0x81, 0xBD, 0xA5, 0xA5, 0xBD, 0x81, 0xFF,
        0x00, 0x7E, 0x42, 0x5A, 0x5A, 0x42, 0x7E, 0x00,
        0x18, 0x3C, 0x7E, 0xDB, 0x18, 0x18, 0x18, 0x18,
        0x00, 0x18, 0x24, 0x66, 0x7E, 0x18, 0x18, 0x00,
        0x81, 0x42, 0x24, 0x18, 0x18, 0x24, 0x42, 0x81,
        0x00, 0x3C, 0x7E, 0xFF, 0xFF, 0x7E, 0x3C, 0x00,
        0xFE, 0x82, 0xBA, 0xAA, 0xBA, 0x82, 0xFE, 0x00,
        0x00, 0x7C, 0x44, 0x54, 0x44, 0x7C, 0x00, 0x00,
        0x55, 0xAA, 0x55, 0xAA, 0x55, 0xAA, 0x55, 0xAA,
        0xFF, 0x00, 0xFF, 0x00, 0xFF, 0x00, 0xFF, 0x00,
        0x7F, 0x3F, 0x1F, 0x0F, 0x07, 0x03, 0x01, 0x00,
        0x80, 0xC0, 0xE0, 0xF0, 0xF8, 0xFC, 0xFE, 0xFF,
        0x88, 0x44, 0x22, 0x11, 0x88, 0x44, 0x22, 0x11,
        0x11, 0x22, 0x44, 0x88, 0x11, 0x22, 0x44, 0x88,
        0x00, 0x7E, 0x5A, 0x7E, 0x42, 0x66, 0x7E, 0x00,
        0x7E, 0x81, 0xA5, 0x81, 0xBD, 0x99, 0x81, 0x7E,
    ]))

    game = asm.resolve()
    if len(game) < 4096:
        game += bytes([0x00]) * (4096 - len(game))
    return game


@dataclass
class FileEntry:
    name: str
    ext: str
    data: bytes
    first_cluster: int = 0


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
    raw_name = name.upper().encode("ascii")
    raw_ext = ext.upper().encode("ascii")
    if len(raw_name) > 8 or len(raw_ext) > 3:
        raise ValueError(f"8.3 name too long: {name}.{ext}")
    return raw_name.ljust(8, b" ") + raw_ext.ljust(3, b" ")


def write_root_entry(root: bytearray, index: int, entry: FileEntry) -> None:
    off = index * 32
    root[off : off + 11] = root_name(entry.name, entry.ext)
    root[off + 11] = 0x20
    root[off + 26 : off + 28] = struct.pack("<H", entry.first_cluster)
    root[off + 28 : off + 32] = struct.pack("<I", len(entry.data))


def build_image(game: bytes | None = None, volume_label: bytes = b"SB2K DIAG  ") -> bytes:
    if game is None:
        game = build_game_exe()
    if len(volume_label) != 11:
        raise ValueError("volume_label must be exactly 11 bytes")

    image = bytearray([0xF6] * IMAGE_SIZE)
    boot = bytearray(512)
    boot[0:3] = b"\xEB\x3E\x90"
    boot[3:11] = b"SB2KDIAG"
    boot[11:13] = struct.pack("<H", SECTOR_SIZE)
    boot[13] = 1
    boot[14:16] = struct.pack("<H", 1)
    boot[16] = 2
    boot[17:19] = struct.pack("<H", ROOT_ENTRIES)
    boot[19:21] = struct.pack("<H", TOTAL_SECTORS)
    boot[21] = MEDIA_DESCRIPTOR
    boot[22:24] = struct.pack("<H", FAT_SECTORS)
    boot[24:26] = struct.pack("<H", 18)
    boot[26:28] = struct.pack("<H", 2)
    boot[36] = 0
    boot[38] = 0x29
    boot[39:43] = struct.pack("<I", 0x20260528)
    boot[43:54] = volume_label
    boot[54:62] = b"FAT12   "
    boot[510:512] = b"\x55\xAA"
    image[0:512] = boot

    files = [
        FileEntry("GAME", "EXE", game),
        FileEntry("AUTOEXEC", "BAT", b"game\r\n"),
    ]

    next_cluster = 2
    fat = bytearray(FAT_SECTORS * SECTOR_SIZE)
    fat[0:3] = bytes([MEDIA_DESCRIPTOR, 0xFF, 0xFF])
    for entry in files:
        clusters_needed = (len(entry.data) + SECTOR_SIZE - 1) // SECTOR_SIZE
        entry.first_cluster = next_cluster
        for i in range(clusters_needed):
            cluster = next_cluster + i
            value = 0xFFF if i == clusters_needed - 1 else cluster + 1
            set_fat12(fat, cluster, value)
        start = DATA_OFFSET + (entry.first_cluster - 2) * SECTOR_SIZE
        image[start : start + len(entry.data)] = entry.data
        next_cluster += clusters_needed

    fat1 = SECTOR_SIZE
    fat2 = SECTOR_SIZE + FAT_SECTORS * SECTOR_SIZE
    image[fat1 : fat1 + len(fat)] = fat
    image[fat2 : fat2 + len(fat)] = fat

    root = bytearray(ROOT_SECTORS * SECTOR_SIZE)
    root[0:11] = volume_label
    root[11] = 0x08
    for index, entry in enumerate(files, start=1):
        write_root_entry(root, index, entry)
    root_offset = (1 + FAT_SECTORS * 2) * SECTOR_SIZE
    image[root_offset : root_offset + len(root)] = root

    return bytes(image)


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Generate SB2K_DIAG.ima")
    parser.add_argument("-o", "--out", type=pathlib.Path, required=True, help="output .ima path")
    parser.add_argument(
        "--variant",
        choices=("basic", "nmi-irq", "prg-bank", "chr-irq", "vbank-chr"),
        default="basic",
        help="diagnostic program variant",
    )
    return parser.parse_args()


def main() -> int:
    args = parse_args()
    if args.variant == "basic":
        image = build_image(build_game_exe(), b"SB2K DIAG  ")
    elif args.variant == "nmi-irq":
        image = build_image(build_nmi_irq_game_exe(), b"NMI IRQ    ")
    elif args.variant == "prg-bank":
        image = build_image(build_prg_bank_game_exe(), b"PRG BANK   ")
    elif args.variant == "chr-irq":
        image = build_image(build_chr_irq_game_exe(), b"CHR IRQ    ")
    else:
        image = build_image(build_vbank_chr_game_exe(), b"VBANK CHR  ")
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_bytes(image)
    print(f"wrote {args.out}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
