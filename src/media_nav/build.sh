#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 top11r
#
# Builds libmedia_nav.so: MEDIA opens the playing app in CarPlay (with console_keys.jar).
# The host test runs first under ASan/UBSan; the library builds in luka-dev's
# qnx65-armv7-toolchain image (QNX_IMAGE), as for src/touch_cursor.
#
#   build.sh
#
# Output: ../../bin/libmedia_nav.so; built in build/. A failure leaves bin/ alone.
set -e
cd "$(dirname "$0")"
rm -rf build
mkdir -p build
cc -std=gnu99 -Wall -Wextra -DMEDIA_NAV_TESTING -fsanitize=address,undefined -Inative \
    test/media_nav_test.c native/media_nav.c -o build/media_nav_test
build/media_nav_test
qnx() { docker run --rm --platform=linux/amd64 -v "$PWD":/src -w /src \
    "${QNX_IMAGE:-qnx65-armv7-toolchain:8.5}" "$@"; }
qnx arm-unknown-nto-qnx6.5.0eabi-gcc -O2 -std=gnu99 -Wall -mfpu=neon -mfloat-abi=softfp \
    -fvisibility=hidden -static-libgcc -fPIC -shared -Wl,-soname,libmedia_nav.so -Inative \
    -o build/libmedia_nav.so native/media_nav.c
# Preloaded into dio_manager: it may export only the one function it wraps, and hold no
# thread-local storage.
exports=$(qnx arm-unknown-nto-qnx6.5.0eabi-nm -D --defined-only build/libmedia_nav.so | awk '$2 == "T" && $3 !~ /^_(btext|init|fini)$/ {print $3}' | sort | tr '\n' ' ')
echo "libmedia_nav.so exports: $exports"
[ "$exports" = "AirPlayReceiverSessionRequestUI " ] || { echo "unexpected exports" >&2; exit 1; }
if qnx arm-unknown-nto-qnx6.5.0eabi-readelf -lW build/libmedia_nav.so | grep -q TLS; then
    echo "thread-local storage in libmedia_nav.so" >&2
    exit 1
fi
cp build/libmedia_nav.so ../../bin/
echo "bin/libmedia_nav.so"
