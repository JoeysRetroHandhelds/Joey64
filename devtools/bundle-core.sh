#!/bin/bash
# bundle-core.sh [libretro.so] : copies a core build into the app (jniLibs, not committed) and writes core-version.txt
# (committed), so the app's history says which core every build shipped. Default source: the core's main build output.
# Run from Git Bash in the app repo after building the core; commit core-version.txt with the change that needs it.
set -e
CORE=${CORE:-/c/GithubProjects/joey64-core}  # another checkout: CORE=/c/GithubProjects/joey64-core-x devtools/bundle-core.sh
SRC=${1:-$CORE/libretro/libs/arm64-v8a/libretro.so}
APP=$(cd "$(dirname "$0")/.." && pwd)
DST=$APP/app/src/main/jniLibs/arm64-v8a/libjoey64_libretro_android.so
[ -f "$SRC" ] || { echo "no core at $SRC"; exit 1; }
# The core names its own commit (retro_get_system_info: "3.0 <id>"). One built on top of another commit's objects keeps the old
# id, and logs and reports then name the wrong core.
head=$(git -C "$CORE" rev-parse HEAD)
id=$(grep -a -o -E '3\.0[ -~]{0,20} [0-9a-f]{7,40}' "$SRC" | head -1 | sed 's/.* //')
case "$head" in
  "${id:-none}"*) ;;
  *) echo "$SRC says it is ${id:-no commit}, $CORE is at ${head:0:8}: build it again from an empty libretro/obj"; exit 1 ;;
esac
mkdir -p "$(dirname "$DST")"
cp "$SRC" "$DST"
rm -f "$(dirname "$DST")/libmupen64plus_next_libretro_android.so" # upstream's file name, used before the Joey64 rename
dirty=$(git -C "$CORE" status --short --untracked-files=no | awk '{print $2}' | tr '\n' ' ')
{
  echo "# The core bundled in app/src/main/jniLibs (written by devtools/bundle-core.sh; the .so itself is not committed)"
  echo "repo: JoeysRetroHandhelds/joey64-core"
  echo "branch: $(git -C "$CORE" branch --show-current)"
  echo "commit: $(git -C "$CORE" log -1 --format='%H %ci %s' | cut -c1-160)"
  echo "uncommitted: ${dirty:-none}"
  echo "built: $(date -r "$SRC" '+%Y-%m-%d %H:%M')"
  echo "md5: $(md5sum "$DST" | cut -d' ' -f1)"
} > "$APP/core-version.txt"
cat "$APP/core-version.txt"
