#!/usr/bin/env python3
"""Build the BBK 8-bit classroom disk image as fixed-palette GRA pages.

The PPT is used as source material. We crop its useful diagrams, redraw titles
and key text in a BBK-friendly 4-color pixel style, then replace P1.GRA..P17.GRA
inside an XDOS/SDOS GRA template.
"""

from __future__ import annotations

import argparse
import hashlib
import io
import math
import re
import struct
import zipfile
from dataclasses import dataclass
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont


DEFAULT_OUT = Path("app/src/main/assets/bbk-img-pack/8位机课堂-6502与红白机硬核原理解析.IMG")
DEFAULT_TEMPLATE = DEFAULT_OUT
DEFAULT_PPT = Path("/Users/liguangyu/Downloads/6502_Audio_Architecture.pptx")
DEFAULT_PREVIEW = Path("/private/tmp/bbk_teaching_gra_redraw_preview.png")
DEFAULT_VOICE_D6: Path | None = Path("tools/generated/bbk_teaching_intro.logical.d6")

SCREEN_W = 256
SCREEN_H = 240
GRA_COUNT = 17
GRA_SIZE = 32 + 64 + 32 * 30 * 16
GRA_TILE_OFFSET = 96

BLACK = (0, 0, 0)
GREEN = (92, 228, 48)
ORANGE = (234, 158, 34)
WHITE = (255, 254, 255)
DIM = (76, 116, 72)
PALETTE_RGB = [BLACK, GREEN, ORANGE, WHITE]

# NES palette codes already used by the emulator GRA decoder.
GRA_PALETTE = [0x0F, 0x2A, 0x27, 0x30] * 4


@dataclass(frozen=True)
class PageSpec:
    title: str
    media_index: int
    crop: tuple[float, float, float, float]
    bullets: tuple[str, str, str]
    diagram: str
    narration: str


PAGES: list[PageSpec] = [
    PageSpec("6502 AUDIO ARCH", 1, (0.08, 0.08, 0.92, 0.84),
             ("CPU写寄存器", "APU按时钟合成", "LPC负责真人语音"), "flow",
             "本课从6502出发，理解红白机APU和步步高真人语音。"),
    PageSpec("CPU / PPU / APU", 2, (0.44, 0.10, 0.92, 0.78),
             ("红白机不是播音频", "$4000-$4017控制声音", "寄存器就是乐谱"), "bus",
             "红白机声音不是播放文件，而是CPU不断改写APU寄存器。"),
    PageSpec("APU MIXER", 3, (0.18, 0.12, 0.92, 0.70),
             ("Pulse 1 / Pulse 2", "Triangle / Noise", "DMC进入混音器"), "mixer",
             "APU把方波、三角波、噪声和DMC混合成经典游戏音色。"),
    PageSpec("PULSE WAVE", 4, (0.05, 0.12, 0.58, 0.72),
             ("方波负责旋律", "Duty改变音色", "Sweep改变音高"), "pulse",
             "方波通道负责旋律，Duty和Sweep让简单波形有表情。"),
    PageSpec("TRIANGLE BASS", 5, (0.05, 0.10, 0.58, 0.74),
             ("三角波做低音", "阶梯波带来颗粒", "线性计数器控时长"), "triangle",
             "三角波常做低音，阶梯波形正是八位机颗粒感来源。"),
    PageSpec("NOISE LFSR", 6, (0.07, 0.12, 0.90, 0.56),
             ("移位寄存器制造随机", "鼓点/爆炸/海浪", "短模式更像金属声"), "lfsr",
             "噪声通道用移位寄存器制造随机感，鼓点和爆炸都靠它。"),
    PageSpec("REALTIME 60HZ", 7, (0.05, 0.10, 0.94, 0.46),
             ("帧序列器推进包络", "每帧更新音量音高", "实时合成不是文件"), "timeline",
             "六十赫兹的更新节奏，让音乐在游戏循环里实时生长。"),
    PageSpec("LPC VOICE", 8, (0.08, 0.12, 0.92, 0.70),
             ("能量 + 音高 + K参数", "数字滤波模拟声道", "D6让芯片开口"), "lpc",
             "LPC用能量、音高和滤波参数模拟人的发声系统。"),
    PageSpec("D6 FRAMES", 9, (0.08, 0.12, 0.92, 0.62),
             ("帧流越短越复古", "压缩带来芯片味", "坏声码不能硬塞"), "d6",
             "D6声码是帧流，压缩得越狠，越有老式真人语音味道。"),
    PageSpec("PITCH INTERP", 10, (0.08, 0.08, 0.72, 0.72),
             ("音高逐帧过渡", "插值减少断裂", "语音听感更顺"), "curve",
             "音高逐帧过渡，能减少断裂，让语音更像连续说话。"),
    PageSpec("ANDROID PORT", 11, (0.08, 0.10, 0.58, 0.78),
             ("Java界面", "Native 6502核心", "AudioTrack输出"), "android",
             "在安卓上，界面、原生核心和音频输出共同还原这台机器。"),
    PageSpec("MAPPER 171", 12, (0.42, 0.10, 0.92, 0.76),
             ("FDC / 键盘 / LPC", "桥接真实行为", "镜像要干净启动"), "mapper",
             "Mapper把磁盘、键盘、语音芯片这些外设行为桥接起来。"),
    PageSpec("48KHZ MIXING", 13, (0.08, 0.10, 0.92, 0.62),
             ("统一时钟混音", "APU + LPC同路输出", "减少漂移和卡顿"), "mix",
             "统一采样和混音时钟，才能减少声音卡顿和画面漂移。"),
    PageSpec("SYNTH MATRIX", 14, (0.08, 0.12, 0.92, 0.64),
             ("图像用GRA重绘", "文字提炼成大字", "声音只走可靠链路"), "matrix",
             "教学盘不是PPT截图，而是把重点重新设计成BBK画面。"),
    PageSpec("KEEP HACKING", 15, (0.08, 0.14, 0.92, 0.66),
             ("不是PPT缩略图", "是当年风格软件", "继续攻关D6旁白"), "finish",
             "理解这些原理，就能把八位机的声音和图像继续玩下去。"),
    PageSpec("BBK CLASSROOM", 3, (0.08, 0.08, 0.92, 0.68),
             ("图文并茂", "4:3满屏排版", "稳定优先"), "flow",
             "这是一套面向步步高屏幕重新编排的八位机课堂。"),
    PageSpec("NEXT: LPC VOICE", 8, (0.08, 0.12, 0.92, 0.70),
             ("下一步复用LPC Lab真编码", "拒绝外星声", "目标: 真人D6旁白"), "lpc",
             "下一步继续把LPC Lab的真人语音能力稳定接入教学盘。"),
]


