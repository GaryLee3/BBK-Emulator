# BBK Computer Android Port

This project is the Android workspace for porting the F1C100S BBK emulator to Android phones.

## User Goal

- The original repository is an early BBK learning machine source tree that hobbyists already ported to an Allwinner F1C100S platform.
- The requested goal is to run and play it on Android phones.
- Work must happen in a standalone Android project folder, separate from the original source tree.
- The Android project is this repository root.
- The original F1C100S project remains untouched outside this repository.

## Android Studio Notes

- Open the repository root folder, not the nested `app` folder.
- The folder to open is the one containing `settings.gradle`.
- Android Studio may show a "Trust and Open Project" prompt; this is expected because Gradle/CMake scripts can execute code. This local project was created for this port, so choosing `Trust Project` is OK.
- Trusting only this project is enough.
- Android Studio may warn "Project in Protected Folder" because the project is under macOS `Documents`. This is a warning, not an error. If Gradle or NDK builds hit permission issues, grant Android Studio access in macOS Privacy & Security settings or move the project to a non-protected folder.

## Current Workspace State

- Minimal Android app module exists.
- The reusable NES/BBK core has been copied into `app/src/main/cpp/ergo_core` so the original `../ergo_f1c100s` tree remains untouched.
- NDK/CMake now compiles the portable VNES CPU, VNES PPU, APU, joystick/keyboard matrix, mapper 0/171, FDC, and LPC D6 speech synth.
- `app/src/main/cpp/ergo_core/android_nes_runtime.cpp` provides the Android platform shim for core globals, memory allocation, sleep, thread/event primitives, disk-image path storage, audio queues, and Android-facing keyboard/mouse state updates.
- `nes_fdc.c` in the Android copy now uses stdio-backed file I/O under `BBK_ANDROID`; the original FatFS branch is not used on Android. The Android branch also guards empty/missing disk images so mapper 171 FDC reads/writes do not dereference a null disk buffer.
- JNI now exposes native ROM loading, single-frame stepping, frame dimensions, loaded-state/error reporting, and ARGB framebuffer export.
- `MainActivity` now has an emulator surface plus `ROM` and `Disk` controls. External selections are copied into app-private storage and loaded by path.
- Selecting a disk image stores it as the mapper 171 FDC image path. Bundled selections copy from APK assets into app-private storage first; if no ROM is selected, the bundled `bbk_bios10.nes` is used automatically.
- `MainActivity` includes a custom-drawn bottom input panel with a small `Pad`/`Kbd`/`Ptr` mode button. Pad mode drives the native joypad mask, Kbd mode writes USB HID usage bits into the BBK keyboard matrix, and Ptr mode writes Android touch movement/buttons into the native mouse state.
- Android audio is now connected through two 48 kHz mono `AudioTrack` streams. The normal NES APU path feeds one native PCM queue, and mapper 171's LPC D6 speech thread feeds a second queue through `sys_aux_audio_write`. Emulation now runs on a fixed 50 Hz background thread, while the UI thread only reads frames for display.
- APU timing is set to 50 Hz to match `APU_PCMBUF_SIZE = 48000 / 50` and the 312-scanline frame loop. The previous 60 Hz APU parameter with 50 Hz audio chunks caused uneven music timing.
- The original power-on launcher/welcome screen is not in the NES ROM. It is the LVGL desktop in `../ergo_f1c100s/kernel/Project/desktop.c`, entered from `MAIN_Task()` after `load_sys_cfg_file()`. `desktop_start()` builds the welcome/about panel, settings switches, reset/save/back buttons, and disk-image file list.
- Mapper 0 ROM smoke tests now run on the connected Android device. The previous native crash on CHR RAM ROMs was fixed by mapping 8KB CHR RAM into VPPU banks and applying default mirroring before CPU reset.
- Screenshots verified the new controller is fully visible and the emulator framebuffer renders into the activity.
- The BBK bundled image pack is available at `bbk-img/` and is packaged into the APK under `app/src/main/assets/bbk-img-pack`. It includes `bbk_bios10.nes` and many 1.44MB FAT12 `.IMG` / `.img` disk images.
- Android now shows a native welcome/launcher panel on normal app start. It maps the original LVGL desktop's core choices into Android controls: bundled disk selection, external disk selection, BIOS-only boot, and persisted checkboxes for disk LED, save prompt, video filter, and mini keyboard.
- The top toolbar now applies display-cutout safe-area padding, and the bottom input panel lays out within a bottom safe area so the virtual keyboard and pointer buttons avoid rounded corners/gesture areas.
- Mapper 171 `.img` smoke tests now run on the connected Android device. `bbk_bios10.nes` plus `文件管理器.IMG` boots to the BBG DOS file manager, and `bbk_bios10.nes` plus `神奇画笔.IMG` boots to the application splash screen.
- `./gradlew assembleDebug` builds successfully for `arm64-v8a`, `armeabi-v7a`, and `x86_64` when run with Android Studio's bundled JBR:
  `JAVA_HOME='/Applications/Android Studio.app/Contents/jbr/Contents/Home' ./gradlew assembleDebug`
