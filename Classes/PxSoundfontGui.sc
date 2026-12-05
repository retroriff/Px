+ Px {
  *sf { |id|
    var state;
    id = id.asSymbol;
    state = soundfontBrowsers[id];

    if (state.isNil) {
      state = (branches: Dictionary.new, id: id, settings: Dictionary.new);
      soundfontBrowsers[id] = state;
    };

    if (state[\window].notNil)
    { ^state[\window].front };

    this.prBuildSoundfontWindow(state);
    ^state[\window];
  }

  *prSoundfontTarget { |id|
    var pattern = this.prPatternAt(id);

    if (pattern.isNil or: { stoppedPatterns.includes(id) }
      or: { id.asString.every(_.isDecDigit).not }
      or: { this.prSeparateInstrument(pattern) }
      or: { pattern[\dx] == true } or: { pattern[\lx] == true })
    { ^nil };

    ^pattern;
  }

  *prResetSoundfontBrowser { |id, discard = false|
    var state = soundfontBrowsers[id];
    soundfontNotices.removeAt(id);

    if (state.notNil) {
      state[\active] !? { |active| active[\release].value };
      state[\active] = nil;
      state[\octaveOffset] = 0;
      state[\request] = nil;
      state[\rangeRequest] = nil;
      state[\signature] = nil;
      state[\status] = nil;
      state[\showDefaults] = true;

      if (discard) {
        state[\window] !? { |browserWindow| { browserWindow.close }.defer };
        soundfontBrowsers.removeAt(id);
      };
    };
  }

  *prClearSoundfontBrowsers {
    soundfontBrowsers.keys.copy.do { |id| this.prResetSoundfontBrowser(id, true) };
    soundfontNotices.clear;
  }

  *prSoundfontText { |text|
    ^StaticText().string_(text).stringColor_(Color.white);
  }

  *prBuildSoundfontWindow { |state|
    var browserWindow, columns, controlPanel, controls, detailsPanel, focusedSelection = this.prPrimaryColor;
    var lists, panels, reset, routine, selectorFields, statusLayout, unfocusedSelection = Color.new255(71, 85, 105);
    lists = 3.collect {
      ListView().selectionMode_(\single).fixedSize_(220 @ 220)
      .background_(this.prControlBgColor).stringColor_(Color.white)
      .hiliteColor_(unfocusedSelection).selectedStringColor_(Color.white)
      .focusGainedAction_({ |view|
        if (view.notClosed) {
          view.palette !? { |palette|
            view.palette_(palette.highlight_(focusedSelection).highlightText_(Color.black));
          };
        };
      })
      .focusLostAction_({ |view|
        if (view.notClosed) {
          view.palette !? { |palette|
            view.palette_(palette.highlight_(unfocusedSelection).highlightText_(Color.white));
          };
        };
      });
    };
    state[\lists] = lists;
    state[\rangeView] = this.prSoundfontText("Playable range: select a version").minHeight_(48);
    state[\progressView] = this.prSoundfontText("").minHeight_(18)
    .stringColor_(this.prWarningColor).visible_(false);
    state[\statusView] = this.prSoundfontText("").minHeight_(36);
    state[\addressView] = this.prSoundfontSelectorField;
    state[\selectorView] = this.prSoundfontSelectorField;
    state[\preloadView] = this.prSoundfontSelectorField;
    state[\preloadView].setProperty(\placeholderText, "Select a version");
    state[\addressView].setProperty(\placeholderText, "Select a version");
    state[\selectorView].setProperty(\placeholderText, "No shorthand available");
    selectorFields = VLayout(
      HLayout(this.prSoundfontText("Exact").fixedWidth_(72), state[\addressView]),
      HLayout(this.prSoundfontText("Shorthand").fixedWidth_(72), state[\selectorView]),
      HLayout(this.prSoundfontText("Preload").fixedWidth_(72), state[\preloadView])
    ).margins_(0).spacing_(6);
    columns = HLayout(*["Family", "Preset name", "Version"].collect { |name, index|
      VLayout(this.prSoundfontText(name), lists[index]).margins_(0);
    }).margins_(0).spacing_(10);
    lists.do { |list, index|
      list.keyDownAction_({ |view, char, modifiers, unicode, keycode, key|
        var direction;

        if (key == 16r1000012 or: { key == 16r1000002 })
        { direction = -1 };

        if (key == 16r1000014 or: { key == 16r1000001 })
        { direction = 1 };

        if (direction.notNil)
        { lists[(index + direction).wrap(0, 2)].focus; true }
        { view };
      });
    };
    lists[0].action_({
      if (state[\updating] != true and: { lists[0].value.notNil }) {
        this.prSoundfontNames(state, state[\families][lists[0].value]);
        this.prSelectSoundfont(state);
      };
    });
    lists[1].action_({
      if (state[\updating] != true and: { lists[1].value.notNil }) {
        this.prSoundfontVersions(state, state[\groups][lists[1].value]);
        this.prSelectSoundfont(state);
      };
    });
    lists[2].action_({
      if (state[\updating] != true and: { lists[2].value.notNil }) {
        state[\row] = state[\versions][lists[2].value];
        state[\branches][state[\group]] = state[\row]["address"];
        this.prSelectSoundfont(state);
      };
    });
    controls = HLayout(
      [this.prSoundfontKnob(state, \amp, "Amp", 0, 2, 1), stretch: 1],
      [this.prSoundfontKnob(state, \velocity, "Velocity", 0, 127, 100), stretch: 1],
      [this.prSoundfontKnob(state, \octave, "Octave", -4, 4, 0), stretch: 1]
    ).margins_(0).spacing_(10);
    reset = Button().states_([["Follow pattern", Color.white, this.prButtonBgColor]])
    .action_({ this.prSetSoundfontControl(state, \velocity, nil) });
    state[\reset] = reset;
    controlPanel = this.prSoundfontPanel(VLayout(controls, HLayout(nil, reset, nil).margins_(0)));
    statusLayout = VLayout(state[\progressView], state[\statusView]).margins_(0).spacing_(0);
    detailsPanel = this.prSoundfontPanel(VLayout(statusLayout, selectorFields, state[\rangeView]));
    panels = HLayout([controlPanel, stretch: 1], [detailsPanel, stretch: 1]).margins_(0).spacing_(10);
    browserWindow = Window("SoundFont · Pattern" + state[\id], Rect(140, 160, 708, 530))
    .background_(this.prWindowBgColor).alwaysOnTop_(true)
    .layout_(VLayout(columns, panels).margins_(14).spacing_(10));
    browserWindow.bounds = Rect(140, 160, 708, browserWindow.view.sizeHint.height);
    state[\window] = browserWindow;
    browserWindow.onClose_({
      routine.stop;
      state[\window] = nil;
      state[\lists] = nil;
    });
    state[\signature] = nil;
    state[\showDefaults] = state[\active].isNil;
    routine = {
      loop {
        this.prRefreshSoundfontWindow(state);
        0.3.wait;
      };
    }.fork(AppClock);
    browserWindow.front;
    lists[0].focus;
  }

  *prSoundfontPanel { |layout|
    ^UserView().canFocus_(false)
    .background_(this.prControlBgColor).minWidth_(0).minHeight_(190)
    .layout_(layout.margins_(14).spacing_(12))
    .drawFunc_({ |view|
      var bounds = view.bounds.moveTo(0, 0).insetBy(0.5, 0.5);
      Pen.width = 1;
      Pen.strokeColor = this.prBorderColor;
      Pen.addRect(bounds);
      Pen.stroke;
    });
  }

  *prShowSoundfontStatus { |state|
    var color = Color.white;

    if (state[\window].isNil)
    { ^this };

    if (state[\request].notNil)
    { color = this.prWarningColor };

    if (soundfontRefresh.notNil)
    { state[\progressView].string_(soundfontRefresh.value) };

    state[\progressView].visible_(soundfontRefresh.notNil);
    state[\statusView].string_(state[\status] ?? "").stringColor_(color);
  }

  *prSoundfontSelectorField {
    ^TextField().fixedHeight_(24).minWidth_(0)
    .background_(this.prControlBgColor).stringColor_(Color.white)
    .setProperty(\readOnly, true)
    .focusGainedAction_({ |view| { view.invokeMethod(\selectAll) }.defer(0) });
  }

  *prShowSoundfontSelectors { |state, row|
    var address = "", path, preload = "", selector = "";

    if (row.notNil) {
      address = row["address"].asCompileString;
      path = soundfontPath ?? { row["path"].dirname };
      preload = "Px.loadSoundfonts(%, [%]);".format(path.asCompileString, address);

      if (row["selector"].notEmpty)
      { selector = row["selector"].asCompileString };
    };

    if (state[\addressView].string != address)
    { state[\addressView].string_(address) };

    if (state[\selectorView].string != selector)
    { state[\selectorView].string_(selector) };

    if (state[\preloadView].string != preload)
    { state[\preloadView].string_(preload) };

    state[\addressView].enabled_(address.notEmpty);
    state[\selectorView].enabled_(selector.notEmpty);
    state[\preloadView].enabled_(preload.notEmpty);
  }

  *prSoundfontKnob { |state, key, title, low, high, initial|
    var knob, label;
    label = this.prSoundfontText("").align_(\center);
    knob = Knob().fixedSize_(64 @ 64).mode_(\vert)
    .centered_(key != \velocity).value_(initial.linlin(low, high, 0, 1))
    .color_([this.prControlBgColor, this.prPrimaryColor, this.prControlBgColor, Color.white])
    .action_({ |view|
      var value = view.value.linlin(0, 1, low, high);

      if (key != \amp)
      { value = value.round.asInteger };

      this.prSetSoundfontControl(state, key, value);
    });

    if (key != \amp)
    { knob.keystep_(1 / (high - low)).step_(1 / (high - low)) };

    if (key == \octave)
    { knob.step_(0.005) };

    if (key == \amp or: { key == \octave }) {
      knob.mouseDownAction_({ |view, x, y, modifiers, buttonNumber, clickCount|
        if (buttonNumber == 0 and: { clickCount == 2 })
        { view.valueAction_(0.5); true }
        { view };
      });
    };

    state[key] = knob;
    state[(key.asString ++ "Label").asSymbol] = label;
    ^VLayout(this.prSoundfontText(title).align_(\center), [knob, align: \center], label).margins_(0).spacing_(8);
  }

  *prRefreshSoundfontWindow { |state|
    var catalog = soundfonts, id = state[\id], message, pattern, signature;
    pattern = this.prSoundfontTarget(id);

    if (pattern.isNil)
    { message = "Create a regular pitched Px pattern for this ID first." };

    if (catalog.isNil) {
      message = "Load a catalog with Px.loadSoundfonts(folder) first.";

      if (soundfontRefresh.notNil)
      { message = "Waiting for loading to finish." };
    };

    if (catalog.notNil and: { catalog.valid.not })
    { message = "Audio server restarted. Reload with Px.loadSoundfonts(folder)." };

    state[\lists].do { |list| list.enabled_(message.isNil) };
    [\amp, \velocity, \octave, \reset].do { |key|
      state[key].enabled_(message.isNil and: { state[\row].notNil });
    };

    if (message.notNil) {
      state[\request] = nil;
      state[\rangeRequest] = nil;
      state[\signature] = nil;
      state[\status] = message;
      this.prShowSoundfontStatus(state);
      this.prShowSoundfontSelectors(state, nil);
      ^this;
    };

    signature = [catalog, pattern[\instrument], soundfontPath];

    if (state[\signature] != signature) {
      var row;
      state[\request] = nil;
      state[\catalog] = catalog;
      state[\rows] = catalog.prBrowserRows;
      state[\signature] = signature;

      if (this.prIsSoundfont(pattern[\instrument]))
      { row = catalog.resolve(pattern[\instrument], report: false, reportLimit: false) };

      if (row.isArray)
      { row = nil };

      if (row.notNil)
      { state[\status] = "Selected:" + row["name"] }
      {
        state[\status] = "Select a version to switch this track.";

        if (this.prIsSoundfont(pattern[\instrument]))
        { state[\status] = "Current preset is absent from this catalog. Select a version." };

        if (pattern[\instrument].isKindOf(Pattern)
          or: { pattern[\instrument].isArray and: { pattern[\instrument].isString.not } }
          or: { pattern[\instrument].asString.endsWith(":seq") }
          or: { pattern[\instrument].asString.endsWith(":rand") })
        { state[\status] = "Playing multiple sounds. Select a fixed version." };
      };

      this.prSoundfontFamilies(state, row);
      this.prShowSoundfontControls(state);
      this.prShowSoundfontRange(state);
    };

    if (state[\velocitySource] != pattern[\sfVelocity]) {
      state[\velocitySource] = pattern[\sfVelocity];
      this.prShowSoundfontControls(state);
      this.prShowSoundfontRange(state);
    };

    this.prShowSoundfontStatus(state);
  }

  *prSoundfontGroup { |row|
    if (row["selector"].isEmpty)
    { ^row["address"] };

    ^row["selector"].split($:).first;
  }

  *prSoundfontFamilies { |state, row|
    var families = state[\rows].collect { |item| item["family"] ?? "Other" }.asSet.asArray.sort;
    var family = row !? { row["family"] ?? "Other" };
    family = family ?? state[\family];

    if (families.includesEqual(family).not)
    { family = families.first };

    if (row.notNil) {
      var group = this.prSoundfontGroup(row);
      state[\branches][family] = group;
      state[\branches][group] = row["address"];
    };

    state[\families] = families;
    state[\updating] = true;
    state[\lists][0].items_(families).value_(families.indexOfEqual(family));
    this.prSoundfontNames(state, family);
    state[\updating] = false;
  }

  *prSoundfontNames { |state, family|
    var groups, names = Dictionary.new;
    var selected = state[\branches][family], updating = state[\updating];
    state[\updating] = true;
    state[\family] = family;
    state[\rows].select { |row| (row["family"] ?? "Other") == family }.do { |row|
      names[this.prSoundfontGroup(row)] = row["name"];
    };
    groups = names.keys.asArray.sort { |a, b| names[a].toLower < names[b].toLower };

    if (groups.includesEqual(selected).not)
    { selected = groups.first };

    state[\groups] = groups;
    state[\lists][1].items_(groups.collect { |group| names[group] })
    .value_(groups.indexOfEqual(selected));
    this.prSoundfontVersions(state, selected);
    state[\updating] = updating;
  }

  *prSoundfontVersions { |state, group|
    var labels, selected, updating = state[\updating], versions;
    state[\updating] = true;
    versions = state[\rows].select { |row|
      this.prSoundfontGroup(row) == group
    };
    selected = versions.detectIndex { |row| row["address"] == state[\branches][group] } ?? 0;
    labels = versions.collect { |row|
      var file = PathName(row["path"]).fileNameWithoutExtension;
      var label = file;

      if (row["selector"].notEmpty)
      { label = label + "(:" ++ row["selector"].split($:).last ++ ")" };

      if (versions.count { |item| item["path"] == row["path"] } > 1)
      { label = label + "[%/%]".format(row["bank"], row["program"]) };

      label + "·" + row["name"];
    };
    state[\branches][state[\family]] = group;
    state[\group] = group;
    state[\versions] = versions;
    state[\lists][2].items_(labels).value_(selected);
    state[\row] = versions[selected];
    state[\updating] = updating;
  }

  *prSoundfontSettings { |state, row|
    var address = row["address"];

    if (state[\settings][address].isNil)
    { state[\settings][address] = (amp: 1, octave: state[\octaveOffset] ?? 0) };

    ^state[\settings][address];
  }

  *prDisplayedSoundfontSettings { |state, row|
    if (state[\showDefaults] == true)
    { ^(amp: 1, octave: 0) };

    ^this.prSoundfontSettings(state, row);
  }

  *prShowSoundfontControls { |state|
    var octaveText, settings = this.prDisplayedSoundfontSettings(state, state[\row]);
    var velocity = settings[\velocity];
    this.prShowSoundfontSelectors(state, state[\row]);
    state[\amp].value_(settings[\amp] / 2);
    state[\ampLabel].string_("×%".format(settings[\amp].round(0.01)));

    if (state[\showDefaults] == true or: {
      state[\octave].value.linlin(0, 1, -4, 4).round.asInteger != settings[\octave]
    })
    { state[\octave].value_(settings[\octave].linlin(-4, 4, 0, 1)) };

    state[\octaveOffset] = settings[\octave];
    octaveText = settings[\octave].asString;

    if (settings[\octave] >= 0)
    { octaveText = "+" ++ octaveText };

    state[\octaveLabel].string_(octaveText + "oct");
    state[\velocity].value_((velocity ?? { this.prSoundfontVelocity(state) ?? 100 }) / 127);

    if (velocity.isNil)
    { state[\velocityLabel].string_("Follow pattern") }
    { state[\velocityLabel].string_(velocity.asString) };
  }

  *prSoundfontVelocity { |state|
    var source = this.prSoundfontTarget(state[\id]) !? { |pattern| pattern[\sfVelocity] };

    if (source.isNil)
    { ^100 };

    if (source.isNumber.not)
    { ^nil };

    if (source <= 0)
    { ^0 };

    ^(source.clip(0, 1) * 127).round.asInteger.max(1);
  }

  *prSetSoundfontControl { |state, key, value|
    var active = state[\active], row = state[\row];

    if (row.isNil or: { this.prSoundfontTarget(state[\id]).isNil })
    { ^this };

    if (state[\showDefaults] == true) {
      state[\settings][row["address"]] = (amp: 1, octave: 0);
      state[\showDefaults] = false;
    };

    this.prSoundfontSettings(state, row)[key] = value;
    this.prShowSoundfontControls(state);
    this.prShowSoundfontRange(state);

    if (active.isNil or: { active[\row]["address"] != row["address"] }
      or: { active[\catalog] !== state[\catalog] } or: { active[\catalog].valid.not })
    { this.prSelectSoundfont(state) };
  }

  *prSelectSoundfont { |state|
    var catalog = state[\catalog], request = Ref(nil), row = state[\row];
    PxDebouncer.flush;

    if (soundfontBrowsers[state[\id]] !== state
      or: { this.prSoundfontTarget(state[\id]).isNil } or: { soundfonts !== catalog })
    { ^this };

    soundfontPending.removeAt(state[\id]);
    state[\request] = nil;
    state[\showDefaults] = false;
    this.prShowSoundfontControls(state);
    this.prShowSoundfontRange(state);

    if (catalog.prepared(row).notNil) {
      this.prApplySoundfontSelection(state, catalog, row);
      state[\status] = "Ready:" + row["name"];
      this.prShowSoundfontStatus(state);
      ^this;
    };

    state[\request] = request;
    state[\status] = "Preparing:" + row["name"] ++ "…";
    this.prShowSoundfontStatus(state);

    {
      0.12.wait;

      if (state[\request] === request and: { soundfonts === catalog }) {
        {
          catalog.prepare([row], {
            if (state[\request] !== request or: { soundfonts !== catalog }
              or: { soundfontBrowsers[state[\id]] !== state }
              or: { this.prSoundfontTarget(state[\id]).isNil })
            { Error("SoundFont selection superseded").throw };
          });
          PxDebouncer.flush;

          if (state[\request] === request and: { soundfonts === catalog } and: { catalog.valid }
            and: { soundfontBrowsers[state[\id]] === state }
            and: { this.prSoundfontTarget(state[\id]).notNil }) {
            this.prApplySoundfontSelection(state, catalog, row);
            state[\request] = nil;
            state[\status] = "Ready:" + row["name"];
            this.prShowSoundfontStatus(state);
          };
        }.try { |error|
          if (state[\request] === request) {
            state[\request] = nil;
            state[\status] = "Load failed:" + error.errorString;
            this.prShowSoundfontStatus(state);
          };
        };
      };
    }.fork(AppClock);
  }

  *prApplySoundfontSelection { |state, catalog, row|
    var id = state[\id], pattern, previous = state[\active];
    var updated;
    pattern = this.prSoundfontTarget(id);
    updated = pattern.copy;
    updated[\instrument] = row["address"];
    state[\active] = (
      catalog: catalog, release: catalog.retain, row: row,
      settings: this.prSoundfontSettings(state, row)
    );

    if (mutedPatterns[id].notNil) {
      mutedPatterns[id] = updated;
      lastFormatted[id] !? { |formatted| formatted[\instrument] = row["address"] };
    } {
      if (this.prMayPlaySoundfont(pattern)) {
        last[id] = updated;
        lastFormatted[id] !? { |formatted| formatted[\instrument] = row["address"] };
      } {
        this.new(updated);
      };
    };

    previous !? { |active| active[\release].value };
    soundfontNotices.removeAt(id);
    state[\signature] = [catalog, row["address"], soundfontPath];
    this.prAutoRefreshGui;
  }

  *prSoundfontNoteName { |key|
    ^["C", "Cs", "D", "Ds", "E", "F", "Fs", "G", "Gs", "A", "As", "B"][key % 12]
      ++ ((key div: 12) - 2).asString;
  }

  *prSoundfontSpanText { |spans|
    if (spans.isEmpty)
    { ^"empty" };

    ^spans.collect { |span|
      "%–% (MIDI %–%)".format(this.prSoundfontNoteName(span[0]), this.prSoundfontNoteName(span[1]), span[0], span[1]);
    }.join(", ");
  }

  *prShowSoundfontRange { |state|
    var catalog = state[\catalog], row = state[\row];
    var request = Ref(nil);
    state[\rangeRequest] = request;

    if (state[\window].isNil or: { row.isNil })
    { ^this };

    state[\rangeView].string_("Reading playable range…");
    {
      {
        var settings = this.prDisplayedSoundfontSettings(state, row);
        var velocity = settings[\velocity] ?? { this.prSoundfontVelocity(state) };
        var zones = catalog.prCoverage(row);
        var text = "Playable range:" + this.prSoundfontSpanText(PxSoundfontCatalog.prSpans(zones, velocity));

        if (velocity.isNil)
        { text = text + "· velocity-dependent union (Follow pattern)" }
        { text = text + "· velocity" + velocity };

        if (state[\rangeRequest] === request and: { state[\window].notNil })
        { state[\rangeView].string_(text) };
      }.try { |error|
        if (state[\rangeRequest] === request and: { state[\window].notNil })
        { state[\rangeView].string_("Range unavailable:" + error.errorString) };
      };
    }.fork(AppClock);
  }
}
