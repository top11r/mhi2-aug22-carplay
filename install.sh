#!/bin/sh
#
# install.sh - installs the MHI2 AU37x CarPlay patches ON THE UNIT.
#
# PRIVATE K3346 BUILD (MHI2_ER_AUG22_K3346, MU1438) - not for distribution.
# His v1.1.13 installer, ported to what was tested on the car: K3346 and K3347
# only, HMI jars rebuilt against the MU1438 HMI, libcarplay_hook.so with the
# K3346 patches, no compiled shaders (both renderers compile their built-in
# GLSL with the unit's own compiler), and the K3346 stage test installs taken
# over.
#
# Runs on the head unit itself (QNX 6.5 /bin/sh) - either over ssh/telnet
# after copying this directory across, or from the SD card via M.I.B.
# (Advanced Settings -> Run Custom Script; see custom.sh).
#
# What it does:
#   0. Checks the firmware train and stops, changing nothing, on anything
#      that is not MHI2_*_AUG22_K3344* to K3347*, or when another CarPlay/HMI
#      mod is on the unit (MIBSI, mib2q-carplay-rgi, unknown jars;
#      IGNORE_CONFLICTS=1 lets unknown jars through).  Every part below is
#      for these trains, so none checks the train again.
#      M.I.B.'s NavActiveIgnore jar is switched off, uninstall puts it back.
#   1. Remounts /mnt/app and /mnt/system read-write.
#   2. Backs up every file it is going to change, once, as <file>.orig.
#   3. Copies the jars into the HMI's jar directory (touchpad cursor, console keys and
#      cover art unless left out with TOUCHPAD=0 / CONSOLE_KEYS=0 / COVERART=0, the CarPlay
#      settings menu, and the
#      parking-sensor popup beside CarPlay unless left out with PDC=0)
#      and the native hooks into /mnt/app/eso/hmi/lib.
#   4. Adds LD_PRELOAD for the cover-art hook (and the touchpad's pinch library and
#      the console keys' libmedia_nav.so, and the cockpit map's libmap_view.so,
#      after it) to the carplay child in smartphone_integrator.json -
#      line-based, no sed (the unit has none).
#   5. Installs route guidance (RGI): the RGI jar, the cluster renderer, and a
#      shim in front of mm-ipod that preloads the hook and starts the
#      renderer's supervisor.  Adds the renderer's window to displaymanager.json
#      (libkdk_strip.so).  Skip it with RGI=0.
#   6. Installs the CarPlay map in the cluster (AltScreen): its renderer and
#      supervisor, and the marker that turns it on.  Needs route guidance;
#      skip it alone with ALTSCREEN=0.
#   7. Removes the pre-drawn maneuver frames, if an older install left them
#      (with or without route guidance).
#   8. Undoes a part left out this time (RGI=0, ALTSCREEN=0) that an earlier
#      install put there, and drops files earlier releases used and this one
#      does not.
#   9. On the first install of this version, sets the settings to their
#      defaults; after that only the CarPlay settings menu changes them.
#      On every install, turns on the maneuver symbol for the head-up display
#      (rgd_keep_bap_symbol).
#  10. Tells you to reboot.
#
# Everything is idempotent: running it twice changes nothing the second time.
# POSIX sh only - no bashisms, and none of sed, awk or dirname: the unit
# has no such utilities.

set -u

JARS_DIR=/mnt/app/eso/hmi/lsd/jars
LIB_DIR=/mnt/app/eso/hmi/lib
SO_DEST=$LIB_DIR/libcarplay_hook.so
CFG=/mnt/system/etc/eso/production/smartphone_integrator.json
LOG=/tmp/carplay_install.log

# Route guidance (RGI).  RGI=0 leaves the whole feature out of the install;
# everything else here is unaffected either way.
RGI=${RGI:-1}
RGD_SO=$LIB_DIR/librgd_hook.so
# Call actions and lists for the cockpit phone tab: preloaded into mm-ipod next to the hook.
TEL_SO=$LIB_DIR/libcarplay_tel.so
RGD_JAR=$JARS_DIR/rgd_hook.jar
RENDER=$LIB_DIR/maneuver_render
# Keeps the cockpit's own straight arrow off the maneuver tile: preloaded into the renderer.
KDK_SO=$LIB_DIR/libkdk_strip.so
DM_CFG=/mnt/system/etc/eso/production/displaymanager.json
DM_LINE='            { "id" : 97, "annotation" : true, "filtering" : "nearest" },'
ATLAS=$LIB_DIR/flag_atlas.rgba
BLANK=$LIB_DIR/rgd_blank.png
SHADER_DIR=$LIB_DIR/shaders
SUPERVISOR=$LIB_DIR/rgd_render_sup.sh
SBIN=/mnt/app/armle/usr/sbin
# Releases up to 2026-09-19 shipped ~5400 pre-drawn PNGs here, about 90 MB of
# them. The renderer replaced the lot, so an upgrade deletes them.
FRAMES_DIR=$LIB_DIR/rgd_frames
SHADERS="main.vert main.frag fxaa.vert fxaa.frag"

# The CarPlay map in the cluster.  Rides on route guidance (the jar declares its
# cluster context, the route-guidance supervisor starts its renderer), so
# RGI=0 leaves it out too.  ALTSCREEN=0 leaves out only this.
ALTSCREEN=${ALTSCREEN:-1}
[ "$RGI" = "0" ] && ALTSCREEN=0
ALT_RENDER=$LIB_DIR/altscreen_render
ALT_SUP=$LIB_DIR/altscreen_sup.sh
ALT_SHADER_DIR=$LIB_DIR/altscreen_shaders
ALT_SHADERS="main.vert video.frag intro.frag"
ALT_ON=/mnt/app/altscreen_inject
ALT_FORCE=/mnt/app/altscreen_force
# The Apple Maps view setting (Extend / Mirror): preloaded after the hook.
MAPVIEW_SO=$LIB_DIR/libmap_view.so

# The parking-sensor popup beside CarPlay is on unless left out: PDC=0 (an
# empty NO_PDC file on the card).  Left out, an earlier copy is removed.
PDC=${PDC:-1}

# The touchpad cursor in CarPlay (touch_cursor.jar, luka-dev's port: the ring
# renderer, its supervisor and the pinch library) and the album art in the
# virtual cockpit (coverart_hook.jar) are on unless left out: TOUCHPAD=0 (or
# DPAD=0, its earlier name) / COVERART=0 (an empty NO_TOUCHPAD or NO_DPAD /
# NO_COVERART file on the card).  Left out, an earlier copy is removed and the
# HMI behaves as stock there.  libcarplay_hook.so stays either way: the
# cockpit map and route guidance use it too.  The cursor ring needs route
# guidance's jar (its display layer); without it the touchpad works as a D-pad.
DPAD=${TOUCHPAD:-${DPAD:-1}}
COVERART=${COVERART:-1}
# Console keys (console_keys.jar): during CarPlay, NAV/MAP, MEDIA and TEL open CarPlay's
# screens; on unless CONSOLE_KEYS=0 (an empty NO_CONSOLE_KEYS on the card).  The touch
# cursor and the console keys both hang off carplay_hooks.jar, the one patched copy of
# the stock CarPlay controller: it is installed while either of them is.
KEYS=${CONSOLE_KEYS:-1}
# MEDIA opens the playing app: libmedia_nav.so, preloaded after the hook, goes with the keys.
MEDIA_SO=$LIB_DIR/libmedia_nav.so
HOOKS=1
[ "$DPAD" = "0" ] && [ "$KEYS" = "0" ] && HOOKS=0
TOUCH_JAR=$JARS_DIR/touch_cursor.jar
CURSOR_BIN=$LIB_DIR/cursor_render
CURSOR_SUP=$LIB_DIR/cursor_render_sup.sh
PINCH_SO=$LIB_DIR/libtouch_pinch.so

# Settings (sport view, arrival time first, directions in the virtual cockpit,
# map for wireless adapters, ...) are not install options: the first install of
# this version sets the defaults, then only MENU > Audi smartphone interface >
# CarPlay settings changes them (mmi_settings.jar).  This file says the
# defaults were set; while it is there, installs leave the setting flags alone.
SETTINGS_STAMP=/mnt/app/mmi_settings_defaults

