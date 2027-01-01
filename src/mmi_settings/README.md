# mmi_settings

The CarPlay settings menu in the Audi MHI2 HMI (K3346 / MU1438): **CarPlay settings**,
reached from Connection manager's options (also while CarPlay runs) and from MENU →
Audi smartphone interface while no phone is connected. Each row is
a flag file in `/mnt/app` that the CarPlay patches read; the menu creates or deletes it,
remounting `/mnt/app` read-write only for that change when it is read-only. A text row
(the phone's arrival time: the cluster address, the view areas and the empty marker
`rgd_blank_street` that `rgd_hook` reads) owns files with fixed content instead: ticked only when every
file holds exactly its text, written together in one remount, and on untick deleted only
where they still hold the menu's text, so a file written by hand is never overwritten
until the row is ticked.

**Virtual cockpit map › Apple Maps view** (shown while `libmap_view.so` is installed) is the marker
`altscreen_maps_view`: absent = Extend, present = Mirror. [`libmap_view.so`](../map_view)
reads it when the iPhone connects.

**Controls** (shown while `touch_cursor.jar` or `console_keys.jar` is installed, as the last
row before "Restart CarPlay") holds, with `touch_cursor.jar`, two choice rows whose value is a whole file in `/mnt/app`:
Touchpad Mode is the marker `touchpad_dpad` (present = D-pad, any content; absent =
Cursor), and Cursor Speed is `touchpad_cursor_speed` holding `very_slow`, `slow` or `fast`
(absent, or anything else, = Normal; choosing Normal deletes the file). `touch_cursor.jar`
re-reads both at most every 250 ms, so they act on the next touch, without a note.
With `console_keys.jar`, its *Console keys* submenu has one checkbox per key, read at every tap: NAV/MAP, MEDIA and
TEL open CarPlay unless unticked (the markers `console_key_nav_off`, `console_key_media_off`,
`console_key_tel_off`), and RADIO opens Now Playing unless `console_key_radio_off` exists, which
the installer writes with the first `console_keys.jar` (RADIO stays the radio until ticked).

GPL-3.0-or-later, copyright top11r, with an additional permission to combine it with the
head unit's own HMI classes – see [LICENSE](LICENSE).

## Build

```sh
src/mmi_settings/build.sh <stock lsd.jar>
```

The stock HMI classes are not in this repository: convert your own unit's `lsd.jxe` to a
jar and pass its path. Needs a Java 8 JDK (`JAVAC`, `JAR`, `JAVA` override the Zulu 8
default) and Python 3. The build

1. generates the text tables from `i18n/*.json` (`tools/gen_texts.py`),
2. compiles for the head unit's J9 (Java 1.4 class files),
3. runs `test/HostCheck` against the stock classes – both extended state machines and
   the include between them, the model bank, the settings table and the texts – and
   stops on any failure,
4. writes `bin/mmi_settings.jar`, which `install.sh` copies to the unit.

## Layout

| Where | What |
|---|---|
| `java/com/mhi2/settings/Settings.java` | the rows: flag file, ticked = present or absent (or a text row's files and texts), when it takes effect, screen |
| `java/com/mhi2/settings/store/` | flag files, text files and the remount (`FlagStore`), commands off the HMI thread (`Commands`) |
| `java/com/mhi2/settings/mount/terminalmode/` | screens, rows, state machine and note popups in the Audi smartphone interface; the settings exported for Connection manager |
| `java/com/mhi2/settings/mount/connectivity/` | the "CarPlay settings" row in Connection manager's options and the include that opens the settings |
| `java/de/audi/tghu/{terminalmode,connectivity}/{hmi,sm}/Activator.java` | stock-named entry points; each falls back to stock on any error |
| `i18n/` | texts, one JSON file per language |

## Adding a language

Copy `i18n/en.json` to `i18n/<code>.json`, where `<code>` is the language's ISO 639-1 code
(`de`, `fr`, `cs`, …), and translate the texts. Keys you leave out are shown in English.
Keep `{placeholders}` as they are, save as UTF-8, and keep row labels short – a menu row
shows about 40 characters. The build refuses a file with a key that is not in `en.json`,
different placeholders, or text that is not UTF-8, and names the file and key. The menu
follows the HMI's language; a language without a file is shown in English.

Languages: English (`en`), Ukrainian (`uk`, from
[#18](https://github.com/top11r/mhi2-aug22-carplay/issues/18); the stock K3346 HMI has
no Ukrainian, so it shows only with the
[Ukrainian localization package](https://github.com/yety-ua/mhi2-ukrainian-localization)
installed).
