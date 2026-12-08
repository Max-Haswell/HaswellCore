#!/usr/bin/env python3
"""Verify the release libraries archive contains the bundled Gravit-patched server JAR."""

import argparse
import hashlib
from pathlib import Path
import sys
import zipfile

ARCHIVE_SERVER_JAR = "libraries/net/minecraft/server/1.7.10/server-1.7.10.jar"


def verify(archive_path, patched_jar_path, sidecar_path):
    patched_jar = Path(patched_jar_path).read_bytes()
    expected_md5 = Path(sidecar_path).read_text(encoding="ascii").strip().lower()
    actual_md5 = hashlib.md5(patched_jar).hexdigest()
    if expected_md5 != actual_md5:
        raise ValueError(
            "tracked Gravit server JAR sidecar does not match its source file: "
            f"expected {expected_md5}, got {actual_md5}"
        )

    with zipfile.ZipFile(archive_path) as archive:
        jar_entries = [item for item in archive.infolist() if item.filename == ARCHIVE_SERVER_JAR]
        sidecar_entries = [
            item for item in archive.infolist()
            if item.filename == ARCHIVE_SERVER_JAR + ".md5"
        ]
        if len(jar_entries) != 1 or len(sidecar_entries) != 1:
            raise ValueError(
                "release archive must contain exactly one patched server JAR and one MD5 sidecar "
                f"(found {len(jar_entries)} JAR entries and {len(sidecar_entries)} sidecars)"
            )
        packaged_jar = archive.read(jar_entries[0])
        packaged_sidecar = archive.read(sidecar_entries[0]).decode("ascii").strip().lower()

    packaged_md5 = hashlib.md5(packaged_jar).hexdigest()
    if packaged_jar != patched_jar:
        raise ValueError("release archive contains a different server-1.7.10.jar than the tracked Gravit-patched JAR")
    if packaged_sidecar != expected_md5 or packaged_md5 != expected_md5:
        raise ValueError(
            "release archive server JAR checksum sidecar is wrong: "
            f"sidecar={packaged_sidecar}, actual={packaged_md5}, expected={expected_md5}"
        )
    return packaged_md5


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive", help="generated libraries ZIP")
    parser.add_argument(
        "--server-jar",
        default="build-support/gravit-authlib/server-1.7.10.jar",
        help="tracked Gravit-patched server JAR",
    )
    parser.add_argument(
        "--sidecar",
        default="build-support/gravit-authlib/server-1.7.10.jar.md5",
        help="tracked MD5 sidecar for the patched server JAR",
    )
    args = parser.parse_args()
    try:
        md5 = verify(args.archive, args.server_jar, args.sidecar)
    except (OSError, KeyError, zipfile.BadZipFile, ValueError) as exc:
        print(f"::error::Gravit AuthLib archive check failed: {exc}", file=sys.stderr)
        return 1
    print(f"Gravit-patched server JAR is present in {args.archive} (MD5 {md5}).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
