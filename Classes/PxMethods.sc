+ Px {
  *chop { |dur, drop, seed|
    var hasActiveChop = last.any { |pattern|
      pattern[\chop].isArray and: { pattern[\chop][0] != 0 }
    };

    if (dur.isNil and: { hasActiveChop }) {
      dur = 0;
    };

    if (drop == \jump and: { seed.notNil }) {
      jumpSeed = seed;
    };

    last do: { |pattern|
      pattern[\chop] = [dur ?? 1, drop ?? 0];
    };

    this.prReevaluate;
  }

  *chorus {
    if (chorusPatterns.isNil) {
      ^("💩 Chorus is empty. Please run \"save\"");
    };

    chorusPatterns do: { |pattern| stoppedPatterns.remove(pattern[\id]) };
    this.prReevaluate(chorusPatterns);
  }

  *clear {
    this.prClearSoundfontBrowsers;
    soundfontPending.clear;
    soundfontRefresh = nil;
    chorusPatterns.clear;
    colors.clear;
    cycleOrigins.clear;
    jumpSeed = nil;
    last.clear;
    lastFormatted.clear;
    meterIdMap.clear;
    meterLevels.clear;
    meterNextId = 0;
    midiHoldedNotes.clear;
    mutedPatterns.clear;
    ndefList.clear;
    pausedPatterns.clear;
    seeds.clear;
    shuffleHistory.clear;
    stoppedPatterns.clear;
    Ndef(\px).clear;
  }

  *keep { |ids ... otherIds|
    var groups, keepIds, requested, stopIds;

    if (ids.isNil)
    { ^("🟡 Provide at least one instrument to keep") };

    if (ids.isArray)
    { requested = ids ++ otherIds }
    { requested = [ids] ++ otherIds };

    if (requested.isEmpty or: { requested.any(_.isNil) })
    { ^("🟡 Provide at least one instrument to keep") };

    requested = requested.collect(_.asSymbol);
    groups = requested.collect { |id| this.prGroupIds(id) ?? { [id] } };

    if (groups.any { |group|
      group.isEmpty or: { group.any { |id| last[id].isNil } }
    })
    { ^("🔴 Every keep target must match an active pattern") };

    keepIds = groups.flatten.asSet;
    stopIds = (last.keys.asArray ++ mutedPatterns.keys.asArray ++ lastFormatted.keys.asArray ++ soundfontPending.keys.asArray)
      .asSet.asArray.reject { |id| keepIds.includes(id) };

    keepIds.do { |id| mutedPatterns.removeAt(id) };

    if (stopIds.notEmpty)
    { Px.stop(stopIds) }
    { this.prAutoRefreshGui };
  }

  *loadSynthDefs { |only|
    PathName(("../SynthDefs/").resolveRelative).filesDo{ |file|
      if (only.isNil or: { only.includes(file.fileNameWithoutExtension.asSymbol) })
      { file.fullPath.load };
    };
  }

  *mixer {
    var x, y;

    ~mixer = NdefMixer(Server.default);
    ~mixer.parent.alwaysOnTop_(true);
    ~mixer.switchSize(0);

    x = Window.screenBounds.width - ~mixer.sizes.small.x;
    y = Window.screenBounds.height - ~mixer.sizes.small.y;
    ~mixer.moveTo(x, y);
  }

  *pause { |id|
    id = id.asSymbol;
    soundfontPending.removeAt(id);
    pausedPatterns.add(id);
    fork {
      TempoClock.default.timeToNextBeat(quant).wait;
      if (pausedPatterns.includes(id))
      { Pdef(id).source = nil };
    };
  }

  *play { |fadeTime|
    Ndef(\px).play(fadeTime: fadeTime);
    stoppedPatterns.clear;

    if (last.notEmpty)
    { this.prReevaluate };
  }

  *release { |time, id|
    var anyParam = [id, time];
    var fadeTime = time.isInteger.if(time, 10);

    if (id.isNil or: { id == \all })
    { soundfontPending.clear }
    { soundfontPending.removeAt(id.asSymbol) };

    if (anyParam.includes(\all)) {
      var tdefs = Tdef.all.select { |t| t.isPlaying }.keys;
      tdefs do: { |key| Tdef(key).stop };

      if (~isAnimatronEnabled == true)
      { ~animatronNetAddr.sendMsg("/sc/hush", fadeTime) };

      if (fadeTime == \all)
      { fadeTime = fadeTime };

      Ndef(\x).proxyspace.free(fadeTime);
      Fx.chains = Dictionary.new;

      if (midiOut.notNil) {
        Px.panic;
      };
    };

    if (id.notNil) {
      id = id.asSymbol;
      this.prResetSoundfontBrowser(id, true);
      colors.removeAt(id);
      cycleOrigins.removeAt(id);
      last.removeAt(id);
      lastFormatted.removeAt(id);
      mutedPatterns.removeAt(id);
      ndefList.removeAt(id);
      pausedPatterns.remove(id);
      stoppedPatterns.remove(id);

      meterIdMap = meterIdMap.select { |v| v != id };
      meterLevels.removeAt(id);
      Pdef(id).source = nil;
      this.prScheduleTrackCleanup(id, fadeTime, release: true);
      this.prAutoRefreshGui;

      ^Ndef(id);
    };

    this.prClearSoundfontBrowsers;
    Ndef(\px).free(fadeTime);
    colors = Dictionary.new;
    last = Dictionary.new;
    lastFormatted = Dictionary.new;
    mutedPatterns = Dictionary.new;
    meterIdMap = Dictionary.new;
    meterLevels = Dictionary.new;
    meterNextId = 0;
    pausedPatterns = IdentitySet.new;
    stoppedPatterns = IdentitySet.new;
    this.prAutoRefreshGui;

    fork {
      (fadeTime * 2).wait;

      ndefList.keys do: { |key|
        Fx.remove(key);
        Ndef(key).free(fadeTime);
      };

      Pdef.all do: { |item|
        Pdef(item.key).source = nil;
      };

      if (anyParam.includes(\all)) {
        this.prPrint("When the music is over\nTurn out the lights\nMusic is your only friend\nUntil the end 💀");
      };
    }
  }

  *record {
    if (Server.default.isRecording.not)
    { Server.default.record }
    { Server.default.stopRecording };
  }

  *resume { |id|
    id = id.asSymbol;
    pausedPatterns.remove(id);
    stoppedPatterns.remove(id);
    if (last[id].notNil)
    { this.prReevaluate([last[id]]) };
  }

  *save {
    chorusPatterns = last.copy;
  }

  *set { |key, value|
    last do: { |pattern|
      pattern[key] = value;
    };

    this.prReevaluate;
  }

  *solo { |soloIds ... otherIds|
    var hasCommon;

    if (soloIds == false)
    { ^this.unsolo };

    if (soloIds.isNil)
    { ^("🟡 Provide at least one instrument to solo") };

    if (soloIds.isArray)
    { soloIds = soloIds ++ otherIds }
    { soloIds = [soloIds] ++ otherIds };

    soloIds = soloIds.reject(_.isNil).collect(_.asSymbol);
    soloIds = soloIds.collect { |id| this.prGroupIds(id) ?? { [id] } }.flatten;
    hasCommon = soloIds.any { |id| last.keys.includes(id) };

    if (hasCommon == false)
    { ^("🔴 No matching instruments to solo") };

    last.copy do: { |event|
      if (soloIds.includes(event[\id]) == false)
      { this.prMute(event) };
    };

    this.prAutoRefreshGui;
  }

  *stop { |idArray ... otherIds|
    var tailWait = 2;
    var stopAll = idArray.isNil;

    if (stopAll)
    { ^this.prStopAll };

    if (idArray.isArray)
    { idArray = idArray ++ otherIds }
    { idArray = [idArray] ++ otherIds };

    idArray = idArray.collect(_.asSymbol);

    idArray do: { |id|
      var pattern = last[id] ?? mutedPatterns[id] ?? lastFormatted[id];
      var pdef = Pdef.at(id);
      var pending = soundfontPending.removeAt(id);

      if (pending.isNil and: { pattern.isNil } and: { pdef.isNil or: { pdef.source.isNil } })
      { ^("🔴 Pattern" + id + "does not exist") };

      if (pattern.notNil and: { pattern[\hasGate] == false })
      { this.prChannelNoteOff(pattern[\chan]) };

      this.prResetSoundfontBrowser(id, true);
      cycleOrigins.removeAt(id);
      last.removeAt(id);
      lastFormatted.removeAt(id);
      mutedPatterns.removeAt(id);
      ndefList.removeAt(id);
      pausedPatterns.remove(id);
      stoppedPatterns.remove(id);
      meterIdMap = meterIdMap.select { |v| v != id };
      meterLevels.removeAt(id);
      Pdef(id).source = nil;
      this.prScheduleTrackCleanup(id, this.prStopTailWait(pattern, tailWait));
    };

    this.prAutoRefreshGui;
  }

  *prScheduleTrackCleanup { |id, tailWait, release = false|
    var mixer = Ndef(\px), proxy = Ndef(id);
    var stop = (group: mixer.group, tail: true), writer = proxy.group;

    pendingStops[id] = stop;

    if (release) { proxy.release(tailWait) };

    fork({
      tailWait.wait;

      if (pendingStops[id] === stop) {
        var tracks = ndefList.copy;

        stop[\tail] = false;
        proxy.free(0);

        if (mixer.group === stop[\group] or: { mixer.group.isNil }) {
          pendingStops.keysValuesDo { |key, other|
            if (other[\tail] and: { other[\group] === mixer.group } and: { Ndef(key).isPlaying })
            { tracks[key] = Ndef(key) };
          };

          if (tracks.isEmpty) {
            if (release) { mixer.removeAt(0) } { mixer.clear };
          } {
            mixer.put(0, { Mix.new(tracks.values) }, now: mixer.isPlaying);
          };
        };

        if (writer.isPlaying) { writer.waitForFree };

        this.prWaitForMixerReaders(mixer, stop[\group]);

        if (pendingStops[id] === stop) {
          pendingStops.removeAt(id);
          proxy.clear;
          Fx.remove(id);
        };
      };
    }, SystemClock);
  }

  *prWaitForMixerReaders { |mixer, group|
    var readers, reply, server = mixer.server;

    if (group.isPlaying.not) { ^this };
    if (group !== mixer.group) { ^group.waitForFree };

    reply = OSCFunc({ |msg|
      var ids = Set.new;
      var watcher = NodeWatcher.newFrom(server);

      msg.do { |value, index|
        if (value == -1) { ids.add(msg[index - 1]) };
      };

      mixer.objects.do { |slot| ids.remove(slot.nodeID) };
      readers = ids.collect { |id|
        watcher.nodes[id] ?? { Node.basicNew(server, id).register(true) }
      };
    }, '/g_queryTree.reply', server.addr, argTemplate: [0, group.nodeID]).oneShot;

    protect {
      while { readers.isNil and: { group.isPlaying } } {
        server.sendMsg('/g_queryTree', group.nodeID, 0);
        0.1.wait;
      };
    } {
      reply.free;
    };

    readers.do { |reader|
      if (reader.isPlaying) { reader.waitForFree };
    };
  }

  *prStopAll {
    this.prClearSoundfontBrowsers;
    soundfontPending.clear;
    last.keysValuesDo { |id, event|
      if (event[\hasGate] == false)
      { this.prChannelNoteOff(event[\chan]) };

      stoppedPatterns.add(id.asSymbol);
      Pdef(id).source = nil;
    };

    this.prAutoRefreshGui;
  }

  *prStopTailWait { |pattern, tailWait|
    var clone = pattern !? { |value| value[\clone] };
    var cloneCount = 2, cloneOffset = clone;
    var offset = pattern !? { |value| value[\timingOffset] };

    if (clone.isArray) {
      cloneOffset = clone[0];
      cloneCount = clone[1] ?? 2;
    };

    if (offset.isNumber.not)
    { offset = 0 };

    if (cloneOffset.isNumber.not)
    { cloneOffset = 0 };

    if (cloneCount.isNumber)
    { cloneCount = cloneCount.asInteger.max(0) }
    { cloneCount = 0 };

    ^tailWait + (((cloneOffset.max(0) * (cloneCount - 1).max(0)) + offset.max(0)) * TempoClock.default.beatDur);
  }

  *prSynthDefControlValue { |value|
    if (value.isSequenceableCollection and: { value.isString.not }) {
      ^"[" ++ Array.fill(value.size, { |i|
        this.prSynthDefControlValue(value[i])
      }).join(", ") ++ "]";
    };

    if (value.isFloat)
    { ^value.asStringPrec(6) };

    ^value.asString;
  }

  *synthDef { |synthDef|
    var desc;

    if (synthDef.isNil) {
      SynthDescLib.global.browse;
      ^nil;
    };

    desc = SynthDescLib.global[synthDef];

    if (desc.isNil) {
      "SynthDef not found: %".format(synthDef).warn;
      ^nil;
    };

    desc.controls.reject { |control|
      control.name.isNil or: { control.name == '?' }
    }.collect { |control|
      "% (%)".format(control.name, this.prSynthDefControlValue(control.defaultValue))
    }.join(", ").postln;

    ^nil;
  }

  *tempo { |tempo, withNdef, add|
    if (add.notNil)
    { tempo = (TempoClock.default.tempo * 60) + add };

    if (tempo.isNil) {
      ^("🕰️ Current tempo is" + (TempoClock.tempo * 60));
    };

    tempo = tempo.clip(1, 300) / 60;
    TempoClock.default.tempo = tempo;
    Sx.tempo(tempo);
    thisProcess.interpreter.t = tempo;

    if (withNdef == true) {
      Ndef.all do: { |ndefs|
        ndefs do: { |ndef|
          var isPxNdef = ndef.key != \px and: (Px.last.keys.includes(ndef.key));

          if (isPxNdef == false and: (ndef.key != \x))
          { ndef.rebuild }
        }
      }
    };

    if (add.notNil)
    { ^this.loadSynthDefs(only: [\grainLoop, \loop, \PlayBuf, \PlaySoundfont, \Sx]) };

    ^this.loadSynthDefs;
  }

  *trace { |id, key|
    if (id.isNil)
    { last.keys.do { |k| this.new(last[k]) } }
    {
      this.new(last[id]);

      if (Pdef(id).source.isNil)
      { ^("🟡 Pattern" + id + "is paused") };

      if (key.notNil)
      { Pdef(id).source = Pdef(id).source.collect { |ev| ev[key].postln; ev } }
      { Pdef(id).source = Pdef(id).source.trace };
    };
  }

  *unsolo { |ids ... otherIds|
    var hasCommon, toRestore;

    if (mutedPatterns.isNil || mutedPatterns.isEmpty)
    { ^("🟡 No muted patterns to restore") };

    if (ids.isNil) {
      toRestore = mutedPatterns.copy;
      mutedPatterns = Dictionary.new;
    } {
      if (ids.isArray)
      { ids = ids ++ otherIds }
      { ids = [ids] ++ otherIds };

      ids = ids.reject(_.isNil).collect(_.asSymbol);
      ids = ids.collect { |id| this.prGroupIds(id, mutedPatterns) ?? { [id] } }.flatten;
      hasCommon = ids.any { |id| mutedPatterns.keys.includes(id) };

      if (hasCommon == false)
      { ^("🔴 No matching muted instruments to restore") };

      toRestore = Dictionary.new;

      ids do: { |id|
        if (mutedPatterns[id].notNil) {
          toRestore.put(id, mutedPatterns[id]);
          mutedPatterns.removeAt(id);
        };
      };
    };

    toRestore.keysValuesDo { |id, event|
      last.put(id, event);
    };

    this.prReevaluate(toRestore);
  }

  *vol { |value, id|
    var ndef = id ?? \px;

    if (value.isNil) {
      var vol = Ndef(ndef).vol;
      ^("🔈 Px vol is" + vol);
    } {
      ^Ndef(ndef).vol_(value.clip(0, 3));
    }
  }

  *prGroupIds { |group, source|
    var key = group.asSymbol;
    var machine;

    source = source ?? last;

    if (key == \dx or: { key == \lx })
    { ^source.keys.select { |id| source[id][key] == true }.asArray };

    machine = Dx.prResolveAlias(key);

    if (machine == key) { ^nil };

    ^source.keys.select { |id| source[id][\drumMachine] == machine }.asArray;
  }

  *prMute { |event|
    var id = event[\id];

    soundfontPending.removeAt(id);
    mutedPatterns.put(id, event);

    if (event[\hasGate] == false)
    { this.prChannelNoteOff(event[\chan]) };

    Pdef(id).source = nil;
    last.removeAt(id);
  }
}

