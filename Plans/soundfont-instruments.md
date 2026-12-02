# Native SoundFont instruments for Px

## Scope

Proposed feature. Px supplies an SF2 reader, a preset catalog and a sample-voice SynthDef. Each user obtains their own banks, keeps their license notices and points Px at a local folder. The reader uses the PCM audio inside each SF2. The earlier WebAudioFont conversion is optional reference material. The shipping feature has no dependency on those scripts, extracted WAVs, a VST or an external player.

## Loading and playing

```supercollider
Px.loadSoundfonts("~/icloud/Music/Samples/Soundfont/Banks", [\sf_synth_bass_1, "sf_synth_bass_1:2"]);
1 i: \sf_synth_bass_1 note: \c2 amp: 0.3 vel: 0.5 dur: 1;
2 i: "sf_synth_bass_1:2" note: \c2 dur: 1;
```

The one-argument loader silently indexes bank headers without posting the available presets. Use the `Px.sf` browser to inspect names and selectors. The optional second argument prepares the named presets and reports when their buffers are ready. With catalog-only loading, a first scalar `i:` declaration may prepare its preset asynchronously and start at the next eligible Px quantization boundary once ready. Preloading lets a performer choose exactly when that work happens. Both forms share the same cache.

### Reader failures after recompilation

Temporary output names combine process ID, wall-clock timestamp and request counter, skipping occupied output or diagnostic files. This prevents an abandoned result from colliding when `UniqueID` resets after a class-library recompile. Reader commands quote all arguments and capture stdout/stderr; failures report their exit status and diagnostic text, with per-request files cleaned up on both success and failure.

### Velocity and amplitude

Use `vel:` for how hard each SoundFont note is played and `amp:` for Px output gain. Accept a normalized number or a pattern such as `vel: [0.25, 0.8].pseq`. Resolve velocity once per event and share it across the chord and its layers. Clip to 0–1. At zero, advance the pattern without starting a voice. For positive values, multiply by 127, round to the nearest integer and clamp to 1–127. Thus `vel: 0.5` gives 64 and `vel: 1` gives 127. Use 100 internally when the user omits `vel:`.

Use the resulting velocity for zone selection and the supported SF2 velocity response, which may affect timbre and loudness. Apply Px amplitude and beat accents as output gain. This preserves the ability to play a hard note quietly.

### Preset selectors

Use `i:` with `sf_<preset_name>` for everyday playing. Build the shorthand from the SF2 preset header name. Read up to the NUL terminator, trim padding, lowercase ASCII letters, replace each run outside `a–z` and `0–9` with one underscore, and trim outer underscores. Group all presets that produce the same name across the indexed collection. Preserve the original names for display. A name that normalizes to an empty string remains available by exact address.

A **preset** is the playable sound at one bank/program address in one SF2 file. A **variant** is its zero-based position within a Px shorthand group. A **voice** is a sounding instance of a sample layer. The Symbol `\sf_synth_bass_1`, the String `"sf_synth_bass_1"` and `"sf_synth_bass_1:0"` all select the first matching preset. `"sf_synth_bass_1:2"` selects the third. Order each group by filename (case-insensitive alphabetical order with exact spelling as a tie-breaker), then by numeric bank and program. Reindexing the same files must produce the same slots regardless of scan order. Adding or removing matching presets can change the slots.

Use `sf/<file stem>/<bank number>/<program number>` to pin a track to a specific preset. For example, `sf/FluidR3_GM/0/38` selects **Synth Bass 1** in `FluidR3_GM.sf2` regardless of other banks added later. Preserve the file stem's case and punctuation. Report ambiguous file stems with their paths. List each variant with its original name, shorthand selector and exact address. This lets a performer audition by index and save a preferred sound by address. Both selectors resolve to the same preset and share its buffers.

## How an event reaches the voice

