# BBK Computer Android 开发笔记

[返回项目首页](../README.md)

本文记录 BBK、SB2K 和裕兴机型的实现。后续加入的 BBK5980 使用独立的 [65C02 模拟核心](../app/src/main/cpp/bbk5980/)，启动流程与下文的软盘机型不同。

这是一个在 Android 手机上运行步步高学习机、小霸王 SB2K 学习机、裕兴98型学习机和裕兴 VCD 内容的 native emulator 工程。项目把早期 6502/NES 风格平台的 emulator core 接入 Android，提供画面、音频、软盘/光盘镜像、键盘、鼠标、手柄、磁盘保存和多机型启动界面。

本文以当前 Android 项目为中心，说明现有代码实际做了什么、模块如何连接、后续维护时应注意哪些边界。

## 当前状态

- 当前版本：`V1.0.5`。
- 本文介绍四个机型入口：`BBK Emulator`、`SB2K`、`裕兴98型学习机` 和 `裕兴VCD`。
- BBK 使用 `assets/bbk-img-pack/`，内置 `bbk_bios10.nes`、步步高 DEMO 演示系统、8 位机课堂和 Debug 诊断盘。
- SB2K 使用 `assets/sb2k-img-pack/`，内置 `SB2K_BIOS.NES` 和 001 系统演示盘。
- 裕兴98型学习机使用 `assets/yuxing-98-pack/`，内置 `YX98.NES`。
- 裕兴 VCD 使用 `assets/yuxing-vcd-player-pack/`，内置 `YuxingVCD315.NES`；用户 `.bin` 镜像作为 VCD media 导入。
- 首次进入机型时显示说明弹窗，不再提供 `仅启动 BIOS`、`选择内置磁盘`、`外部磁盘` 三个启动按钮。
- `DISK` 是当前唯一镜像入口：可列出内置镜像，也可导入和管理用户从手机中选择的镜像。
- 用户导入镜像会复制到 app-private storage，源文件删除后不影响后续使用。
- 已移除独立 `ROM` 按钮；`.nes` 镜像仍可通过 `DISK` 导入，但禁止导入已知 BBK/SB2K BIOS 文件。
- 当前运行镜像名显示在模拟画面窗口正上方居中位置。
- native 层支持 machine 参数，BBK、SB2K、裕兴98和裕兴 VCD 可以在同一个 APK 中切换。
- 切换机型或返回首页时会停止模拟线程、停止音频线程、清空输入状态，并 native unload 当前 core。
- 支持 mapper 169 / 171、FDC、裕兴 VCDReader、键盘矩阵、鼠标、LPC D6 speech synth。
- BBK 音频混合 APU + LPC。
- SB2K 音频混合 APU + LPC + DAC，并带有独立的音频预缓冲和调度路径。
- 支持磁盘 dirty tracking、保存按钮、切盘/返回前保存提示。
- 支持虚拟键盘、虚拟鼠标、虚拟手柄、物理键盘和 USB/蓝牙手柄。
- BBK 和 SB2K 的键盘布局在 Java 层分开定义；SB2K 的底层扩展键盘/鼠标逻辑也在 mapper 171 的 SB2K 分支里独立处理。
- BBK 鼠标移动和鼠标点击已拆开：拖动只发送位移，左/中/右键由虚拟鼠标按钮发送。
- SB2K 部分 NES 游戏花屏问题已定位并修复，019、021 等镜像可进入游戏画面，游戏态标准 NES 手柄端口已恢复。
- SB2K LPC 语音炸音问题已定位并修复：LPC 解码 EOS 与硬件播放完成状态已分离，`0x4302` 不再在 PCM 尚未播放完时过早返回结束状态。
- 裕兴98快速调盘、裕兴 VCD DZ.BIN、FILE0001.BIN 等场景已通过用户实机验证。
- Debug 版本保留日志导出入口、SB2K 诊断盘、裕兴 Mapper169/VCDReader 诊断日志，便于后续继续分析兼容性问题。

## 支持机型