# No `dirname` either - see the note in custom.sh.  ${0%/*} strips the last
# /component, but leaves $0 untouched when it has no slash at all, so the
# no-slash case has to pick "." explicitly.
if [ -z "${SRC_DIR:-}" ]; then
    case $0 in
        */*) SRC_DIR=${0%/*} ;;
        *)   SRC_DIR=. ;;
    esac
fi
BIN_DIR=$SRC_DIR/bin

say() {
    echo "$@"
    echo "$@" >> "$LOG" 2>/dev/null
}

die() {
    say "!! $*"
    say "!! ABORTED - nothing further was changed."
    exit 1
}

: > "$LOG" 2>/dev/null
say "=== MHI2 AU37x CarPlay patches - install (private K3346 build) ==="
if [ -f "$SRC_DIR/VERSION" ]; then
    read -r VERSION < "$SRC_DIR/VERSION"
    say "release: $VERSION"
fi

# ---------------------------------------------------------------- unit check
[ -d /mnt/app/eso ] || die "/mnt/app/eso not found - this is not an MHI2 unit"
[ -f "$CFG" ] || die "$CFG not found - unexpected firmware layout, stopping"

# The firmware train: the only eligibility check.  The jars replace stock HMI
# classes outright and the hook carries this firmware's offsets; other trains
# carry other versions of them, and on the unit that can be a black main
# screen.  So anything that is not K3344 to K3347 stops here, before a single
# write.
#
# Two sources, the way M.I.B. reads them.  First the text file the software
# update leaves on rcc's persist partition; then the EEPROM, 19 bytes at 0x3A0,
# through modifyE2P on rcc.  The unit has no xxd, sed, tr or printf, so the
# EEPROM bytes are compared as hex.  A trailing CR in the text file is
# harmless: the pattern ends in *.
TRAIN=""
for f in /net/rcc/mnt/efs-persist/SWDL/CachedTrain.txt /mnt/efs-persist/SWDL/CachedTrain.txt; do
    if [ -f "$f" ]; then
        read -r TRAIN < "$f"
        break
    fi
done

TRAIN_OK=""
case "$TRAIN" in
    MHI2_*_AUG22_K3346*) TRAIN_OK=1 ;;
    # K3347 (NAR): same HMI release (G22_C6_190300) and byte-identical CarPlay
    # natives as K3346; only 12 unrelated HMI classes differ.
    MHI2_*_AUG22_K3347*) TRAIN_OK=1 ;;
    # K3344 (ER, MU1438): every image in its package has K3346's checksums
    # (build 2045), only the spare-part list differs.  K3345 (US, MU1439):
    # build 967, the build a K3347 unit runs.  Both confirmed on a car.
    MHI2_*_AUG22_K3344*|MHI2_*_AUG22_K3345*) TRAIN_OK=1 ;;
    "") ;;
    *) TRAIN_OK=0 ;;
esac

# EEPROM: "MHI2_" at 0..4, "_AUG22_" at 7..13, "K3344" to "K3347" at 14..18.
if [ -z "$TRAIN_OK" ]; then
    HEX=""
    for tok in $(on -f rcc /net/rcc/usr/apps/modifyE2P r 3A0 19 2>/dev/null); do
        case "$tok" in
            [0-9a-fA-F][0-9a-fA-F]) HEX="$HEX $tok" ;;
        esac
    done
    case "$HEX" in
        " 4"[dD]" 48 49 32 5"[fF]" "??" "??" 5"[fF]" 41 55 47 32 32 5"[fF]" 4"[bB]" 33 33 34 36"*)
            TRAIN_OK=1; TRAIN="MHI2_??_AUG22_K3346 (from EEPROM)" ;;
        " 4"[dD]" 48 49 32 5"[fF]" "??" "??" 5"[fF]" 41 55 47 32 32 5"[fF]" 4"[bB]" 33 33 34 37"*)
            TRAIN_OK=1; TRAIN="MHI2_??_AUG22_K3347 (from EEPROM)" ;;
        " 4"[dD]" 48 49 32 5"[fF]" "??" "??" 5"[fF]" 41 55 47 32 32 5"[fF]" 4"[bB]" 33 33 34 34"*)
            TRAIN_OK=1; TRAIN="MHI2_??_AUG22_K3344 (from EEPROM)" ;;
        " 4"[dD]" 48 49 32 5"[fF]" "??" "??" 5"[fF]" 41 55 47 32 32 5"[fF]" 4"[bB]" 33 33 34 35"*)
            TRAIN_OK=1; TRAIN="MHI2_??_AUG22_K3345 (from EEPROM)" ;;
        "") ;;
        *) TRAIN_OK=0; TRAIN="(EEPROM bytes:$HEX)" ;;
    esac
fi

case "$TRAIN_OK" in
    1) say "firmware train: $TRAIN - ok" ;;
    0) say "!! firmware train: $TRAIN"
       say "!! This private build is for MHI2_*_AUG22_K3344 to K3347 only: its jars are built"
       say "!! against that firmware's HMI and its hook carries that firmware's"
       say "!! offsets; on another one they can leave the main screen black."
       die "unsupported firmware train" ;;
    *) say "!! could not read the firmware train (no CachedTrain.txt, no EEPROM answer)."
       say "!! Installing without knowing it is how a black main screen happens."
       die "firmware train unknown" ;;
esac

# ---------------------------------------------------------------- payload
say "payload: $BIN_DIR"
for f in libcarplay_hook.so mmi_settings.jar; do
    [ -f "$BIN_DIR/$f" ] || die "missing payload file: $BIN_DIR/$f"
done
if [ "$DPAD" != "0" ]; then
    for f in touch_cursor.jar cursor_render cursor_render_sup.sh libtouch_pinch.so; do
        [ -f "$BIN_DIR/$f" ] || die "missing payload file: $BIN_DIR/$f (or set TOUCHPAD=0)"
    done
fi
[ "$COVERART" = "0" ] || [ -f "$BIN_DIR/coverart_hook.jar" ] || die "missing payload file: $BIN_DIR/coverart_hook.jar (or set COVERART=0)"
for f in console_keys.jar libmedia_nav.so; do
    [ "$KEYS" = "0" ] || [ -f "$BIN_DIR/$f" ] || die "missing payload file: $BIN_DIR/$f (or set CONSOLE_KEYS=0)"
done
[ "$HOOKS" = "0" ] || [ -f "$BIN_DIR/carplay_hooks.jar" ] || die "missing payload file: $BIN_DIR/carplay_hooks.jar (or set TOUCHPAD=0 and CONSOLE_KEYS=0)"

if [ "$RGI" != "0" ]; then
    for f in rgd_hook.jar librgd_hook.so libcarplay_tel.so; do
        [ -f "$BIN_DIR/$f" ] || die "missing payload file: $BIN_DIR/$f (or set RGI=0)"
    done
    for f in maneuver_render libkdk_strip.so flag_atlas.rgba rgd_blank.png; do
        [ -f "$BIN_DIR/$f" ] || die "missing payload file: $BIN_DIR/$f (or set RGI=0)"
    done
    # K3346: no compiled shaders - see the route-guidance step.
    say "route guidance: ON (RGI=0 skips it)"
    if [ "$ALTSCREEN" != "0" ]; then
        for f in altscreen_render altscreen_sup.sh libmap_view.so; do
            [ -f "$BIN_DIR/$f" ] || die "missing payload file: $BIN_DIR/$f (or set ALTSCREEN=0)"
        done
        say "CarPlay map in the cluster: ON (ALTSCREEN=0 skips it)"
    else
        say "CarPlay map in the cluster: SKIPPED"
    fi
else
    say "route guidance: SKIPPED (RGI=0)"
fi

if [ "$PDC" = "1" ]; then
    say "parking popup beside CarPlay: ON (PDC=0 skips it)"
else
    PDC=0
    say "parking popup beside CarPlay: SKIPPED (PDC=0)"
fi
if [ "$PDC" = "1" ] && [ ! -f "$BIN_DIR/pdc_hook.jar" ]; then
    die "missing payload file: $BIN_DIR/pdc_hook.jar (or set PDC=0)"
fi

if [ ! -f /mnt/app/armle/usr/lib/libiap2client.so.1 ]; then
    say "!! WARNING: libiap2client.so.1 not found."
    say "!! Cover art needs the HARMAN iAP2 stack. The touchpad is unaffected."
fi

# ---------------------------------------------------------------- other mods
# Other CarPlay and cluster mods replace the same stock HMI classes, or the same
# processes (dio_manager, mm-ipod, the iAP2 driver).  Two of them on one unit is
# how the main screen goes black: whichever jar the HMI loads first wins, and a
# mix of two versions of one class can keep the HMI from starting at all.  So
# look before writing anything, and stop on what is known to clash.
#
# Jars nobody here recognises stop the install too, because a black screen is
# the price of guessing wrong.  IGNORE_CONFLICTS=1 (an empty IGNORE_CONFLICTS
# file on the card) lets them through; it does not override the known clashes.
IGNORE_CONFLICTS=${IGNORE_CONFLICTS:-0}
LSD_SH=/mnt/app/eso/hmi/lsd/lsd.sh
[ -f "$LSD_SH" ] || LSD_SH=/eso/hmi/lsd/lsd.sh
CONFLICT=0
NAVIGNORE=""
UNKNOWN=""

say ""
say "--- other mods ---"

# MIBSI: replaces dio_manager, gal, the iAP2 driver and lsd.sh, and keeps its
# files under directories named after itself.
for d in /mnt/app/root/mibsi-* /eso/lib/mibsi-* /mnt/app/eso/lib/mibsi-* /eso/mibsi-*; do
    if [ -e "$d" ]; then
        say "!! MIBSI is installed ($d)."
        say "!!   Remove it with its own uninstall card first, then run this again."
        CONFLICT=1
        break
    fi
done

# Anything put on the HMI classpath ahead of the stock jars.  Stock lsd.sh only
# ever appends to BOOTCLASSPATH; a line that prepends is somebody's mod.
if [ -f "$LSD_SH" ] && grep -q -e 'BOOTCLASSPATH="/' -e '/mnt/app/root/' "$LSD_SH"; then
    say "!! $LSD_SH has been changed: it puts other code on the HMI classpath."
    say "!!   Uninstall whatever changed it first (MIBSI does this)."
    CONFLICT=1
fi

# K3346 stage 1 (passive route-guidance test): its RESTORE first.  Stages 2,
# 3a and 3b are taken over further down.
if [ -d /mnt/app/k3346-stage1 ] || [ -f /mnt/app/rgd_passive ]; then
    say "!! the K3346 stage 1 test is still installed (/mnt/app/k3346-stage1 or rgd_passive)."
    say "!!   Run RESTORE from the stage 1 card first, then this again."
    CONFLICT=1
fi

# mib2q-carplay-rgi and its forks: their own startup hooks and a patched
# smartphone_integrator.
if [ -f /mnt/app/root/hooks/carplay_startup.sh ] || \
   [ -f /mnt/app/eso/bin/apps/smartphone_integrator.carplay-stock ]; then
    say "!! Another CarPlay mod is installed (mib2q-carplay-rgi or a fork, /mnt/app/root/hooks/)."
    say "!!   Uninstall it first."
    CONFLICT=1
fi

# A wrapper in front of mm-ipod that is not ours.  Ours keeps the real binary
# in rgd_real/; without that directory mm-ipod must still be the stock binary.
# grep finds nothing in a binary on this unit, which is exactly the test.
if [ "$RGI" != "0" ] && [ ! -f "$SBIN/rgd_real/mm-ipod" ] && \
   grep -q '^#!' "$SBIN/mm-ipod" 2>/dev/null; then
    say "!! $SBIN/mm-ipod is a script, not the stock binary - another mod wraps it."
    say "!!   Uninstall that mod first, or install with RGI=0 (NO_RGI on the card)."
    CONFLICT=1
fi

# Somebody else's LD_PRELOAD on the carplay child, i.e. inside dio_manager.  The
# config step below refuses this too, but by then the jars are already copied;
# asking here leaves the unit untouched.
if ! grep "libcarplay_hook.so" "$CFG" > /dev/null 2>&1; then
    while IFS= read -r line || [ -n "$line" ]; do
        case "$line" in
            *IPL_CONFIG_DIR_DIO_MANAGER*LD_PRELOAD*|*LD_PRELOAD*IPL_CONFIG_DIR_DIO_MANAGER*)
                say "!! dio_manager already has an LD_PRELOAD of its own in $CFG:"
                say "!!   $line"
                say "!!   Another mod hooks into CarPlay. Uninstall it first."
                CONFLICT=1
                ;;
        esac
    done < "$CFG"
fi

# The two things the later steps would stop on, asked now, while stopping
# still leaves the unit untouched: the config must have exactly one carplay env
# line to add the hook to, and mm-ipod must be where the shim goes.
if ! grep "libcarplay_hook.so" "$CFG" > /dev/null 2>&1; then
    HITS=0
    while IFS= read -r line || [ -n "$line" ]; do
        case "$line" in *IPL_CONFIG_DIR_DIO_MANAGER*) HITS=$((HITS + 1)) ;; esac
    done < "$CFG"
    if [ "$HITS" != "1" ]; then
        say "!! $CFG: expected exactly 1 carplay env line, found $HITS."
        say "!!   Unexpected firmware layout - please open an issue and attach this log."
        CONFLICT=1
    fi
fi
if [ "$RGI" != "0" ] && [ ! -f "$SBIN/mm-ipod" ]; then
    say "!! $SBIN/mm-ipod not found - unexpected firmware layout."
    say "!!   Route guidance cannot be installed here; RGI=0 (NO_RGI on the card) leaves it out."
    CONFLICT=1
fi

# The jars the HMI loads.  lsd.sh puts every *.jar and *.zip in this directory
# on the classpath, so the names say what is there.
for j in "$JARS_DIR"/*.jar "$JARS_DIR"/*.zip; do
    [ -f "$j" ] || continue
    n=${j##*/}
    case "$n" in
        AppDevelopment.jar|DevelopmentStubEvo.jar|RemoteHMI-Libs-Ext.jar|diag.jar|\
        lang_data.zip|locale.zip|xEventRecorder.jar|xEventRecorderEvo.jar|\
        xTcpKeyPanel.jar|xTcpLog.jar)
            ;;  # stock
        dpad_hook.jar|touch_cursor.jar|carplay_hooks.jar|console_keys.jar|coverart_hook.jar|rgd_hook.jar|pdc_hook.jar|vehdata_hook.jar|mmi_settings.jar)
            ;;  # this project
        NavActiveIgnore.jar|navignore_audi.jar|navignore_vw.jar)
            NAVIGNORE="$NAVIGNORE $n" ;;
        carplay_hook.jar|carplay_hook_cn.jar)
            say "!! $n is another CarPlay mod (mib2q-carplay-rgi or a fork). Uninstall it first."
            CONFLICT=1 ;;
        mhi2-*-hmi-prototype.jar|mhi2-*-vc-bridge.jar)
            say "!! $n belongs to MIBSI. Uninstall MIBSI first."
            CONFLICT=1 ;;
        *)
            UNKNOWN="$UNKNOWN $n" ;;
    esac