1. **Parse the declaration.** Existing `Number.i` calls `Number.prPlay`. For `sf_` shorthand, use the existing suffix split and validate an explicit index as a nonnegative decimal integer before conversion. An omitted index defaults to zero. Preserve an exact `sf/` address intact, including any colon in its file stem. Use the same selector rules for preload, start, patterned instruments and Symbol stop declarations. Ordinary drum and sample selectors keep their current suffix semantics. `Number.note` uses `Px.prResolveNotes` to enqueue `\midinote`. In Px's octave convention, `\c2` is MIDI 48. The debouncer commits the chain and `Number.prPlayClass` keeps its existing Dx dispatch before calling `Px.new` for a regular track.
2. **Detect the SoundFont.** Add `Px.prResolveSoundfont(instrument, variant)` in a Px class extension. For `sf_`, look up the normalized group and select its variant. For `sf/`, look up the exact address. Handle both String and Symbol selectors at the existing `prMissingSynthDef` validation point in `Px.new`. For an unknown name, missing bank or invalid index, report the selector and the available choices. Preserve ordinary SynthDef lookup for other names, normal Dx routing, and the separate `play:`, `loop:`, `grain:` and MIDI paths. Keep the original selector for display, re-evaluation and stopping, and use the resolved preset for playback.
3. **Resolve the note when it plays.** In `Px.prCreatePdef`, attach SoundFont event handling to the evaluated Pbind. Use the event's final pitch, including transposition, and each chord member independently. For this example the reader selects every preset/instrument zone covering key 48 and the note's velocity. Read the evaluated velocity using the rules above. Preserve rests, strums, timing offsets and note-offs. For per-event instrument selectors, reuse the catalog resolver after the selector stream yields a value. Prepare finite candidate sets ahead of playback. For an open-ended stream, require its SoundFont choices to be preloaded and report an unready selection without blocking the clock.
4. **Play one voice per matching layer.** Add the shared internal SynthDef `\playSoundfont` in `SynthDefs/PlaySoundfont.scd`. Pass buffer references, sample bounds, tuning, loop mode and bounds, volume envelope, attenuation, pan, gate, amp and the event's output bus. Use a phase-driven `BufRd` for attack, looping and release reading. Honor the SF2 modes for one-shot, continuous loop and loop-until-release playback. Use fixed mono readers for the left and right buffers, pair linked samples once, and position mono zones according to their pan. Account for the source and server sample rates exactly once. Each voice releases and frees itself. `dur: 1` spaces hits one beat apart. Existing Px sustain and legato determine gate length. Route through the track Ndef, its effects and the master mixer.

## Implementation order

1. Add the catalog and SF2 reader. Validate RIFF chunk boundaries and terminal records, traverse preset and instrument global/local zones and apply SF2 inheritance and generator rules. Read key/velocity ranges, sample offsets, root key and pitch correction, coarse/fine tuning, scale tuning, channel links, loops, gain, pan and volume envelopes. Start with uncompressed SF2 PCM and explicitly report unsupported formats or synthesis features. Document the supported subset before release.
2. Prepare only sample regions used by selected presets. Decode to SC buffer values in bounded batches; retain sample rate and frame units. Share buffers across zones and tracks. Wait for the server's completion before publishing a ready preset. A failed or superseded load must leave the previous playing pattern intact. Refresh the catalog atomically, defer freeing buffers until active releases finish, and invalidate stale buffer numbers after server restart.
3. Implement the voice and event resolver, using the existing event scheduling and output routing. Cover both normal SynthDef loading and the selective reload path in `Classes/PxMethods.sc`. Keep SoundFont-specific fields out of unrelated synth events.
4. Verify Symbol/String equivalence, implicit and explicit `:0`, index `:2`, invalid indexes and stop declarations. Check normalized name collisions, including punctuation, and equal ordering across different file scan orders. Add an earlier-sorting matching bank and verify that the shorthand order updates while `sf/FluidR3_GM/0/38` still selects the same preset. Repeat with an unrelated user-supplied SF2 using its own names and addresses. Check velocity at zero, the first positive value, 0.5 and 1, the omitted default and patterned velocities. Verify that changing only amplitude preserves zone selection. Check key and velocity layer boundaries, linked stereo, layering, chords, transposition, all loop modes, sustain, tempo, pattern updates, stop/release, effects, missing banks and reload during playback. Regression-check ordinary SynthDefs, drum suffixes and `play:`. Use static inspection and offline bank checks during development. Live listening and `sclang` verification are user-initiated.
5. When implemented, document the loader, selector listing, readiness and playback examples in `HelpSource/Classes/Px.schelp`, the README methods table and the px-agent reference docs.

## Out-of-range playback notice

Report an out-of-range SoundFont note in the SuperCollider Post window when Px attempts to play it, including from a plain `i:` declaration. Use the final MIDI key after transposition, the effective velocity and the preset chosen for that event. Detect misses in the existing layer matching path after rounding the final pitch to the playback key.

```supercollider
2 i: "sf_fretless_bass:1" dur: 2 off: 1 note: \d2 sustain: 0.25 octave: 5;
```

```text
🔴 Pattern 2 sf_fretless_bass:1 MIDI 110 is outside the playable range 0–84
```

Include disjoint key spans when applicable. If the key exists at other velocities, report that the effective velocity has no matching layer. Aggregate the missed keys in a chord into one notice and play the matching notes normally. Skip rests, zero gain, velocity zero and presets that are still loading.

Use the same Post window mechanism as other Px playback messages. Deduplicate repeated misses for the active pattern and rate-limit distinct misses per track. Reset the deduplication state when a declaration replaces the pattern or the track stops. Verify scalar notes, transposed notes, chords, key-range gaps, velocity-layer misses and repeating patterns.
