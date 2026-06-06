#include <jni.h>
#include <cstdint>
#include <cstdio>

#include "ergo/ergo_core_stub.h"
#include "ergo_core/LPC_D6_SYNTH.H"

extern "C" int bbk_android_load_rom_path(const char* rom_path, const char* disk_path);
extern "C" int bbk_android_load_machine_path(int machine, const char* rom_path, const char* disk_path);
extern "C" void bbk_android_unload();
extern "C" int bbk_android_step_frame();
extern "C" int bbk_android_copy_frame(uint32_t* target, int pixel_count);
extern "C" int bbk_android_frame_width();
extern "C" int bbk_android_frame_height();
extern "C" int bbk_android_is_loaded();
extern "C" void bbk_android_set_joypad(int player, int mask);
extern "C" void bbk_android_set_key(int usage, int pressed);
extern "C" void bbk_android_set_mouse(int buttons, int dx, int dy);
extern "C" int bbk_android_audio_sample_rate();
extern "C" int bbk_android_read_audio(int source, short* out, int max_samples);
extern "C" const char* bbk_android_debug_stats();
extern "C" long long bbk_android_frame_serial();
extern "C" int bbk_android_disk_access();
extern "C" int bbk_android_disk_dirty();
extern "C" int bbk_android_save_disk_image();
extern "C" int bbk_android_mouse_requested();
extern "C" const char* bbk_android_last_error();
extern "C" void bbk_android_set_debug_log_path(const char* path);
extern "C" int bbk_android_read_printer_events(unsigned char* target, int max_bytes);
extern "C" int bbk_android_swap_disk_image(const char* disk_path);
extern "C" int bbk_nsf_sample_rate(void);
extern "C" int bbk_nsf_load_path(const char* path);
extern "C" int bbk_nsf_select_track(int track);
extern "C" int bbk_nsf_start(void);
extern "C" void bbk_nsf_stop(void);
extern "C" void bbk_nsf_release(void);
extern "C" int bbk_nsf_read_audio(short* out, int max_samples);
extern "C" int bbk_nsf_read_waveform(short* out, int max_frames);
extern "C" int bbk_nsf_read_pulse_timers(int* out, int max_count);
extern "C" int bbk_nsf_read_apu_telemetry(int* out, int max_count);
extern "C" void bbk_nsf_set_muted_channels(int mask);
extern "C" const char* bbk_nsf_last_error(void);
extern "C" int bbk_bbk_img_music_sample_rate(void);
extern "C" int bbk_bbk_img_music_load_path(const char* path);
extern "C" int bbk_bbk_img_music_start(int track);
extern "C" int bbk_bbk_img_music_track_count(void);
extern "C" const char* bbk_bbk_img_music_track_label(int track);
extern "C" void bbk_bbk_img_music_stop(void);
extern "C" void bbk_bbk_img_music_release(void);
extern "C" int bbk_bbk_img_music_read_audio(short* out, int max_samples);
extern "C" int bbk_bbk_img_music_read_waveform(short* out, int max_frames);
extern "C" int bbk_bbk_img_music_read_pulse_timers(int* out, int max_count);
extern "C" int bbk_bbk_img_music_read_apu_telemetry(int* out, int max_count);
extern "C" void bbk_bbk_img_music_set_muted_channels(int mask);
extern "C" const char* bbk_bbk_img_music_last_error(void);
extern "C" int bbk_nes_nsf_rip_path(
        const char* nes_path, const char* nsf_output_path, char* report, int report_bytes);
extern "C" const char* bbk_nes_nsf_last_error(void);

struct LpcD6LabFeed {
    const unsigned char* data;
    int size;
    int offset;
};

