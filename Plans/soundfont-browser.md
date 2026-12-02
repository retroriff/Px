# SoundFont browser for Px

## Implementation status

Implemented in `Classes/PxSoundfontGui.sc`, with catalog metadata and offline coverage in `Classes/PxSoundfontCatalog.sc` and `Tools/soundfont.py`. SoundFont event overrides preserve running streams; lifecycle cleanup invalidates pending selections and releases catalog ownership. Help, README and px-agent references document `Px.sf`.

Offline validation on 2026-11-29 passed six Python tests and checked all 1,057 readable presets across the 14 local banks at velocities 0, 1, 64, 100, 124, 125 and 127. The observed restricted ranges, gaps and velocity-dependent coverage match the figures below. Native GUI interaction and live audio remain to be verified in the user's session; no `sclang` process was launched.

## Family preloading

`Px.loadSoundfonts(path, families: \bass)` preloads every Bass preset/version before browsing. Pass an array for multiple families, such as `[\bass, \guitar, \synth_pad]`, and optionally combine `families:` with the existing second-argument preset selection. Family names are case-insensitive; underscores stand for spaces. Unknown names abort before uploading and list available families. Selections share existing buffers and are deduplicated by exact address. The one-argument loader silently indexes metadata without automatically posting the preset list; browse the catalog through `Px.sf`.

## Entry point

`Px.sf(1)` opens the SoundFont browser for pattern ID `1`. A second call for the same ID focuses its window. Opening the window leaves playback alone and selects the current preset when the track has a single concrete SoundFont selector.

Target an existing regular pitched Px pattern. A track using a SynthDef can switch to a SoundFont through the normal Px update path. A track using `:seq`, `:rand`, or a patterned instrument selector shows that it is playing multiple sounds until the user picks a fixed version. Show the track ID in the window title. For a missing target or catalog, explain the missing prerequisite in the window and disable the playback controls. A paused or muted track can be edited and stays paused or muted.

## Browsing

Use three side-by-side SuperCollider `ListView` controls in single-selection mode, each fixed at 220 × 220 px. Separate columns by 10 px with 14 px outer margins, giving an initial window width of 708 px; fit the window height to its content. Beneath the lists, place two equal-width bordered panels with the same list background and shared project border color, separated by 10 px. The left panel groups knobs and Follow pattern; the right groups status, Exact/Shorthand selectors and playable range. Keep both panels the same height and use consistent inner padding.

| List | Example | Contents |
|---|---|---|
| Family | Bass | Sound categories from the catalog |
| Preset name | Synth Bass 1 | Names in the selected family |
| Version | FluidR3_GM (:1) | Each SF2 version of the selected name |

- One click or Up/Down selects a row. Left/Right and Tab move between lists. Selecting a family or name restores the last choice in that branch, or uses its first row. The resulting version plays without an Apply button.
- Group versions by Px's existing normalized preset name. Display the original SF2 name and keep the existing Px index. Include bank and program when needed to distinguish versions from the same file. Apply the exact `sf/<file>/<bank>/<program>` address so an added file cannot silently change the selected sound. Show both the exact address and equivalent indexed shorthand in read-only selectable fields as quoted SC strings; clicking a field selects all for copying into a pattern. Use the actual catalog selector, and leave shorthand unavailable for names that normalize to an empty string. Add a selectable Preload example using `Px.loadSoundfonts(originalCatalogFolder, [exactAddress]);` to prepare only the selected preset/version. Quote the folder and exact selector as valid SC string literals and keep the original root when a preset lives in a nested directory.
- Use General MIDI program families for known GM banks, with explicit handling for percussion and dedicated libraries. Use an Other family when the program mapping is unknown. Percussion classification includes GeneralUserGS bank 120 and JCLive split-kit banks 126/127 as well as the usual bank 128. A family is browser metadata. Keep it alongside the catalog so the browser and a preset listing can share it.
- Display pending preparation or a load failure in the details panel. Color pending preparation with the project warning yellow, reverting to white when the request finishes or is invalidated. Keep the last working sound while preparing the next version. A short delay between selection and preparation can coalesce rapid arrow presses. A newer selection invalidates any older pending switch.

## Performance controls

