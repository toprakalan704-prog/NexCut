import json
import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile, ZipInfo
import exchange


class ExchangeTests(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.path = Path(folder.name) / "test.nexcut"
        self.project = json.loads(Path(__file__).with_name("project.json").read_bytes())

    def test_roundtrip(self):
        exchange.write(self.path, self.project)
        self.assertEqual(exchange.read(self.path), self.project)
        self.assertRaises(FileExistsError, exchange.write, self.path, self.project)
        self.assertEqual(exchange.relink(self.project, {}), ["a1"])
        media = self.path.with_name("synthetic.bin")
        media.write_bytes(b"abc")
        self.assertEqual(exchange.relink(self.project, {"a1": media}), [])
        media.write_bytes(b"abcd")
        self.assertRaises(ValueError, exchange.relink, self.project, {"a1": media})

    def test_paths_and_versions(self):
        asset = self.project["assets"][0]
        for invalid in ("../file", "C:/file", "/file", "media/a1.exe"):
            asset["ref"] = invalid
            self.assertRaises(ValueError, exchange.write, self.path, self.project)
        asset["ref"] = "media/a1"
        self.project["schema"] = 2
        self.assertRaises(ValueError, exchange.write, self.path, self.project)

    def test_malformed_zip(self):
        for name, attrs in (("../project.json", 0), ("project.json", 0o120777 << 16),
                            ("project.json", 0x400), ("project.json", 0)):
            with ZipFile(self.path, "w") as archive:
                archive.writestr("manifest.json", '{"version":1,"mode":"references","sha256":"bad"}')
                entry = ZipInfo(name)
                entry.external_attr = attrs
                archive.writestr(entry, b"{}")
            self.assertRaises(ValueError, exchange.read, self.path)
