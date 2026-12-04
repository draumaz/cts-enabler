# cts-enabler

Turns on **Circle to Search with a long-press on the nav handle** on AOSP-based ROMs and GSIs that ship
stock Launcher3 (Quickstep), such as the duo-de ROM for the Surface Duo.

Ships as one Magisk module: a small Xposed module (for Vector / LSPosed) plus a boot script.

## Why it doesn't work out of the box

AOSP Launcher3 on Android 15+ already includes the full long-press-nav-handle → Circle to Search code
(`NavHandleLongPressHandler` → `ContextualSearchInvoker` → `ContextualSearchManager`). Three things stop it:

| Gate | Fix |
| --- | --- |
| The `launcher/ENABLE_LONG_PRESS_NAV_HANDLE` device_config flag is off | The boot script sets it as root and pauses server sync until the next reboot |
| Launcher3 doesn't request `ACCESS_CONTEXTUAL_SEARCH`, so `startContextualSearch` throws a `SecurityException` | An Xposed hook in system_server lets **only** `com.android.launcher3` pass that one check |
| The Google app refuses on devices it doesn't consider eligible (`Omni invocation failed: not enabled`) | An Xposed hook reports a Pixel 9 **inside the Google app only**. The rest of the system is unchanged |

The boot script also sets the `search_*_enabled` secure settings, and re-enables the Xposed module and its
scope in Vector / LSPosed. Because it runs every boot, OTAs and server syncs can't quietly undo the setup.

## Requirements

- Android 15+ with AOSP Launcher3 Quickstep (`com.android.launcher3`) and gesture navigation
- Magisk with **Zygisk enabled**
- [Vector](https://github.com/JingMatrix/Vector) (or LSPosed)
- The Google app

## Install

1. Flash `cts-enabler-magisk-vX.Y.zip` from the [releases](../../releases) in Magisk.
2. Reboot. **On first install, reboot a second time**: the first boot enables the Xposed module, and the
   second loads its system_server hook.
3. Hold the nav handle.

If it doesn't work, check `/data/adb/modules/cts_enabler/last_boot.log` and `adb logcat | grep -E "NavHandleLongPress|omni"`.

Once installed, Magisk checks for new versions on its own (from v1.3 on).

## Releasing

Bump `version` / `versionCode` in `magisk/module.prop` (and the APK's `versionCode` in `AndroidManifest.xml`),
run `./build.sh`, and add a `CHANGELOG.md` entry. Then commit (including the regenerated `update.json`), push,
and publish a release named `vX.Y` with the zip attached.

## Uninstall

Remove the module in Magisk and reboot. `uninstall.sh` deletes the launcher flag and turns device_config sync
back on.

## Build

Needs a JDK and the Android SDK (build-tools 37, platform android-36):

```sh
./build.sh   # → cts-enabler.apk and cts-enabler-magisk-vX.Y.zip
```

The Xposed API is compiled against minimal local stubs in `stubs/` and kept out of the dex. The first build
generates `debug.keystore`. Keep it, because updates must be signed with the same key.

## Notes

- Tested on a Surface Duo running duo-de (Android 16) with Vector v2.2.
- The Pixel identity is set in `PROPS` in `src/dev/local/ctsenabler/Hook.java`. If a Google app update stops
  accepting it, change it to a newer Pixel.
- Spoofing changes what Google sees about your device inside the Google app. Use at your own risk.

## License

[MIT](LICENSE)
