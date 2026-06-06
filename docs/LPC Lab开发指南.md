# LPC Lab 开发指南

本文档用于帮助开发者或 AI 继续开发 Tools 中的 LPC Lab。LPC Lab 的目标是把任意文本或 WAV 转成 BBK 风格真人语音声码，并能试听、保存和生成可启动测试镜像。

## 功能边界

LPC Lab 当前包含三条能力：

- 真人原声：使用 sherpa-onnx 离线中文 TTS 生成 WAV。
- D6 声码：把真人 WAV 编码成 BBK LPC/D6，并生成 D6 预览 WAV。
- 原始声码：保留规则拼音/LPC 实验能力，用于听机械感原始声码和继续攻关参数。

Release 中可使用用户功能；调试入口、日志导出等只应在 Debug 生效。

## 关键文件

- `app/src/main/java/com/garylab/bbkemulator/MainActivity.java`
  - LPC Lab UI、TTS 调用、D6 编码、试听、记录管理、测试镜像生成。
- `app/src/main/cpp/native_bridge.cpp`
  - JNI 桥接，包含 D6 解码预览入口。
- `app/src/main/cpp/ergo/6502/LPC_D6_SYNTH.C`
  - BBK D6 解码核心。
- `tools/lpc_d6_lab.py`
  - 离线 D6 分析、WAV 转 D6、规则声码实验工具。
- `tools/lpc_d6_decode.c`
  - 离线 D6 解码验证工具。
- `tools/make_bbk_lpc_test_img.py`
  - 生成直接写 `FF10/FF18` 的 LPC 测试盘。
- `app/src/main/assets/sherpa-onnx-tts/vits-icefall-zh-aishell3/`
  - Android 内置 sherpa-onnx 中文 TTS 模型资源。
- `app/src/main/sherpa-onnx-tts-split/vits-icefall-zh-aishell3/`
  - `rule.far` 的 Git 分片。GitHub 普通 Git 不接受单个超过 100MB 的文件，所以源码保存为 `rule.far.part00` 等分片。
  - Gradle 的 `mergeSherpaRuleFar` 任务会在构建前合并分片，并把完整 `rule.far` 注入 APK assets。App 运行时仍使用完整规则文件。
- `/Users/liguangyu/Project/sherpa-macos/`
  - macOS 离线 TTS 环境，用于开发期批量生成 WAV。

## 数据流

### 文本转真人 D6

1. 用户输入中文文本。
2. Android 端 sherpa-onnx 生成 PCM/WAV。
3. LPC Lab 将 PCM 归一化并重采样到 D6 编码所需采样率。
4. 编码为 D6 logical bitstream。
5. 保存：
   - 真人原声 WAV
   - 优化 D6
   - D6 预览 WAV
   - 原始声码 D6 和预览 WAV
6. 生成记录实时刷新，并提供“试听真人 / 试听D6 / 试听原始 / 生成镜像 / 删除整组”。

### WAV 转 D6

导入 WAV 不依赖输入框文本。它用于把用户已有的 PCM 16-bit mono/stereo WAV 转成 BBK D6。导入前应弹窗说明：

- 输入框文本不会参与 WAV 内容。
- WAV 会保留为原声对比文件。
- 同时输出 D6、D6 预览和可生成测试镜像的记录。

### 测试镜像

测试镜像使用独立 CMD 程序直接驱动 LPC：

```asm
STA $FF10 ; reset / enable LPC
STA $FF18 ; feed D6 stream byte
```

这条链路比 SDOS `<speak>` 更可控，适合 LPC Lab 的测试镜像和后续教学盘多段旁白。

## macOS TTS 开发环境

本机路径：

```bash
/Users/liguangyu/Project/sherpa-macos
```

生成 WAV 示例：

```bash
/Users/liguangyu/Project/sherpa-macos/.venv/bin/python \
  /Users/liguangyu/Project/sherpa-macos/sherpa_tts.py \
  --text '我是盖瑞同学，你也喜欢步步高么？' \
  --out /private/tmp/lpc_lab_voice.wav \
  --sid 21 \
  --speed 1.0
```

Android 和 macOS 应尽量使用同一套模型、lexicon、tokens、`rule.far` 和参数，避免开发机试听正确、手机端生成不一致。Android 源码中 `rule.far` 以分片提交，构建 APK 时必须还原成完整文件；如果构建日志提示缺少分片，不要降级删除规则文件，应恢复分片或重新从 macOS 模型目录拆分。

## 离线 D6 验证

把 WAV 转成 D6：

```bash
python3 - <<'PY'
from pathlib import Path
import sys
sys.path.insert(0, 'tools')
import lpc_d6_lab

payload = lpc_d6_lab.encode_wav_to_stream(Path('/private/tmp/lpc_lab_voice.wav'))
Path('/private/tmp/lpc_lab_voice.logical.d6').write_bytes(payload)
print(len(payload), lpc_d6_lab.parse_lpc_logical(payload)['status'])
PY
```

如果某些字丢音，优先检查：

- TTS lexicon 是否覆盖该词。
- 文本是否需要替换为更适合 TTS 的读法，例如“6502”改成“六五零二”。
- D6 编码后的短噪声帧是否没有收住。
- `smooth_pcm_encoded_frames` 是否需要针对短噪声段继续调参。

## 生成镜像注意事项

生成镜像必须真正写入 `USERIMG`，不能只是弹提示。成功后 UI 应显示输出路径，并刷新记录。

删除整组时：

- 删除该组的 D6、预览 WAV、真人原声 WAV、原始声码文件。
- 不删除用户已经生成的 IMG 镜像，避免误删可运行成果。

## UI 规范

- 顶部标题与 Tools 首页风格一致。
- 生成记录顺序为：试听真人、试听D6、试听原始、生成镜像、删除整组。
- 文本框旁不放试听/停止按钮；底部统一播放器滑块、时间、播放、停止。
- 生成中必须显示百分比和进度条。
- 文件名过长必须可滚动或换行，不得截断到无法识别。

## Release/Debug 要求

- sherpa-onnx、D6 编码、生成记录、测试镜像属于用户能力，应进入 Release。
- 调试日志导出、额外诊断入口只进入 Debug。
- 修改后必须同时跑：

```bash
JAVA_HOME='/Applications/Android Studio.app/Contents/jbr/Contents/Home' \
  ./gradlew assembleDebug assembleRelease
```

## 后续攻关方向

- 从单段 D6 流升级为多段旁白列表。
- 教学盘改为 CMD 主控，边翻 GRA 页面边直接写 `FF10/FF18` 播放对应 D6。
- 建立中文文本到 LPC 参数的可解释调参界面，保留原味机械声码和真人优化声码两条路径。
