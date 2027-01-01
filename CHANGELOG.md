# Changelog

Each release is on the [Releases](https://github.com/top11r/mhi2-aug22-carplay/releases)
page, with a ready-made SD card archive. The history of the project this build is based
on is in [chefranov's changelog](https://github.com/chefranov/mhi2-au37x-carplay/blob/main/CHANGELOG.md).

## k3346-v1.9.2 — 2027-01-01

**Apple Maps view: two different maps, or the same one.** With *Extend*, the new default,
Apple Maps shows the detailed view on one screen and the route overview on the other;
change the view on the main screen and the two swap. *Mirror* is the view until now: the
cockpit map follows the main screen. Tested on a K3346 car with an iPhone on a cable, not
yet with wireless adapters.

- **The view changes with this update.** To keep the old one, choose *Mirror* in *CarPlay
  settings › Virtual cockpit map › Apple Maps view*. It applies when the iPhone connects
  again.
- **If an iPhone does not connect with *Extend***, choose *Mirror* in MENU → Audi smartphone
  interface → Switch to CarPlay settings, with the phone unplugged.
- After [luka-dev's](https://github.com/luka-dev/mib2q-carplay-rgi/issues/148) Complementary /
  Synchronized setting.

**Also new since k3346-v1.8.0**, as the versions in between were not released on their own:

- **Map scale:** more map in the cockpit, *Compact* by default (k3346-v1.9.0 below).
- **Q7, TT and R8:** no strip of map along the edges of the maneuver tile; not yet tried on
  those cars (k3346-v1.9.1 below).
- **Sport layout:** the cockpit's straight arrow no longer covers CarPlay's maneuver
  (k3346-v1.8.1 below).

## k3346-v1.9.1 — 2027-01-01, released with k3346-v1.9.2

**Q7, TT and R8: no strip of map along the edges of the maneuver tile.** The tile was
placed where an A4 has it, on every car; it now goes where Audi's own layout puts it on
this car, with CarPlay's route guidance and with Audi's navigation. Based on k3346-v1.9.0;
tested on a K3346 A4, where nothing changes; not yet tried on a Q7, TT or R8.

- No change on the A3, A4, A5, Q2 and Q5.
- Reported by Sheva095 on a Q7
  ([#39](https://github.com/top11r/mhi2-aug22-carplay/issues/39)).

## k3346-v1.9.0 — 2027-01-01, released with k3346-v1.9.2

**Map scale: more map in the cockpit.** *CarPlay settings › Virtual cockpit map › Map
scale* offers *Standard*, *Medium* and *Compact*. The iPhone draws a larger picture and the
MMI shrinks it, so more map fits, and roads, texts and cards get smaller. Based on
k3346-v1.8.1; tested on a K3346 car.

- **Compact is the default**, also after an update from an older version. *Standard* is the
  map as before; your choice is kept by later installs.
- **Applies when the iPhone connects again.**
- The idea is [luka-dev's](https://github.com/luka-dev/mib2q-carplay-rgi) Cluster Scale;
  the sizes here (1792x568 and 1920x608) fit this unit's 1440x456 map.

## k3346-v1.8.1 — 2027-01-01, released with k3346-v1.9.2

**Sport layout: the cockpit's straight arrow no longer covers CarPlay's maneuver.** After
the car's own navigation had run, the small view could show a fixed straight arrow for
the whole CarPlay route. Based on k3346-v1.8.0; tested on a K3346 car.

- Found by [luka-dev](https://github.com/luka-dev/mib2q-carplay-rgi/issues/165). On K3346
  the fix takes a small library, `libkdk_strip.so`, and one line in
  `displaymanager.json`, which uninstall takes out again. It comes with route guidance.

## k3346-v1.8.0 — 2026-12-07

**The console keys open CarPlay.** While CarPlay is connected, a tap on NAV/MAP opens the
CarPlay map, TEL the phone and MEDIA the app that is playing, instead of leaving
CarPlay, also when you press them from an Audi screen. Ported from
[luka-dev's](https://github.com/luka-dev/mib2q-carplay-rgi) feature by hxsseeb; based on
k3346-v1.7.0.

- **MEDIA opens the playing app:** Apple Music, a podcast app, about 85 apps in
  luka-dev's list. An app not in the list, or nothing played yet, gives Now Playing.
  Spotify gives Now Playing too, which shows its player: on the car, iOS ignored
  Spotify's own link after the Audi radio had paused it.
- **RADIO stays the radio** unless you tick it: then it opens Now Playing, as in
  luka-dev's default.
- **Your choice:** each key has its own row in *CarPlay settings › Controls › Console
  keys*; untick MEDIA to keep it for the SD card. Applies at once.
- **Good to know:** with the phone unplugged every key is stock. Leave it all out with
  `CONSOLE_KEYS=0` / `NO_CONSOLE_KEYS`. The console keys and the touchpad cursor now hang
  off one new jar, `carplay_hooks.jar`, installed while either is on; MEDIA's app link
  comes from a small library, `libmedia_nav.so`, installed with the console keys.

**Also fixed: cover art keeps updating after the head unit restarts its phone service.**
The cockpit's new media screen got no covers, because they kept going to the old one.
Found and fixed by emotional-lau in
[chefranov's #88](https://github.com/chefranov/mhi2-au37x-carplay/issues/88), shipped in
his v1.1.15.

## k3346-v1.7.0 — 2026-12-06

**The MMI touchpad is a cursor over CarPlay.** A finger on the touchpad moves a ring
across the CarPlay screen: point and tap, as on a touch screen, instead of stepping
through items. Ported from
[luka-dev's MMI touch cursor](https://github.com/luka-dev/mib2q-carplay-rgi/blob/main/docs/reference/MMI_TOUCH_CURSOR.md);
based on k3346-v1.6.0.

- **Point and click:** move a finger on the touchpad to move the ring; press the knob to
  tap where it is.
- **Drag and pinch:** slide two fingers to drag (pan a map, scroll a list); pinch to zoom.
- **Out of the way:** turning the knob hides the ring.
- **Your choice:** *CarPlay settings › Controls* has *Touchpad Mode* (Cursor, or D-pad,
  where swipes move between items) and *Cursor Speed* (Very Slow, Slow, Normal, Fast).
  Both apply at once.
- **Good to know:** the ring needs route guidance; without it the touchpad works as a
  D-pad. The cursor replaces the touchpad as arrow keys (`dpad_hook.jar`, removed on
  install). Leave it all out with `TOUCHPAD=0` / `NO_TOUCHPAD` (`DPAD=0` / `NO_DPAD`
  still work).

**Also fixed: fault 01556 / B200087 "software incompatible" in address 5F.** With the
cockpit map installed, the CarPlay session opened `/mnt/app` for writing as it started;
when the phone connected straight after power-on, that collided with the head unit's
software check, which then stored the fault again after every clear. Nothing opens
`/mnt/app` at start-up any more; the steering-wheel switch for the cockpit map opens it
only when pressed (chefranov's fix from v1.1.14). **After updating, clear the fault once
in address 5F.**

## k3346-v1.6.0 — 2026-12-04

The cockpit map set up for each view on its own: map with or without the turn card, where
the card sits, and the arrival time, compass and speed limit sign; based on k3346-v1.5.0.

- **The cockpit map's options for each view.** *Virtual cockpit map › Infotainment view*
  and *› Sport and Classic views* each have *Display* (map and turn card, or map only),
  *Arrival time*, *Compass* and *Speed limit sign*; the Infotainment view also has *Turn
  card position* (automatic, top, left, right). Sport and Classic keep the card on top.
  They replace *Phone's arrival time in cockpit map*: an install switches its old view
  areas and empty street box off, and the arrival time stays ticked in the Infotainment
  view. With the arrival time in Sport and Classic, those views' map sits a little higher,
  above the cockpit's street name, which now stays.
- **Changes apply at the next view change.** The cockpit map now sends each view's own
  address when the view changes, so a setting changed while CarPlay runs shows when you
  next switch the view, without a replug (the Sport and Classic move: at the next plug).
- **Good to know.** Compass and speed limit sign show with Apple Maps only, and only when
  they are switched on in the iPhone's Maps settings too. With Google Maps, long street
  names don't fit in the Sport and Classic map when the phone's *Arrival time* is ticked
  for those views. If a change doesn't show while a route runs, restart the route in the
  navigation app.

## k3346-v1.5.0 — 2026-11-30

K3344 and K3345 supported, CarPlay settings reachable while CarPlay is running, and
Waze's arrival time in the cockpit map; based on k3346-v1.4.0.

- **`MHI2_*_AUG22_K3344` and `MHI2_US_AUG22_K3345` are supported**, confirmed on cars
  (K3345 in [#14](https://github.com/top11r/mhi2-aug22-carplay/issues/14), also with a
  wireless adapter). The installer accepts them from `CachedTrain.txt` or the EEPROM, as
  the k3346-v1.4.0-beta1 test build did. K3344 has the same main-unit and RCC images as
  K3346; K3345 runs the same main-unit software as K3347.
- **CarPlay settings from Connection manager, also while CarPlay is running.** MENU →
  Settings → Connection manager, right control button (options) → *CarPlay settings*
  opens the same menu as MENU → Audi smartphone interface, which is only reachable with
  no phone connected.
- **A note when a setting applies at the next plug.** Changing such a setting (for
  example *Offer map to wireless adapters*) now says "Takes effect when the iPhone
  connects again.", as settings that need an MMI restart already did.
- **Waze's arrival time in the cockpit map.** New row *Virtual cockpit map › Phone's
  arrival time in cockpit map* (off by default): the iPhone draws its arrival time into
  the CarPlay map, and the cockpit's street box stays empty while the CarPlay map is in
  the cockpit, with the arrival time inside it in Sport and Classic. With Apple and Google
  Maps the phone's arrival time replaces the cockpit's own line in that box.

## k3346-v1.4.0-beta1 — 2026-11-28

> [!WARNING]
> **Beta for `MHI2_*_AUG22_K3344` and `MHI2_*_AUG22_K3345`, not yet tested on a car.**
> Have SSH over a USB Ethernet adapter (ASIX AX88772) ready before you install: if the
> main screen stays black, `sh /mnt/app/root/carplay/uninstall.sh` over SSH puts everything back.
> Results welcome in [#14](https://github.com/top11r/mhi2-aug22-carplay/issues/14).

The release k3346-v1.4.0 with one change: the installer also accepts K3344 and K3345,
from `CachedTrain.txt` or the EEPROM. Everything else on the card, all of `bin/`
included, is unchanged from v1.4.0.

- **K3344** (ER, MU1438): every main-unit and RCC image in the K3344 package has the
  same checksums as in K3346 (build 2045). The only difference is the spare-part number
  list (`tnrref.csv`), which says which hardware part numbers may take the update.
- **K3345** (US, MU1439): every main-unit image is build 967, the build a K3347 unit
  runs, and K3347 is confirmed on a car. The US package sold as "K3347" is this same
  K3345 package.

## k3346-v1.4.0 — 2026-11-27

The approach bar and the head-up display's arrow, parking sensors on by default and the
settings menu in Ukrainian; based on k3346-v1.3.0.

- **CarPlay settings menu in Ukrainian** (#18, by yety-ua): shown when the
  [Ukrainian localization package](https://github.com/yety-ua/mhi2-ukrainian-localization)
  is installed; the stock MMI has no Ukrainian, so without it the menu stays in English.
- **Parking sensors beside CarPlay are on by default.** Leave them out with `PDC=0`, or
  an empty `NO_PDC` file on the card; the `PDC` file is no longer needed.
- **The approach bar empties after a maneuver.** On a long stretch after a turn, the
  bar on the cockpit's maneuver tile kept the passed maneuver's last level until the next
  maneuver's approach began; it is now empty until then.
- **Head-up display keeps the maneuver arrow.** The installer turns on
  `rgd_keep_bap_symbol`, so the car gets the real maneuver symbol and the head-up display
  no longer drops the arrow after a few seconds; the line under the maneuver on the
  cockpit's tile stays as before. `rm /mnt/app/rgd_keep_bap_symbol` turns it off until the
  next install.

## k3346-v1.3.0 — 2026-11-20

The parking-sensor popup beside CarPlay; based on k3346-v1.2.0.

- **Parking sensors beside CarPlay** (opt-in: `PDC=1`, or an empty `PDC` file on the
  card). When the side sensors open their popup, CarPlay stays on screen
  beside it instead of the head unit taking over; the status line and the "Check
  surroundings!" drawer stay off CarPlay meanwhile. Reverse gear, the camera, an active
  parking assistant and HOME are unchanged. luka-dev's guard for MHI2Q, ported to the
  K3346 HMI; source and host tests in [`src/pdc_hook`](src/pdc_hook) (GPL-3.0-or-later).

## k3346-v1.2.0 — 2026-11-19

The cockpit phone tab for CarPlay; based on k3346-v1.1.0 (chefranov's v1.1.13, with his
fix for #79).

- **CarPlay calls on the virtual cockpit's phone tab.** An incoming call pops up in the
  cockpit; answer, decline, hang up, hold and resume, and mute from the cockpit, or answer
  and hang up with the steering-wheel Tel key. Missed calls show on the tab; the Tel key
  clears them. Signal and carrier follow the iPhone.
- **Recents and favourites from the iPhone** in the cockpit's call lists; select one to
  call it. Numbers are cleaned before dialling (chefranov's #29 fix).
- **After "Restart CarPlay"** calls still reach the tab.
- **CarPlay comes back after quick re-plugs**: chefranov's `librgd_hook.so` with his fix
  for chefranov/mhi2-au37x-carplay#79 (the hook sends from a thread of its own). The
  cockpit's call actions are instant instead of 2–6 s late.
- **Settings: *Phone tab in virtual cockpit*** (on by default): off gives the stock phone
  tab during CarPlay, from the next phone plug.
- New `libcarplay_tel.so`, preloaded into `mm-ipod` next to `librgd_hook.so`; its source
  and host tests are in [`src/carplay_tel`](src/carplay_tel) (GPL-3.0-or-later).

Tester checklist: an incoming call (popup, answer, decline), Tel key answer and hang-up,
hold and resume (the held call shows again), mute, a missed call (icon, Tel key clears
it), recents and favourites (call one of each), "Restart CarPlay" then a call, a quick
unplug and replug.

## k3346-v1.1.0 — 2026-11-17

The CarPlay settings menu; based on k3346-v1.0.4 (chefranov's v1.1.13).

- **CarPlay settings in the car.** MENU → Audi smartphone interface → *Switch to CarPlay
  settings*, with no phone connected. CarPlay in the virtual cockpit, directions, sport
  view, arrival time first, the filling maneuver arrow, ending the MMI's own route, the
  CarPlay map in the virtual cockpit and offering it to wireless adapters are switched
  there; the choice is kept across ignition and reinstalls. Settings that need an MMI
  restart say so.
- **Restart CarPlay** in the same menu: when CarPlay doesn't come back after a reconnect,
  it restarts the CarPlay services without restarting the MMI; then plug the iPhone in
  again. If CarPlay still doesn't start (chefranov/mhi2-au37x-carplay#79), restart the
  MMI.
- **The touchpad as arrow keys and the album art can be left out at install:** `DPAD=0` /
  `COVERART=0`, or an empty `NO_DPAD` / `NO_COVERART` file on the card.
- **Installer: no setting options any more.** `SPORT`, `ETA_DEFAULT`, `MAP_ONLY` and
  `WIRELESS_MAP` (and their files on the card) are gone. The first install of this
  version sets every setting to its default; set yours once in the menu.
- The menu's source is in [`src/mmi_settings`](src/mmi_settings) (GPL-3.0-or-later).

## k3346-v1.0.4 — 2026-11-16

Based on chefranov's v1.1.13 (was v1.1.11), with every K3346 change carried over.

- **Route guidance: the first maneuver shows straight away** when CarPlay connects to
  a route that is already running, after switching navigation apps and after a
  reroute. A route that resumes right after a short stop no longer ends by itself,
  and a passed turn's distance is no longer shown for the next turn.
- **Route guidance: roundabouts and ramps follow the car's traffic side** when the
  navigation app doesn't send one (right-hand-drive cars got right-hand traffic).
- **Maneuver arrow fills blue as the turn gets closer.** For the plain arrow:
  `touch /mnt/app/rgd_no_arrow_fill` and reboot. In the sport layout the progress
  bar starts below the cluster's line.
- **CarPlay no longer drops when the HMI closes the route guidance connection**, and
  the cluster keeps following CarPlay after an internal error instead of stopping
  until the next reboot. Waits around route start, route end and reconnecting no
  longer follow the head unit's clock, which jumps when the time is synchronised.
- **CarPlay map in the cluster: the stream ends cleanly with its session** and comes
  back on the next connection.
- **Smaller fixes:** stock navigation gets its own route state back after a CarPlay
  route in one more case; oversized cover art is refused; street names cut at the
  length limit no longer end in half a character; fewer drawing calls for lanes and
  the progress bar.
- **Installer:** nothing is written before every check has passed, and a stopped
  install says so and leaves its log on the card (`mod/carplay/last_run.log`); jars
  and the config are replaced in one step; the config backup follows firmware
  updates; a new stock `mm-ipod` after a firmware update is kept; the route guidance
  hook is loaded into `mm-ipod` only, not into the cluster renderers; `NO_SPORT`,
  `NO_ETA_DEFAULT` and `NO_MAP_ONLY` on the card switch those options back off.
- **CarPlay map in the cluster: the long press of the left roller works again** and
  its choice is kept. The cluster map's supervisor makes `/mnt/app` writable for the
  session again, as in chefranov's release; this build had left it read-only.

## k3346-v1.0.3 — 2026-11-15

- **Route guidance: the cockpit's navigation tab no longer keeps the car's own
  arrow.** After the car's navigation had run (a route, or one it predicted home),
  the arrow in the cockpit's navigation tab stayed fixed for the whole CarPlay
  route while distance and arrival time updated. The cockpit was told to draw that
  arrow from its compass data; it now takes it from the maneuvers CarPlay sends.
  `/mnt/app/rgd_rgtype` still overrides the mode.
- **Installer: `MHI2_US_AUG22_K3347` is accepted.** It runs the same HMI release with
  byte-identical CarPlay natives as K3346, and a user confirmed it on the car.

## k3346-v1.0.2 — 2026-11-14

- **CarPlay map in the cluster: smoother with Apple Maps.** The cluster renderer
  now catches up as soon as a frame is waiting instead of pacing every frame to a
  fixed 30 ms slot, so bursts during zoom, turns and route start no longer pile
  up into one-second jumps. It also no longer has the hardware decoder drop frames
  it considers late by their arrival time.
- **Route guidance: the car's own route no longer stays on the cluster** once CarPlay
  route guidance starts. The car's navigation can hold a route of its own (one it
  resumes after a restart, or picks up when the phone is already navigating at
  connect); the installer now turns on chefranov's switch that cancels it
  (`/mnt/app/rgd_cancel_native`). It is cancelled when the CarPlay route starts, not
  before.
- **Route guidance: the cockpit's own maneuver data is updated again.** Every update
  of the current maneuver to the cockpit's own tile failed with an error in all
  K3346 builds; it now goes through as in chefranov's original, without the
  cockpit's straight arrow showing while there is no maneuver to draw.

## k3346-v1.0.1 — 2026-11-13

- **Route guidance: lane guidance clears when the next maneuver has none.** After a
  maneuver with lanes, the maneuver tile kept showing its lanes until the next
  maneuver that had lanes of its own; the tile now drops them as soon as CarPlay
  stops sending lane guidance, together with the cluster's own lane panel.

## k3346-v1.0.0 — 2026-11-12

- **First AUG22 K3346 build**, based on chefranov's
  [v1.1.11](https://github.com/chefranov/mhi2-au37x-carplay/releases/tag/v1.1.11):
  CarPlay map in the Virtual Cockpit, route guidance, cover art and touchpad → D-pad,
  ported to `MHI2_ER_AUG22_K3346` (MU1438).
- **The installer accepts `MHI2_*_AUG22_K3346` only** and stops, changing nothing, on
  any other firmware.
- **HMI jars rebuilt** against the K3346 HMI; **`libcarplay_hook.so` patched** for the
  K3346 CarPlay library (cluster stream socket, session key offset, `TCP_NODELAY` for
  smooth zoom, roller zoom steps 262 ms apart).
- **No compiled shaders**: the K3346 GPU driver compiles the renderers' GLSL at run
  time; shader files an earlier install left are removed.
- **No phone tab and no parking popup**: not available on this HMI.
- **`altscreen_sup.sh`** no longer remounts `/mnt/app` writable.
