#!/usr/bin/env python3
"""Validate and safely extract the APK Agent Pro source archive.

The ZIP central directory is treated as untrusted input. Extraction is streamed
with explicit limits; zipfile.extractall() is intentionally not used.
"""
from __future__ import annotations

import argparse
import os
from pathlib import Path, PurePosixPath
import shutil
import stat
import tempfile
import unittest
import zipfile
import sys
from unittest import mock

MAX_ENTRIES = 20_000
MAX_ENTRY_BYTES = 256 * 1024 * 1024
MAX_TOTAL_BYTES = 1024 * 1024 * 1024
MAX_COMPRESSION_RATIO = 200.0
CHUNK = 1024 * 1024


class ArchiveSafetyError(ValueError):
    pass


def normalized_name(raw: str) -> str:
    if not raw or "\x00" in raw:
        raise ArchiveSafetyError("empty or NUL-containing ZIP entry name")
    name = raw.replace("\\", "/")
    if name.startswith("/") or name.startswith("//"):
        raise ArchiveSafetyError(f"absolute ZIP entry path blocked: {raw!r}")
    if len(name) >= 2 and name[1] == ":":
        raise ArchiveSafetyError(f"drive-qualified ZIP entry path blocked: {raw!r}")
    parts = name.split("/")
    if any(part in (".", "..") for part in parts):
        raise ArchiveSafetyError(f"dot-segment ZIP entry path blocked: {raw!r}")
    normalized = str(PurePosixPath(name))
    if normalized in ("", "."):
        raise ArchiveSafetyError(f"invalid ZIP entry path: {raw!r}")
    return normalized.rstrip("/") if raw.endswith(("/", "\\")) else normalized


def validate_archive(zf: zipfile.ZipFile) -> list[tuple[zipfile.ZipInfo, str]]:
    infos = zf.infolist()
    if len(infos) > MAX_ENTRIES:
        raise ArchiveSafetyError(f"entry-count limit exceeded: {len(infos)} > {MAX_ENTRIES}")
    seen: set[str] = set()
    total = 0
    validated = []
    for info in infos:
        name = normalized_name(info.filename)
        key = name.casefold()
        if key in seen:
            raise ArchiveSafetyError(f"duplicate normalized ZIP entry: {name}")
        seen.add(key)
        mode = (info.external_attr >> 16) & 0xFFFF
        if stat.S_ISLNK(mode):
            raise ArchiveSafetyError(f"symbolic-link ZIP entry blocked: {name}")
        if info.file_size < 0 or info.compress_size < 0:
            raise ArchiveSafetyError(f"negative ZIP size metadata: {name}")
        if info.file_size > MAX_ENTRY_BYTES:
            raise ArchiveSafetyError(f"per-entry size limit exceeded: {name}")
        total += info.file_size
        if total > MAX_TOTAL_BYTES:
            raise ArchiveSafetyError(f"total uncompressed size limit exceeded: {total}")
        if info.file_size:
            ratio = float("inf") if info.compress_size == 0 else info.file_size / info.compress_size
            if ratio > MAX_COMPRESSION_RATIO:
                raise ArchiveSafetyError(
                    f"compression-ratio limit exceeded for {name}: {ratio:.1f} > {MAX_COMPRESSION_RATIO}"
                )
        validated.append((info, name))
    return validated


GENERATED_DIRS = {
    "build", ".gradle", ".kotlin", ".git", ".idea", ".cxx",
    ".externalNativeBuild", "captures"
}
GENERATED_FILES = {
    "debug.keystore", "ci-shared-debug-signing.init.gradle",
    "run-memory-target-emulator-tests.sh", "app-signature.txt",
    "target-signature.txt", "local.properties"
}

def is_generated_entry(name: str) -> bool:
    path = PurePosixPath(name)
    return any(part in GENERATED_DIRS for part in path.parts) or path.name in GENERATED_FILES


