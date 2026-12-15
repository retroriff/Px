# Pattern Internals

Deep technical reference for Px pattern system architecture. This document explains **concepts and design decisions** rather than code details - read the actual source files for implementation specifics.

## Pattern Data Structure

### Core Concept

Patterns are SuperCollider Event dictionaries stored in `Px.last[id]`. Each pattern is a key-value dictionary containing:
- **Identity** - id, drumMachine, instrument
- **Audio parameters** - amp, dur, pan, octave, degree, scale
- **Rhythm** - beat, beatSet, fill, weight, euclid, rest, repeat, human
- **Effects** - fx, fade, chop, reverb
- **Inline effect arguments** - Every Number effect method in `Classes/PxFx.sc` accepts a scalar mix, positional arguments, or one array starting with the mix in Fx parameter order. `Number.prFx` expands the array before detecting a Pattern mix and enqueuing the effect. Omitted trailing parameters use Fx defaults. Only the mix accepts a Pattern; remaining values use the corresponding Fx parameter types. `pan:` and the `fx:` selector retain their own array meanings.
- **Live slider values** - `value.slider(min, max)` creates a `PxSlider` whose pattern stream reads its current number on each event. Fx retains the slider's identity and updates matching controls on the effect proxies as the slider moves. Replacing or clearing an effect drops its binding.
- **Effect selection** - `fxSelect` stores the pattern of Fx effect names and is removed before Pbind creation. `fxMix` remains a callback that advances the selector and any pattern-driven effect mix streams once per event. The selector's candidate names are read through `Pn` and `Ptrace` wrappers, so `pshufn.trace` retains the Fx selector behavior. The chosen effect uses its Fx method's default mix. Numeric `fx` remains a SynthDef control; switching to a selector removes the previous numeric control, and switching to a number clears the selector. The shared `fxMix` callback remains available to pattern-driven effect mixes.
- **MIDI** - chan, midiout, midicmd, midinote
- **Samples** - loop, play, file
- **Internal state** - ampBeat, rhythmBeats, totalBeats, solo

### Key Pattern Dictionary Keys

**Identity:**
- `pattern[\id]` - Primary identifier (symbol)
- `pattern[\drumMachine]` - Resolved drum machine name (e.g. `\RolandTR727` for the reserved number `727`)
- `pattern[\drumMachineIntegerId]` - Sequential numeric ID for fills (manual drum patterns only)
- `pattern[\instrument]` - Instrument name
- `pattern[\dx]` - Boolean flag for preset patterns

**Rhythm (beats and fills):**
- `pattern[\beat]` - Trigger beat generation
- `pattern[\beatSet]` - Custom 16-step array
- `pattern[\ampBeat]` - Beat/fill amplitude sequence actually played (swapped into `\amp` and removed before Pdef creation)
- `pattern[\rhythmBeats]` - Generated beat array (stored after creation, removed before Pdef creation)
- `pattern[\totalBeats]` - Combined beat used by fill patterns (removed before Pdef creation)
- `pattern[\fill]` - Invert previous pattern's beat
- `pattern[\repeat]` - Number of cycles to play before stopping. Source sequences built from arrays (`\amp`, `\instrument`, beat steps) use a finite `Pseq`. Px caps playback by beat duration when the cycle can be measured. A Pattern in `rest` applies the limit by counting cycles directly (removed before Pdef creation).
- `pattern[\rest]` - Number of beats of silence after each cycle, or a Pattern that supplies one duration per cycle (removed before Pbind creation). Px starts the rhythm again on every cycle. When playing without array-form `chop`, the buffer selector uses one stream across all cycles and advances on source events. The rest stream advances once per cycle until it ends or reaches `repeat`.
- `pattern[\weight]` - Probability 0-1 for beat randomness
- `pattern[\durStep]` - Duration of a single step, kept before `euclid` rewrites `\dur` into `Pbjorklund2(...) * dur`; used to measure the cycle (removed before Pdef creation)

