# SB2K NES 游戏花屏问题专项技术分析复盘报告

日期：2026-05-28  
项目：BBK Computer Android  
问题范围：小霸王 SB2K 入口下部分 `.ima` 镜像中的 NES 游戏启动后花屏、灰屏、卡死，以及进入游戏后手柄无响应。

## 结论摘要

本次问题不是单纯的磁盘读取错误，也不是某一个镜像损坏。根因集中在 SB2K 从 BIOS/UM6576 模式切换到游戏运行态时，模拟器没有完全复刻参考实现的模式切换流程。

正确路径是：当 SB2K BIOS 向 `$4301` 写入 `0x55` 后，机器进入 RAM boot / 游戏态。此时需要切换为标准 NES 运行态，重置 CPU，切换到标准 PPU 渲染器，同时保留 UM6576 的调色板写入差异。原实现仍停留在 UM6576 PPU 分发路径，且缺少 CPU reset 和标准手柄端口恢复，因此部分游戏出现花屏、灰屏、卡死，最后即使画面正常后手柄仍无法使用。

最终修复后：

- `002_WPS文字处理_随机赠送.ima` 保持正常。
- `019_热血格斗_热血排球.ima` 能进入游戏画面。
- `021_古巴战士_科幻兔宝宝.ima` 能进入游戏画面。
- SB2K 游戏态虚拟手柄可用。
- SB2K 游戏态 USB 手柄通过现有 Android gamepad 输入链路可用。

## 用户可见现象

用户先后反馈了几类现象：

- 部分 SB2K 学习软件正常，部分 NES 游戏镜像花屏。
- 019、021 等游戏在不同修复尝试中出现过花屏、灰屏、黑屏、卡死在加载界面等不同表现。
- 花屏主要集中在部分 NES 游戏镜像，学习软件暂未发现同类问题。
- 在画面修复后，游戏手柄按键无响应。
- 视频显示区域偶尔出现顶部灰边，需要确认是否是镜像问题或渲染/布局问题。

这些现象说明问题不在 Android UI 贴图本身，而在 SB2K BIOS 进入游戏态后的 CPU/PPU/mapper/input 状态转换。

## 关键诊断材料

本次排查使用了三类材料：

1. 用户导出的 Debug 日志  
   日志由 Debug 版本内置日志入口导出，包含 APP 层加载过程、native 层 FDC、SB2K mapper、PPU/CPU 关键状态。

2. 自制 SB2K 诊断盘  
   诊断盘用于在模拟器内部运行最小化测试程序，验证 PPU、CHR、NMI/IRQ、PRG bank 等路径。相关资产保留在 Debug assets 和 `diagnostics/` 目录，后续可继续复用。

3. 可正常运行 019/021 的参考模拟器  
   用户提供路径：

```text
/Users/gary/Downloads/vnes_FD1_SB2K_B18b
```

参考实现是最终定位的关键。它证明 019/021 镜像本身可运行，也提供了 `$4301=0x55` 后的正确状态切换行为。

## 参考实现中的关键行为

参考模拟器 `MapperSB2K.cpp` 在 `$4301=0x55` 时执行的核心动作可归纳为：

```text
nMode6576 = 0
m_bRamBoot = TRUE
清除 C3 IRQ 状态
重置键盘、IO、DAC 等 SB2K 外设状态
nes->pad->SetExController(PAD::EXCONTROLLER_NONE)
nes->SetVariant(NES::NESVARIANT_STD)
nes->ppu->SetVariant(PPU::PPUVARIANT_UM6576)
```

其中最重要的不是单个 flag，而是组合语义：

- `NESVARIANT_STD`：切回标准 NES CPU/PPU 运行态。
- `PPUVARIANT_UM6576`：标准 PPU 渲染器继续使用 UM6576 特有的 palette 写入规则。
- `SetExController(NONE)`：离开 SB2K 扩展键盘/鼠标控制器，让游戏回到标准 NES 手柄端口。
- `SetVariant(NESVARIANT_STD)` 内部会重建/重置 CPU 与 PPU 状态。

## 原实现问题

排查过程中确认原实现存在三个主要差异。

### 1. RAM boot 后仍使用 UM6576 PPU 分发路径

原实现把 SB2K BIOS/电脑态使用的 UM6576 PPU 路径继续带入游戏态。对于部分学习软件，这不会立刻暴露；但 019/021 等 NES 游戏依赖标准 PPU 的 scroll、name table、sprite/background 渲染路径，于是出现花屏或灰屏。

### 2. RAM boot 后缺少 CPU reset

参考实现切换到标准 NES variant 时会重置 CPU。原实现只调整了一部分 mapper/PPU 状态，CPU 仍沿着切换前的现场继续跑，导致 PC、IRQ、PPU 时序和 PRG bank 状态容易落入非预期路径。

### 3. 游戏态仍屏蔽标准手柄端口

为了 SB2K 电脑态的扩展键盘/鼠标协议，原实现中 SB2K 模式会屏蔽标准 NES `4016/4017` 手柄端口。画面修好后，游戏态仍然被这个屏蔽逻辑影响，因此虚拟手柄和 USB 手柄都写入了 `joy1_status`，但游戏读不到。

## 曾验证但最终排除的方向

以下方向在排查中提供过线索，但不是最终根因：

- 单纯调整 BIOS 是否参与后续运行：现象有变化，但无法解释所有花屏/灰屏。
- 强制清空 `vbank`：可能改变画面，但与参考实现不一致，且不能稳定解决。
- FDC 扇区读取：日志显示镜像读取链路基本正常，问题发生在进入 RAM boot 后。
- 顶部灰边：更接近画面内容/布局/采样诊断问题，不是 019/021 花屏的主因。
- 单独修改 Dendy HDrawCycles：参考实现确实使用 `1024`，但这是全局时序改动，风险较大，本次没有作为最终修复入口。

