cmake_minimum_required(VERSION 3.22.1)
project(bbk_android_native LANGUAGES C CXX)

add_library(bbk_native SHARED
    native_bridge.cpp
    bbk_img_music_engine.cpp
    nsf_engine.cpp
    nes_nsf_ripper.cpp
    ergo/ergo_core_stub.cpp
    bbk5980/390160.cpp
    bbk5980/Dmelp.cpp
    bbk5980/FileMapping.cpp
    bbk5980/Keyboard.cpp
    bbk5980/Memory.cpp
    bbk5980/Ms37020.cpp
    bbk5980/Sc691.cpp
    bbk5980/bbk5980_core.cpp
    ergo_core/android_nes_runtime.cpp
    ergo_core/LPC_D6_SYNTH.C
    ergo_core/LPC_PE_SYNTH.C
    ergo_core/MCS6502/MCS6502.c
    ergo_core/nes_apu.c
    ergo_core/nes_cpu.c
    ergo_core/nes_crc32.c
    ergo_core/nes_fdc.c
    ergo_core/nes_joy.c
    ergo_core/nes_mapper.c
    ergo_core/vnes/cpu_vnes.c
    ergo_core/vnes/ppu_dispatch.c
    ergo_core/vnes/ppu_vnes.c
)

target_include_directories(bbk_native PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}
    ${CMAKE_CURRENT_SOURCE_DIR}/bbk5980
    ${CMAKE_CURRENT_SOURCE_DIR}/ergo
    ${CMAKE_CURRENT_SOURCE_DIR}/ergo_core
    ${CMAKE_CURRENT_SOURCE_DIR}/ergo_core/MCS6502
    ${CMAKE_CURRENT_SOURCE_DIR}/ergo_core/vnes
)

target_compile_definitions(bbk_native PRIVATE
    BBK_ANDROID=1
)

set_source_files_properties(ergo_core/LPC_D6_SYNTH.C ergo_core/LPC_PE_SYNTH.C PROPERTIES LANGUAGE C)
set_source_files_properties(
    bbk5980/390160.cpp
    bbk5980/FileMapping.cpp
    bbk5980/Keyboard.cpp
    bbk5980/Memory.cpp
    bbk5980/Ms37020.cpp
    bbk5980/Sc691.cpp
    bbk5980/bbk5980_core.cpp
    PROPERTIES COMPILE_OPTIONS "-fsigned-char;-fwrapv;-fno-strict-aliasing")
set_source_files_properties(bbk5980/Dmelp.cpp PROPERTIES
    COMPILE_OPTIONS "-fsigned-char;-fwrapv;-fno-strict-aliasing;-Wno-c++11-narrowing;-Wno-unknown-pragmas")

target_compile_options(bbk_native PRIVATE
    $<$<COMPILE_LANGUAGE:C>:-std=gnu11 -Wno-c23-extensions -Wno-dangling-else -Wno-parentheses -Wno-unused-variable -Wno-unused-function>
    $<$<COMPILE_LANGUAGE:CXX>:-Wall -Wextra>
)

target_link_libraries(bbk_native
    android
    log
)