**Note:** `pattern[\beats]` (no `rhythm` prefix) is an unrelated key — it carries sample duration
to the `loop`/`grainLoop` SynthDefs for `chop` patterns (`Classes/PxBuf.sc`, `Classes/Lx.sc`).

**Where to find:** Check source files for complete list - pattern keys are used throughout `Classes/Px.sc`, `Classes/Number.sc`, `Classes/PxBeats.sc`

## Pattern ID Systems

**Why this matters:** Understanding the three ID types is critical for debugging and implementing features that reference previous patterns (like fills).

### Three ID Types

**1. Regular Patterns (Px)** - `1 i: \sine`
- ID: Numeric symbol (`:1`, `:2`, `:3`)
- Created by: `Number.createId()` returns the number as symbol
- Simple, straightforward

**2. Manual Drum Patterns** - `808 i: \kick`
- **Primary ID:** String concatenation `kick808`, `snare808` (human-readable)
- **Secondary ID:** Sequential integer `80801`, `80802` (for fill logic)
- **Why dual IDs?** String ID is semantic, integer ID enables arithmetic for finding previous patterns
- Format: `drumMachine * 100 + sequentialNumber`
- A Pattern or Array instrument selector uses the drum machine number as its primary ID, such as `\101` for `101 i: [\bd, \sd].pxrand`. The matching Symbol declaration targets that one pattern.
- That ID can also be a drum machine group token. Internal pattern-level effect calls target the exact ID; explicit `Fx(\101)` calls expand to the active machine group.
- `Px.solo(\101)` and `Px.keep(\101)` also expand the group, while `Px.stop(\101)` targets the exact list-pattern ID.
- A full `101 i:` redeclaration resolves the active drum machine again. `Dx.use(machine, true)` migrates a list selector only when every instrument in it exists on the target machine.

**3. Preset Drum Patterns** - `Dx.preset(\electro, 1)`
- ID: Numeric only (`80000`, `80001`, `80002`)
- No secondary ID needed - already numeric so fills work directly
- Format: `(drumMachine - drumMachine % 10) * 100 + index`

### Key Concept: Dual ID System

Manual drum patterns need **two IDs** because:
- **String ID** (`kick808`) - Used for pattern lookup, human-readable, debug-friendly
- **Integer ID** (`80801`) - Used by fill logic to calculate previous pattern via `currentId - 1`

Preset patterns don't need dual IDs because their primary ID is already numeric.

**Implementation:** See `Number.createId()`, `Number.prGenerateDrumMachineId()`, `Number.prGenerateDrumMachineIntegerId()` in `Classes/Number.sc`

## Beat Generation & Fill Mechanics

### Beat Generation

**Concept:** Beats are 16-step arrays that control amplitude over time, created with probabilistic randomness.

- **Input:** `pattern[\weight]` (0-1) determines probability each step is active
- **Output:** 16-step array stored in `pattern[\rhythmBeats]`
- **Deterministic:** Uses seed for reproducible randomness (unless `\rand`)

**Example:** `beat: 0.7` creates pattern where ~70% of steps are active, ~30% silent.

**Non-decile weights (e.g. `beat: 0.24`):** builds two adjacent 0.1-density arrays (here 20% and
30%) and picks one at random each cycle, weighted by the fractional part (`Pwrand`). Since the
result is a stream rather than a fixed array, `pattern[\rhythmBeats]` stores a resolved 16-step
snapshot of it, so `fill` and the fill cascade compare against a stable rhythm. `beatSet` is
snapshotted the same way. Exception: `seed: \rand` is never snapshotted — `\rhythmBeats` keeps the
raw pattern object, which is why it never cascades.

### Amp and Beats

`pattern[\amp]` always holds the **user's value** (number or Pattern); the generated amplitude
sequence lives in `pattern[\ampBeat]`, which `prCreatePdef` swaps into `\amp` when building the
Pbind. Keeping the source separate makes re-evaluation idempotent — `last[id]` is the same
dictionary that gets reprocessed on every edit, so a generated sequence stored back into `\amp`
would be treated as user input the next time around. It also lets the GUI slider and the Cx
encoder read and rescale the value the user actually wrote (`PxGui.prGetAmp`, `Cx.prExtractScalar`).

