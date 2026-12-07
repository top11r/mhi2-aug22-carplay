#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 top11r
#
# Builds touch_cursor.jar: the MMI touchpad as a CarPlay cursor (luka-dev's), with pinch
# and D-pad. Compiled against, and patching, the stock HMI classes, which are not part of
# this repo: convert your own unit's lsd.jxe (K3346, MU1438) to a jar and pass its path.
#
#   ASM_CP=<asm-9.7.jar:asm-tree-9.7.jar:asm-analysis-9.7.jar> build.sh <stock lsd.jar>
#
# Output: ../../bin/touch_cursor.jar, cursor_render and libtouch_pinch.so; built in build/.
# ../carplay_hooks/tools/HookPatch.java writes the patched VirtualButton into the jar (the CarPlay
# controller hooks are carplay_hooks.jar's, which calls TouchHook), each hook asserting one site. The native parts build in luka-dev's qnx65-armv7-toolchain image (QNX_IMAGE,
# as for src/carplay_tel). All host tests run first; a failure leaves bin/ alone.
set -e
cd "$(dirname "$0")"
STOCK=${1:?usage: build.sh <stock lsd.jar>}
ASM_CP=${ASM_CP:?set ASM_CP to the ASM 9.7 core, tree and analysis jars}
JAVAC=${JAVAC:-/Library/Java/JavaVirtualMachines/zulu-8.jdk/Contents/Home/bin/javac}
JAR=${JAR:-/Library/Java/JavaVirtualMachines/zulu-8.jdk/Contents/Home/bin/jar}
JAVA=${JAVA:-${JAVAC%c}}
rm -rf build
mkdir -p build/classes build/tools build/test build/hooks
# carplay_hooks.jar's classes: compiled against, not packed (they ship in their own jar).
"$JAVAC" -nowarn -Xlint:-options -source 1.4 -target 1.4 -encoding UTF-8 \
    -cp "$STOCK" -d build/hooks $(find ../carplay_hooks/java -name '*.java')
find java -name '*.java' > build/sources
"$JAVAC" -nowarn -Xlint:-options -source 1.4 -target 1.4 -encoding UTF-8 \
    -cp "build/hooks:$STOCK" -d build/classes @build/sources
# J9 Foundation has no regex: String.split and friends link on the host but freeze the HMI.
if grep -n -E '\.(split|matches|replaceAll|replaceFirst)\(|java\.util\.regex' $(cat build/sources); then
    echo "regex API in the jar sources" >&2
    exit 1
fi
"$JAVAC" -nowarn -source 1.8 -target 1.8 -cp "$ASM_CP" -d build/tools ../carplay_hooks/tools/HookPatch.java
"$JAVA" -cp "build/tools:$ASM_CP" HookPatch "$STOCK" build/classes widget
# Host tests: our classes (and the patched ones) ahead of the stock ones, as on the unit.
find test -name '*.java' > build/test-sources
"$JAVAC" -nowarn -source 1.8 -target 1.8 -encoding UTF-8 -cp "build/classes:build/hooks:$STOCK" -d build/test @build/test-sources
for t in PadGesturesTest TouchpadControllerTest com.mhi2.touch.TouchHooksTest \
        com.mhi2.touch.CursorClickTest com.mhi2.touch.StartGateTest com.mhi2.touch.CursorChannelTest \
        com.mhi2.touch.ScenarioTest; do
    "$JAVA" -cp "build/test:build/classes:build/hooks:$STOCK" $t
done
# With rgd_hook's display table (test-stub stands in for it) the B9 touchpad car gets the cursor.
mkdir -p build/test-stub
"$JAVAC" -nowarn -source 1.8 -target 1.8 -d build/test-stub test-stub/de/audi/tghu/fwhmi/DisplayManagerMIB2High.java
"$JAVA" -cp "build/test-stub:build/test:build/classes:build/hooks:$STOCK" com.mhi2.touch.StartGateTest --layer
# The HMI's J9 loads no class above version 48 (Java 1.4): check every class in the jar.
for c in $(find build/classes -name '*.class'); do
    v=$(od -An -j7 -N1 -tu1 "$c" | tr -d ' ')
    [ "$v" -le 48 ] || { echo "$c: class version $v, the HMI's J9 takes at most 48" >&2; exit 1; }
done
"$JAR" cf build/touch_cursor.jar -C build/classes .

# Native: host tests (luka-dev's ring and pinch tests, our bus client) under ASan/UBSan.
mkdir -p build/native
for t in cursor_pinch_test pinch_passive_test cursor_overlay_test bus_test; do
    cc -std=gnu99 -D_DEFAULT_SOURCE -fsanitize=address,undefined -include test/native/macos_compat.h \
        -Inative "test/native/$t.c" $( [ $t = bus_test ] && echo native/framework/bus.c ) \
        native/framework/logging.c -o "build/native/$t" -lpthread -lm
    "build/native/$t"
done
# The unit: QNX 6.5 ARMv7 with NEON, as luka-dev builds it; libgcc linked in.
qnx() { docker run --rm --platform=linux/amd64 -v "$PWD":/src -w /src \
    "${QNX_IMAGE:-qnx65-armv7-toolchain:8.5}" "$@"; }
CC="arm-unknown-nto-qnx6.5.0eabi-gcc -O2 -std=gnu99 -Wall -mfpu=neon -mfloat-abi=softfp -fvisibility=hidden -static-libgcc -Inative"
qnx $CC -o build/native/cursor_render native/cursor_render.c native/cursor_overlay.c native/display_kd.c \
    native/framework/bus.c native/framework/logging.c -lsocket -lm
qnx $CC -fPIC -shared -Wl,-soname,libtouch_pinch.so -o build/native/libtouch_pinch.so \
    native/pinch_preload.c native/pinch.c native/framework/bus.c native/framework/logging.c -lsocket
# Preloaded into dio_manager: only the four seams may be exported (the rest would bind
# to libcarplay_hook.so's own bus_*/log_* names), and no thread-local storage.
exports=$(qnx arm-unknown-nto-qnx6.5.0eabi-nm -D --defined-only build/native/libtouch_pinch.so | awk '$2 == "T" && $3 !~ /^_(btext|init|fini)$/ {print $3}' | sort | tr '\n' ' ')
echo "libtouch_pinch.so exports: $exports"
[ "$exports" = "AirPlayCopyServerInfo AirPlayReceiverSessionSetup AirPlayReceiverSessionTearDown HIDDevicePostReport " ] \
    || { echo "unexpected exports" >&2; exit 1; }
if qnx arm-unknown-nto-qnx6.5.0eabi-readelf -lW build/native/libtouch_pinch.so | grep -q TLS; then
    echo "thread-local storage in libtouch_pinch.so" >&2
    exit 1
fi

cp build/touch_cursor.jar build/native/cursor_render build/native/libtouch_pinch.so ../../bin/
echo "bin/touch_cursor.jar bin/cursor_render bin/libtouch_pinch.so"
