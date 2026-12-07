# touch_cursor

The MMI touchpad drives a ring cursor over CarPlay on the K3346 HMI (MU1438): one
finger moves the ring, the knob press clicks under it, two fingers drag or pinch
from it, and a knob turn or hard key hands back to CarPlay focus. Touchpad Mode
**D-pad** (CarPlay settings → Controls) turns the pad into focus steps instead.
Touchscreen cars, the G24 cluster and other touchpad sizes stay stock.

Ported from [luka-dev/mib2q-carplay-rgi](https://github.com/luka-dev/mib2q-carplay-rgi)
at tag `MHI2Q-2026-12-06`, where it was built for MHI2Q (MU1316). GPL-3.0-or-later,
see [LICENSE](LICENSE). It replaces chefranov's `dpad_hook.jar`.

## Build

```sh
ASM_CP=asm-9.7.jar:asm-tree-9.7.jar:asm-analysis-9.7.jar src/touch_cursor/build.sh <stock lsd.jar>
```

Two inputs come from your machine, neither of them in this repository: your unit's
`lsd.jxe` converted to a jar, and ASM 9.7 (core, tree, analysis).
Needs a Java 8 JDK (`JAVAC`, `JAR`, `JAVA` override the Zulu 8 default), a host C
compiler, and Docker with luka-dev's `qnx65-armv7-toolchain:8.5` image (`QNX_IMAGE`),
as for `src/carplay_tel`.

The build compiles the jar for the head unit's J9 (Java 1.4 class files) and fails on
any regex API (J9 Foundation has none), patches the stock `VirtualButton` with
`../carplay_hooks/tools/HookPatch.java` (each hook must match exactly one site, and each
patched method must pass ASM's verifier; the CarPlay controller hooks are in
`carplay_hooks.jar`, which calls `TouchHook`, and must be installed with this jar), runs the Java host tests in `test/` and the C host tests in
`test/native/` (ASan/UBSan), cross-builds `cursor_render` and `libtouch_pinch.so`, and
checks that the library exports only its four seams. It then writes
`bin/touch_cursor.jar`, `bin/cursor_render` and `bin/libtouch_pinch.so`. A failure
leaves `bin/` alone.

`test/firmware_hid_check.py <libairplay.so>` (pyelftools, unicorn) runs the K3346
firmware's own single-touch HID builders on emulated ARM and checks the 5-byte report
that `pinch.c` promotes to two contacts.

Check the jar against the stock HMI before it goes on a unit: `LinkAudit` and
`LoadVerify` from the K3346 source tree must report 0 unresolved, 0 broken stock
references, 0 failed.

## How it hooks in

| Stock class | Hook | Goes to |
|---|---|---|
| `VirtualButton` (touchpad widget) | the three pad model calls (luka-dev's `TouchpadWidgetPatch`) | `CursorPad`, which keeps the finger count and separation the model drops |
| `CarplayDSIController.startService` | the `inputFeatures` value | `TouchHooks.inputFeatures`: starts the cursor session and adds high-fidelity touch (4) only when it starts |
| `CarplayDSIController.stopService`, `removeDSIService` | entry | `TouchHooks.stop` |
| `TerminalModeDSIKeyEventsController.updateKey` | entry, may consume | knob press/release clicks under a shown ring; other keys hide it |
| `…updateRotary` | entry | a knob turn hides the ring |
| `…updateTouchEvents` | entry, may consume | touchpad-only batches become D-pad steps (stock sent them to the phone as trackpad input); touchscreen batches stay stock |

The ring is drawn by `cursor_render` (native, displayable 99 in CarPlay context 78,
which `rgd_hook.jar`'s display table declares); two fingers zoom through
`libtouch_pinch.so` in `dio_manager`. The jar talks to both over luka-dev's
`CarplayBus` protocol on `127.0.0.1:19812` (ring) and `:19813` (pinch). Without the
renderer the pad does nothing in Cursor mode (it does not fall back to D-pad); a
car without the display entry gets D-pad.

Settings are read from `/mnt/app/touchpad_dpad` (present = D-pad) and
`/mnt/app/touchpad_cursor_speed` (`very_slow`, `slow`, `fast`; otherwise Normal),
at most every 250 ms. Log: `/tmp/touch_cursor.log`.

## What changed against luka-dev's version

| File | Base | Change for MU1438 |
|---|---|---|
| `PadGestures`, `TouchpadController`, `NativeCursorTransport` | luka-dev's | package |
| `CarplayBus` | luka-dev's | two instances on ports of their own instead of the singleton on 19810 (chefranov's bus) |
| `PinchTransport` | luka-dev's | package; the pinch bus instance |
| `CursorPad` | luka-dev's | session keyed on the stock controller; settings from `TouchSettings`; gate on the `rgd_hook` display entry; no `PadTrace`; no ring growth while driving (no vehicle speed yet) |
| `TouchHooks`, `TouchHook`, `TouchSettings`, `Log` | new | the stock-controller entry points in place of his patched `CarplayDSILifecycleController`, called through `carplay_hooks.jar` |
| `../carplay_hooks/tools/HookPatch.java` | luka-dev's `TouchpadWidgetPatch` | plus the controller hooks (for `carplay_hooks.jar`) |
| `test/PadGesturesTest`, `TouchpadControllerTest`, `CursorClickTest` | luka-dev's | package; the K3346 session and settings |
| `native/cursor_overlay.c/.h`, `pinch.c/.h`, `test/native/cursor_*_test.c` | luka-dev's | include paths; one log line; displayable 99 instead of 97 (97 is chefranov's cockpit render window on K3346) |
| `native/framework/*` | new | luka-dev's `bus_*`/`LOG_*` names over a small client of the jar's channels |
| `native/cursor_render.c`, `pinch_preload.c` | new | the ring as a process of its own; the pinch module behind three AirPlay seams in `dio_manager` |