A **numeric** amp is the peak: the beat fills its active steps with it.

A **Pattern** amp (`amp: [0, 0.3].pwrand([0.5, 0.5])`) supplies the value of each hit instead. The
beat is still generated from the pattern's max (`Px.prExtractAmpMax`) so `\rhythmBeats` and the
fill cascade keep working on real amp values, then `PxBeats.prApplyAmpPattern` wraps the two in a
`Prout` that shares a single amp stream and pulls from it **only on hits** — `0` steps and `Rest`
steps pass through untouched. So `amp: [0.3, 0.1].pseq` alternates across consecutive hits rather
than across grid steps, and a `0` in the amp pattern silences that hit, thinning the rhythm.

**Implementation:** See `PxBeats.prCreateBeat()`, `PxBeats.prCreateRhythmBeat()`, `PxBeats.prApplyAmpPattern()` in `Classes/PxBeats.sc`

### Fill Mechanics

**Concept:** Fills create **complementary rhythms** by inverting the previous pattern's beat.

**How it works:**
1. Find previous pattern (using `drumMachineIntegerId - 1` for drum patterns, or `id - 1` for regular)
2. Get previous pattern's beats or totalBeats
3. Invert: where previous was active → silent, where silent → active (with probability)
4. Combine inverted beat with previous totalBeats
5. Store as `pattern[\totalBeats]` for next fill to use

**Chain effect:** Each fill builds on previous fills via `totalBeats`, creating evolving patterns.

**Edge cases:**
- First fill (no previous): Stays silent (amp `0`), and posts a warning (`🔴 fill <id> found no
  rhythm to fill on the previous pattern`)
- Deleted previous pattern / numbering gap: Same as above — warns instead of failing silently
- Multiple drum machines: Independent sequences per drum machine

**Implementation:** See `PxBeats.prCreateFillFromBeat()` in `Classes/PxBeats.sc`

### Fill Cascade (beat → fill dependency)

**Concept:** Editing a pattern's `beat` (new weight, seed, or `beatSet`) automatically
re-evaluates any `fill` chained after it, forward through the whole chain, so the rhythms stay
complementary.

**When it does NOT trigger:**
- The rhythm didn't actually change (e.g. only `amp`/`dur` edited)
- The beat uses `seed: \rand` — it has no fixed rhythm to compare against, so it never cascades
- The pattern is paused
- During a full reevaluation (`Px.shuffle` with no id, `Px.play`, `Px.set`, `Px.chop`) — already
  handled because every pattern gets re-evaluated in order

**Implementation:** See `Px.new()` in `Classes/Px.sc`

## Drum Machine Architecture

### Two Ways to Create Drum Patterns

**Manual:** `808 i: \kick`
- String ID + integer ID
- Created via `Number` class methods
- Flexible, any instrument

**Preset:** `Dx.preset(\electro, 1)`
- Numeric ID only
- Loaded from YAML files
- Predefined rhythms per preset

### Key Differences

| Aspect | Manual (`808 i: \kick`) | Preset (`Dx.preset(\electro)`) |
|--------|------------------------|-------------------------------|
| ID type | String + Integer | Numeric only |
| Creation | Number → Px → Dx | Dx.preset → Dx.new |
| `pattern[\dx]` | nil | `true` |
| Flexibility | Any instrument/params | Predefined patterns |

### Sample Organization

Drum samples organized hierarchically:
- Folder structure: `drumMachine/drumMachine-instrument/` (e.g., `808/808-bd/`)
- `instrumentFolders` dictionary maps drum machines to sample folders; `Dx.instruments` derives instrument Symbols from those folders, while `Dx.current` reads sample counts from the loaded sample dictionary
- `prHasInstrument()` validates instrument exists before creating pattern

