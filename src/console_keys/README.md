# console_keys

While CarPlay is connected, a tap on NAV/MAP opens CarPlay's map, TEL its phone and MEDIA
the playing app (with `libmedia_nav.so`, see `src/media_nav`; Now Playing without it), after luka-dev's console keys (mib2q-carplay-rgi #109, by hxsseeb). RADIO
stays the Audi radio: on K3346 the phone can only be asked for four fixed screens
(`DSICarplay.requestUI(int)`), and RADIO could only open Now Playing again.

`ConsoleKeys` wraps the stock listeners of button models 116, 114 and 118 at the CarPlay
session start (called by `carplay_hooks.jar`, which must be installed with this jar) and
restores them at its end. A tap asks for the screen and flips the stock "switch to Apple
CarPlay" choice 4095; press, release and long press stay stock. That switch makes the stock
code send `requestUI(0)` (after the mode change and when the screen passes to the phone), which
would put the phone back on its last screen: for 5 s after a tap, `ConsoleKeys` turns that 0
into the key's screen, as luka-dev's build does with the link it parks. Each key opens CarPlay
unless its marker exists in `/mnt/app` (`console_key_nav_off`, `console_key_media_off`,
`console_key_tel_off`; *CarPlay settings › Controls › Console keys*), read at every tap.
Log: `/tmp/carplay_hooks.log`.

## Build

```sh
src/console_keys/build.sh <stock lsd.jar>
```

Compiles for the head unit's J9 (class version ≤ 48, no regex API), runs
`test/ConsoleKeysTest` and writes `bin/console_keys.jar`.
