#include "stdhdr.h"

#include <fstream>
#include <string>
#include <vector>

namespace {

struct Mapping {
    std::string path;
    BOOL writable = FALSE;
    std::vector<BYTE> bytes;
};

std::string g_data_path;
std::string g_flash_path;
std::vector<Mapping> g_mappings;

bool read_all(const std::string& path, std::vector<BYTE>& out) {
    std::ifstream in(path, std::ios::binary);
    if (!in) return false;
    in.seekg(0, std::ios::end);
    const std::streamoff size = in.tellg();
    if (size <= 0) return false;
    in.seekg(0, std::ios::beg);
    out.resize(static_cast<size_t>(size));
    return static_cast<bool>(in.read(reinterpret_cast<char*>(out.data()), size));
}

void flush_mapping(const Mapping& mapping) {
    if (!mapping.writable || mapping.path.empty() || mapping.bytes.empty()) return;
    std::ofstream out(mapping.path, std::ios::binary | std::ios::trunc);
    if (!out) return;
    out.write(reinterpret_cast<const char*>(mapping.bytes.data()),
              static_cast<std::streamsize>(mapping.bytes.size()));
}

bool is_flash_name(const char* name) {
    if (!name) return false;
    std::string s(name);
    std::transform(s.begin(), s.end(), s.begin(), [](unsigned char c) {
        return static_cast<char>(std::tolower(c));
    });
    return s.find("fls") != std::string::npos || s.find("flash") != std::string::npos;
}

}

void BBK5980_SetRomPaths(const char* dataPath, const char* flashPath) {
    g_data_path = dataPath ? dataPath : "";
    g_flash_path = flashPath ? flashPath : "";
}

BOOL MAP_Init() {
    g_mappings.clear();
    g_mappings.reserve(4);
    return TRUE;
}

BOOL MAP_Destroy() {
    for (const Mapping& mapping : g_mappings) {
        flush_mapping(mapping);
    }
    g_mappings.clear();
    return TRUE;
}

BYTE* MAP_Append(TCHAR* szFile, BOOL bIsWrite) {
    const std::string& path = is_flash_name(szFile) ? g_flash_path : g_data_path;
    if (path.empty()) return nullptr;

    Mapping mapping;
    mapping.path = path;
    mapping.writable = bIsWrite;
    if (!read_all(path, mapping.bytes)) return nullptr;

    if (mapping.writable && mapping.bytes.size() < dwFlashSize) {
        mapping.bytes.resize(dwFlashSize, 0xFF);
    }

    g_mappings.push_back(std::move(mapping));
    return g_mappings.back().bytes.data();
}

int LoadString(HINSTANCE, unsigned int id, char* out, int max) {
    if (!out || max <= 0) return 0;
    const char* value = "";
    switch (id) {
        case IDS_ROM_DATA_BIN:
            value = "data.bin";
            break;
        case IDS_ROM_FLASH_BIN:
            value = "fls.bin";
            break;
        default:
            value = "";
            break;
    }
    std::snprintf(out, static_cast<size_t>(max), "%s", value);
    return static_cast<int>(std::strlen(out));
}
