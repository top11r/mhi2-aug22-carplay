#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 top11r
#
# Builds libmap_view.so: the Apple Maps view setting, Extend or Mirror (see
# native/map_view.c). The host test runs first under ASan/UBSan and needs a Mac (it uses the
# system's CoreFoundation); the library builds in luka-dev's qnx65-armv7-toolchain image
# (QNX_IMAGE), as for src/media_nav.
#
#   build.sh
#
# Output: ../../bin/libmap_view.so; built in build/. A failure leaves bin/ alone.
set -e
cd "$(dirname "$0")"
rm -rf build
mkdir -p build
cc -std=gnu99 -Wall -Wextra -DMAP_VIEW_TESTING -fsanitize=address,undefined -Inative \
    test/map_view_test.c native/map_view.c -framework CoreFoundation -o build/map_view_test
build/map_view_test
qnx() { docker run --rm --platform=linux/amd64 -v "$PWD":/src -w /src \
    "${QNX_IMAGE:-qnx65-armv7-toolchain:8.5}" "$@"; }
qnx arm-unknown-nto-qnx6.5.0eabi-gcc -O2 -std=gnu99 -Wall -mfpu=neon -mfloat-abi=softfp \
    -fvisibility=hidden -static-libgcc -fPIC -shared -Wl,-soname,libmap_view.so -Inative \
    -o build/libmap_view.so native/map_view.c
# Preloaded into dio_manager: it may export only the one function it wraps.
exports=$(qnx arm-unknown-nto-qnx6.5.0eabi-nm -D --defined-only build/libmap_view.so | awk '$2 == "T" && $3 !~ /^_(btext|init|fini)$/ {print $3}' | sort | tr '\n' ' ')
echo "libmap_view.so exports: $exports"
[ "$exports" = "AirPlayCopyServerInfo " ] || { echo "unexpected exports" >&2; exit 1; }
cp build/libmap_view.so ../../bin/
echo "bin/libmap_view.so"
