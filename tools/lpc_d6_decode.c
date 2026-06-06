#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "LPC_D6_SYNTH.H"

void* mymalloc(int s, int size) {
    (void)s;
    return calloc(1, (size_t)size);
}

void myfree(int s, void* d) {
    (void)s;
    free(d);
}

typedef struct {
    const uint8_t* data;
    size_t size;
    size_t pos;
    int logical_stream;
} FeedState;

static uint8_t bit_reverse(uint8_t value) {
    value = (uint8_t)((value >> 4) | (value << 4));
    value = (uint8_t)(((value & 0xCC) >> 2) | ((value & 0x33) << 2));
    value = (uint8_t)(((value & 0xAA) >> 1) | ((value & 0x55) << 1));
    return value;
}

static int feed_lpc(void* host, unsigned char* food) {
    FeedState* state = (FeedState*)host;
    if (state->pos >= state->size) return LPC_CMD_STOP;
    uint8_t value = state->data[state->pos++];
    if (state->logical_stream) {
        value = bit_reverse(value);
    }
    *food = value;
    return LPC_CMD_PAYLOAD;
}

static void put_u16_le(FILE* f, uint16_t value) {
    fputc(value & 0xFF, f);
    fputc((value >> 8) & 0xFF, f);
}

static void put_u32_le(FILE* f, uint32_t value) {
    put_u16_le(f, (uint16_t)(value & 0xFFFF));
    put_u16_le(f, (uint16_t)(value >> 16));
}

static int write_wav(const char* path, const int16_t* samples, size_t count) {
    FILE* f = fopen(path, "wb");
    if (!f) return 0;
    uint32_t data_bytes = (uint32_t)(count * sizeof(int16_t));
    fwrite("RIFF", 1, 4, f);
    put_u32_le(f, 36u + data_bytes);
    fwrite("WAVEfmt ", 1, 8, f);
    put_u32_le(f, 16);
    put_u16_le(f, 1);
    put_u16_le(f, 1);
    put_u32_le(f, 48000);
    put_u32_le(f, 48000 * 2);
    put_u16_le(f, 2);
    put_u16_le(f, 16);
    fwrite("data", 1, 4, f);
    put_u32_le(f, data_bytes);
    fwrite(samples, sizeof(int16_t), count, f);
    fclose(f);
    return 1;
}

static uint8_t* read_file(const char* path, size_t* size_out) {
    FILE* f = fopen(path, "rb");
    if (!f) return NULL;
    if (fseek(f, 0, SEEK_END) != 0) {
        fclose(f);
        return NULL;
    }
    long size = ftell(f);
    if (size < 0) {
        fclose(f);
        return NULL;
    }
    rewind(f);
    uint8_t* data = (uint8_t*)malloc((size_t)size);
    if (!data) {
        fclose(f);
        return NULL;
    }
    if (fread(data, 1, (size_t)size, f) != (size_t)size) {
        free(data);
        fclose(f);
        return NULL;
    }
    fclose(f);
    *size_out = (size_t)size;
    return data;
}

int main(int argc, char** argv) {
    if (argc < 4) {
        fprintf(stderr, "usage: %s <logical|hardware> <input.lpc> <output.wav>\n", argv[0]);
        return 2;
    }

    size_t input_size = 0;
    uint8_t* input = read_file(argv[2], &input_size);
    if (!input) {
        fprintf(stderr, "failed to read %s\n", argv[2]);
        return 1;
    }

    FeedState state;
    state.data = input;
    state.size = input_size;
    state.pos = 0;
    state.logical_stream = strcmp(argv[1], "logical") == 0;

    void* lpc = lpc_d6_synth_new(feed_lpc, &state, LPC_STD_VARIANT_BBK);
    if (!lpc) {
        free(input);
        return 1;
    }

    size_t capacity = 48000 * 20;
    int16_t* samples = (int16_t*)malloc(capacity * sizeof(int16_t));
    if (!samples) {
        lpc_d6_synth_delete(lpc);
        free(input);
        return 1;
    }

    size_t count = 0;
    int startup_guard = 0;
    for (;;) {
        int16_t chunk[1200];
        int pcm_size = 0;
        int restart = 0;
        int eos = lpc_d6_synth_do(lpc, chunk, &pcm_size, &restart);
        if (pcm_size > 0) {
            startup_guard = 0;
            if (count + (size_t)pcm_size > capacity) {
                capacity *= 2;
                int16_t* next = (int16_t*)realloc(samples, capacity * sizeof(int16_t));
                if (!next) break;
                samples = next;
            }
            memcpy(samples + count, chunk, (size_t)pcm_size * sizeof(int16_t));
            count += (size_t)pcm_size;
        } else if (++startup_guard > 8 && count == 0) {
            break;
        }
        if (eos) break;
        if (state.pos >= state.size && pcm_size == 0) break;
        if (count > 48000 * 60) break;
    }

    int ok = write_wav(argv[3], samples, count);
    fprintf(stderr, "decoded samples=%zu bytes_consumed=%zu/%zu\n", count, state.pos, state.size);
    free(samples);
    lpc_d6_synth_delete(lpc);
    free(input);
    return ok ? 0 : 1;
}
