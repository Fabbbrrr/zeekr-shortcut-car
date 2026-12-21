# What reading the zekr-hub-link findings added over what Zeekr Shortcut already knew

Question asked: reading `zker-hub-link`'s `docs/findings/` corpus, what do we learn that this
project does not already have?

Answer, measured: **the delta is nine signal ids and one behavioural encoding. Everything else in
that corpus, this project already knows — and on several points knows it better.**

Method: six read-only workers. Three read the findings corpus and the fork's docs. Three read this
tree (`app/src`, `docs/`, `CHANGELOG.md`, `README.md`), ignoring `com/kooo/evcam/companion/`, which
is the recent copy and not this app's own knowledge. Every absence claim below is a whole-tree grep
over `app/src`, `app/src/test`, `docs`, `CHANGELOG.md` and `README.md`, excluding `companion/` and
`build/`, and including decimal forms of each hex id.

Grade vocabulary as in `PORT-PLAN.md`: **confirmed** (two independent sources), **measured** (read
off the running thing), **single-source**, **unknown**. `unknown` is a legal grade.

---

## 1. The one correction to this plan

`PORT-PLAN.md` §4 calls `getCustomizeFunctionValue` "a **third** getter" the charging tracker needs
to add. That overstates it. **The getter is already resolved, wired and invoked in this project.**

| Fact | Where | Grade |
|---|---|---|
| `getCustomizeFunctionValue(int,int)` is resolved to field `getCustomizeZoned` | `telemetry/EcarxSource.java:483` | measured, read off the file |
| `setCustomizeFunctionValue(int,int,float)` likewise, `setCustomizeZoned` | `telemetry/EcarxSource.java:484` | measured |
| Both wired into `Access` | `telemetry/EcarxSource.java:517-519` | measured |
| Invoked as `getFloatZoned.invoke(function, id, zone)` inside `CarAccess.readFloat` | `telemetry/EcarxSource.java:1499-1509`, call at `:1504` | measured |
| Its only callers are **climate** | `alarm/climate/ClimateSource.java:567`, `alarm/climate/ClimateProbe.java:420`, `alarm/climate/ClimateSnapshot.java:290` | measured |

So ticket 4 is not plumbing. It is **pointing an existing zoned-float getter at new ids, in the
global zone `0x80000000`**. The plan's §4 wording and the ticket-4 row are corrected to say so.

This matters because the plan under-ticketed the risk: a getter that is already exercised by climate
is a getter whose failure mode is already known, and a getter wired but never exercised on the ids
we want can still return 255 for a reason no one has seen.

## 2. What the findings corpus adds — ids this project does not have

Every id below: **0 files** outside `com/kooo/evcam/companion/`. All nine are measured values from
the findings corpus, single-source there, not yet reproduced on this project's car.

| Reading | Hex id | Value seen | Findings row | Status here |
|---|---|---|---|---|
| Charging voltage | `0x24140100` | 246.0 V on AC | `CH-10` | absent |
| Charging current | `0x24140200` | 29.2 A on a 32 A wallbox | `CH-11` | absent |
| Charging power | `0x2420C000` | 7.1 kW on AC | `CH-12` | absent |
| Plug state | `0x24130200` | `…20A` disconnected, `…209` connected | `CH-01` | absent |
| Battery state | `0x00201500` | charging `…502` | `CH-04` | absent |
| Charge/discharge status | `0x24205000` | not recorded | `CH-05` | absent |
| Trip computer | `0x7040`, `0x7009` | via the Zeekr settings property | — | absent |
| Second vehicle speed | `0x20220600` | not recorded | `DM-05` | absent |
| Battery percentage candidates | `0x24120400`, `0x20240C00`, `0x00100A00` | see §4 | `CH-21`/`CH-22`/`CH-23` | all three absent |

Nearest charge-named code in this project, **none of which is an electrical reading**:

- `telemetry/Signal.java:105` `CHARGE_PORT` = `0x21020500`, `Kind.FUNCTION`, `Format.DOOR` — the lid.
- `button/ButtonAction.java:206` `BCM_FUNC_CHARGING_CAP` and `:214` `CHARGE_FUNC_CHARGING_LIGHT_SWITCH`
  — switches, resolved by constant name, no hex id anywhere in this tree.

## 3. What it adds — two behavioural facts, one of which contradicts this project

**3.1 The blind-spot level survives. This project throws it away.**

The car's raw mirror-lamp value is three-level: `0` off, `1` steadily lit, `2` or more fast blinking
(`PORT-PLAN.md:58`, from findings `AD-01`, measured there). This project reads the same id and the
same zones and then collapses it:

- `telemetry/MirrorLamps.java:47` — `return ((Number) value).intValue() != 0;` returns a `Boolean`.
- `docs/ui-spec.md:515` — the project's own stated belief: mirror lamp reads give only lit/unlit and
  the app **cannot** read whether the lamp blinks.

