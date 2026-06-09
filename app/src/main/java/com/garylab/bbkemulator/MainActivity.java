package com.garylab.bbkemulator;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.AssetManager;
import android.content.res.Configuration;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.pdf.PdfDocument;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaMuxer;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.provider.OpenableColumns;
import android.provider.DocumentsContract;
import android.provider.Settings;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextPaint;
import android.text.TextWatcher;
import android.text.method.LinkMovementMethod;
import android.text.util.Linkify;
import android.util.Base64;
import android.util.Log;
import android.view.Choreographer;
import android.view.Display;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.CheckBox;
import android.widget.VideoView;

import java.io.File;
import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.security.MessageDigest;
import java.security.KeyStore;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.json.JSONArray;
import org.json.JSONObject;

public final class MainActivity extends Activity {
    private static final int REQUEST_OPEN_DISK = 1002;
    private static final int REQUEST_EXPORT_DEBUG_LOG = 1003;
    private static final int REQUEST_MANAGE_STORAGE = 1004;
    private static final int REQUEST_LEGACY_STORAGE = 1005;
    private static final int REQUEST_APU_NSF_SCAN_TREE = 1006;
    private static final int REQUEST_8BIT_MEDIA = 1007;
    private static final int REQUEST_GRA_IMAGE = 1008;
    private static final int REQUEST_LPC_LAB_WAV = 1009;
    private static final long RENDER_DELAY_MS = 20;
    private static final long EMULATION_FRAME_NS = 20_000_000L;
    private static final float SB2K_REQUESTED_FRAME_RATE = 50f;
    private static final float YUXING_REQUESTED_FRAME_RATE = 50f;
    private static final int MACHINE_BBK = 0;
    private static final int MACHINE_SB2K = 1;
    private static final int MACHINE_YUXING_98 = 2;
    private static final int MACHINE_YUXING_VCD_PLAYER = 3;
    private static final int MACHINE_BBK5980 = 4;
    private static final int AUDIO_SOURCE_APU = 0;
    private static final int AUDIO_SOURCE_LPC = 1;
    private static final int AUDIO_SOURCE_DAC = 2;
    private static final int HOME_ICONS_PER_PAGE = 6;
    private static final int HOME_ICON_COLUMNS = 3;
    private static final long SB2K_AUDIO_PREROLL_MS = 180;
    private static final long SB2K_AUDIO_PREROLL_POLL_MS = 5;
    private static final String TAG_AUDIO = "BBKAudio";
    private static final String TAG_BBK5980 = "BBK5980";
    private static final String APP_PUBLIC_ROOT = "6502-Emulator";
    private static final String EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents";
    private static final String USER_DISK_ROOT = "user-disks";
    private static final String USER_CUSTOM_IMAGE_FOLDER = "USERIMG";
    private static final String DEBUG_LOG_DIR = "debug-logs";
    private static final String DEBUG_LOG_FILE = "bbk-debug.log";
    private static final String BASIC_LOG_FILE = "6502-basic.log";
    private static final String SCREENSHOT_DIR = "screenshot";
    private static final String SCREEN_RECORDING_DIR = "screen recording";
    private static final String PRINT_DIR = "Print";
    private static final String EIGHT_BIT_MEDIA_DIR = "8bit-media";
    private static final String APU_EXPORT_DIR = "WAV";
    private static final String LPC_LAB_DIR = "LPC Lab";
    private static final long DEBUG_LOG_MAX_BYTES = 4L * 1024L * 1024L;
    private static final long BASIC_LOG_MAX_BYTES = 1024L * 1024L;
    private static final int PRINTER_EVENT_DATA = 1;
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
    private static final int APU_NES_MAX_BYTES = 8 * 1024 * 1024;
    private static final int APU_BBK_INDEX_MAX_TRACKS = 96;
    private static final int APU_NES_ANALYSIS_MAX_SITES = 8;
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
    private static final String APU_SCAN_CACHE_FILE = "apu-player-v12.json";
    private static final String APU_PREFS = "apu-player";
    private static final String APU_SELECTED_NSF_TREE_URI = "selected_nsf_tree_uri";
    private static final String APU_SELECTED_NSF_TREE_PATH = "selected_nsf_tree_path";
    private static final String APU_SELECTED_NSF_TREE_PATHS = "selected_nsf_tree_paths";
    private static final String APU_KIND_NSF = "nsf";
    private static final String APU_KIND_NES = "nes";
    private static final String APU_KIND_BBK_IMG = "bbk-img";
    private static final String APU_CATEGORY_BBK_PLAYABLE = "BBK音乐";
    private static final String APU_CATEGORY_BBK_INDEX = "BBK索引失败";
    private static final String APU_CATEGORY_NSF = "NSF 音乐文件";
    private static final String MEDIA_MIME_AVC = "video/avc";
    private static final String MEDIA_MIME_AAC = "audio/mp4a-latm";
    private static final int SCREEN_RECORDING_AUDIO_BIT_RATE = 64_000;
    private static final int APU_EXPORT_MAX_SECONDS = 180;
    private static final int APU_EXPORT_MIN_SECONDS = 8;
    private static final int APU_EXPORT_TRAILING_SILENCE_SECONDS = 4;
    private static final int EIGHT_BIT_VIDEO_FPS = 15;
    private static final int EIGHT_BIT_WORKER_WINDOW_MULTIPLIER = 2;
    private static final String[] BBK_DEMO_TEMPLATE_ASSETS = {
            "bbk-img-pack/步步高Demo演示系统.IMG",
            "bbk-img-pack/Debug诊断盘2026.IMG"
    };
    private static final String BBK_GRA_DEMO_TEMPLATE_ASSET =
            "8位机课堂-6502与红白机硬核原理解析.IMG";
    private static final int BBK_GRA_DEMO_FRAME_COUNT = 17;
    private static final int BBK_DEMO_DISK_BYTES = 1440 * 1024;
    private static final int BBK_DEMO_SYSTEM_RESERVE_BYTES = 320 * 1024;
    private static final int BBK_DEMO_CMD_LOAD_ADDR = 0x8000;
    private static final int BBK_DEMO_CMD_MAX_BYTES = 0x7D00;
    private static final int LPC_LAB_PREVIEW_SAMPLE_RATE = 48000;
    private static final int LPC_LAB_PREVIEW_MAX_SECONDS = 16;
    private static final int LPC_LAB_WAV_MAX_SECONDS = 20;
    private static final String LPC_LAB_KIND_TTS = "TTS";
    private static final String LPC_LAB_KIND_WAV = "WAV";
    private static final String LPC_LAB_KIND_RAW = "RAW";
    private static final String LPC_LAB_D6_PREVIEW_SUFFIX = "-D6预览";
    private static final String LPC_LAB_TTS_SOURCE_SUFFIX = "-真人原声";
    private static final String LPC_LAB_WAV_SOURCE_SUFFIX = "-导入原声";
    private static final String LPC_LAB_RAW_SUFFIX = "-原始声码";
    private static final String LPC_LAB_TTS_MODEL_DIR =
            "sherpa-onnx-tts/vits-icefall-zh-aishell3";
    private static final int BBK_DEMO_SCREEN_WIDTH = 256;
    private static final int BBK_DEMO_SCREEN_HEIGHT = 240;
    private static final int GRA_SCREEN_WIDTH = 256;
    private static final int GRA_SCREEN_HEIGHT = 240;
    private static final int GRA_TILE_BYTES = 16;
    private static final int GRA_TILE_COLUMNS = 32;
    private static final int GRA_TILE_ROWS = 30;
    private static final int GRA_HEADER_BYTES = 32;
    private static final int GRA_ATTRIBUTE_BYTES = 64;
    private static final int GRA_TILE_DATA_OFFSET = GRA_HEADER_BYTES + GRA_ATTRIBUTE_BYTES;
    private static final int GRA_PIXEL_BYTES = GRA_TILE_COLUMNS * GRA_TILE_ROWS * GRA_TILE_BYTES;
    private static final int GRA_PALETTE_OFFSET = 16;
    private static final int GRA_PALETTE_BYTES = 16;
    private static final int TOP_BUTTON_PIXEL_LABEL_COLUMNS = 23;
    private static final int BBK_DEMO_TILE_COUNT = 256;
    private static final int BBK_DEMO_NAMETABLE_BYTES = 1024;
    private static final int BBK_DEMO_VISIBLE_TILES = 32 * 30;
    private static final int BBK_DEMO_ATTRIBUTE_OFFSET = 960;
    private static final int BBK_DEMO_PATTERN_BYTES = BBK_DEMO_TILE_COUNT * 16;
    private static final int BBK_DEMO_PALETTE_BYTES = 32;
    private static final int BBK_DEMO_FRAME_BYTES =
            BBK_DEMO_PALETTE_BYTES + BBK_DEMO_PATTERN_BYTES + BBK_DEMO_NAMETABLE_BYTES;
    private static final int BBK_DEMO_MODE_TRUNCATE = 0;
    private static final int BBK_DEMO_MODE_DOWNSAMPLE = 1;
    private static final int BBK_CUSTOM_IMAGE_COLOR = 0xFFFF5FD2;
    private static final int[] EIGHT_BIT_BAYER_4X4 = {
            0, 8, 2, 10,
            12, 4, 14, 6,
            3, 11, 1, 9,
            15, 7, 13, 5
    };
    private static final int[] BBK_NES_PALETTE_RGB = {
            0x666666, 0x002A88, 0x1412A7, 0x3B00A4, 0x5C007E, 0x6E0040, 0x6C0600, 0x561D00,
            0x333500, 0x0B4800, 0x005200, 0x004F08, 0x00404D, 0x000000, 0x000000, 0x000000,
            0xADADAD, 0x155FD9, 0x4240FF, 0x7527FE, 0xA01ACC, 0xB71F7B, 0xB53120, 0x994E00,
            0x6B6D00, 0x388700, 0x0C9300, 0x008F32, 0x007C8D, 0x000000, 0x000000, 0x000000,
            0xFFFEFF, 0x64B0FF, 0x9290FF, 0xC676FF, 0xF36AFF, 0xFE6ECC, 0xFE8170, 0xEA9E22,
            0xBCBE00, 0x88D800, 0x5CE430, 0x45E082, 0x48CDDE, 0x4F4F4F, 0x000000, 0x000000,
            0xFFFEFF, 0xC0DFFF, 0xD3D2FF, 0xE8C8FF, 0xFBC2FF, 0xFEC4EA, 0xFECCC5, 0xF7D8A5,
            0xE4E594, 0xCFEE96, 0xBDF4AB, 0xB3F3CC, 0xB5EBF2, 0xB8B8B8, 0x000000, 0x000000
    };
    private static final String AUTH_PREFS = "release-auth";
    private static final String AUTH_KEY_ALIAS = "bbk_release_auth_v1";
    private static final String AUTH_LICENSE_BLOB = "license_blob";
    private static final String AUTH_TIME_BLOB = "time_blob";
    private static final String LOG_PREFS = "app-logs";
    private static final String LOG_RELEASE_BASIC_ENABLED = "release_basic_log_enabled";
    private static final long AUTH_WINDOW_MS = 30L * 60L * 1000L;
    private static final int AUTH_GLOBAL_DEFAULT_WINDOW_MINUTES = 30;
    private static final int AUTH_GLOBAL_MIN_WINDOW_MINUTES = 1;
    private static final int AUTH_GLOBAL_MAX_WINDOW_MINUTES = 1440;
    private static final int AUTH_GLOBAL_FUTURE_SLOT_ACCEPT = 12;
    private static final long AUTH_ROLLBACK_GRACE_MS = 10L * 60L * 1000L;
    private static final long AUTH_NOT_BEFORE_MS = 1780416000000L; // 2026-06-03 00:00 Asia/Shanghai
    private static final int[] AUTH_SECRET_MASKED = {
            29, 194, 158, 76, 83, 133, 82, 18, 143, 185, 81, 17,
            163, 110, 43, 196, 199, 114, 9, 177, 102, 122, 214, 216,
            31, 73, 244, 63, 96, 178, 216, 7, 87, 243, 63, 120,
            206, 149, 89, 15, 163, 127, 49
    };
    private static final DebugAuthVersion[] DEBUG_AUTH_VERSIONS = {
            new DebugAuthVersion("V1.0.5", 10005, AUTH_WINDOW_MS, true, true)
    };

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
    private static final DeviceProfile BBK5980_PROFILE = new DeviceProfile(
            MACHINE_BBK5980,
            "BBK5980",
            "bbk5980-pack",
            "data.bin",
            "BBK5980",
            R.drawable.bbk5980_icon,
            "BBK LM5980",
            "BBK5980 使用独立 MS37020/65C02、Flash、键盘矩阵、159x96 LCD 与 SC691 语音链路。"
                    + "本入口移植 PC 模拟器核心，不复用 BBK/SB2K 的 NES 机器路径。");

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
    private static final int SPECIAL_USAGE_MODE_SWITCH = 0x100;
    private static final int KEY_TONE_WHITE = 0;
    private static final int KEY_TONE_GRAY = 1;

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
                    + "汤圆、花生壳、天の邪鬼、惊风、射手座";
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
    private static native int nativeBbkImgMusicTrackCount();
    private static native String nativeBbkImgMusicTrackLabel(int track);
    private static native void nativeBbkImgMusicStop();
    private static native void nativeBbkImgMusicRelease();
    private static native int nativeBbkImgMusicReadAudio(short[] target, int maxSamples);
    private static native int nativeBbkImgMusicReadWaveform(short[] target, int maxFrames);
    private static native int nativeBbkImgMusicReadPulseTimers(int[] target);
    private static native int nativeBbkImgMusicReadApuTelemetry(int[] target);
    private static native void nativeBbkImgMusicSetMutedChannels(int mask);
    private static native String nativeBbkImgMusicLastError();
    private static native String nativeNesNsfRip(String nesPath, String nsfOutputPath);
    private static native String nativeNesNsfLastError();
    private static native int nativeLpcD6Decode(byte[] hardwareBytes, short[] target,
                                                int maxSamples, int variant);

    private final Handler handler = new Handler(Looper.getMainLooper());
    private EmulatorView emulatorView;
    private GamepadView gamepadView;
    private InputModeButton modeButton;
    private DiskLedView diskLedView;
    private DiskSaveButton diskSaveButton;
    private CaptureButton captureButton;
    private PrinterButton printerButton;
    private ImageStatusPixelView currentImageLabel;
    private ApuPixelStatusView apuPlayerNowLabel;
    private TextView apuPlayerStatusLabel;
    private TextView apuPlayerPlayButton;
    private TextView apuPlayerTimeLabel;
    private ApuWaveformView apuWaveformView;
    private ApuProgressView apuProgressView;
    private ImageView graPreviewImageView;
    private TextView graStatusView;
    private LinearLayout graListView;
    private Bitmap graPreviewBitmap;
    private ViewGroup topBar;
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
    private Thread.UncaughtExceptionHandler previousUncaughtExceptionHandler;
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
    private long lastMouseFrictionHapticMs;
    private float mouseFrictionDistance;
    private boolean activityResumed;
    private boolean emulatorUiActive;
    private boolean toolsUiActive;
    private boolean apuPlayerUiActive;
    private final ArrayList<ApuLibraryEntry> apuBbkEntries = new ArrayList<>();
    private final ArrayList<ApuPlaylistItem> apuPlaylist = new ArrayList<>();
    private final HashSet<String> apuExpandedCategories = new HashSet<>();
    private final Object apuNativeProbeLock = new Object();
    private int apuPlaylistIndex = -1;
    private ApuPlaylistItem currentApuItem;
    private Thread apuExportThread;
    private int apuMutedChannels;
    private long apuPlaybackStartedAtMs;
    private boolean apuPlaybackClockActive;
    private volatile boolean apuExportActive;
    private final Runnable apuProgressTicker = this::tickApuPlaybackClock;
    private final ArrayList<GraEntry> graEntries = new ArrayList<>();
    private int graSelectedIndex = -1;
    private LinearLayout apuLibraryListView;
    private TextView apuLibraryStatusView;
    private TextView eightBitMediaStatusView;
    private LinearLayout eightBitMediaListView;
    private ImageView eightBitPreviewImageView;
    private VideoView eightBitPreviewVideoView;
    private TextView eightBitPreviewLabelView;
    private TextView eightBitDemoDiskButton;
    private File eightBitLastOutputFile;
    private String eightBitLastOutputKind;
    private volatile boolean eightBitMediaCancel;
    private Thread eightBitMediaThread;
    private TextView lpcLabStatusView;
    private EditText lpcLabInputView;
    private LinearLayout lpcLabOutputListView;
    private ProgressBar lpcLabProgressBar;
    private TextView lpcLabProgressLabel;
    private SeekBar lpcLabPlayerSeekBar;
    private TextView lpcLabPlayerTimeView;
    private TextView lpcLabPlayerTitleView;
    private LpcLabResult lpcLabLastResult;
    private LpcLabPlaybackItem lpcLabCurrentPlayback;
    private volatile boolean lpcLabCancel;
    private Thread lpcLabWorkerThread;
    private Thread lpcLabPreviewThread;
    private AudioTrack lpcLabPreviewTrack;
    private SherpaTtsBridge lpcLabTtsBridge;
    private HashMap<String, String> lpcLabPinyinLexicon;
    private int lpcLabPinyinLexiconMaxKeyLength;
    private volatile int lpcLabPlaybackSamplePosition;
    private volatile boolean lpcLabPlayerTickerActive;
    private final Runnable lpcLabPlayerTicker = this::tickLpcLabPlayer;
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

    private interface ApuScanProgress {
        void update(String phase, int processed, int total);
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

    private static final class ApuCandidateResult {
        final ApuFileCandidate candidate;
        final ApuLibraryEntry entry;

        ApuCandidateResult(ApuFileCandidate candidate, ApuLibraryEntry entry) {
            this.candidate = candidate;
            this.entry = entry;
        }
    }

    private static final class ApuCachedEntry {
        final String kind;
        final long length;
        final long modified;
        final boolean hasEntry;
        final ApuLibraryEntry entry;

        ApuCachedEntry(String kind, long length, long modified,
                       boolean hasEntry, ApuLibraryEntry entry) {
            this.kind = kind;
            this.length = length;
            this.modified = modified;
            this.hasEntry = hasEntry;
            this.entry = entry;
        }
    }

    private static final class NesMusicAnalysis {
        final int nmiVector;
        final int resetVector;
        final int irqVector;
        final int apuWriteSites;
        final int supportedMapperStage;
        final ArrayList<String> siteSamples;

        NesMusicAnalysis(int nmiVector, int resetVector, int irqVector,
                         int apuWriteSites, int supportedMapperStage,
                         ArrayList<String> siteSamples) {
            this.nmiVector = nmiVector;
            this.resetVector = resetVector;
            this.irqVector = irqVector;
            this.apuWriteSites = apuWriteSites;
            this.supportedMapperStage = supportedMapperStage;
            this.siteSamples = siteSamples;
        }
    }

    private static final class NesRipResult {
        final File file;
        final String report;

        NesRipResult(File file, String report) {
            this.file = file;
            this.report = report;
        }
    }

    private static final class ReleaseAuthResult {
        final boolean ok;
        final String message;

        ReleaseAuthResult(boolean ok, String message) {
            this.ok = ok;
            this.message = message;
        }
    }

    private static final class AuthTimeState {
        final long wallTimeMs;
        final long elapsedMs;

        AuthTimeState(long wallTimeMs, long elapsedMs) {
            this.wallTimeMs = wallTimeMs;
            this.elapsedMs = elapsedMs;
        }
    }

    private static final class DebugAuthVersion {
        final String label;
        final int versionCode;
        final long windowMs;
        final boolean acceptsNextWindow;
        final boolean devicePermanent;

        DebugAuthVersion(String label, int versionCode, long windowMs,
                         boolean acceptsNextWindow, boolean devicePermanent) {
            this.label = label;
            this.versionCode = versionCode;
            this.windowMs = windowMs;
            this.acceptsNextWindow = acceptsNextWindow;
            this.devicePermanent = devicePermanent;
        }
    }

    private static final class AvcEncoderConfig {
        final String codecName;
        final int colorFormat;

        AvcEncoderConfig(String codecName, int colorFormat) {
            this.codecName = codecName;
            this.colorFormat = colorFormat;
        }
    }

    private static final class EightBitDemoFrameSelection {
        final ArrayList<Bitmap> frames;
        final int delayFrames;

        EightBitDemoFrameSelection(ArrayList<Bitmap> frames, int delayFrames) {
            this.frames = frames;
            this.delayFrames = delayFrames;
        }
    }

    private static final class EightBitDemoDiskResult {
        final File output;
        final int frameCount;
        final int delayFrames;
        final int cmdBytes;
        final int graBytes;
        final String modeLabel;

        EightBitDemoDiskResult(File output, int frameCount, int delayFrames,
                               int cmdBytes, int graBytes, String modeLabel) {
            this.output = output;
            this.frameCount = frameCount;
            this.delayFrames = delayFrames;
            this.cmdBytes = cmdBytes;
            this.graBytes = graBytes;
            this.modeLabel = modeLabel;
        }
    }

    private static final class BbkDemoFrameSet {
        final ArrayList<BbkDemoFrame> frames;

        BbkDemoFrameSet(ArrayList<BbkDemoFrame> frames) {
            this.frames = frames;
        }
    }

    private static final class BbkDemoFrame {
        final byte[] palette;
        final byte[] patterns;
        final byte[] nametable;

        BbkDemoFrame(byte[] palette, byte[] patterns, byte[] nametable) {
            this.palette = palette;
            this.patterns = patterns;
            this.nametable = nametable;
        }
    }

    private static final class BbkDemoPalettePlan {
        final byte[] ppuPalette;
        final int[][] rgbPalettes;
        final byte[] tilePalettes;
        final byte[] attributes;

        BbkDemoPalettePlan(byte[] ppuPalette, int[][] rgbPalettes,
                           byte[] tilePalettes, byte[] attributes) {
            this.ppuPalette = ppuPalette;
            this.rgbPalettes = rgbPalettes;
            this.tilePalettes = tilePalettes;
            this.attributes = attributes;
        }
    }

    private static final class BbkDemoTile {
        final byte[] pixels;
        final int total;
        final int q0;
        final int q1;
        final int q2;
        final int q3;

        BbkDemoTile(byte[] pixels) {
            this.pixels = pixels;
            int t = 0;
            int a = 0;
            int b = 0;
            int c = 0;
            int d = 0;
            for (int y = 0; y < 8; y++) {
                for (int x = 0; x < 8; x++) {
                    int value = pixels[y * 8 + x] & 0xFF;
                    t += value;
                    if (y < 4 && x < 4) a += value;
                    else if (y < 4) b += value;
                    else if (x < 4) c += value;
                    else d += value;
                }
            }
            total = t;
            q0 = a;
            q1 = b;
            q2 = c;
            q3 = d;
        }

        int featureDistance(BbkDemoTile other) {
            return Math.abs(total - other.total) * 2
                    + Math.abs(q0 - other.q0)
                    + Math.abs(q1 - other.q1)
                    + Math.abs(q2 - other.q2)
                    + Math.abs(q3 - other.q3);
        }

        int pixelDistance(BbkDemoTile other) {
            int score = 0;
            for (int i = 0; i < pixels.length && i < other.pixels.length; i++) {
                score += Math.abs((pixels[i] & 0xFF) - (other.pixels[i] & 0xFF));
            }
            return score * 8 + featureDistance(other);
        }
    }

    private static final class Fat12File {
        final String name;
        final String ext;
        final byte[] data;
        final int attr;

        Fat12File(String name, String ext, byte[] data, int attr) {
            this.name = name;
            this.ext = ext;
            this.data = data;
            this.attr = attr;
        }
    }

    private static final class Fat12Geometry {
        final int bytesPerSector;
        final int sectorsPerCluster;
        final int reservedSectors;
        final int fatCount;
        final int rootEntries;
        final int totalSectors;
        final int sectorsPerFat;
        final int rootOffset;
        final int rootSize;
        final int dataOffset;
        final int clusterSize;

        Fat12Geometry(byte[] image) {
            bytesPerSector = (image[11] & 0xFF) | ((image[12] & 0xFF) << 8);
            sectorsPerCluster = image[13] & 0xFF;
            reservedSectors = (image[14] & 0xFF) | ((image[15] & 0xFF) << 8);
            fatCount = image[16] & 0xFF;
            rootEntries = (image[17] & 0xFF) | ((image[18] & 0xFF) << 8);
            totalSectors = (image[19] & 0xFF) | ((image[20] & 0xFF) << 8);
            sectorsPerFat = (image[22] & 0xFF) | ((image[23] & 0xFF) << 8);
            rootOffset = (reservedSectors + fatCount * sectorsPerFat) * bytesPerSector;
            rootSize = ((rootEntries * 32 + bytesPerSector - 1) / bytesPerSector) * bytesPerSector;
            dataOffset = rootOffset + rootSize;
            clusterSize = sectorsPerCluster * bytesPerSector;
        }
    }

    private static final class BbkDemoAsm {
        private final int origin;
        private final ByteArrayOutputStream data = new ByteArrayOutputStream();
        private final HashMap<String, Integer> labels = new HashMap<>();
        private final ArrayList<BbkDemoFixup> fixups = new ArrayList<>();

        BbkDemoAsm(int origin) {
            this.origin = origin;
        }

        int pc() {
            return origin + data.size();
        }

        void label(String name) {
            labels.put(name, pc());
        }

        void byteValue(int value) {
            data.write(value & 0xFF);
        }

        void bytes(byte[] values) {
            data.write(values, 0, values.length);
        }

        void word(int value) {
            byteValue(value);
            byteValue(value >> 8);
        }

        void absFixup(String label) {
            int pos = data.size();
            word(0);
            fixups.add(new BbkDemoFixup(pos, label, 0));
        }

        void relFixup(String label) {
            int pos = data.size();
            byteValue(0);
            fixups.add(new BbkDemoFixup(pos, label, 1));
        }

        void byteLabelLo(String label) {
            int pos = data.size();
            byteValue(0);
            fixups.add(new BbkDemoFixup(pos, label, 2));
        }

        void byteLabelHi(String label) {
            int pos = data.size();
            byteValue(0);
            fixups.add(new BbkDemoFixup(pos, label, 3));
        }

        void ldaImmLabelLo(String label) {
            byteValue(0xA9);
            byteLabelLo(label);
        }

        void ldaImmLabelHi(String label) {
            byteValue(0xA9);
            byteLabelHi(label);
        }

        byte[] resolve() throws Exception {
            byte[] out = data.toByteArray();
            for (BbkDemoFixup fixup : fixups) {
                Integer targetValue = labels.get(fixup.label);
                if (targetValue == null) throw new IllegalStateException("未定义标签: " + fixup.label);
                int target = targetValue;
                if (fixup.kind == 0) {
                    out[fixup.pos] = (byte) (target & 0xFF);
                    out[fixup.pos + 1] = (byte) ((target >> 8) & 0xFF);
                } else if (fixup.kind == 1) {
                    int branchFrom = origin + fixup.pos + 1;
                    int rel = target - branchFrom;
                    if (rel < -128 || rel > 127) {
                        throw new IllegalStateException("分支超出范围: " + fixup.label);
                    }
                    out[fixup.pos] = (byte) (rel & 0xFF);
                } else if (fixup.kind == 2) {
                    out[fixup.pos] = (byte) (target & 0xFF);
                } else if (fixup.kind == 3) {
                    out[fixup.pos] = (byte) ((target >> 8) & 0xFF);
                }
            }
            return out;
        }

        void sei() { byteValue(0x78); }
        void cld() { byteValue(0xD8); }
        void txs() { byteValue(0x9A); }
        void rts() { byteValue(0x60); }
        void inx() { byteValue(0xE8); }
        void iny() { byteValue(0xC8); }
        void dex() { byteValue(0xCA); }
        void ldaImm(int value) { byteValue(0xA9); byteValue(value); }
        void ldxImm(int value) { byteValue(0xA2); byteValue(value); }
        void ldyImm(int value) { byteValue(0xA0); byteValue(value); }
        void ldaZp(int addr) { byteValue(0xA5); byteValue(addr); }
        void ldxZp(int addr) { byteValue(0xA6); byteValue(addr); }
        void ldyZp(int addr) { byteValue(0xA4); byteValue(addr); }
        void staZp(int addr) { byteValue(0x85); byteValue(addr); }
        void stxZp(int addr) { byteValue(0x86); byteValue(addr); }
        void styZp(int addr) { byteValue(0x84); byteValue(addr); }
        void incZp(int addr) { byteValue(0xE6); byteValue(addr); }
        void decZp(int addr) { byteValue(0xC6); byteValue(addr); }
        void ldaIndY(int addr) { byteValue(0xB1); byteValue(addr); }
        void ldaAbsXLabel(String label) { byteValue(0xBD); absFixup(label); }
        void staAbs(int addr) { byteValue(0x8D); word(addr); }
        void bitAbs(int addr) { byteValue(0x2C); word(addr); }
        void jsrAbs(int addr) { byteValue(0x20); word(addr); }
        void jsrLabel(String label) { byteValue(0x20); absFixup(label); }
        void jmpLabel(String label) { byteValue(0x4C); absFixup(label); }
        void cmpImm(int value) { byteValue(0xC9); byteValue(value); }
        void oraZp(int addr) { byteValue(0x05); byteValue(addr); }
        void tax() { byteValue(0xAA); }
        void dey() { byteValue(0x88); }
        void beq(String label) { byteValue(0xF0); relFixup(label); }
        void bne(String label) { byteValue(0xD0); relFixup(label); }
        void bpl(String label) { byteValue(0x10); relFixup(label); }
    }

    private static final class BbkDemoFixup {
        final int pos;
        final String label;
        final int kind;

        BbkDemoFixup(int pos, String label, int kind) {
            this.pos = pos;
            this.label = label;
            this.kind = kind;
        }
    }

    private interface LpcLabTask {
        void run() throws Exception;
    }

    private static final class LpcLabFiles {
        final File d6File;
        final File d6PreviewWavFile;
        final File sourceWavFile;
        final File rawD6File;
        final File rawPreviewWavFile;

        LpcLabFiles(File d6File, File d6PreviewWavFile, File sourceWavFile) {
            this(d6File, d6PreviewWavFile, sourceWavFile, null, null);
        }

        LpcLabFiles(File d6File, File d6PreviewWavFile, File sourceWavFile,
                    File rawD6File, File rawPreviewWavFile) {
            this.d6File = d6File;
            this.d6PreviewWavFile = d6PreviewWavFile;
            this.sourceWavFile = sourceWavFile;
            this.rawD6File = rawD6File;
            this.rawPreviewWavFile = rawPreviewWavFile;
        }
    }

    private static final class LpcLabOutputGroup {
        final String key;
        File d6File;
        File d6PreviewWavFile;
        File sourceWavFile;
        File rawD6File;
        File rawPreviewWavFile;
        File imgFile;
        long lastModified;
        boolean rawVoice;

        LpcLabOutputGroup(String key) {
            this.key = key;
            this.rawVoice = key.contains("-RAW-") || key.contains("-原始声码-");
        }

        void attach(File file, String kind) {
            if ("d6".equals(kind)) {
                d6File = file;
            } else if ("d6wav".equals(kind)) {
                d6PreviewWavFile = file;
            } else if ("sourcewav".equals(kind)) {
                sourceWavFile = file;
            } else if ("rawd6".equals(kind)) {
                rawD6File = file;
            } else if ("rawwav".equals(kind)) {
                rawPreviewWavFile = file;
            } else if ("img".equals(kind)) {
                imgFile = file;
            }
            if (file != null) {
                lastModified = Math.max(lastModified, file.lastModified());
            }
        }
    }

    private static final class LpcLabResult {
        final String sourceName;
        final byte[] logicalBytes;
        final byte[] hardwareBytes;
        final int frameCount;
        final String line1;
        final String line2;
        short[] previewPcm;
        String sourceKind;
        byte[] sourceWavBytes;
        float[] sourceFloatSamples;
        int sourceSampleRate;

        LpcLabResult(String sourceName, byte[] logicalBytes, byte[] hardwareBytes,
                     int frameCount, String line1, String line2) {
            this.sourceName = sourceName;
            this.logicalBytes = logicalBytes;
            this.hardwareBytes = hardwareBytes;
            this.frameCount = frameCount;
            this.line1 = line1;
            this.line2 = line2;
            this.sourceKind = LPC_LAB_KIND_RAW;
        }
    }

    private static final class SherpaTtsAudio {
        final float[] samples;
        final int sampleRate;

        SherpaTtsAudio(float[] samples, int sampleRate) {
            this.samples = samples;
            this.sampleRate = sampleRate;
        }
    }

    private static final class LpcLabPcm {
        final short[] samples;
        final int sampleRate;

        LpcLabPcm(short[] samples, int sampleRate) {
            this.samples = samples;
            this.sampleRate = sampleRate;
        }
    }

    private static final class LpcLabPlaybackItem {
        final String title;
        final short[] samples;
        final int sampleRate;

        LpcLabPlaybackItem(String title, short[] samples, int sampleRate) {
            this.title = title;
            this.samples = samples;
            this.sampleRate = sampleRate;
        }

        int durationMs() {
            if (samples == null || sampleRate <= 0) return 0;
            return (int) Math.max(0L, (long) samples.length * 1000L / sampleRate);
        }
    }

    private static final class SherpaTtsBridge {
        private Object tts;
        private Class<?> generationConfigClass;
        private java.lang.reflect.Method generateWithConfigMethod;
        private java.lang.reflect.Method getSamplesMethod;
        private java.lang.reflect.Method getSampleRateMethod;

        synchronized SherpaTtsAudio synthesize(AssetManager assetManager, String text,
                                               int speakerId, float speed) throws Exception {
            try {
                ensureLoaded(assetManager);
                Object generationConfig = generationConfigClass.getConstructor().newInstance();
                setFloat(generationConfig, "setSilenceScale", 0.12f);
                setFloat(generationConfig, "setSpeed", speed);
                setInt(generationConfig, "setSid", Math.max(0, speakerId));
                Object audio = generateWithConfigMethod.invoke(tts, text, generationConfig);
                if (audio == null) {
                    throw new IllegalStateException("sherpa-onnx 没有返回音频。");
                }
                float[] samples = (float[]) getSamplesMethod.invoke(audio);
                int sampleRate = (Integer) getSampleRateMethod.invoke(audio);
                if (samples == null || samples.length == 0 || sampleRate <= 0) {
                    throw new IllegalStateException("sherpa-onnx 返回了空音频。");
                }
                return new SherpaTtsAudio(samples, sampleRate);
            } catch (Throwable t) {
                if (t instanceof Exception && !(t instanceof java.lang.reflect.InvocationTargetException)) {
                    throw (Exception) t;
                }
                Throwable cause = t instanceof java.lang.reflect.InvocationTargetException
                        && ((java.lang.reflect.InvocationTargetException) t).getCause() != null
                        ? ((java.lang.reflect.InvocationTargetException) t).getCause() : t;
                throw new IllegalStateException("sherpa-onnx TTS 初始化或合成失败："
                        + throwableMessage(cause), cause);
            }
        }

        synchronized void release() {
            Object oldTts = tts;
            tts = null;
            if (oldTts == null) return;
            try {
                oldTts.getClass().getMethod("release").invoke(oldTts);
            } catch (Exception ignored) {
            }
        }

        private void ensureLoaded(AssetManager assetManager) throws Exception {
            if (tts != null) return;
            Class<?> vitsClass = Class.forName("com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig");
            Object vits = vitsClass.getConstructor().newInstance();
            setString(vits, "setModel", LPC_LAB_TTS_MODEL_DIR + "/model.onnx");
            setString(vits, "setLexicon", LPC_LAB_TTS_MODEL_DIR + "/lexicon.txt");
            setString(vits, "setTokens", LPC_LAB_TTS_MODEL_DIR + "/tokens.txt");
            setFloat(vits, "setNoiseScale", 0.667f);
            setFloat(vits, "setNoiseScaleW", 0.8f);
            setFloat(vits, "setLengthScale", 1.0f);

            Class<?> modelClass = Class.forName("com.k2fsa.sherpa.onnx.OfflineTtsModelConfig");
            Object model = modelClass.getConstructor().newInstance();
            modelClass.getMethod("setVits", vitsClass).invoke(model, vits);
            setInt(model, "setNumThreads", 2);
            setBoolean(model, "setDebug", false);
            setString(model, "setProvider", "cpu");

            Class<?> configClass = Class.forName("com.k2fsa.sherpa.onnx.OfflineTtsConfig");
            Object config = configClass.getConstructor().newInstance();
            configClass.getMethod("setModel", modelClass).invoke(config, model);
            setString(config, "setRuleFars", LPC_LAB_TTS_MODEL_DIR + "/rule.far");
            setInt(config, "setMaxNumSentences", 2);
            setFloat(config, "setSilenceScale", 0.12f);

            Class<?> offlineTtsClass = Class.forName("com.k2fsa.sherpa.onnx.OfflineTts");
            generationConfigClass = Class.forName("com.k2fsa.sherpa.onnx.GenerationConfig");
            Class<?> generatedAudioClass = Class.forName("com.k2fsa.sherpa.onnx.GeneratedAudio");
            generateWithConfigMethod = offlineTtsClass.getMethod("generateWithConfig",
                    String.class, generationConfigClass);
            getSamplesMethod = generatedAudioClass.getMethod("getSamples");
            getSampleRateMethod = generatedAudioClass.getMethod("getSampleRate");
            tts = offlineTtsClass.getConstructor(AssetManager.class, configClass)
                    .newInstance(assetManager, config);
        }

        private static void setString(Object target, String method, String value) throws Exception {
            target.getClass().getMethod(method, String.class).invoke(target, value);
        }

        private static void setInt(Object target, String method, int value) throws Exception {
            target.getClass().getMethod(method, int.class).invoke(target, value);
        }

        private static void setFloat(Object target, String method, float value) throws Exception {
            target.getClass().getMethod(method, float.class).invoke(target, value);
        }

        private static void setBoolean(Object target, String method, boolean value) throws Exception {
            target.getClass().getMethod(method, boolean.class).invoke(target, value);
        }

        private static String throwableMessage(Throwable t) {
            if (t == null) return "unknown";
            String message = t.getMessage();
            return message == null || message.isEmpty() ? t.toString() : message;
        }
    }

    private static final class LpcLabCodec {
        private static final int SAMPLE_RATE = 10000;
        private static final int FRAME_SAMPLES = 200;
        private static final int LPC_ORDER = 10;
        private static final int[] PITCH_TABLE = {
                0x0000, 0x0100, 0x0104, 0x0108, 0x0110, 0x0114, 0x0118, 0x011C,
                0x0124, 0x0128, 0x012C, 0x0134, 0x0138, 0x0140, 0x0144, 0x014C,
                0x0150, 0x0158, 0x015C, 0x0164, 0x016C, 0x0170, 0x0178, 0x0180,
                0x0184, 0x018C, 0x0194, 0x019C, 0x01A4, 0x01AC, 0x01B4, 0x01BC,
                0x01C4, 0x01CC, 0x01D4, 0x01DC, 0x01E4, 0x01F0, 0x01F8, 0x0200,
                0x020C, 0x0214, 0x021C, 0x0228, 0x0230, 0x023C, 0x0248, 0x0250,
                0x025C, 0x0268, 0x0274, 0x0280, 0x028C, 0x0298, 0x02A4, 0x02B0,
                0x02BC, 0x02C8, 0x02D4, 0x02E4, 0x02F0, 0x0300, 0x030C, 0x031C,
                0x0328, 0x0338, 0x0348, 0x0358, 0x0368, 0x0378, 0x0388, 0x0398,
                0x03A8, 0x03BC, 0x03CC, 0x03DC, 0x03F0, 0x0404, 0x0414, 0x0428,
                0x043C, 0x0450, 0x0464, 0x0478, 0x0490, 0x04A4, 0x04BC, 0x04D0,
                0x04E8, 0x0500, 0x0514, 0x052C, 0x0548, 0x0560, 0x0578, 0x0594,
                0x05AC, 0x05C8, 0x05E4, 0x0600, 0x061C, 0x0638, 0x0654, 0x0674,
                0x0690, 0x06B0, 0x06D0, 0x06F0, 0x0710, 0x0734, 0x0754, 0x0778,
                0x079C, 0x07C0, 0x07E4, 0x0808, 0x082C, 0x0854, 0x087C, 0x08A4,
                0x08CC, 0x08F8, 0x0920, 0x094C, 0x0978, 0x09A4, 0x09D0, 0x0A00
        };
        private static final int[][] K_TABLES_Q15 = {
                {
                        0x8100, 0x8240, 0x8340, 0x8480, 0x85C0, 0x8700, 0x8840, 0x89C0,
                        0x8B40, 0x8CC0, 0x8E40, 0x9000, 0x91C0, 0x9380, 0x9580, 0x9740,
                        0x9980, 0x9B80, 0x9D80, 0x9FC0, 0xA200, 0xA440, 0xA6C0, 0xA940,
                        0xAB80, 0xAE00, 0xB0C0, 0xB380, 0xB640, 0xB900, 0xBC00, 0xBF40,
                        0xC240, 0xC580, 0xC8C0, 0xCC40, 0xCFC0, 0xD380, 0xD780, 0xDB40,
                        0xDF40, 0xE380, 0xE7C0, 0xEC00, 0xF040, 0xF4C0, 0xF9C0, 0xFEC0,
                        0x0440, 0x09C0, 0x0F40, 0x1580, 0x1C80, 0x2380, 0x2AC0, 0x3280,
                        0x3A80, 0x42C0, 0x4B80, 0x5400, 0x5C40, 0x6500, 0x6E00, 0x7880
                },
                {
                        0x8A00, 0x9800, 0xA3C0, 0xADC0, 0xB480, 0xBA80, 0xC000, 0xC500,
                        0xC9C0, 0xCE40, 0xD2C0, 0xD6C0, 0xDAC0, 0xDE80, 0xE200, 0xE5C0,
                        0xE940, 0xECC0, 0xF000, 0xF340, 0xF680, 0xF9C0, 0xFD00, 0x0000,
                        0x0340, 0x0640, 0x0940, 0x0C40, 0x0F40, 0x1280, 0x1580, 0x1880,
                        0x1B80, 0x1E80, 0x2180, 0x24C0, 0x27C0, 0x2AC0, 0x2DC0, 0x30C0,
                        0x3400, 0x3700, 0x3A40, 0x3D00, 0x4000, 0x4300, 0x4600, 0x4900,
                        0x4C00, 0x4F40, 0x5240, 0x5540, 0x5840, 0x5B40, 0x5E00, 0x6100,
                        0x63C0, 0x6680, 0x6940, 0x6C00, 0x6F00, 0x7200, 0x7640, 0x7C00
                },
                {
                        0x8B00, 0x9A00, 0xA200, 0xA900, 0xAF00, 0xB500, 0xBB00, 0xC000,
                        0xC500, 0xCA00, 0xCF00, 0xD400, 0xD900, 0xDE00, 0xE200, 0xE700,
                        0xEC00, 0xF100, 0xF600, 0xFB00, 0x0100, 0x0700, 0x0D00, 0x1400,
                        0x1A00, 0x2200, 0x2900, 0x3200, 0x3B00, 0x4500, 0x5300, 0x6D00
                },
                {
                        0x9400, 0xB000, 0xC200, 0xCB00, 0xD300, 0xD900, 0xDF00, 0xE500,
                        0xEA00, 0xEF00, 0xF400, 0xF900, 0xFE00, 0x0300, 0x0700, 0x0C00,
                        0x1100, 0x1500, 0x1A00, 0x1F00, 0x2400, 0x2900, 0x2E00, 0x3300,
                        0x3800, 0x3E00, 0x4400, 0x4B00, 0x5300, 0x5A00, 0x6400, 0x7400
                },
                {0xA300, 0xC500, 0xD400, 0xE000, 0xEA00, 0xF300, 0xFC00, 0x0400,
                        0x0C00, 0x1500, 0x1E00, 0x2700, 0x3100, 0x3D00, 0x4C00, 0x6600},
                {0xAA00, 0xD700, 0xE700, 0xF200, 0xFC00, 0x0500, 0x0D00, 0x1400,
                        0x1C00, 0x2400, 0x2D00, 0x3600, 0x4000, 0x4A00, 0x5500, 0x6A00},
                {0xA300, 0xC800, 0xD700, 0xE300, 0xED00, 0xF500, 0xFD00, 0x0500,
                        0x0D00, 0x1400, 0x1D00, 0x2600, 0x3100, 0x3C00, 0x4B00, 0x6700},
                {0xC500, 0xE400, 0xF600, 0x0500, 0x1400, 0x2700, 0x3E00, 0x5800},
                {0xB900, 0xDC00, 0xEC00, 0xF900, 0x0400, 0x1000, 0x1F00, 0x4500},
                {0xC300, 0xE600, 0xF300, 0xFD00, 0x0600, 0x1100, 0x1E00, 0x4300}
        };
        private static final String[] INITIALS = {
                "zh", "ch", "sh", "b", "p", "m", "f", "d", "t", "n", "l",
                "g", "k", "h", "j", "q", "x", "r", "z", "c", "s", "y", "w"
        };

        static LpcLabResult synthesizeText(String text) throws Exception {
            return synthesizePinyinText(text, normalizeText(text));
        }

        static LpcLabResult synthesizePinyinText(String text, String pinyin) throws Exception {
            ArrayList<LpcFrame> frames = new ArrayList<>();
            String[] tokens = pinyin.split("[^a-zv1-5]+");
            for (String token : tokens) {
                if (token == null || token.isEmpty()) continue;
                PinyinParts parts = splitPinyin(token);
                ArrayList<Unit> units = new ArrayList<>();
                addInitialUnits(units, parts.initial);
                addFinalUnits(units, parts.initial, parts.finalPart);
                appendUnits(frames, units, parts.tone);
                int pause = parts.tone == 5 ? 1 : 2;
                for (int i = 0; i < pause; i++) frames.add(LpcFrame.silent());
            }
            if (frames.isEmpty()) {
                for (int i = 0; i < 10; i++) frames.add(LpcFrame.silent());
            }
            byte[] logical = streamFromFrames(frames);
            String[] lines = asciiLines(text, pinyin);
            return new LpcLabResult(text, logical, hardwareBytes(logical),
                    frames.size(), lines[0], lines[1]);
        }

        static LpcLabResult encodeWavToResult(String name, byte[] wav) throws Exception {
            WavPcm pcm = readPcm16Wav(wav);
            EncodedLpcStream encoded = encodePcmToLogicalStream(pcm);
            String safe = safeAscii(name).toUpperCase(Locale.US);
            String line2 = safe.length() > 28 ? safe.substring(0, 28) : safe;
            return new LpcLabResult(name, encoded.logicalBytes, hardwareBytes(encoded.logicalBytes),
                    encoded.frameCount, "WAV TO BBK D6", line2);
        }

        static LpcLabResult encodeFloatPcmToResult(String name, float[] inputSamples,
                                                   int sampleRate) throws Exception {
            if (inputSamples == null || inputSamples.length == 0 || sampleRate <= 0) {
                throw new IllegalStateException("TTS 没有生成有效 PCM。");
            }
            int maxFrames = Math.min(inputSamples.length, sampleRate * LPC_LAB_WAV_MAX_SECONDS);
            double[] mono = new double[maxFrames];
            for (int i = 0; i < maxFrames; i++) {
                mono[i] = Math.max(-1.0, Math.min(1.0, inputSamples[i]));
            }
            mono = normalizeTtsPcmForLpc(mono);
            EncodedLpcStream encoded = encodePcmToLogicalStream(new WavPcm(sampleRate, mono));
            String[] lines = asciiLines(name, "SHERPA ONNX TTS");
            return new LpcLabResult(name, encoded.logicalBytes, hardwareBytes(encoded.logicalBytes),
                    encoded.frameCount, lines[0], lines[1]);
        }

        static LpcLabPcm decodeWavForPreview(byte[] wav) throws Exception {
            WavPcm pcm = readPcm16Wav(wav);
            short[] samples = new short[pcm.samples.length];
            for (int i = 0; i < pcm.samples.length; i++) {
                double v = Math.max(-1.0, Math.min(1.0, pcm.samples[i]));
                samples[i] = (short) Math.round(v * 32767.0);
            }
            return new LpcLabPcm(samples, pcm.sampleRate);
        }

        private static double[] normalizeTtsPcmForLpc(double[] input) {
            if (input == null || input.length == 0) return input;
            double mean = 0.0;
            for (double v : input) mean += v;
            mean /= input.length;
            double energy = 0.0;
            for (double v : input) {
                double centered = v - mean;
                energy += centered * centered;
            }
            double rms = Math.sqrt(energy / Math.max(1, input.length));
            if (rms < 1.0e-6) return input;
            double gain = Math.max(1.0, Math.min(6.0, 0.20 / rms));
            double[] out = new double[input.length];
            double clipDen = Math.tanh(1.35);
            for (int i = 0; i < input.length; i++) {
                double v = (input[i] - mean) * gain;
                out[i] = Math.tanh(v * 1.35) / clipDen;
            }
            return out;
        }

        private static EncodedLpcStream encodePcmToLogicalStream(WavPcm pcm) {
            double[] samples = resampleTo10k(pcm);
            int maxSamples = Math.min(samples.length, SAMPLE_RATE * LPC_LAB_WAV_MAX_SECONDS);
            int framesCount = Math.max(1, maxSamples / FRAME_SAMPLES);
            ArrayList<LpcFrame> frames = new ArrayList<>();
            for (int frame = 0; frame < framesCount; frame++) {
                frames.add(encodePcmFrame(samples, frame * FRAME_SAMPLES));
            }
            smoothPcmEncodedFrames(frames);
            for (int i = 0; i < 4; i++) frames.add(LpcFrame.silent());
            return new EncodedLpcStream(streamFromFrames(frames), frames.size());
        }

        private static void smoothPcmEncodedFrames(ArrayList<LpcFrame> frames) {
            if (frames == null || frames.size() < 4) return;
            int i = 1;
            while (i < frames.size() - 1) {
                if (!isNoiseFrame(frames.get(i))) {
                    i++;
                    continue;
                }
                int start = i;
                while (i < frames.size() && isNoiseFrame(frames.get(i))) i++;
                int end = i;
                int length = end - start;
                LpcFrame prev = start > 0 ? frames.get(start - 1) : null;
                LpcFrame next = end < frames.size() ? frames.get(end) : null;
                if (length <= 2 && isVoicedFrame(prev) && isVoicedFrame(next)) {
                    int energy = Math.max(1, (prev.energy + next.energy) / 2 - 1);
                    int pitch = prev.pitch > 0 ? prev.pitch : next.pitch;
                    for (int j = start; j < end; j++) {
                        frames.set(j, LpcFrame.repeat(energy, pitch));
                    }
                } else if (length <= 4 && isVoicedFrame(prev)
                        && (next == null || isQuietFrame(next))) {
                    for (int j = start; j < end; j++) {
                        int pos = j - start;
                        if (pos == 0) {
                            frames.set(j, LpcFrame.repeat(Math.max(1, prev.energy - 3),
                                    prev.pitch));
                        } else {
                            frames.set(j, LpcFrame.silent());
                        }
                    }
                }
            }
        }

        private static boolean isVoicedFrame(LpcFrame frame) {
            return frame != null && frame.energy > 0 && frame.energy < 15 && frame.pitch > 0;
        }

        private static boolean isNoiseFrame(LpcFrame frame) {
            return frame != null && frame.energy > 0 && frame.energy < 15
                    && frame.pitch == 0 && frame.energy <= 10;
        }

        private static boolean isQuietFrame(LpcFrame frame) {
            return frame == null || frame.energy == 0 || frame.energy <= 2;
        }

        private static String normalizeText(String text) throws Exception {
            String trimmed = text == null ? "" : text.trim();
            String compact = trimmed.replace("，", "").replace(",", "")
                    .replace("？", "").replace("?", "");
            if ("我是盖瑞同学你也喜欢步步高么".equals(compact)) {
                return "wo3 shi4 gai4 rui4 tong2 xue2 ni3 ye3 xi3 huan1 bu4 bu4 gao1 ma1";
            }
            String ascii = trimmed.toLowerCase(Locale.US)
                    .replace('ü', 'v')
                    .replaceAll("[^a-zv1-5]+", " ")
                    .trim();
            if (ascii.matches(".*[a-zv].*")) {
                return ascii;
            }
            throw new IllegalStateException("当前内置规则还不能给任意中文自动注音。请输入拼音，或用 TTS 导出 WAV 后导入。");
        }

        private static PinyinParts splitPinyin(String token) throws Exception {
            token = token.toLowerCase(Locale.US).replace('ü', 'v');
            int tone = 5;
            char last = token.charAt(token.length() - 1);
            if (last >= '1' && last <= '5') {
                tone = last - '0';
                token = token.substring(0, token.length() - 1);
            }
            String initial = "";
            String finalPart = token;
            for (String candidate : INITIALS) {
                if (token.startsWith(candidate)) {
                    initial = candidate;
                    finalPart = token.substring(candidate.length());
                    break;
                }
            }
            if ("w".equals(initial) && "o".equals(finalPart)) finalPart = "uo";
            if ("y".equals(initial) && "u".equals(finalPart)) finalPart = "v";
            if ("y".equals(initial) && "ue".equals(finalPart)) finalPart = "ue";
            if (("zh".equals(initial) || "ch".equals(initial) || "sh".equals(initial)
                    || "r".equals(initial) || "z".equals(initial)
                    || "c".equals(initial) || "s".equals(initial))
                    && "i".equals(finalPart)) {
                finalPart = "ih";
            }
            if (finalPart.isEmpty()) {
                throw new IllegalStateException("拼音缺少韵母：" + token);
            }
            return new PinyinParts(initial, finalPart, tone);
        }

        private static void addInitialUnits(ArrayList<Unit> out, String initial) {
            if (initial == null || initial.isEmpty()) return;
            switch (initial) {
                case "b":
                case "d":
                    out.add(new Unit("silence", 1, 0, false));
                    out.add(new Unit("burst", 1, 7, false));
                    break;
                case "g":
                    out.add(new Unit("silence", 1, 0, false));
                    out.add(new Unit("velar", 1, 7, false));
                    break;
                case "p":
                case "t":
                    out.add(new Unit("silence", 1, 0, false));
                    out.add(new Unit("burst", 1, 7, false));
                    out.add(new Unit("h", 2, 5, false));
                    break;
                case "k":
                    out.add(new Unit("silence", 1, 0, false));
                    out.add(new Unit("velar", 1, 7, false));
                    out.add(new Unit("h", 2, 5, false));
                    break;
                case "z":
                    out.add(new Unit("burst", 1, 7, false));
                    out.add(new Unit("s", 2, 6, false));
                    break;
                case "c":
                    out.add(new Unit("burst", 1, 7, false));
                    out.add(new Unit("s", 3, 6, false));
                    break;
                case "zh":
                    out.add(new Unit("burst", 1, 7, false));
                    out.add(new Unit("sh", 2, 6, false));
                    break;
                case "ch":
                    out.add(new Unit("burst", 1, 7, false));
                    out.add(new Unit("sh", 3, 6, false));
                    break;
                case "j":
                    out.add(new Unit("burst", 1, 7, false));
                    out.add(new Unit("x", 2, 6, false));
                    break;
                case "q":
                    out.add(new Unit("burst", 1, 7, false));
                    out.add(new Unit("x", 3, 6, false));
                    break;
                case "f":
                case "h":
                case "s":
                case "sh":
                case "x":
                    out.add(new Unit(initial, 3, 6, false));
                    break;
                case "m":
                case "n":
                case "l":
                case "r":
                    out.add(new Unit(initial, 2, 6, true));
                    break;
                case "y":
                    out.add(new Unit("i", 2, 6, true));
                    break;
                case "w":
                    out.add(new Unit("u", 2, 6, true));
                    break;
                default:
                    break;
            }
        }

        private static void addFinalUnits(ArrayList<Unit> out, String initial, String finalPart) {
            if ("ih".equals(finalPart)) {
                out.add(new Unit("ih", 5, 8, true));
                return;
            }
            switch (finalPart) {
                case "a": out.add(new Unit("a", 6, 8, true)); break;
                case "o": out.add(new Unit("o", 6, 8, true)); break;
                case "e": out.add(new Unit("e", 6, 8, true)); break;
                case "i": out.add(new Unit("i", 6, 8, true)); break;
                case "u": out.add(new Unit("u", 6, 8, true)); break;
                case "v":
                case "ü": out.add(new Unit("v", 6, 8, true)); break;
                case "ai": out.add(new Unit("a", 3, 8, true)); out.add(new Unit("i", 4, 8, true)); break;
                case "ei": out.add(new Unit("e", 3, 8, true)); out.add(new Unit("i", 4, 8, true)); break;
                case "ao": out.add(new Unit("a", 3, 8, true)); out.add(new Unit("o", 4, 8, true)); break;
                case "ou": out.add(new Unit("o", 3, 8, true)); out.add(new Unit("u", 4, 8, true)); break;
                case "an": out.add(new Unit("a", 5, 8, true)); out.add(new Unit("n", 3, 8, true)); break;
                case "en": out.add(new Unit("e", 5, 8, true)); out.add(new Unit("n", 3, 8, true)); break;
                case "ang": out.add(new Unit("a", 5, 8, true)); out.add(new Unit("ng", 4, 8, true)); break;
                case "eng": out.add(new Unit("e", 5, 8, true)); out.add(new Unit("ng", 4, 8, true)); break;
                case "ong": out.add(new Unit("o", 4, 8, true)); out.add(new Unit("ng", 4, 8, true)); break;
                case "er": out.add(new Unit("e", 3, 8, true)); out.add(new Unit("r", 4, 7, true)); break;
                case "ia": out.add(new Unit("i", 2, 8, true)); out.add(new Unit("a", 5, 8, true)); break;
                case "ian": out.add(new Unit("i", 2, 8, true)); out.add(new Unit("a", 4, 8, true)); out.add(new Unit("n", 3, 8, true)); break;
                case "iang": out.add(new Unit("i", 2, 8, true)); out.add(new Unit("a", 4, 8, true)); out.add(new Unit("ng", 4, 8, true)); break;
                case "iao": out.add(new Unit("i", 2, 8, true)); out.add(new Unit("a", 3, 8, true)); out.add(new Unit("o", 4, 8, true)); break;
                case "ie": out.add(new Unit("i", 2, 8, true)); out.add(new Unit("e", 5, 8, true)); break;
                case "in": out.add(new Unit("i", 5, 8, true)); out.add(new Unit("n", 3, 8, true)); break;
                case "ing": out.add(new Unit("i", 5, 8, true)); out.add(new Unit("ng", 4, 8, true)); break;
                case "iong": out.add(new Unit("i", 2, 8, true)); out.add(new Unit("o", 3, 8, true)); out.add(new Unit("ng", 4, 8, true)); break;
                case "iu": out.add(new Unit("i", 3, 8, true)); out.add(new Unit("u", 4, 8, true)); break;
                case "ua": out.add(new Unit("u", 2, 8, true)); out.add(new Unit("a", 5, 8, true)); break;
                case "uai": out.add(new Unit("u", 2, 8, true)); out.add(new Unit("a", 3, 8, true)); out.add(new Unit("i", 4, 8, true)); break;
                case "uan": out.add(new Unit("u", 2, 8, true)); out.add(new Unit("a", 4, 8, true)); out.add(new Unit("n", 3, 8, true)); break;
                case "uang": out.add(new Unit("u", 2, 8, true)); out.add(new Unit("a", 4, 8, true)); out.add(new Unit("ng", 4, 8, true)); break;
                case "ue": out.add(new Unit("v", 2, 8, true)); out.add(new Unit("e", 5, 8, true)); break;
                case "ui": out.add(new Unit("u", 2, 8, true)); out.add(new Unit("e", 2, 8, true)); out.add(new Unit("i", 4, 8, true)); break;
                case "un": out.add(new Unit("u", 4, 8, true)); out.add(new Unit("n", 3, 8, true)); break;
                case "uo": out.add(new Unit("u", 2, 8, true)); out.add(new Unit("o", 5, 8, true)); break;
                default: out.add(new Unit("a", 5, 8, true)); break;
            }
        }

        private static void appendUnits(ArrayList<LpcFrame> frames, ArrayList<Unit> units, int tone) {
            int voicedTotal = 0;
            for (Unit unit : units) if (unit.voiced) voicedTotal += unit.count;
            int voicedIndex = 0;
            String previous = null;
            for (Unit unit : units) {
                for (int i = 0; i < unit.count; i++) {
                    if ("silence".equals(unit.formant) || unit.energy <= 0) {
                        frames.add(LpcFrame.silent());
                        previous = null;
                        continue;
                    }
                    double pitch = unit.voiced ? tonePitchHz(tone, voicedIndex, voicedTotal) : 0.0;
                    if (unit.voiced) voicedIndex++;
                    if (unit.formant.equals(previous) && i > 0) {
                        frames.add(LpcFrame.repeat(unit.energy, pitchIndexForHz(pitch)));
                    } else {
                        frames.add(LpcFrame.full(unit.energy, pitchIndexForHz(pitch), coeffs(unit.formant)));
                        previous = unit.formant;
                    }
                }
            }
        }

        private static LpcFrame encodePcmFrame(double[] samples, int offset) {
            double[] frame = new double[FRAME_SAMPLES];
            double energySum = 0.0;
            int zeroCross = 0;
            double prev = 0.0;
            for (int i = 0; i < FRAME_SAMPLES; i++) {
                int index = offset + i;
                double sample = index < samples.length ? samples[index] : 0.0;
                sample = sample - 0.92 * prev;
                prev = index < samples.length ? samples[index] : 0.0;
                double window = 0.54 - 0.46 * Math.cos(2.0 * Math.PI * i / (FRAME_SAMPLES - 1));
                frame[i] = sample * window;
                energySum += frame[i] * frame[i];
                if (i > 0 && ((frame[i - 1] < 0 && frame[i] >= 0)
                        || (frame[i - 1] >= 0 && frame[i] < 0))) {
                    zeroCross++;
                }
            }
            double rms = Math.sqrt(energySum / FRAME_SAMPLES);
            if (rms < 0.0025) return LpcFrame.silent();
            PitchGuess pitch = estimatePitch(samples, offset);
            boolean voiced = pitch.correlation > 0.28 && zeroCross < 48;
            int energy = Math.max(1, Math.min(14,
                    1 + (int) Math.round(Math.log10(1.0 + rms * 120.0) * 8.5)));
            int[] k = quantizeReflectionCoefficients(frame);
            return LpcFrame.full(energy, voiced ? pitchIndexForLag(pitch.lag) : 0, k);
        }

        private static PitchGuess estimatePitch(double[] samples, int offset) {
            int bestLag = 64;
            double best = 0.0;
            double baseEnergy = 0.0;
            for (int i = 0; i < FRAME_SAMPLES; i++) {
                double v = offset + i < samples.length ? samples[offset + i] : 0.0;
                baseEnergy += v * v;
            }
            if (baseEnergy <= 1.0e-9) return new PitchGuess(bestLag, 0.0);
            for (int lag = 25; lag <= 140; lag++) {
                double corr = 0.0;
                double lagEnergy = 0.0;
                for (int i = 0; i < FRAME_SAMPLES - lag; i++) {
                    double a = offset + i < samples.length ? samples[offset + i] : 0.0;
                    double b = offset + i + lag < samples.length ? samples[offset + i + lag] : 0.0;
                    corr += a * b;
                    lagEnergy += b * b;
                }
                double norm = corr / Math.sqrt(Math.max(1.0e-12, baseEnergy * lagEnergy));
                if (norm > best) {
                    best = norm;
                    bestLag = lag;
                }
            }
            return new PitchGuess(bestLag, best);
        }

        private static int[] quantizeReflectionCoefficients(double[] frame) {
            double[] r = new double[LPC_ORDER + 1];
            for (int lag = 0; lag <= LPC_ORDER; lag++) {
                double sum = 0.0;
                for (int i = 0; i < FRAME_SAMPLES - lag; i++) {
                    sum += frame[i] * frame[i + lag];
                }
                r[lag] = sum;
            }
            if (r[0] <= 1.0e-9) return coeffs("a");
            double[] a = new double[LPC_ORDER + 1];
            double[] reflection = new double[LPC_ORDER];
            double error = r[0];
            for (int order = 1; order <= LPC_ORDER; order++) {
                double acc = r[order];
                for (int i = 1; i < order; i++) {
                    acc += a[i] * r[order - i];
                }
                double k = -acc / Math.max(1.0e-12, error);
                k = Math.max(-0.96, Math.min(0.96, k));
                reflection[order - 1] = k;
                double[] next = Arrays.copyOf(a, a.length);
                next[order] = k;
                for (int i = 1; i < order; i++) {
                    next[i] = a[i] + k * a[order - i];
                }
                a = next;
                error *= Math.max(0.02, 1.0 - k * k);
            }
            int[] out = new int[LPC_ORDER];
            for (int i = 0; i < LPC_ORDER; i++) {
                out[i] = nearestKIndex(K_TABLES_Q15[i], reflection[i]);
            }
            return out;
        }

        private static int nearestKIndex(int[] table, double target) {
            int targetQ15 = (int) Math.round(Math.max(-0.98, Math.min(0.98, target)) * 32768.0);
            int best = 0;
            int bestDiff = Integer.MAX_VALUE;
            for (int i = 0; i < table.length; i++) {
                int value = table[i];
                if ((value & 0x8000) != 0) value -= 0x10000;
                int diff = Math.abs(value - targetQ15);
                if (diff < bestDiff) {
                    bestDiff = diff;
                    best = i;
                }
            }
            return best;
        }

        private static WavPcm readPcm16Wav(byte[] data) throws Exception {
            if (data.length < 44 || !chunk(data, 0, "RIFF") || !chunk(data, 8, "WAVE")) {
                throw new IllegalStateException("请选择 PCM 16-bit WAV。");
            }
            int offset = 12;
            int channels = 0;
            int sampleRate = 0;
            int bits = 0;
            int dataOffset = -1;
            int dataSize = 0;
            while (offset + 8 <= data.length) {
                String id = new String(data, offset, 4, StandardCharsets.US_ASCII);
                int size = le32(data, offset + 4);
                int payload = offset + 8;
                if (payload + size > data.length) break;
                if ("fmt ".equals(id)) {
                    int format = le16(data, payload);
                    channels = le16(data, payload + 2);
                    sampleRate = le32(data, payload + 4);
                    bits = le16(data, payload + 14);
                    if (format != 1 || bits != 16 || channels < 1 || channels > 2) {
                        throw new IllegalStateException("只支持 PCM 16-bit mono/stereo WAV。");
                    }
                } else if ("data".equals(id)) {
                    dataOffset = payload;
                    dataSize = size;
                    break;
                }
                offset = payload + size + (size & 1);
            }
            if (sampleRate <= 0 || dataOffset < 0) {
                throw new IllegalStateException("WAV 缺少 fmt/data 块。");
            }
            int frameBytes = channels * 2;
            int maxFrames = Math.min(dataSize / frameBytes, sampleRate * LPC_LAB_WAV_MAX_SECONDS);
            double[] mono = new double[maxFrames];
            for (int i = 0; i < maxFrames; i++) {
                int pos = dataOffset + i * frameBytes;
                int left = (short) le16(data, pos);
                int sample = left;
                if (channels == 2) {
                    int right = (short) le16(data, pos + 2);
                    sample = (left + right) / 2;
                }
                mono[i] = sample / 32768.0;
            }
            return new WavPcm(sampleRate, mono);
        }

        private static double[] resampleTo10k(WavPcm pcm) {
            if (pcm.sampleRate == SAMPLE_RATE) return pcm.samples;
            int outCount = Math.max(1, (int) ((long) pcm.samples.length * SAMPLE_RATE / pcm.sampleRate));
            double[] out = new double[outCount];
            for (int i = 0; i < outCount; i++) {
                double sourcePos = (double) i * pcm.sampleRate / SAMPLE_RATE;
                int base = (int) sourcePos;
                double frac = sourcePos - base;
                double a = base < pcm.samples.length ? pcm.samples[base] : 0.0;
                double b = base + 1 < pcm.samples.length ? pcm.samples[base + 1] : a;
                out[i] = a + (b - a) * frac;
            }
            return out;
        }

        private static byte[] streamFromFrames(ArrayList<LpcFrame> frames) {
            BitWriter writer = new BitWriter();
            writer.put(0x6B, 8);
            for (LpcFrame frame : frames) {
                writer.put(frame.energy, 4);
                if (frame.energy == 0 || frame.energy == 15) continue;
                writer.put(frame.repeat, 1);
                writer.put(frame.pitch, 7);
                if (frame.repeat != 0) continue;
                writer.put(frame.k[0], 6);
                writer.put(frame.k[1], 6);
                writer.put(frame.k[2], 5);
                writer.put(frame.k[3], 5);
                if (frame.pitch != 0) {
                    writer.put(frame.k[4], 4);
                    writer.put(frame.k[5], 4);
                    writer.put(frame.k[6], 4);
                    writer.put(frame.k[7], 3);
                    writer.put(frame.k[8], 3);
                    writer.put(frame.k[9], 3);
                }
            }
            writer.put(15, 4);
            return writer.toByteArray();
        }

        private static byte[] hardwareBytes(byte[] logical) {
            byte[] out = new byte[logical.length];
            for (int i = 0; i < logical.length; i++) {
                out[i] = (byte) bitReverse(logical[i] & 0xFF);
            }
            return out;
        }

        private static int bitReverse(int value) {
            value = ((value >> 4) | (value << 4)) & 0xFF;
            value = ((value & 0xCC) >> 2) | ((value & 0x33) << 2);
            value = ((value & 0xAA) >> 1) | ((value & 0x55) << 1);
            return value & 0xFF;
        }

        private static int pitchIndexForHz(double hz) {
            if (hz <= 0.0) return 0;
            double target = (SAMPLE_RATE / hz) * 16.0;
            return nearestPitchIndex(target);
        }

        private static int pitchIndexForLag(int lag) {
            return nearestPitchIndex(lag * 16.0);
        }

        private static int nearestPitchIndex(double target) {
            int best = 1;
            double diff = Double.MAX_VALUE;
            for (int i = 1; i < PITCH_TABLE.length; i++) {
                double next = Math.abs(PITCH_TABLE[i] - target);
                if (next < diff) {
                    diff = next;
                    best = i;
                }
            }
            return best;
        }

        private static double tonePitchHz(int tone, int index, int total) {
            double pos = total <= 1 ? 0.0 : (double) index / (total - 1);
            if (tone == 1) return 188.0;
            if (tone == 2) return 145.0 + 58.0 * pos;
            if (tone == 3) {
                if (pos < 0.55) return 155.0 - 35.0 * (pos / 0.55);
                return 120.0 + 42.0 * ((pos - 0.55) / 0.45);
            }
            if (tone == 4) return 215.0 - 78.0 * pos;
            return 155.0;
        }

        private static int[] coeffs(String name) {
            switch (name) {
                case "a": return new int[]{49, 25, 20, 21, 11, 7, 6, 4, 6, 7};
                case "burst": return new int[]{63, 63, 31, 27, 13, 11, 11, 5, 6, 4};
                case "e": return new int[]{31, 22, 21, 16, 8, 5, 6, 3, 6, 7};
                case "f": return new int[]{63, 61, 30, 19, 9, 8, 8, 5, 6, 5};
                case "h": return new int[]{63, 30, 18, 19, 9, 7, 8, 4, 6, 5};
                case "i": return new int[]{60, 44, 19, 6, 1, 1, 5, 4, 7, 7};
                case "ih": return new int[]{48, 20, 15, 7, 4, 4, 7, 4, 6, 7};
                case "l": return new int[]{31, 12, 19, 17, 7, 4, 5, 3, 6, 7};
                case "m": return new int[]{4, 44, 22, 17, 5, 5, 5, 3, 5, 7};
                case "n": return new int[]{10, 18, 22, 15, 7, 4, 6, 3, 6, 7};
                case "ng": return new int[]{4, 34, 23, 17, 6, 4, 5, 3, 5, 7};
                case "o": return new int[]{13, 33, 27, 24, 9, 3, 4, 3, 6, 7};
                case "r": return new int[]{23, 42, 15, 8, 6, 6, 8, 3, 5, 7};
                case "s": return new int[]{63, 63, 31, 31, 15, 15, 15, 7, 7, 5};
                case "sh": return new int[]{63, 62, 31, 26, 13, 12, 12, 6, 6, 5};
                case "u": return new int[]{5, 52, 24, 14, 7, 3, 6, 3, 6, 7};
                case "v": return new int[]{42, 17, 15, 8, 4, 4, 7, 4, 6, 7};
                case "velar": return new int[]{63, 49, 22, 16, 8, 7, 8, 4, 6, 5};
                case "x": return new int[]{63, 63, 31, 30, 15, 13, 14, 7, 7, 5};
                default: return new int[]{49, 25, 20, 21, 11, 7, 6, 4, 6, 7};
            }
        }

        private static String[] asciiLines(String source, String pinyin) {
            String compact = source == null ? "" : source.replace("，", "").replace(",", "")
                    .replace("？", "").replace("?", "").trim();
            if ("我是盖瑞同学你也喜欢步步高么".equals(compact)) {
                return new String[]{"WO SHI GAI RUI TONG XUE", "NI YE XI HUAN BBK MA"};
            }
            String line = safeAscii(pinyin).toUpperCase(Locale.US);
            if (line.length() <= 28) return new String[]{line, "BBK LPC D6"};
            return new String[]{line.substring(0, 28),
                    line.substring(28, Math.min(line.length(), 56)).trim()};
        }

        private static String safeAscii(String text) {
            String raw = text == null ? "" : text;
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < raw.length() && out.length() < 56; i++) {
                char ch = raw.charAt(i);
                if (ch >= 32 && ch <= 126) {
                    out.append(ch);
                } else if (Character.isWhitespace(ch)) {
                    out.append(' ');
                }
            }
            String result = out.toString().replaceAll("\\s+", " ").trim();
            return result.isEmpty() ? "LPC LAB" : result;
        }

        private static boolean chunk(byte[] data, int offset, String text) {
            if (offset + text.length() > data.length) return false;
            for (int i = 0; i < text.length(); i++) {
                if (data[offset + i] != (byte) text.charAt(i)) return false;
            }
            return true;
        }

        private static int le16(byte[] data, int offset) {
            return (data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8);
        }

        private static int le32(byte[] data, int offset) {
            return (data[offset] & 0xFF)
                    | ((data[offset + 1] & 0xFF) << 8)
                    | ((data[offset + 2] & 0xFF) << 16)
                    | ((data[offset + 3] & 0xFF) << 24);
        }

        private static final class Unit {
            final String formant;
            final int count;
            final int energy;
            final boolean voiced;

            Unit(String formant, int count, int energy, boolean voiced) {
                this.formant = formant;
                this.count = count;
                this.energy = energy;
                this.voiced = voiced;
            }
        }

        private static final class PinyinParts {
            final String initial;
            final String finalPart;
            final int tone;

            PinyinParts(String initial, String finalPart, int tone) {
                this.initial = initial;
                this.finalPart = finalPart;
                this.tone = tone;
            }
        }

        private static final class PitchGuess {
            final int lag;
            final double correlation;

            PitchGuess(int lag, double correlation) {
                this.lag = lag;
                this.correlation = correlation;
            }
        }

        private static final class WavPcm {
            final int sampleRate;
            final double[] samples;

            WavPcm(int sampleRate, double[] samples) {
                this.sampleRate = sampleRate;
                this.samples = samples;
            }
        }

        private static final class EncodedLpcStream {
            final byte[] logicalBytes;
            final int frameCount;

            EncodedLpcStream(byte[] logicalBytes, int frameCount) {
                this.logicalBytes = logicalBytes;
                this.frameCount = frameCount;
            }
        }

        private static final class LpcFrame {
            final int energy;
            final int repeat;
            final int pitch;
            final int[] k;

            LpcFrame(int energy, int repeat, int pitch, int[] k) {
                this.energy = Math.max(0, Math.min(15, energy));
                this.repeat = repeat;
                this.pitch = Math.max(0, Math.min(127, pitch));
                this.k = k == null ? new int[LPC_ORDER] : Arrays.copyOf(k, LPC_ORDER);
            }

            static LpcFrame silent() {
                return new LpcFrame(0, 0, 0, null);
            }

            static LpcFrame repeat(int energy, int pitch) {
                return new LpcFrame(energy, 1, pitch, null);
            }

            static LpcFrame full(int energy, int pitch, int[] coeffs) {
                return new LpcFrame(energy, 0, pitch, coeffs);
            }
        }

        private static final class BitWriter {
            private final ByteArrayOutputStream out = new ByteArrayOutputStream();
            private int current;
            private int count;

            void put(int value, int bits) {
                for (int bit = bits - 1; bit >= 0; bit--) {
                    current = (current << 1) | ((value >> bit) & 1);
                    count++;
                    if (count == 8) {
                        out.write(current & 0xFF);
                        current = 0;
                        count = 0;
                    }
                }
            }

            byte[] toByteArray() {
                if (count > 0) {
                    out.write((current << (8 - count)) & 0xFF);
                    current = 0;
                    count = 0;
                }
                return out.toByteArray();
            }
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

    private static final class BbkKnownMusicTable {
        final String title;
        final String rootSignature;
        final int candidateCount;
        final String reason;
        final int[] playableTracks;

        BbkKnownMusicTable(String title, String rootSignature, int candidateCount,
                           String reason, int... playableTracks) {
            this.title = title;
            this.rootSignature = rootSignature;
            this.candidateCount = candidateCount;
            this.reason = reason;
            this.playableTracks = playableTracks;
        }
    }

    private static final BbkKnownMusicTable[] BBK_KNOWN_MUSIC_TABLE = {
            new BbkKnownMusicTable("027", "d5ec63ff70783ff7", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("033", "ece615075a0d6127", 6, "识别到 6 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("几何大师", "4092574bc9d4d9dd", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("英语单词步步高_初中版", "142c29aa268ecf58", 12, "已确认可播放", 6),
            new BbkKnownMusicTable("少儿数学宝", "a0ee1a066bc02ab7", 96, "已确认可播放", 11, 28, 89),
            new BbkKnownMusicTable("文件管理器", "41e609974829286b", 5, "识别到 5 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("032", "1dc7cc2b26617d1b", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("026", "4fe07bf941361ccc", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("030", "e8d58a4986f34a9e", 11, "已确认可播放", 9),
            new BbkKnownMusicTable("024", "5fd8727153a8d9b2", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("025", "ebbd72c07ab5d0a7", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("031", "3685fb5ff7b02bf1", 1, "识别到 1 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("019", "7d19167d2cac93e5", 9, "识别到 9 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("数风流人物", "8c424c727867c2a2", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("035", "d78f3717b753b18e", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("021", "b90c6e74969dc618", 22, "识别到 22 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("009", "61539bf7fbdc1146", 10, "识别到 10 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("步步高综合学习类软件集成", "06c51c17440b7a96", 96, "已确认可播放", 26),
            new BbkKnownMusicTable("BBGCDOS中英文操作系统2_0版", "0310604bbf4fb108", 94, "已确认可播放", 29, 32, 48, 49, 50, 51),
            new BbkKnownMusicTable("008", "a7f24540c97c085c", 3, "识别到 3 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("020", "aebb29e75d1043d9", 3, "识别到 3 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("034", "0b14f7176a653fac", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("022", "06571c1c9292a88e", 0, "未发现可识别的 BBK APU 音乐入口"),
            new BbkKnownMusicTable("036", "70277da5af9b022b", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("BBG_初二代数", "41b7f8e2acaaa679", 11, "识别到 11 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("037", "de7999ac63ba8999", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("023", "e71473f2ed232c0e", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("英语步步高_入门篇", "a9e0ccffcd6457c4", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("044", "9388dd14782a837c", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("050", "7e601eff917b4dc6", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("087", "36aaa25814a62c57", 0, "未发现可识别的 BBK APU 音乐入口"),
            new BbkKnownMusicTable("093", "971c38fafeff4e31", 5, "识别到 5 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("神奇画笔", "40ae0673573932c7", 22, "识别到 22 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("A-98电子盘内含bios文件", "379f92c4a90ed166", 7, "识别到 7 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("092", "971c38fafeff4e31", 5, "识别到 5 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("086", "190d6fff216a6e74", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("051", "f87a3ca97dd4b825", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("LOGO语言", "92ce581c050044e8", 93, "已确认可播放", 28, 31, 47, 48, 49, 50),
            new BbkKnownMusicTable("045", "6cebe82b5677a744", 11, "识别到 11 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("079", "5c7619043228c162", 7, "识别到 7 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("053", "e88145305a7372f4", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("047", "cf77f5c49bcba595", 11, "识别到 11 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("090", "15d74223652e8dc8", 3, "识别到 3 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("084", "3ea68081b55b46fe", 0, "未发现可识别的 BBK APU 音乐入口"),
            new BbkKnownMusicTable("BBG_初二几何上", "8eb3591c9dec672c", 12, "识别到 12 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("085", "70518d664a6c7ab1", 70, "已确认可播放", 45),
            new BbkKnownMusicTable("004-学DOSV2", "6cc9b80eb513311c", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("091", "432ee37e3272091a", 5, "识别到 5 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("智力训练365A_缺失补充", "bc300530b930c4a7", 3, "识别到 3 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("046", "6a20f07d35ae6e06", 13, "识别到 13 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("步步高开发系统BASM_EDIT_DEBUG", "23fd1dc93698f6f5", 38, "已确认可播放", 8, 9, 10, 11),
            new BbkKnownMusicTable("056", "af3ba43ed1a159d9", 96, "已确认可播放", 15, 16, 17, 18, 83, 86),
            new BbkKnownMusicTable("042", "413ea6e03df4c5e2", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("095", "971c38fafeff4e31", 5, "识别到 5 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("081", "f21b0655d2e13f32", 25, "已确认可播放", 15, 16, 17, 18),
            new BbkKnownMusicTable("智力训练365A", "bc300530b930c4a7", 3, "识别到 3 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("094", "971c38fafeff4e31", 5, "识别到 5 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("043", "535f6f07d911ae5d", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("应用题大全", "8967c893fed40806", 1, "识别到 1 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("057", "16610e57dfad8682", 93, "已确认可播放", 28, 31, 47, 48, 49, 50),
            new BbkKnownMusicTable("041", "e1d2d63a407b4fc1", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("055", "8a9ba624de8235d9", 3, "识别到 3 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("069", "38fb69b73f7ebe07", 96, "识别到 96 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("082", "7eb075c595cdb345", 0, "未发现可识别的 BBK APU 音乐入口"),
            new BbkKnownMusicTable("096", "df7ded50f577c243", 5, "识别到 5 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("WPS文字处理中文浮点BASIC语言G-BASIC语言", "631a85fa80cfa4e6", 38, "已确认可播放", 8, 9, 10, 11),
            new BbkKnownMusicTable("智力训练365B", "1c12b146e2d784dd", 0, "未发现可识别的 BBK APU 音乐入口"),
            new BbkKnownMusicTable("097", "de879be4b0ecaa3d", 17, "识别到 17 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("083", "4b0ba8174c6eea01", 7, "识别到 7 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("068", "0e7764ab472ac7d6", 96, "识别到 96 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("步步高WPS文字处理系统2_1版", "1603cd76a8fd5066", 0, "未发现可识别的 BBK APU 音乐入口"),
            new BbkKnownMusicTable("054", "73723d38f1f76841", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("040", "12b1ea22cdf59220", 12, "已确认可播放", 9),
            new BbkKnownMusicTable("059", "4a081c7713b4891d", 96, "已确认可播放", 45),
            new BbkKnownMusicTable("065", "8fbb720487542f56", 96, "已确认可播放", 34, 37, 70, 87),
            new BbkKnownMusicTable("071", "16610e57dfad8682", 93, "已确认可播放", 28, 31, 47, 48, 49, 50),
            new BbkKnownMusicTable("组词大赛_原子对接", "1f4a5f941cbe80e2", 6, "识别到 6 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("步步高家政管理软件系列", "a03ea69571b76383", 3, "识别到 3 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("070", "bb40a7d6fe7f9049", 96, "识别到 96 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("064", "0f40be284e3d4105", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("058", "23fd1dc93698f6f5", 38, "已确认可播放", 8, 9, 10, 11),
            new BbkKnownMusicTable("072", "23fd1dc93698f6f5", 38, "已确认可播放", 8, 9, 10, 11),
            new BbkKnownMusicTable("066", "a5008c0ef8fb7152", 67, "已确认可播放", 26),
            new BbkKnownMusicTable("099", "9889fa86daa6b8df", 96, "已确认可播放", 34, 37, 70, 87),
            new BbkKnownMusicTable("098", "de879be4b0ecaa3d", 17, "识别到 17 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("067", "8cdb06034300f89d", 96, "识别到 96 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("073", "4a081c7713b4891d", 96, "已确认可播放", 45),
            new BbkKnownMusicTable("077", "169859753320e597", 96, "识别到 96 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("063", "1a5e8025b6e83085", 67, "已确认可播放", 45),
            new BbkKnownMusicTable("088", "4c9985bcfe11f969", 1, "识别到 1 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("089", "3a0294252097e766", 1, "识别到 1 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("A-7M", "fe9071cf42cf9f6c", 46, "已确认可播放", 17, 18, 19, 20),
            new BbkKnownMusicTable("062", "d4237b4b6f6d774a", 0, "未发现可识别的 BBK APU 音乐入口"),
            new BbkKnownMusicTable("076", "e071e68e18a6d3a6", 68, "已确认可播放", 45),
            new BbkKnownMusicTable("060", "7f5e9cf26c2eabe3", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("074", "7f5e9cf26c2eabe3", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("048", "5a6c8a7ff34cd032", 12, "识别到 12 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("认知能力测试", "dbd7a7deb49c4b93", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("049", "59d9e5f613f12dc1", 12, "识别到 12 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("075", "e3752d1ae57d8143", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("061", "675ae197e9f4ab45", 0, "未发现可识别的 BBK APU 音乐入口"),
            new BbkKnownMusicTable("步步高DEMO演示系统", "8198a9204c424c0b", 2, "已确认可播放", 1, 2),
            new BbkKnownMusicTable("006", "73c36d4f7f5548c3", 11, "识别到 11 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("012", "8b3ff01767cee50a", 7, "识别到 7 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("013", "49695c569cf46718", 5, "识别到 5 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("007", "af3ba43ed1a159d9", 96, "已确认可播放", 15, 16, 17, 18, 83, 86),
            new BbkKnownMusicTable("039", "b2ba03c8c407f0c0", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("011", "f8444f6325ca9718", 0, "未发现可识别的 BBK APU 音乐入口"),
            new BbkKnownMusicTable("005", "ff8d7feb5b7f0432", 19, "识别到 19 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("轻轻松松学DOS", "d086e21a08b92edf", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("步步高软盘播放FCMTV", "936ebe645c68f62a", 10, "识别到 10 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("BBK视窗98", "6605c888809a838a", 96, "已确认可播放", 34, 37, 70, 87),
            new BbkKnownMusicTable("004", "7f5e9cf26c2eabe3", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("038", "ec636da0342f4696", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("步步高电字表格", "b729351f13a7c0bd", 0, "未发现可识别的 BBK APU 音乐入口"),
            new BbkKnownMusicTable("014", "e497e42576a621a9", 0, "未发现可识别的 BBK APU 音乐入口"),
            new BbkKnownMusicTable("000", "8b1dfd84cbd273b2", 56, "已确认可播放", 27, 28, 29, 30),
            new BbkKnownMusicTable("028", "e864c0b88b240815", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("029", "c17356e39ef0c5e6", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("001", "85a5ca3b48141e98", 56, "已确认可播放", 8, 9, 10, 11),
            new BbkKnownMusicTable("015", "7b2a902539e46739", 2, "已确认可播放", 1, 2),
            new BbkKnownMusicTable("003", "4a081c7713b4891d", 96, "已确认可播放", 45),
            new BbkKnownMusicTable("017", "1df2b834a65da4b7", 7, "识别到 7 个候选入口，但独立 APU 持续发声探针未通过"),
            new BbkKnownMusicTable("002", "290b410f0af94ede", 2, "识别到 2 个候选入口，但独立 APU 持续发声探针未通过")
    };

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

    private static final class GraEntry {
        final String name;
        final byte[] data;

        GraEntry(String name, byte[] data) {
            this.name = name;
            this.data = data;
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
                boolean diskAccess = diskLedView.setActive(nativeDiskAccess());
                setCurrentImageLoading(currentDevice.machine == MACHINE_BBK && diskAccess);
                diskSaveButton.setDirty(nativeDiskDirty());
                autoSwitchToMouseModeIfRequested();
                pollVirtualPrinter();
            } else {
                diskLedView.setActive(false);
                setCurrentImageLoading(false);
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
                    boolean diskAccess = diskLedView.setActive(nativeDiskAccess());
                    setCurrentImageLoading(currentDevice.machine == MACHINE_BBK && diskAccess);
                    diskSaveButton.setDirty(nativeDiskDirty());
                    nextSb2kIndicatorMs = now + 100;
                }
                autoSwitchToMouseModeIfRequested();
                pollVirtualPrinter();
            } else {
                diskLedView.setActive(false);
                setCurrentImageLoading(false);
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
        setupAppLogging();
        ensureUserImageDirectories();
        appendBasicLog("启动: onCreate version=" + getAppVersionName()
                + " debug=" + isDebugBuild());
        appendDebugLog("App onCreate");
        if (!isReleaseAuthorizationReady()) {
            showReleaseAuthorizationGate();
            return;
        }

        showHome();
        handleLaunchIntent(getIntent());
        promptForPublicStorageAccessIfNeeded();
    }

    private void continueAfterReleaseAuthorization() {
        appendDebugLog("release authorization accepted");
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
        boolean landscape = isLandscapeMode();

        HomeRootLayout homeRoot = new HomeRootLayout(this);
        homeRoot.setBackgroundColor(0xFF05080A);
        HomeMatrixRainView matrixRain = new HomeMatrixRainView(this);
        homeRoot.addView(matrixRain, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.NO_GRAVITY);
        root.setPadding(dp(18), landscape ? dp(20) : dp(46), dp(18), landscape ? dp(14) : dp(20));
        homeRoot.addView(root, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        RetroLcdTextView brand = makeRetroLcdText("6502 Emulator",
                0xFF4AE283, landscape ? 18 : 20, true, Gravity.CENTER, true);
        brand.setAlpha(0.92f);
        LinearLayout.LayoutParams brandParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, landscape ? dp(34) : dp(42));
        brandParams.topMargin = landscape ? dp(4) : dp(18);
        root.addView(brand, brandParams);

        HorizontalScrollView pager = makeHomeIconPager(landscape);
        LinearLayout.LayoutParams pagerParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        pagerParams.topMargin = landscape ? dp(10) : dp(16);
        root.addView(pager, pagerParams);

        LinearLayout footer = makeHomeFooter();
        root.addView(footer, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, landscape ? dp(70) : dp(76)));

        setContentView(homeRoot, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        applyRequestedFrameRate(homeRoot, 0f);
        applyHomeSafeAreaInsets(root);
    }

    private LinearLayout makeHomeIcon(String label, int iconResId) {
        return makeHomeIcon(label, iconResId, false);
    }

    private HorizontalScrollView makeHomeIconPager(boolean landscape) {
        HorizontalScrollView pager = new HorizontalScrollView(this);
        pager.setHorizontalScrollBarEnabled(false);
        pager.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        pager.setFillViewport(false);
        pager.setSmoothScrollingEnabled(true);

        LinearLayout pages = new LinearLayout(this);
        pages.setOrientation(LinearLayout.HORIZONTAL);
        pages.setGravity(Gravity.START | Gravity.TOP);
        pager.addView(pages, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        ArrayList<DeviceProfile> profiles = new ArrayList<>();
        Collections.addAll(profiles,
                BBK_PROFILE,
                SB2K_PROFILE,
                YUXING_98_PROFILE,
                YUXING_VCD_PLAYER_PROFILE,
                BBK5980_PROFILE);

        int pageWidth = homeIconPageWidth();
        int pageCount = Math.max(1,
                (profiles.size() + HOME_ICONS_PER_PAGE - 1) / HOME_ICONS_PER_PAGE);
        for (int page = 0; page < pageCount; page++) {
            LinearLayout pageView = new LinearLayout(this);
            pageView.setOrientation(LinearLayout.VERTICAL);
            pageView.setGravity(Gravity.START | Gravity.TOP);
            LinearLayout.LayoutParams pageParams = new LinearLayout.LayoutParams(
                    pageWidth, LinearLayout.LayoutParams.MATCH_PARENT);
            if (page + 1 < pageCount) pageParams.rightMargin = dp(18);
            pages.addView(pageView, pageParams);

            int first = page * HOME_ICONS_PER_PAGE;
            int rows = (HOME_ICONS_PER_PAGE + HOME_ICON_COLUMNS - 1) / HOME_ICON_COLUMNS;
            for (int rowIndex = 0; rowIndex < rows; rowIndex++) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.START | Gravity.TOP);
                LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
                if (rowIndex > 0) rowParams.topMargin = landscape ? dp(6) : dp(10);
                pageView.addView(row, rowParams);

                for (int col = 0; col < HOME_ICON_COLUMNS; col++) {
                    int index = first + rowIndex * HOME_ICON_COLUMNS + col;
                    if (index >= profiles.size() || index >= first + HOME_ICONS_PER_PAGE) break;
                    addHomeDeviceIcon(row, profiles.get(index), landscape, col);
                }
            }
        }
        return pager;
    }

    private void addHomeDeviceIcon(LinearLayout row, DeviceProfile profile,
                                   boolean landscape, int column) {
        LinearLayout item = makeHomeIcon(profile.name, profile.iconResId, true);
        item.setOnClickListener(v -> showDeviceEmulator(profile, true));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                landscape ? dp(88) : dp(98),
                landscape ? dp(112) : dp(130));
        if (column > 0) params.leftMargin = landscape ? dp(8) : dp(10);
        row.addView(item, params);
    }

    private int homeIconPageWidth() {
        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        return Math.max(dp(280), screenWidth - dp(36));
    }

    private LinearLayout makeHomeIcon(String label, int iconResId, boolean compact) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER_HORIZONTAL);
        item.setClickable(true);
        item.setFocusable(true);
        item.setPadding(dp(4), dp(4), dp(4), dp(4));

        ImageView icon = new ImageView(this);
        icon.setImageResource(iconResId);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setAdjustViewBounds(false);
        icon.setContentDescription(label);
        item.addView(icon, new LinearLayout.LayoutParams(
                compact ? dp(76) : dp(116),
                compact ? dp(84) : dp(142)));

        TextView name = new TextView(this);
        name.setText(label);
        name.setTextColor(0xFFEAF0F4);
        name.setTextSize(compact ? 11 : 14);
        name.setGravity(Gravity.CENTER);
        name.setMaxLines(2);
        name.setIncludeFontPadding(false);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        nameParams.topMargin = compact ? dp(5) : dp(10);
        item.addView(name, nameParams);
        return item;
    }

    private LinearLayout makeHomeFooter() {
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setGravity(Gravity.CENTER_HORIZONTAL);

        LinearLayout links = new LinearLayout(this);
        links.setOrientation(LinearLayout.HORIZONTAL);
        links.setGravity(Gravity.CENTER_VERTICAL);

        RetroLcdTextView privacy = makeRetroFooterButton("隐私");
        privacy.setOnClickListener(v -> showPrivacyDialog());
        links.addView(privacy, new LinearLayout.LayoutParams(0, dp(38), 1f));

        RetroLcdTextView tools = makeRetroFooterButton("Tools");
        tools.setPixelTextColor(0xFF4AE283);
        tools.setOnClickListener(v -> showTools());
        links.addView(tools, new LinearLayout.LayoutParams(0, dp(38), 1f));

        RetroLcdTextView about = makeRetroFooterButton("About");
        about.setOnClickListener(v -> showAboutDialog());
        links.addView(about, new LinearLayout.LayoutParams(0, dp(38), 1f));
        footer.addView(links, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(38)));

        RetroLcdGlyphTextView version = makeHomeFooterGlyphText("V" + getAppVersionName(),
                0xFF8EA7A0);
        version.setAlpha(0.68f);
        footer.addView(version, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(16)));

        RetroLcdGlyphTextView author = makeHomeFooterGlyphText("GARY LEE",
                0xFF4AE283);
        author.setAlpha(0.58f);
        footer.addView(author, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(16)));
        return footer;
    }

    private RetroLcdGlyphTextView makeHomeFooterGlyphText(String text, int color) {
        RetroLcdGlyphTextView view = new RetroLcdGlyphTextView(this);
        view.setText(text);
        view.setPixelTextColor(color);
        view.setCellDp(isLandscapeMode() ? 1.55f : 1.75f);
        view.setGravity(Gravity.CENTER);
        view.setPadding(0, 0, 0, 0);
        return view;
    }

    private RetroLcdTextView makeRetroFooterButton(String text) {
        RetroLcdTextView button = makeRetroLcdText(text, 0xFF8EC8FF,
                10, true, Gravity.CENTER, true);
        button.setClickable(true);
        button.setFocusable(true);
        button.setContentDescription(text);
        return button;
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
        showRetroMessageDialog("隐私 / Privacy", PRIVACY_TEXT);
    }

    private void showAboutDialog() {
        showRetroMessageDialog("About", ABOUT_TEXT);
    }

    private boolean isReleaseAuthorizationReady() {
        if (isDebugBuild()) return true;
        if (isReleaseLicenseStored()) {
            updateReleaseAuthTimeWatermark(System.currentTimeMillis(), SystemClock.elapsedRealtime());
            return true;
        }
        return false;
    }

    private void showReleaseAuthorizationGate() {
        FrameLayout shell = new FrameLayout(this);
        shell.setBackgroundColor(0xFF05080A);
        shell.addView(new HomeMatrixRainView(this), new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(shell, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        shell.post(this::showReleaseAuthorizationDialog);
    }

    private void showReleaseAuthorizationDialog() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(16), dp(18), dp(10));
        content.setBackground(makeRetroPanelDrawable(0xF2111714, 0x774AE283, dp(8), dp(1)));

        RetroLcdTextView title = makeRetroLcdText("应用授权",
                0xFF4AE283, 16, true, Gravity.CENTER, true);
        content.addView(title, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(42)));

        RetroPixelTextView hint = makeRetroPixelText("请输入授权码",
                0xFFE8FFF1, 13, true, Gravity.CENTER);
        LinearLayout.LayoutParams hintParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(32));
        hintParams.topMargin = dp(8);
        content.addView(hint, hintParams);

        TextView device = new TextView(this);
        device.setText("机器码：" + releaseNumericDeviceCode());
        styleRetroTextView(device, 0xFF8EA7A0, 12, false);
        device.setGravity(Gravity.CENTER);
        device.setPadding(0, dp(8), 0, dp(8));
        device.setOnClickListener(v -> copyToClipboard("机器码", releaseNumericDeviceCode()));
        content.addView(device, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setTextColor(0xFFE8FFF1);
        input.setHintTextColor(0x668EA7A0);
        input.setHint("授权码");
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(16)});
        input.setTextSize(18);
        input.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        input.setGravity(Gravity.CENTER);
        input.setIncludeFontPadding(false);
        input.setPadding(dp(10), 0, dp(10), 0);
        input.setBackground(makeRetroPanelDrawable(0xFF06100C, 0xAA4AE283, dp(4), dp(1)));
        LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(44));
        inputParams.topMargin = dp(8);
        content.addView(input, inputParams);

        TextView error = new TextView(this);
        styleRetroTextView(error, 0xFFFF7777, 12, false);
        error.setGravity(Gravity.CENTER);
        error.setPadding(0, dp(8), 0, 0);
        content.addView(error, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(34)));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(content)
                .setPositiveButton("激活", null)
                .setNegativeButton("退出", (d, which) -> finish())
                .create();
        dialog.setCancelable(false);
        dialog.setCanceledOnTouchOutside(false);
        dialog.setOnShowListener(d -> {
            styleRetroDialogButton(dialog.getButton(AlertDialog.BUTTON_POSITIVE), 0xFF4AE283);
            styleRetroDialogButton(dialog.getButton(AlertDialog.BUTTON_NEGATIVE), 0xFF8EA7A0);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                    ReleaseAuthResult result = verifyReleaseAuthorizationCode(input.getText().toString());
                    if (result.ok) {
                        dialog.dismiss();
                        continueAfterReleaseAuthorization();
                    } else {
                        error.setText(result.message);
                    }
                });
        });
        dialog.show();
        input.requestFocus();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        }
    }

    private ReleaseAuthResult verifyReleaseAuthorizationCode(String rawCode) {
        String code = normalizeReleaseAuthCode(rawCode);
        if (code.length() != 8) {
            appendBasicLog("授权失败: 格式错误");
            return new ReleaseAuthResult(false, "授权码无效或已过期。");
        }
        long now = System.currentTimeMillis();
        long elapsed = SystemClock.elapsedRealtime();
        if (matchesAnyPermanentReleaseDeviceAuthCode(code, BuildConfig.VERSION_CODE)) {
            if (!storeReleaseLicense(now, elapsed)) {
                appendBasicLog("授权失败: 保存授权状态失败");
                return new ReleaseAuthResult(false, "授权保存失败，请重试。");
            }
            appendBasicLog("授权成功: 设备永久授权");
            return new ReleaseAuthResult(true, "");
        }
        if (!isReleaseAuthClockValid(now, elapsed)) {
            appendBasicLog("授权失败: 系统时间异常");
            return new ReleaseAuthResult(false, "系统时间异常，请校准时间后重试。");
        }
        boolean matched = matchesReleaseAuthCode(code, false, now);
        if (!matched) {
            appendBasicLog("授权失败: 口令不匹配");
            updateReleaseAuthTimeWatermark(now, elapsed);
            return new ReleaseAuthResult(false, "授权码无效或已过期。");
        }
        if (!storeReleaseLicense(now, elapsed)) {
            appendBasicLog("授权失败: 保存授权状态失败");
            return new ReleaseAuthResult(false, "授权保存失败，请重试。");
        }
        appendBasicLog("授权成功");
        return new ReleaseAuthResult(true, "");
    }

    private String normalizeReleaseAuthCode(String text) {
        if (text == null) return "";
        StringBuilder out = new StringBuilder(8);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= '0' && c <= '9') out.append(c);
        }
        return out.toString();
    }

    private String generateReleaseAuthCode(boolean deviceBound, long wallTimeMs) {
        return generateReleaseAuthCode(deviceBound, wallTimeMs, releaseNumericDeviceCode());
    }

    private String generateReleaseAuthCode(boolean deviceBound, long wallTimeMs, String deviceCode) {
        if (deviceBound) {
            return generatePermanentReleaseDeviceAuthCode(deviceCode, BuildConfig.VERSION_CODE);
        }
        long slot = Math.max(0L,
                wallTimeMs / authWindowMsForMinutes(AUTH_GLOBAL_DEFAULT_WINDOW_MINUTES));
        return generateWindowedGlobalReleaseAuthCodeForSlot(
                slot, AUTH_GLOBAL_DEFAULT_WINDOW_MINUTES, BuildConfig.VERSION_CODE);
    }

    private String generateReleaseAuthCode(boolean deviceBound, long wallTimeMs,
                                           String deviceCode, DebugAuthVersion version) {
        if (deviceBound && version != null && version.devicePermanent) {
            return generatePermanentReleaseDeviceAuthCode(deviceCode, version.versionCode);
        }
        int versionCode = version == null ? BuildConfig.VERSION_CODE : version.versionCode;
        long slot = Math.max(0L,
                wallTimeMs / authWindowMsForMinutes(AUTH_GLOBAL_DEFAULT_WINDOW_MINUTES));
        return generateWindowedGlobalReleaseAuthCodeForSlot(
                slot, AUTH_GLOBAL_DEFAULT_WINDOW_MINUTES, versionCode);
    }

    private boolean matchesReleaseAuthCode(String code, boolean deviceBound, long wallTimeMs) {
        if (deviceBound) {
            return matchesAnyPermanentReleaseDeviceAuthCode(code, BuildConfig.VERSION_CODE);
        }
        return matchesWindowedGlobalReleaseAuthCode(code, wallTimeMs);
    }

    private boolean matchesPermanentReleaseDeviceAuthCode(String code, String deviceCode,
                                                          int versionCode) {
        return code.equals(generatePermanentReleaseDeviceAuthCode(deviceCode, versionCode));
    }

    private boolean matchesAnyPermanentReleaseDeviceAuthCode(String code, int versionCode) {
        return matchesPermanentReleaseDeviceAuthCode(code, releaseNumericDeviceCode(), versionCode)
                || matchesPermanentReleaseDeviceAuthCode(code, releaseDeviceCode(), versionCode);
    }

    private String generatePermanentReleaseDeviceAuthCode(String deviceCode, int versionCode) {
        String normalizedDevice = normalizeReleaseDeviceCode(deviceCode);
        if (normalizedDevice.isEmpty()) normalizedDevice = releaseNumericDeviceCode();
        String material = "BBK-AUTH|v2|device-permanent|"
                + normalizedDevice + "|" + getPackageName() + "|" + versionCode;
        byte[] mac = hmacSha256(releaseAuthSecret(), material.getBytes(StandardCharsets.UTF_8));
        return releaseAuthCodeFromMac(mac);
    }

    private boolean matchesWindowedGlobalReleaseAuthCode(String code, long wallTimeMs) {
        for (int minutes = AUTH_GLOBAL_MIN_WINDOW_MINUTES;
             minutes <= AUTH_GLOBAL_MAX_WINDOW_MINUTES; minutes++) {
            long slot = Math.max(0L, wallTimeMs / authWindowMsForMinutes(minutes));
            for (int delta = 0; delta <= AUTH_GLOBAL_FUTURE_SLOT_ACCEPT; delta++) {
                if (code.equals(generateWindowedGlobalReleaseAuthCodeForSlot(
                        slot + delta, minutes, BuildConfig.VERSION_CODE))) {
                    return true;
                }
            }
        }
        return false;
    }

    private String generateWindowedGlobalReleaseAuthCodeForSlot(long slot, int windowMinutes,
                                                                int versionCode) {
        int minutes = clampAuthWindowMinutes(windowMinutes);
        String material = "BBK-AUTH|v3|global-window|ANY|"
                + slot + "|" + minutes + "|" + getPackageName() + "|" + versionCode;
        byte[] mac = hmacSha256(releaseAuthSecret(), material.getBytes(StandardCharsets.UTF_8));
        return releaseAuthCodeFromMac(mac);
    }

    private long authWindowMsForMinutes(int minutes) {
        return (long) clampAuthWindowMinutes(minutes) * 60L * 1000L;
    }

    private int clampAuthWindowMinutes(int minutes) {
        return Math.max(AUTH_GLOBAL_MIN_WINDOW_MINUTES,
                Math.min(AUTH_GLOBAL_MAX_WINDOW_MINUTES, minutes));
    }

    private String releaseAuthCodeFromMac(byte[] mac) {
        if (mac.length < 20) return "00000000";
        int offset = mac[mac.length - 1] & 0x0F;
        int binary = ((mac[offset] & 0x7F) << 24)
                | ((mac[offset + 1] & 0xFF) << 16)
                | ((mac[offset + 2] & 0xFF) << 8)
                | (mac[offset + 3] & 0xFF);
        return String.format(Locale.US, "%08d", binary % 100_000_000);
    }

    private String normalizeReleaseDeviceCode(String text) {
        if (text == null) return "";
        StringBuilder raw = new StringBuilder(16);
        for (int i = 0; i < text.length(); i++) {
            char c = Character.toUpperCase(text.charAt(i));
            if ((c >= '0' && c <= '9') || (c >= 'A' && c <= 'F')) {
                raw.append(c);
            }
        }
        if (raw.length() == 0) return "";
        StringBuilder grouped = new StringBuilder(raw.length() + raw.length() / 4);
        for (int i = 0; i < raw.length(); i++) {
            if (i > 0 && i % 4 == 0) grouped.append('-');
            grouped.append(raw.charAt(i));
        }
        return grouped.toString();
    }

    private byte[] releaseAuthSecret() {
        byte[] secret = new byte[AUTH_SECRET_MASKED.length];
        for (int i = 0; i < secret.length; i++) {
            secret[i] = (byte) (AUTH_SECRET_MASKED[i] ^ ((i * 73 + 0x5A) & 0xFF));
        }
        return secret;
    }

    private byte[] hmacSha256(byte[] key, byte[] message) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(message);
        } catch (Exception e) {
            return new byte[0];
        }
    }

    private boolean isReleaseLicenseStored() {
        try {
            String encoded = authPrefs().getString(AUTH_LICENSE_BLOB, "");
            if (encoded == null || encoded.isEmpty()) return false;
            JSONObject object = new JSONObject(decryptReleaseAuthText(encoded));
            String storedDevice = object.optString("device");
            return object.optBoolean("authorized")
                    && getPackageName().equals(object.optString("package"))
                    && (releaseNumericDeviceCode().equals(storedDevice)
                    || releaseDeviceCode().equals(storedDevice))
                    && releaseSignatureDigest().equals(object.optString("signature"));
        } catch (Exception e) {
            return false;
        }
    }

    private boolean storeReleaseLicense(long wallTimeMs, long elapsedMs) {
        try {
            JSONObject object = new JSONObject();
            object.put("authorized", true);
            object.put("package", getPackageName());
            object.put("device", releaseNumericDeviceCode());
            object.put("signature", releaseSignatureDigest());
            object.put("created", wallTimeMs);
            authPrefs().edit()
                    .putString(AUTH_LICENSE_BLOB, encryptReleaseAuthText(object.toString()))
                    .apply();
            updateReleaseAuthTimeWatermark(wallTimeMs, elapsedMs);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private boolean isReleaseAuthClockValid(long wallTimeMs, long elapsedMs) {
        if (wallTimeMs < AUTH_NOT_BEFORE_MS) return false;
        AuthTimeState state = readReleaseAuthTimeState();
        if (state != null) {
            if (wallTimeMs + AUTH_ROLLBACK_GRACE_MS < state.wallTimeMs) {
                return false;
            }
            if (elapsedMs >= state.elapsedMs) {
                long expectedWall = state.wallTimeMs + (elapsedMs - state.elapsedMs);
                if (wallTimeMs + AUTH_ROLLBACK_GRACE_MS < expectedWall) {
                    return false;
                }
            }
        }
        updateReleaseAuthTimeWatermark(wallTimeMs, elapsedMs);
        return true;
    }

    private AuthTimeState readReleaseAuthTimeState() {
        try {
            String encoded = authPrefs().getString(AUTH_TIME_BLOB, "");
            if (encoded == null || encoded.isEmpty()) return null;
            JSONObject object = new JSONObject(decryptReleaseAuthText(encoded));
            return new AuthTimeState(object.optLong("wall"), object.optLong("elapsed"));
        } catch (Exception e) {
            return null;
        }
    }

    private void updateReleaseAuthTimeWatermark(long wallTimeMs, long elapsedMs) {
        if (isDebugBuild() || wallTimeMs < AUTH_NOT_BEFORE_MS) return;
        try {
            AuthTimeState old = readReleaseAuthTimeState();
            long wall = old == null ? wallTimeMs : Math.max(old.wallTimeMs, wallTimeMs);
            long elapsed = old == null ? elapsedMs : Math.max(old.elapsedMs, elapsedMs);
            JSONObject object = new JSONObject();
            object.put("wall", wall);
            object.put("elapsed", elapsed);
            authPrefs().edit()
                    .putString(AUTH_TIME_BLOB, encryptReleaseAuthText(object.toString()))
                    .apply();
        } catch (Exception ignored) {
        }
    }

    private SharedPreferences authPrefs() {
        return getSharedPreferences(AUTH_PREFS, MODE_PRIVATE);
    }

    private String encryptReleaseAuthText(String plainText) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, releaseAuthKey());
        byte[] iv = cipher.getIV();
        byte[] encrypted = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
        return Base64.encodeToString(iv, Base64.NO_WRAP)
                + ":"
                + Base64.encodeToString(encrypted, Base64.NO_WRAP);
    }

    private String decryptReleaseAuthText(String encoded) throws Exception {
        String[] parts = encoded.split(":", 2);
        if (parts.length != 2) throw new IllegalArgumentException("Bad auth blob.");
        byte[] iv = Base64.decode(parts[0], Base64.NO_WRAP);
        byte[] encrypted = Base64.decode(parts[1], Base64.NO_WRAP);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, releaseAuthKey(), new GCMParameterSpec(128, iv));
        return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
    }

    private SecretKey releaseAuthKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);
        KeyStore.Entry entry = keyStore.getEntry(AUTH_KEY_ALIAS, null);
        if (entry instanceof KeyStore.SecretKeyEntry) {
            return ((KeyStore.SecretKeyEntry) entry).getSecretKey();
        }
        KeyGenerator generator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(AUTH_KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build());
        return generator.generateKey();
    }

    private String releaseDeviceCode() {
        String androidId = Settings.Secure.getString(getContentResolver(), Settings.Secure.ANDROID_ID);
        String hash = sha256(getPackageName() + "|" + (androidId == null ? "unknown" : androidId));
        String code = hash.length() >= 12 ? hash.substring(0, 12) : hash;
        return code.toUpperCase(Locale.US).replaceAll("(.{4})(?=.)", "$1-");
    }

    private String releaseNumericDeviceCode() {
        String androidId = Settings.Secure.getString(getContentResolver(), Settings.Secure.ANDROID_ID);
        String hash = sha256("NUMERIC|" + getPackageName() + "|"
                + (androidId == null ? "unknown" : androidId));
        long value = 0L;
        for (int i = 0; i < Math.min(15, hash.length()); i++) {
            int digit = Character.digit(hash.charAt(i), 16);
            if (digit < 0) continue;
            value = ((value << 4) | digit) & 0x7FFFFFFFFFFFFFFFL;
        }
        String code = String.format(Locale.US, "%012d", value % 1_000_000_000_000L);
        return code.replaceAll("(.{4})(?=.)", "$1-");
    }

    private String releaseSignatureDigest() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(
                    getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
            Signature[] signatures;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                SigningInfo signingInfo = info.signingInfo;
                signatures = signingInfo != null && signingInfo.hasMultipleSigners()
                        ? signingInfo.getApkContentsSigners()
                        : (signingInfo != null ? signingInfo.getSigningCertificateHistory() : null);
            } else {
                PackageInfo legacy = getPackageManager().getPackageInfo(
                        getPackageName(), PackageManager.GET_SIGNATURES);
                signatures = legacy.signatures;
            }
            if (signatures == null || signatures.length == 0) return "";
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(signatures[0].toByteArray());
            StringBuilder out = new StringBuilder(hash.length * 2);
            for (byte value : hash) {
                out.append(String.format(Locale.US, "%02x", value & 0xFF));
            }
            return out.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private void copyToClipboard(String label, String text) {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (clipboard == null || text == null) return;
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text));
        Toast.makeText(this, label + "已复制", Toast.LENGTH_SHORT).show();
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
        stopApuExportThread();
        cancelEightBitMediaTask();
        stopLpcLabRuntime();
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
        clearGraPreviewBitmap();
    }

    private void showTools() {
        prepareToolsMode();
        apuPlayerUiActive = false;
        boolean landscape = isLandscapeMode();

        FrameLayout shell = new FrameLayout(this);
        shell.setBackgroundColor(0xFF05080A);
        shell.addView(new HomeMatrixRainView(this), new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), landscape ? dp(20) : dp(34), dp(18), dp(16));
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
        title.setGravity(Gravity.CENTER);
        title.setIncludeFontPadding(false);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        titleParams.leftMargin = dp(10);
        top.addView(title, titleParams);

        View titleBalance = new View(this);
        top.addView(titleBalance, new LinearLayout.LayoutParams(dp(42), dp(38)));

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        addDiskSectionHeader(list, "功能", "Tools Home", 0xFF4AE283);
        addToolsHomeActionRow(list, "APU Player",
                "独立 6502/APU · 真实四通道波形",
                0xFFE8FFF1,
                this::showApuPlayer);
        addToolsHomeActionRow(list, "LPC Lab",
                "BBK 真人语音 D6 · 文本/WAV/测试镜像",
                0xFFE8FFF1,
                this::showLpcLab);
        addToolsHomeActionRow(list, "8bit 影像工坊",
                "图片/视频转 BBK 画幅 · RGB332 抖动",
                0xFFE8FFF1,
                this::showEightBitMediaWorkshop);
        addToolsHomeActionRow(list, "GRA 图片浏览器",
                "读取 BBK IMG 内的 *.GRA 画面",
                0xFFE8FFF1,
                this::showGraBrowser);

        setContentView(shell, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        applyRequestedFrameRate(shell, 0f);
        applyToolsSafeAreaInsets(root);
    }

    private void showLpcLab() {
        prepareToolsMode();
        apuPlayerUiActive = false;
        boolean landscape = isLandscapeMode();

        FrameLayout shell = new FrameLayout(this);
        shell.setBackgroundColor(0xFF05080A);
        shell.addView(new HomeMatrixRainView(this), new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), landscape ? dp(18) : dp(34), dp(18), dp(16));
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
            stopLpcLabRuntime();
            showTools();
        });
        top.addView(back, new LinearLayout.LayoutParams(dp(74), dp(38)));

        TextView title = new TextView(this);
        title.setText("LPC Lab");
        title.setTextColor(0xFFE8FFF1);
        title.setTextSize(20);
        title.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        title.setIncludeFontPadding(false);
        top.addView(title, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));

        TextView wav = makeToolChromeButton("WAV");
        wav.setOnClickListener(v -> openLpcLabWavPicker());
        top.addView(wav, new LinearLayout.LayoutParams(dp(74), dp(38)));

        TextView status = new TextView(this);
        status.setTextColor(0xFF8EA7A0);
        status.setTextSize(13);
        status.setTypeface(Typeface.MONOSPACE);
        status.setSingleLine(false);
        status.setLineSpacing(dp(2), 1.08f);
        status.setPadding(dp(2), dp(12), dp(2), dp(8));
        lpcLabStatusView = status;
        root.addView(status, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout progressWrap = new LinearLayout(this);
        progressWrap.setOrientation(LinearLayout.VERTICAL);
        progressWrap.setPadding(dp(2), dp(2), dp(2), dp(2));
        lpcLabProgressLabel = makeDiskRowDetail("0% · READY");
        progressWrap.addView(lpcLabProgressLabel);
        ProgressBar progress = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgress(0);
        lpcLabProgressBar = progress;
        progressWrap.addView(progress, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(8)));
        root.addView(progressWrap, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        EditText input = new EditText(this);
        input.setText("我是盖瑞同学，你也喜欢步步高么？");
        input.setTextColor(0xFFE8FFF1);
        input.setHintTextColor(0xFF5F716B);
        input.setTextSize(15);
        input.setTypeface(Typeface.MONOSPACE);
        input.setSingleLine(false);
        input.setMinLines(2);
        input.setMaxLines(4);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(180)});
        input.setPadding(dp(12), dp(10), dp(12), dp(10));
        input.setBackground(makeRetroPanelDrawable(0xDD020805, 0x664AE283, dp(6), dp(1)));
        lpcLabInputView = input;
        root.addView(input, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, landscape ? dp(76) : dp(96)));

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams controlsParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(38));
        controlsParams.topMargin = dp(8);
        root.addView(controls, controlsParams);
        addMiniActionButton(controls, "TTS生成", this::startLpcLabTextSynthesis);
        addMiniActionButton(controls, "导入WAV", this::openLpcLabWavPicker);

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        addDiskSectionHeader(list, "工作流", "", 0xFF4AE283);
        addDiskEmptyRow(list, "TTS生成：读取上方文本，生成真人语音，并同步输出 D6声码和原始声码。");
        addDiskEmptyRow(list, "D6声码：把真人语音编码成 BBK LPC/D6，适合试听和生成可启动测试镜像。");
        addDiskEmptyRow(list, "原始声码：按词典拼音和规则参数生成机械声，用来对比原味 LPC 合成效果。");
        addDiskSectionHeader(list, "生成记录", "", 0xFFFFC857);
        LinearLayout outputs = new LinearLayout(this);
        outputs.setOrientation(LinearLayout.VERTICAL);
        lpcLabOutputListView = outputs;
        list.addView(outputs);
        refreshLpcLabOutputs();
        addLpcLabPlayer(root);

        updateLpcLabStatus("READY · 内置 sherpa-onnx 中文 TTS · 输出 D6/WAV/IMG。");
        updateLpcLabProgress(0, "READY");

        setContentView(shell, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        applyRequestedFrameRate(shell, 0f);
        applyToolsSafeAreaInsets(root);
    }

    private void addLpcLabPlayer(LinearLayout root) {
        LinearLayout player = new LinearLayout(this);
        player.setOrientation(LinearLayout.VERTICAL);
        player.setPadding(dp(12), dp(8), dp(12), dp(8));
        player.setBackground(makeRetroPanelDrawable(0xEE020805, 0x554AE283, dp(6), dp(1)));

        TextView title = makeDiskRowDetail("播放器 · 尚未选择试听内容");
        title.setTextColor(0xFFBFEED1);
        lpcLabPlayerTitleView = title;
        player.addView(title);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView play = makeToolChromeButton("播放");
        play.setOnClickListener(v -> playCurrentLpcLabSelection());
        row.addView(play, new LinearLayout.LayoutParams(dp(58), dp(34)));
        TextView stop = makeToolChromeButton("停止");
        stop.setOnClickListener(v -> stopLpcLabPreview());
        LinearLayout.LayoutParams stopParams = new LinearLayout.LayoutParams(dp(58), dp(34));
        stopParams.leftMargin = dp(6);
        row.addView(stop, stopParams);

        TextView time = makeDiskRowDetail("00:00 / 00:00");
        time.setGravity(Gravity.CENTER);
        lpcLabPlayerTimeView = time;
        LinearLayout.LayoutParams timeParams = new LinearLayout.LayoutParams(dp(100), dp(34));
        timeParams.leftMargin = dp(8);
        row.addView(time, timeParams);

        SeekBar seek = new SeekBar(this);
        seek.setMax(1000);
        seek.setProgress(0);
        seek.setEnabled(false);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) updateLpcLabPlayerTimeFromProgress(progress);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                LpcLabPlaybackItem item = lpcLabCurrentPlayback;
                if (item == null) return;
                int sample = lpcLabSampleForProgress(item, seekBar.getProgress());
                startLpcLabPlayback(item, sample);
            }
        });
        lpcLabPlayerSeekBar = seek;
        LinearLayout.LayoutParams seekParams = new LinearLayout.LayoutParams(
                0, dp(34), 1f);
        seekParams.leftMargin = dp(6);
        row.addView(seek, seekParams);

        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(38));
        rowParams.topMargin = dp(4);
        player.addView(row, rowParams);

        LinearLayout.LayoutParams playerParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        playerParams.topMargin = dp(8);
        root.addView(player, playerParams);
    }

    private void startLpcLabTextSynthesis() {
        String text = lpcLabInputView == null ? "" : lpcLabInputView.getText().toString().trim();
        if (text.isEmpty()) {
            showDialogMessage("LPC Lab", "请输入中文短句或拼音，例如：wo3 shi4 gai4 rui4 tong2 xue2。");
            return;
        }
        runLpcLabWorker("TTS · " + sanitizeLogText(text, 48), () -> {
            postLpcLabProgress(5, "准备文本");
            LpcLabResult result = buildLpcLabTextResult(text);
            postLpcLabProgress(72, "生成原始声码");
            LpcLabResult rawResult = buildLpcLabRawTextResult(text);
            postLpcLabProgress(88, "保存文件");
            LpcLabFiles files = saveLpcLabTtsBundle(result, rawResult, text);
            postLpcLabProgress(100, "完成");
            handler.post(() -> {
                lpcLabLastResult = result;
                updateLpcLabStatus("DONE · TTS→D6 · " + result.frameCount + " frames · "
                        + formatByteSize(result.hardwareBytes.length)
                        + " · " + files.d6File.getName());
                refreshLpcLabOutputsSoon();
                showDialogMessage("LPC Lab 生成完成",
                        "D6：" + files.d6File.getAbsolutePath()
                                + "\nD6预览：" + files.d6PreviewWavFile.getAbsolutePath()
                                + "\n真人原声：" + safeFilePath(files.sourceWavFile)
                                + "\n原始声码：" + safeFilePath(files.rawD6File)
                                + "\n\n可在生成记录里试听，或点击“生成镜像”创建可启动 IMG。");
            });
        });
    }

    private void startLpcLabRuleSynthesis() {
        String text = lpcLabInputView == null ? "" : lpcLabInputView.getText().toString().trim();
        if (text.isEmpty()) {
            showDialogMessage("LPC Lab", "请输入拼音或内置短句，例如：wo3 shi4 gai4 rui4 tong2 xue2。");
            return;
        }
        runLpcLabWorker("RULE · " + sanitizeLogText(text, 48), () -> {
            LpcLabResult result = buildLpcLabRuleTextResult(text);
            LpcLabFiles files = saveLpcLabResult(result, text);
            handler.post(() -> {
                lpcLabLastResult = result;
                updateLpcLabStatus("DONE · 原始声码→D6 · " + result.frameCount + " frames · "
                        + files.d6File.getName());
                refreshLpcLabOutputsSoon();
                showDialogMessage("LPC Lab 原始声码完成",
                        "D6：" + files.d6File.getAbsolutePath()
                                + "\nD6预览：" + files.d6PreviewWavFile.getAbsolutePath()
                                + "\n\n可在生成记录里试听，或点击“生成镜像”创建可启动 IMG。");
            });
        });
    }

    private void openLpcLabWavPicker() {
        new AlertDialog.Builder(this)
                .setTitle("导入 WAV")
                .setMessage("这个入口不依托上方文本框，也不会读取文本内容。\n\n"
                        + "它只处理你接下来选择的 WAV 文件本身，适合导入已经录制好、或由其他工具生成好的语音。\n\n"
                        + "当前支持 PCM 16-bit mono/stereo WAV。导入后会保留原始 WAV 供试听对比，同时生成 BBK LPC/D6 声码和 D6 预览。"
                        + "\n\n需要启动测试盘时，请在生成记录里点击“生成镜像”，镜像会保存到 /sdcard/"
                        + APP_PUBLIC_ROOT + "/" + USER_CUSTOM_IMAGE_FOLDER + "。")
                .setPositiveButton("选择WAV", (dialog, which) -> openLpcLabWavPickerDirect())
                .setNegativeButton("取消", null)
                .show();
    }

    private void openLpcLabWavPickerDirect() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("audio/*");
        intent.putExtra("android.content.extra.SHOW_ADVANCED", true);
        try {
            startActivityForResult(intent, REQUEST_LPC_LAB_WAV);
        } catch (Exception e) {
            showDialogMessage("LPC Lab", e.getMessage());
        }
    }

    private void handleLpcLabWavSelected(Uri uri) {
        String name = importedFileName(uri, "voice.wav");
        runLpcLabWorker("WAV · " + name, () -> {
            byte[] wav = readUriBytes(uri, 32 * 1024 * 1024, "WAV 音频");
            LpcLabResult result = LpcLabCodec.encodeWavToResult(name, wav);
            result.sourceKind = LPC_LAB_KIND_WAV;
            result.sourceWavBytes = wav;
            result.previewPcm = decodeLpcLabPreview(result.hardwareBytes);
            LpcLabFiles files = saveLpcLabResult(result, name);
            handler.post(() -> {
                lpcLabLastResult = result;
                updateLpcLabStatus("DONE · WAV→D6 · " + result.frameCount + " frames · "
                        + files.d6File.getName());
                refreshLpcLabOutputsSoon();
                showDialogMessage("LPC Lab WAV 编码完成",
                        "D6：" + files.d6File.getAbsolutePath()
                                + "\nD6预览：" + files.d6PreviewWavFile.getAbsolutePath()
                                + "\n导入原声：" + safeFilePath(files.sourceWavFile)
                                + "\n\n可在生成记录里试听，或点击“生成镜像”创建可启动 IMG。");
            });
        });
    }

    private void runLpcLabWorker(String label, LpcLabTask task) {
        if (lpcLabWorkerThread != null) {
            showDialogMessage("LPC Lab", "当前任务还在运行，请稍候。");
            return;
        }
        stopLpcLabPreview();
        lpcLabCancel = false;
        updateLpcLabStatus("RUN · " + label);
        updateLpcLabProgress(0, label);
        lpcLabWorkerThread = new Thread(() -> {
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_FOREGROUND);
                task.run();
            } catch (Exception e) {
                String message = e.getMessage() == null ? e.toString() : e.getMessage();
                handler.post(() -> {
                    updateLpcLabProgress(0, "失败");
                    updateLpcLabStatus("ERROR · " + sanitizeLogText(message, 120));
                    showDialogMessage("LPC Lab", message);
                });
            } finally {
                lpcLabWorkerThread = null;
            }
        }, "BBKLpcLab");
        lpcLabWorkerThread.start();
    }

    private LpcLabResult buildLpcLabTextResult(String text) throws Exception {
        handler.post(() -> updateLpcLabStatus("RUN · sherpa-onnx 初始化/合成中..."));
        postLpcLabProgress(15, "加载 TTS 模型");
        String ttsText = normalizeLpcLabTtsText(text);
        postLpcLabProgress(35, "合成真人语音");
        SherpaTtsAudio audio = getLpcLabTtsBridge().synthesize(getAssets(), ttsText, 0, 1.0f);
        postLpcLabProgress(62, "编码优化 D6");
        LpcLabResult result = LpcLabCodec.encodeFloatPcmToResult(text,
                audio.samples, audio.sampleRate);
        result.sourceKind = LPC_LAB_KIND_TTS;
        result.sourceFloatSamples = audio.samples;
        result.sourceSampleRate = audio.sampleRate;
        result.previewPcm = decodeLpcLabPreview(result.hardwareBytes);
        return result;
    }

    private LpcLabResult buildLpcLabRawTextResult(String text) throws Exception {
        String pinyin = lpcLabPinyinFromSherpaLexicon(text);
        LpcLabResult result = LpcLabCodec.synthesizePinyinText(text, pinyin);
        result.sourceKind = LPC_LAB_KIND_RAW;
        result.previewPcm = decodeLpcLabPreview(result.hardwareBytes);
        return result;
    }

    private LpcLabResult buildLpcLabRuleTextResult(String text) throws Exception {
        return buildLpcLabRawTextResult(text);
    }

    private SherpaTtsBridge getLpcLabTtsBridge() {
        if (lpcLabTtsBridge == null) {
            lpcLabTtsBridge = new SherpaTtsBridge();
        }
        return lpcLabTtsBridge;
    }

    private String normalizeLpcLabTtsText(String text) {
        String out = text == null ? "" : text.trim();
        out = out.replaceAll("(?i)\\bBBK\\b", "步步高");
        out = out.replace("盖瑞同学", "盖瑞 同学");
        out = normalizeLpcLabQuestionParticles(out);
        out = out.replaceAll("步步高\\s*[吗嘛么](?=\\s*[?？!！。,.，;；:：、]*\\s*$)", "步步高 吗");
        return out.replaceAll("\\s+", " ").trim();
    }

    private String normalizeLpcLabQuestionParticles(String text) {
        if (text == null || text.isEmpty()) return "";
        StringBuilder out = new StringBuilder(text);
        for (int i = 0; i < out.length(); i++) {
            char ch = out.charAt(i);
            if ((ch == '么' || ch == '嘛' || ch == '吗')
                    && isSentenceFinalLpcLabQuestionParticle(out, i)) {
                out.setCharAt(i, '吗');
            }
        }
        return out.toString();
    }

    private String lpcLabPinyinFromSherpaLexicon(String text) throws Exception {
        ensureLpcLabPinyinLexicon();
        String input = normalizeLpcLabTtsText(text);
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < input.length()) {
            char ch = input.charAt(i);
            if (Character.isWhitespace(ch) || isLpcLabPunctuation(ch)) {
                appendLpcLabPinyinToken(out, " ");
                i++;
                continue;
            }
            if (isSentenceFinalLpcLabQuestionParticle(input, i)) {
                appendLpcLabPinyinToken(out, "ma1");
                i++;
                continue;
            }
            if (isAsciiLetterOrDigit(ch)) {
                int start = i;
                while (i < input.length() && isAsciiLetterOrDigit(input.charAt(i))) i++;
                String token = input.substring(start, i).toLowerCase(Locale.US);
                if (token.matches("[a-zv]+[1-5]?")) {
                    appendLpcLabPinyinToken(out, token);
                }
                continue;
            }
            String matchPinyin = null;
            int matchLength = 0;
            int max = Math.min(lpcLabPinyinLexiconMaxKeyLength, input.length() - i);
            for (int len = max; len >= 1; len--) {
                String key = input.substring(i, i + len);
                matchPinyin = lpcLabPinyinLexicon.get(key);
                if (matchPinyin != null) {
                    matchLength = len;
                    break;
                }
            }
            if (matchPinyin == null) {
                if (ch == '么' || ch == '吗' || ch == '嘛') {
                    matchPinyin = "ma1";
                } else {
                    matchPinyin = "a5";
                }
                matchLength = 1;
            }
            appendLpcLabPinyinToken(out, matchPinyin);
            i += Math.max(1, matchLength);
        }
        String result = out.toString().replaceAll("\\s+", " ").trim();
        return result.isEmpty() ? "a5" : result;
    }

    private void ensureLpcLabPinyinLexicon() throws Exception {
        if (lpcLabPinyinLexicon != null) return;
        HashMap<String, String> map = new HashMap<>();
        int maxKeyLength = 1;
        byte[] data = readAssetBytes(LPC_LAB_TTS_MODEL_DIR + "/lexicon.txt");
        String[] lines = new String(data, StandardCharsets.UTF_8).split("\\r?\\n");
        for (String line : lines) {
            String trimmed = line == null ? "" : line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
            String[] parts = trimmed.split("\\s+");
            if (parts.length < 2) continue;
            String pinyin = lpcLabPhonemesToPinyin(parts, 1);
            if (pinyin.isEmpty()) continue;
            map.put(parts[0], pinyin);
            maxKeyLength = Math.max(maxKeyLength, parts[0].length());
        }
        lpcLabPinyinLexicon = map;
        map.put("步步高", "bu4 bu4 gao1");
        map.put("盖瑞", "gai4 rui4");
        map.put("吗", "ma1");
        map.put("嘛", "ma1");
        map.put("么", "ma1");
        lpcLabPinyinLexiconMaxKeyLength = Math.max(1, Math.min(maxKeyLength, 12));
    }

    private String lpcLabPhonemesToPinyin(String[] parts, int offset) {
        StringBuilder out = new StringBuilder();
        ArrayList<String> syllable = new ArrayList<>();
        for (int i = offset; i <= parts.length; i++) {
            String token = i < parts.length ? parts[i] : "#0";
            if ("#0".equals(token)) {
                String next = lpcLabSyllableToPinyin(syllable);
                if (!next.isEmpty()) appendLpcLabPinyinToken(out, next);
                syllable.clear();
            } else {
                syllable.add(token);
            }
        }
        return out.toString().trim();
    }

    private String lpcLabSyllableToPinyin(ArrayList<String> syllable) {
        if (syllable == null || syllable.isEmpty()) return "";
        String initial = "";
        String fin = "";
        if (syllable.size() == 1) {
            fin = syllable.get(0);
        } else {
            initial = syllable.get(0);
            fin = syllable.get(1);
            if ("^".equals(initial)) initial = "";
        }
        if (fin == null || fin.isEmpty()) return "";
        int tone = 5;
        char last = fin.charAt(fin.length() - 1);
        if (last >= '1' && last <= '5') {
            tone = last - '0';
            fin = fin.substring(0, fin.length() - 1);
        }
        fin = normalizeLpcLabLexiconFinal(fin);
        return initial + fin + tone;
    }

    private String normalizeLpcLabLexiconFinal(String fin) {
        String out = fin == null ? "" : fin.toLowerCase(Locale.US).replace('ü', 'v');
        if ("ii".equals(out) || "iii".equals(out)) return "i";
        if ("uei".equals(out)) return "ui";
        if ("iou".equals(out)) return "iu";
        if ("uen".equals(out)) return "un";
        if ("ve".equals(out)) return "ue";
        if ("van".equals(out)) return "uan";
        if ("vn".equals(out)) return "un";
        if ("iong".equals(out)) return "iong";
        return out;
    }

    private void appendLpcLabPinyinToken(StringBuilder out, String token) {
        if (out == null || token == null || token.trim().isEmpty()) return;
        if (out.length() > 0) out.append(' ');
        out.append(token.trim());
    }

    private boolean isLpcLabPunctuation(char ch) {
        return "，。！？、；：,.!?;:\"'（）()《》<>【】[]_".indexOf(ch) >= 0;
    }

    private boolean isSentenceFinalLpcLabQuestionParticle(CharSequence text, int index) {
        if (text == null || index < 0 || index >= text.length()) return false;
        char ch = text.charAt(index);
        if (ch != '么' && ch != '吗' && ch != '嘛') return false;
        if (ch == '么' && index > 0) {
            char prev = text.charAt(index - 1);
            if (prev == '什' || prev == '怎' || prev == '这' || prev == '那') return false;
        }
        for (int i = index + 1; i < text.length(); i++) {
            char next = text.charAt(i);
            if (Character.isWhitespace(next)) continue;
            if ("?？!！。,.，;；:：、".indexOf(next) >= 0) continue;
            return false;
        }
        return true;
    }

    private boolean isAsciiLetterOrDigit(char ch) {
        return (ch >= 'A' && ch <= 'Z') || (ch >= 'a' && ch <= 'z')
                || (ch >= '0' && ch <= '9') || ch == 'v';
    }

    private short[] decodeLpcLabPreview(byte[] hardwareBytes) throws Exception {
        short[] pcm = new short[LPC_LAB_PREVIEW_SAMPLE_RATE * LPC_LAB_PREVIEW_MAX_SECONDS];
        int samples = nativeLpcD6Decode(hardwareBytes, pcm, pcm.length, 0);
        if (samples <= 0) {
            throw new IllegalStateException("D6 预览解码失败。");
        }
        return Arrays.copyOf(pcm, samples);
    }

    private LpcLabFiles saveLpcLabResult(LpcLabResult result, String sourceName) throws Exception {
        File lpcDir = mediaOutputDir(LPC_LAB_DIR);
        String base = uniqueLpcLabBase(sourceName, result.sourceKind);

        File d6File = uniqueFile(lpcDir, base, ".D6");
        try (FileOutputStream out = new FileOutputStream(d6File)) {
            out.write(result.hardwareBytes);
        }

        File previewWavFile = uniqueFile(lpcDir, base + LPC_LAB_D6_PREVIEW_SUFFIX, ".wav");
        writePcmWavFile(previewWavFile, LPC_LAB_PREVIEW_SAMPLE_RATE, result.previewPcm);

        File sourceWavFile = null;
        if (LPC_LAB_KIND_TTS.equals(result.sourceKind)
                && result.sourceFloatSamples != null
                && result.sourceFloatSamples.length > 0
                && result.sourceSampleRate > 0) {
            sourceWavFile = uniqueFile(lpcDir, base + LPC_LAB_TTS_SOURCE_SUFFIX, ".wav");
            writeFloatPcmWavFile(sourceWavFile, result.sourceSampleRate, result.sourceFloatSamples);
        } else if (LPC_LAB_KIND_WAV.equals(result.sourceKind)
                && result.sourceWavBytes != null
                && result.sourceWavBytes.length > 0) {
            sourceWavFile = uniqueFile(lpcDir, base + LPC_LAB_WAV_SOURCE_SUFFIX, ".wav");
            try (FileOutputStream out = new FileOutputStream(sourceWavFile)) {
                out.write(result.sourceWavBytes);
            }
        }

        return new LpcLabFiles(d6File, previewWavFile, sourceWavFile);
    }

    private LpcLabFiles saveLpcLabTtsBundle(LpcLabResult result, LpcLabResult rawResult,
                                            String sourceName) throws Exception {
        File lpcDir = mediaOutputDir(LPC_LAB_DIR);
        String base = uniqueLpcLabBase(sourceName, LPC_LAB_KIND_TTS);

        File d6File = uniqueFile(lpcDir, base, ".D6");
        try (FileOutputStream out = new FileOutputStream(d6File)) {
            out.write(result.hardwareBytes);
        }

        File previewWavFile = uniqueFile(lpcDir, base + LPC_LAB_D6_PREVIEW_SUFFIX, ".wav");
        writePcmWavFile(previewWavFile, LPC_LAB_PREVIEW_SAMPLE_RATE, result.previewPcm);

        File sourceWavFile = null;
        if (result.sourceFloatSamples != null && result.sourceFloatSamples.length > 0
                && result.sourceSampleRate > 0) {
            sourceWavFile = uniqueFile(lpcDir, base + LPC_LAB_TTS_SOURCE_SUFFIX, ".wav");
            writeFloatPcmWavFile(sourceWavFile, result.sourceSampleRate,
                    result.sourceFloatSamples);
        }

        File rawD6File = null;
        File rawPreviewWavFile = null;
        if (rawResult != null && rawResult.hardwareBytes != null) {
            rawD6File = uniqueFile(lpcDir, base + LPC_LAB_RAW_SUFFIX, ".D6");
            try (FileOutputStream out = new FileOutputStream(rawD6File)) {
                out.write(rawResult.hardwareBytes);
            }
            rawPreviewWavFile = uniqueFile(lpcDir,
                    base + LPC_LAB_RAW_SUFFIX + LPC_LAB_D6_PREVIEW_SUFFIX, ".wav");
            writePcmWavFile(rawPreviewWavFile, LPC_LAB_PREVIEW_SAMPLE_RATE,
                    rawResult.previewPcm);
        }
        return new LpcLabFiles(d6File, previewWavFile, sourceWavFile,
                rawD6File, rawPreviewWavFile);
    }

    private void writePcmWavFile(File outFile, int sampleRate, short[] samples) throws Exception {
        try (RandomAccessFile wav = new RandomAccessFile(outFile, "rw")) {
            wav.setLength(0);
            writeWavHeader(wav, sampleRate, 0);
            wav.write(shortsToLittleEndianBytes(samples, samples.length));
            writeWavHeader(wav, sampleRate, samples.length);
        }
    }

    private void writeFloatPcmWavFile(File outFile, int sampleRate, float[] samples) throws Exception {
        short[] pcm = new short[samples.length];
        for (int i = 0; i < samples.length; i++) {
            float v = Math.max(-1f, Math.min(1f, samples[i]));
            pcm[i] = (short) Math.round(v * 32767f);
        }
        writePcmWavFile(outFile, sampleRate, pcm);
    }

    private String uniqueLpcLabBase(String sourceName, String kind) {
        String base = sourceName == null ? "lpc" : sourceName;
        int dot = base.lastIndexOf('.');
        if (dot > 0) base = base.substring(0, dot);
        base = base.replaceAll("[^A-Za-z0-9._\\-\\u4e00-\\u9fa5]+", "_");
        if (base.isEmpty()) base = "lpc";
        if (base.length() > 36) base = base.substring(0, 36);
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
        String safeKind = kind == null || kind.isEmpty() ? LPC_LAB_KIND_TTS : kind;
        return stamp + "-" + safeKind + "-" + base;
    }

    private File uniqueFile(File dir, String base, String ext) {
        File file = new File(dir, base + ext);
        int index = 2;
        while (file.exists()) {
            file = new File(dir, base + "-" + index + ext);
            index++;
        }
        return file;
    }

    private void refreshLpcLabOutputs() {
        if (lpcLabOutputListView == null) return;
        lpcLabOutputListView.removeAllViews();
        ArrayList<LpcLabOutputGroup> groups = listLpcLabOutputGroups();
        if (groups.isEmpty()) {
            addDiskEmptyRow(lpcLabOutputListView,
                    "还没有生成记录。点击 TTS生成 后会保存真人原声、D6 和 D6预览。");
        } else {
            ArrayList<LpcLabOutputGroup> voiceGroups = new ArrayList<>();
            ArrayList<LpcLabOutputGroup> rawGroups = new ArrayList<>();
            for (LpcLabOutputGroup group : groups) {
                if (group.rawVoice) {
                    rawGroups.add(group);
                } else {
                    voiceGroups.add(group);
                }
            }
            if (!voiceGroups.isEmpty()) {
                addDiskSectionHeader(lpcLabOutputListView, "真人语音编码",
                        "原声试听 · D6试听 · 生成镜像", 0xFF4AE283);
            }
            for (LpcLabOutputGroup group : voiceGroups) {
                addLpcLabOutputGroupRow(lpcLabOutputListView, group);
            }
            if (!rawGroups.isEmpty()) {
                addDiskSectionHeader(lpcLabOutputListView, "D6原始声码",
                        "旧规则参数实验 · 声音更机械", 0xFFFFC857);
            }
            for (LpcLabOutputGroup group : rawGroups) {
                addLpcLabOutputGroupRow(lpcLabOutputListView, group);
            }
        }
    }

    private void refreshLpcLabOutputsSoon() {
        refreshLpcLabOutputs();
        handler.postDelayed(this::refreshLpcLabOutputs, 140);
    }

    private ArrayList<LpcLabOutputGroup> listLpcLabOutputGroups() {
        HashMap<String, LpcLabOutputGroup> groups = new HashMap<>();
        collectLpcLabOutputFiles(groups, new File(userImageRoot(), LPC_LAB_DIR), false);
        collectLpcLabOutputFiles(groups, new File(userImageRoot(), USER_CUSTOM_IMAGE_FOLDER), true);
        ArrayList<LpcLabOutputGroup> out = new ArrayList<>();
        for (LpcLabOutputGroup group : groups.values()) {
            if (group.d6File != null || group.d6PreviewWavFile != null
                    || group.sourceWavFile != null || group.rawD6File != null
                    || group.rawPreviewWavFile != null) {
                out.add(group);
            }
        }
        Collections.sort(out, (a, b) -> Long.compare(b.lastModified, a.lastModified));
        return out;
    }

    private void collectLpcLabOutputFiles(HashMap<String, LpcLabOutputGroup> groups,
                                          File dir, boolean images) {
        File[] children = dir == null ? null : dir.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (child == null || !child.isFile()) continue;
            String lower = child.getName().toLowerCase(Locale.US);
            String kind = null;
            if (images) {
                if ((lower.endsWith(".img") || lower.endsWith(".ima"))
                        && child.getName().contains("LPC")) {
                    kind = "img";
                }
            } else if (lower.endsWith(".d6") || lower.endsWith(".wav")) {
                if (lower.endsWith(".d6")) {
                    String stem = child.getName();
                    int dot = stem.lastIndexOf('.');
                    if (dot > 0) stem = stem.substring(0, dot);
                    kind = stem.endsWith(LPC_LAB_RAW_SUFFIX) ? "rawd6" : "d6";
                } else {
                    String stem = child.getName();
                    int dot = stem.lastIndexOf('.');
                    if (dot > 0) stem = stem.substring(0, dot);
                    if (stem.endsWith(LPC_LAB_RAW_SUFFIX + LPC_LAB_D6_PREVIEW_SUFFIX)) {
                        kind = "rawwav";
                    } else {
                        kind = (stem.endsWith(LPC_LAB_TTS_SOURCE_SUFFIX)
                                || stem.endsWith(LPC_LAB_WAV_SOURCE_SUFFIX))
                                ? "sourcewav" : "d6wav";
                    }
                }
            }
            if (kind == null) continue;
            String key = lpcLabOutputGroupKey(child, "img".equals(kind));
            LpcLabOutputGroup group = groups.get(key);
            if (group == null) {
                group = new LpcLabOutputGroup(key);
                groups.put(key, group);
            }
            group.attach(child, kind);
        }
    }

    private String lpcLabOutputGroupKey(File file, boolean imageFile) {
        String name = file == null ? "" : file.getName();
        int dot = name.lastIndexOf('.');
        if (dot > 0) name = name.substring(0, dot);
        if (imageFile) {
            int marker = name.indexOf("-LPC实验盘");
            if (marker > 0) name = name.substring(0, marker);
        }
        if (name.endsWith(LPC_LAB_D6_PREVIEW_SUFFIX)) {
            name = name.substring(0, name.length() - LPC_LAB_D6_PREVIEW_SUFFIX.length());
        }
        if (name.endsWith(LPC_LAB_RAW_SUFFIX)) {
            name = name.substring(0, name.length() - LPC_LAB_RAW_SUFFIX.length());
        } else if (name.endsWith(LPC_LAB_TTS_SOURCE_SUFFIX)) {
            name = name.substring(0, name.length() - LPC_LAB_TTS_SOURCE_SUFFIX.length());
        } else if (name.endsWith(LPC_LAB_WAV_SOURCE_SUFFIX)) {
            name = name.substring(0, name.length() - LPC_LAB_WAV_SOURCE_SUFFIX.length());
        }
        return name.isEmpty() ? "LPC Lab" : name;
    }

    private void addLpcLabOutputGroupRow(LinearLayout parent, LpcLabOutputGroup group) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(18), dp(10), dp(18), dp(10));

        android.widget.HorizontalScrollView titleScroller = new android.widget.HorizontalScrollView(this);
        titleScroller.setHorizontalScrollBarEnabled(false);
        titleScroller.setFillViewport(false);
        TextView title = makeDiskRowTitle(group.key, 0xFFE8FFF1, true);
        title.setEllipsize(null);
        title.setHorizontallyScrolling(true);
        title.setMinWidth(dp(520));
        titleScroller.addView(title, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView detail = makeDiskRowDetail(lpcLabGroupDetail(group)
                + " · " + new SimpleDateFormat("MM-dd HH:mm", Locale.US)
                .format(new Date(group.lastModified)));
        row.addView(titleScroller, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        row.addView(detail);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(32));
        actionsParams.topMargin = dp(8);
        row.addView(actions, actionsParams);

        if (group.sourceWavFile != null && group.sourceWavFile.exists()) {
            addMiniActionButton(actions,
                    group.key.contains("-WAV-") ? "试听原声" : "试听真人",
                    () -> playLpcLabWavFile(group.sourceWavFile));
        }
        addMiniActionButton(actions, "试听D6", () -> {
            if (group.d6File != null && group.d6File.exists()) {
                playLpcLabD6File(group.d6File);
            } else {
                showDialogMessage("LPC Lab", "这条记录缺少 D6 文件，无法试听。");
            }
        });
        if (group.rawD6File != null && group.rawD6File.exists()) {
            addMiniActionButton(actions, "试听原始", () -> playLpcLabD6File(group.rawD6File));
        }
        addMiniActionButton(actions, "生成镜像", () -> generateLpcLabImageForGroup(group));
        addMiniActionButton(actions, "删除整组", () -> confirmDeleteLpcLabGroup(group));
        parent.addView(row);
        addDivider(parent);
    }

    private String lpcLabGroupDetail(LpcLabOutputGroup group) {
        ArrayList<String> parts = new ArrayList<>();
        parts.add(group.d6File == null ? "D6缺失" : "D6 " + formatByteSize(group.d6File.length()));
        if (group.sourceWavFile != null) {
            parts.add((group.key.contains("-WAV-") ? "导入原声 " : "真人原声 ")
                    + formatByteSize(group.sourceWavFile.length()));
        }
        parts.add(group.d6PreviewWavFile == null ? "D6预览缺失"
                : "D6预览 " + formatByteSize(group.d6PreviewWavFile.length()));
        if (group.rawD6File != null) {
            parts.add("原始声码 " + formatByteSize(group.rawD6File.length()));
        }
        parts.add(group.imgFile == null ? "IMG缺失" : "测试镜像 " + formatByteSize(group.imgFile.length()));
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) out.append(" · ");
            out.append(parts.get(i));
        }
        return out.toString();
    }

    private String safeFilePath(File file) {
        return file == null ? "未生成" : file.getAbsolutePath();
    }

    private void playLpcLabLastPreview() {
        LpcLabResult result = lpcLabLastResult;
        if (result == null || result.previewPcm == null || result.previewPcm.length == 0) {
            showDialogMessage("LPC Lab", "请先生成或导入一段 LPC。");
            return;
        }
        playLpcLabPcm(result.previewPcm, LPC_LAB_PREVIEW_SAMPLE_RATE, "PLAY · last preview");
    }

    private void playLpcLabD6File(File file) {
        runLpcLabWorker("PLAY · " + file.getName(), () -> {
            byte[] data = readSmallFile(file, 512 * 1024);
            short[] pcm = decodeLpcLabPreview(data);
            handler.post(() -> playLpcLabPcm(pcm, LPC_LAB_PREVIEW_SAMPLE_RATE,
                    "PLAY D6 · " + file.getName()));
        });
    }

    private void playLpcLabWavFile(File file) {
        runLpcLabWorker("PLAY WAV · " + file.getName(), () -> {
            byte[] wav = readSmallFile(file, 32 * 1024 * 1024);
            LpcLabPcm pcm = LpcLabCodec.decodeWavForPreview(wav);
            handler.post(() -> playLpcLabPcm(pcm.samples, pcm.sampleRate,
                    "PLAY WAV · " + file.getName()));
        });
    }

    private void playLpcLabPcm(short[] pcm, int sampleRate, String label) {
        if (pcm == null || pcm.length == 0) return;
        int safeSampleRate = sampleRate > 0 ? sampleRate : LPC_LAB_PREVIEW_SAMPLE_RATE;
        LpcLabPlaybackItem item = new LpcLabPlaybackItem(label, pcm, safeSampleRate);
        lpcLabCurrentPlayback = item;
        updateLpcLabPlayerUi(item, 0);
        startLpcLabPlayback(item, 0);
    }

    private void playCurrentLpcLabSelection() {
        LpcLabPlaybackItem item = lpcLabCurrentPlayback;
        if (item == null || item.samples == null || item.samples.length == 0) {
            showDialogMessage("LPC Lab", "请先在生成记录里选择一段试听内容。");
            return;
        }
        int progress = lpcLabPlayerSeekBar == null ? 0 : lpcLabPlayerSeekBar.getProgress();
        int startSample = lpcLabSampleForProgress(item, progress);
        if (startSample >= item.samples.length) startSample = 0;
        startLpcLabPlayback(item, startSample);
    }

    private void startLpcLabPlayback(LpcLabPlaybackItem item, int startSample) {
        if (item == null || item.samples == null || item.samples.length == 0) return;
        int safeStart = Math.max(0, Math.min(startSample, item.samples.length - 1));
        stopLpcLabPreview();
        lpcLabCurrentPlayback = item;
        lpcLabPlaybackSamplePosition = safeStart;
        updateLpcLabPlayerUi(item, safeStart);
        updateLpcLabStatus(item.title);
        lpcLabPreviewThread = new Thread(() -> {
            AudioTrack track = null;
            int offset = safeStart;
            try {
                int min = AudioTrack.getMinBufferSize(item.sampleRate,
                        AudioFormat.CHANNEL_OUT_MONO,
                        AudioFormat.ENCODING_PCM_16BIT);
                int bufferBytes = Math.max(min, 4096);
                track = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build())
                        .setAudioFormat(new AudioFormat.Builder()
                                .setSampleRate(item.sampleRate)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .build())
                        .setBufferSizeInBytes(bufferBytes)
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .build();
                lpcLabPreviewTrack = track;
                track.play();
                startLpcLabPlayerTicker();
                while (!Thread.currentThread().isInterrupted() && offset < item.samples.length) {
                    int count = Math.min(1024, item.samples.length - offset);
                    int wrote = track.write(item.samples, offset, count, AudioTrack.WRITE_BLOCKING);
                    if (wrote <= 0) break;
                    offset += wrote;
                    lpcLabPlaybackSamplePosition = offset;
                }
            } catch (Exception e) {
                String message = e.getMessage() == null ? e.toString() : e.getMessage();
                handler.post(() -> updateLpcLabStatus("PLAY ERROR · "
                        + sanitizeLogText(message, 100)));
            } finally {
                try {
                    if (track != null) {
                        track.stop();
                        track.release();
                    }
                } catch (Exception ignored) {
                }
                if (lpcLabPreviewTrack == track) lpcLabPreviewTrack = null;
                lpcLabPreviewThread = null;
                lpcLabPlaybackSamplePosition = Math.min(offset, item.samples.length);
                handler.post(() -> updateLpcLabStatus("READY · LPC 预览结束"));
                handler.post(() -> updateLpcLabPlayerUi(item, lpcLabPlaybackSamplePosition));
            }
        }, "BBKLpcLabPreview");
        lpcLabPreviewThread.start();
    }

    private void stopLpcLabPreview() {
        Thread preview = lpcLabPreviewThread;
        if (preview != null) {
            preview.interrupt();
            lpcLabPreviewThread = null;
        }
        AudioTrack track = lpcLabPreviewTrack;
        lpcLabPreviewTrack = null;
        if (track != null) {
            try {
                track.pause();
                track.flush();
                track.release();
            } catch (Exception ignored) {
            }
        }
        lpcLabPlayerTickerActive = false;
        handler.removeCallbacks(lpcLabPlayerTicker);
        LpcLabPlaybackItem item = lpcLabCurrentPlayback;
        if (item != null) updateLpcLabPlayerUi(item, lpcLabPlaybackSamplePosition);
    }

    private void stopLpcLabRuntime() {
        lpcLabCancel = true;
        Thread worker = lpcLabWorkerThread;
        if (worker != null) {
            worker.interrupt();
            lpcLabWorkerThread = null;
        }
        stopLpcLabPreview();
        releaseLpcLabTtsBridgeAsync();
    }

    private void releaseLpcLabTtsBridgeAsync() {
        SherpaTtsBridge bridge = lpcLabTtsBridge;
        lpcLabTtsBridge = null;
        if (bridge == null) return;
        new Thread(bridge::release, "BBKSherpaRelease").start();
    }

    private void confirmDeleteLpcLabFile(File file) {
        if (file == null) return;
        new AlertDialog.Builder(this)
                .setTitle("删除 LPC Lab 文件")
                .setMessage(file.getName() + "\n\n只删除这个导出文件，不影响其他镜像或历史能力。")
                .setPositiveButton("删除", (dialog, which) -> {
                    boolean ok = file.exists() && file.delete();
                    refreshLpcLabOutputs();
                    updateLpcLabStatus((ok ? "DELETED · " : "DELETE FAILED · ")
                            + file.getAbsolutePath());
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void generateLpcLabImageForGroup(LpcLabOutputGroup group) {
        if (group == null || group.d6File == null || !group.d6File.exists()) {
            showDialogMessage("LPC Lab", "这条记录缺少 D6 文件，无法生成测试镜像。");
            refreshLpcLabOutputsSoon();
            return;
        }
        runLpcLabWorker("IMG · " + group.key, () -> {
            postLpcLabProgress(10, "读取 D6");
            byte[] d6 = readSmallFile(group.d6File, 512 * 1024);
            byte[] rawD6 = null;
            if (group.rawD6File != null && group.rawD6File.exists()) {
                postLpcLabProgress(24, "读取原始声码");
                rawD6 = readSmallFile(group.rawD6File, 512 * 1024);
            }
            postLpcLabProgress(35, "生成启动程序");
            String sourceText = lpcLabSourceTextFromGroupKey(group.key);
            String pinyin = lpcLabPinyinForDemo(sourceText);
            byte[] cmd = buildLpcLabDemoCmd(d6, rawD6, sourceText, pinyin,
                    rawD6 != null && rawD6.length > 0 ? "TTS D6 + RAW LPC"
                            : (group.rawVoice ? "RAW D6" : "TTS TO D6"));
            if (cmd.length > BBK_DEMO_CMD_MAX_BYTES) {
                throw new IllegalStateException("LPC 测试程序过大：" + formatByteSize(cmd.length));
            }
            postLpcLabProgress(60, "打包 IMG");
            byte[] template = readBbkDemoTemplateImage();
            byte[] image = buildBbkDemoFatImage(template, cmd, null);
            File imgDir = lpcLabUserImgOutputDir();
            String base = sanitizeLpcLabImageBase(group.key) + "-LPC实验盘";
            File imgFile = uniqueFile(imgDir, base, ".IMG");
            postLpcLabProgress(88, "写入文件");
            try (FileOutputStream out = new FileOutputStream(imgFile)) {
                out.write(image);
                out.getFD().sync();
            }
            if (!imgFile.exists() || imgFile.length() != image.length) {
                throw new IllegalStateException("镜像写入校验失败："
                        + imgFile.getAbsolutePath()
                        + "\n期望 " + formatByteSize(image.length)
                        + "，实际 " + (imgFile.exists() ? formatByteSize(imgFile.length()) : "文件不存在"));
            }
            scanLpcLabGeneratedImage(imgFile);
            postLpcLabProgress(100, "镜像完成");
            handler.post(() -> {
                updateLpcLabStatus("DONE · IMG · " + imgFile.getName());
                refreshLpcLabOutputsSoon();
                new AlertDialog.Builder(this)
                        .setTitle("LPC Lab 测试镜像已生成")
                        .setMessage("已保存到 USERIMG：\n"
                                + imgFile.getAbsolutePath()
                                + "\n\n大小：" + formatByteSize(imgFile.length()))
                        .setPositiveButton("立即运行", (dialog, which) -> loadLpcLabImage(imgFile))
                        .setNegativeButton("留在这里", null)
                        .show();
            });
        });
    }

    private File lpcLabUserImgOutputDir() throws Exception {
        File dir = mediaOutputDir(USER_CUSTOM_IMAGE_FOLDER);
        File expected = new File(publicUserImageRoot(), USER_CUSTOM_IMAGE_FOLDER);
        if (!expected.equals(dir)) {
            throw new IllegalStateException("USERIMG 输出目录异常："
                    + "\n实际：" + dir.getAbsolutePath()
                    + "\n期望：" + expected.getAbsolutePath());
        }
        return dir;
    }

    private String sanitizeLpcLabImageBase(String key) {
        String base = key == null ? "LPC_LAB" : key;
        base = base.replaceAll("[\\\\/:*?\"<>|]+", "_")
                .replaceAll("\\s+", "_")
                .trim();
        if (base.isEmpty()) base = "LPC_LAB";
        if (base.length() > 64) base = base.substring(0, 64);
        return base;
    }

    private void scanLpcLabGeneratedImage(File file) {
        if (file == null) return;
        try {
            MediaScannerConnection.scanFile(this,
                    new String[]{file.getAbsolutePath()},
                    new String[]{"application/octet-stream"},
                    null);
        } catch (Exception ignored) {
        }
    }

    private String lpcLabAsciiLine(String text) {
        String raw = text == null ? "" : text;
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < raw.length() && out.length() < 28; i++) {
            char ch = raw.charAt(i);
            if (ch >= 32 && ch <= 126) {
                out.append(ch);
            } else if (Character.isWhitespace(ch)) {
                out.append(' ');
            }
        }
        String line = out.toString().replaceAll("\\s+", " ").trim();
        return line.isEmpty() ? "LPC LAB" : line;
    }

    private String lpcLabAsciiText(String text, int maxChars) {
        String raw = text == null ? "" : text;
        StringBuilder out = new StringBuilder();
        int limit = Math.max(1, maxChars);
        for (int i = 0; i < raw.length() && out.length() < limit; i++) {
            char ch = raw.charAt(i);
            if (ch >= 32 && ch <= 126) {
                out.append(ch);
            } else if (Character.isWhitespace(ch)) {
                out.append(' ');
            }
        }
        return out.toString().replaceAll("\\s+", " ").trim();
    }

    private String lpcLabSourceTextFromGroupKey(String key) {
        String text = key == null ? "" : key.trim();
        text = text.replaceFirst("^\\d{8}-\\d{6}-", "");
        if (text.startsWith(LPC_LAB_KIND_TTS + "-")
                || text.startsWith(LPC_LAB_KIND_WAV + "-")
                || text.startsWith(LPC_LAB_KIND_RAW + "-")) {
            int dash = text.indexOf('-');
            text = dash >= 0 && dash + 1 < text.length() ? text.substring(dash + 1) : "";
        }
        text = text.replace('_', ' ').replaceAll("\\s+", " ").trim();
        return text.isEmpty() ? "LPC Lab" : text;
    }

    private String lpcLabPinyinForDemo(String sourceText) throws Exception {
        String input = sourceText == null ? "" : sourceText.replace('_', ' ').trim();
        if (input.isEmpty()) return "lpc lab";
        if (containsCjk(input)) return lpcLabPinyinFromSherpaLexicon(input);
        String ascii = lpcLabAsciiText(input, 128);
        return ascii.isEmpty() ? "lpc lab" : ascii.toLowerCase(Locale.US);
    }

    private boolean containsCjk(String text) {
        if (text == null) return false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch >= 0x4E00 && ch <= 0x9FFF) return true;
        }
        return false;
    }

    private void confirmDeleteLpcLabGroup(LpcLabOutputGroup group) {
        if (group == null) return;
        StringBuilder message = new StringBuilder(group.key)
                .append("\n\n将删除这一组生成记录中的 D6、D6预览、原声WAV和原始声码。")
                .append("\n已生成的 IMG 测试镜像会保留，不会被删除。");
        new AlertDialog.Builder(this)
                .setTitle("删除 LPC Lab 生成记录")
                .setMessage(message.toString())
                .setPositiveButton("删除整组", (dialog, which) -> {
                    int deleted = 0;
                    deleted += deleteLpcLabFileIfExists(group.d6File) ? 1 : 0;
                    deleted += deleteLpcLabFileIfExists(group.d6PreviewWavFile) ? 1 : 0;
                    deleted += deleteLpcLabFileIfExists(group.sourceWavFile) ? 1 : 0;
                    deleted += deleteLpcLabFileIfExists(group.rawD6File) ? 1 : 0;
                    deleted += deleteLpcLabFileIfExists(group.rawPreviewWavFile) ? 1 : 0;
                    refreshLpcLabOutputsSoon();
                    updateLpcLabStatus("DELETED · " + deleted + " files · " + group.key);
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private boolean deleteLpcLabFileIfExists(File file) {
        return file != null && file.exists() && file.delete();
    }

    private void loadLpcLabImage(File file) {
        if (file == null || !file.exists()) {
            refreshLpcLabOutputs();
            showDialogMessage("LPC Lab", "测试镜像不存在，列表已刷新。");
            return;
        }
        showDeviceEmulator(BBK_PROFILE, false);
        loadUserImage(file);
    }

    private byte[] readSmallFile(File file, int maxBytes) throws Exception {
        if (file.length() > maxBytes) {
            throw new IllegalStateException(file.getName() + " 超过 " + formatByteSize(maxBytes));
        }
        try (FileInputStream in = new FileInputStream(file);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            copyStream(in, out);
            return out.toByteArray();
        }
    }

    private void updateLpcLabStatus(String text) {
        if (lpcLabStatusView != null) {
            lpcLabStatusView.setText(text);
        }
    }

    private void postLpcLabProgress(int percent, String label) {
        handler.post(() -> updateLpcLabProgress(percent, label));
    }

    private void updateLpcLabProgress(int percent, String label) {
        int safe = Math.max(0, Math.min(100, percent));
        if (lpcLabProgressBar != null) {
            lpcLabProgressBar.setProgress(safe);
        }
        if (lpcLabProgressLabel != null) {
            lpcLabProgressLabel.setText(safe + "% · " + (label == null ? "" : label));
        }
    }

    private void startLpcLabPlayerTicker() {
        if (lpcLabPlayerTickerActive) return;
        lpcLabPlayerTickerActive = true;
        handler.post(lpcLabPlayerTicker);
    }

    private void tickLpcLabPlayer() {
        if (!lpcLabPlayerTickerActive) return;
        LpcLabPlaybackItem item = lpcLabCurrentPlayback;
        if (item != null) {
            updateLpcLabPlayerUi(item, lpcLabPlaybackSamplePosition);
        }
        if (lpcLabPreviewThread != null) {
            handler.postDelayed(lpcLabPlayerTicker, 250);
        } else {
            lpcLabPlayerTickerActive = false;
        }
    }

    private void updateLpcLabPlayerUi(LpcLabPlaybackItem item, int samplePosition) {
        if (item == null) return;
        int safeSample = Math.max(0, Math.min(samplePosition,
                item.samples == null ? 0 : item.samples.length));
        if (lpcLabPlayerTitleView != null) {
            lpcLabPlayerTitleView.setText("播放器 · " + item.title);
        }
        if (lpcLabPlayerSeekBar != null) {
            lpcLabPlayerSeekBar.setEnabled(item.samples != null && item.samples.length > 0);
            int progress = lpcLabProgressForSample(item, safeSample);
            if (Math.abs(lpcLabPlayerSeekBar.getProgress() - progress) > 2
                    || safeSample >= item.samples.length) {
                lpcLabPlayerSeekBar.setProgress(progress);
            }
        }
        if (lpcLabPlayerTimeView != null) {
            lpcLabPlayerTimeView.setText(formatLpcLabTime(sampleToMs(item, safeSample))
                    + " / " + formatLpcLabTime(item.durationMs()));
        }
    }

    private void updateLpcLabPlayerTimeFromProgress(int progress) {
        LpcLabPlaybackItem item = lpcLabCurrentPlayback;
        if (item == null || lpcLabPlayerTimeView == null) return;
        int sample = lpcLabSampleForProgress(item, progress);
        lpcLabPlayerTimeView.setText(formatLpcLabTime(sampleToMs(item, sample))
                + " / " + formatLpcLabTime(item.durationMs()));
    }

    private int lpcLabProgressForSample(LpcLabPlaybackItem item, int sample) {
        if (item == null || item.samples == null || item.samples.length <= 0) return 0;
        return (int) Math.max(0, Math.min(1000,
                (long) sample * 1000L / item.samples.length));
    }

    private int lpcLabSampleForProgress(LpcLabPlaybackItem item, int progress) {
        if (item == null || item.samples == null || item.samples.length <= 0) return 0;
        return (int) Math.max(0, Math.min(item.samples.length,
                (long) item.samples.length * Math.max(0, Math.min(1000, progress)) / 1000L));
    }

    private int sampleToMs(LpcLabPlaybackItem item, int sample) {
        if (item == null || item.sampleRate <= 0) return 0;
        return (int) Math.max(0L, (long) sample * 1000L / item.sampleRate);
    }

    private String formatLpcLabTime(int ms) {
        int totalSeconds = Math.max(0, ms / 1000);
        return String.format(Locale.US, "%02d:%02d", totalSeconds / 60, totalSeconds % 60);
    }

    private byte[] buildLpcLabDemoCmd(byte[] hardwareBytes, byte[] rawHardwareBytes,
                                      String sourceText, String pinyin, String modeLabel)
            throws Exception {
        final int zpPtr = 0x00;
        final int zpLenLo = 0x02;
        final int zpLenHi = 0x03;
        boolean hasRaw = rawHardwareBytes != null && rawHardwareBytes.length > 0;
        ArrayList<String> screenLines = buildLpcLabDemoScreenLines(
                hardwareBytes, rawHardwareBytes, sourceText, pinyin, modeLabel);
        BbkDemoAsm asm = new BbkDemoAsm(BBK_DEMO_CMD_LOAD_ADDR);
        asm.sei();
        asm.cld();
        asm.ldxImm(0xFF);
        asm.txs();
        asm.jsrLabel("clear_screen");
        for (int i = 0; i < screenLines.size(); i++) {
            emitLpcLabPrintAt(asm, i + 1, 1, "screen_" + i);
        }
        emitLpcLabPrintAt(asm, 20, 1, "play_d6");
        emitLpcLabLoadStream(asm, "speech_data", hardwareBytes.length,
                zpPtr, zpLenLo, zpLenHi);
        asm.jsrLabel("play_lpc");
        if (hasRaw) {
            asm.jsrLabel("short_pause");
            emitLpcLabPrintAt(asm, 21, 1, "play_raw");
            emitLpcLabLoadStream(asm, "raw_speech_data", rawHardwareBytes.length,
                    zpPtr, zpLenLo, zpLenHi);
            asm.jsrLabel("play_lpc");
        } else {
            emitLpcLabPrintAt(asm, 21, 1, "raw_missing");
        }
        emitLpcLabPrintAt(asm, 22, 1, "done");
        asm.label("hold");
        asm.jmpLabel("hold");

        asm.label("clear_screen");
        asm.ldaImm(0x09);
        asm.jsrAbs(0x580C);
        asm.rts();

        asm.label("setxy");
        asm.ldaImm(0x1C);
        asm.jsrAbs(0x5800);
        asm.rts();

        asm.label("putc");
        asm.tax();
        asm.ldaImm(0x02);
        asm.jsrAbs(0x580C);
        asm.rts();

        asm.label("print_z");
        asm.stxZp(zpPtr);
        asm.styZp(zpPtr + 1);
        asm.ldaImm(0);
        asm.staZp(0x04);
        asm.label("print_loop");
        asm.ldyZp(0x04);
        asm.ldaIndY(zpPtr);
        asm.beq("print_done");
        asm.jsrLabel("putc");
        asm.incZp(0x04);
        asm.bne("print_loop");
        asm.incZp(zpPtr + 1);
        asm.jmpLabel("print_loop");
        asm.label("print_done");
        asm.rts();

        asm.label("short_pause");
        asm.ldxImm(0x20);
        asm.label("pause_outer");
        asm.ldyImm(0xFF);
        asm.label("pause_inner");
        asm.dey();
        asm.bne("pause_inner");
        asm.dex();
        asm.bne("pause_outer");
        asm.rts();

        asm.label("play_lpc");
        asm.ldaImm(0);
        asm.staAbs(0xFF10);
        asm.ldaImm(1);
        asm.staAbs(0xFF10);
        asm.label("send_next");
        asm.ldaZp(zpLenLo);
        asm.oraZp(zpLenHi);
        asm.beq("send_done");
        asm.ldyImm(0);
        asm.ldaIndY(zpPtr);
        asm.staAbs(0xFF18);
        asm.incZp(zpPtr);
        asm.bne("ptr_ok");
        asm.incZp(zpPtr + 1);
        asm.label("ptr_ok");
        asm.ldaZp(zpLenLo);
        asm.bne("dec_len_lo");
        asm.decZp(zpLenHi);
        asm.ldaImm(0xFF);
        asm.staZp(zpLenLo);
        asm.jmpLabel("send_next");
        asm.label("dec_len_lo");
        asm.decZp(zpLenLo);
        asm.jmpLabel("send_next");
        asm.label("send_done");
        asm.rts();

        for (int i = 0; i < screenLines.size(); i++) {
            emitLpcLabText(asm, "screen_" + i, screenLines.get(i));
        }
        emitLpcLabText(asm, "play_d6", "PLAY 1/2: OPTIMIZED D6");
        emitLpcLabText(asm, "play_raw", "PLAY 2/2: RAW LPC CODE");
        emitLpcLabText(asm, "raw_missing", "RAW LPC: NOT IN THIS RECORD");
        emitLpcLabText(asm, "done", "VOICE LAB COMPLETE. NICE WORK.");
        asm.label("speech_data");
        asm.bytes(hardwareBytes);
        if (hasRaw) {
            asm.label("raw_speech_data");
            asm.bytes(rawHardwareBytes);
        }

        byte[] program = asm.resolve();
        ByteArrayOutputStream cmd = new ByteArrayOutputStream(program.length + 2);
        cmd.write(BBK_DEMO_CMD_LOAD_ADDR & 0xFF);
        cmd.write((BBK_DEMO_CMD_LOAD_ADDR >> 8) & 0xFF);
        cmd.write(program);
        return cmd.toByteArray();
    }

    private void emitLpcLabLoadStream(BbkDemoAsm asm, String dataLabel, int length,
                                      int zpPtr, int zpLenLo, int zpLenHi) {
        asm.ldaImmLabelLo(dataLabel);
        asm.staZp(zpPtr);
        asm.ldaImmLabelHi(dataLabel);
        asm.staZp(zpPtr + 1);
        asm.ldaImm(length & 0xFF);
        asm.staZp(zpLenLo);
        asm.ldaImm((length >> 8) & 0xFF);
        asm.staZp(zpLenHi);
    }

    private ArrayList<String> buildLpcLabDemoScreenLines(byte[] hardwareBytes,
                                                         byte[] rawHardwareBytes,
                                                         String sourceText,
                                                         String pinyin,
                                                         String modeLabel) {
        ArrayList<String> lines = new ArrayList<>();
        lines.add("LPC LAB / BBK D6 VOICE");
        lines.add("MAKE THE OLD CHIP SPEAK");
        lines.add("------------------------------");
        String mode = lpcLabAsciiText(modeLabel, 24).toUpperCase(Locale.US);
        if (!mode.isEmpty()) lines.add("MODE: " + mode);
        String sourceAscii = lpcLabAsciiText(sourceText, 48).toUpperCase(Locale.US);
        lines.add(sourceAscii.isEmpty() ? "SOURCE: LPC LAB TEXT" : "SOURCE: " + sourceAscii);
        appendLpcLabScreenWrapped(lines, "PY: ", pinyin, 30, 4);
        lines.add("------------------------------");
        lines.add("D6 DRIVER CODE");
        lines.add("LDA #$00  STA $FF10");
        lines.add("LDA #$01  STA $FF10");
        lines.add("LDA (PTR),Y  -> $FF18");
        int bytes = hardwareBytes == null ? 0 : hardwareBytes.length;
        lines.add("STREAM: " + bytes + " BYTES");
        if (rawHardwareBytes != null && rawHardwareBytes.length > 0) {
            lines.add("RAW STREAM: " + rawHardwareBytes.length + " BYTES");
        }
        lines.add("NOW PLAYING...");
        while (lines.size() > 18) {
            lines.remove(5);
        }
        return lines;
    }

    private void appendLpcLabScreenWrapped(ArrayList<String> lines, String prefix,
                                           String text, int width, int maxLines) {
        if (lines == null || maxLines <= 0) return;
        String body = lpcLabAsciiText(text, 256).toUpperCase(Locale.US);
        if (body.isEmpty()) return;
        String lead = prefix == null ? "" : prefix;
        String indent = lead.replaceAll(".", " ");
        String current = lead;
        int added = 0;
        String[] tokens = body.split("\\s+");
        for (String token : tokens) {
            if (token == null || token.isEmpty()) continue;
            if (token.length() > width - indent.length()) {
                token = token.substring(0, Math.max(1, width - indent.length()));
            }
            int extra = current.length() > lead.length() && current.trim().length() > 0 ? 1 : 0;
            if (current.length() + extra + token.length() > width) {
                lines.add(current);
                added++;
                if (added >= maxLines) return;
                current = indent + token;
            } else {
                if (extra > 0) current += " ";
                current += token;
            }
        }
        if (current.trim().length() > 0 && added < maxLines) {
            lines.add(current);
        }
    }

    private void emitLpcLabPrintAt(BbkDemoAsm asm, int row, int col, String label) {
        asm.ldxImm(row);
        asm.ldyImm(col);
        asm.jsrLabel("setxy");
        asm.byteValue(0xA2);
        asm.byteLabelLo(label);
        asm.byteValue(0xA0);
        asm.byteLabelHi(label);
        asm.jsrLabel("print_z");
    }

    private void emitLpcLabText(BbkDemoAsm asm, String label, String text) {
        asm.label(label);
        byte[] bytes = text.getBytes(StandardCharsets.US_ASCII);
        asm.bytes(bytes);
        asm.byteValue(0);
    }

    private void showApuPlayer() {
        prepareToolsMode();
        apuPlayerUiActive = true;
        boolean landscape = isLandscapeMode();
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
        root.setPadding(dp(18), landscape ? dp(18) : dp(34), dp(18), dp(16));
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

        TextView scanButton = makeToolChromeButton("SELECT");
        top.addView(scanButton, new LinearLayout.LayoutParams(dp(74), dp(38)));

        TextView status = new TextView(this);
        status.setTextColor(0xFF8EA7A0);
        status.setTextSize(12);
        status.setTypeface(Typeface.MONOSPACE);
        status.setIncludeFontPadding(false);
        status.setPadding(dp(2), landscape ? dp(5) : dp(8), dp(2), landscape ? dp(5) : dp(8));
        root.addView(status, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        apuLibraryListView = list;
        apuLibraryStatusView = status;
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.addView(list);

        LinearLayout player = makeApuPlayerPanel();
        if (landscape) {
            LinearLayout body = new LinearLayout(this);
            body.setOrientation(LinearLayout.HORIZONTAL);
            body.setGravity(Gravity.CENTER_VERTICAL);
            root.addView(body, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

            LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.MATCH_PARENT, 1.08f);
            body.addView(scroll, scrollParams);

            LinearLayout.LayoutParams playerParams = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.MATCH_PARENT, 0.92f);
            playerParams.leftMargin = dp(10);
            body.addView(player, playerParams);
        } else {
            root.addView(scroll, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
            LinearLayout.LayoutParams playerParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(222));
            playerParams.topMargin = dp(8);
            root.addView(player, playerParams);
        }

        scanButton.setOnClickListener(v -> openApuNsfFolderSelector());

        setContentView(shell, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        applyRequestedFrameRate(shell, 0f);
        applyToolsSafeAreaInsets(root);
        startApuLibraryScan(list, status);
    }

    private void showEightBitMediaWorkshop() {
        prepareToolsMode();
        apuPlayerUiActive = false;
        boolean landscape = isLandscapeMode();

        FrameLayout shell = new FrameLayout(this);
        shell.setBackgroundColor(0xFF05080A);
        shell.addView(new HomeMatrixRainView(this), new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), landscape ? dp(18) : dp(34), dp(18), dp(16));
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
            cancelEightBitMediaTask();
            showTools();
        });
        top.addView(back, new LinearLayout.LayoutParams(dp(74), dp(38)));

        TextView title = new TextView(this);
        title.setText("8bit 影像工坊");
        title.setTextColor(0xFFE8FFF1);
        title.setTextSize(20);
        title.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        title.setIncludeFontPadding(false);
        top.addView(title, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));

        TextView select = makeToolChromeButton("SELECT");
        select.setOnClickListener(v -> openEightBitMediaPicker());
        top.addView(select, new LinearLayout.LayoutParams(dp(86), dp(38)));

        TextView status = new TextView(this);
        status.setTextColor(0xFF8EA7A0);
        status.setTextSize(13);
        status.setTypeface(Typeface.MONOSPACE);
        status.setLineSpacing(dp(2), 1.08f);
        status.setPadding(dp(2), dp(12), dp(2), dp(8));
        eightBitMediaStatusView = status;
        root.addView(status, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        int targetWidth = eightBitTargetWidth();
        int targetHeight = eightBitTargetHeight();
        FrameLayout preview = makeEightBitPreviewPanel(targetWidth, targetHeight);
        LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, landscape ? dp(168) : dp(210));
        previewParams.topMargin = dp(4);
        previewParams.bottomMargin = dp(8);
        root.addView(preview, previewParams);
        updateEightBitPreviewPlaceholder("PREVIEW · " + targetWidth + "x" + targetHeight);

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        addDiskSectionHeader(list, "转换", "BBK GRA · XDOS模板", 0xFF4AE283);
        addDiskActionRow(list, "选择图片或视频",
                "输出 " + targetWidth + "x" + targetHeight + " · 居中裁切填满",
                0xFFE8FFF1,
                this::openEightBitMediaPicker);
        addDiskActionRow(list, "生成 BBK GRA 演示盘",
                "自动降帧全长 · 写入 P1-P17.GRA",
                0xFFFFC857,
                this::showEightBitDemoDiskDialog);
        addDiskEmptyRow(list, "预览文件保留为 MP4/PNG；演示盘复用内置教学盘 XDOS 加载 BBK GRA。");
        addDiskSectionHeader(list, "已转换", "可预览 · 可生成 · 可删除", 0xFF4AE283);
        LinearLayout mediaList = new LinearLayout(this);
        mediaList.setOrientation(LinearLayout.VERTICAL);
        eightBitMediaListView = mediaList;
        list.addView(mediaList);
        refreshEightBitMediaLibrary();

        updateEightBitMediaStatus("READY · target " + targetWidth + "x" + targetHeight
                + " · /sdcard/" + APP_PUBLIC_ROOT + "/" + EIGHT_BIT_MEDIA_DIR);

        setContentView(shell, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        applyRequestedFrameRate(shell, 0f);
        applyToolsSafeAreaInsets(root);
    }

    private void refreshEightBitMediaLibrary() {
        if (eightBitMediaListView == null) return;
        eightBitMediaListView.removeAllViews();
        File convertedDir = new File(userImageRoot(), EIGHT_BIT_MEDIA_DIR);
        ArrayList<File> converted = listEightBitMediaFiles(convertedDir, false);
        if (converted.isEmpty()) {
            addDiskEmptyRow(eightBitMediaListView, "还没有已转换的图片或视频。");
        } else {
            for (File file : converted) {
                addEightBitMediaFileRow(eightBitMediaListView, file, false);
            }
        }
        addDiskSectionHeader(eightBitMediaListView, "已生成演示盘", "USERIMG · 可删除", 0xFFFFC857);
        File demoDir = new File(userImageRoot(), USER_CUSTOM_IMAGE_FOLDER);
        ArrayList<File> demos = listEightBitMediaFiles(demoDir, true);
        if (demos.isEmpty()) {
            addDiskEmptyRow(eightBitMediaListView, "还没有生成的 BBK GRA 演示盘。");
        } else {
            for (File file : demos) {
                addEightBitMediaFileRow(eightBitMediaListView, file, true);
            }
        }
    }

    private ArrayList<File> listEightBitMediaFiles(File dir, boolean demoImages) {
        ArrayList<File> files = new ArrayList<>();
        File[] children = dir == null ? null : dir.listFiles();
        if (children == null) return files;
        for (File child : children) {
            if (child == null || !child.isFile()) continue;
            String lower = child.getName().toLowerCase(Locale.US);
            if (demoImages) {
                if ((lower.endsWith(".img") || lower.endsWith(".ima"))
                        && child.getName().contains("BBK演示")) {
                    files.add(child);
                }
            } else if (lower.endsWith(".png") || lower.endsWith(".mp4")) {
                files.add(child);
            }
        }
        Collections.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return files;
    }

    private void addEightBitMediaFileRow(LinearLayout parent, File file, boolean demoImage) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(18), dp(10), dp(18), dp(10));

        TextView title = makeDiskRowTitle(file.getName(),
                demoImage ? 0xFFFFC857 : 0xFFE8FFF1, true);
        TextView detail = makeDiskRowDetail(formatByteSize(file.length())
                + " · " + new SimpleDateFormat("MM-dd HH:mm", Locale.US)
                .format(new Date(file.lastModified())));
        row.addView(title);
        row.addView(detail);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(32));
        actionsParams.topMargin = dp(8);
        row.addView(actions, actionsParams);

        if (!demoImage) {
            addMiniActionButton(actions, "查看", () -> selectEightBitLibraryFile(file));
            addMiniActionButton(actions, "演示盘", () -> {
                selectEightBitLibraryFile(file);
                showEightBitDemoDiskDialog();
            });
        }
        addMiniActionButton(actions, "删除", () -> confirmDeleteEightBitFile(file));
        parent.addView(row);
        addDivider(parent);
    }

    private void addMiniActionButton(LinearLayout parent, String text, Runnable action) {
        TextView button = makeToolChromeButton(text);
        button.setTextSize(12);
        button.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        params.leftMargin = dp(3);
        params.rightMargin = dp(3);
        parent.addView(button, params);
    }

    private void selectEightBitLibraryFile(File file) {
        if (file == null || !file.exists()) {
            refreshEightBitMediaLibrary();
            showDialogMessage("8bit 影像工坊", "文件不存在，列表已刷新。");
            return;
        }
        String kind = eightBitFileKind(file);
        if (kind == null) {
            showDialogMessage("8bit 影像工坊", "不支持的文件类型：" + file.getName());
            return;
        }
        eightBitLastOutputFile = file;
        eightBitLastOutputKind = kind;
        updateEightBitMediaStatus("SELECTED · " + file.getAbsolutePath());
        if ("video".equals(kind)) {
            updateEightBitPreviewVideo(file);
        } else {
            Bitmap bitmap = BitmapFactory.decodeFile(file.getAbsolutePath());
            if (bitmap != null) {
                updateEightBitPreviewBitmap(bitmap, "PREVIEW · " + file.getName());
            } else {
                updateEightBitPreviewPlaceholder("PREVIEW ERROR · " + file.getName());
            }
        }
    }

    private String eightBitFileKind(File file) {
        String lower = file == null ? "" : file.getName().toLowerCase(Locale.US);
        if (lower.endsWith(".png")) return "image";
        if (lower.endsWith(".mp4")) return "video";
        return null;
    }

    private void confirmDeleteEightBitFile(File file) {
        if (file == null) return;
        new AlertDialog.Builder(this)
                .setTitle("删除文件")
                .setMessage(file.getName() + "\n\n此操作只删除 8bit 工坊输出文件。")
                .setPositiveButton("删除", (dialog, which) -> deleteEightBitFile(file))
                .setNegativeButton("取消", null)
                .show();
    }

    private void deleteEightBitFile(File file) {
        boolean current = eightBitLastOutputFile != null
                && file.getAbsolutePath().equals(eightBitLastOutputFile.getAbsolutePath());
        if (current && eightBitPreviewVideoView != null) {
            try {
                eightBitPreviewVideoView.stopPlayback();
            } catch (Exception ignored) {
            }
        }
        boolean ok = file.exists() && file.delete();
        if (current) {
            eightBitLastOutputFile = null;
            eightBitLastOutputKind = null;
            updateEightBitPreviewPlaceholder("PREVIEW · " + eightBitTargetWidth()
                    + "x" + eightBitTargetHeight());
        }
        refreshEightBitMediaLibrary();
        updateEightBitMediaStatus((ok ? "DELETED · " : "DELETE FAILED · ")
                + file.getAbsolutePath());
    }

    private void showGraBrowser() {
        prepareToolsMode();
        apuPlayerUiActive = false;
        graPreviewImageView = null;
        graStatusView = null;
        graListView = null;
        graEntries.clear();
        graSelectedIndex = -1;
        boolean landscape = isLandscapeMode();

        FrameLayout shell = new FrameLayout(this);
        shell.setBackgroundColor(0xFF05080A);
        shell.addView(new HomeMatrixRainView(this), new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), landscape ? dp(18) : dp(34), dp(18), dp(16));
        shell.addView(root, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(top, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(46)));

        TextView back = makeToolChromeButton("<");
        back.setOnClickListener(v -> showTools());
        top.addView(back, new LinearLayout.LayoutParams(dp(74), dp(38)));

        TextView title = new TextView(this);
        title.setText("GRA 图片浏览器");
        title.setTextColor(0xFFE8FFF1);
        title.setTextSize(20);
        title.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        title.setIncludeFontPadding(false);
        top.addView(title, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));

        TextView select = makeToolChromeButton("SELECT");
        select.setOnClickListener(v -> openGraImagePicker());
        top.addView(select, new LinearLayout.LayoutParams(dp(86), dp(38)));

        TextView status = new TextView(this);
        status.setTextColor(0xFF8EA7A0);
        status.setTextSize(13);
        status.setTypeface(Typeface.MONOSPACE);
        status.setSingleLine(false);
        status.setLineSpacing(dp(2), 1.08f);
        status.setPadding(dp(2), dp(12), dp(2), dp(8));
        graStatusView = status;
        root.addView(status, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        FrameLayout preview = new FrameLayout(this);
        preview.setBackground(makeRetroPanelDrawable(0xDD020805, 0x664AE283, dp(5), dp(1)));
        ImageView image = new ImageView(this);
        image.setBackgroundColor(Color.BLACK);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        graPreviewImageView = image;
        preview.addView(image, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.CENTER));
        LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, landscape ? dp(168) : dp(232));
        previewParams.topMargin = dp(4);
        previewParams.bottomMargin = dp(8);
        root.addView(preview, previewParams);

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        TextView prev = makeToolChromeButton("PREV");
        TextView next = makeToolChromeButton("NEXT");
        prev.setOnClickListener(v -> selectGraOffset(-1));
        next.setOnClickListener(v -> selectGraOffset(1));
        LinearLayout.LayoutParams controlButtonParams = new LinearLayout.LayoutParams(0, dp(34), 1f);
        controlButtonParams.leftMargin = dp(3);
        controlButtonParams.rightMargin = dp(3);
        controls.addView(prev, controlButtonParams);
        LinearLayout.LayoutParams nextParams = new LinearLayout.LayoutParams(0, dp(34), 1f);
        nextParams.leftMargin = dp(3);
        nextParams.rightMargin = dp(3);
        controls.addView(next, nextParams);
        root.addView(controls, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(38)));

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        graListView = list;
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        addDiskSectionHeader(list, "文件", "FAT12 IMG · *.GRA", 0xFF4AE283);
        addDiskEmptyRow(list, "请选择包含 *.GRA 的 BBK IMG 镜像。");
        updateGraStatus("READY · 请选择 IMG 镜像");

        setContentView(shell, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        applyRequestedFrameRate(shell, 0f);
        applyToolsSafeAreaInsets(root);
    }

    private void openGraImagePicker() {
        Uri initialUri = graBrowserInitialUri();
        appendDebugLog("open GRA picker: dir=" + new File(userImageRoot(), BBK_PROFILE.userFolder).getAbsolutePath()
                + " initialUri=" + initialUri);
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra("android.content.extra.SHOW_ADVANCED", true);
        if (initialUri != null) {
            intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialUri);
        }
        try {
            startActivityForResult(intent, REQUEST_GRA_IMAGE);
        } catch (Exception e) {
            showDialogMessage("GRA 图片浏览器", e.getMessage());
        }
    }

    private Uri graBrowserInitialUri() {
        File root = publicUserImageRoot();
        File dir = new File(root, BBK_PROFILE.userFolder);
        if (!hasPublicStorageAccess() || !dir.exists()) return null;
        String docId = "primary:" + APP_PUBLIC_ROOT + "/" + BBK_PROFILE.userFolder;
        return DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE_AUTHORITY, docId);
    }

    private void handleGraImageSelected(Uri uri) {
        String name = importedFileName(uri, "image.img");
        try {
            byte[] image = readUriBytes(uri, APU_DISK_MAX_BYTES, "IMG 镜像");
            Fat12Layout layout = Fat12Layout.parse(image);
            ArrayList<GraEntry> entries = new ArrayList<>();
            if (layout != null) {
                ArrayList<BbkFatFile> files = listBbkFatFiles(image, layout);
                for (BbkFatFile file : files) {
                    if (!file.shortName.toUpperCase(Locale.US).endsWith(".GRA")) continue;
                    byte[] data = readBbkFatFile(image, layout, file, 64 * 1024);
                    if (isSupportedGra(data)) {
                        entries.add(new GraEntry(file.name, data));
                    }
                }
            } else if (isSupportedGra(image)) {
                entries.add(new GraEntry(name, image));
            }
            Collections.sort(entries, (a, b) -> compareGraNames(a.name, b.name));
            graEntries.clear();
            graEntries.addAll(entries);
            graSelectedIndex = -1;
            renderGraList(name);
            if (graEntries.isEmpty()) {
                clearGraPreviewBitmap();
                updateGraStatus("EMPTY · 未找到支持的 *.GRA");
                showDialogMessage("GRA 图片浏览器", "这个文件里没有找到支持的 BBK *.GRA 画面。");
                return;
            }
            updateGraStatus("LOADED · " + name + " · " + graEntries.size() + " 张");
            selectGraIndex(0);
        } catch (Exception e) {
            String message = e.getMessage() == null ? e.toString() : e.getMessage();
            updateGraStatus("ERROR · " + sanitizeLogText(message, 120));
            showDialogMessage("GRA 图片浏览器", message);
        }
    }

    private byte[] readUriBytes(Uri uri, int maxBytes, String label) throws Exception {
        try (InputStream in = getContentResolver().openInputStream(uri);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            if (in == null) {
                throw new IllegalStateException("无法打开" + label + "。");
            }
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                if (out.size() + read > maxBytes) {
                    throw new IllegalStateException(label + "超过 " + formatByteSize(maxBytes) + "。");
                }
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        }
    }

    private void renderGraList(String sourceName) {
        if (graListView == null) return;
        graListView.removeAllViews();
        addDiskSectionHeader(graListView, "文件", sourceName, 0xFF4AE283);
        if (graEntries.isEmpty()) {
            addDiskEmptyRow(graListView, "未找到支持的 *.GRA 画面。");
            return;
        }
        for (int i = 0; i < graEntries.size(); i++) {
            final int index = i;
            GraEntry entry = graEntries.get(i);
            addDiskActionRow(graListView, entry.name,
                    formatByteSize(entry.data.length) + " · " + GRA_SCREEN_WIDTH + "x" + GRA_SCREEN_HEIGHT,
                    0xFFE8FFF1,
                    () -> selectGraIndex(index));
        }
    }

    private void selectGraOffset(int offset) {
        if (graEntries.isEmpty()) {
            updateGraStatus("READY · 请选择 IMG 镜像");
            return;
        }
        int base = graSelectedIndex >= 0 ? graSelectedIndex : 0;
        int next = (base + offset + graEntries.size()) % graEntries.size();
        selectGraIndex(next);
    }

    private void selectGraIndex(int index) {
        if (index < 0 || index >= graEntries.size()) return;
        GraEntry entry = graEntries.get(index);
        Bitmap bitmap = decodeGraBitmap(entry.data);
        if (bitmap == null) {
            updateGraStatus("UNSUPPORTED · " + entry.name);
            return;
        }
        graSelectedIndex = index;
        clearGraPreviewBitmap();
        graPreviewBitmap = bitmap;
        if (graPreviewImageView != null) {
            graPreviewImageView.setImageBitmap(bitmap);
        }
        updateGraStatus(String.format(Locale.US, "%02d/%02d · %s · %dx%d",
                index + 1, graEntries.size(), entry.name, GRA_SCREEN_WIDTH, GRA_SCREEN_HEIGHT));
    }

    private void updateGraStatus(String text) {
        if (graStatusView != null) {
            graStatusView.setText(text);
        }
    }

    private void clearGraPreviewBitmap() {
        if (graPreviewImageView != null) {
            graPreviewImageView.setImageDrawable(null);
        }
        if (graPreviewBitmap != null && !graPreviewBitmap.isRecycled()) {
            graPreviewBitmap.recycle();
        }
        graPreviewBitmap = null;
    }

    private boolean isSupportedGra(byte[] data) {
        return data != null && data.length >= GRA_HEADER_BYTES + GRA_PIXEL_BYTES
                && data[0] == 'G' && data[1] == 'R';
    }

    private Bitmap decodeGraBitmap(byte[] data) {
        if (!isSupportedGra(data)) return null;
        Bitmap screenBitmap = decodeGraScreenTilesBitmap(data);
        if (screenBitmap != null) {
            return screenBitmap;
        }
        return decodeGraTileBitmap(data);
    }

    private Bitmap decodeGraScreenTilesBitmap(byte[] data) {
        if (!isGraScreenTiles(data)) return null;
        int[] pixels = new int[GRA_SCREEN_WIDTH * GRA_SCREEN_HEIGHT];
        for (int tileY = 0; tileY < GRA_TILE_ROWS; tileY++) {
            for (int tileX = 0; tileX < GRA_TILE_COLUMNS; tileX++) {
                int attr = data[GRA_HEADER_BYTES
                        + (tileY / 4) * 8 + (tileX / 4)] & 0xFF;
                int paletteGroup = (attr >> ((((tileY & 2) << 1) | (tileX & 2)))) & 0x03;
                int tileBase = GRA_TILE_DATA_OFFSET
                        + (tileY * GRA_TILE_COLUMNS + tileX) * GRA_TILE_BYTES;
                if (tileBase + GRA_TILE_BYTES > data.length) return null;
                for (int row = 0; row < 8; row++) {
                    int low = data[tileBase + row] & 0xFF;
                    int high = data[tileBase + 8 + row] & 0xFF;
                    int py = tileY * 8 + row;
                    int pixelOffset = py * GRA_SCREEN_WIDTH + tileX * 8;
                    for (int bit = 0; bit < 8; bit++) {
                        int mask = 1 << (7 - bit);
                        int colorIndex = ((low & mask) != 0 ? 1 : 0)
                                | ((high & mask) != 0 ? 2 : 0);
                        int paletteOffset = colorIndex == 0 ? 0 : paletteGroup * 4 + colorIndex;
                        pixels[pixelOffset + bit] = graPaletteColor(data, paletteOffset);
                    }
                }
            }
        }
        Bitmap bitmap = Bitmap.createBitmap(GRA_SCREEN_WIDTH, GRA_SCREEN_HEIGHT,
                Bitmap.Config.ARGB_8888);
        bitmap.setPixels(pixels, 0, GRA_SCREEN_WIDTH, 0, 0,
                GRA_SCREEN_WIDTH, GRA_SCREEN_HEIGHT);
        return bitmap;
    }

    private boolean isGraScreenTiles(byte[] data) {
        return data != null
                && data.length >= GRA_TILE_DATA_OFFSET + GRA_PIXEL_BYTES
                && data[0] == 'G' && data[1] == 'R'
                && little16(data, 4) == GRA_SCREEN_WIDTH
                && little16(data, 6) == GRA_SCREEN_HEIGHT;
    }

    private int graPaletteColor(byte[] data, int paletteOffset) {
        int safeOffset = Math.max(0, Math.min(GRA_PALETTE_BYTES - 1, paletteOffset));
        int paletteIndex = data[GRA_PALETTE_OFFSET + safeOffset] & 0x3F;
        return 0xFF000000 | BBK_NES_PALETTE_RGB[paletteIndex];
    }

    private Bitmap decodeGraTileBitmap(byte[] data) {
        int offset = GRA_HEADER_BYTES;
        int[] pixels = new int[GRA_SCREEN_WIDTH * GRA_SCREEN_HEIGHT];
        int[] palette = {
                0xFF000000,
                0xFF4040FF,
                0xFFFFFFFF,
                0xFFAAAAAA
        };
        for (int tile = 0; tile < GRA_TILE_COLUMNS * GRA_TILE_ROWS; tile++) {
            int tileX = tile % GRA_TILE_COLUMNS;
            int tileY = tile / GRA_TILE_COLUMNS;
            int base = offset + tile * GRA_TILE_BYTES;
            if (base + GRA_TILE_BYTES > data.length) return null;
            for (int row = 0; row < 8; row++) {
                int low = data[base + row] & 0xFF;
                int high = data[base + 8 + row] & 0xFF;
                int py = tileY * 8 + row;
                int pixelOffset = py * GRA_SCREEN_WIDTH + tileX * 8;
                for (int bit = 0; bit < 8; bit++) {
                    int mask = 1 << (7 - bit);
                    int value = ((low & mask) != 0 ? 1 : 0)
                            | ((high & mask) != 0 ? 2 : 0);
                    pixels[pixelOffset + bit] = palette[value];
                }
            }
        }
        Bitmap bitmap = Bitmap.createBitmap(GRA_SCREEN_WIDTH, GRA_SCREEN_HEIGHT,
                Bitmap.Config.ARGB_8888);
        bitmap.setPixels(pixels, 0, GRA_SCREEN_WIDTH, 0, 0,
                GRA_SCREEN_WIDTH, GRA_SCREEN_HEIGHT);
        return bitmap;
    }

    private int compareGraNames(String left, String right) {
        int leftNumber = firstNumber(left);
        int rightNumber = firstNumber(right);
        if (leftNumber >= 0 && rightNumber >= 0 && leftNumber != rightNumber) {
            return leftNumber - rightNumber;
        }
        return left.compareToIgnoreCase(right);
    }

    private int firstNumber(String text) {
        if (text == null) return -1;
        int value = -1;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < '0' || c > '9') {
                if (value >= 0) break;
                continue;
            }
            if (value < 0) value = 0;
            value = Math.min(9999, value * 10 + (c - '0'));
        }
        return value;
    }

    private FrameLayout makeEightBitPreviewPanel(int targetWidth, int targetHeight) {
        FrameLayout preview = new FrameLayout(this);
        preview.setBackground(makeRetroPanelDrawable(0xDD020805, 0x664AE283, dp(5), dp(1)));
        preview.setClipToOutline(false);

        ImageView image = new ImageView(this);
        image.setBackgroundColor(Color.BLACK);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        eightBitPreviewImageView = image;
        preview.addView(image, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.CENTER));

        VideoView video = new VideoView(this);
        video.setVisibility(View.GONE);
        eightBitPreviewVideoView = video;
        preview.addView(video, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.CENTER));

        TextView label = new TextView(this);
        label.setTextColor(0xFFE8FFF1);
        label.setTextSize(13);
        label.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        label.setGravity(Gravity.CENTER);
        label.setIncludeFontPadding(false);
        label.setBackgroundColor(0x77000000);
        label.setText("PREVIEW · " + targetWidth + "x" + targetHeight);
        eightBitPreviewLabelView = label;
        FrameLayout.LayoutParams labelParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, dp(30), Gravity.BOTTOM);
        preview.addView(label, labelParams);
        return preview;
    }

    private void updateEightBitPreviewPlaceholder(String text) {
        handler.post(() -> {
            if (eightBitPreviewVideoView != null) {
                try {
                    eightBitPreviewVideoView.stopPlayback();
                } catch (Exception ignored) {
                }
                eightBitPreviewVideoView.setVisibility(View.GONE);
            }
            if (eightBitPreviewImageView != null) {
                eightBitPreviewImageView.setVisibility(View.VISIBLE);
                eightBitPreviewImageView.setImageBitmap(null);
                eightBitPreviewImageView.setBackgroundColor(Color.BLACK);
            }
            if (eightBitPreviewLabelView != null) {
                eightBitPreviewLabelView.setText(text);
                eightBitPreviewLabelView.setVisibility(View.VISIBLE);
            }
        });
    }

    private void updateEightBitPreviewBitmap(Bitmap bitmap, String label) {
        if (bitmap == null || bitmap.isRecycled()) return;
        handler.post(() -> {
            if (eightBitPreviewVideoView != null) {
                try {
                    eightBitPreviewVideoView.stopPlayback();
                } catch (Exception ignored) {
                }
                eightBitPreviewVideoView.setVisibility(View.GONE);
            }
            if (eightBitPreviewImageView != null) {
                eightBitPreviewImageView.setVisibility(View.VISIBLE);
                eightBitPreviewImageView.setImageBitmap(bitmap);
            }
            if (eightBitPreviewLabelView != null) {
                eightBitPreviewLabelView.setText(label);
                eightBitPreviewLabelView.setVisibility(View.VISIBLE);
            }
        });
    }

    private void updateEightBitPreviewVideo(File output) {
        if (output == null || !output.exists()) return;
        handler.post(() -> {
            if (eightBitPreviewImageView != null) {
                eightBitPreviewImageView.setImageBitmap(null);
                eightBitPreviewImageView.setVisibility(View.GONE);
            }
            if (eightBitPreviewVideoView != null) {
                eightBitPreviewVideoView.setVisibility(View.VISIBLE);
                eightBitPreviewVideoView.setVideoURI(Uri.fromFile(output));
                eightBitPreviewVideoView.setOnPreparedListener(mp -> {
                    mp.setLooping(true);
                    if (eightBitPreviewVideoView != null) {
                        eightBitPreviewVideoView.start();
                    }
                });
                eightBitPreviewVideoView.setOnErrorListener((mp, what, extra) -> {
                    if (eightBitPreviewLabelView != null) {
                        eightBitPreviewLabelView.setText("PLAYBACK ERROR");
                    }
                    return true;
                });
            }
            if (eightBitPreviewLabelView != null) {
                eightBitPreviewLabelView.setText("PLAYBACK · " + output.getName());
                eightBitPreviewLabelView.setVisibility(View.VISIBLE);
            }
        });
    }

    private void openEightBitMediaPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "video/*"});
        intent.putExtra("android.content.extra.SHOW_ADVANCED", true);
        try {
            startActivityForResult(intent, REQUEST_8BIT_MEDIA);
        } catch (Exception e) {
            showDialogMessage("8bit 影像工坊", e.getMessage());
        }
    }

    private void showEightBitDemoDiskDialog() {
        File output = eightBitLastOutputFile;
        if (output == null || !output.exists()) {
            showDialogMessage("生成 BBK GRA 演示盘", "请先完成一次图片或视频转换。");
            return;
        }
        if ("video".equals(eightBitLastOutputKind)) {
            startEightBitDemoDiskBuild(BBK_DEMO_MODE_DOWNSAMPLE);
        } else {
            startEightBitDemoDiskBuild(BBK_DEMO_MODE_TRUNCATE);
        }
    }

    private void startEightBitDemoDiskBuild(int mode) {
        File source = eightBitLastOutputFile;
        String kind = eightBitLastOutputKind;
        if (source == null || !source.exists()) {
            showDialogMessage("生成 BBK GRA 演示盘", "请先完成一次图片或视频转换。");
            return;
        }
        cancelEightBitMediaTask();
        eightBitMediaCancel = false;
        updateEightBitMediaStatus("IMG BUILD · 准备写入 GRA 演示盘");
        Thread thread = new Thread(() -> {
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY);
                EightBitDemoDiskResult result = buildEightBitDemoDisk(source, kind, mode);
                handler.post(() -> {
                    updateEightBitMediaStatus("IMG DONE · " + result.output.getAbsolutePath());
                    refreshEightBitMediaLibrary();
                    String message = "已生成：\n" + result.output.getAbsolutePath()
                            + "\n\n策略：" + result.modeLabel
                            + "\nGRA帧数：" + result.frameCount
                            + "\n播放间隔：wait time=" + result.delayFrames
                            + "\nGRA数据：" + formatByteSize(result.graBytes)
                            + "\nXDOS大小：" + formatByteSize(result.cmdBytes)
                            + "\n\n盘内 P1.GRA 到 P17.GRA 已替换；SDOS脚本使用定时等待循环。";
                    showDialogMessage("BBK GRA 演示盘生成完成", message);
                });
            } catch (Exception e) {
                String message = e.getMessage() == null ? e.toString() : e.getMessage();
                handler.post(() -> {
                    updateEightBitMediaStatus("IMG ERROR · " + sanitizeLogText(message, 120));
                    showDialogMessage("生成 BBK GRA 演示盘失败", message);
                });
            } finally {
                eightBitMediaThread = null;
            }
        }, "BBK8BitDemoDisk");
        eightBitMediaThread = thread;
        thread.setPriority(Thread.MAX_PRIORITY);
        thread.start();
    }

    private EightBitDemoDiskResult buildEightBitDemoDisk(File source, String kind, int mode)
            throws Exception {
        File outputDir = mediaOutputDir(USER_CUSTOM_IMAGE_FOLDER);
        ArrayList<Bitmap> frames = null;
        try {
            EightBitDemoFrameSelection selection = loadEightBitDemoFrames(source, kind, mode);
            frames = selection.frames;
            ArrayList<Fat12File> graFiles = buildBbkDemoGraFatFiles(frames,
                    BBK_GRA_DEMO_FRAME_COUNT);
            byte[] template = readAssetBytes(BBK_PROFILE.assetDir + "/"
                    + BBK_GRA_DEMO_TEMPLATE_ASSET);
            byte[] image = buildBbkGraTemplateImage(template, graFiles, selection.delayFrames);
            int xdosBytes = extractFat12File(template, new Fat12Geometry(template),
                    "XDOS", "CMD").data.length;
            int waitTime = bbkGraDemoWaitTime(selection.delayFrames);
            File output = uniqueBbkDemoOutputFile(outputDir, source.getName());
            try (FileOutputStream out = new FileOutputStream(output)) {
                out.write(image);
            }
            return new EightBitDemoDiskResult(output, graFiles.size(),
                    waitTime, xdosBytes, totalFatPayloadBytes(graFiles),
                    mode == BBK_DEMO_MODE_DOWNSAMPLE
                            ? "自动降帧全长 · XDOS/GRA"
                            : "截取片段 · XDOS/GRA");
        } finally {
            if (frames != null) {
                for (Bitmap frame : frames) {
                    if (frame != null && !frame.isRecycled()) frame.recycle();
                }
            }
        }
    }

    private EightBitDemoFrameSelection loadEightBitDemoFrames(File source, String kind, int mode)
            throws Exception {
        int maxFrames = maxBbkDemoFrameCount();
        ArrayList<Bitmap> frames = new ArrayList<>();
        if ("video".equals(kind)) {
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            try {
                retriever.setDataSource(source.getAbsolutePath());
                long durationMs = getVideoMetadataLong(retriever,
                        MediaMetadataRetriever.METADATA_KEY_DURATION, 0L);
                if (durationMs <= 0L) throw new IllegalStateException("无法读取视频时长。");
                int sourceWidth = getVideoMetadataInt(retriever,
                        MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH, BBK_DEMO_SCREEN_WIDTH);
                int sourceHeight = getVideoMetadataInt(retriever,
                        MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT, BBK_DEMO_SCREEN_HEIGHT);
                int rotation = getVideoMetadataInt(retriever,
                        MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION, 0);
                int fullFrameCount = Math.max(1,
                        (int) ((durationMs * EIGHT_BIT_VIDEO_FPS + 999L) / 1000L));
                int frameCount = Math.max(1, Math.min(maxFrames, fullFrameCount));
                for (int i = 0; i < frameCount; i++) {
                    throwIfEightBitCancelled();
                    long timeUs;
                    if (mode == BBK_DEMO_MODE_DOWNSAMPLE && frameCount > 1) {
                        timeUs = i * durationMs * 1000L / (frameCount - 1);
                    } else {
                        timeUs = i * 1_000_000L / EIGHT_BIT_VIDEO_FPS;
                    }
                    Bitmap raw = readEightBitVideoFrame(retriever, timeUs, sourceWidth, sourceHeight,
                            rotation, BBK_DEMO_SCREEN_WIDTH, BBK_DEMO_SCREEN_HEIGHT);
                    Bitmap frame = renderBbkGraSourceBitmap(raw, BBK_DEMO_SCREEN_WIDTH,
                            BBK_DEMO_SCREEN_HEIGHT);
                    raw.recycle();
                    frames.add(frame);
                    int percent = Math.round((i + 1) * 100f / frameCount);
                    updateEightBitMediaStatus("IMG BUILD · 抽帧 " + percent + "% · "
                            + (i + 1) + "/" + frameCount);
                }
                int delayFrames;
                if (mode == BBK_DEMO_MODE_DOWNSAMPLE) {
                    delayFrames = Math.max(1, Math.round(durationMs / (float) frameCount / 20f));
                } else {
                    delayFrames = Math.max(1, Math.round(50f / EIGHT_BIT_VIDEO_FPS));
                }
                return new EightBitDemoFrameSelection(frames, Math.min(65535, delayFrames));
            } finally {
                try {
                    retriever.release();
                } catch (Exception ignored) {
                }
            }
        }

        Bitmap raw = BitmapFactory.decodeFile(source.getAbsolutePath());
        if (raw == null) throw new IllegalStateException("无法读取图片。");
        try {
            frames.add(renderBbkGraSourceBitmap(raw, BBK_DEMO_SCREEN_WIDTH,
                    BBK_DEMO_SCREEN_HEIGHT));
        } finally {
            raw.recycle();
        }
        return new EightBitDemoFrameSelection(frames, 80);
    }

    private int maxBbkDemoFrameCount() {
        return BBK_GRA_DEMO_FRAME_COUNT;
    }

    private BbkDemoFrameSet encodeBbkDemoFrameSet(ArrayList<Bitmap> frames)
            throws Exception {
        ArrayList<BbkDemoFrame> encoded = new ArrayList<>();
        int[] pixels = new int[BBK_DEMO_SCREEN_WIDTH * BBK_DEMO_SCREEN_HEIGHT];
        for (int frameIndex = 0; frameIndex < frames.size(); frameIndex++) {
            throwIfEightBitCancelled();
            Bitmap bitmap = frames.get(frameIndex);
            bitmap.getPixels(pixels, 0, BBK_DEMO_SCREEN_WIDTH, 0, 0,
                    BBK_DEMO_SCREEN_WIDTH, BBK_DEMO_SCREEN_HEIGHT);
            BbkDemoPalettePlan palettePlan = buildBbkDemoPalettePlan(pixels);
            byte[][] extracted = extractBbkDemoTiles(pixels, palettePlan);
            ArrayList<BbkDemoTile> tiles = new ArrayList<>();
            HashMap<String, Integer> exact = new HashMap<>();
            addBbkDemoTile(tiles, exact, new byte[64]);
            byte[] nametable = new byte[BBK_DEMO_NAMETABLE_BYTES];
            for (int i = 0; i < extracted.length && i < BBK_DEMO_VISIBLE_TILES; i++) {
                String key = bbkDemoTileKey(extracted[i]);
                Integer index = exact.get(key);
                if (index == null) {
                    int nextIndex = tiles.size();
                    if (nextIndex < BBK_DEMO_TILE_COUNT
                            && addBbkDemoTile(tiles, exact, extracted[i])) {
                        index = nextIndex;
                    } else {
                        index = nearestBbkDemoTile(tiles, extracted[i]);
                    }
                }
                nametable[i] = (byte) (index & 0xFF);
            }
            System.arraycopy(palettePlan.attributes, 0, nametable, BBK_DEMO_ATTRIBUTE_OFFSET,
                    Math.min(palettePlan.attributes.length,
                            nametable.length - BBK_DEMO_ATTRIBUTE_OFFSET));
            while (tiles.size() < BBK_DEMO_TILE_COUNT) {
                tiles.add(new BbkDemoTile(new byte[64]));
            }
            encoded.add(new BbkDemoFrame(palettePlan.ppuPalette,
                    encodeBbkDemoPatterns(tiles), nametable));
            updateEightBitMediaStatus("IMG BUILD · 兼容CMD帧编码 · "
                    + (frameIndex + 1) + "/" + frames.size());
        }
        return new BbkDemoFrameSet(encoded);
    }

    private ArrayList<Fat12File> buildBbkDemoGraFatFiles(ArrayList<Bitmap> frames,
                                                         int frameCount) throws Exception {
        ArrayList<Fat12File> files = new ArrayList<>();
        if (frames == null || frames.isEmpty()) {
            throw new IllegalStateException("没有可写入的GRA帧。");
        }
        int count = Math.min(frameCount, BBK_GRA_DEMO_FRAME_COUNT);
        int[] pixels = new int[BBK_DEMO_SCREEN_WIDTH * BBK_DEMO_SCREEN_HEIGHT];
        for (int i = 0; i < count; i++) {
            throwIfEightBitCancelled();
            Bitmap bitmap = frames.get(Math.min(i, frames.size() - 1));
            bitmap.getPixels(pixels, 0, BBK_DEMO_SCREEN_WIDTH, 0, 0,
                    BBK_DEMO_SCREEN_WIDTH, BBK_DEMO_SCREEN_HEIGHT);
            byte[] data = encodeBbkDemoGraFrame(pixels);
            files.add(new Fat12File("P" + (i + 1), "GRA", data, 0x20));
            updateEightBitMediaStatus("IMG BUILD · 写入GRA帧 · "
                    + (i + 1) + "/" + count);
        }
        return files;
    }

    private byte[] encodeBbkDemoGraFrame(int[] pixels) {
        BbkDemoPalettePlan palettePlan = buildBbkDemoPalettePlan(pixels);
        byte[][] tiles = extractBbkDemoTiles(pixels, palettePlan);
        byte[] data = new byte[GRA_TILE_DATA_OFFSET + GRA_PIXEL_BYTES];
        data[0] = 'G';
        data[1] = 'R';
        putLittle16(data, 4, GRA_SCREEN_WIDTH);
        putLittle16(data, 6, GRA_SCREEN_HEIGHT);
        System.arraycopy(palettePlan.ppuPalette, 0, data, GRA_PALETTE_OFFSET,
                Math.min(GRA_PALETTE_BYTES, palettePlan.ppuPalette.length));
        System.arraycopy(palettePlan.attributes, 0, data, GRA_HEADER_BYTES,
                Math.min(GRA_ATTRIBUTE_BYTES, palettePlan.attributes.length));
        int out = GRA_TILE_DATA_OFFSET;
        for (int tile = 0; tile < tiles.length && tile < GRA_TILE_COLUMNS * GRA_TILE_ROWS; tile++) {
            byte[] source = tiles[tile];
            for (int row = 0; row < 8; row++) {
                int low = 0;
                int high = 0;
                int rowOffset = row * 8;
                for (int col = 0; col < 8; col++) {
                    int value = source[rowOffset + col] & 0x03;
                    int mask = 1 << (7 - col);
                    if ((value & 0x01) != 0) low |= mask;
                    if ((value & 0x02) != 0) high |= mask;
                }
                data[out + row] = (byte) low;
                data[out + 8 + row] = (byte) high;
            }
            out += GRA_TILE_BYTES;
        }
        return data;
    }

    private boolean addBbkDemoTile(ArrayList<BbkDemoTile> tiles,
                                   HashMap<String, Integer> exact, byte[] pixels) {
        String key = bbkDemoTileKey(pixels);
        if (exact.containsKey(key)) return false;
        if (tiles.size() >= BBK_DEMO_TILE_COUNT) return false;
        byte[] copy = Arrays.copyOf(pixels, pixels.length);
        exact.put(key, tiles.size());
        tiles.add(new BbkDemoTile(copy));
        return true;
    }

    private String bbkDemoTileKey(byte[] pixels) {
        return new String(pixels, StandardCharsets.ISO_8859_1);
    }

    private byte[][] extractBbkDemoTiles(int[] pixels, BbkDemoPalettePlan palettePlan) {
        byte[][] tiles = new byte[32 * 30][64];
        int tileIndex = 0;
        for (int ty = 0; ty < 30; ty++) {
            for (int tx = 0; tx < 32; tx++) {
                byte[] tile = tiles[tileIndex++];
                int paletteIndex = palettePlan.tilePalettes[(ty * 32) + tx] & 0x03;
                int[] palette = palettePlan.rgbPalettes[paletteIndex];
                int p = 0;
                for (int y = 0; y < 8; y++) {
                    int row = (ty * 8 + y) * BBK_DEMO_SCREEN_WIDTH + tx * 8;
                    for (int x = 0; x < 8; x++) {
                        tile[p++] = (byte) nearestBbkDemoPaletteEntry(pixels[row + x], palette);
                    }
                }
            }
        }
        return tiles;
    }

    private BbkDemoPalettePlan buildBbkDemoPalettePlan(int[] pixels) {
        int[] counts = new int[64];
        for (int pixel : pixels) {
            counts[nearestBbkNesColor(pixel)]++;
        }
        int[][] codes = new int[][]{
                buildBbkDemoPaletteGroup(counts, -1),
                buildBbkDemoPaletteGroup(counts, 0),
                buildBbkDemoPaletteGroup(counts, 1),
                buildBbkDemoPaletteGroup(counts, 2)
        };
        int[][] rgbPalettes = new int[4][4];
        byte[] ppuPalette = new byte[BBK_DEMO_PALETTE_BYTES];
        for (int group = 0; group < 4; group++) {
            for (int i = 0; i < 4; i++) {
                int code = codes[group][i] & 0x3F;
                rgbPalettes[group][i] = BBK_NES_PALETTE_RGB[code];
                ppuPalette[group * 4 + i] = (byte) code;
                ppuPalette[16 + group * 4 + i] = (byte) code;
            }
        }
        byte[] attributes = new byte[BBK_DEMO_NAMETABLE_BYTES - BBK_DEMO_ATTRIBUTE_OFFSET];
        byte[] tilePalettes = new byte[32 * 30];
        for (int ay = 0; ay < 8; ay++) {
            for (int ax = 0; ax < 8; ax++) {
                int value = 0;
                for (int quadrant = 0; quadrant < 4; quadrant++) {
                    int tileX = ax * 4 + (quadrant & 1) * 2;
                    int tileY = ay * 4 + ((quadrant >> 1) & 1) * 2;
                    int palette = selectBbkDemoPaletteForCell(pixels, tileX * 8, tileY * 8,
                            rgbPalettes);
                    value |= (palette & 0x03) << (quadrant * 2);
                    for (int dy = 0; dy < 2; dy++) {
                        for (int dx = 0; dx < 2; dx++) {
                            int px = tileX + dx;
                            int py = tileY + dy;
                            if (px < 32 && py < 30) {
                                tilePalettes[py * 32 + px] = (byte) palette;
                            }
                        }
                    }
                }
                attributes[ay * 8 + ax] = (byte) value;
            }
        }
        return new BbkDemoPalettePlan(ppuPalette, rgbPalettes, tilePalettes, attributes);
    }

    private int[] buildBbkDemoPaletteGroup(int[] counts, int family) {
        int[] group = new int[4];
        group[0] = 0x0F;
        boolean[] used = new boolean[64];
        used[0x0F] = true;
        group[1] = pickBbkDemoPaletteColor(counts, used, family, 0, 128);
        used[group[1] & 0x3F] = true;
        group[2] = pickBbkDemoPaletteColor(counts, used, family, 72, 205);
        used[group[2] & 0x3F] = true;
        group[3] = pickBbkDemoPaletteColor(counts, used, family, 150, 255);
        return group;
    }

    private int pickBbkDemoPaletteColor(int[] counts, boolean[] used, int family,
                                        int minLuma, int maxLuma) {
        int best = -1;
        long bestScore = Long.MIN_VALUE;
        int targetLuma = (minLuma + maxLuma) / 2;
        for (int code = 0; code < BBK_NES_PALETTE_RGB.length; code++) {
            if (used[code] || !isUsableBbkDemoPaletteColor(code)) continue;
            int rgb = BBK_NES_PALETTE_RGB[code];
            int luma = bbkDemoLuma(rgb);
            int bandPenalty = 0;
            if (luma < minLuma) bandPenalty = (minLuma - luma) * 64;
            else if (luma > maxLuma) bandPenalty = (luma - maxLuma) * 64;
            int colorFamily = bbkDemoColorFamily(rgb);
            long score = Math.max(1, counts[code]) * 4096L;
            if (family < 0) {
                score = colorFamily < 0 ? score * 4 : score / 8;
            } else if (colorFamily == family) {
                score *= 4;
            } else if (colorFamily < 0) {
                score /= 2;
            } else {
                score /= 8;
            }
            score -= Math.abs(luma - targetLuma) * 48L;
            score -= bandPenalty;
            if (score > bestScore) {
                bestScore = score;
                best = code;
            }
        }
        if (best >= 0) return best;
        return fallbackBbkDemoPaletteColor(used, family);
    }

    private int fallbackBbkDemoPaletteColor(boolean[] used, int family) {
        int[][] fallback = {
                {0x00, 0x10, 0x30},
                {0x06, 0x16, 0x37},
                {0x0A, 0x1A, 0x3A},
                {0x01, 0x11, 0x31}
        };
        int index = family < 0 ? 0 : Math.min(family + 1, fallback.length - 1);
        for (int code : fallback[index]) {
            if (!used[code]) return code;
        }
        for (int code = 0; code < BBK_NES_PALETTE_RGB.length; code++) {
            if (!used[code] && isUsableBbkDemoPaletteColor(code)) return code;
        }
        return 0x30;
    }

    private boolean isUsableBbkDemoPaletteColor(int code) {
        code &= 0x3F;
        if (code == 0x0F) return true;
        return BBK_NES_PALETTE_RGB[code] != 0x000000;
    }

    private int selectBbkDemoPaletteForCell(int[] pixels, int startX, int startY,
                                            int[][] rgbPalettes) {
        long[] scores = new long[4];
        int endX = Math.min(BBK_DEMO_SCREEN_WIDTH, startX + 16);
        int endY = Math.min(BBK_DEMO_SCREEN_HEIGHT, startY + 16);
        for (int y = startY; y < endY; y++) {
            int row = y * BBK_DEMO_SCREEN_WIDTH;
            for (int x = startX; x < endX; x++) {
                int argb = pixels[row + x];
                for (int p = 0; p < rgbPalettes.length; p++) {
                    scores[p] += nearestBbkDemoPaletteError(argb, rgbPalettes[p]);
                }
            }
        }
        int best = 0;
        for (int i = 1; i < scores.length; i++) {
            if (scores[i] < scores[best]) best = i;
        }
        return best;
    }

    private int nearestBbkNesColor(int argb) {
        int best = 0x0F;
        int bestScore = Integer.MAX_VALUE;
        for (int code = 0; code < BBK_NES_PALETTE_RGB.length; code++) {
            if (!isUsableBbkDemoPaletteColor(code)) continue;
            int score = rgbDistanceArgb(argb, BBK_NES_PALETTE_RGB[code]);
            if (score < bestScore) {
                bestScore = score;
                best = code;
            }
        }
        return best;
    }

    private int nearestBbkDemoPaletteEntry(int argb, int[] palette) {
        int best = 0;
        int bestScore = Integer.MAX_VALUE;
        for (int i = 0; i < palette.length; i++) {
            int score = rgbDistanceArgb(argb, palette[i]);
            if (score < bestScore) {
                bestScore = score;
                best = i;
            }
        }
        return best;
    }

    private int nearestBbkDemoPaletteError(int argb, int[] palette) {
        int bestScore = Integer.MAX_VALUE;
        for (int color : palette) {
            int score = rgbDistanceArgb(argb, color);
            if (score < bestScore) bestScore = score;
        }
        return bestScore;
    }

    private int rgbDistanceArgb(int argb, int rgb) {
        int dr = ((argb >> 16) & 0xFF) - ((rgb >> 16) & 0xFF);
        int dg = ((argb >> 8) & 0xFF) - ((rgb >> 8) & 0xFF);
        int db = (argb & 0xFF) - (rgb & 0xFF);
        return dr * dr + dg * dg + db * db;
    }

    private int bbkDemoLuma(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        return (r * 299 + g * 587 + b * 114) / 1000;
    }

    private int bbkDemoColorFamily(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        int max = Math.max(r, Math.max(g, b));
        int min = Math.min(r, Math.min(g, b));
        if (max - min < 32) return -1;
        if (r >= g && r >= b) return 0;
        if (g >= r && g >= b) return 1;
        return 2;
    }

    private int nearestBbkDemoTile(ArrayList<BbkDemoTile> tiles, byte[] pixels) {
        BbkDemoTile probe = new BbkDemoTile(pixels);
        int best = 0;
        int bestScore = Integer.MAX_VALUE;
        for (int i = 0; i < tiles.size(); i++) {
            int score = tiles.get(i).pixelDistance(probe);
            if (score < bestScore) {
                bestScore = score;
                best = i;
                if (score == 0) break;
            }
        }
        return best;
    }

    private byte[] encodeBbkDemoPatterns(ArrayList<BbkDemoTile> tiles) {
        byte[] patterns = new byte[BBK_DEMO_PATTERN_BYTES];
        for (int tileIndex = 0; tileIndex < BBK_DEMO_TILE_COUNT; tileIndex++) {
            byte[] tile = tileIndex < tiles.size() ? tiles.get(tileIndex).pixels : new byte[64];
            int out = tileIndex * 16;
            for (int plane = 0; plane < 2; plane++) {
                for (int y = 0; y < 8; y++) {
                    int row = 0;
                    for (int x = 0; x < 8; x++) {
                        row |= (((tile[y * 8 + x] >> plane) & 1) << (7 - x));
                    }
                    patterns[out++] = (byte) row;
                }
            }
        }
        return patterns;
    }

    private byte[] buildBbkMediaDemoCmd(BbkDemoFrameSet frameSet, int delayFrames)
            throws Exception {
        BbkDemoAsm asm = new BbkDemoAsm(BBK_DEMO_CMD_LOAD_ADDR);
        int zpPtr = 0x00;
        int zpPages = 0x02;
        int zpRem = 0x03;
        int zpFrame = 0x04;
        int zpDelayLo = 0x05;
        int zpDelayHi = 0x06;

        asm.sei();
        asm.cld();
        asm.ldxImm(0xFF);
        asm.txs();
        asm.ldaImm(0x00);
        asm.staAbs(0x2000);
        asm.staAbs(0x2001);
        asm.staAbs(0x4015);
        asm.jsrLabel("wait_vblank");
        asm.jsrLabel("wait_vblank");
        asm.jsrLabel("reset_mapper_video");
        asm.jsrLabel("select_mapper_video_page");
        asm.jsrLabel("setup_video_1k");
        asm.ldaImm(0);
        asm.staZp(zpFrame);

        asm.label("main_loop");
        asm.jsrLabel("wait_vblank");
        asm.jsrLabel("display_off");
        asm.jsrLabel("write_frame_palette");
        asm.jsrLabel("write_frame_patterns0");
        asm.jsrLabel("write_frame_nametable20");
        asm.jsrLabel("finish_display0");
        asm.jsrLabel("wait_delay");
        asm.incZp(zpFrame);
        asm.ldaZp(zpFrame);
        asm.cmpImm(frameSet.frames.size());
        asm.bne("main_loop");
        asm.ldaImm(0);
        asm.staZp(zpFrame);
        asm.jmpLabel("main_loop");

        asm.label("wait_vblank");
        asm.label("vblank_poll");
        asm.bitAbs(0x2002);
        asm.bpl("vblank_poll");
        asm.rts();

        asm.label("display_off");
        asm.ldaImm(0x00);
        asm.staAbs(0x6001);
        asm.staAbs(0x2001);
        asm.staAbs(0x6000);
        asm.staAbs(0x2000);
        asm.rts();

        asm.label("reset_mapper_video");
        int[] mapperRegs = {0xFF01, 0xFF12, 0xFF02, 0xFF06, 0xFF0A, 0xFF1A, 0xFF22};
        asm.ldaImm(0x00);
        for (int reg : mapperRegs) asm.staAbs(reg);
        asm.staAbs(0x5FFF);
        asm.staAbs(0x6000);
        asm.staAbs(0x6001);
        asm.rts();

        asm.label("select_mapper_video_page");
        asm.ldaImm(0x00);
        asm.staAbs(0x5FFF);
        asm.staAbs(0xFF01);
        asm.rts();

        asm.label("setup_video_1k");
        int[] bankRegs = {0xFF23, 0xFF2B, 0xFF33, 0xFF3B, 0xFF43, 0xFF4B, 0xFF53, 0xFF5B};
        for (int i = 0; i < bankRegs.length; i++) {
            asm.ldaImm(i);
            asm.staAbs(bankRegs[i]);
        }
        asm.rts();

        asm.label("load_frame_palette_ptr");
        asm.ldxZp(zpFrame);
        asm.ldaAbsXLabel("palette_lo");
        asm.staZp(zpPtr);
        asm.ldaAbsXLabel("palette_hi");
        asm.staZp(zpPtr + 1);
        asm.rts();

        asm.label("load_frame_pattern_ptr");
        asm.ldxZp(zpFrame);
        asm.ldaAbsXLabel("pattern_lo");
        asm.staZp(zpPtr);
        asm.ldaAbsXLabel("pattern_hi");
        asm.staZp(zpPtr + 1);
        asm.rts();

        asm.label("load_frame_nametable_ptr");
        asm.ldxZp(zpFrame);
        asm.ldaAbsXLabel("nametable_lo");
        asm.staZp(zpPtr);
        asm.ldaAbsXLabel("nametable_hi");
        asm.staZp(zpPtr + 1);
        asm.rts();

        asm.label("write_frame_palette");
        asm.jsrLabel("load_frame_palette_ptr");
        asm.bitAbs(0x2002);
        asm.ldaImm(0x3F);
        asm.staAbs(0x2006);
        asm.ldaImm(0x00);
        asm.staAbs(0x2006);
        emitBbkDemoBlobLen(asm, BBK_DEMO_PALETTE_BYTES, zpPages, zpRem);
        asm.jsrLabel("copy_blob");
        asm.rts();

        asm.label("write_frame_patterns0");
        asm.jsrLabel("load_frame_pattern_ptr");
        asm.bitAbs(0x2002);
        asm.ldaImm(0x00);
        asm.staAbs(0x2006);
        asm.staAbs(0x2006);
        emitBbkDemoBlobLen(asm, BBK_DEMO_PATTERN_BYTES, zpPages, zpRem);
        asm.jsrLabel("copy_blob");
        asm.rts();

        asm.label("write_frame_nametable20");
        asm.jsrLabel("load_frame_nametable_ptr");
        asm.bitAbs(0x2002);
        asm.ldaImm(0x20);
        asm.staAbs(0x2006);
        asm.ldaImm(0x00);
        asm.staAbs(0x2006);
        emitBbkDemoBlobLen(asm, BBK_DEMO_NAMETABLE_BYTES, zpPages, zpRem);
        asm.jsrLabel("copy_blob");
        asm.rts();

        asm.label("copy_blob");
        asm.ldyImm(0x00);
        asm.ldaZp(zpPages);
        asm.beq("copy_remainder");
        asm.label("copy_page");
        asm.ldaIndY(zpPtr);
        asm.staAbs(0x2007);
        asm.iny();
        asm.bne("copy_page");
        asm.incZp(zpPtr + 1);
        asm.decZp(zpPages);
        asm.bne("copy_page");
        asm.label("copy_remainder");
        asm.ldxZp(zpRem);
        asm.beq("copy_done");
        asm.ldyImm(0x00);
        asm.label("copy_remainder_loop");
        asm.ldaIndY(zpPtr);
        asm.staAbs(0x2007);
        asm.iny();
        asm.dex();
        asm.bne("copy_remainder_loop");
        asm.label("copy_done");
        asm.rts();

        asm.label("finish_display0");
        asm.bitAbs(0x2002);
        asm.ldaImm(0x00);
        asm.staAbs(0x2005);
        asm.staAbs(0x2005);
        asm.staAbs(0x6000);
        asm.staAbs(0x2000);
        asm.ldaImm(0x1E);
        asm.staAbs(0x6001);
        asm.staAbs(0x2001);
        asm.rts();

        asm.label("wait_delay");
        asm.ldaImm(delayFrames & 0xFF);
        asm.staZp(zpDelayLo);
        asm.ldaImm((delayFrames >> 8) & 0xFF);
        asm.staZp(zpDelayHi);
        asm.label("delay_loop");
        asm.jsrLabel("wait_vblank");
        asm.ldaZp(zpDelayLo);
        asm.bne("delay_dec_lo");
        asm.ldaZp(zpDelayHi);
        asm.beq("delay_done");
        asm.decZp(zpDelayHi);
        asm.decZp(zpDelayLo);
        asm.jmpLabel("delay_loop");
        asm.label("delay_dec_lo");
        asm.decZp(zpDelayLo);
        asm.jmpLabel("delay_loop");
        asm.label("delay_done");
        asm.rts();

        asm.label("palette_lo");
        for (int i = 0; i < frameSet.frames.size(); i++) {
            asm.byteLabelLo("frame_" + i + "_palette");
        }
        asm.label("palette_hi");
        for (int i = 0; i < frameSet.frames.size(); i++) {
            asm.byteLabelHi("frame_" + i + "_palette");
        }
        asm.label("pattern_lo");
        for (int i = 0; i < frameSet.frames.size(); i++) {
            asm.byteLabelLo("frame_" + i + "_patterns");
        }
        asm.label("pattern_hi");
        for (int i = 0; i < frameSet.frames.size(); i++) {
            asm.byteLabelHi("frame_" + i + "_patterns");
        }
        asm.label("nametable_lo");
        for (int i = 0; i < frameSet.frames.size(); i++) {
            asm.byteLabelLo("frame_" + i + "_nametable");
        }
        asm.label("nametable_hi");
        for (int i = 0; i < frameSet.frames.size(); i++) {
            asm.byteLabelHi("frame_" + i + "_nametable");
        }
        for (int i = 0; i < frameSet.frames.size(); i++) {
            BbkDemoFrame frame = frameSet.frames.get(i);
            asm.label("frame_" + i + "_palette");
            asm.bytes(frame.palette);
            asm.label("frame_" + i + "_patterns");
            asm.bytes(frame.patterns);
            asm.label("frame_" + i + "_nametable");
            asm.bytes(frame.nametable);
        }

        byte[] body = asm.resolve();
        ByteArrayOutputStream out = new ByteArrayOutputStream(body.length + 2);
        out.write(BBK_DEMO_CMD_LOAD_ADDR & 0xFF);
        out.write((BBK_DEMO_CMD_LOAD_ADDR >> 8) & 0xFF);
        out.write(body);
        return out.toByteArray();
    }

    private void emitBbkDemoBlobLen(BbkDemoAsm asm, int length, int zpPages, int zpRem) {
        asm.ldaImm(length / 256);
        asm.staZp(zpPages);
        asm.ldaImm(length % 256);
        asm.staZp(zpRem);
    }

    private int totalFatPayloadBytes(ArrayList<Fat12File> files) {
        int total = 0;
        if (files == null) return total;
        for (Fat12File file : files) {
            if (file != null && file.data != null) {
                total += file.data.length;
            }
        }
        return total;
    }

    private byte[] buildBbkGraTemplateImage(byte[] source, ArrayList<Fat12File> graFiles,
                                            int delayFrames) throws Exception {
        Fat12Geometry geometry = new Fat12Geometry(source);
        byte[] image = Arrays.copyOf(source, source.length);
        if (graFiles == null || graFiles.size() < BBK_GRA_DEMO_FRAME_COUNT) {
            throw new IllegalStateException("GRA帧数量不足，无法替换模板。");
        }
        for (int i = 0; i < BBK_GRA_DEMO_FRAME_COUNT; i++) {
            Fat12File file = graFiles.get(i);
            writeFat12FileDataInPlace(image, geometry, file.name, file.ext, file.data);
        }
        writeFat12FileDataInPlace(image, geometry, "SDOS", "DSP",
                buildCleanBbkGraDemoScript(delayFrames), true);
        verifyBbkGraDemoImage(image);
        return image;
    }

    private void writeFat12FileDataInPlace(byte[] image, Fat12Geometry geometry,
                                           String name, String ext, byte[] data) throws Exception {
        writeFat12FileDataInPlace(image, geometry, name, ext, data, false);
    }

    private void writeFat12FileDataInPlace(byte[] image, Fat12Geometry geometry,
                                           String name, String ext, byte[] data,
                                           boolean updateSize) throws Exception {
        byte[] target = fat12RootName(name, ext);
        int fatOffset = geometry.reservedSectors * geometry.bytesPerSector;
        byte[] fat = Arrays.copyOfRange(image, fatOffset,
                fatOffset + geometry.sectorsPerFat * geometry.bytesPerSector);
        for (int i = 0; i < geometry.rootEntries; i++) {
            int offset = geometry.rootOffset + i * 32;
            int first = image[offset] & 0xFF;
            if (first == 0x00) break;
            if (first == 0xE5) continue;
            if (!bytesEqual(image, offset, target, 0, target.length)) continue;
            int cluster = (image[offset + 26] & 0xFF) | ((image[offset + 27] & 0xFF) << 8);
            int size = (image[offset + 28] & 0xFF)
                    | ((image[offset + 29] & 0xFF) << 8)
                    | ((image[offset + 30] & 0xFF) << 16)
                    | ((image[offset + 31] & 0xFF) << 24);
            if (data.length > size) {
                throw new IllegalStateException(name + "." + ext + "超过模板文件容量。");
            }
            int cleared = 0;
            int copied = 0;
            while (cluster >= 2 && cluster < 0xFF8 && cleared < size) {
                int dataOffset = geometry.dataOffset + (cluster - 2) * geometry.clusterSize;
                int count = Math.min(geometry.clusterSize, size - cleared);
                Arrays.fill(image, dataOffset, dataOffset + count, (byte) 0);
                int copy = Math.min(count, data.length - copied);
                if (copy > 0) {
                    System.arraycopy(data, copied, image, dataOffset, copy);
                    copied += copy;
                }
                cleared += count;
                cluster = getFat12(fat, cluster);
            }
            if (copied < data.length) {
                throw new IllegalStateException(name + "." + ext + "模板簇链不足。");
            }
            if (updateSize) {
                int newSize = data.length;
                image[offset + 28] = (byte) (newSize & 0xFF);
                image[offset + 29] = (byte) ((newSize >> 8) & 0xFF);
                image[offset + 30] = (byte) ((newSize >> 16) & 0xFF);
                image[offset + 31] = (byte) ((newSize >> 24) & 0xFF);
            }
            return;
        }
        throw new IllegalStateException("GRA模板缺少 " + name + "." + ext);
    }

    private byte[] buildCleanBbkGraDemoScript(int delayFrames) {
        int time = bbkGraDemoWaitTime(delayFrames);
        StringBuilder script = new StringBuilder(2048);
        for (int i = 1; i <= BBK_GRA_DEMO_FRAME_COUNT; i++) {
            String name = i == 1 ? "main" : "f" + i;
            String next = i == BBK_GRA_DEMO_FRAME_COUNT ? "main" : "f" + (i + 1);
            script.append("<desktop resource=\"sdos.res\",background=\"p")
                    .append(i)
                    .append(".gra\",name=\"")
                    .append(name)
                    .append("\">\r\n")
                    .append("<wait time=")
                    .append(time)
                    .append(">\r\n")
                    .append("<go href=\"")
                    .append(next)
                    .append("\">\r\n");
        }
        return script.toString().getBytes(StandardCharsets.US_ASCII);
    }

    private int bbkGraDemoWaitTime(int delayFrames) {
        return Math.max(1, Math.min(999, delayFrames));
    }

    private void verifyBbkGraDemoImage(byte[] image) throws Exception {
        Fat12Geometry geometry = new Fat12Geometry(image);
        for (int i = 1; i <= BBK_GRA_DEMO_FRAME_COUNT; i++) {
            byte[] data = extractFat12File(image, geometry, "P" + i, "GRA").data;
            if (!isGraScreenTiles(data)) {
                throw new IllegalStateException("生成后校验失败：P" + i + ".GRA 不是有效BBK GRA画面。");
            }
            if ((data[2] & 0xFF) != 0 || (data[3] & 0xFF) != 0) {
                throw new IllegalStateException("生成后校验失败：P" + i + ".GRA 头部不匹配BBK GRA格式。");
            }
        }
        String script = new String(extractFat12File(image, geometry, "SDOS", "DSP").data,
                StandardCharsets.US_ASCII);
        if (!script.contains("<wait time=") || script.contains("ctblank")) {
            throw new IllegalStateException("生成后校验失败：SDOS脚本未使用定时等待循环。");
        }
    }

    private byte[] buildBbkDemoFatImage(byte[] source, byte[] cmd,
                                        ArrayList<Fat12File> extraFiles) throws Exception {
        Fat12Geometry geometry = new Fat12Geometry(source);
        if (geometry.bytesPerSector != 512) {
            throw new IllegalStateException("模板盘扇区大小不支持。");
        }
        byte[] boot = Arrays.copyOfRange(source, 0, geometry.bytesPerSector);
        byte[] label = "MEDIA DEMO ".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(label, 0, boot, 43, Math.min(label.length, 11));

        ArrayList<Fat12File> files = new ArrayList<>();
        files.add(extractFat12File(source, geometry, "BBGDOS", "SYS"));
        files.add(extractFat12File(source, geometry, "COMMAND", "CMD"));
        files.add(new Fat12File("AUTOEXEC", "BAT",
                "demo8bit\r\n".getBytes(StandardCharsets.US_ASCII), 0x20));
        files.add(new Fat12File("DEMO8BIT", "CMD", cmd, 0x20));
        if (extraFiles != null) {
            files.addAll(extraFiles);
        }
        if (files.size() > geometry.rootEntries) {
            throw new IllegalStateException("演示盘目录项不足，请减少帧数。");
        }

        byte[] image = new byte[geometry.totalSectors * geometry.bytesPerSector];
        Arrays.fill(image, (byte) 0xF6);
        System.arraycopy(boot, 0, image, 0, boot.length);

        byte[] fat = new byte[geometry.sectorsPerFat * geometry.bytesPerSector];
        fat[0] = source[21];
        fat[1] = (byte) 0xFF;
        fat[2] = (byte) 0xFF;
        byte[] root = new byte[geometry.rootEntries * 32];
        int nextCluster = 2;
        int maxClusters = (image.length - geometry.dataOffset) / geometry.clusterSize + 2;
        for (int i = 0; i < files.size(); i++) {
            Fat12File file = files.get(i);
            int clusters = Math.max(1, (file.data.length + geometry.clusterSize - 1)
                    / geometry.clusterSize);
            if (nextCluster + clusters >= maxClusters) {
                throw new IllegalStateException("演示盘容量不足，请选择降帧或更短片段。");
            }
            int firstCluster = nextCluster;
            for (int c = 0; c < clusters; c++) {
                int cluster = nextCluster + c;
                setFat12(fat, cluster, c == clusters - 1 ? 0xFFF : cluster + 1);
                int imageOffset = geometry.dataOffset + (cluster - 2) * geometry.clusterSize;
                int sourceOffset = c * geometry.clusterSize;
                int count = Math.min(geometry.clusterSize, file.data.length - sourceOffset);
                if (count > 0) {
                    System.arraycopy(file.data, sourceOffset, image, imageOffset, count);
                }
            }
            writeFat12RootEntry(root, i, file, firstCluster);
            nextCluster += clusters;
        }

        for (int i = 0; i < geometry.fatCount; i++) {
            int offset = (geometry.reservedSectors + i * geometry.sectorsPerFat)
                    * geometry.bytesPerSector;
            System.arraycopy(fat, 0, image, offset, fat.length);
        }
        System.arraycopy(root, 0, image, geometry.rootOffset, root.length);
        return image;
    }

    private Fat12File extractFat12File(byte[] image, Fat12Geometry geometry,
                                       String name, String ext) throws Exception {
        byte[] target = fat12RootName(name, ext);
        int fatOffset = geometry.reservedSectors * geometry.bytesPerSector;
        byte[] fat = Arrays.copyOfRange(image, fatOffset,
                fatOffset + geometry.sectorsPerFat * geometry.bytesPerSector);
        for (int i = 0; i < geometry.rootEntries; i++) {
            int offset = geometry.rootOffset + i * 32;
            int first = image[offset] & 0xFF;
            if (first == 0x00) break;
            if (first == 0xE5) continue;
            if (!bytesEqual(image, offset, target, 0, target.length)) continue;
            int attr = image[offset + 11] & 0xFF;
            int cluster = (image[offset + 26] & 0xFF) | ((image[offset + 27] & 0xFF) << 8);
            int size = (image[offset + 28] & 0xFF)
                    | ((image[offset + 29] & 0xFF) << 8)
                    | ((image[offset + 30] & 0xFF) << 16)
                    | ((image[offset + 31] & 0xFF) << 24);
            ByteArrayOutputStream out = new ByteArrayOutputStream(size);
            while (cluster >= 2 && cluster < 0xFF8) {
                int dataOffset = geometry.dataOffset + (cluster - 2) * geometry.clusterSize;
                out.write(image, dataOffset,
                        Math.min(geometry.clusterSize, image.length - dataOffset));
                cluster = getFat12(fat, cluster);
            }
            byte[] data = out.toByteArray();
            if (data.length > size) data = Arrays.copyOf(data, size);
            return new Fat12File(name, ext, data, attr);
        }
        throw new IllegalStateException("模板盘缺少 " + name + "." + ext);
    }

    private boolean bytesEqual(byte[] a, int aOffset, byte[] b, int bOffset, int length) {
        if (aOffset + length > a.length || bOffset + length > b.length) return false;
        for (int i = 0; i < length; i++) {
            if (a[aOffset + i] != b[bOffset + i]) return false;
        }
        return true;
    }

    private int getFat12(byte[] fat, int cluster) {
        int pos = cluster + cluster / 2;
        if ((cluster & 1) != 0) {
            return (((fat[pos] & 0xFF) >> 4) | ((fat[pos + 1] & 0xFF) << 4)) & 0x0FFF;
        }
        return ((fat[pos] & 0xFF) | ((fat[pos + 1] & 0x0F) << 8)) & 0x0FFF;
    }

    private void setFat12(byte[] fat, int cluster, int value) {
        int pos = cluster + cluster / 2;
        value &= 0x0FFF;
        if ((cluster & 1) != 0) {
            fat[pos] = (byte) ((fat[pos] & 0x0F) | ((value << 4) & 0xF0));
            fat[pos + 1] = (byte) ((value >> 4) & 0xFF);
        } else {
            fat[pos] = (byte) (value & 0xFF);
            fat[pos + 1] = (byte) ((fat[pos + 1] & 0xF0) | ((value >> 8) & 0x0F));
        }
    }

    private void writeFat12RootEntry(byte[] root, int index, Fat12File file, int cluster) {
        int offset = index * 32;
        byte[] name = fat12RootName(file.name, file.ext);
        System.arraycopy(name, 0, root, offset, name.length);
        root[offset + 11] = (byte) (file.attr & 0xFF);
        root[offset + 26] = (byte) (cluster & 0xFF);
        root[offset + 27] = (byte) ((cluster >> 8) & 0xFF);
        int size = file.data.length;
        root[offset + 28] = (byte) (size & 0xFF);
        root[offset + 29] = (byte) ((size >> 8) & 0xFF);
        root[offset + 30] = (byte) ((size >> 16) & 0xFF);
        root[offset + 31] = (byte) ((size >> 24) & 0xFF);
    }

    private byte[] fat12RootName(String name, String ext) {
        byte[] out = new byte[11];
        Arrays.fill(out, (byte) ' ');
        byte[] n = name.toUpperCase(Locale.US).getBytes(StandardCharsets.US_ASCII);
        byte[] e = ext.toUpperCase(Locale.US).getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(n, 0, out, 0, Math.min(8, n.length));
        System.arraycopy(e, 0, out, 8, Math.min(3, e.length));
        return out;
    }

    private byte[] readAssetBytes(String assetPath) throws Exception {
        try (InputStream in = getAssets().open(assetPath);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            copyStream(in, out);
            return out.toByteArray();
        }
    }

    private byte[] readBbkDemoTemplateImage() throws Exception {
        Exception last = null;
        StringBuilder tried = new StringBuilder();
        for (String asset : BBK_DEMO_TEMPLATE_ASSETS) {
            if (asset == null || asset.isEmpty()) continue;
            if (tried.length() > 0) tried.append('\n');
            tried.append(asset);
            try {
                return readAssetBytes(asset);
            } catch (Exception e) {
                last = e;
            }
        }
        String message = last == null ? "未知错误" : (last.getMessage() == null
                ? last.toString() : last.getMessage());
        throw new IllegalStateException("LPC 测试镜像模板读取失败。\n已尝试：\n"
                + tried + "\n\n最后错误：" + message);
    }

    private File uniqueBbkDemoOutputFile(File dir, String sourceName) {
        String base = sourceName == null ? "media" : sourceName;
        int dot = base.lastIndexOf('.');
        if (dot > 0) base = base.substring(0, dot);
        base = base.replaceAll("[^A-Za-z0-9._\\-\\u4e00-\\u9fa5]+", "_");
        if (base.isEmpty()) base = "media";
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
        File file = new File(dir, stamp + "-" + base + "-BBK演示.IMG");
        int index = 2;
        while (file.exists()) {
            file = new File(dir, stamp + "-" + base + "-BBK演示-" + index + ".IMG");
            index++;
        }
        return file;
    }

    private void handleEightBitMediaSelected(Uri uri) {
        cancelEightBitMediaTask();
        String name = importedFileName(uri, "media");
        String kind = eightBitMediaKind(uri, name);
        if (kind == null) {
            showDialogMessage("8bit 影像工坊", "请选择图片或视频文件。");
            return;
        }
        eightBitMediaCancel = false;
        eightBitLastOutputFile = null;
        eightBitLastOutputKind = null;
        TextView progress = eightBitMediaStatusView;
        updateEightBitPreviewPlaceholder("CONVERT · " + name);
        updateEightBitMediaStatus("CONVERT · " + name);
        eightBitMediaThread = new Thread(() -> {
            File output = null;
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY);
                File dir = mediaOutputDir(EIGHT_BIT_MEDIA_DIR);
                if ("image".equals(kind)) {
                    output = convertEightBitImage(uri, name, dir, progress);
                } else {
                    output = convertEightBitVideo(uri, name, dir, progress);
                }
                File finalOutput = output;
                handler.post(() -> {
                    eightBitLastOutputFile = finalOutput;
                    eightBitLastOutputKind = kind;
                    updateEightBitMediaStatus("DONE · " + finalOutput.getAbsolutePath());
                    if ("video".equals(kind)) {
                        updateEightBitPreviewVideo(finalOutput);
                    }
                    refreshEightBitMediaLibrary();
                    Toast.makeText(this, "8bit 转换完成", Toast.LENGTH_SHORT).show();
                });
            } catch (Exception e) {
                String message = e.getMessage() == null ? e.toString() : e.getMessage();
                handler.post(() -> {
                    updateEightBitMediaStatus("ERROR · " + sanitizeLogText(message, 120));
                    showDialogMessage("转换失败", message);
                });
            } finally {
                eightBitMediaThread = null;
            }
        }, "BBK8BitMedia");
        eightBitMediaThread.setPriority(Thread.MAX_PRIORITY);
        eightBitMediaThread.start();
    }

    private void cancelEightBitMediaTask() {
        eightBitMediaCancel = true;
        if (eightBitMediaThread != null) {
            eightBitMediaThread.interrupt();
            eightBitMediaThread = null;
        }
        if (eightBitPreviewVideoView != null) {
            try {
                eightBitPreviewVideoView.stopPlayback();
            } catch (Exception ignored) {
            }
        }
    }

    private void updateEightBitMediaStatus(String text) {
        if (eightBitMediaStatusView == null) return;
        handler.post(() -> {
            if (eightBitMediaStatusView != null) {
                eightBitMediaStatusView.setText(text);
            }
        });
    }

    private void updateEightBitProgress(TextView view, String text) {
        handler.post(() -> {
            if (view != null) view.setText(text);
        });
    }

    private String eightBitMediaKind(Uri uri, String name) {
        String mime = null;
        try {
            mime = getContentResolver().getType(uri);
        } catch (Exception ignored) {
        }
        if (mime != null) {
            if (mime.startsWith("image/")) return "image";
            if (mime.startsWith("video/")) return "video";
        }
        String lower = name == null ? "" : name.toLowerCase(Locale.US);
        if (lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg")
                || lower.endsWith(".webp") || lower.endsWith(".bmp")) {
            return "image";
        }
        if (lower.endsWith(".mp4") || lower.endsWith(".m4v") || lower.endsWith(".mov")
                || lower.endsWith(".3gp") || lower.endsWith(".mkv") || lower.endsWith(".webm")) {
            return "video";
        }
        return null;
    }

    private File convertEightBitImage(Uri uri, String name, File dir, TextView progress)
            throws Exception {
        throwIfEightBitCancelled();
        int width = eightBitTargetWidth();
        int height = eightBitTargetHeight();
        updateEightBitProgress(progress, "图片解码 · " + name);
        Bitmap source = decodeBitmapForEightBit(uri, width, height);
        try {
            throwIfEightBitCancelled();
            updateEightBitProgress(progress, "RGB332 抖动 · " + width + "x" + height);
            Bitmap converted = renderEightBitBitmap(source, width, height, true);
            File output = uniqueEightBitOutputFile(dir, name, ".png");
            try (FileOutputStream out = new FileOutputStream(output)) {
                if (!converted.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    throw new IllegalStateException("PNG 写入失败。");
                }
                updateEightBitPreviewBitmap(converted.copy(Bitmap.Config.ARGB_8888, false),
                        "IMAGE · " + width + "x" + height);
            } finally {
                converted.recycle();
            }
            return output;
        } finally {
            source.recycle();
        }
    }

    private Bitmap decodeBitmapForEightBit(Uri uri, int targetWidth, int targetHeight)
            throws Exception {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IllegalStateException("无法打开图片。");
            BitmapFactory.decodeStream(in, null, bounds);
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw new IllegalStateException("无法解析图片尺寸。");
        }
        int sample = 1;
        int maxDecodeWidth = Math.max(targetWidth * 4, targetWidth);
        int maxDecodeHeight = Math.max(targetHeight * 4, targetHeight);
        while (bounds.outWidth / sample > maxDecodeWidth
                || bounds.outHeight / sample > maxDecodeHeight) {
            sample *= 2;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        options.inSampleSize = Math.max(1, sample);
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IllegalStateException("无法打开图片。");
            Bitmap bitmap = BitmapFactory.decodeStream(in, null, options);
            if (bitmap == null) throw new IllegalStateException("图片解码失败。");
            return bitmap;
        }
    }

    private Bitmap renderEightBitBitmap(Bitmap source, int targetWidth, int targetHeight,
                                        boolean useParallel) throws Exception {
        Bitmap target = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(target);
        canvas.drawColor(Color.BLACK);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        RectF dest = fillCenterRect(source.getWidth(), source.getHeight(), targetWidth, targetHeight);
        canvas.drawBitmap(source, null, dest, paint);
        int[] pixels = new int[targetWidth * targetHeight];
        target.getPixels(pixels, 0, targetWidth, 0, 0, targetWidth, targetHeight);
        applyRgb332Dither(pixels, targetWidth, targetHeight, useParallel);
        target.setPixels(pixels, 0, targetWidth, 0, 0, targetWidth, targetHeight);
        return target;
    }

    private Bitmap renderBbkGraSourceBitmap(Bitmap source, int targetWidth, int targetHeight) {
        Bitmap target = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(target);
        canvas.drawColor(Color.BLACK);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        RectF dest = fillCenterRect(source.getWidth(), source.getHeight(), targetWidth, targetHeight);
        canvas.drawBitmap(source, null, dest, paint);
        return target;
    }

    private void applyRgb332Dither(int[] pixels, int width, int height, boolean useParallel)
            throws Exception {
        if (!useParallel || height < 32) {
            quantizeRowsRgb332(pixels, width, 0, height);
            return;
        }
        int workers = eightBitWorkerCount();
        ExecutorService executor = newEightBitWorkerPool(workers);
        ArrayList<Future<?>> futures = new ArrayList<>();
        int rowsPerTask = Math.max(8, (height + workers - 1) / workers);
        for (int y = 0; y < height; y += rowsPerTask) {
            final int start = y;
            final int end = Math.min(height, y + rowsPerTask);
            futures.add(executor.submit(() -> {
                Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY);
                quantizeRowsRgb332(pixels, width, start, end);
            }));
        }
        try {
            for (Future<?> future : futures) {
                future.get();
            }
        } finally {
            executor.shutdownNow();
        }
    }

    private void quantizeRowsRgb332(int[] pixels, int width, int startY, int endY) {
        for (int y = startY; y < endY; y++) {
            int row = y * width;
            for (int x = 0; x < width; x++) {
                pixels[row + x] = quantizeRgb332(pixels[row + x], x, y);
            }
        }
    }

    private int quantizeRgb332(int argb, int x, int y) {
        int threshold = EIGHT_BIT_BAYER_4X4[((y & 3) << 2) | (x & 3)] - 8;
        int adjust = threshold * 4;
        int r = clampByte(((argb >> 16) & 0xFF) + adjust);
        int g = clampByte(((argb >> 8) & 0xFF) + adjust);
        int b = clampByte((argb & 0xFF) + adjust);
        int rq = (r * 7 + 127) / 255;
        int gq = (g * 7 + 127) / 255;
        int bq = (b * 3 + 127) / 255;
        int ro = rq * 255 / 7;
        int go = gq * 255 / 7;
        int bo = bq * 255 / 3;
        return 0xFF000000 | (ro << 16) | (go << 8) | bo;
    }

    private int clampByte(int value) {
        if (value < 0) return 0;
        if (value > 255) return 255;
        return value;
    }

    private RectF fillCenterRect(int sourceWidth, int sourceHeight,
                                 int targetWidth, int targetHeight) {
        float scale = Math.max(targetWidth / (float) Math.max(1, sourceWidth),
                targetHeight / (float) Math.max(1, sourceHeight));
        float width = sourceWidth * scale;
        float height = sourceHeight * scale;
        float left = (targetWidth - width) * 0.5f;
        float top = (targetHeight - height) * 0.5f;
        return new RectF(left, top, left + width, top + height);
    }

    private int eightBitTargetWidth() {
        try {
            return Math.max(16, nativeFrameWidth()) & ~1;
        } catch (Exception e) {
            return 256;
        }
    }

    private int eightBitTargetHeight() {
        try {
            return Math.max(16, nativeFrameHeight()) & ~1;
        } catch (Exception e) {
            return 240;
        }
    }

    private File uniqueEightBitOutputFile(File dir, String inputName, String extension) {
        String base = inputName == null ? "media" : inputName;
        int dot = base.lastIndexOf('.');
        if (dot > 0) base = base.substring(0, dot);
        base = base.replaceAll("[^A-Za-z0-9._\\-\\u4e00-\\u9fa5]+", "_");
        if (base.isEmpty()) base = "media";
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
        File file = new File(dir, stamp + "-" + base + "-8bit" + extension);
        int index = 2;
        while (file.exists()) {
            file = new File(dir, stamp + "-" + base + "-8bit-" + index + extension);
            index++;
        }
        return file;
    }

    private int eightBitWorkerCount() {
        return Math.max(2, Runtime.getRuntime().availableProcessors());
    }

    private ExecutorService newEightBitWorkerPool(int workers) {
        ThreadFactory factory = runnable -> {
            Thread thread = new Thread(runnable, "BBK8BitWorker");
            thread.setPriority(Thread.MAX_PRIORITY);
            return thread;
        };
        return Executors.newFixedThreadPool(Math.max(1, workers), factory);
    }

    private void throwIfEightBitCancelled() throws InterruptedException {
        if (eightBitMediaCancel || Thread.currentThread().isInterrupted()) {
            throw new InterruptedException("转换已取消。");
        }
    }

    private File convertEightBitVideo(Uri uri, String name, File dir, TextView progress)
            throws Exception {
        throwIfEightBitCancelled();
        int targetWidth = eightBitTargetWidth();
        int targetHeight = eightBitTargetHeight();
        File output = uniqueEightBitOutputFile(dir, name, ".mp4");
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        ExecutorService workers = null;
        AvcEncoder encoder = null;
        try {
            retriever.setDataSource(this, uri);
            long durationMs = getVideoMetadataLong(retriever,
                    MediaMetadataRetriever.METADATA_KEY_DURATION, 0L);
            if (durationMs <= 0L) {
                throw new IllegalStateException("无法读取视频时长。");
            }
            int sourceWidth = getVideoMetadataInt(retriever,
                    MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH, targetWidth);
            int sourceHeight = getVideoMetadataInt(retriever,
                    MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT, targetHeight);
            int rotation = getVideoMetadataInt(retriever,
                    MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION, 0);
            int fps = EIGHT_BIT_VIDEO_FPS;
            int frameCount = Math.max(1, (int) ((durationMs * fps + 999L) / 1000L));
            AvcEncoderConfig config = selectAvcEncoderConfig();
            encoder = new AvcEncoder(output, targetWidth, targetHeight, fps, config);
            int workerCount = eightBitWorkerCount();
            workers = newEightBitWorkerPool(workerCount);
            int window = Math.max(2, workerCount * EIGHT_BIT_WORKER_WINDOW_MULTIPLIER);
            ArrayList<Future<EightBitFramePacket>> pending = new ArrayList<>();
            int submitted = 0;
            int encoded = 0;
            long startMs = SystemClock.uptimeMillis();
            updateEightBitProgress(progress, "视频转换 · 0% · " + targetWidth + "x" + targetHeight
                    + " · " + fps + "fps");
            while (encoded < frameCount) {
                throwIfEightBitCancelled();
                while (submitted < frameCount && pending.size() < window) {
                    long timeUs = submitted * 1_000_000L / fps;
                    int frameIndex = submitted;
                    Bitmap frame = readEightBitVideoFrame(retriever, timeUs, sourceWidth,
                            sourceHeight, rotation, targetWidth, targetHeight);
                    pending.add(workers.submit(() -> {
                        Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY);
                        try {
                            boolean publishPreview = frameIndex == 0
                                    || frameIndex % Math.max(1, fps / 4) == 0;
                            return renderEightBitFrame(frame, targetWidth, targetHeight,
                                    config.colorFormat, publishPreview);
                        } finally {
                            frame.recycle();
                        }
                    }));
                    submitted++;
                }
                Future<EightBitFramePacket> future = pending.remove(0);
                EightBitFramePacket packet = future.get();
                long presentationUs = encoded * 1_000_000L / fps;
                encoder.encodeFrame(packet.yuv, presentationUs);
                if (packet.previewBitmap != null) {
                    updateEightBitPreviewBitmap(packet.previewBitmap,
                            "CONVERT · frame " + (encoded + 1) + "/" + frameCount);
                }
                encoded++;
                if (encoded == frameCount || encoded % Math.max(1, fps / 2) == 0) {
                    int percent = Math.round(encoded * 100f / frameCount);
                    long elapsed = Math.max(1L, SystemClock.uptimeMillis() - startMs);
                    int speed = (int) Math.max(1L, encoded * 1000L / elapsed);
                    String text = "视频转换 · " + percent + "% · "
                            + encoded + "/" + frameCount + " frames · " + speed + "fps";
                    updateEightBitProgress(progress, text);
                    updateEightBitMediaStatus("CONVERT · " + text);
                }
            }
            encoder.finish(frameCount * 1_000_000L / fps);
            return output;
        } catch (Exception e) {
            if (output.exists()) output.delete();
            throw e;
        } finally {
            if (workers != null) workers.shutdownNow();
            if (encoder != null) encoder.close();
            try {
                retriever.release();
            } catch (Exception ignored) {
            }
        }
    }

    private Bitmap readEightBitVideoFrame(MediaMetadataRetriever retriever, long timeUs,
                                          int sourceWidth, int sourceHeight, int rotation,
                                          int targetWidth, int targetHeight) {
        Bitmap frame = null;
        int fillTargetWidth = (rotation == 90 || rotation == 270) ? targetHeight : targetWidth;
        int fillTargetHeight = (rotation == 90 || rotation == 270) ? targetWidth : targetHeight;
        int[] fill = fillSize(sourceWidth, sourceHeight, fillTargetWidth, fillTargetHeight);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            try {
                frame = retriever.getScaledFrameAtTime(timeUs,
                        MediaMetadataRetriever.OPTION_CLOSEST, fill[0], fill[1]);
            } catch (Exception ignored) {
            }
        }
        if (frame == null) {
            frame = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST);
        }
        if (frame == null) {
            frame = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888);
            frame.eraseColor(Color.BLACK);
            return frame;
        }
        return rotateBitmapIfNeeded(frame, rotation);
    }

    private int[] fillSize(int sourceWidth, int sourceHeight, int targetWidth, int targetHeight) {
        float scale = Math.max(targetWidth / (float) Math.max(1, sourceWidth),
                targetHeight / (float) Math.max(1, sourceHeight));
        int width = Math.max(2, Math.round(sourceWidth * scale)) & ~1;
        int height = Math.max(2, Math.round(sourceHeight * scale)) & ~1;
        return new int[]{width, height};
    }

    private Bitmap rotateBitmapIfNeeded(Bitmap source, int rotation) {
        if (rotation != 90 && rotation != 180 && rotation != 270) return source;
        Matrix matrix = new Matrix();
        matrix.postRotate(rotation);
        Bitmap rotated = Bitmap.createBitmap(source, 0, 0,
                source.getWidth(), source.getHeight(), matrix, true);
        if (rotated != source) source.recycle();
        return rotated;
    }

    private EightBitFramePacket renderEightBitFrame(Bitmap source, int targetWidth, int targetHeight,
                                                    int colorFormat, boolean publishPreview) {
        Bitmap target = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(target);
        canvas.drawColor(Color.BLACK);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        RectF dest = fillCenterRect(source.getWidth(), source.getHeight(), targetWidth, targetHeight);
        canvas.drawBitmap(source, null, dest, paint);
        int[] pixels = new int[targetWidth * targetHeight];
        target.getPixels(pixels, 0, targetWidth, 0, 0, targetWidth, targetHeight);
        quantizeRowsRgb332(pixels, targetWidth, 0, targetHeight);
        Bitmap preview = null;
        if (publishPreview) {
            target.setPixels(pixels, 0, targetWidth, 0, 0, targetWidth, targetHeight);
            preview = target.copy(Bitmap.Config.ARGB_8888, false);
        }
        target.recycle();
        return new EightBitFramePacket(
                rgbPixelsToYuv420(pixels, targetWidth, targetHeight, colorFormat),
                preview);
    }

    private byte[] rgbPixelsToYuv420(int[] pixels, int width, int height, int colorFormat) {
        int frameSize = width * height;
        byte[] out = new byte[frameSize * 3 / 2];
        boolean planar = isPlanarYuv420(colorFormat);
        int uOffset = frameSize;
        int vOffset = frameSize + frameSize / 4;
        int uvOffset = frameSize;
        for (int y = 0; y < height; y++) {
            int row = y * width;
            for (int x = 0; x < width; x++) {
                int rgb = pixels[row + x];
                int r = (rgb >> 16) & 0xFF;
                int g = (rgb >> 8) & 0xFF;
                int b = rgb & 0xFF;
                int yy = clampByte(((66 * r + 129 * g + 25 * b + 128) >> 8) + 16);
                out[row + x] = (byte) yy;
                if ((x & 1) == 0 && (y & 1) == 0) {
                    int uu = clampByte(((-38 * r - 74 * g + 112 * b + 128) >> 8) + 128);
                    int vv = clampByte(((112 * r - 94 * g - 18 * b + 128) >> 8) + 128);
                    int chromaIndex = (y / 2) * (width / 2) + (x / 2);
                    if (planar) {
                        out[uOffset + chromaIndex] = (byte) uu;
                        out[vOffset + chromaIndex] = (byte) vv;
                    } else {
                        int offset = uvOffset + (y / 2) * width + x;
                        out[offset] = (byte) uu;
                        out[offset + 1] = (byte) vv;
                    }
                }
            }
        }
        return out;
    }

    private boolean isPlanarYuv420(int colorFormat) {
        return colorFormat == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar
                || colorFormat == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420PackedPlanar;
    }

    private int getVideoMetadataInt(MediaMetadataRetriever retriever, int key, int fallback) {
        try {
            String value = retriever.extractMetadata(key);
            if (value == null || value.isEmpty()) return fallback;
            return Integer.parseInt(value);
        } catch (Exception e) {
            return fallback;
        }
    }

    private long getVideoMetadataLong(MediaMetadataRetriever retriever, int key, long fallback) {
        try {
            String value = retriever.extractMetadata(key);
            if (value == null || value.isEmpty()) return fallback;
            return Long.parseLong(value);
        } catch (Exception e) {
            return fallback;
        }
    }

    private AvcEncoderConfig selectAvcEncoderConfig() throws Exception {
        int[] preferred = {
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420PackedSemiPlanar,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420PackedPlanar,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
        };
        MediaCodecList list = new MediaCodecList(MediaCodecList.REGULAR_CODECS);
        for (MediaCodecInfo info : list.getCodecInfos()) {
            if (!info.isEncoder()) continue;
            boolean supportsAvc = false;
            for (String type : info.getSupportedTypes()) {
                if (MEDIA_MIME_AVC.equalsIgnoreCase(type)) {
                    supportsAvc = true;
                    break;
                }
            }
            if (!supportsAvc) continue;
            MediaCodecInfo.CodecCapabilities caps;
            try {
                caps = info.getCapabilitiesForType(MEDIA_MIME_AVC);
            } catch (Exception e) {
                continue;
            }
            for (int want : preferred) {
                for (int actual : caps.colorFormats) {
                    if (actual == want) {
                        return new AvcEncoderConfig(info.getName(), actual);
                    }
                }
            }
        }
        return new AvcEncoderConfig(null,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar);
    }

    private static final class EightBitFramePacket {
        final byte[] yuv;
        final Bitmap previewBitmap;

        EightBitFramePacket(byte[] yuv, Bitmap previewBitmap) {
            this.yuv = yuv;
            this.previewBitmap = previewBitmap;
        }
    }

    private static final class AvcEncoder implements AutoCloseable {
        private final MediaCodec encoder;
        private final MediaMuxer muxer;
        private final MediaCodec.BufferInfo bufferInfo = new MediaCodec.BufferInfo();
        private int trackIndex = -1;
        private boolean muxerStarted;
        private boolean closed;

        AvcEncoder(File output, int width, int height, int fps, AvcEncoderConfig config)
                throws Exception {
            MediaFormat format = MediaFormat.createVideoFormat(MEDIA_MIME_AVC, width, height);
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, config.colorFormat);
            format.setInteger(MediaFormat.KEY_BIT_RATE,
                    Math.max(800_000, width * height * fps * 2));
            format.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
            format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
            encoder = config.codecName == null
                    ? MediaCodec.createEncoderByType(MEDIA_MIME_AVC)
                    : MediaCodec.createByCodecName(config.codecName);
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            encoder.start();
            muxer = new MediaMuxer(output.getAbsolutePath(),
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        }

        void encodeFrame(byte[] yuv, long presentationUs) throws Exception {
            queueInput(yuv, presentationUs, 0);
            drain(false);
        }

        void finish(long presentationUs) throws Exception {
            queueInput(new byte[0], presentationUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
            drain(true);
        }

        private void queueInput(byte[] data, long presentationUs, int flags) throws Exception {
            while (true) {
                int index = encoder.dequeueInputBuffer(10_000);
                if (index >= 0) {
                    ByteBuffer buffer = encoder.getInputBuffer(index);
                    if (buffer == null) throw new IllegalStateException("Encoder input buffer unavailable.");
                    buffer.clear();
                    if (data.length > buffer.capacity()) {
                        throw new IllegalStateException("Encoder input buffer too small.");
                    }
                    buffer.put(data);
                    encoder.queueInputBuffer(index, 0, data.length, presentationUs, flags);
                    return;
                }
                drain(false);
            }
        }

        private void drain(boolean endOfStream) throws Exception {
            while (true) {
                int status = encoder.dequeueOutputBuffer(bufferInfo, endOfStream ? 10_000 : 0);
                if (status == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (!endOfStream) return;
                    continue;
                }
                if (status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    if (muxerStarted) throw new IllegalStateException("Encoder format changed twice.");
                    trackIndex = muxer.addTrack(encoder.getOutputFormat());
                    muxer.start();
                    muxerStarted = true;
                    continue;
                }
                if (status < 0) {
                    continue;
                }
                ByteBuffer encoded = encoder.getOutputBuffer(status);
                if (encoded == null) {
                    encoder.releaseOutputBuffer(status, false);
                    continue;
                }
                if ((bufferInfo.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                    bufferInfo.size = 0;
                }
                if (bufferInfo.size > 0) {
                    if (!muxerStarted) throw new IllegalStateException("Muxer has not started.");
                    encoded.position(bufferInfo.offset);
                    encoded.limit(bufferInfo.offset + bufferInfo.size);
                    muxer.writeSampleData(trackIndex, encoded, bufferInfo);
                }
                boolean eos = (bufferInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                encoder.releaseOutputBuffer(status, false);
                if (eos) return;
                if (!endOfStream) return;
            }
        }

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            try {
                encoder.stop();
            } catch (Exception ignored) {
            }
            try {
                encoder.release();
            } catch (Exception ignored) {
            }
            try {
                if (muxerStarted) muxer.stop();
            } catch (Exception ignored) {
            }
            try {
                muxer.release();
            } catch (Exception ignored) {
            }
        }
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
        boolean landscape = isLandscapeMode();
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(12), landscape ? dp(9) : dp(10), dp(12), landscape ? dp(9) : dp(10));
        panel.setBackgroundColor(0xCC07100D);

        ApuWaveformView waveform = new ApuWaveformView(this);
        apuWaveformView = waveform;
        waveform.setMutedChannels(apuMutedChannels);
        panel.addView(waveform, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        ApuPixelStatusView now = new ApuPixelStatusView(this);
        apuPlayerNowLabel = now;
        setApuNowText("IDLE");
        LinearLayout.LayoutParams nowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, landscape ? dp(34) : dp(38));
        nowParams.topMargin = landscape ? dp(6) : dp(8);
        panel.addView(now, nowParams);

        TextView hint = new TextView(this);
        hint.setText("");
        hint.setTextColor(0xFF8EA7A0);
        hint.setTextSize(11);
        hint.setSingleLine(true);
        hint.setEllipsize(TextUtils.TruncateAt.END);
        hint.setTypeface(Typeface.MONOSPACE);
        hint.setIncludeFontPadding(false);
        apuPlayerStatusLabel = hint;
        LinearLayout.LayoutParams hintParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hintParams.topMargin = dp(2);
        panel.addView(hint, hintParams);

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        TextView prev = makeToolChromeButton("|<");
        TextView play = makeToolChromeButton("PLAY");
        TextView stop = makeToolChromeButton("STOP");
        TextView next = makeToolChromeButton(">|");
        TextView export = makeToolChromeButton("WAV");
        apuPlayerPlayButton = play;
        prev.setOnClickListener(v -> playApuPlaylistOffset(-1));
        play.setOnClickListener(v -> playApuCurrentOrFirst());
        stop.setOnClickListener(v -> stopCurrentApuPlayback());
        next.setOnClickListener(v -> playApuPlaylistOffset(1));
        export.setOnClickListener(v -> exportCurrentApuTrackWav());
        TextView[] buttons = {prev, play, stop, next, export};
        for (TextView button : buttons) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(30), 1f);
            params.leftMargin = dp(3);
            params.rightMargin = dp(3);
            controls.addView(button, params);
        }
        LinearLayout.LayoutParams controlParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(34));
        controlParams.topMargin = landscape ? dp(6) : dp(8);
        panel.addView(controls, controlParams);

        ApuProgressView progress = new ApuProgressView(this);
        apuProgressView = progress;
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(8));
        progressParams.topMargin = landscape ? dp(6) : dp(7);
        panel.addView(progress, progressParams);

        TextView time = new TextView(this);
        time.setText("00:00 / --:--");
        time.setTextColor(0xFF8EA7A0);
        time.setTextSize(10);
        time.setGravity(Gravity.CENTER);
        time.setTypeface(Typeface.MONOSPACE);
        time.setIncludeFontPadding(false);
        apuPlayerTimeLabel = time;
        LinearLayout.LayoutParams timeParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        timeParams.topMargin = dp(4);
        panel.addView(time, timeParams);
        return panel;
    }

    private void setApuNowText(String text) {
        if (apuPlayerNowLabel == null) return;
        String value = text == null || text.isEmpty() ? "IDLE" : text;
        if (value.startsWith("PLAY ")) {
            value = "PLAYING " + value.substring(5);
        }
        apuPlayerNowLabel.setStatusText(value);
    }

    private void applyToolsSafeAreaInsets(LinearLayout root) {
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            boolean landscape = isLandscapeMode();
            int safeTop = landscape ? dp(18) : dp(34);
            int safeBottom = dp(16);
            if (android.os.Build.VERSION.SDK_INT >= 28 && insets.getDisplayCutout() != null) {
                safeTop = Math.max(safeTop,
                        Math.min(insets.getDisplayCutout().getSafeInsetTop() + dp(12),
                                landscape ? dp(42) : dp(64)));
                safeBottom = Math.max(safeBottom,
                        insets.getDisplayCutout().getSafeInsetBottom() + dp(12));
            }
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets nav = insets.getInsets(WindowInsets.Type.navigationBars());
                safeBottom = Math.max(safeBottom, nav.bottom + dp(12));
            }
            root.setPadding(landscape ? dp(22) : dp(18), safeTop,
                    landscape ? dp(22) : dp(18), safeBottom);
            return insets;
        });
        root.requestApplyInsets();
    }

    private void startApuLibraryScan(LinearLayout list, TextView status) {
        stopCurrentApuPlayback();
        ensureDir(new File(userImageRoot(), APU_NSF_USER_FOLDER));
        apuLibraryListView = list;
        apuLibraryStatusView = status;
        list.removeAllViews();
        addDiskEmptyRow(list, "正在扫描 APU 音乐库 0%...");
        status.setText("正在扫描 APU 音乐库 · 0%");
        new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_FOREGROUND);
            final long[] lastProgressAt = {0};
            ApuScanResult result = scanApuLibrary((phase, processed, total) -> {
                long now = SystemClock.uptimeMillis();
                if (processed < total && now - lastProgressAt[0] < 80) return;
                lastProgressAt[0] = now;
                String text = apuScanProgressText(phase, processed, total);
                handler.post(() -> {
                    if (!toolsUiActive || !apuPlayerUiActive) return;
                    status.setText(text);
                    if (list.getChildCount() == 1 && list.getChildAt(0) instanceof TextView) {
                        ((TextView) list.getChildAt(0)).setText(text);
                    }
                });
            });
            handler.post(() -> {
                if (!toolsUiActive || !apuPlayerUiActive) return;
                renderApuLibrary(list, status, result);
            });
        }, "APUScanner").start();
    }

    private void openApuNsfFolderSelector() {
        if (!hasPublicStorageAccess()) {
            promptForPublicStorageAccessIfNeeded();
            showDialogMessage("APU Player",
                    "请选择授权存储权限后再选择 APU 扫描文件夹。");
            return;
        }
        File rootDir = apuNsfSelectorRootDir();
        ensureDir(rootDir);
        if (!rootDir.exists() || !rootDir.isDirectory()) {
            showDialogMessage("APU Player",
                    "无法读取目录：" + rootDir.getAbsolutePath());
            return;
        }

        HashSet<String> selected = new HashSet<>();
        for (File dir : apuSelectedNsfScanDirs()) {
            selected.add(normalizeApuFolderPath(dir));
        }
        final File[] currentDir = {rootDir};
        final TextView[] pathView = new TextView[1];
        final TextView[] countView = new TextView[1];
        final LinearLayout[] listView = new LinearLayout[1];
        final Runnable[] render = new Runnable[1];

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, dp(4), 0, dp(4));

        TextView path = new TextView(this);
        path.setTextColor(0xFFE8FFF1);
        path.setTextSize(12);
        path.setTypeface(Typeface.MONOSPACE);
        path.setSingleLine(true);
        path.setEllipsize(TextUtils.TruncateAt.START);
        path.setIncludeFontPadding(false);
        path.setPadding(dp(18), dp(8), dp(18), dp(2));
        pathView[0] = path;
        content.addView(path);

        TextView count = new TextView(this);
        count.setTextColor(0xFF8EA7A0);
        count.setTextSize(12);
        count.setTypeface(Typeface.MONOSPACE);
        count.setSingleLine(true);
        count.setEllipsize(TextUtils.TruncateAt.END);
        count.setIncludeFontPadding(false);
        count.setPadding(dp(18), dp(2), dp(18), dp(8));
        countView[0] = count;
        content.addView(count);

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        listView[0] = list;
        content.addView(list);

        render[0] = () -> renderApuNsfFolderSelectorList(
                rootDir, currentDir, selected, pathView[0], countView[0], listView[0], render);
        render[0].run();

        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("选择 APU 音乐文件夹")
                .setView(scroll)
                .setPositiveButton("确认", null)
                .setNegativeButton("取消", null)
                .setNeutralButton("清空", null)
                .create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                ArrayList<File> dirs = new ArrayList<>();
                for (String pathKey : selected) {
                    File dir = new File(pathKey);
                    if (dir.exists() && dir.isDirectory()) dirs.add(dir);
                }
                Collections.sort(dirs, (a, b) -> a.getAbsolutePath().compareToIgnoreCase(b.getAbsolutePath()));
                saveApuSelectedNsfScanDirs(dirs);
                appendDebugLog("apu nsf folders selected: count=" + dirs.size()
                        + " paths=" + apuSelectedNsfPathsForLog(dirs));
                Toast.makeText(this, dirs.isEmpty()
                        ? "已清空 APU 扫描目录"
                        : "APU 扫描目录已更新：" + dirs.size() + " 个",
                        Toast.LENGTH_SHORT).show();
                dialog.dismiss();
                if (apuPlayerUiActive && apuLibraryListView != null && apuLibraryStatusView != null) {
                    startApuLibraryScan(apuLibraryListView, apuLibraryStatusView);
                }
            });
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                selected.clear();
                render[0].run();
            });
        });
        dialog.show();
    }

    private void renderApuNsfFolderSelectorList(File rootDir, File[] currentDir,
                                                HashSet<String> selected,
                                                TextView pathView, TextView countView,
                                                LinearLayout list,
                                                Runnable[] render) {
        File current = currentDir[0];
        if (current == null || !current.exists() || !current.isDirectory()) {
            current = rootDir;
            currentDir[0] = current;
        }
        pathView.setText(formatApuSelectorPath(rootDir, current));
        countView.setText("已选 " + selected.size() + " 个目录 · 确认后替换当前 APU 扫描范围");
        list.removeAllViews();

        if (!sameApuFolder(rootDir, current)) {
            addApuFolderNavRow(list, "^ 上级目录", "返回 "
                            + formatApuSelectorPath(rootDir, current.getParentFile()),
                    () -> {
                        File parent = currentDir[0].getParentFile();
                        if (parent != null && isApuFolderInsideRoot(rootDir, parent)) {
                            currentDir[0] = parent;
                            render[0].run();
                        }
                    });
        }

        addApuFolderCheckRow(list, current, "扫描当前文件夹",
                formatApuSelectorPath(rootDir, current), selected, currentDir, render);

        File[] children = current.listFiles(file -> file != null
                && file.isDirectory()
                && file.canRead());
        if (children == null || children.length == 0) {
            addDiskEmptyRow(list, "当前目录没有可进入的子文件夹");
            return;
        }
        ArrayList<File> dirs = new ArrayList<>();
        Collections.addAll(dirs, children);
        Collections.sort(dirs, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        for (File dir : dirs) {
            addApuFolderCheckRow(list, dir, dir.getName(),
                    apuFolderMediaSummary(dir),
                    selected, currentDir, render);
        }
    }

    private void addApuFolderNavRow(LinearLayout parent, String title, String detail,
                                    Runnable action) {
        addDiskActionRow(parent, title, detail, 0xFFE8FFF1, action);
    }

    private void addApuFolderCheckRow(LinearLayout parent, File dir, String title,
                                      String detail, HashSet<String> selected,
                                      File[] currentDir, Runnable[] render) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(8), dp(10), dp(8));

        String pathKey = normalizeApuFolderPath(dir);
        CheckBox check = new CheckBox(this);
        check.setChecked(selected.contains(pathKey));
        check.setOnClickListener(v -> {
            if (((CheckBox) v).isChecked()) {
                selected.add(pathKey);
            } else {
                selected.remove(pathKey);
            }
            render[0].run();
        });
        row.addView(check, new LinearLayout.LayoutParams(dp(42), dp(42)));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setClickable(true);
        texts.setFocusable(true);
        texts.setPadding(dp(4), dp(2), dp(4), dp(2));
        texts.setOnClickListener(v -> {
            if (dir.exists() && dir.isDirectory()) {
                currentDir[0] = dir;
                render[0].run();
            }
        });

        TextView titleView = makeDiskRowTitle(title, 0xFFE8FFF1, false);
        TextView detailView = makeDiskRowDetail(detail);
        texts.addView(titleView);
        texts.addView(detailView);
        row.addView(texts, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView enter = new TextView(this);
        enter.setText(">");
        enter.setTextColor(0xFF4AE283);
        enter.setTextSize(18);
        enter.setGravity(Gravity.CENTER);
        enter.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        enter.setIncludeFontPadding(false);
        enter.setOnClickListener(v -> texts.performClick());
        row.addView(enter, new LinearLayout.LayoutParams(dp(32), dp(42)));

        parent.addView(row);
        addDivider(parent);
    }

    private void handleApuNsfFolderSelected(Intent data) {
        Uri uri = data.getData();
        if (uri == null) return;
        int flags = data.getFlags()
                & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        try {
            getContentResolver().takePersistableUriPermission(uri, flags);
        } catch (Exception e) {
            appendDebugLog("apu persist tree permission failed: " + e.getMessage());
        }
        File dir = fileFromExternalStorageTreeUri(uri);
        if (dir == null || !dir.exists() || !dir.isDirectory()) {
            showDialogMessage("APU Player",
                    "请选择手机本机存储里的文件夹。\n\n当前目录无法转换为可直接播放的本机路径："
                            + uri);
            return;
        }
        ArrayList<File> dirs = new ArrayList<>();
        dirs.add(dir);
        saveApuSelectedNsfScanDirs(dirs);
        appendDebugLog("apu nsf folder selected: uri=" + uri + " path=" + dir.getAbsolutePath());
        Toast.makeText(this, "APU 扫描目录已更新", Toast.LENGTH_SHORT).show();
        if (apuPlayerUiActive && apuLibraryListView != null && apuLibraryStatusView != null) {
            startApuLibraryScan(apuLibraryListView, apuLibraryStatusView);
        }
    }

    private SharedPreferences apuPrefs() {
        return getSharedPreferences(APU_PREFS, MODE_PRIVATE);
    }

    private Uri apuSelectedNsfTreeUri() {
        String text = apuPrefs().getString(APU_SELECTED_NSF_TREE_URI, "");
        if (text == null || text.isEmpty()) return null;
        try {
            return Uri.parse(text);
        } catch (Exception e) {
            return null;
        }
    }

    private File apuSelectedNsfScanDir() {
        ArrayList<File> dirs = apuSelectedNsfScanDirs();
        return dirs.isEmpty() ? null : dirs.get(0);
    }

    private ArrayList<File> apuSelectedNsfScanDirs() {
        ArrayList<File> dirs = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        String pathsJson = apuPrefs().getString(APU_SELECTED_NSF_TREE_PATHS, "");
        if (pathsJson != null && !pathsJson.isEmpty()) {
            try {
                JSONArray array = new JSONArray(pathsJson);
                for (int i = 0; i < array.length(); i++) {
                    addApuSelectedNsfDirIfValid(dirs, seen, array.optString(i));
                }
            } catch (Exception e) {
                appendDebugLog("apu selected folder json parse failed: " + e.getMessage());
            }
        }
        if (dirs.isEmpty()) {
            addApuSelectedNsfDirIfValid(dirs, seen,
                    apuPrefs().getString(APU_SELECTED_NSF_TREE_PATH, ""));
        }
        return dirs;
    }

    private void addApuSelectedNsfDirIfValid(ArrayList<File> dirs, HashSet<String> seen,
                                             String path) {
        if (path == null || path.trim().isEmpty()) return;
        File dir = new File(path.trim());
        if (!dir.exists() || !dir.isDirectory()) return;
        String key = normalizeApuFolderPath(dir);
        if (seen.contains(key)) return;
        seen.add(key);
        dirs.add(dir);
    }

    private void saveApuSelectedNsfScanDirs(ArrayList<File> dirs) {
        JSONArray array = new JSONArray();
        HashSet<String> seen = new HashSet<>();
        for (File dir : dirs) {
            if (dir == null || !dir.exists() || !dir.isDirectory()) continue;
            String key = normalizeApuFolderPath(dir);
            if (seen.contains(key)) continue;
            seen.add(key);
            array.put(key);
        }
        apuPrefs().edit()
                .putString(APU_SELECTED_NSF_TREE_PATHS, array.toString())
                .remove(APU_SELECTED_NSF_TREE_URI)
                .remove(APU_SELECTED_NSF_TREE_PATH)
                .apply();
    }

    private String apuSelectedNsfPathsForLog(ArrayList<File> dirs) {
        ArrayList<String> paths = new ArrayList<>();
        for (File dir : dirs) {
            paths.add(dir.getAbsolutePath());
        }
        return String.join(",", paths);
    }

    private File apuNsfSelectorRootDir() {
        return publicUserImageRoot();
    }

    private String normalizeApuFolderPath(File dir) {
        if (dir == null) return "";
        try {
            return dir.getCanonicalPath();
        } catch (Exception e) {
            return dir.getAbsolutePath();
        }
    }

    private boolean sameApuFolder(File a, File b) {
        return normalizeApuFolderPath(a).equals(normalizeApuFolderPath(b));
    }

    private boolean isApuFolderInsideRoot(File root, File dir) {
        String rootPath = normalizeApuFolderPath(root);
        String dirPath = normalizeApuFolderPath(dir);
        return dirPath.equals(rootPath) || dirPath.startsWith(rootPath + File.separator);
    }

    private String formatApuSelectorPath(File root, File dir) {
        if (dir == null) return "";
        String rootPath = normalizeApuFolderPath(root);
        String dirPath = normalizeApuFolderPath(dir);
        if (dirPath.equals(rootPath)) return "/" + APP_PUBLIC_ROOT;
        if (dirPath.startsWith(rootPath + File.separator)) {
            return "/" + APP_PUBLIC_ROOT + "/" + dirPath.substring(rootPath.length() + 1);
        }
        return dirPath;
    }

    private String apuFolderMediaSummary(File dir) {
        File[] files = dir.listFiles();
        if (files == null) return "不可读取";
        int nsf = 0;
        int nes = 0;
        int img = 0;
        int folders = 0;
        for (File file : files) {
            if (file == null) continue;
            if (file.isDirectory()) {
                folders++;
                continue;
            }
            String lower = file.getName().toLowerCase(Locale.US);
            if (lower.endsWith(".nsf")) nsf++;
            if (lower.endsWith(".nes")) nes++;
            if (lower.endsWith(".img") || lower.endsWith(".ima") || lower.endsWith(".imz")) img++;
        }
        return folders + " folders · " + img + " IMG · " + nsf + " NSF · " + nes + " NES";
    }

    private Uri apuDefaultNsfInitialUri() {
        String docId = "primary:" + APP_PUBLIC_ROOT + "/" + APU_NSF_USER_FOLDER;
        return DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE_AUTHORITY, docId);
    }

    private File fileFromExternalStorageTreeUri(Uri uri) {
        if (uri == null || !EXTERNAL_STORAGE_AUTHORITY.equals(uri.getAuthority())) return null;
        try {
            String treeId = DocumentsContract.getTreeDocumentId(uri);
            if (treeId == null) return null;
            int colon = treeId.indexOf(':');
            String volume = colon >= 0 ? treeId.substring(0, colon) : treeId;
            String relative = colon >= 0 ? treeId.substring(colon + 1) : "";
            if (!"primary".equalsIgnoreCase(volume)) return null;
            File root = Environment.getExternalStorageDirectory();
            return relative.isEmpty() ? root : new File(root, relative);
        } catch (Exception e) {
            appendDebugLog("apu tree uri path parse failed: " + e.getMessage());
            return null;
        }
    }

    private String apuScanProgressText(String phase, int processed, int total) {
        int safeTotal = Math.max(1, total);
        int percent = Math.max(0, Math.min(100,
                Math.round(processed * 100f / safeTotal)));
        String label = phase == null || phase.isEmpty() ? "SCAN APU LIBRARY" : phase;
        return label + " · " + percent + "%";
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
        updateApuMuteStatusHint();
        if (result.entries.isEmpty()) {
            addDiskEmptyRow(list, apuSelectedNsfScanDirs().isEmpty()
                    ? "点 SELECT 勾选 APU 扫描文件夹。"
                    : "没有找到可独立播放的 BBK IMG 或 NSF/NES 音乐。");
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
                + " · " + indexedTracks + " 曲目 · " + playableTracks + " 可播放";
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
            StringBuilder message = new StringBuilder();
            message.append(entry.title).append("\n\n").append(entry.detail);
            for (ApuTrack track : entry.tracks) {
                if (track.detail == null || track.detail.isEmpty()) continue;
                message.append("\n\n").append(track.title).append("：").append(track.detail);
            }
            showDialogMessage("APU Player",
                    message + "\n\n当前未生成可独立播放曲目。");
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
        addDiskSectionHeader(content, entry.title, playableCount + " 曲目", 0xFF4AE283);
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
            appendBasicLog("APU NSF 加载失败: " + sanitizeLogText(nativeNsfLastError(), 120));
            showDialogMessage("NSF Engine", nativeNsfLastError());
            return;
        }
        if (!nativeNsfSelectTrack(item.track.index)) {
            appendBasicLog("APU NSF 选曲失败: track=" + item.track.index
                    + " error=" + sanitizeLogText(nativeNsfLastError(), 120));
            showDialogMessage("NSF Engine", nativeNsfLastError());
            nativeNsfRelease();
            return;
        }
        if (!nativeNsfStart()) {
            appendBasicLog("APU NSF 启动失败: " + sanitizeLogText(nativeNsfLastError(), 120));
            showDialogMessage("NSF Engine",
                    item.entry.title + " / " + item.track.title + "\n\n"
                            + nativeNsfLastError() + "\n\n"
                            + "独立 NSF engine 接口已经建立，当前不会借用或启动主模拟器核心。");
            setApuNowText("NSF STOPPED");
            nativeNsfRelease();
            return;
        }
        syncApuMutedChannels();
        updateApuMuteStatusHint();
        nsfAudioOutput = new NsfAudioOutput();
        nsfAudioOutput.start();
        appendBasicLog("APU NSF 播放启动: " + sanitizeLogText(item.entry.title, 80)
                + " track=" + item.track.index);
        startApuPlaybackClock();
        if (apuWaveformView != null) {
            apuWaveformView.setActive(true, APU_KIND_NSF);
        }
        setApuNowText("PLAY " + item.entry.title + " / " + item.track.title);
        if (apuPlayerPlayButton != null) {
            apuPlayerPlayButton.setText("PLAY");
        }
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
        setApuNowText("IDLE");
        currentApuItem = null;
        if (apuPlayerPlayButton != null) {
            apuPlayerPlayButton.setText("PLAY");
        }
    }

    private void exportCurrentApuTrackWav() {
        if (apuExportActive) {
            showDialogMessage("APU Player", "正在导出 WAV，请稍候。");
            return;
        }
        ApuPlaylistItem item = currentApuItem;
        if (item == null) {
            if (apuPlaylistIndex >= 0 && apuPlaylistIndex < apuPlaylist.size()) {
                item = apuPlaylist.get(apuPlaylistIndex);
            } else if (!apuPlaylist.isEmpty()) {
                item = apuPlaylist.get(0);
                apuPlaylistIndex = 0;
            }
        }
        if (item == null) {
            showDialogMessage("APU Player", "当前没有可导出的曲目。");
            return;
        }
        if (!APU_KIND_NSF.equals(item.entry.kind) && !APU_KIND_BBK_IMG.equals(item.entry.kind)) {
            showDialogMessage("APU Player", "暂不支持导出该类型：" + item.entry.kind);
            return;
        }
        final ApuPlaylistItem exportItem = item;
        try {
            File dir = mediaOutputDir(APU_EXPORT_DIR);
            File outFile = uniqueApuExportFile(dir, exportItem);
            stopCurrentApuPlayback();
            apuExportActive = true;
            setApuNowText("EXPORT " + exportItem.entry.title + " / " + exportItem.track.title);
            if (apuPlayerStatusLabel != null) {
                apuPlayerStatusLabel.setText("WAV 导出中 · " + outFile.getName());
            }
            apuExportThread = new Thread(() -> exportApuTrackWavWorker(exportItem, outFile),
                    "BBKApuWavExport");
            apuExportThread.start();
        } catch (Exception e) {
            apuExportActive = false;
            showDialogMessage("APU WAV 导出失败", e.getMessage());
        }
    }

    private void exportApuTrackWavWorker(ApuPlaylistItem item, File outFile) {
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_FOREGROUND);
            long samples;
            int sampleRate;
            synchronized (apuNativeProbeLock) {
                if (APU_KIND_NSF.equals(item.entry.kind)) {
                    if (!nativeNsfLoad(item.entry.file.getAbsolutePath())) {
                        throw new IllegalStateException(nativeNsfLastError());
                    }
                    if (!nativeNsfSelectTrack(item.track.index)) {
                        throw new IllegalStateException(nativeNsfLastError());
                    }
                    if (!nativeNsfStart()) {
                        throw new IllegalStateException(nativeNsfLastError());
                    }
                    sampleRate = Math.max(8000, nativeNsfSampleRate());
                    samples = writeApuWavFromReader(outFile, sampleRate, true);
                    nativeNsfStop();
                    nativeNsfRelease();
                } else {
                    if (!nativeBbkImgMusicLoad(item.entry.file.getAbsolutePath())) {
                        throw new IllegalStateException(nativeBbkImgMusicLastError());
                    }
                    if (!nativeBbkImgMusicStart(item.track.index)) {
                        throw new IllegalStateException(nativeBbkImgMusicLastError());
                    }
                    sampleRate = Math.max(8000, nativeBbkImgMusicSampleRate());
                    samples = writeApuWavFromReader(outFile, sampleRate, false);
                    nativeBbkImgMusicStop();
                    nativeBbkImgMusicRelease();
                }
            }
            long finalSamples = samples;
            int finalSampleRate = sampleRate;
            handler.post(() -> {
                apuExportActive = false;
                apuExportThread = null;
                setApuNowText("EXPORT DONE");
                if (apuPlayerStatusLabel != null) {
                    apuPlayerStatusLabel.setText("WAV 已保存 · "
                            + formatApuElapsedTime(finalSamples * 1000L / Math.max(1, finalSampleRate))
                            + " · " + formatByteSize(outFile.length()));
                }
                showDialogMessage("APU WAV 导出完成",
                        outFile.getAbsolutePath() + "\n\n"
                                + "采样率：" + finalSampleRate + " Hz\n"
                                + "格式：Mono PCM 16-bit WAV\n"
                                + "大小：" + formatByteSize(outFile.length()));
            });
        } catch (Exception e) {
            String message = e.getMessage() == null ? e.toString() : e.getMessage();
            if (outFile.exists() && outFile.length() == 0) {
                //noinspection ResultOfMethodCallIgnored
                outFile.delete();
            }
            try {
                nativeNsfStop();
                nativeNsfRelease();
                nativeBbkImgMusicStop();
                nativeBbkImgMusicRelease();
            } catch (Exception ignored) {
            }
            handler.post(() -> {
                apuExportActive = false;
                apuExportThread = null;
                setApuNowText("EXPORT FAILED");
                if (apuPlayerStatusLabel != null) {
                    apuPlayerStatusLabel.setText("WAV 导出失败");
                }
                showDialogMessage("APU WAV 导出失败", message);
            });
        }
    }

    private long writeApuWavFromReader(File outFile, int sampleRate, boolean nsf) throws Exception {
        short[] buffer = new short[1024];
        long totalSamples = 0;
        long maxSamples = (long) sampleRate * APU_EXPORT_MAX_SECONDS;
        long minSamples = (long) sampleRate * APU_EXPORT_MIN_SECONDS;
        long trailingLimit = (long) sampleRate * APU_EXPORT_TRAILING_SILENCE_SECONDS;
        long trailingSilentSamples = 0;
        try (RandomAccessFile wav = new RandomAccessFile(outFile, "rw")) {
            wav.setLength(0);
            writeWavHeader(wav, sampleRate, 0);
            while (totalSamples < maxSamples && !Thread.currentThread().isInterrupted()) {
                int read = nsf
                        ? nativeNsfReadAudio(buffer, buffer.length)
                        : nativeBbkImgMusicReadAudio(buffer, buffer.length);
                if (read <= 0) {
                    Thread.sleep(2);
                    continue;
                }
                wav.write(shortsToLittleEndianBytes(buffer, read));
                totalSamples += read;
                if (hasAudibleSamples(buffer, read)) {
                    trailingSilentSamples = 0;
                } else {
                    trailingSilentSamples += read;
                    if (totalSamples >= minSamples && trailingSilentSamples >= trailingLimit) {
                        break;
                    }
                }
            }
            writeWavHeader(wav, sampleRate, totalSamples);
        }
        return totalSamples;
    }

    private byte[] shortsToLittleEndianBytes(short[] samples, int count) {
        byte[] bytes = new byte[count * 2];
        for (int i = 0; i < count; i++) {
            int value = samples[i];
            bytes[i * 2] = (byte) (value & 0xFF);
            bytes[i * 2 + 1] = (byte) ((value >> 8) & 0xFF);
        }
        return bytes;
    }

    private boolean hasAudibleSamples(short[] samples, int count) {
        for (int i = 0; i < count; i++) {
            if (Math.abs((int) samples[i]) > 16) return true;
        }
        return false;
    }

    private void writeWavHeader(RandomAccessFile wav, int sampleRate, long samples) throws Exception {
        long dataBytes = samples * 2L;
        wav.seek(0);
        wav.writeBytes("RIFF");
        writeLittle32(wav, Math.min(0xFFFFFFFFL, 36L + dataBytes));
        wav.writeBytes("WAVE");
        wav.writeBytes("fmt ");
        writeLittle32(wav, 16);
        writeLittle16(wav, 1);
        writeLittle16(wav, 1);
        writeLittle32(wav, sampleRate);
        writeLittle32(wav, sampleRate * 2L);
        writeLittle16(wav, 2);
        writeLittle16(wav, 16);
        wav.writeBytes("data");
        writeLittle32(wav, Math.min(0xFFFFFFFFL, dataBytes));
        wav.seek(44 + dataBytes);
    }

    private void writeLittle16(RandomAccessFile out, int value) throws Exception {
        out.write(value & 0xFF);
        out.write((value >> 8) & 0xFF);
    }

    private void writeLittle32(RandomAccessFile out, long value) throws Exception {
        out.write((int) (value & 0xFF));
        out.write((int) ((value >> 8) & 0xFF));
        out.write((int) ((value >> 16) & 0xFF));
        out.write((int) ((value >> 24) & 0xFF));
    }

    private File uniqueApuExportFile(File dir, ApuPlaylistItem item) {
        String base = sanitizeFileName(item.entry.title + "-" + item.track.title);
        if (base.isEmpty()) base = "apu-track";
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
        File file = new File(dir, stamp + "-" + base + ".wav");
        int index = 2;
        while (file.exists()) {
            file = new File(dir, stamp + "-" + base + "-" + index + ".wav");
            index++;
        }
        return file;
    }

    private String sanitizeFileName(String text) {
        if (text == null) return "";
        String cleaned = text.replace('\\', '_').replace('/', '_')
                .replace(':', '_').replace('*', '_').replace('?', '_')
                .replace('"', '_').replace('<', '_').replace('>', '_')
                .replace('|', '_').trim();
        while (cleaned.contains("  ")) {
            cleaned = cleaned.replace("  ", " ");
        }
        return cleaned.length() > 80 ? cleaned.substring(0, 80).trim() : cleaned;
    }

    private void stopApuExportThread() {
        Thread thread = apuExportThread;
        if (thread == null) {
            apuExportActive = false;
            return;
        }
        thread.interrupt();
        try {
            thread.join(800);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        apuExportThread = null;
        apuExportActive = false;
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
        if (apuExportActive) {
            showDialogMessage("APU Player", "正在导出 WAV，请等待完成后再播放。");
            return;
        }
        currentApuItem = item;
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
            appendBasicLog("APU BBK IMG 加载失败: "
                    + sanitizeLogText(nativeBbkImgMusicLastError(), 120));
            showDialogMessage("BBK IMG Engine", nativeBbkImgMusicLastError());
            return;
        }
        if (!nativeBbkImgMusicStart(item.track.index)) {
            appendBasicLog("APU BBK IMG 启动失败: track=" + item.track.index
                    + " error=" + sanitizeLogText(nativeBbkImgMusicLastError(), 120));
            showDialogMessage("BBK IMG Engine",
                    item.entry.title + " / " + item.track.title + "\n\n"
                            + nativeBbkImgMusicLastError() + "\n\n"
                            + "当前播放链路只运行 Tools 专用的 BBK IMG 音乐引擎，不会启动主模拟器核心。");
            setApuNowText("BBK STOPPED");
            nativeBbkImgMusicRelease();
            return;
        }
        syncApuMutedChannels();
        updateApuMuteStatusHint();
        bbkImgMusicAudioOutput = new BbkImgMusicAudioOutput();
        bbkImgMusicAudioOutput.start();
        appendBasicLog("APU BBK IMG 播放启动: " + sanitizeLogText(item.entry.title, 80)
                + " track=" + item.track.index);
        startApuPlaybackClock();
        if (apuWaveformView != null) {
            apuWaveformView.setActive(true, APU_KIND_BBK_IMG);
        }
        setApuNowText("PLAY " + item.entry.title + " / " + item.track.title);
        if (apuPlayerPlayButton != null) {
            apuPlayerPlayButton.setText("PLAY");
        }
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
            apuPlayerStatusLabel.setText("");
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

    private ApuScanResult scanApuLibrary(ApuScanProgress progress) {
        ArrayList<ApuScanRoot> bbkRoots = apuBbkScanRoots();
        ArrayList<ApuScanRoot> nsfRoots = apuNsfScanRoots();
        String rootLabel = apuRootLabel(bbkRoots, nsfRoots);
        String fingerprint = apuScanFingerprint(bbkRoots, nsfRoots);
        ApuScanResult cached = readApuScanCache(fingerprint, rootLabel);
        if (cached != null) return cached;
        HashMap<String, ApuCachedEntry> candidateCache = readApuCandidateCache();

        ArrayList<ApuFileCandidate> candidates = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        if (progress != null) progress.update("正在枚举 APU 文件", 0, 100);
        for (ApuScanRoot root : bbkRoots) {
            collectApuCandidates(root.dir, root.dir, candidates, seen, APU_KIND_BBK_IMG, 0);
        }
        for (ApuScanRoot root : nsfRoots) {
            collectApuCandidates(root.dir, root.dir, candidates, seen, APU_KIND_NSF, 0);
        }
        ArrayList<ApuCandidateResult> results = new ArrayList<>(candidates.size());
        ArrayList<ApuLibraryEntry> entries = parseApuCandidates(candidates, candidateCache,
                results, progress);
        Collections.sort(entries, (a, b) -> {
            int categoryOrder = apuCategoryOrder(a.category) - apuCategoryOrder(b.category);
            if (categoryOrder != 0) return categoryOrder;
            return a.title.compareToIgnoreCase(b.title);
        });
        writeApuScanCache(fingerprint, entries, results, candidates.size());
        if (progress != null) {
            progress.update("正在扫描 APU 音乐库", Math.max(1, candidates.size()),
                    Math.max(1, candidates.size()));
        }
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

    private ArrayList<ApuLibraryEntry> parseApuCandidates(ArrayList<ApuFileCandidate> candidates,
                                                          HashMap<String, ApuCachedEntry> cache,
                                                          ArrayList<ApuCandidateResult> results,
                                                          ApuScanProgress progress) {
        ArrayList<ApuLibraryEntry> entries = new ArrayList<>();
        if (candidates.isEmpty()) return entries;
        ArrayList<ApuFileCandidate> misses = new ArrayList<>();
        int processed = 0;
        for (int i = 0; i < candidates.size(); i++) {
            ApuFileCandidate candidate = candidates.get(i);
            ApuCandidateResult cached = cachedApuCandidateResult(candidate, cache);
            if (cached != null) {
                results.add(cached);
                addParsedApuEntry(entries, cached.entry);
                processed++;
                if (progress != null) {
                    progress.update("正在扫描 APU 音乐库", processed, candidates.size());
                }
            } else {
                misses.add(candidate);
            }
        }
        if (misses.isEmpty()) {
            return entries;
        }
        int baseWorkers = Math.max(1, Runtime.getRuntime().availableProcessors());
        int workers = Math.min(Math.min(8, baseWorkers), misses.size());
        if (workers <= 1 || misses.size() < 4) {
            for (int i = 0; i < misses.size(); i++) {
                ApuFileCandidate candidate = misses.get(i);
                ApuCandidateResult result = parseApuCandidateResult(candidate);
                results.add(result);
                addParsedApuEntry(entries, result.entry);
                processed++;
                if (progress != null) {
                    progress.update("正在扫描 APU 音乐库", processed, candidates.size());
                }
            }
            return entries;
        }
        ExecutorService executor = Executors.newFixedThreadPool(workers);
        ArrayList<Future<ApuCandidateResult>> futures = new ArrayList<>(misses.size());
        try {
            for (ApuFileCandidate candidate : misses) {
                futures.add(executor.submit(() -> {
                    Process.setThreadPriority(Process.THREAD_PRIORITY_FOREGROUND);
                    return parseApuCandidateResult(candidate);
                }));
            }
            for (int i = 0; i < futures.size(); i++) {
                Future<ApuCandidateResult> future = futures.get(i);
                try {
                    ApuCandidateResult result = future.get();
                    results.add(result);
                    addParsedApuEntry(entries, result.entry);
                } catch (Exception e) {
                    appendDebugLog("apu candidate scan failed: " + e.getMessage());
                }
                processed++;
                if (progress != null) {
                    progress.update("正在扫描 APU 音乐库", processed, candidates.size());
                }
            }
        } finally {
            executor.shutdownNow();
        }
        return entries;
    }

    private ApuCandidateResult parseApuCandidateResult(ApuFileCandidate candidate) {
        return new ApuCandidateResult(candidate, parseApuCandidate(candidate));
    }

    private ApuCandidateResult cachedApuCandidateResult(ApuFileCandidate candidate,
                                                       HashMap<String, ApuCachedEntry> cache) {
        if (cache == null || cache.isEmpty()) return null;
        ApuCachedEntry cached = cache.get(apuCandidateCacheKey(candidate));
        if (cached == null) return null;
        if (!candidate.kind.equals(cached.kind)) return null;
        if (candidate.file.length() != cached.length
                || candidate.file.lastModified() != cached.modified) {
            return null;
        }
        return new ApuCandidateResult(candidate, cached.hasEntry ? cached.entry : null);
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
        File bbkDir = apuBbkPublicScanDir();
        ArrayList<File> selectedDirs = apuSelectedNsfScanDirs();
        for (int i = 0; i < selectedDirs.size(); i++) {
            File selected = selectedDirs.get(i);
            if (sameApuFolder(selected, bbkDir) || isApuFolderInsideRoot(bbkDir, selected)) {
                addApuScanRoot(roots, seen, selected, "SELECTED BBK " + (i + 1));
            } else if (isApuFolderInsideRoot(selected, bbkDir)) {
                addApuScanRoot(roots, seen, bbkDir, "SELECTED BBK " + (i + 1));
            }
        }
        return roots;
    }

    private ArrayList<ApuScanRoot> apuNsfScanRoots() {
        ArrayList<ApuScanRoot> roots = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        ArrayList<File> selectedDirs = apuSelectedNsfScanDirs();
        for (int i = 0; i < selectedDirs.size(); i++) {
            addApuScanRoot(roots, seen, selectedDirs.get(i), "SELECTED APU " + (i + 1));
        }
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
            labels.add("BBK:未选择扫描文件夹");
        }
        for (ApuScanRoot root : nsfRoots) {
            labels.add(root.label + ":" + root.dir.getAbsolutePath());
        }
        if (nsfRoots.isEmpty()) labels.add("NSF:未选择扫描文件夹");
        return String.join(" · ", labels);
    }

    private File apuBbkPublicScanDir() {
        return new File(publicUserImageRoot(), BBK_PROFILE.userFolder);
    }

    private File apuNsfPublicScanDir() {
        File selected = apuSelectedNsfScanDir();
        return selected != null ? selected : new File(publicUserImageRoot(), APU_NSF_USER_FOLDER);
    }

    private String apuScanFingerprint(ArrayList<ApuScanRoot> bbkRoots,
                                      ArrayList<ApuScanRoot> nsfRoots) {
        File publicDir = apuBbkPublicScanDir();
        StringBuilder builder = new StringBuilder("apu-v21-nes-play-wrapper-layout\n");
        appendApuRootFingerprint(builder, "BBK", publicDir);
        builder.append("NSF_SELECTED_COUNT|").append(nsfRoots.size()).append('\n');
        for (ApuScanRoot root : nsfRoots) {
            appendApuRootFingerprint(builder, root.label, root.dir);
        }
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

    private HashMap<String, ApuCachedEntry> readApuCandidateCache() {
        HashMap<String, ApuCachedEntry> cacheMap = new HashMap<>();
        File cache = apuScanCacheFile();
        if (!cache.exists() || cache.length() <= 0) return cacheMap;
        try (FileInputStream in = new FileInputStream(cache)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(
                    (int) Math.min(cache.length(), 2 * 1024 * 1024));
            byte[] buffer = new byte[4096];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            JSONObject root = new JSONObject(out.toString(StandardCharsets.UTF_8.name()));
            JSONArray array = root.optJSONArray("candidateCache");
            if (array == null) return cacheMap;
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) continue;
                String key = item.optString("key");
                if (key.isEmpty()) continue;
                boolean hasEntry = item.optBoolean("hasEntry", false);
                ApuLibraryEntry entry = null;
                if (hasEntry) {
                    JSONObject entryJson = item.optJSONObject("entry");
                    if (entryJson == null) continue;
                    entry = apuEntryFromJson(entryJson);
                    if (entry == null) continue;
                }
                cacheMap.put(key, new ApuCachedEntry(
                        item.optString("kind"),
                        item.optLong("length", -1L),
                        item.optLong("modified", -1L),
                        hasEntry,
                        entry));
            }
        } catch (Exception e) {
            appendDebugLog("apu per-file cache read failed: " + e.getMessage());
        }
        return cacheMap;
    }

    private void writeApuScanCache(String fingerprint, ArrayList<ApuLibraryEntry> entries,
                                   ArrayList<ApuCandidateResult> results, int scannedFiles) {
        try {
            JSONObject root = new JSONObject();
            root.put("fingerprint", fingerprint);
            root.put("scannedFiles", scannedFiles);
            JSONArray array = new JSONArray();
            for (ApuLibraryEntry entry : entries) {
                array.put(apuEntryToJson(entry));
            }
            root.put("entries", array);
            JSONArray candidateArray = new JSONArray();
            for (ApuCandidateResult result : results) {
                candidateArray.put(apuCandidateResultToJson(result));
            }
            root.put("candidateCache", candidateArray);
            try (FileOutputStream out = new FileOutputStream(apuScanCacheFile())) {
                out.write(root.toString().getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception e) {
            appendDebugLog("apu cache write failed: " + e.getMessage());
        }
    }

    private JSONObject apuCandidateResultToJson(ApuCandidateResult result) throws Exception {
        JSONObject object = new JSONObject();
        ApuFileCandidate candidate = result.candidate;
        object.put("key", apuCandidateCacheKey(candidate));
        object.put("kind", candidate.kind);
        object.put("sourcePath", candidate.file.getAbsolutePath());
        object.put("relative", candidate.relative);
        object.put("length", candidate.file.length());
        object.put("modified", candidate.file.lastModified());
        object.put("hasEntry", result.entry != null);
        if (result.entry != null) {
            object.put("entry", apuEntryToJson(result.entry));
        }
        return object;
    }

    private String apuCandidateCacheKey(ApuFileCandidate candidate) {
        return candidate.kind + "|" + userImageKey(candidate.file);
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
        byte[] image = readNesCandidateBytes(file);
        if (image == null || image.length < 16 || image[0] != 'N' || image[1] != 'E'
                || image[2] != 'S' || image[3] != 0x1A) {
            return null;
        }
        byte[] header = new byte[16];
        System.arraycopy(image, 0, header, 0, header.length);
        int prgBanks = header[4] & 0xFF;
        int chrBanks = header[5] & 0xFF;
        int flags6 = header[6] & 0xFF;
        boolean dirtyHeaderFixed = isDirtyINesDiskDudeHeader(header);
        int flags7 = dirtyHeaderFixed ? 0 : (header[7] & 0xFF);
        int mapper = (flags6 >> 4) | (flags7 & 0xF0);
        boolean nes20 = (flags7 & 0x0C) == 0x08;
        boolean trainer = (flags6 & 0x04) != 0;
        String title = stripExtension(file.getName());
        String detail = "NES ROM · mapper " + mapper
                + " · PRG " + (prgBanks * 16) + "KB"
                + " · CHR " + (chrBanks * 8) + "KB"
                + (trainer ? " · trainer" : "")
                + (dirtyHeaderFixed ? " · dirty iNES fixed" : "")
                + (nes20 ? " · NES 2.0" : " · iNES")
                + " · " + relative;
        NesMusicAnalysis analysis = analyzeNesMusicCandidate(image, header, mapper);
        if (analysis != null) {
            detail += " · clean-room APU writes " + analysis.apuWriteSites
                    + " · NMI $" + hex16(analysis.nmiVector)
                    + " · RESET $" + hex16(analysis.resetVector);
        }
        ApuLibraryEntry playableRip = buildPlayableNesRipEntry(file, title, relative, analysis);
        if (playableRip != null) {
            return playableRip;
        }
        String sectionDetail = analysis == null
                ? "NES 候选 · clean-room 预分析失败"
                : "NES clean-room · mapper " + mapper
                        + " · " + nesMapperRipStageLabel(analysis.supportedMapperStage)
                        + " · APU sites " + analysis.apuWriteSites;
        ApuLibraryEntry entry = new ApuLibraryEntry(file, title, APU_CATEGORY_NSF,
                detail, sectionDetail, APU_KIND_NES, false);
        entry.tracks.add(new ApuTrack(1, "NES NSF Rip 预分析",
                nesMusicAnalysisDetail(analysis),
                false));
        return entry;
    }

    private ApuLibraryEntry buildPlayableNesRipEntry(File source, String title, String relative,
                                                     NesMusicAnalysis analysis) {
        if (analysis == null || analysis.supportedMapperStage < 2 || analysis.apuWriteSites <= 0) {
            return null;
        }
        NesRipResult rip = ripNesCandidateToNsf(source, title);
        if (rip == null || rip.file == null || !rip.file.exists()) return null;
        if (!probeGeneratedNsfTrack(rip.file, 1)) {
            appendDebugLog("nes nsf generated but probe failed: " + source.getName()
                    + " " + nativeNsfLastError());
            return null;
        }
        int songs = Math.max(1, readNsfSongCount(rip.file));
        String detail = "NES clean-room NSF Rip · verified by independent NSF engine · "
                + rip.report + " · source " + relative;
        ApuLibraryEntry entry = new ApuLibraryEntry(rip.file, title,
                APU_CATEGORY_NSF, detail, "NES Rip · " + songs + " generated tracks",
                APU_KIND_NSF, true);
        for (int i = 1; i <= songs; i++) {
            entry.tracks.add(new ApuTrack(i, String.format(Locale.US, "Track %02d", i),
                    "NES clean-room rip · Init/Play wrapper · generated NSF track " + i,
                    true));
        }
        return entry;
    }

    private NesRipResult ripNesCandidateToNsf(File source, String title) {
        File target = nesRipOutputFile(source, title);
        synchronized (apuNativeProbeLock) {
            try {
                ensureDir(target.getParentFile());
                String result = nativeNesNsfRip(source.getAbsolutePath(), target.getAbsolutePath());
                if (result == null || result.isEmpty()) result = "NO|" + nativeNesNsfLastError();
                boolean ok = result.startsWith("OK|");
                String report = result.length() > 3 ? result.substring(3) : result;
                if (!ok) {
                    appendDebugLog("nes nsf rip pending: " + source.getName() + " " + report);
                    return null;
                }
                if (!target.exists() || target.length() < 128) {
                    appendDebugLog("nes nsf rip missing output: " + source.getName());
                    return null;
                }
                return new NesRipResult(target, report);
            } catch (Exception e) {
                appendDebugLog("nes nsf rip failed: " + source.getName() + " " + e.getMessage());
                return null;
            }
        }
    }

    private File nesRipOutputFile(File source, String title) {
        File dir = new File(getFilesDir(), "apu-player/nes-rip");
        String key = sha256(source.getAbsolutePath() + "|" + source.length()
                + "|" + source.lastModified());
        String base = sanitizeNesRipFileName(title);
        if (base.isEmpty()) base = "nes-rip";
        if (base.length() > 48) base = base.substring(0, 48);
        return new File(dir, base + "-" + key.substring(0, Math.min(16, key.length())) + ".nsf");
    }

    private String sanitizeNesRipFileName(String text) {
        if (text == null) return "";
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '-' || c == '_') {
                out.append(c);
            } else if (c > 0x7F) {
                out.append(c);
            }
        }
        return out.toString().trim();
    }

    private int readNsfSongCount(File nsfFile) {
        byte[] header = new byte[128];
        try (FileInputStream in = new FileInputStream(nsfFile)) {
            int read = in.read(header);
            if (read < header.length || header[0] != 'N' || header[1] != 'E'
                    || header[2] != 'S' || header[3] != 'M' || header[4] != 0x1A) {
                return 1;
            }
            return Math.max(1, header[6] & 0xFF);
        } catch (Exception e) {
            return 1;
        }
    }

    private boolean probeGeneratedNsfTrack(File nsfFile, int track) {
        synchronized (apuNativeProbeLock) {
            try {
                nativeNsfStop();
                nativeNsfRelease();
                if (!nativeNsfLoad(nsfFile.getAbsolutePath())) return false;
                if (!nativeNsfSelectTrack(track)) return false;
                if (!nativeNsfStart()) return false;
                int sampleRate = Math.max(8000, nativeNsfSampleRate());
                int targetSamples = Math.max(4096, sampleRate / 2);
                short[] buffer = new short[Math.min(4096, targetSamples)];
                int total = 0;
                int peak = 0;
                int activeSamples = 0;
                while (total < targetSamples) {
                    int want = Math.min(buffer.length, targetSamples - total);
                    int read = nativeNsfReadAudio(buffer, want);
                    if (read <= 0) break;
                    for (int i = 0; i < read; i++) {
                        int value = Math.abs((int) buffer[i]);
                        if (value > peak) peak = value;
                        if (value > 96) activeSamples++;
                    }
                    total += read;
                }
                return total >= sampleRate / 5
                        && peak > 512
                        && activeSamples >= sampleRate / 80;
            } catch (Exception e) {
                appendDebugLog("generated nsf probe failed: " + nsfFile.getName()
                        + " " + e.getMessage());
                return false;
            } finally {
                nativeNsfStop();
                nativeNsfRelease();
            }
        }
    }

    private byte[] readNesCandidateBytes(File file) {
        long length = file.length();
        if (length < 16 || length > APU_NES_MAX_BYTES) return null;
        try (InputStream in = new FileInputStream(file)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream((int) length);
            byte[] buffer = new byte[8192];
            int total = 0;
            int read;
            while ((read = in.read(buffer)) > 0) {
                total += read;
                if (total > APU_NES_MAX_BYTES) return null;
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    private boolean isDirtyINesDiskDudeHeader(byte[] header) {
        if (header == null || header.length < 16) return false;
        byte[] marker = "DiskDude!".getBytes(StandardCharsets.US_ASCII);
        for (int i = 0; i < marker.length; i++) {
            if (header[7 + i] != marker[i]) return false;
        }
        return true;
    }

    private NesMusicAnalysis analyzeNesMusicCandidate(byte[] image, byte[] header, int mapper) {
        int prgBanks = header[4] & 0xFF;
        if (prgBanks <= 0) return null;
        int flags6 = header[6] & 0xFF;
        int prgOffset = 16 + (((flags6 & 0x04) != 0) ? 512 : 0);
        int prgBytes = prgBanks * 16 * 1024;
        if (prgOffset < 0 || prgBytes <= 0 || prgOffset + prgBytes > image.length) {
            return null;
        }
        int vectorBase = prgOffset + prgBytes - 6;
        int nmi = little16(image, vectorBase);
        int reset = little16(image, vectorBase + 2);
        int irq = little16(image, vectorBase + 4);
        int siteCount = 0;
        ArrayList<String> samples = new ArrayList<>();
        for (int offset = 0; offset + 2 < prgBytes; offset++) {
            int opcode = image[prgOffset + offset] & 0xFF;
            if (!isNesApuAbsoluteWriteOpcode(opcode)) continue;
            int target = little16(image, prgOffset + offset + 1);
            if (target < 0x4000 || target > 0x4017) continue;
            siteCount++;
            if (samples.size() < APU_NES_ANALYSIS_MAX_SITES) {
                int pc = nesPrgOffsetToCpuAddress(offset, prgBytes, mapper, prgBanks);
                samples.add("$" + hex16(pc) + " -> $" + hex16(target)
                        + " " + nesApuWriteOpcodeName(opcode));
            }
        }
        return new NesMusicAnalysis(nmi, reset, irq, siteCount,
                nesMapperRipStage(mapper), samples);
    }

    private boolean isNesApuAbsoluteWriteOpcode(int opcode) {
        return opcode == 0x8D || opcode == 0x8E || opcode == 0x8C
                || opcode == 0x9D || opcode == 0x99;
    }

    private String nesApuWriteOpcodeName(int opcode) {
        switch (opcode) {
            case 0x8D:
                return "STA";
            case 0x8E:
                return "STX";
            case 0x8C:
                return "STY";
            case 0x9D:
                return "STA,X";
            case 0x99:
                return "STA,Y";
            default:
                return "WRITE";
        }
    }

    private int nesPrgOffsetToCpuAddress(int offset, int prgBytes, int mapper, int prgBanks) {
        if (mapper == 2 && prgBanks > 1) {
            int lastBankOffset = (prgBanks - 1) * 16 * 1024;
            if (offset >= lastBankOffset) {
                return 0xC000 + (offset & 0x3FFF);
            }
            return 0x8000 + (offset & 0x3FFF);
        }
        if (prgBytes == 16 * 1024) {
            return 0xC000 + (offset & 0x3FFF);
        }
        return 0x8000 + (offset & 0x7FFF);
    }

    private int nesMapperRipStage(int mapper) {
        switch (mapper) {
            case 0:
            case 1:
            case 2:
            case 3:
            case 4:
            case 7:
            case 66:
                return 2;
            default:
                return 0;
        }
    }

    private String nesMapperRipStageLabel(int stage) {
        switch (stage) {
            case 2:
                return "clean-room trace-ready";
            case 1:
                return "mapper trace candidate";
            default:
                return "mapper pending";
        }
    }

    private String nesMusicAnalysisDetail(NesMusicAnalysis analysis) {
        if (analysis == null) {
            return "NES ROM 已解析 · clean-room 预分析失败 · 暂不标记为可播放";
        }
        StringBuilder builder = new StringBuilder();
        builder.append("clean-room 预分析 · ")
                .append(nesMapperRipStageLabel(analysis.supportedMapperStage))
                .append(" · APU 写入点 ")
                .append(analysis.apuWriteSites)
                .append(" · NMI $")
                .append(hex16(analysis.nmiVector))
                .append(" · RESET $")
                .append(hex16(analysis.resetVector))
                .append(" · IRQ $")
                .append(hex16(analysis.irqVector));
        if (!analysis.siteSamples.isEmpty()) {
            builder.append(" · 样例 ");
            for (int i = 0; i < analysis.siteSamples.size(); i++) {
                if (i > 0) builder.append(", ");
                builder.append(analysis.siteSamples.get(i));
            }
        }
        builder.append(" · 下一步需要独立 trace runner 定位 Init/Play 后才能生成 NSF");
        return builder.toString();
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
        BbkKnownMusicTable knownTable = findBbkKnownMusicTable(file, image, layout);
        String title = stripExtension(file.getName());
        if (knownTable != null) {
            return buildKnownBbkProfileEntry(file, title, relative, knownTable);
        }
        BbkMusicProfile profile = null;
        for (String loaderName : bbkLoaderScriptNames(image, layout)) {
            byte[] loader = readFatRootFile(image, layout, loaderName, 65536);
            if (loader == null) continue;
            ArrayList<BbkLoaderRecord> records = parseBbkLoaderRecords(loader);
            if (records.isEmpty()) continue;
            profile = detectBbkMusicProfile(image, layout, records, loaderName);
            if (profile != null && profile.trackCount > 0) break;
        }
        if (profile == null || profile.trackCount <= 0) {
            ArrayList<BbkGenericMusicTrack> genericTracks = findBbkGenericMusicTracks(image, layout);
            if (genericTracks.isEmpty()) {
                return parseBbkNativeCandidateMusicEntry(file, title, relative, null);
            }
            ArrayList<ApuTrack> playableTracks = new ArrayList<>();
            int[] trackIndexes = bbkKnownTrackIndexes(null, genericTracks.size());
            for (int trackIndex : trackIndexes) {
                if (trackIndex < 1 || trackIndex > genericTracks.size()) continue;
                if (!probeBbkImgMusicTrack(file, trackIndex)) continue;
                BbkGenericMusicTrack track = genericTracks.get(trackIndex - 1);
                playableTracks.add(new ApuTrack(trackIndex,
                        String.format(Locale.US, "曲目 %02d", playableTracks.size() + 1),
                        "BBK 通用音乐 · " + track.method
                                + " · " + track.sourceName
                                + " · $" + hex16(track.entry)
                                + " · 可播放",
                        true));
            }
            if (playableTracks.isEmpty()) {
                return parseBbkNativeCandidateMusicEntry(file, title, relative, null);
            }
            String detail = playableTracks.size() + " 曲目 · 可播放";
            ApuLibraryEntry entry = new ApuLibraryEntry(file, title, APU_CATEGORY_BBK_PLAYABLE,
                    detail, playableTracks.size() + " 曲目", APU_KIND_BBK_IMG, true);
            entry.tracks.addAll(playableTracks);
            return entry;
        }

        ArrayList<ApuTrack> playableTracks = new ArrayList<>();
        int[] trackIndexes = bbkKnownTrackIndexes(null, profile.trackCount);
        for (int trackIndex : trackIndexes) {
            if (trackIndex < 1 || trackIndex > profile.trackCount) continue;
            if (!probeBbkImgMusicTrack(file, trackIndex)) continue;
            playableTracks.add(new ApuTrack(trackIndex,
                    String.format(Locale.US, "曲目 %02d", playableTracks.size() + 1),
                    "BBK IMG 曲目 " + trackIndex + " · 原机声部表 · 可播放", true));
        }
        if (playableTracks.isEmpty()) return null;
        String detail = playableTracks.size() + " 曲目 · 可播放";
        ApuLibraryEntry entry = new ApuLibraryEntry(file, title, APU_CATEGORY_BBK_PLAYABLE,
                detail, playableTracks.size() + " 曲目", APU_KIND_BBK_IMG, true);
        entry.tracks.addAll(playableTracks);
        return entry;
    }

    private ApuLibraryEntry buildKnownBbkProfileEntry(File file, String title, String relative,
                                                      BbkKnownMusicTable table) {
        boolean playable = table.playableTracks.length > 0;
        String category = playable ? APU_CATEGORY_BBK_PLAYABLE : APU_CATEGORY_BBK_INDEX;
        String detail = playable
                ? table.playableTracks.length + " 曲目 · 可播放"
                : table.candidateCount + " 线索 · 索引失败";
        ApuLibraryEntry entry = new ApuLibraryEntry(file, title, category, detail,
                playable
                        ? table.playableTracks.length + " 曲目"
                        : table.candidateCount + " 线索 · 暂不可播放",
                APU_KIND_BBK_IMG, playable);
        if (playable) {
            for (int i = 0; i < table.playableTracks.length; i++) {
                int trackIndex = table.playableTracks[i];
                entry.tracks.add(new ApuTrack(trackIndex,
                        String.format(Locale.US, "曲目 %02d", i + 1),
                        "入口 " + trackIndex + " · 可播放",
                        true));
            }
        } else {
            entry.tracks.add(new ApuTrack(1, "索引结果",
                    bbkKnownFailureReason(table) + " · " + relative,
                    false));
        }
        return entry;
    }

    private String bbkKnownFailureReason(BbkKnownMusicTable table) {
        if (table == null) return "未建立 BBK 音乐索引";
        if (table.candidateCount <= 0) return table.reason;
        if (table.candidateCount >= 64) {
            return "识别到 " + table.candidateCount
                    + " 个候选入口，二次单盘探针命中 unsupported opcode，疑似依赖宿主程序运行态";
        }
        return table.reason;
    }

    private ApuLibraryEntry parseBbkNativeCandidateMusicEntry(File file, String title,
                                                              String relative,
                                                              BbkKnownMusicTable knownTable) {
        if (knownTable != null && knownTable.playableTracks.length == 0) return null;
        ArrayList<String> labels = readNativeBbkImgMusicCandidateLabels(file);
        if (labels.isEmpty()) return null;
        ArrayList<ApuTrack> playableTracks = new ArrayList<>();
        int[] trackIndexes = bbkKnownTrackIndexes(knownTable, labels.size());
        for (int trackIndex : trackIndexes) {
            if (trackIndex < 1 || trackIndex > labels.size()) continue;
            if (!probeBbkImgMusicTrack(file, trackIndex)) continue;
            String label = labels.get(trackIndex - 1);
            if (label == null || label.isEmpty()) {
                label = String.format(Locale.US, "曲目 %02d", trackIndex);
            }
            playableTracks.add(new ApuTrack(trackIndex,
                    String.format(Locale.US, "曲目 %02d", playableTracks.size() + 1),
                    "BBK Direct APU · " + label + " · 可播放"
                            + (knownTable != null ? " · 已验证轨道表" : ""),
                    true));
        }
        if (playableTracks.isEmpty()) return null;
        String detail = playableTracks.size() + " 曲目 · 可播放";
        ApuLibraryEntry entry = new ApuLibraryEntry(file, title, APU_CATEGORY_BBK_PLAYABLE,
                detail, playableTracks.size() + " 曲目", APU_KIND_BBK_IMG, true);
        entry.tracks.addAll(playableTracks);
        return entry;
    }

    private BbkKnownMusicTable findBbkKnownMusicTable(File file, byte[] image,
                                                      Fat12Layout layout) {
        if (file == null) return null;
        String diskName = stripExtension(file.getName());
        String rootSignature = bbkRootSignature(image, layout);
        if (!rootSignature.isEmpty()) {
            for (BbkKnownMusicTable table : BBK_KNOWN_MUSIC_TABLE) {
                if (rootSignature.equals(table.rootSignature)) return table;
            }
        }
        for (BbkKnownMusicTable table : BBK_KNOWN_MUSIC_TABLE) {
            if (diskName.equalsIgnoreCase(table.title)) return table;
        }
        return null;
    }

    private String bbkRootSignature(byte[] image, Fat12Layout layout) {
        if (image == null || layout == null) return "";
        StringBuilder builder = new StringBuilder();
        int end = layout.rootDirOffset + layout.rootDirBytes;
        for (int pos = layout.rootDirOffset; pos + 32 <= end; pos += 32) {
            int first = image[pos] & 0xFF;
            if (first == 0x00) break;
            if (first == 0xE5) continue;
            int attr = image[pos + 11] & 0xFF;
            if (attr == 0x0F || (attr & 0x08) != 0 || (attr & 0x10) != 0) continue;
            String name = fatShortName(image, pos).toUpperCase(Locale.US);
            if (name.isEmpty() || ".".equals(name) || "..".equals(name)) continue;
            int startCluster = little16(image, pos + 26);
            int size = little32(image, pos + 28);
            if (startCluster < 2 || size <= 0) continue;
            builder.append(name).append('|').append(size).append('\n');
        }
        String hash = sha256(builder.toString());
        return hash.length() > 16 ? hash.substring(0, 16) : hash;
    }

    private int[] bbkKnownTrackIndexes(BbkKnownMusicTable table, int fallbackCount) {
        if (table != null) return table.playableTracks;
        int count = Math.max(0, Math.min(APU_BBK_INDEX_MAX_TRACKS, fallbackCount));
        int[] indexes = new int[count];
        for (int i = 0; i < count; i++) indexes[i] = i + 1;
        return indexes;
    }

    private ArrayList<String> readNativeBbkImgMusicCandidateLabels(File file) {
        ArrayList<String> labels = new ArrayList<>();
        synchronized (apuNativeProbeLock) {
            try {
                nativeBbkImgMusicStop();
                nativeBbkImgMusicRelease();
                if (!nativeBbkImgMusicLoad(file.getAbsolutePath())) return labels;
                int count = Math.min(APU_BBK_INDEX_MAX_TRACKS,
                        Math.max(0, nativeBbkImgMusicTrackCount()));
                for (int i = 1; i <= count; i++) {
                    String label = nativeBbkImgMusicTrackLabel(i);
                    labels.add(label == null ? "" : label);
                }
            } catch (Exception e) {
                appendDebugLog("bbk native candidate read failed: " + file.getName()
                        + " " + e.getMessage());
            } finally {
                nativeBbkImgMusicStop();
                nativeBbkImgMusicRelease();
            }
        }
        return labels;
    }

    private boolean probeBbkImgMusicTrack(File file, int track) {
        synchronized (apuNativeProbeLock) {
            try {
                nativeBbkImgMusicStop();
                nativeBbkImgMusicRelease();
                if (!nativeBbkImgMusicLoad(file.getAbsolutePath())) return false;
                if (!nativeBbkImgMusicStart(track)) return false;
                int sampleRate = Math.max(8000, nativeBbkImgMusicSampleRate());
                int targetSamples = Math.max(4096, sampleRate / 2);
                short[] buffer = new short[Math.min(4096, targetSamples)];
                int total = 0;
                int peak = 0;
                int activeSamples = 0;
                while (total < targetSamples) {
                    int want = Math.min(buffer.length, targetSamples - total);
                    int read = nativeBbkImgMusicReadAudio(buffer, want);
                    if (read <= 0) break;
                    for (int i = 0; i < read; i++) {
                        int value = Math.abs((int) buffer[i]);
                        if (value > peak) peak = value;
                        if (value > 96) activeSamples++;
                    }
                    total += read;
                }
                boolean ok = total >= sampleRate / 5
                        && peak > 256
                        && activeSamples >= sampleRate / 120;
                if (!ok) {
                    appendDebugLog("bbk apu silent probe: " + file.getName()
                            + " track=" + track
                            + " total=" + total
                            + " peak=" + peak
                            + " active=" + activeSamples);
                }
                return ok;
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
            if ((op == 0x8D || op == 0x8E || op == 0x8C)
                    && hi == 0x40 && isBbkSoundApuRegister(lo)) {
                count++;
            }
        }
        return count;
    }

    private boolean isBbkSoundApuRegister(int register) {
        return (register >= 0x00 && register <= 0x13)
                || register == 0x15
                || register == 0x17;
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

    private static void putLittle16(byte[] data, int offset, int value) {
        data[offset] = (byte) (value & 0xFF);
        data[offset + 1] = (byte) ((value >> 8) & 0xFF);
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

    private String getAppVersionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "1.0.5";
        }
    }

    private void applyHomeSafeAreaInsets(LinearLayout root) {
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            boolean landscape = isLandscapeMode();
            int safeTop = landscape ? dp(24) : dp(52);
            int safeBottom = landscape ? dp(18) : dp(24);
            if (android.os.Build.VERSION.SDK_INT >= 28 && insets.getDisplayCutout() != null) {
                safeTop = Math.max(safeTop,
                        Math.min(insets.getDisplayCutout().getSafeInsetTop()
                                + (landscape ? dp(10) : dp(24)), landscape ? dp(42) : dp(80)));
                safeBottom = Math.max(safeBottom,
                        insets.getDisplayCutout().getSafeInsetBottom() + dp(16));
            }
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets nav = insets.getInsets(WindowInsets.Type.navigationBars());
                safeBottom = Math.max(safeBottom, nav.bottom + dp(16));
            }
            root.setPadding(dp(18), safeTop, dp(18), safeBottom);
            return insets;
        });
        root.requestApplyInsets();
    }

    private void rebuildEmulatorLayoutForConfiguration() {
        boolean wasActive = emulatorUiActive;
        stopEmulatorRuntime();
        emulatorUiActive = false;
        emulatorView = null;
        gamepadView = null;
        topBar = null;
        if (wasActive) {
            showBbkEmulator(false);
            applyJoypadMask();
        }
    }

    private void adjustCenteredDiskSlot(FrameLayout bar, View leftTools, View rightTools) {
        if (bar == null || diskLedView == null || leftTools == null || rightTools == null) {
            return;
        }
        int barWidth = bar.getWidth();
        if (barWidth <= 0 || leftTools.getWidth() <= 0 || rightTools.getWidth() <= 0) {
            return;
        }
        int center = barWidth / 2;
        int edgeGap = dp(8);
        int leftLimit = leftTools.getRight() + edgeGap;
        int rightLimit = rightTools.getLeft() - edgeGap;
        int halfSpace = Math.min(center - leftLimit, rightLimit - center);
        int targetWidth = Math.min(dp(86), Math.max(dp(54), halfSpace * 2));
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) diskLedView.getLayoutParams();
        if (params != null && params.width != targetWidth) {
            params.width = targetWidth;
            params.gravity = Gravity.CENTER;
            diskLedView.setLayoutParams(params);
        }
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
            if (isBbk5980Device()) {
                return emulatorView.handleBbk5980Touch(event);
            }
            if (inputMode != MODE_MOUSE) return false;
            handleMouseTouch(event, mouseTouchSensitivity());
            return true;
        });
        gamepadView = new GamepadView(this);

        DiskLibraryButton diskButton = new DiskLibraryButton(this);
        diskButton.setOnClickListener(v -> openDiskPicker());

        EscButton escButton = new EscButton(this);
        escButton.setOnTouchListener(this::handleEscButtonTouch);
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

        currentImageLabel = new ImageStatusPixelView(this);
        updateCurrentImageLabel();

        modeButton = null;

        FrameLayout bar = new FrameLayout(this);
        topBar = bar;
        int initialSafeTop = dp(14);
        bar.setPadding(dp(10), dp(6) + initialSafeTop, dp(10), dp(6));
        bar.setBackgroundColor(0xF00B0F12);

        LinearLayout leftTools = new LinearLayout(this);
        int topToolW = dp(42);
        int topToolH = dp(34);
        int topToolGap = dp(6);
        leftTools.setOrientation(LinearLayout.HORIZONTAL);
        leftTools.setGravity(Gravity.CENTER_VERTICAL);
        leftTools.addView(escButton, new LinearLayout.LayoutParams(topToolW, topToolH));
        LinearLayout.LayoutParams diskParams = new LinearLayout.LayoutParams(topToolW, topToolH);
        diskParams.leftMargin = topToolGap;
        leftTools.addView(diskButton, diskParams);
        FrameLayout.LayoutParams leftParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.START | Gravity.CENTER_VERTICAL);
        bar.addView(leftTools, leftParams);

        FrameLayout.LayoutParams ledParams = new FrameLayout.LayoutParams(dp(86), dp(32),
                Gravity.CENTER);
        bar.addView(diskLedView, ledParams);

        LinearLayout rightTools = new LinearLayout(this);
        rightTools.setOrientation(LinearLayout.HORIZONTAL);
        rightTools.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(topToolW, topToolH);
        rightTools.addView(diskSaveButton, saveParams);
        LinearLayout.LayoutParams captureParams = new LinearLayout.LayoutParams(topToolW, topToolH);
        captureParams.leftMargin = topToolGap;
        rightTools.addView(captureButton, captureParams);
        LinearLayout.LayoutParams printerParams = new LinearLayout.LayoutParams(topToolW, topToolH);
        printerParams.leftMargin = topToolGap;
        rightTools.addView(printerButton, printerParams);
        FrameLayout.LayoutParams rightParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.END | Gravity.CENTER_VERTICAL);
        bar.addView(rightTools, rightParams);
        bar.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) ->
                adjustCenteredDiskSlot(bar, leftTools, rightTools));

        boolean landscape = isLandscapeMode();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        root.addView(bar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(54) + initialSafeTop));
        root.addView(currentImageLabel, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(22)));
        if (landscape) {
            LinearLayout stage = new LinearLayout(this);
            stage.setOrientation(LinearLayout.HORIZONTAL);
            stage.setGravity(Gravity.CENTER);
            stage.setBackgroundColor(Color.BLACK);
            root.addView(stage, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
            if (currentDevice.machine == MACHINE_BBK5980) {
                stage.addView(emulatorView, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.MATCH_PARENT));
            } else {
                stage.addView(emulatorView, new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.MATCH_PARENT, 1.45f));
                stage.addView(gamepadView, new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
            }
        } else {
            root.addView(emulatorView, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
            if (currentDevice.machine != MACHINE_BBK5980) {
                int panelHeight = currentDevice.machine == MACHINE_BBK ? dp(310) : dp(220);
                root.addView(gamepadView, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, panelHeight));
            }
        }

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
        boolean forceBbk5980FreshBoot = showLauncherIfNeeded
                && profile.machine == MACHINE_BBK5980;
        if (currentDevice != profile || forceBbk5980FreshBoot) {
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
            if (isYuxingDevice(profile) || profile.machine == MACHINE_BBK5980) {
                inputMode = MODE_KEYBOARD;
                if (modeButton != null) modeButton.setMode(inputMode);
                if (gamepadView != null) gamepadView.setMode(inputMode);
            }
        }
        boolean bootBbk5980 = showLauncherIfNeeded
                && profile.machine == MACHINE_BBK5980
                && currentRomPath == null
                && prepareBbk5980Selection();
        boolean bootVcdBios = showLauncherIfNeeded
                && profile.machine == MACHINE_YUXING_VCD_PLAYER
                && currentRomPath == null
                && prepareYuxingVcdBiosSelection();
        setPreferredRefreshRate(profile.machine == MACHINE_SB2K ? preferredSb2kRefreshRate() : 0f);
        showBbkEmulator(showLauncherIfNeeded);
        if (bootBbk5980 || bootVcdBios) {
            loadCurrentSelection();
        }
    }

    private boolean prepareBbk5980Selection() {
        try {
            currentRomPath = copyBbk5980AssetAsOnce("data.bin", "data_pc_dict_v1.bin",
                            20L * 1024L * 1024L, true)
                    .getAbsolutePath();
            currentDiskPath = copyBbk5980AssetAsOnce("fls.bin", "fls_pc_dict_v5.bin",
                            2L * 1024L * 1024L, true)
                    .getAbsolutePath();
            copyBbk5980AssetOnce("data.bin", 20L * 1024L * 1024L, false);
            copyBbk5980AssetOnce("fls.bin", 2L * 1024L * 1024L, false);
            copyBbk5980AssetOnce("skin_n.bmp", 432054L, true);
            copyBbk5980AssetOnce("skin_d.bmp", 59902L, true);
            copyBbk5980AssetOnce("skin_o.bmp", 59902L, true);
            copyBbk5980AssetOnce("icon.bmp", 2750L, true);
            currentImageName = "BBK5980";
            currentDiskReadOnly = false;
            appendDebugLog("bbk5980 boot ready: data=" + currentRomPath
                    + " flash=" + currentDiskPath);
            appendBasicLog("BBK5980 词典资源: data_pc_dict_v1.bin + fls_pc_dict_v5.bin");
            return true;
        } catch (Exception e) {
            appendDebugLog("bbk5980 boot failed: " + e.getMessage());
            showMessage(e.getMessage());
            return false;
        }
    }

    private File copyBbk5980AssetOnce(String assetName, long expectedBytes,
                                      boolean overwriteLengthMismatch) throws Exception {
        return copyBbk5980AssetAsOnce(assetName, assetName, expectedBytes, overwriteLengthMismatch);
    }

    private File copyBbk5980AssetAsOnce(String assetName, String privateName, long expectedBytes,
                                        boolean overwriteLengthMismatch) throws Exception {
        File dir = new File(new File(getFilesDir(), "bundled"), BBK5980_PROFILE.assetDir);
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IllegalStateException("Unable to create BBK5980 asset directory.");
        }
        File outFile = new File(dir, privateName);
        if (outFile.exists()
                && outFile.length() == expectedBytes
                && (!overwriteLengthMismatch || outFile.length() > 0)) {
            return outFile;
        }
        if (outFile.exists() && !overwriteLengthMismatch) {
            return outFile;
        }
        try (InputStream in = getAssets().open(BBK5980_PROFILE.assetDir + "/" + assetName);
             FileOutputStream out = new FileOutputStream(outFile)) {
            copyStream(in, out);
        }
        return outFile;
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
        mouseFrictionDistance = 0f;
        lastMouseFrictionHapticMs = 0L;
        if (gamepadView != null) gamepadView.releaseKeys();
        nativeSetJoypad(0, 0);
        nativeSetMouse(0, 0, 0);
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        hideSystemBars();
        if (!isReleaseAuthorizationReady()) {
            return;
        }
        if (apuPlayerUiActive) {
            showApuPlayer();
        } else if (toolsUiActive) {
            showTools();
        } else if (emulatorUiActive) {
            rebuildEmulatorLayoutForConfiguration();
        } else {
            showHome();
        }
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
        appendBasicLog("主模拟器运行启动: machine=" + currentDevice.name
                + " image=" + sanitizeLogText(currentImageName, 80));
        startEmulationThread();
        if (currentDevice.machine == MACHINE_SB2K) {
            nextSb2kIndicatorMs = 0;
            Choreographer.getInstance().postFrameCallback(sb2kFrameTick);
        } else {
            handler.post(frameTick);
        }
    }

    private void stopEmulatorRuntime() {
        boolean wasRunning = running || audioOutput != null;
        running = false;
        handler.removeCallbacks(frameTick);
        handler.removeCallbacks(mouseTapRelease);
        Choreographer.getInstance().removeFrameCallback(sb2kFrameTick);
        stopEmulationThread();
        if (audioOutput != null) {
            audioOutput.stop();
            audioOutput = null;
        }
        setCurrentImageLoading(false);
        if (wasRunning) {
            appendBasicLog("主模拟器运行停止: machine=" + currentDevice.name);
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
        if (profile.machine == MACHINE_BBK5980) return YUXING_REQUESTED_FRAME_RATE;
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

    private boolean isBbkDevice() {
        return currentDevice != null && currentDevice.machine == MACHINE_BBK;
    }

    private boolean isBbk5980Device() {
        return currentDevice != null && currentDevice.machine == MACHINE_BBK5980;
    }

    private void stepBbk5980InputImmediately() {
        if (isBbk5980Device() && running && nativeIsLoaded()) {
            nativeStepFrame();
        }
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
        if (requestCode == REQUEST_EXPORT_DEBUG_LOG) {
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
            appendBasicLog("存储权限返回: publicAccess=" + hasPublicStorageAccess());
            return;
        }
        if (requestCode == REQUEST_APU_NSF_SCAN_TREE) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                handleApuNsfFolderSelected(data);
            }
            return;
        }
        if (requestCode == REQUEST_8BIT_MEDIA) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                handleEightBitMediaSelected(data.getData());
            }
            return;
        }
        if (requestCode == REQUEST_GRA_IMAGE) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                handleGraImageSelected(data.getData());
            }
            return;
        }
        if (requestCode == REQUEST_LPC_LAB_WAV) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                handleLpcLabWavSelected(data.getData());
            }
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
            appendBasicLog("导入失败: " + sanitizeLogText(e.getMessage(), 120));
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
        appendBasicLog("存储权限结果: legacy granted=" + granted);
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
            stepBbk5980InputImmediately();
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

    private void applySafeAreaInsets(LinearLayout root, ViewGroup bar) {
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
        boolean bbkLauncher = currentDevice.machine == MACHINE_BBK;
        boolean landscape = isLandscapeMode();
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(14), dp(16), dp(8));
        if (bbkLauncher) {
            content.setBackground(makeRetroPanelDrawable(0xEAF1F1EE, 0x55FFFFFF, dp(12), dp(1)));
        }

        TextView title = new TextView(this);
        title.setText(currentDevice.launcherTitle);
        title.setTextSize(bbkLauncher ? 20 : 22);
        title.setTextColor(bbkLauncher ? 0xFF151A1A : Color.WHITE);
        if (bbkLauncher) {
            title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }
        title.setGravity(Gravity.CENTER_HORIZONTAL);
        content.addView(title, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        if (bbkLauncher) {
            ImageView deviceImage = new ImageView(this);
            deviceImage.setImageResource(R.drawable.bbk_computer_icon);
            deviceImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
            deviceImage.setAdjustViewBounds(false);
            deviceImage.setContentDescription(currentDevice.launcherTitle);
            LinearLayout.LayoutParams imageParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, landscape ? dp(126) : dp(154));
            imageParams.topMargin = dp(12);
            imageParams.bottomMargin = dp(6);
            imageParams.leftMargin = dp(2);
            imageParams.rightMargin = dp(2);
            content.addView(deviceImage, imageParams);
        }

        TextView about = new TextView(this);
        about.setText(currentDevice.launcherAbout);
        about.setTextSize(bbkLauncher ? 15 : 13);
        about.setTextColor(bbkLauncher ? 0xF5232828 : 0xFFE4E8EE);
        about.setGravity(bbkLauncher ? Gravity.CENTER_HORIZONTAL : Gravity.NO_GRAVITY);
        about.setLineSpacing(bbkLauncher ? dp(6) : dp(2), bbkLauncher ? 1.0f : 1.02f);
        about.setPadding(0, bbkLauncher ? dp(8) : dp(10), 0, dp(10));
        content.addView(about);

        if (!bbkLauncher) {
            RetroComputerView retroView = new RetroComputerView(this);
            LinearLayout.LayoutParams retroParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(118));
            retroParams.topMargin = dp(2);
            retroParams.bottomMargin = dp(4);
            content.addView(retroView, retroParams);
        }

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
        Window window = dialog.getWindow();
        if (bbkLauncher && window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
    }

    private void openDiskPicker() {
        showDiskPicker();
    }

    private void showDiskPicker() {
        try {
            ArrayList<String> bundled = bundledImageNames();
            ArrayList<File> userImages = userImageFiles();
            ArrayList<File> customImages = bbkCustomImageFiles();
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

            addCollapsibleDiskSection(content, "内置镜像", bundled.size() + " 个，只读",
                    0xFFFFC857, false, section -> {
                        for (String name : bundled) {
                            addDiskChoiceRow(section, name,
                                    () -> dismissDiskDialogAndRun(dialogHolder,
                                            () -> confirmDiskSafe(() -> loadBundledDisk(name))));
                        }
                    });

            addCollapsibleDiskSection(content, "我的镜像", userImages.size() + " 个，可保存",
                    0xFF55A7FF, false, section -> {
                        if (userImages.isEmpty()) {
                            addDiskEmptyRow(section, "还没有导入镜像");
                        } else {
                            for (File file : userImages) {
                                addDiskChoiceRow(section, userImageLabel(file),
                                        () -> dismissDiskDialogAndRun(dialogHolder,
                                                () -> confirmDiskSafe(() -> loadUserImage(file))));
                            }
                        }
                    });

            if (isBbkDevice()) {
                addCollapsibleDiskSection(content, "用户自定义镜像",
                        customImages.size() + " 个 · USERIMG", BBK_CUSTOM_IMAGE_COLOR,
                        false, section -> {
                            if (customImages.isEmpty()) {
                                addDiskEmptyRow(section, "还没有用户自定义镜像");
                            } else {
                                for (File file : customImages) {
                                    addDiskChoiceRow(section, userImageLabel(file),
                                            () -> dismissDiskDialogAndRun(dialogHolder,
                                                    () -> confirmDiskSafe(() -> loadUserImage(file))));
                                }
                            }
                        });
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
            ArrayList<File> customImages = hotSwapBbkCustomDiskFiles();
            final AlertDialog[] dialogHolder = new AlertDialog[1];

            LinearLayout content = new LinearLayout(this);
            content.setOrientation(LinearLayout.VERTICAL);
            content.setPadding(0, dp(4), 0, dp(4));

            addCollapsibleDiskSection(content, "内置镜像", bundled.size() + " 个，只读",
                    0xFFFFC857, false, section -> {
                        if (bundled.isEmpty()) {
                            addDiskEmptyRow(section, "没有可换入的内置软盘");
                        } else {
                            for (String name : bundled) {
                                addDiskChoiceRow(section, name,
                                        () -> dismissDiskDialogAndRun(dialogHolder,
                                                () -> confirmHotSwapDiskSafe(() -> hotSwapBundledDisk(name))));
                            }
                        }
                    });

            addCollapsibleDiskSection(content, "我的镜像", userImages.size() + " 个，可保存",
                    0xFF55A7FF, false, section -> {
                        if (userImages.isEmpty()) {
                            addDiskEmptyRow(section, "还没有可换入的软盘镜像");
                        } else {
                            for (File file : userImages) {
                                addDiskChoiceRow(section, userImageLabel(file),
                                        () -> dismissDiskDialogAndRun(dialogHolder,
                                                () -> confirmHotSwapDiskSafe(() -> hotSwapUserDisk(file))));
                            }
                        }
                    });

            if (isBbkDevice()) {
                addCollapsibleDiskSection(content, "用户自定义镜像",
                        customImages.size() + " 个 · USERIMG", BBK_CUSTOM_IMAGE_COLOR,
                        false, section -> {
                            if (customImages.isEmpty()) {
                                addDiskEmptyRow(section, "还没有可换入的用户自定义镜像");
                            } else {
                                for (File file : customImages) {
                                    addDiskChoiceRow(section, userImageLabel(file),
                                            () -> dismissDiskDialogAndRun(dialogHolder,
                                                    () -> confirmHotSwapDiskSafe(() -> hotSwapUserDisk(file))));
                                }
                            }
                        });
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

    private void addToolsHomeActionRow(LinearLayout parent, String title, String detail,
                                       int color, Runnable action) {
        LinearLayout row = makeDiskRow(action);
        RetroLcdGlyphTextView titleView = new RetroLcdGlyphTextView(this);
        titleView.setText(toToolsHomeGlyphTitle(title));
        titleView.setPixelTextColor(color);
        titleView.setCellDp(isLandscapeMode() ? 2.25f : 2.55f);
        titleView.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        titleView.setPadding(0, dp(1), 0, dp(1));
        row.addView(titleView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(isLandscapeMode() ? 36 : 40)));
        row.addView(makeDiskRowDetail(detail));
        parent.addView(row);
        addDivider(parent);
    }

    private String toToolsHomeGlyphTitle(String title) {
        if ("APU Player".equals(title)) return "APU PLAYER";
        if ("LPC Lab".equals(title)) return "LPC LAB";
        if ("8bit 影像工坊".equals(title)) return "8BIT WORKSHOP";
        if ("GRA 图片浏览器".equals(title)) return "GRA VIEWER";
        return "TOOLS";
    }

    private void addDiskChoiceRow(LinearLayout parent, String title, Runnable action) {
        LinearLayout row = makeDiskRow(action);
        row.addView(makeDiskRowTitle(title, 0xFFEAF0F4, false));
        parent.addView(row);
        addDivider(parent);
    }

    private interface DiskSectionBuilder {
        void build(LinearLayout section);
    }

    private void addCollapsibleDiskSection(LinearLayout parent, String title, String detail,
                                           int color, boolean expanded,
                                           DiskSectionBuilder builder) {
        addSectionDivider(parent, color);

        LinearLayout section = new LinearLayout(this);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setVisibility(expanded ? View.VISIBLE : View.GONE);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(18), dp(12), dp(18), dp(8));
        header.setClickable(true);
        header.setFocusable(true);

        TextView marker = new TextView(this);
        marker.setText(expanded ? "-" : "+");
        marker.setTextColor(color);
        marker.setTextSize(16);
        marker.setTypeface(Typeface.DEFAULT_BOLD);
        marker.setGravity(Gravity.CENTER);
        marker.setIncludeFontPadding(false);
        header.addView(marker, new LinearLayout.LayoutParams(dp(24),
                LinearLayout.LayoutParams.WRAP_CONTENT));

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

        final boolean[] open = {expanded};
        header.setOnClickListener(v -> {
            open[0] = !open[0];
            section.setVisibility(open[0] ? View.VISIBLE : View.GONE);
            marker.setText(open[0] ? "-" : "+");
        });

        parent.addView(header);
        parent.addView(section);
        builder.build(section);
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
        detail.setEllipsize(TextUtils.TruncateAt.END);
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

        if (detail != null && !detail.trim().isEmpty()) {
            TextView detailView = new TextView(this);
            detailView.setText("  " + detail);
            detailView.setTextColor(0xFF9AA8B8);
            detailView.setTextSize(12);
            detailView.setIncludeFontPadding(false);
            header.addView(detailView);
        }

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
        if (isYuxingDevice(currentDevice) || isBbk5980Device()) {
            inputMode = MODE_KEYBOARD;
            if (modeButton != null) modeButton.setMode(inputMode);
            if (gamepadView != null) gamepadView.setMode(inputMode);
        }
        emulationLoadUptimeMs = SystemClock.uptimeMillis();
        try {
            appendBasicLog("加载镜像: machine=" + currentDevice.name
                    + " image=" + sanitizeLogText(currentImageName, 80));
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
                appendBasicLog("加载成功: image=" + sanitizeLogText(currentImageName, 80));
                appendDebugLog("load success: image=" + currentImageName);
            } else {
                String error = nativeLastError();
                appendBasicLog("加载失败: result=" + result
                        + " error=" + sanitizeLogText(error, 120));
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

    private ArrayList<File> hotSwapBbkCustomDiskFiles() {
        ArrayList<File> files = new ArrayList<>();
        for (File file : bbkCustomImageFiles()) {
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

    private ArrayList<File> bbkCustomImageFiles() {
        ArrayList<File> files = new ArrayList<>();
        if (!isBbkDevice()) return files;
        HashSet<String> seen = new HashSet<>();
        addUserImageFiles(files, seen, bbkCustomImageDir());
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
        ArrayList<File> customFiles = bbkCustomImageFiles();
        ArrayList<File> allFiles = new ArrayList<>();
        allFiles.addAll(files);
        allFiles.addAll(customFiles);
        if (allFiles.isEmpty()) {
            showDialogMessage("管理已导入镜像", "当前机型还没有导入镜像。");
            return;
        }

        String[] labels = new String[allFiles.size()];
        for (int i = 0; i < allFiles.size(); i++) {
            File file = allFiles.get(i);
            labels[i] = isBbkCustomImageFile(file)
                    ? "用户自定义 / " + userImageLabel(file)
                    : "我的镜像 / " + userImageLabel(file);
        }
        new AlertDialog.Builder(this)
                .setTitle("删除已导入镜像")
                .setItems(labels, (dialog, which) -> confirmDeleteUserImage(allFiles.get(which)))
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

    private void showRetroMessageDialog(String title, String message) {
        if (message == null || message.isEmpty()) return;
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(14), dp(16), dp(10));
        content.setBackground(makeRetroPanelDrawable(0xF2111714, 0x664AE283, dp(8), dp(1)));

        RetroPixelTextView titleView = makeRetroPixelText(title, 0xFF4AE283,
                16, true, Gravity.CENTER);
        content.addView(titleView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(38)));

        TextView body = new TextView(this);
        body.setText(message);
        body.setTextColor(0xFFE8FFF1);
        body.setTextSize(13);
        body.setLineSpacing(dp(2), 1.08f);
        body.setIncludeFontPadding(true);
        body.setPadding(dp(2), 0, dp(2), dp(8));
        Linkify.addLinks(body, Linkify.WEB_URLS);
        body.setLinksClickable(true);
        body.setMovementMethod(LinkMovementMethod.getInstance());
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.addView(body, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(isLandscapeMode() ? 250 : 430));
        scrollParams.topMargin = dp(10);
        content.addView(scroll, scrollParams);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(content)
                .setPositiveButton("知道了", null)
                .show();
        styleRetroDialogButton(dialog.getButton(AlertDialog.BUTTON_POSITIVE), 0xFF4AE283);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(makeRetroPanelDrawable(0xEE05080A, 0x554AE283, dp(8), dp(1)));
        }
    }

    private RetroPixelTextView makeRetroPixelText(String text, int color, int sizeDp,
                                                  boolean bold, int gravity) {
        RetroPixelTextView view = new RetroPixelTextView(this);
        view.setText(text);
        view.setPixelTextColor(color);
        view.setPixelTextSizeDp(sizeDp);
        view.setPixelBold(bold);
        view.setGravity(gravity);
        return view;
    }

    private RetroLcdTextView makeRetroLcdText(String text, int color, int sizeDp,
                                              boolean bold, int gravity, boolean framed) {
        RetroLcdTextView view = new RetroLcdTextView(this);
        view.setText(text);
        view.setPixelTextColor(color);
        view.setPixelTextSizeDp(sizeDp);
        view.setPixelBold(bold);
        view.setGravity(gravity);
        view.setFramed(framed);
        return view;
    }

    private void styleRetroTextView(TextView view, int color, int sizeSp, boolean bold) {
        view.setTextColor(color);
        view.setTextSize(sizeSp);
        view.setTypeface(Typeface.MONOSPACE, bold ? Typeface.BOLD : Typeface.NORMAL);
        view.setIncludeFontPadding(false);
        view.setShadowLayer(0, 0, 0, Color.TRANSPARENT);
    }

    private void styleRetroDialogButton(TextView button, int color) {
        if (button == null) return;
        button.setTextColor(color);
        button.setTextSize(13);
        button.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        button.setAllCaps(false);
    }

    private GradientDrawable makeRetroPanelDrawable(int fillColor, int strokeColor,
                                                    int radiusPx, int strokePx) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fillColor);
        drawable.setCornerRadius(radiusPx);
        drawable.setStroke(Math.max(1, strokePx), strokeColor);
        return drawable;
    }

    private void setupAppLogging() {
        try {
            if (!isDebugBuild() && !isReleaseBasicLoggingEnabled()) {
                return;
            }
            File active = activeLogFile();
            File parent = active.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) return;
            trimLogIfNeeded(active, activeLogMaxBytes(), activeLogLabel());
            if (isDebugBuild()) {
                nativeSetDebugLogPath(debugLogFile().getAbsolutePath());
            }
            installBasicCrashLogger();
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

    private File basicLogFile() {
        return new File(new File(getFilesDir(), DEBUG_LOG_DIR), BASIC_LOG_FILE);
    }

    private File activeLogFile() {
        return isDebugBuild() ? debugLogFile() : basicLogFile();
    }

    private long activeLogMaxBytes() {
        return isDebugBuild() ? DEBUG_LOG_MAX_BYTES : BASIC_LOG_MAX_BYTES;
    }

    private String activeLogLabel() {
        return isDebugBuild() ? "debug log" : "basic log";
    }

    private boolean isReleaseBasicLoggingEnabled() {
        return getSharedPreferences(LOG_PREFS, MODE_PRIVATE)
                .getBoolean(LOG_RELEASE_BASIC_ENABLED, false);
    }

    private void setReleaseBasicLoggingEnabled(boolean enabled) {
        getSharedPreferences(LOG_PREFS, MODE_PRIVATE)
                .edit()
                .putBoolean(LOG_RELEASE_BASIC_ENABLED, enabled)
                .apply();
        if (enabled) {
            setupAppLogging();
            appendBasicLog("基础日志已启用");
        } else {
            appendLogLine(basicLogFile(), BASIC_LOG_MAX_BYTES, "basic log",
                    "BASIC 基础日志已关闭");
        }
    }

    private synchronized void appendDebugLog(String message) {
        if (!isDebugBuild() || message == null || message.isEmpty()) return;
        appendLogLine(debugLogFile(), DEBUG_LOG_MAX_BYTES, "debug log", "APP " + message);
    }

    private void appendBbk5980DebugLog(String message) {
        if (!isDebugBuild() || message == null || message.isEmpty()) return;
        Log.d(TAG_BBK5980, message);
        appendDebugLog("bbk5980 " + message);
    }

    private static String formatOneDecimal(float value) {
        return String.format(Locale.US, "%.1f", value);
    }

    private static String bbk5980KeyLabel(int key) {
        if (key >= 0 && key < BBK5980_KEYS.length) {
            return BBK5980_KEYS[key].label;
        }
        return "NONE";
    }

    private synchronized void appendBasicLog(String message) {
        if (message == null || message.isEmpty()) return;
        if (!isDebugBuild() && !isReleaseBasicLoggingEnabled()) return;
        appendLogLine(basicLogFile(), BASIC_LOG_MAX_BYTES, "basic log", "BASIC " + message);
        if (isDebugBuild()) {
            appendDebugLog("basic " + message);
        }
    }

    private synchronized void appendLogLine(File logFile, long maxBytes,
                                            String label, String message) {
        try {
            File parent = logFile.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                return;
            }
            trimLogIfNeeded(logFile, maxBytes, label);
            String line = debugTimestamp() + " " + message + "\n";
            try (FileOutputStream out = new FileOutputStream(logFile, true)) {
                out.write(line.getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception e) {
            Log.w("BBKDebugLog", "append failed", e);
        }
    }

    private void trimLogIfNeeded(File logFile, long maxBytes, String label) throws Exception {
        if (logFile.exists() && logFile.length() <= maxBytes) {
            return;
        }
        if (!logFile.exists() && logFile.getParentFile() != null
                && !logFile.getParentFile().exists()) {
            logFile.getParentFile().mkdirs();
        }
        if (logFile.exists() && logFile.length() > maxBytes) {
            try (FileOutputStream out = new FileOutputStream(logFile, false)) {
                String line = debugTimestamp() + " APP " + label + " truncated at "
                        + maxBytes + " bytes\n";
                out.write(line.getBytes(StandardCharsets.UTF_8));
            }
        }
    }

    private void installBasicCrashLogger() {
        if (previousUncaughtExceptionHandler != null) return;
        previousUncaughtExceptionHandler = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            appendCrashLog(thread, throwable);
            if (previousUncaughtExceptionHandler != null) {
                previousUncaughtExceptionHandler.uncaughtException(thread, throwable);
            } else {
                System.exit(2);
            }
        });
    }

    private void appendCrashLog(Thread thread, Throwable throwable) {
        StringBuilder builder = new StringBuilder();
        builder.append("崩溃: thread=")
                .append(thread == null ? "unknown" : thread.getName())
                .append(" error=")
                .append(throwable == null ? "unknown" : throwable.getClass().getName());
        if (throwable != null && throwable.getMessage() != null) {
            builder.append(" message=").append(sanitizeLogText(throwable.getMessage(), 160));
        }
        appendBasicLog(builder.toString());
    }

    private String sanitizeLogText(String text, int maxLen) {
        if (text == null) return "";
        String cleaned = text.replace('\n', ' ').replace('\r', ' ').trim();
        if (cleaned.length() <= maxLen) return cleaned;
        return cleaned.substring(0, maxLen) + "...";
    }

    private String debugTimestamp() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(new Date());
    }

    private void showDebugLogPanel() {
        appendBasicLog((isDebugBuild() ? "打开 Debug 日志面板" : "打开基础日志面板"));
        appendDebugLog("open debug log panel");
        File logFile = activeLogFile();
        if (isDebugBuild()) {
            String message = "日志文件：" + logFile.getName()
                    + "\n大小：" + formatByteSize(logFile.exists() ? logFile.length() : 0)
                    + "\n路径：" + logFile.getAbsolutePath();
            new AlertDialog.Builder(this)
                    .setTitle("Debug 日志")
                    .setMessage(message)
                    .setPositiveButton("导出日志", (dialog, which) -> exportDebugLog())
                    .setNegativeButton("清空日志", (dialog, which) -> clearDebugLog())
                    .setNeutralButton("密钥生成器", (dialog, which) -> showDebugAuthCodeGenerator())
                    .show();
            return;
        }

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(4), dp(4), dp(4), 0);

        CheckBox enableLog = new CheckBox(this);
        enableLog.setText("启用基础日志");
        enableLog.setTextColor(0xFFEAF0F4);
        enableLog.setTextSize(15);
        enableLog.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        enableLog.setChecked(isReleaseBasicLoggingEnabled());
        content.addView(enableLog, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView info = new TextView(this);
        info.setTextColor(0xFFEAF0F4);
        info.setTextSize(13);
        info.setLineSpacing(dp(2), 1.05f);
        info.setPadding(0, dp(8), 0, 0);
        content.addView(info, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        Runnable updateInfo = () -> info.setText("状态："
                + (isReleaseBasicLoggingEnabled() ? "已开启" : "未开启")
                + "\n日志文件：" + logFile.getName()
                + "\n大小：" + formatByteSize(logFile.exists() ? logFile.length() : 0)
                + "\n路径：" + logFile.getAbsolutePath());
        updateInfo.run();

        enableLog.setOnCheckedChangeListener((buttonView, isChecked) -> {
            setReleaseBasicLoggingEnabled(isChecked);
            updateInfo.run();
        });

        new AlertDialog.Builder(this)
                .setTitle("基础日志")
                .setView(content)
                .setPositiveButton("导出日志", (dialog, which) -> exportDebugLog())
                .setNegativeButton("清空日志", (dialog, which) -> clearDebugLog())
                .show();
    }

    private void showDebugAuthCodeGenerator() {
        if (!isDebugBuild()) return;
        TextView titleView = makeCenteredDialogText("授权码生成器", 20, 0xFF4AE283);
        titleView.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        titleView.setPadding(0, dp(12), 0, dp(6));

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        content.setPadding(dp(8), dp(8), dp(8), 0);

        TextView versionLabel = makeCenteredDialogText("版本号", 13, 0xFF9AA8B8);
        content.addView(versionLabel, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout versionRow = new LinearLayout(this);
        versionRow.setOrientation(LinearLayout.HORIZONTAL);
        versionRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams versionRowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(42));
        versionRowParams.topMargin = dp(4);
        versionRowParams.bottomMargin = dp(8);
        content.addView(versionRow, versionRowParams);

        TextView deviceLabel = makeCenteredDialogText("目标机器码", 13, 0xFF9AA8B8);
        content.addView(deviceLabel, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        EditText deviceInput = new EditText(this);
        deviceInput.setSingleLine(true);
        deviceInput.setText(releaseNumericDeviceCode());
        deviceInput.setSelectAllOnFocus(true);
        deviceInput.setGravity(Gravity.CENTER);
        deviceInput.setTextColor(0xFFFFFFFF);
        deviceInput.setHintTextColor(0x889AA8B8);
        deviceInput.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        deviceInput.setTextSize(16);
        deviceInput.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        deviceInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(24)});
        LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        inputParams.topMargin = dp(4);
        inputParams.bottomMargin = dp(10);
        content.addView(deviceInput, inputParams);

        TextView windowLabel = makeCenteredDialogText("通用码有效分钟数", 13, 0xFF9AA8B8);
        content.addView(windowLabel, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        EditText windowInput = new EditText(this);
        windowInput.setSingleLine(true);
        windowInput.setText(String.valueOf(AUTH_GLOBAL_DEFAULT_WINDOW_MINUTES));
        windowInput.setSelectAllOnFocus(true);
        windowInput.setGravity(Gravity.CENTER);
        windowInput.setTextColor(0xFFFFFFFF);
        windowInput.setHintTextColor(0x889AA8B8);
        windowInput.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        windowInput.setTextSize(16);
        windowInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        windowInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
        LinearLayout.LayoutParams windowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        windowParams.topMargin = dp(4);
        windowParams.bottomMargin = dp(10);
        content.addView(windowInput, windowParams);

        TextView deviceAuth = makeCenteredDialogText("", 22, 0xFF4AE283);
        deviceAuth.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        content.addView(deviceAuth, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView globalAuth = makeCenteredDialogText("", 22, 0xFFFFC857);
        globalAuth.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        LinearLayout.LayoutParams globalParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        globalParams.topMargin = dp(8);
        content.addView(globalAuth, globalParams);

        TextView remainText = makeCenteredDialogText("", 14, 0xFFEAF0F4);
        LinearLayout.LayoutParams remainParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        remainParams.topMargin = dp(8);
        content.addView(remainText, remainParams);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams buttonsParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(42));
        buttonsParams.topMargin = dp(14);
        content.addView(buttons, buttonsParams);

        TextView refreshCode = makeToolChromeButton("新通用码");
        TextView copyDevice = makeToolChromeButton("复制设备");
        TextView copyGlobal = makeToolChromeButton("复制通用");
        TextView close = makeToolChromeButton("关闭");
        buttons.addView(refreshCode, debugAuthButtonParams());
        buttons.addView(copyDevice, debugAuthButtonParams());
        buttons.addView(copyGlobal, debugAuthButtonParams());
        buttons.addView(close, debugAuthButtonParams());

        final AlertDialog[] dialogHolder = new AlertDialog[1];
        final String[] latestDeviceCode = new String[]{""};
        final String[] latestDeviceAuth = new String[]{""};
        final String[] latestGlobalAuth = new String[]{""};
        final long[] manualSlot = new long[]{-1L};
        final int[] selectedVersionIndex = new int[]{0};
        final TextView[] versionButtons = new TextView[DEBUG_AUTH_VERSIONS.length];
        final Runnable[] ticker = new Runnable[1];
        Runnable updateVersionButtons = () -> {
            for (int i = 0; i < versionButtons.length; i++) {
                styleDebugAuthVersionButton(versionButtons[i], i == selectedVersionIndex[0]);
            }
        };
        Runnable refresh = () -> {
            long now = System.currentTimeMillis();
            DebugAuthVersion version = DEBUG_AUTH_VERSIONS[selectedVersionIndex[0]];
            int windowMinutes = parseAuthWindowMinutes(windowInput.getText());
            long windowMs = authWindowMsForMinutes(windowMinutes);
            long currentSlot = Math.max(0L, now / windowMs);
            if (manualSlot[0] >= 0L && manualSlot[0] < currentSlot) {
                manualSlot[0] = -1L;
            }
            long slot = manualSlot[0] >= 0L ? manualSlot[0] : currentSlot;
            long slotEnd = (slot + 1L) * windowMs;
            long slotTime = now;
            latestDeviceCode[0] = normalizeReleaseDeviceCode(deviceInput.getText().toString());
            latestDeviceAuth[0] = generateReleaseAuthCode(true, slotTime, latestDeviceCode[0], version);
            latestGlobalAuth[0] = generateWindowedGlobalReleaseAuthCodeForSlot(
                    slot, windowMinutes, version.versionCode);
            deviceAuth.setText("设备授权码  " + latestDeviceAuth[0]
                    + (version.devicePermanent ? "  永久" : ""));
            globalAuth.setText("通用授权码  " + latestGlobalAuth[0]);
            long remain = Math.max(0L, slotEnd - now);
            String windowLabelText = slot > currentSlot ? "新通用码窗口" : "通用码当前窗口";
            remainText.setText(version.label + " · " + windowLabelText + " · "
                    + windowMinutes + "分钟 · 剩余 " + (remain / 1000L) + " 秒");
        };
        for (int i = 0; i < DEBUG_AUTH_VERSIONS.length; i++) {
            final int index = i;
            TextView versionButton = makeToolChromeButton(DEBUG_AUTH_VERSIONS[i].label);
            versionButtons[i] = versionButton;
            versionButton.setOnClickListener(v -> {
                selectedVersionIndex[0] = index;
                manualSlot[0] = -1L;
                updateVersionButtons.run();
                refresh.run();
            });
            versionRow.addView(versionButton, debugAuthButtonParams());
        }
        updateVersionButtons.run();
        ticker[0] = () -> {
            refresh.run();
            handler.postDelayed(ticker[0], 1000L);
        };
        deviceInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                refresh.run();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        windowInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                manualSlot[0] = -1L;
                refresh.run();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        refreshCode.setOnClickListener(v -> {
            long now = System.currentTimeMillis();
            int windowMinutes = parseAuthWindowMinutes(windowInput.getText());
            long currentSlot = Math.max(0L, now / authWindowMsForMinutes(windowMinutes));
            long baseSlot = manualSlot[0] >= 0L ? Math.max(manualSlot[0], currentSlot) : currentSlot;
            manualSlot[0] = baseSlot + 1L;
            refresh.run();
        });
        copyDevice.setOnClickListener(v -> copyToClipboard("设备授权码", latestDeviceAuth[0]));
        copyGlobal.setOnClickListener(v -> copyToClipboard("通用授权码", latestGlobalAuth[0]));
        close.setOnClickListener(v -> {
            if (dialogHolder[0] != null) dialogHolder[0].dismiss();
        });

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setCustomTitle(titleView)
                .setView(content)
                .create();
        dialogHolder[0] = dialog;
        dialog.setOnDismissListener(d -> handler.removeCallbacks(ticker[0]));
        dialog.show();
        refresh.run();
        handler.postDelayed(ticker[0], 1000L);
    }

    private void styleDebugAuthVersionButton(TextView button, boolean selected) {
        if (button == null) return;
        button.setTextColor(selected ? 0xFF05080A : 0xFF4AE283);
        button.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        button.setBackgroundColor(selected ? 0xFF4AE283 : 0x3322D46B);
    }

    private TextView makeCenteredDialogText(String text, int sizeSp, int color) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER);
        view.setIncludeFontPadding(false);
        view.setPadding(0, dp(4), 0, dp(4));
        return view;
    }

    private LinearLayout.LayoutParams debugAuthButtonParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(36), 1f);
        params.leftMargin = dp(3);
        params.rightMargin = dp(3);
        return params;
    }

    private int parseAuthWindowMinutes(CharSequence value) {
        int minutes = AUTH_GLOBAL_DEFAULT_WINDOW_MINUTES;
        if (value != null) {
            String raw = value.toString().replaceAll("[^0-9]", "");
            if (!raw.isEmpty()) {
                try {
                    minutes = Integer.parseInt(raw);
                } catch (NumberFormatException ignored) {
                    minutes = AUTH_GLOBAL_DEFAULT_WINDOW_MINUTES;
                }
            }
        }
        return clampAuthWindowMinutes(minutes);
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
        appendDebugLog("export debug log requested");
        appendBasicLog("导出日志请求");
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TITLE, (isDebugBuild() ? "bbk-debug-" : "6502-basic-")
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
        appendBasicLog("导出日志到用户选择位置");
        try (InputStream in = new FileInputStream(activeLogFile());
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
        File logFile = activeLogFile();
        try {
            File parent = logFile.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                throw new IllegalStateException("无法创建日志目录。");
            }
            try (FileOutputStream out = new FileOutputStream(logFile, false)) {
                String line = debugTimestamp() + " APP " + activeLogLabel() + " cleared\n";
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

    private void captureScreenRecordingAudio(short[] samples, int offset, int count, int sampleRate) {
        ScreenRecorder recorder = screenRecorder;
        if (recorder != null && recorder.isRecording()) {
            recorder.captureAudio(samples, offset, count, sampleRate);
        }
    }

    private boolean supportsVirtualPrinter() {
        return currentDevice.machine == MACHINE_BBK;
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
                virtualPrinter = new VirtualPrinter();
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
        setPrinterPreviewUiActive(active);
    }

    private void clearPrinterPreview() {
        if (emulatorView != null) {
            emulatorView.clearPrinterPreview();
        }
        setPrinterPreviewUiActive(false);
    }

    private void setPrinterPreviewUiActive(boolean active) {
        if (gamepadView != null) {
            gamepadView.setPrinterPreviewActive(active);
        }
        if (gamepadView == null || currentDevice.machine != MACHINE_BBK || isLandscapeMode()) {
            return;
        }
        ViewGroup.LayoutParams params = gamepadView.getLayoutParams();
        if (params == null) return;
        int targetHeight = active ? dp(246) : dp(310);
        if (params.height != targetHeight) {
            params.height = targetHeight;
            gamepadView.setLayoutParams(params);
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

    private void setCurrentImageLoading(boolean loading) {
        if (currentImageLabel != null) {
            currentImageLabel.setLoading(loading);
        }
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
        if (machine == MACHINE_BBK5980) return BBK5980_PROFILE;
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
        boolean bbk5980 = ensureDir(new File(root, BBK5980_PROFILE.userFolder));
        boolean nsf = ensureDir(new File(root, APU_NSF_USER_FOLDER));
        boolean screenshot = ensureDir(new File(root, SCREENSHOT_DIR));
        boolean recording = ensureDir(new File(root, SCREEN_RECORDING_DIR));
        boolean print = ensureDir(new File(root, PRINT_DIR));
        boolean eightBitMedia = ensureDir(new File(root, EIGHT_BIT_MEDIA_DIR));
        boolean apuExport = ensureDir(new File(root, APU_EXPORT_DIR));
        boolean lpcLab = ensureDir(new File(root, LPC_LAB_DIR));
        boolean userCustom = ensureDir(new File(root, USER_CUSTOM_IMAGE_FOLDER));
        appendDebugLog("ensure user image dirs: root=" + root.getAbsolutePath()
                + " publicAccess=" + hasPublicStorageAccess()
                + " BBK=" + bbk + " SB2K=" + sb2k + " YX=" + yx + " YX-VCD=" + yxVcd
                + " BBK5980=" + bbk5980
                + " NSF=" + nsf + " screenshot=" + screenshot
                + " recording=" + recording + " print=" + print
                + " 8bit=" + eightBitMedia + " WAV=" + apuExport
                + " LPC Lab=" + lpcLab
                + " USERIMG=" + userCustom);
        appendBasicLog("目录检查: publicAccess=" + hasPublicStorageAccess()
                + " root=" + sanitizeLogText(root.getAbsolutePath(), 120));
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
                    .setMessage("为了自动创建 /sdcard/6502-Emulator/BBK、SB2K、YX、YX-VCD、BBK5980、NSF、WAV、LPC Lab、USERIMG、screenshot、screen recording、Print，并让导入镜像、画面、音频导出、LPC 导出和打印文件保存进入对应目录，需要授予“管理所有文件”权限。")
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

    private File bbkCustomImageDir() {
        File dir = new File(userImageRoot(), USER_CUSTOM_IMAGE_FOLDER);
        ensureDir(dir);
        return dir;
    }

    private boolean isBbkCustomImageFile(File file) {
        if (file == null) return false;
        String key = userImageKey(file);
        String rootKey = userImageKey(bbkCustomImageDir());
        return key.equals(rootKey) || key.startsWith(rootKey + File.separator);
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
        int oldMask = joypadMask;
        joypadMask = (panelJoypadMask | hardwareJoypadMask) & 0xFF;
        nativeSetJoypad(0, joypadMask);
        if (oldMask != joypadMask) {
            appendDebugLog(String.format(Locale.US,
                    "joypad mask=%02X old=%02X panel=%02X hardware=%02X mode=%d",
                    joypadMask, oldMask, panelJoypadMask & 0xFF,
                    hardwareJoypadMask & 0xFF, inputMode));
        }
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
        applyInputMode((inputMode + 1) % 3);
    }

    private void applyInputMode(int newMode) {
        inputMode = newMode;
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
            mouseFrictionDistance = 0f;
            nativeSetMouse(0, 0, 0);
        }
    }

    private boolean handleEscButtonTouch(View view, MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            view.setPressed(true);
            nativeSetKey(0x29, true);
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            nativeSetKey(0x29, false);
            view.setPressed(false);
            return true;
        }
        return true;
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
        mouseFrictionDistance = 0f;
        lastMouseFrictionHapticMs = 0L;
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
        final boolean bbk5980Mode = currentDevice.machine == MACHINE_BBK5980;
        emulationThread = new Thread(() -> {
            if (sb2kMode) {
                Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY);
            }
            long nextFrame = System.nanoTime();
            long nextBbk5980DiagAt = SystemClock.uptimeMillis() + 1000L;
            int bbk5980DiagFrames = 0;
            while (running) {
                if (nativeIsLoaded()) {
                    nativeStepFrame();
                    if (bbk5980Mode && isDebugBuild()) {
                        bbk5980DiagFrames++;
                        long now = SystemClock.uptimeMillis();
                        if (now >= nextBbk5980DiagAt) {
                            appendBbk5980DebugLog("step frames=" + bbk5980DiagFrames
                                    + " loaded=" + nativeIsLoaded()
                                    + " image=" + currentImageName);
                            bbk5980DiagFrames = 0;
                            nextBbk5980DiagAt = now + 1000L;
                        }
                    }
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
            mouseFrictionDistance = 0f;
            lastMouseFrictionHapticMs = 0L;
            mouseTapCandidate = action == MotionEvent.ACTION_DOWN && mouseButtons == 0
                    && SystemClock.uptimeMillis() >= mouseClickSuppressUntilMs;
            // Moving the pointer must not imply a click; mouse buttons are handled separately.
            nativeSetMouse(mouseButtons, 0, 0);
            return true;
        }
        if (action == MotionEvent.ACTION_MOVE && mouseTracking) {
            float x = event.getX(0);
            float y = event.getY(0);
            float rawStep = Math.abs(x - lastMouseX) + Math.abs(y - lastMouseY);
            int dx = Math.round((x - lastMouseX) * sensitivity);
            int dy = Math.round((y - lastMouseY) * sensitivity);
            lastMouseX = x;
            lastMouseY = y;
            float tapSlop = dp(8);
            if (Math.abs(x - mouseDownX) > tapSlop || Math.abs(y - mouseDownY) > tapSlop) {
                mouseTapCandidate = false;
            }
            nativeSetMouse(mouseButtons, dx, dy);
            emitMouseFrictionHaptic(rawStep, Math.abs(dx) + Math.abs(dy));
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP
                || action == MotionEvent.ACTION_CANCEL) {
            boolean tapClick = action == MotionEvent.ACTION_UP && mouseTapCandidate && mouseButtons == 0;
            mouseTracking = false;
            mouseTapCandidate = false;
            mouseFrictionDistance = 0f;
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

    private void emitMouseFrictionHaptic(float rawStep, float scaledDistance) {
        float distance = Math.max(scaledDistance, rawStep);
        if (distance <= 0.5f) return;
        mouseFrictionDistance += distance;
        long now = SystemClock.uptimeMillis();
        if (mouseFrictionDistance < dp(18) || now - lastMouseFrictionHapticMs < 85L) {
            return;
        }
        View target = gamepadView != null ? gamepadView : emulatorView;
        if (target != null) {
            target.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
        mouseFrictionDistance = 0f;
        lastMouseFrictionHapticMs = now;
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
        if (isBbk5980Device()) return BBK5980_KEYS;
        if (isYuxingDevice(currentDevice)) return YUXING_KEYS;
        return currentDevice.machine == MACHINE_SB2K ? SB2K_KEYS : BBK_KEYS;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private boolean isLandscapeMode() {
        return getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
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
        private static final int BBK5980_AUDIO_CHUNK_SAMPLES = 240;
        private final MainActivity activity;
        private final int sampleRate = nativeAudioSampleRate();
        private final boolean stableSb2kMode;
        private final boolean bbk5980Mode;
        private final short[] apuBuffer = new short[AUDIO_CHUNK_SAMPLES];
        private final short[] speechBuffer = new short[AUDIO_CHUNK_SAMPLES];
        private final short[] dacBuffer = new short[AUDIO_CHUNK_SAMPLES];
        private final short[] mixBuffer = new short[AUDIO_CHUNK_SAMPLES];
        private final AudioTrack audioTrack;
        private Thread thread;
        private volatile boolean active;
        private boolean writeErrorLogged;

        AudioOutput(MainActivity activity, int machine) {
            this.activity = activity;
            stableSb2kMode = machine == MACHINE_SB2K;
            bbk5980Mode = machine == MACHINE_BBK5980;
            int min = AudioTrack.getMinBufferSize(sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT);
            int targetBytes = bbk5980Mode
                    ? BBK5980_AUDIO_CHUNK_SAMPLES * 4 * 2
                    : sampleRate / 5 * 2;
            int bufferBytes = Math.max(min, targetBytes);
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
            try {
                if (stableSb2kMode) {
                    Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
                    runStableSb2k();
                    return;
                }
                runLegacy();
            } catch (RuntimeException e) {
                activity.appendBasicLog("主模拟器音频线程异常: "
                        + e.getClass().getSimpleName() + " "
                        + activity.sanitizeLogText(e.getMessage(), 120));
                throw e;
            }
        }

        private void runLegacy() {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
            int chunkSamples = bbk5980Mode ? BBK5980_AUDIO_CHUNK_SAMPLES : AUDIO_CHUNK_SAMPLES;
            while (active) {
                int apu = nativeReadAudio(AUDIO_SOURCE_APU, apuBuffer, chunkSamples);
                int speech = nativeReadAudio(AUDIO_SOURCE_LPC, speechBuffer, chunkSamples);
                int samples = Math.max(apu, speech);
                if (samples > 0) {
                    mix(apu, speech, samples);
                    writeFully(audioTrack, mixBuffer, samples);
                    continue;
                }
                try {
                    Thread.sleep(bbk5980Mode ? 1 : 3);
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
            if (sampleCount > 0) {
                activity.captureScreenRecordingAudio(buffer, 0, sampleCount, sampleRate);
            }
            int offset = 0;
            while (active && offset < sampleCount) {
                int wrote = track.write(buffer, offset, sampleCount - offset,
                        AudioTrack.WRITE_BLOCKING);
                if (wrote <= 0) {
                    if (!writeErrorLogged) {
                        writeErrorLogged = true;
                        activity.appendBasicLog("主模拟器音频写入异常: wrote=" + wrote
                                + " stableSb2k=" + stableSb2kMode);
                    }
                    return;
                }
                offset += wrote;
            }
        }

        private AudioTrack buildTrack(int bufferBytes) {
            AudioTrack.Builder builder = new AudioTrack.Builder()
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
                    .setBufferSizeInBytes(bufferBytes);
            if (bbk5980Mode && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY);
            }
            return builder.build();
        }
    }

    private final class NsfAudioOutput implements Runnable {
        private static final int AUDIO_CHUNK_SAMPLES = 240;
        private final int sampleRate = nativeNsfSampleRate();
        private final short[] buffer = new short[AUDIO_CHUNK_SAMPLES];
        private final AudioTrack audioTrack;
        private Thread thread;
        private volatile boolean active;
        private boolean writeErrorLogged;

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
            try {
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
            } catch (RuntimeException e) {
                appendBasicLog("APU NSF 音频线程异常: "
                        + e.getClass().getSimpleName() + " "
                        + sanitizeLogText(e.getMessage(), 120));
                throw e;
            }
        }

        private void writeFully(int sampleCount) {
            int offset = 0;
            while (active && offset < sampleCount) {
                int wrote = audioTrack.write(buffer, offset, sampleCount - offset,
                        AudioTrack.WRITE_BLOCKING);
                if (wrote <= 0) {
                    if (!writeErrorLogged) {
                        writeErrorLogged = true;
                        appendBasicLog("APU NSF 音频写入异常: wrote=" + wrote);
                    }
                    return;
                }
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

    private final class RetroLcdTextView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint sourcePaint = new TextPaint();
        private final RectF rect = new RectF();
        private String textValue = "";
        private int textColor = 0xFF4AE283;
        private int textSizeDp = 10;
        private int gravity = Gravity.CENTER;
        private boolean bold;
        private boolean framed = true;

        RetroLcdTextView(Activity activity) {
            super(activity);
            sourcePaint.setAntiAlias(false);
            sourcePaint.setTypeface(Typeface.MONOSPACE);
            setWillNotDraw(false);
        }

        void setText(String text) {
            textValue = text == null ? "" : text;
            invalidate();
        }

        void setPixelTextColor(int color) {
            textColor = color;
            invalidate();
        }

        void setPixelTextSizeDp(int sizeDp) {
            textSizeDp = Math.max(6, sizeDp);
            invalidate();
        }

        void setPixelBold(boolean value) {
            bold = value;
            sourcePaint.setFakeBoldText(value);
            invalidate();
        }

        void setGravity(int value) {
            gravity = value;
            invalidate();
        }

        void setFramed(boolean value) {
            framed = value;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int width = getWidth();
            int height = getHeight();
            if (width <= 0 || height <= 0) return;

            float inset = framed ? dp(2) : 0f;
            rect.set(inset, inset, width - inset, height - inset);
            if (framed) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(isPressed() ? 0x3300FF66 : 0x1D00FF66);
                canvas.drawRect(rect, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(1f, dp(1)));
                paint.setColor(isPressed() ? 0xAA4AE283 : 0x6635C46E);
                canvas.drawRect(rect, paint);
            }

            sourcePaint.setTextSize(dp(textSizeDp));
            sourcePaint.setFakeBoldText(bold);
            sourcePaint.setColor(Color.WHITE);
            int sampleStep = 2;
            float pixelStep = Math.max(1.8f, Math.min(3.6f, height / (framed ? 16f : 11f)));
            float dot = Math.max(1.2f, pixelStep * 0.68f);
            float available = Math.max(1f, width - dp(framed ? 18 : 4));
            float sourceLimit = Math.max(1f, available * sampleStep / pixelStep);
            CharSequence display = TextUtils.ellipsize(textValue, sourcePaint, sourceLimit,
                    TextUtils.TruncateAt.END);

            Paint.FontMetrics fm = sourcePaint.getFontMetrics();
            int bitmapWidth = Math.max(1,
                    (int) Math.ceil(sourcePaint.measureText(display.toString())) + 4);
            int bitmapHeight = Math.max(1, (int) Math.ceil(fm.descent - fm.ascent) + 4);
            Bitmap bitmap = Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888);
            Canvas buffer = new Canvas(bitmap);
            buffer.drawText(display.toString(), 2, 2 - fm.ascent, sourcePaint);

            float drawnWidth = ((bitmapWidth + sampleStep - 1) / (float) sampleStep) * pixelStep;
            float drawnHeight = ((bitmapHeight + sampleStep - 1) / (float) sampleStep) * pixelStep;
            float left = dp(framed ? 9 : 2);
            int horizontal = gravity & Gravity.HORIZONTAL_GRAVITY_MASK;
            if (horizontal == Gravity.CENTER_HORIZONTAL || gravity == Gravity.CENTER) {
                left = (width - drawnWidth) * 0.5f;
            } else if (horizontal == Gravity.RIGHT) {
                left = width - drawnWidth - dp(framed ? 9 : 2);
            }
            float top = (height - drawnHeight) * 0.5f;

            paint.setStyle(Paint.Style.FILL);
            for (int y = 0; y < bitmapHeight; y += sampleStep) {
                for (int x = 0; x < bitmapWidth; x += sampleStep) {
                    if ((bitmap.getPixel(x, y) >>> 24) < 24) continue;
                    float dx = left + (x / (float) sampleStep) * pixelStep;
                    float dy = top + (y / (float) sampleStep) * pixelStep;
                    paint.setColor((textColor & 0x00FFFFFF) | 0x55000000);
                    canvas.drawRect(dx - 0.5f, dy - 0.5f,
                            dx + dot + 0.5f, dy + dot + 0.5f, paint);
                    paint.setColor(textColor);
                    canvas.drawRect(dx, dy, dx + dot, dy + dot, paint);
                }
            }
            bitmap.recycle();
        }
    }

    private static final class LcdGlyph {
        final String[] rows;
        final int width;
        final int height;

        LcdGlyph(int width, String... rows) {
            this.rows = rows == null ? new String[0] : rows;
            int max = Math.max(0, width);
            for (String row : this.rows) {
                if (row != null) max = Math.max(max, row.length());
            }
            this.width = max;
            this.height = this.rows.length;
        }

        boolean lit(int row, int col) {
            if (row < 0 || row >= rows.length) return false;
            String line = rows[row];
            if (line == null || col < 0 || col >= line.length()) return false;
            char ch = line.charAt(col);
            return ch != '.' && ch != '0' && ch != ' ';
        }
    }

    private static final class RetroLcdGlyphTextView extends View {
        private final Paint dotPaint = new Paint();
        private final HashMap<Character, LcdGlyph> glyphCache = new HashMap<>();
        private String textValue = "";
        private int textColor = 0xFF4AE283;
        private int gravity = Gravity.LEFT | Gravity.CENTER_VERTICAL;
        private float cellDp = 2.5f;

        RetroLcdGlyphTextView(Activity activity) {
            super(activity);
            dotPaint.setAntiAlias(false);
            dotPaint.setStyle(Paint.Style.FILL);
            setWillNotDraw(false);
        }

        void setText(String text) {
            textValue = text == null ? "" : text;
            requestLayout();
            invalidate();
        }

        void setPixelTextColor(int color) {
            textColor = color;
            invalidate();
        }

        void setGravity(int value) {
            gravity = value;
            invalidate();
        }

        void setCellDp(float value) {
            cellDp = Math.max(1.6f, value);
            requestLayout();
            invalidate();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int width = MeasureSpec.getSize(widthMeasureSpec);
            if (width <= 0) width = getResources().getDisplayMetrics().widthPixels;
            float pitch = cellPitch();
            int desired = Math.round(12f * pitch) + getPaddingTop() + getPaddingBottom();
            desired = Math.max(desired, Math.round(32f * getResources().getDisplayMetrics().density));
            setMeasuredDimension(resolveSize(width, widthMeasureSpec),
                    resolveSize(desired, heightMeasureSpec));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            String raw = textValue == null ? "" : textValue;
            if (raw.isEmpty()) return;
            int width = getWidth();
            int height = getHeight();
            if (width <= 0 || height <= 0) return;

            int totalCols = totalGlyphColumns(raw);
            int maxRows = maxGlyphRows(raw);
            if (totalCols <= 0 || maxRows <= 0) return;
            float available = Math.max(1f, width - getPaddingLeft() - getPaddingRight());
            float pitch = Math.min(cellPitch(), available / totalCols);
            pitch = Math.max(1f, pitch);
            float dot = Math.max(1f, pitch * 0.70f);
            float inset = (pitch - dot) * 0.5f;
            float drawnWidth = totalCols * pitch;
            float drawnHeight = maxRows * pitch;
            float left = getPaddingLeft();
            float top = getPaddingTop();
            int horizontal = gravity & Gravity.HORIZONTAL_GRAVITY_MASK;
            int vertical = gravity & Gravity.VERTICAL_GRAVITY_MASK;
            if (horizontal == Gravity.CENTER_HORIZONTAL || gravity == Gravity.CENTER) {
                left += (available - drawnWidth) * 0.5f;
            } else if (horizontal == Gravity.RIGHT) {
                left += available - drawnWidth;
            }
            float verticalAvailable = Math.max(1f, height - getPaddingTop() - getPaddingBottom());
            if (vertical == Gravity.CENTER_VERTICAL || gravity == Gravity.CENTER) {
                top += (verticalAvailable - drawnHeight) * 0.5f;
            } else if (vertical == Gravity.BOTTOM) {
                top += verticalAvailable - drawnHeight;
            }

            int dimColor = (textColor & 0x00FFFFFF) | 0x16000000;
            int shadowColor = (textColor & 0x00FFFFFF) | 0x5A000000;
            float cursor = left;
            for (int i = 0; i < raw.length(); i++) {
                LcdGlyph glyph = glyphFor(raw.charAt(i));
                float glyphTop = top + (maxRows - glyph.height) * pitch * 0.5f;
                drawGlyph(canvas, glyph, cursor, glyphTop, pitch, dot, inset,
                        dimColor, shadowColor);
                cursor += (glyph.width + 1) * pitch;
            }
        }

        private float cellPitch() {
            return cellDp * getResources().getDisplayMetrics().density;
        }

        private int totalGlyphColumns(String text) {
            int cols = 0;
            for (int i = 0; i < text.length(); i++) {
                LcdGlyph glyph = glyphFor(text.charAt(i));
                cols += glyph.width;
                if (i < text.length() - 1) cols += 1;
            }
            return cols;
        }

        private int maxGlyphRows(String text) {
            int rows = 0;
            for (int i = 0; i < text.length(); i++) {
                rows = Math.max(rows, glyphFor(text.charAt(i)).height);
            }
            return rows;
        }

        private void drawGlyph(Canvas canvas, LcdGlyph glyph, float left, float top,
                               float pitch, float dot, float inset,
                               int dimColor, int shadowColor) {
            if (glyph == null || glyph.width <= 0 || glyph.height <= 0) return;
            for (int y = 0; y < glyph.height; y++) {
                for (int x = 0; x < glyph.width; x++) {
                    float dx = left + x * pitch + inset;
                    float dy = top + y * pitch + inset;
                    dotPaint.setColor(dimColor);
                    canvas.drawRect(dx, dy, dx + dot, dy + dot, dotPaint);
                    if (!glyph.lit(y, x)) continue;
                    dotPaint.setColor(shadowColor);
                    canvas.drawRect(dx + 0.6f, dy + 0.6f,
                            dx + dot + 0.6f, dy + dot + 0.6f, dotPaint);
                    dotPaint.setColor(textColor);
                    canvas.drawRect(dx, dy, dx + dot, dy + dot, dotPaint);
                }
            }
        }

        private LcdGlyph glyphFor(char raw) {
            char ch = Character.toUpperCase(raw);
            LcdGlyph cached = glyphCache.get(ch);
            if (cached != null) return cached;
            LcdGlyph glyph = createGlyph(ch);
            glyphCache.put(ch, glyph);
            return glyph;
        }

        private LcdGlyph createGlyph(char ch) {
            switch (ch) {
                case ' ': return new LcdGlyph(3);
                case '.': return glyph(".....", ".....", ".....", ".....", ".....", ".11..", ".11..");
                case '-': return glyph(".....", ".....", ".....", "11111", ".....", ".....", ".....");
                case '0': return glyph(".111.", "1...1", "1..11", "1.1.1", "11..1", "1...1", ".111.");
                case '1': return glyph("..1..", ".11..", "..1..", "..1..", "..1..", "..1..", ".111.");
                case '2': return glyph(".111.", "1...1", "....1", "...1.", "..1..", ".1...", "11111");
                case '3': return glyph("1111.", "....1", "...1.", "..11.", "....1", "1...1", ".111.");
                case '4': return glyph("...1.", "..11.", ".1.1.", "1..1.", "11111", "...1.", "...1.");
                case '5': return glyph("11111", "1....", "1111.", "....1", "....1", "1...1", ".111.");
                case '6': return glyph(".111.", "1....", "1....", "1111.", "1...1", "1...1", ".111.");
                case '7': return glyph("11111", "....1", "...1.", "..1..", ".1...", ".1...", ".1...");
                case '8': return glyph(".111.", "1...1", "1...1", ".111.", "1...1", "1...1", ".111.");
                case '9': return glyph(".111.", "1...1", "1...1", ".1111", "....1", "....1", ".111.");
                case 'A': return glyph(".111.", "1...1", "1...1", "11111", "1...1", "1...1", "1...1");
                case 'B': return glyph("1111.", "1...1", "1...1", "1111.", "1...1", "1...1", "1111.");
                case 'C': return glyph(".1111", "1....", "1....", "1....", "1....", "1....", ".1111");
                case 'D': return glyph("1111.", "1...1", "1...1", "1...1", "1...1", "1...1", "1111.");
                case 'E': return glyph("11111", "1....", "1....", "1111.", "1....", "1....", "11111");
                case 'F': return glyph("11111", "1....", "1....", "1111.", "1....", "1....", "1....");
                case 'G': return glyph(".1111", "1....", "1....", "1.111", "1...1", "1...1", ".1111");
                case 'H': return glyph("1...1", "1...1", "1...1", "11111", "1...1", "1...1", "1...1");
                case 'I': return glyph("11111", "..1..", "..1..", "..1..", "..1..", "..1..", "11111");
                case 'J': return glyph("..111", "...1.", "...1.", "...1.", "...1.", "1..1.", ".11..");
                case 'K': return glyph("1...1", "1..1.", "1.1..", "11...", "1.1..", "1..1.", "1...1");
                case 'L': return glyph("1....", "1....", "1....", "1....", "1....", "1....", "11111");
                case 'M': return glyph("1...1", "11.11", "1.1.1", "1...1", "1...1", "1...1", "1...1");
                case 'N': return glyph("1...1", "11..1", "1.1.1", "1..11", "1...1", "1...1", "1...1");
                case 'O': return glyph(".111.", "1...1", "1...1", "1...1", "1...1", "1...1", ".111.");
                case 'P': return glyph("1111.", "1...1", "1...1", "1111.", "1....", "1....", "1....");
                case 'Q': return glyph(".111.", "1...1", "1...1", "1...1", "1.1.1", "1..1.", ".11.1");
                case 'R': return glyph("1111.", "1...1", "1...1", "1111.", "1.1..", "1..1.", "1...1");
                case 'S': return glyph(".1111", "1....", "1....", ".111.", "....1", "....1", "1111.");
                case 'T': return glyph("11111", "..1..", "..1..", "..1..", "..1..", "..1..", "..1..");
                case 'U': return glyph("1...1", "1...1", "1...1", "1...1", "1...1", "1...1", ".111.");
                case 'V': return glyph("1...1", "1...1", "1...1", "1...1", ".1.1.", ".1.1.", "..1..");
                case 'W': return glyph("1...1", "1...1", "1...1", "1.1.1", "1.1.1", "11.11", "1...1");
                case 'X': return glyph("1...1", ".1.1.", "..1..", "..1..", "..1..", ".1.1.", "1...1");
                case 'Y': return glyph("1...1", ".1.1.", "..1..", "..1..", "..1..", "..1..", "..1..");
                case 'Z': return glyph("11111", "....1", "...1.", "..1..", ".1...", "1....", "11111");
                case '影': return glyph(
                        "11110..10100",
                        "10010..10010",
                        "11110..10001",
                        "10010..11100",
                        "11110..10100",
                        "..100..10010",
                        "111110.10001",
                        "..100.......",
                        ".1110..10100",
                        "10001...1010",
                        "11110....101",
                        "............");
                case '像': return glyph(
                        ".10..111100",
                        ".10..100100",
                        "100.111110",
                        "100...10100",
                        "100..111100",
                        "1010.101000",
                        "10100111110",
                        ".10..101000",
                        ".10.1111000",
                        ".10..101100",
                        ".10.1000100",
                        "............");
                case '工': return glyph(
                        "111111111111",
                        ".....11.....",
                        ".....11.....",
                        ".....11.....",
                        ".....11.....",
                        ".....11.....",
                        ".....11.....",
                        ".....11.....",
                        ".....11.....",
                        ".....11.....",
                        "111111111111",
                        "............");
                case '坊': return glyph(
                        ".10...100...",
                        ".10.1111110.",
                        "111...100...",
                        ".10...100...",
                        ".10.111110..",
                        ".10.100010..",
                        ".10.100010..",
                        ".10.100010..",
                        ".111100010..",
                        ".10.100100..",
                        "....101000..",
                        "....110000..");
                case '图': return glyph(
                        "111111111111",
                        "100000000001",
                        "101111111101",
                        "101000001101",
                        "101001011101",
                        "101000111101",
                        "101001011101",
                        "101010001101",
                        "101111111101",
                        "100000000001",
                        "111111111111",
                        "............");
                case '片': return glyph(
                        "..111111110.",
                        "..10........",
                        "..10........",
                        "111111110...",
                        "..10..10....",
                        "..10..10....",
                        "..111110....",
                        "..10..10....",
                        "..10..10....",
                        "..10..10....",
                        ".010..10....",
                        "1000..10....");
                case '浏': return glyph(
                        "1...1..1..1.",
                        ".1..1..1..1.",
                        "..1.11111.1.",
                        "1.....1...1.",
                        ".1...1.1..1.",
                        "..1.1...1.1.",
                        "...1..1...1.",
                        "..1.1.1...1.",
                        ".1.1...1.1.",
                        "1.........1.",
                        ".....1....1.",
                        ".....1....1.");
                case '览': return glyph(
                        "101010101010",
                        "101010101010",
                        "111111111110",
                        "...100100...",
                        "111111111100",
                        "100000000100",
                        "111111111100",
                        "....1100....",
                        ".111111110..",
                        "100100100100",
                        "100100100100",
                        "111000111000");
                case '器': return glyph(
                        "11110..11110",
                        "10010..10010",
                        "11110..11110",
                        "....1111....",
                        "111111111111",
                        "....1111....",
                        "11110..11110",
                        "10010..10010",
                        "11110..11110",
                        "...10..10...",
                        "..100..010..",
                        ".100....010.");
                default:
                    return glyph("11111", "1...1", "1.1.1", "1...1", "1.1.1", "1...1", "11111");
            }
        }

        private LcdGlyph glyph(String... rows) {
            return new LcdGlyph(0, rows);
        }
    }

    private final class RetroPixelTextView extends View {
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint sourcePaint = new TextPaint();
        private final ArrayList<String> lines = new ArrayList<>();
        private String textValue = "";
        private int textColor = 0xFF4AE283;
        private int textSizeDp = 10;
        private int gravity = Gravity.LEFT;
        private boolean bold;
        private float lineSpacingMultiplier = 1.15f;
        private int measuredForWidth = -1;

        RetroPixelTextView(Activity activity) {
            super(activity);
            sourcePaint.setAntiAlias(false);
            sourcePaint.setTypeface(Typeface.MONOSPACE);
            setWillNotDraw(false);
        }

        void setText(String text) {
            textValue = text == null ? "" : text;
            measuredForWidth = -1;
            requestLayout();
            invalidate();
        }

        void setPixelTextColor(int color) {
            textColor = color;
            invalidate();
        }

        void setPixelTextSizeDp(int sizeDp) {
            textSizeDp = Math.max(6, sizeDp);
            measuredForWidth = -1;
            requestLayout();
            invalidate();
        }

        void setPixelBold(boolean value) {
            bold = value;
            sourcePaint.setFakeBoldText(value);
            invalidate();
        }

        void setGravity(int value) {
            gravity = value;
            invalidate();
        }

        void setLineSpacingMultiplier(float value) {
            lineSpacingMultiplier = Math.max(1f, value);
            measuredForWidth = -1;
            requestLayout();
            invalidate();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int width = MeasureSpec.getSize(widthMeasureSpec);
            if (width <= 0) {
                width = getResources().getDisplayMetrics().widthPixels - dp(48);
            }
            updateRetroLines(width);
            int desiredHeight = Math.max(dp(12), Math.round(lines.size() * retroLineHeight()));
            desiredHeight += getPaddingTop() + getPaddingBottom();
            int height = resolveSize(desiredHeight, heightMeasureSpec);
            setMeasuredDimension(resolveSize(width, widthMeasureSpec), height);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int width = getWidth();
            if (width <= 0 || textValue.isEmpty()) return;
            updateRetroLines(width);
            sourcePaint.setTextSize(dp(textSizeDp));
            sourcePaint.setFakeBoldText(bold);
            Paint.FontMetrics fm = sourcePaint.getFontMetrics();
            float lineHeight = retroLineHeight();
            float y = getPaddingTop();
            float available = Math.max(1f, width - getPaddingLeft() - getPaddingRight());

            for (String line : lines) {
                drawRetroLine(canvas, line, available, getPaddingLeft(), y, fm);
                y += lineHeight;
                if (y > getHeight()) break;
            }
        }

        private void updateRetroLines(int width) {
            int available = Math.max(1, width - getPaddingLeft() - getPaddingRight());
            if (measuredForWidth == available) return;
            measuredForWidth = available;
            lines.clear();
            sourcePaint.setTextSize(dp(textSizeDp));
            sourcePaint.setFakeBoldText(bold);
            String[] paragraphs = textValue.split("\\n", -1);
            for (String paragraph : paragraphs) {
                wrapRetroParagraph(paragraph, available);
            }
            if (lines.isEmpty()) lines.add("");
        }

        private void wrapRetroParagraph(String paragraph, float available) {
            if (paragraph == null || paragraph.isEmpty()) {
                lines.add("");
                return;
            }
            StringBuilder line = new StringBuilder();
            for (int offset = 0; offset < paragraph.length(); ) {
                int codePoint = paragraph.codePointAt(offset);
                String piece = new String(Character.toChars(codePoint));
                String candidate = line.toString() + piece;
                if (line.length() > 0 && sourcePaint.measureText(candidate) > available) {
                    lines.add(line.toString());
                    line.setLength(0);
                }
                line.append(piece);
                offset += Character.charCount(codePoint);
            }
            lines.add(line.toString());
        }

        private float retroLineHeight() {
            sourcePaint.setTextSize(dp(textSizeDp));
            Paint.FontMetrics fm = sourcePaint.getFontMetrics();
            return Math.max(dp(textSizeDp + 3),
                    (fm.descent - fm.ascent + dp(3)) * lineSpacingMultiplier);
        }

        private void drawRetroLine(Canvas canvas, String line, float available,
                                   float baseLeft, float top, Paint.FontMetrics fm) {
            if (line == null) line = "";
            int bitmapWidth = Math.max(1, (int) Math.ceil(sourcePaint.measureText(line)) + 4);
            int bitmapHeight = Math.max(1, (int) Math.ceil(fm.descent - fm.ascent) + 4);
            Bitmap bitmap = Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888);
            Canvas buffer = new Canvas(bitmap);
            sourcePaint.setColor(Color.WHITE);
            buffer.drawText(line, 2, 2 - fm.ascent, sourcePaint);

            float drawnWidth = bitmapWidth;
            float left = baseLeft;
            int horizontal = gravity & Gravity.HORIZONTAL_GRAVITY_MASK;
            if (horizontal == Gravity.CENTER_HORIZONTAL || gravity == Gravity.CENTER) {
                left = baseLeft + (available - drawnWidth) * 0.5f;
            } else if (horizontal == Gravity.RIGHT) {
                left = baseLeft + available - drawnWidth;
            }
            float dot = Math.max(1f, dp(1));
            dotPaint.setStyle(Paint.Style.FILL);
            for (int y = 0; y < bitmapHeight; y += 2) {
                for (int x = 0; x < bitmapWidth; x += 2) {
                    if ((bitmap.getPixel(x, y) >>> 24) < 24) continue;
                    float dx = left + x;
                    float dy = top + y;
                    dotPaint.setColor((textColor & 0x00FFFFFF) | 0x55000000);
                    canvas.drawRect(dx - 0.5f, dy - 0.5f,
                            dx + dot + 0.5f, dy + dot + 0.5f, dotPaint);
                    dotPaint.setColor(textColor);
                    canvas.drawRect(dx, dy, dx + dot, dy + dot, dotPaint);
                }
            }
            bitmap.recycle();
        }
    }

    private final class ApuPixelStatusView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint pixelPaint = new TextPaint();
        private final RectF rect = new RectF();
        private String statusText = "IDLE";

        ApuPixelStatusView(Activity activity) {
            super(activity);
            pixelPaint.setAntiAlias(false);
            pixelPaint.setTypeface(Typeface.MONOSPACE);
            pixelPaint.setFakeBoldText(true);
            setWillNotDraw(false);
        }

        void setStatusText(String text) {
            statusText = text == null || text.isEmpty() ? "IDLE" : text;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int width = getWidth();
            int height = getHeight();
            if (width <= 0 || height <= 0) return;

            float windowWidth = Math.min(width, isLandscapeMode() ? dp(380) : dp(330));
            if (width < dp(360)) windowWidth = Math.max(dp(180), width - dp(12));
            windowWidth = Math.max(1f, Math.min(width, windowWidth));
            float windowLeft = (width - windowWidth) * 0.5f;
            float windowRight = windowLeft + windowWidth;

            float windowTop = height * 0.28f;
            rect.set(windowLeft, windowTop, windowRight, height);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x2200FF66);
            canvas.drawRect(rect, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1f, dp(1)));
            paint.setColor(0x6635C46E);
            canvas.drawRect(rect, paint);

            pixelPaint.setTextSize(dp(isLandscapeMode() ? 9 : 10));
            String raw = "[ " + statusText + " ]";
            float contentHeight = Math.max(1f, height - windowTop);
            float scale = Math.max(1.25f, Math.min(1.8f, contentHeight / (float) dp(15)));
            float sourceLimit = Math.max(1f, (windowWidth - dp(16)) / scale);
            CharSequence display = TextUtils.ellipsize(raw, pixelPaint, sourceLimit,
                    TextUtils.TruncateAt.END);

            Paint.FontMetrics fm = pixelPaint.getFontMetrics();
            int bitmapWidth = Math.max(1, (int) Math.ceil(pixelPaint.measureText(display.toString())) + 4);
            int bitmapHeight = Math.max(1, (int) Math.ceil(fm.descent - fm.ascent) + 4);
            Bitmap bitmap = Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888);
            Canvas buffer = new Canvas(bitmap);
            pixelPaint.setColor(Color.WHITE);
            buffer.drawText(display.toString(), 2, 2 - fm.ascent, pixelPaint);

            float dot = Math.max(1f, scale * 1.15f);
            float gapStep = scale * 2f;
            float drawnWidth = ((bitmapWidth + 1) / 2f) * gapStep;
            float drawnHeight = ((bitmapHeight + 1) / 2f) * gapStep;
            float left = windowLeft + (windowWidth - drawnWidth) * 0.5f;
            float top = windowTop + (contentHeight - drawnHeight) * 0.5f;

            paint.setStyle(Paint.Style.FILL);
            for (int y = 0; y < bitmapHeight; y += 2) {
                for (int x = 0; x < bitmapWidth; x += 2) {
                    if ((bitmap.getPixel(x, y) >>> 24) < 24) continue;
                    float dx = left + (x / 2f) * gapStep;
                    float dy = top + (y / 2f) * gapStep;
                    paint.setColor(0x554AE283);
                    canvas.drawRect(dx - 0.5f, dy - 0.5f,
                            dx + dot + 0.5f, dy + dot + 0.5f, paint);
                    paint.setColor(0xFF4AE283);
                    canvas.drawRect(dx, dy, dx + dot, dy + dot, paint);
                }
            }
            bitmap.recycle();
        }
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

            float available = Math.max(1f, width - dp(10));
            float preferred = isLandscapeMode() ? dp(360) : dp(320);
            float trackWidth = Math.min(available, preferred);
            if (width >= dp(96)) trackWidth = Math.max(dp(80), trackWidth);
            float left = (width - trackWidth) * 0.5f;
            float right = left + trackWidth;
            float radius = Math.max(1f, height * 0.5f);
            rect.set(left, 0, right, height);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x5522D46B);
            canvas.drawRoundRect(rect, radius, radius, paint);

            if (!active) return;
            float progress = (elapsedMs % APU_PROGRESS_LOOP_MS) / (float) APU_PROGRESS_LOOP_MS;
            float fill = Math.max(dp(10), trackWidth * progress);
            rect.set(left, 0, Math.min(right, left + fill), height);
            paint.setColor(0xFF4AE283);
            canvas.drawRoundRect(rect, radius, radius, paint);

            float pulse = 0.45f + 0.55f * ((elapsedMs % 1000L) / 1000f);
            float glowWidth = Math.min(right, left + fill + dp(18) * pulse);
            rect.set(Math.max(left, left + fill - dp(18)), 0, glowWidth, height);
            paint.setColor(0xAA35C7FF);
            canvas.drawRoundRect(rect, radius, radius, paint);
        }
    }

    private final class BbkImgMusicAudioOutput implements Runnable {
        private static final int AUDIO_CHUNK_SAMPLES = 240;
        private final int sampleRate = nativeBbkImgMusicSampleRate();
        private final short[] buffer = new short[AUDIO_CHUNK_SAMPLES];
        private final AudioTrack audioTrack;
        private Thread thread;
        private volatile boolean active;
        private boolean writeErrorLogged;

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
            try {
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
            } catch (RuntimeException e) {
                appendBasicLog("APU BBK IMG 音频线程异常: "
                        + e.getClass().getSimpleName() + " "
                        + sanitizeLogText(e.getMessage(), 120));
                throw e;
            }
        }

        private void writeFully(int sampleCount) {
            int offset = 0;
            while (active && offset < sampleCount) {
                int wrote = audioTrack.write(buffer, offset, sampleCount - offset,
                        AudioTrack.WRITE_BLOCKING);
                if (wrote <= 0) {
                    if (!writeErrorLogged) {
                        writeErrorLogged = true;
                        appendBasicLog("APU BBK IMG 音频写入异常: wrote=" + wrote);
                    }
                    return;
                }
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
        private final int[] outputPixels = new int[outputWidth * outputHeight];
        private final MediaCodec.BufferInfo videoBufferInfo = new MediaCodec.BufferInfo();
        private final MediaCodec.BufferInfo audioBufferInfo = new MediaCodec.BufferInfo();
        private final Object audioLock = new Object();
        private final ArrayDeque<short[]> audioQueue = new ArrayDeque<>();
        private AvcEncoderConfig videoConfig;
        private MediaCodec videoEncoder;
        private MediaCodec audioEncoder;
        private MediaMuxer muxer;
        private Thread thread;
        private int videoTrackIndex = -1;
        private int audioTrackIndex = -1;
        private final int audioSampleRate = Math.max(8000, nativeAudioSampleRate());
        private long videoInputFrames;
        private long audioInputSamples;
        private int queuedAudioSamples;
        private short[] activeAudioChunk;
        private int activeAudioChunkOffset;
        private long lastCapturedAudioAtMs;
        private boolean muxerStarted;
        private volatile boolean recording;
        private volatile Throwable failure;

        ScreenRecorder(MainActivity activity, File outputFile) {
            this.activity = activity;
            this.outputFile = outputFile;
        }

        void start() throws Exception {
            try {
                videoConfig = activity.selectAvcEncoderConfig();
                MediaFormat format = MediaFormat.createVideoFormat(MEDIA_MIME_AVC,
                        outputWidth, outputHeight);
                format.setInteger(MediaFormat.KEY_COLOR_FORMAT, videoConfig.colorFormat);
                format.setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE);
                format.setInteger(MediaFormat.KEY_FRAME_RATE, FRAME_RATE);
                format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
                videoEncoder = videoConfig.codecName == null
                        ? MediaCodec.createEncoderByType(MEDIA_MIME_AVC)
                        : MediaCodec.createByCodecName(videoConfig.codecName);
                videoEncoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);

                MediaFormat audioFormat = MediaFormat.createAudioFormat(MEDIA_MIME_AAC,
                        audioSampleRate, 1);
                audioFormat.setInteger(MediaFormat.KEY_AAC_PROFILE,
                        MediaCodecInfo.CodecProfileLevel.AACObjectLC);
                audioFormat.setInteger(MediaFormat.KEY_BIT_RATE, SCREEN_RECORDING_AUDIO_BIT_RATE);
                audioEncoder = MediaCodec.createEncoderByType(MEDIA_MIME_AAC);
                audioEncoder.configure(audioFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);

                videoEncoder.start();
                audioEncoder.start();
                muxer = new MediaMuxer(outputFile.getAbsolutePath(),
                        MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
                recording = true;
                thread = new Thread(this::renderLoop, "BBKScreenRecorder");
                thread.start();
            } catch (Exception e) {
                releaseEncoder();
                throw e;
            }
        }

        boolean isRecording() {
            return recording;
        }

        void captureAudio(short[] samples, int offset, int count, int sampleRate) {
            if (!recording || samples == null || count <= 0 || sampleRate <= 0) return;
            int safeOffset = Math.max(0, offset);
            int safeCount = Math.min(count, samples.length - safeOffset);
            if (safeCount <= 0) return;
            short[] copy = new short[safeCount];
            System.arraycopy(samples, safeOffset, copy, 0, safeCount);
            synchronized (audioLock) {
                audioQueue.add(copy);
                queuedAudioSamples += safeCount;
                lastCapturedAudioAtMs = SystemClock.uptimeMillis();
                int maxQueued = Math.max(audioSampleRate * 2, safeCount);
                while (queuedAudioSamples > maxQueued && !audioQueue.isEmpty()) {
                    short[] dropped = audioQueue.removeFirst();
                    queuedAudioSamples -= dropped.length;
                }
            }
        }

        File stop() {
            recording = false;
            if (thread != null) {
                try {
                    thread.join(2500);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                if (thread.isAlive()) {
                    failure = new IllegalStateException("录屏编码线程停止超时。");
                }
                thread = null;
            }
            releaseEncoder();
            return failure == null && outputFile.exists() && outputFile.length() > 0
                    ? outputFile : null;
        }

        private void renderLoop() {
            long startNanos = System.nanoTime();
            long nextFrame = startNanos;
            try {
                primeAudioTrack();
                while (recording) {
                    long framePtsUs = videoInputFrames * 1_000_000L / FRAME_RATE;
                    encodeVideoFrame(framePtsUs);
                    encodeAudioUntil(framePtsUs + 1_000_000L / FRAME_RATE, false);
                    drainVideoEncoder(false);
                    drainAudioEncoder(false);
                    videoInputFrames++;
                    nextFrame += 1_000_000_000L / FRAME_RATE;
                    long sleepNs = nextFrame - System.nanoTime();
                    if (sleepNs > 0) {
                        sleepForNanos(sleepNs);
                    } else {
                        nextFrame = System.nanoTime();
                    }
                }
                long stopUs = videoInputFrames * 1_000_000L / FRAME_RATE;
                encodeAudioUntil(stopUs, true);
                finishVideoEncoder(stopUs);
                drainVideoEncoder(true);
                drainAudioEncoder(true);
            } catch (Throwable t) {
                failure = t;
                Log.w("BBKScreenRecorder", "record failed", t);
            } finally {
                recording = false;
            }
        }

        private void primeAudioTrack() throws Exception {
            for (int i = 0; i < 8 && audioTrackIndex < 0; i++) {
                encodeAudioUntil((i + 1L) * 20_000L, false);
                drainAudioEncoder(false);
            }
        }

        private void encodeVideoFrame(long ptsUs) throws Exception {
            MediaCodec codec = videoEncoder;
            if (codec == null) return;
            int inputIndex;
            while (true) {
                inputIndex = codec.dequeueInputBuffer(10_000);
                if (inputIndex >= 0) break;
                drainVideoEncoder(false);
            }
            ByteBuffer input = codec.getInputBuffer(inputIndex);
            if (input == null) {
                throw new IllegalStateException("录屏视频输入缓冲不可用。");
            }
            input.clear();
            int frameBytes = outputWidth * outputHeight * 3 / 2;
            if (input.capacity() < frameBytes) {
                throw new IllegalStateException("录屏视频输入缓冲过小。");
            }
            copyNativeFrameToOutputPixels();
            putYuv420Frame(input);
            codec.queueInputBuffer(inputIndex, 0, frameBytes, ptsUs, 0);
        }

        private void finishVideoEncoder(long ptsUs) throws Exception {
            MediaCodec codec = videoEncoder;
            if (codec == null) return;
            while (true) {
                int inputIndex = codec.dequeueInputBuffer(10_000);
                if (inputIndex >= 0) {
                    codec.queueInputBuffer(inputIndex, 0, 0, ptsUs,
                            MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                    return;
                }
                drainVideoEncoder(false);
            }
        }

        private void copyNativeFrameToOutputPixels() {
            if (nativeReadFrame(pixels)) {
                for (int y = 0; y < outputHeight; y++) {
                    int srcY = y * sourceHeight / outputHeight;
                    int srcRow = srcY * sourceWidth;
                    int outRow = y * outputWidth;
                    for (int x = 0; x < outputWidth; x++) {
                        int srcX = x * sourceWidth / outputWidth;
                        outputPixels[outRow + x] = pixels[srcRow + srcX];
                    }
                }
            }
        }

        private void putYuv420Frame(ByteBuffer input) {
            boolean planar = activity.isPlanarYuv420(videoConfig.colorFormat);
            int frameSize = outputWidth * outputHeight;
            int uOffset = frameSize;
            int vOffset = frameSize + frameSize / 4;
            int uvOffset = frameSize;
            for (int y = 0; y < outputHeight; y++) {
                int row = y * outputWidth;
                for (int x = 0; x < outputWidth; x++) {
                    int rgb = outputPixels[row + x];
                    int r = (rgb >> 16) & 0xFF;
                    int g = (rgb >> 8) & 0xFF;
                    int b = rgb & 0xFF;
                    int yy = activity.clampByte(((66 * r + 129 * g + 25 * b + 128) >> 8) + 16);
                    input.put(row + x, (byte) yy);
                    if ((x & 1) == 0 && (y & 1) == 0) {
                        int uu = activity.clampByte(((-38 * r - 74 * g + 112 * b + 128) >> 8) + 128);
                        int vv = activity.clampByte(((112 * r - 94 * g - 18 * b + 128) >> 8) + 128);
                        int chromaIndex = (y / 2) * (outputWidth / 2) + (x / 2);
                        if (planar) {
                            input.put(uOffset + chromaIndex, (byte) uu);
                            input.put(vOffset + chromaIndex, (byte) vv);
                        } else {
                            int offset = uvOffset + (y / 2) * outputWidth + x;
                            input.put(offset, (byte) uu);
                            input.put(offset + 1, (byte) vv);
                        }
                    }
                }
            }
        }

        private void drainVideoEncoder(boolean endOfStream) throws Exception {
            while (true) {
                MediaCodec codec = videoEncoder;
                if (codec == null) return;
                int status = codec.dequeueOutputBuffer(videoBufferInfo, endOfStream ? 10_000 : 0);
                if (status == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (!endOfStream) return;
                    continue;
                }
                if (status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    if (videoTrackIndex >= 0) {
                        throw new IllegalStateException("录屏编码格式重复变化。");
                    }
                    if (muxer == null) {
                        throw new IllegalStateException("录屏封装器不可用。");
                    }
                    videoTrackIndex = muxer.addTrack(codec.getOutputFormat());
                    startMuxerIfReady();
                    continue;
                }
                if (status < 0) {
                    continue;
                }
                ByteBuffer encoded = codec.getOutputBuffer(status);
                if (encoded != null) {
                    if ((videoBufferInfo.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                        videoBufferInfo.size = 0;
                    }
                    if (videoBufferInfo.size > 0 && muxerStarted && muxer != null) {
                        encoded.position(videoBufferInfo.offset);
                        encoded.limit(videoBufferInfo.offset + videoBufferInfo.size);
                        muxer.writeSampleData(videoTrackIndex, encoded, videoBufferInfo);
                    }
                }
                boolean eos = (videoBufferInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                codec.releaseOutputBuffer(status, false);
                if (eos) return;
                if (!endOfStream) return;
            }
        }

        private void drainAudioEncoder(boolean endOfStream) throws Exception {
            while (true) {
                MediaCodec codec = audioEncoder;
                if (codec == null) return;
                int status = codec.dequeueOutputBuffer(audioBufferInfo, endOfStream ? 10_000 : 0);
                if (status == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (!endOfStream) return;
                    continue;
                }
                if (status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    if (audioTrackIndex >= 0) {
                        throw new IllegalStateException("录屏音频格式重复变化。");
                    }
                    if (muxer == null) {
                        throw new IllegalStateException("录屏封装器不可用。");
                    }
                    audioTrackIndex = muxer.addTrack(codec.getOutputFormat());
                    startMuxerIfReady();
                    continue;
                }
                if (status < 0) {
                    continue;
                }
                ByteBuffer encoded = codec.getOutputBuffer(status);
                if (encoded != null) {
                    if ((audioBufferInfo.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                        audioBufferInfo.size = 0;
                    }
                    if (audioBufferInfo.size > 0 && muxerStarted && muxer != null) {
                        encoded.position(audioBufferInfo.offset);
                        encoded.limit(audioBufferInfo.offset + audioBufferInfo.size);
                        muxer.writeSampleData(audioTrackIndex, encoded, audioBufferInfo);
                    }
                }
                boolean eos = (audioBufferInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                codec.releaseOutputBuffer(status, false);
                if (eos) return;
                if (!endOfStream) return;
            }
        }

        private void startMuxerIfReady() {
            if (!muxerStarted && muxer != null && videoTrackIndex >= 0 && audioTrackIndex >= 0) {
                muxer.start();
                muxerStarted = true;
            }
        }

        private void encodeAudioUntil(long targetUs, boolean endOfStream) throws Exception {
            MediaCodec codec = audioEncoder;
            if (codec == null) return;
            long targetSamples = Math.max(audioInputSamples,
                    targetUs * audioSampleRate / 1_000_000L);
            while (audioInputSamples < targetSamples) {
                if (!endOfStream && shouldWaitForCapturedAudio()) {
                    break;
                }
                int inputIndex = codec.dequeueInputBuffer(0);
                if (inputIndex < 0) {
                    drainAudioEncoder(false);
                    continue;
                }
                ByteBuffer input = codec.getInputBuffer(inputIndex);
                if (input == null) return;
                input.clear();
                int capacitySamples = Math.max(1, input.remaining() / 2);
                int samples = (int) Math.min(Math.min(1024, capacitySamples),
                        targetSamples - audioInputSamples);
                putAudioSamples(input, samples);
                long ptsUs = audioInputSamples * 1_000_000L / audioSampleRate;
                codec.queueInputBuffer(inputIndex, 0, samples * 2, ptsUs, 0);
                audioInputSamples += samples;
                drainAudioEncoder(false);
            }
            if (endOfStream) {
                int inputIndex = codec.dequeueInputBuffer(10_000);
                if (inputIndex >= 0) {
                    long ptsUs = audioInputSamples * 1_000_000L / audioSampleRate;
                    codec.queueInputBuffer(inputIndex, 0, 0, ptsUs,
                            MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                }
            }
        }

        private void putAudioSamples(ByteBuffer input, int samples) {
            for (int i = 0; i < samples; i++) {
                short sample = nextAudioSample();
                input.put((byte) (sample & 0xFF));
                input.put((byte) ((sample >> 8) & 0xFF));
            }
        }

        private boolean shouldWaitForCapturedAudio() {
            synchronized (audioLock) {
                if (activeAudioChunk != null || queuedAudioSamples > 0) {
                    return false;
                }
                long capturedAt = lastCapturedAudioAtMs;
                return capturedAt > 0 && SystemClock.uptimeMillis() - capturedAt < 80L;
            }
        }

        private short nextAudioSample() {
            if (activeAudioChunk == null || activeAudioChunkOffset >= activeAudioChunk.length) {
                synchronized (audioLock) {
                    activeAudioChunk = audioQueue.pollFirst();
                    if (activeAudioChunk != null) {
                        queuedAudioSamples -= activeAudioChunk.length;
                    }
                }
                activeAudioChunkOffset = 0;
            }
            if (activeAudioChunk == null) {
                return 0;
            }
            short sample = activeAudioChunk[activeAudioChunkOffset++];
            if (activeAudioChunkOffset >= activeAudioChunk.length) {
                activeAudioChunk = null;
                activeAudioChunkOffset = 0;
            }
            return sample;
        }

        private void releaseEncoder() {
            if (videoEncoder != null) {
                try {
                    videoEncoder.stop();
                } catch (Exception ignored) {
                }
                try {
                    videoEncoder.release();
                } catch (Exception ignored) {
                }
                videoEncoder = null;
            }
            if (audioEncoder != null) {
                try {
                    audioEncoder.stop();
                } catch (Exception ignored) {
                }
                try {
                    audioEncoder.release();
                } catch (Exception ignored) {
                }
                audioEncoder = null;
            }
            if (muxer != null) {
                try {
                    if (muxerStarted) muxer.stop();
                } catch (Exception ignored) {
                }
                try {
                    muxer.release();
                } catch (Exception ignored) {
                }
                muxer = null;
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
            return super.dispatchTouchEvent(event);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (!debugTapCandidate) {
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
                    glowPaint.setColor(0x3337FF9E);
                    canvas.drawText(MATRIX_CHARS, charIndex, 1, x - charSize * 0.03f, charY, glowPaint);
                    headPaint.setColor(0x99E8FFF1);
                    canvas.drawText(MATRIX_CHARS, charIndex, 1, x, charY, headPaint);
                } else {
                    int alpha = Math.max(12, 92 - row * 82 / Math.max(1, length));
                    trailPaint.setColor((alpha << 24) | 0x0031F084);
                    canvas.drawText(MATRIX_CHARS, charIndex, 1, x, charY, trailPaint);
                }
            }
        }
    }

    private final class EmulatorView extends View {
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Paint previewFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint previewStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF dest = new RectF();
        private final Rect previewSrc = new Rect();
        private final RectF previewDest = new RectF();
        private final Rect bbk5980DownSrc = new Rect();
        private final RectF bbk5980KeyDest = new RectF();
        private int width = Math.max(1, nativeFrameWidth());
        private int height = Math.max(1, nativeFrameHeight());
        private int[] pixels = new int[width * height];
        private Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        private Bitmap bbk5980SkinDown;
        private int bbk5980PressedKey = -1;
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
            setHapticFeedbackEnabled(true);
        }

        void refreshFromNative() {
            refreshFromNative(false);
        }

        void refreshFromNative(boolean onlyIfNew) {
            ensureFrameBuffer();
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

        private void ensureFrameBuffer() {
            int nextWidth = Math.max(1, nativeFrameWidth());
            int nextHeight = Math.max(1, nativeFrameHeight());
            if (nextWidth == width && nextHeight == height && bitmap != null && !bitmap.isRecycled()) {
                return;
            }
            width = nextWidth;
            height = nextHeight;
            pixels = new int[width * height];
            bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            lastFrameSerial = -1;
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
            if (bitmap == null || bitmap.isRecycled()) return;

            float scale = Math.min((float) getWidth() / width, (float) getHeight() / height);
            float drawWidth = width * scale;
            float drawHeight = height * scale;
            float left = (getWidth() - drawWidth) * 0.5f;
            float top = (getHeight() - drawHeight) * 0.5f;
            dest.set(left, top, left + drawWidth, top + drawHeight);
            canvas.drawBitmap(bitmap, null, dest, paint);
            drawBbk5980PressedKey(canvas);
            drawPrinterPreview(canvas);
        }

        boolean handleBbk5980Touch(MotionEvent event) {
            int action = event.getActionMasked();
            int pointerIndex = action == MotionEvent.ACTION_POINTER_DOWN
                    || action == MotionEvent.ACTION_POINTER_UP ? event.getActionIndex() : 0;
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN
                    || action == MotionEvent.ACTION_MOVE) {
                float x = event.getX(pointerIndex);
                float y = event.getY(pointerIndex);
                int key = bbk5980KeyAt(x, y);
                if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
                    logBbk5980Touch("down", x, y, key);
                }
                if (key != bbk5980PressedKey) {
                    bbk5980PressedKey = key;
                    invalidate();
                }
                if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                }
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
                float x = event.getX(pointerIndex);
                float y = event.getY(pointerIndex);
                int key = bbk5980PressedKey;
                logBbk5980Touch("up", x, y, key);
                bbk5980PressedKey = -1;
                if (key >= 0) {
                    appendBbk5980DebugLog("send key index=" + key
                            + " label=" + bbk5980KeyLabel(key));
                    nativeSetKey(key, true);
                    nativeSetKey(key, false);
                }
                invalidate();
                return true;
            }
            if (action == MotionEvent.ACTION_CANCEL) {
                bbk5980PressedKey = -1;
                invalidate();
                return true;
            }
            return true;
        }

        private void logBbk5980Touch(String phase, float x, float y, int key) {
            RectF frame = currentFrameDest();
            if (frame.isEmpty() || width <= 0 || height <= 0) {
                appendBbk5980DebugLog("touch " + phase + " frame-empty x="
                        + formatOneDecimal(x) + " y=" + formatOneDecimal(y)
                        + " key=" + key + "/" + bbk5980KeyLabel(key));
                return;
            }
            float skinX = (x - frame.left) * width / frame.width();
            float skinY = (y - frame.top) * height / frame.height();
            appendBbk5980DebugLog("touch " + phase
                    + " screen=" + formatOneDecimal(x) + "," + formatOneDecimal(y)
                    + " skin=" + formatOneDecimal(skinX) + "," + formatOneDecimal(skinY)
                    + " frame=" + formatOneDecimal(frame.left) + "," + formatOneDecimal(frame.top)
                    + "," + formatOneDecimal(frame.right) + "," + formatOneDecimal(frame.bottom)
                    + " key=" + key + "/" + bbk5980KeyLabel(key));
        }

        private int bbk5980KeyAt(float x, float y) {
            RectF frame = currentFrameDest();
            if (!frame.contains(x, y) || width <= 0 || height <= 0) return -1;
            float skinX = (x - frame.left) * width / frame.width();
            float skinY = (y - frame.top) * height / frame.height();
            for (int i = 0; i < BBK5980_SKIN_KEY_RECTS.length; i++) {
                int[] r = BBK5980_SKIN_KEY_RECTS[i];
                if (skinX >= r[0] && skinX <= r[2] && skinY >= r[1] && skinY <= r[3]) {
                    return i;
                }
            }
            return -1;
        }

        private RectF currentFrameDest() {
            if (!dest.isEmpty()) return dest;
            float scale = Math.min((float) getWidth() / Math.max(1, width),
                    (float) getHeight() / Math.max(1, height));
            float drawWidth = width * scale;
            float drawHeight = height * scale;
            float left = (getWidth() - drawWidth) * 0.5f;
            float top = (getHeight() - drawHeight) * 0.5f;
            dest.set(left, top, left + drawWidth, top + drawHeight);
            return dest;
        }

        private void drawBbk5980PressedKey(Canvas canvas) {
            if (!isBbk5980Device() || bbk5980PressedKey < 0
                    || bbk5980PressedKey >= BBK5980_SKIN_KEY_RECTS.length) {
                return;
            }
            ensureBbk5980PressedSkin();
            if (bbk5980SkinDown == null) return;
            int[] r = BBK5980_SKIN_KEY_RECTS[bbk5980PressedKey];
            bbk5980DownSrc.set(
                    Math.max(0, Math.min(r[0], bbk5980SkinDown.getWidth())),
                    Math.max(0, Math.min(r[1] - 220, bbk5980SkinDown.getHeight())),
                    Math.max(0, Math.min(r[2], bbk5980SkinDown.getWidth())),
                    Math.max(0, Math.min(r[3] - 220, bbk5980SkinDown.getHeight())));
            if (bbk5980DownSrc.isEmpty()) return;

            RectF frame = currentFrameDest();
            bbk5980KeyDest.set(
                    frame.left + r[0] * frame.width() / width,
                    frame.top + r[1] * frame.height() / height,
                    frame.left + r[2] * frame.width() / width,
                    frame.top + r[3] * frame.height() / height);
            canvas.drawBitmap(bbk5980SkinDown, bbk5980DownSrc, bbk5980KeyDest, paint);
        }

        private void ensureBbk5980PressedSkin() {
            if (bbk5980SkinDown != null) return;
            try (InputStream in = getAssets().open(BBK5980_PROFILE.assetDir + "/skin_d.bmp")) {
                Bitmap decoded = BitmapFactory.decodeStream(in);
                bbk5980SkinDown = makeBbk5980TransparentSkin(decoded);
            } catch (Exception e) {
                appendDebugLog("bbk5980 pressed skin missing: " + e.getMessage());
            }
        }

        private Bitmap makeBbk5980TransparentSkin(Bitmap source) {
            if (source == null) return null;
            int bitmapWidth = source.getWidth();
            int bitmapHeight = source.getHeight();
            int[] values = new int[bitmapWidth * bitmapHeight];
            source.getPixels(values, 0, bitmapWidth, 0, 0, bitmapWidth, bitmapHeight);
            boolean changed = false;
            for (int i = 0; i < values.length; i++) {
                int color = values[i];
                int red = Color.red(color);
                int green = Color.green(color);
                int blue = Color.blue(color);
                if (red >= 235 && green <= 45 && blue >= 235) {
                    values[i] = Color.TRANSPARENT;
                    changed = true;
                }
            }
            if (!changed) return source;
            Bitmap result = Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888);
            result.setPixels(values, 0, bitmapWidth, 0, 0, bitmapWidth, bitmapHeight);
            return result;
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

    private static final byte[] TOP_GLYPH_A = {0x0E, 0x11, 0x11, 0x1F, 0x11, 0x11, 0x11};
    private static final byte[] TOP_GLYPH_C = {0x0F, 0x10, 0x10, 0x10, 0x10, 0x10, 0x0F};
    private static final byte[] TOP_GLYPH_D = {0x1E, 0x11, 0x11, 0x11, 0x11, 0x11, 0x1E};
    private static final byte[] TOP_GLYPH_E = {0x1F, 0x10, 0x10, 0x1E, 0x10, 0x10, 0x1F};
    private static final byte[] TOP_GLYPH_G = {0x0F, 0x10, 0x10, 0x13, 0x11, 0x11, 0x0F};
    private static final byte[] TOP_GLYPH_I = {0x1F, 0x04, 0x04, 0x04, 0x04, 0x04, 0x1F};
    private static final byte[] TOP_GLYPH_K = {0x11, 0x12, 0x14, 0x18, 0x14, 0x12, 0x11};
    private static final byte[] TOP_GLYPH_L = {0x10, 0x10, 0x10, 0x10, 0x10, 0x10, 0x1F};
    private static final byte[] TOP_GLYPH_N = {0x11, 0x19, 0x15, 0x13, 0x11, 0x11, 0x11};
    private static final byte[] TOP_GLYPH_O = {0x0E, 0x11, 0x11, 0x11, 0x11, 0x11, 0x0E};
    private static final byte[] TOP_GLYPH_R = {0x1E, 0x11, 0x11, 0x1E, 0x14, 0x12, 0x11};
    private static final byte[] TOP_GLYPH_S = {0x0F, 0x10, 0x10, 0x0E, 0x01, 0x01, 0x1E};
    private static final byte[] TOP_GLYPH_V = {0x11, 0x11, 0x11, 0x11, 0x11, 0x0A, 0x04};
    private static final byte[] TOP_GLYPH_DOT = {0x00, 0x00, 0x00, 0x00, 0x00, 0x0C, 0x0C};

    private static byte[] topButtonGlyph(char value) {
        switch (value) {
            case 'A':
                return TOP_GLYPH_A;
            case 'C':
                return TOP_GLYPH_C;
            case 'D':
                return TOP_GLYPH_D;
            case 'E':
                return TOP_GLYPH_E;
            case 'G':
                return TOP_GLYPH_G;
            case 'I':
                return TOP_GLYPH_I;
            case 'K':
                return TOP_GLYPH_K;
            case 'L':
                return TOP_GLYPH_L;
            case 'N':
                return TOP_GLYPH_N;
            case 'O':
                return TOP_GLYPH_O;
            case 'R':
                return TOP_GLYPH_R;
            case 'S':
                return TOP_GLYPH_S;
            case 'V':
                return TOP_GLYPH_V;
            case '.':
                return TOP_GLYPH_DOT;
            default:
                return null;
        }
    }

    private static void drawTopButtonPixelLabel(Canvas canvas, Paint paint, String label,
                                                int color, float width, float height, float density) {
        drawTopButtonPixelLabel(canvas, paint, label, color, width, height, density, 0);
    }

    private static void drawTopButtonPixelLabel(Canvas canvas, Paint paint, String label,
                                                int color, float width, float height,
                                                float density, int minColumns) {
        if (canvas == null || paint == null || label == null || label.isEmpty()
                || width <= 0f || height <= 0f) {
            return;
        }
        int totalColumns = Math.max(minColumns,
                label.length() * 5 + Math.max(0, label.length() - 1));
        float gapRatio = 0.18f;
        float availableWidth = Math.max(1f, width - density * 7f);
        float availableHeight = Math.max(1f, height * 0.46f);
        float dotByWidth = availableWidth / (totalColumns + Math.max(0, totalColumns - 1) * gapRatio);
        float dotByHeight = availableHeight / (7f + 6f * gapRatio);
        float dot = Math.max(1f, Math.min(dotByWidth, dotByHeight));
        float step = dot * (1f + gapRatio);
        float drawnWidth = dot + Math.max(0, totalColumns - 1) * step;
        int labelColumns = label.length() * 5 + Math.max(0, label.length() - 1);
        float labelWidth = dot + Math.max(0, labelColumns - 1) * step;
        float drawnHeight = dot + 6f * step;
        float startX = (width - drawnWidth) * 0.5f;
        float startY = (height - drawnHeight) * 0.5f;
        float charAdvance = 6f * step;
        float labelOffsetX = Math.max(0f, (drawnWidth - labelWidth) * 0.5f);

        paint.setStyle(Paint.Style.FILL);
        paint.setAntiAlias(false);
        for (int index = 0; index < label.length(); index++) {
            byte[] glyph = topButtonGlyph(Character.toUpperCase(label.charAt(index)));
            if (glyph == null) continue;
            float charX = startX + labelOffsetX + index * charAdvance;
            for (int row = 0; row < 7; row++) {
                int bits = glyph[row] & 0x1F;
                float y = startY + row * step;
                for (int col = 0; col < 5; col++) {
                    if ((bits & (1 << (4 - col))) == 0) continue;
                    float x = charX + col * step;
                    paint.setColor((color & 0x00FFFFFF) | 0x33000000);
                    canvas.drawRect(x - density * 0.18f, y - density * 0.18f,
                            x + dot + density * 0.18f, y + dot + density * 0.18f, paint);
                    paint.setColor(color);
                    canvas.drawRect(x, y, x + dot, y + dot, paint);
                }
            }
        }
    }

    private final class ImageStatusPixelView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint sourcePaint = new TextPaint();
        private String textValue = "请选择镜像";
        private boolean loading;

        ImageStatusPixelView(Activity activity) {
            super(activity);
            sourcePaint.setAntiAlias(false);
            sourcePaint.setTypeface(Typeface.MONOSPACE);
            sourcePaint.setFakeBoldText(true);
            setWillNotDraw(false);
        }

        void setText(String text) {
            String next = text == null || text.isEmpty() ? "请选择镜像" : text;
            if (next.equals(textValue)) return;
            textValue = next;
            invalidate();
        }

        void setLoading(boolean loading) {
            if (this.loading == loading) return;
            this.loading = loading;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int width = getWidth();
            int height = getHeight();
            if (width <= 0 || height <= 0) return;
            if (loading) {
                drawTopButtonPixelLabel(canvas, paint, "LOADING...", 0xFF39E65C,
                        width, height, getResources().getDisplayMetrics().density);
                return;
            }
            drawNormalText(canvas, width, height);
        }

        private void drawNormalText(Canvas canvas, int width, int height) {
            sourcePaint.setAntiAlias(true);
            sourcePaint.setTypeface(Typeface.DEFAULT);
            sourcePaint.setFakeBoldText(false);
            sourcePaint.setTextSize(dp(14));
            sourcePaint.setTextAlign(Paint.Align.CENTER);
            sourcePaint.setColor(0xFFDCE6F1);
            CharSequence display = TextUtils.ellipsize(textValue, sourcePaint,
                    Math.max(1, width - dp(28)), TextUtils.TruncateAt.END);
            Paint.FontMetrics fm = sourcePaint.getFontMetrics();
            float baseline = height * 0.5f - (fm.ascent + fm.descent) * 0.5f;
            canvas.drawText(display.toString(), width * 0.5f, baseline, sourcePaint);
        }

        private void drawSampledPixelText(Canvas canvas, int width, int height) {
            sourcePaint.setTextSize(dp(13));
            sourcePaint.setFakeBoldText(true);
            sourcePaint.setColor(Color.WHITE);
            int sampleStep = 3;
            float pixelStep = Math.max(dpF(2.2f), height / 8.5f);
            float dot = Math.max(dpF(1.1f), pixelStep * 0.48f);
            float available = Math.max(1f, width - dp(28));
            float sourceLimit = Math.max(1f, available * sampleStep / pixelStep);
            CharSequence display = TextUtils.ellipsize(textValue, sourcePaint, sourceLimit,
                    TextUtils.TruncateAt.END);

            Paint.FontMetrics fm = sourcePaint.getFontMetrics();
            int bitmapWidth = Math.max(1,
                    (int) Math.ceil(sourcePaint.measureText(display.toString())) + 4);
            int bitmapHeight = Math.max(1, (int) Math.ceil(fm.descent - fm.ascent) + 4);
            Bitmap bitmap = Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888);
            Canvas buffer = new Canvas(bitmap);
            buffer.drawText(display.toString(), 2, 2 - fm.ascent, sourcePaint);

            int cols = (bitmapWidth + sampleStep - 1) / sampleStep;
            int rows = (bitmapHeight + sampleStep - 1) / sampleStep;
            float drawnWidth = cols * pixelStep;
            float drawnHeight = rows * pixelStep;
            float left = (width - drawnWidth) * 0.5f;
            float top = (height - drawnHeight) * 0.5f;

            paint.setStyle(Paint.Style.FILL);
            paint.setAntiAlias(false);
            for (int y = 0; y < bitmapHeight; y += sampleStep) {
                for (int x = 0; x < bitmapWidth; x += sampleStep) {
                    if ((bitmap.getPixel(x, y) >>> 24) < 36) continue;
                    float dx = left + (x / (float) sampleStep) * pixelStep;
                    float dy = top + (y / (float) sampleStep) * pixelStep;
                    paint.setColor(0x444AE283);
                    canvas.drawRect(dx - dpF(0.4f), dy - dpF(0.4f),
                            dx + dot + dpF(0.4f), dy + dot + dpF(0.4f), paint);
                    paint.setColor(0xFF8EA7A0);
                    canvas.drawRect(dx, dy, dx + dot, dy + dot, paint);
                }
            }
            bitmap.recycle();
        }

        private float dpF(float value) {
            return value * getResources().getDisplayMetrics().density;
        }
    }

    private static final class EscButton extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        EscButton(Activity activity) {
            super(activity);
            setClickable(true);
            setFocusable(true);
            text.setColor(0xFF777777);
            text.setAntiAlias(false);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTypeface(Typeface.MONOSPACE);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            rect.set(0, 0, w, h);
            fill.setColor(isPressed() ? 0xFFE6E6E6 : 0xFFFFFFFF);
            canvas.drawRoundRect(rect, dpF(6), dpF(6), fill);
            drawTopButtonPixelLabel(canvas, text, "ESC", 0xFF555555, w, h,
                    getResources().getDisplayMetrics().density, TOP_BUTTON_PIXEL_LABEL_COLUMNS);
        }

        private float fittedTextSize(String label, float preferred, float minimum, float available) {
            text.setTextSize(preferred);
            float measured = text.measureText(label);
            return measured > available ? Math.max(minimum, preferred * available / measured) : preferred;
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
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        DiskLibraryButton(Activity activity) {
            super(activity);
            setClickable(true);
            setFocusable(true);
            text.setColor(0xFF777777);
            text.setAntiAlias(false);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTypeface(Typeface.MONOSPACE);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            rect.set(0, 0, w, h);
            fill.setColor(isPressed() ? 0xFFE6E6E6 : 0xFFFFFFFF);
            canvas.drawRoundRect(rect, dpF(6), dpF(6), fill);
            drawTopButtonPixelLabel(canvas, text, "DISK", 0xFF555555, w, h,
                    getResources().getDisplayMetrics().density, TOP_BUTTON_PIXEL_LABEL_COLUMNS);
        }

        private float fittedTextSize(String label, float preferred, float minimum, float available) {
            text.setTextSize(preferred);
            float measured = text.measureText(label);
            return measured > available ? Math.max(minimum, preferred * available / measured) : preferred;
        }

        private float dpF(float value) {
            return value * getResources().getDisplayMetrics().density;
        }
    }

    private static final class DiskSaveButton extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private boolean dirty;

        DiskSaveButton(Activity activity) {
            super(activity);
            setClickable(true);
            setFocusable(true);
            text.setAntiAlias(false);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTypeface(Typeface.MONOSPACE);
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
            rect.set(0, 0, w, h);
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(dirty ? 0xFF9F2525 : (isPressed() ? 0xFFE6E6E6 : 0xFFFFFFFF));
            canvas.drawRoundRect(rect, dpF(6), dpF(6), fill);
            drawTopButtonPixelLabel(canvas, text, "SAVE", dirty ? 0xFFFFFFFF : 0xFF555555,
                    w, h, getResources().getDisplayMetrics().density, TOP_BUTTON_PIXEL_LABEL_COLUMNS);
        }

        private float fittedTextSize(String label, float preferred, float minimum, float available) {
            text.setTextSize(preferred);
            float measured = text.measureText(label);
            return measured > available ? Math.max(minimum, preferred * available / measured) : preferred;
        }

        private float dpF(float value) {
            return value * getResources().getDisplayMetrics().density;
        }
    }

    private static final class CaptureButton extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private boolean recording;

        CaptureButton(Activity activity) {
            super(activity);
            setClickable(true);
            setFocusable(true);
            text.setAntiAlias(false);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTypeface(Typeface.MONOSPACE);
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
            rect.set(0, 0, w, h);
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(recording ? 0xFFB51F1F : (isPressed() ? 0xFFE6E6E6 : 0xFFFFFFFF));
            canvas.drawRoundRect(rect, dpF(6), dpF(6), fill);
            drawTopButtonPixelLabel(canvas, text, "REC", recording ? 0xFFFFFFFF : 0xFF555555,
                    w, h, getResources().getDisplayMetrics().density, TOP_BUTTON_PIXEL_LABEL_COLUMNS);
        }

        private float fittedTextSize(String label, float preferred, float minimum, float available) {
            text.setTextSize(preferred);
            float measured = text.measureText(label);
            return measured > available ? Math.max(minimum, preferred * available / measured) : preferred;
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
        private final float LEFT_MARGIN = 36f;
        private final float TOP_MARGIN = 46f;
        private final float RIGHT_MARGIN = 36f;
        private final float BOTTOM_MARGIN = 42f;
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final ByteArrayOutputStream textBuffer = new ByteArrayOutputStream(128);
        private final ByteArrayOutputStream rawData = new ByteArrayOutputStream(8192);
        private final int[] params = new int[8];
        private final int[] scanParams = new int[3];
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

        VirtualPrinter() {
            this.previewRenderer = new PrinterPreviewRenderer();
            dotPaint.setColor(Color.BLACK);
            dotPaint.setStyle(Paint.Style.FILL);
            textPaint.setColor(Color.BLACK);
            textPaint.setTextSize(10.5f);
            textPaint.setTypeface(Typeface.MONOSPACE);
            resetPrinterSettings();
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
                }
            }
            publishPreviewIfNeeded(now, false);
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
            if (isIgnorableProbeJob(data)) {
                appendDebugLog("printer ignored probe job: bytes=" + data.length);
                closeDocument();
                return null;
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
            fill.setStyle(Paint.Style.FILL);
            RectF back = new RectF(0, 0, w, h);
            fill.setColor(isPressed() ? 0xFFE6E6E6 : 0xFFFFFFFF);
            canvas.drawRoundRect(back, dpF(6), dpF(6), fill);

            RectF body = new RectF(w * 0.17f, h * 0.30f, w * 0.83f, h * 0.78f);
            fill.setColor(0xFF777777);
            canvas.drawRoundRect(body, dpF(3), dpF(3), fill);
            stroke.setColor(0xFF777777);
            canvas.drawRoundRect(body, dpF(3), dpF(3), stroke);

            RectF paper = new RectF(w * 0.30f, h * 0.14f, w * 0.70f, h * 0.44f);
            fill.setColor(0xFFF8F8F8);
            canvas.drawRoundRect(paper, dpF(1.5f), dpF(1.5f), fill);
            canvas.drawRoundRect(paper, dpF(1.5f), dpF(1.5f), stroke);
            line.setColor(0xFF777777);
            canvas.drawLine(paper.left + w * 0.08f, paper.top + h * 0.11f,
                    paper.right - w * 0.08f, paper.top + h * 0.11f, line);
            canvas.drawLine(paper.left + w * 0.08f, paper.top + h * 0.20f,
                    paper.right - w * 0.14f, paper.top + h * 0.20f, line);

            RectF slot = new RectF(w * 0.27f, h * 0.56f, w * 0.73f, h * 0.65f);
            fill.setColor(0xFF303030);
            canvas.drawRoundRect(slot, dpF(1.2f), dpF(1.2f), fill);

            fill.setColor(printing ? 0xFF2EFF75 : 0xFF173C23);
            RectF lamp = new RectF(w * 0.68f, h * 0.42f, w * 0.77f, h * 0.52f);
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

        boolean setActive(boolean active) {
            long now = SystemClock.uptimeMillis();
            if (active) {
                activeUntil = now + HOLD_MS;
            }
            invalidate();
            return now < activeUntil;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            long now = SystemClock.uptimeMillis();
            boolean active = now < activeUntil;
            float w = getWidth();
            float h = getHeight();
            RectF body = new RectF(w * 0.02f, h * 0.08f, w * 0.98f, h * 0.92f);

            fill.setStyle(Paint.Style.FILL);
            fill.setColor(isPressed() ? 0xFFEDEDED : 0xFFFFFFFF);
            canvas.drawRoundRect(body, dpF(5), dpF(5), fill);

            RectF shadow = new RectF(w * 0.34f, h * 0.16f, w * 0.68f, h * 0.86f);
            fill.setColor(0x33000000);
            canvas.drawRect(shadow.left + dpF(1), shadow.top + dpF(1),
                    shadow.right + dpF(1), shadow.bottom + dpF(1), fill);

            RectF slot = new RectF(w * 0.09f, h * 0.36f, w * 0.91f, h * 0.58f);
            fill.setColor(0xFF0B0B0B);
            canvas.drawRect(slot, fill);

            RectF hub = new RectF(w * 0.34f, h * 0.22f, w * 0.68f, h * 0.80f);
            fill.setColor(0xFF202020);
            canvas.drawRect(hub, fill);
            fill.setColor(0x55101010);
            canvas.drawRect(hub.left, hub.top, hub.right, hub.top + hub.height() * 0.22f, fill);

            RectF leftLampBase = new RectF(w * 0.10f, h * 0.66f, w * 0.25f, h * 0.82f);
            RectF ejectButton = new RectF(w * 0.74f, h * 0.66f, w * 0.90f, h * 0.82f);
            fill.setColor(0xFFA7A7A7);
            canvas.drawRect(leftLampBase, fill);
            canvas.drawRect(ejectButton, fill);
            fill.setColor(0xFFDBDBDB);
            canvas.drawRect(ejectButton.left, ejectButton.top, ejectButton.right,
                    ejectButton.top + ejectButton.height() * 0.42f, fill);
            fill.setColor(0x55000000);
            canvas.drawRect(ejectButton.left, ejectButton.bottom - ejectButton.height() * 0.18f,
                    ejectButton.right, ejectButton.bottom, fill);

            float lampSize = Math.min(w, h) * 0.13f;
            float cx = w * 0.175f;
            float cy = h * 0.74f;
            RectF lamp = new RectF(cx - lampSize * 0.5f, cy - lampSize * 0.5f,
                    cx + lampSize * 0.5f, cy + lampSize * 0.5f);
            if (active) {
                RectF glow = new RectF(lamp);
                glow.inset(-lampSize * 0.95f, -lampSize * 0.95f);
                fill.setColor(0x663BFF88);
                canvas.drawOval(glow, fill);
            }
            fill.setColor(active ? 0xFF2EFF75 : 0xFF6C6C6C);
            canvas.drawRoundRect(lamp, dpF(0.8f), dpF(0.8f), fill);

            stroke.setColor(0x33000000);
            stroke.setStrokeWidth(Math.max(1f, dpF(0.8f)));
            canvas.drawRect(ejectButton, stroke);
        }

        private float dpF(float value) {
            return value * getResources().getDisplayMetrics().density;
        }
    }

    private static final class KeySpec {
        final String label;
        final String secondary;
        final int usage;
        final float weight;
        final int tone;

        KeySpec(String label, int usage) {
            this(label, usage, 1f);
        }

        KeySpec(String label, int usage, float weight) {
            this(label, null, usage, weight, KEY_TONE_WHITE);
        }

        KeySpec(String label, String secondary, int usage) {
            this(label, secondary, usage, 1f, KEY_TONE_WHITE);
        }

        KeySpec(String label, String secondary, int usage, float weight) {
            this(label, secondary, usage, weight, KEY_TONE_WHITE);
        }

        KeySpec(String label, int usage, float weight, int tone) {
            this(label, null, usage, weight, tone);
        }

        KeySpec(String label, String secondary, int usage, float weight, int tone) {
            this.label = label;
            this.secondary = secondary;
            this.usage = usage;
            this.weight = weight;
            this.tone = tone;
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
            new KeySpec("F1", 0x3A), new KeySpec("F2", 0x3B),
            new KeySpec("F3", 0x3C), new KeySpec("F4", 0x3D),
            new KeySpec("F5", 0x3E, 1f, KEY_TONE_GRAY),
            new KeySpec("F6", 0x3F, 1f, KEY_TONE_GRAY),
            new KeySpec("F7", 0x40, 1f, KEY_TONE_GRAY),
            new KeySpec("F8", 0x41, 1f, KEY_TONE_GRAY),
            new KeySpec("F9", 0x42), new KeySpec("F10", 0x43),
            new KeySpec("F11", 0x44), new KeySpec("F12", 0x45),

            new KeySpec("1", "!", 0x1E), new KeySpec("2", "@", 0x1F),
            new KeySpec("3", "#", 0x20), new KeySpec("4", "$", 0x21),
            new KeySpec("5", "%", 0x22), new KeySpec("6", "^", 0x23),
            new KeySpec("7", "&", 0x24), new KeySpec("8", "*", 0x25),
            new KeySpec("9", "(", 0x26), new KeySpec("0", ")", 0x27),

            new KeySpec("Q", 0x14), new KeySpec("W", 0x1A),
            new KeySpec("E", 0x08), new KeySpec("R", 0x15),
            new KeySpec("T", 0x17), new KeySpec("Y", 0x1C),
            new KeySpec("U", 0x18), new KeySpec("I", 0x0C),
            new KeySpec("O", 0x12), new KeySpec("P", 0x13),

            new KeySpec("A", 0x04), new KeySpec("S", 0x16),
            new KeySpec("D", 0x07), new KeySpec("F", 0x09),
            new KeySpec("G", 0x0A), new KeySpec("H", 0x0B),
            new KeySpec("J", 0x0D), new KeySpec("K", 0x0E),
            new KeySpec("L", 0x0F),

            new KeySpec("SHIFT ↑", 0xE1, 1.55f, KEY_TONE_GRAY),
            new KeySpec("Z", 0x1D), new KeySpec("X", 0x1B),
            new KeySpec("C", 0x06), new KeySpec("V", 0x19),
            new KeySpec("B", 0x05), new KeySpec("N", 0x11),
            new KeySpec("M", 0x10),
            new KeySpec("←", 0x2A, 1.55f, KEY_TONE_GRAY),

            new KeySpec("CTRL", 0xE0, 1.50f, KEY_TONE_GRAY),
            new KeySpec("ALT", 0xE2, 1.00f, KEY_TONE_GRAY),
            new KeySpec("", 0x2C, 5.50f, KEY_TONE_GRAY),
            new KeySpec("ENTER", 0x28, 2.65f, KEY_TONE_GRAY),

            new KeySpec("-", "_", 0x2D), new KeySpec("=", "+", 0x2E),
            new KeySpec("[", "{", 0x2F), new KeySpec("]", "}", 0x30),
            new KeySpec("\\", "|", 0x31), new KeySpec("HOME", 0x4A),
            new KeySpec("↑", 0x52, 1f, KEY_TONE_GRAY),
            new KeySpec("END", 0x4D), new KeySpec("PAGE\nUP", 0x4B),
            new KeySpec("PAGE\nDOWN", 0x4E),

            new KeySpec("<", ";", 0x36), new KeySpec(">", "\"", 0x37),
            new KeySpec(":", ";", 0x33), new KeySpec("\"", "'", 0x34),
            new KeySpec("/", "?", 0x38),
            new KeySpec("←", 0x50, 1f, KEY_TONE_GRAY),
            new KeySpec("↓", 0x51, 1f, KEY_TONE_GRAY),
            new KeySpec("→", 0x4F, 1f, KEY_TONE_GRAY),
            new KeySpec("DEL.", 0x4C),
            new KeySpec("", SPECIAL_USAGE_MODE_SWITCH)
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

    private static final KeySpec[] BBK5980_KEYS = {
            new KeySpec("开关", 0), new KeySpec("菜单", 1),
            new KeySpec("双解", 2), new KeySpec("十万", 3),
            new KeySpec("中英", 4), new KeySpec("下载", 5),
            new KeySpec("美音", 6), new KeySpec("英音", 7),

            new KeySpec("1", 8), new KeySpec("2", 9),
            new KeySpec("3", 10), new KeySpec("4", 11),
            new KeySpec("5", 12), new KeySpec("6", 13),
            new KeySpec("7", 14), new KeySpec("8", 15),
            new KeySpec("9", 16), new KeySpec("0", 17),

            new KeySpec("Q", 18), new KeySpec("W", 19),
            new KeySpec("E", 20), new KeySpec("R", 21),
            new KeySpec("T", 22), new KeySpec("Y", 23),
            new KeySpec("U", 24), new KeySpec("I", 25),
            new KeySpec("O", 26), new KeySpec("P", 27),
            new KeySpec("空格", 28, 1.35f),

            new KeySpec("A", 29), new KeySpec("S", 30),
            new KeySpec("D", 31), new KeySpec("F", 32),
            new KeySpec("G", 33), new KeySpec("H", 34),
            new KeySpec("J", 35), new KeySpec("K", 36),
            new KeySpec("L", 37),

            new KeySpec("输入", 38, 1.2f), new KeySpec("Z", 39),
            new KeySpec("X", 40), new KeySpec("C", 41),
            new KeySpec("V", 42), new KeySpec("B", 43),
            new KeySpec("N", 44), new KeySpec("M", 45),

            new KeySpec("中英", 46), new KeySpec("帮助", 47),
            new KeySpec("查询", 48), new KeySpec("插入", 49),
            new KeySpec("修改", 50), new KeySpec("删除", 51),
            new KeySpec("退出", 52), new KeySpec("回车", 53, 1.35f),
            new KeySpec("←", 54), new KeySpec("→", 55),
            new KeySpec("↑", 56), new KeySpec("↓", 57),
            new KeySpec("上页", 58), new KeySpec("下页", 59),

            new KeySpec("RESET", 60, 1.4f, KEY_TONE_GRAY)
    };

    private static final KeyboardRow[] BBK_KEY_ROWS = {
            new KeyboardRow(12),
            new KeyboardRow(10),
            new KeyboardRow(10),
            new KeyboardRow(9, 0.05f, 0.05f),
            new KeyboardRow(9),
            new KeyboardRow(4),
            new KeyboardRow(10),
            new KeyboardRow(10)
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

    private static final KeyboardRow[] BBK5980_KEY_ROWS = {
            new KeyboardRow(8, 0.06f, 0.06f),
            new KeyboardRow(10),
            new KeyboardRow(11),
            new KeyboardRow(9, 0.045f, 0.045f),
            new KeyboardRow(8, 0.065f, 0.065f),
            new KeyboardRow(14),
            new KeyboardRow(1, 0.38f, 0.38f)
    };

    private static final int MAX_KEY_COUNT = Math.max(
            Math.max(Math.max(BBK_KEYS.length, SB2K_KEYS.length), YUXING_KEYS.length),
            BBK5980_KEYS.length);

    private static final int[][] BBK5980_SKIN_KEY_RECTS = buildBbk5980SkinKeyRects();

    private static int[][] buildBbk5980SkinKeyRects() {
        int[][] rects = new int[61][4];
        for (int i = 0; i < 8; i++) {
            rects[i] = new int[]{31 * i + 54, 225, 31 * i + 76, 243};
        }
        for (int i = 8; i < 18; i++) {
            int k = i - 8;
            rects[i] = new int[]{31 * k + 25, 249, 31 * k + 45, 270};
        }
        for (int i = 18; i < 29; i++) {
            int k = i - 18;
            rects[i] = new int[]{28 * k + 21, 271, 28 * k + 47, 291};
        }
        for (int i = 29; i < 37; i++) {
            int k = i - 29;
            rects[i] = new int[]{27 * k + 22, 296, 27 * k + 49, 315};
        }
        rects[37] = new int[]{241, 295, 266, 314};
        for (int i = 38; i < 46; i++) {
            int k = i - 38;
            rects[i] = new int[]{29 * k + 21, 320, 29 * k + 47, 339};
        }
        for (int i = 46; i < 52; i++) {
            int k = i - 46;
            rects[i] = new int[]{27 * k + 21, 345, 27 * k + 49, 364};
        }
        rects[52] = new int[]{189, 345, 217, 364};
        rects[53] = new int[]{216, 343, 268, 364};
        rects[54] = new int[]{252, 319, 277, 340};
        rects[55] = new int[]{289, 318, 315, 340};
        rects[56] = new int[]{272, 294, 292, 320};
        rects[57] = new int[]{272, 338, 294, 363};
        rects[58] = new int[]{307, 294, 327, 320};
        rects[59] = new int[]{307, 338, 327, 363};
        rects[60] = new int[]{311, 236, 317, 241};
        return rects;
    }

    private final class GamepadView extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bitmapPaint = new Paint();
        private final Path path = new Path();
        private final RectF rect = new RectF();
        private final RectF modeSwitchRect = new RectF();
        private final Rect bbk5980SkinSrc = new Rect();
        private final Rect bbk5980DownSrc = new Rect();
        private final RectF bbk5980SkinDst = new RectF();
        private final RectF bbk5980KeyDst = new RectF();
        private final RectF[] keyRects;
        private final boolean[] activeKeys = new boolean[256];
        private final boolean[] hardwareKeys = new boolean[256];
        private int activeMask;
        private int mode = MODE_KEYBOARD;
        private int safeBottom;
        private int bbk5980PressedKey = -1;
        private Bitmap bbk5980SkinNormal;
        private Bitmap bbk5980SkinDown;
        private boolean printerPreviewActive;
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
            text.setAntiAlias(false);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTypeface(Typeface.MONOSPACE);
            text.setFakeBoldText(true);
            bitmapPaint.setFilterBitmap(false);
            bitmapPaint.setDither(false);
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

        void setPrinterPreviewActive(boolean active) {
            if (printerPreviewActive == active) return;
            printerPreviewActive = active;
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
            bbk5980PressedKey = -1;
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
            float dpadCy = h * 0.56f;
            float menuY = h * 0.30f;
            float actionRadius = size * 0.50f;

            drawControlPanelBack(canvas, w, h);

            drawDpad(canvas, dpadCx, dpadCy, size);

            drawSlantedPill(canvas, w * 0.41f, menuY, size * 0.98f, size * 0.48f,
                    JOY_SELECT, "Select");
            drawSlantedPill(canvas, w * 0.55f, menuY, size * 0.98f, size * 0.48f,
                    JOY_START, "Start");

            drawTurboAccent(canvas, w * 0.72f, h * 0.32f, actionRadius * 1.08f, "B");
            drawTurboAccent(canvas, w * 0.86f, h * 0.32f, actionRadius * 1.08f, "A");
            drawRoundButton(canvas, w * 0.72f, h * 0.64f, actionRadius, JOY_B, "B");
            drawRoundButton(canvas, w * 0.86f, h * 0.64f, actionRadius, JOY_A, "A");
            layoutPanelModeSwitch(w, h);
            drawPanelModeSwitch(canvas, true);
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
            if (handleModeSwitchTouch(event, action)) {
                return true;
            }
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
            if (isBbk5980Device()) {
                return handleBbk5980SkinKeyboardTouch(event);
            }
            int action = event.getActionMasked();
            int skipIndex = action == MotionEvent.ACTION_POINTER_UP ? event.getActionIndex() : -1;
            if (handleModeSwitchTouch(event, action)) {
                return true;
            }
            if (currentDevice.machine == MACHINE_BBK
                    && (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN)) {
                int pointerIndex = action == MotionEvent.ACTION_POINTER_DOWN
                        ? event.getActionIndex() : 0;
                int usage = keyAt(event.getX(pointerIndex), event.getY(pointerIndex));
                if (usage == SPECIAL_USAGE_MODE_SWITCH) {
                    cycleInputMode();
                    return true;
                }
            }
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
            if (handleModeSwitchTouch(event, action)) {
                return true;
            }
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
            if (currentDevice.machine == MACHINE_BBK) {
                drawBbkKeyboard(canvas);
                return;
            }
            if (isBbk5980Device()) {
                drawBbk5980SkinKeyboard(canvas);
                return;
            }
            KeySpec[] keys = keyboardSpecs();
            KeyboardRow[] rows = keyboardRows();
            float w = getWidth();
            float h = usableHeight();
            float gap = Math.max(dp(3), w * 0.006f);
            boolean sb2kKeyboard = currentDevice.machine == MACHINE_SB2K;
            boolean modeSwitchAllowed = currentDevice.machine != MACHINE_BBK5980;
            float switchReserve = sb2kKeyboard ? Math.max(dp(30), Math.min(dp(38), h * 0.12f)) + gap : 0f;
            float keyH = (h - switchReserve - gap * (rows.length + 1f)) / (rows.length + 0.5f);

            layoutKeyboardRows(keys, rows, w, keyH, gap, gap + switchReserve);
            if (sb2kKeyboard) {
                layoutSb2kKeyboardModeSwitch(w, gap, switchReserve - gap);
                drawPanelModeSwitch(canvas, false);
            }

            for (int i = 0; i < keys.length; i++) {
                KeySpec key = keys[i];
                RectF r = keyRects[i];
                boolean active = activeKeys[key.usage] || hardwareKeys[key.usage];
                fill.setColor(active ? 0xFFFFE08A : 0xFF303741);
                canvas.drawRoundRect(r, dp(5), dp(5), fill);
                stroke.setColor(active ? 0xFF101010 : 0xFF777F8C);
                stroke.setStrokeWidth(active ? dp(2) : Math.max(1f, dp(1)));
                canvas.drawRoundRect(r, dp(5), dp(5), stroke);
                text.setColor(active ? 0xFF15191F : Color.WHITE);
                drawKeyLabel(canvas, r, key.label);
            }
            stroke.setColor(0xFF777F8C);
            stroke.setStrokeWidth(dp(2));
            text.setColor(Color.WHITE);
            if (!sb2kKeyboard && modeSwitchAllowed) {
                layoutPanelModeSwitch(w, h);
                drawPanelModeSwitch(canvas, false);
            } else if (!modeSwitchAllowed) {
                modeSwitchRect.setEmpty();
            }
        }

        private boolean handleBbk5980SkinKeyboardTouch(MotionEvent event) {
            int action = event.getActionMasked();
            int pointerIndex = action == MotionEvent.ACTION_POINTER_DOWN
                    || action == MotionEvent.ACTION_POINTER_UP ? event.getActionIndex() : 0;
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN
                    || action == MotionEvent.ACTION_MOVE) {
                int key = bbk5980SkinKeyAt(event.getX(pointerIndex), event.getY(pointerIndex));
                if (key != bbk5980PressedKey) {
                    bbk5980PressedKey = key;
                    if (key >= 0) {
                        nativeSetKey(key, true);
                        MainActivity.this.stepBbk5980InputImmediately();
                    }
                    invalidate();
                }
                if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                }
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
                bbk5980PressedKey = -1;
                invalidate();
                return true;
            }
            if (action == MotionEvent.ACTION_CANCEL) {
                bbk5980PressedKey = -1;
                invalidate();
                return true;
            }
            return true;
        }

        private void drawBbk5980SkinKeyboard(Canvas canvas) {
            ensureBbk5980SkinBitmaps();
            float w = getWidth();
            float h = usableHeight();
            if (bbk5980SkinNormal == null) {
                fill.setColor(0xFF111719);
                canvas.drawRect(0, 0, w, h, fill);
                drawLabel(canvas, w * 0.5f, h * 0.5f, Math.min(dp(18), h * 0.16f), "BBK5980");
                return;
            }

            bbk5980SkinSrc.set(0, 220, Math.min(360, bbk5980SkinNormal.getWidth()),
                    Math.min(400, bbk5980SkinNormal.getHeight()));
            float srcW = bbk5980SkinSrc.width();
            float srcH = bbk5980SkinSrc.height();
            float scale = Math.min(w / srcW, h / srcH);
            float drawW = srcW * scale;
            float drawH = srcH * scale;
            float left = (w - drawW) * 0.5f;
            float top = (h - drawH) * 0.5f;
            bbk5980SkinDst.set(left, top, left + drawW, top + drawH);

            canvas.drawBitmap(bbk5980SkinNormal, bbk5980SkinSrc, bbk5980SkinDst, bitmapPaint);
            if (bbk5980PressedKey >= 0
                    && bbk5980PressedKey < BBK5980_SKIN_KEY_RECTS.length
                    && bbk5980SkinDown != null) {
                int[] r = BBK5980_SKIN_KEY_RECTS[bbk5980PressedKey];
                bbk5980DownSrc.set(
                        Math.max(0, Math.min(r[0], bbk5980SkinDown.getWidth())),
                        Math.max(0, Math.min(r[1] - 220, bbk5980SkinDown.getHeight())),
                        Math.max(0, Math.min(r[2], bbk5980SkinDown.getWidth())),
                        Math.max(0, Math.min(r[3] - 220, bbk5980SkinDown.getHeight())));
                if (!bbk5980DownSrc.isEmpty()) {
                    bbk5980KeyDst.set(
                            bbk5980SkinDst.left + (r[0] - bbk5980SkinSrc.left) * scale,
                            bbk5980SkinDst.top + (r[1] - bbk5980SkinSrc.top) * scale,
                            bbk5980SkinDst.left + (r[2] - bbk5980SkinSrc.left) * scale,
                            bbk5980SkinDst.top + (r[3] - bbk5980SkinSrc.top) * scale);
                    canvas.drawBitmap(bbk5980SkinDown, bbk5980DownSrc, bbk5980KeyDst, bitmapPaint);
                }
            }
        }

        private void ensureBbk5980SkinBitmaps() {
            if (bbk5980SkinNormal != null && bbk5980SkinDown != null) return;
            if (bbk5980SkinNormal == null) {
                bbk5980SkinNormal = decodeBbk5980AssetBitmap("skin_n.bmp");
            }
            if (bbk5980SkinDown == null) {
                bbk5980SkinDown = decodeBbk5980AssetBitmap("skin_d.bmp");
            }
        }

        private Bitmap decodeBbk5980AssetBitmap(String name) {
            try (InputStream in = getAssets().open(BBK5980_PROFILE.assetDir + "/" + name)) {
                Bitmap decoded = BitmapFactory.decodeStream(in);
                return makeBbk5980TransparentSkin(decoded);
            } catch (Exception e) {
                appendDebugLog("bbk5980 skin bitmap missing: " + name + " " + e.getMessage());
                return null;
            }
        }

        private Bitmap makeBbk5980TransparentSkin(Bitmap source) {
            if (source == null) return null;
            int width = source.getWidth();
            int height = source.getHeight();
            int[] pixels = new int[width * height];
            source.getPixels(pixels, 0, width, 0, 0, width, height);
            boolean changed = false;
            for (int i = 0; i < pixels.length; i++) {
                if (isBbk5980TransparentPixel(pixels[i])) {
                    pixels[i] = Color.TRANSPARENT;
                    changed = true;
                }
            }
            if (!changed) return source;
            Bitmap result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            result.setPixels(pixels, 0, width, 0, 0, width, height);
            return result;
        }

        private boolean isBbk5980TransparentPixel(int color) {
            int red = Color.red(color);
            int green = Color.green(color);
            int blue = Color.blue(color);
            return red >= 235 && green <= 45 && blue >= 235;
        }

        private int bbk5980SkinKeyAt(float x, float y) {
            if (bbk5980SkinDst.isEmpty()) {
                float w = getWidth();
                float h = usableHeight();
                float scale = Math.min(w / 360f, h / 180f);
                float drawW = 360f * scale;
                float drawH = 180f * scale;
                bbk5980SkinDst.set((w - drawW) * 0.5f, (h - drawH) * 0.5f,
                        (w + drawW) * 0.5f, (h + drawH) * 0.5f);
            }
            if (!bbk5980SkinDst.contains(x, y)) return -1;
            float scaleX = bbk5980SkinDst.width() / 360f;
            float scaleY = bbk5980SkinDst.height() / 180f;
            float skinX = (x - bbk5980SkinDst.left) / scaleX;
            float skinY = (y - bbk5980SkinDst.top) / scaleY + 220f;
            for (int i = 0; i < BBK5980_SKIN_KEY_RECTS.length; i++) {
                int[] r = BBK5980_SKIN_KEY_RECTS[i];
                if (skinX >= r[0] && skinX <= r[2] && skinY >= r[1] && skinY <= r[3]) {
                    return i;
                }
            }
            return -1;
        }

        private void drawBbkKeyboard(Canvas canvas) {
            KeySpec[] keys = BBK_KEYS;
            KeyboardRow[] rows = BBK_KEY_ROWS;
            float w = getWidth();
            float h = usableHeight();
            float outerPad = Math.max(dp(8), w * 0.018f);
            float titleH = !printerPreviewActive && h > dp(245)
                    ? Math.min(dp(64), h * 0.20f) : 0f;
            if (titleH > 0f) {
                drawBbkTitle(canvas, outerPad, titleH, w);
            }

            rect.set(outerPad, titleH + dp(4), w - outerPad, h - dp(8));
            fill.setColor(0xFF252525);
            canvas.drawRoundRect(rect, dp(8), dp(8), fill);
            stroke.setColor(0x33222222);
            stroke.setStrokeWidth(Math.max(1f, dp(1)));
            canvas.drawRoundRect(rect, dp(8), dp(8), stroke);

            float pad = Math.max(dp(8), rect.width() * 0.018f);
            float gap = Math.max(dp(4), rect.width() * 0.010f);
            float keyH = (rect.height() - pad * 2f - gap * (rows.length - 1f)) / rows.length;
            layoutBbkKeyboardRows(keys, rows, rect.left + pad, rect.top + pad,
                    rect.width() - pad * 2f, keyH, gap);

            for (int i = 0; i < keys.length; i++) {
                KeySpec key = keys[i];
                RectF r = keyRects[i];
                if (r.isEmpty()) continue;
                boolean active = key.usage >= 0 && key.usage < activeKeys.length
                        && (activeKeys[key.usage] || hardwareKeys[key.usage]);
                drawBbkKey(canvas, r, key, active);
            }
            text.setColor(Color.WHITE);
            stroke.setColor(0xFF777F8C);
            stroke.setStrokeWidth(dp(2));
        }

        private void drawBbkTitle(Canvas canvas, float pad, float titleH, float w) {
            float baseY = titleH * 0.64f;
            text.setTypeface(Typeface.DEFAULT_BOLD);
            text.setAntiAlias(true);
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(Math.min(dp(28), titleH * 0.58f));
            float x = Math.max(pad, w * 0.22f);
            text.setColor(0xFF3448E5);
            canvas.drawText("BBK", x, baseY, text);
            float nextX = x + text.measureText("BBK") + dp(16);
            text.setColor(0xFF737373);
            canvas.drawText("EMULATOR", nextX, baseY, text);
            text.setTypeface(Typeface.MONOSPACE);
            text.setAntiAlias(false);
            text.setTextAlign(Paint.Align.CENTER);
        }

        private void layoutBbkKeyboardRows(KeySpec[] keys, KeyboardRow[] rows,
                                           float x, float y, float width, float keyH, float gap) {
            int index = 0;
            float rowY = y;
            for (KeyboardRow row : rows) {
                float rowX = x + width * row.leftInset;
                float rowW = width * (1f - row.leftInset - row.rightInset);
                index = layoutRow(keys, index, rowX, rowY, rowW, keyH, gap, row.count);
                rowY += keyH + gap;
            }
            while (index < keyRects.length) {
                keyRects[index].setEmpty();
                index++;
            }
        }

        private void drawBbkKey(Canvas canvas, RectF r, KeySpec key, boolean active) {
            int bg = key.tone == KEY_TONE_GRAY ? 0xFFC9C9C9 : 0xFFFDFDFD;
            if (active) bg = key.tone == KEY_TONE_GRAY ? 0xFFFFD66B : 0xFFFFE8A3;
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(bg);
            canvas.drawRoundRect(r, dp(6), dp(6), fill);
            stroke.setColor(active ? 0xFF111111 : 0x22000000);
            stroke.setStrokeWidth(active ? Math.max(2f, dp(2)) : Math.max(1f, dp(1)));
            canvas.drawRoundRect(r, dp(6), dp(6), stroke);
            if (active) {
                RectF inner = new RectF(r);
                inner.inset(dp(2), dp(2));
                stroke.setColor(0xAAFFFFFF);
                stroke.setStrokeWidth(Math.max(1f, dp(1)));
                canvas.drawRoundRect(inner, dp(4), dp(4), stroke);
            }

            text.setColor(0xFF505050);
            text.setTypeface(Typeface.MONOSPACE);
            text.setFakeBoldText(false);
            text.setAntiAlias(false);
            if (key.usage == SPECIAL_USAGE_MODE_SWITCH) {
                modeSwitchRect.set(r);
                drawModeGlyphButton(canvas, r, MODE_KEYBOARD, false, true);
            } else {
                drawBbkKeyLabel(canvas, r, key);
            }
            text.setFakeBoldText(true);
        }

        private void drawBbkKeyLabel(Canvas canvas, RectF r, KeySpec key) {
            String label = key.label == null ? "" : key.label;
            if (label.isEmpty() && key.usage == 0x2C) return;
            String[] lines = label.split("\\n", -1);
            float available = Math.max(1f, r.width() - dp(8));
            float mainSize = Math.min(dp(24), r.height() * (lines.length > 1 ? 0.30f : 0.54f));
            if (key.secondary != null && !key.secondary.isEmpty()) {
                mainSize = Math.min(dp(22), r.height() * 0.52f);
            } else if (label.length() >= 5) {
                mainSize = Math.min(dp(11), r.height() * 0.30f);
            }
            mainSize = fitBbkTextSize(lines, mainSize, dp(7), available);
            text.setTextSize(mainSize);
            text.setTextAlign(Paint.Align.CENTER);
            if (lines.length > 1) {
                Paint.FontMetrics fm = text.getFontMetrics();
                float lineH = fm.descent - fm.ascent;
                float startY = r.centerY() - lineH * 0.5f;
                for (int i = 0; i < lines.length; i++) {
                    canvas.drawText(lines[i], r.centerX(),
                            startY + i * lineH - (fm.ascent + fm.descent) * 0.5f, text);
                }
            } else {
                drawLabel(canvas, r.centerX(), r.centerY(), mainSize, label);
            }
            if (key.secondary != null && !key.secondary.isEmpty()) {
                float secondarySize = fitBbkTextSize(new String[]{key.secondary},
                        Math.min(dp(9), r.height() * 0.24f), dp(5), r.width() * 0.42f);
                text.setTextSize(secondarySize);
                text.setTextAlign(Paint.Align.RIGHT);
                canvas.drawText(key.secondary, r.right - dp(5), r.top + dp(9), text);
                text.setTextAlign(Paint.Align.CENTER);
            }
        }

        private float fitBbkTextSize(String[] lines, float preferred, float minimum, float available) {
            text.setTextSize(preferred);
            float widest = 0f;
            for (String line : lines) {
                widest = Math.max(widest, text.measureText(line));
            }
            if (widest <= available) {
                return preferred;
            }
            return Math.max(minimum, preferred * available / widest);
        }

        private void drawBbkMouseGlyph(Canvas canvas, RectF r) {
            float size = Math.min(r.width(), r.height()) * 0.72f;
            float cx = r.centerX();
            float cy = r.centerY();
            RectF body = new RectF(cx - size * 0.34f, cy - size * 0.48f,
                    cx + size * 0.34f, cy + size * 0.48f);
            stroke.setColor(0xFF111111);
            stroke.setStrokeWidth(Math.max(1f, dp(1)));
            canvas.drawRoundRect(body, size * 0.28f, size * 0.28f, stroke);
            canvas.drawLine(cx, body.top, cx, body.top + body.height() * 0.34f, stroke);
            canvas.drawLine(body.left, body.top + body.height() * 0.36f,
                    body.right, body.top + body.height() * 0.36f, stroke);
            canvas.drawCircle(cx, body.top + body.height() * 0.25f,
                    Math.max(1f, size * 0.035f), stroke);
        }

        private KeyboardRow[] keyboardRows() {
            if (isBbk5980Device()) return BBK5980_KEY_ROWS;
            if (isYuxingDevice(currentDevice)) return YUXING_KEY_ROWS;
            return currentDevice.machine == MACHINE_SB2K ? SB2K_KEY_ROWS : BBK_KEY_ROWS;
        }

        private void layoutKeyboardRows(KeySpec[] keys, KeyboardRow[] rows,
                                        float w, float keyH, float gap) {
            layoutKeyboardRows(keys, rows, w, keyH, gap, gap);
        }

        private void layoutKeyboardRows(KeySpec[] keys, KeyboardRow[] rows,
                                        float w, float keyH, float gap, float startY) {
            float y = startY;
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

        private void layoutSb2kKeyboardModeSwitch(float w, float gap, float reserveHeight) {
            float height = Math.max(dp(26), Math.min(dp(34), reserveHeight));
            float width = Math.max(dp(46), Math.min(dp(58), w * 0.13f));
            float top = Math.max(gap, (reserveHeight - height) * 0.5f + gap * 0.5f);
            float cx = w * 0.5f;
            modeSwitchRect.set(cx - width * 0.5f, top, cx + width * 0.5f, top + height);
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
            drawControlPanelBack(canvas, w, h);
            layoutPanelModeSwitch(w, h);

            rect.set(dp(14), dp(12), w - dp(14), h * 0.72f);
            fill.setColor(0xFF242424);
            canvas.drawRoundRect(rect, dp(8), dp(8), fill);
            stroke.setColor(0x22222222);
            canvas.drawRoundRect(rect, dp(8), dp(8), stroke);
            stroke.setColor(0xFFE8E8E8);
            stroke.setStrokeWidth(Math.max(1f, dp(1)));
            canvas.drawLine(rect.left + dp(16), rect.bottom - dp(28),
                    rect.right - dp(16), rect.bottom - dp(28), stroke);
            drawLabel(canvas, rect.centerX(), rect.centerY(),
                    Math.min(32f, rect.height() * 0.26f), "触摸区");

            float buttonTop = h * 0.76f;
            float buttonBottom = h - dp(14);
            float gap = dp(1);
            float left = dp(18);
            float right = w - dp(18);
            float buttonW = (right - left - gap * 2f) / 3f;

            rect.set(left, buttonTop, left + buttonW, buttonBottom);
            fill.setColor(leftMouseDown || (mouseButtons & MOUSE_LEFT) != 0 ? 0xFF3D4C43 : 0x00242424);
            canvas.drawRect(rect, fill);
            drawLabel(canvas, rect.centerX(), rect.centerY(), Math.min(28f, rect.height() * 0.52f), "左键");

            rect.set(left + buttonW + gap, buttonTop, left + buttonW * 2f + gap, buttonBottom);
            fill.setColor(middleMouseDown ? 0xFF3D4C43 : 0x00242424);
            canvas.drawRect(rect, fill);
            stroke.setColor(0xFFE8E8E8);
            canvas.drawLine(rect.left, rect.top + dp(4), rect.left, rect.bottom - dp(4), stroke);
            canvas.drawLine(rect.right, rect.top + dp(4), rect.right, rect.bottom - dp(4), stroke);
            drawLabel(canvas, rect.centerX(), rect.centerY(), Math.min(28f, rect.height() * 0.52f), "中键");

            rect.set(left + buttonW * 2f + gap * 2f, buttonTop, right, buttonBottom);
            fill.setColor(rightMouseDown ? 0xFF3D4C43 : 0x00242424);
            canvas.drawRect(rect, fill);
            drawLabel(canvas, rect.centerX(), rect.centerY(), Math.min(28f, rect.height() * 0.52f), "右键");
            drawPanelModeSwitch(canvas, true);
            stroke.setColor(0xFF777F8C);
            stroke.setStrokeWidth(dp(2));
        }

        private boolean handleModeSwitchTouch(MotionEvent event, int action) {
            if (action != MotionEvent.ACTION_DOWN && action != MotionEvent.ACTION_POINTER_DOWN) {
                return false;
            }
            if (modeSwitchRect.isEmpty()) {
                layoutPanelModeSwitch(getWidth(), usableHeight());
            }
            int pointerIndex = action == MotionEvent.ACTION_POINTER_DOWN
                    ? event.getActionIndex() : 0;
            if (!modeSwitchRect.contains(event.getX(pointerIndex), event.getY(pointerIndex))) {
                return false;
            }
            cycleInputMode();
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            return true;
        }

        private void layoutPanelModeSwitch(float w, float h) {
            float width = Math.max(dp(42), Math.min(dp(56), w * 0.13f));
            float height = Math.max(dp(36), Math.min(dp(48), h * 0.18f));
            float right = w - dp(18);
            float bottom = h - dp(18);
            modeSwitchRect.set(right - width, bottom - height, right, bottom);
        }

        private void drawPanelModeSwitch(Canvas canvas, boolean muted) {
            drawModeGlyphButton(canvas, modeSwitchRect, mode, muted, false);
        }

        private void drawModeGlyphButton(Canvas canvas, RectF r, int drawMode,
                                         boolean muted, boolean keyboardKey) {
            if (r.isEmpty()) return;
            int alpha = muted ? 118 : 255;
            int bg = keyboardKey ? 0xFFFDFDFD : 0xFF1E2935;
            int fg = keyboardKey ? 0xFF111111 : 0xFFDCE6F1;
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(withAlpha(bg, alpha));
            canvas.drawRoundRect(r, dp(6), dp(6), fill);
            stroke.setColor(withAlpha(keyboardKey ? 0x22000000 : 0xFF94A2B4, alpha));
            stroke.setStrokeWidth(Math.max(1f, dp(1)));
            canvas.drawRoundRect(r, dp(6), dp(6), stroke);
            fill.setColor(withAlpha(fg, alpha));
            stroke.setColor(withAlpha(fg, alpha));
            stroke.setStrokeWidth(Math.max(1f, dp(1)));
            RectF iconRect = new RectF(r);
            if (!keyboardKey) {
                float insetX = r.width() * 0.16f;
                float insetY = r.height() * 0.16f;
                iconRect.inset(insetX, insetY);
            }
            if (drawMode == MODE_KEYBOARD) {
                drawKeyboardGlyph(canvas, iconRect);
            } else if (drawMode == MODE_MOUSE) {
                drawMouseGlyph(canvas, iconRect);
            } else {
                drawGamepadGlyph(canvas, iconRect);
            }
            stroke.setColor(0xFF777F8C);
            stroke.setStrokeWidth(dp(2));
        }

        private void drawKeyboardGlyph(Canvas canvas, RectF r) {
            RectF body = new RectF(r.left + r.width() * 0.19f, r.top + r.height() * 0.30f,
                    r.right - r.width() * 0.19f, r.bottom - r.height() * 0.25f);
            canvas.drawRoundRect(body, dp(2), dp(2), stroke);
            float keyW = body.width() * 0.13f;
            float keyH = body.height() * 0.13f;
            for (int row = 0; row < 3; row++) {
                for (int col = 0; col < 4; col++) {
                    float x = body.left + body.width() * (0.14f + col * 0.19f);
                    float y = body.top + body.height() * (0.22f + row * 0.22f);
                    canvas.drawRoundRect(new RectF(x, y, x + keyW, y + keyH),
                            dp(1), dp(1), fill);
                }
            }
        }

        private void drawMouseGlyph(Canvas canvas, RectF r) {
            float w = r.width();
            float h = r.height();
            RectF body = new RectF(r.left + w * 0.34f, r.top + h * 0.18f,
                    r.right - w * 0.34f, r.bottom - h * 0.18f);
            canvas.drawRoundRect(body, w * 0.16f, w * 0.16f, stroke);
            canvas.drawLine(body.centerX(), body.top, body.centerX(),
                    body.top + body.height() * 0.36f, stroke);
            canvas.drawLine(body.left, body.top + body.height() * 0.37f,
                    body.right, body.top + body.height() * 0.37f, stroke);
            canvas.drawCircle(body.centerX(), body.top + body.height() * 0.25f,
                    Math.max(1f, Math.min(w, h) * 0.035f), fill);
        }

        private void drawGamepadGlyph(Canvas canvas, RectF r) {
            float w = r.width();
            float h = r.height();
            RectF body = new RectF(r.left + w * 0.17f, r.top + h * 0.34f,
                    r.right - w * 0.17f, r.bottom - h * 0.22f);
            canvas.drawRoundRect(body, h * 0.16f, h * 0.16f, stroke);
            canvas.drawRect(r.left + w * 0.30f, r.top + h * 0.51f,
                    r.left + w * 0.43f, r.top + h * 0.57f, fill);
            canvas.drawRect(r.left + w * 0.345f, r.top + h * 0.45f,
                    r.left + w * 0.385f, r.top + h * 0.63f, fill);
            canvas.drawCircle(r.left + w * 0.62f, r.top + h * 0.51f,
                    Math.max(1f, Math.min(w, h) * 0.055f), fill);
            canvas.drawCircle(r.left + w * 0.72f, r.top + h * 0.60f,
                    Math.max(1f, Math.min(w, h) * 0.055f), fill);
        }

        private int withAlpha(int color, int alpha) {
            return (Math.max(0, Math.min(255, alpha)) << 24) | (color & 0x00FFFFFF);
        }

        private int hitTest(float x, float y) {
            float w = getWidth();
            float h = usableHeight();
            float size = controlSize(w, h);
            float dpadCx = w * 0.23f;
            float dpadCy = h * 0.56f;
            float menuY = h * 0.30f;
            float actionRadius = size * 0.50f;

            if (rectHit(x, y, dpadCx, dpadCy - size, size * 1.08f, size * 0.86f)) return JOY_UP;
            if (rectHit(x, y, dpadCx, dpadCy + size, size * 1.08f, size * 0.86f)) return JOY_DOWN;
            if (rectHit(x, y, dpadCx - size, dpadCy, size * 1.08f, size * 0.86f)) return JOY_LEFT;
            if (rectHit(x, y, dpadCx + size, dpadCy, size * 1.08f, size * 0.86f)) return JOY_RIGHT;
            if (rectHit(x, y, w * 0.41f, menuY, size * 1.45f, size * 1.10f)) {
                return JOY_SELECT;
            }
            if (rectHit(x, y, w * 0.55f, menuY, size * 1.45f, size * 1.10f)) {
                return JOY_START;
            }
            if (circleHit(x, y, w * 0.72f, h * 0.32f, actionRadius * 1.35f)) {
                return JOY_B;
            }
            if (circleHit(x, y, w * 0.86f, h * 0.32f, actionRadius * 1.35f)) {
                return JOY_A;
            }
            if (circleHit(x, y, w * 0.72f, h * 0.64f, actionRadius * 1.35f)) {
                return JOY_B;
            }
            if (circleHit(x, y, w * 0.86f, h * 0.64f, actionRadius * 1.35f)) {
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

        private void drawControlPanelBack(Canvas canvas, float w, float h) {
            rect.set(dp(8), dp(8), w - dp(8), h - dp(8));
            fill.setColor(0xFF252525);
            canvas.drawRoundRect(rect, dp(8), dp(8), fill);
            stroke.setColor(0x33222222);
            stroke.setStrokeWidth(Math.max(1f, dp(1)));
            canvas.drawRoundRect(rect, dp(8), dp(8), stroke);
            stroke.setColor(0xFF777F8C);
            stroke.setStrokeWidth(dp(2));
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

        private void drawSlantedPill(Canvas canvas, float cx, float cy, float width, float height,
                                     int bit, String label) {
            boolean active = (activeMask & bit) != 0;
            canvas.save();
            canvas.rotate(45f, cx, cy);
            rect.set(cx - width * 0.5f, cy - height * 0.5f,
                    cx + width * 0.5f, cy + height * 0.5f);
            fill.setColor(active ? 0xFFFF3A3A : (bit == JOY_START ? 0xFFFF3030 : 0xFFE0E3E8));
            stroke.setColor(0xFF050505);
            stroke.setStrokeWidth(dp(2));
            canvas.drawRoundRect(rect, height * 0.45f, height * 0.45f, fill);
            canvas.drawRoundRect(rect, height * 0.45f, height * 0.45f, stroke);
            canvas.restore();
            stroke.setColor(0xFF777F8C);
            drawLabel(canvas, cx, cy + height * 1.05f,
                    Math.min(14f, height * 0.46f), label.toUpperCase(Locale.US));
        }

        private void drawTurboAccent(Canvas canvas, float cx, float cy, float radius, String label) {
            fill.setColor(0xFFFF3030);
            stroke.setColor(0xFF050505);
            stroke.setStrokeWidth(dp(2));
            canvas.drawCircle(cx, cy, radius, fill);
            canvas.drawCircle(cx, cy, radius, stroke);
            text.setColor(Color.WHITE);
            drawLabel(canvas, cx, cy, radius * 0.54f, label);
            stroke.setColor(0xFF777F8C);
        }

        private void drawRoundButton(Canvas canvas, float cx, float cy, float radius,
                                     int bit, String label) {
            fill.setColor((activeMask & bit) != 0 ? 0xFFEFEFEF : 0xFFDDE0E4);
            stroke.setColor(0xFF050505);
            stroke.setStrokeWidth(dp(2));
            canvas.drawCircle(cx, cy, radius, fill);
            canvas.drawCircle(cx, cy, radius, stroke);
            text.setColor(0xFF101010);
            drawLabel(canvas, cx, cy, radius * 0.58f, label);
            text.setColor(Color.WHITE);
            stroke.setColor(0xFF777F8C);
        }

        private void drawDpad(Canvas canvas, float cx, float cy, float size) {
            float armWidth = size * 1.14f;
            float armHeight = size * 0.88f;
            drawDpadArm(canvas, cx, cy - size, armWidth, armHeight, JOY_UP, 0);
            drawDpadArm(canvas, cx, cy + size, armWidth, armHeight, JOY_DOWN, 1);
            drawDpadArm(canvas, cx - size, cy, armWidth, armHeight, JOY_LEFT, 2);
            drawDpadArm(canvas, cx + size, cy, armWidth, armHeight, JOY_RIGHT, 3);
            fill.setColor(0xFFE0E3E8);
            rect.set(cx - armHeight * 0.56f, cy - armHeight * 0.56f,
                    cx + armHeight * 0.56f, cy + armHeight * 0.56f);
            canvas.drawRect(rect, fill);
        }

        private void drawDpadArm(Canvas canvas, float cx, float cy, float width, float height,
                                 int bit, int direction) {
            fill.setColor((activeMask & bit) != 0 ? 0xFFF5F5F5 : 0xFFE0E3E8);
            stroke.setColor(0xFF050505);
            stroke.setStrokeWidth(dp(2));
            rect.set(cx - width * 0.5f, cy - height * 0.5f,
                    cx + width * 0.5f, cy + height * 0.5f);
            canvas.drawRoundRect(rect, height * 0.24f, height * 0.24f, fill);
            canvas.drawRoundRect(rect, height * 0.24f, height * 0.24f, stroke);
            drawArrow(canvas, cx, cy, height * 0.24f, direction);
            stroke.setColor(0xFF777F8C);
        }

        private void drawArrow(Canvas canvas, float cx, float cy, float size, int direction) {
            fill.setColor(0xFF050505);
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
