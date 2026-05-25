# BBK Computer Android

这是一个在 Android 手机上运行步步高学习机和小霸王 SB2K 学习机内容的 native emulator 工程。项目把早期 6502/NES 风格平台的 emulator core 接入 Android，提供画面、音频、软盘镜像、键盘、鼠标、手柄、磁盘保存和双机型启动界面。

本文以当前 Android 项目为中心，说明现有代码实际做了什么、模块如何连接、后续维护时应注意哪些边界。

## 当前状态

- 首页提供两个独立入口：`BBK Emulator` 和 `SB2K`。
- BBK 使用 `assets/bbk-img-pack/`，内置 `bbk_bios10.nes` 和多张 `.IMG` / `.img` 镜像。
- SB2K 使用 `assets/sb2k-img-pack/`，内置 `SB2K_BIOS.NES` 和多张 `.ima` 镜像。
- 启动弹窗支持三个动作：`选择内置磁盘`、`外部磁盘`、`仅启动 BIOS`。
- 内置磁盘会从 APK asset 复制到 app-private storage，再把普通文件路径交给 native core。
- 外部磁盘和外部 ROM 通过 Android Storage Access Framework 选择，再复制到 app-private storage。
- native 层支持 machine 参数，BBK 和 SB2K 可以在同一个 APK 中切换。
- 切换机型或返回首页时会停止模拟线程、停止音频线程、清空输入状态，并 native unload 当前 core。
- 支持 mapper 171、FDC、键盘矩阵、鼠标、LPC D6 speech synth。
- BBK 音频混合 APU + LPC。
- SB2K 音频混合 APU + LPC + DAC，并带有独立的音频预缓冲和调度路径。
- 支持磁盘 dirty tracking、保存按钮、切盘/返回前保存提示。
- 支持虚拟键盘、虚拟鼠标、虚拟手柄和物理键盘。
- BBK 和 SB2K 的键盘布局在 Java 层分开定义；SB2K 的底层扩展键盘/鼠标逻辑也在 mapper 171 的 SB2K 分支里独立处理。
- BBK 鼠标移动和鼠标点击已拆开：拖动只发送位移，左/中/右键由虚拟鼠标按钮发送。

## 支持机型

| 入口 | machine | asset 目录 | BIOS | 磁盘格式 | 说明 |
| --- | ---: | --- | --- | --- | --- |
| BBK Emulator | `0` | `assets/bbk-img-pack/` | `bbk_bios10.nes` | `.IMG`, `.img` | 步步高软驱一号相关软件 |
| SB2K | `1` | `assets/sb2k-img-pack/` | `SB2K_BIOS.NES` | `.ima` | 小霸王 SB2K 学习机相关软件 |

两个入口共用 Android UI 框架、JNI bridge 和大部分 emulator core，但机型参数、BIOS、资产目录、音频策略、键盘布局、SB2K 扩展外设逻辑是分开的。维护时不要把 BBK 和 SB2K 的输入映射混为一谈。

## 技术栈

### Android

- Android Gradle Plugin 9.2.1
- Gradle Wrapper 9.4.1
- compileSdk 36
- targetSdk 36
- minSdk 26
- Java `Activity`
- Custom `View`
- Android Storage Access Framework
- APK assets
- `AudioTrack`
- `WindowInsets` / `DisplayCutout`
- JNI

### Native

- Android NDK
- CMake 3.22.1
- C / C++ shared library
- C++17
- VNES 6502 CPU core
- VNES PPU core
- NES APU core
- mapper framework
- mapper 0 / 171
- FDC soft-disk image layer
- LPC D6 speech synth
- native PCM ring buffers

### 数据格式

- `.nes`：iNES ROM。BBK 和 SB2K 的 BIOS 都以 ROM 形式加载。
- `.IMG` / `.img` / `.IMA`：软盘镜像，由 BIOS 和软件通过 FDC 访问。
- `.imz`：压缩软盘镜像，Android 层会解压首个文件为 `.img` 后再加载。
- PCM：48 kHz、mono、signed 16-bit。
- framebuffer：native 侧生成 ARGB8888，Java 侧写入 `Bitmap`。

