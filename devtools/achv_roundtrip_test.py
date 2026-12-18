"""Exercise the native progress handoff with a stub client and synthetic bytes."""
from pathlib import Path
import subprocess
import tempfile

source = (Path(__file__).resolve().parents[1] / "app/src/main/cpp/achievements.cpp").read_text("utf8")
code = """
#include <cassert>
#include <cstdint>
#include <cstddef>
#include <mutex>
#include <vector>
#define RLOGI(...) ((void)0)
#define RC_OK 0
std::mutex g_progressMutex;
std::vector<uint8_t> g_pendingProgress;
bool g_client = false, loaded = false;
bool rc_client_is_game_loaded(bool) { return loaded; }
void rc_client_reset(bool) {}
size_t rc_client_progress_size(bool) { return 1; }
int rc_client_serialize_progress_sized(bool, uint8_t* p, size_t) { *p = 7; return RC_OK; }
int rc_client_deserialize_progress_sized(bool, const uint8_t*, size_t) { return RC_OK; }
"""
code += source[source.index("void reset()"):source.index("bool hardcore()")]
code += source[source.index("void captureProgress("):source.index("const char* lastHash()")]
code += """
int main() {
    std::vector<uint8_t> out{9}, a(17188, 42), b{1,2,3};
    captureProgress(out);
    assert(out.empty());
    stateLoaded(a.data(), a.size());
    captureProgress(out);
    assert(out == a);
    g_client = true;
    captureProgress(out);
    assert(out == a && g_pendingProgress == a);
    stateLoaded(b.data(), b.size());
    captureProgress(out);
    assert(out == b);
    stateLoaded(nullptr, 0);
    captureProgress(out);
    assert(out.empty());
    stateLoaded(a.data(), a.size());
    reset();
    captureProgress(out);
    assert(out.empty());
    loaded = true;
    stateLoaded(b.data(), b.size());
    captureProgress(out);
    assert(out.size() == 1 && out[0] == 7);
}
"""
with tempfile.TemporaryDirectory() as folder:
    exe = Path(folder) / "achv.exe"
    subprocess.run(["g++", "-std=c++17", "-pthread", "-x", "c++", "-", "-o", str(exe)],
                   input=code, text=True, check=True)
    subprocess.run([str(exe)], check=True)
print("ACHV save, replacement, clear, reset and live progress passed")
