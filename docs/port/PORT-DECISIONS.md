# Port decisions

One decision is open. The rest are settled and written with what they cost.

## D1 — open: which UI idiom the ported features use

**The question.** Zker Hub Link draws every screen in code: no XML layouts, a custom widget kit
(`Ui.java`, `Theme.java`, card and row builders). Zeekr Shortcut uses 53 XML layouts, a
PreferenceScreen settings tree, and AndroidX appcompat and material. The port has to pick one.

**Option A — copy the source UI kit as well.** Bring `Ui`, `Theme` and the card/row builders across
as a second idiom inside the app, and mount the ported screens as their own activities.

- Cost: the app carries two UI idioms and two settings systems. The ported screens will not inherit
  Zeekr Shortcut's theme, its day-night handling, or its three-language string tables; every new
  string has to be added to `res/values`, `res/values-zh` and `res/values-ms` by hand, and the
  source's own English strings have to be translated rather than reused.
- Cost: two ways to do the same thing confuse the next reader, and every upstream merge into
  Zeekr Shortcut gets harder because the ported tree is a parallel structure.
- Saves: the drawing work is done. The screens appear working much sooner.

**Option B — port the logic and data, rebuild every screen in Zeekr Shortcut's idiom.**

- Cost: every screen is redrawn. The six or so new screens become XML layouts plus PreferenceScreen
  sections, and the drawn pieces — the speed sign, the camera badge, the power bar, the sprint pod,
  the HUD elements — still have to be custom Canvas code, because Zeekr Shortcut has no equivalent
  to draw with. So the work is not "less drawing", it is "the same drawing plus a layout rewrite".
- Cost: the largest ticket count of the three, and the one most likely to stall before anything
  reaches the car.
- Saves: one idiom, native settings, native i18n, and the cleanest upstream story.

**Option C — hybrid (recommended).** Copy the logic and the data verbatim. Keep the source's Canvas
drawing for the pieces that must be drawn. Add settings as Zeekr Shortcut preference rows, and add
new screens as XML layouts that host the ported views.

- Cost: a third way of doing things still has to be maintained — ported views hosted in native
  layouts — and the boundary between "ported" and "native" has to be kept visible in the tree or it
  rots.
- Cost: the i18n problem from option A remains for the ported views' own labels.
- Saves: the tested logic and the tested drawing, without rewriting either, and the features still
  look like Zeekr Shortcut where it matters.

**Recommendation: C.** It is the only option that keeps both halves of work already done, and the
half that is already tested is the half that is hardest to redo.

**Status: proposed, not decided.** Nothing in ticket 1 or beyond depends on this answer; the data,
the geometry and the logic are needed under all three options. The answer changes tickets 6 through
13, which is where the drawing is.

## D2 — settled: the ported code lives in one new package

`com.kooo.evcam.companion`. Nothing is merged into the existing `telemetry`, `ui` or `settings`
packages.

- Cost: the ported code cannot simply call into the existing packages without a visible dependency,
  so anything it needs from them gets a small adapter. That is deliberate.
- Cost: two packages will hold similar things, for example two drawing helpers, until D1 is settled.
- Saves: the boundary between ported and native stays visible in the tree, which is what makes the
  eventual upstream review possible. A reviewer can read one package and see the whole port.

## D3 — settled: copy verbatim, change only the package line

There are no fully-qualified self-references inside the files this plan copies, so a move to a new
package is a one-line change per file. Grade: confirmed, counted over the source tree.

- Cost: verbatim copies inherit the source's style, including its comment language and its naming.
  Zeekr Shortcut's comments are Chinese; the ported ones will be English. Both stay.
- Cost: a verbatim copy also inherits any bug in it. That is accepted: the source has 232 test files
  behind it and the target has its own gates.
- Saves: no re-derivation, and the ability to diff against the source later when upstream changes.

## D4 — settled: the binaries are inputs, not regenerable here

`limits.bin` 4,606,679 bytes, `mapbg.bin` 130,552 bytes, `sg_cameras.bin` 10,792 bytes are copied as
bytes. The generators are Node scripts in the source repo (`tools/osm-limits/`, `tools/speed-cameras/`)
and have not been run in this repo.

- Grade of "the generators reproduce these binaries here": **unknown**.
- Cost: if the data ever needs correcting beyond the in-app corrections store, the generators have to
  be brought across too, and that is a separate ticket nobody has written yet.
- Cost: 4.7 MB of binary in a Git repository that is otherwise source only. Accepted, because the
  speed limit sign cannot work without it and the alternative is a network dependency the source
  deliberately does not have.

## D5 — settled: do not port what already exists

The updater, the boot start, the blind-spot lamp read, the turn-signal hold, the QR send-to-phone,
the settings tree and the sound synthesis all exist in the target. Porting a second copy of any of
them would create two implementations that drift.

- Cost: the ported features have to be adapted to the target's APIs instead of dropping in. That is
  the real work of this port, and it is not optional.
