#include "ergo_core_stub.h"

extern "C" const char* bbk_android_core_summary();

const char* bbk_core_status() {
    return bbk_android_core_summary();
}
