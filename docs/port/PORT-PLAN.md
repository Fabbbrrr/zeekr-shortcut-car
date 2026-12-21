# Porting Zker Hub Link into Zeekr Shortcut

Branch `feat/zekr-hub-link`, based on `fork/main` at `4f51d952` (4.20.0-alerts-beta).
Source: `Fabbbrrr/zker-hub-link`, fork of `tcmean/zker-hub-link`, GPL-3.0-only.
Target: `Fabbbrrr/zeekr-shortcut-car`, GPL-3.0-only, package `com.kooo.evcam`.

Every fact below carries a grade: **confirmed** (two independent sources),
**measured** (read off the running thing), **single-source**, or **unknown**.
`unknown` is a legal grade. What is banned is an ungraded fact.

## 1. What the target already has

Zeekr Shortcut already ships most of the plumbing the port needs. Do not rebuild these.

| Already present | Where | Grade |
|---|---|---|
| Car signal layer, 68 signals, reflection over the ECARX jar | `app/src/main/java/com/kooo/evcam/telemetry/` | confirmed |
| Speed, gear, pedals, power flow, steering, odometer, battery %, range | `telemetry/Signal.java:33-149` | confirmed |
| Turn signals, and hazard derived from indicator value 3 | `telemetry/VehicleStateMapper.java:61-65` | confirmed |
| Blind-spot and door-warning lamps, left and right | `telemetry/MirrorLamps.java:32-35`, `telemetry/MirrorLampSource.java:55` | confirmed |
| Location, GPS and network, 500 ms minimum interval, no fusion | `telemetry/LocationSource.java:36,70-81` | confirmed |
| A HUD window on display 3, and the side-camera HUD window | `zeekr/HudScreen.java`, `zeekr/SideViewHudWindow.java` | confirmed |
| In-app update from GitHub releases, with release notes | `update/` | confirmed |
| Start at boot | `BootReceiver.java` | confirmed |
| QR send-to-phone over a LAN HTTP server | NanoHTTPD 2.3.1 and ZXing core 3.5.1 in `app/build.gradle.kts:86-87` | confirmed |
| Settings as PreferenceScreen, three languages | `res/xml/preferences.xml`, `res/values*/` | confirmed |
| Sound synthesis: biquad filters, pulse voice, virtual engine | `sound/Biquad.java`, `sound/PulseVoice.java` | confirmed |

The car interface needs **no vehicle permission**: the ECARX jar sits on BOOTCLASSPATH, so any
app can call `Car.create`. `AndroidManifest.xml` declares nothing car-related. Grade: confirmed
(`telemetry/EcarxSource.java:41-42`).

## 2. What is missing

These are the Zker Hub Link features with no equivalent here.

| Missing | Zker Hub Link source | New car reads needed |
|---|---|---|
| Speed limit sign, from bundled OpenStreetMap data | `OsmLimits.java` 871 lines, `MapGeometry.java` 705, `MapBackground.java` 596 | none — the car publishes no speed limit |
| Corrections and the edits list | `Corrections.java` 484, `EditStore.java` 837 | none |
| Speed camera alerts and camera editing | `CameraEngine.java` 330, `CameraFile.java` 207, `CameraStore.java` 268, `CameraState.java` 152 | none |
| Map screen: pan, zoom, viewport, placement | `MapPan.java`, `MapViewport.java`, `MapLayout.java`, `MapCameraPlacement.java` | none |
| Power bar, acceleration and regeneration | `PowerBar.java` 868, `PowerMeter.java` 323 | none — pedal depth and power flow are both read |
| Sprint timer | `SprintRun.java` 606 and its neighbours | none |
| Charging tracker: sessions, curves, history, efficiency | `ChargeLog.java` 1636, `ChargeTracker.java` 376 | **yes** — see section 4 |
| Gear tones | `GearToneEngine.java` 176, `GearToneWave.java`, `ChimeWave.java` 40 | none |
| Blind-spot warning as a HUD glow or bar | `HudBsm.java` 400, `HudBsmFeed.java` | none — the lamps are already read |
| Turn signals as HUD looks | `HudSignalFeed.java` 156, `HudArrows.java`, `ArrowShapes.java` | none |
| HUD layout modes and the per-element switches | `HudMode.java`, `HudModes.java`, `HudLayout.java` | two switches, both already readable |
| Car readings probe: guided steps, raw capture, QR transfer | the probe behind `docs/findings/` | none |

Two of these need care because the target behaves differently from the source:

