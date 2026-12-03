"""Bounded, non-extracting archive validation shared by release evidence tools."""
from __future__ import annotations

import re
import stat
import zipfile
from pathlib import Path


def inventory(z: zipfile.ZipFile, *, expanded_limit: int, member_limit: int, count_limit: int, allow_directories: bool = False) -> dict[str, zipfile.ZipInfo]:
    entries = z.infolist()
    if not entries or len(entries) > count_limit:
        raise ValueError('archive member count outside reviewed bounds')
    files = {}
    seen = set()
    directories = set()
    total = 0
    for item in entries:
        name = item.filename
        directory = item.is_dir()
        path = name[:-1] if directory else name
        parts = path.split('/')
        mode = stat.S_IFMT(item.external_attr >> 16) if item.create_system == 3 else 0
        if (not path or len(path) > 512 or len(parts) > 16 or not re.fullmatch(r'[ -~]+', path)
                or any(p in ('', '.', '..') or p.endswith((' ', '.')) for p in parts)
                or any(c in path for c in '\\:') or path.casefold() in seen
                or item.orig_filename != name or item.flag_bits & 1
                or item.compress_type not in (zipfile.ZIP_STORED, zipfile.ZIP_DEFLATED)):
            raise ValueError('unsafe, ambiguous or unsupported archive member')
        seen.add(path.casefold())
        if directory:
            if not allow_directories or item.file_size != 0 or mode not in (0, stat.S_IFDIR):
                raise ValueError('unexpected archive directory')
            directories.add(path.casefold())
            continue
        if mode not in (0, stat.S_IFREG) or item.file_size > member_limit:
            raise ValueError('nonregular or oversized archive member')
        total += item.file_size
        if total > expanded_limit:
            raise ValueError('archive expanded byte limit exceeded')
        files[path] = item
    folded = {p.casefold() for p in files}
    for path in folded | directories:
        parts = path.split('/')
        if any('/'.join(parts[:i]) in folded for i in range(1, len(parts))):
            raise ValueError('archive file/directory collision')
    if z.testzip() is not None:
        raise ValueError('archive CRC mismatch')
    return files


def regular_archive(path: Path, limit: int) -> None:
    if path.is_symlink() or not path.is_file() or not 0 < path.stat().st_size <= limit:
        raise ValueError('invalid archive input')