- Cost: where the target's version is worse for this purpose — `MirrorLamps` collapses the car's
  three-level blind-spot signal to a Boolean — the target has to change, not be bypassed.

## D6 — reopened: no battery percentage until CH-21 is settled

The charging tracker will show plug state, battery state, voltage, current, power, peak and energy.
It will **not** print a battery percentage, because the two candidate readings disagree on the same
day and neither is proven. Grade: measured values, contested meaning, findings `CH-21` and `CH-22`.

**Reopened, measured `docs/port/KNOWLEDGE-DIFF.md` §4.1.** This decision assumed the findings corpus
was the better dataset. It is not. This project already reads a battery figure on this car, graded
`Trust.CONFIRMED`: `telemetry/Signal.java:131` `BATTERY` = `0x00404000`, `Format.PERCENT_RAW`, and
`RANGE` = `0x00100800` at `:132`. The corpus marks both ids **absent from its own readable set**
(`CH-31`, community grade). The `CH-21`/`CH-22` CONFLICT is therefore between two candidates from a
probe that could read neither of what this project reads.

Grade of "the percentage is settled": **unknown**, not "unresolved". Next step is one reading on
this car, not more documentation.

- Cost: the tracker is less impressive than the source's, which shows a percentage.
- Cost: when the conflict is resolved, a ticket has to be written to add it back.
- Saves: printing a number that is wrong one day in three.
- Cost of keeping it as written: it withholds a number this project already publishes elsewhere.

## D7 — open: two read paths now exist for the same nine ids

`ChargingReads.java` (new, ticket 4) is not the first code in this tree that reads the charging ids.
`ChargeReader.java:26-40`, already ported, declares all of them as constants and reads seven of them
through `readings/CarSensors`:

| Constant | Id |
|---|---|
| `PLUG_AC` / `PLUG_DC` | `0x24130101` / `0x24130102` |
| `BATTERY_STATE` | `0x00201500` |
| `CHARGE_STATUS` | `0x24205000` |
| `SOC_RAW` | `0x20240C00` |
| `BATTERY_LEVEL` | `0x00100A00` |
| `CHARGING_SOC` | `0x24100200` |
| `ENERGY` | `0x24140500` |
| `VOLTS` / `AMPS` / `KW` | `0x24140100` / `0x24140200` / `0x2420C000` |
| `LIVE_SOC` | `0x24120400` |

`ChargeReader` carries no grades, no units and no trap encoding. `ChargingReads` carries all three.
D5 says do not build a second implementation, and this is one.

Three ways out, none taken yet:

- Make `ChargingReads` the only door and have `ChargeReader` delegate. Cleanest, and it is what D5
  wants. Cost: it touches the ported tracker before ticket 5 has been built or run.
- Keep both and state which is authoritative per feature. Cheapest today. Cost: two files drift, and
  the drift is invisible until one of them is wrong on the car.
- Fold the grades into `ChargeReader` and delete `ChargingReads`. Cost: the traps and the withheld
  percentage lose their tests, which live in the new file.

Grade: measured, both files read. Decision owed before ticket 5.

## D8 — open: two conventions for "no reading", and they disagree

`ChargeMath.clean` (`ChargeMath.java:43-58`) maps `255`, `NaN`, infinity and **any negative** to
`NaN`, using `Theme.CHARGE_NO_READING = 255` (`Theme.java:3564`). `Signal.floatOrNull`
(`telemetry/Signal.java:435`) treats `255` and `-65535` as no data but **keeps** a small negative such
as `-0.011`.

Those disagree on a real case. Charging current can carry a sign, so `-0.011 A` is a reading, not a
failure, and `ChargeMath.clean` throws it away. `ChargingReads` reuses Signal's rule.

Two conventions in one package will drift, and the drift shows up as a charging screen that says "—"
for a value the car actually sent. Grade: measured, both read.

- Cost of changing `ChargeMath.clean`: it is ported code, so the "348 of 350 identical" measurement
  in `PORT-PLAN.md` §8 gains a file, and the change has to be written down.
- Cost of leaving it: a negative current reads as no current.

## D6 amended — the ported tracker already prints a percentage

D6 says the tracker prints no battery percentage. It does not, in `ChargingReads`. But `ChargeReader`
reads `LIVE_SOC = 0x24120400` (`ChargeReader.java:37`), `ChargeLog` stores it
(`ChargeLog.java:319,327`), and `ChargeFace` derives a time-to-limit from it
(`ChargeFace.java:145-183`). So the unproven id already drives a number the user sees, in code this
project shipped before the decision was written.

`ChargingReads` takes the stricter reading and withholds both candidates. The conflict is now between
**one file that obeys D6 and one that does not**, not between two ideas. Grade: measured, both read.

This does not settle D6. It means D6 is enforced in one place and broken in another, and whoever
resolves `CH-21`/`CH-22` has to fix both.
