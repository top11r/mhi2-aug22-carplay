#!/bin/sh
# Keeps one cursor_render (the touchpad cursor ring, add-touch-cursor) alive
# while touch_cursor.jar is installed. Started in the background by the
# mm-ipod shim, i.e. with the CarPlay session; it outlives the session, and
# the next one finds it running.
BIN=/mnt/app/eso/hmi/lib/cursor_render
JAR=/mnt/app/eso/hmi/lsd/jars/touch_cursor.jar
LOG=/dev/null
# In RAM: a reboot clears it, a hard power-off cannot leave it stale.
LOCK=/dev/shmem/cursor_render_sup.pid
# The renderer dlopens libdisplayinit.so (/eso/lib), EGL and GLES; its shaders compile with
# the stock libcgdrv.so in /mnt/app/root/lib-target, the path altscreen_sup.sh uses.
LD_LIBRARY_PATH=/eso/lib:/mnt/app/eso/hmi/lib:/lib:/usr/lib:$LD_LIBRARY_PATH:/mnt/app/root/lib-target:/mnt/app/armle/lib:/mnt/app/armle/usr/lib
export LD_LIBRARY_PATH

[ -f "$JAR" ] || exit 0
[ -x "$BIN" ] || exit 0

if [ -f "$LOCK" ]; then
    read old < "$LOCK"
    if [ -n "$old" ] && kill -0 "$old" 2>/dev/null; then exit 0; fi
fi
echo $$ > "$LOCK"

quick=0
while [ -f "$JAR" ]; do
    "$BIN" >> "$LOG" 2>&1
    rc=$?
    # The renderer exits only on a crash, a failed start (rc 1) or a second
    # copy (rc 0). A crash waits; there is no clock here to time an exit with,
    # so every twentieth quick exit in a row waits as well, as altscreen_sup.sh.
    if [ "$rc" -eq 0 ]; then
        quick=$((quick + 1))
        [ "$quick" -lt 20 ] || { quick=0; sleep 2; }
    else
        quick=0
        sleep 2
    fi
done
rm -f "$LOCK"
