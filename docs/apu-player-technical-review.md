# APU Player 实现技术复盘报告

## 背景与目标

APU Player 是 Tools 入口下的独立音频工具，不属于主模拟器运行链路。它的目标是让用户在不启动 BBK/SB2K/裕兴等主模拟器核心的情况下，扫描 `/sdcard/6502-Emulator` 下的音乐资源，并以 8bit 复古播放器形式播放原始 APU 声音。

本阶段优先目标是：

1. 让 BBK 镜像音乐可以从真实 SD 卡目录扫描、识别、播放。
2. 增加 NSF 文件播放支持。
3. 提供 P1、P2、TRI、NOI 四通道实时波形和基础音高/噪声状态显示。
4. 保证 Tools 播放器完全独立，不影响任何主模拟器功能。

## 功能边界

APU Player 当前明确遵守以下边界：

- 进入 Tools 或 APU Player 时会停止主模拟器运行。
- BBK IMG 音乐播放使用 Tools 专用 `bbk_img_music_engine.cpp`。
- NSF 播放使用 Tools 专用 `nsf_engine.cpp`。
- Java 层只通过 JNI 调用 Tools 专用引擎，不借用 `android_nes_runtime.cpp` 的主模拟器 audio/frame/input 运行循环。
- Release 版本不会暴露 Debug 专用入口；APU Player 是正式 Tools 功能，不依赖 Debug 入口。

这条边界非常重要：APU Player 可以消耗更多资源追求视觉效果，但不能改变主模拟器的启动、换盘、输入、打印、LPC、FDC、mapper 等行为。

## 目录与扫描机制

当前扫描范围：

- BBK 音乐：优先扫描 `/sdcard/6502-Emulator/BBK` 下的 `.img` / `.ima` / `.imz`。
- NSF 音乐：扫描 `/sdcard/6502-Emulator` 下所有目录中的 `.nsf`，并自动创建 `/sdcard/6502-Emulator/NSF`。
- NES：目前只作为候选识别，不自动生成可播放曲目。

扫描机制做了缓存：

- 使用目录文件指纹判断本次扫描范围是否与上一次一致。
- 如果目录结构和候选文件未变化，直接读取 `apu-cache/apu-player.json`，减少反复扫描成本。
- 缓存只记录扫描结果，不把用户镜像复制进 APK，也不把 SD 卡镜像打包。

## BBK IMG 音乐识别

BBK 镜像音乐分两类处理：

1. 已知 BBK profile：
   - 根据镜像内 loader、对象映射、曲目表和声部表识别曲目。
   - 使用 Tools 6502/APU 引擎加载对应音乐程序。

2. 通用 BBK CMD 宿主程序：
   - 不再把 `MUSIC.CMD`、`INSTALL.CMD` 这类驱动安装器直接误判为曲目。
   - 改为查找真正会安装 APU tick routine 的宿主程序入口。
   - 对候选曲目做 sustained probe，要求在一段时间窗口内持续产生 APU 写入和可听输出。

持续发声验证用于减少“点进去只有啪一声或完全无声”的误报。它会牺牲一部分扫描时间，但能显著减少无效曲目进入可播放列表。

## NSF 播放实现

NSF engine 当前实现：

- 解析 NSF header：曲目数、起始曲目、load/init/play 地址、region、bank switch、扩展音源标记。
- 建立独立 6502 内存空间。
- 按 NSF 规范执行 init/play routine。
- 支持标准 2A03 的 P1、P2、TRI、NOI、DMC 基础输出。
- 暂不支持 VRC6、VRC7、FDS、MMC5、Namco 106、Sunsoft FME-07 等扩展音源播放。

当前 NSF 声音优化：

- 对混音输出加入 soft limiter，降低爆音风险。
- 调整标准 2A03 声道增益，让声音更干净。
- 保留各通道独立 waveform telemetry，便于 UI 显示。

## 波形与可视化

APU Player 下方绘制 P1、P2、TRI、NOI 四条通道：

- P1/P2：显示 pulse timer 转换出的音名，例如 `C4`、`D#5`。
- TRI：使用 triangle timer 按 `CPU / (32 * (timer + 1))` 转换音名。
- NOI：噪声通道不是稳定西方音高，因此显示噪声模式和周期索引，例如 `L03`、`S03`。
- 波形主体居中显示，左右保留对称列；左侧是声道名，右侧是音高/噪声状态或 `MUTE`。
- NOI 使用更长时间窗口，让噪声变化不那么局部。

