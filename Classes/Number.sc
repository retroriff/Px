+ Number {
  a { |value|
    this.amp(value);
  }

  beat { |value|
    var pairs = Array.new;

    if (value.isNumber)
    { pairs = [\beat, true, \weight, value] };

    if (value.isArray)
    { pairs = [\beat, true, \beatSet, value] }
    { this.prRemoveBeatSetWhenSet };

    this.prDebouncer.enqueue(pairs);
  }

  chop { |value|
    var dur = value;
    var position = 0;

    if (value.isArray) {
      dur = value[0] ?? 1;
      position = value[1] ?? 0;
    };

    if (value.isKindOf(Pattern) or: { value.isKindOf(Symbol) }) {
      dur = nil;
      position = value;
    };

    this.prDebouncer.enqueue([\chop, [dur, position]]);
  }

  clone { |value|
    this.prDebouncer.enqueue([\clone, value]);
  }

  doesNotUnderstand { |selector, args|
    var allKeys = this.prCollectEventKeys ++ this.prCollectSynthDefKeys ++ [\callback, \finish, \length, \name];

    if (allKeys.includes(selector))
    { this.prDebouncer.enqueue([selector, args]) }
    // { ^super.doesNotUnderstand(selector, args) };
    { ("🔴 Method not understood:" + selector).postln };
  }

  dur { |value|
    this.prDebouncer.enqueue([\dur, value]);
  }

  euclid { |value|
    var hits = value[0];
    var total = value[1];
    this.prDebouncer.enqueue([\euclid, [hits, total]]);
  }

  fade { |value|
    this.prFade(value.asSymbol);
  }

  fill { |value|
    var pairs = [\fill, true, \weight, value];
    this.prDebouncer.enqueue(pairs);
  }

  fx { |value|
    var id, names, selector;

    id = this.prDebouncer.pattern !? { |pattern| pattern[\id] };
    names = Fx.prSelectorOptions(value);

    if (value.isArray)
    { names = value };

    if (value.isKindOf(Symbol) or: { value == Nil })
    { names = [value] };

    if (names.isNil or: { names.any { |name| name.isKindOf(Symbol) or: { name == Nil } }.not }) {
      this.prDebouncer.enqueue([\fxSelect, Nil, \fx, value]);
      ^this;
    };

    if (names.any { |name| name != Nil and: { name.isKindOf(Symbol).not } }) {
      "🔴 fx requires effect names or Nil".postln;
      ^this;
    };

    if (names.any { |name| name != Nil and: { Fx.effectNames.includes(name).not or: { [\pan, \vst].includes(name) } } }) {
      "🔴 fx requires available mix effects or Nil".postln;
      ^this;
    };

    selector = value;

    if (value.isKindOf(Symbol) or: { value == Nil })
    { selector = Pseq([value], inf) };

    if (value.isArray)
    { selector = Prand(value, inf) };

    this.prDebouncer.enqueue([\fx, Nil, \fxSelect, selector, \fxMix, Pfunc({ Fx.prAdvanceMixStreams(id); 0 })]);

    names.asSet.do { |name|
      if (name != Nil)
      { this.prDebouncer.fxList.add([name, [], \selector]) };
    };
  }

  gui {
    AppClock.sched(0, { Px.gui; nil })
  }

  human { |delay|
    delay = delay ?? 0.1;
    this.prDebouncer.enqueue([\human, delay.clip(0, 1)]);
  }

  i { |value|
    if (value.isString.not and: { value.isKindOf(Pattern) || value.isArray })
    { this.prPlay(i: value) }
    { this.prPlay(i: value.asSymbol) };
    PxDebouncer.current.prSchedule;
  }

  in { |value|
    this.prFade(\in, value);
  }

  ins { |value|
    this.i(value);
  }

  latency { |value|
    this.prDebouncer.enqueue([\lag, value]);
  }

  off { |value|
    this.prDebouncer.enqueue([\timingOffset, value]);
  }

  grain { |value|
    this.prPlay(grain: value);
    PxDebouncer.current.prSchedule;
  }

  loop { |value|
    this.prPlay(loop: value);
    PxDebouncer.current.prSchedule;
  }

  out { |value|
    if (value.class == Bus)
    { this.prDebouncer.enqueue([\out, value]) }
    { this.prFade(\out, value) };
  }

  play { |value|
    this.prPlay(play: value);
    PxDebouncer.current.prSchedule;
  }

  repeat { |value|
    this.prDebouncer.enqueue([\repeat, value]);
  }

  rest { |value|
    this.prDebouncer.enqueue([\rest, value]);
  }

  seed { |value|
    this.prDebouncer.enqueue([\seed, value]);
  }

  set { |setId|
    var id = this.asSymbol;

    if (this.prHasDrumMachine and: { setId != true }) {
      var resolved = Dx.prResolveAlias(this);
      var pattern = Px.last.detect { |p|
        (p[\drumMachine] == resolved) and: { p[\instrument].asSymbol == setId }
      };

      if (pattern.notNil)
      { id = pattern[\id] };
    };

    PxDebouncer.current = PxDebouncer(this, this.prEditablePattern(id));
  }

  slider { |min, max|
    ^PxSlider(this, min, max);
  }

  stop { |value|
    this.prDebouncer.enqueue([\stop, value]);
  }

  swing { |value|
    this.prDebouncer.enqueue([\swing, value]);
  }

  solo { |value|
    var isSolo = value != 0;
    this.prDebouncer.enqueue([\solo, isSolo]);
  }

  vel { |value|
    this.prDebouncer.enqueue([\sfVelocity, value]);
  }

  weight { |value|
    this.prDebouncer.enqueue([\weight, value.clip(0, 1)]);
  }

  // Functions
  createId { |ins|
    var instrumentWithoutSufix = this.prRemoveSufix(ins);

    if (this.prShouldGenerateDrumMachineId(instrumentWithoutSufix)) {
      ^this.prGenerateDrumMachineId(instrumentWithoutSufix);
    }

    ^this.asSymbol;
  }

  prCreateArrayFromSample { |sample|
    if (sample.isKindOf(Pn) or: { sample.isKindOf(Ptrace) }) {
      var resolved = sample.copy;

      resolved.pattern = this.prCreateArrayFromSample(sample.pattern);

      ^resolved;
    };

    if (sample.isKindOf(ListPattern)) {
      var resolved = sample.copy;

      resolved.list = sample.list.collect { |item| this.prCreateArrayFromSample(item) };

      ^resolved;
    };

    if (sample.isString) {
      var parts = sample.asString.split($:);

      if (parts.size > 1) {
        var file = parts[1];

        case
        { file.asSymbol == \jump }
        { file = \jump }

        { file.asSymbol == \rand }
        { file = \rand }

        { file.asSymbol == \seq }
        { file = \seq }

        { file = file.asInteger };

        ^[parts[0], file];
      }

      ^[parts[0], 0];
    };

    ^sample;
  }

  prCollectEventKeys {
    var parentEventsKeys = Event.parentEvents.keys.collect { |key| Event.parentEvents[key].keys.asArray };
    var partialEventsKeys = Event.partialEvents.keys.collect { |key| Event.partialEvents[key].keys.asArray };

    ^(parentEventsKeys ++ partialEventsKeys).asArray.flat;
  }

  prCollectSynthDefKeys {
    var loopKeys = SynthDescLib.global[\loop].controlNames.asSet;
    var playbufKeys = SynthDescLib.global[\playbuf].controlNames.asSet;
    var grainLoopKeys = if (SynthDescLib.global[\grainLoop].notNil)
      { SynthDescLib.global[\grainLoop].controlNames.asSet } { Set.new };
    var keys = loopKeys ++ playbufKeys ++ grainLoopKeys;
    var currentInstrument;

    if (PxDebouncer.current.notNil and: { PxDebouncer.current.pattern.notNil })
    { currentInstrument = PxDebouncer.current.pattern[\instrument] };

    if (this.prIsValidInstrument(currentInstrument)) {
      keys.addAll(SynthDescLib.global[currentInstrument].controlNames);
    };

    Px.last.do { |event|
      var ins = event[\instrument];

      if (this.prIsValidInstrument(ins)
        and: (event[\play].isNil)
        and: (event[\loop].isNil)
        and: (event[\grain].isNil)) {
        keys.addAll(SynthDescLib.global[ins].controlNames);
      };
    };

    ^keys.asArray;
  }

  prIsValidInstrument { |ins|
    ^ins.notNil
    and: { ins.isKindOf(Pattern).not }
    and: { ins.isArray.not }
    and: { SynthDescLib.global[ins].notNil };
  }

  prShouldGenerateDrumMachineId { |ins|
    ^this.prHasDrumMachine and: (ins.notNil);
  }

  prGenerateDrumMachineId { |ins|
    var drumMachineId = (ins.asString ++ this.asString).asSymbol;
    var resolved = Dx.prResolveAlias(this);
    var findExistingPatternForIns = Px.last.detect({ |pattern|
      pattern[\drumMachine] == resolved and: (pattern[\instrument] == ins);
    });

    if (findExistingPatternForIns.isNil)
    { ^drumMachineId }
    { ^findExistingPatternForIns[\id] };
  }

  prGenerateDrumMachineIntegerId { |drumMachineNumber, patternId|
    var resolved = Dx.prResolveAlias(drumMachineNumber);
    var existingPattern = Px.last.detect({ |pattern|
      pattern[\drumMachine] == resolved and: (pattern[\id] == patternId)
    });

    var existingIds = Px.last
      .select({ |pattern| pattern[\drumMachine] == resolved })
      .collect({ |pattern| pattern[\drumMachineIntegerId] })
      .reject(_.isNil);

    if (existingPattern.notNil and: { existingPattern[\drumMachineIntegerId].notNil })
    { ^existingPattern[\drumMachineIntegerId] };

    if (existingIds.isEmpty)
    { ^(drumMachineNumber * 100) + 1 }
    { ^existingIds.maxItem + 1 };
  }

  prExtractSufix { |value|
    var parts = value.asString.split($:);

    if (parts.size > 1) {
      ^this.prCreateArrayFromSample(value.asString)[1];
    }

    ^nil;
  }

  prHasDrumMachine {
    var isDxPreset = Px.last.any { |pattern|
      pattern[\drumMachine].notNil and: (pattern[\id] == this)
    };

    ^Dx.prResolveAlias(this) != this or: (isDxPreset == true);
  }

  prFade { |direction, time|
    var fade;

    if (time.isNil)
    { fade = direction }
    { fade = [direction, time.clip(0.1, time)] };

    this.prDebouncer.enqueue([\fade, fade]);
  }

  prPreventFadeInWhenPatternExists { |pattern|
    var fadeDirection = if (pattern[\fade].isArray)
    { pattern[\fade][0] }
    { pattern[\fade] };

    if (fadeDirection == \in and: { Px.last[pattern[\id]].notNil })
    { pattern.removeAt(\fade) };
  }

  prPlay { |i, play, loop, grain|
    var instrumentWithoutSufix, oldPending;

    var newPattern = (
      grain: this.prCreateArrayFromSample(grain),
      loop: this.prCreateArrayFromSample(loop),
      play: this.prCreateArrayFromSample(play),
    );

    if (i.isKindOf(Pattern) || i.isArray or: { Px.prIsSoundfont(i) and: { this.prHasDrumMachine.not } }) {
      newPattern[\id] = this.asSymbol;
      newPattern[\instrument] = i;
    } {
      instrumentWithoutSufix = this.prRemoveSufix(i);
      newPattern[\id] = this.createId(i);
      newPattern[\instrument] = instrumentWithoutSufix;

      if (i.asString != instrumentWithoutSufix.asString 
        and: { this.prExtractSufix(i).notNil })
      { newPattern.putAll([\file, this.prExtractSufix(i)]) };
    };

    if (PxDebouncer.current.notNil and: { PxDebouncer.current.original == this }
      and: { PxDebouncer.current.isFullDeclaration.not })
    { oldPending = PxDebouncer.current.prTakePending };

    PxDebouncer.current = PxDebouncer(this, newPattern);
    PxDebouncer.current.isFullDeclaration = true;

    if (oldPending.notNil)
    { oldPending.do { |p| PxDebouncer.current.enqueue(p) } };
  }

  prPlayClass { |newPattern|
    var drumMachinePattern, drumMachineIntegerId;

    this.prPreventFadeInWhenPatternExists(newPattern);

    if (newPattern[\drumMachine].notNil)
    { ^Dx(newPattern) };

    drumMachinePattern = Px.last.detect { |pattern|
      pattern[\id] == this.asSymbol and: (pattern[\drumMachine].notNil)
    };

    if (drumMachinePattern.notNil and: { this.asSymbol != \101 }) {
      drumMachineIntegerId = this.prGenerateDrumMachineIntegerId(this, newPattern[\id]);

      newPattern.putAll([
        \drumMachine, drumMachinePattern[\drumMachine],
        \drumMachineIntegerId, drumMachineIntegerId
      ]);

      ^Dx(newPattern);
    };

    if (this.prHasDrumMachine) {
      var resolvedMachine = Dx.prResolveAlias(this);
      drumMachineIntegerId = this.prGenerateDrumMachineIntegerId(this, newPattern[\id]);

      newPattern.putAll([
        \drumMachine, resolvedMachine,
        \drumMachineIntegerId, drumMachineIntegerId,
        \is101, this.asSymbol == \101
      ]);

      ^Dx(newPattern);
    }

    ^Px(newPattern);
  }

  prRemoveBeatSetWhenSet {
    var id;

    if (PxDebouncer.current.notNil and: { PxDebouncer.current.pattern.notNil })
    { id = PxDebouncer.current.pattern[\id] };

    if (id.notNil and: { Px.last[id].notNil })
    { Px.last[id].removeAt(\beatSet) };
  }

  prRemoveSufix { |name|
    var parts = name.asString.split($:);

    if (parts.size > 1) {
      ^parts[0];
    }

    ^name;
  }

  prUpdatePattern { |pairs, pattern|
    pattern = pattern ?? Px.patternState;

    if (pattern.notNil) {
      if (Px.prSoundfontCandidates(pattern[\instrument]).notEmpty)
      { pattern = pattern.copy };

      pattern.putAll(pairs);

      if (pattern[\fx] === Nil)
      { pattern.removeAt(\fx) };

      ^this.prPlayClass(pattern);
    };
  }

  prEditablePattern { |id|
    var request = Px.prPendingSoundfont(id);

    if (request.notNil)
    { ^request[\pattern] };

    ^Px.last[id];
  }

  prDebouncer {
    if (PxDebouncer.current.isNil
      or: { PxDebouncer.current.original != this })
    { PxDebouncer.current = PxDebouncer(this, this.prEditablePattern(this.asSymbol)) };

    ^PxDebouncer.current;
  }
}
