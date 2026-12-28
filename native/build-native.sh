#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
WORK_DIR="${WORK_DIR:-$ROOT_DIR/.native-build}"
ANDROID_SDK="${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}"
NDK_DIR="${ANDROID_NDK_HOME:-$ANDROID_SDK/ndk/28.2.13676358}"
CMAKE_BIN="$ANDROID_SDK/cmake/3.22.1/bin/cmake"
NINJA_BIN="$ANDROID_SDK/cmake/3.22.1/bin/ninja"
TOOLCHAIN="$NDK_DIR/build/cmake/android.toolchain.cmake"
NDK_BIN="$NDK_DIR/toolchains/llvm/prebuilt/linux-x86_64/bin"

mkdir -p "$WORK_DIR"
cd "$WORK_DIR"

if [ ! -d proot ]; then
  git clone --depth 1 https://github.com/termux/proot.git
fi
if [ ! -d termux-x11 ]; then
  git clone --depth 1 https://github.com/termux/termux-x11.git
  git -C termux-x11 submodule update --init --depth 1 --jobs 8
fi
if [ ! -d talloc-2.5.0 ]; then
  curl -sfL https://www.samba.org/ftp/talloc/talloc-2.5.0.tar.gz -o talloc-2.5.0.tar.gz
  tar xzf talloc-2.5.0.tar.gz
fi

mkdir -p talloc-inc aidl-headers
cp talloc-2.5.0/talloc.h talloc-inc/talloc.h
cat << 'EOF' > talloc-inc/replace.h
#pragma once
#include <stdio.h>
#include <stdlib.h>
#include <stdint.h>
#include <stdbool.h>
#include <stdarg.h>
#include <stddef.h>
#include <string.h>
#include <strings.h>
#include <errno.h>
#include <limits.h>
#include <unistd.h>
#include <sys/types.h>
#define TALLOC_BUILD_VERSION_MAJOR 2
#define TALLOC_BUILD_VERSION_MINOR 5
#define TALLOC_BUILD_VERSION_RELEASE 0
#define HAVE_SYS_AUXV_H 1
#define HAVE_GETAUXVAL 1
#define HAVE_CONSTRUCTOR_ATTRIBUTE 1
#define HAVE_DESTRUCTOR_ATTRIBUTE 1
#define HAVE_VA_COPY 1
#define HAVE_STRLCPY 1
#define HAVE_STRLCAT 1
#define HAVE_STRNLEN 1
#define HAVE_BOOL 1
#ifndef discard_const_p
#define discard_const_p(type, ptr) ((type *)((uintptr_t)(ptr)))
#endif
static inline void *rep_memset_explicit(void *s, int c, size_t n) {
    volatile unsigned char *p = (volatile unsigned char *)s;
    while (n--) *p++ = (unsigned char)c;
    return s;
}
#define memset_explicit rep_memset_explicit
EOF

cat << 'EOF' > aidl-headers/ICmdEntryInterface.h
#pragma once
#define ICmdEntryInterface_DESCRIPTOR "com.munumaJlu3m.linux3hp.x11.IX11CmdEntry"
enum {
    ICmdEntryInterface_getXConnection = 1,
    ICmdEntryInterface_getLogcatOutput = 2,
    ICmdEntryInterface_reportFatalError = 3,
    ICmdEntryInterface_windowChanged = 4,
    ICmdEntryInterface_cursorWindowChanged = 5,
    ICmdEntryInterface_isProbing = 6,
    ICmdEntryInterface_probeDrawn = 7,
};
EOF

cat << 'EOF' > aidl-headers/IRemoteCmdImterface.h
#pragma once
#define IRemoteCmdImterface_DESCRIPTOR "com.munumaJlu3m.linux3hp.x11.IRemoteCmdImterface"
enum {
    IRemoteCmdImterface_exit = 1,
};
EOF