**Implementation:** See `Dx` class in `Classes/Dx.sc`

## Pattern Lifecycle

### Creation Flow

**All patterns follow:** User input → Number methods → Pattern dictionary → Px/Dx processing → Ndef creation

**Key steps:**
1. User writes chainable syntax (`1 i: \sine amp: 0.5`)
2. Number methods accumulate parameters in dictionary
3. Instrument method triggers pattern creation
4. `prPlayClass()` determines Px vs Dx
5. Pattern processed through creation methods
6. Stored in `Px.last[id]` and wrapped in Ndef

### Pattern Updates (ID Reuse)

When same instrument/number called again, **IDs are reused** rather than creating new ones.

Example: `808 i: \kick amp: 0.5` then `808 i: \kick amp: 0.8` → Same pattern ID, dictionary updated in place.

### Re-evaluation Quantization

Re-evaluating a pattern replaces its `Pdef` source. SuperCollider pads the stream that is
currently playing up to the next `quant` boundary, then swaps in the new one — so `quant`
decides where a phrase gets cut.

`Px.prPatternQuant` picks that boundary per pattern:

1. If the `Pdef` has no source (first play, or after `stop`/`pause`/`mute`), or the previous
   pattern used `repeat`/`stop`, use `Px.quant` (4) so the change is heard promptly.
2. Otherwise measure the cycle of the **previously played** pattern with `Px.prCycleBeats` —
   the boundary must belong to the cycle that is sounding right now, not to the new one.
3. Use that cycle only when `Px.quant < cycle <= Px.maxQuant` (4 and 16). Anything shorter or
   longer falls back to the 4-beat grid.

**Measuring a cycle** (`Px.prCycleBeats`, `Classes/PxBeats.sc`):

Every sequence in the pattern contributes a **candidate** step count (`Px.prCycleStepCandidates`)
— `beatSet.size`, or 16 when `beat`/`fill` is used, or `n` for `euclid: [k, n]`, plus the
`.list.size` of every `Pseq` value in the dictionary. `Px.prSequenceSteps` unwraps `FilterPattern`
chains first, because `note:` reaches the dictionary as a `Pcollect` around the user's `Pseq`
(see `Px.prResolveNotes`).

Only `Pseq` counts as a sequence. A plain array in the Pbind is a chord, not a phrase.

Each candidate is converted to beats (`Px.prStepsToBeats`: `steps × durStep`, or the sum of the
wrapped `dur` list when `dur` is itself a `Pseq`) and `rest` is added. The **longest candidate that
fits within `Px.maxQuant`** wins; if none fit, the longest overall is returned and
`Px.prPatternQuant` rejects it. Filtering before the comparison matters: one long sequence —
typically a decorative rider such as `octave` — would otherwise drag the whole pattern over the
ceiling and cost a shorter phrase its working cycle.

A numeric `rest: n` adds `n` beats. A Pattern in `rest` or a `dur` built from
`Pwhite`/`Prand`/`Pexprand` falls back to `Px.quant` (4 by default).

```
dur 0.25  beat: 0.7        16 × 0.25 =  4  → quant 4   (the common case, unchanged)
dur 0.5   beat: 0.7        16 × 0.5  =  8  → quant 8
dur 1     note: [12].pseq  12 × 1    = 12  → quant 12
dur 1     note: [24].pseq  24 × 1    = 24  → quant 4   (over maxQuant)

dur 1     degree: [8].pseq octave: [20]   candidates 8 and 20 → quant 8
                                          (20 overflows, so the 8-beat phrase keeps its cycle)
```

**Phase:** `quant_(12)` alone snaps to absolute beats 0/12/24, but a pattern that started at
beat 40 has its boundaries at 40/52/64. `Px.cycleOrigins[id]` records the beat where each
pattern's grid begins, and the quant is passed as `[cycle, origin % cycle]`.

### Pattern Storage

