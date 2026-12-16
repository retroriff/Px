// TODO: Replace CompositeView by HLayout and VLayout?

+ Dx {
  *gui {
    var drumMachinesList, filterField, sync101Box, visibleFolders;
    var firstCol, secondCol, thirdCol, mainView, row;
    var width = 420, height = 350;
    var linkColor = Color.new255(31, 41, 55);
    var folders = this.prGetDrumMachinesFolders;
    var origin = Px.prMouseOrigin(width, height);
    var w;

    if (dxWindow.notNil) {
      ^dxWindow.close;
    };

    w = Window(
      name: "🛢️ Dancing To The Drum Machine",
      bounds: Rect(
        left: origin.x,
        top: origin.y,
        width: width,
        height: height
      )
    )
    .alwaysOnTop_(true)
    .background_(Color.new255(26, 29, 34))
    .onClose_({ Dx.dxWindow = nil })
    .front;

    dxWindow = w;

    mainView = CompositeView(w, w.view.bounds);
    mainView.decorator = FlowLayout(mainView.bounds);
    mainView.decorator.gap = 0@0;

    // Row container for the columns
    row = CompositeView(mainView, 500@340);
    row.decorator = FlowLayout(row.bounds);
    row.decorator.gap = 10@10;

    // Three columns inside the row
    firstCol = CompositeView(row, 200@320);
    firstCol.decorator = FlowLayout(firstCol.bounds);

    secondCol = CompositeView(row, 90@320);
    secondCol.decorator = FlowLayout(secondCol.bounds);

    thirdCol = CompositeView(row, 100@320);
    thirdCol.decorator = FlowLayout(thirdCol.bounds);
    thirdCol.decorator.gap = 10@10;

    // Labels
    StaticText(firstCol, 192@20).align_(\center).string_("Drum Machines").stringColor_(Color.white);
    StaticText(secondCol, 80@20).align_(\center).string_("Amp").stringColor_(Color.white);
    StaticText(thirdCol, 80@14).align_(\center).string_("").stringColor_(Color.white);

    visibleFolders = folders;

    // 🔎 Instrument filter
    filterField = TextField(firstCol, 192@20)
    .background_(linkColor)
    .stringColor_(Color.white)
    .keyUpAction_({ |field|
      visibleFolders = this.prFilterFolders(folders, field.string);
      drumMachinesList.items = visibleFolders.collect { |folder| this.prGetMachineLabel(folder) };
      drumMachinesList.value = this.prGetDrumMachinesListIndex(visibleFolders);
    });

    // 🥁 Drum machine list
    drumMachinesList = EZListView(
      parentView: firstCol,
      bounds: 192@276,
      globalAction: { |ez|
        var folder = visibleFolders[ez.value];

        if (folder.notNil)
        { Dx.use(folder, sync101).postln };
      },
      items: folders.collect { |folder| this.prGetMachineLabel(folder) },
      initVal: this.prGetMachineLabel(folders[0]),
      initAction: false
    )
    .listView
    .background_(linkColor)
    .stringColor_(Color.white);

    // Set the initial value of the drum machine list
    if (Dx.drumMachine.notNil) {
      var idx = this.prGetDrumMachinesListIndex(folders);

      if (idx.notNil)
      { drumMachinesList.value = idx };
    };

    this.prCreateKnob(secondCol, nil, Dx.vol, { |v| Dx.vol(v.value) });
    this.prCreateKnob(secondCol, "Delay", Dx.activeFx[\delay], { |v| Dx.fx(\delay, v.value) });
    this.prCreateKnob(secondCol, "Reverb", Dx.activeFx[\reverb], { |v| Dx.fx(\reverb, v.value) });

    // 🔀 Random button
    Button(thirdCol, 80@126)
    .states_([["Random", Color.white, linkColor]])
    .action_({
      if (visibleFolders.notEmpty) {
        Dx.use(this.prRandomFolder(visibleFolders), sync101);
        drumMachinesList.value = this.prGetDrumMachinesListIndex(visibleFolders);
        ("🎲" ++ this.current).postln;
      };
    })
    .mouseDownAction_({ |butt|
      butt.states = [["Random", Color.black, Color.cyan]];
      butt.refresh;
    })
    .mouseUpAction_({ |butt|
      butt.states = [["Random", Color.white, linkColor]];
      butt.refresh;
    });

    // 🔴 Stop button
    Button(thirdCol, 80@126)
    .states_([
      ["Stop", Color.white, Color.red(0.8)],
      ["Play", Color.white, Color.new255(0, 193, 137)],
    ])
    .action_({ |butt|
      if (butt.value == 0)
      { Dx.preset(Dx.lastPreset[0], Dx.lastPreset[1]) }
      { Dx.stop };
    });

    // 🔁 Update 101 patterns toggle
    sync101Box = CheckBox(thirdCol, 80@20, "101 Sync")
    .action_({ |box| sync101 = box.value })
    .value_(sync101);

    sync101Box.palette = sync101Box.palette.windowText_(Color.white);

    w.front;
  }

  *prCreateKnob { |parent, label, value, action|
    var knob, knobColor;

    if (label.notNil) {
      StaticText(parent, 80@20)
      .align_(\center)
      .string_(label)
      .stringColor_(Color.white);
    };

    knob = Knob(parent, 80@80)
    .mode_(\vert)
    .value_(value)
    .mouseUpAction_(action);
    knobColor = knob.color;
    knobColor[1] = Color.cyan;
    knob.color = knobColor;
  }

  *prFilterFolders { |folders, query|
    var terms = query.split($ ).reject(_.isEmpty);

    ^folders.select { |folder|
      var instruments = this.instruments(folder);

      terms.every { |term|
        instruments.any { |name| name.asString.find(term, true).notNil };
      };
    };
  }

  *prGetMachineLabel { |folder|
    var name = this.prGetMachineName(folder);

    if (machinesDict[folder.asSymbol].notNil)
    { ^(name ++ "*") };

    ^name;
  }

  *prRandomFolder { |folders|
    ^folders[Date.seed.abs % folders.size];
  }

  *prGetDrumMachinesFolders {
    ^PathName(drumMachinesPath).folders
    .collect(_.folderName)
    .sort { |a, b| this.prGetMachineName(a) < this.prGetMachineName(b) };
  }

  *prGetDrumMachinesListIndex { |folders|
    ^folders.detectIndex { |x| x == Dx.drumMachine.asString };
  }
}