## 目录结构

```text
.
├── README.md
├── build.gradle
├── settings.gradle
├── app/
│   ├── build.gradle
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── assets/
│       │   ├── bbk-img-pack/
│       │   │   ├── bbk_bios10.nes
│       │   │   └── *.IMG / *.img
│       │   └── sb2k-img-pack/
│       │       ├── SB2K_BIOS.NES
│       │       └── *.ima
│       ├── cpp/
│       │   ├── CMakeLists.txt
│       │   ├── native_bridge.cpp
│       │   ├── ergo/
│       │   └── ergo_core/
│       │       ├── android_nes_runtime.cpp
│       │       ├── nes_cpu.c
│       │       ├── nes_ppu.c
│       │       ├── nes_apu.c
│       │       ├── nes_fdc.c
│       │       ├── nes_mapper.c
│       │       ├── nes_joy.c
│       │       ├── mapper/171.cpp
│       │       ├── mapper/171_sb2k.inc
│       │       ├── LPC_D6_SYNTH.C
│       │       └── vnes/
│       ├── java/com/garylab/bbkemulator/MainActivity.java
│       └── res/
└── docs/
```

## 启动流程

Android 端不直接解析软盘里的应用，也不把学习机软件转换成 Java 代码。实际流程是：Android 负责选择文件和提供平台能力，native emulator core 模拟 CPU、PPU、APU、mapper、FDC、键盘、鼠标和音频外设。

```text
MainActivity
  -> showHome()
  -> 选择 BBK Emulator 或 SB2K
  -> showDeviceEmulator(profile, true)
  -> showLauncher()
  -> 选择内置磁盘 / 外部磁盘 / 仅启动 BIOS
  -> copyAssetToPrivateFile() 或 copyUriToPrivateFile()
  -> nativeLoadMachinePath(machine, romPath, diskPath)
  -> bbk_android_load_machine_path()
  -> bbk_android_set_disk_image_path()
  -> nes_load_for_fat()
  -> 解析 iNES header
  -> Mapper_Init()
  -> 初始化 CPU / PPU / APU / FDC / input
  -> BBKEmulation thread 每 20 ms 调用 nativeStepFrame()
```

切换机型时会先执行：

```text
stopEmulatorRuntime()
clearInputState()
nativeUnload()
```

这样可以避免旧机型的画面、音频、磁盘状态或输入状态残留到新机型。

## Android UI

### 首页

首页显示两个入口：

- `BBK Emulator`
- `SB2K`

点击入口后进入统一的 emulator UI，但底层会切换 `DeviceProfile`。

### 启动弹窗

每个机型第一次进入时会弹出启动弹窗。按钮顺序固定为：

1. `选择内置磁盘`
2. `外部磁盘`
3. `仅启动 BIOS`

弹窗支持点击外部区域关闭，也支持点击弹窗内容区域关闭。

### 顶部工具栏

- `DISK`：打开当前机型的内置磁盘列表，列表末尾也可选择外部文件。
- `ROM`：选择外部 `.nes` ROM。
- 绿色指示灯：显示软驱访问状态。
- 保存按钮：当前磁盘 dirty 时显示，可手动保存镜像。
- 模式按钮：在 `Pad` / `Kbd` / `Ptr` 三种输入模式间切换。

### 画面和安全区

应用固定竖屏，使用 `WindowInsets` 和 `DisplayCutout` 处理挖孔、摄像头、底部导航条和圆角屏。模拟画面通过 `EmulatorView` 显示，底部输入面板通过 `GamepadView` 绘制。

BBK 使用 handler 每 20 ms 刷新画面和指示灯。SB2K 使用 `Choreographer` 只在 native frame serial 变化时刷新画面，并降低指示灯/dirty 状态查询频率。

## 软盘和文件

### 内置磁盘