| Knob | Behavior |
|---|---|
| Amp | Apply a gain multiplier to the resolved event amplitude. Start at ×1 and allow attenuation or boost while keeping the track's dynamics, accents and rests. Double-click the knob to center it at ×1. |
| Velocity | Show MIDI velocity 0–127. Start in Follow pattern mode. Use MIDI 100 if the pattern omits velocity. Moving the knob sets an override. Provide a reset to Follow pattern. |
| Octave | Transpose the resulting pitch in whole octaves. Start at 0 and show a signed offset. Use slow vertical dragging with a continuous knob position; round the displayed and played octave only. Unmodified arrow keys step exactly one octave. Double-click the knob to center it at 0. Apply it after the track's existing pitch logic so it works for notes, degrees and chords. |

Remember knob settings per version for the target track during the session so users can revisit a sound at the gain and register they chose. A newly visited version inherits the currently displayed octave offset, regardless of whether its buffers are already prepared; returning to a visited version restores its saved settings. Turning a knob affects subsequent notes and preserves the position of the underlying pattern streams. Closing the window leaves the selected version and controls active. A new explicit instrument declaration takes precedence. Stopping or clearing the track discards its browser state.

## Playable range

Each SF2 version has its own playable MIDI keys. Reuse the Python reader's effective key and velocity ranges for its validated layers. Show their union as one or more note spans, and show coverage at the selected velocity when the knob overrides it. In Follow pattern mode, report the default or scalar velocity when known and label the union as velocity-dependent if the source varies. Preserve gaps between spans. A key outside the active spans has no matching layer and is silent. Show an empty range for velocity zero or any velocity that has no usable zones.

Show MIDI numbers alongside note names using Px's note convention. The declared range describes where the file has layers. A musically useful register is a listening choice. Let the user move the Octave knob without automatically clamping or transposing the pattern on a version change.

Offline inspection of the 14 indexed local SF2 files found 1,057 presets with readable layers. Of these, 645 cover less than MIDI 0–127 at the default velocity of 100, 15 have gaps at that velocity, and 4 change their key coverage with velocity. In the Bass family, 25 of 56 have restricted coverage.

| Version | MIDI keys at velocity 100 |
|---|---:|
| Synth Bass 1 · Chaos (`:0`) | 0–108 |
| Synth Bass 1 · FluidR3_GM (`:1`) | 0–127 |
| Fretless Bass · FluidR3_GM (`:1`) | 0–84 |
| Acoustic Bass · JCLive (`:3`) | 0–74 |

JCLive's Fretless preset is an example where velocity matters. It covers MIDI keys 0–127 at velocities 1–124 and has no matching zones at velocities 125–127.

Playback uses the shared [SoundFont out-of-range notice](soundfont-instruments.md#out-of-range-playback-notice) in the SuperCollider Post window.

## Implementation order

1. Add a read-only browsing view of `PxSoundfontCatalog` and a family classifier. Read range data on demand through the existing layer parser. Cache compact coverage by catalog version and address, with no server buffer allocation for range inspection.
2. Add the native window in a `PxSoundfontGui.sc` extension of Px. Reuse the existing Px window layout and knob conventions from `PxGui.sc`. Keep selection state by pattern ID and update dependent lists without firing extra playback requests. Use native list selection for mouse and Up/Down. Handle column focus explicitly.
3. Connect playback to the existing catalog preparation and track lifecycle. Use Px's quantized update for the initial SynthDef-to-SoundFont switch. To browse a running SoundFont track, apply the prepared selection at the next note event through the SoundFont event handler, preserving rhythm, sequence position, FX, and existing note tails. Keep buffer ownership tied to the catalog that supplies the layers. Check the target and request again before applying an asynchronous result. Handle catalog reloads and server restarts without using stale buffers.
4. Apply the controls in the SoundFont event path. Scale resolved amp as output gain, pass the velocity override through the existing layer matching, and transpose resolved frequencies before MIDI key and playback ratio calculations. Keep the DSL's original parameter values available for edits and the velocity reset.
5. Update the Px help file, README methods table, and px-agent reference docs when `Px.sf` is available. Verify grouping, exact addresses, playable ranges and velocity gaps offline. Check the live behavior from the user's session when requested, including first launch, arrow navigation, rapid version changes, paused or muted patterns, note tails, chords, range changes, and concurrent edits to the target pattern.
