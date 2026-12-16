# Px: A DSL for Live Coding in SuperCollider

An embedded domain-specific language (DSL) built on SuperCollider for live coding music. Px extends the Number and Symbol classes to provide a fluent, declarative syntax for creating patterns, drum machines, and effects on NodeProxy — replacing manual Pbind/Ndef construction with concise one-liners. Below is a basic example:

```js
// Play
1 i: \bd dur: 1

// Stop
\1 i:\bd dur: 1
```

Additional code examples can be found [here](/Examples/).

**📖 Table of Contents**

1. ⚡️ [Px: A Pattern Shortcuts Generator](#️-px-a-pattern-shortcuts-generator)
2. ✨ [Fx: A Nodeproxy Effects Handler](#-fx-a-nodeproxy-effects-handler)
3. 🛢️ [Dx: Drum Machines](#️-drum-machines)
4. 🔄 [Lx: Multi-Track Sample Looper](#-lx-multi-track-sample-looper)
5. 🌊 [Sx: A Sequenced Synth](#-sx-a-sequenced-synth)
6. 🎹 [Nx: Musical Chord Data](#-nx-musical-chord-data)
7. 🎛️ [Cx: A MIDI Controller](#️-cx-external-midi-controller-bridge)
8. 💥 [Notes Handler with MIDI Support](#-notes-handler-with-midi-support)
9. 📡 [OSC Communication](#-osc-communication)
10. 🎚️ [Mixer](#️-mixer)
11. 🥁 [TR08: A Roland TR-08 MIDI Controller](#️-tr08-a-roland-tr-08-midi-controller)

## 🛠️ Installation

Install `Quarks.install("https://github.com/retroriff/sc-px");` and recompile.

**Optional:**

- Load `.wav`, `.aif`, and `.aiff` samples with `Px.loadSamples(<YOUR_SAMPLES_FOLDER_PATH>);` (use `Px.reloadSamples;` to refresh after editing files on disk)
- Install [Tidal Drum Machines](https://github.com/geikha/tidal-drum-machines) to use drum machines and `Dx`
- Install [VSTPlugin](https://github.com/Spacechild1/vstplugin) and set a presets path: `Fx.setVstPresetsPath("../VST/presets/".resolveRelative);`

## ⚡️ Px: A Pattern Shortcuts Generator

The superclass that generates the patterns from an array of events with a simplified syntax for a fast edition.

### Integer methods to play a pattern

| Name      | Arguments                                         | Description                                                                                                                                                                                  |
| --------- | ------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `amp`     | number \| number[] \| Pattern                     | Amplification. An array generates a Pseq. With `beat` or `fill`, a Pattern supplies the value of each hit — advancing only on hits, and a `0` silences that hit                              |
| `beat`    | weight: range 0..1                                | Generates a random rhythm, or own rhythym defined by set                                                                                                                                     |
| `chop`    | dur \| [dur, drop] \| Pattern \| \seq \| \jump    | Slices and repeats part of this pattern. On `loop:` it keeps the tempo, and the second value, or a lone Pattern/`\seq`, is the start position. `\jump` jumps the whole mix to seeded beats   |
| `clone`   | beats: number \| [beats, repeats] \| Pattern        | Repeats complete events, including chords, at successive beat offsets; a Pattern can choose a number or `[beats, repeats]` per hit, `0` adds none, and colliding hits play once                                              |
| `dur`     | number \| number[] \| Pattern                     | Duration. An array generates a Pseq                                                                                                                                                          |
| `euclid`  | [hits: number, total: number]                     | Generates an Euclidian rhythm. `dur` is the length of one step, so the figure lasts `total * dur` beats                                                                                      |
| `fill`    | weight: range 0..1                                | Fills the rests gap of its previous sequential pattern. Re-fills automatically when that pattern's `beat` changes (not with `seed: \rand`)                                                   |
| `gui`     | None                                              | Toggles a patterns gui window at the mouse position. Once open, it updates automatically.                                                                                                    |
| `human`   | delay: range 0..1                                 | Humanize the playback of an instrument                                                                                                                                                       |
| `in`      | seconds: integer                                  | Fades in the pattern.                                                                                                                                                                        |
| `legato`  | number \| Pattern                                 | Note length as a multiple of `dur`. Values above 1 let a hit ring past its step and overlap the next one. Defaults to 1 for `play:` and `loop:`                                              |
| `length`  | number                                            | With `degree: \rand`: number of random degrees (default: 1)                                                                                                                                  |
| `off`     | beats: integer                                    | Offset value                                                                                                                                                                                 |
| `out`     | seconds: integer                                  | Fades out the pattern.                                                                                                                                                                       |
| `pan`     | range -1..1 \| \rand \| \rotate \| Pattern        | A pan controller                                                                                                                                                                             |
| `r`       | number \| \rand \| [\wrand, item1, item2, weight] | Rate value. The term rate was discarded because it was an existing Integer method                                                                                                            |
| `repeat`  | cycles: integer                                   | Plays the pattern for the given number of cycles, then stops and removes it. A cycle is the beat/euclid step count or the length of the `dur` or `amp` sequence                              |
| `rest`    | beats: number \| Pattern                          | Inserts silence after each pattern cycle. Sample sequences advance across rests during normal playback                                                                                      |
| `seed`    | seed: integer \| symbol \| \rand                  | Generate a specific random seed or a `Pxrand` using `\rand`                                                                                                                                  |
| `set`     | 1 (enable)                                        | Updates an existing pattern. Not needed for regular patterns (parameters can be set directly). Required for drum machines where the value must be the instrument.                            |
| `solo`    | 1 (enable)                                        | Mutes all patterns that don't contain a solo method                                                                                                                                          |
| `stop`    | beats: integer                                    | Stops and removes the pattern after the specified number of beats                                                                                                                            |
| `swing`   | offset: beats \| [offset, period] \| Pattern      | Delays the event ending at each period boundary. A number or Pattern uses a one-beat period; coincident audible hits play once                                                               |
| `sustain` | beats: number \| Pattern                          | Note length in beats, independent of `dur`. Overrides `legato` when set. SoundFont samples can end naturally before release. |
| `unsolo`  | None                                              | Restore all patterns that have been muted by solo method                                                                                                                                     |
| `vel`     | number 0..1 or Pattern                            | Selects SoundFont velocity layers and touch response. `amp` controls output gain. |
| `weight`  | range 0..1                                        | Generates a list of probabilities or weights. Value range from 0 to 1. Tenths change the probability of hits and rests while hundredths defines the probabilty of switching between 2 tenths |

### FX integer pattern methods

These methods add effects directly to a pattern's proxy via the Fx class. They accept the same arguments as the corresponding `Fx` methods, either positionally or as an array: `reverb: [0.5, 0.8, 0.5]`. Arrays start with the mix; omitted trailing arguments use Fx defaults. This applies to every effect below except `pan` and the `fx:` selector. Effects are automatically disabled when removed from a full pattern declaration. The mix also accepts a Pattern, advancing one step per event (`delay: Pseq([1, 0], inf)`).

`fx:` selects one existing mix effect on each event: `7 i: \rim dur: 0.5 fx: [\gverb, \delay, \lpf, \hpf, Nil].prand;`. `Nil` selects the dry signal. A symbol holds one effect; a plain array chooses randomly; list patterns such as `Pseq`, `Prand`, `Pwrand`, `Pshuf`, and `pshufn` control the sequence. `pshufn.trace` also works. The selected effect uses its Fx method's default mix, and the other effects in the selector run at mix 0. This changes the pattern proxy's effect mix, so effect tails from earlier events can be affected. Numeric `fx:` values pass to SynthDefs that define an `fx` control. Updating an existing pattern between these two forms clears the previous form. A symbol-prefixed `i:` stop declaration ignores subsequent pattern parameters, including symbolic `fx:`; a separate `\name.fx(\effect)` call still applies an effect.

| Name         | Arguments                                       | Description                  |
| ------------ | ----------------------------------------------- | ---------------------------- |
| `blp`        | mix?: range 0..1                                | Band-limited low-pass filter |
| `compressor` | mix?: range 0..1, thresh?, ratio?, gain?        | Dynamic range compressor     |
| `crush`      | mix?: range 0..1, bits?: number, rate?: number  | Bit crusher                  |
| `delay`      | mix?: range 0..1, delaytime?, delayfeedback? \| [mix, delaytime, delayfeedback] | Tempo-synced delay |
| `dist`       | mix?: range 0..1, drive?: number                | Guitar amp style distortion  |
| `duck`       | mix?: range 0..1, thresh?: number, src?: Symbol | Sidechain compression        |
| `flanger`    | mix?: range 0..1                                | Flanger effect               |
| `freqShift`  | mix?: range 0..1, freq?, phase?                 | Frequency shifter            |
| `fx`         | Symbol \| Array \| list Pattern \| Nil \| number | Selects one available effect per event; numeric values reach the SynthDef |
| `gverb`      | mix?: range 0..1, roomsize?, revtime?           | Granular reverb              |
| `hpf`        | mix?: range 0..1, freq?: number, gain?: number  | High pass filter             |
| `lpf`        | mix?: range 0..1, freq?: number, gain?: number  | Low pass filter              |
| `pan`        | pos?: range -1..1 \| \rand                      | Stereo panning               |
| `phaser`     | mix?: range 0..1, rate?, depth?                 | Phaser effect                |
| `reverse`    | mix?: range 0..1 \| [mix, beats]              | Reverses audio over a beat-synced cycle (default 2 beats) |
| `reverb`     | mix?: range 0..1, room?, size? \| [mix, room, size]                  | Reverb effect                |
| `rhpf`       | mix?: range 0..1, freq?: Hz, rq?: number (min 0.1) | Resonant high-pass filter  |
| `rlpf`       | mix?: range 0..1, freq?: Hz, rq?: number (min 0.1) | Resonant low-pass filter   |
| `space`      | mix?: range 0..1, fb?: number                   | Spatial reverb               |
| `tremolo`    | mix?: range 0..1, rate?: number                 | Tremolo effect               |
| `vibrato`    | mix?: range 0..1, rate?, depth?                 | Pitch modulation vibrato     |
| `vst`        | mix?: range 0..1, plugin?: string               | VST plugin effect            |
| `wah`        | mix?: range 0..1, rate?, depth?                 | Auto-wah effect              |

### Instrument methods

| Name    | Arguments                                                  | Description                            |
| ------- | ---------------------------------------------------------- | -------------------------------------- |
| `grain` | [folder: string, file: number \| \jump \| \rand \| \seq]\* | Plays a granular texture; skips missing samples |
| `i`     | name: string                                               | Plays a SynthDef, including `\square` (`width` 0–1), `\saw`, `\supersaw` (`detune` in semitones), and level-calibrated `\white`, `\brown`, `\pink` noise, a SoundFont preset (e.g. `"sf/FluidR3_GM/0/38"`; shorthand suffixes `:seq` and `:rand` cycle or randomize variants, and oversized indices select the last variant), or a drum sample; drum suffixes `:index`, `:seq`, and `:rand` select samples; accepts list patterns such as `pshufn` for drum instruments; skips unknown SynthDefs and missing samples |
| `loop`  | [folder: string, file: number \| \jump \| \rand \| \seq]\* | Plays a loop from a buffer; sample lists support `pshufn`; skips missing samples |
| `play`  | [folder: string, file: number \| array \| \rand \| \seq]\* | Plays a buffer; sample lists support `pshufn`; skips missing samples  |

`*` The array can be replaced by a string shortcut: `"folder:index"`.
`**` It also accepts a Buffer object: `Buffer.read(s, "chord.aiff".resolveRelative)`.

They also accept a list pattern of string shortcuts, so a different sample is picked on every event: `1 loop: ["pop-4:0", "pop-4:1"].pwrand([0.8, 0.2]) dur: 4`.

Use the `:seq` selector to play every sample in a folder in index order, repeating continuously: `1 loop: "pop-4:seq" dur: 4`.

### Px class methods

- `control` (chan, ctlNum, value): Sends a MIDI CC message immediately.
- `chorus`: Plays a saved chorus.
- `chop`: (dur: Integer | Nil, drop: Integer | \jump, seed: Integer | Nil)Slices and repeats part of the beat in short bursts. Called with no arguments, it toggles: applies the default chop if none is active, disables it otherwise. Pass `0` to always disable. With `\jump`, the whole mix jumps together to random positions of a 4-bar grid, chosen by a global jump seed. `seed` sets it; otherwise the current one is kept, and it is cleared on Cmd-. like pattern seeds.
- `gui`: Opens a gui window with pattern sliders at the mouse position. Once open, it updates automatically.
- `keep` (id, ...otherIds): Keeps the selected active patterns and removes every other managed pattern; accepts IDs, arrays, and the same group targets as `solo`. All targets must match before anything stops.
- `loadSoundfonts` (folder, presets?, families?): Silently indexes local SF2 banks with reused metadata and native file loading on local servers, optionally preloads presets, whole families (`families: [\bass, \guitar]`), or every preset (`\all` as the second argument), shows progress in the browser, and keeps the previous catalog on a failed reload.
- `meter`: Toggles a server output level window at the top right corner of the screen, with one `LevelIndicator` per active output channel, the channel number underneath, and a master volume knob (-6 dB to +6 dB, double-click to reset) below them.
- `mixer`: Opens an `NdefMixer` instance, always on top, and assigns it to the `~mixer` variable.
- `pause` (id: symbol): Pauses a specific pattern.
- `release` (time: nil | integer, id: optional): Fades out patterns over the given seconds (default 10). For a single ID, Px disconnects the track from the mixer before freeing its bus. Use `Px.release(\all)` to release all proxies.
- `resume` (id: symbol): Resumes a paused pattern.
- `save`: Saves a chorus.
- `set`: Sets a parameter for all active patterns.
- `sf` (id): Opens a SoundFont browser with 220 × 220 px lists, a green highlight for the focused list, paired panels, copyable selectors and preset preload examples, immediate switching to cached presets, separate preload progress, and playable ranges. The selected sound and controls stay active when the window closes. Double-click Amp or Octave to reset.
- `shuffle` (id: symbol, history: symbol): Generates a new random seed for a pattern, or all patterns when id is not provided. Use `history:` to restore a previous shuffle state.
- `shuffleHistory`: Returns a Dictionary containing all stored shuffle snapshots.
- `solo` (id, ...otherIds): Solos any number of patterns, muting all others. Accepts pattern IDs, arrays, or group targets (`\dx`, `\lx`, a drum machine number/alias). Pass `false` to unsolo.
- `stop`: Stops all patterns with no arguments, or removes specific patterns (including solo-muted ones) by ID, array, or separate IDs (for example, `Px.stop(2, 3, 4, 5)`). Px disconnects the stopped track after the tail wait, before freeing its bus.
- `synthDef`: Browses global synthDefs. If a synthDef name is provided, returns its arguments.
- `tempo` (bpm: nil | number, withNdef: bool, add: number): Sets the tempo if bpm is given; returns current tempo if nil. Use `add:` for relative changes (e.g. `Px.tempo(add: 1)`).
- `trace` (name, key: nil): Enables trace output for a pattern. Optionally filter to a specific key. Call with no arguments to stop all tracing.
- `unsolo` (id, ...otherIds): Restores any number of patterns muted by `solo`. Restores all when called with no arguments.
- `vol`: Controls the volume of the nodeproxy.

### Pattern shortcuts

Array and Number shortcuts for pattern and effect values:

| Method                         | Description                                                                          |
| ------------------------------ | ------------------------------------------------------------------------------------ |
| `[0, 1].pseg(\exp, 16)`        | Creates a `Pseg` curve. Args: curve (`\lin`/`\exp`), beats, repeats (`inf`/`\inf`)   |
| `[1, 2, 3].pseq`               | Creates a `Pseq` loop from the array                                                 |
| `[0, 1, 2].prand`              | Creates a `Prand` (random selection with repeats). Optional: repeats (default `inf`) |
| `[0, 1, 2].pxrand`             | Creates a `Pxrand` (random, no immediate repeats). Optional: repeats (default `inf`) |
| `[0, 1].pwhite`                | Creates a `Pwhite` (random range). Array must have exactly 2 elements `[lo, hi]`     |
| `[1, 2, 4].pwrand([10, 2, 3])` | Creates a `Pwrand` (weighted random). Weights array is required and auto-normalized  |
| `[0, 1, 2, 3].shuffle(71)`     | Scrambles the array with a random seed for reproducibility                           |
| `400.slider(200, 4000)`        | Opens a labeled pattern or FX slider at the cursor with explicit bounds              |

## ✨ Fx: A Nodeproxy Effects Handler

The Fx class facilitates the addition of effects to the Px set classes, as well as to any other Ndef. Effect parameters support Function-based modulation — pass a `{ }` block containing UGens to create dynamic, moving effects (e.g., `Fx(\px).lpf(1, { SinOsc.kr(0.5).range(200, 4000) })`).

To enable loading or saving of VST presets, initialize the class with the path to the presets folder:

```js
Fx.setVstPresetsPath(<path>);
```

### Fx class methods

`Fx(name)` accepts a single proxy name, or a group target that fans the effect out to every matching pattern individually: `\dx` (every Dx preset pattern), `\lx` (every Lx looper channel), or a drum machine number/alias (`\808`, `909`, `\101`, ...). `\101` always tracks whichever machine is currently active via `Dx.use`.

For an instrument list declared with `101 i: [...].pxrand`, pattern-level `fx:` applies only to that list pattern. An explicit `Fx(\101)` applies to the entire active drum machine, including the list pattern.

It offers the same [class methods as Px](#px-class-methods), with the following additions:

- `activeArgs`: Returns active effects and their argument arrays per proxy
- `activeEffects`: Checks the active proxy filters
- `clear`: Clears all effects
- `duck` (mix, thresh, bus): Sidechain compression — ducks from the master output or a specific Ndef
- `effectNames`: Returns a sorted array of all available effect names
- `loadEffects`: Allows to reload the effect files.
- `vstReadProgram` (preset: string): Loads a VST preset from the default presets folder
- `vstWriteProgram` (preset: string): Write a VST preset to the default presets folder

To open the VST plugin editor, use `Fx.vstController.editor`

Additionally, we can set parameter automations with `Fx.vstController.set(1, 1)`

## 💥 Notes Handler with MIDI Support

Custom pattern player designed to handle degrees, and can send MIDI messages based on incoming pattern data. It also helps to manage MIDI-related functionalities within SuperCollider, providing a way to control MIDI events and output.

### Event methods

| Name     | Arguments                                                           | Description                                                                                                                                                                         |
| -------- | ------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `arp`    | None                                                                | Creates a very basic arpegio                                                                                                                                                        |
| `degree` | `degree`: number \| array \| \rand, `scale`?: scale, `size`: number | Handle notes                                                                                                                                                                        |
| `note`   | number \| symbol \| array \| Pattern                                | MIDI note. Lowercase symbols are notes: `\c3` (60), `\cs3` (61), `\db3` (61). Uppercase symbols are chords, resolved at octave 2: `\Cmaj` ([48, 52, 55]), `\Am7` ([57, 60, 64, 67]) |
| `octave` | number \| array \| [\beats, octave: number]                         | Can create a sequence or a random beat                                                                                                                                              |
| `root`   | number \| array                                                     | Sets the root value                                                                                                                                                                 |

### MIDI

When the pattern contains `\chan`, it sends MIDI with MIDIOut class and the `\midi` event type. MIDI channels use 1-16 numbering to match DAWs and hardware. All the necessary default commands are added automatically, like `\midicmd`, `\allNotesOff`, `\control`, or `\noteOn`.

#### MIDI methods

- `Pmidi.init`: Initializes the MIDIClient. Latency can be passed as argument.
- `Px.panic`: Silences all active notes across channels, or channel-specific (`Px.panic(1)`).

#### MIDI event methods

| Name      | Arguments                 | Description                                                                                                                                       |
| --------- | ------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------- |
| `bend`    | number \| Pattern         | Sends a MIDI pitch bend message (0-127, center 64, same range as `control`). Integer values are sent immediately; patterns create a separate Pdef |
| `control` | number, number \| Pattern | Sends a MIDI CC message. Integer values are sent immediately; patterns create a separate Pdef                                                     |
| `hold`    | None                      | The note off message will not be sent and will keep the notes pressed                                                                             |
| `holdOff` | None                      | Releases holded notes                                                                                                                             |
| `panic`   | None                      | "Panic" message, kills all notes on the channel pattern                                                                                           |

## 🛢️ Drum Machines

We can simplify the usage of drum machine using shortcodes. Short aliases (505, 606, 626, 707, 727, 808, 909) resolve to their RolandTR equivalents. `101` is a dynamic alias that always resolves to the currently active drum machine (`Dx.drumMachine`), tracking `Dx.use` switches instead of a fixed machine. Many more machines are available via `Dx.gui`. Here's an example:

```js
707 i: \bd dur: 1;
707 i: "sd:4" dur: 2 off: 1;
909 i: "ht:seq" dur: 1;
909 i: "ht:rand" dur: 1;
101 i: [\bd, \sd, \oh, \hh].pxrand dur: 0.25;
\101 i: [\bd, \sd, \oh, \hh].pxrand;

// Stop all
\707 i: \all
```

An instrument list pattern uses the drum machine number as its ID. The Symbol form above stops that list pattern; `\101 i: \all` stops every pattern on the active drum machine.
Group commands such as `Px.solo(\101)` and `Px.keep(\101)` select every pattern on the active machine.
When switching machines with `Dx.use(..., true)`, the list migrates only if every instrument exists in the new machine. Repeating a `101 i:` declaration uses the active machine.

With `Dx` class we can use presets:

```
Dx.preset(\electro, 1);
```

### Dx class methods

| Name          | Arguments                                         | Description                             |
| ------------- | ------------------------------------------------- | --------------------------------------- |
| `current`     | machine?: symbol \| number                        | Machine name and instrument sample counts |
| `fill`        | instrument?: symbol, repeat?: integer             | One-shot random fill with crash accent  |
| `fx`          | name: symbol, value: number \| nil                | Applies an Fx effect to preset patterns |
| `gui`         | None                                              | Toggles a drum machine bank GUI with an instrument filter |
| `instruments` | machine?: symbol \| number                        | Array of available instrument symbols   |
| `loadPresets` | None                                              | Reloads presets from YAML files         |
| `preset`      | name?: string \| index: number \| amp: range 0..1 | Plays a [preset](/Data/dx/presets/)     |
| `release`     | None                                              | Releases with fadeTime                  |
| `shuffle`     | update101?: boolean                               | Chooses a drum machine independently of pattern seeds |
| `solo`        | instrument: symbol \| array \| false, ...others    | Solos any number of drum instruments    |
| `stop`        | None                                              | Same as `\808 i: \all`                  |
| `unsolo`      | None                                              | Restores drum patterns muted by solo    |
| `use`         | machine?: symbol \| number, update101?: boolean   | Switches the active drum machine        |
| `vol`         | amp: range 0..1                                   | Sets an amp for the preset patterns     |

## 🔄 Lx: Multi-Track Sample Looper

Lx extends Px to provide multi-track sample looping. Each subfolder in a given path becomes a loop channel, playing tempo-synced audio through the Px pattern system.

```js
// Load samples — each subfolder becomes a channel
Lx.loadSamples("~/Music/loops/")

// Play all channels
Lx.play

// Stop all
Lx.stop
```

### Lx class methods

| Name          | Arguments                            | Description                              |
| ------------- | ------------------------------------ | ---------------------------------------- |
| `amp`         | channel: integer, value?: number     | Sets amplitude for a channel             |
| `buf`         | channel: integer, index: integer     | Switches sample in a channel             |
| `dur`         | channel: integer, value?: number     | Sets duration (beats) for a channel      |
| `fx`          | name: symbol, value: number \| nil   | Applies an Fx effect to preset patterns  |
| `gui`         | None                                 | Opens multi-channel control GUI          |
| `loadSamples` | path: string                         | Loads subfolders as loop channels        |
| `next`        | channel: integer                     | Next sample in channel (wraps)           |
| `play`        | channel?: integer, fadeTime?: number | Plays one or all channels                |
| `prev`        | channel: integer                     | Previous sample in channel (wraps)       |
| `start`       | channel: integer, value?: number     | Sets start position (0-1) for a channel  |
| `trim`        | channel: integer, value?: number     | Sets trim position for a channel         |
| `shuffle`     | channel?: integer, amount?: number   | Randomizes parameters with drift control |
| `stop`        | channel?: integer                    | Stops one or all Lx patterns             |
| `vol`         | value: number                        | Sets amplitude for all playing channels  |
| `density`     | channel: integer, value?: number     | Sets grain density (grains/sec)          |
| `grainDur`    | channel: integer, value?: number     | Sets grain size (seconds)                |
| `scatter`     | channel: integer, value?: number     | Sets position randomness (0-1)           |
| `spread`      | channel: integer, value?: number     | Sets pitch variation per grain (0-1)     |
| `freeze`      | channel: integer, value?: number     | Stops position scanning (0/1)            |

## 🌊 Sx: A Sequenced Synth

A class designed for controlling a synthesizer equipped with a built-in sequencer. Unlike the Play class, Sx is limited to playing only a predefined synthesizer with integrated sequencers. Below is an example demonstrating the arguments it accepts:

```js
(
Sx(
    (
        amp: 1,
        dur: 1/4,
        euclid: [3, 5],
        degree: [0, 1, 2, 3],
        env: 1,
        octave: [0, 0, 0, 1],
        root: 0,
        scale: \dorian,
        vcf: 1,
        wave: \saw,
    )
);
)
```

The synth must be previously loaded with `Sx.loadSynth`.

We can update args independently: `Sx.set(\amp, 0.5, lag: 0)`

| Name      | Arguments          | Description                                |
| --------- | ------------------ | ------------------------------------------ |
| `in`      | fadeTime?: integer | Fades in the synthesizer. Default: 16      |
| `out`     | fadeTime?: integer | Fades out the synthesizer. Default: 16     |
| `release` | fadeTime?: integer | Fades out and frees the synth. Default: 10 |
| `set`     | key: symbol, value | Sets a parameter with optional lag         |
| `stop`    | fadeTime?: integer | Stops the Ndef playback                    |
| `vol`     | amp?: range 0..1   | Gets or sets the synth amplitude           |

**Tip**: The `shuffle` array method provides the capability to specify a random seed for the scramble method.

## 🎹 Nx: Musical Chord Data

A class for managing musical chord data. It dynamically builds chords by combining tonics (root notes) with chord qualities (intervals/scales). Supports octave transposition.

```js
Nx.set(\EmAdd9);
Nx.midinotes;    // -> [52, 55, 59, 66] (octave 2)
Nx.degrees;      // -> [0, 2, 4, 8]
Nx.scale;        // -> \minor

// Work with octaves
Nx.midinotes(4); // -> [76, 79, 83, 90] (octave 4, temporary)
Nx.octave = 5;
Nx.midinotes;    // -> [88, 91, 95, 102] (octave 5, permanent)

// Look up a chord without changing the current one
Nx(\Am7).midinotes;    // -> [57, 60, 64, 67]
Nx(\Am7, 4).midinotes; // -> [81, 84, 88, 91]
Nx.chord;              // -> \EmAdd9 (unchanged)
```

Octave numbering follows the same C3 = 60 standard as `note:` symbol notation, so `Nx.midinotes(3)` is rooted on middle C. Chords default to octave 2.

Chord data is stored in `Score/tonics.scd` (root notes) and `Score/chords.scd` (chord qualities).
Available qualities include major, minor, suspended, diminished, sixth, seventh, and ninth voicings.

### Nx class methods

| Name         | Arguments                   | Returns    | Description                                              |
| ------------ | --------------------------- | ---------- | -------------------------------------------------------- |
| `Nx()`       | chord: Symbol, octave?: Int | Nx         | Returns a chord lookup without changing the current one  |
| `all`        | None                        | Dictionary | Returns all chord data in a single Dictionary            |
| `chord`      | None                        | Symbol     | Returns current chord name                               |
| `chords`     | None                        | Dictionary | Returns all loaded chord qualities                       |
| `current`    | None                        | Nx         | Returns the current chord as an Nx instance              |
| `degrees`    | None                        | Array      | Returns scale degrees array                              |
| `loadChords` | None                        | None       | Reloads chord data from `Score/`                         |
| `midinotes`  | octave?: Integer (-1 to 9)  | Array      | Returns MIDI notes, optionally transposed                |
| `octave`     | None                        | Integer    | Gets/sets current octave (default: 2, range: -1..9)      |
| `parse`      | chord: Symbol               | Dictionary | Resolves a chord name to its tonic and quality, or `nil` |
| `root`       | None                        | Integer    | Returns root value (pitch class 0-11)                    |
| `scale`      | None                        | Symbol     | Returns scale symbol                                     |
| `set`        | chord: Symbol, octave?: Int | None       | Sets current chord, optionally changes octave            |
| `shuffle`    | tonic?: Symbol, scale?: Sym | None       | Randomly selects a chord with optional filters           |
| `tonics`     | None                        | Dictionary | Returns all loaded tonics (root notes)                   |

## 🎛️ Cx: External MIDI Controller Bridge

Maps external MIDI controllers to Px pattern parameters via YAML configs. Rotary encoders adjust `\amp`, `\dur`, `\pan`, etc. on the active patterns in real time. Slot N targets the Nth pattern in the GUI sort order; add or remove patterns and the mapping shifts automatically. Configs live in [Data/cx/](/Data/cx/); the default `minilab3.yaml` covers an Arturia MiniLab 3's 8 rotaries.

### Cx class methods

| Name     | Arguments                 | Description                                                        |
| -------- | ------------------------- | ------------------------------------------------------------------ |
| `play`   | name?: symbol             | Load config (required on first call), open MIDI, register handlers |
| `stop`   | None                      | Free MIDI handlers, keep the loaded config                         |
| `clear`  | None                      | Stop and drop the config and any pinned assignments                |
| `load`   | name: symbol              | Load a YAML config without opening MIDI                            |
| `list`   | None                      | Print current slot → pattern → param mapping                       |
| `assign` | slot: integer, id: symbol | Pin a slot to a specific pattern id, overriding the sorted slot    |
| `debug`  | value: boolean            | When `true`, prints each incoming MIDI message with decoded step   |

## 📡 OSC Communication

Px also has methods to handle a OSC listener, useful for applications where remote control or interaction is needed, allowing real-time data to be sent and received via the network.

- `listen`: Creates a new OSC receiver to listen for OSC messages sent to a specific address and port (127.0.0.1 on port 57120). Once an OSC message is received at the specified address on the /px endpoint, the method extracts the message and evaluates it as code. When History is running, each received line is also logged to the History file under the sender's name (e.g. `pxAgent`), except for `animatron`.

- `listenOff`: It frees the OSCdef instance and disconnects all network addresses, ensuring that no further messages are received or processed.

- `oscTest`: Sends a test message.

## 🎚️ Mixer

Straightforward crossfader utility classes that smoothly transitions audio from source A to source B over an optional specified duration (default is 20 seconds):

```js
Crossfader(\a, \b, 16);
FadeIn(\a, 16);
FadeOut(\a, 16);
```

They can be used directly with symbols methods and binary operator syntax:

```js
\a.in
\a in: 16
\a.out
\a out: 16
\a.to(\b)
\a to: \b
\a.play
\a.stop
\a.stop(4);
```

For an Ndef, `\a.stop` starts on the next four-beat boundary. Its optional fade time is in seconds. A Symbol that names a Tdef still stops it immediately.

And we can get and set synth controls:

```
\a.edit; // open NdefGui editor at the mouse position
\a.edit(atMouse: false); // open it wherever NdefGui defaults to
\a.get; // show user-facing controls
\a.get(\amp); // get a specific control value
\a.set(\amp, 1); // non-quantified set
\a.qset(\amp, 1); // quantified set
\a.set(\cutoff, 1329, \decay, 0.2, \res, 0.38);
\a.qset(\cutoff, 1329, \decay, 0.2, \res, 0.38);
\a.xset(\cutoff, 1329, \decay, 0.2, \res, 0.38);
```

And apply effects, same as calling the `Fx` method on the Ndef:

```
\a.fx(\reverb); // same as Fx(\a).reverb
\a.fx(\reverb, 0.3); // same as Fx(\a).reverb(0.3)
```

## 🎛️ TR08: A Roland TR-08 MIDI Controller

It can send MIDI messages to a Roland TR08. if the device is not available, plays TR-808 SynthDefs instead:

| Symbol | Instrument          | MIDI Control |
| ------ | ------------------- | ------------ |
| `\bd`  | **B**ass**D**rum    | 36           |
| `\sd`  | **S**nare**D**rum   | 38           |
| `\lc`  | **L**ow**C**onga    | 64           |
| `\lt`  | **L**ow**T**om      | 43           |
| `\mc`  | **M**id**C**onga    | 63           |
| `\mt`  | **M**id**T**om      | 47           |
| `\hc`  | **H**i**C**onga     | 62           |
| `\ht`  | **H**i**T**om       | 50           |
| `\cl`  | **CL**aves          | 75           |
| `\rs`  | **R**im**S**hot     | 37           |
| `\ma`  | **MA**racas         | 70           |
| `\cp`  | Hand**C**la**P**    | 39           |
| `\cb`  | **C**ow**B**ell     | 56           |
| `\cy`  | **C**ymbal          | 49           |
| `\oh`  | Open**H**i**h**at   | 46           |
| `\hh`  | Closed**H**i**h**at | 42           |

### TR08 class methods

| Name          | Arguments                      | Description                          |
| ------------- | ------------------------------ | ------------------------------------ |
| `init`        | time?: number                  | Controls the latency. Default is 0.2 |
| `loadPresets` | None                           | Reloads presets from YAML files      |
| `preset`      | name?: string \| index: number | Plays a [preset](/Data/dx/presets/)  |
| `stop`        | None                           | Same as `\808 i: \all`               |
