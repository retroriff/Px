import json
import os
import re
import struct
import sys
from collections import defaultdict
from pathlib import Path


FORMATS = {
    "ibag": "HH", "igen": "HH", "imod": "HHhHH", "inst": "20sH",
    "pbag": "HH", "pgen": "HH", "phdr": "20sHHHIII", "pmod": "HHhHH",
    "shdr": "20sIIIIIBbHH",
}
SUPPORTED = {0, 1, 2, 3, 4, 12, 17, 33, 34, 35, 36, 37, 38, 39, 40,
             41, 43, 44, 45, 46, 47, 48, 50, 51, 52, 53, 54, 56, 58}
INSTRUMENT_ONLY = {0, 1, 2, 3, 4, 12, 45, 46, 47, 50, 53, 54, 57, 58}


GENERATOR_FEATURES = {
    5: "modulation LFO", 6: "vibrato LFO", 7: "modulation envelope",
    8: "filter", 9: "filter", 10: "modulation LFO", 11: "modulation envelope",
    13: "modulation LFO", 15: "chorus send", 16: "reverb send",
    21: "modulation LFO", 22: "modulation LFO", 23: "vibrato LFO", 24: "vibrato LFO",
    25: "modulation envelope", 26: "modulation envelope", 27: "modulation envelope",
    28: "modulation envelope", 29: "modulation envelope", 30: "modulation envelope",
    31: "modulation envelope", 32: "modulation envelope", 57: "exclusive class",
}


def require(ok, message):
    if not ok:
        raise ValueError(message)


def name(raw):
    return raw.partition(b"\0")[0].decode("latin-1").strip()


def shorthand(display):
    slug = re.sub("[^a-z0-9]+", "_", display.translate(
        str.maketrans("ABCDEFGHIJKLMNOPQRSTUVWXYZ", "abcdefghijklmnopqrstuvwxyz"))).strip("_")
    return "sf_" + slug if slug else ""


def read_chunks(file, start, end):
    chunks = {}
    while start < end:
        require(start + 8 <= end, "truncated chunk header")
        file.seek(start)
        tag, size = struct.unpack("<4sI", file.read(8))
        offset = start + 8
        start = offset + size + (size % 2)
        require(start <= end, f"{tag!r} exceeds parent chunk")
        if tag == b"LIST":
            require(size >= 4, "empty LIST")
            tag = file.read(4)
            value = read_chunks(file, offset + 4, offset + size)
        else:
            value = (offset, size)
        require(tag not in chunks, f"duplicate {tag!r}")
        chunks[tag] = value
    return chunks


def stamp(file):
    stat = os.fstat(file.fileno())
    return f"{stat.st_dev}-{stat.st_ino}-{stat.st_size}-{stat.st_mtime_ns}"