- **The turn signal does not blink.** The car holds a steady 1 for the whole time the stalk is
  active; it does not alternate with the lamp. An app that wants a blink must make its own.
  Grade: measured, Zker Hub Link findings `LT-01`, capture of 12 Nov 2026. Zeekr Shortcut already
  solves this in `telemetry/TurnSignalHold.java`; reuse it, do not port a second solution.
- **Blind spot is a two-level signal in the source and a Boolean here.** The car reports 0 off,
  1 steadily lit, 2 or more fast blinking (findings `AD-01`, measured). `MirrorLamps` collapses
  that to `Boolean`, so the "fast" level is lost. The port needs the raw level or it cannot draw
  the difference. Grade: confirmed against `telemetry/MirrorLamps.java:45-53`.

## 3. Why the port is mostly a copy

198 of the 313 source files in Zker Hub Link import no `android` class. The ones this plan needs
are almost all of them:

| Class | Lines | `import android` |
|---|---|---|
| `OsmLimits` | 871 | 0 |
| `MapGeometry` | 705 | 0 |
| `MapBackground` | 596 | 0 |
| `EditStore` | 837 | 0 |
| `Corrections` | 484 | 0 |
| `CameraEngine` | 330 | 0 |
| `CameraStore` | 268 | 0 |
| `CameraFile` | 207 | 0 |
| `CameraState` | 152 | 0 |
| `CameraData` | 160 | 1 |
| `PowerBar` | 868 | 0 |
| `PowerMeter` | 323 | 0 |
| `SprintRun` | 606 | 0 |
| `ChargeLog` | 1636 | 0 |
| `ChargeTracker` | 376 | 0 |
| `GearToneEngine` | 176 | 0 |
| `HudBsm` | 400 | 0 |
| `HudSignalFeed` | 156 | 0 |
| `MapFile` | 59 | 1 |

Only `MapFile` and `CameraData` touch Android, and both only to open a raw resource. Grade:
confirmed, counted over the source tree.

There are no fully-qualified self-references inside these files, so moving them to a new package
is a one-line change per file: the `package` declaration.

The three data assets copy as bytes:

| Asset | Bytes | Built by |
|---|---|---|
| `limits.bin` | 4,606,679 | `tools/osm-limits/build.mjs` |
| `mapbg.bin` | 130,552 | `tools/osm-limits/build-background.mjs` |
| `sg_cameras.bin` | 10,792 | `tools/speed-cameras/build.mjs` |

Grade: measured, `ls -l` on the source tree. The generators are Node and live in the source repo;
they are not copied by this plan, so the binaries are treated as inputs, not as regenerable here.
Grade of "regenerable in this repo": unknown, the generators have not been run here.

## 4. The charging read path — new ids, not a new getter

The charging tracker needs live charging voltage, current and power. The charging electrical readings
need `getCustomizeFunctionValue` in the global zone `0x80000000`; the plain function read returns
255 even while charging.

**Correction, measured `docs/port/KNOWLEDGE-DIFF.md` §1.** This section first called
`getCustomizeFunctionValue` a third getter the target had to add. It does not. The target already
resolves it — `telemetry/EcarxSource.java:483` to field `getCustomizeZoned`, the setter at `:484`,
wired at `:517-519` — and already invokes it, `getFloatZoned.invoke(function, id, zone)` inside
`CarAccess.readFloat` at `telemetry/EcarxSource.java:1504`. Its only callers today are climate:
`alarm/climate/ClimateSource.java:567`, `ClimateProbe.java:420`, `ClimateSnapshot.java:290`.

So the work is to point an existing zoned-float getter at new ids, not to build a read path. The
risk that replaces it: a getter climate already exercises can still return 255 on the ids we want for
a reason no one has seen, and that failure mode is undocumented.

| Reading | Hex id | Getter | Value seen | Grade |
|---|---|---|---|---|
| Charging voltage | `0x24140100` | customize, global zone | 246.0 V on AC | measured, findings `CH-10` |
| Charging current | `0x24140200` | customize, global zone | 29.2 A on a 32 A wallbox | measured, findings `CH-11` |
| Charging power | `0x2420C000` | customize, global zone | 7.1 kW on AC | measured, findings `CH-12` |
| Plug state | `0x24130200` | function | disconnected `…20A`, connected `…209` | measured, findings `CH-01` |
| Battery state | `0x00201500` | sensor event | charging `…502` | measured, findings `CH-04` |

Three traps recorded here so nobody rediscovers them:

