PxSoundfontCatalog {
  classvar epoch = 0, instances;
  var addresses, buffers, catalogRows, coverage, loading, lock, readers, ready, retired = false, selectors, serverEpoch, sources, variantGroups;

  *initClass {
    instances = IdentitySet.new;
    CmdPeriod.add { instances.copy.do(_.prReset) };
    ServerQuit.add { |server|
      if (server === Server.default)
      { epoch = epoch + 1 };
    };
  }

  *prOutputPath {
    var nextPath = {
      Platform.defaultTempDir +/+ "px-sf-%.%.%.json".format(
        thisProcess.pid, Date.getDate.rawSeconds.asStringPrec(17), UniqueID.next
      );
    };
    var output = nextPath.value;

    while { File.exists(output) or: { File.exists(output ++ ".log") } }
    { output = nextPath.value };

    ^output;
  }

  *prRead { |arguments|
    var command, data, details = "", result;
    var done = Condition.new;
    var output = this.prOutputPath;
    var diagnostics = output ++ ".log";
    var reader = PxSoundfontCatalog.filenameSymbol.asString.dirname +/+ "../Tools/soundfont.py";
    command = (["python3", reader, output] ++ arguments).collect { |item| item.asString.shellQuote }.join(" ")
      ++ " > " ++ diagnostics.shellQuote ++ " 2>&1";

    protect {
      command.unixCmd({ |status|
        result = status;
        done.test = true;
        done.signal;
      }, postOutput: false);
      done.wait;

      if (result != 0) {
        if (File.exists(diagnostics))
        { details = File.readAllString(diagnostics) ?? "" };

        if (details.isEmpty)
        { details = "No process output was captured." };

        Error("SoundFont reader failed (exit %) for %\n%".format(
          result, arguments[1].asString.asCompileString, details
        )).throw;
      };

      data = output.parseYAMLFile;
    } {
      File.delete(output);
      File.delete(diagnostics);
    };
    ^data;
  }

  *new { |rows|
    ^super.new.init(rows);
  }

  init { |rows|
    addresses = Dictionary.new;
    buffers = Dictionary.new;
    catalogRows = rows;
    coverage = Dictionary.new;
    lock = Semaphore(1);
    readers = Ref(0);
    ready = Dictionary.new;
    selectors = Dictionary.new;
    serverEpoch = epoch;
    sources = IdentityDictionary.new;
    variantGroups = Dictionary.new;
    instances.add(this);
    rows.do { |row|
      var selector = row["selector"];
      addresses[row["address"]] = row;

      if (selector.notEmpty) {
        var group = selector.split($:).first;
        selectors[selector] = row;
        variantGroups[group] = (variantGroups[group] ?? []).add(row);
      };
    };
    variantGroups.keysValuesDo { |group, rowsForGroup|
      selectors[group ++ ":seq"] = rowsForGroup;
      selectors[group ++ ":rand"] = rowsForGroup;
    };
  }

  matches { |rows|
    ^this.valid and: { catalogRows == rows };
  }

  valid { ^epoch == serverEpoch }

  list {
    catalogRows.do { |row|
      "%  %  %".format(row["name"], row["selector"], row["address"]).postln;
    };
  }

  prBrowserRows {
    ^catalogRows.collect(_.copy);
  }

  prPreloadRows { |presets, families|
    var requestedFamilies, rows, selected, selectedAddresses;
    selected = presets ?? [];
    requestedFamilies = families ?? [];

    if (selected.isString or: { selected.isArray.not })
    { selected = [selected] };

    if (requestedFamilies.isString or: { requestedFamilies.isArray.not })
    { requestedFamilies = [requestedFamilies] };

    rows = selected.collect { |selector| this.resolve(selector) }.flatten;

    if (rows.any(_.isNil))
    { Error("SoundFont preload selection failed").throw };

    requestedFamilies.do { |family|
      var available, matches;
      var name = family.asString.toLower.replace("_", " ");
      matches = catalogRows.select { |row|
        (row["family"] ?? "Other").toLower == name;
      };

      if (matches.isEmpty) {
        available = catalogRows.collect { |row| row["family"] ?? "Other" }.asSet.asArray.sort;
        Error("Unknown SoundFont family" + family + "Available:" + available.join(", ")).throw;
      };

      rows = rows ++ matches;
    };
    selectedAddresses = rows.collect { |row| row["address"] }.asSet;
    ^catalogRows.select { |row| selectedAddresses.includes(row["address"]) };
  }

  prCoverage { |row|
    var address = row["address"];
    var data;

    if (coverage[address].isNil) {
      data = this.class.prRead(["coverage", row["path"], row["stamp"], row["bank"], row["program"]]);
      coverage[address] = data["coverage"];
    };

    ^coverage[address];
  }

  *prSpans { |zones, velocity|
    var keys = Array.fill(128, false), spans = List.new;
    zones.do { |zone|
      var audible = zone[3] > 0;

      if (velocity.notNil)
      { audible = velocity > 0 and: { velocity.inclusivelyBetween(zone[2], zone[3]) } };

      if (audible)
      { (zone[0] .. zone[1]).do { |key| keys[key] = true } };
    };
    keys.do { |covered, key|
      if (covered) {
        if (spans.notEmpty and: { spans.last[1] == (key - 1) })
        { spans.last[1] = key }
        { spans.add([key, key]) };
      };
    };
    ^spans.asArray;
  }

  *prSelectorKey { |instrument, variant|
    var digits, parts;
    var key = instrument.asString;

    if (key.beginsWith("sf/"))
    { ^key };

    parts = key.split($:);
    digits = (variant ?? { parts[1] ?? "0" }).asString;

    if (parts.size <= 2 and: { digits == "seq" or: { digits == "rand" } })
    { ^parts[0] ++ ":" ++ digits };

    if (parts.size > 2 or: { digits.isEmpty } or: { digits.every(_.isDecDigit).not })
    { ^nil };

    digits = digits.findRegexp("^0*([0-9]+)$").last[1];
    ^parts[0] ++ ":" ++ digits;
  }

  resolve { |instrument, variant, report = true, reportLimit|
    var choices, row;
    var key = instrument.asString;
    var selector = this.class.prSelectorKey(instrument, variant);

    if (selector.notNil)
    { row = addresses[selector] ?? { selectors[selector] } };

    if (row.isNil and: { selector.notNil } and: { selector.beginsWith("sf_") }) {
      var group = selector.split($:).first;
      row = variantGroups[group] !? { |rows| rows.last };

      if (row.notNil and: { (reportLimit ? report).value(group) }) {
        var maximum = row["selector"].split($:).last;
        Px.prPrint("🔴 SoundFont" + group + "maximum number is" + maximum);
      };
    };

    if (row.isNil and: { report }) {
      choices = selectors.keys.select { |item| item.beginsWith(key.split($:)[0] ++ ":") };

      if (choices.isEmpty)
      { choices = addresses.keys };

      ("Unknown SoundFont selector" + key + "Available:" + choices.asArray.sort.join(", ")).error;
    };

    ^row;
  }

  prepared { |row|
    if (row.isNil or: { this.valid.not })
    { ^nil };

    ^ready[row["address"]];
  }

  prepare { |rows|
    var acquired = lock;
    acquired.wait;
    protect {
      if (acquired !== lock or: { retired })
      { Error("SoundFont preparation superseded").throw };

      rows.do { |row|
        if (this.prepared(row).isNil)
        { this.prPrepare(row) };
      };
    } { acquired.signal };
  }

  prPrepare { |row|
    var acquired = lock;
    var added = Dictionary.new;
    var address = row["address"];
    var data, file, layers, path = row["path"];
    var server = Server.default;

    if (this.valid.not or: { server.serverRunning.not })
    { Error("SoundFont buffers require a running audio server").throw };

    if (SynthDescLib.global[\playSoundfont].isNil) {
      Px.loadSynthDefs(only: [\PlaySoundfont]);
      server.sync;
    };

    file = File(path, "rb");

    if (file.isOpen.not)
    { Error("Cannot read SoundFont" + path).throw };

    {
      protect {
        data = this.class.prRead(["preset", path, row["stamp"], row["bank"], row["program"]]);
        this.prCheckServer(acquired);
        loading = added;
        layers = data["layers"].collect { |fields|
          var layer = ();
          fields.keysValuesDo { |key, value|
            if (["left", "right"].includesEqual(key)) {
              var region = [path, row["stamp"], value[0], value[1], fields["rate"]];
              var buffer = buffers[region] ?? { added[region] };

              if (buffer.isNil) {
                this.prCheckServer(acquired);
                buffer = Buffer.new(server, value[1].asInteger, 1, sampleRate: fields["rate"].asInteger);
                added[region] = buffer;
                this.prUpload(buffer, file, value[0].asInteger, acquired);
              };

              layer[key.asSymbol] = buffer;
            } {
              layer[key.asSymbol] = value.asInteger;
            };
          };
          layer;
        };
      } { file.close };
      this.prCheckServer(acquired);
    }.try { |error|
      if (this.valid)
      { added.do(_.free) };

      if (loading === added)
      { loading = nil };

      error.throw;
    };

    loading = nil;
    buffers.putAll(added);
    ready[address] = layers;
  }

  prCheckServer { |acquired|
    if (acquired !== lock or: { retired })
    { Error("SoundFont preparation superseded").throw };

    if (this.valid.not or: { Server.default.serverRunning.not })
    { Error("SoundFont server changed during preparation").throw };
  }

  prUpload { |buffer, file, byteOffset, acquired|
    var allocated = false, position = 0;
    var server = buffer.server;
    var reply = OSCFunc({ |msg|
      allocated = msg[2] == buffer.numFrames and: { msg[3] == 1 };
    }, '/b_info', server.addr, argTemplate: [buffer.bufnum]);

    protect {
      buffer.alloc({ |buf| [\b_query, buf.bufnum] });
      server.sync;
    } { reply.free };

    if (allocated.not)
    { Error("SoundFont buffer allocation failed").throw };

    file.seek(byteOffset, 0);

    while { position < buffer.numFrames } {
      this.prCheckServer(acquired);
      8.do {
        var count = (buffer.numFrames - position).min(256);

        if (count > 0) {
          var pcm = Int16Array.newClear(count);
          file.readLE(pcm);

          if (pcm.size != count or: { file.pos != (((position + count) * 2) + byteOffset) })
          { Error("Truncated SoundFont sample").throw };

          buffer.setn(position, pcm.as(Array) / 32768.0);
          position = position + count;
        };
      };
      server.sync;
    };
  }

  retain {
    var count = readers;
    count.value = count.value + 1;
    ^{ count.value = count.value - 1 };
  }

  bind { |id, pattern|
    var wrapped;
    wrapped = Plazy {
      var release = this.retain;

      if (sources[id] === wrapped)
      { sources.removeAt(id) };

      Pfset({}, pattern, release);
    };
    sources[id] = wrapped;
    ^wrapped;
  }

  prReset {
    lock = Semaphore(1);

    if (CmdPeriod.freeServers)
    { readers = Ref(0) };

    if (loading.notNil) {
      if (this.valid)
      { loading.do(_.free) };

      loading.clear;
      loading = nil;
    };

    if (retired)
    { this.prCollect };
  }

  retire {
    retired = true;
    this.prCollect;
  }

  prCollect {
    sources = sources.select { |pattern, id| Pdef.at(id) !? { |pdef| pdef.source === pattern } == true };

    if (this.valid and: { sources.notEmpty or: { readers.value > 0 } or: { loading.notNil } }) {
      SystemClock.sched(1, { this.prCollect; nil });
    } {
      if (this.valid)
      { buffers.do(_.free) };

      buffers.clear;
      ready.clear;
      instances.remove(this);
    };
  }
}