| 入口 | machine | asset 目录 | BIOS | 磁盘格式 | 说明 |
| --- | ---: | --- | --- | --- | --- |
| BBK Emulator | `0` | `assets/bbk-img-pack/` | `bbk_bios10.nes` | `.IMG`, `.img` | 步步高软驱一号相关软件 |
| SB2K | `1` | `assets/sb2k-img-pack/` | `SB2K_BIOS.NES` | `.ima` | 小霸王 SB2K 学习机相关软件 |
| 裕兴98型学习机 | `2` | `assets/yuxing-98-pack/` | `YX98.NES` | `.img`, `.ima` | 裕兴98/F 软盘学习机软件 |
| 裕兴VCD | `3` | `assets/yuxing-vcd-player-pack/` | `YuxingVCD315.NES` | `.bin` | 裕兴 VCD 光盘镜像，BIN 作为 VCD media 导入 |

四个入口共用 Android UI 框架、JNI bridge 和大部分 emulator core，但机型参数、BIOS、资产目录、音频策略、键盘布局、Mapper 分支和外设逻辑是分开的。维护时不要把 BBK、SB2K、裕兴98和裕兴 VCD 的输入映射、镜像路由或 BIOS 资产混为一谈。

## 版本号规划

当前发版版本：

- `versionName`: `1.0.5`
- `versionCode`: `10005`

后续发版建议采用语义化显示版本和递增整数版本码：

- `versionName`：面向用户显示，例如 `1.0.0`、`1.0.1`、`1.1.0`。
- `versionCode`：面向 Android 安装升级判断，建议使用 `major * 10000 + minor * 100 + patch`。
- 示例：`1.0.0 -> 10000`，`1.0.1 -> 10001`，`1.1.0 -> 10100`，`2.0.0 -> 20000`。

Android 升级安装只要求新的 `versionCode` 大于旧版本；`versionName` 主要用于用户可见展示。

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
- mapper 0 / 169 / 171
- FDC soft-disk image layer
- YuXing VCD media reader
- LPC D6 speech synth
- native PCM ring buffers

### 数据格式

- `.nes`：iNES ROM。BBK、SB2K、裕兴98和裕兴 VCD 的 BIOS 都以 ROM 形式加载。
- `.IMG` / `.img` / `.IMA`：软盘镜像，由 BIOS 和软件通过 FDC 访问。
- `.imz`：压缩软盘镜像，Android 层会解压首个文件为 `.img` 后再加载。
- `.bin`：裕兴 VCD 光盘镜像。裕兴 VCD 入口导入 `.bin` 时保持 `YuxingVCD315.NES` BIOS，BIN 作为 VCD media 传给 native，不作为普通 ROM 直接启动。
- PCM：48 kHz、mono、signed 16-bit。
- framebuffer：native 侧生成 ARGB8888，Java 侧写入 `Bitmap`。

### BBK 可运行镜像开发

如需使用官方开发系统，请自行准备镜像并放到本地路径

- `bbk-img/步步高开发系统BASM_EDIT_DEBUG.IMG`

该镜像包含 BBK 原始开发工具和示例资源，包括 `BASM.CMD`、`EDIT.CMD`、`DEBUG.CMD`、`XNRDEF.H`、`TSTPUTC.ASM`、`TSTTEXT.ASM`、`TSTPRTF.ASM`、`TSTKEYBD.ASM`、`TSTMENU.ASM` 及对应 `.LNK` 文件。后续开发者或 AI 生成 BBK 可运行程序时，应优先参考这些文件，而不是凭空猜测 `.CMD` 格式或系统调用约定。

已经确认的 BBK `.CMD` 基本格式：

- 文件前 2 字节为 little-endian 装载地址，例如 `00 80` 表示装载到 `$8000`。
- 后续内容为 6502 程序体，开发系统示例常用 `org $8000`。
- DOS/BIOS 入口定义集中在 `XNRDEF.H`，常用入口包括 `ROMBiosEntry equ $5800`、`FileIOEntry equ $5803`、`KeyBoardEntry equ $5809`、`DosIOEntry equ $580c`。
- 正常返回 DOS 可通过 `DosProgramReturn` 调用 `$580C`；直接控制 PPU/APU 的 demo 程序也可以常驻循环，不返回 DOS。

