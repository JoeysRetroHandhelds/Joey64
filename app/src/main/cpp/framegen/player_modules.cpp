#include "player_modules.h"
#include <jni.h>
#include <cerrno>
#include <fcntl.h>
#include <mutex>
#include <sys/stat.h>
#include <unistd.h>

namespace lsfg {
namespace {
std::shared_ptr<const ModuleSet> current;
std::mutex lock;
uint64_t generation = 0;

bool readSelected(int fd, ModuleSet& out) {
    constexpr size_t limit = 64u << 20;
    int flags = fcntl(fd, F_GETFL);
    struct stat st{};
    if (flags < 0 || (flags & O_ACCMODE) != O_RDONLY || fstat(fd, &st) ||
        st.st_size < 0 || uint64_t(st.st_size) > limit) return false;
    std::vector<uint8_t> data;
    data.reserve(size_t(st.st_size));
    uint8_t chunk[16384];
    for (;;) {
        ssize_t got = read(fd, chunk, sizeof(chunk));
        if (got < 0 && errno == EINTR) continue;
        if (got < 0 || size_t(got) > limit - data.size()) return false;
        if (!got) break;
        data.insert(data.end(), chunk, chunk + got);
    }
    if (st.st_size && data.size() != size_t(st.st_size)) return false;
    return readModules(data.data(), data.size(), false, out) == DllStatus::Ok;
}
}

std::shared_ptr<const ModuleSet> playerModules() {
    std::lock_guard<std::mutex> guard(lock);
    return current;
}

// Whether [fd] is a file this can use. Keeps nothing and leaves the modules a running game uses alone.
extern "C" JNIEXPORT jboolean JNICALL
Java_com_joeysretro_joey64_NativeBridge_checkPlayerModules(JNIEnv*, jobject, jint fd) {
    if (fd < 0) return JNI_FALSE;
    try {
        ModuleSet seen;
        return readSelected(fd, seen) ? JNI_TRUE : JNI_FALSE;
    } catch (...) { return JNI_FALSE; }
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_joeysretro_joey64_NativeBridge_importPlayerModules(JNIEnv*, jobject, jint fd) {
    uint64_t ticket;
    {
        std::lock_guard<std::mutex> guard(lock);
        current.reset();
        ticket = ++generation;
    }
    if (fd < 0) return JNI_FALSE;
    try {
        auto next = std::make_shared<ModuleSet>();
        if (!readSelected(fd, *next)) return JNI_FALSE;
        std::lock_guard<std::mutex> guard(lock);
        if (ticket != generation) return JNI_FALSE;
        current = std::move(next);
        return JNI_TRUE;
    } catch (...) { return JNI_FALSE; }
}
}
