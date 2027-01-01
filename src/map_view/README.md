# map_view

`libmap_view.so`: the *Apple Maps view* setting (CarPlay settings › Virtual cockpit map), after
luka-dev's setting of the same name (mib2q-carplay-rgi
[#78](https://github.com/luka-dev/mib2q-carplay-rgi/issues/78),
[#148](https://github.com/luka-dev/mib2q-carplay-rgi/issues/148), where
*Extend* is called *Complementary* and *Mirror* *Synchronized*).

| Choice | `/mnt/app/altscreen_maps_view` | Apple Maps |
|---|---|---|
| Extend (default) | absent | one screen detailed, the other the route overview |
| Mirror | present | the cockpit follows the main screen's view |

*Mirror* does not copy the picture: the cockpit draws its own map with its own layout, and only
follows the view (detail or overview) chosen on the main screen.

How it works:
- iOS splits the views when it takes the cockpit for an instrument cluster (`showsInstruments`).
- `libcarplay_hook.so` lists the cockpit only in `/info`'s `displays`. iOS then does not, and both
  screens show the same view (seen on a K3346 car, 2026-12-31).
- For *Extend*, the library wraps `AirPlayCopyServerInfo` in `dio_manager` and adds
  `displayPanels`: the same displays with the keys CarKit requires, the cockpit's `properties`
  with `showsInstruments`.
- *Mirror*, no cockpit display, or any failure: `/info` goes out unchanged.

Read at every connect. Log: `/tmp/map_view.log` (one line, the last connect with *Extend*).
Installed and removed with the cockpit map (`ALTSCREEN=0` / `NO_ALTSCREEN` leaves both out).

*Extend* works on a K3346 A4 with an iPhone on a cable (2027-01-01); wireless adapters are not
tried. If an iPhone does not connect with it, choose *Mirror*: MENU → Audi smartphone interface works without a phone.

## Build

```sh
src/map_view/build.sh
```

Runs `test/map_view_test.c` under ASan/UBSan on macOS's CoreFoundation, builds in luka-dev's
`qnx65-armv7-toolchain:8.5` image (`QNX_IMAGE`), checks that only `AirPlayCopyServerInfo` is
exported, and writes `bin/libmap_view.so`.