`showDiskPicker()` 会枚举当前机型的 asset 目录：

```text
BBK:  app/src/main/assets/bbk-img-pack/
SB2K: app/src/main/assets/sb2k-img-pack/
```

只列出以下格式：

```text
.img
.ima
.imz
```

选择内置磁盘后，Java 层会把 BIOS 和磁盘复制到 app-private storage：

```text
files/bundled/<assetDir>/
```

native core 只接收普通文件路径，不直接读取 APK asset。

### 外部磁盘和外部 ROM

外部文件通过 `ACTION_OPEN_DOCUMENT` 选择。Java 层读取 `content://` URI 后复制到：

```text
files/imports/
```

复制完成后再把路径传给 native。这样可以避开 scoped storage 对 native 文件访问的限制。

### `.imz`

`.imz` 在 Android 层用 `ZipInputStream` 解压。当前策略是取压缩包中的第一个非目录 entry，写成同名 `.img` 文件后加载。

### 保存和 dirty 状态

native FDC 提供 dirty 查询和保存接口：

```text
nativeDiskDirty()
nativeSaveDiskImage()
```

Java 层在以下场景会处理保存：

- 顶部保存按钮手动保存。
- 切换磁盘前提示保存。
- 返回首页前提示保存。

如果用户选择“不保存”，当前 dirty 状态会被 UI 清掉并继续用户动作；native 文件是否保留未保存改动取决于 FDC 当前状态和后续加载行为。

## Native Runtime

### `native_bridge.cpp`

JNI 边界文件，负责把 Java 方法转发到 native runtime：

- `nativeLoadMachinePath(machine, romPath, diskPath)`
- `nativeUnload()`
- `nativeStepFrame()`
- `nativeReadFrame(int[])`
- `nativeSetJoypad(player, mask)`
- `nativeSetKey(usage, pressed)`
- `nativeSetMouse(buttons, dx, dy)`
- `nativeReadAudio(source, short[], maxSamples)`
- `nativeDebugStats()`
- `nativeDiskAccess()`
- `nativeDiskDirty()`
- `nativeSaveDiskImage()`
- `nativeLastError()`

### `android_nes_runtime.cpp`

Android 平台适配层，负责：

- ROM 文件读取。
- machine 类型记录。
- disk image path 设置。
- core load / unload。
- frame stepping。
- framebuffer 转 ARGB8888。
- APU / LPC / DAC ring buffer。
- joypad / keyboard / mouse 输入状态。
- FDC dirty/save 查询。
- thread/event/sleep 等平台函数替代。
- debug stats 和 last error。

`unload_core_locked()` 会释放 mapper/core 分配、清空 framebuffer、清空 key bitmap、清空 joypad/mouse 状态，并清空所有音频 ring。

### CPU / PPU / APU

关键文件：

```text
app/src/main/cpp/ergo_core/vnes/cpu_vnes.c
app/src/main/cpp/ergo_core/vnes/ppu_vnes.c
app/src/main/cpp/ergo_core/vnes/ppu_dispatch.c
app/src/main/cpp/ergo_core/nes_cpu.c
app/src/main/cpp/ergo_core/nes_ppu.c
app/src/main/cpp/ergo_core/nes_apu.c
```

模拟线程每 20 ms 推进一帧。native frame 内部按 scanline 推进 CPU、PPU、mapper HSync/VSync、APU 等逻辑。

### Mapper 171

关键文件：

```text
app/src/main/cpp/ergo_core/mapper/171.cpp
app/src/main/cpp/ergo_core/mapper/171_sb2k.inc
```

`171.cpp` 是 BBK 和 SB2K 兼容性的核心。它不仅是 ROM bank mapper，还负责：

- 软驱/FDC 寄存器语义。
- 键盘和鼠标外设读写。
- LPC speech command 触发。
- SB2K 分支初始化。
- SB2K 扩展键盘/鼠标/DAC/timer/IRQ 逻辑。
- 磁盘访问状态。