制作独立 BBK 启动盘时，不要修改已有源镜像。推荐流程是：

1. 只读读取 `步步高开发系统BASM_EDIT_DEBUG.IMG`，提取必要系统文件，如 `BBGDOS.SYS` 和 `COMMAND.CMD`。
   如果程序需要中文显示，应同时携带 `BBGCDOS.CMD` 和 `CCLIB16`，并在 `AUTOEXEC.BAT` 中先执行合适的中文系统参数，例如兼容性更稳的 `bbgcdos/z3`。
2. 新建 FAT12 1.44MB 镜像，写入最小启动环境、`AUTOEXEC.BAT` 和自定义 `.CMD`。
3. 将新镜像以独立文件名放入 `app/src/main/assets/bbk-img-pack/`。
4. 保留源镜像用于对照和回归，不做原地覆盖。

本仓库提供了一个可复现示例：

```bash
/Users/gary/.cache/codex-runtimes/codex-primary-runtime/dependencies/python/bin/python3 tools/make_bbk_demo_img.py \
  --variant cool \
  --out bbk-img/盖瑞演示2026_炫酷版.IMG \
  --out app/src/main/assets/bbk-img-pack/盖瑞演示2026_炫酷版.IMG \
  --preview /private/tmp/gary-demo-cool-preview.png
```

该脚本从零生成独立 FAT12 镜像，只从开发系统盘只读提取启动文件，然后写入 `AUTOEXEC.BAT` 和 `GARYDEMO.CMD`。在当前 Codex 工作环境中可使用上面的 bundled Python 运行。注意：图形类 demo 不应加载 `BBGCDOS`，应直接进入自定义 `.CMD`，在程序入口完成 PPU 显示关闭、vblank 等待、mapper/video bank 重置、palette/pattern/nametable 写入，再打开显示；中文系统适合 DOS 文本类程序，不适合作为全屏图形 demo 的前置环境。

`tools/make_bbk_demo_img.py` 支持三个演示变体：

- `--variant safe`：稳妥版，使用 BIOS/DOS 显示入口，兼容性优先。
- `--variant cool`：正式炫酷版，不加载中文系统；固化已验证的公共初始化流程，重置 mapper 171 图形状态后冗余写入 pattern table 与全部 nametable，再显示像素艺术和音乐动画。
- `--variant cool-diagnostic`：炫酷诊断版，保留橙、绿、青、红四套初始化方案循环。该版本用于后续定位 mapper 171 图形页、nametable、pattern table 或启动残留状态问题，不作为普通用户首选。

脚本生成的演示盘供本地调试使用，不随仓库分发。

## 目录结构

```text
.
├── README.md
├── build.gradle
├── settings.gradle
├── app/
│   ├── build.gradle
│   └── src/
│       ├── debug/
│       │   └── assets/
│       │       └── sb2k-img-pack/
│       │           └── *_DIAG.ima
│       └── main/
│           ├── AndroidManifest.xml
│           ├── assets/
│           │   ├── bbk-img-pack/
│           │   │   ├── bbk_bios10.nes
│           │   │   └── *.IMG / *.img
│           │   ├── sb2k-img-pack/
│           │   │   ├── SB2K_BIOS.NES
│           │   │   └── *.ima
│           │   ├── yuxing-98-pack/
│           │   │   └── YX98.NES
│           │   └── yuxing-vcd-player-pack/
│           │       └── YuxingVCD315.NES
│           ├── cpp/
│           │   ├── CMakeLists.txt
│           │   ├── native_bridge.cpp
│           │   ├── ergo/
│           │   └── ergo_core/
│           │       ├── android_nes_runtime.cpp
│           │       ├── nes_cpu.c
│           │       ├── nes_ppu.c
│           │       ├── nes_apu.c
│           │       ├── nes_fdc.c
│           │       ├── nes_mapper.c
│           │       ├── nes_joy.c
│           │       ├── mapper/169.cpp
│           │       ├── mapper/171.cpp
│           │       ├── mapper/171_sb2k.inc
│           │       ├── LPC_D6_SYNTH.C
│           │       └── vnes/
│           ├── java/com/garylab/bbkemulator/MainActivity.java
│           └── res/
├── diagnostics/
├── tools/
└── docs/
    ├── porting_plan.md
    ├── sb2k-flower-screen-postmortem.md
    ├── sb2k-flower-screen-postmortem.docx
    ├── sb2k-flower-screen-postmortem.pdf
    ├── YX98-快速调盘重启问题技术复盘.docx
    └── 裕兴VCD-DZ灰屏问题技术复盘.docx
```