- `CHARGE_FUNC_CHARGING` `0x24100100` reads 1 while parked and the car marks it "notactive".
  **Do not use it as a charging flag.** Grade: measured, findings `CH-06`.
- `SENSOR_TYPE_EV_BATTERY_LEVEL` `0x00100A00` returns 255 or 1.4E-45 on this car: no value.
  Grade: measured, findings `CH-23`.
- Battery percentage is **not settled**. `0x24120400` reads as a live percentage at 0.1 % resolution
  in one capture and as a discharge limit on others; `0x20240C00` is the only whole-percent reading
  and its identity is an inference. The two disagree on the same day. **CONFLICT, unresolved.**
  The tracker must not print a battery percentage it cannot prove.
  Grade: measured values, contested meaning, findings `CH-21` and `CH-22`.

There is no continuous current, torque, kW or regeneration-strength reading anywhere: 62
name-matched ids all read 255 or stayed constant. Absence means "not seen", not "the car lacks it".
Grade: measured, findings `DM-33`.

## 5. What the car cannot give, so the port must not promise it

- **No speed limit from the car.** The sign comes from bundled OpenStreetMap data plus position.
  The data covers Singapore and Peninsular Malaysia only. Grade: confirmed, findings
  `not-available-or-blocked.md` and the source README.
- **No "navigation is guiding" flag.** The HUD navigation mode is detected from a *preference*
  switch, `0x27030300`, not from a live flag. Grade: measured, findings `HD-11`.
- **Dynamic view is the only thing the HUD switch tells.** `0x27100900` reads 1 for Dynamic and 0
  for both Standard and Navigation. So the source's "three HUD modes" is really two detectable
  states plus one inferred. Grade: measured, findings `HD-10`.
- **No distance or road-matching code exists in the target.** Nothing computes a distance between
  two coordinates; no haversine, no `Location.distanceBetween`, no `Math.toRadians` outside audio.
  Grade: confirmed, grep over `app/src/main`. The port brings its own geometry.
- **No route is published.** Grade: confirmed, findings `navigation.md`.

## 6. Ticket plan

Each ticket is one commit, builds, and passes its own tests. Order matters: each slice is either a
dependency of the next or independent of everything after it.

| # | Ticket | Depends on | Verifiable by |
|---|---|---|---|
| 0 | Plan documents, this file and `PORT-DECISIONS.md` | — | review |
| 1 | Data assets and the speed-limit lookup: `limits.bin`, `mapbg.bin`, `OsmLimits`, the resource adapter, and a test that reads the real binary through the real resource pipeline | 0 | `./gradlew :app:testDebugUnitTest` |
| 2 | Geometry, corrections and the edits store: `MapGeometry`, `MapBackground`, `Corrections`, `EditStore`, plus their portable tests | 1 | tests |
| 3 | Speed camera data and matching: `CameraData`, `CameraFile`, `CameraStore`, `CameraState`, `CameraEngine`, plus tests | 1 | tests |
| 4 | The charging read path: point the existing `getCustomizeFunctionValue` getter (`EcarxSource.java:483`, already used by climate) at the charging ids in the global zone, and the signals they unlock | 0 | tests, then the car |
| 5 | Charging tracker: sessions, curves, history, efficiency | 4 | tests |
| 6 | Power bar: pedal depth and power flow, drawn | 0 | tests, then the car |
| 7 | Sprint timer | 0 | tests |
| 8 | Gear tones, reusing `sound/` rather than porting a second synth | 0 | tests, then the car |
| 9 | Blind-spot warning and turn signals on the HUD, reusing `TurnSignalHold` | 0 | tests, then the car |
| 10 | HUD layout modes and the per-element switches | 9 | tests, then the car |
| 11 | Map screen and the corrections UI | 2, 3 | the car |
| 12 | Speed limit sign and over-limit warning, on screen and on the HUD | 1, 2 | the car |
| 13 | Car readings probe: guided steps, raw capture, QR transfer | 4 | the car |

Tickets 6, 7, 8, 9 and 10 need no new car read and no new data. They are the cheapest way to put
working features on the car early. Tickets 11, 12 and 13 are the ones that need the device.

## 7. What this plan does not claim

- Nothing here has been run on the car. Every "measured" grade above comes from the Zker Hub Link
  findings document, which was measured on one Singapore-market 7X with a read-only probe.
- The binaries are inputs. Whether the generators reproduce them in this repo is unknown.
- The UI strategy is a decision, not a fact. See `PORT-DECISIONS.md`.

