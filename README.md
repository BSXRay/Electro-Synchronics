# Electro Synchronics
<img width="250" height="250" alt="electrosynchronics" src="https://github.com/user-attachments/assets/e4324a95-4d7f-4b55-a7a7-6f8a33bfa05c" />

A NeoForge mod for Minecraft 1.21.1 that adds grid-control hardware to
Create: Electro Energetics (CEE):
a **smart three-phase alternator** with a breaker, grid sync and protection, two **rectifiers**,
a script-driven **synchroscope** and **frequency meter**, and a **Lua API (`ces`)** for the CEE Electric Computer, so you can run a whole power plant from a script.

## Features

### Smart Three Phase Alternator Brushes
Works like CEE's three-phase alternator brushes (same rotors, same generator physics), plus:

- **Grid side behind a breaker.** L1/L2/L3 are the grid side. By default the breaker is open and the pins are dead.
- **DATA pin.** A fifth pin behind neutral. Connect it to a computer pin with a peripheral (data) cable. Alternators can be **daisy-chained** DATA to DATA, and indicator bulbs on the cable blink on every call.
- **ID with a name tag.** Right-click with a renamed name tag to give the alternator an ID. The tag is not used up, and the ID shows in the goggles.
- **Sync (PLL).** Once sync is on, the alternator measures the grid's phase **and** frequency from all three phases every micro tick, and binds its own rotor to them. The grid itself is only measured, never changed, so this works on any CEE grid, vanilla generators included. After closing the breaker, load sharing and fault currents are plain CEE physics.
  - Only parallel generators with the same voltage. As in vanilla CEE, unequal voltages cause circulating current.
  - At 8 micro ticks the lock works up to about 80 Hz.
- **Protection** (all inside the mod, independent of any script):
  - **Overcurrent trip** with a delay, so the inrush of a new load does not trip. The trip is latched until it is reset.
  - **Loss of drive.** When the rotation is gone, the breaker opens before the dead winding can short the grid.
  - **Low EMF / stopped / frequency collapse** also open the breaker automatically.
  - **Watchdog** (`ces.setWatchdog`): when the computer goes silent, the breaker opens. No grid runs unmonitored.

### Synchroscope / Frequency Meter
Edited versions of CEE's meters with a single **DATA** pin on top. They measure nothing themselves; they show what a script writes to them over the data cable (`ces.setSynchroscope` / `ces.setFrequency`), so they can sit anywhere in the DATA daisy chain. Give them an ID with a renamed name tag, as with the alternator. The goggles show the ID, the values and how old the last update is.

### CEE Three Phase Rectifier / CEE Grid-Coupling Rectifier
Three-phase AC (CEE) to DC. The grid-coupling version outputs DC on Power Grid terminals.
The panel shows AC IN (line to line, switching to kV above 9999 V), DC OUT and load. Turn the front knob to set the output voltage.
Pins: L1/L2/L3 on top, DC- and DC+ below. No neutral and no DATA pin.
If the AC input is lost or leaves its voltage band (e.g. the grid is down after a server reboot), the rectifier switches off and shows **NO AC**. Once all three phases are back in range for 2 s, it switches back on by itself. An overload trip (50 kW) stays latched (**TRIPPED**) until you switch it on again.

## Recipes

All shaped, `_` = empty.

| Item | Pattern | Key |
|---|---|---|
| Smart Three Phase Alternator Brushes | `B` / `A` | A = CEE alternator brushes, B = precision mechanism |
| CEE Three Phase Rectifier | `_A_` / `DCD` / `_B_` | A = triple connector, B = double connector, C = transformer, D = diode |
| CEE Grid-Coupling Rectifier | `_A_` / `DCD` / `_B_` | as above, but B = Power Grid wire connector |

The synchroscope and the frequency meter have no recipe yet (creative tab only).

## Requirements

| Mod | Version |
|---|---|
| NeoForge | 21.1.235+ |
| Create | 6.0.10 |
| Create: Electro Energetics | 1.2.0 |
| Power Grid 0.6.0+ | optional: without it the game starts without the grid-coupling rectifier (block, item and recipe) |
| CC: Tweaked + CC CEE addon (`computercraft_cee_addon`) | optional, for the `ces` Lua API |

## `ces` Lua API

The API is available on **CEE Electric Computers**. Every function takes the computer **pin** (1..9) where the data cable starts, and the alternator **ID**.
Every call runs on the main thread and costs about one tick, so use `getAll` for polling.