done

if [ -n "$UNKNOWN" ]; then
    say "!! Jars this installer does not know, in $JARS_DIR:"
    for n in $UNKNOWN; do say "!!   $n"; done
    if [ "$IGNORE_CONFLICTS" = "1" ]; then
        say "!! IGNORE_CONFLICTS is set - going on anyway."
        # mmi_settings.jar replaces the start-up classes of the Audi smartphone
        # interface; a jar that replaces them too (the unit cannot look inside a
        # jar: no unzip, grep skips binaries) wins or loses by name order, and
        # one of the two then does nothing.
        say "!! If one of them changes the Audi smartphone interface, either it or"
        say "!! the CarPlay settings menu will not work."
    else
        say "!!   If they are another HMI or CarPlay mod, uninstall it first."
        say "!!   If you know they are harmless, run again with IGNORE_CONFLICTS=1"
        say "!!   (or an empty IGNORE_CONFLICTS file next to install.sh on the card)."
        CONFLICT=1
    fi
fi

[ "$CONFLICT" = "0" ] || die "another mod or an unexpected layout is in the way - see above"

# M.I.B.'s NavActiveIgnore replaces org.dsi.ifc.carplay.AppState so that every
# app state and owner reads 0, and the HMI loses track of what CarPlay owns.
# It is switched off further down by a rename that lsd.sh no longer picks up;
# uninstall.sh puts it back.
if [ -n "$NAVIGNORE" ]; then
    say "M.I.B. NavActiveIgnore found:$NAVIGNORE - it will be switched off (uninstall puts it back)"
else
    say "ok: no other mods found"
fi