**Four class variables store pattern state:**
- `Px.last` - Pattern dictionaries
- `Px.lastFormatted` - Processed patterns for playback
- `Px.cycleOrigins` - Beat where each pattern's quantization grid begins
- `ndefList` - NodeProxy instances

**Active set vs. live audio:** these track two different lifecycles. `last`/`cycleOrigins` are the
active set — what gets re-evaluated, listed in the GUI and targeted by `solo`/`mute`. `ndefList` is
the set of NodeProxies feeding the master mix, and `Px.new` rebuilds that mix as
`Ndef(\px)[0] = { Mix.new(playList.values) }` whenever a new Ndef appears. Finite patterns
(`repeat`, `stop`) leave the active set as soon as they are created, via
`prRemoveFinitePatternFromLast`, but stay in `ndefList` until something clears them — otherwise
creating any new pattern would rebuild the mix without them and cut them off mid-playback. Their
entry in `meterIdMap` stays for the same reason: the `SendPeakRMS` filter slot is still on the Ndef.

**Re-triggering a finite pattern:** a finite Pdef ends its own stream, and `EventPatternProxy`
only picks up a new source from inside its embed loop, so once that loop exits the Ndef's player is
dead — setting `Pdef(id).source` again is not enough. `prCreatePlayList` therefore re-sources the
Ndef (`Ndef(id, pdef)`) when the *previous* `lastFormatted[id]` had `repeat` or `stop`. Infinite
patterns are deliberately not re-sourced: they are still running and swap in the new source
themselves, so re-sourcing would reset the stream on every parameter tweak.

### SoundFont reader and catalog refresh

`PxSoundfontReader` validates SF2 structure and parses its metadata in bounded AppClock batches. Catalog scans read headers and table indices. Each catalog caches validated bank indices after their first preset or coverage read. Reuse creates an independent reader copy with its own open file, step counter and cancellation callback, so concurrent range and preparation reads cannot replace each other's file position. Preset reads check path size and whole-second modification time before and after parsing even when indices are cached. Preset preparation parses layers and copies their PCM regions from the same open file. Coverage uses the same layer parser with no server allocation. Replacing a bank with a file of the same size and modification second can escape detection.

`Px.loadSoundfonts` builds a new catalog on every call. It publishes only the current request after its selections are validated and their uploads are synced. The refresh token carries indexing and preset-count progress for browser status while the previous catalog remains available. Superseded preloads stop after their current preset; discarding a request clears its progress only if it is still current. If no banks yield presets, the error includes the folder and any bank errors. A failed or superseded request leaves the previous catalog available. Sample regions are shared within each catalog. An old catalog retains its buffers while Pdef sources, playing tracks, browser overrides or sounding voices use them. A server restart invalidates its buffer numbers.

Local preparation copies each new region's original little-endian PCM bytes into a temporary mono 16-bit WAV in bounded 256 KiB chunks, yielding between chunks. The WAV header preserves the region's sample rate. `Buffer.allocRead` loads the region with one server synchronization and checks the reported frame count, channel count and sample rate before publishing it. CmdPeriod and protected cleanup close the writer, release the reply handler and remove the temporary file; failed deletion posts its path. Non-local servers use the bounded OSC uploader. Retired catalogs clear their cached bank indices with their sample buffers.

Each layer's left and right regions are pairs of absolute file byte offsets and frame counts. Mono layers share one region. Paired stereo layers include a separate right pan. The voice uses the source sample rate and loop points relative to the adjusted start frame.

`prPlaySoundfont` converts each note's sustain from beats to seconds at the event tempo and passes it to `playSoundfont`. Onset offsets and both strum directions use the existing event scheduler. The server starts the release envelope after that note's sustain and frees the voice at sample end or release completion. Px disables the default scheduled gate message for these voices because samples can finish before their sustain expires.

### SoundFont browser state

