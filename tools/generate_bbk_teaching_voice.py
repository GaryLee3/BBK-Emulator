#!/usr/bin/env python3
"""Generate macOS sherpa WAV and BBK LPC/D6 narration for the teaching disk."""

from __future__ import annotations

import argparse
import subprocess
import sys
from pathlib import Path

import lpc_d6_lab
from make_bbk_teaching_img import PAGES


ROOT = Path(__file__).resolve().parents[1]
DEFAULT_SHERPA = Path("/Users/liguangyu/Project/sherpa-macos")
DEFAULT_OUT = ROOT / "tools" / "generated" / "bbk_teaching_voice"

PINYIN_NARRATIONS = [
    "cong2 liu4 wu3 ling2 er4 chu1 fa1 kan4 xue2 xi2 ji1 zen3 yang4 xian3 shi4 hua4 mian4 bo1 fang4 yin1 yue4 shuo1 zhong1 wen2",
    "yin1 yue4 bu2 shi4 lu4 yin1 shi4 zhong1 yang1 chu3 li3 qi4 an4 jie2 pai1 xie3 sheng1 yin1 ji4 cun2 qi4",
    "liang3 lu4 fang1 bo1 san1 jiao3 bo1 zao4 sheng1 he2 cai3 yang4 hun4 cheng2 jing1 dian3 ba1 wei4 ji1 yin1 se4",
    "fang1 bo1 sheng1 yin1 jian3 dan1 que4 zui4 rong2 yi4 bei4 ji4 zhu4 hen3 duo1 zhu3 ti2 xuan2 lv4 dou1 cong2 zhe4 li3 chang4 chu1 lai2",
    "san1 jiao3 bo1 chang2 cang2 zai4 xuan2 lv4 xia4 mian4 rang4 hua4 mian4 you3 zhong4 liang4 ye3 rang4 jie2 zou4 wen3 zhu4",
    "zao4 sheng1 tong1 dao4 kan4 si4 cu1 cao1 que4 neng2 zuo4 chu1 gu3 dian3 bao4 zha4 he2 feng1 sheng1",
    "liu4 shi2 he4 zi1 de5 shua1 xin1 jie2 zou4 rang4 yin1 yue4 he2 dong4 hua4 yi4 qi3 tui1 jin4",
    "xian4 xing4 yu4 ce4 bian1 ma3 ba3 ren2 de5 fa1 yin1 xi4 tong3 ya1 suo1 cheng2 can1 shu4 rang4 ji1 qi4 kai1 kou3 shuo1 zhong1 wen2",
    "sheng1 ma3 xiang4 yi2 chuan4 fa1 yin1 ju4 ben3 zhen1 liu2 yue4 wen3 xue2 xi2 ji1 shuo1 hua4 jiu4 yue4 qing1 chu3",
    "zhong1 wen2 sheng1 diao4 yi1 lai4 yin1 gao1 bian4 hua4 zhu2 zhen1 ping2 hua2 yu3 yin1 jiu4 shao3 yi4 dian3 wai4 xing1 wei4",
    "jiao4 xue2 pan2 hua4 mian4 yao4 an4 xue2 xi2 ji1 ping2 mu4 chong2 pai2 bu2 shi4 ba3 yan3 shi4 wen2 gao3 suo1 xiao3 sai1 jin4 qu4",
    "ci2 pan2 jian4 pan2 he2 yu3 yin1 xin1 pian4 dou1 bu2 shi4 zhuang1 shi4 ta1 men5 jue2 ding4 ruan3 jian4 neng2 bu4 neng2 xiang4 zhen1 ji1 yi2 yang4 yun4 xing2",
    "yin1 yue4 he2 yu3 yin1 jin4 ru4 tong2 yi1 tiao2 yin1 pin2 lian4 lu4 cai2 neng2 jian3 shao3 ka3 dun4 he2 bu4 tong2 bu4",
    "yi4 ye4 zhi3 jiang3 yi2 ge4 zhong4 dian3 cha1 tu2 xi1 yin3 yan3 jing1 han4 zi4 fu4 ze2 jie3 shi4",
    "jin1 tian1 hui2 tou2 kan4 zui4 rang4 ren2 pei4 fu2 de5 shi4 dang1 nian2 gong1 cheng2 shi1 dui4 ji2 xian4 cun2 chu3 de5 zhui1 qiu2",
    "zhen1 zheng4 de5 jiao4 xue2 ruan3 jian4 yao4 rang4 hua4 mian4 wen2 zi4 he2 sheng1 yin1 hu4 xiang1 pei4 he2",
    "you3 le5 zhe4 xie1 gong1 ju4 wo3 men5 ke3 yi3 ji4 xu4 zhi4 zuo4 geng4 xiang4 dang1 nian2 feng1 ge2 de5 ba1 wei4 ji1 ke4 cheng2",
]


