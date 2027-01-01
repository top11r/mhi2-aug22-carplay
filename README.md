# CarPlay in the Audi Virtual Cockpit: MHI2 AUG22 (K3346)

**The CarPlay map, turn-by-turn directions, album art and your CarPlay calls in the
Virtual Cockpit**, for Audi MHI2 head units on **`MHI2_ER_AUG22_K3346`** (MU1438), and
on K3344, K3345 and K3347 (see [Compatibility](#compatibility)).

A port of **[chefranov's CarPlay patches](https://github.com/chefranov/mhi2-au37x-carplay)**
(v1.1.13) to the AUG22 K3346 firmware, made **with chefranov's permission**. His
installer, jars and native parts do the heavy lifting; this build adapts them to K3346,
adds the cockpit phone tab and the parking-sensor popup beside CarPlay, and keeps only
what was tested on that firmware.

**[⬇ Download the latest release](https://github.com/top11r/mhi2-aug22-carplay/releases/latest)**
· [Changelog](CHANGELOG.md)

> **Private build.** Use at your own risk; everything is reversible with the uninstaller.

![The CarPlay map and route guidance in the Virtual Cockpit of an Audi S4](docs/s4.jpg)

## Features

| | |
|---|---|
| ![Route guidance in the maneuver tile](docs/rgi.jpg) | **Route guidance**: CarPlay turn-by-turn maneuvers in the cockpit's maneuver tile: the arrow, the distance, the street and lane guidance, drawn live. The arrow fills blue as the turn gets closer. Cars with a head-up display show the maneuver arrow there too. Works with Apple Maps and Google Maps. |
| ![Infotainment view: turn card on top, arrival time, compass and speed limit sign](docs/cockpit-infotainment.jpg) | **Each view its own map**: the Infotainment view and the Sport and Classic views are set up separately in the car's menu: map with turn card or map only, the turn card on top, left, right or placed by the phone, and the arrival time, compass and speed limit sign switched on per view. Here: the Infotainment view with the card on top, the arrival time, the compass ("E") and the speed limit sign. |
| ![Sport view: compact map with the turn card, compass and speed limit sign beside the rev counter](docs/cockpit-sport.jpg) | **Sport and Classic**: the same choices for the smaller map, which keeps its card on top and moves up a little when it shows the arrival time, clear of the cockpit's street name. Changes show at the next view change, no replug. |
| ![Album art on the now-playing widget](docs/coverart.jpg) | **Album art**: CarPlay artwork on the cockpit's now-playing widget. |

- **CarPlay map in the Virtual Cockpit** (above): the phone's navigation map (Apple
  Maps, Google Maps, Waze) in place of the stock one, about 30 fps, decoded by the head
  unit's video hardware. Zoom with the left steering-wheel roller; a long press swaps
  back to the stock map. With Apple Maps, one screen can show the route in detail and the
  other the overview, or both the same view.
- **Phone tab in the Virtual Cockpit**: CarPlay calls on the cockpit's phone tab.
  Answer, decline, hang up, hold and resume, and mute from the cockpit, or answer and
  hang up with the steering-wheel **Tel** key. Missed calls, signal, and the iPhone's
  recents and favourites to call from.
- **Touchpad cursor**: a finger on the MMI touchpad moves a ring over CarPlay; press the
  knob to click, slide two fingers to drag (pan a map, scroll a list), pinch to zoom.
  Turning the knob hides it. *CarPlay settings › Controls* switches the touchpad to D-pad
  (swipes move between items) and sets the cursor speed. Ported from
  [luka-dev](https://github.com/luka-dev/mib2q-carplay-rgi); the ring needs route guidance.
- **Console keys open CarPlay**: while CarPlay is connected, NAV/MAP opens the CarPlay
  map, TEL the phone and MEDIA the app that is playing (Now Playing for Spotify, an app
  not in luka-dev's list, or nothing played yet), also from an Audi screen. Each key can
  stay stock in *CarPlay settings › Controls › Console keys*; RADIO stays the radio
  unless ticked there, then it opens Now Playing. Ported from
  [luka-dev](https://github.com/luka-dev/mib2q-carplay-rgi) (by hxsseeb).
- **Parking sensors beside CarPlay**: the side sensor popup opens next
  to CarPlay instead of replacing it. Reverse gear and the camera are unchanged.
- **CarPlay settings in the car**: the cockpit features can be switched in the MMI's own
  menu, no reinstall needed.

<sub>Album art photo: chefranov's project.</sub>

## Quick start

1. Download `mhi2-aug22-carplay-<version>-sd.zip` from the
   [latest release](https://github.com/top11r/mhi2-aug22-carplay/releases/latest) and
   unpack its `mod` folder to the root of a FAT32 SD card.
2. In M.I.B.: **Advanced Settings → Run Custom Script** (**Run individual script** on
   M.I.B. V3.6 and later).
3. **Restart the MMI** and plug in the iPhone by cable.

Details, a network-cable install and options are under [Install](#install).

## Compatibility

Tested on `MHI2_ER_AUG22_K3346`, MU1438, with the Virtual Cockpit and the HARMAN iAP2
stack. **No coding or adaptations** are needed on the unit. Remove any other CarPlay or
HMI mod first; the installer stops if it finds one.

| | |
|---|---|
| **`MHI2_US_AUG22_K3347`** (NAR) | Same HMI release, byte-identical CarPlay natives (only 12 unrelated HMI classes differ). Confirmed on a car: album art, route guidance, the CarPlay map. |
| **`MHI2_*_AUG22_K3344`** (ER, MU1438) | Every main-unit and RCC image in the K3344 package has the same checksums as K3346; only the spare-part number list differs. Confirmed on a car. |
| **`MHI2_US_AUG22_K3345`** (NAR, MU1439) | The main-unit software is the build a K3347 unit runs; the US package sold as "K3347" is this K3345 package. Confirmed on a car ([#14](https://github.com/top11r/mhi2-aug22-carplay/issues/14)), also with a wireless adapter. |
| **Wireless adapters** | The CarPlay map works through an adapter that passes the cluster stream. **Ottocast Mini Cube 3**: confirmed, roller zoom included, with [zakklmv's adapter firmware](https://github.com/zakklmv/wireless-carplay-altscreen-dongles) for the [Ottocast CA530 (ly5140)](https://github.com/zakklmv/wireless-carplay-altscreen-dongles/tree/main/firmware/liaoyuan/ly5140-ottocast-ca530), built for its stock firmware `26101218.5140.2` only (modified firmware, flashing is at your own risk; read its warnings first). **Carlinkit Mini Ultra 3**: CarPlay runs but the cluster stream was not opened on stock firmware; zakklmv's firmware lists it as supported. Without a modified adapter firmware, roller zoom works by cable only. |
| **Navigation apps** | Route guidance: Apple Maps and Google Maps. Waze sends no turn-by-turn data over CarPlay; its map still shows in the cockpit, and its arrival time can be shown in the map (see [Settings](#settings)). |
| **Other firmware** | The installer accepts `MHI2_*_AUG22_K3344` to `MHI2_*_AUG22_K3347` only and stops, changing nothing, on anything else. |

## Install

The card has a single folder, `mod`: `mod/custom.sh`, `mod/command.sh`,
`mod/carplay/install.sh`, `mod/carplay/uninstall.sh`, `mod/carplay/bin/` and
`mod/carplay/VERSION`.

**From an SD card (M.I.B.):**

1. Copy the `mod` folder to the root of a FAT32 card. Don't drag it over an existing
   `mod` folder on a Mac: Finder replaces the folder, it doesn't merge them.
2. Insert the card, then in M.I.B. run `Advanced Settings → Run Custom Script`
   (`Advanced Settings → Run individual script` on M.I.B. V3.6 and later).
3. Read the log on screen (it is also in `/tmp/carplay_install.log`), then **restart
   the MMI**. If the installer stopped, the unit is unchanged; the log says why and a
   copy is on the card as `mod/carplay/last_run.log`.

**Over a network cable:** from the folder that contains `mod`:

```sh
ssh root@172.16.250.248 'mount -uw /mnt/app; mkdir -p /mnt/app/root/carplay'
scp -O -r mod/carplay/* root@172.16.250.248:/mnt/app/root/carplay/
ssh root@172.16.250.248 'sh /mnt/app/root/carplay/install.sh'
```

Running the installer again upgrades in place and keeps the settings chosen in the car.
**Updating from k3346-v1.6.0 or older:** if address 5F holds fault 01556 / B200087
"software incompatible", clear it once after the update; it no longer comes back.

| Option | Cable | SD card (empty file in `mod/carplay/`) |
|---|---|---|
| leave out route guidance and the cluster map | `RGI=0 sh install.sh` | `NO_RGI` |
| leave out only the cluster map | `ALTSCREEN=0 sh install.sh` | `NO_ALTSCREEN` |
| leave out the touchpad cursor (stock touchpad) | `TOUCHPAD=0 sh install.sh` | `NO_TOUCHPAD` |
| leave out the console keys opening CarPlay | `CONSOLE_KEYS=0 sh install.sh` | `NO_CONSOLE_KEYS` |
| leave out the album art in the virtual cockpit | `COVERART=0 sh install.sh` | `NO_COVERART` |
| leave out the parking-sensor popup beside CarPlay | `PDC=0 sh install.sh` | `NO_PDC` |
| let unknown jars through | `IGNORE_CONFLICTS=1 sh install.sh` | `IGNORE_CONFLICTS` |

## Settings

Two ways in, to the same menu:

- **MENU → Settings → Connection manager**, right control button (options) → **CarPlay
  settings**: at any time, also while CarPlay is running.
- **MENU → Audi smartphone interface → Switch to CarPlay settings**, with no phone
  connected.

Settings are changed in the car, not by the installer. The menu replaces the stock
`Activator` classes of the Audi smartphone interface and of Connection manager, so it
does not work together with another mod that replaces them; `install.sh` stops on
unknown jars.

| Row | Default | Takes effect |
|---|---|---|
| CarPlay in virtual cockpit (off: no maneuvers and no CarPlay map in the cockpit) | on | after an MMI restart |
| Route guidance › Directions in virtual cockpit (off: the CarPlay map without maneuvers) | on | next phone plug |
| Route guidance › Force sport view layout (only if the map ignores the sport view) | off (follow the cluster) | within 5 s |
| Route guidance › Show arrival time first | off | within 5 s |
| Route guidance › Fill arrow as the turn gets closer | on | after an MMI restart |
| Route guidance › End MMI route when CarPlay navigates | on | next phone plug |
| Virtual cockpit map › CarPlay map in virtual cockpit | on | within 1 s (also the roller long press) |
| Virtual cockpit map › Offer map to wireless adapters | off | next phone plug |
| Virtual cockpit map › Apple Maps view (see below) | Extend | next phone plug |
| Virtual cockpit map › Infotainment view › Display, Turn card position, Arrival time, Compass, Speed limit sign (see below) | map and turn card, automatic, off | next view change or phone plug |
| Virtual cockpit map › Sport and Classic views › Display, Arrival time, Compass, Speed limit sign (see below) | map and turn card, off | next view change or phone plug |
| Virtual cockpit map › Map scale (see below) | Compact | next phone plug |
| Phone tab in virtual cockpit (off: the stock phone tab during CarPlay) | on | next phone plug |
| Restart CarPlay | – | restarts the CarPlay services; plug the iPhone in again |

The first install sets these defaults; later installs keep what was chosen in the car.
The first update to a version with *Map scale* also sets it to *Compact*, once.

**Map scale** sets how much map the iPhone draws into the cockpit: *Standard*, *Medium*
or *Compact* (the default). With the smaller scales more map fits, and roads, texts and cards get
smaller (80 % and 75 %). It applies when the iPhone connects again.

**Apple Maps view**: with *Extend* (the default) one screen shows the detailed view and the other
the route overview; change the view on the main screen and the two swap. With *Mirror* the
cockpit follows the view chosen on the main screen, still with its own map and layout. It
applies when the iPhone connects again. If an iPhone does not connect with *Extend*, unplug it
and choose *Mirror* in MENU → Audi smartphone interface. Not tried with wireless adapters.

**Infotainment view** and **Sport and Classic views** set what the iPhone draws in the
cockpit map, each view on its own, so the big map and the small one can look completely
different (for example: big map without a card but with the arrival time, small map with
the card on top):

- **Display**: *Map and turn card*, or *Map only* (no turn card; the arrival time, if
  ticked, moves to the centre). Works with Apple Maps and Waze.
- **Turn card position** (Infotainment view only): *Automatic*, *Top*, *Left* or *Right*.
  In Sport and Classic the card is always on top.
- **Arrival time**, **Compass**, **Speed limit sign**: the phone draws them into the map.
  Arrival time is mostly for Waze, which sends no route guidance of its own. *Compass* and
  *Speed limit sign* work only with Apple Maps for now, and only when they are switched on
  both here and in the iPhone's Apple Maps settings.
- **Arrival time in Sport and Classic** also moves those views' map area up a little, so
  the arrival time clears the cockpit's street name. Unlike the other options, this move
  applies at the next phone plug only. Known issue: with Google Maps, long street names
  don't fit in the small map when this (the phone's) arrival time is ticked there.

The views write `/mnt/app/altscreen_url` (Infotainment) and `/mnt/app/altscreen_url_small`
(Sport and Classic). The map scale writes `/mnt/app/altscreen_size`; it and the Sport and
Classic arrival time both write `/mnt/app/altscreen_areas`. Options a file already holds by
hand are shown and kept; an areas file written by hand is left alone, and then only the
*Standard* scale can be chosen. **If a change doesn't show** while a route runs, restart the
route in the navigation app: the app keeps the cockpit layout of a running route, also
across a replug.

The menu follows the MMI's language: English, and Ukrainian when the
[Ukrainian localization package](https://github.com/yety-ua/mhi2-ukrainian-localization)
is installed (the stock K3346 MMI has no Ukrainian, so without it the menu stays in
English).

## Using it

- **Cluster map**: comes up with the phone, after a short "CarPlay Navigation" intro. A
  **long press of the left steering-wheel roller** swaps between the CarPlay map and the
  stock one; the choice is kept.
- **Route guidance**: start a route on the phone. While the car is off the road network
  (parked, before joining the route) the maneuver tile stays closed; it opens with the
  first turn. A **short press of the left roller** swaps the line under the maneuver
  between the next street and the arrival time. A route the car's own navigation holds
  is ended when CarPlay navigates, so it doesn't take the cockpit back.
- **Phone tab**: an incoming CarPlay call pops up in the cockpit; answer or decline
  there or with the steering-wheel **Tel** key (pressed again, it hangs up). During a
  call the tab offers hold, mute and end call. The call lists show the iPhone's
  recents and favourites; select one to call it. The Tel key also clears the
  missed-call icon.
- **Parking sensors** (left out with `NO_PDC`): when the sensors wake up with CarPlay on
  screen, their popup opens on the right and CarPlay stays beside it; the knob goes to
  the popup until it closes. Reverse gear and the camera views still take the whole
  screen and return to CarPlay. The speaker button on the popup mutes the beeps as
  usual.
- **Sport layout** is detected by itself; **Force sport view layout** forces it if that
  ever fails.
- **CarPlay doesn't come back after a reconnect**: **Restart CarPlay** in the settings,
  then plug the iPhone in again. If it still doesn't start, restart the MMI.

Known behaviour of the stock USB stack: after unplugging, the head unit sometimes misses
the removal, and CarPlay stays on screen until its 30-second watchdog ends the session;
plugging in again only works once the old USB session is gone.

## Uninstall

```sh
ssh root@172.16.250.248 'sh /mnt/app/root/carplay/uninstall.sh'
```

or from the card: an empty `UNINSTALL` file in `mod/carplay/`, the same M.I.B. menu item,
then restart the MMI.

## Under the hood: what differs from chefranov's release

- **`librgd_hook.so`**: chefranov's, with his fix for the `mm-ipod` lockup after
  reconnects ([#79](https://github.com/chefranov/mhi2-au37x-carplay/issues/79)): the
  hook sends from a thread of its own, which also keeps the cockpit's call actions
  instant.
- **HMI jars** (`coverart_hook.jar`, `rgd_hook.jar`): rebuilt against the
  K3346 HMI. `rgd_hook.jar` also fixes the update of the cockpit's own maneuver tile,
  which failed in every K3346 build.
- **Phone tab**: rebuilt for this HMI. Call state comes from the head unit's own
  CarPlay service; call actions, recents, favourites and dialing go to the iPhone
  through `libcarplay_tel.so` (ours, [`src/carplay_tel`](src/carplay_tel)), preloaded
  into `mm-ipod` next to `librgd_hook.so`. chefranov's native telephony module stays
  off (`rgd_no_tel` is set): its list traffic stalled the iPhone link on K3346.
- **`libcarplay_hook.so`**: patched for the K3346 CarPlay library: the cluster stream's
  socket family, the session key's offset, `TCP_NODELAY` on the link to the cluster-map
  renderer (smooth zoom), and roller zoom steps 262 ms apart (no skipped steps).
- **`/mnt/app` stays read-only**: nothing opens it for writing when CarPlay starts
  (chefranov's v1.1.14 fix: at power-on that stored fault 01556 in 5F). The roller's
  map switch and the settings menu open it only for their own write and close it again.
- **`altscreen_render`** (the cluster-map renderer): decodes a frame as soon as one is
  waiting instead of only when five are buffered (it can catch up after bursts), and
  passes the hardware decoder timestamp 0, so it no longer drops frames it considers late.
- **Apple Maps view** ([`src/map_view`](src/map_view)): luka-dev's Complementary / Synchronized
  setting, here *Extend* / *Mirror*. `libmap_view.so`, preloaded into dio_manager, describes
  the cockpit to the iPhone as an instrument cluster, and changes nothing when *Mirror* is
  chosen.
- **No compiled shaders**: the K3346 GPU driver (17.37) compiles the renderers' built-in
  GLSL with its own run-time compiler, so no shader files are shipped or installed, and
  ones an earlier install left are removed.
- **The car's own route is cancelled** when CarPlay route guidance starts
  (`rgd_cancel_native`, the *End MMI route when CarPlay navigates* setting).
- **CarPlay settings menu** ([`src/mmi_settings`](src/mmi_settings)): ours.
- **No stray straight arrow in the Sport layout** ([`src/kdk_strip`](src/kdk_strip)):
  `libkdk_strip.so`, preloaded into `maneuver_render`, and one line in
  `displaymanager.json` switch off the arrow the car's own navigation can leave on.
- **Parking sensors beside CarPlay** ([`src/pdc_hook`](src/pdc_hook)): luka-dev's guard
  for MHI2Q, ported to the K3346 HMI; replaces seven stock HMI classes, checked on K3346
  and K3347.
- **Touchpad cursor** ([`src/touch_cursor`](src/touch_cursor)): luka-dev's MMI touch
  cursor in place of chefranov's `dpad_hook.jar`. The ring is a process of its own
  (`cursor_render`, under `cursor_render_sup.sh`) instead of drawing inside dio_manager,
  pinch is `libtouch_pinch.so` preloaded after `libcarplay_hook.so`, and the jar hooks the
  stock classes at build time. `rgd_hook.jar` gives the ring its display layer (99).
- **Console keys** ([`src/console_keys`](src/console_keys), [`src/media_nav`](src/media_nav)):
  luka-dev's console keys and media-app links, ported to the K3346 HMI, whose CarPlay
  library takes only four fixed screens: `console_keys.jar` asks for one of them, and
  `libmedia_nav.so`, preloaded into dio_manager, turns MEDIA's request into the playing
  app's link. The touchpad cursor and the console keys share `carplay_hooks.jar`, the one
  patched copy of the stock CarPlay controller.

## Credits

- **[chefranov](https://github.com/chefranov)**: the project this build is based on, its
  installer, hooks, jars, renderers and route guidance. Support his work:
  [Ko-fi](https://ko-fi.com/chefranov) or [monobank](https://send.monobank.ua/jar/HdecLxjBN).
- His credits: [luka-dev/mib2q-carplay-rgi](https://github.com/luka-dev/mib2q-carplay-rgi)
  (the HMI patch pattern, cover art, route-guidance BAP work, the maneuver renderer and
  lane guidance), [Mich795](https://github.com/Mich795) (cover-art fixes) and
  [aberbic](https://github.com/aberbic/Audi-MHI2-Virtual-Cockpit-Altscreen-CarPlay-AndroidAuto)
  (the hardware-decoder layer setup for the cluster map).
- **[luka-dev/mib2q-carplay-rgi](https://github.com/luka-dev/mib2q-carplay-rgi)**: the
  iAP2 telephony message layouts and captured frames behind `libcarplay_tel.so`
  (`IAP2_COMMUNICATIONS.md`, `tel_hook.c`) and the cockpit phone-tab notes, and the
  parking-sensor guard behind `pdc_hook.jar` (`PDC_SMALL_STAGE.md`), and the MMI touch
  cursor behind `touch_cursor.jar`, `cursor_render` and `libtouch_pinch.so` (gestures,
  ring renderer, two-contact pinch), GPL-3.0-or-later.

## Licence

Everything in this repository is under chefranov's [LICENSE](LICENSE), except the code
below, which is under GPL-3.0-or-later:

- [`src/mmi_settings`](src/mmi_settings) (the CarPlay settings menu,
  `bin/mmi_settings.jar`), with an additional permission to combine it with the head
  unit's own HMI classes (see [`src/mmi_settings/LICENSE`](src/mmi_settings/LICENSE)).
  It is built with `src/mmi_settings/build.sh` and a stock `lsd.jar` converted from your
  own unit.
- [`src/carplay_tel`](src/carplay_tel) (`bin/libcarplay_tel.so`, the phone tab's call
  actions and lists; see [`src/carplay_tel/LICENSE`](src/carplay_tel/LICENSE)). It is
  built with `src/carplay_tel/build.sh` in a QNX 6.5 toolchain container.
- [`src/touch_cursor`](src/touch_cursor) (`bin/touch_cursor.jar`, `bin/cursor_render`,
  `bin/libtouch_pinch.so`, the touchpad cursor), luka-dev's GPL-3.0-or-later code ported
  by top11r (see [`src/touch_cursor/LICENSE`](src/touch_cursor/LICENSE)). It is built
  with `src/touch_cursor/build.sh` (ASM, a QNX 6.5 toolchain container and a stock
  `lsd.jar` converted from your own unit).
- [`src/carplay_hooks`](src/carplay_hooks) (`bin/carplay_hooks.jar`, the one patched copy of
  the stock CarPlay controller, which calls the touchpad cursor and the console keys) and
  [`src/console_keys`](src/console_keys) (`bin/console_keys.jar`, NAV/MAP, MEDIA and TEL open
  CarPlay, after luka-dev's console keys by hxsseeb), GPL-3.0-or-later, top11r. Built with
  each folder's `build.sh` and a stock `lsd.jar` (carplay_hooks also needs ASM).
- [`src/media_nav`](src/media_nav) (`bin/libmedia_nav.so`, MEDIA opens the playing app),
  luka-dev's GPL-3.0-or-later app table ported by top11r (see
  [`src/media_nav/LICENSE`](src/media_nav/LICENSE)). Built with `src/media_nav/build.sh` in a
  QNX 6.5 toolchain container.
- [`src/kdk_strip`](src/kdk_strip) (`bin/libkdk_strip.so`, no stray straight arrow in the
  Sport layout), luka-dev's GPL-3.0-or-later fix ported by top11r (see
  [`src/kdk_strip/LICENSE`](src/kdk_strip/LICENSE)). Built with `src/kdk_strip/build.sh` in a
  QNX 6.5 toolchain container.
- [`src/map_view`](src/map_view) (`bin/libmap_view.so`, the Apple Maps view setting), after
  luka-dev's GPL-3.0-or-later code, by top11r (see
  [`src/map_view/LICENSE`](src/map_view/LICENSE)). Built with `src/map_view/build.sh` on a
  Mac, in a QNX 6.5 toolchain container.
- [`src/pdc_hook`](src/pdc_hook) (`bin/pdc_hook.jar`, the parking-sensor popup beside
  CarPlay), luka-dev's GPL-3.0-or-later code ported by top11r (see
  [`src/pdc_hook/LICENSE`](src/pdc_hook/LICENSE)); its replacements of stock HMI
  classes cover only the changes. It is built with `src/pdc_hook/build.sh` and a stock
  `lsd.jar` converted from your own unit.