That belief is **untested, and probably wrong**. The raw value carries the level; the app discards it
one line later. `PORT-DECISIONS.md` D5 already settled that where the target is worse for this
purpose the target changes, so this is a target change, not a bypass: ticket 9 needs the raw level,
and `docs/ui-spec.md:515` needs correcting with it.

Also `telemetry/MirrorLampSource.java:39-40` records a **third** blind-spot area of unknown meaning,
currently unused. Grade: single-source, unverified.

**3.2 Three dead ends recorded here for the first time.**

- `CHARGE_FUNC_CHARGING` `0x24100100` reads 1 while parked and the car marks it `notactive`.
  It is **not** a charging flag. Grade: measured, findings `CH-06`.
- `SENSOR_TYPE_EV_BATTERY_LEVEL` `0x00100A00` returns 255 or 1.4E-45 — no value at all.
  Grade: measured, findings `CH-23`.
- The sweep count: **62** name-matched ids for current, torque, kW or regeneration strength all read
  255 or stayed constant. Grade: measured, findings `DM-33`. Absence means "not seen", not "lacks it".

## 4. Where this project knows MORE, and the plan has to account for it

The findings corpus is not simply the richer dataset. On four points this tree is ahead.

**4.1 Battery percentage: the conflict is inside the weaker dataset.**

The plan's D6 withholds a battery percentage until `CH-21`/`CH-22` settle. But this project already
reads a battery figure on the same car model, graded `Trust.CONFIRMED`:

- `telemetry/Signal.java:131` `BATTERY` = `0x00404000`, `Kind.SENSOR_VALUE`, `Format.PERCENT_RAW`.
- `telemetry/Signal.java:132` `RANGE` = `0x00100800`, `Format.KM`.

The findings corpus marks both ids **absent from its own readable set** (`CH-31`, community grade).
So the `CH-21`/`CH-22` CONFLICT is a conflict between two candidates from a probe that could read
neither of what this project reads. **D6 may be unnecessary; it is now `unknown`, not `unresolved`.**
Next step is one reading on the car, not more documentation.

**4.2 Turn signals: this project has the blink; the corpus does not.**

The corpus says the car holds a steady 1 for the whole stalk and any blink is app-made. This project
knows both halves of that and more:

- `telemetry/Signal.java:64`, `:236-237` — `INDICATOR` `0x2A091500` does **not** blink: 0 off, 1 left,
  2 right, 3 hazards. Measured, lab.
- `telemetry/Signal.java:65-66` — `INDICATOR_DISPLAY` `0x2A091400` **does** follow the blink:
  left 0/1, right 0/2, hazards 0/3. Measured, lab.
- Measured blink period ~730 ms; a 1500 ms hold is already implemented in
  `telemetry/TurnSignalHold.java`.

`0x2A091400` appears nowhere in the findings corpus. Ticket 9 should read `0x2A091400` for the blink
phase rather than synthesising it, and reuse `TurnSignalHold`.

**4.3 Provenance: this project's grades are stronger.**

This project's comments carry lab versions and owner dates — `Lab 0.19.0`, `2026-10-20`, `n=1`
(`telemetry/Signal.java:108-111`). The corpus carries a three-way label but almost no provenance.
Where both record the same claim, **prefer this project's line**.

**4.4 The real signal catalogue is not in this repo.**

`telemetry/Signal.java` is 68 entries / **82** unique ids — the largest table here by a wide margin
(the next is `PORT-PLAN.md` with 12, then `telemetry/DarkScreenProbes.java:44-51` with 6). But the
authority it cites is an **external repo, `zeekr-shortcut-lab`**, and none of those files exist here:

- `docs/tables/catalog.tsv` — cited at `telemetry/CarNames.java:17`
- `docs/signals.md` — cited at `telemetry/Signal.java:17` as the single authority for ids
- `docs/findings.md` and `docs/reports/2026-09-28-sweep-0.4.0.txt` — cited at `DarkScreenProbes.java:21-22`

So this project's true knowledge base is larger than this tree, and it lives outside it. Grade:
confirmed by grep, the files are absent; their contents are **unknown** to this repo. **Any port claim
of the form "the target does not know X" is only true of the target's repo, not of the target.**

## 5. What neither corpus has

Both projects independently recorded the same three absences, which is the strongest agreement in
either direction:

- **No road speed limit** from the car. Grade: confirmed, two independent projects.
- **No "navigation is guiding" flag**; HUD navigation is inferred from the preference `0x27030300`.
  Grade: measured, findings `HD-11`.
- **No route published.** Grade: measured.

## 6. Net

| | Count |
|---|---|
| Signal ids the findings corpus adds | 9 (+2 trip-computer variants) |
| Behavioural facts it adds | 2 (blind-spot level; three dead ends) |
| Points where this tree is ahead | 4 |
| Claims it overturns in this plan | 1 (§4's "third getter"; D6's "unresolved") |

The port is worth doing. The knowledge argument for it is **narrower than the plan assumed** and
**cheaper to absorb than the plan assumed**: nine ids through a getter that already runs, and one
line in `MirrorLamps.java` to stop discarding a value the car already sends.