`Px.sf(id)` opens one native browser per regular pitched track, with three fixed-size 220 × 220 px lists separated by 10 px and 14 px outer margins (708 px initial window width, with height fitted to the content). Below the lists, equal horizontal stretch factors give the controls and details panels half the available width each, separated by a 10 px gap. `prSoundfontPanel` uses the list background and shared border token with 14 px padding; the details panel contains status, selectable selectors and range, while the controls panel contains the knobs and Follow pattern button. `prShowSoundfontStatus` uses separate text views for catalog progress and preset status. The progress view uses warning yellow and is hidden when no refresh is pending. Preset status is warning yellow only while its selection request is pending, so a ready preset stays white during catalog preloading. It updates immediately on selection, success or failure, and closed windows skip status-view updates. `soundfontBrowsers` holds each track's branch choices, per-address control settings, pending selection token and active override separately from the DSL parameters. The octave knob uses mouse `step: 0.005` and keyboard `keystep: 0.125`. Amp and Octave handle a left-button double-click with `valueAction_(0.5)`, centering the control and using its usual callback to store gain ×1 or octave 0 for subsequent notes. Its continuous position is preserved when its rounded octave already matches the stored setting, allowing small drag movements to accumulate instead of being snapped away; playback and saved offsets remain integers. Its `octaveOffset` records the currently displayed browser octave. Settings for a new address inherit that offset before preparation, independently of buffer readiness; revisiting an address restores its saved controls and updates the carried offset. Explicit instrument declarations reset the carried offset to zero along with the active override. Read-only text fields display the selected catalog row's exact address and indexed shorthand through `asCompileString`, preserving its actual variant index and providing valid SC literals for copying. Fields update on selection without repeatedly replacing unchanged text, so normal text selection and copy remain usable. A third read-only Preload field builds `Px.loadSoundfonts(folder, [exactAddress]);` with the original successful catalog root stored in private `soundfontPath`. Both literals use `asCompileString`, so the example preloads just this exact preset/version while retaining the full catalog root, including presets in nested folders. The browser copies the folder from the currently published catalog. Rows without a shorthand retain the exact address and preload example. Opening a window only inspects the catalog. A prepared selection applies immediately without the Preparing status, debounce or preparation lock. Unprepared versions load after a short debounce; queued selections recheck the request, catalog and target after acquiring the preparation lock and before uploading. Completion must still match the request, target and current valid catalog.

A running SoundFont stream reads the active override inside `prSoundfontPattern` on each event. This selects prepared layers without rebuilding the Pdef or advancing new pitch/rhythm streams. The raw and formatted track instruments are updated to the exact address for subsequent edits. A SynthDef-to-SoundFont switch uses `Px.new` and its usual quantization. Muted tracks update their stored dictionary without creating a player; paused tracks stay paused. Gain, velocity override and octave offset apply to the resolved event, preserving original pattern dynamics and velocity sources.

The override retains its supplying catalog; individual sounding voices retain it through release. Catalog refreshes can keep old audio alive while the lists use new metadata. Server epochs prevent reuse of stale buffers. Closing a window stops its GUI refresh routine but leaves the override active. Full DSL declarations reset the override and invalidate pending switches. Stop, release and clear discard the browser state and release its catalog reference.

Catalog rows expose browser family metadata. Known GM banks use GM families, dedicated collection libraries have explicit categories, percussion banks use Percussion, and unknown mappings use Other. Per-file percussion bank metadata includes GeneralUserGS banks 120/128 and JCLive banks 126/127/128, so split drum kits never inherit melodic program families. `Px.loadSoundfonts(path, presets, families: names)` expands family names into every matching catalog row before preparation. Names are case-insensitive and accept underscores for spaces. Passing `\all` as the second argument, directly or inside the selector array, selects every catalog row for preparation. Other supplied selectors and families are still validated before uploading. Preset and family selections are validated together, deduplicated by exact address and prepared in catalog order. Full preloading uses the same shared sample-region buffers and background preparation as selective preloading; it requires a running server and keeps all referenced sample regions in memory. With no selections, the loader silently indexes metadata without automatically posting the preset list. An open `Px.sf` browser picks up the published catalog when indexing finishes. Preparation also caches compact key and velocity rectangles from the parsed layers, so range queries for ready presets do not reopen or reparse their banks. Range-only queries still cache those rectangles per catalog and address without allocating audio buffers. The GUI and missed-note notices share the same span union logic and Px octave convention (MIDI 48 = C2).

