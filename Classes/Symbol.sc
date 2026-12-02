+ Symbol {
  clear {
    if (this.prNdefExists)
    { Ndef(this).clear }
    { ^this.prNdefNotFound };
  }

  doesNotUnderstand {}

  edit { |atMouse = true|
    var gui, bounds, origin;

    if (this.prNdefExists.not)
    { ^this.prNdefNotFound };

    gui = Ndef(this).edit;

    if (atMouse) {
      bounds = gui.parent.bounds;
      origin = Px.prMouseOrigin(bounds.width, bounds.height);
      gui.moveTo(origin.x, origin.y);
    };
  }

  free {
    if (~isAnimatronEnabled == true)
    { ~animatronNetAddr.sendMsg("/sc/stop", this, 0) };

    if (this.prNdefExists)
    { Ndef(this).free }
    { ^this.prNdefNotFound };
  }

  fx { |name ... args|
    if (name.isKindOf(Symbol).not) { ^this };

    ^Fx(this).performList(name, args);
  }

  get { |key|
    if (this.prNdefExists) {
      if (key.notNil)
      { ^Ndef(this).get(key) }
      { ^this.prGetControls };
    }
    { ^this.prNdefNotFound };
  }

  i { |value|
    var number = this.asInteger;
    var id;

    if (Px.prValidSoundfontStop(this, value).not)
    { ^PxStopDeclaration.new };

    if (value.isString.not and: { value.isKindOf(Pattern) || value.isArray })
    { id = this }
    { id = number.createId(value) };

    if (this.prHasDrumMachine and: (value == \all))
    { this.prStopDrumMachineInstruments }
    { Px.stop(id) };

    ^PxStopDeclaration.new;
  }

  in { |fadeTime|
    FadeIn(this, fadeTime);
  }

  grain { |value|
    Px.stop(this);
  }

  loop { |value|
    Px.stop(this);
  }

  play { |value|
    if (value.isNil) {
      if (~isAnimatronEnabled == true)
      { ~animatronNetAddr.sendMsg("/sc/start", this, 0) };

      ^Ndef(this).play(fadeTime: 0);
    } {
      Px.stop(this);
    };
  }

  // Overwrites SC default Symbol behaviour
  repeat {}

  out { |fadeTime|
    FadeOut(this, fadeTime);
  }

  qset { |... args|
    this.prScheduleQuantized({
      Ndef(this).set(*args);
    });
  }

  rebuild {
    Ndef(this).rebuild;
  }

  set { |... args|
    if (this.prNdefExists)
    { Ndef(this).set(*args) }
    { ^this.prNdefNotFound };
  }

  stop { |fadeTime|
    var isNdef = this.prNdefExists;
    var isTdef = Tdef.all.at(this).notNil;

    if (isNdef) {
      ^this.prScheduleQuantized({
        if (~isAnimatronEnabled == true)
        { ~animatronNetAddr.sendMsg("/sc/stop", this, fadeTime ?? 0) };

        Ndef(this).stop(fadeTime ?? 0);
      });
    };

    if (~isAnimatronEnabled == true)
    { ~animatronNetAddr.sendMsg("/sc/stop", this, fadeTime ?? 0) };

    if (isTdef)
    { ^Tdef(this).stop };

    ^this.prNdefNotFound;
  }

  to { |b|
    Crossfader(this, b);
  }

  xset { |... args|
    if (this.prNdefExists)
    { Ndef(this).xset(*args) }
    { ^this.prNdefNotFound };
  }

  prScheduleQuantized { |func|
    var clock = TempoClock.default;
    var nextBeat = clock.nextTimeOnGrid(4);

    clock.schedAbs(nextBeat, {
      func.value;
      nil;
    });
  }
 
  prNdefExists {
    var ndef = Ndef.dictFor(Server.default).at(this);

    ^ndef.notNil and: { ndef.source.notNil };
  }

  prNdefNotFound {
    ^("🟠 Ndef" + this + "doesn't exist");
  }

  prHasDrumMachine {
    ^Dx.prResolveAlias(this.asInteger) != this.asInteger;
  }

  prGetControls {
    var controls, fxNames, filtered;

    if (this.prNdefExists.not) { ^this.prNdefNotFound };

    controls = Ndef(this).controlNames;
    fxNames = Fx.effects.keys;

    if (controls.isNil) { ^"No controls" };

    filtered = controls.reject { |ctrl|
      var name = ctrl.name.asString;

      name.beginsWith("wet") or:
      { fxNames.any { |fx| name.beginsWith(fx.asString) } }
    };

    filtered = filtered.sort { |a, b| a.name < b.name };

    if (filtered.isEmpty) { ^"🟠 \\" ++ this + "has no controls" };

    ^"🎛️" + "\\" ++ this + "controls:" + filtered.collect { |ctrl|
      ctrl.name.asString + "=" + ctrl.defaultValue
    }.join(", ");
  }

  prStopDrumMachineInstruments {
    var patterns = Px.last.copy;

    patterns.do({ |pattern|
      if (pattern[\drumMachine] == Dx.prResolveAlias(this.asInteger))
      { Px.stop(pattern[\id]) };
    });
  }

  chordNotes { |octave = 2|
    var intervals, parsed, root;

    parsed = Nx.parse(this);

    if (parsed.isNil)
    { ^nil };

    root = (parsed[\tonic].asString.toLower ++ octave).asSymbol.midinote;
    intervals = Nx.chords[parsed[\quality]][\intervals];

    ^intervals.collect { |interval| root + interval };
  }

  midinote {
    var str = this.asString;
    var idx, modifier, note, noteMap, octave;

    noteMap = IdentityDictionary[
      \c -> 0, \d -> 2, \e -> 4, \f -> 5,
      \g -> 7, \a -> 9, \b -> 11
    ];

    idx = 0;
    note = noteMap[str[idx].asSymbol];

    if (note.isNil)
    { ^nil };

    idx = idx + 1;
    modifier = 0;

    if (idx < str.size and: { str[idx] == $s })
    { modifier = 1; idx = idx + 1 };

    if (idx < str.size and: { str[idx] == $b })
    { modifier = -1; idx = idx + 1 };

    octave = str[idx..].asInteger;
    ^((octave + 2) * 12) + note + modifier;
  }
}