## 启动流程

Android 端不直接解析软盘里的应用，也不把学习机软件转换成 Java 代码。实际流程是：Android 负责选择文件和提供平台能力，native emulator core 模拟 CPU、PPU、APU、mapper、FDC、键盘、鼠标和音频外设。

```text
MainActivity
  -> showHome()
  -> 选择 BBK Emulator / SB2K / 裕兴98型学习机 / 裕兴VCD
  -> showDeviceEmulator(profile, true)
  -> showLauncher()
  -> 点击 DISK
  -> 选择内置镜像 / 导入手机镜像 / 管理已导入镜像
  -> copyAssetToPrivateFile() 或 importUriToUserImage()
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

首页显示四个入口：

- `BBK Emulator`
- `SB2K`
- `裕兴98型学习机`
- `裕兴VCD`

点击入口后进入统一的 emulator UI，但底层会切换 `DeviceProfile`。

### 说明弹窗

每个机型第一次进入时会弹出说明弹窗。弹窗已不再承担启动动作，也不再提供 `选择内置磁盘`、`外部磁盘`、`仅启动 BIOS` 三个按钮。用户关闭说明后，通过顶部 `DISK` 入口选择或导入镜像。

弹窗支持点击外部区域关闭，也支持点击弹窗内容区域关闭。

### 顶部工具栏

- `DISK`：打开当前机型镜像库，菜单首位提供 `导入手机镜像...` 和 `管理已导入镜像...`，下方显示内置镜像和用户镜像。
- 软驱指示灯：显示软驱访问状态，绿色方形灯表示读写活动。
- 保存按钮：当前磁盘 dirty 时显示，可手动保存镜像。
- 模式按钮：在 `Pad` / `Kbd` / `Ptr` 三种输入模式间切换。
- 当前镜像名：显示在模拟画面窗口正上方居中位置。

### 画面和安全区

应用固定竖屏，使用 `WindowInsets` 和 `DisplayCutout` 处理挖孔、摄像头、底部导航条和圆角屏。模拟画面通过 `EmulatorView` 显示，底部输入面板通过 `GamepadView` 绘制。

BBK、裕兴98和裕兴 VCD 使用 handler 每 20 ms 刷新画面和指示灯。SB2K 使用 `Choreographer` 只在 native frame serial 变化时刷新画面，并降低指示灯/dirty 状态查询频率。

## 软盘和文件

### 内置磁盘

商业镜像请放在本地的 `bbk-img/`、`sb2k-img/` 等目录，通过 `DISK` 导入。Git 会忽略这些目录以及新增的 `.img`、`.ima`、`.imz` 文件。放入下列资源目录的额外镜像也会被 Git 忽略，但仍会打包进本机构建的 APK。

`showDiskPicker()` 会枚举当前机型的 asset 目录：

```text
BBK:  app/src/main/assets/bbk-img-pack/
SB2K: app/src/main/assets/sb2k-img-pack/
YX98: app/src/main/assets/yuxing-98-pack/
VCD:  app/src/main/assets/yuxing-vcd-player-pack/
```

只列出以下格式：

```text
.img
.ima
.imz
.bin
```

裕兴 VCD 入口只接受 `.bin` 用户镜像；其他机型接受 `.nes`、`.img`、`.ima`、`.imz`。

选择内置镜像后，Java 层会把 BIOS 和磁盘复制到 app-private storage：

```text
files/bundled/<assetDir>/
```

native core 只接收普通文件路径，不直接读取 APK asset。

### 用户导入镜像

用户镜像通过 `DISK` 菜单首位的 `导入手机镜像...` 进入 Android Storage Access Framework 选择。Java 层读取 `content://` URI 后复制到：

