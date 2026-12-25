# HMI+ on MOI3 firmware H42.325.89 (experimental adaptation)

Based on [HMI+](https://github.com/jilleb/lg-moi3-hmi-plus) by jilleb.
Copyright (c) 2026 jilleb, all rights reserved; see [LICENSE.MD](../../LICENSE.MD).
This folder is a contribution under that license. It contains build tooling
and new source files only, no HMI+ binaries and no factory files.

HMI+ 1.0 Beta 1 targets H42.325.153. This folder builds a USB package that runs
on **H42.325.89** (CUPRA Formentor, LG MOI3, no factory navigation, wired
Android Auto). It starts from the unmodified release ZIP in
`releases/1.0-beta1/` (SHA-256 checked) and changes only what is listed below.
Every item marked *car-tested* was verified on one car (2026-12-04 to 12-06).
The final build is `h89c13`.

## What it changes

| Change | Where | Status |
|---|---|---|
| Accept .89 in experimental mode, new release/sequence, reduced module set (hmi-i18n, tile-runtime, datamonitor, ambient-rgb, expert-settings) | `package.json`, module lists | car-tested |
| Cluster-map part disabled: the cluster map surface (`internalIdentifier 33`, navi-kombi-display) does not exist on units without factory navigation | variant `h89b` | car-tested |
| Launcher boot guard: 2 short-lived launches fall back to the factory HMI once | launcher template | car-tested |
| **Android Auto full screen** (`aa-wide` module, below) | new module + 1 hook in tile-runtime | car-tested |
| **Remember driving profile** fixed for .89 | patched `DrivingProfileBackend`, `DrivingProfileBackend$2` | car-tested |
| HMI+ main menu hides *Display & tiles* and *Navigation & maps* when those features are not shipped | patched `HmiPlusSettings.kinds()` | car-tested |
| *Vehicle preferences*: "Android Auto full screen" switch | `VehicleRows` | car-tested |
| *Updates & information*: "Android Auto position" and "Restart unit" (double tap, factory `DSIPowerManagement.rebootSystem()`) | `ExtraRows` | car-tested |

tile-runtime classes are patched with ASM at build time. The ASM used is the
JDK's internal copy, so no extra dependency is needed. Each patch inserts a
call into a new class instead of rewriting HMI+ logic, so the same changes
should be easy to fold into the HMI+ sources if you want them.

### Android Auto full screen (`aa-wide/`)

While `ANDROIDAUTO_MAIN` is active:
- The video canvas covers the screen instead of 1344x696 at x=200.
- The left climate bar, menu bar, status bar and the App Connect desktop tab
  bar are moved off-screen (x = -4000). They are not hidden: the factory keeps
  control of visibility.
- The phone is asked for a picture of the same size through a declared
  override of the .89 `StartupHandler`, so the picture is shown 1:1 and touch
  mapping stays correct.

Findings from the car:
- Hiding the bars with `set_visible(false/true)` broke the clock/standby screen:
  restoring made the app icons show on top of it. Moving them by x avoids that.
- The App Connect desktop tab bar (`Container_AppConnectDesktopTabbar`, abs x
  -185, 200 wide) leaves a 15 px strip over the left edge of the video.
- A thin dark band on the left is part of the Android Auto picture itself (it
  stays even with the canvas at screen x 0..1560). The left edge of the
  picture is hidden by the panel, so the picture is shifted right by a user
  setting (0-32 px, default 8). The phone is asked for (1560 - shift) x 696.
- The module acts only on the exact skin values measured on this unit
  (`SEAT_OI37W_Skin_SPORT`). It disables itself on unexpected values or after
  3 errors, and restores what it changed.

### Remember driving profile on .89

Two problems, both seen in car logs:
1. **No Charisma data.** On .89, `DSICarDrivingCharacteristics` updates only
   reach listeners that are also registered with
   `DSIProxy.addResponseListener(null, DSICarDrivingCharacteristicsListener.class, l)`.
   The service is also not up about 5 s after boot, when the backend
   registers. `DrivingProfileHook` adds the response listener and repeats the
   full registration every 10 s, from 12 s after boot, at most 12 times, until
   data arrives. It worked at the first retry, about 15 s after boot.
2. **The saved profile was never restored.** At ignition on, the backend still
   held the profile from before ignition off. The memory saw nothing to
   restore; seconds later the car reset itself to Comfort, which the memory
   saved as the driver's choice. `DrivingProfileHook.clamp()` marks the
   profile stale on every ignition off -> on transition, until the car's next
   fresh update (or 10 s).

`aa-wide/test/ProfileRestoreTest.java` replays that car sequence against the
real `DrivingProfileMemory`. It fails on the unpatched tile-runtime and passes
on the patched one.

## h89c16: Full Link switches work

c15 on the car: the Full Link rows did not react to taps. The settings panel
toggles vehicle-owned rows, and refreshes their values, only when the open
page is Vehicle preferences (7). Those two checks now go through
`VehicleRows.vehiclePage`, which treats the Full Link page (2) as 7.

## h89c15: Full Link (Android Auto) section, compact bar (experimental)

- The HMI+ main menu gets "Full Link (Android Auto)" (the unused Display &
  tiles entry, 500, renamed; its page shows only these rows):
  - "Android Auto en pantalla completa" (moved from Vehicle preferences);
  - "Barra lateral compacta (experimental)", off by default;
  - "Barra compacta: lado izquierdo / derecho";
  - "Posicion de la imagen" (moved from Updates & information).
  Settings apply at the next phone connection; files in `/vw/moi3-hmi-trial/`
  (`aa-fullscreen`, `aa-compact`, `aa-side`, `aa-position` `.properties`).
- Compact bar: with full screen and compact bar on, the climate and menu bar
  views are not parked; they are drawn at half size (their widget transform)
  in a 100 px column on the chosen side, centred vertically, and every widget's
  touch area (touch insets) is moved to where it is drawn. The Android Auto
  picture leaves that column free (1452 or 1460 px wide). The status bar and
  the App Connect tab strip are still hidden. The first time per session the
  widget trees of those views are written to `/data/hmiplus-aa-wide.log` for
  the next layout (menu button full size, drive mode button, rounded drawer).
  Untested on the car: drawing or taps may not line up.

## h89c14: boot guard, boot history, driving profile at start

- Boot guard: c9-c13 cleared the launch counter only after the HMI had run for
  90 s, so two starts that were switched off within 90 s (a short trip, opening
  the car without driving) made the next start run the factory HMI, without
  any HMI+ change, until the unit was restarted. Now the counter is cleared as
  soon as `vw-hmi.service` is active, or when the system stops the launcher in an
  orderly way. Only an HMI+ JVM that exits with an error within 180 s counts as a
  failed launch.
- Boot history: the launcher logs every decision (HMI+ or factory, counter,
  ready time, JVM exit) to `/data/hmiplus-boot-history.log`. The boot worker
  adds one summary per boot to `/vw/hmiplus/logs/boot-history.log`: which main
  class runs, the release, the counter, and the discovery and boot log tails.
  USB `diagnostics` copies both files.
- "Vehicle preferences" gets a row after the driving profile memory status:
  "Modo al encender: ...". Each tap moves to the next profile the car offers
  (Comfort, Sport, CUPRA, Individual, ...), then back to "el ultimo usado" (the
  stock memory). With a fixed profile, HMI+ requests it at every start (same
  conditions as the memory: ignition on, car at standstill), and changes while
  driving are not saved. Switching "Recordar perfil de conducción" off also
  clears the fixed profile. Profile names follow the DSI CHARISMAPROFILES
  numbers (3 = dynamic shown as Sport, 6 = race/sport shown as CUPRA); check
  them on the car.

- Android Auto connected while another screen is open (climate settings, for
  example): c13 parked the bars and the App Connect tab strip as soon as the
  Android Auto view was "activated", even when it was not on screen, so the
  icons disappeared until the phone was unplugged. aa-wide now hides them only
  while the Android Auto view and all its parents are visible. Each change is
  logged with the list of activated views to `/data/hmiplus-aa-wide.log`
  (persistent, two files of 64 KB), which USB `diagnostics` copies.

`run_tests.sh HMI_JAR HMIPROBE_OUT NAVPROBE_OUT WORK [OLD_PACKAGE]` builds the
package and runs the installer and JVM tests in one go.

## Build

Needs Python 3, a JDK (javac, jar; tested with JDK 21) and the factory
`MIBHMI-STD-H42.325.89-bin.jar` from your own unit, copied by the read-only probe
`../firmware-probe/fix_hw_partnumber.sh`. The probe script uses that file name
because the unit's USB update path runs a script with it.

```sh
python3 tools/hmi89/build.py releases/1.0-beta1/HMIPlus-1.0-Beta1-H42.325.153.zip OUT \
    --aa-wide --hmi-jar MIBHMI-STD-H42.325.89-bin.jar
```

`OUT` is the USB stick content. Without `--aa-wide` you get the plain `h89b`
variant.

## Tests (offline)

- `test_install.py` and `test_upgrade.py` run the package's real installer
  (`engine.py`) against a simulated .89 unit. The fake unit is built from probe
  output: fresh install, menu update from an older build, then rollback.
- `../firmware-probe/linkcheck.py` checks that every factory class and member
  the modules use exists in the .89 jars.
- `aa-wide/test/*` contains JVM tests (run with `-Xverify:all`):
  - module behaviour (`AaWideTest`);
  - patched backend and hook (`BackendPatchTest`, `ProfileRestoreTest`);
  - menu filter (`MenuPatchTest`);
  - extra rows (`ExtraRowsTest`);
  - profile hook driver (`ProfileProbeTest`);
  - driving profile at start (`StartupProfileTest`).

  Compile them against the factory jar and the built `tile-runtime.jar`.

## Limits

- Tested on one car, firmware H42.325.89 only. Other .89 units may differ:
  skin values are checked, and the module stays off if they do not match.
- Tiles, monitors, lifecycle sounds and cluster maps are not included.