static int lpc_d6_lab_feed(void* host, unsigned char* food) {
    LpcD6LabFeed* feed = static_cast<LpcD6LabFeed*>(host);
    if (!feed || !food || feed->offset >= feed->size) {
        return LPC_CMD_STOP;
    }
    *food = feed->data[feed->offset++];
    return LPC_CMD_PAYLOAD;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeStatus(JNIEnv* env, jclass) {
    return env->NewStringUTF(bbk_core_status());
}

extern "C" JNIEXPORT void JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeSetDebugLogPath(
        JNIEnv* env, jclass, jstring path) {
    const char* native_path = path ? env->GetStringUTFChars(path, nullptr) : nullptr;
    bbk_android_set_debug_log_path(native_path);
    if (path && native_path) env->ReleaseStringUTFChars(path, native_path);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeLoadRomPath(
        JNIEnv* env, jclass, jstring romPath, jstring diskPath) {
    const char* rom = romPath ? env->GetStringUTFChars(romPath, nullptr) : nullptr;
    const char* disk = diskPath ? env->GetStringUTFChars(diskPath, nullptr) : nullptr;

    const int result = bbk_android_load_rom_path(rom, disk);

    if (romPath && rom) env->ReleaseStringUTFChars(romPath, rom);
    if (diskPath && disk) env->ReleaseStringUTFChars(diskPath, disk);
    return result;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeLoadMachinePath(
        JNIEnv* env, jclass, jint machine, jstring romPath, jstring diskPath) {
    const char* rom = romPath ? env->GetStringUTFChars(romPath, nullptr) : nullptr;
    const char* disk = diskPath ? env->GetStringUTFChars(diskPath, nullptr) : nullptr;

    const int result = bbk_android_load_machine_path(machine, rom, disk);

    if (romPath && rom) env->ReleaseStringUTFChars(romPath, rom);
    if (diskPath && disk) env->ReleaseStringUTFChars(diskPath, disk);
    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeUnload(JNIEnv*, jclass) {
    bbk_android_unload();
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeStepFrame(JNIEnv*, jclass) {
    return bbk_android_step_frame() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeFrameWidth(JNIEnv*, jclass) {
    return bbk_android_frame_width();
}

extern "C" JNIEXPORT jint JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeFrameHeight(JNIEnv*, jclass) {
    return bbk_android_frame_height();
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeIsLoaded(JNIEnv*, jclass) {
    return bbk_android_is_loaded() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeSetJoypad(JNIEnv*, jclass, jint player, jint mask) {
    bbk_android_set_joypad(player, mask);
}

extern "C" JNIEXPORT void JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeSetKey(JNIEnv*, jclass, jint usage, jboolean pressed) {
    bbk_android_set_key(usage, pressed == JNI_TRUE ? 1 : 0);
}

extern "C" JNIEXPORT void JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeSetMouse(
        JNIEnv*, jclass, jint buttons, jint dx, jint dy) {
    bbk_android_set_mouse(buttons, dx, dy);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeAudioSampleRate(JNIEnv*, jclass) {
    return bbk_android_audio_sample_rate();
}

extern "C" JNIEXPORT jint JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeReadAudio(
        JNIEnv* env, jclass, jint source, jshortArray target, jint maxSamples) {
    if (!target || maxSamples <= 0) return 0;

    const int capacity = env->GetArrayLength(target);
    if (capacity <= 0) return 0;
    if (maxSamples > capacity) maxSamples = capacity;

    jshort* data = env->GetShortArrayElements(target, nullptr);
    if (!data) return 0;
    const int read = bbk_android_read_audio(
            source, reinterpret_cast<short*>(data), maxSamples);
    env->ReleaseShortArrayElements(target, data, 0);
    return read;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeNsfSampleRate(JNIEnv*, jclass) {
    return bbk_nsf_sample_rate();
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeNsfLoad(
        JNIEnv* env, jclass, jstring path) {
    const char* native_path = path ? env->GetStringUTFChars(path, nullptr) : nullptr;
    const int result = bbk_nsf_load_path(native_path);
    if (path && native_path) env->ReleaseStringUTFChars(path, native_path);
    return result ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeNsfSelectTrack(JNIEnv*, jclass, jint track) {
    return bbk_nsf_select_track(track) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeNsfStart(JNIEnv*, jclass) {
    return bbk_nsf_start() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeNsfStop(JNIEnv*, jclass) {
    bbk_nsf_stop();
}

extern "C" JNIEXPORT void JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeNsfRelease(JNIEnv*, jclass) {
    bbk_nsf_release();
}

extern "C" JNIEXPORT jint JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeNsfReadAudio(
        JNIEnv* env, jclass, jshortArray target, jint maxSamples) {
    if (!target || maxSamples <= 0) return 0;

    const int capacity = env->GetArrayLength(target);
    if (capacity <= 0) return 0;
    if (maxSamples > capacity) maxSamples = capacity;

    jshort* data = env->GetShortArrayElements(target, nullptr);
    if (!data) return 0;
    const int read = bbk_nsf_read_audio(reinterpret_cast<short*>(data), maxSamples);
    env->ReleaseShortArrayElements(target, data, 0);
    return read;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeNsfLastError(JNIEnv* env, jclass) {
    return env->NewStringUTF(bbk_nsf_last_error());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeNsfReadWaveform(
        JNIEnv* env, jclass, jshortArray target, jint maxFrames) {
    if (!target || maxFrames <= 0) return 0;

    const int capacity = env->GetArrayLength(target);
    if (capacity <= 0) return 0;
    const int maxByCapacity = capacity / 4;
    if (maxFrames > maxByCapacity) maxFrames = maxByCapacity;
    if (maxFrames <= 0) return 0;

    jshort* data = env->GetShortArrayElements(target, nullptr);
    if (!data) return 0;
    const int read = bbk_nsf_read_waveform(reinterpret_cast<short*>(data), maxFrames);
    env->ReleaseShortArrayElements(target, data, 0);
    return read;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeNsfReadPulseTimers(
        JNIEnv* env, jclass, jintArray target) {
    if (!target) return 0;
    const int capacity = env->GetArrayLength(target);
    if (capacity <= 0) return 0;
    jint* data = env->GetIntArrayElements(target, nullptr);
    if (!data) return 0;
    const int read = bbk_nsf_read_pulse_timers(reinterpret_cast<int*>(data), capacity);
    env->ReleaseIntArrayElements(target, data, 0);
    return read;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeNsfReadApuTelemetry(
        JNIEnv* env, jclass, jintArray target) {
    if (!target) return 0;
    const int capacity = env->GetArrayLength(target);
    if (capacity <= 0) return 0;
    jint* data = env->GetIntArrayElements(target, nullptr);
    if (!data) return 0;
    const int read = bbk_nsf_read_apu_telemetry(reinterpret_cast<int*>(data), capacity);
    env->ReleaseIntArrayElements(target, data, 0);
    return read;
}

extern "C" JNIEXPORT void JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeNsfSetMutedChannels(JNIEnv*, jclass, jint mask) {
    bbk_nsf_set_muted_channels(mask);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeBbkImgMusicSampleRate(JNIEnv*, jclass) {
    return bbk_bbk_img_music_sample_rate();
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeBbkImgMusicLoad(
        JNIEnv* env, jclass, jstring path) {
    const char* native_path = path ? env->GetStringUTFChars(path, nullptr) : nullptr;
    const int result = bbk_bbk_img_music_load_path(native_path);
    if (path && native_path) env->ReleaseStringUTFChars(path, native_path);
    return result ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeBbkImgMusicStart(JNIEnv*, jclass, jint track) {
    return bbk_bbk_img_music_start(track) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeBbkImgMusicTrackCount(JNIEnv*, jclass) {
    return bbk_bbk_img_music_track_count();
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeBbkImgMusicTrackLabel(
        JNIEnv* env, jclass, jint track) {
    return env->NewStringUTF(bbk_bbk_img_music_track_label(track));
}

extern "C" JNIEXPORT void JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeBbkImgMusicStop(JNIEnv*, jclass) {
    bbk_bbk_img_music_stop();
}

extern "C" JNIEXPORT void JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeBbkImgMusicRelease(JNIEnv*, jclass) {
    bbk_bbk_img_music_release();
}

extern "C" JNIEXPORT jint JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeBbkImgMusicReadAudio(
        JNIEnv* env, jclass, jshortArray target, jint maxSamples) {
    if (!target || maxSamples <= 0) return 0;

    const int capacity = env->GetArrayLength(target);
    if (capacity <= 0) return 0;
    if (maxSamples > capacity) maxSamples = capacity;

    jshort* data = env->GetShortArrayElements(target, nullptr);
    if (!data) return 0;
    const int read = bbk_bbk_img_music_read_audio(reinterpret_cast<short*>(data), maxSamples);
    env->ReleaseShortArrayElements(target, data, 0);
    return read;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeBbkImgMusicReadWaveform(
        JNIEnv* env, jclass, jshortArray target, jint maxFrames) {
    if (!target || maxFrames <= 0) return 0;

    const int capacity = env->GetArrayLength(target);
    if (capacity <= 0) return 0;
    const int maxByCapacity = capacity / 4;
    if (maxFrames > maxByCapacity) maxFrames = maxByCapacity;
    if (maxFrames <= 0) return 0;

    jshort* data = env->GetShortArrayElements(target, nullptr);
    if (!data) return 0;
    const int read = bbk_bbk_img_music_read_waveform(reinterpret_cast<short*>(data), maxFrames);
    env->ReleaseShortArrayElements(target, data, 0);
    return read;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeBbkImgMusicReadPulseTimers(
        JNIEnv* env, jclass, jintArray target) {
    if (!target) return 0;
    const int capacity = env->GetArrayLength(target);
    if (capacity <= 0) return 0;
    jint* data = env->GetIntArrayElements(target, nullptr);
    if (!data) return 0;
    const int read = bbk_bbk_img_music_read_pulse_timers(reinterpret_cast<int*>(data), capacity);
    env->ReleaseIntArrayElements(target, data, 0);
    return read;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeBbkImgMusicReadApuTelemetry(
        JNIEnv* env, jclass, jintArray target) {
    if (!target) return 0;
    const int capacity = env->GetArrayLength(target);
    if (capacity <= 0) return 0;
    jint* data = env->GetIntArrayElements(target, nullptr);
    if (!data) return 0;
    const int read = bbk_bbk_img_music_read_apu_telemetry(
            reinterpret_cast<int*>(data), capacity);
    env->ReleaseIntArrayElements(target, data, 0);
    return read;
}

extern "C" JNIEXPORT void JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeBbkImgMusicSetMutedChannels(
        JNIEnv*, jclass, jint mask) {
    bbk_bbk_img_music_set_muted_channels(mask);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeBbkImgMusicLastError(JNIEnv* env, jclass) {
    return env->NewStringUTF(bbk_bbk_img_music_last_error());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeNesNsfRip(
        JNIEnv* env, jclass, jstring nesPath, jstring nsfOutputPath) {
    const char* native_nes = nesPath ? env->GetStringUTFChars(nesPath, nullptr) : nullptr;
    const char* native_nsf = nsfOutputPath
            ? env->GetStringUTFChars(nsfOutputPath, nullptr)
            : nullptr;
    char report[1024] = {};
    const int result = bbk_nes_nsf_rip_path(native_nes, native_nsf, report, sizeof(report));
    if (nesPath && native_nes) env->ReleaseStringUTFChars(nesPath, native_nes);
    if (nsfOutputPath && native_nsf) env->ReleaseStringUTFChars(nsfOutputPath, native_nsf);
    if (report[0] == '\0') {
        std::snprintf(report, sizeof(report), "%s", bbk_nes_nsf_last_error());
    }
    char output[1100];
    std::snprintf(output, sizeof(output), "%s|%s", result ? "OK" : "NO", report);
    return env->NewStringUTF(output);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeNesNsfLastError(JNIEnv* env, jclass) {
    return env->NewStringUTF(bbk_nes_nsf_last_error());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeLpcD6Decode(
        JNIEnv* env, jclass, jbyteArray hardwareBytes, jshortArray target,
        jint maxSamples, jint variant) {
    if (!hardwareBytes || !target || maxSamples <= 0) return 0;
    const int inputSize = env->GetArrayLength(hardwareBytes);
    const int capacity = env->GetArrayLength(target);
    if (inputSize <= 0 || capacity <= 0) return 0;
    if (maxSamples > capacity) maxSamples = capacity;

    jbyte* input = env->GetByteArrayElements(hardwareBytes, nullptr);
    jshort* output = env->GetShortArrayElements(target, nullptr);
    if (!input || !output) {
        if (input) env->ReleaseByteArrayElements(hardwareBytes, input, JNI_ABORT);
        if (output) env->ReleaseShortArrayElements(target, output, JNI_ABORT);
        return 0;
    }

    LpcD6LabFeed feed {
            reinterpret_cast<const unsigned char*>(input),
            inputSize,
            0
    };
    void* synth = lpc_d6_synth_new(lpc_d6_lab_feed, &feed,
            variant == LPC_STD_VARIANT_SB2K ? LPC_STD_VARIANT_SB2K : LPC_STD_VARIANT_BBK);
    int total = 0;
    if (synth) {
        short chunk[1024];
        for (int guard = 0; guard < 4096 && total < maxSamples; guard++) {
            int pcmSize = 0;
            int restart = 0;
            int eos = lpc_d6_synth_do(synth, chunk, &pcmSize, &restart);
            if (pcmSize > 0) {
                const int copy = pcmSize > maxSamples - total ? maxSamples - total : pcmSize;
                for (int i = 0; i < copy; i++) {
                    output[total + i] = chunk[i];
                }
                total += copy;
            }
            if (eos || total >= maxSamples) break;
            if (pcmSize <= 0 && feed.offset >= feed.size) break;
        }
        lpc_d6_synth_delete(synth);
    }

    env->ReleaseByteArrayElements(hardwareBytes, input, JNI_ABORT);
    env->ReleaseShortArrayElements(target, output, 0);
    return total;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeDebugStats(JNIEnv* env, jclass) {
    return env->NewStringUTF(bbk_android_debug_stats());
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeFrameSerial(JNIEnv*, jclass) {
    return static_cast<jlong>(bbk_android_frame_serial());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeLastError(JNIEnv* env, jclass) {
    return env->NewStringUTF(bbk_android_last_error());
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeDiskAccess(JNIEnv*, jclass) {
    return bbk_android_disk_access() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeDiskDirty(JNIEnv*, jclass) {
    return bbk_android_disk_dirty() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeSaveDiskImage(JNIEnv*, jclass) {
    return bbk_android_save_disk_image() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeMouseRequested(JNIEnv*, jclass) {
    return bbk_android_mouse_requested() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeReadPrinterEvents(
        JNIEnv* env, jclass, jbyteArray target, jint maxBytes) {
    if (!target || maxBytes <= 0) return 0;
    const int capacity = env->GetArrayLength(target);
    if (capacity <= 0) return 0;
    if (maxBytes > capacity) maxBytes = capacity;

    jbyte* data = env->GetByteArrayElements(target, nullptr);
    if (!data) return 0;
    const int read = bbk_android_read_printer_events(
            reinterpret_cast<unsigned char*>(data), maxBytes);
    env->ReleaseByteArrayElements(target, data, 0);
    return read;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeSwapDiskImage(
        JNIEnv* env, jclass, jstring diskPath) {
    const char* disk = diskPath ? env->GetStringUTFChars(diskPath, nullptr) : nullptr;
    const int result = bbk_android_swap_disk_image(disk);
    if (diskPath && disk) env->ReleaseStringUTFChars(diskPath, disk);
    return result ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_garylab_bbkemulator_MainActivity_nativeReadFrame(
        JNIEnv* env, jclass, jintArray target) {
    if (!target) return JNI_FALSE;

    const int pixelCount = bbk_android_frame_width() * bbk_android_frame_height();
    if (env->GetArrayLength(target) < pixelCount) return JNI_FALSE;

    jint* frame = env->GetIntArrayElements(target, nullptr);
    if (!frame) return JNI_FALSE;
    const int copied = bbk_android_copy_frame(
            reinterpret_cast<uint32_t*>(frame), pixelCount);
    env->ReleaseIntArrayElements(target, frame, 0);
    return copied ? JNI_TRUE : JNI_FALSE;
}
