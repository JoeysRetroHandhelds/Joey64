/*
 * 7z reading for the library scan (2026-12-07): 7-Zip's own C decoder (LZMA SDK 26.06, public
 * domain, third_party/lzma-sdk) instead of Commons Compress's Java one. It is a few times faster and keeps the
 * dictionary and the unpacked ROM out of the Java heap, where six 32-64 MB dictionaries ran a 192 MB launcher out of
 * memory (Retroid Pocket 2S, 1356 7z files). Kotlin side: launcher/library/NativeSevenZ.kt.
 *
 * The archive is read through a file descriptor the caller keeps open (pread, so no shared file offset). An entry is
 * unpacked with its whole solid block into one buffer, which stays until close; the entry is handed out as a direct
 * ByteBuffer over its part of it.
 */
#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include <errno.h>
#include <sys/stat.h>
#include <pthread.h>

#include "7z.h"
#include "7zAlloc.h"
#include "7zCrc.h"

/* A solid block bigger than this isn't unpacked here (the Java reader streams it instead). */
#define MAX_BLOCK ((UInt64)160 * 1024 * 1024)
#define LOOK_BUF ((size_t)1 << 18)

static const ISzAlloc g_alloc = { SzAlloc, SzFree };
static const ISzAlloc g_allocTemp = { SzAllocTemp, SzFreeTemp };

typedef struct {
    ISeekInStream vt;
    int fd;
    Int64 pos;
    Int64 size;
    Int64 *got;     /* the caller's count of bytes read, or null */
} FdStream;

typedef struct {
    FdStream in;
    CLookToRead2 look;
    CSzArEx db;
    int dbOpen;
    UInt32 blockIndex;
    Byte *block;
    size_t blockSize;
} Archive;

static SRes fdRead(ISeekInStreamPtr pp, void *buf, size_t *size) {
    FdStream *p = Z7_CONTAINER_FROM_VTBL(pp, FdStream, vt);
    size_t want = *size;
    *size = 0;
    while (want > 0) {
        ssize_t n = pread(p->fd, buf, want, (off_t)p->pos);
        if (n < 0) {
            if (errno == EINTR) continue;
            return SZ_ERROR_READ;
        }
        if (n == 0) break;
        p->pos += n;
        if (p->got) __atomic_fetch_add(p->got, (Int64)n, __ATOMIC_RELAXED);
        *size += (size_t)n;
        /* One read is enough for the look-ahead buffer; it asks again for more. */
        break;
    }
    return SZ_OK;
}

static SRes fdSeek(ISeekInStreamPtr pp, Int64 *pos, ESzSeek origin) {
    FdStream *p = Z7_CONTAINER_FROM_VTBL(pp, FdStream, vt);
    Int64 base = origin == SZ_SEEK_SET ? 0 : origin == SZ_SEEK_CUR ? p->pos : p->size;
    Int64 to = base + *pos;
    if (to < 0) return SZ_ERROR_PARAM;
    p->pos = to;
    *pos = to;
    return SZ_OK;
}

static void closeArchive(Archive *a) {
    if (!a) return;
    if (a->block) ISzAlloc_Free(&g_alloc, a->block);
    if (a->dbOpen) SzArEx_Free(&a->db, &g_alloc);
    if (a->look.buf) ISzAlloc_Free(&g_alloc, a->look.buf);
    free(a);
}

static Archive *archiveOf(jlong h) { return (Archive *)(intptr_t)h; }