- A debug APK was installed and launched on the connected device `192.168.1.118:42575` with:
  `adb install -r -d app/build/outputs/apk/debug/app-debug.apk`
  `adb shell am start -n com.garylab.bbkemulator/.MainActivity`
- The Gradle wrapper was updated to Gradle `9.4.1` because Android Gradle Plugin `9.2.1` requires it.
- Local SDK detected at `/Users/liguangyu/Library/Android/sdk`.
- Local NDK detected at `/Users/liguangyu/Library/Android/sdk/ndk/28.2.13676358`.
- Local CMake detected at `/Users/liguangyu/Library/Android/sdk/cmake/3.22.1`.
- Android SDK Platform 36 was installed by the Gradle build.

## Source Project Findings

Reusable code starts in:

- `../ergo_f1c100s/kernel/USR/NES`
- `../ergo_f1c100s/kernel/USR/NES/nes_main.c`
- `../ergo_f1c100s/kernel/USR/NES/nes_cpu.c`
- `../ergo_f1c100s/kernel/USR/NES/vnes/cpu_vnes.c`
- `../ergo_f1c100s/kernel/USR/NES/vnes/ppu_vnes.c`
- `../ergo_f1c100s/kernel/USR/NES/mapper/171.cpp`
- `../ergo_f1c100s/kernel/USR/NES/nes_fdc.c`
- `../ergo_f1c100s/kernel/USR/NES/LPC_D6_SYNTH.C`

Important application/platform files in the original project:

- `../ergo_f1c100s/kernel/Project/main.c`: bootstraps clock, MMU, FreeRTOS, SD/FatFS, LVGL, and the NES task.
- `../ergo_f1c100s/kernel/Project/desktop.c`: LVGL menu for disk image selection, save prompt, hard reset, disk LED, video filter, and mini keyboard mode.
- `../ergo_f1c100s/kernel/USR/LVGL/porting/lv_port_disp.c`: writes LVGL pixels to the F1C100S framebuffer.
- `../ergo_f1c100s/kernel/USR/LVGL/porting/lv_port_indev.c`: maps CH9350 keyboard/mouse into LVGL input.
- `../ergo_f1c100s/kernel/Driver/Source/ch9350_input.c`: fills `key_bitmap`, `joy1_status`, `joy2_status`, and mouse state from USB HID packets.

Hardware-specific code to replace:

- FreeRTOS tasks, semaphores, and delays
- FatFS file access
- F1C100S LCD/DEFE framebuffer conversion
- OWA audio output
- CH9350 keyboard, mouse, and joystick input
- SPI flash and SD-card boot/load paths
- Direct physical addresses such as `VRAM_BASE` and `FDC_IMAGE_ADDRESS`

## Core Port Strategy

- Do not port the whole Allwinner firmware as-is.
- Extract the emulator core and create a small Android platform layer around it.
- Keep the C/C++ emulator logic as close to the original as practical, especially mapper 171, FDC, LPC speech, PPU, APU, and keyboard matrix behavior.
- Replace all board support code with Android equivalents.
- Prefer the portable C CPU core currently selected in `nes_cpu.c`: `CPU_USE_VNES` and `vnes/cpu_vnes.c`. Avoid the ARM assembly `6502.s` for Android.
- Treat `kernel/USR/NES/sim_win32` as a useful reference for a non-F1C100S platform layer.

## Android Layers

- Java activity: owns lifecycle, fullscreen mode, future file picker, and future overlay controls.
- Native bridge: JNI boundary between Android and the emulator runtime.
- Core runtime: C/C++ wrapper around the original NES/BBK core.
- Video backend: upload 256x240 or padded 320x240 ARGB frames to an OpenGL ES texture.
- Audio backend: 48 kHz mono output through Oboe or AAudio.
- Input backend: map touch, keyboard, and gamepad events into `key_bitmap`, `joy1_status`, and `joy2_status`.
- Storage backend: keep BIOS, `.nes`, `.img`, saves, and config in app-private storage.

## Recommended Technology Stack

- Android Studio
- Gradle Android plugin
- Android NDK
- CMake
- Java or Kotlin for the Android UI shell
- C++17 for the platform layer and JNI bridge
- OpenGL ES 2.0 or 3.0 for frame upload and scaling
- Oboe or AAudio for low-latency 48 kHz audio
- Android Storage Access Framework for importing BIOS, `.nes`, and `.img` files

## First Milestone