## 8. What the wiring pass measured

Recorded here because each of these was a guess until it was read off the build.

**The copy is faithful.** 350 files compared against the source: **348 are byte-identical** after one
rewrite, the package name. Two files differ, by three lines between them, and all three are the same
change — the source resolves its map resources by name at runtime, this project compiles resources, so
three call sites go through `MapData` instead. Grade: measured, a file-by-file diff.

**Six resources are read by name at runtime and compile clean while missing.** This is the dangerous
kind of absent: `getResources().getIdentifier(...)` returns 0, the code carries on, and the feature is
simply blank on the car. Nothing in the build says a word.

| Resource | Read at | Size |
|---|---|---|
| `sg_cameras.bin` | `CameraData.java:25` | 10,792 B |
| `changelog` (`changelog.txt`) | `Changelog.java:45` | 68,456 B |
| `charge_share_url` | `ChargeActivity.java:225` | 52 B |
| `titillium_web_700_digits.ttf` | `SprintFont.java:41`, via `Theme.SPRINT_B3_RAW` | 2,740 B |
| `ofl.txt` | the font's licence, not read at runtime | 4,430 B |
| `hud_zeekr7x_rear.png` | `HudView.java:114`, via `Theme.HUD_CAR_ICON_RES` | 12,078 B |

All six now ship. Grade: measured, `unzip -l` on the built APK.

**The port was unreachable until the manifest named it.** Zero of the 351 files appeared in it. Now
11 components are declared and the built APK carries all 11, with `SpeedLimitActivity` as a second
launcher icon. Grade: measured, `aapt2 dump xmltree` and `aapt2 dump badging` on `app-debug.apk`.

**Two authority-shaped traps.** The host already owns `<applicationId>.fileprovider`, and two providers
may not share an authority, so the ported provider is `<applicationId>.companion.fileprovider` and
`UpdateInstallGuide.PROVIDER_SUFFIX` was changed to match. And the source's `Application` class cannot
be declared because the host has one; `ProbeApp.attachTo(Context)` is now the one door, and
`CarSensors.attach` stays package-private so the readings package keeps its privacy.

**What the source's test suite actually is.** Not a behaviour suite you can drop into JUnit. It is a
**177-case dispatcher** (`readings/ProbeTests.java:53-294`, hardcoded `run("<name>", body)` calls, no
reflection, no framework, `System.exit` at the end) that asserts on the source repository's own layout:
**72** test files read application source text, **20** read `app/test/*.txt`, and it opens
`app/AndroidManifest.xml`, `app/build.sh` and `app/build/classes`. Of those, only the cases that read
`app/res/raw/*.bin` — which this project now has — and the pure-logic cases survive the move. Expect
exclusions, and expect the exclusion list to be the honest measure of how much of the source suite is
about the source repository rather than about the car.

## 9. Where the port guessed and this car has already measured

The port was written for one Singapore-market 7X. Where this project measured the same thing, the
port's number is a guess and this project's is a measurement. Two found so far; both are in ticket 9's
area, and both are cheap.

**The HUD arrow blinked at the wrong rate.** `HudSignalFeed` synthesises the blink, because the car's
turn-signal value holds a steady 1 for the whole stalk and does not blink. It used
`HUD_SIGNAL_BLINK_HALF_MS = 333`, a 666 ms period. This car's indicator blinks at about **730 ms**
(`telemetry/TurnSignalHold.java:13`, measured here). At 333 the arrow runs about **9% fast**, and after
ten cycles it is more than half a cycle out of step with the real indicator. Changed to **365**.
Grade: 730 ms measured on this car; 333 single-source from the port.

**A better fix exists and is not taken yet.** This project already reads `INDICATOR_DISPLAY`
`0x2A091400` at `Trust.CONFIRMED` (`telemetry/Signal.java:66`), and that signal **follows the car's
real blink phase** — left 0/1, right 0/2, hazards 0/3. The port reads the signal that does not blink.
Reading `0x2A091400` would make the HUD arrow mirror the car instead of estimating it. Until then the
rate has to at least agree. Grade: measured, this project's own telemetry.

**A third, and it is a behaviour question rather than a number.** `HUD_SIGNAL_HOLD_MS = 1000` means
the arrow stays **solid for the first second** of every activation and only then starts blinking. On a
car whose value never blinks, that is one second of the HUD disagreeing with the indicator at the start
of every turn. Whether the hold is right on this car is **unknown** and needs the device.
