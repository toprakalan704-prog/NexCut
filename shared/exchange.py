"""Reference implementation of the NexCut references-only exchange format (Python 3.12)."""
import hashlib
import json
import re
import stat
import zipfile
from pathlib import Path


def require(condition):
    if not condition:
        raise ValueError("Invalid NexCut exchange archive")


def validate(project):
    require(type(project) is dict and project.get("schema") == 1)
    require(project.get("timebase") == [1, 1000000])
    canvas = project["canvas"]
    require(all(type(canvas[k]) is int and 0 < canvas[k] <= 8192 for k in ("width", "height")))
    require(canvas["color"] in ("sRGB", "bt709"))
    assets = project["assets"]
    require(type(assets) is list and 1 <= len(assets) <= 100)
    ids = set()
    for asset in assets:
        key = asset["id"]
        require(re.fullmatch(r"a[0-9]{1,4}", key) and key not in ids)
        require(asset["ref"] == "media/" + key)
        require(re.fullmatch(r"[0-9a-f]{64}", asset["sha256"]))
        ids.add(key)
    require(type(project["clips"]) is list and 1 <= len(project["clips"]) <= 48)
    for clip in project["clips"]:
        require(clip["asset"] in ids)
        require(type(clip["in"]) is int and type(clip["out"]) is int)
        require(0 <= clip["in"] < clip["out"] <= 86400000000)
        require(type(clip["effects"]) is list and len(clip["effects"]) <= 32)
        for effect in clip["effects"]:
            require(re.fullmatch(r"[a-z][a-z0-9_.-]{0,63}", effect["id"]))
    return project


def unique(pairs):
    result = dict(pairs)
    require(len(result) == len(pairs))
    return result


def encode(data):
    return json.dumps(data, ensure_ascii=False, sort_keys=True, allow_nan=False).encode()


def write(path, project):
    body = encode(validate(project))
    require(len(body) <= 2_000_000)
    manifest = dict(version=1, mode="references", sha256=hashlib.sha256(body).hexdigest())
    with zipfile.ZipFile(path, "x", compression=zipfile.ZIP_STORED) as z:
        z.writestr("manifest.json", encode(manifest))
        z.writestr("project.json", body)


def read(path):
    path = Path(path)
    require(not path.is_symlink() and path.is_file() and path.stat().st_size <= 2_010_000)
    with zipfile.ZipFile(path) as z:
        expected = {"manifest.json": 4096, "project.json": 2_000_000}
        require(len(z.infolist()) == 2 and set(z.namelist()) == set(expected))
        raw = {}
        for entry in z.infolist():
            require(entry.orig_filename == entry.filename)
            require(entry.compress_type == zipfile.ZIP_STORED and entry.flag_bits & 1 == 0)
            require(stat.S_IFMT(entry.external_attr >> 16) in (0, stat.S_IFREG))
            require(not entry.external_attr & 0x400)
            require(entry.compress_size == entry.file_size <= expected[entry.filename])
            raw[entry.filename] = z.read(entry)
    manifest = json.loads(raw["manifest.json"].decode(), object_pairs_hook=unique)
    body = raw["project.json"]
    require(manifest["version"] == 1 and manifest["mode"] == "references")
    require(hashlib.sha256(body).hexdigest() == manifest["sha256"])
    project = json.loads(body.decode(), object_pairs_hook=unique)
    encode(project)  # reject NaN and non-finite numbers, including exponent overflow
    return validate(project)


def relink(project, selected):
    """Only read caller-selected files. Archive paths never reach the filesystem."""
    validate(project)
    missing = []
    for asset in project["assets"]:
        path = selected.get(asset["id"])
        if path is None:
            missing.append(asset["id"])
            continue
        path = Path(path)
        require(path.is_file() and not path.is_symlink() and not path.is_junction())
        with path.open("rb") as stream:
            require(hashlib.file_digest(stream, "sha256").hexdigest() == asset["sha256"])
    return missing
