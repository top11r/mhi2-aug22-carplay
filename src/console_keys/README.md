# console_keys

While CarPlay is connected, a tap on NAV/MAP opens CarPlay's map, TEL its phone and MEDIA
the playing app (with `libmedia_nav.so`, see `src/media_nav`; Now Playing without it), after
luka-dev's console keys (mib2q-carplay-rgi #109, by hxsseeb). RADIO opens Now Playing as in his
default, once ticked: the installer unticks it, so it stays the Audi radio.

`ConsoleKeys` wraps the stock listeners of button models 116, 114, 118 and 119 at the CarPlay
session start (called by `carplay_hooks.jar`, which must be installed with this jar) and
restores them at its end. A tap asks for the screen and flips the stock "switch to Apple
CarPlay" choice 4095; press, release and long press stay stock. That switch makes the stock
code send `requestUI(0)` (after the mode change and when the screen passes to the phone), which
would put the phone back on its last screen: for 5 s after a tap, `ConsoleKeys` turns that 0
into the key's screen, as luka-dev's build does with the link it parks. NAV, MEDIA and TEL open
CarPlay unless their marker exists in `/mnt/app` (`console_key_nav_off`, `console_key_media_off`,
`console_key_tel_off`) and RADIO unless `console_key_radio_off` exists (*CarPlay settings ›
Controls › Console keys*); read at every tap. `install.sh` writes `console_key_radio_off` when it
installs `console_keys.jar` for the first time.
Log: `/tmp/carplay_hooks.log`.

## Build

```sh
src/console_keys/build.sh <stock lsd.jar>
```

Compiles for the head unit's J9 (class version ≤ 48, no regex API), runs
`test/ConsoleKeysTest` and writes `bin/console_keys.jar`.