class Bank:
    def __init__(self, file):
        tag, size, form = struct.unpack("<4sI4s", file.read(12))
        require((tag, form) == (b"RIFF", b"sfbk"), "expected RIFF sfbk")
        require(size + 8 == os.fstat(file.fileno()).st_size, "invalid RIFF size")
        require(size + 8 < 2**31, "bank exceeds the SuperCollider File offset limit")
        lists = read_chunks(file, 12, size + 8)
        version, length = lists[b"INFO"][b"ifil"]
        file.seek(version)
        require(length == 4 and struct.unpack("<HH", file.read(4))[0] == 2,
                "only uncompressed SF2 is supported")
        require(b"sm24" not in lists[b"sdta"], "24-bit SoundFont PCM is unsupported")
        self.pcm, size = lists[b"sdta"][b"smpl"]
        require(size % 2 == 0, "unaligned PCM")
        self.frames = size // 2
        self.tables = {}
        for key, fmt in FORMATS.items():
            offset, size = lists[b"pdta"][key.encode()]
            record = struct.Struct("<" + fmt)
            require(size >= record.size and size % record.size == 0, f"invalid {key} size")
            file.seek(offset)
            self.tables[key] = list(record.iter_unpack(file.read(size)))
        for key, terminal in (("phdr", "EOP"), ("inst", "EOI"), ("shdr", "EOS")):
            require(name(self.tables[key][-1][0]) == terminal, f"missing {terminal} in {key}")
        for prefix, header, column in (("p", "phdr", 3), ("i", "inst", 1)):
            bags = self.tables[prefix + "bag"]
            indices = [row[column] for row in self.tables[header]]
            self.check_indices(indices, len(bags), header)
            for column, table in enumerate(("gen", "mod")):
                indices = [row[column] for row in bags]
                self.check_indices(indices, len(self.tables[prefix + table]), prefix + table)
        self.presets = {}
        for index, (raw, program, bank, *_) in enumerate(self.tables["phdr"][:-1]):
            require((bank, program) not in self.presets, "duplicate bank/program")
            self.presets[bank, program] = (name(raw), index)

    @staticmethod
    def check_indices(indices, size, label):
        require(indices[0] == 0 and indices[-1] == size - 1 and
                all(a <= b for a, b in zip(indices, indices[1:])), f"invalid {label} indices")

    def zones(self, prefix, index, omitted):
        preset = prefix == "p"
        header, column, link = ("phdr", 3, 41) if preset else ("inst", 1, 53)
        rows = self.tables[header]
        require(0 <= index < len(rows) - 1, f"invalid {header} index {index}")
        start, end = rows[index][column], rows[index + 1][column]
        bags = self.tables[prefix + "bag"]
        global_zone = {}
        for zone in range(start, end):
            first, first_mod = bags[zone]
            last, last_mod = bags[zone + 1]
            local = dict(self.tables[prefix + "gen"][first:last])
            if first_mod != last_mod:
                omitted.add("custom modulators")
            omitted.update(GENERATOR_FEATURES.get(op, f"generator {op}") for op in local if op not in SUPPORTED)
            if preset:
                local = {k: v for k, v in local.items() if k not in INSTRUMENT_ONLY}
            if link not in local:
                require(zone == start, "local zone missing instrument/sample")
                global_zone = local
            else:
                yield {**global_zone, **local}

    def layers(self, bank, program):
        warnings = set()
        layers = []
        omitted = set()
        display, index = self.presets[bank, program]
        for preset in self.zones("p", index, omitted):
            instrument_layers = []
            for instrument in self.zones("i", preset[41], omitted):
                layer = self.layer(preset, instrument, warnings)
                if layer:
                    instrument_layers.append(layer)
            layers.extend(pair_channels(instrument_layers))
        require(layers, "preset has no playable zones")
        if omitted:
            warnings.add(f"{display} ({bank}/{program}) omits " + ", ".join(sorted(omitted)))
        return {"layers": layers, "warnings": sorted(warnings)}

    def layer(self, preset, instrument, warnings):
        def signed(value):
            return value if value < 32768 else value - 65536

        def gen(op, default=0):
            return signed(instrument.get(op, default)) + signed(preset.get(op, 0))

        def interval(op):
            a, b = preset.get(op, 0x7f00), instrument.get(op, 0x7f00)
            return max(a & 255, b & 255), min(a >> 8, b >> 8, 127)

        key_lo, key_hi = interval(43)
        vel_lo, vel_hi = interval(44)
        if key_lo > key_hi or vel_lo > vel_hi:
            return None
        sample = instrument[53]
        headers = self.tables["shdr"]
        require(sample < len(headers) - 1, f"invalid sample index {sample}")
        _, start, end, loop, until, rate, root, correction, link, kind = headers[sample]
        require(kind in (1, 2, 4), f"unsupported sample type {kind}")
        require(rate > 0, "invalid sample rate")
        start += gen(0) + 32768 * gen(4)
        end += gen(1) + 32768 * gen(12)
        mode = gen(54) & 3
        if mode == 2:
            mode = 0
        loop += gen(2) + 32768 * gen(45) - start
        until += gen(3) + 32768 * gen(50) - start
        require(0 <= start < end <= self.frames, "sample outside smpl")
        if mode and not 0 <= loop < until <= end - start:
            warnings.add("invalid loop played as one-shot")
            mode = 0
        if kind in (2, 4) and (link >= len(headers) - 1 or headers[link][-2:] != (sample, 6 - kind)):
            warnings.add("broken stereo links played as individual panned zones")
            kind = 1
        region = (self.pcm + start * 2, end - start)
        return dict(
            left=region, right=region, rate=rate, root=gen(58, root if root <= 127 else 60),
            tune=gen(51) * 100 + gen(52) + correction, scale=gen(56, 100),
            fixedKey=gen(46, -1), fixedVel=gen(47, -1),
            keyLo=key_lo, keyHi=key_hi, velLo=vel_lo, velHi=vel_hi,
            mode=mode, loopStart=loop if mode else 0, loopEnd=until if mode else end-start,
            attenuation=max(0, min(1440, gen(48))), zonePan=max(-500, min(500, gen(17))),
            delay=gen(33, -12000), attack=gen(34, -12000), hold=gen(35, -12000),
            decay=gen(36, -12000), sustainCB=max(0, min(1440, gen(37))),
            release=gen(38, -12000), keyHold=gen(39), keyDecay=gen(40),
            sample=sample, link=link, kind=kind)


