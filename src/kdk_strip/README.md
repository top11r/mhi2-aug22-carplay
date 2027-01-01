# kdk_strip

`libkdk_strip.so` keeps the cockpit's own straight arrow off CarPlay's maneuver tile in the
Sport layout's small view.

The car's navigation tells the cockpit "follow the road" in a strip of 100x1 pixels under its
maneuver picture. If CarPlay takes over while that is on, nothing turns it off, and the cockpit
draws its fixed straight arrow over every CarPlay maneuver. luka-dev found this
([#165](https://github.com/luka-dev/mib2q-carplay-rgi/issues/165)).

Two parts, both needed:
- The library is preloaded into `maneuver_render` and stamps stock's "follow off" strip into the
  bottom row of each frame, before the swap.
- `install.sh` adds the renderer's window, 97, to the `displayables` list in
  `/mnt/system/etc/eso/production/displaymanager.json`. displaymanager then sends that row to the
  cockpit and leaves it out of the tile. On MHI2Q luka-dev patches `libdm_modMain.so` for this;
  K3346 has no such file, its displaymanager reads the list.

`rgd_render_sup.sh` preloads the library only while the list has the entry: without it, the strip
would show in the tile.

## Build

```sh
src/kdk_strip/build.sh
```

Runs `test/kdk_strip_test.c` under ASan/UBSan, builds in luka-dev's `qnx65-armv7-toolchain:8.5`
image (`QNX_IMAGE`), checks that only `eglSwapBuffers` is exported, and writes
`bin/libkdk_strip.so`.