# ---------------------------------------------------------------- writable
say ""
say "--- remounting partitions read-write ---"
mount -uw /mnt/app 2>/dev/null
mount -uw /mnt/system 2>/dev/null
touch /mnt/app/.rwtest 2>/dev/null || die "/mnt/app is not writable"
rm -f /mnt/app/.rwtest
touch /mnt/system/.rwtest 2>/dev/null || die "/mnt/system is not writable"
rm -f /mnt/system/.rwtest
say "ok: /mnt/app and /mnt/system are writable"

# ---------------------------------------------------------------- K3346 stages
# The stage test cards (2: jars behind a boot guard in lsd.sh, 3a: the hook in
# the config, 3b: the mm-ipod shim) each keep the stock file they replaced.
# Put those back, so the backups below are of stock files and the install runs
# as on a stock unit, then drop the stage folders and their test markers.
ST2=/mnt/app/k3346-stage2; ST3=/mnt/app/k3346-stage3; ST3B=/mnt/app/k3346-stage3b
size_of() { [ -f "$1" ] || { echo ""; return; }; set -- $(ls -l "$1" 2>/dev/null); echo "$5"; }
put_back() {  # put_back <backup> <target> <size> <mode>
    [ "$(size_of "$1")" = "$3" ] || die "stage backup $1 is not the stock file (size) - restore by hand"
    cp "$1" "$2.new" && chmod "$4" "$2.new" && mv "$2.new" "$2" || die "could not put $2 back from $1"
    say "stock back: $2 (from $1)"
}
if [ -d "$ST2" ] || [ -d "$ST3" ] || [ -d "$ST3B" ]; then
    say ""
    say "--- taking over the K3346 stage installs ---"
    if grep -q 'k3346-stage2' "$LSD_SH" 2>/dev/null; then
        put_back "$ST2/lsd.sh.orig" "$LSD_SH" 15079 755
    fi
    if grep "libcarplay_hook.so" "$CFG" > /dev/null 2>&1 && [ ! -f "$CFG.orig" ] && [ -f "$ST3/smartphone_integrator.json.orig" ]; then
        [ "$(size_of "$ST3/smartphone_integrator.json.orig")" = 6788 ] \
            || die "stage backup of the config is not the stock file (size) - restore by hand"
        cat "$ST3/smartphone_integrator.json.orig" > "$CFG" || die "could not put $CFG back"
        say "stock back: $CFG (from $ST3)"
    fi
    if [ -f "$SBIN/rgd_real/mm-ipod" ] && [ ! -f "$SBIN/mm-ipod.orig" ]; then
        put_back "$SBIN/rgd_real/mm-ipod" "$SBIN/mm-ipod" 40297 755
        rm -f "$SBIN/rgd_real/mm-ipod" && rm -r "$SBIN/rgd_real" 2>/dev/null
    fi
    rm -f /mnt/app/rgd_enable /mnt/app/altscreen_fps /mnt/app/altscreen_no_viewareas \
          "$LIB_DIR/altscreen_render.5ms"
    for d in "$ST2" "$ST3" "$ST3B"; do
        [ -d "$d" ] && rm -r "$d" 2>/dev/null
        [ -d "$d" ] && rm -rf "$d"
    done
    say "ok: stage folders removed; continuing as on a stock unit"
fi

# ---------------------------------------------------------------- backup
say ""
say "--- backups ---"
# The config's backup is what uninstall restores, so it has to be the config
# as it is without our hook - and it has to follow the firmware: one kept
# from before a firmware update would put the old firmware's file back.  So
# it is refreshed whenever the config on the unit carries no hook of ours, and
# never taken from one that does (a hook added by hand before the first run).
if grep "libcarplay_hook.so" "$CFG" > /dev/null 2>&1; then
    if [ -f "$CFG.orig" ]; then
        say "backup already present: $CFG.orig (kept, not overwritten)"
    else
        say "no backup taken: $CFG already carries the hook; uninstall strips it line by line"
    fi
else
    cp -p "$CFG" "$CFG.orig.new" && mv "$CFG.orig.new" "$CFG.orig" \
        || { rm -f "$CFG.orig.new"; die "could not back up $CFG"; }
    say "backed up: $CFG -> $CFG.orig"
fi

for n in $NAVIGNORE; do
    mv "$JARS_DIR/$n" "$JARS_DIR/$n.carplay-off" || die "could not switch off $JARS_DIR/$n"
    say "switched off: $JARS_DIR/$n -> $n.carplay-off"
done
# The jars and the .so are new files - nothing stock is replaced, so an
# uninstall is just deleting them again.

# ---------------------------------------------------------------- copy
# is_elf FILE - true only when FILE starts with the ELF magic.  Positive
# evidence of a binary: "not a script" is not enough to act on, a shim taken
# for the real mm-ipod and copied aside would then exec itself for ever.
is_elf() {
    _l=""
    IFS= read -r _l < "$1" 2>/dev/null
    case "$_l" in ?ELF*) return 0 ;; esac
    return 1
}

# put_file SRC DEST MODE - copy beside the target, then rename over it.
# On an upgrade the HMI has the old jar open and dio_manager the old .so
# mapped: a plain cp writes through the file a running process is using, and
# one cut short leaves half a jar on the classpath.  rename() swaps the
# directory entry instead; whoever holds the old file keeps it until the
# reboot.  lsd.sh takes *.jar and *.zip only, so a leftover .new is inert.
put_file() {
    cp "$1" "$2.new" || { rm -f "$2.new"; return 1; }
    chmod "$3" "$2.new"
    mv "$2.new" "$2" || { rm -f "$2.new"; return 1; }
}

say ""
say "--- copying files ---"
[ -d "$JARS_DIR" ] || mkdir -p "$JARS_DIR" || die "could not create $JARS_DIR"
[ -d "$LIB_DIR" ] || mkdir -p "$LIB_DIR" || die "could not create $LIB_DIR"

# Modes are set explicitly: on the M.I.B. path the source is a FAT32 card,
# which carries no Unix modes, and lsd skips an unreadable jar without a word.
# The touchpad, the console keys, their hooks and the cover art: installed, or
# (TOUCHPAD=0 / CONSOLE_KEYS=0 / COVERART=0) taken away.
# touch_cursor.jar replaces dpad_hook.jar (same stock classes): the old one goes either way.
if [ -f "$JARS_DIR/dpad_hook.jar" ]; then
    rm -f "$JARS_DIR/dpad_hook.jar" && say "removed: $JARS_DIR/dpad_hook.jar (replaced by touch_cursor.jar)" \
        || die "could not remove $JARS_DIR/dpad_hook.jar - it would clash with touch_cursor.jar"