def pair_channels(layers):
    pending = defaultdict(list)
    result = []
    for layer in layers:
        sample, link, kind = (layer.pop(key) for key in ("sample", "link", "kind"))
        if kind != 1:
            settings = tuple((k, v) for k, v in layer.items() if k not in ("left", "right", "zonePan"))
            signature = (settings, layer["left"][1])
            partners = pending[link, signature]
            if partners:
                other = partners.pop()
                if kind == 4:
                    other["left"] = layer["left"]
                    other["rightPan"], other["zonePan"] = other["zonePan"], layer["zonePan"]
                else:
                    other["right"] = layer["left"]
                    other["rightPan"] = layer["zonePan"]
                if other["zonePan"] == other["rightPan"] == 0:
                    other["zonePan"], other["rightPan"] = -500, 500
                continue
            pending[sample, signature].append(layer)
        result.append(layer)
    return result


GM_BANKS = {"aspirin", "chaos", "fluidr3_gm", "generalusergs", "jclive", "sbawe32",
            "sblive", "soundblasterold"}
GM_FAMILIES = ("Piano", "Chromatic Percussion", "Organ", "Guitar", "Bass", "Strings",
               "Ensemble", "Brass", "Reed", "Pipe", "Synth Lead", "Synth Pad",
               "Synth Effects", "Ethnic", "Percussive", "Sound Effects")
DEDICATED_FAMILIES = {
    "acoustic guitar": "Guitar", "gibson les paul": "Guitar", "lespaul": "Guitar",
    "lk-acousticsteel": "Guitar", "lk-godin-nylon": "Guitar", "soul ahhs": "Ensemble",
    "stratocaster": "Guitar",
}


PERCUSSION_BANKS = {
    "generalusergs": {120, 128},
    "jclive": {126, 127, 128},
}


def family(stem, bank, program, general_midi):
    if bank in PERCUSSION_BANKS.get(stem.lower(), (128,)):
        return "Percussion"
    if stem.lower() in DEDICATED_FAMILIES:
        return DEDICATED_FAMILIES[stem.lower()]
    if general_midi and bank < 128 and 0 <= program < 128:
        return GM_FAMILIES[program // 8]
    return "Other"


def coverage(layers):
    return sorted({(row["keyLo"], row["keyHi"], row["velLo"], row["velHi"])
                   for row in layers})


def key_spans(zones, velocity=None):
    keys = sorted({key for low, high, soft, hard in zones
                   if (velocity is None and hard > 0) or
                   (velocity is not None and velocity > 0 and soft <= velocity <= hard)
                   for key in range(low, high + 1)})
    spans = []
    for key in keys:
        if spans and spans[-1][1] + 1 == key:
            spans[-1][1] = key
        else:
            spans.append([key, key])
    return spans


def catalog(folder):
    require(folder.is_dir(), f"folder not found: {folder}")
    files = sorted((p for p in folder.rglob("*") if p.is_file() and p.suffix.lower() == ".sf2"),
                   key=lambda p: (p.name.lower(), p.name, str(p)))
    stems = defaultdict(list)
    for path in files:
        stems[path.stem].append(path)
    warnings = []
    presets = []
    groups = defaultdict(int)
    for path in files:
        if len(stems[path.stem]) > 1:
            warnings.append(f"ambiguous stem {path.stem}: {path}")
            continue
        try:
            with path.open("rb") as file:
                bank = Bank(file)
                version = stamp(file)
        except (ValueError, KeyError, OSError, struct.error) as error:
            warnings.append(f"{path}: {error}")
            continue
        general_midi = path.stem.lower() in GM_BANKS
        for (number, program), (display, _) in sorted(bank.presets.items()):
            address = f"sf/{path.stem}/{number}/{program}"
            group = shorthand(display)
            selector = f"{group}:{groups[group]}" if group else ""
            groups[group] += 1
            presets.append(dict(address=address, bank=number,
                                family=family(path.stem, number, program, general_midi),
                                name=display, path=str(path),
                                program=program, selector=selector, stamp=version))
    require(presets, "; ".join(warnings) or f"no SF2 presets in {folder}")
    return {"presets": presets, "warnings": warnings}


def main(output, operation, path, *args):
    if operation == "catalog":
        data = catalog(Path(path))
    else:
        require(operation in ("preset", "coverage"), "unknown operation")
        version, bank, program = args
        with open(path, "rb") as file:
            require(stamp(file) == version, "bank changed; reload the catalog")
            data = Bank(file).layers(int(bank), int(program))
        if operation == "coverage":
            data = {"coverage": coverage(data["layers"])}
    with open(output, "x", encoding="utf-8") as file:
        json.dump({key: value for key, value in data.items() if key != "warnings"}, file)


if __name__ == "__main__":
    try:
        main(*sys.argv[1:])
    except (KeyError, ValueError, OSError, struct.error) as error:
        sys.exit(f"SoundFont: {error}")
