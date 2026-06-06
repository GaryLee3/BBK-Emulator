#!/usr/bin/env python3
"""Generate a BBK disk that plays table-built LPC D6 phrases.

The TSP50Cxx manual describes SPEAK as a phrase table plus word address table.
This disk keeps the same idea in the generator: Python repacks word frames into
byte-aligned phrase streams, then the 6502 program selects phrase records and
feeds FF10/FF18.
"""

from __future__ import annotations

import argparse
import hashlib
import struct
from pathlib import Path

import lpc_d6_lab
from make_bbk_demo_img import Asm6502, build_standalone_image, emit_print_at, emit_text


DEFAULT_SOURCE = Path("app/src/main/assets/bbk-img-pack/步步高Demo演示系统.IMG")
DEFAULT_OUT = Path("app/src/main/assets/bbk-img-pack/LPC_D6攻关测试盘.IMG")
TARGET_PHRASE = "wo3 shi4 gai4 rui4 tong2 xue2 ni3 ye3 xi3 huan1 bu4 bu4 gao1 me5"


def hardware_bytes(logical: bytes) -> bytes:
    return bytes(lpc_d6_lab.bit_reverse(byte) for byte in logical)


def build_phrase_streams(synth_text: str) -> list[tuple[str, bytes]]:
    synth = lpc_d6_lab.synth_stream(synth_text)
    return [
        ("WO SHI GAI RUI TONG XUE", hardware_bytes(synth)),
    ]


def build_program(phrases: list[tuple[str, bytes]]) -> bytes:
    for name, payload in phrases:
        if len(payload) > 0xFFFF:
            raise RuntimeError(f"phrase too large: {name} {len(payload)} bytes")

    zp_ptr = 0x00
    zp_len_lo = 0x02
    zp_len_hi = 0x03
    asm = Asm6502(0x8000)
    asm.sei()
    asm.cld()
    asm.ldx_imm(0xFF)
    asm.txs()
    asm.jsr_label("clear_screen")
    emit_print_at(asm, 2, 3, "title")
    emit_print_at(asm, 5, 2, "line1")
    emit_print_at(asm, 7, 2, "line2")
    asm.ldx_imm(0)
    asm.jsr_label("play_phrase")
    asm.label("hold")
    asm.jmp_label("hold")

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
    asm.stx_zp(0x00)
    asm.sty_zp(0x01)
    asm.lda_imm(0)
    asm.sta_zp(0x02)
    asm.label("print_loop")
    asm.ldy_zp(0x02)
    asm.lda_ind_y(0x00)
    asm.beq("print_done")
    asm.jsr_label("putc")
    asm.inc_zp(0x02)
    asm.bne("print_loop")
    asm.inc_zp(0x01)
    asm.jmp_label("print_loop")
    asm.label("print_done")
    asm.rts()

    asm.label("reset_lpc")
    asm.lda_imm(0)
    asm.sta_abs(0xFF10)
    asm.lda_imm(1)
    asm.sta_abs(0xFF10)
    asm.rts()

    asm.label("play_phrase")
    asm.lda_abs_x_label("phrase_lo")
    asm.sta_zp(zp_ptr)
    asm.lda_abs_x_label("phrase_hi")
    asm.sta_zp(zp_ptr + 1)
    asm.lda_abs_x_label("phrase_len_lo")
    asm.sta_zp(zp_len_lo)
    asm.lda_abs_x_label("phrase_len_hi")
    asm.sta_zp(zp_len_hi)
    asm.jsr_label("reset_lpc")
    asm.jsr_label("send_stream")
    asm.rts()

    asm.label("send_stream")
    asm.label("send_next")
    asm.lda_zp(zp_len_lo)
    asm.byte(0x05, zp_len_hi)  # ORA zp_len_hi
    asm.beq("send_done")
    asm.ldy_imm(0)
    asm.lda_ind_y(zp_ptr)
    asm.sta_abs(0xFF18)
    asm.inc_zp(zp_ptr)
    asm.bne("ptr_advanced")
    asm.inc_zp(zp_ptr + 1)
    asm.label("ptr_advanced")
    asm.lda_zp(zp_len_lo)
    asm.bne("dec_len_lo")
    asm.dec_zp(zp_len_hi)
    asm.lda_imm(0xFF)
    asm.sta_zp(zp_len_lo)
    asm.jmp_label("send_next")
    asm.label("dec_len_lo")
    asm.dec_zp(zp_len_lo)
    asm.jmp_label("send_next")
    asm.label("send_done")
    asm.rts()

    asm.label("long_delay")
    asm.ldx_imm(120)
    asm.label("delay_x")
    asm.ldy_imm(255)
    asm.label("delay_y")
    asm.byte(0x88)  # DEY
    asm.bne("delay_y")
    asm.dex()
    asm.bne("delay_x")
    asm.rts()

    emit_text(asm, "title", "LPC D6 MANDARIN TEST")
    emit_text(asm, "line1", "WO SHI GAI RUI TONG XUE")
    emit_text(asm, "line2", "NI YE XI HUAN BBK MA?")

    data_labels: list[str] = []
    for index, (_name, payload) in enumerate(phrases):
        label = f"phrase_{index}_data"
        data_labels.append(label)
        asm.label(label)
        asm.bytes(payload)

    asm.label("phrase_lo")
    for label in data_labels:
        asm.byte(0)
        asm.lo_fixup(label)
    asm.label("phrase_hi")
    for label in data_labels:
        asm.byte(0)
        asm.hi_fixup(label)
    asm.label("phrase_len_lo")
    asm.bytes(bytes(len(payload) & 0xFF for _name, payload in phrases))
    asm.label("phrase_len_hi")
    asm.bytes(bytes((len(payload) >> 8) & 0xFF for _name, payload in phrases))

    program = asm.resolve()
    if len(program) > 0x3F00:
        raise RuntimeError(f"LPC test program too large: {len(program)} bytes")
    return struct.pack("<H", 0x8000) + program


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Generate BBK LPC D6 test image")
    parser.add_argument("--source", type=Path, default=DEFAULT_SOURCE)
    parser.add_argument("--out", type=Path, default=DEFAULT_OUT)
    parser.add_argument("--synth-text", default=TARGET_PHRASE)
    return parser.parse_args()


def main() -> int:
    args = parse_args()
    phrases = build_phrase_streams(args.synth_text)
    cmd = build_program(phrases)
    image = build_standalone_image(args.source.read_bytes(), cmd, load_chinese=False)
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_bytes(image)
    print(
        f"wrote {args.out} sha1={hashlib.sha1(image).hexdigest()} "
        f"cmd_size={len(cmd)} phrases="
        + ",".join(f"{name}:{len(payload)}" for name, payload in phrases)
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