fi
# RADIO opens Now Playing unless console_key_radio_off exists: off with the first
# console_keys.jar (also on an update, whose settings stamp is older than the keys).
[ "$KEYS" != "0" ] && [ ! -f "$JARS_DIR/console_keys.jar" ] && RADIO_DEFAULT=1
for pair in "carplay_hooks.jar:$HOOKS:CarPlay hooks for the touchpad cursor and the console keys" \
        "touch_cursor.jar:$DPAD:touchpad cursor" "console_keys.jar:$KEYS:console keys open CarPlay" \
        "coverart_hook.jar:$COVERART:album art in the virtual cockpit"; do
    jar=${pair%%:*}; rest=${pair#*:}; on=${rest%%:*}; what=${rest#*:}
    if [ "$on" = "0" ]; then
        if [ -f "$JARS_DIR/$jar" ]; then
            rm -f "$JARS_DIR/$jar" && say "removed: $JARS_DIR/$jar ($what left out)" \
                || say "!! could not remove $JARS_DIR/$jar"
        else
            say "left out: $what"
        fi
    else
        put_file "$BIN_DIR/$jar" "$JARS_DIR/$jar" 755 || die "copy $jar failed"
        chmod 755 "$JARS_DIR/$jar"
        say "ok: $JARS_DIR/$jar"
    fi
done
if [ -n "${RADIO_DEFAULT:-}" ]; then
    touch /mnt/app/console_key_radio_off && say "ok: RADIO stays the radio (tick it in CarPlay settings > Controls > Console keys)" \
        || say "!! could not create /mnt/app/console_key_radio_off - RADIO will open Now Playing"
fi
put_file "$BIN_DIR/mmi_settings.jar" "$JARS_DIR/mmi_settings.jar" 755 || die "copy mmi_settings.jar failed"
# The cursor ring's renderer and supervisor, the pinch library, the console keys'
# libmedia_nav.so and the cockpit map's libmap_view.so (all three preloaded below).
for f in cursor_render cursor_render_sup.sh libtouch_pinch.so libmedia_nav.so libmap_view.so; do
    off=$DPAD; [ "$f" = libmedia_nav.so ] && off=$KEYS; [ "$f" = libmap_view.so ] && off=$ALTSCREEN
    if [ "$off" = "0" ]; then
        [ -f "$LIB_DIR/$f" ] && { rm -f "$LIB_DIR/$f" && say "removed: $LIB_DIR/$f" || say "!! could not remove $LIB_DIR/$f"; }
    else
        put_file "$BIN_DIR/$f" "$LIB_DIR/$f" 755 || die "copy $f failed"
        say "ok: $LIB_DIR/$f"
    fi
done

# The hook goes in via rename, not a plain cp over the top. On an upgrade
# dio_manager may be running right now with the old .so mapped, and writing
# through that file would be modifying a live process image. rename() swaps
# the directory entry instead: the running process keeps the inode it mapped
# and picks up the new one when it is next started.
cp "$BIN_DIR/libcarplay_hook.so" "$SO_DEST.new" || die "copy libcarplay_hook.so failed"
chmod 755 "$SO_DEST.new"
mv "$SO_DEST.new" "$SO_DEST" || die "could not put libcarplay_hook.so in place"

# Set the modes explicitly. cp gives whatever the umask and the source
# filesystem happen to produce - and on the M.I.B. path the source is a FAT32
# card, which carries no Unix modes at all. Every stock file in the jars
# directory is world-readable (-rwxrwxrwx root:root), so an unreadable jar
# would simply be skipped by lsd with no error anywhere.
chmod 755 "$SO_DEST"
# The sensors popup's background without the black strip under its frame,
# used only over CarPlay. Only the 800-px HMI has it (AU37x); elsewhere the
# directory is missing and the stock background stays.
PDC_BG_DIR=/mnt/app/eso/hmi/lsd/images/HMIEarlyAppsEvoHighScale
if [ "$PDC" = "1" ]; then
    put_file "$BIN_DIR/pdc_hook.jar" "$JARS_DIR/pdc_hook.jar" 755 || die "copy pdc_hook.jar failed"
    say "ok: $JARS_DIR/pdc_hook.jar"
    if [ -d "$PDC_BG_DIR" ] && [ -f "$BIN_DIR/2199999.png" ]; then
        cp "$BIN_DIR/2199999.png" "$PDC_BG_DIR/2199999.png" && chmod 644 "$PDC_BG_DIR/2199999.png" \
            && say "ok: $PDC_BG_DIR/2199999.png" || say "!! could not copy the parking popup background"
    fi
else
    if [ -f "$JARS_DIR/pdc_hook.jar" ]; then
        rm -f "$JARS_DIR/pdc_hook.jar" && say "removed: $JARS_DIR/pdc_hook.jar (parking popup left out)" \
            || say "!! could not remove $JARS_DIR/pdc_hook.jar"
    fi
    rm -f "$PDC_BG_DIR/2199999.png" 2>/dev/null
fi
say "ok: $SO_DEST"

# ---------------------------------------------------------------- config
# The carplay child's env line is unique in the file:
#   "envs":["LD_LIBRARY_PATH=...", "IPL_CONFIG_DIR_DIO_MANAGER=/etc/eso/production"],
# We append our LD_PRELOAD to that array. Line-based, because the unit has no
# sed and no awk; the file is written one key per line, so this is safe.
# Should the array be written one entry per line, the IPL entry last and the
# closing bracket on a line of its own, the entry goes after it with no
# bracket.
say ""
say "--- smartphone_integrator.json ---"

# NOTE: do NOT test for LD_PRELOAD across the whole file. Stock already has one,
# on a different child ("LD_PRELOAD=/eso/lib/libsystemtime_hack.so"), so a
# file-wide test always says "already patched" and the hook silently never
# gets preloaded. The only question that matters is whether OUR entry is on
# the carplay child's env line.
if grep "libcarplay_hook.so" "$CFG" > /dev/null 2>&1; then
    say "our LD_PRELOAD is already on the carplay child - leaving the config alone"
else
    # Built in a copy made with cp -p, so it has the config's own mode and
    # owner, and renamed over the config at the end: the config is either the
    # old file or the whole new one, never one cut short by a failed write.
    NEW=$CFG.new
    cp -p "$CFG" "$NEW" || die "cannot write $NEW"
    : > "$NEW" || die "cannot write $NEW"
    HITS=0
    CONFLICT=0
    while IFS= read -r line || [ -n "$line" ]; do
        case "$line" in
            *IPL_CONFIG_DIR_DIO_MANAGER*)
                HITS=$((HITS + 1))
                case "$line" in
                    *LD_PRELOAD*)
                        # Someone else already preloads into dio_manager. Two
                        # LD_PRELOAD entries in one array is not something to
                        # guess at - stop and let a human look.
                        CONFLICT=1
                        echo "$line" >> "$NEW"
                        ;;
                    *"]"*)
                        # Whatever follows the bracket is kept as it was (a
                        # comma on stock; none if the array ends the object).
                        head=${line%%"]"*}
                        tail=${line#*"]"}
                        echo "$head, \"LD_PRELOAD=$SO_DEST\"]$tail" >> "$NEW"
                        ;;
                    *,)
                        echo "$line \"LD_PRELOAD=$SO_DEST\"," >> "$NEW"
                        ;;
                    *)
                        echo "$line, \"LD_PRELOAD=$SO_DEST\"" >> "$NEW"
                        ;;
                esac
                ;;
            *)
                echo "$line" >> "$NEW"
                ;;
        esac
    done < "$CFG"

    if [ "$HITS" != "1" ]; then
        rm -f "$NEW"
        die "expected exactly 1 carplay env line, found $HITS - config not touched"
    fi
    if [ "$CONFLICT" = "1" ]; then
        rm -f "$NEW"
        die "the carplay child already has an LD_PRELOAD of its own - config not touched, add ours by hand"
    fi
    grep "libcarplay_hook.so" "$NEW" > /dev/null 2>&1 || {
        rm -f "$NEW"
        die "patched config does not contain the hook - config not touched"
    }

    mv "$NEW" "$CFG" || { rm -f "$NEW"; die "could not replace $CFG - it is unchanged"; }
    say "ok: LD_PRELOAD=$SO_DEST added to the carplay child"
fi

# The pinch library, libmedia_nav.so and libmap_view.so ride on our entry, after the hook (each
# chains to the next definition with RTLD_NEXT): "LD_PRELOAD=<hook>[:<pinch>][:<media_nav>][:<map_view>]",
# with the touchpad, the console keys and the cockpit map.  Our entry only, in a copy renamed over the
# config as above.
WANT=$SO_DEST
[ "$DPAD" = "0" ] || WANT=$WANT:$PINCH_SO
[ "$KEYS" = "0" ] || WANT=$WANT:$MEDIA_SO
[ "$ALTSCREEN" = "0" ] || WANT=$WANT:$MAPVIEW_SO
NEW=$CFG.new
cp -p "$CFG" "$NEW" && : > "$NEW" || die "cannot write $NEW"
CHANGED=0
while IFS= read -r line || [ -n "$line" ]; do
    case "$line" in
        *"LD_PRELOAD=$SO_DEST"*\"*)
            head=${line%%"LD_PRELOAD=$SO_DEST"*}
            rest=${line#*"LD_PRELOAD=$SO_DEST"}
            new="${head}LD_PRELOAD=$WANT\"${rest#*\"}"
            [ "$new" = "$line" ] || { line=$new; CHANGED=1; } ;;
    esac
    echo "$line" >> "$NEW"
done < "$CFG"
if [ "$CHANGED" = "0" ]; then
    rm -f "$NEW"
elif grep "libcarplay_hook.so" "$NEW" > /dev/null 2>&1; then
    mv "$NEW" "$CFG" || { rm -f "$NEW"; die "could not replace $CFG - it is unchanged"; }
    say "ok: LD_PRELOAD=$WANT on the carplay child"
else
    rm -f "$NEW"
    die "patched config lost the hook - config not touched"
fi

# kdk_entry add|drop - our line in displaymanager.json's "displayables" list (see
# src/kdk_strip): it lets the maneuver window switch off the cockpit's own straight
# arrow.  One whole line, so dropping it gives the stock file back; built in a
# copy renamed over the config, as above.
kdk_entry() {
    [ -f "$DM_CFG" ] || return 1
    cp -p "$DM_CFG" "$DM_CFG.new" && : > "$DM_CFG.new" || { rm -f "$DM_CFG.new"; return 1; }
    HITS=0
    while IFS= read -r line || [ -n "$line" ]; do
        [ "$line" = "$DM_LINE" ] && continue
        echo "$line" || { HITS=9; break; }
        case "$line" in
            *'"displayables" : ['*)
                HITS=$((HITS + 1))
                [ "$1" = "drop" ] || echo "$DM_LINE" || { HITS=9; break; } ;;
        esac
    done < "$DM_CFG" >> "$DM_CFG.new"
    [ "$HITS" = "1" ] && mv "$DM_CFG.new" "$DM_CFG" && return 0
    rm -f "$DM_CFG.new"
    return 1
}