```text
files/user-disks/<assetDir>/
```

其中 `<assetDir>` 对应当前机型，例如 `bbk-img-pack`、`sb2k-img-pack`、`yuxing-98-pack` 或 `yuxing-vcd-player-pack`。复制完成后再把路径传给 native。这样可以避开 scoped storage 对 native 文件访问的限制，也能保证用户删除手机上的源文件后，已经导入的镜像仍可继续使用。

导入规则：

- 支持 `.nes`、`.img`、`.ima`、`.imz`。
- `.nes` 如果是 iNES ROM，会按 ROM 路径加载；`.img` / `.ima` / `.imz` 会按磁盘镜像加载并配合当前机型 BIOS。
- 裕兴 VCD 入口仅支持 `.bin`；导入后固定使用 `YuxingVCD315.NES` 启动，`.bin` 作为 VCD media 交给 Mapper169/VCDReader。
- 用户导入文件名如果与内置镜像或已导入镜像冲突，会弹窗提示并拒绝导入，要求用户先改名。
- 已知 BBK/SB2K BIOS 文件不允许作为用户镜像导入。
- `管理已导入镜像...` 可删除用户导入的镜像，不影响 APK 内置镜像。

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

### Mapper 169

关键文件：

```text
app/src/main/cpp/ergo_core/mapper/169.cpp
```

`169.cpp` 是裕兴98和裕兴 VCD 的核心兼容层。它负责：

- 裕兴98软驱/FDC 读写、快速调盘和 `$6000-$7FFF` 程序装载监视。
- 裕兴键盘、鼠标、Mapper169 PRG/CHR/VRAM bank 切换。
- 裕兴 VCD `YuxingVCD315.NES` BIOS 状态、`0x5002` VCD 模式判断和 `.bin` media 读取。
- VCDReader 的 `4016/4017/4207` 命令、数据和键盘握手。

裕兴 VCD 的 `.bin` 导入要保持 BIOS+media 路径：Android 层传入 `romPath=YuxingVCD315.NES`、`diskPath=<用户BIN>`，native 层由 Mapper169 加载 VCD media。不要把普通用户导入的 DZ.BIN 这类文件直接当 CDV ROM 启动，否则会偏离 PC 版在 VCD BIOS 下的导入行为。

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

SB2K 的 LPC 状态端口需要特别注意：`lpc_eos` 只表示 LPC 解码器读到当前语音段结尾，不等同于真实播放完成。当前实现使用独立的 `lpc_status_end` 表示硬件可见的结束状态，只有在 `sys_aux_audio_drain()` 确认 speech PCM ring buffer 排空后，`0x4302` 才会返回结束位。这样可以避免软件在上一段语音仍在播放时继续推进下一段 LPC 数据，从而解决 DC036 等镜像中“开头正常、中段炸音、末尾偶尔恢复”的问题。

## 输入

### 输入模式

底部输入面板有三种模式：

- `Pad`：虚拟手柄，写入 `joy1_status`。
- `Kbd`：虚拟键盘，写入 HID usage 对应的 `key_bitmap`。
- `Ptr`：虚拟鼠标，写入 `mouse_key` 和 `mouse_delta_x/y`。

物理键盘也会映射到 HID usage。手柄模式下部分方向键、WASD、Space、Shift、Tab、Enter 会映射到 joypad bit。

USB/蓝牙手柄通过 Android `KeyEvent` / `MotionEvent` 输入链路接入，方向键、摇杆/帽开关和常见按钮会映射到标准 NES joypad bit。SB2K BIOS/电脑态仍使用扩展键盘/鼠标协议；当 SB2K BIOS 进入 RAM boot / 游戏态后，会放行标准 NES `4016/4017` 手柄端口，确保 NES 游戏可以读取虚拟手柄和外接手柄。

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

## Debug 诊断

Debug 版本保留低噪声诊断能力：