def sanitize_generated_entries(archive: Path) -> int:
    """Remove known CI build/cache outputs without extracting untrusted entries."""
    temporary = archive.with_suffix(archive.suffix + ".sanitized.tmp")
    removed = 0
    with zipfile.ZipFile(archive, "r") as source:
        infos = source.infolist()
        if len(infos) > MAX_ENTRIES:
            raise ArchiveSafetyError(f"entry-count limit exceeded: {len(infos)} > {MAX_ENTRIES}")
        seen: set[str] = set()
        total = 0
        retained: list[tuple[zipfile.ZipInfo, str]] = []
        for info in infos:
            name = normalized_name(info.filename)
            key = name.casefold()
            if key in seen:
                raise ArchiveSafetyError(f"duplicate normalized ZIP entry: {name}")
            seen.add(key)
            mode = (info.external_attr >> 16) & 0xFFFF
            if stat.S_ISLNK(mode):
                raise ArchiveSafetyError(f"symbolic-link ZIP entry blocked: {name}")
            if info.file_size < 0 or info.compress_size < 0 or info.file_size > MAX_ENTRY_BYTES:
                raise ArchiveSafetyError(f"invalid or oversized ZIP entry metadata: {name}")
            total += info.file_size
            if total > MAX_TOTAL_BYTES:
                raise ArchiveSafetyError(f"total uncompressed size limit exceeded: {total}")
            if is_generated_entry(name):
                removed += 1
                continue
            if info.file_size:
                ratio = float('inf') if info.compress_size == 0 else info.file_size / info.compress_size
                if ratio > MAX_COMPRESSION_RATIO:
                    raise ArchiveSafetyError(f"compression-ratio limit exceeded for retained entry {name}: {ratio:.1f} > {MAX_COMPRESSION_RATIO}")
            retained.append((info, name))
        if removed:
            with zipfile.ZipFile(temporary, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=6) as output:
                for info, name in retained:
                    if info.is_dir():
                        output.writestr(name.rstrip("/") + "/", b"")
                        continue
                    target_info = zipfile.ZipInfo(name)
                    target_info.compress_type = zipfile.ZIP_DEFLATED
                    target_info.external_attr = info.external_attr
                    target_info.date_time = info.date_time
                    with source.open(info, "r") as input_stream, output.open(target_info, "w") as output_stream:
                        shutil.copyfileobj(input_stream, output_stream, CHUNK)
            os.replace(temporary, archive)
    return removed

def safe_extract(archive: Path, destination: Path) -> int:
    destination.mkdir(parents=True, exist_ok=True)
    root = destination.resolve()
    extracted = 0
    with zipfile.ZipFile(archive, "r") as zf:
        entries = validate_archive(zf)
        for info, name in entries:
            is_dir = info.is_dir() or info.filename.endswith(("/", "\\"))
            target = (root / Path(*PurePosixPath(name).parts)).resolve()
            if target != root and root not in target.parents:
                raise ArchiveSafetyError(f"entry escapes extraction root: {name}")
            if is_dir:
                target.mkdir(parents=True, exist_ok=True)
                continue
            target.parent.mkdir(parents=True, exist_ok=True)
            written = 0
            with zf.open(info, "r") as src, target.open("xb") as dst:
                while True:
                    block = src.read(CHUNK)
                    if not block:
                        break
                    written += len(block)
                    if written > MAX_ENTRY_BYTES:
                        raise ArchiveSafetyError(f"streamed entry limit exceeded: {name}")
                    dst.write(block)
            if written != info.file_size:
                raise ArchiveSafetyError(f"ZIP size mismatch for {name}: declared={info.file_size}, actual={written}")
            extracted += 1
    return extracted


