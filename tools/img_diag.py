#!/usr/bin/env python3
"""
BBK/SB2K disk image diagnostic helper.

This tool is intentionally read-only for input images. It parses common FAT12
floppy images, scans embedded files for NES/SB2K mapper clues, and writes a
Chinese Markdown report that can be compared with emulator debug logs.
"""

from __future__ import annotations

import argparse
import collections
import dataclasses
import hashlib
import math
import pathlib
import sys
from typing import Iterable


KNOWN_FLOPPY_SIZES = {
    360 * 1024: "360KB 5.25-inch floppy",
    720 * 1024: "720KB 3.5-inch floppy",
    1200 * 1024: "1.2MB 5.25-inch floppy",
    1440 * 1024: "1.44MB 3.5-inch floppy",
    2880 * 1024: "2.88MB 3.5-inch floppy",
}

STORE_OPS = {
    0x8D: "STA",
    0x8E: "STX",
    0x8C: "STY",
}

LOAD_IMM_FOR_STORE = {
    0x8D: 0xA9,
    0x8E: 0xA2,
    0x8C: 0xA0,
}

INTERESTING_ADDRS = {
    0x2000: "PPU_CTRL",
    0x2001: "PPU_MASK",
    0x2005: "PPU_SCROLL",
    0x2006: "PPU_ADDR",
    0x2007: "PPU_DATA",
    0x4300: "SB2K_MODE",
    0x4301: "SB2K_RAM_BOOT",
    0x5006: "SB2K_EBANK",
    0x8000: "C3_SELECT",
    0x8001: "C3_DATA",
    0xA000: "C3_MIRROR",
    0xC000: "C3_IRQ_LATCH",
    0xC001: "C3_IRQ_RELOAD",
    0xE000: "C3_IRQ_DISABLE",
    0xE001: "C3_IRQ_ENABLE",
}


def u16le(data: bytes, offset: int) -> int:
    if offset + 2 > len(data):
        return 0
    return data[offset] | (data[offset + 1] << 8)


def u32le(data: bytes, offset: int) -> int:
    if offset + 4 > len(data):
        return 0
    return (
        data[offset]
        | (data[offset + 1] << 8)
        | (data[offset + 2] << 16)
        | (data[offset + 3] << 24)
    )


def sha1_short(data: bytes) -> str:
    return hashlib.sha1(data).hexdigest()[:12]


def entropy(data: bytes) -> float:
    if not data:
        return 0.0
    counts = collections.Counter(data)
    total = len(data)
    return -sum((count / total) * math.log2(count / total) for count in counts.values())


def find_all(data: bytes, needle: bytes) -> list[int]:
    offsets: list[int] = []
    start = 0
    while True:
        pos = data.find(needle, start)
        if pos < 0:
            return offsets
        offsets.append(pos)
        start = pos + 1


def decode_dos_name(raw_name: bytes, raw_ext: bytes) -> str:
    name = raw_name.decode("cp437", errors="replace").rstrip()
    ext = raw_ext.decode("cp437", errors="replace").rstrip()
    return f"{name}.{ext}" if ext else name


def format_size(size: int) -> str:
    if size >= 1024 * 1024:
        return f"{size / 1024 / 1024:.2f} MB"
    if size >= 1024:
        return f"{size / 1024:.1f} KB"
    return f"{size} B"


@dataclasses.dataclass
class FatInfo:
    bytes_per_sector: int
    sectors_per_cluster: int
    reserved_sectors: int
    fat_count: int
    root_entries: int
    total_sectors: int
    media: int
    sectors_per_fat: int
    sectors_per_track: int
    heads: int
    hidden_sectors: int
    volume_label: str
    fs_type: str
    root_offset: int
    root_size: int
    data_offset: int
    cluster_size: int

    @property
    def data_sectors(self) -> int:
        used = self.reserved_sectors + self.fat_count * self.sectors_per_fat
        used += self.root_size // self.bytes_per_sector
        return max(0, self.total_sectors - used)

    @property
    def cluster_count(self) -> int:
        if self.sectors_per_cluster == 0:
            return 0
        return self.data_sectors // self.sectors_per_cluster


@dataclasses.dataclass
class FatEntry:
    name: str
    attr: int
    first_cluster: int
    size: int
    offset: int
    sha1: str
    entropy: float
    clusters: list[int]
    data: bytes = dataclasses.field(repr=False)

    @property
    def is_volume(self) -> bool:
        return bool(self.attr & 0x08)

    @property
    def is_dir(self) -> bool:
        return bool(self.attr & 0x10)