- Home 页底部提供日志入口，可进入 Debug 日志界面。
- Debug 日志可导出到用户手机存储，便于远程分析。
- native `sysprintf()` 关键日志会写入 Debug 日志。
- `nativeDebugStats()` 会输出 `apu/lpc/dac` ring buffer、AudioTrack underrun、`lpc_fifo{eos,end}` 和 `sb2k_lpc` 状态端口统计，用于继续诊断 LPC、DAC、APU 混音和外设状态问题。
- Debug assets 保留 SB2K 诊断盘，用于定位 PPU、CHR、IRQ、PRG bank、RAM boot 等问题。
- 裕兴 VCD Debug 日志会记录 VCDReader `cmd15/cmdA5`、`4016/4017` 和 PPU 状态，便于继续定位灰屏、黑屏或光盘 media 握手问题；这些日志不进入 Release。

已完成的 SB2K 花屏专项复盘见：

- [SB2K NES 游戏花屏问题专项技术分析复盘报告](sb2k-flower-screen-postmortem.md)
- [SB2K NES 游戏花屏问题专项技术分析复盘报告 Word](sb2k-flower-screen-postmortem.docx)
- [SB2K NES 游戏花屏问题专项技术分析复盘报告 PDF](sb2k-flower-screen-postmortem.pdf)

已完成的 SB2K LPC 语音专项复盘见：

- [SB2K LPC 语音炸音问题专项技术复盘 Word](SB2K-LPC语音炸音问题专项技术复盘.docx)

已完成的裕兴专项复盘见：

- [YX98 快速调盘重启问题技术复盘 Word](YX98-快速调盘重启问题技术复盘.docx)
- [裕兴 VCD DZ 灰屏问题技术复盘 Word](裕兴VCD-DZ灰屏问题技术复盘.docx)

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
JAVA_HOME='/Applications/Android Studio.app/Contents/jbr/Contents/Home' ./gradlew assembleRelease
```

APK 输出：

```text
app/build/outputs/apk/debug/app-debug.apk
app/build/outputs/apk/release/app-release.apk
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

### Release 签名

Release 签名配置由 `app/build.gradle` 读取：

```text
private/release-signing/keystore.properties
```

本仓库只跟踪恢复说明和模板：

```text
private/release-signing/README_FOR_NEW_COMPUTER_AI.md
private/release-signing/keystore.properties.example
```

真实 `bbk-release.jks` 和真实 `keystore.properties` 必须保持本地私有，不提交到 Git。新机器上使用用户保存的 `bbk-release-signing-transfer-YYYYMMDD.zip` 在仓库根目录解压，保持 `private/release-signing/` 相对路径不变，然后运行 `./gradlew assembleRelease`。构建完成后建议执行：

```bash
JAVA_HOME='/Applications/Android Studio.app/Contents/jbr/Contents/Home' \
  /Users/liguangyu/Library/Android/sdk/build-tools/36.0.0/apksigner verify --verbose \
  app/build/outputs/apk/release/app-release.apk
```

## 开发注意事项

- 不要让 UI thread 驱动模拟速度。`nativeStepFrame()` 应留在模拟线程。
- 不要直接把 APK asset 路径传给 native。先复制到 app-private storage。
- 不要用 Android TTS 替代 LPC 语音。项目需要复刻原软件的 LPC 数据和时序。
- 不要混用 BBK 和 SB2K 输入方案。Java 键盘布局、native mapper 分支、鼠标协议都要按机型区分。
- 不要混用裕兴98和裕兴 VCD 资产或变量命名。裕兴98使用 `YX98.NES`、`yuxing-98-pack`、`YX` 目录；裕兴 VCD 使用 `YuxingVCD315.NES`、`yuxing-vcd-player-pack`、`YX-VCD` 目录。
- 裕兴 VCD 用户 `.bin` 导入应走 BIOS+media，不要默认 direct CDV ROM。特殊 direct/spbin 场景如果未来需要支持，应新增明确入口或白名单。
- 切换机型前必须停模拟线程、停音频线程、清输入、native unload。
- APU、LPC、DAC 最终应共享一个 Android 输出时钟，避免多 AudioTrack 不同步。
- SB2K LPC 结束位必须以“播放缓冲排空”为准，不能直接把解码器 EOS 暴露给 `0x4302` 状态端口。
- 对磁盘写入相关改动要同时考虑 dirty 状态、保存按钮、切盘提示和返回首页提示。
- SB2K 的性能/音频稳定性对 frame pacing 更敏感，相关改动要关注 `nativeDebugStats()` 和 underrun 信息。

