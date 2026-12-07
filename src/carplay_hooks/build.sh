#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 top11r
#
# Builds carplay_hooks.jar: the one patched copy of the stock CarPlay DSI controller, calling the
# feature jars that are installed (touch_cursor.jar, console_keys.jar). Compiled against, and
# patching, the stock HMI classes, which are not part of this repo: convert your own unit's
# lsd.jxe (K3346, MU1438) to a jar and pass its path.
#
#   ASM_CP=<asm-9.7.jar:asm-tree-9.7.jar:asm-analysis-9.7.jar> build.sh <stock lsd.jar>
#
# Output: ../../bin/carplay_hooks.jar; built in build/. The host test runs first.
set -e
cd "$(dirname "$0")"
STOCK=${1:?usage: build.sh <stock lsd.jar>}
ASM_CP=${ASM_CP:?set ASM_CP to the ASM 9.7 core, tree and analysis jars}
JAVAC=${JAVAC:-/Library/Java/JavaVirtualMachines/zulu-8.jdk/Contents/Home/bin/javac}
JAR=${JAR:-/Library/Java/JavaVirtualMachines/zulu-8.jdk/Contents/Home/bin/jar}
JAVA=${JAVA:-${JAVAC%c}}
rm -rf build
mkdir -p build/classes build/tools build/test
find java -name '*.java' > build/sources
"$JAVAC" -nowarn -Xlint:-options -source 1.4 -target 1.4 -encoding UTF-8 -cp "$STOCK" -d build/classes @build/sources
# J9 Foundation has no regex: String.split and friends link on the host but freeze the HMI.
if grep -n -E '\.(split|matches|replaceAll|replaceFirst)\(|java\.util\.regex' $(cat build/sources); then
    echo "regex API in the jar sources" >&2
    exit 1
fi
"$JAVAC" -nowarn -source 1.8 -target 1.8 -cp "$ASM_CP" -d build/tools tools/HookPatch.java
"$JAVA" -cp "build/tools:$ASM_CP" HookPatch "$STOCK" build/classes controller
"$JAVAC" -nowarn -source 1.8 -target 1.8 -cp "build/classes:$STOCK" -d build/test test/CarplayHooksTest.java
"$JAVA" -cp "build/test:build/classes:$STOCK" com.mhi2.hooks.CarplayHooksTest
# The HMI's J9 loads no class above version 48 (Java 1.4): check every class in the jar.
for c in $(find build/classes -name '*.class'); do
    v=$(od -An -j7 -N1 -tu1 "$c" | tr -d ' ')
    [ "$v" -le 48 ] || { echo "$c: class version $v, the HMI's J9 takes at most 48" >&2; exit 1; }
done
"$JAR" cf build/carplay_hooks.jar -C build/classes .
cp build/carplay_hooks.jar ../../bin/
