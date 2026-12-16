// TODO: Replace CompositeView by HLayout and VLayout?

+ Dx {
  *gui {
    var drumMachinesList, filterField, sync101Box, visibleFolders;
    var firstCol, secondCol, thirdCol, mainView;
    var columnHeight = 292, firstWidth = 192, secondWidth = 70, thirdWidth = 80;
    var gap = 12, margin = 12;
    var width = firstWidth + secondWidth + thirdWidth + (gap * 2) + (margin * 2);
    var height = columnHeight + (margin * 2);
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
    mainView.decorator = FlowLayout(mainView.bounds, margin@margin, gap@gap);

    firstCol = CompositeView(mainView, firstWidth@columnHeight);
    firstCol.decorator = FlowLayout(firstCol.bounds, 0@0, 4@4);

    secondCol = CompositeView(mainView, secondWidth@columnHeight);
    secondCol.decorator = FlowLayout(secondCol.bounds, 0@0, 4@4);

    thirdCol = CompositeView(mainView, thirdWidth@columnHeight);
    thirdCol.decorator = FlowLayout(thirdCol.bounds, 0@0, 10@10);

    // Labels
    StaticText(secondCol, secondWidth@20).align_(\center).string_("Amp").stringColor_(Color.white);

    visibleFolders = folders;

    // 🔎 Instrument filter
    filterField = TextField(firstCol, firstWidth@20)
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
      bounds: firstWidth@(columnHeight - 24),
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
    Button(thirdCol, thirdWidth@126)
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
    Button(thirdCol, thirdWidth@126)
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
    sync101Box = CheckBox(thirdCol, thirdWidth@20, "101 Sync")
    .action_({ |box| sync101 = box.value })
    .value_(sync101);

    sync101Box.palette = sync101Box.palette.windowText_(Color.white);

    w.front;
  }

  *prCreateKnob { |parent, label, value, action|
    var knob, knobColor;
    var size = parent.bounds.width;

    if (label.notNil) {
      StaticText(parent, size@20)
      .align_(\center)
      .string_(label)
      .stringColor_(Color.white);
    };

    knob = Knob(parent, size@size)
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
