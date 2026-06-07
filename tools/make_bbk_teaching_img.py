#!/usr/bin/env python3
"""Build the BBK 8-bit classroom disk image as fixed-palette GRA pages.

The PPT is used as source material. We crop its useful diagrams, redraw titles
and key visual elements in a BBK-friendly 4-color pixel style, then replace
P1.GRA..P17.GRA inside an XDOS/SDOS GRA template.

Chinese text is intentionally emitted through SDOS `<static caption>` records
instead of being baked into the GRA bitmap. This keeps the classroom disk closer
to real BBK software: GRA carries illustrations and layout, SDOS carries text
and LPC/D6 speech timing.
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

try:
    import lpc_d6_lab
except Exception:  # pragma: no cover - the generator can still run without voice timing.
    lpc_d6_lab = None


DEFAULT_OUT = Path("app/src/main/assets/bbk-img-pack/8位机课堂-6502与红白机硬核原理解析.IMG")
DEFAULT_TEMPLATE = DEFAULT_OUT
DEFAULT_PPT = Path("/Users/liguangyu/Downloads/6502_Audio_Architecture.pptx")
DEFAULT_PREVIEW = Path("/private/tmp/bbk_teaching_gra_redraw_preview.png")
DEFAULT_VOICE_D6: Path | None = Path("tools/generated/bbk_teaching_intro.logical.d6")
DEFAULT_VOICE_DIR: Path | None = Path("tools/generated/bbk_teaching_voice/d6")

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
    PageSpec("6502视听架构", 1, (0.31, 0.15, 0.61, 0.42),
             ("6502负责调度程序", "图像、音乐、语音分工合作", "1.44MB软盘也能装下课堂"), "flow",
             "从六五零二出发，看学习机怎样显示画面、播放音乐、说中文。"),
    PageSpec("CPU写出声音", 2, (0.55, 0.17, 0.95, 0.72),
             ("不是播放现成音频", "不断写入声音寄存器", "寄存器就是乐谱"), "bus",
             "音乐不是录音，是中央处理器按节拍写声音寄存器。"),
    PageSpec("APU四路混音", 3, (0.53, 0.13, 0.95, 0.55),
             ("两路方波负责旋律", "三角波撑起低音", "噪声和DMC制造质感"), "mixer",
             "两路方波、三角波、噪声和采样，混成经典八位机音色。"),
    PageSpec("方波的旋律", 4, (0.05, 0.11, 0.43, 0.72),
             ("音高由周期决定", "占空比改变音色", "扫频带来滑音效果"), "pulse",
             "方波声音简单，却最容易被记住，很多主题旋律都从这里唱出来。"),
    PageSpec("三角波低音", 5, (0.05, 0.10, 0.42, 0.74),
             ("低频稳定不刺耳", "阶梯波自带颗粒感", "适合脚步和低音线"), "triangle",
             "三角波常藏在旋律下面，让画面有重量，也让节奏稳住。"),
    PageSpec("噪声通道", 6, (0.05, 0.13, 0.78, 0.35),
             ("移位寄存器制造随机", "鼓点、爆炸、海浪都靠它", "短模式更像金属敲击"), "lfsr",
             "噪声通道看似粗糙，却能做出鼓点、爆炸和风声。"),
    PageSpec("六十赫兹节拍", 7, (0.04, 0.13, 0.96, 0.45),
             ("画面和音乐同一节奏", "每帧更新音量音高", "实时合成不是文件播放"), "timeline",
             "六十赫兹的刷新节奏，让音乐和动画一起推进。"),
    PageSpec("LPC真人语音", 8, (0.04, 0.12, 0.96, 0.58),
             ("能量、音高、滤波参数", "模拟人的发声系统", "D6声码让机器开口"), "lpc",
             "线性预测编码，把人的发音系统压缩成参数，让机器开口说中文。"),
    PageSpec("D6声码帧流", 9, (0.06, 0.10, 0.74, 0.50),
             ("每帧描述一个声音状态", "压缩带来芯片味", "坏帧会变成怪声"), "d6",
             "声码像一串发音剧本。帧流越稳，学习机说话就越清楚。"),
    PageSpec("音高平滑", 10, (0.04, 0.10, 0.48, 0.80),
             ("音高逐帧过渡", "插值减少断裂", "中文听感更自然"), "curve",
             "中文声调依赖音高变化。逐帧平滑，语音就少一点外星味。"),
    PageSpec("图像重绘", 11, (0.18, 0.12, 0.50, 0.68),
             ("不硬塞PPT截图", "保留重点插图元素", "汉字由程序重新排版"), "android",
             "教学盘画面要按学习机屏幕重排，不是把演示文稿缩小塞进去。"),
    PageSpec("外设桥接", 12, (0.05, 0.13, 0.47, 0.76),
             ("软驱负责装载镜像", "键盘负责课堂交互", "LPC芯片负责发声"), "mapper",
             "磁盘、键盘和语音芯片都不是装饰，它们决定软件能不能像真机一样运行。"),
    PageSpec("统一混音", 13, (0.06, 0.12, 0.60, 0.72),
             ("APU音乐和LPC语音同路输出", "统一采样减少漂移", "声音不能拖慢画面"), "mix",
             "音乐和语音进入同一条音频链路，才能减少卡顿和不同步。"),
    PageSpec("课堂页面设计", 0, (0.05, 0.12, 0.58, 0.56),
             ("上方是真标题", "中间图文混排", "底部提示翻页节奏"), "matrix",
             "一页只讲一个重点，插图吸引眼睛，汉字负责解释。"),
    PageSpec("工程师的极致", 1, (0.31, 0.15, 0.61, 0.42),
             ("空间很小，野心很大", "1.44MB里塞进知识和声音", "每一字节都要精打细算"), "finish",
             "今天回头看，最让人佩服的是当年工程师对极限存储的追求。"),
    PageSpec("图文并茂", 3, (0.53, 0.13, 0.95, 0.55),
             ("图像负责第一眼理解", "文字负责结构化说明", "旁白负责情绪和节奏"), "flow",
             "真正的教学软件，要让画面、文字和声音互相配合。"),
    PageSpec("继续创造", 8, (0.04, 0.12, 0.96, 0.58),
             ("GRA负责画面", "APU负责音乐", "LPC Lab负责中文旁白"), "lpc",
             "有了这些工具，我们可以继续制作更像当年风格的八位机课程。"),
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


def draw_fit_text(draw: ImageDraw.ImageDraw, box: tuple[int, int, int, int], text: str,
                  fill: tuple[int, int, int], max_size: int, min_size: int = 8,
                  bold_shadow: bool = False) -> None:
    size = max_size
    while size > min_size:
        f = font(size)
        bbox = draw.textbbox((0, 0), text, font=f)
        if bbox[2] - bbox[0] <= box[2] - box[0] and bbox[3] - bbox[1] <= box[3] - box[1]:
            break
        size -= 1
    f = font(size)
    bbox = draw.textbbox((0, 0), text, font=f)
    x = box[0] + (box[2] - box[0] - (bbox[2] - bbox[0])) // 2
    y = box[1] + (box[3] - box[1] - (bbox[3] - bbox[1])) // 2
    if bold_shadow:
        draw.text((x + 1, y), text, font=f, fill=BLACK)
        draw.text((x, y + 1), text, font=f, fill=BLACK)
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


def estimated_static_width(text: str) -> int:
    width = 0
    for ch in text:
        width += 13 if ord(ch) > 127 else 7
    return width


def static_title_left(text: str) -> int:
    return max(8, min(92, (SCREEN_W - estimated_static_width(text)) // 2))


def wrap_static_caption(text: str, max_units: int, max_lines: int) -> list[str]:
    lines: list[str] = []
    current = ""
    current_units = 0
    for ch in text:
        unit = 2 if ord(ch) > 127 else 1
        if current and current_units + unit > max_units:
            lines.append(current)
            current = ch
            current_units = unit
            if len(lines) >= max_lines:
                break
        else:
            current += ch
            current_units += unit
    if current and len(lines) < max_lines:
        lines.append(current)
    return lines


def safe_static_caption(text: str) -> str:
    return (
        text.replace('"', "'")
        .replace("<", "《")
        .replace(">", "》")
        .replace("&", "和")
    )


def textbox_lines(spec: PageSpec) -> list[str]:
    lines: list[str] = []
    for pos, bullet in enumerate(spec.bullets, 1):
        prefix = f"{pos}. "
        lines.extend(wrap_static_caption(prefix + bullet, 30, 2))
    lines.append("LPC旁白播放中")
    return lines


def static_caption_rows(spec: PageSpec, index: int) -> list[tuple[int, int, str]]:
    return [
        (static_title_left(spec.title), 11, spec.title),
        (210, 221, f"{index:02d}/{len(PAGES):02d}"),
    ]


def static_tag(left: int, top: int, caption: str) -> str:
    return f'<static left={left},top={top},caption="{safe_static_caption(caption)}">'


def textbox_tag(left: int, top: int, right: int, bottom: int,
                lines: list[str]) -> list[str]:
    out = [f"<textbox left={left},top={top},right={right},bottom={bottom}>"]
    out.extend(safe_static_caption(line) for line in lines)
    return out


def draw_static_preview(frame: Image.Image, spec: PageSpec, index: int) -> Image.Image:
    preview = frame.convert("RGB")
    draw = ImageDraw.Draw(preview)
    for left, top, caption in static_caption_rows(spec, index):
        draw_text(draw, (left, top), caption, WHITE if top < 130 else GREEN, 12 if top < 130 else 10)
    y = 137
    for line in textbox_lines(spec):
        draw_text(draw, (21, y), line, GREEN, 10)
        y += 16
    return preview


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


def draw_media_wireframe(draw: ImageDraw.ImageDraw, box: tuple[int, int, int, int]) -> None:
    x1, y1, x2, y2 = box
    inner = (x1 + 8, y1 + 8, x2 - 8, y2 - 8)
    draw.rectangle(inner, outline=GREEN)
    draw.rectangle((inner[0] + 7, inner[1] + 7, inner[0] + 41, inner[1] + 31), outline=ORANGE)
    for row in range(4):
        y = inner[1] + 11 + row * 8
        draw.line((inner[0] + 50, y, inner[2] - 8, y), fill=WHITE if row % 2 else GREEN)
    draw.line((inner[0] + 7, inner[3] - 13, inner[2] - 7, inner[3] - 13), fill=ORANGE)
    draw_text(draw, (inner[0] + 12, inner[3] - 25), "PIC", ORANGE, 8)
    draw_text(draw, (inner[0] + 52, inner[3] - 25), "TXT", WHITE, 8)
    draw_text(draw, (inner[0] + 82, inner[3] - 25), "LPC", GREEN, 8)


def make_page(spec: PageSpec, sources: list[Image.Image], index: int) -> Image.Image:
    page = Image.new("RGB", (SCREEN_W, SCREEN_H), BLACK)
    draw = ImageDraw.Draw(page)
    draw.rectangle((3, 3, 252, 236), outline=GREEN)
    draw.rectangle((6, 6, 249, 233), outline=DIM)
    draw.rectangle((10, 9, 52, 28), outline=ORANGE)
    draw_fit_text(draw, (11, 9, 51, 28), f"P{index:02d}", GREEN, 11)
    draw.line((13, 35, 242, 35), fill=GREEN)

    source = sources[spec.media_index - 1] if 0 <= spec.media_index - 1 < len(sources) else None
    media_box = (12, 43, 123, 121)
    diagram_box = (132, 43, 244, 121)
    if source is not None:
        crop = cover_media(source, spec.crop, (media_box[2] - media_box[0] - 4,
                                               media_box[3] - media_box[1] - 4))
        crop = posterize_to_bbk(crop).convert("RGB")
        draw.rectangle(media_box, outline=GREEN)
        page.paste(crop, (media_box[0] + 2, media_box[1] + 2))
    else:
        draw.rectangle(media_box, outline=GREEN)
        draw_media_wireframe(draw, media_box)

    diagram = posterize_to_bbk(make_diagram_image(
        spec.diagram,
        (diagram_box[2] - diagram_box[0] - 4, diagram_box[3] - diagram_box[1] - 4),
    )).convert("RGB")
    draw.rectangle(diagram_box, outline=ORANGE)
    page.paste(diagram, (diagram_box[0] + 2, diagram_box[1] + 2))

    text_box = (12, 129, 244, 219)
    draw.rectangle(text_box, outline=DIM)
    for y in (142, 160, 178):
        draw.rectangle((text_box[0] + 7, y, text_box[0] + 12, y + 5), fill=GREEN)
    draw.line((20, 211, 235, 211), fill=ORANGE)
    draw.line((14, 222, 197, 222), fill=GREEN)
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
        cluster_size = bps * spc
        chain: list[int] = []
        walker = cluster
        while 2 <= walker < 0xFF8:
            chain.append(walker)
            walker = get_fat12(fat, walker)
        capacity = len(chain) * cluster_size
        limit = capacity if update_size else size
        if len(data) > limit:
            raise RuntimeError(f"{name}.{ext} too large: {len(data)} > {limit}")
        copied = 0
        cleared = 0
        clear_target = capacity if update_size else size
        for cluster in chain:
            if cleared >= clear_target:
                break
            dst = data_offset + (cluster - 2) * cluster_size
            count = min(cluster_size, clear_target - cleared)
            image[dst:dst + count] = b"\0" * count
            chunk = min(count, len(data) - copied)
            if chunk > 0:
                image[dst:dst + chunk] = data[copied:copied + chunk]
                copied += chunk
            cleared += count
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


def voice_resource_header(res: bytes) -> bytes:
    entries = parse_res_entries(res)
    if "word1" in entries:
        start, _end = entries["word1"]
        header = res[start:start + 20]
        if len(header) == 20:
            return header
    return bytes.fromhex("01 3c 0c 0f 01 37 16 0f 01 39 29 0f 01 30 38 3b 47 c0 01 07")


def make_res_entry(name: str, offset: int) -> bytes:
    if len(name.encode("ascii")) > 12:
        raise ValueError(f"resource name too long: {name}")
    out = bytearray(16)
    out[:12] = name.encode("ascii").ljust(12, b"\0")
    out[12] = 0
    out[13:16] = int(offset).to_bytes(3, "little")
    return bytes(out)


def patch_voice_resources(res: bytes, logical_d6_list: list[bytes]) -> tuple[bytes, list[str]]:
    voices = [payload for payload in logical_d6_list if payload]
    if not voices:
        return res, []
    header = voice_resource_header(res)
    out = bytearray(len(res))
    table_bytes = (len(voices) + 2) * 16
    cursor = max(0x1000, ((table_bytes + 0xFF) // 0x100) * 0x100)
    names: list[str] = []
    for index, payload in enumerate(voices, 1):
        name = f"word{index}"
        block = header + payload
        if cursor + len(block) > len(out):
            raise RuntimeError(
                f"SDOS.RES voice capacity exceeded at {name}: "
                f"need {cursor + len(block)} bytes, capacity {len(out)}"
            )
        out[(index - 1) * 16:index * 16] = make_res_entry(name, cursor)
        out[cursor:cursor + len(block)] = block
        cursor += len(block)
        cursor = (cursor + 0x0F) & ~0x0F
        names.append(name)
    # Bound the last real resource. Otherwise table readers infer the final
    # `wordN` length from EOF and may feed a large tail of zeros into D6.
    if cursor + 1 > len(out):
        raise RuntimeError("SDOS.RES voice capacity exceeded before end sentinel")
    out[len(voices) * 16:(len(voices) + 1) * 16] = make_res_entry("end", cursor)
    return bytes(out), names


def load_voice_payloads(voice_dir: Path | None, legacy_voice_d6: Path | None) -> list[bytes]:
    if voice_dir is not None and voice_dir.exists():
        payloads: list[bytes] = []
        for index in range(1, len(PAGES) + 1):
            candidates = [
                voice_dir / f"page_{index:02d}.logical.d6",
                voice_dir / f"p{index:02d}.logical.d6",
                voice_dir / f"v{index:02d}.logical.d6",
            ]
            found = next((candidate for candidate in candidates if candidate.exists()), None)
            if found is None:
                break
            payloads.append(found.read_bytes())
        if payloads:
            return payloads
    if legacy_voice_d6 is not None and legacy_voice_d6.exists():
        return [legacy_voice_d6.read_bytes()]
    return []


def voice_wait_time(payload: bytes | None, fallback: int) -> int:
    if not payload or lpc_d6_lab is None:
        return fallback
    try:
        parsed = lpc_d6_lab.parse_lpc_logical(payload)
        frames = parsed.get("frames", [])
        if isinstance(frames, list) and frames:
            return max(fallback, min(999, len(frames) + 56))
    except Exception:
        pass
    return fallback


def build_sdos(wait: int, voice_names: list[str], voice_payloads: list[bytes]) -> bytes:
    lines = []
    for i, spec in enumerate(PAGES, 1):
        name = "main" if i == 1 else f"f{i}"
        nxt = "main" if i == GRA_COUNT else f"f{i + 1}"
        page_wait = voice_wait_time(voice_payloads[i - 1] if i <= len(voice_payloads) else None, wait)
        lines.append(f'<desktop resource="sdos.res",background="p{i}.gra",name="{name}">')
        for left, top, caption in static_caption_rows(spec, i):
            lines.append(static_tag(left, top, caption))
        lines.extend(textbox_tag(1, 16, 30, 22, textbox_lines(spec)))
        if i <= len(voice_names):
            lines.append(f'<speak src="{voice_names[i - 1]}",word=0>')
        lines.append(f"<wait time={page_wait}>")
        lines.append(f'<go href="{nxt}">')
    return ("\r\n".join(lines) + "\r\n").encode("gbk", "replace")


def build_image(template: Path, ppt: Path, wait: int, preview: Path | None,
                voice_d6: Path | None, voice_dir: Path | None) -> bytes:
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
    voice_payloads = load_voice_payloads(voice_dir, voice_d6)
    voice_names: list[str] = []
    if voice_payloads:
        res = read_file_from_image(bytes(image), "SDOS", "RES")
        patched_res, voice_names = patch_voice_resources(res, voice_payloads)
        write_file(image, "SDOS", "RES", patched_res)
    write_file(image, "SDOS", "DSP", build_sdos(wait, voice_names, voice_payloads), update_size=True)

    if preview is not None:
        cols = 4
        rows = math.ceil(len(frames) / cols)
        sheet = Image.new("RGB", (cols * SCREEN_W, rows * SCREEN_H), (24, 24, 24))
        for index, frame in enumerate(frames):
            preview_frame = draw_static_preview(frame, PAGES[index], index + 1)
            sheet.paste(preview_frame, ((index % cols) * SCREEN_W, (index // cols) * SCREEN_H))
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
    parser.add_argument("--voice-dir", type=Path, default=DEFAULT_VOICE_DIR)
    parser.add_argument("--wait", type=int, default=235)
    return parser.parse_args()


def main() -> int:
    args = parse_args()
    image = build_image(args.template, args.ppt, max(1, min(999, args.wait)),
                        args.preview, args.voice_d6, args.voice_dir)
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_bytes(image)
    voice_count = len(load_voice_payloads(args.voice_dir, args.voice_d6))
    voice_state = f"{voice_count}-page-d6" if voice_count else "disabled-no-d6"
    print(
        f"wrote {args.out} sha1={hashlib.sha1(image).hexdigest()} "
        f"gra_pages={GRA_COUNT} preview={args.preview} voice={voice_state}"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
