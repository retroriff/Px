PxSoundfontReader {
  classvar dedicatedFamilies, gmBanks, gmFamilies, instrumentOnly, tableWidths;
  var afterYield, file, frameCount, pcmOffset, presets, steps = 0, tables;

  *initClass {
    dedicatedFamilies = Dictionary.new.putPairs([
      "acoustic guitar", "Guitar", "gibson les paul", "Guitar", "lespaul", "Guitar",
      "lk-acousticsteel", "Guitar", "lk-godin-nylon", "Guitar", "soul ahhs", "Ensemble",
      "stratocaster", "Guitar"
    ]);
    gmBanks = #["aspirin", "chaos", "fluidr3_gm", "generalusergs", "jclive", "sbawe32", "sblive", "soundblasterold"];
    gmFamilies = #[
      "Piano", "Chromatic Percussion", "Organ", "Guitar", "Bass", "Strings", "Ensemble", "Brass",
      "Reed", "Pipe", "Synth Lead", "Synth Pad", "Synth Effects", "Ethnic", "Percussive", "Sound Effects"
    ];
    instrumentOnly = #[0, 1, 2, 3, 4, 12, 45, 46, 47, 50, 53, 54, 57, 58];
    tableWidths = Dictionary.new.putPairs([
      "ibag", 4, "igen", 4, "imod", 10, "inst", 22, "pbag", 4,
      "pgen", 4, "phdr", 38, "pmod", 10, "shdr", 46
    ]);
  }

  *prCatalog { |folder|
    var errors = List.new, files, groups = Dictionary.new, root, rows = List.new, stems = Dictionary.new;
    folder = folder.standardizePath;
    root = File.realpath(folder);

    if (root.isNil or: { File.type(root) != \directory })
    { Error("SoundFont folder not found: %".format(folder)).throw };

    files = this.prFiles(PathName(folder));
    files.do { |entry, index|
      var stem = entry[1];
      stems[stem] = (stems[stem] ?? 0) + 1;
      this.prYield(index + 1);
    };
    files.do { |entry, index|
      var path = entry[2], stem = entry[1];

      if (stems[stem] > 1) {
        errors.add("ambiguous stem %: %".format(stem, path));
      } {
        {
          var bankRows, reader, stamp;
          stamp = this.prStamp(path);
          bankRows = this.prUseFile(path, { |source|
            reader = this.prRead(source, stamp[0]);
            reader.prRows(stem, path, stamp, groups);
          });
          rows.addAll(bankRows);
        }.try { |error| errors.add("%: %".format(path, error.errorString)) };
      };

      this.prYield(index + 1);
    };

    if (rows.isEmpty) {
      Error("No SF2 presets in %%".format(
        folder.asCompileString, errors.collect { |error| "\n" ++ error }.join
      )).throw;
    };

    ^rows.asArray;
  }

  *prLayers { |source, row, check, cache|
    var path = row["path"];
    ^{
      var layers, reader = cache !? { cache[path] }, stamp = this.prStamp(path);
      this.prCheckStamp(stamp, row["stamp"]);

      if (source.isOpen.not)
      { Error("cannot open bank").throw };

      if (source.length != stamp[0])
      { Error("bank changed while opening").throw };

      if (reader.isNil)
      { reader = this.prRead(source, stamp[0], check) };

      layers = reader.copy.prUseSource(source, check).prPresetLayers(row["bank"], row["program"]);
      this.prCheckStamp(this.prStamp(path), stamp);
      cache !? { cache[path] = reader.prUseSource(nil, nil) };
      layers;
    }.try { |error| Error("SoundFont %: %".format(path, error.errorString)).throw };
  }

  *prCoverage { |layers|
    var zones = Set.new;
    layers.do { |layer, index|
      zones.add([layer["keyLo"], layer["keyHi"], layer["velLo"], layer["velHi"]]);
      this.prYield(index + 1);
    };
    ^zones.asArray.sort { |a, b| this.prBefore(a, b) };
  }

  *prUseFile { |path, action|
    ^File.use(path, "rb", { |source|
      var close;
      close = {
        CmdPeriod.remove(close);
        source.close;
      };
      CmdPeriod.add(close);
      protect { action.value(source) } { CmdPeriod.remove(close) };
    });
  }

  *prRead { |source, pathSize, check|
    ^super.new.prReadBank(source, pathSize, check);
  }

  *prStamp { |path|
    ^[File.fileSize(path), File.mtime(path)];
  }

  *prCheckStamp { |actual, expected|
    if (actual != expected)
    { Error("bank changed; reload the catalog").throw };
  }

  *prYield { |count, check|
    if (count % 256 == 0 and: { thisThread.isKindOf(Routine) }) {
      0.001.wait;
      check.value;
    };
  }

  *prBefore { |a, b|
    a.do { |value, index|
      if (value != b[index])
      { ^value < b[index] };
    };
    ^true;
  }

  *prFiles { |root|
    var count = 0, files = List.new, folders = List[root], globs = ["*"];
    var unix = thisProcess.platform.name != \windows;

    if (unix)
    { globs = ["*", ".[!.]*", "..?*"] };

    while { folders.notEmpty } {
      var folder = folders.pop.fullPath;
      var pattern = folder;

      if (unix) {
        #[92, 42, 63, 91].do { |code| pattern = pattern.escapeChar(code.asAscii) };
      };

      globs.do { |glob|
        (pattern +/+ glob).pathMatch.do { |match|
          var entry = PathName(match.withoutTrailingSlash);
          var path = entry.fullPath;
          var name = entry.fileName, type = File.type(path);

          if (type == \directory) {
            folders.add(entry);
          } {
            if (name.size > 4 and: { name.toLower.endsWith(".sf2") }) {
              if (type == \symlink) {
                var target = File.realpath(path);

                if (target.notNil)
                { type = File.type(target) };
              };

              if (type == \regular)
              { files.add([name, name.drop(-4), path]) };
            };
          };

          count = count + 1;
          this.prYield(count);
        };
      };
    };

    ^files.asArray.sort { |a, b|
      this.prBefore([a[0].toLower, a[0], a[2]], [b[0].toLower, b[0], b[2]]);
    };
  }

  *prFamily { |stem, bank, program|
    var dedicated;
    stem = stem.toLower;

    if (bank == 128
      or: { stem == "generalusergs" and: { bank == 120 } }
      or: { stem == "jclive" and: { #[126, 127].includes(bank) } })
    { ^"Percussion" };

    dedicated = dedicatedFamilies[stem];

    if (dedicated.notNil)
    { ^dedicated };

    if (bank < 128 and: { program < 128 } and: { gmBanks.includesEqual(stem) })
    { ^gmFamilies[program div: 8] };

    ^"Other";
  }

  *prShorthand { |display|
    var pending = false;
    var slug = String.streamContents { |stream|
      display.do { |char|
        var code = char.ascii.bitAnd(255);

        if (code.inclusivelyBetween(65, 90))
        { code = code + 32 };

        if (code.inclusivelyBetween(97, 122) or: { code.inclusivelyBetween(48, 57) }) {
          if (pending and: { stream.pos > 0 })
          { stream.put($_) };

          stream.put(code.asAscii);
          pending = false;
        } {
          pending = true;
        };
      };
    };

    if (slug.isEmpty)
    { ^"" };

    ^"sf_" ++ slug;
  }

  prStep {
    steps = steps + 1;
    this.class.prYield(steps, afterYield);
  }

  prRequire { |condition, message|
    if (condition.not)
    { Error(message).throw };
  }

  prUseSource { |source, check|
    afterYield = check;
    file = source;
    steps = 0;
    ^this;
  }

  prReadBank { |source, pathSize, check|
    var chunks, data, form, info, length, pcm, region, riff, size;
    afterYield = check;
    file = source;
    this.prRequire(file.isOpen, "cannot open bank");
    length = file.length;
    this.prRequire(length >= 0 and: { pathSize >= 0 }, "bank exceeds the SuperCollider File offset limit");
    this.prRequire(length == pathSize, "bank changed while opening");
    this.prRequire(length >= 12, "truncated RIFF header");
    file.seek(length);
    this.prRequire(file.getInt8.isNil, "bank exceeds the SuperCollider File offset limit");
    file.seek(0);
    riff = this.prReadBytes(4);
    size = file.getInt32LE;
    form = this.prReadBytes(4);
    this.prRequire(riff == "RIFF" and: { form == "sfbk" }, "expected RIFF sfbk");
    this.prRequire(size == (length - 8), "invalid RIFF size");
    chunks = this.prReadChunks(12, length);
    info = this.prChunk(chunks, "INFO", true);
    region = this.prChunk(info, "ifil");
    file.seek(region[0]);
    this.prRequire(region[1] == 4 and: { this.prUInt16 == 2 }, "only uncompressed SF2 is supported");

    data = this.prChunk(chunks, "sdta", true);
    this.prRequire(data["sm24"].isNil, "24-bit SoundFont PCM is unsupported");
    pcm = this.prChunk(data, "smpl");
    this.prRequire(pcm[0].even and: { pcm[1].even }, "unaligned PCM");
    pcmOffset = pcm[0];
    frameCount = pcm[1] div: 2;

    this.prReadTables(this.prChunk(chunks, "pdta", true));
    ^this;
  }

  prReadChunks { |start, end|
    var chunks = Dictionary.new, stack = List.new;
    stack.add([start, end, chunks]);

    while { stack.notEmpty } {
      var parent = stack.last;
      var cursor = parent[0], limit = parent[1];

      if (cursor == limit) {
        stack.pop;
      } {
        var offset, payload, size, tag;
        this.prRequire((limit - cursor) >= 8, "truncated chunk header");
        file.seek(cursor);
        tag = this.prReadBytes(4);
        size = file.getInt32LE;
        offset = cursor + 8;
        this.prRequire(size.notNil and: { size >= 0 } and: { size <= (limit - offset) },
          "% exceeds parent chunk".format(tag.asCompileString));
        payload = offset + size;
        this.prRequire((size % 2) <= (limit - payload), "missing chunk padding");
        parent[0] = payload + (size % 2);

        if (tag == "LIST") {
          this.prRequire(size >= 4, "empty LIST");
          tag = this.prReadBytes(4);
          size = Dictionary.new;
          stack.add([offset + 4, payload, size]);
        } {
          size = [offset, size];
        };

        this.prRequire(parent[2][tag].isNil, "duplicate %".format(tag.asCompileString));
        parent[2][tag] = size;
        this.prStep;
      };
    };

    ^chunks;
  }

  prChunk { |chunks, tag, isList = false|
    var chunk = chunks[tag];
    this.prRequire(chunk.notNil and: { chunk.isKindOf(Dictionary) == isList },
      "missing or invalid %".format(tag));
    ^chunk;
  }

  prReadBytes { |count|
    var bytes = String.newClear(count);
    file.read(bytes);
    this.prRequire(bytes.size == count, "truncated bank");
    ^bytes;
  }

  prUInt16 {
    var value = file.getInt16LE;
    this.prRequire(value.notNil, "truncated bank");
    ^value.bitAnd(65535);
  }

  prUInt32 {
    var value = file.getInt32LE;
    this.prRequire(value.notNil, "truncated bank");

    if (value < 0)
    { ^value + 4294967296.0 };

    ^value;
  }

  prReadName {
    var bytes = this.prReadBytes(20).ascii.collect { |value| value.bitAnd(255) };
    var first, last;
    var space = { |value| value.inclusivelyBetween(9, 13) or: { #[28, 29, 30, 31, 32, 133, 160].includes(value) } };
    bytes = bytes.keep(bytes.indexOf(0) ?? bytes.size);
    first = bytes.detectIndex { |value| space.value(value).not };

    if (first.isNil)
    { ^"" };

    last = bytes.size - 1;
    while { space.value(bytes[last]) } { last = last - 1 };
    ^String.streamContents { |stream|
      (first .. last).do { |index|
        var value = bytes[index];

        if (value >= 128) {
          stream.put((192 + (value div: 64)).asAscii);
          value = 128 + (value % 64);
        };

        stream.put(value.asAscii);
      };
    };
  }

  prReadTables { |chunks|
    tables = Dictionary.new;
    tableWidths.keysValuesDo { |tag, width|
      var region = this.prChunk(chunks, tag);
      this.prRequire(region[1] >= width and: { region[1] % width == 0 },
        "invalid % size".format(tag));
      tables[tag] = [region[0], region[1] div: width];
    };

    presets = Dictionary.new;
    this.prReadHeaders("phdr", "pbag", "EOP");
    this.prReadHeaders("inst", "ibag", "EOI");
    this.prCheckBags("pbag", "pgen", "pmod");
    this.prCheckBags("ibag", "igen", "imod");
    file.seek(this.prRecordOffset("shdr", tables["shdr"][1] - 1));
    this.prRequire(this.prReadName == "EOS", "missing EOS in shdr");
  }

  prRecordOffset { |tag, index|
    ^tables[tag][0] + (index * tableWidths[tag]);
  }

  prReadHeaders { |tag, bagTag, terminal|
    var count = tables[tag][1], lastBag = tables[bagTag][1] - 1, previous = 0;
    var preset = tag == "phdr";
    count.do { |index|
      var address, bagIndex, display, offset = this.prRecordOffset(tag, index);

      if (preset or: { index == (count - 1) }) {
        file.seek(offset);
        display = this.prReadName;

        if (preset) {
          var program = this.prUInt16;
          address = [this.prUInt16, program];
        };
      } {
        file.seek(offset + 20);
      };

      bagIndex = this.prUInt16;
      this.prCheckIndex(tag, index, count, bagIndex, previous, lastBag);
      previous = bagIndex;

      if (index == (count - 1)) {
        this.prRequire(display == terminal, "missing % in %".format(terminal, tag));
      } {
        if (preset) {
          this.prRequire(presets[address].isNil, "duplicate bank/program");
          presets[address] = [display, index];
        };
      };

      this.prStep;
    };
  }

  prCheckBags { |tag, generatorTag, modulatorTag|
    var count = tables[tag][1], lastGen = tables[generatorTag][1] - 1, lastMod = tables[modulatorTag][1] - 1;
    var previousGen = 0, previousMod = 0;
    file.seek(tables[tag][0]);
    count.do { |index|
      var generator = this.prUInt16, modulator = this.prUInt16;
      this.prCheckIndex(generatorTag, index, count, generator, previousGen, lastGen);
      this.prCheckIndex(modulatorTag, index, count, modulator, previousMod, lastMod);
      previousGen = generator;
      previousMod = modulator;
      this.prStep;
    };
  }

  prCheckIndex { |tag, index, count, current, previous, terminal|
    this.prRequire(current.inclusivelyBetween(previous, terminal)
      and: { index > 0 or: { current == 0 } }
      and: { index < (count - 1) or: { current == terminal } },
      "invalid % indices".format(tag));
  }

  prRows { |stem, path, stamp, groups|
    var addresses = presets.keys.asArray.sort { |a, b| this.class.prBefore(a, b) };
    this.class.prCheckStamp(this.class.prStamp(path), stamp);
    ^addresses.collect { |address|
      var bank = address[0], display = presets[address][0], program = address[1];
      var selector = this.class.prShorthand(display);

      if (selector.notEmpty) {
        var variant = groups[selector] ?? 0;
        groups[selector] = variant + 1;
        selector = "%:%".format(selector, variant);
      };

      this.prStep;
      Dictionary.new.putPairs([
        "address", "sf/%/%/%".format(stem, bank, program),
        "bank", bank, "family", this.class.prFamily(stem, bank, program),
        "name", display, "path", path, "program", program, "selector", selector, "stamp", stamp
      ]);
    };
  }

  prPresetLayers { |bank, program|
    var layers = List.new, preset = presets[[bank, program]];
    this.prRequire(preset.notNil, "unknown preset %/%".format(bank, program));
    this.prZones(preset[1], "phdr", "pbag", "pgen", 41).do { |presetZone|
      var instrumentLayers = List.new;
      this.prZones(presetZone[41], "inst", "ibag", "igen", 53).do { |instrumentZone|
        var layer = this.prLayer(presetZone, instrumentZone);

        if (layer.notNil)
        { instrumentLayers.add(layer) };

        this.prStep;
      };
      layers.addAll(this.prPairChannels(instrumentLayers));
    };
    this.prRequire(layers.notEmpty, "preset has no playable zones");
    ^layers.asArray;
  }

  prZones { |index, header, bag, generator, link|
    var firstBag, globalZone = Dictionary.new, lastBag, zones = List.new;
    var preset = link == 41;
    var indexOffset = 20;
    this.prRequire(index.inclusivelyBetween(0, tables[header][1] - 2), "invalid % index %".format(header, index));

    if (preset)
    { indexOffset = 24 };

    file.seek(this.prRecordOffset(header, index) + indexOffset);
    firstBag = this.prUInt16;
    file.seek(this.prRecordOffset(header, index + 1) + indexOffset);
    lastBag = this.prUInt16;
    (lastBag - firstBag).do { |offset|
      var first, last, local = Dictionary.new;
      file.seek(this.prRecordOffset(bag, firstBag + offset));
      first = this.prUInt16;
      file.seek(this.prRecordOffset(bag, firstBag + offset + 1));
      last = this.prUInt16;
      file.seek(this.prRecordOffset(generator, first));
      (last - first).do {
        var op = this.prUInt16, value = this.prUInt16;

        if (preset.not or: { instrumentOnly.includes(op).not })
        { local[op] = value };

        this.prStep;
      };

      if (local[link].isNil) {
        this.prRequire(offset == 0, "local zone missing instrument/sample");
        globalZone = local;
      } {
        zones.add(globalZone.copy.putAll(local));
      };

      this.prStep;
    };
    ^zones;
  }

  prSample { |index|
    var correction, finish, kind, link, loopEnd, loopStart, rate, root, start;
    file.seek(this.prRecordOffset("shdr", index) + 20);
    start = this.prUInt32;
    finish = this.prUInt32;
    loopStart = this.prUInt32;
    loopEnd = this.prUInt32;
    rate = this.prUInt32;
    root = file.getInt8.bitAnd(255);
    correction = file.getInt8;
    link = this.prUInt16;
    kind = this.prUInt16;
    ^(correction: correction, finish: finish, kind: kind, link: link, loopEnd: loopEnd,
      loopStart: loopStart, rate: rate, root: root, start: start);
  }

  prSigned { |value|
    if (value >= 32768)
    { ^value - 65536 };

    ^value;
  }

  prInterval { |preset, instrument, operator|
    var a = preset[operator] ?? 32512, b = instrument[operator] ?? 32512;
    ^[a.bitAnd(255).max(b.bitAnd(255)), (a >> 8).min(b >> 8).min(127)];
  }

  prLayer { |preset, instrument|
    var fields, finish, frames, header, keys, kind, link, loopEnd, loopStart, mode, region, root, settings, start, velocities;
    var sample = instrument[53];
    var sampleCount = tables["shdr"][1] - 1;
    var gen = { |op, default = 0|
      this.prSigned(instrument[op] ?? default) + this.prSigned(preset[op] ?? 0);
    };

    keys = this.prInterval(preset, instrument, 43);
    velocities = this.prInterval(preset, instrument, 44);

    if (keys[0] > keys[1] or: { velocities[0] > velocities[1] })
    { ^nil };

    this.prRequire(sample < sampleCount, "invalid sample index %".format(sample));
    header = this.prSample(sample);
    kind = header[\kind];
    link = header[\link];
    this.prRequire(#[1, 2, 4].includes(kind), "unsupported sample type %".format(kind));
    this.prRequire(header[\rate] > 0, "invalid sample rate");
    start = header[\start].asFloat + gen.value(0) + (32768 * gen.value(4));
    finish = header[\finish].asFloat + gen.value(1) + (32768 * gen.value(12));
    this.prRequire(start >= 0 and: { start < finish } and: { finish <= frameCount }, "sample outside smpl");
    frames = (finish - start).asInteger;
    region = [pcmOffset + (start.asInteger * 2), frames];
    mode = gen.value(54).bitAnd(3);
    loopStart = header[\loopStart].asFloat + gen.value(2) + (32768 * gen.value(45)) - start;
    loopEnd = header[\loopEnd].asFloat + gen.value(3) + (32768 * gen.value(50)) - start;

    if (mode == 2 or: { loopStart < 0 } or: { loopStart >= loopEnd } or: { loopEnd > frames })
    { mode = 0 };

    if (mode == 0) {
      loopStart = 0;
      loopEnd = frames;
    };

    if (kind != 1) {
      var partner;

      if (link < sampleCount)
      { partner = this.prSample(link) };

      if (partner.isNil or: { partner[\link] != sample } or: { partner[\kind] != (6 - kind) })
      { kind = 1 };
    };

    root = header[\root];

    if (root > 127)
    { root = 60 };

    settings = [
      "attack", gen.value(34, -12000), "attenuation", gen.value(48).clip(0, 1440),
      "decay", gen.value(36, -12000), "delay", gen.value(33, -12000),
      "fixedKey", gen.value(46, -1), "fixedVel", gen.value(47, -1), "hold", gen.value(35, -12000),
      "keyDecay", gen.value(40), "keyHi", keys[1], "keyHold", gen.value(39), "keyLo", keys[0],
      "loopEnd", loopEnd.asInteger, "loopStart", loopStart.asInteger, "mode", mode,
      "rate", header[\rate], "release", gen.value(38, -12000), "root", gen.value(58, root),
      "scale", gen.value(56, 100), "sustainCB", gen.value(37).clip(0, 1440),
      "tune", (gen.value(51) * 100) + gen.value(52) + header[\correction],
      "velHi", velocities[1], "velLo", velocities[0]
    ];
    fields = Dictionary.new.putPairs(settings).putPairs([
      "left", region, "right", region, "zonePan", gen.value(17).clip(-500, 500)
    ]);
    ^(fields: fields, frames: frames, kind: kind, link: link, sample: sample, settings: settings);
  }

  prPairChannels { |layers|
    var pending = Dictionary.new, result = List.new;
    layers.do { |layer|
      var fields = layer[\fields], kind = layer[\kind], partner;

      if (kind != 1) {
        var signature = [layer[\settings], layer[\frames]];
        var partners = pending[[layer[\link], signature]];
        partner = partners !? { partners.pop };

        if (partner.isNil) {
          var key = [layer[\sample], signature];
          pending[key] = (pending[key] ?? List.new).add(fields);
        } {
          if (kind == 4) {
            partner["left"] = fields["left"];
            partner["rightPan"] = partner["zonePan"];
            partner["zonePan"] = fields["zonePan"];
          } {
            partner["right"] = fields["left"];
            partner["rightPan"] = fields["zonePan"];
          };

          if (partner["zonePan"] == 0 and: { partner["rightPan"] == 0 }) {
            partner["zonePan"] = -500;
            partner["rightPan"] = 500;
          };
        };
      };

      if (partner.isNil)
      { result.add(fields) };

      this.prStep;
    };
    ^result;
  }
}