| Function | Returns | What it does |
|---|---|---|
| `ces.getID(pin)` | `id, ...` or `nil` | IDs of all smart alternators reachable on the pin (daisy chain included) |
| `ces.getAll(pin)` | `{ [id] = status, ... }` | Status table of **every** alternator on the pin, in one call |
| `ces.getStatus(pin, id)` | `status` | Status table of one alternator (see below) |
| `ces.getCurrent(pin, id)` | `l1, l2, l3` | RMS current through the breaker, A |
| `ces.getAlternatorVoltage(pin, id)` | `l1, l2, l3` | Generator side voltage L-N, V RMS |
| `ces.getGridVoltage(pin, id)` | `l1, l2, l3` | Grid side (pins L1..L3) voltage L-N, V RMS |
| `ces.getPower(pin, id)` | `total, p1, p2, p3` | Active power into the grid, W (signed) |
| `ces.getFreq(pin, id)` | `hz` | Generator frequency |
| `ces.getPhase(pin, id)` | `deg` | Rotor angle of L1, 0..360 |
| `ces.getPhaseOffset(pin, id)` | `deg` or `nil` | Generator L1 vs grid L1, -180..180 (0 while sync is locked, `nil` without grid) |
| `ces.sync(pin, id)` | `true` | Start sync: lock the rotor to the grid (stays on until cancelled) |
| `ces.cancelSync(pin, id)` | `true` | Stop sync |
| `ces.isSyncing(pin, id)` | `bool` | Is sync on? |
| `ces.setBreaker(pin, id, closed)` | `bool` | Close (`true`) or open (`false`) the breaker. Returns `false` while tripped |
| `ces.getBreaker(pin, id)` | `bool` | Is the breaker closed? |
| `ces.setTripCurrent(pin, id, amps [, delay])` | `true` | Overcurrent trip per phase in A RMS (`0` = off). Trips after `delay` s above the level (default 1, `0` = instant) |
| `ces.isTripped(pin, id)` | `bool, reason` | Latched trip state |
| `ces.resetTrip(pin, id)` | `true` | Clear a trip (the breaker stays open) |
| `ces.setWatchdog(pin, id, seconds)` | `true` | Fail safe: if no `ces` call reaches the alternator for that long (computer off, script stopped, chunk unloaded), the mod opens the breaker (`openReason = "watchdog"`). `0` = off. Every call resets it |
| `ces.getMeterID(pin)` | `id, kind, ...` or `nil` | Synchroscopes / frequency meters with an ID on the pin (`kind` = `"synchroscope"` / `"frequency_meter"`) |
| `ces.setFrequency(pin, id, hz)` | `true` | Frequency meter shows exactly this value |
| `ces.setSynchroscope(pin, id, offset [, angle [, hz [, tick]]])` | `true` | Synchroscope needle = `offset` in deg (as `getPhaseOffset`). `angle`, `hz` and `tick` show in the goggles |
| `ces.clearMeter(pin, id [, kind])` | `true` | Meter back to "no data". `kind` (`"synchroscope"` / `"frequency_meter"`) picks one; without it all meters with that ID are cleared. A synchroscope and a frequency meter may share an ID |
| `ces.getGridAngle(pin, id)` | `angle, hz, tick` or `nil` | Grid L1 angle (deg) measured at the start of game tick `tick`, and the grid frequency |
| `ces.setClock(pin, id, angle, hz [, tick])` | `true` | Fix the rotor to a clock: EMF L1 angle = `angle + 360 * hz * (t - tick) / 20` at game tick `t` (`tick` defaults to now). No own rotor dynamics, turns sync off. Generators with the same clock never drift apart |
| `ces.releaseClock(pin, id)` | `true` | Rotor runs free again (CEE physics / sync) |
| `ces.getClock(pin, id)` | `angle, hz, tick` or `nil` | The clock, `nil` when not locked |
| `ces.getTime()` | `tick` | Current game tick (time base of the clock) |
| `ces.setVoltage(pin, id, volts)` | `true` | EMF in V RMS L-N instead of CEE's value from the rotor stress. `nil` = CEE again. Power stays limited by the stress |

**Status table** (`getStatus` / `getAll`):

```lua
{
  id = "A",
  current = {l1, l2, l3},  voltage = {l1, l2, l3},  grid = {l1, l2, l3},
  power = 12345, phasePower = {p1, p2, p3},
  freq = 40.0, phase = 123.4, offset = 0.0,     -- offset is nil without grid
  breaker = true, sync = true,
  tripped = false, tripReason = "", tripCurrent = 60, tripDelay = 1.0,
  openReason = "drive lost",                    -- why the mod opened the breaker by itself last time
  watchdog = 5,                                 -- ces.setWatchdog seconds (0 = off)
  energy = 85.0, capacity = 4096,               -- CEE winding energy buffer in % (near 0 = overloaded), stress per tick
  emf = 230.0, clock = true, voltageSet = 230,  -- EMF V RMS, clock locked, ces.setVoltage value (nil = CEE)
  gridAngle = 123.4, gridTime = 50000,          -- last ces.getGridAngle values (nil without grid)
}
```

