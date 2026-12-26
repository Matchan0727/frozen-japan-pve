"""Regression tests for the resource pack pipeline (merge_rp.py / validate_rp.py).

Run: python -m unittest discover -s scripts -p "test_*.py"
"""

from __future__ import annotations

import contextlib
import hashlib
import io
import json
import struct
import sys
import tempfile
import unittest
import zipfile
import zlib
from pathlib import Path

SCRIPT_DIR = Path(__file__).resolve().parent
sys.path.insert(0, str(SCRIPT_DIR))

from merge_rp import merge_packs  # noqa: E402
from validate_rp import validate_references  # noqa: E402


def _chunk(kind: bytes, body: bytes) -> bytes:
    return struct.pack(">I", len(body)) + kind + body + struct.pack(">I", zlib.crc32(kind + body))


PNG = (
    b"\x89PNG\r\n\x1a\n"
    + _chunk(b"IHDR", struct.pack(">IIBBBBB", 1, 1, 8, 6, 0, 0, 0))
    + _chunk(b"IDAT", zlib.compress(b"\x00\x00\x00\x00\x00"))
    + _chunk(b"IEND", b"")
)
MCMETA = {"pack": {"min_format": [97, 1], "max_format": [99, 0], "description": "test"}}


def _write(root: Path, files: dict) -> Path:
    for name, content in files.items():
        path = root / name
        path.parent.mkdir(parents=True, exist_ok=True)
        if isinstance(content, bytes):
            path.write_bytes(content)
        else:
            path.write_text(content if isinstance(content, str) else json.dumps(content), encoding="utf-8")
    return root


def _bettermodel_files(item: str) -> dict:
    """What BetterModel generates for one bone whose generated id is ``item``."""
    return {
        "pack.mcmeta": MCMETA,
        f"assets/bettermodel/items/{item}.json": {"model": {"type": "model", "model": f"bettermodel:item/{item}"}},
        f"assets/bettermodel/models/item/{item}.json": {"textures": {"0": f"bettermodel:item/{item}"}},
        f"assets/bettermodel/textures/item/{item}.png": PNG,
    }


class MergeTest(unittest.TestCase):
    def setUp(self) -> None:
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.tmp = Path(tmp.name)
        self.ui = _write(self.tmp / "ui", {
            "pack.mcmeta": MCMETA,
            "assets/winter/font/hud.json": {"providers": [{"type": "space", "advances": {"\ue000": 1}}]},
        })
        self.kt = _write(self.tmp, {"UiGlyphs.kt": 'const val SPACE = "\\uE000"'}) / "UiGlyphs.kt"
        self.models = _write(self.tmp / "source", {"props/firewood_bundle.bbmodel": "bbmodel-v1"})
        self.output = self.tmp / "out" / "pack.zip"

    def _server(self, name: str, item: str, source: str = "bbmodel-v1") -> tuple[Path, Path]:
        """build.zip and the refs file the plugin writes for it."""
        build = self.tmp / name / "BetterModel" / "build.zip"
        build.parent.mkdir(parents=True)
        with zipfile.ZipFile(build, "w") as zf:
            for path, content in _bettermodel_files(item).items():
                zf.writestr(path, content if isinstance(content, bytes) else json.dumps(content))
        refs = _write(self.tmp / name / "FrozenJapanPvE", {"bettermodel-refs.json": {
            "betterModelVersion": name,
            "packSha1": hashlib.sha1(build.read_bytes()).hexdigest(),
            "models": {"firewood_bundle": {
                "sourceSha256": hashlib.sha256(source.encode()).hexdigest(),
                "items": [f"bettermodel:{item}"],
            }},
        }}) / "bettermodel-refs.json"
        return build, refs

    def _merge(self, bm: Path, refs: Path | None = None) -> tuple[int, str]:
        out, err = io.StringIO(), io.StringIO()
        with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
            code = merge_packs(self.ui, bm, self.output, self.kt, refs_path=refs, models_dir=self.models)
        return code, err.getvalue()

    def test_current_server_pack_is_merged_with_hash(self) -> None:
        build, _ = self._server("3.9.0", "a/new")
        code, err = self._merge(build)
        self.assertEqual(0, code, err)
        with zipfile.ZipFile(self.output) as zf:
            self.assertIn("assets/bettermodel/items/a/new.json", zf.namelist())
            self.assertIn("assets/winter/font/hud.json", zf.namelist())
        self.assertEqual(
            hashlib.sha1(self.output.read_bytes()).hexdigest(),
            self.output.with_name("pack.zip.sha1").read_text().strip(),
        )

    def test_committed_copy_of_generated_assets_is_rejected(self) -> None:
        """The missing firewood bundle: a 3.8.0 copy shipped to a 3.9.0 server."""
        _write(self.ui, {k: v for k, v in _bettermodel_files("a/old").items() if k.startswith("assets/")})
        build, _ = self._server("3.9.0", "a/new")
        code, err = self._merge(build)
        self.assertEqual(1, code)
        self.assertIn("[STALE]", err)
        self.assertFalse(self.output.exists())

    def test_pack_from_before_the_update_is_rejected_and_old_output_removed(self) -> None:
        old_build, _ = self._server("3.8.0", "a/old")
        self.assertEqual(0, self._merge(old_build)[0])
        _, new_refs = self._server("3.9.0", "a/new")
        code, err = self._merge(old_build, new_refs)
        self.assertEqual(1, code)
        self.assertIn("[MISSING_ITEM_MODEL] model 'firewood_bundle': server sends 'bettermodel:a/new'", err)
        self.assertIn("[STALE]", err)
        self.assertFalse(self.output.exists())
        self.assertFalse(self.output.with_name("pack.zip.sha1").exists())

    def test_server_with_an_older_or_unloaded_model_is_rejected(self) -> None:
        build, _ = self._server("3.9.0", "a/new", source="bbmodel-v0")
        self.assertIn("different file", self._merge(build)[1])
        _write(self.models, {"enemies/winter_bear.bbmodel": "bear"})
        self.assertIn("'winter_bear' is not loaded", self._merge(build)[1])

    def test_failure_without_a_bettermodel_pack_removes_the_previous_output(self) -> None:
        build, _ = self._server("3.9.0", "a/new")
        self.assertEqual(0, self._merge(build)[0])
        self.assertEqual(1, self._merge(self.tmp / "nowhere" / "build.zip")[0])
        self.assertFalse(self.output.exists())

    def test_missing_refs_file_is_an_error(self) -> None:
        build, refs = self._server("3.9.0", "a/new")
        refs.unlink()
        code, err = self._merge(build)
        self.assertEqual(1, code)
        self.assertIn("bettermodel-refs.json", err)

    def test_conflicts_that_would_lose_a_file_are_errors(self) -> None:
        build, _ = self._server("3.9.0", "a/new")
        _write(self.ui, {"assets/minecraft/items/stick.json": "{broken"})
        with zipfile.ZipFile(build, "a") as zf:
            zf.writestr("assets/minecraft/items/stick.json", "{}")
        code, err = self._merge(build)
        self.assertEqual(1, code)
        self.assertIn("JSON merge failed", err)

    def test_entries_that_would_silently_overwrite_are_errors(self) -> None:
        build, _ = self._server("3.9.0", "a/new")
        _write(self.ui, {"assets/winter/textures/item/y.png": PNG})
        with zipfile.ZipFile(build, "a") as zf:
            zf.writestr("assets/winter/textures/item/y.png", PNG + b"\0")
        self.assertIn("differs between", self._merge(build)[1])
        with zipfile.ZipFile(build, "a") as zf, contextlib.redirect_stderr(io.StringIO()):
            zf.writestr("assets/winter/textures/item/Y.png", PNG)
        self.assertIn("overwrite each other", self._merge(build)[1])


