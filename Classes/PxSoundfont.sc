+ Px {
  *loadSoundfonts { |path, presets, families|
    var request = Ref("Indexing SoundFonts…");
    soundfontRefresh = request;

    {
      var catalog, discard, folder, previous, rows, selected;
      discard = {
        CmdPeriod.remove(discard);

        if (soundfontRefresh === request)
        { soundfontRefresh = nil };

        if (catalog.notNil and: { catalog !== soundfonts }) {
          catalog.retire;
          catalog = nil;
        };
      };
      CmdPeriod.add(discard);

      {
        folder = path.standardizePath;
        rows = PxSoundfontReader.prCatalog(folder);

        if (soundfontRefresh === request) {
          catalog = PxSoundfontCatalog(rows);
          selected = catalog.prPreloadRows(presets, families);
          catalog.prepare(selected, { |count, total|
            if (soundfontRefresh !== request)
            { Error("SoundFont loading superseded").throw };

            request.value = "Preloading: %/% presets".format(count, total);
          });

          if (soundfontRefresh === request) {
            previous = soundfonts;
            soundfonts = catalog;
            soundfontPath = folder;
            previous !? { previous.retire };
          };
        };
      }.try { |error|
        if (soundfontRefresh === request)
        { error.errorString.postln };
      };

      discard.value;
    }.fork(AppClock);
  }

  *prPendingSoundfont { |id|
    ^soundfontPending[id];
  }

  *prIsSoundfont { |value|
    if (value.isString.not and: { value.isKindOf(Symbol).not })
    { ^false };

    ^value.asString.beginsWith("sf_") or: { value.asString.beginsWith("sf/") };
  }

  *prResolveSoundfont { |instrument, variant, reportLimit|
    if (soundfonts.isNil) {
      ("No SoundFont catalog for" + instrument + "— call Px.loadSoundfonts").error;
      ^nil;
    };

    ^soundfonts.resolve(instrument, variant, reportLimit: reportLimit);
  }

  *prSoundfontCandidates { |value|
    if (value.isKindOf(FilterPattern) and: {
      [Pclutch, Pdrop, Pdup, Pfin, Pn, Preject, Pseed, Pselect, Pstutter, Ptrace, Pwhile].any { |wrapper|
        value.isKindOf(wrapper)
      }
    })
    { ^this.prSoundfontCandidates(value.pattern) };

    if (value.isKindOf(ListPattern))
    { value = value.list };

    if (value.isArray and: { value.isString.not })
    { ^value.collect { |item| this.prSoundfontCandidates(item) }.reduce('++') ?? [] };

    if (value.isKindOf(Pattern) or: { this.prIsSoundfont(value) })
    { ^[value] };

    ^[];
  }

  *prAwaitSoundfonts { |pattern|
    var catalog = soundfonts, id = pattern[\id], request, rows, selectors;
    var instrument = pattern[\instrument];

    if (this.prSeparateInstrument(pattern))
    { ^false };

    selectors = this.prSoundfontCandidates(instrument).reject(_.isKindOf(Pattern));

    if (selectors.isEmpty)
    { ^false };

    rows = selectors.collect { |selector| this.prResolveSoundfont(selector, reportLimit: false) }.flatten;

    if (rows.any(_.isNil))
    { ^true };

    if (catalog.valid.not) {
      "SoundFont server restarted; reload the catalog".error;
      ^true;
    };

    if (rows.every { |row| catalog.prepared(row).notNil })
    { ^false };

    request = (pattern: pattern);
    soundfontPending[id] = request;

    {
      {
        catalog.prepare(rows);

        if (soundfontPending[id] === request and: { soundfonts === catalog } and: { catalog.valid }) {
          request[\activate].value;
          this.new(pattern);
          request[\after].value;
        };
      }.try { |error| error.errorString.postln };

      if (soundfontPending[id] === request)
      { soundfontPending.removeAt(id) };
    }.fork(AppClock);

    ^true;
  }

  *prValidSoundfontStop { |id, value|
    var active, known;
    var choices = this.prSoundfontCandidates(value).reject(_.isKindOf(Pattern));

    if (choices.isEmpty or: { id.asInteger.prHasDrumMachine })
    { ^true };

    active = this.prSoundfontCandidates((lastFormatted[id] ?? ())[\instrument]);
    known = active.reject(_.isKindOf(Pattern)).collect { |item| PxSoundfontCatalog.prSelectorKey(item) };
    ^choices.every { |selector|
      known.includesEqual(PxSoundfontCatalog.prSelectorKey(selector))
      or: { this.prResolveSoundfont(selector).notNil }
    };
  }

  *prRestoreSynthVelocity { |event|
    var instrument = event[\instrument];
    var velocity = event.removeAt(\sfVelocity);

    if (velocity.notNil and: { instrument.isKindOf(Symbol) or: { instrument.isString } }) {
      var desc = SynthDescLib.global[instrument.asSymbol];

      if (desc.notNil and: { desc.controlNames.includes(\vel) })
      { event[\vel] = velocity };
    };
  }

  *prMayPlaySoundfont { |pattern|
    ^this.prSeparateInstrument(pattern).not and: { this.prSoundfontCandidates(pattern[\instrument]).notEmpty };
  }

  *prSoundfontVariantIndices { |key, size, pattern|
    var indices = (0 .. (size - 1));
    var seed;

    if (size == 1 or: { key.endsWith(":seq") })
    { ^Pseq(indices, inf) };

    if (pattern[\seed] == \rand)
    { ^Pxrand(indices, inf) };

    seed = this.prGetPatternSeed(pattern);
    ^Pseq(Pseed(seed, Prand(indices, inf)).asStream.nextN(8), inf);
  }

  *prSoundfontPattern { |pattern, pbind|
    var catalog = soundfonts, instrument = pattern[\instrument];
    var pinned = Dictionary.new, reportedLimits = Set.new, wrapped;
    var reportLimit = { |group|
      var first = reportedLimits.includes(group).not;
      reportedLimits.add(group);
      first;
    };

    if (this.prMayPlaySoundfont(pattern).not)
    { ^pbind };

    this.prSoundfontCandidates(instrument).reject(_.isKindOf(Pattern)).do { |selector|
      pinned[selector.asString] = catalog.resolve(selector, reportLimit: reportLimit);
    };

    wrapped = Plazy {
      var streams = Dictionary.new;
      pbind.collect { |event|
        var active = soundfontBrowsers[pattern[\id]] !? { |state| state[\active] };
        var row, selector = event[\instrument];

        if ((this.prIsSoundfont(selector) or: { active.notNil }) and: { (event[\type] ?? \note) == \note }) {
          var key = selector.asString;
          var selectedCatalog = catalog;

          if (active.notNil) {
            selectedCatalog = active[\catalog];
            row = active[\row];
            event[\sfGain] = active[\settings][\amp];
            event[\sfOctave] = active[\settings][\octave];

            if (active[\settings][\velocity].notNil)
            { event[\sfVelocity] = active[\settings][\velocity] / 127 };
          } {
            row = pinned[key];
          };

          if (row.isNil) {
            selectedCatalog = soundfonts;
            row = selectedCatalog !? { selectedCatalog.resolve(selector, report: false, reportLimit: reportLimit) };
          };

          if (row.isArray) {
            var entry = streams[key];

            if (entry.isNil or: { entry[0] !== row }) {
              entry = [row, this.prSoundfontVariantIndices(key, row.size, pattern).asStream];
              streams[key] = entry;
            };

            row = row[entry[1].next];
          };

          if (row.notNil and: { selectedCatalog.prepared(row).notNil }) {
            event[\sfCatalog] = selectedCatalog;
            event[\sfLayers] = selectedCatalog.prepared(row);
            event[\sfSelector] = row["address"];
            event[\type] = \pxSoundfont;
          } {
            event[\type] = \rest;
          };
        } {
          this.prRestoreSynthVelocity(event);
        };

        event;
      };
    };

    if (pinned.notEmpty)
    { wrapped = catalog.bind(pattern[\id], wrapped) };

    ^wrapped;
  }

  *prPlaySoundfont { |event, server|
    var amp, beatSeconds, channels, frequencies, lag, misses = List.new, offset, pan, strum, sustain, velocity;

    if (event.isRest)
    { ^this };

    velocity = event[\sfVelocity] ?? (100 / 127);

    if (velocity.isNumber.not or: { velocity <= 0 })
    { ^this };

    velocity = (velocity.clip(0, 1) * 127).round.asInteger.max(1);
    amp = event[\amp].value * (event[\sfGain] ?? 1);
    beatSeconds = thisThread.clock.tryPerform(\beatDur) ?? 1;
    frequencies = event[\detunedFreq].value * (2 ** (event[\sfOctave] ?? 0));
    lag = event[\lag];
    offset = event[\timingOffset];
    pan = event[\pan] ?? 0;
    strum = event[\strum];
    sustain = event[\sustain].value;
    channels = [frequencies, amp, pan, sustain, lag, offset].flop;

    channels.do { |channel, index|
      var freq, gain, length, onset, position, sustainSeconds = -1, wait;
      var order = index;
      #freq, gain, position, length, wait, onset = channel;

      if (strum < 0)
      { order = channels.size - 1 - index };

      if (event[\strumEndsTogether])
      { length = (length - (order * strum.abs)).max(0) };

      if (event[\sendGate] != false)
      { sustainSeconds = length.max(0) * beatSeconds };

      if (freq.isNumber and: { freq > 0 } and: { gain != 0 }) {
        var pitch = freq.cpsmidi;
        var key = pitch.round.asInteger;
        var layers = event[\sfLayers].select { |layer|
          key.inclusivelyBetween(layer[\keyLo], layer[\keyHi])
          and: { velocity.inclusivelyBetween(layer[\velLo], layer[\velHi]) };
        };

        if (layers.isEmpty)
        { misses.add(key) };

        layers.do { |layer|
          var voice = event.copy;
          var tone = pitch, vel = velocity;

          if (layer[\fixedKey] >= 0)
          { tone = layer[\fixedKey] };

          if (layer[\fixedVel] >= 0)
          { vel = layer[\fixedVel] };

          voice.putAll((
            amp: gain * (vel / 127).squared * (layer[\attenuation] * -0.1).dbamp,
            attack: this.prSoundfontSeconds(layer[\attack]),
            decay: this.prSoundfontSeconds(layer[\decay], layer[\keyDecay], tone),
            delay: this.prSoundfontSeconds(layer[\delay]),
            freq: freq, hold: this.prSoundfontSeconds(layer[\hold], layer[\keyHold], tone),
            instrument: \playSoundfont, lag: wait, left: layer[\left].bufnum,
            loopEnd: layer[\loopEnd], loopStart: layer[\loopStart], mode: layer[\mode],
            pan: (position + (layer[\zonePan] / 500)).clip(-1, 1),
            ratio: (((tone - layer[\root]) * layer[\scale] + layer[\tune]) / 100).midiratio,
            release: this.prSoundfontSeconds(layer[\release]), right: layer[\right].bufnum,
            rightPan: (position + ((layer[\rightPan] ?? 0) / 500)).clip(-1, 1),
            sendGate: false, stereo: layer[\rightPan].notNil.binaryValue, strum: 0,
            sustain: length, sustainCB: layer[\sustainCB], sustainSeconds: sustainSeconds,
            timingOffset: onset + (order * strum.abs), type: \note
          ));
          voice.use { voice[\eventTypes][\note].value(server) };
          voice[\id].do { |nodeID|
            var release = event[\sfCatalog].retain;
            Synth.basicNew(\playSoundfont, server, nodeID).onFree(release);
          };
        };
      };
    };

    if (misses.notEmpty)
    { this.prSoundfontRangeNotice(event, misses.asSet.asArray.sort, velocity) };
  }

  *prSoundfontRangeNotice { |event, keys, velocity|
    var id = event[\id];
    var notice = soundfontNotices[id];
    var signature = [event[\sfSelector], keys, velocity];
    var spans, text, zones;

    if (notice.isNil) {
      notice = (seen: Set.new, time: -inf);
      soundfontNotices[id] = notice;
    };

    if (notice[\seen].includes(signature) or: { (Main.elapsedTime - notice[\time]) < 1 })
    { ^this };

    zones = event[\sfLayers].collect { |layer| [layer[\keyLo], layer[\keyHi], layer[\velLo], layer[\velHi]] };
    spans = PxSoundfontCatalog.prSpans(zones, velocity);
    text = "🔴 Pattern % % MIDI % has no layer at velocity %. Playable range: %".format(
      id, event[\sfSelector], keys.join(", "), velocity, this.prSoundfontSpanText(spans)
    );
    this.prPrint(text);
    notice[\seen].add(signature);
    notice[\time] = Main.elapsedTime;
  }

  *prSoundfontSeconds { |timecents, scale = 0, key = 60|
    if (timecents <= -32768)
    { ^0 };

    ^2 ** ((timecents + (scale * (60 - key))).clip(-12000, 8000) / 1200);
  }
}
