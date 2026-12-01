#!/bin/bash
# fetch-vosk.sh : puts vosk's speech library (libvosk.so, Apache-2.0) in the app's jniLibs (not committed), for Hey You,
# Pikachu!'s Voice Recognition Unit (vru.cpp calls its C API through dlopen; no JNA, no Java part).
# Taken from vosk-android 0.3.75 on Maven Central: from 0.3.70 its arm64 libvosk.so is 16 KB-page aligned (every LOAD
# segment 0x4000), which every native library of ours must be. The aar's sha1 is Maven's, the library's md5 is the
# one the release check expects (app/build.gradle.kts checkBundledFiles). Run from Git Bash in the app repo.
# AAR=<a local copy of the aar> skips the download.
set -e
VER=0.3.75
AAR_SHA1=40764b038a882055e1a57c33136c86ab9b7db2ee
LIB_MD5=9e6ec65afe9e87c6d9b36ab15fd40146
URL=https://repo1.maven.org/maven2/com/alphacephei/vosk-android/$VER/vosk-android-$VER.aar
APP=$(cd "$(dirname "$0")/.." && pwd)
DST=$APP/app/src/main/jniLibs/arm64-v8a/libvosk.so
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
if [ -n "$AAR" ]; then cp "$AAR" "$TMP/vosk.aar"; else curl -fsSL -o "$TMP/vosk.aar" "$URL"; fi
got=$(sha1sum "$TMP/vosk.aar" | cut -d' ' -f1)
[ "$got" = "$AAR_SHA1" ] || { echo "vosk-android-$VER.aar: sha1 $got, expected $AAR_SHA1"; exit 1; }
unzip -q -o "$TMP/vosk.aar" jni/arm64-v8a/libvosk.so -d "$TMP"
got=$(md5sum "$TMP/jni/arm64-v8a/libvosk.so" | cut -d' ' -f1)
[ "$got" = "$LIB_MD5" ] || { echo "libvosk.so: md5 $got, expected $LIB_MD5"; exit 1; }
mkdir -p "$(dirname "$DST")"
cp "$TMP/jni/arm64-v8a/libvosk.so" "$DST"
echo "libvosk.so from vosk-android $VER (md5 $LIB_MD5) -> $DST"