轨道静音：

- bit0=P1，bit1=P2，bit2=TRI，bit3=NOI。
- 点击任意轨道切换静音，再次点击恢复。
- 静音只屏蔽混音输出，不破坏引擎内部 tick、寄存器状态和 telemetry。
- 静音状态下右侧只显示 `MUTE`，不显示动态音高/噪声状态，避免视觉误导。

## Native/JNI 结构

新增独立 native 能力：

- `bbk_nsf_read_apu_telemetry`
- `bbk_nsf_set_muted_channels`
- `bbk_bbk_img_music_read_apu_telemetry`
- `bbk_bbk_img_music_set_muted_channels`

JNI 对应暴露给 `MainActivity`，用于：

- 读取四通道音高/噪声状态。
- 设置四通道静音 mask。
- 读取四通道真实 waveform 数据。

主模拟器使用的 `nativeReadAudio`、主 frame loop、主输入路径不依赖这些接口。

## FCEUX 对标状态

已读取 FCEUX 当前 master 的相关资料：

- `src/nsf.cpp`
- `src/nsf.h`
- `documentation/tech/nsfspec.txt`
- `web/help/CodeDataLogger.html`

结论：

- 当前 FCEUX master 中没有搜索到 `NSFRip()` 同名函数。
- `src/nsf.cpp` 主要是 NSF 播放器核心，不是用户描述的一键 Rip 实现。
- FCEUX 的 Code/Data Logger 文档明确说明 CDL 能辅助识别 ROM 中代码、数据、PCM 数据，并可用于 stripped ROM / stripped NSF 相关工作。
- NSF spec 明确了 NSF header、load/init/play、bank switch、扩展音源等规范。

因此，后续 NES 自动解析必须采用 clean-room 方式实现：参考公开规范和可观察行为，不复制 GPL 源码。

## clean-room NES 自动解析路线

下一阶段建议按渐进方式推进：

1. NES 候选解析增强：
   - 解析 iNES / NES 2.0 header。
   - 识别 PRG/CHR、mapper、trainer、battery、mirroring。
   - 过滤 BIOS、备份文件和明显非游戏文件。

2. Tools 专用 NES trace runner：
   - 独立加载 NES PRG，不启动主模拟器。
   - 运行 6502 CPU 和基础 mapper。
   - 监控 `$4000-$4017` APU 写入。
   - 记录触发 APU 写入前后的 PC、调用栈、NMI/IRQ 节奏。

3. Init/Play 候选定位：
   - 用 APU 写入密度定位播放循环候选。
   - 根据换曲/初始化行为识别 init 候选。
   - 对候选执行 sustained probe，避免只响一下的误报。

4. NSF 生成：
   - 根据访问过的 PRG 区域、DPCM 数据和 bank 使用情况生成 NSF header。
   - 先支持 NROM / UxROM / CNROM / MMC1 / MMC3 等常见 mapper 的基础场景。
   - 暂不承诺扩展音源完整支持。

5. 接入 APU Player：
   - 生成临时 NSF 或内存 NSF descriptor。
   - 交给现有 NSF engine 播放。
   - NES 类目从“候选”升级为“可生成曲目”。

## 已知限制

- BBK 通用曲目仍可能存在个别镜像入口依赖特殊 BIOS/外设状态，当前 sustained probe 会优先避免误报，而不是冒进标记可播放。
- NSF 扩展音源暂不支持播放。
- NES 自动 Rip 还未实现，当前 `.nes` 只显示候选，不生成可播放曲目。
- 波形渲染为视觉优先，持续播放时资源消耗高于普通静态 UI。

## 验证记录

已执行：

- `git diff --check`
- `./gradlew assembleDebug`
- `./gradlew assembleRelease`

上述验证说明当前 Java、JNI、C++、Debug/Release 构建链路可通过。实际音色、曲目完整性和设备端扫描结果仍需继续以真机 SD 卡文件为准。

## 后续建议

1. 先稳定 BBK IMG 和 NSF 两条已可播放链路。
2. 在 clean-room NES trace runner 完成前，不把 NES 标记为可播放。
3. NES 自动解析采用分阶段可验证策略，不承诺一次覆盖所有 mapper。
4. 每新增 mapper 或 Rip 策略，都应保留“不影响主模拟器”的边界测试。
