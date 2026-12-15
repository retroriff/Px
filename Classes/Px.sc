/*
TODO: Rand degree from old examples files doesn't work anymore, should we deprecate it?
  909 i: \oh dur: 0.25 beat: 0.7 amp: 0.4 degree: \rand length: 3;
*/
Px {
  classvar <>chorusPatterns;
  classvar <>colors;
  classvar <>cycleOrigins;
  classvar <defaultAmp;
  classvar <drumMachinesPath;
  classvar <jumpSeed;
  classvar <>last;
  classvar <>lastFormatted;
  classvar <masterLevels;
  classvar <masterMeterFunc;
  classvar <masterMeterRoutine;
  classvar <masterMeterSynth;
  classvar <>masterMeterViews;
  classvar <masterPeaks;
  classvar <>maxQuant;
  classvar <meterFunc;
  classvar <meterIdMap;
  classvar <meterLevels;
  classvar <meterNextId;
  classvar <meterRoutine;
  classvar <meterViews;
  classvar <>meterWindow;
  classvar <midiClient;
  classvar <>midiHoldedNotes;
  classvar <midiOut;
  classvar <>mutedPatterns;
  classvar <>ndefList;
  classvar <>patternState;
  classvar <patternViews;
  classvar <>pausedPatterns;
  classvar pendingStops;
  classvar <>quant;
  classvar <samplesDict;
  classvar <samplesPath;
  classvar <seeds;
  classvar <shuffleHistory;
  classvar <>skipFillCascade;
  classvar soundfontBrowsers;
  classvar soundfontNotices;
  classvar soundfontPath;
  classvar soundfontPending;
  classvar soundfontRefresh;
  classvar soundfonts;
  classvar <>stoppedPatterns;
  classvar <>window;
  classvar <windowWidth;
  classvar <windowHeight;

  *initClass {
    chorusPatterns = Dictionary.new;
    colors = Dictionary.new;
    cycleOrigins = Dictionary.new;
    defaultAmp = 0.3;
    last = Dictionary.new;
    lastFormatted = Dictionary.new;
    masterLevels = [0, 0];
    masterPeaks = [0, 0];
    maxQuant = 16;
    meterIdMap = Dictionary.new;
    meterLevels = Dictionary.new;
    meterNextId = 0;
    midiHoldedNotes = Dictionary.new;
    patternViews = Dictionary.new;
    mutedPatterns = Dictionary.new;
    ndefList = Dictionary.new;
    pausedPatterns = IdentitySet.new;
    pendingStops = IdentityDictionary.new;
    quant = 4;
    seeds = Dictionary.new;
    shuffleHistory = Dictionary.new;
    skipFillCascade = false;
    soundfontBrowsers = IdentityDictionary.new;
    soundfontNotices = IdentityDictionary.new;
    soundfontPending = IdentityDictionary.new;
    stoppedPatterns = IdentitySet.new;
    Class.initClassTree(Event);
    Event.addEventType(\pxSoundfont, { |server| Px.prPlaySoundfont(currentEnvironment, server) });
    windowWidth = 68;
    windowHeight = 350.min(Window.screenBounds.height / 4);

    this.prStartMeterListener;

    CmdPeriod.add {
      pendingStops.clear;
      this.clear;
    };

    ServerBoot.add {
      this.prStartMeterListener;
      this.listen;
      this.loadSynthDefs;
      thisProcess.interpreter.t = TempoClock.default.tempo;
    };
  }

  *new { |newPattern|
    var isNewNdef, pattern, pdef, playList;
    var missingSynthDef;
    var previousPattern = last[newPattern[\id]];
    var previousRhythm = previousPattern !? { previousPattern[\rhythmBeats] ?? previousPattern[\totalBeats] };

    soundfontPending.removeAt(newPattern[\id]);
    missingSynthDef = this.prMissingSynthDef(newPattern);

    if (missingSynthDef.notNil) {
      this.prPrint("🔴 SynthDef not found:" + missingSynthDef);
      ^false;
    };

    if (this.prAwaitSoundfonts(newPattern))
    { ^false };

    this.prInitializeDictionaries(newPattern);
    this.prHandleSoloPattern(newPattern);

    pattern = this.prCreateBufInstruments(newPattern);

    if (pattern[\bufMissing] != true) {
      pattern = this.prCreateInstrument(pattern);
      pattern = this.prCreateLoops(pattern);
    };

    if (pattern[\bufMissing] == true) {
      if (previousPattern.notNil)
      { last[pattern[\id]] = previousPattern }
      { last.removeAt(pattern[\id]) };

      ^this;
    };

    pattern = this.prCreateAmp(pattern);
    pattern = this.prCreateDur(pattern);
    pattern = this.prCreatePan(pattern);
    pattern = this.prCreateDegrees(pattern);
    pattern = this.prCreateOctaves(pattern);
    pattern = this.prCreateMidi(pattern);

    pendingStops.removeAt(pattern[\id]);
    isNewNdef = ndefList[pattern[\id]].isNil;
    pdef = this.prCreatePdef(pattern);
    playList = this.prCreatePlayList(pattern[\id], pdef);

    if (Ndef(\px).isPlaying.not)
    { Ndef(\px).quant_(quant).play };

    if (isNewNdef)
    { Ndef(\px)[0] = { Mix.new(playList.values) } };

    if (isNewNdef and: { pattern[\chan].isNil }) {
      var meterId = meterNextId;
      meterNextId = meterNextId + 1;
      meterIdMap[meterId] = pattern[\id];

      fork {
        Server.default.sync;

        this.prAddMeter(pattern[\id], meterId, "/pxMeter");
      };
    };

    lastFormatted[newPattern[\id]] = pattern;

    this.prRemoveFinitePatternFromLast(pattern);
    this.prAutoRefreshGui;

    if (skipFillCascade.not and: {
      var currentRhythm = last[pattern[\id]] !? { |p| p[\rhythmBeats] ?? p[\totalBeats] };
      this.prRhythmChanged(previousRhythm, currentRhythm);
    })
    { this.prReevaluateFillDependents(pattern) };
  }

  *prAddMeter { |id, meterId, cmdName|
    var ndef = Ndef(id);

    if (ndef.isNeutral)
    { ndef.initBus(\audio, 2) };

    ndef.filter(100, { |in|
      SendPeakRMS.kr(in, 20, 0.3, cmdName, meterId);
      in;
    });
  }

  *prStartMasterMeter {
    var server = Server.default;

    this.prStopMasterMeter;

    masterMeterFunc = OSCFunc({ |msg|
      masterPeaks = [msg[3] ?? 0, msg[5] ?? 0];
      masterLevels = [msg[4] ?? 0, msg[6] ?? 0];
    }, '/pxMasterMeter');

    if (server.serverRunning.not)
    { ^this };

    masterMeterSynth = SynthDef(\pxMasterMeter, {
      SendPeakRMS.kr(In.ar(0, 2), 20, 3, "/pxMasterMeter");
    }).play(RootNode(server), nil, \addToTail);
  }

  *prStopMasterMeter {
    masterMeterFunc !? { masterMeterFunc.free };

    if (masterMeterSynth.notNil and: { Server.default.serverRunning })
    { masterMeterSynth.free };

    masterMeterFunc = nil;
    masterMeterSynth = nil;
    masterLevels = [0, 0];
    masterPeaks = [0, 0];
  }

  *prStartMeterListener {
    meterFunc !? { meterFunc.free };

    meterFunc = OSCFunc({ |msg|
      var meterId = msg[2].asInteger;
      var peakL = msg[3] ?? 0;
      var peakR = msg[5] ?? peakL;
      var patternId = meterIdMap[meterId];

      if (patternId.notNil)
      { meterLevels[patternId] = max(peakL, peakR) };
    }, '/pxMeter');

    meterFunc.permanent_(true);
  }

  *prCreateAmp { |pattern|
    var amp = pattern[\amp] ?? defaultAmp;
    var repeats = pattern[\repeat] ?? inf;
    var ampPattern, beats;

    if (amp.isKindOf(Pattern)
      and: { pattern[\beat].notNil or: { pattern[\fill].notNil } })
    {
      ampPattern = amp;
      amp = this.prExtractAmpMax(amp);
    };

    if (pattern[\beat].notNil)
    { beats = this.prCreateRhythmBeat(amp, pattern) };

    if (pattern[\fill].notNil)
    { beats = this.prCreateFillFromBeat(amp, pattern) };

    pattern[\amp] = ampPattern ?? amp;
    pattern.removeAt(\ampBeat);

    if (beats.isNil) {
      if (pattern[\amp].isArray)
      { pattern[\amp] = Pseq(pattern[\amp], repeats) };

      ^pattern;
    };

    if (beats.isArray)
    { beats = Pseq(beats, repeats) };

    if (ampPattern.notNil and: { beats.isKindOf(Pattern) })
    { beats = this.prApplyAmpPattern(beats, ampPattern) };

    pattern[\ampBeat] = beats;

    ^pattern;
  }

  *prExtractAmpMax { |amp|
    if (amp.isNumber) { ^amp };

    if (amp.isKindOf(PxSlider)) { ^amp.upperBound };

    if (amp.isKindOf(Pwhite)) { ^this.prExtractAmpMax(amp.hi) };

    if (amp.isKindOf(Pattern) and: { amp.respondsTo(\list) }) {
      var values = amp.list.reject { |x| x.isKindOf(Rest) }.collect { |x|
        this.prExtractAmpMax(x)
      }.select(_.isNumber);

      ^if (values.notEmpty) { values.maxItem } { defaultAmp };
    };

    this.prPrint("🔴 amp" + amp.class + "could not be resolved, using" + defaultAmp);
    ^defaultAmp;
  }

  *prScaleAmp { |amp, ratio|
    if (amp.isKindOf(Rest)) { ^amp };

    if (amp.isNumber) { ^amp * ratio };

    if (amp.isKindOf(Pwhite)) {
      ^Pwhite(
        this.prScaleAmp(amp.lo, ratio),
        this.prScaleAmp(amp.hi, ratio)
      )
    };

    if (amp.isKindOf(Pattern) and: { amp.respondsTo(\list) }) {
      amp.list = amp.list.collect { |x| this.prScaleAmp(x, ratio) };
      ^amp
    };

    ^amp;
  }

  *prCreateChop { |pattern, pbindef|
    var dur, position;

    if (pattern[\chop].isArray.not)
    { ^pbindef };

    dur = pattern[\chop][0];
    position = pattern[\chop][1] ?? 0;

    if (dur == 0)
    { ^pbindef };

    if (pattern[\instrument] == \loop or: { pattern[\instrument] == \grainLoop })
    { ^this.prCreateLoopChop(pattern, pbindef, dur ?? { this.prLoopBeats(pattern) / 4 }, position) };

    if (position == \jump)
    { ^this.prCreateJumpChop(pattern, pbindef, (dur ?? 1).max(0.25)) };

    if (dur.isNil)
    { ^pbindef };

    if (position.isNumber.not)
    { position = 0 };

    ^Pseq([
      Pfindur(dur.max(0.25), Pdrop(position, pbindef))
    ], inf);
  }

  *prCreateJumpChop { |pattern, pbindef, dur|
    var stepDurs = this.prJumpStepDurs(pattern);
    var lag = pattern[\timingOffset];
    var tolerance = 0.001;
    var onsets, slots;

    if (stepDurs.isNil)
    { ^Pseq([Pfindur(dur, pbindef)], inf) };

    if (lag.isNumber)
    { pbindef = Pbindf(pbindef, \timingOffset, 0) }
    { lag = 0 };

    onsets = this.prEventOnsets(stepDurs, maxQuant);
    slots = this.prJumpSlots(dur);

    ^Plazy {
      var origin = thisThread.beats;

      Pn(Plazy {
        var start = (this.prJumpTarget(slots, dur) - origin - lag).mod(maxQuant);
        var event = onsets.indexOfGreaterThan(start - tolerance);
        var gap = (onsets[event] - start).max(0);
        var lead = if (gap > tolerance) { [Pbind(\dur, Pseq([Rest(gap)]))] } { [] };

        Pfindur(dur, Pseq(lead ++ [Pdrop(event, pbindef), Pbind(\dur, Rest(dur))]))
      }, inf)
    };
  }

  *prJumpStepDurs { |pattern|
    var durStep = pattern[\durStep];
    var stepDurs;

    if (pattern[\euclid].notNil)
    { ^nil };

    case
    { durStep.isNumber }
    { stepDurs = [durStep] }

    { durStep.isKindOf(Pseq) and: { durStep.list.every(_.isNumber) } }
    { stepDurs = durStep.list }

    { ^nil };

    if (stepDurs.any { |step| step <= 0 })
    { ^nil };

    ^stepDurs;
  }

  *prEventOnsets { |stepDurs, window|
    var onsets = List[0];
    var beats = 0;

    while { beats < window } {
      beats = beats + stepDurs.wrapAt(onsets.size - 1);
      onsets.add(beats);
    };

    ^onsets.asArray;
  }

  *prJumpSlots { |dur|
    var slots = (maxQuant / dur).round.max(1).asInteger;

    jumpSeed = jumpSeed ?? { this.prGenerateRandNumber(\jump) };

    ^Pseed(jumpSeed, Pwhite(0, slots - 1)).asStream.nextN(slots);
  }

  *prJumpTarget { |slots, dur|
    var slot = (thisThread.beats / dur).round.asInteger;

    ^slots.wrapAt(slot) * dur;
  }

  *prCreateLoopChop { |pattern, pbindef, dur, position|
    pbindef = Pbindf(pbindef,
      \beats, pattern[\beats] ?? pattern[\dur],
      \dur, dur
    );

    if (position == \jump)
    { ^this.prCreateLoopJump(pattern, pbindef, dur.max(0.25)) };

    pbindef = Pseq([Pfindur(dur.max(0.25), pbindef)], inf);

    case
    { position == \seq }
    { position = this.prCreateShuffledSlices(pattern, dur) }

    { position.isArray }
    { position = Pseq(position, inf) }

    { position.isNumber }
    { position = position.mod(1) };

    if (position == 0)
    { ^pbindef };

    ^Pbindf(pbindef, \start, position.asStream);
  }

  *prCreateLoopJump { |pattern, pbindef, dur|
    var loopBeats = this.prLoopBeats(pattern);
    var slots = this.prJumpSlots(dur);

    ^Plazy {
      var origin = thisThread.beats;

      Pn(Plazy {
        var position = (this.prJumpTarget(slots, dur) - origin).mod(loopBeats);

        Pfindur(dur, Pbindf(pbindef, \start, position / loopBeats))
      }, inf)
    };
  }

  *prCreateShuffledSlices { |pattern, dur|
    var slices = (this.prLoopBeats(pattern) / dur).round.max(1).asInteger;

    ^Pseed(Pdup(4, Pseq((0..10), inf)), Prand((0..(slices - 1)), slices) / slices);
  }

  *prLoopBeats { |pattern|
    var beats = pattern[\beats] ?? pattern[\dur];

    if (beats.isKindOf(ListPattern))
    { beats = beats.list[0] };

    ^beats;
  }

  *prCreateDur { |pattern|
    var dur = pattern[\dur];
    var hasDur = dur.notNil and: { dur != 0 };

    if (hasDur.not)
    { dur = Pseq([8], pattern[\repeat] ?? 1) };

    if (dur.isArray) {
      var containsString = dur any: { |item| item.isString };
      dur = containsString.if { 1 } { Pseq(dur, inf) };
    };

    if (dur.isString)
    { dur = 1 };

    if (hasDur)
    { pattern[\durStep] = dur }
    { pattern.removeAt(\durStep) };

    if (pattern[\euclid].notNil)
    { dur = Pbjorklund2(pattern[\euclid][0], pattern[\euclid][1]) * dur };

    pattern[\dur] = dur;

    ^this.prHumanize(pattern);
  }

  *prCreateInstrument { |pattern|
    if (pattern[\instrument].isArray and: { this.prIsSoundfont(pattern[\instrument]).not }) {
      pattern[\instrument] = Pseq(pattern[\instrument], pattern[\repeat] ?? inf);
    };

    ^pattern;
  }

  *prCreateFade { |pbindef, fade|
    var defaultFadeTime = 16;
    var direction, fadeTime;

    if (fade.isNil)
    { ^pbindef };

    if (fade.isArray) {
      direction = fade[0];
      fadeTime = fade[1];
    } {
      direction = fade;
      fadeTime = defaultFadeTime;
    };

    if (direction == \in)
    { ^PfadeIn(pbindef, fadeTime) }
    { ^PfadeOut(pbindef, fadeTime) };
  }

  *prCreatePan { |pattern|
    pattern[\pan] = switch (pattern[\pan].asSymbol)

    { \rand }
    { Pwhite(-0.6, 0.6, inf) }

    { \rotate }
    { Pwalk((0..10).normalize(-1, 1), 1, Pseq([1, -1], inf), startPos: 5) }

    { pattern[\pan] };

    ^pattern;
  }

  *prCreateRepeat { |pattern, pbindef|
    var cycleBeats, repeats = pattern[\repeat], restBeats = pattern[\rest] ?? 0;

    if (repeats.isNil or: { restBeats.isNumber.not })
    { ^pbindef };

    cycleBeats = this.prRestCycleBeats(pattern);

    if (cycleBeats.isNil)
    { ^pbindef };

    ^Pfindur((cycleBeats + restBeats) * repeats, pbindef);
  }

  *prPatternQuant { |pattern|
    var id = pattern[\id];
    var previous = lastFormatted[id];
    var cycle;

    if (Pdef(id).source.isNil or: { previous.isNil })
    { ^quant };

    if (previous[\repeat].notNil or: { previous[\stop].notNil })
    { ^quant };

    cycle = this.prCycleBeats(previous);

    if (cycle.isNil or: { cycle <= quant } or: { cycle > maxQuant })
    { ^quant };

    ^[cycle, (cycleOrigins[id] ?? 0) % cycle];
  }

  *prCreatePdef { |pattern|
    var pbindef;
    var id = pattern[\id];
    var pdef = Pdef(id);
    var patternQuant = this.prPatternQuant(pattern);
    var stopBeats = pattern[\stop];
    var bindPattern = pattern.copy;

    bindPattern[\amp] = bindPattern[\ampBeat] ?? bindPattern[\amp];

    bindPattern.removeAt(\ampBeat);
    bindPattern.removeAt(\clone);
    bindPattern.removeAt(\durStep);
    bindPattern.removeAt(\fxSelect);
    bindPattern.removeAt(\repeat);
    bindPattern.removeAt(\rest);
    bindPattern.removeAt(\rhythmBeats);
    bindPattern.removeAt(\stop);
    bindPattern.removeAt(\swing);
    bindPattern.removeAt(\totalBeats);

    if (bindPattern[\sfVelocity].notNil and: { this.prMayPlaySoundfont(pattern).not })
    { this.prRestoreSynthVelocity(bindPattern) };

    pbindef = this.prCreatePlaybackPattern(pattern, bindPattern);

    if (pattern[\midiControl] != 1)
    { pbindef = this.prCreateFade(pbindef, pattern[\fade]) };

    pbindef = this.prCreateRepeat(pattern, pbindef);
    pbindef = this.prCreateSwing(pattern, pbindef);

    if (stopBeats.notNil)
    { pbindef = Pfindur(stopBeats, pbindef) };

    pdef.quant = patternQuant;

    if (this.prIsSilenced(id))
    { ^pdef };

    pbindef = this.prSoundfontPattern(pattern, pbindef);
    pdef.source = pbindef;
    cycleOrigins[id] = patternQuant.asQuant.nextTimeOnGrid(TempoClock.default);

    ^pdef;
  }

  *prHandleSoloPattern { |pattern|
    if (pattern[\solo] == true) {
      pattern.removeAt(\solo);
      last[pattern[\id]].removeAt(\solo);

      if (pattern[\dx] == true)
      { ^Dx.solo(pattern[\id]) }
      { ^Px.solo(pattern[\id]) };
    };
  }

  *prHumanize { |pattern|
    if (pattern[\human].notNil) {
      var delay = pattern[\human] * 0.04;
      pattern[\lag] = Pwhite(delay.neg, delay);
    };

    ^pattern;
  }

  *prInitializeDictionaries { |pattern|
    if (Ndef(\px).isPlaying.not) {
      chorusPatterns.clear;
      colors.clear;
      cycleOrigins.clear;
      last.clear;
      meterIdMap.clear;
      meterLevels.clear;
      meterNextId = 0;
      ndefList.clear;
    };

    last[pattern[\id]] = pattern;
  }

  *prSeparateInstrument { |pattern|
    ^pattern[\chan].notNil
      or: { pattern[\drumMachine].notNil }
      or: { pattern[\play].notNil }
      or: { pattern[\loop].notNil }
      or: { pattern[\grain].notNil };
  }

  *prMissingSynthDef { |pattern|
    var instrument = pattern[\instrument];

    if (pattern[\chan].notNil or: { pattern[\play].notNil } or: { pattern[\loop].notNil }
      or: { pattern[\grain].notNil } or: { this.prIsSoundfont(instrument) })
    { ^nil };

    if (instrument.isArray or: { instrument.isKindOf(ListPattern) }) {
      var names = if (instrument.isArray) { instrument } { instrument.list };

      ^names.detect { |name|
        name.isKindOf(Symbol) and: { this.prIsSoundfont(name).not } and: { SynthDescLib.global[name].isNil }
      };
    };

    if (instrument.isKindOf(Symbol)
      and: { SynthDescLib.global[instrument].isNil })
    { ^instrument };

    ^nil;
  }

  *prIsSilenced { |id|
    ^pausedPatterns.includes(id) or: { stoppedPatterns.includes(id) };
  }

  // A finite Pdef ends its own stream, which also ends the Ndef's player, so the
  // Ndef has to be re-sourced to restart it. Infinite patterns keep playing and
  // pick up the new source on their own — re-sourcing them would reset the stream.
  *prCreatePlayList { |id, pdef|
    var previous = lastFormatted[id];
    var wasFinite = previous.notNil
    and: { previous[\repeat].notNil or: { previous[\stop].notNil } };

    if (ndefList[id].isNil or: wasFinite)
    { ndefList.put(id, Ndef(id, pdef).quant_(quant)) };

    ^ndefList.copy;
  }

  *prPrint { |value|
    value.postln;
  }

  *prReevaluate { |patterns|
    var isFullReevaluation = patterns.isNil;

    patterns = (patterns ?? last).reject { |v| this.prIsSilenced(v[\id]) };

    if (isFullReevaluation) {
      skipFillCascade = true;
      this.prSortedForEvaluation(patterns) do: { |value| this.new(value) };
      skipFillCascade = false;

      ^patterns;
    };

    ^patterns do: { |value, key|
      this.new(value);
    }
  }

  *prSortedForEvaluation { |patterns|
    var drumValues, otherValues;
    var values = patterns.isKindOf(Dictionary).if({ patterns.values }, { patterns.asArray });

    drumValues = values.select { |v| v[\drumMachineIntegerId].notNil };
    otherValues = values.reject { |v| v[\drumMachineIntegerId].notNil };

    drumValues = drumValues.sort({ |a, b| a[\drumMachineIntegerId] < b[\drumMachineIntegerId] });
    otherValues = otherValues.sort({ |a, b| a[\id].asInteger < b[\id].asInteger });

    ^drumValues ++ otherValues;
  }

  *prSortedPatternIds { |patterns|
    var drumMachineIds, otherIds;

    patterns = patterns ?? last;
    drumMachineIds = patterns.select { |pattern|
      pattern[\drumMachine].notNil
    }.keys.asSortedList;
    otherIds = patterns.select { |pattern|
      pattern[\drumMachine].isNil
    }.keys.asArray.sort({ |a, b| a.asInteger < b.asInteger });

    ^drumMachineIds ++ otherIds;
  }

  *prRemoveFinitePatternFromLast { |pattern|
    var hasFadeIn = pattern[\fade].isArray
    and: { pattern[\fade][0] == \in };
    var hasFadeOut = pattern[\fade].isArray
    and: { pattern[\fade][0] == \out };
    var hasEmptyDur = pattern[\dur] == 0
    or: { pattern[\dur].isNil };
    var hasRepeat = pattern[\repeat].notNil;
    var hasStop = pattern[\stop].notNil;

    if (hasFadeIn)
    { last[pattern[\id]].removeAt(\fade) };

    if (hasFadeOut)
    { last.removeAt(pattern[\id]) };

    // Finite patterns leave the active set immediately, but their Ndef keeps
    // sounding until it ends. It stays in ndefList so a Mix rebuild triggered by
    // another pattern still includes it, and its meter slot stays mapped.
    // prCreatePlayList re-sources it when the pattern is evaluated again.
    if (hasRepeat or: hasEmptyDur or: hasStop) {
      cycleOrigins.removeAt(pattern[\id]);
      last.removeAt(pattern[\id]);
    };
  }
}