# ---------------------------------------------------------------- route guidance
if [ "$RGI" != "0" ]; then
    say ""
    say "--- route guidance (RGI) ---"

    put_file "$BIN_DIR/rgd_hook.jar" "$RGD_JAR" 755 || die "copy rgd_hook.jar failed"
    say "ok: $RGD_JAR"

    cp "$BIN_DIR/librgd_hook.so" "$RGD_SO.new" || die "copy librgd_hook.so failed"
    chmod 755 "$RGD_SO.new"
    mv "$RGD_SO.new" "$RGD_SO" || die "could not put librgd_hook.so in place"
    say "ok: $RGD_SO"

    cp "$BIN_DIR/libcarplay_tel.so" "$TEL_SO.new" || die "copy libcarplay_tel.so failed"
    chmod 755 "$TEL_SO.new"
    mv "$TEL_SO.new" "$TEL_SO" || die "could not put libcarplay_tel.so in place"
    say "ok: $TEL_SO"

    # The renderer. A process of its own: it draws the maneuver live into a
    # window of its own that the cluster composites over the head unit's map,
    # and the jar above tells it what to draw.
    cp "$BIN_DIR/maneuver_render" "$RENDER.new" || die "copy maneuver_render failed"
    chmod 755 "$RENDER.new"
    mv "$RENDER.new" "$RENDER" || die "could not put maneuver_render in place"
    say "ok: $RENDER"

    put_file "$BIN_DIR/libkdk_strip.so" "$KDK_SO" 755 || die "copy libkdk_strip.so failed"
    say "ok: $KDK_SO"
    if grep '"id" : 97' "$DM_CFG" > /dev/null 2>&1; then
        say "ok: the maneuver window is already in $DM_CFG"
    elif kdk_entry add; then
        say "ok: maneuver window added to $DM_CFG"
    else
        say "!! $DM_CFG not changed - the cockpit's own straight arrow can cover the maneuver in the Sport layout"
    fi

    cp "$BIN_DIR/flag_atlas.rgba" "$ATLAS" || die "copy flag_atlas.rgba failed"
    cp "$BIN_DIR/rgd_blank.png" "$BLANK" || die "copy rgd_blank.png failed"
    chmod 644 "$ATLAS" "$BLANK"
    say "ok: $ATLAS"
    # A fully transparent bitmap. The HMI creates the overlay displayable from
    # it before the renderer has drawn anything; with no readable bitmap there
    # the displayable does not exist and the cluster overlay never appears.
    say "ok: $BLANK"

    # K3346: NO compiled shaders.  His blobs come from the AU37x GPU driver
    # (17.54); this unit runs 17.37, whose run-time compiler (libcgdrv.so in
    # /mnt/app/root/lib-target) compiles the renderer's built-in GLSL.  A blob
    # directory would be loaded first, so one an earlier install left goes.
    if [ -d "$SHADER_DIR" ]; then
        rm -f "$SHADER_DIR"/*.bin 2>/dev/null
        rm -r "$SHADER_DIR" 2>/dev/null
        say "removed: $SHADER_DIR (blobs for another GPU driver)"
    fi
    # rgd_no_tel keeps librgd_hook's own telephony module off (its list
    # traffic stalled the iAP2 link on K3346). Call actions come from our
    # libcarplay_tel.so instead; the cockpit phone tab has its own off switch,
    # /mnt/app/rgd_phone_off (settings row), which the installer never touches.
    touch /mnt/app/rgd_no_tel || die "could not create /mnt/app/rgd_no_tel"
    say "ok: native telephony off (/mnt/app/rgd_no_tel)"
    if [ -f /mnt/app/rgd_phone_off ]; then
        say "ok: cockpit phone tab off (/mnt/app/rgd_phone_off kept)"
    else
        say "ok: cockpit phone tab on (touch /mnt/app/rgd_phone_off to switch it off)"
    fi

    # The supervisor keeps exactly one renderer alive. Started by the shim
    # below, so it comes up with the CarPlay session and goes with the ignition.
    cat > "$SUPERVISOR.new" <<'SUP'
#!/bin/sh
# Keeps exactly one maneuver_render alive. Started in the background by the
# mm-ipod shim; exits when /mnt/app/rgd_disable appears.
BIN=/mnt/app/eso/hmi/lib/maneuver_render
LOG=/dev/null
# Only with the window in displaymanager's list: without it the strip shows in the tile.
KDK=/mnt/app/eso/hmi/lib/libkdk_strip.so
[ -f "$KDK" ] && grep '"id" : 97' /mnt/system/etc/eso/production/displaymanager.json > /dev/null 2>&1 || KDK=
# The lock lives in RAM on purpose: a reboot must clear it, and a stale lock
# from a hard power-off must not block the next start.
LOCK=/dev/shmem/rgd_render_sup.pid
# Two directories have to be searchable. /eso/lib holds libdisplayinit.so,
# which the renderer dlopens to create its window; the lib directory is its
# own, and being in it also lets it find flag_atlas.rgba and shaders/ by
# relative path.
LD_LIBRARY_PATH=/mnt/app/eso/hmi/lib:/eso/lib:$LD_LIBRARY_PATH:/mnt/app/root/lib-target
export LD_LIBRARY_PATH
cd /mnt/app/eso/hmi/lib 2>/dev/null

[ -f /mnt/app/rgd_disable ] && exit 0

if [ -f "$LOCK" ]; then
    read old < "$LOCK"
    # kill -0 only probes, it does not signal. A live pid means a supervisor is
    # already running and this invocation has nothing to do.
    if [ -n "$old" ] && kill -0 "$old" 2>/dev/null; then exit 0; fi
fi
echo $$ > "$LOCK"

# The CarPlay map in the cluster rides the same start: its own script decides
# whether to run (it is installed and switched on) and keeps itself single.
[ -x /mnt/app/eso/hmi/lib/altscreen_sup.sh ] && /mnt/app/eso/hmi/lib/altscreen_sup.sh &

while [ ! -f /mnt/app/rgd_disable ]; do
    if [ -n "$KDK" ]; then
        LD_PRELOAD=$KDK "$BIN" >> "$LOG" 2>&1
    else
        "$BIN" >> "$LOG" 2>&1
    fi
    # A crash loop must not spin on flash writes.
    sleep 2
done
rm -f "$LOCK"
SUP
    chmod 755 "$SUPERVISOR.new"
    mv "$SUPERVISOR.new" "$SUPERVISOR" || die "could not install $SUPERVISOR"
    say "ok: $SUPERVISOR"

    # The shim.  mm-ipod is started by usblauncher out of a config on flash,
    # which we do not touch; instead the binary on /mnt/app is replaced by a
    # script that preloads the hook and execs the real one.  The real binary
    # keeps the name mm-ipod under rgd_real/, because the hook gates on
    # argv[0]'s basename.
    if [ ! -f "$SBIN/mm-ipod" ]; then
        die "$SBIN/mm-ipod not found - unexpected firmware layout"
    fi
    if [ ! -f "$SBIN/rgd_real/mm-ipod" ]; then
        mkdir -p "$SBIN/rgd_real" || die "could not create $SBIN/rgd_real"
        cp -p "$SBIN/mm-ipod" "$SBIN/rgd_real/mm-ipod" || die "could not copy mm-ipod aside"
        cp -p "$SBIN/mm-ipod" "$SBIN/mm-ipod.orig" || die "could not back up mm-ipod"
        say "saved the original mm-ipod ($SBIN/mm-ipod.orig)"
    elif ! is_elf "$SBIN/mm-ipod"; then
        say "shim already installed - refreshing it"
    else
        # rgd_real/ is there but mm-ipod is a binary again: a firmware update
        # or a restore by hand put it back.  That binary is the one to run
        # from now on - the copy kept aside is the old firmware's.
        cp -p "$SBIN/mm-ipod" "$SBIN/rgd_real/mm-ipod.new" \
            && mv "$SBIN/rgd_real/mm-ipod.new" "$SBIN/rgd_real/mm-ipod" \
            || die "could not copy the new mm-ipod aside"
        cp -p "$SBIN/mm-ipod" "$SBIN/mm-ipod.orig" || die "could not back up mm-ipod"
        say "mm-ipod was replaced since the last install - saved the new one ($SBIN/mm-ipod.orig)"
    fi

    cat > "$SBIN/mm-ipod.new" <<'SHIM'
#!/bin/sh
# Route-guidance shim.  The real binary is in rgd_real/ under its own name so
# argv[0] stays "mm-ipod" - the hook gates on that.
# Off switch: touch /mnt/app/rgd_disable, then reboot.
# The cluster renderer is a process of its own, and this shim is the one thing
# that already runs exactly when a CarPlay session starts.  Its supervisor is a
# singleton, so a second mm-ipod does not stack copies.  Started BEFORE the
# preload is set: the hook is for mm-ipod alone, and set first it was loaded
# into the supervisor, both renderers and every sleep they run.
[ -f /mnt/app/rgd_disable ] || [ ! -x /mnt/app/eso/hmi/lib/rgd_render_sup.sh ] || \
    /mnt/app/eso/hmi/lib/rgd_render_sup.sh &
# The touchpad cursor's ring; a singleton too, it exits while touch_cursor.jar is absent.
[ ! -x /mnt/app/eso/hmi/lib/cursor_render_sup.sh ] || /mnt/app/eso/hmi/lib/cursor_render_sup.sh &
if [ ! -f /mnt/app/rgd_disable ]; then
    LD_PRELOAD=/mnt/app/eso/hmi/lib/librgd_hook.so
    # Call actions and lists for the cockpit (libcarplay_tel.so needs the hook loaded).
    [ -f /mnt/app/eso/hmi/lib/libcarplay_tel.so ] && \
        LD_PRELOAD=$LD_PRELOAD:/mnt/app/eso/hmi/lib/libcarplay_tel.so
    export LD_PRELOAD
fi
exec /mnt/app/armle/usr/sbin/rgd_real/mm-ipod "$@"
SHIM
    chmod 755 "$SBIN/mm-ipod.new"
    mv "$SBIN/mm-ipod.new" "$SBIN/mm-ipod" || die "could not install the shim"
    say "ok: $SBIN/mm-ipod (shim)"
fi

# ---------------------------------------------------------------- altscreen
if [ "$ALTSCREEN" != "0" ]; then
    say ""
    say "--- CarPlay map in the cluster ---"
    cp "$BIN_DIR/altscreen_render" "$ALT_RENDER.new" || die "copy altscreen_render failed"
    chmod 755 "$ALT_RENDER.new"
    mv "$ALT_RENDER.new" "$ALT_RENDER" || die "could not put altscreen_render in place"
    say "ok: $ALT_RENDER"

    cp "$BIN_DIR/altscreen_sup.sh" "$ALT_SUP.new" || die "copy altscreen_sup.sh failed"
    chmod 755 "$ALT_SUP.new"
    mv "$ALT_SUP.new" "$ALT_SUP" || die "could not put altscreen_sup.sh in place"
    say "ok: $ALT_SUP"

    # K3346: no compiled shaders here either (see route guidance).
    if [ -d "$ALT_SHADER_DIR" ]; then
        rm -f "$ALT_SHADER_DIR"/*.bin 2>/dev/null
        rm -r "$ALT_SHADER_DIR" 2>/dev/null
        say "removed: $ALT_SHADER_DIR (blobs for another GPU driver)"
    fi

    touch "$ALT_ON" || die "could not create $ALT_ON"
    say "ok: switched on"

    # Sport and Classic: turn card always on top. The hook sends this file's address in
    # the small views; iOS keeps the card's last side unless one is sent. Kept if the
    # file already names a side; otherwise added next to what is there.
    SMALL_URL=/mnt/app/altscreen_url_small
    line=
    [ -f "$SMALL_URL" ] && read -r line < "$SMALL_URL"
    case "$line" in
        maps:*maneuverLayout=*) ;;
        maps:*\?*) echo "$line&maneuverLayout=topAligned" > "$SMALL_URL" || die "could not write $SMALL_URL" ;;
        maps:*) echo "$line?maneuverLayout=topAligned" > "$SMALL_URL" || die "could not write $SMALL_URL" ;;
        *) echo "maps:/car/instrumentcluster?maneuverLayout=topAligned" > "$SMALL_URL" || die "could not write $SMALL_URL" ;;
    esac
    say "ok: turn card on top in the Sport and Classic views ($SMALL_URL)"
else
    # Left out on purpose (ALTSCREEN=0, or RGI=0 which it rides on): take away
    # whatever an earlier install put there, so nothing of it keeps running.
    if [ -f "$ALT_ON" ] || [ -f "$ALT_RENDER" ] || [ -d "$ALT_SHADER_DIR" ]; then
        say ""
        say "--- CarPlay map in the cluster: removing an earlier install ---"
        rm -f "$ALT_ON" "$ALT_SUP" "$ALT_RENDER" "$ALT_FORCE" /mnt/app/altscreen_cluster_off /mnt/app/altscreen_url_small \
            /mnt/app/altscreen_size /mnt/app/altscreen_areas /mnt/app/altscreen_maps_view
        # a later install with the map sets the scale's default again
        [ -f "$SETTINGS_STAMP" ] && : > "$SETTINGS_STAMP"
        if [ -d "$ALT_SHADER_DIR" ]; then
            rm -f "$ALT_SHADER_DIR"/*.bin 2>/dev/null
            rm -r "$ALT_SHADER_DIR" 2>/dev/null
        fi
        say "ok: removed"
    fi
fi

# ---------------------------------------------------------------- RGI=0
# Settings: defaults once, then the car's choices stay (see SETTINGS_STAMP).
# rgd_cancel_native: the car's own navigation can hold a route of its own (one
# it resumes after a restart, or picks up when the phone is already navigating
# at connect) and then takes the cluster; with this flag the jar cancels that
# route when CarPlay route guidance takes over - on by default.
say ""
if [ -f "$SETTINGS_STAMP" ]; then
    say "keeping the settings chosen in the car ($SETTINGS_STAMP is present)"
else
    rm -f /mnt/app/rgd_disable /mnt/app/rgd_map_only /mnt/app/rgd_sport /mnt/app/rgd_eta_default /mnt/app/rgd_no_arrow_fill \
          /mnt/app/altscreen_cluster_off "$ALT_FORCE"
    touch /mnt/app/rgd_cancel_native || die "could not create /mnt/app/rgd_cancel_native"
    touch "$SETTINGS_STAMP" || die "could not create $SETTINGS_STAMP"
    say "ok: settings set to their defaults; change them in MENU > Audi smartphone interface > CarPlay settings"
fi

# The earlier "Phone's arrival time" row also wrote a view-area shift and an empty
# street-box marker; the per-view rows write only the address. Remove both while
# they hold exactly what that row wrote; hand-written files stay.
OLD_ETA_AREAS="0 0 1440 540 360 100 720 280
0 0 1440 540 110 120 380 320
0 0 1440 540 520 120 400 320"
if [ -f /mnt/app/altscreen_areas ] && [ "$(cat /mnt/app/altscreen_areas)" = "$OLD_ETA_AREAS" ]; then
    rm -f /mnt/app/altscreen_areas && say "removed: /mnt/app/altscreen_areas (written by the old arrival-time row)"
fi

# Map scale: Compact by default, once (also on an update, whose settings stamp is older
# than the scale: the stamp then lacks "map_scale"). Without altscreen_size the scale is
# Standard, so a later choice of Standard stays. The areas are Settings.areas() for Compact,
# without and with the Sport and Classic arrival time; hand-written areas keep Standard.
ETA_AREAS="0 0 1440 540 360 100 720 280
0 0 1440 540 110 90 380 305
0 0 1440 540 520 90 400 305"
COMPACT_AREAS="0 0 1918 608 480 132 960 372
0 0 1918 608 146 132 506 426
0 0 1918 608 692 132 532 426"
COMPACT_ETA_AREAS="0 0 1918 608 480 132 960 372
0 0 1918 608 146 120 506 406
0 0 1918 608 692 120 532 406"
if [ "$ALTSCREEN" != "0" ] && ! grep map_scale "$SETTINGS_STAMP" > /dev/null 2>&1; then
    if [ ! -f /mnt/app/altscreen_size ]; then
        areas=
        [ -f /mnt/app/altscreen_areas ] && areas=$(cat /mnt/app/altscreen_areas)
        case "$areas" in
            ""|"$COMPACT_AREAS") areas=$COMPACT_AREAS ;;
            "$ETA_AREAS"|"$COMPACT_ETA_AREAS") areas=$COMPACT_ETA_AREAS ;;
            *) areas= ;;
        esac
        if [ -n "$areas" ]; then
            echo "$areas" > /mnt/app/altscreen_areas && echo "1920 608 320 101" > /mnt/app/altscreen_size \
                || die "could not write /mnt/app/altscreen_size and altscreen_areas"
            say "ok: map scale Compact (change it in CarPlay settings > Virtual cockpit map)"
        else
            say "map scale stays Standard: /mnt/app/altscreen_areas is hand-written"
        fi
    fi
    echo map_scale > "$SETTINGS_STAMP" || die "could not write $SETTINGS_STAMP"
fi
if [ -f /mnt/app/rgd_blank_street ] && [ ! -s /mnt/app/rgd_blank_street ]; then
    rm -f /mnt/app/rgd_blank_street && say "removed: /mnt/app/rgd_blank_street (written by the old arrival-time row)"
fi

# rgd_keep_bap_symbol: while CarPlay's tile owns the cockpit, the jar sends the
# real maneuver symbol over BAP instead of "no symbol"; the head-up display
# takes its arrow from it and drops the arrow after ~3 s without it. Set on
# every install; rm /mnt/app/rgd_keep_bap_symbol switches it off until then.
touch /mnt/app/rgd_keep_bap_symbol || die "could not create /mnt/app/rgd_keep_bap_symbol"
say "ok: maneuver symbol for the head-up display on (/mnt/app/rgd_keep_bap_symbol)"

# Route guidance left out of an install that had it: undo it the way
# uninstall.sh does - the shim first, so that mm-ipod starts stock even if
# anything after it fails - instead of leaving the old version running beside
# the new jars.
if [ "$RGI" = "0" ] && { [ -f "$RGD_JAR" ] || [ -f "$SBIN/rgd_real/mm-ipod" ]; }; then
    say ""
    say "--- route guidance: removing an earlier install (RGI=0) ---"
    # Beside it and then over it: a running mm-ipod keeps the file busy, and
    # writing into it fails with "cannot create".
    if [ -f "$SBIN/mm-ipod.orig" ]; then
        cp "$SBIN/mm-ipod.orig" "$SBIN/mm-ipod.new" && chmod 755 "$SBIN/mm-ipod.new" \
            && mv "$SBIN/mm-ipod.new" "$SBIN/mm-ipod" \
            && say "restored $SBIN/mm-ipod" || die "could not restore $SBIN/mm-ipod"
    elif [ -f "$SBIN/rgd_real/mm-ipod" ]; then
        cp "$SBIN/rgd_real/mm-ipod" "$SBIN/mm-ipod.new" && chmod 755 "$SBIN/mm-ipod.new" \
            && mv "$SBIN/mm-ipod.new" "$SBIN/mm-ipod" \
            && say "restored $SBIN/mm-ipod" || die "could not restore $SBIN/mm-ipod"
    fi
    if grep '"id" : 97' "$DM_CFG" > /dev/null 2>&1; then
        kdk_entry drop && say "ok: maneuver window taken out of $DM_CFG" || say "!! could not restore $DM_CFG"
    fi
    for f in "$SUPERVISOR" "$RENDER" "$KDK_SO" "$ATLAS" "$BLANK" "$RGD_JAR" "$RGD_SO" "$TEL_SO"; do
        [ -f "$f" ] && { rm -f "$f" && say "removed: $f" || say "!! could not remove $f"; }
    done
    if [ -d "$SHADER_DIR" ]; then
        rm -f "$SHADER_DIR"/*.bin 2>/dev/null
        rm -r "$SHADER_DIR" 2>/dev/null
        say "removed: $SHADER_DIR"
    fi
fi

# Whether route guidance is installed or left out: the frames are nobody's.
# Upgrade from a release that drew maneuvers from pre-drawn pictures: about
# 90 MB of PNGs in three sets, which nothing reads any more. Explicit paths
# and explicit file names, never "rm -rf $VAR" - one empty variable there
# would take the whole lib directory with it.
if [ -d "$FRAMES_DIR" ]; then
    say "removing the old maneuver frames (~90 MB, no longer used)..."
    for stage in small large large_sport; do
        [ -d "$FRAMES_DIR/$stage" ] || continue
        rm -f "$FRAMES_DIR/$stage"/*.png "$FRAMES_DIR/$stage"/frames.idx 2>/dev/null
        # The unit has no rmdir, and its rm needs -r for a directory.
        rm -r "$FRAMES_DIR/$stage" 2>/dev/null
    done
    rm -r "$FRAMES_DIR" 2>/dev/null
    if [ -d "$FRAMES_DIR" ]; then
        say "note: $FRAMES_DIR is still there - its files are gone, the empty directory is harmless"
    else
        say "ok: removed $FRAMES_DIR"
    fi
fi

# Files earlier releases read or wrote and this one does not.
rm -f /mnt/app/carplay_verbose /mnt/app/carplay_log_persist \
      /mnt/app/rgd_hook.log /mnt/app/rgd_hook.log.prev /mnt/app/rgd_render.log 2>/dev/null

# ---------------------------------------------------------------- done
say ""
say "--- installed files ---"
ls -l "$SO_DEST" 2>&1 | while IFS= read -r l; do say "$l"; done
[ "$HOOKS" = "0" ] || ls -l "$JARS_DIR/carplay_hooks.jar" 2>&1 | while IFS= read -r l; do say "$l"; done
[ "$DPAD" = "0" ] || ls -l "$TOUCH_JAR" "$CURSOR_BIN" "$CURSOR_SUP" "$PINCH_SO" 2>&1 | while IFS= read -r l; do say "$l"; done
[ "$KEYS" = "0" ] || ls -l "$JARS_DIR/console_keys.jar" "$MEDIA_SO" 2>&1 | while IFS= read -r l; do say "$l"; done
[ "$COVERART" = "0" ] || ls -l "$JARS_DIR/coverart_hook.jar" 2>&1 | while IFS= read -r l; do say "$l"; done
[ "$PDC" = "1" ] && ls -l "$JARS_DIR/pdc_hook.jar" 2>&1 | while IFS= read -r l; do say "$l"; done
if [ "$RGI" != "0" ]; then
    ls -l "$RGD_JAR" "$RGD_SO" "$TEL_SO" "$RENDER" "$KDK_SO" "$ATLAS" "$BLANK" "$SUPERVISOR" "$SBIN/mm-ipod" 2>&1 \
        | while IFS= read -r l; do say "$l"; done
fi
if [ "$ALTSCREEN" != "0" ]; then
    ls -l "$ALT_RENDER" "$ALT_SUP" 2>&1 | while IFS= read -r l; do say "$l"; done
fi

say ""
say "--- flushing writes ---"
sync
sleep 2
sync

say ""
say "=== DONE ==="
say "REBOOT the unit for the patches to load."
say "Wait a few seconds first - the writes above must reach flash."
say ""
say "After the reboot, plug in an iPhone by cable."
if [ "$RGI" != "0" ]; then
    say ""
    say "Route guidance is installed and on.  Start a route in Apple Maps or"
    say "Google Maps on the phone and the maneuver appears in the cluster."
    say "Its settings are in MENU > Audi smartphone interface > Switch to CarPlay"
    say "settings (with no phone connected); untick 'CarPlay in virtual cockpit'"
    say "there to switch it off."
fi
if [ "$DPAD" != "0" ]; then
    say ""
    say "The touchpad moves a cursor ring over CarPlay; press the knob to click."
    say "Touchpad Mode (Cursor or D-pad) and Cursor Speed are in CarPlay settings"
    say "> Controls."
fi
if [ "$KEYS" != "0" ]; then
    say ""
    say "During CarPlay, NAV/MAP, MEDIA and TEL open CarPlay's map, the playing app"
    say "and the phone; each can stay stock in CarPlay settings > Controls > Console keys."
fi
if [ "$ALTSCREEN" != "0" ]; then
    say ""
    say "The CarPlay map is in the cluster in place of the stock one.  A long"
    say "press of the left steering-wheel roller swaps it for the stock map and"
    say "back; the choice is kept."
fi
say ""
say "This log: $LOG"
