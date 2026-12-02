import json
import shlex
import struct
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

from Tools.soundfont import Bank, FORMATS, catalog, coverage, key_spans, main, stamp


def chunk(tag, payload):
    return tag + struct.pack("<I", len(payload)) + payload + bytes(len(payload) % 2)


def list_chunk(kind, content):
    return chunk(b"LIST", kind + content)


def fixture(display=b" Bass--One ", root=60, bank_number=2, program=3):
    tables = {
        "ibag": [(0, 0), (3, 0), (8, 0), (13, 0)],
        "igen": [(17, 100), (48, 120), (54, 3),
                 (43, 0x4030), (44, 0x7f40), (17, 65036), (48, 20), (53, 0),
                 (43, 0x4030), (44, 0x7f40), (17, 500), (48, 20), (53, 1), (0, 0)],
        "imod": [(0, 0, 0, 0, 0)],
        "inst": [(b"Stereo", 0), (b"EOI", 3)],
        "pbag": [(0, 0), (2, 0), (5, 0)],
        "pgen": [(48, 15), (52, 25), (43, 0x3f20), (48, 10), (41, 0), (0, 0)],
        "phdr": [(display, program, bank_number, 0, 0, 0, 0), (b"EOP", 0, 0, 2, 0, 0, 0)],
        "pmod": [(0, 0, 0, 0, 0)],
        "shdr": [(b"Left", 0, 12, 2, 10, 22050, root, -5, 1, 4),
                 (b"Right", 16, 28, 18, 26, 22050, root, -5, 0, 2),
                 (b"EOS", 0, 0, 0, 0, 0, 0, 0, 0, 0)],
    }
    pdta = b"".join(chunk(key.encode(), b"".join(struct.pack("<" + FORMATS[key], *row)
                                                for row in tables[key]))
                    for key in ("phdr", "pbag", "pmod", "pgen", "inst", "ibag", "imod", "igen", "shdr"))
    info = list_chunk(b"INFO", chunk(b"ifil", struct.pack("<HH", 2, 1)))
    pcm = list_chunk(b"sdta", chunk(b"smpl", struct.pack("<32h", *range(-16, 16))))
    return chunk(b"RIFF", b"sfbk" + info + pcm + list_chunk(b"pdta", pdta))


class SoundfontTests(unittest.TestCase):
    def test_zone_inheritance_and_stereo(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder, "Test.sf2")
            path.write_bytes(fixture())
            with path.open("rb") as file:
                bank = Bank(file)
                result = bank.layers(2, 3)
                self.assertEqual(result["warnings"], [])
                layer, = result["layers"]
                self.assertEqual((layer["keyLo"], layer["keyHi"]), (48, 63))
                self.assertEqual((layer["velLo"], layer["velHi"]), (64, 127))
                self.assertEqual((layer["zonePan"], layer["rightPan"]), (-500, 500))
                self.assertEqual((layer["attenuation"], layer["tune"]), (30, 20))
                self.assertEqual((layer["mode"], layer["loopStart"], layer["loopEnd"]), (3, 2, 10))
                for channel, expected in (("left", -16), ("right", 0)):
                    offset, frames = layer[channel]
                    file.seek(offset)
                    self.assertEqual(frames, 12)
                    self.assertEqual(struct.unpack("<h", file.read(2))[0], expected)

    def test_catalog_collisions_and_stable_address(self):
        with tempfile.TemporaryDirectory() as folder:
            folder = Path(folder)
            (folder / "Z:Bank.SF2").write_bytes(fixture())
            exact = "sf/Z:Bank/2/3"
            self.assertEqual(catalog(folder)["presets"][0]["selector"], "sf_bass_one:0")
            (folder / "a.sf2").write_bytes(fixture(b"BASS..ONE"))
            (folder / "empty.sf2").write_bytes(fixture(b"---"))
            rows = catalog(folder)["presets"]
            self.assertEqual([(r["selector"], r["address"]) for r in rows],
                             [("sf_bass_one:0", "sf/a/2/3"), ("", "sf/empty/2/3"),
                              ("sf_bass_one:1", exact)])
            (folder / "sub").mkdir()
            (folder / "sub/a.sf2").write_bytes(fixture())
            result = catalog(folder)
            self.assertEqual(len(result["warnings"]), 2)
            self.assertFalse(any(r["address"] == "sf/a/2/3" for r in result["presets"]))

    def test_catalog_rejects_a_folder_containing_only_invalid_banks(self):
        with tempfile.TemporaryDirectory() as folder:
            folder = Path(folder)
            bank = fixture()
            for data in (bank[:-1], bank.replace(b"EOS", b"BAD"),
                         bank.replace(b"smpl", b"sm24")):
                (folder / "Broken.sf2").write_bytes(data)
                with self.assertRaises(ValueError):
                    catalog(folder)


    def test_cli_preserves_existing_output_and_accepts_a_fresh_name(self):
        reader = Path(__file__).resolve().parents[1] / "Tools/soundfont.py"
        with tempfile.TemporaryDirectory() as folder:
            folder = Path(folder)
            (folder / "Test.sf2").write_bytes(fixture())
            old_output = folder / "existing.json"
            old_output.write_text("previous result")
            result = subprocess.run([sys.executable, str(reader), str(old_output), "catalog", str(folder)],
                                    capture_output=True, text=True)
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("File exists", result.stderr)
            self.assertEqual(old_output.read_text(), "previous result")
            fresh_output = folder / "fresh.json"
            result = subprocess.run([sys.executable, str(reader), str(fresh_output), "catalog", str(folder)],
                                    capture_output=True, text=True)
            self.assertEqual(result.returncode, 0, result.stderr)
            self.assertEqual(len(json.loads(fresh_output.read_text())["presets"]), 1)
            self.assertEqual(old_output.read_text(), "previous result")

    def test_cli_captures_failure_for_paths_with_spaces_and_apostrophes(self):
        reader = Path(__file__).resolve().parents[1] / "Tools/soundfont.py"
        with tempfile.TemporaryDirectory(prefix="px's soundfont ") as folder:
            folder = Path(folder)
            missing = folder / "Missing user's bank"
            output = folder / "result.json"
            diagnostics = folder / "result.json.log"
            command = shlex.join([sys.executable, str(reader), str(output), "catalog", str(missing)])
            command += " > " + shlex.quote(str(diagnostics)) + " 2>&1"
            result = subprocess.run(["/bin/sh", "-c", command], capture_output=True, text=True)
            self.assertNotEqual(result.returncode, 0)
            self.assertEqual(result.stdout, "")
            self.assertEqual(result.stderr, "")
            self.assertIn("SoundFont: folder not found:", diagnostics.read_text())
            self.assertIn(str(missing), diagnostics.read_text())
            self.assertFalse(output.exists())