`171_sb2k.inc` 是 SB2K 独立分支。SB2K 的键盘扫描、鼠标协议和 DAC 逻辑不要和 BBK 的 `nes_joy.c` 鼠标逻辑混合处理。

### FDC

关键文件：

```text
app/src/main/cpp/ergo_core/nes_fdc.c
app/src/main/cpp/ergo_core/nes_fdc.h
```

FDC 负责软盘镜像的扇区级读写，并向 mapper 171 暴露软驱行为。Android 层只负责把镜像复制为普通文件并提供路径。

## 音频

### 音频源

Java 和 native 约定三个音频 source：

| source | 名称 | 用途 |
| ---: | --- | --- |
| `0` | APU | 背景音乐和普通音效 |
| `1` | LPC | D6 真人语音合成 |
| `2` | DAC | SB2K DAC 输出 |

采样率为 48 kHz mono signed 16-bit。

### BBK 音频路径

```text
APU ring + LPC ring
  -> AudioOutput.runLegacy()
  -> saturating mix
  -> single AudioTrack
```

BBK 路径只在有可读样本时写入 AudioTrack；没有样本时短暂 sleep。

### SB2K 音频路径

```text
APU ring + LPC ring + DAC ring
  -> waitForSb2kAudioPreroll()
  -> AudioOutput.runStableSb2k()
  -> fixed 960-sample chunks
  -> saturating mix
  -> single AudioTrack
```

SB2K 路径会等待约 180 ms 预缓冲，然后按固定 chunk 写入 AudioTrack，并定期输出 `nativeDebugStats()` 和 AudioTrack underrun 计数。

### LPC D6 Speech

关键文件：

```text
app/src/main/cpp/ergo_core/mapper/171.cpp
app/src/main/cpp/ergo_core/LPC_D6_SYNTH.C
app/src/main/cpp/ergo_core/LPC_D6_SYNTH.H
```

语音不是 Android TTS，也不是播放 wav/mp3。流程是：

```text
BIOS / 软件写 speech register
  -> mapper 171 speech buffer
  -> FeedLPC()
  -> lpc_d6_synth_do()
  -> sys_aux_audio_write()
  -> LPC ring
  -> Java AudioOutput
```

LPC synth 支持 BBK 和 SB2K 两种 variant。BBK preload magic 与 SB2K preload magic 不同，`LPC_STD_VARIANT_BBK` 和 `LPC_STD_VARIANT_SB2K` 不应互换。

## 输入

### 输入模式

底部输入面板有三种模式：

- `Pad`：虚拟手柄，写入 `joy1_status`。
- `Kbd`：虚拟键盘，写入 HID usage 对应的 `key_bitmap`。
- `Ptr`：虚拟鼠标，写入 `mouse_key` 和 `mouse_delta_x/y`。

物理键盘也会映射到 HID usage。手柄模式下部分方向键、WASD、Space、Shift、Tab、Enter 会映射到 joypad bit。

### BBK 键盘

BBK 虚拟键盘定义在：

```text
BBK_KEYS
BBK_KEY_ROWS
```

当前布局包含功能键、数字区、主键盘区、导航键和数字小键盘。BBK 软件通过 mapper/键盘矩阵读取按键状态。

### SB2K 键盘

SB2K 虚拟键盘定义在：

```text
SB2K_KEYS
SB2K_KEY_ROWS
```

SB2K Java 层仍然发 HID usage，但 native 的 SB2K mapper 分支会按 SB2K 的扩展键盘协议转换。不要把 BBK 的键盘矩阵规则直接套到 SB2K。

### 鼠标

鼠标分两层：

- Java 层维护 Android 触摸产生的按钮和位移。
- native 层按当前机型解释鼠标状态。

当前行为：

- 触摸模拟屏幕或触控板区域只发送 `dx/dy`，不自动点击。
- 底部虚拟鼠标按钮单独发送左/中/右键。
- 切换输入模式或返回首页会释放鼠标状态。

