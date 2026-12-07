# media_nav

`libmedia_nav.so`: while CarPlay is connected, MEDIA opens the app that is playing (Apple Music,
a podcast app, …) instead of Now Playing. It ports luka-dev's `media_nav_hook` (mib2q-carplay-rgi)
to K3346, where the HMI can only ask the phone for four fixed screens.

How it works:
- With the library installed, `console_keys.jar` sends `DSICarplay.requestUI(4)` for MEDIA.
  The stock HMI never sends 4.
- Stock `dio_manager` turns 4 into `AirPlayReceiverSessionRequestUI(session, "music:", NULL, NULL)`.
- The library is preloaded into `dio_manager`'s carplay child after `libcarplay_hook.so`. It wraps
  that one function: a `music:` request becomes the link of the app named by `PlaybackAppBundleID`
  in the stock PPS object `/ramdisk/pps/iap2/nowplaying`, using luka-dev's table of about 85 apps.
- An unknown app, an empty id or an unreadable object gives `nowplaying:`.
- Spotify gives `nowplaying:` too, which shows its player: on the car its own `spotify:` link
  was ignored by iOS (reply status 0) once the Audi radio had paused it.
- Every other request, and any failure, goes through unchanged.

Log: `/tmp/media_nav.log` (one line per MEDIA tap). Installed and removed with the console keys
(`CONSOLE_KEYS=0` / `NO_CONSOLE_KEYS` leaves both out).

## Build

```sh
src/media_nav/build.sh
```

Runs `test/media_nav_test.c` under ASan/UBSan, builds in luka-dev's `qnx65-armv7-toolchain:8.5`
image (`QNX_IMAGE`), checks that only `AirPlayReceiverSessionRequestUI` is exported and that there is
no thread-local storage, and writes `bin/libmedia_nav.so`.
