#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 top11r
#
# Builds libkdk_strip.so (see native/kdk_strip.c). The host test runs first under
# ASan/UBSan; the library builds in luka-dev's qnx65-armv7-toolchain image (QNX_IMAGE),
# as for src/media_nav.
#
#   build.sh
#
# Output: ../../bin/libkdk_strip.so; built in build/. A failure leaves bin/ alone.
set -e
cd "$(dirname "$0")"
rm -rf build
mkdir -p build
cc -std=gnu99 -Wall -Wextra -fsanitize=address,undefined test/kdk_strip_test.c -lm -o build/kdk_strip_test
build/kdk_strip_test
qnx() { docker run --rm --platform=linux/amd64 -v "$PWD":/src -w /src \
    "${QNX_IMAGE:-qnx65-armv7-toolchain:8.5}" "$@"; }
qnx arm-unknown-nto-qnx6.5.0eabi-gcc -O2 -std=gnu99 -Wall -mfpu=neon -mfloat-abi=softfp \
    -fvisibility=hidden -static-libgcc -fPIC -shared -Wl,-soname,libkdk_strip.so \
    -o build/libkdk_strip.so native/kdk_strip.c
# Preloaded into maneuver_render: it may export only the one function it wraps.
exports=$(qnx arm-unknown-nto-qnx6.5.0eabi-nm -D --defined-only build/libkdk_strip.so | awk '$2 == "T" && $3 !~ /^_(btext|init|fini)$/ {print $3}' | sort | tr '\n' ' ')
echo "libkdk_strip.so exports: $exports"
[ "$exports" = "eglSwapBuffers " ] || { echo "unexpected exports" >&2; exit 1; }
cp build/libkdk_strip.so ../../bin/
echo "bin/libkdk_strip.so"