### Example: one clock for the whole grid

```lua
local PIN = 2
ces.setBreaker(PIN, "A", true)                       -- A starts the grid
sleep(1)
local angle, hz, tick = ces.getGridAngle(PIN, "A")   -- read the grid once
for _, id in ipairs({ "A", "B", "C" }) do
  ces.setClock(PIN, id, angle, hz, tick)             -- same clock everywhere, no drift possible
end
ces.setBreaker(PIN, "B", true)
ces.setBreaker(PIN, "C", true)
```

### Example: PLL sync

```lua
local PIN = 2
ces.setBreaker(PIN, "A", true)          -- A starts the grid
ces.sync(PIN, "B")                       -- B locks onto it
repeat sleep(0.5) until ces.getPhaseOffset(PIN, "B") == 0
ces.setBreaker(PIN, "B", true)           -- B joins, sync stays on
```

## Lua scripts (`cc/`)

- **`grid.lua`** is a grid manager. Set the pin, the generators, and the trip current and delay at the top. It then:
  - nothing connects by itself. On a dead grid the **first clicked** generator black-starts it and becomes **MASTER** (the clock source). All others wait for its clock and join **LOCKED**. `START_MASTER` (default `nil`) can limit the black start to one generator
  - with `CLOCK = true` (default) it reads the grid angle once, caches it as a clock and puts every online generator on it (label **LOCKED**). With `CLOCK = false` it uses the PLL sync and one free **MASTER**
  - `WATCHDOG` (default 5 s): if the PC turns off or the script stops, every generator goes off the grid
  - resume (`AUTO_RESUME = true`): every click saves which generators are on and who is MASTER in `STATE_FILE` (`grid.state`). After a restart (startup script, server reboot) only those come back. After `RESUME_DELAY` (3 s), if the grid is dead, the saved MASTER black-starts it and the others sync to it. If the MASTER does not run, another saved generator black-starts instead. An orange **RESUME** badge in the header shows while this runs. A click on a waiting generator cancels its resume
  - generators are listed as blocks: `{ id = "A", freq = "FA", scope = "SA" }`. `freq` / `scope` are optional meter IDs that show this generator's Hz and its offset to the grid. `GRID_FREQ_METER` shows the grid Hz; `SYNCHROSCOPE` is a shared synchroscope for the last clicked generator. A meter is only written when its value changes, or once a second
  - `VOLTAGE` sets the same EMF on every generator (`nil` = CEE value)
  - click a box (or press `O` for all) to sync and connect a generator, click again to take it off
  - in PLL mode it keeps one **MASTER**; if the master drops out, the next online generator takes over
  - shows one info box per generator, with any number of generators across pages
  - press `R` to reset trips
- **`cestest.lua`** shows every value of one alternator. `B` toggles the breaker, `S` toggles sync.
- **`synctest.lua`** is a minimal example: A on the grid, B synced and connected.

## Building

1. JDK 21.
2. Optional: put the CC CEE addon jar (`computercraft_cee_addon-*.jar`) into `libs/`. It is not on any maven and is not redistributed here. CC: Tweaked is pulled from Modrinth.
3. `./gradlew build` (Windows: `gradlew.bat build`). The jar ends up in `build/libs/`.

Without the addon jar the build uses the compile-only API stubs in `src/stubs/java`. GitHub Actions builds every push this way. Pushing a tag `v*` publishes a release with the jar and `grid.lua`.

## License

[MIT](LICENSE) © Yumii.

Third-party code:
- The alternator backend (`VirtualRotor`, the winding / generator logic) and the synchroscope / frequency meter (edited) are ported from
  [Create: Electro Energetics](https://github.com/george8188625/Create-Electro-Energetics) by George VI. MIT License, Copyright (c) 2025 George VI. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
- The rectifier models (CEE Three Phase Rectifier, CEE Grid-Coupling Rectifier) are from
  [CIO Interoperable](https://github.com/KingSpios/cio_interoperable) by KingSpios, edited by me. MIT License, Copyright (c) 2026 KingSpios. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
- The NeoForge MDK template files are under their own MIT license, see [TEMPLATE_LICENSE.txt](TEMPLATE_LICENSE.txt).

## AI disclosure

This mod was written with the help of AI (Claude by Anthropic): code, Lua scripts and this README.
Design decisions and all in-game testing were done by me.