JNIEXPORT jlong JNICALL
Java_com_joeysretro_joey64_launcher_library_NativeSevenZ_open(JNIEnv *env, jclass cls, jint fd, jobject got) {
    /* Up to 6 scan threads open archives at once: the CRC table is made once, before any of them reads it. */
    static pthread_once_t crcOnce = PTHREAD_ONCE_INIT;
    pthread_once(&crcOnce, CrcGenerateTable);
    struct stat st;
    if (fstat(fd, &st) != 0) return 0;
    Archive *a = (Archive *)calloc(1, sizeof(Archive));
    if (!a) return 0;
    a->in.vt.Read = fdRead;
    a->in.vt.Seek = fdSeek;
    a->in.fd = fd;
    a->in.got = got ? (Int64 *)(*env)->GetDirectBufferAddress(env, got) : NULL;
    a->in.size = (Int64)st.st_size;
    a->blockIndex = 0xFFFFFFFF;
    LookToRead2_CreateVTable(&a->look, False);
    a->look.buf = (Byte *)ISzAlloc_Alloc(&g_alloc, LOOK_BUF);
    if (!a->look.buf) { closeArchive(a); return 0; }
    a->look.bufSize = LOOK_BUF;
    a->look.realStream = &a->in.vt;
    LookToRead2_INIT(&a->look);
    SzArEx_Init(&a->db);
    if (SzArEx_Open(&a->db, &a->look.vt, &g_alloc, &g_allocTemp) != SZ_OK) { closeArchive(a); return 0; }
    a->dbOpen = 1;
    return (jlong)(intptr_t)a;
}

JNIEXPORT jint JNICALL
Java_com_joeysretro_joey64_launcher_library_NativeSevenZ_count(JNIEnv *env, jclass cls, jlong h) {
    return (jint)archiveOf(h)->db.NumFiles;
}

/** The entry's name, or null for a folder or an entry with no data. */
JNIEXPORT jstring JNICALL
Java_com_joeysretro_joey64_launcher_library_NativeSevenZ_name(JNIEnv *env, jclass cls, jlong h, jint i) {
    Archive *a = archiveOf(h);
    if (i < 0 || (UInt32)i >= a->db.NumFiles || SzArEx_IsDir(&a->db, i)) return NULL;
    size_t len = SzArEx_GetFileNameUtf16(&a->db, (size_t)i, NULL);   /* with the terminating 0 */
    if (len == 0 || len > 4096) return NULL;
    UInt16 *buf = (UInt16 *)malloc(len * sizeof(UInt16));
    if (!buf) return NULL;
    SzArEx_GetFileNameUtf16(&a->db, (size_t)i, buf);
    jstring s = (*env)->NewString(env, (const jchar *)buf, (jsize)(len - 1));
    free(buf);
    return s;
}

JNIEXPORT jlong JNICALL
Java_com_joeysretro_joey64_launcher_library_NativeSevenZ_size(JNIEnv *env, jclass cls, jlong h, jint i) {
    Archive *a = archiveOf(h);
    if (i < 0 || (UInt32)i >= a->db.NumFiles) return -1;
    return (jlong)SzArEx_GetFileSize(&a->db, i);
}

/**
 * The entry unpacked, as a direct ByteBuffer that stays good until close. Null when it can't be, with why[0] set: the
 * SDK's error code (damaged, an unknown method, encryption, no memory), or -2 for a solid block over MAX_BLOCK.
 */
JNIEXPORT jobject JNICALL
Java_com_joeysretro_joey64_launcher_library_NativeSevenZ_extract(JNIEnv *env, jclass cls, jlong h, jint i, jintArray why) {
    Archive *a = archiveOf(h);
    jint code = 0;
    if (i < 0 || (UInt32)i >= a->db.NumFiles) code = SZ_ERROR_PARAM;
    if (!code) {
        UInt32 folder = a->db.FileToFolder[i];
        if (folder != (UInt32)-1 && SzAr_GetFolderUnpackSize(&a->db.db, folder) > MAX_BLOCK) code = -2;
    }
    size_t offset = 0, got = 0;
    if (!code) code = SzArEx_Extract(&a->db, &a->look.vt, (UInt32)i, &a->blockIndex, &a->block, &a->blockSize,
                                     &offset, &got, &g_alloc, &g_allocTemp);
    if (code) {
        if (why && (*env)->GetArrayLength(env, why) > 0) (*env)->SetIntArrayRegion(env, why, 0, 1, &code);
        return NULL;
    }
    static Byte empty;
    return (*env)->NewDirectByteBuffer(env, got ? a->block + offset : &empty, (jlong)got);
}

JNIEXPORT void JNICALL
Java_com_joeysretro_joey64_launcher_library_NativeSevenZ_close(JNIEnv *env, jclass cls, jlong h) {
    closeArchive(archiveOf(h));
}