## 最终修复方案

### 1. 标准 PPU + UM6576 palette

在 PPU dispatch 中增加 SB2K 游戏态切换入口：

```text
VPPU_SwitchToStdFromUMState()
```

其语义为：

- 设置 PPU dispatch 为标准 PPU。
- 重置标准 PPU。
- 标准 PPU 内部记录 `VPPU_VARIANT_UM6576`，用于 palette 写入差异。

标准 PPU 的 `$3F00` palette 写入逻辑增加 UM6576 特例：

- UM6576 palette 模式下，background palette 和 sprite palette 按 `vaddr & 0x10` 分开写。
- 标准 NES 模式下，继续保留原本的 universal background mirroring 行为。

### 2. RAM boot 时执行 CPU reset

在 SB2K mapper 的 `$4301=0x55` 路径中：

- `mode6576 = 0`
- `ram_boot = 1`
- 清除 C3 IRQ 状态
- 重置 SB2K 外设寄存器
- 切换 PPU 到标准渲染器 + UM6576 palette
- 执行 `cpu6502_reset()`

这与参考模拟器 `nes->SetVariant(NES::NESVARIANT_STD)` 的副作用保持一致。

### 3. 游戏态放行标准 NES 手柄

新增 SB2K 游戏态输入开关：

```text
sb2k_std_joy_enabled
```

语义：

- SB2K BIOS/电脑态：仍屏蔽标准 `4016/4017`，保留扩展键盘/鼠标协议。
- SB2K RAM boot/游戏态：放行标准 NES `4016/4017` 手柄读取。

这样 Android 现有输入链路无需重做：

```text
虚拟手柄 / USB 手柄
  -> MainActivity joypadMask
  -> nativeSetJoypad()
  -> joy1_status
  -> Joy_Read4016()
  -> 游戏读取 A/B/Select/Start/方向键
```

### 4. PRG/CHR bank 行为保持参考兼容

SB2K C3/MMC3 风格 bank 映射保留在 mapper 内部统一计算。关键原则：

- 不强制清空 RAM boot 前的 `vbank`。
- PRG fixed bank 与 switchable bank 按参考实现语义映射。
- CHR bank 在游戏态按 C3 寄存器映射到对应 EVRAM。

## 当前保留的诊断能力

Debug 版本保留以下诊断能力，便于后续远程协助：

- APP 层 Debug 日志文件。
- Debug 日志入口，可导出到用户手机存储。
- native `sysprintf()` 写入 Debug 日志。
- FDC 加载/越界等关键日志。
- SB2K RAM boot 关键转场日志。
- 自制 SB2K 诊断盘资源。

建议清理掉已经完成使命的高频噪声日志，例如逐帧 CHR 签名、FDC 每扇区 read/write 洪水日志、顶部像素行周期采样日志。它们适合专项排查，不适合长期默认开启。

## 验证结果

已完成验证：

- Debug 构建通过。
- Release 构建通过。
- Debug APK 可安装到真机。
- `002_WPS文字处理_随机赠送.ima` 正常。
- `019_热血格斗_热血排球.ima` 可进入游戏画面。
- `021_古巴战士_科幻兔宝宝.ima` 可进入游戏画面。
- SB2K 游戏态虚拟手柄可用。
- SB2K 游戏态 USB 手柄可用。

## 影响范围和风险

影响范围：

- SB2K mapper 171 分支。
- SB2K RAM boot 后的 PPU/CPU/input 状态。
- 标准 PPU palette 写入逻辑新增 UM6576 特例。

未触碰或应避免误改的范围：

- BBK 电脑态输入矩阵。
- SB2K BIOS/电脑态扩展键盘和鼠标协议。
- Android UI 的常规渲染线程。
- 全局 CPU/PPU timing。
- Dendy HDrawCycles。

残余风险：

- 个别 SB2K 游戏可能依赖更细的 C3 IRQ 或 timing 行为，后续仍需用兼容性表逐项记录。
- 如果再次开启高频诊断日志，可能影响 Debug 运行性能和日志体积。
- Release 版本应避免保留噪声级诊断，但核心修复必须保留。

## 维护建议

1. 建立 SB2K 镜像兼容性表，记录学习软件和游戏软件分别的运行状态。
2. 保留 Debug 日志入口，但放在 Home 页底部不显眼位置。
3. 保留诊断盘，后续遇到 PPU/IRQ/bank 问题时优先复用。
4. 不要再把 SB2K BIOS/电脑态的 UM6576 PPU 路径直接带入 NES 游戏态。
5. 不要把 SB2K 电脑态扩展键盘/鼠标逻辑和游戏态标准手柄逻辑混在一起。
6. 全局 timing 改动必须单独验证，不应和 mapper/PPU 修复混做。

## 相关文件

```text
app/src/main/cpp/ergo_core/mapper/171_sb2k.inc
app/src/main/cpp/ergo_core/nes_joy.c
app/src/main/cpp/ergo_core/vnes/ppu_dispatch.c
app/src/main/cpp/ergo_core/vnes/ppu_vnes.c
app/src/main/cpp/ergo_core/vnes/ppu_vnes.h
app/src/main/cpp/ergo_core/android_nes_runtime.cpp
app/src/main/java/com/garylab/bbkemulator/MainActivity.java
app/src/debug/assets/sb2k-img-pack/
diagnostics/
tools/
```