def font(size: int) -> ImageFont.ImageFont:
    candidates = [
        "/System/Library/Fonts/PingFang.ttc",
        "/System/Library/Fonts/STHeiti Medium.ttc",
        "/System/Library/Fonts/Supplemental/Arial Unicode.ttf",
    ]
    for candidate in candidates:
        if Path(candidate).exists():
            return ImageFont.truetype(candidate, size)
    return ImageFont.load_default()


def extract_ppt_images(path: Path) -> list[Image.Image]:
    with zipfile.ZipFile(path) as archive:
        names = [
            n for n in archive.namelist()
            if n.startswith("ppt/media/image") and n.lower().endswith(".png")
        ]
        names.sort(key=lambda n: int(re.search(r"image(\d+)", n).group(1)))
        out = []
        for name in names:
            with archive.open(name) as handle:
                out.append(Image.open(io.BytesIO(handle.read())).convert("RGB"))
        return out


def posterize_to_bbk(image: Image.Image) -> Image.Image:
    rgb = image.convert("RGB")
    out = Image.new("P", rgb.size)
    px = []
    getter = getattr(rgb, "get_flattened_data", None)
    source_pixels = getter() if callable(getter) else rgb.getdata()
    for r, g, b in source_pixels:
        values = [
            (r - BLACK[0]) ** 2 + (g - BLACK[1]) ** 2 + (b - BLACK[2]) ** 2,
            (r - GREEN[0]) ** 2 + (g - GREEN[1]) ** 2 + (b - GREEN[2]) ** 2,
            (r - ORANGE[0]) ** 2 + (g - ORANGE[1]) ** 2 + (b - ORANGE[2]) ** 2,
            (r - WHITE[0]) ** 2 + (g - WHITE[1]) ** 2 + (b - WHITE[2]) ** 2,
        ]
        px.append(min(range(4), key=lambda i: values[i]))
    out.putdata(px)
    palette = []
    for color in PALETTE_RGB:
        palette.extend(color)
    out.putpalette(palette + [0, 0, 0] * 252)
    return out