class ArchiveSafetyTests(unittest.TestCase):
    def make_zip(self, entries):
        tmp = tempfile.NamedTemporaryFile(suffix=".zip", delete=False)
        tmp.close()
        with zipfile.ZipFile(tmp.name, "w", zipfile.ZIP_DEFLATED) as zf:
            for name, data in entries:
                zf.writestr(name, data)
        self.addCleanup(lambda: os.path.exists(tmp.name) and os.unlink(tmp.name))
        return Path(tmp.name)

    def test_valid_archive_extracts(self):
        archive = self.make_zip([("project/settings.gradle.kts", b"ok"), ("project/app/src/Main.kt", b"hello")])
        with tempfile.TemporaryDirectory() as td:
            self.assertEqual(safe_extract(archive, Path(td)), 2)
            self.assertEqual((Path(td) / "project/app/src/Main.kt").read_bytes(), b"hello")

    def test_parent_traversal_is_rejected(self):
        archive = self.make_zip([("../escape.txt", b"bad")])
        with zipfile.ZipFile(archive) as zf, self.assertRaises(ArchiveSafetyError):
            validate_archive(zf)

    def test_absolute_and_windows_paths_are_rejected(self):
        for name in ("/tmp/escape", "C:\\temp\\escape"):
            archive = self.make_zip([(name, b"bad")])
            with zipfile.ZipFile(archive) as zf, self.assertRaises(ArchiveSafetyError):
                validate_archive(zf)

    def test_duplicate_normalized_names_are_rejected(self):
        archive = self.make_zip([("a\\b.txt", b"one"), ("a/b.txt", b"two")])
        with zipfile.ZipFile(archive) as zf, self.assertRaises(ArchiveSafetyError):
            validate_archive(zf)

    def test_entry_size_limit_is_enforced(self):
        info = zipfile.ZipInfo("huge.bin")
        info.file_size = MAX_ENTRY_BYTES + 1
        info.compress_size = MAX_ENTRY_BYTES + 1
        with self.assertRaises(ArchiveSafetyError):
            validate_archive(type("FakeZip", (), {"infolist": lambda self: [info]})())

    def test_compression_ratio_limit_is_enforced(self):
        archive = self.make_zip([("bomb.txt", b"A" * 200_000)])
        with zipfile.ZipFile(archive) as zf, self.assertRaises(ArchiveSafetyError):
            validate_archive(zf)

    def test_sanitizer_removes_generated_build_cache_without_extracting_it(self):
        archive = self.make_zip([
            ("project/settings.gradle.kts", b"plugins {}"),
            ("project/app/build/kotlin/cache/outputs.tab", b"A" * 200_000),
            ("project/debug.keystore", b"temporary-key"),
        ])
        self.assertEqual(sanitize_generated_entries(archive), 2)
        with zipfile.ZipFile(archive) as zf:
            self.assertEqual([i.filename for i in zf.infolist()], ["project/settings.gradle.kts"])
        with tempfile.TemporaryDirectory() as td:
            self.assertEqual(safe_extract(archive, Path(td)), 1)

    def test_cli_sanitize_generated_does_not_require_destination(self):
        archive = self.make_zip([
            ("project/settings.gradle.kts", b"plugins {}"),
            ("project/app/build/cache.bin", b"A" * 4096),
        ])
        with mock.patch.object(sys, "argv", [
            "archive_safety.py", "--archive", str(archive), "--sanitize-generated"
        ]):
            main()
        with zipfile.ZipFile(archive) as zf:
            self.assertEqual([i.filename for i in zf.infolist()], ["project/settings.gradle.kts"])


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--self-test", action="store_true")
    parser.add_argument("--archive", type=Path)
    parser.add_argument("--destination", type=Path)
    parser.add_argument("--sanitize-generated", action="store_true")
    args = parser.parse_args()
    if args.sanitize_generated:
        if not args.archive:
            parser.error("--archive is required with --sanitize-generated")
        removed = sanitize_generated_entries(args.archive)
        print(f"GENERATED_SOURCE_ENTRIES_REMOVED={removed}")
    if args.self_test:
        suite = unittest.defaultTestLoader.loadTestsFromTestCase(ArchiveSafetyTests)
        result = unittest.TextTestRunner(verbosity=2).run(suite)
        if not result.wasSuccessful():
            raise SystemExit(1)
    if args.archive:
        if args.destination:
            count = safe_extract(args.archive, args.destination)
            print(f"ARCHIVE_SAFE_EXTRACTION_OK=true FILES={count}")
        elif not args.sanitize_generated:
            parser.error("--destination is required with --archive unless --sanitize-generated is used")


if __name__ == "__main__":
    main()
