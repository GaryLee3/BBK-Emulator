# BBK/SB2K 镜像诊断报告

本报告由 `tools/img_diag.py` 生成，用于辅助判断 `.img/.ima/.nes` 镜像结构、FAT12 文件、NES 头和 SB2K/C3 mapper 静态线索。


## SB2K_DIAG.ima

- 路径：`diagnostics/SB2K_DIAG.ima`
- 类型：FAT12 软盘镜像，1.44MB 3.5-inch floppy
- 大小：1.41 MB (1474560 bytes)
- SHA1：`271e9269b6aa`
- 原始镜像 iNES 头：无

### FAT12/BPB

- 卷标：`SB2K DIAG`，文件系统：`FAT12`
- 几何：512 B/sector, 1 sector/cluster, 2880 sectors, 2 heads, 18 sectors/track
- FAT：2 份，每份 9 sectors；root entries=224
- 数据区：offset=`0x4200`，cluster_size=512，cluster_count=2847

### 根目录文件

| 文件 | 属性 | 起始簇 | 大小 | 熵 | SHA1 |
|---|---:|---:|---:|---:|---|
| `SB2K DIA.G` | VOL | 0 | 0 | 0.00 | `da39a3ee5e6b` |
| `GAME.EXE` | 0x20 | 2 | 4096 | 0.77 | `b86b0a3afe8a` |
| `AUTOEXEC.BAT` | 0x20 | 10 | 6 | 2.58 | `18c5fc39d56d` |

### 全镜像粗扫

- 6502 写寄存器线索：`PPU_CTRL`(2000)=3 imm=[00,00,00]; `PPU_MASK`(2001)=3 imm=[1E,00,1E]; `PPU_ADDR`(2006)=6 imm=[3F,00,00,00,20,00]; `PPU_DATA`(2007)=3; `SB2K_RAM_BOOT`(4301)=1 imm=[55]; `SB2K_EBANK`(5006)=1 imm=[55]; `C3_SELECT`(8000)=9 imm=[00,01,02,03,04,05,06,07]; `C3_DATA`(8001)=8 imm=[00,02,90,91,92,93,00,01]; `C3_IRQ_DISABLE`(E000)=1 imm=[00]
- 向量候选：`0x4000` NMI=F6F6 RESET=F6F6 IRQ=F6F6; `0x8000` NMI=F6F6 RESET=F6F6 IRQ=F6F6; `0xC000` NMI=F6F6 RESET=F6F6 IRQ=F6F6; `0x10000` NMI=F6F6 RESET=F6F6 IRQ=F6F6; `0x14000` NMI=F6F6 RESET=F6F6 IRQ=F6F6; `0x18000` NMI=F6F6 RESET=F6F6 IRQ=F6F6; `0x1C000` NMI=F6F6 RESET=F6F6 IRQ=F6F6; `0x20000` NMI=F6F6 RESET=F6F6 IRQ=F6F6; ...另有 16 个

### 文件扫描线索

#### `GAME.EXE`

- 大小/熵/SHA1：4096 bytes / 0.77 / `b86b0a3afe8a`
- iNES 头：无
- 6502 写寄存器线索：`PPU_CTRL`(2000)=3 imm=[00,00,00]; `PPU_MASK`(2001)=3 imm=[1E,00,1E]; `PPU_ADDR`(2006)=6 imm=[3F,00,00,00,20,00]; `PPU_DATA`(2007)=3; `SB2K_RAM_BOOT`(4301)=1 imm=[55]; `SB2K_EBANK`(5006)=1 imm=[55]; `C3_SELECT`(8000)=9 imm=[00,01,02,03,04,05,06,07]; `C3_DATA`(8001)=8 imm=[00,02,90,91,92,93,00,01]; `C3_IRQ_DISABLE`(E000)=1 imm=[00]
- 向量候选：无明显候选
- C3 高位 CHR 值：`90`, `91`, `92`, `93`
- 发现写 `$4301` 线索：疑似会触发 SB2K BIOS 到 NES 阶段切换。

