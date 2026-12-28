<h1 align="center">BBK Emulator</h1>

<p align="center">
  <strong>在 Android 上重温步步高、小霸王和裕兴学习机</strong><br>
  <a href="#中文">中文</a> · <a href="#english">English</a> · <a href="docs/whatsnew.md">更新日志</a>
</p>

<p align="center">
  <img src="app/src/main/res/drawable/app_icon.png" width="25%" alt="步步高学生电脑 · BBK student computer">
  &nbsp;&nbsp;
  <img src="app/src/main/res/drawable/sb2k_icon.png" width="25%" alt="小霸王学习机 · Subor SB2K">
</p>

## 中文

还记得把软盘推进键盘上方的软驱，等电视亮起第一屏的感觉吗？BBK Emulator 把这套操作搬到了 Android 上。你可以从演示盘启动，用屏幕键盘输入，把步步高虚拟打印机的输出保存为 PDF，也可以拆开听一段 8 位音乐里的每个声部。

### 第一次开机

1. 在首页选择 **BBK Emulator**，打开工具栏上的 **DISK**。
2. 选择内置的 **8 位机课堂**。这张教学盘用 256 × 240 像素的画面和中文语音讲解 6502、图像与声音。
3. 想听学习机怎么说话？回到首页，打开 **Tools → LPC Lab**，输入一句中文或导入 WAV，试听编码后的语音。

[试听 LPC 语音样例（WAV）](docs/audio/lpc_lab_android参数_你好我是盖瑞同学你也喜欢步步高么.wav) · [制作自己的教学盘](docs/BBK教学盘开发指南.md)

### 五种机型

| 首页入口 | 可以试试 |
| --- | --- |
| 步步高软驱一号 · BBK Emulator | 启动演示盘、运行中换盘、虚拟打印 |
| 小霸王 SB2K | 载入 001 系统演示盘，切换键盘和手柄 |
| 裕兴 98 型学习机 | 用键盘和鼠标操作软盘应用 |
| 裕兴 VCD | 使用独立的光盘入口读取 `.bin` 镜像 |
| 步步高 LM5980 · BBK5980 | 在 159 × 96 液晶屏上查词，体验掌上词典的按键和发音 |

### 走进 8 位工坊

- **APU Player** 显示两路脉冲波、三角波和噪声的实时波形。逐个静音，就能听出一段音乐里谁在演奏旋律、谁在打节拍。
- **LPC Lab** 把中文、拼音或 WAV 编成 D6 语音，还能生成可在模拟器中启动的测试盘。
- **8bit 影像工坊** 把照片或视频转成学习机画幅，**GRA 图片浏览器** 可以直接查看 BBK 磁盘里的图像。

### 构建与镜像

支持 **Android 8.0 及以上**。用 Android Studio 打开仓库，安装 Android SDK 36、NDK 和 CMake 3.22.1，选中 `app` 后运行。命令行构建使用 JDK 21。

```sh
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

仓库保留 BIOS、启动资源、演示盘和自制教学及诊断盘。商业软件镜像请自行准备并通过 **DISK** 导入。请只使用有权使用的镜像。本地镜像库放在 `bbk-img/` 或 `sb2k-img/` 等已忽略目录中，放入 Android 的 `assets/` 会被打包进 APK。

[开发笔记](docs/android-architecture.md) · [LPC Lab 开发指南](docs/LPC%20Lab开发指南.md) · [APU Player 技术复盘](docs/apu-player-technical-review.md)

---

## English

**BBK Emulator brings Chinese educational computers and a pocket dictionary to Android.** Boot a floppy disk, type on the on-screen keyboard, or send a page to the BBK virtual printer and save it as a PDF. The built-in tools also let you explore how these machines produced speech, music and pictures.

<p align="center">
  <img src="app/src/main/res/drawable-nodpi/bbk_computer_icon.png" width="39%" alt="BBK keyboard computer with a built-in floppy drive">
  &nbsp;&nbsp;&nbsp;
  <img src="app/src/main/res/drawable-nodpi/bbk5980_icon.png" width="20%" alt="Open BBK LM5980 pocket dictionary">
</p>

### Your first boot

1. Select **BBK Emulator** on the home screen and tap **DISK**.
2. Choose **8位机课堂** (8-bit classroom). This bundled lesson explains the 6502, graphics and sound with 256 × 240 illustrations and Mandarin narration.
3. To hear how the computer speaks, open **Tools → LPC Lab** from the home screen. Enter a Chinese phrase or import a WAV file, then play the encoded speech.

[Listen to a speech sample (WAV)](docs/audio/lpc_lab_android参数_你好我是盖瑞同学你也喜欢步步高么.wav) · [Build a lesson disk (Chinese)](docs/BBK教学盘开发指南.md)

### Five machines

| Home screen entry | What to try |
| --- | --- |
| BBK Emulator | Boot a demo, swap disks while running or print a page |
| Subor SB2K | Load the 001 system demo and switch between keyboard and gamepad |
| Yuxing 98 | Run floppy-based applications with a keyboard and mouse |
| Yuxing VCD | Open a `.bin` disc image through the dedicated VCD reader |
| BBK LM5980 · BBK5980 | Look up a word on the 159 × 96 LCD and hear its pronunciation |

### Explore the hardware

- **APU Player** shows two pulse channels, a triangle channel and noise in real time. Mute them one by one to hear how the melody and rhythm fit together.
- **LPC Lab** encodes Mandarin text, pinyin or a WAV recording into D6 speech and can build a bootable test disk.
- **8-bit Media Workshop** converts photos and video to the BBK display format. **GRA Browser** reads pictures directly from BBK disk images.

### Build and bring your own disks

The app runs on **Android 8.0 or later**. Open the project in Android Studio with Android SDK 36, the NDK and CMake 3.22.1 installed, then run the `app` module. For a command-line build, use JDK 21.

```sh
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The repository includes firmware, boot resources, demos and project-created teaching and diagnostic disks. Commercial software images are excluded. Use **DISK** to import images you have permission to use. Keep local collections in ignored folders such as `bbk-img/` and `sb2k-img/`. Android packages files placed in `assets/` into the APK even when Git ignores them.

[Architecture notes](docs/android-architecture.md) · [LPC Lab guide](docs/LPC%20Lab开发指南.md) · [APU Player internals](docs/apu-player-technical-review.md) · [Change log](docs/whatsnew.md) (all in Chinese)