class SoundfontBrowserTests(unittest.TestCase):
    def test_catalog_family_metadata_requires_a_known_mapping(self):
        with tempfile.TemporaryDirectory() as folder:
            folder = Path(folder)
            for filename, bank, program in (("FluidR3_GM.sf2", 0, 38),
                                            ("Custom.sf2", 0, 38),
                                            ("Drums.sf2", 128, 0),
                                            ("CustomHigh.sf2", 256, 0),
                                            ("LesPaul.sf2", 0, 0),
                                            ("Soul Ahhs.sf2", 0, 0)):
                (folder / filename).write_bytes(fixture(bank_number=bank, program=program))
            families = {Path(row["path"]).stem: row["family"] for row in catalog(folder)["presets"]}
            self.assertEqual(families, {
                "Custom": "Other", "CustomHigh": "Other", "Drums": "Percussion",
                "FluidR3_GM": "Bass", "LesPaul": "Guitar", "Soul Ahhs": "Ensemble",
            })

    def test_nonstandard_drum_banks_keep_kits_out_of_pitched_families(self):
        cases = (
            ("GeneralUserGS", 120, 32, b"Jazz Drums", "Percussion"),
            ("GeneralUserGS", 120, 0, b"Standard Drums", "Percussion"),
            ("JCLive", 126, 32, b"Jazz[PART2]", "Percussion"),
            ("JCLive", 127, 32, b"Jazz[PART3]", "Percussion"),
            ("JCLive", 126, 0, b"Standard[part2]", "Percussion"),
            ("JCLive", 127, 40, b"Brush[PART3]", "Percussion"),
            ("GeneralUserGS", 128, 32, b"Jazz", "Percussion"),
            ("GeneralUserGS", 0, 32, b"Acoustic Bass", "Bass"),
            ("JCLive", 0, 26, b"Jazz Guitar", "Guitar"),
            ("FluidR3_GM", 120, 32, b"Bass", "Bass"),
            ("FluidR3_GM", 0, 114, b"Steel Drums", "Percussive"),
        )
        for stem, bank, program, display, expected in cases:
            with self.subTest(stem=stem, bank=bank, program=program), tempfile.TemporaryDirectory() as folder:
                Path(folder, stem + ".sf2").write_bytes(fixture(display, bank_number=bank, program=program))
                row, = catalog(Path(folder))["presets"]
                self.assertEqual(row["family"], expected)
                self.assertEqual(row["address"], f"sf/{stem}/{bank}/{program}")

    def test_coverage_preserves_gaps_and_velocity_limits(self):
        zones = [(0, 40, 1, 124), (48, 84, 1, 127), (85, 127, 64, 100)]
        self.assertEqual(key_spans(zones), [[0, 40], [48, 127]])
        self.assertEqual(key_spans(zones, 100), [[0, 40], [48, 127]])
        self.assertEqual(key_spans(zones, 125), [[48, 84]])
        self.assertEqual(key_spans(zones, 0), [])
        self.assertEqual(key_spans([(0, 127, 0, 0)]), [])
        self.assertEqual(key_spans([(0, 127, 1, 124)], 127), [])

    def test_offline_coverage_uses_validated_layers_and_checks_stamp(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder, "Test.sf2")
            path.write_bytes(fixture())
            with path.open("rb") as file:
                version = stamp(file)
                expected = coverage(Bank(file).layers(2, 3)["layers"])
            output = Path(folder, "coverage.json")
            main(str(output), "coverage", str(path), version, "2", "3")
            self.assertEqual(json.loads(output.read_text())["coverage"], [list(x) for x in expected])
            self.assertEqual(expected, [(48, 63, 64, 127)])
            path.write_bytes(fixture(root=61))
            with self.assertRaisesRegex(ValueError, "bank changed"):
                main(str(output), "coverage", str(path), version, "2", "3")
