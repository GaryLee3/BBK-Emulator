package com.garylab.bbkemulator;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.provider.OpenableColumns;
import android.provider.DocumentsContract;
import android.provider.Settings;
import android.text.method.LinkMovementMethod;
import android.text.util.Linkify;
import android.util.Log;
import android.view.Choreographer;
import android.view.Display;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.json.JSONArray;
import org.json.JSONObject;

public final class MainActivity extends Activity {
    private static final int REQUEST_OPEN_DISK = 1002;
    private static final int REQUEST_EXPORT_DEBUG_LOG = 1003;
    private static final int REQUEST_MANAGE_STORAGE = 1004;
    private static final int REQUEST_LEGACY_STORAGE = 1005;
    private static final long RENDER_DELAY_MS = 20;
    private static final long EMULATION_FRAME_NS = 20_000_000L;
    private static final float SB2K_REQUESTED_FRAME_RATE = 50f;
    private static final float YUXING_REQUESTED_FRAME_RATE = 50f;
    private static final int MACHINE_BBK = 0;
    private static final int MACHINE_SB2K = 1;
    private static final int MACHINE_YUXING_98 = 2;
    private static final int MACHINE_YUXING_VCD_PLAYER = 3;
    private static final int AUDIO_SOURCE_APU = 0;
    private static final int AUDIO_SOURCE_LPC = 1;
    private static final int AUDIO_SOURCE_DAC = 2;
    private static final long SB2K_AUDIO_PREROLL_MS = 180;
    private static final long SB2K_AUDIO_PREROLL_POLL_MS = 5;
    private static final String TAG_AUDIO = "BBKAudio";
    private static final String APP_PUBLIC_ROOT = "6502-Emulator";
    private static final String EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents";
    private static final String USER_DISK_ROOT = "user-disks";
    private static final String DEBUG_LOG_DIR = "debug-logs";
    private static final String DEBUG_LOG_FILE = "bbk-debug.log";
    private static final String SCREENSHOT_DIR = "screenshot";
    private static final String SCREEN_RECORDING_DIR = "screen recording";
    private static final String PRINT_DIR = "Print";
    private static final long DEBUG_LOG_MAX_BYTES = 4L * 1024L * 1024L;
    private static final int PRINTER_EVENT_DATA = 1;
    private static final int PRINTER_EVENT_SB2K_RESET = 2;
    private static final long PRINTER_IDLE_FINISH_MS = 6000L;
    private static final long PRINTER_PREVIEW_REFRESH_MS = 64L;
    private static final Charset PRINTER_TEXT_CHARSET = printerTextCharset();
    private static final String IMPORT_ENTRY = "导入手机镜像...";
    private static final String MANAGE_ENTRY = "管理已导入镜像...";
    private static final long HOME_DEBUG_TAP_WINDOW_MS = 5000L;
    private static final int HOME_DEBUG_TAP_TARGET = 5;
    private static final int APU_SCAN_MAX_FILES = 1500;
    private static final int APU_SCAN_MAX_DEPTH = 8;
    private static final int APU_DISK_MAX_BYTES = 4 * 1024 * 1024;
    private static final int APU_BBK_INDEX_MAX_TRACKS = 96;
    private static final int APU_WAVEFORM_CHANNELS = 4;
    private static final int APU_WAVEFORM_DISPLAY_FRAMES = 1024;
    private static final int APU_WAVEFORM_NOISE_DISPLAY_FRAMES = 2048;
    private static final int APU_WAVEFORM_READ_FRAMES = 4096;
    private static final int APU_WAVEFORM_AUDIO_DELAY_FRAMES = 1800;
    private static final int APU_CHANNEL_P1 = 0;
    private static final int APU_CHANNEL_P2 = 1;
    private static final int APU_CHANNEL_TRI = 2;
    private static final int APU_CHANNEL_NOI = 3;
    private static final long APU_PROGRESS_LOOP_MS = 120_000L;
    private static final String APU_NSF_USER_FOLDER = "NSF";
    private static final String APU_SCAN_CACHE_DIR = "apu-cache";
    private static final String APU_SCAN_CACHE_FILE = "apu-player.json";
    private static final String APU_KIND_NSF = "nsf";
    private static final String APU_KIND_NES = "nes";
    private static final String APU_KIND_BBK_IMG = "bbk-img";
    private static final String APU_CATEGORY_BBK_PLAYABLE = "BBK音乐";
    private static final String APU_CATEGORY_BBK_INDEX = "BBK 曲目表索引";
    private static final String APU_CATEGORY_NSF = "NSF 音乐文件";

    private static final DeviceProfile BBK_PROFILE = new DeviceProfile(
            MACHINE_BBK,
            "BBK Emulator",
            "bbk-img-pack",
            "bbk_bios10.nes",
            "BBK",
            R.drawable.app_icon,
            "步步高软驱一号复刻版",
            "步步高软驱一号学生电脑是90年代国内教育电子市场的代表性设备之一，"
                    + "它结合了基础计算机操作与学习功能，旨在帮助学生接触信息技术并辅助学科学习，"
                    + "同时推动了计算机教育普及，降低了学习门槛。谨以此机致敬前辈开发者们！");
    private static final DeviceProfile SB2K_PROFILE = new DeviceProfile(
            MACHINE_SB2K,
            "SB2K",
            "sb2k-img-pack",
            "SB2K_BIOS.NES",
            "SB2K",
            R.drawable.sb2k_icon,
            "小霸王 SB2K 学习机",
            "SB2K 是小霸王学习机系列中具有独立硬件特征的一台机器，"
                    + "本入口复用同一套模拟器操作界面，并切换到底层 SB2K BIOS、软驱镜像与机器核心。");
    private static final DeviceProfile YUXING_98_PROFILE = new DeviceProfile(
            MACHINE_YUXING_98,
            "裕兴98型学习机",
            "yuxing-98-pack",
            "YX98.NES",
            "YX",
            R.drawable.yuxing_98_icon,
            "裕兴 98 型学习机",
            "裕兴 98 型学习机是裕兴学习电脑路线中的软盘机型，"
                    + "在 6502/VT 系平台上扩展了键盘、鼠标与软驱读取能力。"
                    + "本入口使用独立裕兴机器核心，面向软盘镜像，不影响 BBK 与 SB2K。");
    private static final DeviceProfile YUXING_VCD_PLAYER_PROFILE = new DeviceProfile(
            MACHINE_YUXING_VCD_PLAYER,
            "裕兴VCD",
            "yuxing-vcd-player-pack",
            "YuxingVCD315.NES",
            "YX-VCD",
            R.drawable.yuxing_vcd_player_icon,
            "裕兴 VCD",
            "裕兴 VCD 是独立的光盘镜像入口，"
                    + "使用 YuxingVCD315 BIOS 与 VCD/BIN 读取链路，面向 .bin 镜像。"
                    + "本入口与 BBK、SB2K、裕兴 98 型学习机解耦。");

    private static final int JOY_A = 1;
    private static final int JOY_B = 1 << 1;
    private static final int JOY_SELECT = 1 << 2;
    private static final int JOY_START = 1 << 3;
    private static final int JOY_UP = 1 << 4;
    private static final int JOY_DOWN = 1 << 5;
    private static final int JOY_LEFT = 1 << 6;
    private static final int JOY_RIGHT = 1 << 7;
    private static final int JOY_DPAD_MASK = JOY_UP | JOY_DOWN | JOY_LEFT | JOY_RIGHT;
    private static final int YUXING_KEY_COMPUTER = 0xF0;
    private static final int YUXING_KEY_MENU_EXIT = 0xF1;
    private static final int YUXING_KEY_HELP = 0xF2;
    private static final float GAMEPAD_AXIS_DEADZONE = 0.35f;

    private static final int MODE_GAMEPAD = 0;
    private static final int MODE_KEYBOARD = 1;
    private static final int MODE_MOUSE = 2;

    private static final int MOUSE_LEFT = 1;
    private static final int MOUSE_RIGHT = 1 << 1;
    private static final int MOUSE_MIDDLE = 1 << 2;
    private static final long MOUSE_TAP_CLICK_MS = 70;
    private static final long MOUSE_AUTO_SWITCH_CLICK_SUPPRESS_MS = 1200;
    private static final long YUXING_AUTO_MOUSE_BOOT_GRACE_MS = 4500;
    private static final String ABOUT_TEXT =
            "项目初衷\n"
                    + "做这款6502学生电脑Android、IOS仿真器，初衷为了圆我自己的一个童年遗憾。\n\n"
                    + "小时候的步步高学生电脑，承载了我们一代人最简单、最真诚的快乐。当初一点点摸索功能、敲写代码、慢慢学习的日子，是再也回不去的珍贵时光。我花了比较多的业余精力和项目费用支出，包括开发者账号，Agent辅助开发成本，既是致敬当年热爱探索的小小少年，也真心感谢初代开发者的用心创作。正是他们当初的匠心打造，才有了陪伴我们成长的经典设备，让我今天有机会把这份童年回忆，重新复刻回来。\n\n"
                    + "项目开放说明（非开源）\n"
                    + "这个项目完全免费分享、零盈利，没有任何付费项目、内购和捆绑软件，纯粹是出于情怀分享给大家，仅供个人怀旧、简单学习体验使用。手机平台特殊。它是我们每天都在用、存放所有隐私的重要设备，安全优先级远高于普通电脑软件。开源会导致二次打包，植入广告、木马和后门的门槛极低，会直接威胁每一位使用者的手机安全和个人隐私。为了防止恶意篡改、打包倒卖、等乱象，保护普通用户的使用安全，本项目不开放源代码。以上所有限制，不适用于原设备开发组、模拟器开发者成员。我一直非常敬畏和感谢初代开发团队，是他们造就了这款经典设备。此模拟器也建立在他们的基础之上，原版开发者可自由研究、修改，不受任何限制。\n\n"
                    + "严禁牟利（重要）\n"
                    + "任何人、任何团体，都不允许拿本项目做商业牟利。禁止二次售卖、付费打包、篡改后商用，也禁止私自破解、植入恶意代码再对外传播。如果有发现这种行为，欢迎各位私聊我举报，我会在后续版本立刻开启项目强加密授权机制，限制公开使用，并考虑永久停止所有更新、维护与适配。\n\n"
                    + "写在最后\n"
                    + "不为别的，只希望和我有同款童年的朋友，能在当今最常用的设备上，重新找回当年简单的快乐。也希望大家一起守住这份干净的热爱，不辜负初代开发者的匠心，也不辜负我们的年少时光。\n\n"
                    + "如果你也喜欢本应用，欢迎点点关注！\n"
                    + "作者：GaryLee\n"
                    + "B站： https://b23.tv/aCwsuCc\n"
                    + "特别致谢：钳工\n"
                    + "鸣谢：BaNuI、重庆仔、轻舞飘扬、VB 步步高、富安华科电子、STAR、"
                    + "汤圆、花生壳、天の邪鬼、惊风";
    private static final String PRIVACY_TEXT =
            "权限说明\n"
                    + "本应用用于本地运行6502学生电脑模拟器，不包含付费、内购和广告逻辑，也不会主动上传用户镜像、日志或个人文件。\n\n"
                    + "镜像文件\n"
                    + "应用启动时会尝试在手机存储中创建6502-Emulator目录，并为BBK、SB2K、YX、YX-VCD分别建立导入文件夹。若系统限制公共目录写入，应用会自动使用自身可写目录作为兜底，不额外申请高危的“管理所有文件”权限。\n\n"
                    + "文件选择器\n"
                    + "点击导入手机镜像时，系统文件选择器只用于读取你主动选择的镜像文件，并复制到当前机型对应目录。应用不会扫描通讯录、照片、定位、短信等无关数据。\n\n"
                    + "截图与录屏\n"
                    + "截图、录屏和并口打印PDF只会在你主动触发时保存到本机6502-Emulator目录，不会自动上传。\n\n"
                    + "Debug日志\n"
                    + "Debug版本提供日志入口，用于开发调试和导出本地日志；Release版本不显示Debug入口。日志只保存在本机，除非你主动点击导出。\n\n"
                    + "当前版本不申请相机、麦克风、通讯录、定位、短信等隐私权限。";

    static {
        System.loadLibrary("bbk_native");
    }

    private static Charset printerTextCharset() {
        try {
            return Charset.forName("GBK");
        } catch (Exception e) {
            return StandardCharsets.UTF_8;
        }
    }

    private static native String nativeStatus();
    private static native void nativeSetDebugLogPath(String path);
    private static native int nativeLoadMachinePath(int machine, String romPath, String diskPath);
    private static native void nativeUnload();
    private static native boolean nativeStepFrame();
    private static native int nativeFrameWidth();
    private static native int nativeFrameHeight();
    private static native boolean nativeIsLoaded();
    private static native void nativeSetJoypad(int player, int mask);
    private static native void nativeSetKey(int usage, boolean pressed);
    private static native void nativeSetMouse(int buttons, int dx, int dy);
    private static native int nativeAudioSampleRate();
    private static native int nativeReadAudio(int source, short[] target, int maxSamples);
    private static native String nativeDebugStats();
    private static native long nativeFrameSerial();
    private static native String nativeLastError();
    private static native boolean nativeReadFrame(int[] target);
    private static native boolean nativeDiskAccess();
    private static native boolean nativeDiskDirty();
    private static native boolean nativeSaveDiskImage();
    private static native boolean nativeMouseRequested();
    private static native int nativeReadPrinterEvents(byte[] target, int maxBytes);
    private static native boolean nativeSwapDiskImage(String diskPath);
    private static native int nativeNsfSampleRate();
    private static native boolean nativeNsfLoad(String path);
    private static native boolean nativeNsfSelectTrack(int track);
    private static native boolean nativeNsfStart();
    private static native void nativeNsfStop();
    private static native void nativeNsfRelease();
    private static native int nativeNsfReadAudio(short[] target, int maxSamples);
    private static native int nativeNsfReadWaveform(short[] target, int maxFrames);
    private static native int nativeNsfReadPulseTimers(int[] target);
    private static native int nativeNsfReadApuTelemetry(int[] target);
    private static native void nativeNsfSetMutedChannels(int mask);
    private static native String nativeNsfLastError();
    private static native int nativeBbkImgMusicSampleRate();
    private static native boolean nativeBbkImgMusicLoad(String path);
    private static native boolean nativeBbkImgMusicStart(int track);
    private static native void nativeBbkImgMusicStop();
    private static native void nativeBbkImgMusicRelease();
    private static native int nativeBbkImgMusicReadAudio(short[] target, int maxSamples);
    private static native int nativeBbkImgMusicReadWaveform(short[] target, int maxFrames);
    private static native int nativeBbkImgMusicReadPulseTimers(int[] target);
    private static native int nativeBbkImgMusicReadApuTelemetry(int[] target);
    private static native void nativeBbkImgMusicSetMutedChannels(int mask);
    private static native String nativeBbkImgMusicLastError();

    private final Handler handler = new Handler(Looper.getMainLooper());
    private EmulatorView emulatorView;
    private GamepadView gamepadView;
    private InputModeButton modeButton;
    private DiskLedView diskLedView;
    private DiskSaveButton diskSaveButton;
    private CaptureButton captureButton;
    private PrinterButton printerButton;
    private TextView currentImageLabel;
    private TextView apuPlayerNowLabel;
    private TextView apuPlayerStatusLabel;
    private TextView apuPlayerPlayButton;
    private TextView apuPlayerTimeLabel;
    private ApuWaveformView apuWaveformView;
    private ApuProgressView apuProgressView;
    private LinearLayout topBar;
    private AudioOutput audioOutput;
    private NsfAudioOutput nsfAudioOutput;
    private BbkImgMusicAudioOutput bbkImgMusicAudioOutput;
    private ScreenRecorder screenRecorder;
    private VirtualPrinter virtualPrinter;
    private final byte[] printerEventBuffer = new byte[4096];
    private DeviceProfile currentDevice = BBK_PROFILE;
    private String currentRomPath;
    private String currentDiskPath;
    private String currentImageName;
    private boolean currentDiskReadOnly;
    private File userImageRoot;
    private boolean storagePermissionPromptShown;
    private int joypadMask;
    private int panelJoypadMask;
    private int hardwareJoypadMask;
    private int inputMode = MODE_KEYBOARD;
    private int mouseButtons;
    private float lastMouseX;
    private float lastMouseY;
    private float mouseDownX;
    private float mouseDownY;
    private boolean mouseTracking;
    private boolean mouseTapCandidate;
    private boolean syntheticMouseClickActive;
    private long mouseClickSuppressUntilMs;
    private boolean activityResumed;
    private boolean emulatorUiActive;
    private boolean toolsUiActive;
    private boolean apuPlayerUiActive;
    private final ArrayList<ApuLibraryEntry> apuBbkEntries = new ArrayList<>();
    private final ArrayList<ApuPlaylistItem> apuPlaylist = new ArrayList<>();
    private final HashSet<String> apuExpandedCategories = new HashSet<>();
    private final Object apuNativeProbeLock = new Object();
    private int apuPlaylistIndex = -1;
    private int apuMutedChannels;
    private long apuPlaybackStartedAtMs;
    private boolean apuPlaybackClockActive;
    private final Runnable apuProgressTicker = this::tickApuPlaybackClock;
    private boolean autoMouseSwitchDone;
    private boolean userSelectedInputMode;
    private volatile boolean running;
    private Thread emulationThread;
    private long emulationLoadUptimeMs;
    private long nextSb2kIndicatorMs;

    private static final class DeviceProfile {
        final int machine;
        final String name;
        final String assetDir;
        final String biosAsset;
        final String userFolder;
        final int iconResId;
        final String launcherTitle;
        final String launcherAbout;

        DeviceProfile(int machine, String name, String assetDir, String biosAsset,
                      String userFolder, int iconResId, String launcherTitle, String launcherAbout) {
            this.machine = machine;
            this.name = name;
            this.assetDir = assetDir;
            this.biosAsset = biosAsset;
            this.userFolder = userFolder;
            this.iconResId = iconResId;
            this.launcherTitle = launcherTitle;
            this.launcherAbout = launcherAbout;
        }
    }

    private static final class ApuLibraryEntry {
        final File file;
        final String title;
        final String category;
        final String detail;
        final String sectionDetail;
        final String kind;
        final boolean playable;
        final ArrayList<ApuTrack> tracks = new ArrayList<>();

        ApuLibraryEntry(File file, String title, String category, String detail,
                        String sectionDetail, String kind, boolean playable) {
            this.file = file;
            this.title = title;
            this.category = category;
            this.detail = detail;
            this.sectionDetail = sectionDetail;
            this.kind = kind;
            this.playable = playable;
        }
    }

    private static final class ApuTrack {
        final int index;
        final String title;
        final String detail;
        final boolean playable;

        ApuTrack(int index, String title) {
            this(index, title, "", true);
        }

        ApuTrack(int index, String title, String detail, boolean playable) {
            this.index = index;
            this.title = title;
            this.detail = detail;
            this.playable = playable;
        }
    }

    private static final class ApuPlaylistItem {
        final ApuLibraryEntry entry;
        final ApuTrack track;

        ApuPlaylistItem(ApuLibraryEntry entry, ApuTrack track) {
            this.entry = entry;
            this.track = track;
        }
    }

    private static final class ApuScanResult {
        final ArrayList<ApuLibraryEntry> entries;
        final String rootLabel;
        final boolean fromCache;
        final int scannedFiles;

        ApuScanResult(ArrayList<ApuLibraryEntry> entries, String rootLabel,
                      boolean fromCache, int scannedFiles) {
            this.entries = entries;
            this.rootLabel = rootLabel;
            this.fromCache = fromCache;
            this.scannedFiles = scannedFiles;
        }
    }

    private static final class ApuScanRoot {
        final File dir;
        final String label;

        ApuScanRoot(File dir, String label) {
            this.dir = dir;
            this.label = label;
        }
    }

    private static final class ApuFileCandidate {
        final File root;
        final File file;
        final String kind;
        final String relative;

        ApuFileCandidate(File root, File file, String kind, String relative) {
            this.root = root;
            this.file = file;
            this.kind = kind;
            this.relative = relative;
        }
    }

    private static final class BbkMusicProfile {
        final int trackCount;
        final int loaderRecordCount;
        final String loaderName;

        BbkMusicProfile(int trackCount, int loaderRecordCount, String loaderName) {
            this.trackCount = trackCount;
            this.loaderRecordCount = loaderRecordCount;
            this.loaderName = loaderName;
        }
    }

    private static final class BbkProgramInfo {
        final int loadAddress;
        final int payloadOffset;
        final int payloadSize;
        final int accessibleSize;

        BbkProgramInfo(int loadAddress, int payloadOffset, int payloadSize,
                       int accessibleSize) {
            this.loadAddress = loadAddress;
            this.payloadOffset = payloadOffset;
            this.payloadSize = payloadSize;
            this.accessibleSize = accessibleSize;
        }
    }

    private static final class BbkGenericMusicTrack {
        final String sourceName;
        final int entry;
        final String method;

        BbkGenericMusicTrack(String sourceName, int entry, String method) {
            this.sourceName = sourceName;
            this.entry = entry;
            this.method = method;
        }
    }

    private static final class BbkLoaderRecord {
        final String name;
        final int page;
        final int address;

        BbkLoaderRecord(String name, int page, int address) {
            this.name = name;
            this.page = page;
            this.address = address;
        }
    }

    private static final class BbkLoadedRange {
        final int physical;
        final int address;
        final int size;

        BbkLoadedRange(int physical, int address, int size) {
            this.physical = physical;
            this.address = address;
            this.size = size;
        }
    }

    private static final class BbkFatFile {
        final String name;
        final String shortName;
        final int startCluster;
        final int size;

        BbkFatFile(String name, String shortName, int startCluster, int size) {
            this.name = name;
            this.shortName = shortName;
            this.startCluster = startCluster;
            this.size = size;
        }
    }

    private static final class Fat12Layout {
        final int bytesPerSector;
        final int sectorsPerCluster;
        final int reservedSectors;
        final int fatCount;
        final int rootEntryCount;
        final int totalSectors;
        final int fatSectors;
        final int fatOffset;
        final int rootDirOffset;
        final int rootDirBytes;
        final int dataOffset;
        final int clusterBytes;

        Fat12Layout(int bytesPerSector, int sectorsPerCluster, int reservedSectors,
                    int fatCount, int rootEntryCount, int totalSectors, int fatSectors,
                    int fatOffset, int rootDirOffset, int rootDirBytes, int dataOffset) {
            this.bytesPerSector = bytesPerSector;
            this.sectorsPerCluster = sectorsPerCluster;
            this.reservedSectors = reservedSectors;
            this.fatCount = fatCount;
            this.rootEntryCount = rootEntryCount;
            this.totalSectors = totalSectors;
            this.fatSectors = fatSectors;
            this.fatOffset = fatOffset;
            this.rootDirOffset = rootDirOffset;
            this.rootDirBytes = rootDirBytes;
            this.dataOffset = dataOffset;
            this.clusterBytes = bytesPerSector * sectorsPerCluster;
        }

        static Fat12Layout parse(byte[] image) {
            if (image == null || image.length < 512) return null;
            int bytesPerSector = le16(image, 11);
            int sectorsPerCluster = image[13] & 0xFF;
            int reservedSectors = le16(image, 14);
            int fatCount = image[16] & 0xFF;
            int rootEntryCount = le16(image, 17);
            int totalSectors = le16(image, 19);
            if (totalSectors == 0) totalSectors = le32(image, 32);
            int fatSectors = le16(image, 22);
            if (bytesPerSector < 128 || bytesPerSector > 4096 || sectorsPerCluster <= 0
                    || reservedSectors <= 0 || fatCount <= 0 || rootEntryCount <= 0
                    || totalSectors <= 0 || fatSectors <= 0) {
                return null;
            }
            int fatOffset = reservedSectors * bytesPerSector;
            int rootDirBytes = rootEntryCount * 32;
            int rootDirSectors = (rootDirBytes + bytesPerSector - 1) / bytesPerSector;
            int rootDirOffset = fatOffset + fatCount * fatSectors * bytesPerSector;
            int dataOffset = rootDirOffset + rootDirSectors * bytesPerSector;
            if (fatOffset < 0 || rootDirOffset < 0 || dataOffset < 0
                    || fatOffset >= image.length || rootDirOffset + rootDirBytes > image.length) {
                return null;
            }
            return new Fat12Layout(bytesPerSector, sectorsPerCluster, reservedSectors,
                    fatCount, rootEntryCount, totalSectors, fatSectors, fatOffset,
                    rootDirOffset, rootDirBytes, dataOffset);
        }

        int nextCluster(byte[] image, int cluster) {
            int offset = fatOffset + cluster + (cluster / 2);
            if (offset + 1 >= image.length) return 0xFFF;
            int value = (image[offset] & 0xFF) | ((image[offset + 1] & 0xFF) << 8);
            if ((cluster & 1) == 0) {
                return value & 0x0FFF;
            }
            return (value >> 4) & 0x0FFF;
        }

        private static int le16(byte[] data, int offset) {
            if (offset + 1 >= data.length) return 0;
            return (data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8);
        }

        private static int le32(byte[] data, int offset) {
            if (offset + 3 >= data.length) return 0;
            return (data[offset] & 0xFF)
                    | ((data[offset + 1] & 0xFF) << 8)
                    | ((data[offset + 2] & 0xFF) << 16)
                    | ((data[offset + 3] & 0xFF) << 24);
        }
    }

    private final Runnable frameTick = new Runnable() {
        @Override
        public void run() {
            if (!running || emulatorView == null || diskLedView == null || diskSaveButton == null) {
                return;
            }

            if (nativeIsLoaded()) {
                emulatorView.refreshFromNative();
                diskLedView.setActive(nativeDiskAccess());
                diskSaveButton.setDirty(nativeDiskDirty());
                autoSwitchToMouseModeIfRequested();
                pollVirtualPrinter();
            } else {
                diskLedView.setActive(false);
                diskSaveButton.setDirty(false);
            }
            handler.postDelayed(this, RENDER_DELAY_MS);
        }
    };

    private final Runnable mouseTapRelease = () -> {
        syntheticMouseClickActive = false;
        mouseButtons &= ~MOUSE_LEFT;
        nativeSetMouse(mouseButtons, 0, 0);
        if (gamepadView != null) gamepadView.invalidate();
    };

    private final Choreographer.FrameCallback sb2kFrameTick = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (!running || currentDevice.machine != MACHINE_SB2K
                    || emulatorView == null || diskLedView == null || diskSaveButton == null) {
                return;
            }

            if (nativeIsLoaded()) {
                emulatorView.refreshFromNative(true);
                long now = SystemClock.uptimeMillis();
                if (now >= nextSb2kIndicatorMs) {
                    diskLedView.setActive(nativeDiskAccess());
                    diskSaveButton.setDirty(nativeDiskDirty());
                    nextSb2kIndicatorMs = now + 100;
                }
                autoSwitchToMouseModeIfRequested();
                pollVirtualPrinter();
            } else {
                diskLedView.setActive(false);
                diskSaveButton.setDirty(false);
                nextSb2kIndicatorMs = 0;
            }
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        hideSystemBars();
        setupDebugLogging();
        ensureUserImageDirectories();
        appendDebugLog("App onCreate");

        showHome();
        handleLaunchIntent(getIntent());
        promptForPublicStorageAccessIfNeeded();
    }

    private void showHome() {
        stopToolsRuntime();
        stopEmulatorRuntime();
        stopScreenRecording(false);
        finishVirtualPrinter(false);
        clearInputState();
        nativeUnload();
        appendDebugLog("showHome");
        currentRomPath = null;
        currentDiskPath = null;
        currentImageName = null;
        currentDiskReadOnly = false;
        setPreferredRefreshRate(0f);
        emulatorUiActive = false;
        toolsUiActive = false;
        apuPlayerUiActive = false;
        autoMouseSwitchDone = false;
        userSelectedInputMode = false;
        emulatorView = null;
        gamepadView = null;
        modeButton = null;
        diskLedView = null;
        diskSaveButton = null;
        captureButton = null;
        printerButton = null;
        currentImageLabel = null;
        apuPlayerNowLabel = null;
        topBar = null;

        HomeRootLayout homeRoot = new HomeRootLayout(this);
        homeRoot.setBackgroundColor(0xFF05080A);
        HomeMatrixRainView matrixRain = new HomeMatrixRainView(this);
        homeRoot.addView(matrixRain, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(24), dp(52), dp(24), dp(24));
        homeRoot.addView(root, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.HORIZONTAL);
        grid.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams gridParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        gridParams.topMargin = dp(96);
        root.addView(grid, gridParams);

        LinearLayout bbkItem = makeHomeIcon(BBK_PROFILE.name, BBK_PROFILE.iconResId);
        bbkItem.setOnClickListener(v -> showDeviceEmulator(BBK_PROFILE, true));
        grid.addView(bbkItem, new LinearLayout.LayoutParams(dp(128), dp(184)));

        LinearLayout sb2kItem = makeHomeIcon(SB2K_PROFILE.name, SB2K_PROFILE.iconResId);
        sb2kItem.setOnClickListener(v -> showDeviceEmulator(SB2K_PROFILE, true));
        LinearLayout.LayoutParams sb2kParams = new LinearLayout.LayoutParams(dp(128), dp(184));
        sb2kParams.leftMargin = dp(16);
        grid.addView(sb2kItem, sb2kParams);

        LinearLayout secondRow = new LinearLayout(this);
        secondRow.setOrientation(LinearLayout.HORIZONTAL);
        secondRow.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams secondRowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        secondRowParams.topMargin = dp(18);
        root.addView(secondRow, secondRowParams);

        LinearLayout yuxingItem = makeHomeIcon(YUXING_98_PROFILE.name, YUXING_98_PROFILE.iconResId);
        yuxingItem.setOnClickListener(v -> showDeviceEmulator(YUXING_98_PROFILE, true));
        secondRow.addView(yuxingItem, new LinearLayout.LayoutParams(dp(128), dp(184)));
        LinearLayout yuxingVcdItem = makeHomeIcon(
                YUXING_VCD_PLAYER_PROFILE.name, YUXING_VCD_PLAYER_PROFILE.iconResId);
        yuxingVcdItem.setOnClickListener(v -> showDeviceEmulator(YUXING_VCD_PLAYER_PROFILE, true));
        LinearLayout.LayoutParams yuxingVcdParams = new LinearLayout.LayoutParams(dp(128), dp(184));
        yuxingVcdParams.leftMargin = dp(16);
        secondRow.addView(yuxingVcdItem, yuxingVcdParams);

        View homeSpacer = new View(this);
        root.addView(homeSpacer, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView versionLabel = makeVersionLabel();
        LinearLayout.LayoutParams versionParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        versionParams.bottomMargin = dp(8);
        root.addView(versionLabel, versionParams);

        LinearLayout footer = makeHomeFooter();
        root.addView(footer, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(42)));

        setContentView(homeRoot, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        applyRequestedFrameRate(homeRoot, 0f);
        applyHomeSafeAreaInsets(root);
    }

    private LinearLayout makeHomeIcon(String label, int iconResId) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER_HORIZONTAL);
        item.setClickable(true);
        item.setFocusable(true);
        item.setPadding(dp(8), dp(6), dp(8), dp(6));

        ImageView icon = new ImageView(this);
        icon.setImageResource(iconResId);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setAdjustViewBounds(false);
        icon.setContentDescription(label);
        item.addView(icon, new LinearLayout.LayoutParams(dp(116), dp(142)));

        TextView name = new TextView(this);
        name.setText(label);
        name.setTextColor(0xFFEAF0F4);
        name.setTextSize(14);
        name.setGravity(Gravity.CENTER);
        name.setMaxLines(2);
        name.setIncludeFontPadding(false);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        nameParams.topMargin = dp(10);
        item.addView(name, nameParams);
        return item;
    }

    private LinearLayout makeHomeFooter() {
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);

        TextView privacy = makeFooterLink("隐私 / Privacy", Gravity.LEFT | Gravity.CENTER_VERTICAL);
        privacy.setOnClickListener(v -> showPrivacyDialog());
        footer.addView(privacy, new LinearLayout.LayoutParams(0, dp(40), 1f));

        TextView tools = makeFooterLink("Tools", Gravity.CENTER);
        tools.setTextColor(0xFF4AE283);
        tools.setOnClickListener(v -> showTools());
        footer.addView(tools, new LinearLayout.LayoutParams(0, dp(40), 1f));

        TextView about = makeFooterLink("About", Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        about.setOnClickListener(v -> showAboutDialog());
        footer.addView(about, new LinearLayout.LayoutParams(0, dp(40), 1f));
        return footer;
    }

    private TextView makeFooterLink(String text, int gravity) {
        TextView link = new TextView(this);
        link.setText(text);
        link.setTextColor(0xFF8EC8FF);
        link.setTextSize(13);
        link.setTypeface(Typeface.DEFAULT_BOLD);
        link.setGravity(gravity);
        link.setIncludeFontPadding(false);
        link.setPadding(dp(4), 0, dp(4), 0);
        link.setClickable(true);
        link.setFocusable(true);
        return link;
    }

    private void showPrivacyDialog() {
        showDialogMessage("隐私 / Privacy", PRIVACY_TEXT);
    }

    private void showAboutDialog() {
        showDialogMessage("About", ABOUT_TEXT);
    }

    private void prepareToolsMode() {
        stopToolsRuntime();
        stopEmulatorRuntime();
        stopScreenRecording(false);
        finishVirtualPrinter(false);
        clearInputState();
        nativeUnload();
        setPreferredRefreshRate(0f);
        emulatorUiActive = false;
        toolsUiActive = true;
    }

    private void stopToolsRuntime() {
        stopApuPlaybackClock();
        if (apuWaveformView != null) {
            apuWaveformView.setActive(false);
        }
        stopNsfAudioOutput();
        nativeNsfStop();
        nativeNsfRelease();
        stopBbkImgMusicAudioOutput();
        nativeBbkImgMusicStop();
        nativeBbkImgMusicRelease();
    }

    private void showTools() {
        prepareToolsMode();
        apuPlayerUiActive = false;

        FrameLayout shell = new FrameLayout(this);
        shell.setBackgroundColor(0xFF05080A);
        shell.addView(new HomeMatrixRainView(this), new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(34), dp(18), dp(16));
        shell.addView(root, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(top, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(46)));

        TextView back = makeToolChromeButton("<");
        back.setOnClickListener(v -> showHome());
        top.addView(back, new LinearLayout.LayoutParams(dp(42), dp(38)));

        TextView title = new TextView(this);
        title.setText("Tools");
        title.setTextColor(0xFFE8FFF1);
        title.setTextSize(20);
        title.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setIncludeFontPadding(false);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        titleParams.leftMargin = dp(10);
        top.addView(title, titleParams);

        TextView state = new TextView(this);
        state.setText("EMU OFF");
        state.setTextColor(0xFF4AE283);
        state.setTextSize(12);
        state.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        state.setGravity(Gravity.CENTER);
        state.setIncludeFontPadding(false);
        top.addView(state, new LinearLayout.LayoutParams(dp(82), dp(38)));

        TextView status = new TextView(this);
        status.setText("TOOLS 独立工具区 · 当前不运行模拟器核心");
        status.setTextColor(0xFF8EA7A0);
        status.setTextSize(12);
        status.setTypeface(Typeface.MONOSPACE);
        status.setIncludeFontPadding(false);
        status.setPadding(dp(2), dp(8), dp(2), dp(8));
        root.addView(status, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        addDiskSectionHeader(list, "功能", "Tools Home", 0xFF4AE283);
        addDiskActionRow(list, "APU Player",
                "BBK 镜像音乐 · 独立 6502/APU · 真实四通道波形",
                0xFFE8FFF1,
                this::showApuPlayer);
        addDiskEmptyRow(list, "后续 Tools 功能会继续放在这里，和模拟器运行态保持隔离。");

        setContentView(shell, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        applyRequestedFrameRate(shell, 0f);
        applyToolsSafeAreaInsets(root);
    }

    private void showApuPlayer() {
        prepareToolsMode();
        apuPlayerUiActive = true;
        apuPlayerNowLabel = null;
        apuPlayerStatusLabel = null;
        apuPlayerPlayButton = null;
        apuPlayerTimeLabel = null;
        apuWaveformView = null;
        apuProgressView = null;
        apuExpandedCategories.clear();
        stopApuPlaybackClock();

        FrameLayout shell = new FrameLayout(this);
        shell.setBackgroundColor(0xFF05080A);
        shell.addView(new HomeMatrixRainView(this), new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(34), dp(18), dp(16));
        shell.addView(root, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(top, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(46)));

        TextView back = makeToolChromeButton("<");
        back.setOnClickListener(v -> {
            stopToolsRuntime();
            showTools();
        });
        top.addView(back, new LinearLayout.LayoutParams(dp(74), dp(38)));

        TextView title = new TextView(this);
        title.setText("APU Player");
        title.setTextColor(0xFFE8FFF1);
        title.setTextSize(20);
        title.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        title.setIncludeFontPadding(false);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        top.addView(title, titleParams);

        TextView scanButton = makeToolChromeButton("SCAN");
        top.addView(scanButton, new LinearLayout.LayoutParams(dp(74), dp(38)));

        TextView status = new TextView(this);
        status.setTextColor(0xFF8EA7A0);
        status.setTextSize(12);
        status.setTypeface(Typeface.MONOSPACE);
        status.setIncludeFontPadding(false);
        status.setPadding(dp(2), dp(8), dp(2), dp(8));
        root.addView(status, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout player = makeApuPlayerPanel();
        LinearLayout.LayoutParams playerParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(222));
        playerParams.topMargin = dp(8);
        root.addView(player, playerParams);

        scanButton.setOnClickListener(v -> startApuLibraryScan(list, status));

        setContentView(shell, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        applyRequestedFrameRate(shell, 0f);
        applyToolsSafeAreaInsets(root);
        startApuLibraryScan(list, status);
    }

    private TextView makeToolChromeButton(String text) {
        TextView button = new TextView(this);
        button.setText(text);
        button.setTextColor(0xFF4AE283);
        button.setTextSize(13);
        button.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        button.setGravity(Gravity.CENTER);
        button.setIncludeFontPadding(false);
        button.setBackgroundColor(0x3322D46B);
        button.setClickable(true);
        button.setFocusable(true);
        return button;
    }

    private LinearLayout makeApuPlayerPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(12), dp(10), dp(12), dp(10));
        panel.setBackgroundColor(0xCC07100D);

        ApuWaveformView waveform = new ApuWaveformView(this);
        apuWaveformView = waveform;
        waveform.setMutedChannels(apuMutedChannels);
        panel.addView(waveform, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView now = new TextView(this);
        now.setText("APU PLAYER IDLE");
        now.setTextColor(0xFFE8FFF1);
        now.setTextSize(13);
        now.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        now.setIncludeFontPadding(false);
        apuPlayerNowLabel = now;
        LinearLayout.LayoutParams nowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        nowParams.topMargin = dp(8);
        panel.addView(now, nowParams);

        TextView hint = new TextView(this);
        hint.setText("P1 / P2 / TRI / NOI · tap lane to mute");
        hint.setTextColor(0xFF8EA7A0);
        hint.setTextSize(11);
        hint.setSingleLine(true);
        hint.setTypeface(Typeface.MONOSPACE);
        hint.setIncludeFontPadding(false);
        apuPlayerStatusLabel = hint;
        LinearLayout.LayoutParams hintParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hintParams.topMargin = dp(5);
        panel.addView(hint, hintParams);

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        TextView prev = makeToolChromeButton("|<");
        TextView play = makeToolChromeButton("PLAY");
        TextView stop = makeToolChromeButton("STOP");
        TextView next = makeToolChromeButton(">|");
        apuPlayerPlayButton = play;
        prev.setOnClickListener(v -> playApuPlaylistOffset(-1));
        play.setOnClickListener(v -> playApuCurrentOrFirst());
        stop.setOnClickListener(v -> stopCurrentApuPlayback());
        next.setOnClickListener(v -> playApuPlaylistOffset(1));
        TextView[] buttons = {prev, play, stop, next};
        for (TextView button : buttons) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(30), 1f);
            params.leftMargin = dp(3);
            params.rightMargin = dp(3);
            controls.addView(button, params);
        }
        LinearLayout.LayoutParams controlParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(34));
        controlParams.topMargin = dp(8);
        panel.addView(controls, controlParams);

        ApuProgressView progress = new ApuProgressView(this);
        apuProgressView = progress;
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(8));
        progressParams.topMargin = dp(7);
        panel.addView(progress, progressParams);

        TextView time = new TextView(this);
        time.setText("00:00 / --:--");
        time.setTextColor(0xFF8EA7A0);
        time.setTextSize(10);
        time.setGravity(Gravity.RIGHT);
        time.setTypeface(Typeface.MONOSPACE);
        time.setIncludeFontPadding(false);
        apuPlayerTimeLabel = time;
        LinearLayout.LayoutParams timeParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        timeParams.topMargin = dp(4);
        panel.addView(time, timeParams);
        return panel;
    }

    private void applyToolsSafeAreaInsets(LinearLayout root) {
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int safeTop = dp(34);
            int safeBottom = dp(16);
            if (android.os.Build.VERSION.SDK_INT >= 28 && insets.getDisplayCutout() != null) {
                safeTop = Math.max(safeTop,
                        Math.min(insets.getDisplayCutout().getSafeInsetTop() + dp(12), dp(64)));
                safeBottom = Math.max(safeBottom,
                        insets.getDisplayCutout().getSafeInsetBottom() + dp(12));
            }
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets nav = insets.getInsets(WindowInsets.Type.navigationBars());
                safeBottom = Math.max(safeBottom, nav.bottom + dp(12));
            }
            root.setPadding(dp(18), safeTop, dp(18), safeBottom);
            return insets;
        });
        root.requestApplyInsets();
    }

    private void startApuLibraryScan(LinearLayout list, TextView status) {
        stopCurrentApuPlayback();
        ensureDir(new File(userImageRoot(), APU_NSF_USER_FOLDER));
        list.removeAllViews();
        addDiskEmptyRow(list, "正在扫描 APU 音乐库...");
        status.setText("SCAN APU LIBRARY");
        new Thread(() -> {
            ApuScanResult result = scanApuLibrary();
            handler.post(() -> {
                if (!toolsUiActive || !apuPlayerUiActive) return;
                renderApuLibrary(list, status, result);
            });
        }, "APUScanner").start();
    }

    private void renderApuLibrary(LinearLayout list, TextView status, ApuScanResult result) {
        list.removeAllViews();
        apuBbkEntries.clear();
        apuBbkEntries.addAll(result.entries);
        rebuildApuPlaylist();

        int trackCount = 0;
        int indexedTrackCount = 0;
        for (ApuLibraryEntry entry : result.entries) {
            trackCount += countApuPlayableTracks(entry);
            indexedTrackCount += entry.tracks.size();
        }
        String source = result.fromCache ? "CACHE" : "SCAN";
        status.setText(source + " · APU FILES " + result.entries.size()
                + " · TRACKS " + indexedTrackCount
                + " · PLAYABLE " + trackCount + " · SCANNED " + result.scannedFiles);
        if (apuPlayerStatusLabel != null) {
            apuPlayerStatusLabel.setText(result.rootLabel);
        }
        if (result.entries.isEmpty()) {
            addDiskEmptyRow(list, "没有找到可独立播放的 BBK IMG 或 NSF 音乐。");
            return;
        }

        String currentCategory = null;
        for (ApuLibraryEntry entry : result.entries) {
            if (!entry.category.equals(currentCategory)) {
                currentCategory = entry.category;
                String category = currentCategory;
                boolean expanded = apuExpandedCategories.contains(category);
                addApuSectionHeader(list, category,
                        apuSectionDetail(result.entries, category),
                        apuSectionColor(category), expanded,
                        () -> {
                            if (apuExpandedCategories.contains(category)) {
                                apuExpandedCategories.remove(category);
                            } else {
                                apuExpandedCategories.add(category);
                            }
                            renderApuLibrary(list, status, result);
                        });
            }
            if (!apuExpandedCategories.contains(currentCategory)) continue;
            addApuEntryRow(list, entry);
        }
    }

    private int countApuPlayableTracks(ApuLibraryEntry entry) {
        int count = 0;
        for (ApuTrack track : entry.tracks) {
            if (track.playable) count++;
        }
        return count;
    }

    private boolean hasPlayableTracks(ApuLibraryEntry entry) {
        return countApuPlayableTracks(entry) > 0;
    }

    private String apuSectionDetail(ArrayList<ApuLibraryEntry> entries, String category) {
        int fileCount = 0;
        int indexedTracks = 0;
        int playableTracks = 0;
        for (ApuLibraryEntry entry : entries) {
            if (!entry.category.equals(category)) continue;
            fileCount++;
            indexedTracks += entry.tracks.size();
            playableTracks += countApuPlayableTracks(entry);
        }
        return "find " + fileCount + " " + apuSectionUnit(category)
                + " · " + indexedTracks + " tracks · " + playableTracks + " playable";
    }

    private String apuSectionUnit(String category) {
        if (APU_CATEGORY_BBK_PLAYABLE.equals(category)
                || APU_CATEGORY_BBK_INDEX.equals(category)
                || "BBK 镜像音乐".equals(category)) return "IMG";
        if (APU_CATEGORY_NSF.equals(category)) return "APU";
        return "FILE";
    }

    private int apuSectionColor(String category) {
        if (APU_CATEGORY_NSF.equals(category)) return 0xFF35C7FF;
        if (APU_CATEGORY_BBK_INDEX.equals(category)) return 0xFFFFD166;
        return 0xFF4AE283;
    }

    private void addApuSectionHeader(LinearLayout parent, String title, String detail,
                                     int color, boolean expanded, Runnable action) {
        LinearLayout row = makeDiskRow(action);
        TextView titleView = makeDiskRowTitle((expanded ? "- " : "+ ") + title,
                color, true);
        TextView detailView = makeDiskRowDetail(detail);
        row.addView(titleView);
        row.addView(detailView);
        parent.addView(row);
        addDivider(parent);
    }

    private void addApuEntryRow(LinearLayout parent, ApuLibraryEntry entry) {
        LinearLayout row = makeDiskRow(() -> showApuEntry(entry));
        TextView title = makeDiskRowTitle(entry.title,
                hasPlayableTracks(entry) ? 0xFFE8FFF1 : 0xFFB7C5BD, false);
        TextView detail = makeDiskRowDetail(entry.detail);
        row.addView(title);
        row.addView(detail);
        parent.addView(row);
        addDivider(parent);
    }

    private void showApuEntry(ApuLibraryEntry entry) {
        if (entry.tracks.isEmpty() || !hasPlayableTracks(entry)) {
            showDialogMessage("APU Player",
                    entry.title + "\n\n" + entry.detail + "\n\n"
                            + "当前仅识别到音乐资源线索，暂未生成可独立播放曲目。");
            return;
        }
        showApuTrackList(entry);
    }

    private void showApuTrackList(ApuLibraryEntry entry) {
        final AlertDialog[] dialogRef = new AlertDialog[1];
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, dp(4), 0, dp(4));

        int playableCount = countApuPlayableTracks(entry);
        int indexedOnlyCount = Math.max(0, entry.tracks.size() - playableCount);
        addDiskSectionHeader(content, entry.title, playableCount + " tracks", 0xFF4AE283);
        for (ApuTrack track : entry.tracks) {
            if (!track.playable) continue;
            String detail = track.detail == null || track.detail.isEmpty()
                    ? "APU item " + track.index
                    : track.detail;
            Runnable action = () -> {
                if (dialogRef[0] != null) dialogRef[0].dismiss();
                playApuTrack(entry, track);
            };
            addDiskActionRow(content, track.title, detail, 0xFFE8FFF1, action);
        }
        if (indexedOnlyCount > 0) {
            addDiskEmptyRow(content, "另有 " + indexedOnlyCount + " 个音乐资源线索未开放播放");
        }

        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        dialogRef[0] = new AlertDialog.Builder(this)
                .setTitle("APU Player")
                .setView(scroll)
                .setPositiveButton("关闭", null)
                .show();
    }

    private void playApuTrack(ApuLibraryEntry entry, ApuTrack track) {
        int index = findApuPlaylistIndex(entry, track);
        if (index >= 0) {
            apuPlaylistIndex = index;
        }
        playApuPlaylistItem(new ApuPlaylistItem(entry, track));
    }

    private void playNsfTrack(ApuLibraryEntry entry, ApuTrack track) {
        playApuTrack(entry, track);
    }

    private void playNsfPlaylistItem(ApuPlaylistItem item) {
        prepareToolsMode();
        apuPlayerUiActive = true;
        stopNsfAudioOutput();
        stopBbkImgMusicAudioOutput();
        nativeBbkImgMusicRelease();
        nativeNsfRelease();
        if (apuWaveformView != null) {
            apuWaveformView.setActive(false);
        }
        if (!nativeNsfLoad(item.entry.file.getAbsolutePath())) {
            showDialogMessage("NSF Engine", nativeNsfLastError());
            return;
        }
        if (!nativeNsfSelectTrack(item.track.index)) {
            showDialogMessage("NSF Engine", nativeNsfLastError());
            nativeNsfRelease();
            return;
        }
        if (!nativeNsfStart()) {
            showDialogMessage("NSF Engine",
                    item.entry.title + " / " + item.track.title + "\n\n"
                            + nativeNsfLastError() + "\n\n"
                            + "独立 NSF engine 接口已经建立，当前不会借用或启动主模拟器核心。");
            if (apuPlayerNowLabel != null) {
                apuPlayerNowLabel.setText("NSF ENGINE STOPPED");
            }
            nativeNsfRelease();
            return;
        }
        syncApuMutedChannels();
        updateApuMuteStatusHint();
        nsfAudioOutput = new NsfAudioOutput();
        nsfAudioOutput.start();
        startApuPlaybackClock();
        if (apuWaveformView != null) {
            apuWaveformView.setActive(true, APU_KIND_NSF);
        }
        if (apuPlayerNowLabel != null) {
            apuPlayerNowLabel.setText("PLAYING " + item.entry.title + " / " + item.track.title);
        }
        if (apuPlayerPlayButton != null) {
            apuPlayerPlayButton.setText("PLAY");
        }
        Toast.makeText(this, "NSF: " + item.entry.title + " / " + item.track.title,
                Toast.LENGTH_SHORT).show();
    }

    private void stopNsfAudioOutput() {
        if (nsfAudioOutput != null) {
            nsfAudioOutput.stop();
            nsfAudioOutput = null;
        }
    }

    private void rebuildApuPlaylist() {
        apuPlaylist.clear();
        for (ApuLibraryEntry entry : apuBbkEntries) {
            for (ApuTrack track : entry.tracks) {
                if (track.playable) {
                    apuPlaylist.add(new ApuPlaylistItem(entry, track));
                }
            }
        }
        if (apuPlaylistIndex >= apuPlaylist.size()) {
            apuPlaylistIndex = -1;
        }
    }

    private int findApuPlaylistIndex(ApuLibraryEntry entry, ApuTrack track) {
        for (int i = 0; i < apuPlaylist.size(); i++) {
            ApuPlaylistItem item = apuPlaylist.get(i);
            if (item.entry.file.equals(entry.file) && item.track.index == track.index) {
                return i;
            }
        }
        return -1;
    }

    private void playApuCurrentOrFirst() {
        if (apuPlaylist.isEmpty()) {
            showDialogMessage("APU Player", "当前没有可播放的 APU 曲目。");
            return;
        }
        if (apuPlaylistIndex < 0 || apuPlaylistIndex >= apuPlaylist.size()) {
            apuPlaylistIndex = 0;
        }
        playApuPlaylistItem(apuPlaylist.get(apuPlaylistIndex));
    }

    private void playApuPlaylistOffset(int offset) {
        if (apuPlaylist.isEmpty()) {
            showDialogMessage("APU Player", "当前没有可播放的 APU 曲目。");
            return;
        }
        if (apuPlaylistIndex < 0 || apuPlaylistIndex >= apuPlaylist.size()) {
            apuPlaylistIndex = offset < 0 ? apuPlaylist.size() - 1 : 0;
        } else {
            apuPlaylistIndex = (apuPlaylistIndex + offset + apuPlaylist.size()) % apuPlaylist.size();
        }
        playApuPlaylistItem(apuPlaylist.get(apuPlaylistIndex));
    }

    private void stopCurrentApuPlayback() {
        stopNsfAudioOutput();
        nativeNsfStop();
        nativeNsfRelease();
        stopBbkImgMusicAudioOutput();
        nativeBbkImgMusicStop();
        nativeBbkImgMusicRelease();
        stopApuPlaybackClock();
        if (apuWaveformView != null) {
            apuWaveformView.setActive(false);
        }
        if (apuPlayerNowLabel != null) {
            apuPlayerNowLabel.setText("APU PLAYER IDLE");
        }
        if (apuPlayerPlayButton != null) {
            apuPlayerPlayButton.setText("PLAY");
        }
    }

    private void startApuPlaybackClock() {
        apuPlaybackStartedAtMs = SystemClock.uptimeMillis();
        apuPlaybackClockActive = true;
        handler.removeCallbacks(apuProgressTicker);
        updateApuProgressUi(0, true);
        handler.post(apuProgressTicker);
    }

    private void stopApuPlaybackClock() {
        apuPlaybackClockActive = false;
        handler.removeCallbacks(apuProgressTicker);
        updateApuProgressUi(0, false);
    }

    private void tickApuPlaybackClock() {
        if (!apuPlaybackClockActive) return;
        long elapsed = Math.max(0, SystemClock.uptimeMillis() - apuPlaybackStartedAtMs);
        updateApuProgressUi(elapsed, true);
        handler.postDelayed(apuProgressTicker, 100);
    }

    private void updateApuProgressUi(long elapsedMs, boolean active) {
        if (apuPlayerTimeLabel != null) {
            apuPlayerTimeLabel.setText(formatApuElapsedTime(elapsedMs) + " / --:--");
        }
        if (apuProgressView != null) {
            apuProgressView.setProgress(active, elapsedMs);
        }
    }

    private String formatApuElapsedTime(long elapsedMs) {
        long totalSeconds = Math.max(0, elapsedMs / 1000L);
        long minutes = totalSeconds / 60L;
        long seconds = totalSeconds % 60L;
        return String.format(Locale.US, "%02d:%02d", minutes, seconds);
    }

    private void playBbkImgMusicTrack(ApuLibraryEntry entry, ApuTrack track) {
        playApuTrack(entry, track);
    }

    private void playApuPlaylistItem(ApuPlaylistItem item) {
        if (APU_KIND_NSF.equals(item.entry.kind)) {
            playNsfPlaylistItem(item);
            return;
        }
        if (!APU_KIND_BBK_IMG.equals(item.entry.kind)) {
            showDialogMessage("APU Player", "暂不支持播放该类型：" + item.entry.kind);
            return;
        }
        playBbkImgMusicPlaylistItem(item);
    }

    private void playBbkImgMusicPlaylistItem(ApuPlaylistItem item) {
        prepareToolsMode();
        apuPlayerUiActive = true;
        stopNsfAudioOutput();
        nativeNsfRelease();
        stopBbkImgMusicAudioOutput();
        nativeBbkImgMusicRelease();
        if (!nativeBbkImgMusicLoad(item.entry.file.getAbsolutePath())) {
            showDialogMessage("BBK IMG Engine", nativeBbkImgMusicLastError());
            return;
        }
        if (!nativeBbkImgMusicStart(item.track.index)) {
            showDialogMessage("BBK IMG Engine",
                    item.entry.title + " / " + item.track.title + "\n\n"
                            + nativeBbkImgMusicLastError() + "\n\n"
                            + "当前播放链路只运行 Tools 专用的 BBK IMG 音乐引擎，不会启动主模拟器核心。");
            if (apuPlayerNowLabel != null) {
                apuPlayerNowLabel.setText("BBK IMG ENGINE STOPPED");
            }
            nativeBbkImgMusicRelease();
            return;
        }
        syncApuMutedChannels();
        updateApuMuteStatusHint();
        bbkImgMusicAudioOutput = new BbkImgMusicAudioOutput();
        bbkImgMusicAudioOutput.start();
        startApuPlaybackClock();
        if (apuWaveformView != null) {
            apuWaveformView.setActive(true, APU_KIND_BBK_IMG);
        }
        if (apuPlayerNowLabel != null) {
            apuPlayerNowLabel.setText("PLAYING " + item.entry.title + " / " + item.track.title);
        }
        if (apuPlayerPlayButton != null) {
            apuPlayerPlayButton.setText("PLAY");
        }
        Toast.makeText(this, "BBK IMG: " + item.track.title, Toast.LENGTH_SHORT).show();
    }

    private void stopBbkImgMusicAudioOutput() {
        if (bbkImgMusicAudioOutput != null) {
            bbkImgMusicAudioOutput.stop();
            bbkImgMusicAudioOutput = null;
        }
    }

    private void toggleApuChannelMute(int channel) {
        if (channel < 0 || channel >= APU_WAVEFORM_CHANNELS) return;
        apuMutedChannels ^= (1 << channel);
        syncApuMutedChannels();
        updateApuMuteStatusHint();
    }

    private void syncApuMutedChannels() {
        int mask = apuMutedChannels & 0x0F;
        nativeNsfSetMutedChannels(mask);
        nativeBbkImgMusicSetMutedChannels(mask);
        if (apuWaveformView != null) {
            apuWaveformView.setMutedChannels(mask);
        }
    }

    private void updateApuMuteStatusHint() {
        if (apuPlayerStatusLabel == null) return;
        if ((apuMutedChannels & 0x0F) == 0) {
            apuPlayerStatusLabel.setText("P1 / P2 / TRI / NOI · tap lane to mute");
            return;
        }
        StringBuilder builder = new StringBuilder("MUTED ");
        boolean first = true;
        for (int channel = 0; channel < APU_WAVEFORM_CHANNELS; channel++) {
            if ((apuMutedChannels & (1 << channel)) == 0) continue;
            if (!first) builder.append(" / ");
            builder.append(apuChannelShortName(channel));
            first = false;
        }
        apuPlayerStatusLabel.setText(builder.toString());
    }

    private String apuChannelShortName(int channel) {
        switch (channel) {
            case APU_CHANNEL_P1:
                return "P1";
            case APU_CHANNEL_P2:
                return "P2";
            case APU_CHANNEL_TRI:
                return "TRI";
            case APU_CHANNEL_NOI:
                return "NOI";
            default:
                return "?";
        }
    }

    private ApuScanResult scanApuLibrary() {
        ArrayList<ApuScanRoot> bbkRoots = apuBbkScanRoots();
        ArrayList<ApuScanRoot> nsfRoots = apuNsfScanRoots();
        String rootLabel = apuRootLabel(bbkRoots, nsfRoots);
        String fingerprint = apuScanFingerprint(bbkRoots, nsfRoots);
        ApuScanResult cached = readApuScanCache(fingerprint, rootLabel);
        if (cached != null) return cached;

        ArrayList<ApuFileCandidate> candidates = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        for (ApuScanRoot root : bbkRoots) {
            collectApuCandidates(root.dir, root.dir, candidates, seen, APU_KIND_BBK_IMG, 0);
        }
        for (ApuScanRoot root : nsfRoots) {
            collectApuCandidates(root.dir, root.dir, candidates, seen, APU_KIND_NSF, 0);
        }
        ArrayList<ApuLibraryEntry> entries = parseApuCandidates(candidates);
        Collections.sort(entries, (a, b) -> {
            int categoryOrder = apuCategoryOrder(a.category) - apuCategoryOrder(b.category);
            if (categoryOrder != 0) return categoryOrder;
            return a.title.compareToIgnoreCase(b.title);
        });
        writeApuScanCache(fingerprint, entries, candidates.size());
        return new ApuScanResult(entries, rootLabel, false, candidates.size());
    }

    private int apuCategoryOrder(String category) {
        if (APU_CATEGORY_BBK_PLAYABLE.equals(category) || "BBK 镜像音乐".equals(category)) return 0;
        if (APU_CATEGORY_BBK_INDEX.equals(category)) return 1;
        if (APU_CATEGORY_NSF.equals(category)) return 2;
        return 3;
    }

    private void collectApuCandidates(File root, File dir, ArrayList<ApuFileCandidate> candidates,
                                      HashSet<String> seen, String kind, int depth) {
        if (candidates.size() >= APU_SCAN_MAX_FILES || depth > APU_SCAN_MAX_DEPTH
                || dir == null || !dir.exists() || !dir.isDirectory()) {
            return;
        }
        String dirKey = kind + "-dir:" + userImageKey(dir);
        if (seen.contains(dirKey)) return;
        seen.add(dirKey);
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File file : files) {
            if (candidates.size() >= APU_SCAN_MAX_FILES) return;
            if (file.isDirectory()) {
                collectApuCandidates(root, file, candidates, seen, kind, depth + 1);
                continue;
            }
            if (!file.isFile()) continue;
            boolean accepted = APU_KIND_NSF.equals(kind)
                    ? isNsfApuCandidateName(file.getName())
                    : isBbkApuCandidateName(file.getName());
            if (!accepted) continue;
            if (APU_KIND_NSF.equals(kind) && isNesBiosCandidate(file)) continue;
            String key = kind + "-file:" + userImageKey(file);
            if (seen.contains(key)) continue;
            seen.add(key);
            candidates.add(new ApuFileCandidate(root, file, kind, apuRelativePath(root, file)));
        }
    }

    private ArrayList<ApuLibraryEntry> parseApuCandidates(ArrayList<ApuFileCandidate> candidates) {
        ArrayList<ApuLibraryEntry> entries = new ArrayList<>();
        if (candidates.isEmpty()) return entries;
        int workers = Math.min(4, Math.max(1, Runtime.getRuntime().availableProcessors()));
        if (workers <= 1 || candidates.size() < 4) {
            for (ApuFileCandidate candidate : candidates) {
                addParsedApuEntry(entries, parseApuCandidate(candidate));
            }
            return entries;
        }
        ExecutorService executor = Executors.newFixedThreadPool(workers);
        ArrayList<Future<ApuLibraryEntry>> futures = new ArrayList<>(candidates.size());
        try {
            for (ApuFileCandidate candidate : candidates) {
                futures.add(executor.submit(() -> parseApuCandidate(candidate)));
            }
            for (Future<ApuLibraryEntry> future : futures) {
                try {
                    addParsedApuEntry(entries, future.get());
                } catch (Exception e) {
                    appendDebugLog("apu candidate scan failed: " + e.getMessage());
                }
            }
        } finally {
            executor.shutdownNow();
        }
        return entries;
    }

    private void addParsedApuEntry(ArrayList<ApuLibraryEntry> entries, ApuLibraryEntry entry) {
        if (entry != null && !entry.tracks.isEmpty()) {
            entries.add(entry);
        }
    }

    private ApuLibraryEntry parseApuCandidate(ApuFileCandidate candidate) {
        if (APU_KIND_NSF.equals(candidate.kind)) {
            return parseNsfEntry(candidate.file, candidate.relative);
        }
        return buildBbkApuLibraryEntry(candidate.root, candidate.file);
    }

    private boolean isBbkApuCandidateName(String name) {
        String lower = name.toLowerCase(Locale.US);
        return lower.endsWith(".img")
                || lower.endsWith(".ima")
                || lower.endsWith(".imz");
    }

    private boolean isNsfApuCandidateName(String name) {
        String lower = name.toLowerCase(Locale.US);
        return lower.endsWith(".nsf") || lower.endsWith(".nes");
    }

    private boolean isNesBiosCandidate(File file) {
        if (file == null) return false;
        String name = file.getName().toLowerCase(Locale.US);
        if (!name.endsWith(".nes")) return false;
        String path = userImageKey(file);
        return name.contains("bios")
                || name.contains("bbk_bios")
                || name.contains("sb2k")
                || name.contains("yx98")
                || name.contains("yuxing")
                || name.contains("vcd")
                || path.contains("/bbk_bios")
                || path.contains("/sb2k")
                || path.contains("/yx-vcd")
                || path.contains("/yuxing");
    }

    private boolean isApuCandidateName(String name) {
        return isBbkApuCandidateName(name) || isNsfApuCandidateName(name);
    }

    private ApuLibraryEntry buildBbkApuLibraryEntry(File root, File file) {
        String lower = file.getName().toLowerCase(Locale.US);
        String relative = apuRelativePath(root, file);
        if (lower.endsWith(".img") || lower.endsWith(".ima")) {
            return parseBbkImgMusicDiskEntry(file, relative, false);
        }
        if (lower.endsWith(".imz")) {
            return parseBbkImgMusicDiskEntry(file, relative, true);
        }
        return null;
    }

    private ArrayList<ApuScanRoot> apuBbkScanRoots() {
        ArrayList<ApuScanRoot> roots = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        addApuScanRoot(roots, seen, apuBbkPublicScanDir(), "SDCARD BBK");
        return roots;
    }

    private ArrayList<ApuScanRoot> apuNsfScanRoots() {
        ArrayList<ApuScanRoot> roots = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        addApuScanRoot(roots, seen, publicUserImageRoot(), "SDCARD APU");
        return roots;
    }

    private void addApuScanRoot(ArrayList<ApuScanRoot> roots, HashSet<String> seen,
                                File dir, String label) {
        if (dir == null || !dir.exists() || !dir.isDirectory()) return;
        String key = userImageKey(dir);
        if (seen.contains(key)) return;
        seen.add(key);
        roots.add(new ApuScanRoot(dir, label));
    }

    private String apuRootLabel(ArrayList<ApuScanRoot> bbkRoots, ArrayList<ApuScanRoot> nsfRoots) {
        ArrayList<String> labels = new ArrayList<>();
        for (ApuScanRoot root : bbkRoots) {
            labels.add(root.label + ":" + root.dir.getAbsolutePath());
        }
        if (bbkRoots.isEmpty()) {
            labels.add("BBK:" + apuBbkPublicScanDir().getAbsolutePath() + " unreadable/missing");
        }
        for (ApuScanRoot root : nsfRoots) {
            labels.add(root.label + ":" + root.dir.getAbsolutePath());
        }
        if (nsfRoots.isEmpty()) {
            labels.add("NSF:" + apuNsfPublicScanDir().getAbsolutePath() + " unreadable/missing");
        }
        return String.join(" · ", labels);
    }

    private File apuBbkPublicScanDir() {
        return new File(publicUserImageRoot(), BBK_PROFILE.userFolder);
    }

    private File apuNsfPublicScanDir() {
        return publicUserImageRoot();
    }

    private String apuScanFingerprint(ArrayList<ApuScanRoot> bbkRoots,
                                      ArrayList<ApuScanRoot> nsfRoots) {
        File publicDir = apuBbkPublicScanDir();
        File nsfDir = apuNsfPublicScanDir();
        StringBuilder builder = new StringBuilder("apu-v11-bbk-sustained-probe-notes\n");
        appendApuRootFingerprint(builder, "BBK", publicDir);
        appendApuRootFingerprint(builder, "NSF", nsfDir);
        for (ApuScanRoot root : bbkRoots) {
            builder.append("BBK|").append(root.label).append('|').append(userImageKey(root.dir)).append('\n');
            appendApuFingerprintDirectory(builder, root.dir, root.dir, 0);
        }
        for (ApuScanRoot root : nsfRoots) {
            builder.append("NSF|").append(root.label).append('|').append(userImageKey(root.dir)).append('\n');
            appendApuFingerprintDirectory(builder, root.dir, root.dir, 0);
        }
        return sha256(builder.toString());
    }

    private void appendApuRootFingerprint(StringBuilder builder, String label, File dir) {
        builder.append(label).append('|').append(dir.getAbsolutePath()).append('|')
                .append(dir.exists()).append('|')
                .append(dir.canRead()).append('\n');
    }

    private void appendApuFingerprintDirectory(StringBuilder builder, File root, File dir, int depth) {
        if (depth > APU_SCAN_MAX_DEPTH || dir == null || !dir.exists() || !dir.isDirectory()) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        ArrayList<File> sorted = new ArrayList<>();
        Collections.addAll(sorted, files);
        Collections.sort(sorted, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        for (File file : sorted) {
            if (file.isDirectory()) {
                appendApuFingerprintDirectory(builder, root, file, depth + 1);
            } else if (file.isFile() && isApuCandidateName(file.getName())
                    && !isNesBiosCandidate(file)) {
                builder.append(apuRelativePath(root, file)).append('|')
                        .append(file.length()).append('|')
                        .append(file.lastModified()).append('\n');
            }
        }
    }

    private String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder(hash.length * 2);
            for (byte value : hash) {
                out.append(String.format(Locale.US, "%02x", value & 0xFF));
            }
            return out.toString();
        } catch (Exception e) {
            return Integer.toHexString(text.hashCode());
        }
    }

    private File apuScanCacheFile() {
        File dir = new File(getFilesDir(), APU_SCAN_CACHE_DIR);
        ensureDir(dir);
        return new File(dir, APU_SCAN_CACHE_FILE);
    }

    private ApuScanResult readApuScanCache(String fingerprint, String rootLabel) {
        File cache = apuScanCacheFile();
        if (!cache.exists() || cache.length() <= 0) return null;
        try (FileInputStream in = new FileInputStream(cache)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream((int) Math.min(cache.length(), 1024 * 1024));
            byte[] buffer = new byte[4096];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            JSONObject root = new JSONObject(out.toString(StandardCharsets.UTF_8.name()));
            if (!fingerprint.equals(root.optString("fingerprint"))) return null;
            ArrayList<ApuLibraryEntry> entries = new ArrayList<>();
            JSONArray array = root.optJSONArray("entries");
            if (array != null) {
                for (int i = 0; i < array.length(); i++) {
                    JSONObject item = array.optJSONObject(i);
                    if (item == null) continue;
                    ApuLibraryEntry entry = apuEntryFromJson(item);
                    if (entry != null) entries.add(entry);
                }
            }
            return new ApuScanResult(entries, rootLabel, true, root.optInt("scannedFiles", entries.size()));
        } catch (Exception e) {
            appendDebugLog("apu cache read failed: " + e.getMessage());
            return null;
        }
    }

    private void writeApuScanCache(String fingerprint, ArrayList<ApuLibraryEntry> entries,
                                   int scannedFiles) {
        try {
            JSONObject root = new JSONObject();
            root.put("fingerprint", fingerprint);
            root.put("scannedFiles", scannedFiles);
            JSONArray array = new JSONArray();
            for (ApuLibraryEntry entry : entries) {
                array.put(apuEntryToJson(entry));
            }
            root.put("entries", array);
            try (FileOutputStream out = new FileOutputStream(apuScanCacheFile())) {
                out.write(root.toString().getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception e) {
            appendDebugLog("apu cache write failed: " + e.getMessage());
        }
    }

    private JSONObject apuEntryToJson(ApuLibraryEntry entry) throws Exception {
        JSONObject object = new JSONObject();
        object.put("path", entry.file.getAbsolutePath());
        object.put("title", entry.title);
        object.put("category", entry.category);
        object.put("detail", entry.detail);
        object.put("sectionDetail", entry.sectionDetail);
        object.put("kind", entry.kind);
        object.put("playable", entry.playable);
        JSONArray tracks = new JSONArray();
        for (ApuTrack track : entry.tracks) {
            JSONObject item = new JSONObject();
            item.put("index", track.index);
            item.put("title", track.title);
            item.put("detail", track.detail);
            item.put("playable", track.playable);
            tracks.put(item);
        }
        object.put("tracks", tracks);
        return object;
    }

    private ApuLibraryEntry apuEntryFromJson(JSONObject object) {
        File file = new File(object.optString("path"));
        if (!file.exists() || !file.isFile()) return null;
        ApuLibraryEntry entry = new ApuLibraryEntry(file,
                object.optString("title", stripExtension(file.getName())),
                object.optString("category", "BBK 镜像音乐"),
                object.optString("detail"),
                object.optString("sectionDetail"),
                object.optString("kind", APU_KIND_BBK_IMG),
                object.optBoolean("playable", true));
        JSONArray tracks = object.optJSONArray("tracks");
        if (tracks != null) {
            for (int i = 0; i < tracks.length(); i++) {
                JSONObject item = tracks.optJSONObject(i);
                if (item == null) continue;
                entry.tracks.add(new ApuTrack(item.optInt("index", i + 1),
                        item.optString("title", "曲目 " + (i + 1)),
                        item.optString("detail"),
                        item.optBoolean("playable", true)));
            }
        }
        return entry.tracks.isEmpty() ? null : entry;
    }

    private ApuLibraryEntry parseNsfEntry(File file, String relative) {
        String lower = file.getName().toLowerCase(Locale.US);
        if (lower.endsWith(".nes")) {
            return parseNesMusicCandidate(file, relative);
        }
        byte[] header = new byte[128];
        try (FileInputStream in = new FileInputStream(file)) {
            int read = in.read(header);
            if (read < header.length || header[0] != 'N' || header[1] != 'E'
                    || header[2] != 'S' || header[3] != 'M' || header[4] != 0x1A) {
                return null;
            }
        } catch (Exception e) {
            return null;
        }
        int songs = Math.max(1, header[6] & 0xFF);
        int startSong = Math.max(1, header[7] & 0xFF);
        String title = nsfText(header, 0x0E, 32);
        String artist = nsfText(header, 0x2E, 32);
        if (title.isEmpty()) title = stripExtension(file.getName());
        int loadAddress = little16(header, 0x08);
        int initAddress = little16(header, 0x0A);
        int playAddress = little16(header, 0x0C);
        int chipMask = header[0x7B] & 0xFF;
        String chip = nsfChipLabel(chipMask);
        boolean playable = chipMask == 0;
        String detail = "NSF · " + songs + " tracks · start " + startSong
                + " · " + chip + " · " + artist
                + " · $" + hex16(loadAddress) + "/" + hex16(initAddress) + "/" + hex16(playAddress)
                + " · " + relative;
        ApuLibraryEntry entry = new ApuLibraryEntry(file, title, APU_CATEGORY_NSF,
                detail, playable ? "可播放 2A03" : "扩展芯片暂不支持播放",
                APU_KIND_NSF, playable);
        for (int i = 1; i <= songs; i++) {
            entry.tracks.add(new ApuTrack(i, String.format(Locale.US, "Track %02d", i),
                    playable
                            ? "NSF track " + i + " · standard 2A03 · 独立 NSF engine"
                            : "NSF track " + i + " · " + chip + " · 扩展芯片暂不支持播放",
                    playable));
        }
        return entry;
    }

    private ApuLibraryEntry parseNesMusicCandidate(File file, String relative) {
        if (isNesBiosCandidate(file)) return null;
        byte[] header = new byte[16];
        try (FileInputStream in = new FileInputStream(file)) {
            int read = in.read(header);
            if (read < header.length || header[0] != 'N' || header[1] != 'E'
                    || header[2] != 'S' || header[3] != 0x1A) {
                return null;
            }
        } catch (Exception e) {
            return null;
        }
        int prgBanks = header[4] & 0xFF;
        int chrBanks = header[5] & 0xFF;
        int flags6 = header[6] & 0xFF;
        int flags7 = header[7] & 0xFF;
        int mapper = (flags6 >> 4) | (flags7 & 0xF0);
        boolean nes20 = (flags7 & 0x0C) == 0x08;
        boolean trainer = (flags6 & 0x04) != 0;
        String title = stripExtension(file.getName());
        String detail = "NES ROM · mapper " + mapper
                + " · PRG " + (prgBanks * 16) + "KB"
                + " · CHR " + (chrBanks * 8) + "KB"
                + (trainer ? " · trainer" : "")
                + (nes20 ? " · NES 2.0" : " · iNES")
                + " · " + relative;
        ApuLibraryEntry entry = new ApuLibraryEntry(file, title, APU_CATEGORY_NSF,
                detail, "NES 候选 · 暂未发现 NSF 曲目表", APU_KIND_NES, false);
        entry.tracks.add(new ApuTrack(1, "NES APU 候选",
                "NES ROM 已解析 · 普通 ROM 没有 NSF 曲目表，暂不标记为可播放",
                false));
        return entry;
    }

    private ApuLibraryEntry parseBbkImgMusicDiskEntry(File file, String relative, boolean compressed) {
        byte[] image = readDiskImageBytes(file, compressed);
        if (image == null || image.length < 512) return null;
        Fat12Layout layout = Fat12Layout.parse(image);
        if (layout == null) return null;
        return parseBbkImgMusicDiskEntry(file, relative, image, layout);
    }

    private ApuLibraryEntry parseBbkImgMusicDiskEntry(File file, String relative,
                                                 byte[] image, Fat12Layout layout) {
        BbkMusicProfile profile = null;
        for (String loaderName : bbkLoaderScriptNames(image, layout)) {
            byte[] loader = readFatRootFile(image, layout, loaderName, 65536);
            if (loader == null) continue;
            ArrayList<BbkLoaderRecord> records = parseBbkLoaderRecords(loader);
            if (records.isEmpty()) continue;
            profile = detectBbkMusicProfile(image, layout, records, loaderName);
            if (profile != null && profile.trackCount > 0) break;
        }
        String title = stripExtension(file.getName());
        if (profile == null || profile.trackCount <= 0) {
            ArrayList<BbkGenericMusicTrack> genericTracks = findBbkGenericMusicTracks(image, layout);
            if (genericTracks.isEmpty()) return null;
            ArrayList<ApuTrack> playableTracks = new ArrayList<>();
            for (int i = 0; i < genericTracks.size(); i++) {
                if (!probeBbkImgMusicTrack(file, i + 1)) continue;
                BbkGenericMusicTrack track = genericTracks.get(i);
                playableTracks.add(new ApuTrack(i + 1,
                        String.format(Locale.US, "曲目 %02d", i + 1),
                        "BBK 通用音乐 · " + track.method
                                + " · " + track.sourceName
                                + " · $" + hex16(track.entry)
                                + " · sustained probe OK",
                        true));
            }
            if (playableTracks.isEmpty()) return null;
            String detail = "BBK 通用音乐 · " + playableTracks.size() + "/"
                    + genericTracks.size()
                    + " playable · 持续发声验证 · 独立 Tools 6502/APU 引擎 · " + relative;
            ApuLibraryEntry entry = new ApuLibraryEntry(file, title, APU_CATEGORY_BBK_PLAYABLE,
                    detail, playableTracks.size() + " tracks", APU_KIND_BBK_IMG, true);
            entry.tracks.addAll(playableTracks);
            return entry;
        }

        ArrayList<ApuTrack> playableTracks = new ArrayList<>();
        for (int i = 1; i <= profile.trackCount; i++) {
            if (!probeBbkImgMusicTrack(file, i)) continue;
            playableTracks.add(new ApuTrack(i, String.format(Locale.US, "曲目 %02d", i),
                    "BBK IMG 曲目 " + i + " · 原机声部表 · sustained probe OK", true));
        }
        if (playableTracks.isEmpty()) return null;
        String detail = "BBK IMG 音乐 · " + profile.trackCount + " tracks · "
                + profile.loaderName + " · " + profile.loaderRecordCount
                + " 个对象映射 · " + playableTracks.size()
                + " playable · 持续发声验证 · 独立 Tools 6502/APU 引擎 · " + relative;
        ApuLibraryEntry entry = new ApuLibraryEntry(file, title, APU_CATEGORY_BBK_PLAYABLE,
                detail, playableTracks.size() + " tracks", APU_KIND_BBK_IMG, true);
        entry.tracks.addAll(playableTracks);
        return entry;
    }

    private boolean probeBbkImgMusicTrack(File file, int track) {
        synchronized (apuNativeProbeLock) {
            try {
                nativeBbkImgMusicStop();
                nativeBbkImgMusicRelease();
                if (!nativeBbkImgMusicLoad(file.getAbsolutePath())) return false;
                return nativeBbkImgMusicStart(track);
            } catch (Exception e) {
                appendDebugLog("bbk apu probe failed: " + file.getName()
                        + " track=" + track + " " + e.getMessage());
                return false;
            } finally {
                nativeBbkImgMusicStop();
                nativeBbkImgMusicRelease();
            }
        }
    }

    private ArrayList<BbkGenericMusicTrack> findBbkGenericMusicTracks(byte[] image,
                                                                      Fat12Layout layout) {
        ArrayList<BbkFatFile> files = listBbkFatFiles(image, layout);
        if (!hasBbkGenericMusicDriver(image, layout, files)) return new ArrayList<>();

        ArrayList<BbkGenericMusicTrack> tracks = new ArrayList<>();
        HashSet<String> keys = new HashSet<>();
        for (BbkFatFile file : files) {
            String upper = file.name.toUpperCase(Locale.US);
            if (!isRootBbkFatFile(file)
                    || isBbkSystemUtilityName(upper)
                    || isBbkGenericDriverName(file.shortName)) {
                continue;
            }
            byte[] data = readBbkFatFile(image, layout, file,
                    Math.min(file.size, 65536));
            if (data == null) continue;
            scanBbkParamGenericTracks(file, data, tracks, keys);
            if (tracks.size() >= APU_BBK_INDEX_MAX_TRACKS) break;
        }
        return tracks;
    }

    private boolean hasBbkGenericMusicDriver(byte[] image, Fat12Layout layout,
                                             ArrayList<BbkFatFile> files) {
        for (BbkFatFile file : files) {
            if (!isRootBbkFatFile(file) || !isBbkGenericDriverName(file.shortName)) continue;
            byte[] data = readBbkFatFile(image, layout, file,
                    Math.min(file.size, 65536));
            if (isBbkGenericDriverInstaller(data)) return true;
        }
        return false;
    }

    private boolean isBbkGenericDriverName(String upperName) {
        return "MUSIC.CMD".equals(upperName)
                || "MUSIS.CMD".equals(upperName)
                || "INSTALL.CMD".equals(upperName)
                || "AUY".equals(upperName);
    }

    private boolean isBbkGenericDriverInstaller(byte[] data) {
        return data != null && data.length >= 128
                && countApuRegisterStores(data) >= 2
                && containsBytes(data, 0x20, 0x0C, 0x58);
    }

    private BbkProgramInfo bbkProgramInfo(byte[] data) {
        if (data == null || data.length <= 0) return null;
        int loadAddress = 0x8000;
        int payloadOffset = 0;
        if (data.length >= 2) {
            int header = little16(data, 0);
            if (header >= 0x4000 && header < 0xC000) {
                loadAddress = header;
                payloadOffset = 2;
            }
        }
        int payloadSize = data.length - payloadOffset;
        if (payloadSize <= 0) return null;
        int accessibleSize = Math.min(payloadSize, 0x10000 - loadAddress);
        return accessibleSize > 0
                ? new BbkProgramInfo(loadAddress, payloadOffset, payloadSize, accessibleSize)
                : null;
    }

    private int bbkCpuAddressForProgramOffset(BbkProgramInfo info, int offset) {
        if (info == null) return -1;
        int delta = offset - info.payloadOffset;
        if (delta < 0 || delta >= info.accessibleSize) return -1;
        int address = info.loadAddress + delta;
        return address >= 0 && address <= 0xFFFF ? address : -1;
    }

    private void scanBbkParamGenericTracks(BbkFatFile file, byte[] data,
                                           ArrayList<BbkGenericMusicTrack> tracks,
                                           HashSet<String> keys) {
        BbkProgramInfo info = bbkProgramInfo(data);
        if (info == null) return;
        int end = info.payloadOffset + info.accessibleSize;
        ArrayList<Integer> wrappers = new ArrayList<>();
        for (int p = info.payloadOffset; p + 33 <= end; p++) {
            if ((data[p] & 0xFF) != 0x8E || (data[p + 3] & 0xFF) != 0x8C
                    || (data[p + 6] & 0xFF) != 0x20 || (data[p + 7] & 0xFF) != 0x15
                    || (data[p + 8] & 0xFF) != 0x45
                    || (data[p + 9] & 0xFF) != 0x20 || (data[p + 10] & 0xFF) != 0x2E
                    || (data[p + 11] & 0xFF) != 0x45
                    || (data[p + 12] & 0xFF) != 0xA5 || (data[p + 13] & 0xFF) != 0xCC
                    || (data[p + 14] & 0xFF) != 0x8D || (data[p + 15] & 0xFF) != 0xC0
                    || (data[p + 16] & 0xFF) != 0x44
                    || (data[p + 17] & 0xFF) != 0xA5 || (data[p + 18] & 0xFF) != 0xCD
                    || (data[p + 19] & 0xFF) != 0x8D || (data[p + 20] & 0xFF) != 0x05
                    || (data[p + 21] & 0xFF) != 0x44
                    || (data[p + 22] & 0xFF) != 0xA2 || (data[p + 24] & 0xFF) != 0xA0
                    || (data[p + 26] & 0xFF) != 0x86 || (data[p + 27] & 0xFF) != 0xCD
                    || (data[p + 28] & 0xFF) != 0x84 || (data[p + 29] & 0xFF) != 0xCC
                    || (data[p + 30] & 0xFF) != 0x20 || (data[p + 31] & 0xFF) != 0x07
                    || (data[p + 32] & 0xFF) != 0x45) {
                continue;
            }
            int start = p;
            int back = Math.max(info.payloadOffset, p - 40);
            for (int pos = p - 1; pos >= back; pos--) {
                if (pos + 2 < p && (data[pos] & 0xFF) == 0x8D
                        && (data[pos + 1] & 0xFF) == 0x02
                        && (data[pos + 2] & 0xFF) == 0x44) {
                    start = pos;
                    break;
                }
            }
            int entry = bbkCpuAddressForProgramOffset(info, start);
            if (entry >= 0 && !wrappers.contains(entry)) wrappers.add(entry);
        }
        for (int wrapper : wrappers) {
            int lo = wrapper & 0xFF;
            int hi = (wrapper >> 8) & 0xFF;
            for (int i = info.payloadOffset; i + 2 < end; i++) {
                if ((data[i] & 0xFF) != 0x20
                        || (data[i + 1] & 0xFF) != lo
                        || (data[i + 2] & 0xFF) != hi) {
                    continue;
                }
                int call = bbkCpuAddressForProgramOffset(info, i);
                if (call < 0 || call == wrapper) continue;
                addBbkGenericMusicTrack(tracks, keys, file.name, call, "callsite");
            }
        }
    }

    private void addBbkGenericMusicTrack(ArrayList<BbkGenericMusicTrack> tracks,
                                         HashSet<String> keys, String sourceName,
                                         int entry, String method) {
        if (entry < 0 || tracks.size() >= APU_BBK_INDEX_MAX_TRACKS) return;
        String key = sourceName.toUpperCase(Locale.US) + ":" + hex16(entry);
        if (keys.contains(key)) return;
        keys.add(key);
        tracks.add(new BbkGenericMusicTrack(sourceName, entry, method));
    }

    private boolean containsBytes(byte[] data, int... values) {
        if (data == null || values == null || values.length == 0
                || data.length < values.length) {
            return false;
        }
        outer:
        for (int i = 0; i <= data.length - values.length; i++) {
            for (int j = 0; j < values.length; j++) {
                if ((data[i + j] & 0xFF) != values[j]) continue outer;
            }
            return true;
        }
        return false;
    }

    private boolean isRootBbkFatFile(BbkFatFile file) {
        return file != null && !file.name.contains("/") && !file.name.contains("\\");
    }

    private boolean isBbkSystemUtilityName(String upperName) {
        return upperName.endsWith("MOUSE.CMD")
                || upperName.endsWith("BBGCDOS.CMD")
                || upperName.endsWith("SMCDOS.CMD")
                || upperName.endsWith("PINYIN.CMD")
                || upperName.endsWith("PINYIN.EXC")
                || upperName.endsWith("SAVETIME.CMD")
                || upperName.endsWith("LOADTEMP.CMD")
                || upperName.endsWith("LOADTIME.CMD")
                || upperName.endsWith("KEYTEST.CMD");
    }

    private int countApuRegisterStores(byte[] data) {
        if (data == null) return 0;
        int count = 0;
        for (int i = 0; i + 2 < data.length; i++) {
            int op = data[i] & 0xFF;
            int lo = data[i + 1] & 0xFF;
            int hi = data[i + 2] & 0xFF;
            if ((op == 0x8D || op == 0x8E || op == 0x8C) && hi == 0x40 && lo <= 0x17) {
                count++;
            }
        }
        return count;
    }

    private ArrayList<String> bbkLoaderScriptNames(byte[] image, Fat12Layout layout) {
        ArrayList<String> names = new ArrayList<>();
        int end = layout.rootDirOffset + layout.rootDirBytes;
        if (end > image.length) return names;
        for (int pos = layout.rootDirOffset; pos + 32 <= end; pos += 32) {
            int first = image[pos] & 0xFF;
            if (first == 0x00) break;
            if (first == 0xE5) continue;
            int attr = image[pos + 11] & 0xFF;
            if (attr == 0x0F || (attr & 0x08) != 0 || (attr & 0x10) != 0) continue;
            String name = fatShortName(image, pos).toUpperCase(Locale.US);
            if (name.endsWith(".CMD")) names.add(name);
        }
        Collections.sort(names, (a, b) -> {
            if ("DEMO.CMD".equals(a)) return -1;
            if ("DEMO.CMD".equals(b)) return 1;
            return a.compareToIgnoreCase(b);
        });
        return names;
    }

    private ArrayList<BbkLoaderRecord> parseBbkLoaderRecords(byte[] demoCmd) {
        if (demoCmd == null) return new ArrayList<>();
        StringBuilder cleaned = new StringBuilder(demoCmd.length);
        for (byte value : demoCmd) {
            int c = value & 0xFF;
            cleaned.append(c >= 32 && c < 127 ? (char) c : '\n');
        }
        ArrayList<BbkLoaderRecord> records = new ArrayList<>();
        String[] lines = cleaned.toString().split("\n");
        for (String line : lines) {
            String[] parts = line.trim().split("\\s+");
            if (parts.length < 3 || !parts[0].contains(".")) continue;
            try {
                int page = Integer.parseInt(parts[1], 16);
                int address = Integer.parseInt(parts[2], 16);
                if (address >= 0x8000 && address <= 0xA000) {
                    records.add(new BbkLoaderRecord(parts[0].toUpperCase(Locale.US),
                            page, address));
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return records;
    }

    private BbkMusicProfile detectBbkMusicProfile(byte[] image, Fat12Layout layout,
                                                  ArrayList<BbkLoaderRecord> records,
                                                  String loaderName) {
        byte[] dram = new byte[512 * 1024];
        ArrayList<BbkLoadedRange> ranges = new ArrayList<>();
        int loaded = 0;
        for (BbkLoaderRecord record : records) {
            byte[] data = readFatRootFile(image, layout, record.name, APU_DISK_MAX_BYTES);
            if (data == null) continue;
            int physical = (record.page & 0x1F) * 0x4000 + (record.address - 0x8000);
            if (physical < 0 || physical >= dram.length) continue;
            int count = Math.min(data.length, dram.length - physical);
            if (count <= 0) continue;
            System.arraycopy(data, 0, dram, physical, count);
            ranges.add(new BbkLoadedRange(physical, record.address, count));
            loaded++;
        }
        if (loaded <= 0) return null;

        int setupPhysical = findBbkMusicSetup(dram);
        int clearPhysical = findBbkMusicClearRoutine(dram);
        if (setupPhysical < 0 || clearPhysical < 0) return null;
        int setupCpu = cpuAddressForPhysical(ranges, setupPhysical);
        if (setupCpu < 0x8000 || setupCpu >= 0xC000) return null;

        int setupSegment = (setupCpu - 0x8000) / 0x2000;
        int musicBasePage = setupPhysical / 0x2000 - setupSegment;
        if (musicBasePage < 0 || musicBasePage + 1 >= 64) return null;

        int voiceTable = (dram[setupPhysical + 6] & 0xFF)
                | ((dram[setupPhysical + 11] & 0xFF) << 8);
        int selectorTable = (dram[setupPhysical + 31] & 0xFF)
                | ((dram[setupPhysical + 35] & 0xFF) << 8);
        int trackCount = countBbkMusicTracks(dram, musicBasePage, selectorTable, voiceTable);
        return trackCount > 0 ? new BbkMusicProfile(trackCount, loaded, loaderName) : null;
    }

    private int findBbkMusicSetup(byte[] dram) {
        for (int pos = 0; pos + 38 <= dram.length; pos++) {
            if ((dram[pos] & 0xFF) == 0xA9
                    && matchBytes(dram, pos + 2, 0x8D, 0x4A, 0x05, 0xA9)
                    && matchBytes(dram, pos + 7, 0x8D, 0xFE, 0x05, 0xA9)
                    && matchBytes(dram, pos + 12, 0x8D, 0xFF, 0x05, 0xA9)
                    && matchBytes(dram, pos + 17, 0x8D, 0x47, 0x05, 0xA9)
                    && matchBytes(dram, pos + 22, 0x8D, 0x46, 0x05, 0xA9)
                    && matchBytes(dram, pos + 27, 0x8D, 0x48, 0x05, 0xA9)
                    && matchBytes(dram, pos + 32, 0x85, 0xCC, 0xA9)
                    && matchBytes(dram, pos + 36, 0x85, 0xCD)) {
                return pos;
            }
        }
        return -1;
    }

    private int findBbkMusicClearRoutine(byte[] dram) {
        int[] pattern = {
                0xA0, 0x00, 0x8C, 0x15, 0x40, 0x8C, 0xFA, 0x05,
                0xA9, 0xFF, 0x99, 0x4E, 0x05
        };
        for (int pos = 0; pos + pattern.length <= dram.length; pos++) {
            if (matchBytes(dram, pos, pattern)) return pos;
        }
        return -1;
    }

    private boolean matchBytes(byte[] data, int offset, int... values) {
        if (offset < 0 || offset + values.length > data.length) return false;
        for (int i = 0; i < values.length; i++) {
            if ((data[offset + i] & 0xFF) != values[i]) return false;
        }
        return true;
    }

    private int cpuAddressForPhysical(ArrayList<BbkLoadedRange> ranges, int physical) {
        for (BbkLoadedRange range : ranges) {
            if (physical >= range.physical && physical < range.physical + range.size) {
                return range.address + (physical - range.physical);
            }
        }
        return -1;
    }

    private int countBbkMusicTracks(byte[] dram, int musicBasePage,
                                    int selectorTable, int voiceTable) {
        int tracks = 0;
        for (int i = 0; i < 64; i++) {
            int channelCount = readBbkMusicCpuByte(dram, musicBasePage, selectorTable + i * 2);
            int voiceIndex = readBbkMusicCpuByte(dram, musicBasePage, selectorTable + i * 2 + 1);
            if (channelCount < 0 || voiceIndex < 0 || channelCount > 3) break;
            boolean valid = true;
            for (int channel = 0; channel <= channelCount; channel++) {
                if (!isValidBbkVoiceEntry(dram, musicBasePage,
                        voiceTable + (voiceIndex + channel) * 4)) {
                    valid = false;
                    break;
                }
            }
            if (!valid) break;
            tracks++;
        }
        return tracks;
    }

    private boolean isValidBbkVoiceEntry(byte[] dram, int musicBasePage, int address) {
        int slot = readBbkMusicCpuByte(dram, musicBasePage, address);
        int flags = readBbkMusicCpuByte(dram, musicBasePage, address + 1);
        int lo = readBbkMusicCpuByte(dram, musicBasePage, address + 2);
        int hi = readBbkMusicCpuByte(dram, musicBasePage, address + 3);
        int pointer = lo | (hi << 8);
        return slot >= 0x40 && slot <= 0xA8
                && flags >= 0 && flags <= 0x03
                && pointer >= 0x8000 && pointer < 0xC000;
    }

    private int readBbkMusicCpuByte(byte[] dram, int musicBasePage, int address) {
        if (address >= 0x8000 && address < 0xA000) {
            int physical = musicBasePage * 0x2000 + (address & 0x1FFF);
            return physical >= 0 && physical < dram.length ? (dram[physical] & 0xFF) : -1;
        }
        if (address >= 0xA000 && address < 0xC000) {
            int physical = (musicBasePage + 1) * 0x2000 + (address & 0x1FFF);
            return physical >= 0 && physical < dram.length ? (dram[physical] & 0xFF) : -1;
        }
        return -1;
    }

    private ArrayList<BbkFatFile> listBbkFatFiles(byte[] image, Fat12Layout layout) {
        ArrayList<BbkFatFile> files = new ArrayList<>();
        listBbkFatDirectory(image, layout, image, layout.rootDirOffset, layout.rootDirBytes,
                "", files, 0);
        return files;
    }

    private void listBbkFatDirectory(byte[] image, Fat12Layout layout, byte[] directory,
                                     int offset, int length, String path,
                                     ArrayList<BbkFatFile> files, int depth) {
        if (depth > APU_SCAN_MAX_DEPTH || directory == null || offset < 0 || length <= 0
                || offset + length > directory.length) {
            return;
        }
        for (int pos = offset; pos + 32 <= offset + length; pos += 32) {
            int first = directory[pos] & 0xFF;
            if (first == 0x00) return;
            if (first == 0xE5) continue;
            int attr = directory[pos + 11] & 0xFF;
            if (attr == 0x0F || (attr & 0x08) != 0) continue;
            String name = fatShortName(directory, pos);
            if (name.isEmpty() || ".".equals(name) || "..".equals(name)) continue;
            int startCluster = little16(directory, pos + 26);
            int size = little32(directory, pos + 28);
            String fullName = path.isEmpty() ? name : path + "/" + name;
            if ((attr & 0x10) != 0) {
                if (startCluster < 2) continue;
                byte[] dirBytes = readFatFile(image, layout, startCluster,
                        APU_DISK_MAX_BYTES, APU_DISK_MAX_BYTES);
                if (dirBytes != null) {
                    listBbkFatDirectory(image, layout, dirBytes, 0, dirBytes.length,
                            fullName, files, depth + 1);
                }
                continue;
            }
            if (startCluster < 2 || size <= 0) continue;
            files.add(new BbkFatFile(fullName, name.toUpperCase(Locale.US), startCluster, size));
        }
    }

    private BbkFatFile findBbkFatFile(ArrayList<BbkFatFile> files, String targetName) {
        String target = targetName.toUpperCase(Locale.US);
        for (BbkFatFile file : files) {
            if (file.shortName.equals(target)
                    || file.name.toUpperCase(Locale.US).equals(target)) {
                return file;
            }
        }
        return null;
    }

    private byte[] readBbkFatFile(byte[] image, Fat12Layout layout, BbkFatFile file, int maxBytes) {
        if (file == null) return null;
        return readFatFile(image, layout, file.startCluster, file.size,
                Math.min(file.size, maxBytes));
    }

    private byte[] readFatRootFile(byte[] image, Fat12Layout layout,
                                   String targetName, int maxBytes) {
        int end = layout.rootDirOffset + layout.rootDirBytes;
        if (end > image.length) return null;
        String target = targetName.toUpperCase(Locale.US);
        for (int pos = layout.rootDirOffset; pos + 32 <= end; pos += 32) {
            int first = image[pos] & 0xFF;
            if (first == 0x00) break;
            if (first == 0xE5) continue;
            int attr = image[pos + 11] & 0xFF;
            if (attr == 0x0F || (attr & 0x08) != 0 || (attr & 0x10) != 0) continue;
            String name = fatShortName(image, pos).toUpperCase(Locale.US);
            if (!target.equals(name)) continue;
            int startCluster = little16(image, pos + 26);
            int size = little32(image, pos + 28);
            if (startCluster < 2 || size <= 0) return null;
            return readFatFile(image, layout, startCluster, size, Math.min(size, maxBytes));
        }
        return null;
    }

    private byte[] readDiskImageBytes(File file, boolean compressed) {
        try (InputStream raw = new FileInputStream(file);
             InputStream in = compressed ? new GZIPInputStream(raw) : raw) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(
                    (int) Math.min(Math.max(file.length(), 512L), APU_DISK_MAX_BYTES));
            byte[] buffer = new byte[8192];
            int total = 0;
            int read;
            while ((read = in.read(buffer)) > 0) {
                total += read;
                if (total > APU_DISK_MAX_BYTES) return null;
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    private byte[] readFatFile(byte[] image, Fat12Layout layout, int startCluster,
                               int size, int maxBytes) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(size, maxBytes));
        HashSet<Integer> visited = new HashSet<>();
        int cluster = startCluster;
        while (cluster >= 2 && cluster < 0xFF8 && !visited.contains(cluster)
                && out.size() < size && out.size() < maxBytes) {
            visited.add(cluster);
            int clusterOffset = layout.dataOffset + (cluster - 2) * layout.clusterBytes;
            if (clusterOffset < 0 || clusterOffset >= image.length) break;
            int remainingSize = Math.min(size - out.size(), maxBytes - out.size());
            int count = Math.min(layout.clusterBytes, remainingSize);
            count = Math.min(count, image.length - clusterOffset);
            if (count <= 0) break;
            out.write(image, clusterOffset, count);
            cluster = layout.nextCluster(image, cluster);
        }
        return out.size() > 0 ? out.toByteArray() : null;
    }

    private String fatShortName(byte[] data, int offset) {
        String base = new String(data, offset, 8, StandardCharsets.US_ASCII).trim();
        String ext = new String(data, offset + 8, 3, StandardCharsets.US_ASCII).trim();
        base = sanitizeFatName(base);
        ext = sanitizeFatName(ext);
        if (base.isEmpty()) return "";
        return ext.isEmpty() ? base : base + "." + ext;
    }

    private String sanitizeFatName(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 32 && c < 127) out.append(c);
        }
        return out.toString().trim();
    }

    private String nsfText(byte[] header, int offset, int length) {
        int end = offset;
        int limit = Math.min(header.length, offset + length);
        while (end < limit && header[end] != 0) end++;
        String text = new String(header, offset, end - offset, StandardCharsets.US_ASCII).trim();
        return text.replace('\n', ' ').replace('\r', ' ');
    }

    private static int little16(byte[] data, int offset) {
        return (data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8);
    }

    private static int little32(byte[] data, int offset) {
        return (data[offset] & 0xFF)
                | ((data[offset + 1] & 0xFF) << 8)
                | ((data[offset + 2] & 0xFF) << 16)
                | ((data[offset + 3] & 0xFF) << 24);
    }

    private String hex16(int value) {
        return String.format(Locale.US, "%04X", value & 0xFFFF);
    }

    private String nsfChipLabel(int chipMask) {
        if (chipMask == 0) return "2A03";
        ArrayList<String> chips = new ArrayList<>();
        chips.add("2A03");
        if ((chipMask & 0x01) != 0) chips.add("VRC6");
        if ((chipMask & 0x02) != 0) chips.add("VRC7");
        if ((chipMask & 0x04) != 0) chips.add("FDS");
        if ((chipMask & 0x08) != 0) chips.add("MMC5");
        if ((chipMask & 0x10) != 0) chips.add("N163");
        if ((chipMask & 0x20) != 0) chips.add("S5B");
        return String.join("+", chips);
    }

    private String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private String apuRelativePath(File root, File file) {
        try {
            String base = root.getCanonicalPath();
            String path = file.getCanonicalPath();
            if (path.startsWith(base)) {
                String relative = path.substring(base.length());
                if (relative.startsWith(File.separator)) relative = relative.substring(1);
                return relative;
            }
        } catch (Exception ignored) {
        }
        return file.getName();
    }

    private TextView makeVersionLabel() {
        TextView label = new TextView(this);
        label.setText("V" + getAppVersionName());
        label.setTextColor(0x668DA0B3);
        label.setTextSize(11);
        label.setGravity(Gravity.CENTER);
        label.setIncludeFontPadding(false);
        return label;
    }

    private String getAppVersionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "1.0.3";
        }
    }

    private void applyHomeSafeAreaInsets(LinearLayout root) {
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int safeTop = dp(52);
            int safeBottom = dp(24);
            if (android.os.Build.VERSION.SDK_INT >= 28 && insets.getDisplayCutout() != null) {
                safeTop = Math.max(safeTop,
                        Math.min(insets.getDisplayCutout().getSafeInsetTop() + dp(24), dp(80)));
                safeBottom = Math.max(safeBottom,
                        insets.getDisplayCutout().getSafeInsetBottom() + dp(16));
            }
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets nav = insets.getInsets(WindowInsets.Type.navigationBars());
                safeBottom = Math.max(safeBottom, nav.bottom + dp(16));
            }
            root.setPadding(dp(24), safeTop, dp(24), safeBottom);
            return insets;
        });
        root.requestApplyInsets();
    }

    private void showBbkEmulator(boolean showLauncherIfNeeded) {
        stopToolsRuntime();
        toolsUiActive = false;
        apuPlayerUiActive = false;
        if (emulatorUiActive) {
            startEmulatorRuntime();
            if (showLauncherIfNeeded && currentRomPath == null) {
                handler.post(this::showLauncher);
            }
            return;
        }

        emulatorView = new EmulatorView(this);
        emulatorView.setOnTouchListener((v, event) -> {
            if (inputMode != MODE_MOUSE) return false;
            handleMouseTouch(event, mouseTouchSensitivity());
            return true;
        });
        gamepadView = new GamepadView(this);

        DiskLibraryButton diskButton = new DiskLibraryButton(this);
        diskButton.setOnClickListener(v -> openDiskPicker());

        diskLedView = new DiskLedView(this);
        diskSaveButton = new DiskSaveButton(this);
        diskSaveButton.setDirty(false);
        diskSaveButton.setOnClickListener(v -> confirmSaveDiskImage());
        captureButton = new CaptureButton(this);
        captureButton.setRecording(false);
        captureButton.setOnClickListener(v -> handleCaptureButtonClick());
        printerButton = new PrinterButton(this);
        printerButton.setPrinting(false);
        printerButton.setVisibility(View.GONE);

        currentImageLabel = new TextView(this);
        currentImageLabel.setTextColor(0xFFDCE6F1);
        currentImageLabel.setTextSize(12);
        currentImageLabel.setSingleLine(true);
        currentImageLabel.setGravity(Gravity.CENTER);
        currentImageLabel.setIncludeFontPadding(false);
        updateCurrentImageLabel();

        modeButton = new InputModeButton(this);
        modeButton.setMode(inputMode);
        modeButton.setAlpha(0.58f);
        modeButton.setOnClickListener(v -> cycleInputMode());

        LinearLayout bar = new LinearLayout(this);
        topBar = bar;
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(10), dp(6), dp(10), dp(6));
        bar.setBackgroundColor(0xF00B0F12);
        bar.addView(diskButton, new LinearLayout.LayoutParams(dp(48), dp(34)));
        LinearLayout.LayoutParams ledParams = new LinearLayout.LayoutParams(dp(42), dp(32));
        ledParams.leftMargin = dp(4);
        bar.addView(diskLedView, ledParams);
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(dp(34), dp(32));
        saveParams.leftMargin = dp(4);
        bar.addView(diskSaveButton, saveParams);
        LinearLayout.LayoutParams captureParams = new LinearLayout.LayoutParams(dp(34), dp(32));
        captureParams.leftMargin = dp(4);
        bar.addView(captureButton, captureParams);
        LinearLayout.LayoutParams printerParams = new LinearLayout.LayoutParams(dp(34), dp(32));
        printerParams.leftMargin = dp(4);
        bar.addView(printerButton, printerParams);
        View spacer = new View(this);
        bar.addView(spacer, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams modeParams = new LinearLayout.LayoutParams(dp(42), dp(32));
        modeParams.leftMargin = dp(10);
        bar.addView(modeButton, modeParams);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        root.addView(bar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(74)));
        root.addView(currentImageLabel, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(22)));
        root.addView(emulatorView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(gamepadView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(220)));

        setContentView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        applyRequestedFrameRate(root, requestedFrameRateForDevice(currentDevice));
        applySafeAreaInsets(root, bar);
        root.setFocusableInTouchMode(true);
        root.requestFocus();

        emulatorUiActive = true;
        startEmulatorRuntime();
        if (showLauncherIfNeeded && currentRomPath == null) {
            handler.post(this::showLauncher);
        }
    }

    private void showDeviceEmulator(DeviceProfile profile, boolean showLauncherIfNeeded) {
        appendDebugLog("showDeviceEmulator: " + profile.name + " launcher=" + showLauncherIfNeeded);
        stopToolsRuntime();
        toolsUiActive = false;
        apuPlayerUiActive = false;
        if (currentDevice != profile) {
            stopEmulatorRuntime();
            finishVirtualPrinter(false);
            clearInputState();
            nativeUnload();
            currentDevice = profile;
            if (showLauncherIfNeeded) {
                currentRomPath = null;
                currentDiskPath = null;
                currentImageName = null;
                currentDiskReadOnly = false;
            }
            if (profile.machine == MACHINE_SB2K || isYuxingDevice(profile)) {
                inputMode = MODE_KEYBOARD;
                if (modeButton != null) modeButton.setMode(inputMode);
                if (gamepadView != null) gamepadView.setMode(inputMode);
            }
        }
        boolean bootVcdBios = showLauncherIfNeeded
                && profile.machine == MACHINE_YUXING_VCD_PLAYER
                && currentRomPath == null
                && prepareYuxingVcdBiosSelection();
        setPreferredRefreshRate(profile.machine == MACHINE_SB2K ? preferredSb2kRefreshRate() : 0f);
        showBbkEmulator(showLauncherIfNeeded);
        if (bootVcdBios) {
            loadCurrentSelection();
        }
    }

    private boolean prepareYuxingVcdBiosSelection() {
        try {
            currentRomPath = copyAssetToPrivateFile(YUXING_VCD_PLAYER_PROFILE.biosAsset).getAbsolutePath();
            currentDiskPath = null;
            currentImageName = "VCD BIOS";
            currentDiskReadOnly = false;
            appendDebugLog("vcd boot bios waiting: rom=" + currentRomPath);
            return true;
        } catch (Exception e) {
            appendDebugLog("vcd boot bios failed: " + e.getMessage());
            showMessage(e.getMessage());
            return false;
        }
    }

    private void clearInputState() {
        handler.removeCallbacks(mouseTapRelease);
        joypadMask = 0;
        panelJoypadMask = 0;
        hardwareJoypadMask = 0;
        mouseButtons = 0;
        mouseTracking = false;
        mouseTapCandidate = false;
        syntheticMouseClickActive = false;
        mouseClickSuppressUntilMs = 0;
        if (gamepadView != null) gamepadView.releaseKeys();
        nativeSetJoypad(0, 0);
        nativeSetMouse(0, 0, 0);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleLaunchIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        ensureUserImageDirectories();
        activityResumed = true;
        startEmulatorRuntime();
    }

    @Override
    protected void onPause() {
        activityResumed = false;
        stopScreenRecording(false);
        stopToolsRuntime();
        stopEmulatorRuntime();
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (apuPlayerUiActive) {
            stopToolsRuntime();
            showTools();
            return;
        }
        if (toolsUiActive) {
            showHome();
            return;
        }
        if (emulatorUiActive) {
            confirmDiskSafe(this::showHome);
            return;
        }
        super.onBackPressed();
    }

    private void startEmulatorRuntime() {
        if (!activityResumed || !emulatorUiActive || emulatorView == null || running) {
            return;
        }
        audioOutput = new AudioOutput(this, currentDevice.machine);
        audioOutput.start();
        running = true;
        startEmulationThread();
        if (currentDevice.machine == MACHINE_SB2K) {
            nextSb2kIndicatorMs = 0;
            Choreographer.getInstance().postFrameCallback(sb2kFrameTick);
        } else {
            handler.post(frameTick);
        }
    }

    private void stopEmulatorRuntime() {
        running = false;
        handler.removeCallbacks(frameTick);
        handler.removeCallbacks(mouseTapRelease);
        Choreographer.getInstance().removeFrameCallback(sb2kFrameTick);
        stopEmulationThread();
        if (audioOutput != null) {
            audioOutput.stop();
            audioOutput = null;
        }
    }

    private void setPreferredRefreshRate(float refreshRate) {
        Window window = getWindow();
        WindowManager.LayoutParams params = window.getAttributes();
        if (params.preferredRefreshRate == refreshRate) {
            return;
        }
        params.preferredRefreshRate = refreshRate;
        window.setAttributes(params);
    }

    private float preferredSb2kRefreshRate() {
        if (android.os.Build.VERSION.SDK_INT < 23) {
            return 0f;
        }
        Display display = getWindowManager().getDefaultDisplay();
        if (display == null) {
            return 0f;
        }
        float best = 0f;
        for (Display.Mode mode : display.getSupportedModes()) {
            float rate = mode.getRefreshRate();
            if (rate > best) {
                best = rate;
            }
        }
        return best >= 60f ? best : 0f;
    }

    private float requestedFrameRateForDevice(DeviceProfile profile) {
        if (profile.machine == MACHINE_SB2K) return SB2K_REQUESTED_FRAME_RATE;
        if (isYuxingDevice(profile)) return YUXING_REQUESTED_FRAME_RATE;
        return 0f;
    }

    private boolean isYuxingDevice(DeviceProfile profile) {
        return profile != null
                && (profile.machine == MACHINE_YUXING_98
                || profile.machine == MACHINE_YUXING_VCD_PLAYER);
    }

    private boolean isYuxingVcdPlayer() {
        return currentDevice != null && currentDevice.machine == MACHINE_YUXING_VCD_PLAYER;
    }

    private void applyRequestedFrameRate(View root, float frameRate) {
        if (android.os.Build.VERSION.SDK_INT < 35) {
            return;
        }
        float request = frameRate > 0f
                ? frameRate
                : View.REQUESTED_FRAME_RATE_CATEGORY_NO_PREFERENCE;
        root.setRequestedFrameRate(request);
        if (emulatorView != null) {
            emulatorView.setRequestedFrameRate(request);
        }
        if (gamepadView != null) {
            gamepadView.setRequestedFrameRate(request);
        }
        if (topBar != null) {
            topBar.setRequestedFrameRate(request);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (BuildConfig.DEBUG && requestCode == REQUEST_EXPORT_DEBUG_LOG) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                exportDebugLogToUri(data.getData());
            }
            return;
        }
        if (requestCode == REQUEST_MANAGE_STORAGE) {
            userImageRoot = null;
            ensureUserImageDirectories();
            appendDebugLog("manage storage returned: access=" + hasPublicStorageAccess()
                    + " root=" + userImageRoot().getAbsolutePath());
            return;
        }
        if (requestCode != REQUEST_OPEN_DISK || resultCode != RESULT_OK || data == null) {
            return;
        }

        Uri uri = data.getData();
        if (uri == null) return;

        try {
            importUserImage(uri);
        } catch (Exception e) {
            appendDebugLog("import failed: " + e.getMessage());
            showDialogMessage("导入失败", e.getMessage());
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQUEST_LEGACY_STORAGE) return;
        userImageRoot = null;
        ensureUserImageDirectories();
        boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        appendDebugLog("legacy storage permission result: granted=" + granted
                + " root=" + userImageRoot().getAbsolutePath());
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (!emulatorUiActive) {
            return super.onKeyDown(keyCode, event);
        }
        int bit = inputMode == MODE_GAMEPAD ? joyBitForKey(keyCode) : 0;
        if (bit != 0) {
            setJoyBit(bit, true);
            return true;
        }
        int usage = hidUsageForKey(keyCode);
        if (usage >= 0) {
            nativeSetKey(usage, true);
            if (gamepadView != null) gamepadView.setHardwareKey(usage, true);
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (!emulatorUiActive) {
            return super.onKeyUp(keyCode, event);
        }
        int bit = inputMode == MODE_GAMEPAD ? joyBitForKey(keyCode) : 0;
        if (bit != 0) {
            setJoyBit(bit, false);
            return true;
        }
        int usage = hidUsageForKey(keyCode);
        if (usage >= 0) {
            nativeSetKey(usage, false);
            if (gamepadView != null) gamepadView.setHardwareKey(usage, false);
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    @Override
    public boolean onGenericMotionEvent(MotionEvent event) {
        if (emulatorUiActive && inputMode == MODE_GAMEPAD && isGameControllerEvent(event)
                && event.getActionMasked() == MotionEvent.ACTION_MOVE) {
            int axisMask = joyAxisMask(event);
            hardwareJoypadMask = (hardwareJoypadMask & ~JOY_DPAD_MASK) | axisMask;
            applyJoypadMask();
            return true;
        }
        return super.onGenericMotionEvent(event);
    }

    private void applySafeAreaInsets(LinearLayout root, LinearLayout bar) {
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int safeTop = dp(14);
            int safeBottom = dp(12);
            if (android.os.Build.VERSION.SDK_INT >= 28 && insets.getDisplayCutout() != null) {
                safeTop = Math.max(safeTop,
                        Math.min(insets.getDisplayCutout().getSafeInsetTop(), dp(34)));
                safeBottom = Math.max(safeBottom, insets.getDisplayCutout().getSafeInsetBottom());
            }
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets nav = insets.getInsets(WindowInsets.Type.navigationBars());
                safeBottom = Math.max(safeBottom, nav.bottom);
            }
            bar.setPadding(dp(10), dp(6) + safeTop, dp(10), dp(6));
            ViewGroup.LayoutParams barParams = bar.getLayoutParams();
            if (barParams != null) {
                int targetHeight = dp(54) + safeTop;
                if (barParams.height != targetHeight) {
                    barParams.height = targetHeight;
                    bar.setLayoutParams(barParams);
                }
            }
            if (gamepadView != null) {
                gamepadView.setSafeBottom(safeBottom);
            }
            return insets;
        });
        root.requestApplyInsets();
    }

    private void showLauncher() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(14), dp(16), dp(8));

        TextView title = new TextView(this);
        title.setText(currentDevice.launcherTitle);
        title.setTextSize(22);
        title.setTextColor(Color.WHITE);
        title.setGravity(Gravity.CENTER_HORIZONTAL);
        content.addView(title, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView about = new TextView(this);
        about.setText(currentDevice.launcherAbout);
        about.setTextSize(13);
        about.setTextColor(0xFFE4E8EE);
        about.setLineSpacing(dp(2), 1.02f);
        about.setPadding(0, dp(10), 0, dp(10));
        content.addView(about);

        RetroComputerView retroView = new RetroComputerView(this);
        LinearLayout.LayoutParams retroParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(118));
        retroParams.topMargin = dp(2);
        retroParams.bottomMargin = dp(4);
        content.addView(retroView, retroParams);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);

        final AlertDialog[] dialogHolder = new AlertDialog[1];
        View.OnClickListener dismissLauncher = v -> {
            if (dialogHolder[0] != null) dialogHolder[0].dismiss();
        };
        content.setClickable(true);
        content.setOnClickListener(dismissLauncher);
        scroll.setClickable(true);
        scroll.setOnClickListener(dismissLauncher);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(scroll)
                .create();
        dialogHolder[0] = dialog;
        dialog.setCanceledOnTouchOutside(true);
        dialog.show();
    }

    private void openDiskPicker() {
        showDiskPicker();
    }

    private void showDiskPicker() {
        try {
            ArrayList<String> bundled = bundledImageNames();
            ArrayList<File> userImages = userImageFiles();
            final AlertDialog[] dialogHolder = new AlertDialog[1];

            LinearLayout content = new LinearLayout(this);
            content.setOrientation(LinearLayout.VERTICAL);
            content.setPadding(0, dp(4), 0, dp(4));

            if (canHotSwapDisk()) {
                addDiskActionRow(content, "运行中换盘", "不重启机器，只替换当前软盘",
                        0xFFFFC857, () -> dismissDiskDialogAndRun(dialogHolder, this::showHotSwapDiskPicker));
            }
            addDiskActionRow(content, "导入手机镜像", "从手机选择并复制到当前机型目录",
                    0xFF4AE283, () -> dismissDiskDialogAndRun(dialogHolder,
                            () -> confirmDiskSafe(this::openExternalDiskPickerUnchecked)));
            addDiskActionRow(content, "管理已导入镜像", "删除不再需要的我的镜像",
                    0xFF55A7FF, () -> dismissDiskDialogAndRun(dialogHolder, this::showUserImageManager));

            addDiskSectionHeader(content, "内置镜像", bundled.size() + " 个，只读", 0xFFFFC857);
            for (String name : bundled) {
                addDiskChoiceRow(content, name,
                        () -> dismissDiskDialogAndRun(dialogHolder,
                                () -> confirmDiskSafe(() -> loadBundledDisk(name))));
            }

            addDiskSectionHeader(content, "我的镜像", userImages.size() + " 个，可保存", 0xFF55A7FF);
            if (userImages.isEmpty()) {
                addDiskEmptyRow(content, "还没有导入镜像");
            } else {
                for (File file : userImages) {
                    addDiskChoiceRow(content, userImageLabel(file),
                            () -> dismissDiskDialogAndRun(dialogHolder,
                                    () -> confirmDiskSafe(() -> loadUserImage(file))));
                }
            }

            ScrollView scroll = new ScrollView(this);
            scroll.addView(content);

            AlertDialog dialog = new AlertDialog.Builder(this)
                    .setTitle(currentDevice.name + " 镜像库")
                    .setView(scroll)
                    .create();
            dialogHolder[0] = dialog;
            dialog.show();
        } catch (Exception e) {
            showMessage(e.getMessage());
            openExternalDiskPickerUnchecked();
        }
    }

    private void showHotSwapDiskPicker() {
        if (!canHotSwapDisk()) {
            showDialogMessage("运行中换盘", "请先载入 BBK 或 SB2K 的软盘镜像。");
            return;
        }
        try {
            ArrayList<String> bundled = bundledImageNames();
            ArrayList<File> userImages = hotSwapUserDiskFiles();
            final AlertDialog[] dialogHolder = new AlertDialog[1];

            LinearLayout content = new LinearLayout(this);
            content.setOrientation(LinearLayout.VERTICAL);
            content.setPadding(0, dp(4), 0, dp(4));

            addDiskSectionHeader(content, "内置镜像", bundled.size() + " 个，只读", 0xFFFFC857);
            if (bundled.isEmpty()) {
                addDiskEmptyRow(content, "没有可换入的内置软盘");
            } else {
                for (String name : bundled) {
                    addDiskChoiceRow(content, name,
                            () -> dismissDiskDialogAndRun(dialogHolder,
                                    () -> confirmHotSwapDiskSafe(() -> hotSwapBundledDisk(name))));
                }
            }

            addDiskSectionHeader(content, "我的镜像", userImages.size() + " 个，可保存", 0xFF55A7FF);
            if (userImages.isEmpty()) {
                addDiskEmptyRow(content, "还没有可换入的软盘镜像");
            } else {
                for (File file : userImages) {
                    addDiskChoiceRow(content, userImageLabel(file),
                            () -> dismissDiskDialogAndRun(dialogHolder,
                                    () -> confirmHotSwapDiskSafe(() -> hotSwapUserDisk(file))));
                }
            }

            ScrollView scroll = new ScrollView(this);
            scroll.addView(content);

            AlertDialog dialog = new AlertDialog.Builder(this)
                    .setTitle("运行中换盘")
                    .setView(scroll)
                    .create();
            dialogHolder[0] = dialog;
            dialog.show();
        } catch (Exception e) {
            appendDebugLog("hot swap picker failed: " + e.getMessage());
            showMessage(e.getMessage());
        }
    }

    private void addDiskActionRow(LinearLayout parent, String title, String detail,
                                  int color, Runnable action) {
        LinearLayout row = makeDiskRow(action);
        TextView titleView = makeDiskRowTitle(title, color, true);
        TextView detailView = makeDiskRowDetail(detail);
        row.addView(titleView);
        row.addView(detailView);
        parent.addView(row);
        addDivider(parent);
    }

    private void addDiskChoiceRow(LinearLayout parent, String title, Runnable action) {
        LinearLayout row = makeDiskRow(action);
        row.addView(makeDiskRowTitle(title, 0xFFEAF0F4, false));
        parent.addView(row);
        addDivider(parent);
    }

    private LinearLayout makeDiskRow(Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(18), dp(10), dp(18), dp(10));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> action.run());
        return row;
    }

    private TextView makeDiskRowTitle(String text, int color, boolean bold) {
        TextView title = new TextView(this);
        title.setText(text);
        title.setTextColor(color);
        title.setTextSize(15);
        title.setSingleLine(true);
        title.setIncludeFontPadding(false);
        if (bold) title.setTypeface(Typeface.DEFAULT_BOLD);
        return title;
    }

    private TextView makeDiskRowDetail(String text) {
        TextView detail = new TextView(this);
        detail.setText(text);
        detail.setTextColor(0xFF8794A3);
        detail.setTextSize(11);
        detail.setSingleLine(true);
        detail.setIncludeFontPadding(false);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(4);
        detail.setLayoutParams(params);
        return detail;
    }

    private void addDiskSectionHeader(LinearLayout parent, String title, String detail, int color) {
        addSectionDivider(parent, color);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(18), dp(12), dp(18), dp(8));

        TextView titleView = new TextView(this);
        titleView.setText(title);
        titleView.setTextColor(color);
        titleView.setTextSize(15);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setIncludeFontPadding(false);
        header.addView(titleView);

        TextView detailView = new TextView(this);
        detailView.setText("  " + detail);
        detailView.setTextColor(0xFF9AA8B8);
        detailView.setTextSize(12);
        detailView.setIncludeFontPadding(false);
        header.addView(detailView);

        parent.addView(header);
    }

    private void addDiskEmptyRow(LinearLayout parent, String text) {
        TextView empty = new TextView(this);
        empty.setText(text);
        empty.setTextColor(0xFF778392);
        empty.setTextSize(13);
        empty.setIncludeFontPadding(false);
        empty.setPadding(dp(18), dp(10), dp(18), dp(14));
        parent.addView(empty);
    }

    private void addDivider(LinearLayout parent) {
        View divider = new View(this);
        divider.setBackgroundColor(0x1F9AA8B8);
        parent.addView(divider, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
    }

    private void addSectionDivider(LinearLayout parent, int color) {
        View divider = new View(this);
        divider.setBackgroundColor(color);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.max(2, dp(2)));
        params.setMargins(dp(18), dp(14), dp(18), 0);
        parent.addView(divider, params);
    }

    private void dismissDiskDialogAndRun(AlertDialog[] dialogHolder, Runnable action) {
        if (dialogHolder[0] != null) {
            dialogHolder[0].dismiss();
        }
        action.run();
    }

    private void openExternalDiskPickerUnchecked() {
        Uri initialUri = userImageInitialUri();
        appendDebugLog("open external disk picker: " + currentDevice.name
                + " dir=" + userImageDir().getAbsolutePath()
                + " initialUri=" + initialUri);
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra("android.content.extra.SHOW_ADVANCED", true);
        if (initialUri != null) {
            intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialUri);
        }
        startActivityForResult(intent, REQUEST_OPEN_DISK);
    }

    private void loadCurrentSelection() {
        boolean restartRuntime = running;
        if (restartRuntime) {
            stopEmulatorRuntime();
        }
        clearInputState();
        finishVirtualPrinter(false);
        autoMouseSwitchDone = false;
        userSelectedInputMode = false;
        emulationLoadUptimeMs = SystemClock.uptimeMillis();
        try {
            appendDebugLog("load start: machine=" + currentDevice.name
                    + " rom=" + currentRomPath
                    + " disk=" + currentDiskPath
                    + " image=" + currentImageName);
            int result = nativeLoadMachinePath(currentDevice.machine, currentRomPath, currentDiskPath);
            if (result == 0) {
                nativeStepFrame();
                emulatorView.refreshFromNative();
                diskSaveButton.setDirty(nativeDiskDirty());
                updateCurrentImageLabel();
                appendDebugLog("load success: image=" + currentImageName);
            } else {
                String error = nativeLastError();
                appendDebugLog("load failed: result=" + result + " error=" + error);
                showMessage(error);
            }
        } finally {
            if (restartRuntime) {
                startEmulatorRuntime();
            }
        }
    }

    private void loadBundledDisk(String diskName) {
        try {
            appendDebugLog("select bundled disk: " + currentDevice.name + "/" + diskName);
            File selected = copyAssetToPrivateFile(diskName);
            currentRomPath = copyAssetToPrivateFile(currentDevice.biosAsset).getAbsolutePath();
            currentDiskPath = selected.getAbsolutePath();
            currentImageName = diskName;
            currentDiskReadOnly = true;
            loadCurrentSelection();
        } catch (Exception e) {
            appendDebugLog("load bundled failed: " + e.getMessage());
            showMessage(e.getMessage());
        }
    }

    private void loadUserImage(File file) {
        try {
            appendDebugLog("select user image: " + file.getAbsolutePath());
            boolean directRom = isLikelyRomFile(file);
            if (isYuxingVcdPlayer()) {
                boolean cdvHeader = isLikelyYuxingCdvBin(file);
                appendDebugLog("vcd bin route: biosMedia=true direct=false cdvHeader=" + cdvHeader
                        + " size=" + file.length());
                currentRomPath = copyAssetToPrivateFile(currentDevice.biosAsset).getAbsolutePath();
                currentDiskPath = file.getAbsolutePath();
            } else if (directRom) {
                currentRomPath = file.getAbsolutePath();
                currentDiskPath = null;
            } else {
                currentRomPath = copyAssetToPrivateFile(currentDevice.biosAsset).getAbsolutePath();
                currentDiskPath = file.getAbsolutePath();
            }
            currentImageName = file.getName();
            currentDiskReadOnly = false;
            loadCurrentSelection();
        } catch (Exception e) {
            appendDebugLog("load user image failed: " + e.getMessage());
            showMessage(e.getMessage());
        }
    }

    private boolean canHotSwapDisk() {
        return nativeIsLoaded()
                && currentDiskPath != null
                && currentDevice != null
                && (currentDevice.machine == MACHINE_BBK || currentDevice.machine == MACHINE_SB2K);
    }

    private ArrayList<File> hotSwapUserDiskFiles() {
        ArrayList<File> files = new ArrayList<>();
        for (File file : userImageFiles()) {
            if (isDiskSwapFileName(file.getName())) {
                files.add(file);
            }
        }
        return files;
    }

    private void confirmHotSwapDiskSafe(Runnable action) {
        if (!canHotSwapDisk()) {
            showDialogMessage("运行中换盘", "请先载入 BBK 或 SB2K 的软盘镜像。");
            return;
        }
        if (!nativeDiskDirty()) {
            action.run();
            return;
        }
        if (currentDiskReadOnly) {
            new AlertDialog.Builder(this)
                    .setTitle("内置镜像只读")
                    .setMessage("当前修改只在本次运行有效，无法写回内置镜像。请确认程序已经提示换盘，再放弃修改并换入新盘。")
                    .setPositiveButton("放弃并换盘", (dialog, which) -> {
                        diskSaveButton.setDirty(false);
                        action.run();
                    })
                    .setNegativeButton("取消", null)
                    .show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("换盘前保存")
                .setMessage("当前软盘镜像已有修改。请确认程序已经提示换盘，再选择是否保存后换盘。")
                .setPositiveButton("保存后换盘", (dialog, which) -> {
                    if (nativeSaveDiskImage()) {
                        diskSaveButton.setDirty(false);
                        action.run();
                    } else {
                        showMessage(nativeLastError());
                    }
                })
                .setNegativeButton("不保存换盘", (dialog, which) -> {
                    diskSaveButton.setDirty(false);
                    action.run();
                })
                .setNeutralButton("取消", null)
                .show();
    }

    private void hotSwapBundledDisk(String diskName) {
        try {
            appendDebugLog("hot swap bundled disk: " + currentDevice.name + "/" + diskName);
            File selected = copyAssetToPrivateFile(diskName);
            hotSwapDisk(selected.getAbsolutePath(), diskName, true);
        } catch (Exception e) {
            appendDebugLog("hot swap bundled failed: " + e.getMessage());
            showMessage(e.getMessage());
        }
    }

    private void hotSwapUserDisk(File file) {
        try {
            appendDebugLog("hot swap user disk: " + file.getAbsolutePath());
            if (!isDiskSwapFileName(file.getName())) {
                showDialogMessage("无法换盘", "运行中换盘只支持 .img / .ima 软盘镜像。");
                return;
            }
            hotSwapDisk(file.getAbsolutePath(), userImageLabel(file), false);
        } catch (Exception e) {
            appendDebugLog("hot swap user failed: " + e.getMessage());
            showMessage(e.getMessage());
        }
    }

    private void hotSwapDisk(String diskPath, String imageName, boolean readOnly) {
        if (!canHotSwapDisk()) {
            showDialogMessage("运行中换盘", "请先载入 BBK 或 SB2K 的软盘镜像。");
            return;
        }
        if (nativeSwapDiskImage(diskPath)) {
            currentDiskPath = diskPath;
            currentImageName = imageName;
            currentDiskReadOnly = readOnly;
            if (diskSaveButton != null) diskSaveButton.setDirty(nativeDiskDirty());
            updateCurrentImageLabel();
            appendDebugLog("hot swap success: " + imageName + " path=" + diskPath);
            showMessage("已换入：" + imageName);
        } else {
            String error = nativeLastError();
            appendDebugLog("hot swap failed: " + error);
            showDialogMessage("换盘失败", error);
        }
    }

    private void importUserImage(Uri uri) throws Exception {
        String sourceName = importedFileName(uri, "selected.img");
        appendDebugLog("import start: source=" + sourceName + " uri=" + uri);
        if (!isSupportedImageName(sourceName)) {
            throw new IllegalStateException(supportedImageHint());
        }

        String targetName = userTargetName(sourceName);
        if (conflictsWithBuiltInName(sourceName) || conflictsWithBuiltInName(targetName)
                || userImageFileExists(sourceName)
                || userImageFileExists(targetName)) {
            throw new IllegalStateException("镜像文件名已存在，请修改文件名后再导入。");
        }

        File target = new File(userImageDir(), targetName);
        if (!target.getParentFile().exists() && !target.getParentFile().mkdirs()) {
            throw new IllegalStateException("无法创建用户镜像目录。");
        }

        boolean imported = false;
        try {
            if (sourceName.toLowerCase(Locale.US).endsWith(".imz")) {
                extractZipUriToFile(uri, target);
            } else {
                copyUriToFile(uri, target);
            }
            imported = true;
            if (isLikelyRomFile(target) && matchesKnownBios(target)) {
                target.delete();
                imported = false;
                throw new IllegalStateException("系统 BIOS 不允许导入。");
            }
        } finally {
            if (!imported) target.delete();
        }

        appendDebugLog("import success: " + target.getAbsolutePath());
        loadUserImage(target);
    }

    private ArrayList<String> bundledImageNames() throws Exception {
        String[] names = getAssets().list(currentDevice.assetDir);
        ArrayList<String> images = new ArrayList<>();
        if (names != null) {
            for (String name : names) {
                if (name.toLowerCase(Locale.US).endsWith(".nes")) continue;
                if (name.equalsIgnoreCase(currentDevice.biosAsset)) continue;
                if (isSupportedImageName(name)) images.add(name);
            }
        }
        Collections.sort(images);
        return images;
    }

    private ArrayList<File> userImageFiles() {
        ArrayList<File> files = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        File root = userImageDir();
        addUserImageFiles(files, seen, root);
        Collections.sort(files, (a, b) -> userImageLabel(a).compareToIgnoreCase(userImageLabel(b)));
        return files;
    }

    private void addUserImageFiles(ArrayList<File> files, HashSet<String> seen, File dir) {
        String dirKey = "dir:" + userImageKey(dir);
        if (seen.contains(dirKey)) return;
        seen.add(dirKey);
        File[] entries = dir.listFiles();
        if (entries != null) {
            for (File file : entries) {
                if (file.isDirectory()) {
                    addUserImageFiles(files, seen, file);
                } else if (file.isFile() && isSupportedImageName(file.getName())) {
                    String key = "file:" + userImageKey(file);
                    if (seen.contains(key)) continue;
                    seen.add(key);
                    files.add(file);
                }
            }
        }
    }

    private void showUserImageManager() {
        ArrayList<File> files = userImageFiles();
        if (files.isEmpty()) {
            showDialogMessage("管理已导入镜像", "当前机型还没有导入镜像。");
            return;
        }

        String[] labels = new String[files.size()];
        for (int i = 0; i < files.size(); i++) {
            labels[i] = userImageLabel(files.get(i));
        }
        new AlertDialog.Builder(this)
                .setTitle("删除已导入镜像")
                .setItems(labels, (dialog, which) -> confirmDeleteUserImage(files.get(which)))
                .show();
    }

    private void confirmDeleteUserImage(File file) {
        String path = file.getAbsolutePath();
        if (path.equals(currentRomPath) || path.equals(currentDiskPath)) {
            showDialogMessage("无法删除", "当前镜像正在运行，请先切换到其他镜像后再删除。");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("删除镜像")
                .setMessage("确定删除“" + userImageLabel(file) + "”吗？")
                .setPositiveButton("删除", (dialog, which) -> {
                    if (file.delete()) {
                        showMessage("已删除 " + userImageLabel(file));
                    } else {
                        showMessage("删除失败");
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void confirmDiskSafe(Runnable action) {
        if (!nativeIsLoaded() || !nativeDiskDirty()) {
            action.run();
            return;
        }
        if (currentDiskReadOnly) {
            new AlertDialog.Builder(this)
                    .setTitle("内置镜像只读")
                    .setMessage("当前修改只在本次运行有效，无法写回内置镜像。是否继续并放弃这些修改？")
                    .setPositiveButton("放弃并继续", (dialog, which) -> {
                        diskSaveButton.setDirty(false);
                        action.run();
                    })
                    .setNegativeButton("取消", null)
                    .show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("软盘镜像已修改")
                .setMessage("是否先保存当前软盘镜像？")
                .setPositiveButton("保存并继续", (dialog, which) -> {
                    if (nativeSaveDiskImage()) {
                        diskSaveButton.setDirty(false);
                        action.run();
                    } else {
                        showMessage(nativeLastError());
                    }
                })
                .setNegativeButton("不保存", (dialog, which) -> {
                    diskSaveButton.setDirty(false);
                    action.run();
                })
                .setNeutralButton("取消", null)
                .show();
    }

    private void saveDiskImage() {
        boolean saved = nativeSaveDiskImage();
        String message = nativeLastError();
        appendDebugLog("save disk image: saved=" + saved + " message=" + message);
        if (saved) {
            diskSaveButton.setDirty(nativeDiskDirty());
        }
        showMessage(message);
    }

    private void confirmSaveDiskImage() {
        if (!nativeIsLoaded() || !nativeDiskDirty()) {
            showMessage("当前镜像没有待保存修改。");
            return;
        }
        if (currentDiskReadOnly) {
            showDialogMessage("内置镜像只读",
                    "内置镜像不能写回应用内置文件。请先通过“导入手机镜像”导入到我的镜像，再保存修改。");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("写入软盘镜像")
                .setMessage("是否将当前修改写入镜像文件？")
                .setPositiveButton("写入", (dialog, which) -> saveDiskImage())
                .setNegativeButton("取消", null)
                .show();
    }

    private void showMessage(String message) {
        if (message == null || message.isEmpty()) return;
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private void showDialogMessage(String title, String message) {
        if (message == null || message.isEmpty()) return;
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("知道了", null)
                .show();
        TextView messageView = dialog.findViewById(android.R.id.message);
        if (messageView != null) {
            Linkify.addLinks(messageView, Linkify.WEB_URLS);
            messageView.setLinksClickable(true);
            messageView.setMovementMethod(LinkMovementMethod.getInstance());
        }
    }

    private void setupDebugLogging() {
        if (!isDebugBuild()) return;
        try {
            File logFile = debugLogFile();
            File parent = logFile.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                throw new IllegalStateException("Unable to create debug log directory.");
            }
            trimDebugLogIfNeeded(logFile);
            nativeSetDebugLogPath(logFile.getAbsolutePath());
        } catch (Exception e) {
            Log.w("BBKDebugLog", "setup failed", e);
        }
    }

    private boolean isDebugBuild() {
        return BuildConfig.DEBUG;
    }

    private File debugLogFile() {
        return new File(new File(getFilesDir(), DEBUG_LOG_DIR), DEBUG_LOG_FILE);
    }

    private synchronized void appendDebugLog(String message) {
        if (!isDebugBuild() || message == null || message.isEmpty()) return;
        File logFile = debugLogFile();
        try {
            File parent = logFile.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                return;
            }
            trimDebugLogIfNeeded(logFile);
            String line = debugTimestamp() + " APP " + message + "\n";
            try (FileOutputStream out = new FileOutputStream(logFile, true)) {
                out.write(line.getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception e) {
            Log.w("BBKDebugLog", "append failed", e);
        }
    }

    private void trimDebugLogIfNeeded(File logFile) throws Exception {
        if (logFile.exists() && logFile.length() <= DEBUG_LOG_MAX_BYTES) {
            return;
        }
        if (!logFile.exists() && logFile.getParentFile() != null
                && !logFile.getParentFile().exists()) {
            logFile.getParentFile().mkdirs();
        }
        if (logFile.exists() && logFile.length() > DEBUG_LOG_MAX_BYTES) {
            try (FileOutputStream out = new FileOutputStream(logFile, false)) {
                String line = debugTimestamp() + " APP debug log truncated at "
                        + DEBUG_LOG_MAX_BYTES + " bytes\n";
                out.write(line.getBytes(StandardCharsets.UTF_8));
            }
        }
    }

    private String debugTimestamp() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(new Date());
    }

    private void showDebugLogPanel() {
        if (!isDebugBuild()) return;
        appendDebugLog("open debug log panel");
        File logFile = debugLogFile();
        String message = "日志文件：" + logFile.getName()
                + "\n大小：" + formatByteSize(logFile.exists() ? logFile.length() : 0)
                + "\n路径：" + logFile.getAbsolutePath();
        new AlertDialog.Builder(this)
                .setTitle("Debug 日志")
                .setMessage(message)
                .setPositiveButton("导出日志", (dialog, which) -> exportDebugLog())
                .setNegativeButton("清空日志", (dialog, which) -> clearDebugLog())
                .setNeutralButton("关闭", null)
                .show();
    }

    private String formatByteSize(long bytes) {
        if (bytes >= 1024L * 1024L) {
            return String.format(Locale.US, "%.2f MB", bytes / (1024f * 1024f));
        }
        if (bytes >= 1024L) {
            return String.format(Locale.US, "%.1f KB", bytes / 1024f);
        }
        return bytes + " B";
    }

    private void exportDebugLog() {
        if (!isDebugBuild()) return;
        appendDebugLog("export debug log requested");
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TITLE, "bbk-debug-"
                + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date())
                + ".txt");
        try {
            startActivityForResult(intent, REQUEST_EXPORT_DEBUG_LOG);
        } catch (Exception e) {
            appendDebugLog("export picker failed: " + e.getMessage());
            showDialogMessage("导出失败", e.getMessage());
        }
    }

    private void exportDebugLogToUri(Uri uri) {
        appendDebugLog("export debug log to uri: " + uri);
        try (InputStream in = new FileInputStream(debugLogFile());
             OutputStream out = getContentResolver().openOutputStream(uri)) {
            if (out == null) throw new IllegalStateException("无法写入目标文件。");
            copyStream(in, out);
            showMessage("日志已导出");
        } catch (Exception e) {
            appendDebugLog("export debug log failed: " + e.getMessage());
            showDialogMessage("导出失败", e.getMessage());
        }
    }

    private void clearDebugLog() {
        if (!isDebugBuild()) return;
        File logFile = debugLogFile();
        try {
            File parent = logFile.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                throw new IllegalStateException("无法创建日志目录。");
            }
            try (FileOutputStream out = new FileOutputStream(logFile, false)) {
                String line = debugTimestamp() + " APP debug log cleared\n";
                out.write(line.getBytes(StandardCharsets.UTF_8));
            }
            showMessage("日志已清空");
        } catch (Exception e) {
            showDialogMessage("清空失败", e.getMessage());
        }
    }

    private void handleCaptureButtonClick() {
        if (screenRecorder != null && screenRecorder.isRecording()) {
            stopScreenRecording(true);
            return;
        }
        showCaptureMenu();
    }

    private void showCaptureMenu() {
        String[] items = {"截图", "开始录屏"};
        new AlertDialog.Builder(this)
                .setTitle("画面保存")
                .setItems(items, (dialog, which) -> {
                    if (which == 0) captureScreenshot();
                    if (which == 1) startScreenRecording();
                })
                .show();
    }

    private void captureScreenshot() {
        try {
            File dir = mediaOutputDir(SCREENSHOT_DIR);
            Bitmap bitmap = readCurrentFrameBitmap();
            File outFile = new File(dir, "screenshot-"
                    + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date())
                    + ".png");
            try (FileOutputStream out = new FileOutputStream(outFile)) {
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    throw new IllegalStateException("截图编码失败。");
                }
            } finally {
                bitmap.recycle();
            }
            appendDebugLog("screenshot saved: " + outFile.getAbsolutePath());
            showMessage("截图已保存：" + outFile.getName());
        } catch (Exception e) {
            appendDebugLog("screenshot failed: " + e.getMessage());
            showDialogMessage("截图失败", e.getMessage());
        }
    }

    private void startScreenRecording() {
        try {
            if (!nativeIsLoaded()) {
                showMessage("请先载入镜像。");
                return;
            }
            if (screenRecorder != null && screenRecorder.isRecording()) {
                return;
            }
            File dir = mediaOutputDir(SCREEN_RECORDING_DIR);
            File outFile = new File(dir, "recording-"
                    + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date())
                    + ".mp4");
            ScreenRecorder recorder = new ScreenRecorder(this, outFile);
            recorder.start();
            screenRecorder = recorder;
            if (captureButton != null) captureButton.setRecording(true);
            appendDebugLog("screen recording started: " + outFile.getAbsolutePath());
            showMessage("开始录屏");
        } catch (Exception e) {
            screenRecorder = null;
            if (captureButton != null) captureButton.setRecording(false);
            appendDebugLog("screen recording start failed: " + e.getMessage());
            showDialogMessage("录屏失败", e.getMessage());
        }
    }

    private void stopScreenRecording(boolean showToast) {
        ScreenRecorder recorder = screenRecorder;
        if (recorder == null) return;
        screenRecorder = null;
        File file = recorder.stop();
        if (captureButton != null) captureButton.setRecording(false);
        appendDebugLog("screen recording stopped: " + (file != null ? file.getAbsolutePath() : "failed"));
        if (showToast) {
            if (file != null && file.exists() && file.length() > 0) {
                showMessage("录屏已保存：" + file.getName());
            } else {
                showMessage("录屏已停止，但文件不可用。");
            }
        }
    }

    private boolean supportsVirtualPrinter() {
        return currentDevice.machine == MACHINE_BBK
                || (isSb2kVirtualPrinterEnabled() && currentDevice.machine == MACHINE_SB2K);
    }

    private boolean isSb2kVirtualPrinterEnabled() {
        return isDebugBuild();
    }

    private void pollVirtualPrinter() {
        if (!supportsVirtualPrinter()) {
            return;
        }

        while (true) {
            int read = nativeReadPrinterEvents(printerEventBuffer, printerEventBuffer.length);
            if (read <= 0) {
                break;
            }
            if (virtualPrinter == null) {
                virtualPrinter = new VirtualPrinter(
                        isSb2kVirtualPrinterEnabled() && currentDevice.machine == MACHINE_SB2K);
            }
            virtualPrinter.acceptEvents(printerEventBuffer, read);
            if (virtualPrinter.isFinishRequested()) {
                finishVirtualPrinter(true);
                return;
            }
            if (read < printerEventBuffer.length) {
                break;
            }
        }

        if (virtualPrinter != null) {
            setPrinterButtonActive(virtualPrinter.isActive());
            if (virtualPrinter.shouldFinishForIdle(SystemClock.uptimeMillis())) {
                finishVirtualPrinter(true);
            }
        } else {
            setPrinterButtonActive(false);
        }
    }

    private void finishVirtualPrinter(boolean showToast) {
        VirtualPrinter printer = virtualPrinter;
        if (printer == null) {
            setPrinterButtonActive(false);
            clearPrinterPreview();
            return;
        }
        virtualPrinter = null;
        setPrinterButtonActive(false);
        Bitmap preview = showToast ? printer.createPreviewSnapshot() : null;
        Thread finisher = new Thread(() -> {
            try {
                File file = printer.finish();
                if (file != null) {
                    appendDebugLog("printer saved: " + file.getAbsolutePath());
                    if (showToast) {
                        handler.post(() -> showPrintPreviewDialog(file, preview));
                    } else if (preview != null) {
                        preview.recycle();
                    }
                } else if (preview != null) {
                    preview.recycle();
                }
            } catch (Exception e) {
                if (preview != null) preview.recycle();
                appendDebugLog("printer failed: " + e.getMessage());
                if (showToast) {
                    handler.post(() -> showDialogMessage("打印失败", e.getMessage()));
                }
            } finally {
                handler.post(this::clearPrinterPreview);
            }
        }, "BBKPrinterFinish");
        finisher.start();
    }

    private void publishPrinterPreview(Bitmap paper, float focusY, boolean active) {
        if (emulatorView != null) {
            emulatorView.setPrinterPreview(paper, focusY, active);
        }
    }

    private void clearPrinterPreview() {
        if (emulatorView != null) {
            emulatorView.clearPrinterPreview();
        }
    }

    private void showPrintPreviewDialog(File file, Bitmap preview) {
        if (preview == null || preview.isRecycled()) {
            showMessage("打印已保存：" + file.getName());
            return;
        }

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(4), dp(6), dp(4), 0);

        TextView label = new TextView(this);
        label.setText("已保存：" + file.getName());
        label.setTextColor(0xFF263442);
        label.setTextSize(13);
        label.setGravity(Gravity.CENTER);
        label.setPadding(0, 0, 0, dp(8));
        panel.addView(label, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        ImageView image = new ImageView(this);
        image.setImageBitmap(preview);
        image.setAdjustViewBounds(true);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setBackgroundColor(0xFFF4F6F8);
        image.setPadding(dp(6), dp(6), dp(6), dp(6));
        image.setMaxHeight(dp(520));
        panel.addView(image, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("打印完成")
                .setView(panel)
                .setPositiveButton("知道了", null)
                .create();
        dialog.setOnDismissListener(d -> {
            image.setImageDrawable(null);
            if (!preview.isRecycled()) preview.recycle();
        });
        dialog.show();
    }

    private void setPrinterButtonActive(boolean active) {
        if (printerButton == null) return;
        printerButton.setPrinting(active);
        int visibility = active ? View.VISIBLE : View.GONE;
        if (printerButton.getVisibility() != visibility) {
            printerButton.setVisibility(visibility);
        }
    }

    private File mediaOutputDir(String name) throws Exception {
        if (!hasPublicStorageAccess()) {
            promptForPublicStorageAccessIfNeeded();
            throw new IllegalStateException("需要授予存储目录权限后才能保存到 /sdcard/"
                    + APP_PUBLIC_ROOT + "/" + name + "。");
        }
        File dir = new File(publicUserImageRoot(), name);
        if (!ensureDir(dir) || !dir.canWrite()) {
            throw new IllegalStateException("无法写入 /sdcard/" + APP_PUBLIC_ROOT + "/" + name + "。");
        }
        return dir;
    }

    private Bitmap readCurrentFrameBitmap() throws Exception {
        if (!nativeIsLoaded()) {
            throw new IllegalStateException("请先载入镜像。");
        }
        int width = nativeFrameWidth();
        int height = nativeFrameHeight();
        int[] pixels = new int[width * height];
        boolean read = false;
        for (int i = 0; i < 6; i++) {
            if (nativeReadFrame(pixels)) {
                read = true;
                break;
            }
            SystemClock.sleep(8);
        }
        if (!read) {
            throw new IllegalStateException("当前画面正忙，请稍后重试。");
        }
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height);
        return bitmap;
    }

    private void updateCurrentImageLabel() {
        if (currentImageLabel == null) return;
        String name = currentImageName;
        if (name == null || name.isEmpty()) {
            name = "请选择镜像";
        } else if (currentDiskReadOnly && currentDiskPath != null) {
            name = name + "（内置只读）";
        }
        currentImageLabel.setText(name);
    }

    private void handleLaunchIntent(Intent intent) {
        if (intent == null) return;
        String romPath = intent.getStringExtra("romPath");
        String diskPath = intent.getStringExtra("diskPath");
        if (romPath == null) return;

        currentRomPath = romPath;
        currentDiskPath = diskPath;
        currentImageName = diskPath != null ? new File(diskPath).getName() : new File(romPath).getName();
        currentDiskReadOnly = false;
        int machine = intent.getIntExtra("machine", MACHINE_BBK);
        appendDebugLog("handle launch intent: machine=" + machine
                + " rom=" + romPath + " disk=" + diskPath);
        showDeviceEmulator(profileForMachine(machine), false);
        loadCurrentSelection();
    }

    private DeviceProfile profileForMachine(int machine) {
        if (machine == MACHINE_SB2K) return SB2K_PROFILE;
        if (machine == MACHINE_YUXING_98) return YUXING_98_PROFILE;
        if (machine == MACHINE_YUXING_VCD_PLAYER) return YUXING_VCD_PLAYER_PROFILE;
        return BBK_PROFILE;
    }

    private void copyUriToFile(Uri uri, File outFile) throws Exception {
        try (InputStream in = getContentResolver().openInputStream(uri);
             FileOutputStream out = new FileOutputStream(outFile)) {
            if (in == null) throw new IllegalStateException("Unable to open selected file.");
            copyStream(in, out);
        }
    }

    private void extractZipUriToFile(Uri uri, File outFile) throws Exception {
        InputStream source = getContentResolver().openInputStream(uri);
        if (source == null) throw new IllegalStateException("Unable to open selected file.");
        try (InputStream in = source;
             ZipInputStream zip = new ZipInputStream(in)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory()) continue;
                try (FileOutputStream out = new FileOutputStream(outFile)) {
                    copyStream(zip, out);
                }
                return;
            }
        }
        throw new IllegalStateException("压缩包内没有可用镜像。");
    }

    private String importedFileName(Uri uri, String fallback) {
        String name = null;
        try (Cursor cursor = getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0) name = cursor.getString(index);
            }
        } catch (Exception ignored) {
        }
        if (name == null || name.trim().isEmpty()) {
            name = fallback;
        }
        name = name.replace('\\', '_').replace('/', '_').trim();
        return name.isEmpty() ? fallback : name;
    }

    private void ensureUserImageDirectories() {
        if (hasPublicStorageAccess()) {
            File publicRoot = publicUserImageRoot();
            if (userImageRoot == null || !publicRoot.equals(userImageRoot)) {
                userImageRoot = null;
            }
        }
        File root = userImageRoot();
        boolean bbk = ensureDir(new File(root, BBK_PROFILE.userFolder));
        boolean sb2k = ensureDir(new File(root, SB2K_PROFILE.userFolder));
        boolean yx = ensureDir(new File(root, YUXING_98_PROFILE.userFolder));
        boolean yxVcd = ensureDir(new File(root, YUXING_VCD_PLAYER_PROFILE.userFolder));
        boolean nsf = ensureDir(new File(root, APU_NSF_USER_FOLDER));
        boolean screenshot = ensureDir(new File(root, SCREENSHOT_DIR));
        boolean recording = ensureDir(new File(root, SCREEN_RECORDING_DIR));
        boolean print = ensureDir(new File(root, PRINT_DIR));
        appendDebugLog("ensure user image dirs: root=" + root.getAbsolutePath()
                + " publicAccess=" + hasPublicStorageAccess()
                + " BBK=" + bbk + " SB2K=" + sb2k + " YX=" + yx + " YX-VCD=" + yxVcd
                + " NSF=" + nsf + " screenshot=" + screenshot
                + " recording=" + recording + " print=" + print);
    }

    private File userImageRoot() {
        if (userImageRoot != null) return userImageRoot;
        File publicRoot = publicUserImageRoot();
        if (hasPublicStorageAccess() && ensureDir(publicRoot) && publicRoot.canWrite()) {
            userImageRoot = publicRoot;
            return userImageRoot;
        }

        File externalFiles = getExternalFilesDir(null);
        if (externalFiles != null) {
            userImageRoot = new File(externalFiles, APP_PUBLIC_ROOT);
        } else {
            userImageRoot = new File(getFilesDir(), USER_DISK_ROOT);
        }
        ensureDir(userImageRoot);
        return userImageRoot;
    }

    private File publicUserImageRoot() {
        return new File(Environment.getExternalStorageDirectory(), APP_PUBLIC_ROOT);
    }

    private boolean hasPublicStorageAccess() {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            return Environment.isExternalStorageManager();
        }
        return checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void promptForPublicStorageAccessIfNeeded() {
        if (hasPublicStorageAccess() || storagePermissionPromptShown) return;
        storagePermissionPromptShown = true;
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            new AlertDialog.Builder(this)
                    .setTitle("需要存储目录权限")
                    .setMessage("为了自动创建 /sdcard/6502-Emulator/BBK、SB2K、YX、YX-VCD、NSF、screenshot、screen recording、Print，并让导入镜像和画面、打印文件保存进入对应目录，需要授予“管理所有文件”权限。")
                    .setPositiveButton("去授权", (dialog, which) -> openManageStorageSettings())
                    .setNegativeButton("稍后", (dialog, which) ->
                            appendDebugLog("manage storage permission postponed"))
                    .show();
        } else {
            requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE},
                    REQUEST_LEGACY_STORAGE);
        }
    }

    private void openManageStorageSettings() {
        Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
        intent.setData(Uri.parse("package:" + getPackageName()));
        try {
            startActivityForResult(intent, REQUEST_MANAGE_STORAGE);
        } catch (Exception e) {
            Intent fallback = new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
            startActivityForResult(fallback, REQUEST_MANAGE_STORAGE);
        }
    }

    private Uri userImageInitialUri() {
        File root = publicUserImageRoot();
        File dir = new File(root, currentDevice.userFolder);
        if (!hasPublicStorageAccess() || !dir.exists()) return null;
        String docId = "primary:" + APP_PUBLIC_ROOT + "/" + currentDevice.userFolder;
        return DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE_AUTHORITY, docId);
    }

    private boolean ensureDir(File dir) {
        try {
            return dir.exists() ? dir.isDirectory() : dir.mkdirs();
        } catch (Exception e) {
            appendDebugLog("ensure dir failed: " + dir.getAbsolutePath() + " " + e.getMessage());
            return false;
        }
    }

    private File userImageDir() {
        File dir = new File(userImageRoot(), currentDevice.userFolder);
        ensureDir(dir);
        return dir;
    }

    private boolean userImageFileExists(String name) {
        return new File(userImageDir(), name).exists();
    }

    private String userImageKey(File file) {
        try {
            return file.getCanonicalPath().toLowerCase(Locale.US);
        } catch (Exception ignored) {
            return file.getAbsolutePath().toLowerCase(Locale.US);
        }
    }

    private String userImageLabel(File file) {
        return file.getName();
    }

    private String userTargetName(String sourceName) {
        String lower = sourceName.toLowerCase(Locale.US);
        if (!lower.endsWith(".imz")) return sourceName;
        int dot = sourceName.lastIndexOf('.');
        String baseName = dot > 0 ? sourceName.substring(0, dot) : sourceName;
        return baseName + ".img";
    }

    private boolean isSupportedImageName(String name) {
        String lower = name.toLowerCase(Locale.US);
        if (isYuxingVcdPlayer()) {
            return lower.endsWith(".bin");
        }
        return lower.endsWith(".nes")
                || lower.endsWith(".img")
                || lower.endsWith(".ima")
                || lower.endsWith(".imz");
    }

    private boolean isDiskSwapFileName(String name) {
        String lower = name.toLowerCase(Locale.US);
        return lower.endsWith(".img")
                || lower.endsWith(".ima");
    }

    private String supportedImageHint() {
        if (isYuxingVcdPlayer()) {
            return "请选择 .bin 镜像文件。";
        }
        return "请选择 .nes / .img / .ima / .imz 镜像文件。";
    }

    private boolean conflictsWithBuiltInName(String name) throws Exception {
        String[] names = getAssets().list(currentDevice.assetDir);
        if (names == null) return false;
        for (String assetName : names) {
            if (assetName.equalsIgnoreCase(name)) return true;
        }
        return false;
    }

    private boolean isLikelyRomFile(File file) throws Exception {
        String lower = file.getName().toLowerCase(Locale.US);
        if (lower.endsWith(".img") || lower.endsWith(".ima")
                || lower.endsWith(".imz") || lower.endsWith(".bin")) {
            return false;
        }
        try (InputStream in = new java.io.FileInputStream(file)) {
            byte[] header = new byte[4];
            int read = in.read(header);
            return read == 4 && header[0] == 'N' && header[1] == 'E'
                    && header[2] == 'S' && header[3] == 0x1A;
        }
    }

    private boolean isLikelyYuxingCdvBin(File file) throws Exception {
        String lower = file.getName().toLowerCase(Locale.US);
        if (!lower.endsWith(".bin") || file.length() < 0x800L) return false;
        byte[] header = new byte[4];
        try (InputStream in = new FileInputStream(file)) {
            int read = in.read(header);
            if (read != 4) return false;
        }
        int prgPages = (header[0] & 0xFF) + 1;
        int chrMarker = header[1] & 0xFF;
        int chrPages = chrMarker == 0xFF ? 0 : chrMarker << 1;
        int trainerSize = (header[2] & 0xFF) == 1 ? 0x2000 : 0;
        int mode = header[3] & 0xFF;
        long expectedSize = 0x800L + trainerSize
                + (long) prgPages * 0x4000L
                + (long) chrPages * 0x2000L;
        return mode <= 0x0F && expectedSize == file.length();
    }

    private boolean matchesKnownBios(File file) throws Exception {
        return matchesAsset(file, BBK_PROFILE)
                || matchesAsset(file, SB2K_PROFILE)
                || matchesAsset(file, YUXING_98_PROFILE);
    }

    private boolean matchesAsset(File file, DeviceProfile profile) throws Exception {
        String assetPath = profile.assetDir + "/" + profile.biosAsset;
        try (InputStream fileIn = new java.io.FileInputStream(file);
             InputStream assetIn = getAssets().open(assetPath)) {
            return streamsEqual(fileIn, assetIn);
        }
    }

    private boolean streamsEqual(InputStream a, InputStream b) throws Exception {
        byte[] ab = new byte[64 * 1024];
        byte[] bb = new byte[64 * 1024];
        while (true) {
            int ar = a.read(ab);
            int br = b.read(bb);
            if (ar != br) return false;
            if (ar == -1) return true;
            for (int i = 0; i < ar; i++) {
                if (ab[i] != bb[i]) return false;
            }
        }
    }

    private File copyAssetToPrivateFile(String assetName) throws Exception {
        File dir = new File(new File(getFilesDir(), "bundled"), currentDevice.assetDir);
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IllegalStateException("Unable to create bundled asset directory.");
        }

        String lower = assetName.toLowerCase(Locale.US);
        if (lower.endsWith(".imz")) {
            return extractZipAssetToPrivateFile(assetName, dir);
        }

        File outFile = new File(dir, assetName);
        if (outFile.exists() && outFile.length() > 0) {
            try (InputStream fileIn = new java.io.FileInputStream(outFile);
                 InputStream assetIn = getAssets().open(currentDevice.assetDir + "/" + assetName)) {
                if (streamsEqual(fileIn, assetIn)) {
                    return outFile;
                }
            }
        }

        try (InputStream in = getAssets().open(currentDevice.assetDir + "/" + assetName);
             FileOutputStream out = new FileOutputStream(outFile)) {
            copyStream(in, out);
        }
        return outFile;
    }

    private File extractZipAssetToPrivateFile(String assetName, File dir) throws Exception {
        String baseName = assetName.substring(0, assetName.length() - 4);
        File outFile = new File(dir, baseName + ".img");
        if (outFile.exists() && outFile.length() > 0) {
            try (ZipInputStream zip = new ZipInputStream(
                    getAssets().open(currentDevice.assetDir + "/" + assetName));
                 InputStream fileIn = new java.io.FileInputStream(outFile)) {
                ZipEntry entry;
                while ((entry = zip.getNextEntry()) != null) {
                    if (entry.isDirectory()) continue;
                    if (streamsEqual(fileIn, zip)) {
                        return outFile;
                    }
                    break;
                }
            }
        }

        try (ZipInputStream zip = new ZipInputStream(
                getAssets().open(currentDevice.assetDir + "/" + assetName))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory()) continue;
                try (FileOutputStream out = new FileOutputStream(outFile)) {
                    copyStream(zip, out);
                }
                return outFile;
            }
        }
        throw new IllegalStateException("No disk image found in " + assetName + ".");
    }

    private void copyStream(InputStream in, OutputStream out) throws Exception {
        byte[] buffer = new byte[64 * 1024];
        int read;
        while ((read = in.read(buffer)) != -1) {
            out.write(buffer, 0, read);
        }
    }

    private int joyBitForKey(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_W:
                return JOY_UP;
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_S:
                return JOY_DOWN;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_A:
                return JOY_LEFT;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_D:
                return JOY_RIGHT;
            case KeyEvent.KEYCODE_SPACE:
            case KeyEvent.KEYCODE_BUTTON_A:
            case KeyEvent.KEYCODE_BUTTON_Y:
                return JOY_A;
            case KeyEvent.KEYCODE_SHIFT_LEFT:
            case KeyEvent.KEYCODE_SHIFT_RIGHT:
            case KeyEvent.KEYCODE_BUTTON_B:
            case KeyEvent.KEYCODE_BUTTON_X:
                return JOY_B;
            case KeyEvent.KEYCODE_TAB:
            case KeyEvent.KEYCODE_BUTTON_SELECT:
                return JOY_SELECT;
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_BUTTON_START:
                return JOY_START;
            default:
                return 0;
        }
    }

    private void setJoyBit(int bit, boolean pressed) {
        if (pressed) {
            hardwareJoypadMask |= bit;
        } else {
            hardwareJoypadMask &= ~bit;
        }
        applyJoypadMask();
    }

    private void setPanelJoypadMask(int mask) {
        panelJoypadMask = mask & 0xFF;
        applyJoypadMask();
    }

    private void applyJoypadMask() {
        joypadMask = (panelJoypadMask | hardwareJoypadMask) & 0xFF;
        nativeSetJoypad(0, joypadMask);
        if (gamepadView != null) {
            gamepadView.setMask(joypadMask);
        }
    }

    private boolean isGameControllerEvent(MotionEvent event) {
        int source = event.getSource();
        return (source & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
                || (source & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD;
    }

    private int joyAxisMask(MotionEvent event) {
        float x = centeredAxis(event, MotionEvent.AXIS_X);
        float y = centeredAxis(event, MotionEvent.AXIS_Y);
        float hatX = centeredAxis(event, MotionEvent.AXIS_HAT_X);
        float hatY = centeredAxis(event, MotionEvent.AXIS_HAT_Y);
        if (Math.abs(hatX) > Math.abs(x)) x = hatX;
        if (Math.abs(hatY) > Math.abs(y)) y = hatY;

        int mask = 0;
        if (x <= -GAMEPAD_AXIS_DEADZONE) mask |= JOY_LEFT;
        if (x >= GAMEPAD_AXIS_DEADZONE) mask |= JOY_RIGHT;
        if (y <= -GAMEPAD_AXIS_DEADZONE) mask |= JOY_UP;
        if (y >= GAMEPAD_AXIS_DEADZONE) mask |= JOY_DOWN;
        return mask;
    }

    private float centeredAxis(MotionEvent event, int axis) {
        InputDevice device = event.getDevice();
        if (device == null) return 0f;
        InputDevice.MotionRange range = device.getMotionRange(axis, event.getSource());
        if (range == null) return 0f;
        float value = event.getAxisValue(axis);
        float flat = Math.max(range.getFlat(), 0.05f);
        return Math.abs(value) > flat ? value : 0f;
    }

    private void cycleInputMode() {
        userSelectedInputMode = true;
        inputMode = (inputMode + 1) % 3;
        if (modeButton != null) {
            modeButton.setMode(inputMode);
        }
        if (gamepadView != null) {
            gamepadView.setMode(inputMode);
        }
        releasePanelKeys();
        if (inputMode != MODE_GAMEPAD && joypadMask != 0) {
            joypadMask = 0;
            panelJoypadMask = 0;
            hardwareJoypadMask = 0;
            nativeSetJoypad(0, 0);
        }
        if (inputMode != MODE_MOUSE) {
            mouseButtons = 0;
            mouseTracking = false;
            nativeSetMouse(0, 0, 0);
        }
    }

    private void autoSwitchToMouseModeIfRequested() {
        if (!currentDeviceSupportsAutoMouse() || autoMouseSwitchDone
                || userSelectedInputMode || inputMode == MODE_MOUSE) {
            return;
        }
        if (!nativeMouseRequested()) return;
        if (isYuxingDevice(currentDevice)
                && SystemClock.uptimeMillis() - emulationLoadUptimeMs
                < YUXING_AUTO_MOUSE_BOOT_GRACE_MS) {
            return;
        }
        autoMouseSwitchDone = true;
        inputMode = MODE_MOUSE;
        if (modeButton != null) modeButton.setMode(inputMode);
        if (gamepadView != null) gamepadView.setMode(inputMode);
        releasePanelKeys();
        handler.removeCallbacks(mouseTapRelease);
        syntheticMouseClickActive = false;
        mouseButtons = 0;
        mouseTracking = false;
        mouseTapCandidate = false;
        mouseClickSuppressUntilMs = SystemClock.uptimeMillis() + MOUSE_AUTO_SWITCH_CLICK_SUPPRESS_MS;
        nativeSetMouse(0, 0, 0);
        if (joypadMask != 0) {
            joypadMask = 0;
            panelJoypadMask = 0;
            hardwareJoypadMask = 0;
            nativeSetJoypad(0, 0);
        }
        appendDebugLog("auto switch to mouse mode: image=" + currentImageName
                + " machine=" + currentDevice.name);
    }

    private boolean currentDeviceSupportsAutoMouse() {
        return isYuxingDevice(currentDevice);
    }

    private void releasePanelKeys() {
        if (gamepadView != null) gamepadView.releaseKeys();
    }

    private void startEmulationThread() {
        if (emulationThread != null) return;
        final boolean sb2kMode = currentDevice.machine == MACHINE_SB2K;
        emulationThread = new Thread(() -> {
            if (sb2kMode) {
                Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY);
            }
            long nextFrame = System.nanoTime();
            while (running) {
                if (nativeIsLoaded()) {
                    nativeStepFrame();
                    nextFrame += EMULATION_FRAME_NS;
                    long sleepNs = nextFrame - System.nanoTime();
                    if (sleepNs > 0) {
                        sleepForNanos(sleepNs);
                    } else {
                        nextFrame = System.nanoTime();
                    }
                } else {
                    sleepForNanos(EMULATION_FRAME_NS);
                    nextFrame = System.nanoTime();
                }
            }
        }, "BBKEmulation");
        emulationThread.start();
    }

    private void stopEmulationThread() {
        Thread thread = emulationThread;
        emulationThread = null;
        if (thread == null) return;
        try {
            thread.join(500);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void sleepForNanos(long nanos) {
        if (nanos <= 0) return;
        try {
            long millis = nanos / 1_000_000L;
            int extraNanos = (int) (nanos % 1_000_000L);
            Thread.sleep(millis, extraNanos);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private boolean handleMouseTouch(MotionEvent event, float sensitivity) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            handler.removeCallbacks(mouseTapRelease);
            if (syntheticMouseClickActive) {
                syntheticMouseClickActive = false;
                mouseButtons &= ~MOUSE_LEFT;
            }
            mouseTracking = true;
            lastMouseX = event.getX(0);
            lastMouseY = event.getY(0);
            mouseDownX = lastMouseX;
            mouseDownY = lastMouseY;
            mouseTapCandidate = action == MotionEvent.ACTION_DOWN && mouseButtons == 0
                    && SystemClock.uptimeMillis() >= mouseClickSuppressUntilMs;
            // Moving the pointer must not imply a click; mouse buttons are handled separately.
            nativeSetMouse(mouseButtons, 0, 0);
            return true;
        }
        if (action == MotionEvent.ACTION_MOVE && mouseTracking) {
            float x = event.getX(0);
            float y = event.getY(0);
            int dx = Math.round((x - lastMouseX) * sensitivity);
            int dy = Math.round((y - lastMouseY) * sensitivity);
            lastMouseX = x;
            lastMouseY = y;
            float tapSlop = dp(8);
            if (Math.abs(x - mouseDownX) > tapSlop || Math.abs(y - mouseDownY) > tapSlop) {
                mouseTapCandidate = false;
            }
            nativeSetMouse(mouseButtons, dx, dy);
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP
                || action == MotionEvent.ACTION_CANCEL) {
            boolean tapClick = action == MotionEvent.ACTION_UP && mouseTapCandidate && mouseButtons == 0;
            mouseTracking = false;
            mouseTapCandidate = false;
            if (tapClick) {
                mouseButtons |= MOUSE_LEFT;
                syntheticMouseClickActive = true;
                nativeSetMouse(mouseButtons, 0, 0);
                if (gamepadView != null) gamepadView.invalidate();
                handler.postDelayed(mouseTapRelease, MOUSE_TAP_CLICK_MS);
            } else {
                nativeSetMouse(mouseButtons, 0, 0);
            }
            return true;
        }
        return true;
    }

    private float mouseTouchSensitivity() {
        return 1f;
    }

    private void setMouseButton(int button, boolean pressed) {
        if (pressed) {
            mouseButtons |= button;
        } else {
            mouseButtons &= ~button;
        }
        nativeSetMouse(mouseButtons, 0, 0);
    }

    private int hidUsageForKey(int keyCode) {
        if (keyCode >= KeyEvent.KEYCODE_A && keyCode <= KeyEvent.KEYCODE_Z) {
            return 0x04 + keyCode - KeyEvent.KEYCODE_A;
        }
        if (keyCode >= KeyEvent.KEYCODE_1 && keyCode <= KeyEvent.KEYCODE_9) {
            return 0x1E + keyCode - KeyEvent.KEYCODE_1;
        }
        if (keyCode == KeyEvent.KEYCODE_0) return 0x27;
        if (keyCode >= KeyEvent.KEYCODE_F1 && keyCode <= KeyEvent.KEYCODE_F12) {
            return 0x3A + keyCode - KeyEvent.KEYCODE_F1;
        }
        if (isYuxingDevice(currentDevice)) {
            switch (keyCode) {
                case KeyEvent.KEYCODE_MENU:
                    return YUXING_KEY_COMPUTER;
                case KeyEvent.KEYCODE_META_LEFT:
                    return 0xE3;
                case KeyEvent.KEYCODE_META_RIGHT:
                    return 0xE7;
                case KeyEvent.KEYCODE_SYSRQ:
                    return 0x46;
                case KeyEvent.KEYCODE_SCROLL_LOCK:
                    return 0x47;
                case KeyEvent.KEYCODE_BREAK:
                    return 0x48;
                default:
                    break;
            }
        }

        switch (keyCode) {
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                return 0x28;
            case KeyEvent.KEYCODE_ESCAPE:
                return 0x29;
            case KeyEvent.KEYCODE_DEL:
                return 0x2A;
            case KeyEvent.KEYCODE_TAB:
                return 0x2B;
            case KeyEvent.KEYCODE_SPACE:
                return 0x2C;
            case KeyEvent.KEYCODE_MINUS:
                return 0x2D;
            case KeyEvent.KEYCODE_EQUALS:
                return 0x2E;
            case KeyEvent.KEYCODE_LEFT_BRACKET:
                return 0x2F;
            case KeyEvent.KEYCODE_RIGHT_BRACKET:
                return 0x30;
            case KeyEvent.KEYCODE_BACKSLASH:
                return 0x31;
            case KeyEvent.KEYCODE_SEMICOLON:
                return 0x33;
            case KeyEvent.KEYCODE_APOSTROPHE:
                return 0x34;
            case KeyEvent.KEYCODE_GRAVE:
                return 0x35;
            case KeyEvent.KEYCODE_COMMA:
                return 0x36;
            case KeyEvent.KEYCODE_PERIOD:
                return 0x37;
            case KeyEvent.KEYCODE_SLASH:
                return 0x38;
            case KeyEvent.KEYCODE_CAPS_LOCK:
                return 0x39;
            case KeyEvent.KEYCODE_INSERT:
                return 0x49;
            case KeyEvent.KEYCODE_MOVE_HOME:
                return 0x4A;
            case KeyEvent.KEYCODE_PAGE_UP:
                return 0x4B;
            case KeyEvent.KEYCODE_FORWARD_DEL:
                return 0x4C;
            case KeyEvent.KEYCODE_MOVE_END:
                return 0x4D;
            case KeyEvent.KEYCODE_PAGE_DOWN:
                return 0x4E;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                return 0x4F;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                return 0x50;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                return 0x51;
            case KeyEvent.KEYCODE_DPAD_UP:
                return 0x52;
            case KeyEvent.KEYCODE_NUM_LOCK:
                return 0x53;
            case KeyEvent.KEYCODE_NUMPAD_DIVIDE:
                return 0x54;
            case KeyEvent.KEYCODE_NUMPAD_MULTIPLY:
                return 0x55;
            case KeyEvent.KEYCODE_NUMPAD_SUBTRACT:
                return 0x56;
            case KeyEvent.KEYCODE_NUMPAD_ADD:
                return 0x57;
            case KeyEvent.KEYCODE_NUMPAD_1:
                return 0x59;
            case KeyEvent.KEYCODE_NUMPAD_2:
                return 0x5A;
            case KeyEvent.KEYCODE_NUMPAD_3:
                return 0x5B;
            case KeyEvent.KEYCODE_NUMPAD_4:
                return 0x5C;
            case KeyEvent.KEYCODE_NUMPAD_5:
                return 0x5D;
            case KeyEvent.KEYCODE_NUMPAD_6:
                return 0x5E;
            case KeyEvent.KEYCODE_NUMPAD_7:
                return 0x5F;
            case KeyEvent.KEYCODE_NUMPAD_8:
                return 0x60;
            case KeyEvent.KEYCODE_NUMPAD_9:
                return 0x61;
            case KeyEvent.KEYCODE_NUMPAD_0:
                return 0x62;
            case KeyEvent.KEYCODE_NUMPAD_DOT:
                return 0x63;
            case KeyEvent.KEYCODE_CTRL_LEFT:
                return 0xE0;
            case KeyEvent.KEYCODE_SHIFT_LEFT:
                return 0xE1;
            case KeyEvent.KEYCODE_ALT_LEFT:
                return 0xE2;
            case KeyEvent.KEYCODE_CTRL_RIGHT:
                return 0xE4;
            case KeyEvent.KEYCODE_SHIFT_RIGHT:
                return 0xE5;
            case KeyEvent.KEYCODE_ALT_RIGHT:
                return 0xE6;
            default:
                return -1;
        }
    }

    private KeySpec[] keyboardSpecs() {
        if (isYuxingDevice(currentDevice)) return YUXING_KEYS;
        return currentDevice.machine == MACHINE_SB2K ? SB2K_KEYS : BBK_KEYS;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void hideSystemBars() {
        View decor = getWindow().getDecorView();
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = decor.getWindowInsetsController();
            if (controller != null) {
                controller.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                controller.setSystemBarsBehavior(
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            decor.setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        }
    }

    private static final class AudioOutput implements Runnable {
        private static final int AUDIO_CHUNK_SAMPLES = 960;
        private static final int SB2K_AUDIO_CHUNK_SAMPLES = 480;
        private final MainActivity activity;
        private final int sampleRate = nativeAudioSampleRate();
        private final boolean stableSb2kMode;
        private final short[] apuBuffer = new short[AUDIO_CHUNK_SAMPLES];
        private final short[] speechBuffer = new short[AUDIO_CHUNK_SAMPLES];
        private final short[] dacBuffer = new short[AUDIO_CHUNK_SAMPLES];
        private final short[] mixBuffer = new short[AUDIO_CHUNK_SAMPLES];
        private final AudioTrack audioTrack;
        private Thread thread;
        private volatile boolean active;

        AudioOutput(MainActivity activity, int machine) {
            this.activity = activity;
            stableSb2kMode = machine == MACHINE_SB2K;
            int min = AudioTrack.getMinBufferSize(sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT);
            int bufferBytes = Math.max(min, sampleRate / 5 * 2);
            audioTrack = buildTrack(bufferBytes);
        }

        void start() {
            active = true;
            thread = new Thread(this, "BBKAudio");
            thread.start();
            if (!stableSb2kMode) {
                audioTrack.play();
            }
        }

        void stop() {
            active = false;
            if (thread != null) {
                try {
                    thread.join(300);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                thread = null;
            }
            audioTrack.pause();
            audioTrack.flush();
            audioTrack.release();
        }

        @Override
        public void run() {
            if (stableSb2kMode) {
                Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
                runStableSb2k();
                return;
            }
            runLegacy();
        }

        private void runLegacy() {
            while (active) {
                int apu = nativeReadAudio(AUDIO_SOURCE_APU, apuBuffer, apuBuffer.length);
                int speech = nativeReadAudio(AUDIO_SOURCE_LPC, speechBuffer, speechBuffer.length);
                int samples = Math.max(apu, speech);
                if (samples > 0) {
                    mix(apu, speech, samples);
                    writeFully(audioTrack, mixBuffer, samples);
                    continue;
                }
                try {
                    Thread.sleep(3);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }

        private void runStableSb2k() {
            waitForSb2kAudioPreroll();
            if (!active) return;
            audioTrack.play();
            long nextStatsAt = SystemClock.uptimeMillis() + 1000;
            while (active) {
                int sampleCount = SB2K_AUDIO_CHUNK_SAMPLES;
                int apu = nativeReadAudio(AUDIO_SOURCE_APU, apuBuffer, sampleCount);
                int speech = nativeReadAudio(AUDIO_SOURCE_LPC, speechBuffer, sampleCount);
                int dac = nativeReadAudio(AUDIO_SOURCE_DAC, dacBuffer, sampleCount);
                mixSb2k(apu, speech, dac, sampleCount);
                writeFully(audioTrack, mixBuffer, sampleCount);

                long now = SystemClock.uptimeMillis();
                if (activity.isDebugBuild() && now >= nextStatsAt) {
                    String stats = nativeDebugStats();
                    if (android.os.Build.VERSION.SDK_INT >= 24) {
                        stats += " trackUnderrun=" + audioTrack.getUnderrunCount();
                    }
                    Log.d(TAG_AUDIO, stats);
                    activity.appendDebugLog("audio " + stats);
                    nextStatsAt = now + 1000;
                }
            }
        }

        private void waitForSb2kAudioPreroll() {
            long loadedAt = 0;
            while (active) {
                long now = SystemClock.uptimeMillis();
                if (nativeIsLoaded()) {
                    if (loadedAt == 0) {
                        loadedAt = now;
                    } else if (now - loadedAt >= SB2K_AUDIO_PREROLL_MS) {
                        return;
                    }
                } else {
                    loadedAt = 0;
                }
                try {
                    Thread.sleep(SB2K_AUDIO_PREROLL_POLL_MS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }

        private void mix(int apuSamples, int speechSamples, int sampleCount) {
            for (int i = 0; i < sampleCount; i++) {
                int sample = 0;
                if (i < apuSamples) sample += apuBuffer[i];
                if (i < speechSamples) sample += speechBuffer[i];
                if (sample > Short.MAX_VALUE) sample = Short.MAX_VALUE;
                if (sample < Short.MIN_VALUE) sample = Short.MIN_VALUE;
                mixBuffer[i] = (short) sample;
            }
        }

        private void mixSb2k(int apuSamples, int speechSamples, int dacSamples, int sampleCount) {
            for (int i = 0; i < sampleCount; i++) {
                int sample = 0;
                if (i < apuSamples) sample += apuBuffer[i];
                if (i < speechSamples) sample += speechBuffer[i];
                if (i < dacSamples) sample += dacBuffer[i];
                if (sample > Short.MAX_VALUE) sample = Short.MAX_VALUE;
                if (sample < Short.MIN_VALUE) sample = Short.MIN_VALUE;
                mixBuffer[i] = (short) sample;
            }
        }

        private void writeFully(AudioTrack track, short[] buffer, int sampleCount) {
            int offset = 0;
            while (active && offset < sampleCount) {
                int wrote = track.write(buffer, offset, sampleCount - offset,
                        AudioTrack.WRITE_BLOCKING);
                if (wrote <= 0) return;
                offset += wrote;
            }
        }

        private AudioTrack buildTrack(int bufferBytes) {
            return new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setSampleRate(sampleRate)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build())
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setBufferSizeInBytes(bufferBytes)
                    .build();
        }
    }

    private static final class NsfAudioOutput implements Runnable {
        private static final int AUDIO_CHUNK_SAMPLES = 240;
        private final int sampleRate = nativeNsfSampleRate();
        private final short[] buffer = new short[AUDIO_CHUNK_SAMPLES];
        private final AudioTrack audioTrack;
        private Thread thread;
        private volatile boolean active;

        NsfAudioOutput() {
            int min = AudioTrack.getMinBufferSize(sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT);
            int bufferBytes = Math.max(min, AUDIO_CHUNK_SAMPLES * 6 * 2);
            audioTrack = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setSampleRate(sampleRate)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build())
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setBufferSizeInBytes(bufferBytes)
                    .build();
        }

        void start() {
            active = true;
            thread = new Thread(this, "BBKNsfAudio");
            thread.start();
            audioTrack.play();
        }

        void stop() {
            active = false;
            if (thread != null) {
                try {
                    thread.join(300);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                thread = null;
            }
            audioTrack.pause();
            audioTrack.flush();
            audioTrack.release();
            nativeNsfStop();
        }

        @Override
        public void run() {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
            while (active) {
                int samples = nativeNsfReadAudio(buffer, buffer.length);
                if (samples > 0) {
                    writeFully(samples);
                    continue;
                }
                try {
                    Thread.sleep(1);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }

        private void writeFully(int sampleCount) {
            int offset = 0;
            while (active && offset < sampleCount) {
                int wrote = audioTrack.write(buffer, offset, sampleCount - offset,
                        AudioTrack.WRITE_BLOCKING);
                if (wrote <= 0) return;
                offset += wrote;
            }
        }
    }

    private final class ApuWaveformView extends View {
        private final short[] waveform = new short[APU_WAVEFORM_READ_FRAMES * APU_WAVEFORM_CHANNELS];
        private final int[] apuTelemetry = new int[APU_WAVEFORM_CHANNELS];
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final int[] colors = {0xFF4AE283, 0xFF35C7FF, 0xFFFFD166, 0xFFFF5C8A};
        private final String[] labels = {"P1", "P2", "TRI", "NOI"};
        private final float[] scales = {7600f, 7600f, 5000f, 1900f};
        private boolean active;
        private String sourceKind = APU_KIND_BBK_IMG;
        private int frames;
        private int mutedChannels;

        ApuWaveformView(Activity activity) {
            super(activity);
            paint.setTypeface(Typeface.MONOSPACE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            setWillNotDraw(false);
            setLayerType(View.LAYER_TYPE_HARDWARE, null);
            setClickable(true);
        }

        void setActive(boolean active) {
            setActive(active, sourceKind);
        }

        void setActive(boolean active, String sourceKind) {
            this.active = active;
            this.sourceKind = sourceKind == null ? APU_KIND_BBK_IMG : sourceKind;
            if (active) {
                postInvalidateOnAnimation();
            } else {
                frames = 0;
                invalidate();
            }
        }

        void setMutedChannels(int mutedChannels) {
            this.mutedChannels = mutedChannels & 0x0F;
            invalidate();
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (event.getAction() == MotionEvent.ACTION_UP) {
                int height = getHeight();
                if (height > 0) {
                    int channel = Math.max(0, Math.min(APU_WAVEFORM_CHANNELS - 1,
                            (int) (event.getY() * APU_WAVEFORM_CHANNELS / height)));
                    performClick();
                    toggleApuChannelMute(channel);
                    return true;
                }
            }
            return true;
        }

        @Override
        public boolean performClick() {
            super.performClick();
            return true;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int width = getWidth();
            int height = getHeight();
            if (width <= 0 || height <= 0) return;

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x99102018);
            canvas.drawRect(0, 0, width, height, paint);

            float sideColumn = Math.max(dp(44), Math.min(dp(58), width * 0.18f));
            float plotLeft = sideColumn;
            float plotRight = width - sideColumn;
            if (plotRight <= plotLeft + dp(48)) {
                sideColumn = Math.max(dp(34), width * 0.15f);
                plotLeft = sideColumn;
                plotRight = width - sideColumn;
            }
            float plotWidth = Math.max(1f, plotRight - plotLeft);

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1f);
            paint.setColor(0x3322D46B);
            for (int i = 1; i < 8; i++) {
                float x = plotLeft + plotWidth * i / 8f;
                canvas.drawLine(x, 0, x, height, paint);
            }

            if (active) {
                int read = APU_KIND_NSF.equals(sourceKind)
                        ? nativeNsfReadWaveform(waveform, APU_WAVEFORM_READ_FRAMES)
                        : nativeBbkImgMusicReadWaveform(waveform, APU_WAVEFORM_READ_FRAMES);
                if (read > 0) frames = read;
                Arrays.fill(apuTelemetry, -1);
                if (APU_KIND_NSF.equals(sourceKind)) {
                    nativeNsfReadApuTelemetry(apuTelemetry);
                } else {
                    nativeBbkImgMusicReadApuTelemetry(apuTelemetry);
                }
            }

            float lane = height / (float) APU_WAVEFORM_CHANNELS;
            int maxFrames = Math.min(frames, APU_WAVEFORM_READ_FRAMES);
            for (int channel = 0; channel < APU_WAVEFORM_CHANNELS; channel++) {
                boolean muted = (mutedChannels & (1 << channel)) != 0;
                float top = lane * channel;
                float center = top + lane * 0.5f;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1f);
                paint.setColor(0x2AE8FFF1);
                canvas.drawLine(plotLeft, center, plotRight, center, paint);

                paint.setStyle(Paint.Style.FILL);
                paint.setTextSize(dp(9));
                paint.setColor(muted ? 0x889AA39E : colors[channel]);
                paint.setTextAlign(Paint.Align.LEFT);
                canvas.drawText(labels[channel], dp(4), top + dp(12), paint);
                if (muted) {
                    paint.setColor(0x99E8FFF1);
                    paint.setTextSize(dp(9));
                    paint.setTextAlign(Paint.Align.RIGHT);
                    canvas.drawText("MUTE", width - dp(4), top + dp(12), paint);
                } else if (active) {
                    String info = apuTelemetryLabel(channel, apuTelemetry[channel]);
                    paint.setTextAlign(Paint.Align.RIGHT);
                    canvas.drawText(info, width - dp(4), top + dp(12), paint);
                }
                paint.setTextAlign(Paint.Align.LEFT);

                int displayFrames = channel == APU_CHANNEL_NOI
                        ? APU_WAVEFORM_NOISE_DISPLAY_FRAMES
                        : APU_WAVEFORM_DISPLAY_FRAMES;
                int drawFrames = Math.min(displayFrames, maxFrames);
                int delay = Math.min(APU_WAVEFORM_AUDIO_DELAY_FRAMES,
                        Math.max(0, maxFrames - drawFrames));
                int sourceStart = Math.max(0, maxFrames - delay - drawFrames);
                if (drawFrames < 2) continue;
                path.rewind();
                for (int i = 0; i < drawFrames; i++) {
                    float x = drawFrames <= 1
                            ? plotLeft
                            : plotLeft + plotWidth * i / (float) (drawFrames - 1);
                    int sample = waveform[(sourceStart + i) * APU_WAVEFORM_CHANNELS + channel];
                    if (channel == 3) {
                        sample = Math.abs(sample);
                    }
                    float normalized = Math.max(-1f, Math.min(1f, sample / scales[channel]));
                    float y = center - normalized * lane * 0.46f;
                    if (i == 0) {
                        path.moveTo(x, y);
                    } else {
                        path.lineTo(x, y);
                    }
                }
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(2));
                paint.setColor(muted ? 0x668EA7A0 : colors[channel]);
                canvas.drawPath(path, paint);
            }

            if (active) {
                postInvalidateOnAnimation();
            }
        }
    }

    private String apuTelemetryLabel(int channel, int value) {
        switch (channel) {
            case APU_CHANNEL_P1:
            case APU_CHANNEL_P2:
                return noteNameForTimer(value, 16.0, 8);
            case APU_CHANNEL_TRI:
                return noteNameForTimer(value, 32.0, 2);
            case APU_CHANNEL_NOI:
                return noiseTelemetryLabel(value);
            default:
                return "--";
        }
    }

    private String noteNameForTimer(int timer, double divider, int minTimer) {
        if (timer < minTimer) return "--";
        double frequency = 1789772.7272727273 / (divider * (timer + 1));
        if (frequency < 20.0 || frequency > 8000.0) return "--";
        int midi = (int) Math.round(69.0 + 12.0 * Math.log(frequency / 440.0) / Math.log(2.0));
        if (midi < 0 || midi > 127) return "--";
        String[] names = {"C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"};
        return names[midi % 12] + (midi / 12 - 1);
    }

    private String noiseTelemetryLabel(int value) {
        if (value < 0) return "--";
        String mode = (value & 0x100) != 0 ? "S" : "L";
        return mode + String.format(Locale.US, "%02d", value & 0x0F);
    }

    private final class ApuProgressView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private boolean active;
        private long elapsedMs;

        ApuProgressView(Activity activity) {
            super(activity);
            setWillNotDraw(false);
        }

        void setProgress(boolean active, long elapsedMs) {
            this.active = active;
            this.elapsedMs = Math.max(0, elapsedMs);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int width = getWidth();
            int height = getHeight();
            if (width <= 0 || height <= 0) return;

            float radius = Math.max(1f, height * 0.5f);
            rect.set(0, 0, width, height);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x5522D46B);
            canvas.drawRoundRect(rect, radius, radius, paint);

            if (!active) return;
            float progress = (elapsedMs % APU_PROGRESS_LOOP_MS) / (float) APU_PROGRESS_LOOP_MS;
            float fill = Math.max(dp(10), width * progress);
            rect.set(0, 0, Math.min(width, fill), height);
            paint.setColor(0xFF4AE283);
            canvas.drawRoundRect(rect, radius, radius, paint);

            float pulse = 0.45f + 0.55f * ((elapsedMs % 1000L) / 1000f);
            float glowWidth = Math.min(width, fill + dp(18) * pulse);
            rect.set(Math.max(0, fill - dp(18)), 0, glowWidth, height);
            paint.setColor(0xAA35C7FF);
            canvas.drawRoundRect(rect, radius, radius, paint);
        }
    }

    private static final class BbkImgMusicAudioOutput implements Runnable {
        private static final int AUDIO_CHUNK_SAMPLES = 240;
        private final int sampleRate = nativeBbkImgMusicSampleRate();
        private final short[] buffer = new short[AUDIO_CHUNK_SAMPLES];
        private final AudioTrack audioTrack;
        private Thread thread;
        private volatile boolean active;

        BbkImgMusicAudioOutput() {
            int min = AudioTrack.getMinBufferSize(sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT);
            int bufferBytes = Math.max(min, AUDIO_CHUNK_SAMPLES * 6 * 2);
            audioTrack = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setSampleRate(sampleRate)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build())
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setBufferSizeInBytes(bufferBytes)
                    .build();
        }

        void start() {
            active = true;
            thread = new Thread(this, "BBKImgMusicAudio");
            thread.start();
            audioTrack.play();
        }

        void stop() {
            active = false;
            if (thread != null) {
                try {
                    thread.join(300);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                thread = null;
            }
            audioTrack.pause();
            audioTrack.flush();
            audioTrack.release();
            nativeBbkImgMusicStop();
        }

        @Override
        public void run() {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
            while (active) {
                int samples = nativeBbkImgMusicReadAudio(buffer, buffer.length);
                if (samples > 0) {
                    writeFully(samples);
                    continue;
                }
                try {
                    Thread.sleep(1);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }

        private void writeFully(int sampleCount) {
            int offset = 0;
            while (active && offset < sampleCount) {
                int wrote = audioTrack.write(buffer, offset, sampleCount - offset,
                        AudioTrack.WRITE_BLOCKING);
                if (wrote <= 0) return;
                offset += wrote;
            }
        }
    }

    private static final class ScreenRecorder {
        private static final int FRAME_RATE = 50;
        private static final int BIT_RATE = 2_000_000;
        private final MainActivity activity;
        private final File outputFile;
        private final int sourceWidth = nativeFrameWidth();
        private final int sourceHeight = nativeFrameHeight();
        private final int outputWidth = sourceWidth * 2;
        private final int outputHeight = sourceHeight * 2;
        private final int[] pixels = new int[sourceWidth * sourceHeight];
        private final Bitmap bitmap = Bitmap.createBitmap(sourceWidth, sourceHeight, Bitmap.Config.ARGB_8888);
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final RectF dest = new RectF();
        private MediaRecorder mediaRecorder;
        private Surface surface;
        private Thread thread;
        private volatile boolean recording;

        ScreenRecorder(MainActivity activity, File outputFile) {
            this.activity = activity;
            this.outputFile = outputFile;
            paint.setFilterBitmap(false);
        }

        void start() throws Exception {
            MediaRecorder recorder;
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                recorder = new MediaRecorder(activity.getApplicationContext());
            } else {
                recorder = new MediaRecorder();
            }
            try {
                recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE);
                recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
                recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264);
                recorder.setVideoSize(outputWidth, outputHeight);
                recorder.setVideoFrameRate(FRAME_RATE);
                recorder.setVideoEncodingBitRate(BIT_RATE);
                recorder.setOutputFile(outputFile.getAbsolutePath());
                recorder.prepare();
                surface = recorder.getSurface();
                mediaRecorder = recorder;
                recording = true;
                recorder.start();
                thread = new Thread(this::renderLoop, "BBKScreenRecorder");
                thread.start();
            } catch (Exception e) {
                recorder.release();
                bitmap.recycle();
                throw e;
            }
        }

        boolean isRecording() {
            return recording;
        }

        File stop() {
            recording = false;
            if (thread != null) {
                try {
                    thread.join(500);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                thread = null;
            }
            boolean stopped = false;
            if (mediaRecorder != null) {
                try {
                    mediaRecorder.stop();
                    stopped = true;
                } catch (RuntimeException e) {
                    Log.w("BBKScreenRecorder", "stop failed", e);
                }
                mediaRecorder.release();
                mediaRecorder = null;
            }
            surface = null;
            bitmap.recycle();
            return stopped ? outputFile : null;
        }

        private void renderLoop() {
            long nextFrame = System.nanoTime();
            while (recording) {
                drawFrame();
                nextFrame += 1_000_000_000L / FRAME_RATE;
                long sleepNs = nextFrame - System.nanoTime();
                if (sleepNs > 0) {
                    sleepForNanos(sleepNs);
                } else {
                    nextFrame = System.nanoTime();
                }
            }
        }

        private void drawFrame() {
            if (nativeReadFrame(pixels)) {
                bitmap.setPixels(pixels, 0, sourceWidth, 0, 0, sourceWidth, sourceHeight);
            }
            Surface target = surface;
            if (target == null || !target.isValid()) return;
            Canvas canvas = null;
            try {
                canvas = target.lockCanvas(null);
                canvas.drawColor(Color.BLACK);
                dest.set(0, 0, outputWidth, outputHeight);
                canvas.drawBitmap(bitmap, null, dest, paint);
            } catch (Exception e) {
                Log.w("BBKScreenRecorder", "draw failed", e);
            } finally {
                if (canvas != null) {
                    try {
                        target.unlockCanvasAndPost(canvas);
                    } catch (Exception e) {
                        Log.w("BBKScreenRecorder", "post failed", e);
                    }
                }
            }
        }
    }

    private final class HomeRootLayout extends FrameLayout {
        private long debugTapWindowStartMs;
        private int debugTapCount;
        private boolean debugTapCandidate;

        HomeRootLayout(MainActivity activity) {
            super(activity);
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent event) {
            if (isDebugBuild()) {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    debugTapCandidate = !touchesInteractiveView(this, event.getX(), event.getY());
                    if (debugTapCandidate) {
                        return true;
                    }
                } else if (debugTapCandidate) {
                    consumeHiddenDebugTapEvent(event);
                    return true;
                }
            }
            return super.dispatchTouchEvent(event);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (!isDebugBuild() || !debugTapCandidate) {
                return super.onTouchEvent(event);
            }
            consumeHiddenDebugTapEvent(event);
            return true;
        }

        private void consumeHiddenDebugTapEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_UP) {
                if (!touchesInteractiveView(this, event.getX(), event.getY())) {
                    recordHiddenDebugTap();
                }
                debugTapCandidate = false;
            } else if (action == MotionEvent.ACTION_CANCEL) {
                debugTapCandidate = false;
            }
        }

        private void recordHiddenDebugTap() {
            long now = SystemClock.uptimeMillis();
            if (debugTapWindowStartMs == 0L
                    || now - debugTapWindowStartMs > HOME_DEBUG_TAP_WINDOW_MS) {
                debugTapWindowStartMs = now;
                debugTapCount = 1;
            } else {
                debugTapCount++;
            }
            if (debugTapCount >= HOME_DEBUG_TAP_TARGET) {
                debugTapWindowStartMs = 0L;
                debugTapCount = 0;
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                appendDebugLog("open debug log panel by hidden home tap");
                showDebugLogPanel();
            }
        }

        private boolean touchesInteractiveView(View view, float x, float y) {
            if (view.getVisibility() != View.VISIBLE
                    || x < 0f || y < 0f || x > view.getWidth() || y > view.getHeight()) {
                return false;
            }
            if (view != this && (view.isClickable() || view.isLongClickable()
                    || view.hasOnClickListeners())) {
                return true;
            }
            if (!(view instanceof ViewGroup)) {
                return false;
            }
            ViewGroup group = (ViewGroup) view;
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                View child = group.getChildAt(i);
                float childX = x - child.getLeft() - child.getTranslationX();
                float childY = y - child.getTop() - child.getTranslationY();
                if (touchesInteractiveView(child, childX, childY)) {
                    return true;
                }
            }
            return false;
        }
    }

    private static final class HomeMatrixRainView extends View {
        private static final char[] MATRIX_CHARS =
                "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ#$%*+-/<>[]{}".toCharArray();
        private static final long FRAME_DELAY_MS = 42L;

        private final Paint trailPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint headPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Random random = new Random(0x6502BBAL);
        private final Runnable frameTick = new Runnable() {
            @Override
            public void run() {
                if (!running) return;
                advanceRain();
                postInvalidateOnAnimation();
                postDelayed(this, FRAME_DELAY_MS);
            }
        };
        private float[] columnX = new float[0];
        private float[] headY = new float[0];
        private float[] speed = new float[0];
        private int[] trailLength = new int[0];
        private int[] phase = new int[0];
        private float charSize;
        private long lastFrameMs;
        private boolean running;

        HomeMatrixRainView(Activity activity) {
            super(activity);
            setWillNotDraw(false);
            float density = activity.getResources().getDisplayMetrics().density;
            charSize = 16f * density;
            trailPaint.setTypeface(Typeface.MONOSPACE);
            headPaint.setTypeface(Typeface.MONOSPACE);
            glowPaint.setTypeface(Typeface.MONOSPACE);
            headPaint.setFakeBoldText(true);
            glowPaint.setFakeBoldText(true);
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            startRain();
        }

        @Override
        protected void onDetachedFromWindow() {
            stopRain();
            super.onDetachedFromWindow();
        }

        @Override
        protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            if (visibility == View.VISIBLE) {
                startRain();
            } else {
                stopRain();
            }
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            configureColumns(w, h);
        }

        private void startRain() {
            if (running) return;
            running = true;
            lastFrameMs = SystemClock.uptimeMillis();
            removeCallbacks(frameTick);
            post(frameTick);
        }

        private void stopRain() {
            running = false;
            removeCallbacks(frameTick);
        }

        private void configureColumns(int width, int height) {
            if (width <= 0 || height <= 0) {
                columnX = new float[0];
                headY = new float[0];
                speed = new float[0];
                trailLength = new int[0];
                phase = new int[0];
                return;
            }
            float density = getResources().getDisplayMetrics().density;
            charSize = Math.max(13f * density, Math.min(20f * density, width / 27f));
            float columnWidth = charSize * 1.46f;
            int count = Math.max(14, (int) Math.ceil(width / columnWidth) + 2);
            columnX = new float[count];
            headY = new float[count];
            speed = new float[count];
            trailLength = new int[count];
            phase = new int[count];
            for (int i = 0; i < count; i++) {
                resetColumn(i, width, height, columnWidth, true);
            }
            trailPaint.setTextSize(charSize);
            headPaint.setTextSize(charSize);
            glowPaint.setTextSize(charSize * 1.08f);
        }

        private void resetColumn(int index, int width, int height, float columnWidth, boolean scatter) {
            columnX[index] = index * columnWidth + random.nextFloat() * charSize * 0.42f;
            if (columnX[index] > width + charSize) {
                columnX[index] = random.nextFloat() * width;
            }
            headY[index] = scatter
                    ? random.nextFloat() * (height + charSize * 18f) - charSize * 18f
                    : -random.nextFloat() * height * 0.35f - charSize;
            speed[index] = charSize * (0.42f + random.nextFloat() * 0.78f);
            trailLength[index] = 7 + random.nextInt(17);
            phase[index] = random.nextInt(MATRIX_CHARS.length);
        }

        private void advanceRain() {
            long now = SystemClock.uptimeMillis();
            float frameScale = Math.max(0.5f, Math.min(2.4f, (now - lastFrameMs) / (float) FRAME_DELAY_MS));
            lastFrameMs = now;
            int height = getHeight();
            int width = getWidth();
            float columnWidth = charSize * 1.46f;
            for (int i = 0; i < headY.length; i++) {
                headY[i] += speed[i] * frameScale;
                phase[i] = (phase[i] + 1) % MATRIX_CHARS.length;
                if (headY[i] - trailLength[i] * charSize > height + charSize) {
                    resetColumn(i, width, height, columnWidth, false);
                }
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.drawColor(0xFF05080A);
            for (int i = 0; i < headY.length; i++) {
                drawColumn(canvas, i);
            }
        }

        private void drawColumn(Canvas canvas, int column) {
            float x = columnX[column];
            float y = headY[column];
            int length = trailLength[column];
            for (int row = length - 1; row >= 0; row--) {
                float charY = y - row * charSize;
                if (charY < -charSize || charY > getHeight() + charSize) {
                    continue;
                }
                int charIndex = (phase[column] + row * 11 + column * 5) % MATRIX_CHARS.length;
                if (row == 0) {
                    glowPaint.setColor(0x5537FF9E);
                    canvas.drawText(MATRIX_CHARS, charIndex, 1, x - charSize * 0.03f, charY, glowPaint);
                    headPaint.setColor(0xDDE8FFF1);
                    canvas.drawText(MATRIX_CHARS, charIndex, 1, x, charY, headPaint);
                } else {
                    int alpha = Math.max(22, 148 - row * 132 / Math.max(1, length));
                    trailPaint.setColor((alpha << 24) | 0x0031F084);
                    canvas.drawText(MATRIX_CHARS, charIndex, 1, x, charY, trailPaint);
                }
            }
        }
    }

    private static final class EmulatorView extends View {
        private final int width = nativeFrameWidth();
        private final int height = nativeFrameHeight();
        private final int[] pixels = new int[width * height];
        private final Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Paint previewFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint previewStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF dest = new RectF();
        private final Rect previewSrc = new Rect();
        private final RectF previewDest = new RectF();
        private Bitmap printerPreviewBitmap;
        private float printerPreviewFocusY;
        private boolean printerPreviewActive;
        private long lastFrameSerial = -1;

        EmulatorView(Activity activity) {
            super(activity);
            paint.setFilterBitmap(false);
            previewStroke.setStyle(Paint.Style.STROKE);
            previewStroke.setStrokeWidth(dpF(1));
            previewStroke.setColor(0x8898A8B9);
        }

        void refreshFromNative() {
            refreshFromNative(false);
        }

        void refreshFromNative(boolean onlyIfNew) {
            long frameSerial = 0;
            if (onlyIfNew) {
                frameSerial = nativeFrameSerial();
                if (frameSerial == lastFrameSerial) {
                    return;
                }
            }
            if (nativeReadFrame(pixels)) {
                if (onlyIfNew) {
                    lastFrameSerial = frameSerial;
                }
                bitmap.setPixels(pixels, 0, width, 0, 0, width, height);
                invalidate();
            }
        }

        void setPrinterPreview(Bitmap bitmap, float focusY, boolean active) {
            printerPreviewBitmap = bitmap;
            printerPreviewFocusY = focusY;
            printerPreviewActive = active && bitmap != null && !bitmap.isRecycled();
            invalidate();
        }

        void clearPrinterPreview() {
            printerPreviewBitmap = null;
            printerPreviewActive = false;
            printerPreviewFocusY = 0f;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.drawColor(Color.BLACK);

            float scale = Math.min((float) getWidth() / width, (float) getHeight() / height);
            float drawWidth = width * scale;
            float drawHeight = height * scale;
            float left = (getWidth() - drawWidth) * 0.5f;
            float top = (getHeight() - drawHeight) * 0.5f;
            dest.set(left, top, left + drawWidth, top + drawHeight);
            canvas.drawBitmap(bitmap, null, dest, paint);
            drawPrinterPreview(canvas);
        }

        private void drawPrinterPreview(Canvas canvas) {
            Bitmap paper = printerPreviewBitmap;
            if (!printerPreviewActive || paper == null || paper.isRecycled()) return;

            float gapTop = dest.bottom;
            float gapBottom = getHeight();
            float gapHeight = gapBottom - gapTop;
            if (gapHeight < dpF(24)) return;

            float sideMargin = Math.max(dpF(10), getWidth() * 0.08f);
            float windowLeft = Math.max(sideMargin, dest.left + sideMargin * 0.35f);
            float windowRight = Math.min(getWidth() - sideMargin, dest.right - sideMargin * 0.35f);
            if (windowRight - windowLeft < dpF(120)) return;

            float padY = Math.min(dpF(6), gapHeight * 0.18f);
            float windowTop = gapTop + padY;
            float windowBottom = gapBottom - padY;
            if (windowBottom - windowTop < dpF(18)) return;

            previewDest.set(windowLeft, windowTop, windowRight, windowBottom);
            previewFill.setStyle(Paint.Style.FILL);
            previewFill.setColor(0xEE05080A);
            canvas.drawRect(windowLeft, windowTop - dpF(2), windowRight, windowBottom + dpF(2), previewFill);

            float scale = previewDest.width() / paper.getWidth();
            int srcHeight = Math.max(1, Math.min(paper.getHeight(),
                    Math.round(previewDest.height() / Math.max(0.01f, scale))));
            int focus = Math.round(printerPreviewFocusY);
            int srcTop = focus - Math.round(srcHeight * 0.72f);
            if (srcTop < 0) srcTop = 0;
            if (srcTop + srcHeight > paper.getHeight()) srcTop = paper.getHeight() - srcHeight;
            previewSrc.set(0, srcTop, paper.getWidth(), srcTop + srcHeight);

            canvas.save();
            canvas.clipRect(previewDest);
            canvas.drawBitmap(paper, previewSrc, previewDest, paint);
            canvas.restore();

            previewFill.setStyle(Paint.Style.FILL);
            previewFill.setColor(0x66000000);
            canvas.drawRect(windowLeft, windowTop, windowRight, windowTop + dpF(2), previewFill);
            canvas.drawRect(windowLeft, windowBottom - dpF(2), windowRight, windowBottom, previewFill);
            canvas.drawRect(windowLeft, windowTop, windowRight, windowBottom, previewStroke);
        }

        private float dpF(float value) {
            return value * getResources().getDisplayMetrics().density;
        }
    }

    private static final class RetroComputerView extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint screen = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();

        RetroComputerView(Activity activity) {
            super(activity);
            setWillNotDraw(false);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            stroke.setStrokeWidth(dpF(1.7f));
            stroke.setColor(0xFF8FA1AB);
            fill.setStyle(Paint.Style.FILL);
            screen.setStyle(Paint.Style.STROKE);
            screen.setStrokeWidth(dpF(1.2f));
            screen.setColor(0xFF4AE283);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            float cx = w * 0.5f;
            float top = h * 0.08f;

            fill.setColor(0x55262D35);
            rect.set(w * 0.20f, top, w * 0.80f, h * 0.62f);
            canvas.drawRoundRect(rect, dpF(7), dpF(7), fill);
            canvas.drawRoundRect(rect, dpF(7), dpF(7), stroke);

            rect.set(w * 0.265f, h * 0.18f, w * 0.735f, h * 0.49f);
            fill.setColor(0xFF101B16);
            canvas.drawRoundRect(rect, dpF(3), dpF(3), fill);
            canvas.drawRoundRect(rect, dpF(3), dpF(3), screen);

            float sx = rect.left + rect.width() * 0.16f;
            float sy = rect.top + rect.height() * 0.32f;
            screen.setStrokeWidth(dpF(1.1f));
            canvas.drawLine(sx, sy, sx + rect.width() * 0.18f, sy, screen);
            canvas.drawLine(sx, sy + dpF(9), sx + rect.width() * 0.46f, sy + dpF(9), screen);
            canvas.drawLine(sx, sy + dpF(18), sx + rect.width() * 0.34f, sy + dpF(18), screen);
            canvas.drawCircle(rect.right - rect.width() * 0.16f, rect.bottom - dpF(12),
                    dpF(2.2f), screen);

            stroke.setStrokeWidth(dpF(1.7f));
            canvas.drawLine(cx - w * 0.07f, h * 0.62f, cx - w * 0.10f, h * 0.70f, stroke);
            canvas.drawLine(cx + w * 0.07f, h * 0.62f, cx + w * 0.10f, h * 0.70f, stroke);
            canvas.drawLine(cx - w * 0.16f, h * 0.70f, cx + w * 0.16f, h * 0.70f, stroke);

            path.reset();
            path.moveTo(w * 0.16f, h * 0.75f);
            path.lineTo(w * 0.84f, h * 0.75f);
            path.lineTo(w * 0.78f, h * 0.94f);
            path.lineTo(w * 0.22f, h * 0.94f);
            path.close();
            fill.setColor(0x44343D45);
            canvas.drawPath(path, fill);
            canvas.drawPath(path, stroke);

            stroke.setStrokeWidth(dpF(1.0f));
            for (int row = 0; row < 3; row++) {
                float y = h * (0.80f + row * 0.045f);
                float x0 = w * (0.25f + row * 0.018f);
                float x1 = w * (0.75f - row * 0.018f);
                canvas.drawLine(x0, y, x1, y, stroke);
                int keys = row == 2 ? 8 : 10;
                for (int i = 1; i < keys; i++) {
                    float x = x0 + (x1 - x0) * i / keys;
                    canvas.drawLine(x, y - dpF(5), x, y + dpF(5), stroke);
                }
            }

            stroke.setStrokeWidth(dpF(1.3f));
            canvas.drawLine(w * 0.13f, h * 0.31f, w * 0.20f, h * 0.31f, stroke);
            canvas.drawLine(w * 0.80f, h * 0.31f, w * 0.87f, h * 0.31f, stroke);
            canvas.drawCircle(w * 0.11f, h * 0.31f, dpF(2), stroke);
            canvas.drawCircle(w * 0.89f, h * 0.31f, dpF(2), stroke);
        }

        private float dpF(float value) {
            return value * getResources().getDisplayMetrics().density;
        }
    }

    private static final class InputModeButton extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int mode = MODE_KEYBOARD;

        InputModeButton(Activity activity) {
            super(activity);
            setClickable(true);
            setFocusable(true);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(dpF(1.4f));
            stroke.setColor(0xFF94A2B4);
        }

        void setMode(int mode) {
            this.mode = mode;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            RectF bg = new RectF(w * 0.08f, h * 0.08f, w * 0.92f, h * 0.92f);
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(isPressed() ? 0xFFDBE5F0 : 0xFF1E2935);
            canvas.drawRoundRect(bg, dpF(6), dpF(6), fill);
            canvas.drawRoundRect(bg, dpF(6), dpF(6), stroke);

            fill.setColor(isPressed() ? 0xFF263544 : 0xFFDCE6F1);
            stroke.setColor(isPressed() ? 0xFF263544 : 0xFFDCE6F1);
            if (mode == MODE_KEYBOARD) {
                drawKeyboard(canvas, w, h);
            } else if (mode == MODE_MOUSE) {
                drawMouse(canvas, w, h);
            } else {
                drawGamepad(canvas, w, h);
            }
            stroke.setColor(0xFF94A2B4);
        }

        private void drawKeyboard(Canvas canvas, float w, float h) {
            RectF body = new RectF(w * 0.24f, h * 0.30f, w * 0.76f, h * 0.70f);
            canvas.drawRoundRect(body, dpF(2), dpF(2), stroke);
            float keyW = w * 0.08f;
            float keyH = h * 0.07f;
            for (int row = 0; row < 3; row++) {
                for (int col = 0; col < 4; col++) {
                    float x = w * 0.30f + col * w * 0.105f;
                    float y = h * 0.38f + row * h * 0.10f;
                    canvas.drawRoundRect(new RectF(x, y, x + keyW, y + keyH),
                            dpF(1), dpF(1), fill);
                }
            }
        }

        private void drawMouse(Canvas canvas, float w, float h) {
            RectF body = new RectF(w * 0.34f, h * 0.20f, w * 0.66f, h * 0.78f);
            canvas.drawRoundRect(body, w * 0.16f, w * 0.16f, stroke);
            canvas.drawLine(w * 0.50f, h * 0.20f, w * 0.50f, h * 0.42f, stroke);
            canvas.drawLine(w * 0.34f, h * 0.42f, w * 0.66f, h * 0.42f, stroke);
            canvas.drawCircle(w * 0.50f, h * 0.35f, dpF(1.9f), fill);
        }

        private void drawGamepad(Canvas canvas, float w, float h) {
            RectF body = new RectF(w * 0.20f, h * 0.34f, w * 0.80f, h * 0.68f);
            canvas.drawRoundRect(body, h * 0.17f, h * 0.17f, stroke);
            canvas.drawRect(w * 0.31f, h * 0.45f, w * 0.45f, h * 0.50f, fill);
            canvas.drawRect(w * 0.355f, h * 0.40f, w * 0.405f, h * 0.55f, fill);
            canvas.drawCircle(w * 0.62f, h * 0.47f, dpF(2.6f), fill);
            canvas.drawCircle(w * 0.70f, h * 0.54f, dpF(2.6f), fill);
        }

        private float dpF(float value) {
            return value * getResources().getDisplayMetrics().density;
        }
    }

    private static final class DiskLibraryButton extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);

        DiskLibraryButton(Activity activity) {
            super(activity);
            setClickable(true);
            setFocusable(true);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(dpF(1.4f));
            stroke.setColor(0xFF94A2B4);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(dpF(1.3f));
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setColor(0xFFDCE6F1);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            RectF body = new RectF(w * 0.08f, h * 0.16f, w * 0.92f, h * 0.84f);
            fill.setColor(isPressed() ? 0xFFDBE5F0 : 0xFF1E2935);
            canvas.drawRoundRect(body, dpF(4), dpF(4), fill);
            canvas.drawRoundRect(body, dpF(4), dpF(4), stroke);

            float cx = w * 0.50f;
            float cy = h * 0.50f;
            float radius = Math.min(w, h) * 0.26f;
            fill.setColor(isPressed() ? 0xFFF3F7FA : 0xFFC8D4DE);
            canvas.drawCircle(cx, cy, radius, fill);
            canvas.drawCircle(cx, cy, radius, stroke);

            fill.setColor(isPressed() ? 0xFF34404C : 0xFF111820);
            canvas.drawCircle(cx, cy, radius * 0.28f, fill);
            canvas.drawCircle(cx, cy, radius * 0.28f, line);

            line.setStrokeWidth(dpF(1.0f));
            canvas.drawCircle(cx, cy, radius * 0.62f, line);
            line.setColor(isPressed() ? 0xFF6C7B8A : 0xFFFFFFFF);
            canvas.drawArc(new RectF(cx - radius * 0.70f, cy - radius * 0.70f,
                    cx + radius * 0.70f, cy + radius * 0.70f),
                    214f, 42f, false, line);
            canvas.drawLine(cx + radius * 0.24f, cy - radius * 0.45f,
                    cx + radius * 0.58f, cy - radius * 0.14f, line);
            line.setStrokeWidth(dpF(1.3f));
            line.setColor(0xFFDCE6F1);
        }

        private float dpF(float value) {
            return value * getResources().getDisplayMetrics().density;
        }
    }

    private static final class DiskSaveButton extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean dirty;

        DiskSaveButton(Activity activity) {
            super(activity);
            setClickable(true);
            setFocusable(true);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(dpF(1.3f));
            stroke.setColor(0xFF92A4B8);
        }

        void setDirty(boolean dirty) {
            if (this.dirty == dirty) {
                return;
            }
            this.dirty = dirty;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            float left = w * 0.18f;
            float top = h * 0.15f;
            float right = w * 0.82f;
            float bottom = h * 0.85f;
            RectF body = new RectF(left, top, right, bottom);

            fill.setStyle(Paint.Style.FILL);
            fill.setColor(dirty ? 0xFF8E2630 : (isPressed() ? 0xFFDEE7F2 : 0xFF22303D));
            canvas.drawRoundRect(body, dpF(3), dpF(3), fill);
            canvas.drawRoundRect(body, dpF(3), dpF(3), stroke);

            fill.setColor(dirty ? 0xFFFFC4C4 : (isPressed() ? 0xFF7F93AA : 0xFF9FB2C5));
            RectF shutter = new RectF(left + w * 0.10f, top + h * 0.07f,
                    right - w * 0.10f, top + h * 0.25f);
            canvas.drawRoundRect(shutter, dpF(1), dpF(1), fill);

            fill.setColor(dirty ? 0xFFFFF1F1 : (isPressed() ? 0xFFFFFFFF : 0xFFDCE7F0));
            RectF label = new RectF(left + w * 0.12f, top + h * 0.38f,
                    right - w * 0.12f, bottom - h * 0.11f);
            canvas.drawRoundRect(label, dpF(1.5f), dpF(1.5f), fill);

            fill.setColor(dirty ? 0xFFB02A34 : 0xFF506070);
            canvas.drawRect(label.left + label.width() * 0.18f, label.top + label.height() * 0.32f,
                    label.right - label.width() * 0.18f, label.top + label.height() * 0.46f, fill);
            canvas.drawRect(label.left + label.width() * 0.18f, label.top + label.height() * 0.58f,
                    label.right - label.width() * 0.28f, label.top + label.height() * 0.70f, fill);
        }

        private float dpF(float value) {
            return value * getResources().getDisplayMetrics().density;
        }
    }

    private static final class CaptureButton extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private boolean recording;

        CaptureButton(Activity activity) {
            super(activity);
            setClickable(true);
            setFocusable(true);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(dpF(1.3f));
            stroke.setColor(0xFF92A4B8);
        }

        void setRecording(boolean recording) {
            if (this.recording == recording) return;
            this.recording = recording;
            invalidate();
        }

        boolean isRecording() {
            return recording;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            RectF body = new RectF(w * 0.14f, h * 0.22f, w * 0.68f, h * 0.78f);
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(isPressed() ? 0xFFDEE7F2 : 0xFF22303D);
            canvas.drawRoundRect(body, dpF(3), dpF(3), fill);
            canvas.drawRoundRect(body, dpF(3), dpF(3), stroke);

            if (recording) {
                fill.setColor(isPressed() ? 0xFFFFD6D6 : 0xFFFF4A4A);
                RectF stop = new RectF(w * 0.34f, h * 0.32f, w * 0.66f, h * 0.64f);
                canvas.drawRoundRect(stop, dpF(1.5f), dpF(1.5f), fill);
                return;
            }

            fill.setColor(isPressed() ? 0xFF7F93AA : 0xFFDCE7F0);
            canvas.drawCircle(w * 0.39f, h * 0.50f, Math.min(w, h) * 0.13f, fill);
            path.reset();
            path.moveTo(w * 0.68f, h * 0.39f);
            path.lineTo(w * 0.88f, h * 0.29f);
            path.lineTo(w * 0.88f, h * 0.71f);
            path.lineTo(w * 0.68f, h * 0.61f);
            path.close();
            canvas.drawPath(path, fill);
            canvas.drawPath(path, stroke);
        }

        private float dpF(float value) {
            return value * getResources().getDisplayMetrics().density;
        }
    }

    private final class VirtualPrinter {
        private final int STATE_IDLE = 0;
        private final int STATE_ESC = 1;
        private final int STATE_PARAM = 2;
        private final int STATE_DATA = 3;
        private final int STATE_FS = 4;
        private final int STATE_SKIP = 5;
        private final int PDF_PAGE_WIDTH = 595;
        private final int PDF_PAGE_HEIGHT = 842;
        private final int LPT_DEFAULT_LEFT_MARGIN = 60;
        private final int LPT_DEFAULT_TOP_MARGIN = 96;
        private final int LPT_DEFAULT_X_SCALE = 3;
        private final int LPT_DEFAULT_Y_SCALE = 3;
        private final int LPT_PAGE_WIDTH = 1660;
        private final int LPT_PAGE_HEIGHT = 2340;
        private final float LEFT_MARGIN = 36f;
        private final float TOP_MARGIN = 46f;
        private final float RIGHT_MARGIN = 36f;
        private final float BOTTOM_MARGIN = 42f;
        private final boolean strictSb2kLpt;
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final ByteArrayOutputStream textBuffer = new ByteArrayOutputStream(128);
        private final ByteArrayOutputStream rawData = new ByteArrayOutputStream(8192);
        private final int[] params = new int[8];
        private final int[] scanParams = new int[3];
        private final int[] lptParams = new int[8];
        private final PrinterPreviewRenderer previewRenderer;
        private PdfDocument document;
        private PdfDocument.Page page;
        private Canvas pageCanvas;
        private int pageNumber;
        private int state = STATE_IDLE;
        private int escCommand;
        private int fsCommand;
        private int paramRemaining;
        private int paramCount;
        private int dataRemaining;
        private int skipRemaining;
        private int scanState = STATE_IDLE;
        private int scanEscCommand;
        private int scanParamRemaining;
        private int scanParamCount;
        private int scanDataRemaining;
        private int scanSkipRemaining;
        private boolean scanMode24p;
        private boolean initialized;
        private boolean printerStarted;
        private boolean finishRequested;
        private boolean hasContent;
        private boolean graphicsMode;
        private boolean mode24p;
        private boolean dbcsMode;
        private boolean doubleWidth;
        private boolean doubleHeight;
        private boolean underline;
        private boolean bold;
        private boolean elite;
        private boolean condensed;
        private int graphicsT;
        private int dpiX;
        private int dpiY;
        private int lineSpaceRaw;
        private int graphicsBlockIndex;
        private int graphicsBlockExpected;
        private int graphicsBlockBytes;
        private int graphicsBlockNonZero;
        private int graphicsBlockDots;
        private int graphicsBlockMode;
        private String graphicsBlockCommand = "";
        private int commandLogBudget = 120;
        private int receivedBytes;
        private float x;
        private float y;
        private long lastDataMs = SystemClock.uptimeMillis();
        private long lastPreviewPublishMs;
        private boolean previewDirty;
        private boolean lptReset;
        private boolean lptStrobe;
        private boolean lptLineFeed;
        private boolean lptSelectPrinter;
        private boolean lptInitialized;
        private boolean lptMode24p;
        private boolean lptGraphicsMode;
        private int lptSyncCount;
        private int lptWidth;
        private int lptHeight;
        private int lptEscCommand;
        private int lptDataRemaining;
        private int lptDataState;
        private int lptParamRemaining;
        private int lptParamCount;
        private int lptX;
        private int lptY;
        private int lptT;
        private int lptScaleX;
        private int lptScaleY;
        private int lptLeftMargin;
        private int lptTopMargin;
        private int lptGraphicsDots;
        private int lptDpiX;
        private int lptDpiY;
        private int lptLineSpace;
        private int lptPageWidth;
        private int lptPageHeight;

        VirtualPrinter(boolean strictSb2kLpt) {
            this.strictSb2kLpt = strictSb2kLpt;
            this.previewRenderer = strictSb2kLpt ? null : new PrinterPreviewRenderer();
            dotPaint.setColor(Color.BLACK);
            dotPaint.setStyle(Paint.Style.FILL);
            textPaint.setColor(Color.BLACK);
            textPaint.setTextSize(10.5f);
            textPaint.setTypeface(Typeface.MONOSPACE);
            resetPrinterSettings();
            resetStrictLptState();
        }

        void acceptEvents(byte[] buffer, int count) {
            long now = SystemClock.uptimeMillis();
            for (int i = 0; i + 1 < count; i += 2) {
                int type = buffer[i] & 0xFF;
                int value = buffer[i + 1] & 0xFF;
                if (type == PRINTER_EVENT_DATA) {
                    noteData(now);
                    rawData.write(value);
                    scanData(value);
                    if (previewRenderer != null) {
                        previewRenderer.writeData(value);
                        previewDirty = true;
                    }
                } else if (type == PRINTER_EVENT_SB2K_RESET && strictSb2kLpt) {
                    if (handleStrictLptResetEvent()) {
                        break;
                    }
                }
            }
            publishPreviewIfNeeded(now, false);
        }

        private boolean handleStrictLptResetEvent() {
            if (receivedBytes <= 0 && document == null) {
                resetStrictLptState();
                return false;
            }
            if (document == null && !hasStrictLptStartCommand(rawData.toByteArray())) {
                resetStrictLptState();
                appendDebugLog("printer SB2K reset ignored before LPT init: bytes=" + receivedBytes);
                return false;
            }
            lptInitialized = false;
            lptDataState = STATE_IDLE;
            lptDataRemaining = 0;
            lptParamRemaining = 0;
            lptParamCount = 0;
            finishRequested = true;
            appendDebugLog("printer SB2K reset finish requested: bytes=" + receivedBytes);
            return true;
        }

        void noteData(long now) {
            initialized = true;
            receivedBytes++;
            lastDataMs = now;
        }

        boolean isActive() {
            return receivedBytes > 0 || document != null;
        }

        boolean isFinishRequested() {
            return finishRequested;
        }

        boolean shouldFinishForIdle(long now) {
            return receivedBytes > 0 && now - lastDataMs >= PRINTER_IDLE_FINISH_MS;
        }

        Bitmap createPreviewSnapshot() {
            if (previewRenderer == null || receivedBytes <= 0) return null;
            previewRenderer.flushText();
            publishPreviewIfNeeded(SystemClock.uptimeMillis(), true);
            return previewRenderer.snapshot();
        }

        private void publishPreviewIfNeeded(long now, boolean force) {
            if (previewRenderer == null || !previewDirty && !force) return;
            if (!force && now - lastPreviewPublishMs < PRINTER_PREVIEW_REFRESH_MS) return;
            lastPreviewPublishMs = now;
            previewDirty = false;
            publishPrinterPreview(previewRenderer.paperBitmap(),
                    previewRenderer.focusYPixels(), receivedBytes > 0);
        }

        File finish() throws Exception {
            finishRequested = false;
            byte[] data = rawData.toByteArray();
            if (data.length <= 0) {
                closeDocument();
                return null;
            }
            if (!strictSb2kLpt && isIgnorableProbeJob(data)) {
                appendDebugLog("printer ignored probe job: bytes=" + data.length);
                closeDocument();
                return null;
            }
            if (strictSb2kLpt) {
                return finishStrictLpt(data);
            }
            resetPrinterSettings();
            for (byte value : data) {
                writeData(value & 0xFF);
            }
            flushText();
            if (state == STATE_DATA && dataRemaining > 0) {
                appendDebugLog("printer finishing partial graphics: remain=" + dataRemaining
                        + " bytes=" + receivedBytes);
                finishGraphicsBlock("partial remain=" + dataRemaining);
                state = STATE_IDLE;
                dataRemaining = 0;
                graphicsT = 0;
                graphicsMode = false;
            } else if (state != STATE_IDLE) {
                appendDebugLog("printer finishing incomplete command: state=" + state
                        + " bytes=" + receivedBytes);
                state = STATE_IDLE;
                paramRemaining = 0;
                skipRemaining = 0;
            }
            if (document == null) {
                ensureCanvas();
            }
            if (!hasContent) {
                appendDebugLog("printer saved blank PDF: bytes=" + receivedBytes);
            }

            return writePrintOutput(data);
        }

        private boolean isIgnorableProbeJob(byte[] data) {
            return data.length == 1 && (data[0] & 0xFF) == 0x00;
        }

        private File finishStrictLpt(byte[] data) throws Exception {
            boolean lptStarted = hasStrictLptStartCommand(data);
            resetPrinterSettings();
            resetStrictLptState();
            for (byte value : data) {
                writeStrictLptData(value & 0xFF);
            }
            if (lptDataState == STATE_DATA && lptDataRemaining > 0) {
                appendDebugLog("printer finishing partial LPT graphics: remain=" + lptDataRemaining
                        + " bytes=" + receivedBytes);
                finishGraphicsBlock("partial remain=" + lptDataRemaining);
                lptDataState = STATE_IDLE;
                lptDataRemaining = 0;
                lptT = 0;
                lptGraphicsMode = false;
            } else if (lptDataState != STATE_IDLE) {
                appendDebugLog("printer finishing incomplete LPT command: state=" + lptDataState
                        + " bytes=" + receivedBytes);
                lptDataState = STATE_IDLE;
                lptParamRemaining = 0;
            }
            if (document == null) {
                if (!lptStarted) {
                    appendDebugLog("printer ignored SB2K LPT pre-init job: bytes=" + receivedBytes);
                    closeDocument();
                    return null;
                }
                ensureCanvas();
            }
            if (!hasContent) {
                appendDebugLog("printer saved blank PDF: bytes=" + receivedBytes);
            }
            return writePrintOutput(data);
        }

        private boolean hasStrictLptStartCommand(byte[] data) {
            for (int i = 0; i + 1 < data.length; i++) {
                if ((data[i] & 0xFF) == 0x1B && (data[i + 1] & 0xFF) == 0x40) {
                    return true;
                }
            }
            return false;
        }

        private File writePrintOutput(byte[] data) throws Exception {
            finishPage();
            File dir = mediaOutputDir(PRINT_DIR);
            String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
            saveRawDebugPrint(dir, stamp, data);
            File outFile = new File(dir, "BBK_Print_" + stamp + ".pdf");
            try (FileOutputStream out = new FileOutputStream(outFile)) {
                document.writeTo(out);
            } finally {
                closeDocument();
            }
            return outFile;
        }

        private void saveRawDebugPrint(File dir, String stamp, byte[] data) {
            if (!isDebugBuild()) return;
            File rawFile = new File(dir, "BBK_Print_" + stamp + ".prn");
            try (FileOutputStream out = new FileOutputStream(rawFile)) {
                out.write(data);
                appendDebugLog("printer raw saved: " + rawFile.getAbsolutePath()
                        + " bytes=" + data.length);
            } catch (Exception e) {
                appendDebugLog("printer raw save failed: " + e.getMessage());
            }
        }

        private void scanData(int value) {
            if (scanState == STATE_DATA) {
                scanDataRemaining--;
                if (scanDataRemaining <= 0) scanState = STATE_IDLE;
                return;
            }
            if (scanState == STATE_SKIP) {
                scanSkipRemaining--;
                if (scanSkipRemaining <= 0) scanState = STATE_IDLE;
                return;
            }
            if (scanState == STATE_PARAM) {
                if (scanParamCount < scanParams.length) {
                    scanParams[scanParamCount++] = value;
                }
                scanParamRemaining--;
                if (scanParamRemaining <= 0) {
                    executeScanEscCommand();
                }
                return;
            }
            if (scanState == STATE_ESC) {
                handleScanEscCommand(value);
                return;
            }
            if (value == 0x0C) {
                finishRequested = true;
            } else if (value == 0x1B) {
                scanState = STATE_ESC;
            }
        }

        private void handleScanEscCommand(int value) {
            scanEscCommand = value;
            scanParamCount = 0;
            switch (value) {
                case 0x2A:
                    scanParamRemaining = 3;
                    scanState = STATE_PARAM;
                    break;
                case 0x4B:
                case 0x4C:
                case 0x59:
                case 0x5A:
                    scanParamRemaining = 2;
                    scanState = STATE_PARAM;
                    break;
                case 0x33:
                case 0x4A:
                case 0x4E:
                    scanParamRemaining = 1;
                    scanState = STATE_PARAM;
                    break;
                case 0x43:
                    scanParamRemaining = 2;
                    scanState = STATE_PARAM;
                    break;
                case 0x28:
                    scanSkipRemaining = 3;
                    scanState = STATE_SKIP;
                    break;
                default:
                    scanState = STATE_IDLE;
                    break;
            }
        }

        private void executeScanEscCommand() {
            scanState = STATE_IDLE;
            switch (scanEscCommand) {
                case 0x2A:
                    scanMode24p = is24PinGraphicsMode(scanParams[0]);
                    scanDataRemaining = (scanParams[2] << 8) | scanParams[1];
                    if (scanMode24p) scanDataRemaining *= 3;
                    scanState = scanDataRemaining > 0 ? STATE_DATA : STATE_IDLE;
                    break;
                case 0x4B:
                case 0x4C:
                case 0x59:
                case 0x5A:
                    scanDataRemaining = (scanParams[1] << 8) | scanParams[0];
                    scanState = scanDataRemaining > 0 ? STATE_DATA : STATE_IDLE;
                    break;
                default:
                    break;
            }
        }

        private final class PrinterPreviewRenderer {
            private final int PREVIEW_WIDTH = 720;
            private final int PREVIEW_HEIGHT = 2400;
            private final float PREVIEW_SCALE = PREVIEW_WIDTH / (float) PDF_PAGE_WIDTH;
            private final Bitmap paper = Bitmap.createBitmap(
                    PREVIEW_WIDTH, PREVIEW_HEIGHT, Bitmap.Config.ARGB_8888);
            private final Canvas paperCanvas = new Canvas(paper);
            private final Paint previewPaperPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint previewDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint previewTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint previewRulePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final ByteArrayOutputStream previewTextBuffer = new ByteArrayOutputStream(128);
            private final int[] previewParams = new int[8];
            private int previewState = STATE_IDLE;
            private int previewEscCommand;
            private int previewFsCommand;
            private int previewParamRemaining;
            private int previewParamCount;
            private int previewDataRemaining;
            private int previewSkipRemaining;
            private boolean previewPrinterStarted;
            private boolean previewGraphicsMode;
            private boolean previewMode24p;
            private boolean previewDbcsMode;
            private boolean previewDoubleWidth;
            private boolean previewDoubleHeight;
            private boolean previewUnderline;
            private boolean previewBold;
            private boolean previewElite;
            private boolean previewCondensed;
            private int previewGraphicsT;
            private int previewDpiX = 120;
            private int previewDpiY = 72;
            private int previewLineSpaceRaw = 30;
            private float previewX = LEFT_MARGIN;
            private float previewY = TOP_MARGIN;

            PrinterPreviewRenderer() {
                previewPaperPaint.setStyle(Paint.Style.FILL);
                previewDotPaint.setStyle(Paint.Style.FILL);
                previewDotPaint.setColor(Color.BLACK);
                previewTextPaint.setColor(Color.BLACK);
                previewTextPaint.setTypeface(Typeface.MONOSPACE);
                previewTextPaint.setAntiAlias(true);
                previewRulePaint.setStyle(Paint.Style.STROKE);
                previewRulePaint.setStrokeWidth(Math.max(1f, PREVIEW_SCALE));
                previewRulePaint.setColor(0xFFE4E7EC);
                clearPaper();
            }

            Bitmap paperBitmap() {
                return paper;
            }

            float focusYPixels() {
                return Math.max(0f, previewY * PREVIEW_SCALE);
            }

            Bitmap snapshot() {
                flushText();
                int bottom = Math.round((previewY + 96f) * PREVIEW_SCALE);
                bottom = Math.max(Math.round((TOP_MARGIN + 220f) * PREVIEW_SCALE), bottom);
                bottom = Math.min(PREVIEW_HEIGHT, bottom);
                int maxHeight = Math.min(PREVIEW_HEIGHT, 1500);
                int top = Math.max(0, bottom - maxHeight);
                int height = Math.max(1, bottom - top);
                return Bitmap.createBitmap(paper, 0, top, PREVIEW_WIDTH, height);
            }

            void writeData(int value) {
                switch (previewState) {
                    case STATE_DATA:
                        drawPreviewGraphicsByte(value);
                        break;
                    case STATE_SKIP:
                        previewSkipRemaining--;
                        if (previewSkipRemaining <= 0) previewState = STATE_IDLE;
                        break;
                    case STATE_PARAM:
                        if (previewParamCount < previewParams.length) {
                            previewParams[previewParamCount] = value;
                        }
                        previewParamCount++;
                        previewParamRemaining--;
                        if (previewParamRemaining <= 0) {
                            if (previewEscCommand == 0 && previewFsCommand != 0) {
                                executePreviewFsCommand();
                            } else {
                                executePreviewEscCommand();
                            }
                        }
                        break;
                    case STATE_ESC:
                        handlePreviewEscCommand(value);
                        break;
                    case STATE_FS:
                        handlePreviewFsCommand(value);
                        break;
                    case STATE_IDLE:
                    default:
                        if (value == 0x1B) {
                            flushText();
                            previewState = STATE_ESC;
                        } else if (value == 0x1C) {
                            flushText();
                            previewState = STATE_FS;
                        } else if (value == 0x0C) {
                            flushText();
                            drawPageSeparator();
                            previewX = LEFT_MARGIN;
                            advancePreviewY(72f);
                        } else {
                            writePreviewTextByte(value);
                        }
                        break;
                }
            }

            private void handlePreviewEscCommand(int value) {
                previewEscCommand = value;
                previewFsCommand = 0;
                previewParamCount = 0;
                switch (value) {
                    case 0x40:
                        if (!previewPrinterStarted) {
                            resetPreviewSettings();
                            previewPrinterStarted = true;
                        } else {
                            previewX = LEFT_MARGIN;
                        }
                        previewState = STATE_IDLE;
                        break;
                    case 0x30:
                        previewLineSpaceRaw = 27;
                        previewState = STATE_IDLE;
                        break;
                    case 0x32:
                        previewLineSpaceRaw = 30;
                        previewState = STATE_IDLE;
                        break;
                    case 0x45:
                    case 0x47:
                        previewBold = true;
                        previewState = STATE_IDLE;
                        break;
                    case 0x46:
                    case 0x48:
                        previewBold = false;
                        previewState = STATE_IDLE;
                        break;
                    case 0x50:
                        previewElite = false;
                        previewCondensed = false;
                        previewState = STATE_IDLE;
                        break;
                    case 0x4D:
                        previewElite = true;
                        previewCondensed = false;
                        previewState = STATE_IDLE;
                        break;
                    case 0x67:
                        previewElite = false;
                        previewCondensed = true;
                        previewState = STATE_IDLE;
                        break;
                    case 0x33:
                    case 0x41:
                    case 0x4A:
                    case 0x4E:
                    case 0x55:
                    case 0x57:
                    case 0x2D:
                    case 0x21:
                    case 0x6C:
                    case 0x51:
                    case 0x70:
                    case 0x78:
                    case 0x53:
                        previewParamRemaining = 1;
                        previewState = STATE_PARAM;
                        break;
                    case 0x24:
                    case 0x5C:
                    case 0x4B:
                    case 0x4C:
                    case 0x59:
                    case 0x5A:
                    case 0x43:
                        previewParamRemaining = 2;
                        previewState = STATE_PARAM;
                        break;
                    case 0x2A:
                        previewParamRemaining = 3;
                        previewState = STATE_PARAM;
                        break;
                    case 0x28:
                        previewSkipRemaining = 3;
                        previewState = STATE_SKIP;
                        break;
                    default:
                        previewState = STATE_IDLE;
                        break;
                }
            }

            private void executePreviewEscCommand() {
                previewState = STATE_IDLE;
                switch (previewEscCommand) {
                    case 0x2A:
                        applyPreviewDotDensity(previewParams[0]);
                        previewDataRemaining = (previewParams[2] << 8) | previewParams[1];
                        if (previewMode24p) previewDataRemaining *= 3;
                        previewGraphicsMode = false;
                        previewGraphicsT = 0;
                        previewState = previewDataRemaining > 0 ? STATE_DATA : STATE_IDLE;
                        break;
                    case 0x33:
                        previewLineSpaceRaw = Math.max(1, previewParams[0]);
                        break;
                    case 0x41:
                        previewLineSpaceRaw = Math.max(1, Math.round(previewParams[0] * 216f / 60f));
                        break;
                    case 0x4A:
                        flushText();
                        advancePreviewY(previewLineAdvance(previewParams[0]));
                        break;
                    case 0x24:
                        flushText();
                        previewX = LEFT_MARGIN + (((previewParams[1] << 8) | previewParams[0]) * 72f / 60f);
                        break;
                    case 0x5C: {
                        flushText();
                        int rel = (short) ((previewParams[1] << 8) | previewParams[0]);
                        previewX += rel * 72f / 120f;
                        if (previewX < LEFT_MARGIN) previewX = LEFT_MARGIN;
                        break;
                    }
                    case 0x4C:
                        previewDpiX = 120;
                        previewDpiY = previewMode24p ? 60 : 72;
                        previewDataRemaining = (previewParams[1] << 8) | previewParams[0];
                        previewGraphicsMode = true;
                        previewGraphicsT = 0;
                        previewState = previewDataRemaining > 0 ? STATE_DATA : STATE_IDLE;
                        break;
                    case 0x4B:
                    case 0x59:
                    case 0x5A:
                        previewDpiX = previewEscCommand == 0x4B ? 60 : (previewEscCommand == 0x59 ? 120 : 240);
                        previewDpiY = 72;
                        previewMode24p = false;
                        previewDataRemaining = (previewParams[1] << 8) | previewParams[0];
                        previewGraphicsMode = true;
                        previewGraphicsT = 0;
                        previewState = previewDataRemaining > 0 ? STATE_DATA : STATE_IDLE;
                        break;
                    case 0x21:
                        previewCondensed = (previewParams[0] & 0x01) != 0;
                        previewElite = (previewParams[0] & 0x02) != 0;
                        previewBold = (previewParams[0] & 0x08) != 0;
                        previewDoubleWidth = (previewParams[0] & 0x20) != 0;
                        previewUnderline = (previewParams[0] & 0x80) != 0;
                        break;
                    case 0x57:
                        previewDoubleWidth = previewParams[0] != 0;
                        break;
                    case 0x2D:
                        previewUnderline = previewParams[0] != 0;
                        break;
                    case 0x6C:
                        previewX = LEFT_MARGIN + previewParams[0] * previewCharAdvance(false);
                        break;
                    default:
                        break;
                }
            }

            private void handlePreviewFsCommand(int value) {
                previewFsCommand = value;
                previewEscCommand = 0;
                previewParamCount = 0;
                switch (value) {
                    case 0x26:
                        previewDbcsMode = true;
                        previewState = STATE_IDLE;
                        break;
                    case 0x2E:
                        previewDbcsMode = false;
                        previewState = STATE_IDLE;
                        break;
                    case 0x21:
                    case 0x2D:
                    case 0x43:
                    case 0x57:
                        previewParamRemaining = 1;
                        previewState = STATE_PARAM;
                        break;
                    case 0x53:
                        previewParamRemaining = 2;
                        previewState = STATE_PARAM;
                        break;
                    default:
                        previewState = STATE_IDLE;
                        break;
                }
            }

            private void executePreviewFsCommand() {
                previewState = STATE_IDLE;
                switch (previewFsCommand) {
                    case 0x21:
                        previewDoubleWidth = (previewParams[0] & 0x04) != 0;
                        previewDoubleHeight = (previewParams[0] & 0x08) != 0;
                        previewUnderline = (previewParams[0] & 0x80) != 0;
                        break;
                    case 0x2D:
                        previewUnderline = previewParams[0] != 0;
                        break;
                    case 0x43:
                        previewDbcsMode = true;
                        break;
                    case 0x57:
                        previewDoubleWidth = previewParams[0] != 0;
                        previewDoubleHeight = previewParams[0] != 0;
                        break;
                    default:
                        break;
                }
                previewFsCommand = 0;
            }

            private void writePreviewTextByte(int value) {
                previewTextBuffer.write(value);
                if (value == '\n' || value == '\r') {
                    flushText();
                } else if (!previewDbcsMode && value < 0x80 && previewTextBuffer.size() >= 48) {
                    flushText();
                } else if (previewTextBuffer.size() >= 96) {
                    flushText();
                }
            }

            private void flushText() {
                if (previewState == STATE_PARAM && previewFsCommand != 0
                        && previewParamRemaining <= 0) {
                    executePreviewFsCommand();
                }
                if (previewTextBuffer.size() == 0) return;
                String text = new String(previewTextBuffer.toByteArray(), PRINTER_TEXT_CHARSET)
                        .replace('\u0000', ' ');
                previewTextBuffer.reset();
                if (text.isEmpty()) return;
                for (int i = 0; i < text.length(); ) {
                    int codePoint = text.codePointAt(i);
                    i += Character.charCount(codePoint);
                    if (codePoint == '\r') {
                        previewX = LEFT_MARGIN;
                    } else if (codePoint == '\n') {
                        previewX = LEFT_MARGIN;
                        advancePreviewY(previewLineAdvance(previewLineSpaceRaw));
                    } else {
                        drawPreviewTextGlyph(new String(Character.toChars(codePoint)),
                                isWideCodePoint(codePoint));
                    }
                }
            }

            private void drawPreviewTextGlyph(String text, boolean wide) {
                configurePreviewTextPaint(wide);
                float advance = previewCharAdvance(wide);
                if (previewX + advance > PDF_PAGE_WIDTH - RIGHT_MARGIN) {
                    previewX = LEFT_MARGIN;
                    advancePreviewY(previewLineAdvance(previewLineSpaceRaw));
                }
                ensurePreviewRoom(previewTextPaint.getTextSize() / PREVIEW_SCALE + 12f);
                float baseline = previewY + previewTextPaint.getTextSize() / PREVIEW_SCALE;
                paperCanvas.drawText(text, scalePreviewX(previewX), scalePreviewY(baseline), previewTextPaint);
                previewX += advance;
            }

            private void configurePreviewTextPaint(boolean wide) {
                previewTextPaint.setColor(Color.BLACK);
                previewTextPaint.setUnderlineText(previewUnderline);
                previewTextPaint.setFakeBoldText(previewBold);
                previewTextPaint.setTypeface(Typeface.MONOSPACE);
                float size = wide ? 11.5f : 10.5f;
                if (previewDoubleHeight) size *= 2f;
                previewTextPaint.setTextSize(size * PREVIEW_SCALE);
                previewTextPaint.setTextScaleX(previewDoubleWidth ? 1.85f : 1f);
            }

            private void drawPreviewGraphicsByte(int value) {
                ensurePreviewRoom((previewGraphicsT * 8 + 10) * 72f / Math.max(1, previewDpiY));
                float dotW = Math.max(1f, (72f / Math.max(1, previewDpiX)) * PREVIEW_SCALE);
                float dotH = Math.max(1f, (72f / Math.max(1, previewDpiY)) * PREVIEW_SCALE);
                int mask = 0x80;
                for (int bit = 0; bit < 8; bit++) {
                    if ((value & mask) != 0) {
                        float px = previewX;
                        float py = previewY + (previewGraphicsT * 8 + bit) * 72f / Math.max(1, previewDpiY);
                        if (px <= PDF_PAGE_WIDTH - RIGHT_MARGIN) {
                            float left = scalePreviewX(px);
                            float top = scalePreviewY(py);
                            paperCanvas.drawRect(left, top, left + dotW, top + dotH, previewDotPaint);
                        }
                    }
                    mask >>= 1;
                }

                previewGraphicsT++;
                if (previewGraphicsMode || !previewMode24p) {
                    previewGraphicsT = 0;
                    previewX += 72f / Math.max(1, previewDpiX);
                } else if (previewGraphicsT == 3) {
                    previewGraphicsT = 0;
                    previewX += 72f / Math.max(1, previewDpiX);
                }

                previewDataRemaining--;
                if (previewDataRemaining <= 0) {
                    previewState = STATE_IDLE;
                    previewGraphicsT = 0;
                    if (previewGraphicsMode) {
                        previewGraphicsMode = false;
                    } else {
                        previewX = LEFT_MARGIN;
                    }
                }
            }

            private void applyPreviewDotDensity(int mode) {
                switch (mode) {
                    case 0:
                        previewDpiX = 60;
                        previewDpiY = 72;
                        previewMode24p = false;
                        break;
                    case 1:
                    case 2:
                        previewDpiX = 120;
                        previewDpiY = 72;
                        previewMode24p = false;
                        break;
                    case 3:
                        previewDpiX = 240;
                        previewDpiY = 72;
                        previewMode24p = false;
                        break;
                    case 4:
                        previewDpiX = 80;
                        previewDpiY = 72;
                        previewMode24p = false;
                        break;
                    case 5:
                        previewDpiX = 72;
                        previewDpiY = 72;
                        previewMode24p = false;
                        break;
                    case 6:
                        previewDpiX = 90;
                        previewDpiY = 72;
                        previewMode24p = false;
                        break;
                    case 7:
                        previewDpiX = 144;
                        previewDpiY = 72;
                        previewMode24p = false;
                        break;
                    case 32:
                        previewDpiX = 60;
                        previewDpiY = 180;
                        previewMode24p = true;
                        break;
                    case 33:
                        previewDpiX = 120;
                        previewDpiY = 180;
                        previewMode24p = true;
                        break;
                    case 38:
                        previewDpiX = 90;
                        previewDpiY = 180;
                        previewMode24p = true;
                        break;
                    case 39:
                        previewDpiX = 180;
                        previewDpiY = 180;
                        previewMode24p = true;
                        break;
                    case 40:
                        previewDpiX = 360;
                        previewDpiY = 180;
                        previewMode24p = true;
                        break;
                    default:
                        previewDpiX = 180;
                        previewDpiY = 180;
                        previewMode24p = true;
                        break;
                }
            }

            private void resetPreviewSettings() {
                previewState = STATE_IDLE;
                previewEscCommand = 0;
                previewFsCommand = 0;
                previewParamRemaining = 0;
                previewParamCount = 0;
                previewDataRemaining = 0;
                previewSkipRemaining = 0;
                previewGraphicsMode = false;
                previewMode24p = false;
                previewDbcsMode = false;
                previewDoubleWidth = false;
                previewDoubleHeight = false;
                previewUnderline = false;
                previewBold = false;
                previewElite = false;
                previewCondensed = false;
                previewGraphicsT = 0;
                previewDpiX = 120;
                previewDpiY = 72;
                previewLineSpaceRaw = 30;
                previewX = LEFT_MARGIN;
                previewY = TOP_MARGIN;
                previewTextBuffer.reset();
                clearPaper();
            }

            private void clearPaper() {
                previewPaperPaint.setColor(Color.WHITE);
                paperCanvas.drawRect(0, 0, PREVIEW_WIDTH, PREVIEW_HEIGHT, previewPaperPaint);
                previewRulePaint.setColor(0xFFE4E7EC);
                paperCanvas.drawLine(scalePreviewX(LEFT_MARGIN * 0.45f), scalePreviewY(TOP_MARGIN * 0.55f),
                        scalePreviewX(PDF_PAGE_WIDTH - RIGHT_MARGIN * 0.45f),
                        scalePreviewY(TOP_MARGIN * 0.55f), previewRulePaint);
            }

            private void drawPageSeparator() {
                previewRulePaint.setColor(0xFFD0D5DD);
                float y = scalePreviewY(previewY + 20f);
                paperCanvas.drawLine(scalePreviewX(LEFT_MARGIN), y,
                        scalePreviewX(PDF_PAGE_WIDTH - RIGHT_MARGIN), y, previewRulePaint);
                previewRulePaint.setColor(0xFFE4E7EC);
            }

            private void ensurePreviewRoom(float neededUnits) {
                float maxUnits = PREVIEW_HEIGHT / PREVIEW_SCALE - BOTTOM_MARGIN;
                if (previewY + neededUnits <= maxUnits) return;
                float shiftUnits = Math.max(180f, previewY + neededUnits - maxUnits + 120f);
                scrollPaper(shiftUnits);
            }

            private void scrollPaper(float units) {
                int shift = Math.max(1, Math.round(units * PREVIEW_SCALE));
                if (shift >= PREVIEW_HEIGHT) {
                    clearPaper();
                    previewY = TOP_MARGIN;
                    previewX = LEFT_MARGIN;
                    return;
                }
                Bitmap copy = paper.copy(Bitmap.Config.ARGB_8888, false);
                paperCanvas.drawColor(Color.WHITE);
                Rect src = new Rect(0, shift, PREVIEW_WIDTH, PREVIEW_HEIGHT);
                Rect dst = new Rect(0, 0, PREVIEW_WIDTH, PREVIEW_HEIGHT - shift);
                paperCanvas.drawBitmap(copy, src, dst, null);
                copy.recycle();
                previewY -= shift / PREVIEW_SCALE;
                if (previewY < TOP_MARGIN) previewY = TOP_MARGIN;
            }

            private void advancePreviewY(float amount) {
                previewY += amount;
                ensurePreviewRoom(previewTextPaint.getTextSize() / PREVIEW_SCALE + 24f);
            }

            private float previewLineAdvance(int raw) {
                return raw * 72f / (previewMode24p ? 180f : 216f);
            }

            private float previewCharAdvance(boolean wide) {
                float cpi = previewCondensed ? 17.1f : (previewElite ? 12f : 10f);
                float advance = 72f / cpi;
                if (wide) advance *= 2f;
                if (previewDoubleWidth) advance *= 2f;
                return advance;
            }

            private float scalePreviewX(float value) {
                return value * PREVIEW_SCALE;
            }

            private float scalePreviewY(float value) {
                return value * PREVIEW_SCALE;
            }
        }

        private void writeStrictLptData(int value) {
            lptSyncCount = 0;

            switch (lptDataState) {
                case STATE_DATA:
                    if (lptDataRemaining > 0) {
                        lptDataRemaining--;
                        drawStrictLptBits(value);
                        if (lptDataRemaining == 0) {
                            finishGraphicsBlock("complete");
                            lptDataState = STATE_IDLE;
                            if (lptGraphicsMode) {
                                lptGraphicsMode = false;
                                lptScaleY = LPT_DEFAULT_Y_SCALE;
                            } else {
                                lptX = 0;
                            }
                        }
                    }
                    break;
                case STATE_IDLE:
                    switch (value) {
                        case 0x0A:
                            lptY += strictLptLineAdvance(lptLineSpace);
                            break;
                        case 0x0C:
                            lptInitialized = false;
                            lptPrinterStop();
                            finishRequested = true;
                            break;
                        case 0x0D:
                            lptX = 0;
                            break;
                        case 0x1B:
                            lptDataState = STATE_ESC;
                            break;
                        default:
                            break;
                    }
                    break;
                case STATE_ESC:
                    handleStrictLptEscCommand(value);
                    break;
                case STATE_PARAM:
                    lptDataRemaining--;
                    lptParamRemaining = lptDataRemaining;
                    if (lptParamCount < lptParams.length) {
                        lptParams[lptParamCount] = value;
                    }
                    lptParamCount++;
                    if (lptDataRemaining <= 0) {
                        executeStrictLptEscCommand();
                    }
                    break;
                default:
                    break;
            }
        }

        private void handleStrictLptEscCommand(int value) {
            lptEscCommand = value;
            lptParamCount = 0;
            switch (value) {
                case 0x3C:
                    lptX = 0;
                    lptDataState = STATE_IDLE;
                    break;
                case 0x40:
                    if (!lptInitialized) {
                        lptInitialized = true;
                        lptDataRemaining = 0;
                        lptDataState = STATE_IDLE;
                        resetStrictLptPrintConfig();
                        lptY = 0;
                        lptLineSpace = 30;
                        lptPrinterStart();
                    }
                    lptX = 0;
                    break;
                case 0x33:
                case 0x4A:
                case 0x4E:
                    lptDataRemaining = 1;
                    lptParamRemaining = 1;
                    lptDataState = STATE_PARAM;
                    break;
                case 0x43:
                case 0x4C:
                    lptDataRemaining = 2;
                    lptParamRemaining = 2;
                    lptDataState = STATE_PARAM;
                    break;
                case 0x2A:
                    lptDataRemaining = 3;
                    lptParamRemaining = 3;
                    lptDataState = STATE_PARAM;
                    break;
                default:
                    break;
            }
        }

        private void executeStrictLptEscCommand() {
            lptDataState = STATE_IDLE;
            tracePrinterCommand("LPT ESC " + Integer.toHexString(lptEscCommand)
                    + " params=" + lptParamCount);
            switch (lptEscCommand) {
                case 0x2A:
                    applyStrictLptDotDensity(lptParams[0]);
                    lptDataRemaining = (lptParams[2] << 8) | lptParams[1];
                    if (lptMode24p) lptDataRemaining *= 3;
                    lptT = 0;
                    beginGraphicsBlock("LPT ESC *", lptParams[0], lptDataRemaining);
                    tracePrinterCommand("LPT ESC * mode=" + lptParams[0]
                            + " bytes=" + lptDataRemaining
                            + " dpi=" + lptDpiX + "x" + lptDpiY);
                    lptDataState = lptDataRemaining > 0 ? STATE_DATA : STATE_IDLE;
                    break;
                case 0x33:
                    lptLineSpace = lptParams[0];
                    break;
                case 0x43:
                    break;
                case 0x4A:
                    lptY += strictLptLineAdvance(lptParams[0]);
                    break;
                case 0x4C:
                    if (lptMode24p) {
                        lptDpiX = 120;
                        lptDpiY = 60;
                    } else {
                        lptDpiX = 120;
                        lptDpiY = 72;
                    }
                    lptScaleY = LPT_DEFAULT_Y_SCALE * 2;
                    lptDataRemaining = (lptParams[1] << 8) | lptParams[0];
                    lptT = 0;
                    lptGraphicsMode = true;
                    lptGraphicsDots = 8;
                    beginGraphicsBlock("LPT ESC L", -1, lptDataRemaining);
                    tracePrinterCommand("LPT ESC L bytes=" + lptDataRemaining
                            + " dpi=" + lptDpiX + "x" + lptDpiY);
                    lptDataState = lptDataRemaining > 0 ? STATE_DATA : STATE_IDLE;
                    break;
                case 0x4E:
                    break;
                default:
                    break;
            }
        }

        private void applyStrictLptDotDensity(int mode) {
            switch (mode) {
                case 0:
                    lptDpiX = 60;
                    lptDpiY = 72;
                    lptMode24p = false;
                    break;
                case 1:
                case 2:
                    lptDpiX = 120;
                    lptDpiY = 72;
                    lptMode24p = false;
                    break;
                case 3:
                    lptDpiX = 240;
                    lptDpiY = 72;
                    lptMode24p = false;
                    break;
                case 4:
                    lptDpiX = 80;
                    lptDpiY = 72;
                    lptMode24p = false;
                    break;
                case 5:
                    lptDpiX = 72;
                    lptDpiY = 72;
                    lptMode24p = false;
                    break;
                case 6:
                    lptDpiX = 90;
                    lptDpiY = 72;
                    lptMode24p = false;
                    break;
                case 7:
                    lptDpiX = 144;
                    lptDpiY = 72;
                    lptMode24p = false;
                    break;
                case 32:
                    lptDpiX = 60;
                    lptDpiY = 180;
                    lptMode24p = true;
                    break;
                case 33:
                    lptDpiX = 120;
                    lptDpiY = 180;
                    lptMode24p = true;
                    break;
                case 38:
                    lptDpiX = 90;
                    lptDpiY = 180;
                    lptMode24p = true;
                    break;
                case 39:
                    lptDpiX = 180;
                    lptDpiY = 180;
                    lptMode24p = true;
                    break;
                case 40:
                    lptDpiX = 360;
                    lptDpiY = 180;
                    lptMode24p = true;
                    break;
                default:
                    lptDpiX = 180;
                    lptDpiY = 180;
                    lptMode24p = true;
                    break;
            }
        }

        private int strictLptLineAdvance(int raw) {
            return raw * lptDpiY / (lptMode24p ? 180 : 216);
        }

        private void drawStrictLptBits(int value) {
            if (!lptInitialized) return;
            ensureCanvas();
            graphicsBlockBytes++;
            int byteValue = value & 0xFF;
            if (byteValue != 0) graphicsBlockNonZero++;
            graphicsBlockDots += Integer.bitCount(byteValue);

            int mask = 0x80;
            for (int bit = 0; bit < 8; bit++) {
                if ((value & mask) != 0) {
                    int px = lptX;
                    int py = lptY + lptT * 8 + bit;
                    int left = (px + lptLeftMargin) * lptScaleX;
                    int top = (py + lptTopMargin) * lptScaleY;
                    int right = left + lptScaleX;
                    int bottom = top + lptScaleY;
                    drawStrictLptRect(left, top, right, bottom);
                }
                mask >>= 1;
            }

            lptT++;
            if (lptGraphicsMode || !lptMode24p) {
                lptT = 0;
                lptX++;
            } else if (lptT == 3) {
                lptT = 0;
                lptX++;
            }
        }

        private void drawStrictLptRect(int left, int top, int right, int bottom) {
            int maxRight = lptPageWidth * LPT_DEFAULT_X_SCALE;
            int maxBottom = lptPageHeight * LPT_DEFAULT_Y_SCALE;
            if (right <= 0 || bottom <= 0 || left >= maxRight || top >= maxBottom) return;
            if (left < 0) left = 0;
            if (top < 0) top = 0;
            if (right > maxRight) right = maxRight;
            if (bottom > maxBottom) bottom = maxBottom;
            float pdfLeft = strictLptPdfX(left);
            float pdfTop = strictLptPdfY(top);
            float pdfRight = strictLptPdfX(right);
            float pdfBottom = strictLptPdfY(bottom);
            pageCanvas.drawRect(pdfLeft, pdfTop, pdfRight, pdfBottom, dotPaint);
            hasContent = true;
        }

        private float strictLptPdfX(int value) {
            return value * (float) PDF_PAGE_WIDTH / (LPT_PAGE_WIDTH * LPT_DEFAULT_X_SCALE);
        }

        private float strictLptPdfY(int value) {
            return value * (float) PDF_PAGE_HEIGHT / (LPT_PAGE_HEIGHT * LPT_DEFAULT_Y_SCALE);
        }

        private void lptPrinterStart() {
            lptLeftMargin = LPT_DEFAULT_LEFT_MARGIN;
            lptTopMargin = LPT_DEFAULT_TOP_MARGIN;
            lptScaleX = LPT_DEFAULT_X_SCALE;
            lptScaleY = LPT_DEFAULT_Y_SCALE;
            lptPageWidth = LPT_PAGE_WIDTH;
            lptPageHeight = LPT_PAGE_HEIGHT;
            ensureCanvas();
        }

        private void lptPrinterStop() {
            finishPage();
        }

        private void writeData(int value) {
            if (state == STATE_DATA) {
                drawGraphicsByte(value);
                return;
            }
            if (state == STATE_SKIP) {
                skipRemaining--;
                if (skipRemaining <= 0) {
                    state = STATE_IDLE;
                }
                return;
            }
            if (state == STATE_PARAM) {
                params[paramCount++] = value;
                paramRemaining--;
                if (paramRemaining <= 0) {
                    if (fsCommand != 0) {
                        executeFsCommand();
                    } else {
                        executeEscCommand();
                    }
                }
                return;
            }
            if (state == STATE_ESC) {
                handleEscCommand(value);
                return;
            }
            if (state == STATE_FS) {
                handleFsCommand(value);
                return;
            }

            switch (value) {
                case 0x0A:
                    flushText();
                    advanceY(lineAdvance(lineSpaceRaw));
                    break;
                case 0x0C:
                    flushText();
                    initialized = true;
                    finishRequested = true;
                    break;
                case 0x0D:
                    flushText();
                    x = LEFT_MARGIN;
                    break;
                case 0x1B:
                    flushText();
                    state = STATE_ESC;
                    break;
                case 0x1C:
                    flushText();
                    state = STATE_FS;
                    break;
                case 0x0E:
                    doubleWidth = true;
                    break;
                case 0x0F:
                    condensed = true;
                    break;
                case 0x12:
                    condensed = false;
                    break;
                case 0x14:
                    doubleWidth = false;
                    break;
                default:
                    if (value >= 0x20 || value >= 0x80) {
                        writeTextByte(value);
                    }
                    break;
            }
        }

        private void handleEscCommand(int value) {
            escCommand = value;
            fsCommand = 0;
            paramCount = 0;
            switch (value) {
                case 0x3C:
                    x = LEFT_MARGIN;
                    state = STATE_IDLE;
                    break;
                case 0x40:
                    if (!printerStarted) {
                        resetPrinterSettings();
                        printerStarted = true;
                    } else {
                        x = LEFT_MARGIN;
                    }
                    initialized = true;
                    state = STATE_IDLE;
                    break;
                case 0x30:
                    lineSpaceRaw = 27;
                    state = STATE_IDLE;
                    break;
                case 0x32:
                    lineSpaceRaw = 30;
                    state = STATE_IDLE;
                    break;
                case 0x45:
                case 0x47:
                    bold = true;
                    state = STATE_IDLE;
                    break;
                case 0x46:
                case 0x48:
                    bold = false;
                    state = STATE_IDLE;
                    break;
                case 0x50:
                    elite = false;
                    condensed = false;
                    state = STATE_IDLE;
                    break;
                case 0x4D:
                    elite = true;
                    condensed = false;
                    state = STATE_IDLE;
                    break;
                case 0x67:
                    elite = false;
                    condensed = true;
                    state = STATE_IDLE;
                    break;
                case 0x33:
                case 0x41:
                case 0x4A:
                case 0x4E:
                case 0x55:
                case 0x57:
                case 0x2D:
                case 0x21:
                case 0x6C:
                case 0x51:
                case 0x70:
                case 0x78:
                case 0x53:
                    paramRemaining = 1;
                    state = STATE_PARAM;
                    break;
                case 0x24:
                case 0x5C:
                case 0x4B:
                case 0x4C:
                case 0x59:
                case 0x5A:
                    paramRemaining = 2;
                    state = STATE_PARAM;
                    break;
                case 0x43:
                    paramRemaining = 2;
                    state = STATE_PARAM;
                    break;
                case 0x2A:
                    paramRemaining = 3;
                    state = STATE_PARAM;
                    break;
                case 0x28:
                    skipRemaining = 3;
                    state = STATE_SKIP;
                    break;
                default:
                    state = STATE_IDLE;
                    break;
            }
        }

        private void executeEscCommand() {
            state = STATE_IDLE;
            tracePrinterCommand("ESC " + Integer.toHexString(escCommand)
                    + " params=" + paramCount);
            switch (escCommand) {
                case 0x2A:
                    applyDotDensity(params[0]);
                    dataRemaining = (params[2] << 8) | params[1];
                    if (mode24p) dataRemaining *= 3;
                    graphicsMode = false;
                    graphicsT = 0;
                    beginPrintIfNeeded();
                    beginGraphicsBlock("ESC *", params[0], dataRemaining);
                    tracePrinterCommand("ESC * mode=" + params[0]
                            + " bytes=" + dataRemaining
                            + " dpi=" + dpiX + "x" + dpiY);
                    state = dataRemaining > 0 ? STATE_DATA : STATE_IDLE;
                    break;
                case 0x33:
                    lineSpaceRaw = Math.max(1, params[0]);
                    break;
                case 0x41:
                    lineSpaceRaw = Math.max(1, Math.round(params[0] * 216f / 60f));
                    break;
                case 0x4A:
                    flushText();
                    advanceY(lineAdvance(params[0]));
                    break;
                case 0x24:
                    flushText();
                    x = LEFT_MARGIN + (((params[1] << 8) | params[0]) * 72f / 60f);
                    break;
                case 0x5C: {
                    flushText();
                    int rel = (short) ((params[1] << 8) | params[0]);
                    x += rel * 72f / 120f;
                    if (x < LEFT_MARGIN) x = LEFT_MARGIN;
                    break;
                }
                case 0x4C:
                    dpiX = 120;
                    dpiY = mode24p ? 60 : 72;
                    dataRemaining = (params[1] << 8) | params[0];
                    graphicsMode = true;
                    graphicsT = 0;
                    beginPrintIfNeeded();
                    beginGraphicsBlock("ESC L", -1, dataRemaining);
                    tracePrinterCommand("ESC " + Integer.toHexString(escCommand)
                            + " bytes=" + dataRemaining
                            + " dpi=" + dpiX + "x" + dpiY);
                    state = dataRemaining > 0 ? STATE_DATA : STATE_IDLE;
                    break;
                case 0x4B:
                case 0x59:
                case 0x5A:
                    dpiX = escCommand == 0x4B ? 60 : (escCommand == 0x59 ? 120 : 240);
                    dpiY = 72;
                    mode24p = false;
                    dataRemaining = (params[1] << 8) | params[0];
                    graphicsMode = true;
                    graphicsT = 0;
                    beginPrintIfNeeded();
                    beginGraphicsBlock("ESC " + Integer.toHexString(escCommand), -1, dataRemaining);
                    tracePrinterCommand("ESC " + Integer.toHexString(escCommand)
                            + " bytes=" + dataRemaining
                            + " dpi=" + dpiX + "x" + dpiY);
                    state = dataRemaining > 0 ? STATE_DATA : STATE_IDLE;
                    break;
                case 0x21:
                    condensed = (params[0] & 0x01) != 0;
                    elite = (params[0] & 0x02) != 0;
                    bold = (params[0] & 0x08) != 0;
                    doubleWidth = (params[0] & 0x20) != 0;
                    underline = (params[0] & 0x80) != 0;
                    break;
                case 0x55:
                    break;
                case 0x57:
                    doubleWidth = params[0] != 0;
                    break;
                case 0x2D:
                    underline = params[0] != 0;
                    break;
                case 0x6C:
                    x = LEFT_MARGIN + params[0] * charAdvance(false);
                    break;
                case 0x51:
                    break;
                case 0x70:
                case 0x78:
                    break;
                default:
                    break;
            }
        }

        private void handleFsCommand(int value) {
            fsCommand = value;
            escCommand = 0;
            paramCount = 0;
            switch (value) {
                case 0x26:
                    dbcsMode = true;
                    state = STATE_IDLE;
                    break;
                case 0x2E:
                    dbcsMode = false;
                    state = STATE_IDLE;
                    break;
                case 0x21:
                case 0x2D:
                case 0x43:
                case 0x57:
                    paramRemaining = 1;
                    state = STATE_PARAM;
                    break;
                case 0x53:
                    paramRemaining = 2;
                    state = STATE_PARAM;
                    break;
                default:
                    state = STATE_IDLE;
                    break;
            }
        }

        private void executeFsCommand() {
            state = STATE_IDLE;
            tracePrinterCommand("FS " + Integer.toHexString(fsCommand)
                    + " params=" + paramCount);
            switch (fsCommand) {
                case 0x21:
                    doubleWidth = (params[0] & 0x04) != 0;
                    doubleHeight = (params[0] & 0x08) != 0;
                    underline = (params[0] & 0x80) != 0;
                    break;
                case 0x2D:
                    underline = params[0] != 0;
                    break;
                case 0x43:
                    dbcsMode = true;
                    break;
                case 0x57:
                    doubleWidth = params[0] != 0;
                    doubleHeight = params[0] != 0;
                    break;
                case 0x53:
                    break;
                default:
                    break;
            }
            fsCommand = 0;
        }

        private void tracePrinterCommand(String message) {
            if (commandLogBudget <= 0 || !isDebugBuild()) return;
            commandLogBudget--;
            appendDebugLog("printer " + message);
        }

        private void beginGraphicsBlock(String command, int mode, int expected) {
            graphicsBlockIndex++;
            graphicsBlockCommand = command;
            graphicsBlockMode = mode;
            graphicsBlockExpected = expected;
            graphicsBlockBytes = 0;
            graphicsBlockNonZero = 0;
            graphicsBlockDots = 0;
        }

        private void finishGraphicsBlock(String reason) {
            if (graphicsBlockExpected <= 0) return;
            tracePrinterCommand("graphics block #" + graphicsBlockIndex
                    + " " + graphicsBlockCommand
                    + " mode=" + graphicsBlockMode
                    + " expected=" + graphicsBlockExpected
                    + " bytes=" + graphicsBlockBytes
                    + " nonzero=" + graphicsBlockNonZero
                    + " dots=" + graphicsBlockDots
                    + " reason=" + reason);
            graphicsBlockExpected = 0;
            graphicsBlockBytes = 0;
            graphicsBlockNonZero = 0;
            graphicsBlockDots = 0;
            graphicsBlockCommand = "";
        }

        private boolean is24PinGraphicsMode(int mode) {
            return mode == 32 || mode == 33 || mode == 38 || mode == 39 || mode == 40
                    || (mode > 40);
        }

        private void applyDotDensity(int mode) {
            switch (mode) {
                case 0:
                    dpiX = 60;
                    dpiY = 72;
                    mode24p = false;
                    break;
                case 1:
                case 2:
                    dpiX = 120;
                    dpiY = 72;
                    mode24p = false;
                    break;
                case 3:
                    dpiX = 240;
                    dpiY = 72;
                    mode24p = false;
                    break;
                case 4:
                    dpiX = 80;
                    dpiY = 72;
                    mode24p = false;
                    break;
                case 5:
                    dpiX = 72;
                    dpiY = 72;
                    mode24p = false;
                    break;
                case 6:
                    dpiX = 90;
                    dpiY = 72;
                    mode24p = false;
                    break;
                case 7:
                    dpiX = 144;
                    dpiY = 72;
                    mode24p = false;
                    break;
                case 32:
                    dpiX = 60;
                    dpiY = 180;
                    mode24p = true;
                    break;
                case 33:
                    dpiX = 120;
                    dpiY = 180;
                    mode24p = true;
                    break;
                case 38:
                    dpiX = 90;
                    dpiY = 180;
                    mode24p = true;
                    break;
                case 39:
                    dpiX = 180;
                    dpiY = 180;
                    mode24p = true;
                    break;
                case 40:
                    dpiX = 360;
                    dpiY = 180;
                    mode24p = true;
                    break;
                default:
                    dpiX = 180;
                    dpiY = 180;
                    mode24p = true;
                    break;
            }
        }

        private void drawGraphicsByte(int value) {
            beginPrintIfNeeded();
            ensureCanvas();
            graphicsBlockBytes++;
            int byteValue = value & 0xFF;
            if (byteValue != 0) graphicsBlockNonZero++;
            graphicsBlockDots += Integer.bitCount(byteValue);
            float dotW = Math.max(0.55f, 72f / Math.max(1, dpiX));
            float dotH = Math.max(0.55f, 72f / Math.max(1, dpiY));
            int mask = 0x80;
            for (int bit = 0; bit < 8; bit++) {
                if ((value & mask) != 0) {
                    float px = x;
                    float py = y + (graphicsT * 8 + bit) * 72f / Math.max(1, dpiY);
                    if (px <= PDF_PAGE_WIDTH - RIGHT_MARGIN && py <= PDF_PAGE_HEIGHT - BOTTOM_MARGIN) {
                        pageCanvas.drawRect(px, py, px + dotW, py + dotH, dotPaint);
                        hasContent = true;
                    }
                }
                mask >>= 1;
            }

            graphicsT++;
            if (graphicsMode || !mode24p) {
                graphicsT = 0;
                x += 72f / Math.max(1, dpiX);
            } else if (graphicsT == 3) {
                graphicsT = 0;
                x += 72f / Math.max(1, dpiX);
            }

            dataRemaining--;
            if (dataRemaining <= 0) {
                finishGraphicsBlock("complete");
                state = STATE_IDLE;
                graphicsT = 0;
                if (graphicsMode) {
                    graphicsMode = false;
                } else {
                    x = LEFT_MARGIN;
                }
            }
        }

        private void writeTextByte(int value) {
            beginPrintIfNeeded();
            textBuffer.write(value);
            if (!dbcsMode && value < 0x80 && textBuffer.size() >= 96) {
                flushText();
            } else if (textBuffer.size() >= 192) {
                flushText();
            }
        }

        private void flushText() {
            if (textBuffer.size() == 0) return;
            beginPrintIfNeeded();
            ensureCanvas();
            String text = new String(textBuffer.toByteArray(), PRINTER_TEXT_CHARSET)
                    .replace('\u0000', ' ');
            textBuffer.reset();
            if (text.isEmpty()) return;
            for (int i = 0; i < text.length(); ) {
                int codePoint = text.codePointAt(i);
                i += Character.charCount(codePoint);
                if (codePoint == '\r') {
                    x = LEFT_MARGIN;
                    continue;
                }
                if (codePoint == '\n') {
                    x = LEFT_MARGIN;
                    advanceY(lineAdvance(lineSpaceRaw));
                    ensureCanvas();
                    continue;
                }
                drawTextGlyph(new String(Character.toChars(codePoint)), isWideCodePoint(codePoint));
            }
        }

        private void drawTextGlyph(String text, boolean wide) {
            configureTextPaint(wide);
            float advance = charAdvance(wide);
            if (x + advance > PDF_PAGE_WIDTH - RIGHT_MARGIN) {
                x = LEFT_MARGIN;
                advanceY(lineAdvance(lineSpaceRaw));
                ensureCanvas();
            }
            float baseline = y + textPaint.getTextSize();
            pageCanvas.drawText(text, x, baseline, textPaint);
            hasContent = true;
            x += advance;
        }

        private void configureTextPaint(boolean wide) {
            textPaint.setColor(Color.BLACK);
            textPaint.setUnderlineText(underline);
            textPaint.setFakeBoldText(bold);
            textPaint.setTypeface(Typeface.MONOSPACE);
            float size = wide ? 11.5f : 10.5f;
            if (doubleHeight) size *= 2f;
            textPaint.setTextSize(size);
            textPaint.setTextScaleX(doubleWidth ? 1.85f : 1f);
        }

        private float charAdvance(boolean wide) {
            float cpi = condensed ? 17.1f : (elite ? 12f : 10f);
            float advance = 72f / cpi;
            if (wide) advance *= 2f;
            if (doubleWidth) advance *= 2f;
            return advance;
        }

        private boolean isWideCodePoint(int codePoint) {
            Character.UnicodeScript script = Character.UnicodeScript.of(codePoint);
            return codePoint > 0xFF
                    || script == Character.UnicodeScript.HAN
                    || script == Character.UnicodeScript.HIRAGANA
                    || script == Character.UnicodeScript.KATAKANA
                    || script == Character.UnicodeScript.HANGUL;
        }

        private void beginPrintIfNeeded() {
            initialized = true;
            if (y > PDF_PAGE_HEIGHT - BOTTOM_MARGIN) {
                y = TOP_MARGIN;
            }
        }

        private void ensureCanvas() {
            if (document == null) {
                document = new PdfDocument();
            }
            if (page == null) {
                startPage();
            }
        }

        private void startPage() {
            pageNumber++;
            PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(
                    PDF_PAGE_WIDTH, PDF_PAGE_HEIGHT, pageNumber).create();
            page = document.startPage(info);
            pageCanvas = page.getCanvas();
            pageCanvas.drawColor(Color.WHITE);
        }

        private void finishPage() {
            if (document != null && page != null) {
                document.finishPage(page);
                page = null;
                pageCanvas = null;
            }
        }

        private void nextPage() {
            if (document == null) {
                y = TOP_MARGIN;
                x = LEFT_MARGIN;
                return;
            }
            finishPage();
            x = LEFT_MARGIN;
            y = TOP_MARGIN;
            startPage();
        }

        private void advanceY(float amount) {
            y += amount;
            if (y + textPaint.getTextSize() > PDF_PAGE_HEIGHT - BOTTOM_MARGIN) {
                nextPage();
            }
        }

        private float lineAdvance(int raw) {
            return raw * 72f / (mode24p ? 180f : 216f);
        }

        private void resetPrinterSettings() {
            state = STATE_IDLE;
            escCommand = 0;
            fsCommand = 0;
            paramRemaining = 0;
            paramCount = 0;
            dataRemaining = 0;
            skipRemaining = 0;
            finishRequested = false;
            printerStarted = false;
            graphicsMode = false;
            mode24p = false;
            dbcsMode = false;
            doubleWidth = false;
            doubleHeight = false;
            underline = false;
            bold = false;
            elite = false;
            condensed = false;
            graphicsT = 0;
            dpiX = 120;
            dpiY = 72;
            lineSpaceRaw = 30;
            graphicsBlockIndex = 0;
            graphicsBlockExpected = 0;
            graphicsBlockBytes = 0;
            graphicsBlockNonZero = 0;
            graphicsBlockDots = 0;
            graphicsBlockMode = 0;
            graphicsBlockCommand = "";
            x = LEFT_MARGIN;
            y = TOP_MARGIN;
            textBuffer.reset();
        }

        private void resetStrictLptState() {
            lptReset = false;
            lptStrobe = false;
            lptLineFeed = false;
            lptSelectPrinter = false;
            lptInitialized = false;
            lptSyncCount = 0;
            lptWidth = 0;
            lptHeight = 0;
            lptEscCommand = 0;
            lptDataRemaining = 0;
            lptDataState = STATE_IDLE;
            lptParamRemaining = 0;
            lptParamCount = 0;
            resetStrictLptPrintConfig();
        }

        private void resetStrictLptPrintConfig() {
            lptX = 0;
            lptY = 0;
            lptT = 0;
            lptScaleX = LPT_DEFAULT_X_SCALE;
            lptScaleY = LPT_DEFAULT_Y_SCALE;
            lptLeftMargin = 0;
            lptTopMargin = 0;
            lptMode24p = false;
            lptGraphicsMode = false;
            lptGraphicsDots = 0;
            lptDpiX = 0;
            lptDpiY = 0;
            lptLineSpace = 0;
            lptPageWidth = LPT_PAGE_WIDTH;
            lptPageHeight = LPT_PAGE_HEIGHT;
        }

        private void closeDocument() {
            try {
                finishPage();
            } catch (Exception ignored) {
            }
            if (document != null) {
                document.close();
                document = null;
            }
            page = null;
            pageCanvas = null;
            initialized = false;
        }
    }

    private static final class PrinterButton extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean printing;

        PrinterButton(Activity activity) {
            super(activity);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(dpF(1.3f));
            stroke.setColor(0xFF92A4B8);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(dpF(1.2f));
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setColor(0xFFDCE6F1);
        }

        void setPrinting(boolean printing) {
            if (this.printing == printing) return;
            this.printing = printing;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            RectF body = new RectF(w * 0.14f, h * 0.24f, w * 0.86f, h * 0.78f);
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(0xFF22303D);
            canvas.drawRoundRect(body, dpF(3), dpF(3), fill);
            canvas.drawRoundRect(body, dpF(3), dpF(3), stroke);

            RectF paper = new RectF(w * 0.28f, h * 0.12f, w * 0.72f, h * 0.42f);
            fill.setColor(0xFFE7EEF5);
            canvas.drawRoundRect(paper, dpF(1.5f), dpF(1.5f), fill);
            canvas.drawRoundRect(paper, dpF(1.5f), dpF(1.5f), stroke);
            line.setColor(0xFF52677A);
            canvas.drawLine(paper.left + w * 0.08f, paper.top + h * 0.11f,
                    paper.right - w * 0.08f, paper.top + h * 0.11f, line);
            canvas.drawLine(paper.left + w * 0.08f, paper.top + h * 0.20f,
                    paper.right - w * 0.14f, paper.top + h * 0.20f, line);

            RectF slot = new RectF(w * 0.25f, h * 0.54f, w * 0.75f, h * 0.64f);
            fill.setColor(0xFF0D141B);
            canvas.drawRoundRect(slot, dpF(1.2f), dpF(1.2f), fill);

            fill.setColor(printing ? 0xFF2EFF75 : 0xFF173C23);
            RectF lamp = new RectF(w * 0.68f, h * 0.39f, w * 0.77f, h * 0.49f);
            canvas.drawRoundRect(lamp, dpF(1), dpF(1), fill);
            canvas.drawRoundRect(lamp, dpF(1), dpF(1), stroke);
            line.setColor(0xFFDCE6F1);
        }

        private float dpF(float value) {
            return value * getResources().getDisplayMetrics().density;
        }
    }

    private static final class DiskLedView extends View {
        private static final long HOLD_MS = 100;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private long activeUntil;

        DiskLedView(Activity activity) {
            super(activity);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(dpF(1.4f));
            stroke.setColor(0xFF94A2B4);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(dpF(1.4f));
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setColor(0xFFDCE6F1);
        }

        void setActive(boolean active) {
            long now = SystemClock.uptimeMillis();
            if (active) {
                activeUntil = now + HOLD_MS;
            }
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            long now = SystemClock.uptimeMillis();
            boolean active = now < activeUntil;
            float w = getWidth();
            float h = getHeight();
            RectF body = new RectF(w * 0.13f, h * 0.18f, w * 0.87f, h * 0.82f);

            fill.setStyle(Paint.Style.FILL);
            fill.setColor(isPressed() ? 0xFFDBE5F0 : 0xFF1E2935);
            canvas.drawRoundRect(body, dpF(4), dpF(4), fill);
            canvas.drawRoundRect(body, dpF(4), dpF(4), stroke);

            RectF slot = new RectF(w * 0.24f, h * 0.31f, w * 0.72f, h * 0.40f);
            fill.setColor(isPressed() ? 0xFF3C4A56 : 0xFF0B1117);
            canvas.drawRoundRect(slot, dpF(1.4f), dpF(1.4f), fill);
            canvas.drawRoundRect(slot, dpF(1.4f), dpF(1.4f), line);

            RectF face = new RectF(w * 0.25f, h * 0.50f, w * 0.63f, h * 0.67f);
            fill.setColor(isPressed() ? 0xFFB7C5D3 : 0xFF9EADBA);
            canvas.drawRoundRect(face, dpF(1.5f), dpF(1.5f), fill);
            fill.setColor(isPressed() ? 0xFF2E3A45 : 0xFF18232D);
            canvas.drawRect(face.left + face.width() * 0.18f, face.top + face.height() * 0.35f,
                    face.right - face.width() * 0.18f, face.top + face.height() * 0.58f, fill);

            line.setStrokeWidth(dpF(1.1f));
            canvas.drawLine(w * 0.28f, h * 0.74f, w * 0.62f, h * 0.74f, line);
            line.setStrokeWidth(dpF(1.4f));

            float lampSize = Math.min(w, h) * 0.15f;
            float cx = w * 0.74f;
            float cy = h * 0.62f;
            RectF lamp = new RectF(cx - lampSize * 0.5f, cy - lampSize * 0.5f,
                    cx + lampSize * 0.5f, cy + lampSize * 0.5f);
            if (active) {
                RectF glow = new RectF(lamp);
                glow.inset(-lampSize * 0.45f, -lampSize * 0.45f);
                fill.setColor(0x553BFF88);
                canvas.drawRoundRect(glow, dpF(2), dpF(2), fill);
            }
            fill.setColor(active ? 0xFF2EFF75 : 0xFF173C23);
            canvas.drawRoundRect(lamp, dpF(0.8f), dpF(0.8f), fill);
            canvas.drawRoundRect(lamp, dpF(0.8f), dpF(0.8f), stroke);
        }

        private float dpF(float value) {
            return value * getResources().getDisplayMetrics().density;
        }
    }

    private static final class KeySpec {
        final String label;
        final int usage;
        final float weight;

        KeySpec(String label, int usage) {
            this(label, usage, 1f);
        }

        KeySpec(String label, int usage, float weight) {
            this.label = label;
            this.usage = usage;
            this.weight = weight;
        }
    }

    private static final class KeyboardRow {
        final int count;
        final float leftInset;
        final float rightInset;

        KeyboardRow(int count) {
            this(count, 0f, 0f);
        }

        KeyboardRow(int count, float leftInset, float rightInset) {
            this.count = count;
            this.leftInset = leftInset;
            this.rightInset = rightInset;
        }
    }

    private static final KeySpec[] BBK_KEYS = {
            new KeySpec("Esc", 0x29, 1.25f),
            new KeySpec("F1", 0x3A), new KeySpec("F2", 0x3B),
            new KeySpec("F3", 0x3C), new KeySpec("F4", 0x3D),
            new KeySpec("F5", 0x3E), new KeySpec("F6", 0x3F),
            new KeySpec("F7", 0x40), new KeySpec("F8", 0x41),
            new KeySpec("F9", 0x42), new KeySpec("F10", 0x43),
            new KeySpec("F11", 0x44), new KeySpec("F12", 0x45),
            new KeySpec("Brk", 0x48, 1.15f),

            new KeySpec("`", 0x35), new KeySpec("1", 0x1E),
            new KeySpec("2", 0x1F), new KeySpec("3", 0x20),
            new KeySpec("4", 0x21), new KeySpec("5", 0x22),
            new KeySpec("6", 0x23), new KeySpec("7", 0x24),
            new KeySpec("8", 0x25), new KeySpec("9", 0x26),
            new KeySpec("0", 0x27), new KeySpec("-", 0x2D),
            new KeySpec("=", 0x2E), new KeySpec("Bksp", 0x2A, 1.55f),

            new KeySpec("Tab", 0x2B, 1.35f), new KeySpec("Q", 0x14),
            new KeySpec("W", 0x1A), new KeySpec("E", 0x08),
            new KeySpec("R", 0x15), new KeySpec("T", 0x17),
            new KeySpec("Y", 0x1C), new KeySpec("U", 0x18),
            new KeySpec("I", 0x0C), new KeySpec("O", 0x12),
            new KeySpec("P", 0x13), new KeySpec("[", 0x2F),
            new KeySpec("]", 0x30), new KeySpec("\\", 0x31, 1.15f),

            new KeySpec("Caps", 0x39, 1.45f), new KeySpec("A", 0x04),
            new KeySpec("S", 0x16), new KeySpec("D", 0x07),
            new KeySpec("F", 0x09), new KeySpec("G", 0x0A),
            new KeySpec("H", 0x0B), new KeySpec("J", 0x0D),
            new KeySpec("K", 0x0E), new KeySpec("L", 0x0F),
            new KeySpec(";", 0x33), new KeySpec("'", 0x34),
            new KeySpec("Enter", 0x28, 1.75f),

            new KeySpec("Shift", 0xE1, 1.75f), new KeySpec("Z", 0x1D),
            new KeySpec("X", 0x1B), new KeySpec("C", 0x06),
            new KeySpec("V", 0x19), new KeySpec("B", 0x05),
            new KeySpec("N", 0x11), new KeySpec("M", 0x10),
            new KeySpec(",", 0x36), new KeySpec(".", 0x37),
            new KeySpec("/", 0x38), new KeySpec("Shift", 0xE5, 1.75f),

            new KeySpec("Ctrl", 0xE0, 1.25f), new KeySpec("Alt", 0xE2, 1.15f),
            new KeySpec("Space", 0x2C, 3.0f), new KeySpec("Ins", 0x49),
            new KeySpec("Home", 0x4A), new KeySpec("PgUp", 0x4B),
            new KeySpec("Del", 0x4C), new KeySpec("End", 0x4D),
            new KeySpec("PgDn", 0x4E), new KeySpec("←", 0x50),
            new KeySpec("↓", 0x51), new KeySpec("↑", 0x52),
            new KeySpec("→", 0x4F),

            new KeySpec("Num", 0x53, 1.25f), new KeySpec("N/", 0x54),
            new KeySpec("N*", 0x55), new KeySpec("N-", 0x56),
            new KeySpec("N7", 0x5F), new KeySpec("N8", 0x60),
            new KeySpec("N9", 0x61), new KeySpec("N+", 0x57),

            new KeySpec("N4", 0x5C), new KeySpec("N5", 0x5D),
            new KeySpec("N6", 0x5E), new KeySpec("N1", 0x59),
            new KeySpec("N2", 0x5A), new KeySpec("N3", 0x5B),
            new KeySpec("N0", 0x62), new KeySpec("N.", 0x63),
            new KeySpec("NEnt", 0x58, 1.35f)
    };

    private static final KeySpec[] SB2K_KEYS = {
            new KeySpec("Esc", 0x29, 1.25f),
            new KeySpec("F1", 0x3A), new KeySpec("F2", 0x3B),
            new KeySpec("F3", 0x3C), new KeySpec("F4", 0x3D),
            new KeySpec("F5", 0x3E), new KeySpec("F6", 0x3F),
            new KeySpec("F7", 0x40), new KeySpec("F8", 0x41),
            new KeySpec("F9", 0x42), new KeySpec("F10", 0x43),
            new KeySpec("F11", 0x44), new KeySpec("F12", 0x45),

            new KeySpec("`", 0x35), new KeySpec("1", 0x1E),
            new KeySpec("2", 0x1F), new KeySpec("3", 0x20),
            new KeySpec("4", 0x21), new KeySpec("5", 0x22),
            new KeySpec("6", 0x23), new KeySpec("7", 0x24),
            new KeySpec("8", 0x25), new KeySpec("9", 0x26),
            new KeySpec("0", 0x27), new KeySpec("-", 0x2D),
            new KeySpec("=", 0x2E), new KeySpec("Bksp", 0x2A, 1.55f),

            new KeySpec("Tab", 0x2B, 1.35f), new KeySpec("Q", 0x14),
            new KeySpec("W", 0x1A), new KeySpec("E", 0x08),
            new KeySpec("R", 0x15), new KeySpec("T", 0x17),
            new KeySpec("Y", 0x1C), new KeySpec("U", 0x18),
            new KeySpec("I", 0x0C), new KeySpec("O", 0x12),
            new KeySpec("P", 0x13), new KeySpec("[", 0x2F),
            new KeySpec("]", 0x30), new KeySpec("\\", 0x31, 1.15f),

            new KeySpec("Caps", 0x39, 1.45f), new KeySpec("A", 0x04),
            new KeySpec("S", 0x16), new KeySpec("D", 0x07),
            new KeySpec("F", 0x09), new KeySpec("G", 0x0A),
            new KeySpec("H", 0x0B), new KeySpec("J", 0x0D),
            new KeySpec("K", 0x0E), new KeySpec("L", 0x0F),
            new KeySpec(";", 0x33), new KeySpec("'", 0x34),
            new KeySpec("Enter", 0x28, 1.75f),

            new KeySpec("Shift", 0xE1, 1.75f), new KeySpec("Z", 0x1D),
            new KeySpec("X", 0x1B), new KeySpec("C", 0x06),
            new KeySpec("V", 0x19), new KeySpec("B", 0x05),
            new KeySpec("N", 0x11), new KeySpec("M", 0x10),
            new KeySpec(",", 0x36), new KeySpec(".", 0x37),
            new KeySpec("/", 0x38), new KeySpec("Shift", 0xE5, 1.75f),

            new KeySpec("Ctrl", 0xE0, 1.25f), new KeySpec("Alt", 0xE2, 1.15f),
            new KeySpec("Space", 0x2C, 3.0f), new KeySpec("Ins", 0x49),
            new KeySpec("Home", 0x4A), new KeySpec("PgUp", 0x4B),
            new KeySpec("Del", 0x4C), new KeySpec("End", 0x4D),
            new KeySpec("PgDn", 0x4E), new KeySpec("←", 0x50),
            new KeySpec("↓", 0x51), new KeySpec("↑", 0x52),
            new KeySpec("→", 0x4F)
    };

    private static final KeySpec[] YUXING_KEYS = {
            new KeySpec("Esc", 0x29, 1.15f),
            new KeySpec("F1", 0x3A), new KeySpec("F2", 0x3B),
            new KeySpec("F3", 0x3C), new KeySpec("F4", 0x3D),
            new KeySpec("F5", 0x3E), new KeySpec("F6", 0x3F),
            new KeySpec("F7", 0x40), new KeySpec("F8", 0x41),
            new KeySpec("F9", 0x42), new KeySpec("F10", 0x43),
            new KeySpec("F11", 0x44), new KeySpec("F12", 0x45),
            new KeySpec("电脑", YUXING_KEY_COMPUTER, 1.35f),

            new KeySpec("`", 0x35), new KeySpec("1", 0x1E),
            new KeySpec("2", 0x1F), new KeySpec("3", 0x20),
            new KeySpec("4", 0x21), new KeySpec("5", 0x22),
            new KeySpec("6", 0x23), new KeySpec("7", 0x24),
            new KeySpec("8", 0x25), new KeySpec("9", 0x26),
            new KeySpec("0", 0x27), new KeySpec("-", 0x2D),
            new KeySpec("=", 0x2E), new KeySpec("Bksp", 0x2A, 1.45f),

            new KeySpec("Tab", 0x2B, 1.25f), new KeySpec("Q", 0x14),
            new KeySpec("W", 0x1A), new KeySpec("E", 0x08),
            new KeySpec("R", 0x15), new KeySpec("T", 0x17),
            new KeySpec("Y", 0x1C), new KeySpec("U", 0x18),
            new KeySpec("I", 0x0C), new KeySpec("O", 0x12),
            new KeySpec("P", 0x13), new KeySpec("[", 0x2F),
            new KeySpec("]", 0x30), new KeySpec("\\", 0x31, 1.1f),

            new KeySpec("Caps", 0x39, 1.35f), new KeySpec("A", 0x04),
            new KeySpec("S", 0x16), new KeySpec("D", 0x07),
            new KeySpec("F", 0x09), new KeySpec("G", 0x0A),
            new KeySpec("H", 0x0B), new KeySpec("J", 0x0D),
            new KeySpec("K", 0x0E), new KeySpec("L", 0x0F),
            new KeySpec(";", 0x33), new KeySpec("'", 0x34),
            new KeySpec("Enter", 0x28, 1.65f),

            new KeySpec("Shift", 0xE1, 1.65f), new KeySpec("Z", 0x1D),
            new KeySpec("X", 0x1B), new KeySpec("C", 0x06),
            new KeySpec("V", 0x19), new KeySpec("B", 0x05),
            new KeySpec("N", 0x11), new KeySpec("M", 0x10),
            new KeySpec(",", 0x36), new KeySpec(".", 0x37),
            new KeySpec("/", 0x38), new KeySpec("Shift", 0xE5, 1.65f),

            new KeySpec("Ctrl", 0xE0, 1.15f), new KeySpec("Alt", 0xE2, 1.05f),
            new KeySpec("Win", 0xE3, 1.05f), new KeySpec("Space", 0x2C, 2.6f),
            new KeySpec("App", 0x65, 1.05f), new KeySpec("RWin", 0xE7, 1.05f),
            new KeySpec("Ins", 0x49), new KeySpec("Home", 0x4A),
            new KeySpec("PgUp", 0x4B), new KeySpec("Del", 0x4C),
            new KeySpec("End", 0x4D), new KeySpec("PgDn", 0x4E),
            new KeySpec("Scr", 0x47),

            new KeySpec("退出", YUXING_KEY_MENU_EXIT, 1.15f),
            new KeySpec("帮助", YUXING_KEY_HELP, 1.15f),
            new KeySpec("Sys", 0x46), new KeySpec("Pause", 0x48),
            new KeySpec("←", 0x50), new KeySpec("↓", 0x51),
            new KeySpec("↑", 0x52), new KeySpec("→", 0x4F),
            new KeySpec("Num", 0x53, 1.15f), new KeySpec("N/", 0x54),
            new KeySpec("N*", 0x55), new KeySpec("N-", 0x56),
            new KeySpec("N7", 0x5F),

            new KeySpec("N8", 0x60), new KeySpec("N9", 0x61),
            new KeySpec("N+", 0x57), new KeySpec("N4", 0x5C),
            new KeySpec("N5", 0x5D), new KeySpec("N6", 0x5E),
            new KeySpec("N1", 0x59), new KeySpec("N2", 0x5A),
            new KeySpec("N3", 0x5B), new KeySpec("N0", 0x62),
            new KeySpec("N.", 0x63), new KeySpec("NEnt", 0x58, 1.25f)
    };

    private static final KeyboardRow[] BBK_KEY_ROWS = {
            new KeyboardRow(14),
            new KeyboardRow(14),
            new KeyboardRow(14),
            new KeyboardRow(13),
            new KeyboardRow(12, 0.025f, 0.025f),
            new KeyboardRow(13),
            new KeyboardRow(8, 0.12f, 0.12f),
            new KeyboardRow(9, 0.08f, 0.08f)
    };

    private static final KeyboardRow[] SB2K_KEY_ROWS = {
            new KeyboardRow(13),
            new KeyboardRow(14),
            new KeyboardRow(14),
            new KeyboardRow(13),
            new KeyboardRow(12, 0.025f, 0.025f),
            new KeyboardRow(13)
    };

    private static final KeyboardRow[] YUXING_KEY_ROWS = {
            new KeyboardRow(14),
            new KeyboardRow(14),
            new KeyboardRow(14),
            new KeyboardRow(13),
            new KeyboardRow(12, 0.025f, 0.025f),
            new KeyboardRow(13),
            new KeyboardRow(13),
            new KeyboardRow(12, 0.04f, 0.04f)
    };

    private static final int MAX_KEY_COUNT = Math.max(
            Math.max(BBK_KEYS.length, SB2K_KEYS.length), YUXING_KEYS.length);

    private final class GamepadView extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF rect = new RectF();
        private final RectF[] keyRects;
        private final boolean[] activeKeys = new boolean[256];
        private final boolean[] hardwareKeys = new boolean[256];
        private int activeMask;
        private int mode = MODE_KEYBOARD;
        private int safeBottom;
        private boolean leftMouseDown;
        private boolean middleMouseDown;
        private boolean rightMouseDown;

        GamepadView(Activity activity) {
            super(activity);
            keyRects = new RectF[MAX_KEY_COUNT];
            for (int i = 0; i < keyRects.length; i++) {
                keyRects[i] = new RectF();
            }
            setBackgroundColor(0xF00B0F12);
            setHapticFeedbackEnabled(true);
            stroke.setColor(0xFF777F8C);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(dp(2));
            text.setColor(Color.WHITE);
            text.setTextAlign(Paint.Align.CENTER);
            text.setFakeBoldText(true);
        }

        void setMode(int mode) {
            this.mode = mode;
            releaseKeys();
            invalidate();
        }

        void setSafeBottom(int safeBottom) {
            this.safeBottom = Math.max(0, safeBottom);
            invalidate();
        }

        void setMask(int mask) {
            activeMask = mask;
            invalidate();
        }

        void setHardwareKey(int usage, boolean pressed) {
            if (usage >= 0 && usage < hardwareKeys.length) {
                hardwareKeys[usage] = pressed;
                invalidate();
            }
        }

        void releaseKeys() {
            for (int i = 0; i < activeKeys.length; i++) {
                if (activeKeys[i]) nativeSetKey(i, false);
                activeKeys[i] = false;
            }
            leftMouseDown = false;
            middleMouseDown = false;
            rightMouseDown = false;
            setMouseButton(MOUSE_LEFT, false);
            setMouseButton(MOUSE_MIDDLE, false);
            setMouseButton(MOUSE_RIGHT, false);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (mode == MODE_KEYBOARD) {
                drawKeyboard(canvas);
                return;
            }
            if (mode == MODE_MOUSE) {
                drawMousePad(canvas);
                return;
            }

            float w = getWidth();
            float h = usableHeight();
            float size = controlSize(w, h);
            float dpadCx = w * 0.23f;
            float dpadCy = h * 0.52f;
            float menuY = h * 0.78f;
            float actionRadius = size * 0.76f;

            drawDpad(canvas, dpadCx, dpadCy, size);

            drawPill(canvas, w * 0.43f, menuY, size * 1.22f, size * 0.50f,
                    JOY_SELECT, "Select");
            drawPill(canvas, w * 0.57f, menuY, size * 1.22f, size * 0.50f,
                    JOY_START, "Start");

            drawRoundButton(canvas, w * 0.74f, h * 0.58f, actionRadius, JOY_B, "B");
            drawRoundButton(canvas, w * 0.86f, h * 0.44f, actionRadius, JOY_A, "A");
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (mode == MODE_KEYBOARD) {
                return handleKeyboardTouch(event);
            }
            if (mode == MODE_MOUSE) {
                return handlePanelMouseTouch(event);
            }

            int action = event.getActionMasked();
            int skipIndex = action == MotionEvent.ACTION_POINTER_UP ? event.getActionIndex() : -1;
            int mask = 0;
            if (action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL) {
                for (int i = 0; i < event.getPointerCount(); i++) {
                    if (i != skipIndex) {
                        mask |= hitTest(event.getX(i), event.getY(i));
                    }
                }
            }
            setPanelJoypadMask(mask);
            return true;
        }

        private boolean handleKeyboardTouch(MotionEvent event) {
            int action = event.getActionMasked();
            int skipIndex = action == MotionEvent.ACTION_POINTER_UP ? event.getActionIndex() : -1;
            boolean[] next = new boolean[256];
            if (action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL) {
                for (int i = 0; i < event.getPointerCount(); i++) {
                    if (i == skipIndex) continue;
                    int usage = keyAt(event.getX(i), event.getY(i));
                    if (usage >= 0 && usage < next.length) next[usage] = true;
                }
            }
            boolean pressedNewKey = false;
            for (int i = 0; i < activeKeys.length; i++) {
                if (activeKeys[i] != next[i]) {
                    if (!activeKeys[i] && next[i]) pressedNewKey = true;
                    nativeSetKey(i, next[i]);
                    activeKeys[i] = next[i];
                }
            }
            if (pressedNewKey) {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            }
            invalidate();
            return true;
        }

        private boolean handlePanelMouseTouch(MotionEvent event) {
            float h = usableHeight();
            int action = event.getActionMasked();
            float x = event.getX(0);
            float y = event.getY(0);
            boolean inButtonRow = y > h * 0.76f;
            if (action == MotionEvent.ACTION_DOWN && inButtonRow) {
                if (x < getWidth() * 0.34f) {
                    leftMouseDown = true;
                    setMouseButton(MOUSE_LEFT, true);
                } else if (x < getWidth() * 0.66f) {
                    middleMouseDown = true;
                    setMouseButton(MOUSE_MIDDLE, true);
                } else {
                    rightMouseDown = true;
                    setMouseButton(MOUSE_RIGHT, true);
                }
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                invalidate();
                return true;
            }
            if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)
                    && (leftMouseDown || middleMouseDown || rightMouseDown)) {
                leftMouseDown = false;
                middleMouseDown = false;
                rightMouseDown = false;
                setMouseButton(MOUSE_LEFT, false);
                setMouseButton(MOUSE_MIDDLE, false);
                setMouseButton(MOUSE_RIGHT, false);
                invalidate();
                return true;
            }
            return handleMouseTouch(event, 1.35f);
        }

        private void drawKeyboard(Canvas canvas) {
            KeySpec[] keys = keyboardSpecs();
            KeyboardRow[] rows = keyboardRows();
            float w = getWidth();
            float h = usableHeight();
            float gap = Math.max(dp(3), w * 0.006f);
            float keyH = (h - gap * (rows.length + 1f)) / (rows.length + 0.5f);

            layoutKeyboardRows(keys, rows, w, keyH, gap);

            for (int i = 0; i < keys.length; i++) {
                KeySpec key = keys[i];
                RectF r = keyRects[i];
                boolean active = activeKeys[key.usage] || hardwareKeys[key.usage];
                fill.setColor(active ? 0xFFE8EDF2 : 0xFF303741);
                canvas.drawRoundRect(r, dp(5), dp(5), fill);
                canvas.drawRoundRect(r, dp(5), dp(5), stroke);
                text.setColor(active ? 0xFF15191F : Color.WHITE);
                drawKeyLabel(canvas, r, key.label);
            }
            text.setColor(Color.WHITE);
        }

        private KeyboardRow[] keyboardRows() {
            if (isYuxingDevice(currentDevice)) return YUXING_KEY_ROWS;
            return currentDevice.machine == MACHINE_SB2K ? SB2K_KEY_ROWS : BBK_KEY_ROWS;
        }

        private void layoutKeyboardRows(KeySpec[] keys, KeyboardRow[] rows,
                                        float w, float keyH, float gap) {
            float y = gap;
            int index = 0;
            for (KeyboardRow row : rows) {
                float x = gap + w * row.leftInset;
                float width = w - gap * 2f - w * (row.leftInset + row.rightInset);
                index = layoutRow(keys, index, x, y, width, keyH, gap, row.count);
                y += keyH + gap;
            }
            while (index < keys.length) {
                keyRects[index].setEmpty();
                index++;
            }
        }

        private int layoutRow(KeySpec[] keys, int start, float x, float y, float width, float height,
                              float gap, int count) {
            int end = Math.min(keys.length, start + count);
            int actualCount = end - start;
            if (actualCount <= 0) return end;

            float units = 0f;
            for (int i = start; i < end; i++) units += keys[i].weight;
            float unitW = (width - gap * (actualCount - 1)) / units;
            float cx = x;
            for (int i = start; i < end; i++) {
                KeySpec key = keys[i];
                float kw = unitW * key.weight;
                keyRects[i].set(cx, y, cx + kw, y + height);
                cx += kw + gap;
            }
            return end;
        }

        private void drawKeyLabel(Canvas canvas, RectF keyRect, String label) {
            float size = Math.min(18f, keyRect.height() * 0.36f);
            float available = Math.max(1f, keyRect.width() - dp(4));
            text.setTextSize(size);
            float measured = text.measureText(label);
            if (measured > available) {
                size = Math.max(7f, size * available / measured);
            }
            drawLabel(canvas, keyRect.centerX(), keyRect.centerY(), size, label);
        }

        private int keyAt(float x, float y) {
            KeySpec[] keys = keyboardSpecs();
            for (int i = 0; i < keys.length; i++) {
                if (keyRects[i].contains(x, y)) return keys[i].usage;
            }
            return -1;
        }

        private void drawMousePad(Canvas canvas) {
            float w = getWidth();
            float h = usableHeight();
            rect.set(dp(14), dp(12), w - dp(14), h * 0.70f);
            fill.setColor(0xFF202831);
            canvas.drawRoundRect(rect, dp(8), dp(8), fill);
            canvas.drawRoundRect(rect, dp(8), dp(8), stroke);
            drawLabel(canvas, rect.centerX(), rect.centerY(), Math.min(22f, rect.height() * 0.18f), "Touch");

            float buttonTop = h * 0.76f;
            float buttonBottom = h - dp(14);
            float gap = dp(8);
            float left = dp(18);
            float right = w - dp(18);
            float buttonW = (right - left - gap * 2f) / 3f;

            rect.set(left, buttonTop, left + buttonW, buttonBottom);
            fill.setColor(leftMouseDown || (mouseButtons & MOUSE_LEFT) != 0 ? 0xFF55A7FF : 0xFF363C45);
            canvas.drawRoundRect(rect, dp(6), dp(6), fill);
            canvas.drawRoundRect(rect, dp(6), dp(6), stroke);
            drawLabel(canvas, rect.centerX(), rect.centerY(), Math.min(18f, rect.height() * 0.40f), "L");

            rect.set(left + buttonW + gap, buttonTop, left + buttonW * 2f + gap, buttonBottom);
            fill.setColor(middleMouseDown ? 0xFF55A7FF : 0xFF363C45);
            canvas.drawRoundRect(rect, dp(6), dp(6), fill);
            canvas.drawRoundRect(rect, dp(6), dp(6), stroke);
            drawLabel(canvas, rect.centerX(), rect.centerY(), Math.min(18f, rect.height() * 0.40f), "M");

            rect.set(left + buttonW * 2f + gap * 2f, buttonTop, right, buttonBottom);
            fill.setColor(rightMouseDown ? 0xFF55A7FF : 0xFF363C45);
            canvas.drawRoundRect(rect, dp(6), dp(6), fill);
            canvas.drawRoundRect(rect, dp(6), dp(6), stroke);
            drawLabel(canvas, rect.centerX(), rect.centerY(), Math.min(18f, rect.height() * 0.40f), "R");
        }

        private int hitTest(float x, float y) {
            float w = getWidth();
            float h = usableHeight();
            float size = controlSize(w, h);
            float dpadCx = w * 0.23f;
            float dpadCy = h * 0.52f;
            float menuY = h * 0.78f;
            float actionRadius = size * 0.76f;

            if (rectHit(x, y, dpadCx, dpadCy - size, size * 1.08f, size * 0.86f)) return JOY_UP;
            if (rectHit(x, y, dpadCx, dpadCy + size, size * 1.08f, size * 0.86f)) return JOY_DOWN;
            if (rectHit(x, y, dpadCx - size, dpadCy, size * 1.08f, size * 0.86f)) return JOY_LEFT;
            if (rectHit(x, y, dpadCx + size, dpadCy, size * 1.08f, size * 0.86f)) return JOY_RIGHT;
            if (rectHit(x, y, w * 0.43f, menuY, size * 1.22f, size * 0.50f)) {
                return JOY_SELECT;
            }
            if (rectHit(x, y, w * 0.57f, menuY, size * 1.22f, size * 0.50f)) {
                return JOY_START;
            }
            if (circleHit(x, y, w * 0.74f, h * 0.58f, actionRadius)) {
                return JOY_B;
            }
            if (circleHit(x, y, w * 0.86f, h * 0.44f, actionRadius)) {
                return JOY_A;
            }
            return 0;
        }

        private float usableHeight() {
            return Math.max(dp(96), getHeight() - safeBottom);
        }

        private float controlSize(float w, float h) {
            return Math.min(h * 0.24f, w * 0.125f);
        }

        private boolean circleHit(float x, float y, float cx, float cy, float r) {
            float dx = x - cx;
            float dy = y - cy;
            return dx * dx + dy * dy <= r * r;
        }

        private boolean rectHit(float x, float y, float cx, float cy, float width, float height) {
            return x >= cx - width * 0.5f && x <= cx + width * 0.5f
                    && y >= cy - height * 0.5f && y <= cy + height * 0.5f;
        }

        private void drawPill(Canvas canvas, float cx, float cy, float width, float height,
                              int bit, String label) {
            fill.setColor((activeMask & bit) != 0 ? 0xFF55A7FF : 0xFF363C45);
            rect.set(cx - width * 0.5f, cy - height * 0.5f,
                    cx + width * 0.5f, cy + height * 0.5f);
            canvas.drawRoundRect(rect, height * 0.28f, height * 0.28f, fill);
            canvas.drawRoundRect(rect, height * 0.28f, height * 0.28f, stroke);
            drawLabel(canvas, cx, cy, Math.min(22f, height * 0.42f), label);
        }

        private void drawRoundButton(Canvas canvas, float cx, float cy, float radius,
                                     int bit, String label) {
            fill.setColor((activeMask & bit) != 0 ? 0xFFFF7A59 : 0xFF555D68);
            canvas.drawCircle(cx, cy, radius, fill);
            canvas.drawCircle(cx, cy, radius, stroke);
            drawLabel(canvas, cx, cy, radius * 0.58f, label);
        }

        private void drawDpad(Canvas canvas, float cx, float cy, float size) {
            float armWidth = size * 0.78f;
            float armHeight = size * 0.68f;
            drawDpadArm(canvas, cx, cy - size, armWidth, armHeight, JOY_UP, 0);
            drawDpadArm(canvas, cx, cy + size, armWidth, armHeight, JOY_DOWN, 1);
            drawDpadArm(canvas, cx - size, cy, armWidth, armHeight, JOY_LEFT, 2);
            drawDpadArm(canvas, cx + size, cy, armWidth, armHeight, JOY_RIGHT, 3);
            fill.setColor(0xFF2B3037);
            rect.set(cx - armHeight * 0.52f, cy - armHeight * 0.52f,
                    cx + armHeight * 0.52f, cy + armHeight * 0.52f);
            canvas.drawRoundRect(rect, armHeight * 0.20f, armHeight * 0.20f, fill);
            canvas.drawRoundRect(rect, armHeight * 0.20f, armHeight * 0.20f, stroke);
        }

        private void drawDpadArm(Canvas canvas, float cx, float cy, float width, float height,
                                 int bit, int direction) {
            fill.setColor((activeMask & bit) != 0 ? 0xFF55A7FF : 0xFF414852);
            rect.set(cx - width * 0.5f, cy - height * 0.5f,
                    cx + width * 0.5f, cy + height * 0.5f);
            canvas.drawRoundRect(rect, height * 0.24f, height * 0.24f, fill);
            canvas.drawRoundRect(rect, height * 0.24f, height * 0.24f, stroke);
            drawArrow(canvas, cx, cy, height * 0.24f, direction);
        }

        private void drawArrow(Canvas canvas, float cx, float cy, float size, int direction) {
            fill.setColor(Color.WHITE);
            path.reset();
            if (direction == 0) {
                path.moveTo(cx, cy - size);
                path.lineTo(cx - size, cy + size * 0.72f);
                path.lineTo(cx + size, cy + size * 0.72f);
            } else if (direction == 1) {
                path.moveTo(cx, cy + size);
                path.lineTo(cx - size, cy - size * 0.72f);
                path.lineTo(cx + size, cy - size * 0.72f);
            } else if (direction == 2) {
                path.moveTo(cx - size, cy);
                path.lineTo(cx + size * 0.72f, cy - size);
                path.lineTo(cx + size * 0.72f, cy + size);
            } else {
                path.moveTo(cx + size, cy);
                path.lineTo(cx - size * 0.72f, cy - size);
                path.lineTo(cx - size * 0.72f, cy + size);
            }
            path.close();
            canvas.drawPath(path, fill);
        }

        private void drawLabel(Canvas canvas, float cx, float cy, float textSize, String label) {
            text.setTextSize(textSize);
            Paint.FontMetrics fm = text.getFontMetrics();
            canvas.drawText(label, cx, cy - (fm.ascent + fm.descent) * 0.5f, text);
        }
    }
}