## 核对清单

改动后建议按影响范围核对：

- Gradle 构建通过。
- APK 能安装并进入首页。
- BBK 入口能打开说明弹窗并进入模拟器界面。
- SB2K 入口能打开说明弹窗并进入模拟器界面。
- 裕兴98型学习机入口能打开说明弹窗并进入模拟器界面。
- 裕兴 VCD 入口能进入 `YuxingVCD315.NES` BIOS 欢迎界面等待。
- 说明弹窗不再显示 `选择内置磁盘`、`外部磁盘`、`仅启动 BIOS` 三个按钮。
- BBK 内置磁盘列表来自 `bbk-img-pack`。
- SB2K 内置磁盘列表来自 `sb2k-img-pack`。
- 裕兴98内置镜像列表来自 `yuxing-98-pack`。
- 裕兴 VCD 用户导入目录为 `/sdcard/6502-Emulator/YX-VCD`，只接受 `.bin`。
- `DISK` 菜单首位显示 `导入手机镜像...` 和 `管理已导入镜像...`。
- 导入镜像保存到 `files/user-disks/<assetDir>/`，源文件删除后仍可加载。
- 同名镜像冲突会拒绝导入并提示用户改名。
- 已知 BBK/SB2K BIOS 不允许作为用户镜像导入。
- 裕兴98快速调盘可运行已验证镜像，不回到启动动画。
- 裕兴 VCD 导入 DZ.BIN、FILE0001.BIN 后可运行。
- `.imz` 能解压并加载。
- 切换 BBK/SB2K/裕兴98/裕兴 VCD 不残留上一台机器画面或音频。
- 当前镜像名显示在模拟画面窗口正上方。
- 磁盘 dirty 后保存按钮可见，保存后 dirty 清除。
- BBK 鼠标移动不会自动左键点击。
- 虚拟鼠标按钮能发送左/中/右键。
- BBK、SB2K、裕兴98和裕兴 VCD 虚拟键盘都能独立显示正确布局。
- SB2K 019、021 等 NES 游戏镜像可进入游戏画面。
- SB2K 游戏态虚拟手柄和 USB/蓝牙手柄可用。
- Debug 版本日志入口可打开并导出日志。
- Release APK 使用本地 `private/release-signing` 签名材料打包，并通过 `apksigner verify`。
- APU 背景音乐连续。
- LPC 语音场景有输出。
- SB2K 连续 LPC 语音场景无中段炸音，Debug 日志中 `lpc_fifo` 的 `end` 不应早于 speech PCM ring buffer 排空。
- SB2K DAC 场景有输出。
- logcat 没有 `AndroidRuntime`、`FATAL EXCEPTION` 或持续 AudioTrack 错误。

## 后续方向

- 为 BBK、SB2K、裕兴98和裕兴 VCD 分别建立镜像兼容性表。
- 持续补充 SB2K NES 游戏兼容性记录，优先覆盖 019、021 之外的游戏镜像。
- 继续完善 SB2K LPC/DAC 听感和 underrun 数据记录。
- 评估把 Java mixer 迁移到 native mixer、AAudio 或 Oboe。
- 扩展物理键盘 HID usage、组合键和 mouse wheel。
- 为 FDC 写盘增加更明确的只读/可写状态提示。
- 为 mapper 171、FDC、LPC、输入矩阵补自动化 smoke tests。
- 评估 `SurfaceView`、`TextureView` 或 OpenGL ES texture upload，降低 UI thread 绘制压力。

## 许可证和资源说明

仓库包含模拟器核心、第三方 CPU/PPU/APU 相关代码、BIOS、启动演示盘和项目自制的教学与诊断资源。继续分发前请确认代码和资源授权边界，尤其是 BIOS、`.IMG` / `.IMA` / `.imz` 镜像和第三方 emulator 组件。

本项目适合研究 Android + native emulator + 早期 6502 平台兼容层的实现。继续开发时应优先保持行为可验证、机型边界清晰、改动范围可控。
