# NES APU Rip 回归矩阵

本矩阵用于 APU Player 的 NES 自动提取回归验证。样本来自本地裕兴 VCD 集合，仅作为开发期输入，不打包进 APK。

## 固定样本

| 样本 | Mapper | 目标 | 当前结果 |
| --- | ---: | --- | --- |
| 碟片三 2/三 动作类/忍者神龟.nes | 1 | MMC1 Play 定位 | 可生成并出声 |
| 碟片一/二 枪战类/赤色要塞.nes | 2 | UNROM 脏头修复、多曲目 profile | 可生成并出声，41 tracks |
| 碟片三 2/二 冒险类/异域诛魂.nes | 3 | CNROM Frame Play 定位 | 可生成并出声 |
| 碟片三 2/二 冒险类/星之卡比(星之泉精灵物语).nes | 4 | MMC3 bank restore 与 wrapper 布局 | 可生成并出声 |
| 碟片三 2/二 冒险类/传说骑士.nes | 7 | AxROM bank restore 与 wrapper 布局 | 可生成并出声 |
| 碟片一/一 射击类/机动战士高达Z.nes | 66 | GxROM 表驱动识别 | 当前生成后静音，扫描端会过滤为不可播放 |
| 碟片三 2/五 故事类/METAL SLADER GLORY.nes | 5 | MMC5 待支持 | 暂不生成 |

## 验收规则

- 生成 NSF 后必须经过独立 NSF engine probe。
- probe 至少读取 0.2 秒音频，且峰值和活跃样本数达到阈值，才允许在 APU Player 中标记为可播放。
- BBK 音乐扫描仍然只允许使用 `/sdcard/6502-Emulator/BBK`。
- NES/NSF 搜索范围为 `/sdcard/6502-Emulator`，不影响主模拟器核心。

## 2026-06-03 抽样结果

| Mapper | 抽样通过 | 备注 |
| ---: | ---: | --- |
| 0 | 0/3 | 多数仅识别到线索或静音，依赖 probe 过滤 |
| 1 | 0/3 | 随机样本未通过；固定样本忍者神龟通过 |
| 2 | 1/3 | 赤色要塞 profile 通过 |
| 3 | 3/3 | CNROM frame Play 修复有效 |
| 4 | 2/3 | MMC3 wrapper 布局修复有效 |
| 7 | 3/3 | AxROM wrapper 布局修复有效 |
| 66 | 1/3 | 部分 GxROM 为表更新+APU flush 分离驱动，失败项由 probe 过滤 |