BBK 鼠标通过 `nes_joy.c` 的 EM84502 风格逻辑被 BIOS/软件读取。SB2K 鼠标通过 `171_sb2k.inc` 的 SB2K expad 逻辑读取。两者不要合并。

## 构建和安装

### Android Studio

1. 打开仓库根目录。
2. 等待 Gradle Sync。
3. 选择 `app`。
4. 连接 Android 设备。
5. Run。

### 命令行构建

```bash
JAVA_HOME='/Applications/Android Studio.app/Contents/jbr/Contents/Home' ./gradlew assembleDebug
```

APK 输出：

```text
app/build/outputs/apk/debug/app-debug.apk
```

安装：

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

启动：

```bash
adb shell am start -n com.garylab.bbkemulator/.MainActivity
```

常用 log：

```bash
adb logcat -d -t 200 --pid=$(adb shell pidof -s com.garylab.bbkemulator)
```

## 开发注意事项

- 不要让 UI thread 驱动模拟速度。`nativeStepFrame()` 应留在模拟线程。
- 不要直接把 APK asset 路径传给 native。先复制到 app-private storage。
- 不要用 Android TTS 替代 LPC 语音。项目需要复刻原软件的 LPC 数据和时序。
- 不要混用 BBK 和 SB2K 输入方案。Java 键盘布局、native mapper 分支、鼠标协议都要按机型区分。
- 切换机型前必须停模拟线程、停音频线程、清输入、native unload。
- APU、LPC、DAC 最终应共享一个 Android 输出时钟，避免多 AudioTrack 不同步。
- 对磁盘写入相关改动要同时考虑 dirty 状态、保存按钮、切盘提示和返回首页提示。
- SB2K 的性能/音频稳定性对 frame pacing 更敏感，相关改动要关注 `nativeDebugStats()` 和 underrun 信息。

## 核对清单

改动后建议按影响范围核对：

- Gradle 构建通过。
- APK 能安装并进入首页。
- BBK 入口能打开启动弹窗。
- SB2K 入口能打开启动弹窗。
- 弹窗按钮顺序为 `选择内置磁盘`、`外部磁盘`、`仅启动 BIOS`。
- 仅启动 BIOS 不崩溃。
- BBK 内置磁盘列表来自 `bbk-img-pack`。
- SB2K 内置磁盘列表来自 `sb2k-img-pack`。
- `.imz` 能解压并加载。
- 切换 BBK/SB2K 不残留上一台机器画面或音频。
- 磁盘 dirty 后保存按钮可见，保存后 dirty 清除。
- BBK 鼠标移动不会自动左键点击。
- 虚拟鼠标按钮能发送左/中/右键。
- BBK 和 SB2K 虚拟键盘都能独立显示正确布局。
- APU 背景音乐连续。
- LPC 语音场景有输出。
- SB2K DAC 场景有输出。
- logcat 没有 `AndroidRuntime`、`FATAL EXCEPTION` 或持续 AudioTrack 错误。

## 后续方向

- 为 BBK 和 SB2K 分别建立镜像兼容性表。
- 继续完善 SB2K LPC/DAC 听感和 underrun 数据记录。
- 评估把 Java mixer 迁移到 native mixer、AAudio 或 Oboe。
- 扩展物理键盘 HID usage、组合键和 mouse wheel。
- 为 FDC 写盘增加更明确的只读/可写状态提示。
- 为 mapper 171、FDC、LPC、输入矩阵补自动化 smoke tests。
- 评估 `SurfaceView`、`TextureView` 或 OpenGL ES texture upload，降低 UI thread 绘制压力。

## 许可证和资源说明

仓库包含 emulator core、第三方 CPU/PPU/APU 相关代码，以及 BIOS/教育软件镜像资源。继续分发前请确认代码和资源授权边界，尤其是 BIOS、`.IMG` / `.IMA` / `.imz` 镜像和第三方 emulator 组件。

本项目适合研究 Android + native emulator + 早期 6502 平台兼容层的实现。继续开发时应优先保持行为可验证、机型边界清晰、改动范围可控。
