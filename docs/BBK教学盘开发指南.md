# BBK 教学盘开发指南

本文档用于帮助开发者或 AI 继续开发内置教学盘：
`app/src/main/assets/bbk-img-pack/8位机课堂-6502与红白机硬核原理解析.IMG`。

## 目标

教学盘不是 PPT 截图合集，而是把 PPT 的内容重新改造成 BBK 学生电脑能稳定展示的 4:3 画面：

- 画面使用 BBK GRA 格式，分辨率为 256x240。
- 页面内容要图文并茂，提取 PPT 重点插图、结构图和关键词。
- 文字要适合 BBK 屏幕，避免大段小字和直接缩放 PPT。
- 旁白使用 LPC Lab 生成的 D6 声码，不复用旧盘残留语音。
- App 资源中不保留完整 `004-学DOSV2.IMG`。如果确实需要 004 作为研究素材，应向维护者索要，并只提取必要资源，不把完整 004 镜像提交进 app assets。

## 关键文件

- `tools/make_bbk_teaching_img.py`：教学盘生成脚本。
- `tools/generated/bbk_teaching_intro.logical.d6`：当前教学盘开场旁白 D6。
- `app/src/main/assets/bbk-img-pack/8位机课堂-6502与红白机硬核原理解析.IMG`：最终内置教学盘。
- `/Users/liguangyu/Project/sherpa-macos/sherpa_tts.py`：macOS 离线 sherpa-onnx TTS，用于生成真人 WAV。
- `tools/lpc_d6_lab.py`：WAV/D6 分析和转换工具。

## 生成流程

1. 准备 PPT

   默认输入为：

   ```bash
   /Users/liguangyu/Downloads/6502_Audio_Architecture.pptx
   ```

   脚本会读取 `ppt/media/image*.png`，但不会直接整页截图，而是按 `PAGES` 配置裁剪重点插图。

2. 设计页面

   在 `tools/make_bbk_teaching_img.py` 的 `PAGES` 中配置每页：

   - `title`：英文或短标题，适合像素化展示。
   - `media_index`：引用 PPT 内图片序号。
   - `crop`：裁剪区域，格式为 `(left, top, right, bottom)`，取值 0 到 1。
   - `bullets`：三条短中文说明。
   - `diagram`：脚本内置的示意图类型，例如 `flow`、`bus`、`mixer`、`lpc`。
   - `narration`：用于后续生成旁白的中文讲稿。

3. 生成旁白 WAV

   使用 macOS sherpa-onnx：

   ```bash
   /Users/liguangyu/Project/sherpa-macos/.venv/bin/python \
     /Users/liguangyu/Project/sherpa-macos/sherpa_tts.py \
     --text '本课从六五零二出发，理解红白机声音和步步高真人语音。' \
     --out /private/tmp/bbk_teaching_intro.wav \
     --sid 21 \
     --speed 1.0
   ```

4. 转成 BBK D6

   ```bash
   python3 - <<'PY'
   from pathlib import Path
   import sys
   sys.path.insert(0, 'tools')
   import lpc_d6_lab

   wav = Path('/private/tmp/bbk_teaching_intro.wav')
   out = Path('tools/generated/bbk_teaching_intro.logical.d6')
   out.parent.mkdir(parents=True, exist_ok=True)
   out.write_bytes(lpc_d6_lab.encode_wav_to_stream(wav))
   PY
   ```

   生成后建议检查：

   ```bash
   python3 - <<'PY'
   from pathlib import Path
   import sys
   sys.path.insert(0, 'tools')
   import lpc_d6_lab

   payload = Path('tools/generated/bbk_teaching_intro.logical.d6').read_bytes()
   parsed = lpc_d6_lab.parse_lpc_logical(payload)
   frames = parsed.get('frames', [])
   voiced = sum(1 for f in frames if isinstance(f, dict) and f.get('pitch', 0))
   print(parsed.get('status'), len(frames), len(payload), voiced)
   PY
   ```

5. 生成教学盘 IMG

   ```bash
   /Users/liguangyu/.cache/codex-runtimes/codex-primary-runtime/dependencies/python/bin/python3 \
     tools/make_bbk_teaching_img.py
   ```

   默认模板为当前教学盘自身。若要从外部 XDOS/SDOS 模板重建，可显式传入：

   ```bash
   /Users/liguangyu/.cache/codex-runtimes/codex-primary-runtime/dependencies/python/bin/python3 \
     tools/make_bbk_teaching_img.py \
     --template /path/to/external-template.IMG
   ```

   注意：不要把外部 004 完整镜像复制到 `app/src/main/assets/bbk-img-pack/`。

## 镜像结构

教学盘沿用 XDOS/SDOS GRA 翻页结构：

- `P1.GRA` 到 `P17.GRA`：每页画面。
- `SDOS.DSP`：页面跳转脚本。
- `SDOS.RES`：资源文件，当前会把开场 D6 写入 `word1`。

当前脚本只触发一段开场旁白：

```xml
<speak src="word1",word=0>
```

如果要做到每页独立配音，建议后续改为 CMD 主控播放器，直接使用 LPC Lab 的 `FF10/FF18` D6 播放链路，而不是继续扩大 `SDOS.RES` 旧资源方案。

## 验证清单

生成后至少检查：

```bash
python3 - <<'PY'
from pathlib import Path
import sys, hashlib
sys.path.insert(0, 'tools')
from lpc_d6_lab import extract_file, parse_res_entries

img = Path('app/src/main/assets/bbk-img-pack/8位机课堂-6502与红白机硬核原理解析.IMG').read_bytes()
dsp, _ = extract_file(img, 'SDOS', 'DSP')
text = dsp.decode('ascii', 'replace')
print('<speak' in text)
print('OK' in text, 'Let' in text)
print('电脑城'.encode('gbk') in img)
PY
```

再运行 Android 双编译：

```bash
JAVA_HOME='/Applications/Android Studio.app/Contents/jbr/Contents/Home' \
  ./gradlew assembleDebug assembleRelease
```

## 常见问题

- 听到旧的“电脑城可有意思了”：通常是误用了旧 004 的声码或 `SDOS.RES` 词表，必须重新生成 D6 并验证 `word1` 中写入的是新声码。
- 没有声音：检查 `SDOS.DSP` 是否包含 `<speak src="word1",word=0>`，以及 `tools/generated/bbk_teaching_intro.logical.d6` 是否存在。
- 画面叠在一起：检查 `PAGES` 的裁剪区域和页面布局，避免把 PPT 整页硬缩小。
- 需要 004：向维护者索要，只提取必要的 XDOS/SDOS/GRA 资源或用于离线分析，不提交完整 004 IMG。