1. Confirm Android Studio project syncs and builds the current native stub. Done via `./gradlew assembleDebug`.
2. Compile a native library with the portable CPU core (`vnes/cpu_vnes.c`) and mapper code. Done for the selected core subset and all configured debug ABIs.
3. Replace `mymalloc`, `myfree`, `sys_sleep`, `sys_thread_*`, and `sys_event_*`. Initial Android shim is in place.
4. Add file-backed replacements for `nes_load_for_fat` and FDC image load/save. Done for path-based ROM load, FDC image load/save, mapper 171 disk selection UI, and FDC empty-disk safety checks.
5. Surface each committed frame through a native frame buffer API. Done: native exports a 256x240 ARGB buffer and Java renders it into `EmulatorView`.
6. Play generated APU/LPC PCM through the Android audio backend. Done with Java `AudioTrack` streams backed by native ring buffers.
7. Map a minimal touch/gamepad input set to `joy1_status` and enough `key_bitmap` values to enter the learning machine UI. Done for joypad, physical keyboard HID usage mapping, an on-screen keyboard panel, and touch-driven native mouse deltas/buttons.
8. Validate mapper 171 `.img` applications with a real BBK BIOS/ROM and `.img` sample. Done for `文件管理器.IMG` and `神奇画笔.IMG` from `bbk-img-pack/`.

## Gap Analysis Against Original Project

- Original launcher/welcome: present in the F1C100S project as LVGL `desktop_start()` in `../ergo_f1c100s/kernel/Project/desktop.c`, called by `MAIN_Task()` after `load_sys_cfg_file()`. Android now has a first-pass native launcher, but it is not yet a pixel/layout-accurate clone of the LVGL desktop.
- Storage model: Android can choose bundled `.IMG` files and external files, but it does not yet persist the original `ergo.cfg` settings semantics, disk dirty/save prompts, or default last-used disk behavior.
- Timing model: Android now has a dedicated 50 Hz emulation thread, but frame pacing is still Java-thread based rather than a native scheduler tied to an audio callback or display vsync.
- Audio model: APU and LPC speech are routed through `AudioTrack`, but they are separate Java streams rather than one mixed native audio backend.
- Input model: joypad, basic keyboard matrix, and mouse deltas/buttons work. The original CH9350 stack supports a broader HID set, numpad, punctuation, mouse wheel, LED state, and mini-keyboard mode.
- UI model: Android uses a simple custom View toolbar and bottom input panel. The original LVGL desktop has welcome/about text, disk browser, settings switches, reset/save/back controls, disk LED and video-filter settings.
- Rendering: current View/Bitmap rendering is correct enough for validation, but not equivalent to the original framebuffer/video-filter path and is not the best low-latency scaling path.
- Disk safety: FDC image load works, but Android does not yet expose original save/dirty-image handling before disk swap or app pause.

## Later Milestones

1. Make the Android launcher closer to the original LVGL `desktop_start()` layout, including the full about/thanks text, reset/save/back controls, and a two-pane disk browser.
2. Add original `ergo.cfg` handling on Android: last disk path, disk-save prompt, disk LED, video filter, mini keyboard mode, and migration from the bundled `ergo.cfg`.
3. Replace dual Java `AudioTrack` streams with one mixed native audio clock, ideally AAudio/Oboe, and let audio drive emulation pacing or maintain a resampled FIFO.
4. Expand the on-screen keyboard with punctuation, navigation, numpad, mouse wheel, LED state, and mini-keyboard variants that are already supported by the native matrix.
5. Add Android UI for FDC dirty/save handling before disk swap or app pause.
6. Move rendering to a SurfaceView/TextureView/OpenGL path with vsync-aware drawing and optional nearest/linear filter toggles.
7. Add a compatibility test matrix for the bundled `.IMG` files and record which ones need keyboard, mouse, speech, or disk writes.
8. Add external Bluetooth/USB gamepad mapping.
9. Add save states only after basic FDC and RAM behavior is stable.

## CLI Agent Handoff Prompt

Use this if another CLI agent needs to continue from a fresh context:

```text
This is the BBK Computer Android port. The Android project root is this repository. The original Allwinner F1C100S source tree must remain untouched. The reusable NES/BBK core has been copied to app/src/main/cpp/ergo_core. CMake already builds VNES CPU/PPU, APU, mapper 0/171, FDC, LPC D6 synth, and an Android runtime shim; ./gradlew assembleDebug succeeds with JAVA_HOME set to Android Studio's bundled JBR. MainActivity now has Open ROM/Open Disk pickers, path-based native loading, frame stepping, 256x240 ARGB framebuffer rendering, and a minimal touch/keyboard/gamepad joypad mask. Continue by adding real audio output and mapping Android key codes into the BBK key_bitmap keyboard matrix. Do not port boot, FreeRTOS, FatFS, LVGL, or F1C100S drivers directly.
```

## Completeness Checklist

- User goal recorded: Android phone port of the BBK learning machine emulator.
- New project location recorded: this repository root.
- Correct Android Studio folder to open recorded.
- Android Studio trust prompt and protected-folder warning explained.
- Original source tree and reusable core locations recorded.
- Hardware-specific layers to replace recorded.
- Recommended Android technology stack recorded.
- First implementation milestone recorded.
- CLI handoff prompt recorded.