def crop_media(image: Image.Image, crop: tuple[float, float, float, float],
               size: tuple[int, int]) -> Image.Image:
    w, h = image.size
    box = (
        int(crop[0] * w), int(crop[1] * h),
        int(crop[2] * w), int(crop[3] * h),
    )
    return image.crop(box).resize(size, Image.Resampling.LANCZOS)


def cover_media(image: Image.Image, crop: tuple[float, float, float, float],
                size: tuple[int, int]) -> Image.Image:
    """Crop PPT media, then cover a fixed BBK panel without changing layout."""
    w, h = image.size
    box = (
        int(crop[0] * w), int(crop[1] * h),
        int(crop[2] * w), int(crop[3] * h),
    )
    cropped = image.crop(box)
    target_w, target_h = size
    scale = max(target_w / cropped.width, target_h / cropped.height)
    resized = cropped.resize(
        (max(1, int(cropped.width * scale)), max(1, int(cropped.height * scale))),
        Image.Resampling.LANCZOS,
    )
    left = max(0, (resized.width - target_w) // 2)
    top = max(0, (resized.height - target_h) // 2)
    return resized.crop((left, top, left + target_w, top + target_h))


def draw_text(draw: ImageDraw.ImageDraw, xy: tuple[int, int], text: str,
              fill: tuple[int, int, int], size: int) -> None:
    draw.text(xy, text, font=font(size), fill=fill)


def draw_center(draw: ImageDraw.ImageDraw, box: tuple[int, int, int, int], text: str,
                fill: tuple[int, int, int], size: int) -> None:
    f = font(size)
    bbox = draw.textbbox((0, 0), text, font=f)
    x = box[0] + (box[2] - box[0] - (bbox[2] - bbox[0])) // 2
    y = box[1] + (box[3] - box[1] - (bbox[3] - bbox[1])) // 2
    draw.text((x, y), text, font=f, fill=fill)


def wrap_cn_text(draw: ImageDraw.ImageDraw, text: str, size: int, max_width: int,
                 max_lines: int) -> list[str]:
    f = font(size)
    lines: list[str] = []
    current = ""
    for ch in text:
        trial = current + ch
        if current and draw.textbbox((0, 0), trial, font=f)[2] > max_width:
            lines.append(current)
            current = ch
            if len(lines) >= max_lines:
                break
        else:
            current = trial
    if current and len(lines) < max_lines:
        lines.append(current)
    return lines


def make_diagram_image(kind: str, size: tuple[int, int]) -> Image.Image:
    canvas = Image.new("RGB", (256, 150), BLACK)
    draw_diagram(ImageDraw.Draw(canvas), kind)
    # Existing procedural diagrams live mostly in this band. Cropping first
    # keeps them visually separate from PPT material instead of overdrawing it.
    cropped = canvas.crop((8, 50, 248, 138))
    return cropped.resize(size, Image.Resampling.NEAREST)


def draw_diagram(draw: ImageDraw.ImageDraw, kind: str) -> None:
    if kind == "pulse":
        y = 116
        for x0, w in [(24, 12), (66, 22), (116, 36), (178, 46)]:
            draw.line((x0, y, x0 + 8, y, x0 + 8, y - 28, x0 + 8 + w, y - 28,
                       x0 + 8 + w, y, x0 + 58, y), fill=ORANGE, width=2)
    elif kind == "triangle":
        pts = [(24, 120), (48, 80), (72, 120), (96, 80), (120, 120),
               (144, 80), (168, 120), (192, 80), (216, 120)]
        draw.line(pts, fill=ORANGE, width=2)
    elif kind == "lfsr":
        for i in range(9):
            x = 25 + i * 22
            draw.rectangle((x, 82, x + 18, 104), outline=GREEN)
            draw_text(draw, (x + 5, 84), "1" if i % 3 else "0", WHITE, 10)
        draw.line((214, 93, 236, 93, 236, 122, 42, 122, 42, 106), fill=ORANGE, width=2)
    elif kind == "lpc":
        draw.ellipse((22, 70, 82, 132), outline=GREEN, width=2)
        draw.rectangle((104, 74, 232, 126), outline=ORANGE, width=2)
        draw.line((82, 101, 104, 101), fill=WHITE, width=2)
        draw_text(draw, (112, 80), "ENERGY", WHITE, 10)
        draw_text(draw, (112, 96), "PITCH", WHITE, 10)
        draw_text(draw, (112, 112), "K1..K10", WHITE, 10)
    elif kind in ("android", "mapper", "matrix", "flow", "mixer", "bus", "mix"):
        labels = ["CPU", "APU", "LPC", "SPK"] if kind != "android" else ["UI", "JNI", "CORE", "AUDIO"]
        x = 24
        for label in labels:
            draw.rectangle((x, 88, x + 42, 118), outline=GREEN, width=2)
            draw_center(draw, (x, 88, x + 42, 118), label, WHITE, 10)
            if x < 174:
                draw.line((x + 42, 103, x + 54, 103), fill=ORANGE, width=2)
            x += 54
    elif kind == "curve":
        draw.line((24, 130, 232, 130), fill=DIM)
        draw.line((24, 130, 24, 64), fill=DIM)
        draw.line((24, 124, 72, 112, 116, 92, 166, 78, 232, 70), fill=ORANGE, width=3)
        for x, y in [(72, 112), (116, 92), (166, 78)]:
            draw.ellipse((x - 4, y - 4, x + 4, y + 4), fill=GREEN)
    elif kind == "timeline":
        draw.line((18, 102, 238, 102), fill=GREEN, width=2)
        for i in range(8):
            x = 28 + i * 27
            draw.line((x, 88, x, 116), fill=ORANGE, width=2)
            draw_text(draw, (x - 5, 122), str(i + 1), WHITE, 8)
    elif kind == "d6":
        for row in range(5):
            for col in range(12):
                x, y = 22 + col * 17, 72 + row * 15
                draw.rectangle((x, y, x + 11, y + 8), outline=GREEN if (row + col) % 3 else ORANGE)
    elif kind == "finish":
        draw.line((40, 112, 88, 76, 130, 110, 188, 54, 232, 110), fill=ORANGE, width=4)
        draw.rectangle((58, 88, 96, 126), outline=WHITE, width=2)
        draw.rectangle((170, 76, 220, 126), outline=WHITE, width=2)


def make_page(spec: PageSpec, sources: list[Image.Image], index: int) -> Image.Image:
    page = Image.new("RGB", (SCREEN_W, SCREEN_H), BLACK)
    draw = ImageDraw.Draw(page)
    draw.rectangle((3, 3, 252, 236), outline=GREEN)
    draw.rectangle((6, 6, 249, 233), outline=DIM)
    draw_text(draw, (13, 11), spec.title, ORANGE, 15)
    draw.line((13, 33, 242, 33), fill=GREEN)

    source = sources[spec.media_index - 1] if 0 <= spec.media_index - 1 < len(sources) else None
    media_box = (12, 42, 143, 124)
    diagram_box = (153, 42, 243, 124)
    if source is not None:
        crop = cover_media(source, spec.crop, (media_box[2] - media_box[0] - 4,
                                               media_box[3] - media_box[1] - 4))
        crop = posterize_to_bbk(crop).convert("RGB")
        draw.rectangle(media_box, outline=GREEN)
        page.paste(crop, (media_box[0] + 2, media_box[1] + 2))

    diagram = posterize_to_bbk(make_diagram_image(
        spec.diagram,
        (diagram_box[2] - diagram_box[0] - 4, diagram_box[3] - diagram_box[1] - 4),
    )).convert("RGB")
    draw.rectangle(diagram_box, outline=ORANGE)
    page.paste(diagram, (diagram_box[0] + 2, diagram_box[1] + 2))

    text_box = (12, 134, 244, 218)
    draw.rectangle(text_box, outline=DIM)
    y = text_box[1] + 6
    for pos, bullet in enumerate(spec.bullets):
        color = WHITE if pos != 1 else GREEN
        draw_text(draw, (text_box[0] + 8, y), "· " + bullet, color, 13)
        y += 19

    note_lines = wrap_cn_text(draw, spec.narration, 10, text_box[2] - text_box[0] - 16, 2)
    for line in note_lines:
        draw_text(draw, (text_box[0] + 8, y + 1), line, ORANGE, 10)
        y += 15

    draw.line((14, 222, 197, 222), fill=GREEN)
    draw_text(draw, (206, 217), f"{index:02d}/17", GREEN, 9)
    return posterize_to_bbk(page)


def encode_gra(indexed: Image.Image) -> bytes:
    if indexed.mode != "P":
        indexed = posterize_to_bbk(indexed)
    getter = getattr(indexed, "get_flattened_data", None)
    pixels = list(getter() if callable(getter) else indexed.getdata())
    out = bytearray(GRA_SIZE)
    out[0:2] = b"GR"
    out[4:6] = struct.pack("<H", SCREEN_W)
    out[6:8] = struct.pack("<H", SCREEN_H)
    out[16:32] = bytes(GRA_PALETTE)
    # Attribute table remains zero: every tile uses palette group 0.
    offset = GRA_TILE_OFFSET
    for tile_y in range(30):
        for tile_x in range(32):
            for row in range(8):
                low = 0
                high = 0
                y = tile_y * 8 + row
                for col in range(8):
                    x = tile_x * 8 + col
                    value = pixels[y * SCREEN_W + x] & 0x03
                    mask = 1 << (7 - col)
                    if value & 1:
                        low |= mask
                    if value & 2:
                        high |= mask
                out[offset + row] = low
                out[offset + 8 + row] = high
            offset += 16
    return bytes(out)


def fat_geometry(image: bytes) -> tuple[int, int, int, int, int, int, int]:
    bps = image[11] | (image[12] << 8)
    spc = image[13]
    reserved = image[14] | (image[15] << 8)
    fat_count = image[16]
    root_entries = image[17] | (image[18] << 8)
    spf = image[22] | (image[23] << 8)
    root_offset = (reserved + fat_count * spf) * bps
    data_offset = root_offset + root_entries * 32
    return bps, spc, reserved, root_entries, spf, root_offset, data_offset


def get_fat12(fat: bytes, cluster: int) -> int:
    offset = cluster + cluster // 2
    value = fat[offset] | (fat[offset + 1] << 8)
    return ((value >> 4) if cluster & 1 else value) & 0xFFF


def root_name(name: str, ext: str) -> bytes:
    return name.upper().encode("ascii").ljust(8, b" ")[:8] + ext.upper().encode("ascii").ljust(3, b" ")[:3]


def write_file(image: bytearray, name: str, ext: str, data: bytes, update_size: bool = False) -> None:
    bps, spc, reserved, root_entries, spf, root_offset, data_offset = fat_geometry(image)
    fat = bytes(image[reserved * bps:reserved * bps + spf * bps])
    target = root_name(name, ext)
    for entry in range(root_entries):
        off = root_offset + entry * 32
        if image[off] == 0:
            break
        if image[off] == 0xE5 or bytes(image[off:off + 11]) != target:
            continue
        cluster = image[off + 26] | (image[off + 27] << 8)
        size = int.from_bytes(image[off + 28:off + 32], "little")
        if len(data) > size:
            raise RuntimeError(f"{name}.{ext} too large: {len(data)} > {size}")
        copied = 0
        cleared = 0
        cluster_size = bps * spc
        while 2 <= cluster < 0xFF8 and cleared < size:
            dst = data_offset + (cluster - 2) * cluster_size
            count = min(cluster_size, size - cleared)
            image[dst:dst + count] = b"\0" * count
            chunk = min(count, len(data) - copied)
            if chunk > 0:
                image[dst:dst + chunk] = data[copied:copied + chunk]
                copied += chunk
            cleared += count
            cluster = get_fat12(fat, cluster)
        if copied < len(data):
            raise RuntimeError(f"{name}.{ext} cluster chain too short")
        if update_size:
            image[off + 28:off + 32] = len(data).to_bytes(4, "little")
        return
    raise RuntimeError(f"template missing {name}.{ext}")


def read_file_from_image(image: bytes, name: str, ext: str) -> bytes:
    bps, spc, reserved, root_entries, spf, root_offset, data_offset = fat_geometry(image)
    fat = bytes(image[reserved * bps:reserved * bps + spf * bps])
    target = root_name(name, ext)
    cluster_size = bps * spc
    for entry in range(root_entries):
        off = root_offset + entry * 32
        if image[off] == 0:
            break
        if image[off] == 0xE5 or bytes(image[off:off + 11]) != target:
            continue
        cluster = image[off + 26] | (image[off + 27] << 8)
        size = int.from_bytes(image[off + 28:off + 32], "little")
        out = bytearray()
        while 2 <= cluster < 0xFF8 and len(out) < size:
            src = data_offset + (cluster - 2) * cluster_size
            out.extend(image[src:src + cluster_size])
            cluster = get_fat12(fat, cluster)
        return bytes(out[:size])
    raise RuntimeError(f"template missing {name}.{ext}")


def parse_res_entries(res: bytes) -> dict[str, tuple[int, int]]:
    raw: list[tuple[str, int]] = []
    for off in range(0, min(4096, len(res)), 16):
        name_bytes = res[off:off + 12].split(b"\0", 1)[0]
        if not name_bytes:
            break
        if any(byte < 32 or byte > 126 for byte in name_bytes):
            break
        offset = int.from_bytes(res[off + 13:off + 16], "little")
        if offset <= 0 or offset >= len(res):
            break
        raw.append((name_bytes.decode("ascii", "replace"), offset))
    offsets = sorted({offset for _name, offset in raw} | {len(res)})
    return {
        name: (offset, min(candidate for candidate in offsets if candidate > offset))
        for name, offset in raw
    }


def patch_intro_voice(res: bytes, logical_d6: bytes) -> bytes:
    if not logical_d6:
        return res
    entries = parse_res_entries(res)
    if "word1" not in entries:
        raise RuntimeError("SDOS.RES missing word1 voice resource")
    start, end = entries["word1"]
    stream_offset = start + 20
    capacity = end - stream_offset
    if len(logical_d6) > capacity:
        raise RuntimeError(f"intro D6 too large: {len(logical_d6)} > {capacity}")
    out = bytearray(res)
    out[stream_offset:end] = b"\0" * (end - stream_offset)
    out[stream_offset:stream_offset + len(logical_d6)] = logical_d6
    return bytes(out)


def build_sdos(wait: int, with_voice: bool) -> bytes:
    lines = []
    for i in range(1, GRA_COUNT + 1):
        name = "main" if i == 1 else f"f{i}"
        nxt = "main" if i == GRA_COUNT else f"f{i + 1}"
        lines.append(f'<desktop resource="sdos.res",background="p{i}.gra",name="{name}">')
        if i == 1 and with_voice:
            lines.append('<speak src="word1",word=0>')
        lines.append(f"<wait time={wait}>")
        lines.append(f'<go href="{nxt}">')
    return ("\r\n".join(lines) + "\r\n").encode("ascii")


def build_image(template: Path, ppt: Path, wait: int, preview: Path | None,
                voice_d6: Path | None) -> bytes:
    if not template.exists():
        raise FileNotFoundError(
            f"教学盘模板不存在：{template}。请使用 --template 指向外部 XDOS/SDOS GRA 模板，"
            "例如用户自行提供的 004-学DOSV2.IMG；该模板不再随 app 资源内置。"
        )
    sources = extract_ppt_images(ppt)
    frames = [make_page(spec, sources, index + 1) for index, spec in enumerate(PAGES)]
    encoded = [encode_gra(frame) for frame in frames]
    image = bytearray(template.read_bytes())
    for index, data in enumerate(encoded, 1):
        write_file(image, f"P{index}", "GRA", data)
    voice_payload = b""
    if voice_d6 is not None and voice_d6.exists():
        voice_payload = voice_d6.read_bytes()
        res = read_file_from_image(bytes(image), "SDOS", "RES")
        write_file(image, "SDOS", "RES", patch_intro_voice(res, voice_payload))
    write_file(image, "SDOS", "DSP", build_sdos(wait, bool(voice_payload)), update_size=True)

    if preview is not None:
        cols = 4
        rows = math.ceil(len(frames) / cols)
        sheet = Image.new("RGB", (cols * SCREEN_W, rows * SCREEN_H), (24, 24, 24))
        for index, frame in enumerate(frames):
            sheet.paste(frame.convert("RGB"), ((index % cols) * SCREEN_W, (index // cols) * SCREEN_H))
        preview.parent.mkdir(parents=True, exist_ok=True)
        sheet.save(preview)
    return bytes(image)


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Generate fixed-palette BBK GRA classroom disk")
    parser.add_argument("--template", type=Path, default=DEFAULT_TEMPLATE)
    parser.add_argument("--ppt", type=Path, default=DEFAULT_PPT)
    parser.add_argument("--out", type=Path, default=DEFAULT_OUT)
    parser.add_argument("--preview", type=Path, default=DEFAULT_PREVIEW)
    parser.add_argument("--voice-d6", type=Path, default=DEFAULT_VOICE_D6)
    parser.add_argument("--wait", type=int, default=235)
    return parser.parse_args()


def main() -> int:
    args = parse_args()
    image = build_image(args.template, args.ppt, max(1, min(999, args.wait)),
                        args.preview, args.voice_d6)
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_bytes(image)
    voice_state = "intro-d6" if args.voice_d6 and args.voice_d6.exists() else "disabled-no-d6"
    print(
        f"wrote {args.out} sha1={hashlib.sha1(image).hexdigest()} "
        f"gra_pages={GRA_COUNT} preview={args.preview} voice={voice_state}"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