class ReferenceTest(unittest.TestCase):
    def _errors(self, files: dict) -> str:
        with tempfile.TemporaryDirectory() as tmp:
            return "\n".join(validate_references(_write(Path(tmp), {"pack.mcmeta": MCMETA, **files})))

    def _item(self, model: str) -> dict:
        return {"assets/winter/items/x.json": {"model": {
            "type": "minecraft:condition", "property": "minecraft:using_item",
            "on_true": {"type": "minecraft:model", "model": model},
            "on_false": {"type": "minecraft:special", "base": model, "model": {"type": "minecraft:shield"}},
        }}}

    def test_complete_chain_with_vanilla_parts_passes(self) -> None:
        self.assertEqual("", self._errors({
            **self._item("winter:item/x"),
            "assets/winter/models/item/x.json": {
                "parent": "minecraft:item/generated",
                "textures": {"layer0": "winter:item/x", "particle": "#layer0", "base": {"sprite": "block/stone"}},
            },
            "assets/winter/textures/item/x.png": PNG,
        }))

    def test_each_broken_link_is_reported(self) -> None:
        self.assertIn("[MISSING_MODEL]", self._errors(self._item("winter:item/gone")))
        self.assertIn("[MISSING_MODEL]", self._errors(self._item("wintr:item/x")))
        model = "assets/winter/models/item/x.json"
        self.assertIn("[MISSING_MODEL]", self._errors({model: {"parent": "winter:item/gone"}}))
        self.assertIn("[MISSING_TEXTURE]", self._errors({model: {"textures": {"0": "winter:item/gone"}}}))
        self.assertIn("[REF]", self._errors({"assets/winter/items/x.json": {"model": {"type": "minecraft:model"}}}))
        self.assertIn("[REF]", self._errors({"assets/winter/items/x.json": {}}))
        self.assertIn("[ATLAS]", self._errors({
            model: {"textures": {"0": "winter:other/x"}}, "assets/winter/textures/other/x.png": PNG,
            "assets/minecraft/atlases/gui.json": {"sources": [{"type": "directory", "source": "other"}]},
        }))
        self.assertIn("[CYCLE]", self._errors({model: {"parent": "winter:item/x"}}))
        self.assertIn("[ATLAS]", self._errors({
            model: {"textures": {"0": "winter:other/x"}}, "assets/winter/textures/other/x.png": PNG,
        }))

    def test_bad_files_and_names_are_reported(self) -> None:
        self.assertIn("[PATH]", self._errors({"assets/winter/textures/item/Upper.png": PNG}))
        self.assertIn("[INVALID_PNG]", self._errors({"assets/winter/textures/item/x.png": PNG[:-6]}))
        # ZIP entries are case sensitive even where the build machine is not.
        self.assertIn("[MISSING_TEXTURE]", self._errors({
            "assets/winter/models/item/x.json": {"textures": {"0": "winter:item/x"}},
            "assets/winter/textures/item/X.png": PNG,
        }))
        self.assertIn("[MCMETA]", self._errors({"pack.mcmeta": {"pack": {"description": "x"}}}))


class RepositoryTest(unittest.TestCase):
    def test_no_generated_bettermodel_assets_are_committed(self) -> None:
        self.assertFalse((SCRIPT_DIR.parent / "resourcepack" / "assets" / "bettermodel").exists())

    def test_repository_pack_has_no_broken_references(self) -> None:
        self.assertEqual([], validate_references(SCRIPT_DIR.parent / "resourcepack"))


if __name__ == "__main__":
    unittest.main()