### SoundFont verification

The 2026-12-02 native capture matched the Python reference for 1,063 catalog rows and 53 layer, coverage and velocity-span probes. Six invalid fixture suites were rejected as expected. FluidR3_GM Fretless Bass covers MIDI 0–84 at velocity 100. JCLive Fretless covers MIDI 0–127 at 124 and has no matching layers at 125.

Run the live checks in a separate SuperCollider session after recompiling the class library.

1. With the audio server off, index a large bank folder. Check that the catalog is available, indexing is silent, and the interface stays responsive.
2. With the server running, preload an exact preset and a family. Play scalar and list selectors as well as `:seq` and `:rand`. Listen for pitch, stereo, looping and release. Include samples at different source rates. Check a full `\all` preload for completion and elapsed time, and confirm temporary `px-soundfont-*.wav` files are removed after success, failure and CmdPeriod.
3. Open `Px.sf`, check the playable range at different velocities, and change versions quickly. Confirm the latest selection plays and an out-of-range note reports its miss.
4. While a note is sounding, try a failed reload and confirm the last catalog stays available. Reindex a valid folder and listen for the old tail to finish. Restart the server, reload the folder, and confirm fresh buffers are prepared.

### Pattern Deletion

Stop methods remove patterns from all four storage locations. Integer IDs **do not get reused** - sequence continues with gaps (this is intentional).

After a per-ID stop or release, Px keeps the track bus allocated through the tail and the
normal mixer swap. Cleanup waits for the track group and retiring mixer synths to end.
A new declaration of the same ID cancels its old cleanup.

Stopping a specific ID also removes it from `mutedPatterns` if solo had muted it. This keeps it out of the GUI and prevents `unsolo` from restoring a stopped pattern.

`Px.keep(ids)` validates every selected active ID or group before changing state, then stops all other IDs from `last`, `mutedPatterns`, and `lastFormatted` through the same cleanup as `Px.stop(id)`. This includes finite patterns still tracked for playback. The selected patterns keep their current play or pause state.

Example: Create 80801, 80802, delete 80801, next is 80803 (not 80801).

## Pattern Relationships

### Fill Dependencies

Fills create **sequential dependencies** between patterns:
- Pattern B (fill) depends on Pattern A's beats
- Pattern C (fill) depends on Pattern B's totalBeats
- Chain builds: each fill references the previous pattern

**How lookup works:** Fill finds previous via arithmetic on integer IDs (`currentId - 1`)

**Keeping it in sync:** editing Pattern A's beat re-evaluates Pattern B (and transitively C) —
see [Fill Cascade](#fill-cascade-beat--fill-dependency) above.

### Shared State

**Same drum machine:** Patterns share `drumMachine` number and sequential integer ID range

**Same instrument:** Patterns with same drum machine + instrument share the same ID (updates not duplicates)

## Important Concepts

### Common Pitfalls

1. **ID type confusion:** Don't assume all IDs are numeric - manual drum patterns use strings
2. **Direct modification:** Don't modify `Px.last` directly - use pattern creation methods
3. **Fill edge cases:** First fill or missing previous stays silent and warns (not a hard error)
4. **ID gaps:** Normal after deletion, IDs intentionally don't reuse
5. **Preset vs manual:** Check `pattern[\dx]` flag to differentiate
6. **`\beats` vs `\rhythmBeats`:** `\beats` is the loop/grainLoop duration control (`chop`), `\rhythmBeats` is the fill system's 16-step array

### Quick Checks

**Is this a drum pattern?** `pattern[\drumMachine].notNil`

**Is this a preset?** `pattern[\dx] == true`

**Does it have beats?** `pattern[\rhythmBeats].notNil or: { pattern[\totalBeats].notNil }`