sed -i 's|com/termux/x11/LorieView|com/munumaJlu3m/linux3hp/x11/X11SurfaceView|g; s|com/termux/x11/MainActivity|com/munumaJlu3m/linux3hp/x11/X11BridgeHost|g; s|com.termux.x11|com.munumaJlu3m.linux3hp|g' \
  termux-x11/lorie/src/main/cpp/lorie/activity/activity.cpp
sed -i 's|com/termux/x11/CmdEntryPoint|com/munumaJlu3m/linux3hp/x11/X11ServerEntry|g' \
  termux-x11/lorie/src/main/cpp/lorie/cmdentrypoint.cpp

build_abi() {
  local ABI="$1"
  local TRIPLE="$2"
  local OUT_JNI="$ROOT_DIR/app/src/main/jniLibs/$ABI"
  mkdir -p "$OUT_JNI"

  "$CMAKE_BIN" -S termux-x11/lorie/src/main/cpp -B "build-xlorie-$ABI" -G Ninja \
    -DCMAKE_MAKE_PROGRAM="$NINJA_BIN" \
    -DCMAKE_TOOLCHAIN_FILE="$TOOLCHAIN" \
    -DANDROID_ABI="$ABI" \
    -DANDROID_PLATFORM=android-26 \
    -DLOADER="$WORK_DIR/termux-x11/shell-loader/src/main/c/loader.cpp" \
    -DAIDL_HEADERS="$WORK_DIR/aidl-headers" \
    -DAPPLICATION_ID=com.munumaJlu3m.linux3hp
  "$CMAKE_BIN" --build "build-xlorie-$ABI" --target Xlorie -j"$(nproc)"
  cp "build-xlorie-$ABI/libXlorie.so" "$OUT_JNI/libXlorie.so"

  rm -rf "proot-$ABI"
  cp -r proot/src "proot-$ABI"
  sed -i '1i #include <string.h>' "proot-$ABI/extension/ashmem_memfd/ashmem_memfd.c"
  "$NDK_BIN/${TRIPLE}26-clang" -O2 -fPIE -fPIC -I"$WORK_DIR/talloc-inc" -c talloc-2.5.0/talloc.c -o "proot-$ABI/talloc_static.o"
  "$NDK_BIN/llvm-ar" rcs "proot-$ABI/libtalloc.a" "proot-$ABI/talloc_static.o"
  make -C "proot-$ABI" -f GNUmakefile \
    CC="$NDK_BIN/${TRIPLE}26-clang" \
    LD="$NDK_BIN/${TRIPLE}26-clang" \
    STRIP="$NDK_BIN/llvm-strip" \
    OBJCOPY="$NDK_BIN/llvm-objcopy" \
    OBJDUMP="$NDK_BIN/llvm-objdump" \
    PROOT_UNBUNDLE_LOADER="/system/bin" \
    CPPFLAGS="-D_FILE_OFFSET_BITS=64 -D_GNU_SOURCE -I. -I$WORK_DIR/talloc-inc -DPROOT_UNBUNDLE_LOADER=\\\"/system/bin\\\"" \
    CFLAGS="-Wall -Wextra -O2 -fPIE -Wno-deprecated-declarations -Wno-implicit-function-declaration -DPROOT_UNBUNDLE_LOADER=\\\"/system/bin\\\"" \
    LDFLAGS="-pie $WORK_DIR/proot-$ABI/libtalloc.a -Wl,-z,noexecstack" \
    -j"$(nproc)"

  cp "proot-$ABI/proot" "$OUT_JNI/libproot.so"
  cp "proot-$ABI/loader/loader" "$OUT_JNI/libproot-loader.so"
  cp "proot-$ABI/loader/loader-m32" "$OUT_JNI/libproot-loader32.so"
  "$NDK_BIN/llvm-strip" "$OUT_JNI/"*.so
}

build_abi arm64-v8a aarch64-linux-android
build_abi x86_64 x86_64-linux-android