@dataclasses.dataclass
class NesHit:
    offset: int
    prg_banks: int
    chr_banks: int
    mapper: int
    mirroring: str
    trainer: bool
    expected_size: int
    complete: bool


@dataclasses.dataclass
class FileScan:
    name: str
    size: int
    sha1: str
    entropy: float
    nes_hits: list[NesHit]
    store_counts: dict[int, int]
    immediate_values: dict[int, list[int]]
    vector_candidates: list[tuple[int, int, int, int]]
    ram_boot_store_count: int
    high_chr_values: list[int]


@dataclasses.dataclass
class ImageAnalysis:
    path: pathlib.Path
    data: bytes
    sha1: str
    fat: FatInfo | None
    entries: list[FatEntry]
    raw_nes_hits: list[NesHit]
    raw_scan: FileScan
    data_runs: list[FatEntry]
    data_run_scans: list[FileScan]
    file_scans: list[FileScan]
    warnings: list[str]


def parse_fat_info(data: bytes) -> FatInfo | None:
    if len(data) < 512:
        return None
    bps = u16le(data, 11)
    spc = data[13]
    reserved = u16le(data, 14)
    fat_count = data[16]
    root_entries = u16le(data, 17)
    total16 = u16le(data, 19)
    media = data[21]
    spf = u16le(data, 22)
    spt = u16le(data, 24)
    heads = u16le(data, 26)
    hidden = u32le(data, 28)
    total32 = u32le(data, 32)
    total = total16 or total32
    if bps not in (512, 1024, 2048, 4096):
        return None
    if not spc or not reserved or not fat_count or not root_entries or not total or not spf:
        return None
    if total * bps > len(data) + bps:
        return None
    root_size = ((root_entries * 32 + bps - 1) // bps) * bps
    root_offset = (reserved + fat_count * spf) * bps
    data_offset = root_offset + root_size
    if root_offset >= len(data) or data_offset > len(data) + bps:
        return None
    label = data[43:54].decode("cp437", errors="replace").strip()
    fs_type = data[54:62].decode("ascii", errors="replace").strip()
    return FatInfo(
        bytes_per_sector=bps,
        sectors_per_cluster=spc,
        reserved_sectors=reserved,
        fat_count=fat_count,
        root_entries=root_entries,
        total_sectors=total,
        media=media,
        sectors_per_fat=spf,
        sectors_per_track=spt,
        heads=heads,
        hidden_sectors=hidden,
        volume_label=label,
        fs_type=fs_type,
        root_offset=root_offset,
        root_size=root_size,
        data_offset=data_offset,
        cluster_size=bps * spc,
    )


def fat12_value(fat: bytes, cluster: int) -> int:
    pos = cluster + cluster // 2
    if pos + 1 >= len(fat):
        return 0xFFF
    value = fat[pos] | (fat[pos + 1] << 8)
    if cluster & 1:
        return value >> 4
    return value & 0x0FFF


def cluster_chain(data: bytes, fat_info: FatInfo, first_cluster: int) -> list[int]:
    if first_cluster < 2:
        return []
    fat_offset = fat_info.reserved_sectors * fat_info.bytes_per_sector
    fat_size = fat_info.sectors_per_fat * fat_info.bytes_per_sector
    fat = data[fat_offset : fat_offset + fat_size]
    cluster = first_cluster
    clusters: list[int] = []
    seen: set[int] = set()
    max_cluster = fat_info.cluster_count + 1
    while 2 <= cluster <= max_cluster and cluster not in seen:
        seen.add(cluster)
        clusters.append(cluster)
        nxt = fat12_value(fat, cluster)
        if nxt >= 0xFF8:
            break
        if nxt in (0x000, 0xFF7):
            break
        cluster = nxt
    return clusters


def read_clusters(data: bytes, fat_info: FatInfo, clusters: list[int], size: int | None = None) -> bytes:
    chunks: list[bytes] = []
    for cluster in clusters:
        offset = fat_info.data_offset + (cluster - 2) * fat_info.cluster_size
        if offset >= len(data):
            break
        chunks.append(data[offset : offset + fat_info.cluster_size])
    blob = b"".join(chunks)
    return blob if size is None else blob[:size]


def read_cluster_chain(data: bytes, fat_info: FatInfo, first_cluster: int, size: int) -> tuple[bytes, list[int]]:
    if first_cluster < 2 or size == 0:
        return b"", []
    clusters = cluster_chain(data, fat_info, first_cluster)
    return read_clusters(data, fat_info, clusters, size), clusters


def parse_directory_entries(
    data: bytes,
    fat_info: FatInfo,
    directory: bytes,
    base_name: str,
    base_offset: int,
    visited_dirs: set[int],
) -> list[FatEntry]:
    entries: list[FatEntry] = []
    for index in range(0, len(directory), 32):
        raw = directory[index : index + 32]
        if len(raw) < 32:
            break
        first = raw[0]
        if first == 0x00:
            break
        if first == 0xE5 or raw[11] == 0x0F:
            continue
        attr = raw[11]
        name = decode_dos_name(raw[:8], raw[8:11])
        if name in (".", ".."):
            continue
        full_name = f"{base_name}/{name}" if base_name else name
        first_cluster = u16le(raw, 26)
        size = u32le(raw, 28)
        file_data = b""
        clusters: list[int] = []
        if not (attr & 0x08) and not (attr & 0x10):
            file_data, clusters = read_cluster_chain(data, fat_info, first_cluster, size)
        elif attr & 0x10:
            clusters = cluster_chain(data, fat_info, first_cluster)
        entries.append(
            FatEntry(
                name=full_name,
                attr=attr,
                first_cluster=first_cluster,
                size=size,
                offset=base_offset + index,
                sha1=sha1_short(file_data),
                entropy=entropy(file_data),
                clusters=clusters,
                data=file_data,
            )
        )
        if (attr & 0x10) and clusters:
            marker = clusters[0]
            if marker not in visited_dirs:
                visited_dirs.add(marker)
                dir_blob = read_clusters(data, fat_info, clusters)
                dir_offset = fat_info.data_offset + (clusters[0] - 2) * fat_info.cluster_size
                entries.extend(
                    parse_directory_entries(
                        data,
                        fat_info,
                        dir_blob,
                        full_name,
                        dir_offset,
                        visited_dirs,
                    )
                )
    return entries


def parse_root_entries(data: bytes, fat_info: FatInfo) -> list[FatEntry]:
    root = data[fat_info.root_offset : fat_info.root_offset + fat_info.root_size]
    return parse_directory_entries(data, fat_info, root, "", fat_info.root_offset, set())


def cluster_is_blank(blob: bytes) -> bool:
    return all(byte == 0x00 for byte in blob) or all(byte == 0xF6 for byte in blob)


def find_unallocated_data_runs(data: bytes, fat_info: FatInfo, entries: list[FatEntry]) -> list[FatEntry]:
    used = {cluster for entry in entries for cluster in entry.clusters}
    runs: list[FatEntry] = []
    current: list[int] = []

    def finish_run() -> None:
        nonlocal current
        if not current:
            return
        blob = read_clusters(data, fat_info, current)
        meaningful = len(blob) >= 1024 and not cluster_is_blank(blob)
        if meaningful:
            runs.append(
                FatEntry(
                    name=f"UNALLOC_{current[0]:04d}_{current[-1]:04d}",
                    attr=0,
                    first_cluster=current[0],
                    size=len(blob),
                    offset=fat_info.data_offset + (current[0] - 2) * fat_info.cluster_size,
                    sha1=sha1_short(blob),
                    entropy=entropy(blob),
                    clusters=list(current),
                    data=blob,
                )
            )
        current = []

    for cluster in range(2, fat_info.cluster_count + 2):
        if cluster in used:
            finish_run()
            continue
        blob = read_clusters(data, fat_info, [cluster])
        if blob and not cluster_is_blank(blob):
            current.append(cluster)
        else:
            finish_run()
    finish_run()
    return runs


def parse_nes_hits(data: bytes) -> list[NesHit]:
    hits: list[NesHit] = []
    for offset in find_all(data, b"NES\x1A"):
        if offset + 16 > len(data):
            continue
        header = data[offset : offset + 16]
        prg_banks = header[4]
        chr_banks = header[5]
        flags6 = header[6]
        flags7 = header[7]
        mapper = (flags6 >> 4) | (flags7 & 0xF0)
        mirroring = "vertical" if (flags6 & 1) else "horizontal"
        trainer = bool(flags6 & 0x04)
        expected = 16 + (512 if trainer else 0) + prg_banks * 0x4000 + chr_banks * 0x2000
        complete = offset + expected <= len(data)
        hits.append(
            NesHit(
                offset=offset,
                prg_banks=prg_banks,
                chr_banks=chr_banks,
                mapper=mapper,
                mirroring=mirroring,
                trainer=trainer,
                expected_size=expected,
                complete=complete,
            )
        )
    return hits


def scan_store_patterns(data: bytes) -> tuple[dict[int, int], dict[int, list[int]]]:
    counts = {addr: 0 for addr in INTERESTING_ADDRS}
    immediates: dict[int, list[int]] = {addr: [] for addr in INTERESTING_ADDRS}
    for i in range(len(data) - 2):
        op = data[i]
        if op not in STORE_OPS:
            continue
        addr = data[i + 1] | (data[i + 2] << 8)
        if addr not in INTERESTING_ADDRS:
            continue
        counts[addr] += 1
        load_op = LOAD_IMM_FOR_STORE[op]
        lookback_start = max(0, i - 8)
        for j in range(i - 2, lookback_start - 1, -1):
            if data[j] == load_op and j + 1 < i:
                immediates[addr].append(data[j + 1])
                break
    counts = {addr: count for addr, count in counts.items() if count}
    immediates = {
        addr: values[:32]
        for addr, values in immediates.items()
        if values
    }
    return counts, immediates


def vector_candidates(data: bytes) -> list[tuple[int, int, int, int]]:
    candidates: list[tuple[int, int, int, int]] = []
    checked: set[int] = set()
    for size in (0x4000, 0x8000, 0x10000):
        if len(data) < size:
            continue
        for end in range(size, len(data) + 1, size):
            start = end - size
            if start in checked:
                continue
            checked.add(start)
            tail = data[end - 6 : end]
            if len(tail) < 6:
                continue
            nmi = u16le(tail, 0)
            reset = u16le(tail, 2)
            irq = u16le(tail, 4)
            high = (nmi >> 8, reset >> 8, irq >> 8)
            if sum(0x80 <= b <= 0xFF for b in high) >= 2:
                candidates.append((start, nmi, reset, irq))
    return candidates[:24]


def high_chr_values(immediates: dict[int, list[int]]) -> list[int]:
    values = []
    for value in immediates.get(0x8001, []):
        if value >= 0x80:
            values.append(value)
    return sorted(set(values))


def scan_file(name: str, data: bytes) -> FileScan:
    stores, immediates = scan_store_patterns(data)
    ram_boot_count = stores.get(0x4301, 0)
    return FileScan(
        name=name,
        size=len(data),
        sha1=sha1_short(data),
        entropy=entropy(data),
        nes_hits=parse_nes_hits(data),
        store_counts=stores,
        immediate_values=immediates,
        vector_candidates=vector_candidates(data),
        ram_boot_store_count=ram_boot_count,
        high_chr_values=high_chr_values(immediates),
    )


def analyze_image(path: pathlib.Path) -> ImageAnalysis:
    data = path.read_bytes()
    warnings: list[str] = []
    fat = parse_fat_info(data)
    entries: list[FatEntry] = []
    scans: list[FileScan] = []
    data_runs: list[FatEntry] = []
    data_run_scans: list[FileScan] = []
    if fat:
        entries = parse_root_entries(data, fat)
        data_runs = find_unallocated_data_runs(data, fat, entries)
        for entry in entries:
            if entry.data:
                scans.append(scan_file(entry.name, entry.data))
        for run in data_runs:
            data_run_scans.append(scan_file(run.name, run.data))
    else:
        warnings.append("未识别为可解析 FAT12 软盘。")
        scans.append(scan_file(path.name, data))
    raw_nes_hits = parse_nes_hits(data)
    raw_scan = scan_file("$RAW_IMAGE", data)
    if len(data) in KNOWN_FLOPPY_SIZES and not fat:
        warnings.append("大小像软盘镜像，但 BPB/FAT 参数无法解析。")
    return ImageAnalysis(
        path=path,
        data=data,
        sha1=sha1_short(data),
        fat=fat,
        entries=entries,
        raw_nes_hits=raw_nes_hits,
        raw_scan=raw_scan,
        data_runs=data_runs,
        data_run_scans=data_run_scans,
        file_scans=scans,
        warnings=warnings,
    )


def safe_md(text: str) -> str:
    return text.replace("|", "\\|")


def render_nes_hits(hits: list[NesHit]) -> str:
    if not hits:
        return "无"
    parts = []
    for hit in hits[:8]:
        status = "完整" if hit.complete else "不完整"
        parts.append(
            f"`0x{hit.offset:X}` mapper={hit.mapper} PRG={hit.prg_banks} "
            f"CHR={hit.chr_banks} {hit.mirroring} {status}"
        )
    if len(hits) > 8:
        parts.append(f"...另有 {len(hits) - 8} 个")
    return "; ".join(parts)


def render_store_counts(scan: FileScan) -> str:
    if not scan.store_counts:
        return "无"
    parts = []
    for addr in sorted(scan.store_counts):
        label = INTERESTING_ADDRS[addr]
        values = scan.immediate_values.get(addr, [])
        suffix = ""
        if values:
            shown = ",".join(f"{value:02X}" for value in values[:8])
            suffix = f" imm=[{shown}]"
        parts.append(f"`{label}`({addr:04X})={scan.store_counts[addr]}{suffix}")
    return "; ".join(parts)


def render_vectors(scan: FileScan) -> str:
    if not scan.vector_candidates:
        return "无明显候选"
    parts = []
    for start, nmi, reset, irq in scan.vector_candidates[:8]:
        parts.append(f"`0x{start:X}` NMI={nmi:04X} RESET={reset:04X} IRQ={irq:04X}")
    if len(scan.vector_candidates) > 8:
        parts.append(f"...另有 {len(scan.vector_candidates) - 8} 个")
    return "; ".join(parts)


def scan_is_interesting(scan: FileScan) -> bool:
    return bool(
        scan.nes_hits
        or scan.store_counts
        or scan.vector_candidates
        or scan.size >= 4096
    )


def render_scan_detail(scan: FileScan) -> list[str]:
    lines = [
        f"#### `{scan.name}`",
        "",
        f"- 大小/熵/SHA1：{scan.size} bytes / {scan.entropy:.2f} / `{scan.sha1}`",
        f"- iNES 头：{render_nes_hits(scan.nes_hits)}",
        f"- 6502 写寄存器线索：{render_store_counts(scan)}",
        f"- 向量候选：{render_vectors(scan)}",
    ]
    if scan.high_chr_values:
        values = ", ".join(f"`{value:02X}`" for value in scan.high_chr_values)
        lines.append(f"- C3 高位 CHR 值：{values}")
    if scan.ram_boot_store_count:
        lines.append("- 发现写 `$4301` 线索：疑似会触发 SB2K BIOS 到 NES 阶段切换。")
    lines.append("")
    return lines


def combined_scans(analysis: ImageAnalysis) -> list[FileScan]:
    return analysis.file_scans + analysis.data_run_scans


def image_type_label(analysis: ImageAnalysis) -> str:
    if analysis.fat:
        if len(analysis.data) in KNOWN_FLOPPY_SIZES:
            return f"FAT12 软盘镜像，{KNOWN_FLOPPY_SIZES[len(analysis.data)]}"
        return "FAT12 磁盘镜像"
    if analysis.data.startswith(b"NES\x1A"):
        return "裸 iNES/NES ROM"
    return "未知/裸二进制"


def render_image_section(analysis: ImageAnalysis) -> list[str]:
    lines: list[str] = []
    lines.append(f"## {analysis.path.name}")
    lines.append("")
    lines.append(f"- 路径：`{analysis.path}`")
    lines.append(f"- 类型：{image_type_label(analysis)}")
    lines.append(f"- 大小：{format_size(len(analysis.data))} ({len(analysis.data)} bytes)")
    lines.append(f"- SHA1：`{analysis.sha1}`")
    lines.append(f"- 原始镜像 iNES 头：{render_nes_hits(analysis.raw_nes_hits)}")
    if analysis.warnings:
        lines.append(f"- 警告：{'；'.join(analysis.warnings)}")
    if analysis.fat:
        fat = analysis.fat
        lines.extend(
            [
                "",
                "### FAT12/BPB",
                "",
                f"- 卷标：`{fat.volume_label or '(空)'}`，文件系统：`{fat.fs_type or '(未知)'}`",
                f"- 几何：{fat.bytes_per_sector} B/sector, {fat.sectors_per_cluster} sector/cluster, "
                f"{fat.total_sectors} sectors, {fat.heads} heads, {fat.sectors_per_track} sectors/track",
                f"- FAT：{fat.fat_count} 份，每份 {fat.sectors_per_fat} sectors；root entries={fat.root_entries}",
                f"- 数据区：offset=`0x{fat.data_offset:X}`，cluster_size={fat.cluster_size}，cluster_count={fat.cluster_count}",
            ]
        )
    if analysis.entries:
        lines.extend(["", "### 根目录文件", ""])
        lines.append("| 文件 | 属性 | 起始簇 | 大小 | 熵 | SHA1 |")
        lines.append("|---|---:|---:|---:|---:|---|")
        for entry in analysis.entries[:80]:
            attrs = []
            if entry.is_volume:
                attrs.append("VOL")
            if entry.is_dir:
                attrs.append("DIR")
            if entry.attr & 0x01:
                attrs.append("RO")
            if entry.attr & 0x02:
                attrs.append("HID")
            if entry.attr & 0x04:
                attrs.append("SYS")
            attr = ",".join(attrs) or f"0x{entry.attr:02X}"
            lines.append(
                f"| `{safe_md(entry.name)}` | {attr} | {entry.first_cluster} | "
                f"{entry.size} | {entry.entropy:.2f} | `{entry.sha1}` |"
            )
        if len(analysis.entries) > 80:
            lines.append(f"| ... | | | 另有 {len(analysis.entries) - 80} 个 | | |")
    if analysis.data_runs:
        lines.extend(["", "### FAT 未分配但非空的数据区", ""])
        lines.append("| 名称 | cluster范围 | offset | 大小 | 熵 | SHA1 | 静态线索 |")
        lines.append("|---|---:|---:|---:|---:|---|---|")
        scans_by_name = {scan.name: scan for scan in analysis.data_run_scans}
        for run in analysis.data_runs[:32]:
            scan = scans_by_name.get(run.name)
            clues = []
            if scan:
                if scan.nes_hits:
                    clues.append(f"iNES={len(scan.nes_hits)}")
                if scan.store_counts.get(0x4301):
                    clues.append(f"$4301={scan.store_counts[0x4301]}")
                if scan.store_counts.get(0x8001):
                    clues.append(f"C3_DATA={scan.store_counts[0x8001]}")
                if scan.high_chr_values:
                    values = ",".join(f"{value:02X}" for value in scan.high_chr_values[:8])
                    clues.append(f"高位CHR={values}")
                if scan.vector_candidates:
                    clues.append(f"向量={len(scan.vector_candidates)}")
            clue_text = "; ".join(clues) or "无明显线索"
            cluster_range = f"{run.clusters[0]}-{run.clusters[-1]}" if run.clusters else "-"
            lines.append(
                f"| `{safe_md(run.name)}` | {cluster_range} | `0x{run.offset:X}` | "
                f"{run.size} | {run.entropy:.2f} | `{run.sha1}` | {clue_text} |"
            )
        if len(analysis.data_runs) > 32:
            lines.append(f"| ... | | | 另有 {len(analysis.data_runs) - 32} 段 | | | |")
    if analysis.raw_scan.store_counts or analysis.raw_scan.vector_candidates:
        lines.extend(["", "### 全镜像粗扫", ""])
        lines.append(f"- 6502 写寄存器线索：{render_store_counts(analysis.raw_scan)}")
        lines.append(f"- 向量候选：{render_vectors(analysis.raw_scan)}")
    if analysis.file_scans:
        lines.extend(["", "### 文件扫描线索", ""])
        interesting = [scan for scan in analysis.file_scans if scan_is_interesting(scan)]
        if not interesting:
            lines.append("未发现明显 NES/SB2K 静态线索。")
        for scan in interesting[:24]:
            lines.extend(render_scan_detail(scan))
    if analysis.data_run_scans:
        lines.extend(["", "### 隐藏数据区扫描线索", ""])
        interesting_runs = [scan for scan in analysis.data_run_scans if scan_is_interesting(scan)]
        if not interesting_runs:
            lines.append("未发现明显 NES/SB2K 静态线索。")
        for scan in interesting_runs[:24]:
            lines.extend(render_scan_detail(scan))
    return lines


def render_compare_section(analyses: list[ImageAnalysis]) -> list[str]:
    if len(analyses) < 2:
        return []
    lines = ["## 对比摘要", ""]
    lines.append("| 镜像 | 类型 | 卷标 | 根目录文件数 | 隐藏数据区 | iNES命中 | `$4301`写入 | `C3_DATA`写入 | 高位CHR立即数 |")
    lines.append("|---|---|---|---:|---:|---:|---:|---:|---|")
    for analysis in analyses:
        fat_label = analysis.fat.volume_label if analysis.fat else ""
        scans = combined_scans(analysis)
        ram_boot = sum(scan.store_counts.get(0x4301, 0) for scan in scans)
        c3_data = sum(scan.store_counts.get(0x8001, 0) for scan in scans)
        high_values = sorted({v for scan in scans for v in scan.high_chr_values})
        hidden_size = sum(run.size for run in analysis.data_runs)
        hidden_text = f"{len(analysis.data_runs)}段/{format_size(hidden_size)}" if analysis.data_runs else "无"
        high_text = ", ".join(f"`{v:02X}`" for v in high_values[:16]) or "无"
        lines.append(
            f"| `{safe_md(analysis.path.name)}` | {image_type_label(analysis)} | "
            f"`{safe_md(fat_label or '(空)')}` | {len(analysis.entries)} | "
            f"{hidden_text} | {len(analysis.raw_nes_hits)} | {ram_boot} | {c3_data} | {high_text} |"
        )
    lines.extend(["", "### 文件名/哈希差异", ""])
    by_name: dict[str, list[str]] = collections.defaultdict(list)
    for analysis in analyses:
        for entry in analysis.entries:
            if entry.data:
                by_name[entry.name].append(f"{analysis.path.name}:{entry.sha1}:{entry.size}")
    shared = {name: values for name, values in by_name.items() if len(values) > 1}
    unique = {name: values for name, values in by_name.items() if len(values) == 1}
    if shared:
        lines.append("- 多镜像共享文件：")
        for name, values in sorted(shared.items())[:24]:
            signatures = sorted(set(v.split(":", 1)[1] for v in values))
            status = "内容一致" if len(signatures) == 1 else "内容不同"
            lines.append(f"  - `{name}`：{status}；{'; '.join(values)}")
    if unique:
        lines.append("- 单镜像独有文件：")
        for name, values in sorted(unique.items())[:40]:
            lines.append(f"  - `{name}`：{values[0]}")
    lines.extend(["", "### 初步判断", ""])
    lines.append("- 这个工具只能做静态诊断；涉及 CPU/PPU/mapper 时序的问题，仍需要结合 App debug log。")
    lines.append("- 如果故障镜像出现大量 `C3_DATA` 写入和高位 CHR 值，而正常镜像没有，优先怀疑 NES 阶段的 C3/CHR/PPU 映射。")
    lines.append("- 如果镜像能写 `$4301`，说明它很可能不是裸 NES，而是先由 SB2K BIOS 加载，再切入 NES 兼容阶段。")
    return lines


def render_report(analyses: list[ImageAnalysis]) -> str:
    lines = [
        "# BBK/SB2K 镜像诊断报告",
        "",
        "本报告由 `tools/img_diag.py` 生成，用于辅助判断 `.img/.ima/.nes` 镜像结构、FAT12 文件、NES 头和 SB2K/C3 mapper 静态线索。",
        "",
    ]
    lines.extend(render_compare_section(analyses))
    for analysis in analyses:
        lines.append("")
        lines.extend(render_image_section(analysis))
    lines.append("")
    return "\n".join(lines)


def parse_args(argv: Iterable[str]) -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Diagnose BBK/SB2K .img/.ima/.nes images and emit a Markdown report."
    )
    parser.add_argument("images", nargs="+", type=pathlib.Path, help="image paths")
    parser.add_argument("-o", "--out", type=pathlib.Path, help="write Markdown report to this path")
    return parser.parse_args(list(argv))


def main(argv: Iterable[str]) -> int:
    args = parse_args(argv)
    missing = [str(path) for path in args.images if not path.is_file()]
    if missing:
        for path in missing:
            print(f"missing image: {path}", file=sys.stderr)
        return 2
    analyses = [analyze_image(path) for path in args.images]
    report = render_report(analyses)
    if args.out:
        args.out.parent.mkdir(parents=True, exist_ok=True)
        args.out.write_text(report, encoding="utf-8")
        print(f"wrote {args.out}")
    else:
        print(report)
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