def normalize_tts_text(text: str) -> str:
    return (
        text.replace("6502", "六五零二")
        .replace("APU", "A P U")
        .replace("LPC", "L P C")
        .replace("D6", "D 六")
        .replace("DMC", "D M C")
        .replace("GRA", "G R A")
        .replace("1.44MB", "一点四四兆")
        .replace("BBK", "学习机")
    )


def run_sherpa(sherpa_root: Path, text: str, out: Path, sid: int, speed: float) -> None:
    python = sherpa_root / ".venv" / "bin" / "python"
    script = sherpa_root / "sherpa_tts.py"
    if not python.exists():
        raise FileNotFoundError(f"macOS sherpa Python 不存在：{python}")
    if not script.exists():
        raise FileNotFoundError(f"macOS sherpa 脚本不存在：{script}")
    subprocess.run(
        [
            str(python),
            str(script),
            "--text",
            text,
            "--sid",
            str(sid),
            "--speed",
            str(speed),
            "--out",
            str(out),
        ],
        check=True,
    )


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Generate BBK teaching disk WAV/D6 voice pages")
    parser.add_argument("--sherpa-root", type=Path, default=DEFAULT_SHERPA)
    parser.add_argument("--out-dir", type=Path, default=DEFAULT_OUT)
    parser.add_argument("--sid", type=int, default=0)
    parser.add_argument("--speed", type=float, default=1.0)
    parser.add_argument(
        "--d6-source",
        choices=("wav", "rule"),
        default="wav",
        help="wav=真人 WAV 反推 LPC；rule=人工拼音规则声码，清晰优先",
    )
    parser.add_argument("--skip-tts", action="store_true", help="Only re-encode existing WAV files")
    return parser.parse_args()


def main() -> int:
    args = parse_args()
    wav_dir = args.out_dir / "wav"
    d6_dir = args.out_dir / "d6"
    wav_dir.mkdir(parents=True, exist_ok=True)
    d6_dir.mkdir(parents=True, exist_ok=True)

    if len(PINYIN_NARRATIONS) != len(PAGES):
        raise RuntimeError("PINYIN_NARRATIONS must match teaching page count")

    manifest_rows = ["page\ttitle\td6_source\twav_bytes\td6_bytes\tframes\tnarration"]
    for index, page in enumerate(PAGES, 1):
        wav = wav_dir / f"page_{index:02d}.wav"
        d6 = d6_dir / f"page_{index:02d}.logical.d6"
        text = normalize_tts_text(page.narration)
        if args.d6_source == "wav" and not args.skip_tts:
            run_sherpa(args.sherpa_root, text, wav, args.sid, args.speed)
        if args.d6_source == "wav":
            if not wav.exists():
                raise FileNotFoundError(f"缺少旁白 WAV：{wav}")
            payload = lpc_d6_lab.encode_wav_to_stream(wav)
        else:
            payload = lpc_d6_lab.synth_stream(PINYIN_NARRATIONS[index - 1])
        d6.write_bytes(payload)
        parsed = lpc_d6_lab.parse_lpc_logical(payload)
        frames = parsed.get("frames", [])
        frame_count = len(frames) if isinstance(frames, list) else 0
        wav_bytes = wav.stat().st_size if wav.exists() else 0
        manifest_rows.append(
            f"{index:02d}\t{page.title}\t{args.d6_source}\t{wav_bytes}\t{len(payload)}\t"
            f"{frame_count}\t{page.narration}"
        )
        print(
            f"{index:02d}/{len(PAGES):02d} {page.title}: "
            f"source={args.d6_source} wav={wav_bytes} d6={len(payload)}"
        )

    manifest = args.out_dir / "manifest.tsv"
    manifest.write_text("\n".join(manifest_rows) + "\n", encoding="utf-8")
    print(f"wrote {manifest}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
