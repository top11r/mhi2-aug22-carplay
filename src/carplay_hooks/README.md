# carplay_hooks

The one patched copy of the stock CarPlay DSI controller (`CarplayDSILifecycleController`)
for the Audi MHI2 HMI (K3346 / MU1438). Only one jar on the HMI classpath may carry a stock
class, so the touchpad cursor and the console keys share this one: its hooks call
`com.mhi2.hooks.CarplayHooks`, which loads each installed feature by class name
(`com.mhi2.touch.TouchHook` from `touch_cursor.jar`, `com.mhi2.keys.ConsoleKeys` from
`console_keys.jar`) and calls it through `CarplayHook`. A missing feature is skipped; one
that throws is logged to `/tmp/carplay_hooks.log` and the stock code runs.

| Hook (stock method) | Entry |
|---|---|
| `CarplayDSIController.startService`, before `inputFeatures` is stored | `inputFeatures`: each feature may change the value |
| `CarplayDSIController.requestUI`, before the mapped id goes to `DSICarplay.requestUI` | `requestUI`: each feature may change the screen id |
| `CarplayDSIController.stopService`, `removeDSIService` | `stop` |
| `TerminalModeDSIKeyEventsController.updateKey` / `updateTouchEvents` | `key` / `touches`: the first feature that consumes wins |
| `TerminalModeDSIKeyEventsController.updateRotary` | `rotary` |

`tools/HookPatch.java` also holds the `VirtualButton` patch (`widget`), which
`touch_cursor`'s build writes into its own jar.

## Build

```sh
ASM_CP=<asm-9.7.jar:asm-tree-9.7.jar:asm-analysis-9.7.jar> src/carplay_hooks/build.sh <stock lsd.jar>
```

Compiles for the head unit's J9 (class version ≤ 48, no regex API), patches the stock
controller (each hook must match exactly one site and pass ASM's verifier), runs
`test/CarplayHooksTest` and writes `bin/carplay_hooks.jar`.
