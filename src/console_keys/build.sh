#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 top11r
#
# Builds console_keys.jar: NAV/MAP, MEDIA and TEL open CarPlay while it is connected (after
# luka-dev's ConsoleKeyCarPlay). Called by carplay_hooks.jar, which must be installed with it.
# Compiled against the stock HMI classes, which are not part of this repo: convert your own
# unit's lsd.jxe (K3346, MU1438) to a jar and pass its path.
#
#   build.sh <stock lsd.jar>
#
# Output: ../../bin/console_keys.jar; built in build/. The host test runs first.
set -e
cd "$(dirname "$0")"
STOCK=${1:?usage: build.sh <stock lsd.jar>}
JAVAC=${JAVAC:-/Library/Java/JavaVirtualMachines/zulu-8.jdk/Contents/Home/bin/javac}
JAR=${JAR:-/Library/Java/JavaVirtualMachines/zulu-8.jdk/Contents/Home/bin/jar}
JAVA=${JAVA:-${JAVAC%c}}
rm -rf build
mkdir -p build/classes build/hooks build/test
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
"$JAVAC" -nowarn -source 1.8 -target 1.8 -encoding UTF-8 -cp "build/classes:build/hooks:$STOCK" \
    -d build/test test/ConsoleKeysTest.java
"$JAVA" -cp "build/test:build/classes:build/hooks:$STOCK" com.mhi2.keys.ConsoleKeysTest
for c in $(find build/classes -name '*.class'); do
    v=$(od -An -j7 -N1 -tu1 "$c" | tr -d ' ')
    [ "$v" -le 48 ] || { echo "$c: class version $v, the HMI's J9 takes at most 48" >&2; exit 1; }
done
"$JAR" cf build/console_keys.jar -C build/classes .
cp build/console_keys.jar ../../bin/
