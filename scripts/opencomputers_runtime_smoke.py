#!/usr/bin/env python3
"""Boot a HaswellCore distribution with OpenComputers and verify preInit completes."""

from __future__ import annotations

import argparse
import hashlib
import io
import shutil
import subprocess
import sys
import time
import zipfile
from pathlib import Path

CONFIG_JAR = "libraries/com/typesafe/config/1.2.1/config-1.2.1.jar"
AKKA_JAR = "libraries/com/typesafe/akka/akka-actor_2.11/2.3.3/akka-actor_2.11-2.3.3.jar"
CONFIG_CLASS = "com/typesafe/config/ConfigMergeable.class"
AKKA_CLASS = "akka/actor/ActorSystem.class"
OC_PREINIT_MARKER = "Initializing OpenComputers API."
OC_PREINIT_DONE_MARKER = "Done with pre init phase."
SERVER_DONE_MARKER = "Done ("


def fail(message: str, log_path: Path | None = None) -> int:
    print(f"OPENCOMPUTERS SMOKE FAILED: {message}", file=sys.stderr)
    if log_path is not None and log_path.is_file():
        lines = log_path.read_text(encoding="utf-8", errors="replace").splitlines()
        print("--- server log tail ---", file=sys.stderr)
        print("\n".join(lines[-100:]), file=sys.stderr)
        print("--- end server log ---", file=sys.stderr)
    return 1


def verify_library_archive(archive_path: Path, server_jar: Path) -> None:
    with zipfile.ZipFile(archive_path) as archive:
        names = set(archive.namelist())
        for entry, expected_class in ((CONFIG_JAR, CONFIG_CLASS), (AKKA_JAR, AKKA_CLASS)):
            if entry not in names:
                raise ValueError(f"runtime archive is missing {entry}")
            checksum_entry = entry + ".md5"
            if checksum_entry not in names:
                raise ValueError(f"runtime archive is missing checksum {checksum_entry}")
            payload = archive.read(entry)
            recorded = archive.read(checksum_entry).decode("ascii").strip()
            actual = hashlib.md5(payload).hexdigest()
            if recorded.lower() != actual:
                raise ValueError(f"MD5 mismatch for {entry}: archive says {recorded}, got {actual}")
            with zipfile.ZipFile(io.BytesIO(payload)) as library:
                if expected_class not in library.namelist():
                    raise ValueError(f"{entry} does not contain {expected_class}")

    with zipfile.ZipFile(server_jar) as server:
        raw_manifest = server.read("META-INF/MANIFEST.MF").decode("utf-8", errors="replace")
    unfolded: list[str] = []
    for line in raw_manifest.splitlines():
        if line.startswith(" ") and unfolded:
            unfolded[-1] += line[1:]
        else:
            unfolded.append(line)
    class_path = next((line.partition(":")[2].strip() for line in unfolded if line.startswith("Class-Path:")), "")
    if CONFIG_JAR not in class_path.split():
        raise ValueError(f"server manifest Class-Path does not reference {CONFIG_JAR}")
    if AKKA_JAR not in class_path.split():
        raise ValueError(f"server manifest Class-Path does not reference {AKKA_JAR}")


def stage_server(server_jar: Path, libraries_zip: Path, vanilla_server: Path, oc_jar: Path, work_dir: Path) -> Path:
    if work_dir.exists():
        shutil.rmtree(work_dir)
    work_dir.mkdir(parents=True)

    staged_server = work_dir / "server.jar"
    shutil.copy2(server_jar, staged_server)
    with zipfile.ZipFile(libraries_zip) as archive:
        archive.extractall(work_dir)

    server_library = work_dir / "libraries/net/minecraft/server/1.7.10/server-1.7.10.jar"
    checksum_path = Path(str(server_library) + ".md5")
    if not server_library.is_file() or not checksum_path.is_file():
        raise ValueError("runtime archive is missing the Minecraft server JAR or its checksum")
    if not vanilla_server.is_file() or vanilla_server.stat().st_size == 0:
        raise ValueError(f"vanilla server baseline is missing or empty: {vanilla_server}")
    shutil.copy2(vanilla_server, server_library)
    checksum_path.write_text(hashlib.md5(vanilla_server.read_bytes()).hexdigest(), encoding="ascii")

    mods_dir = work_dir / "mods"
    mods_dir.mkdir()
    shutil.copy2(oc_jar, mods_dir / "OpenComputers-1.8.10-universal.jar")
    (work_dir / "eula.txt").write_text("eula=true\n", encoding="ascii")
    return staged_server


def launch_and_verify(server_jar: Path, work_dir: Path, log_path: Path, timeout: int) -> int:
    log_path.parent.mkdir(parents=True, exist_ok=True)
    log_path.write_text("", encoding="utf-8")

    try:
        output = log_path.open("ab")
    except OSError as exc:
        return fail(f"cannot create log file {log_path}: {exc}")

    try:
        process = subprocess.Popen(
            ["java", "-Xmx1G", "-jar", str(server_jar), "nogui"],
            cwd=work_dir,
            stdin=subprocess.PIPE,
            stdout=output,
            stderr=subprocess.STDOUT,
        )
    except OSError as exc:
        output.close()
        return fail(f"could not start Java server process: {exc}", log_path)

    deadline = time.monotonic() + timeout
    saw_done = False
    try:
        while time.monotonic() < deadline:
            if process.poll() is not None:
                return fail(f"server exited with status {process.returncode} before reaching Done", log_path)

            log_text = log_path.read_text(encoding="utf-8", errors="replace")
            if SERVER_DONE_MARKER in log_text:
                saw_done = True
                if OC_PREINIT_MARKER not in log_text or OC_PREINIT_DONE_MARKER not in log_text:
                    return fail("server reached Done without OpenComputers completing preInit", log_path)
                if "NoClassDefFoundError: com/typesafe/config/ConfigMergeable" in log_text:
                    return fail("the original Typesafe Config class-loading failure is still present", log_path)
                break
            time.sleep(1)

        if not saw_done:
            return fail(f"server did not reach Done within {timeout} seconds", log_path)

        if process.stdin is not None:
            process.stdin.write(b"stop\n")
            process.stdin.flush()
        try:
            return_code = process.wait(timeout=90)
        except subprocess.TimeoutExpired:
            process.terminate()
            try:
                process.wait(timeout=10)
            except subprocess.TimeoutExpired:
                process.kill()
                process.wait()
            return fail("server reached Done but did not stop after the stop command", log_path)
        if return_code != 0:
            return fail(f"server reached Done but exited with status {return_code}", log_path)

        log_text = log_path.read_text(encoding="utf-8", errors="replace")
        if (
            OC_PREINIT_MARKER not in log_text
            or OC_PREINIT_DONE_MARKER not in log_text
            or SERVER_DONE_MARKER not in log_text
        ):
            return fail("expected OpenComputers preInit completion and server Done markers were not all logged", log_path)
        print(f"OPENCOMPUTERS SMOKE OK: preInit marker and server Done verified; log: {log_path}")
        return 0
    finally:
        if process.poll() is None:
            try:
                if process.stdin is not None:
                    process.stdin.write(b"stop\n")
                    process.stdin.flush()
                process.wait(timeout=10)
            except (BrokenPipeError, OSError, subprocess.TimeoutExpired):
                process.terminate()
                try:
                    process.wait(timeout=5)
                except subprocess.TimeoutExpired:
                    process.kill()
                    process.wait()
        output.close()


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server-jar", required=True, type=Path)
    parser.add_argument("--libraries-zip", required=True, type=Path)
    parser.add_argument("--vanilla-server", required=True, type=Path)
    parser.add_argument("--opencomputers-jar", required=True, type=Path)
    parser.add_argument("--work-dir", required=True, type=Path)
    parser.add_argument("--log-file", required=True, type=Path)
    parser.add_argument("--timeout", type=int, default=300)
    args = parser.parse_args()

    for label, path in (
        ("server jar", args.server_jar),
        ("libraries archive", args.libraries_zip),
        ("OpenComputers jar", args.opencomputers_jar),
    ):
        if not path.is_file() or path.stat().st_size == 0:
            return fail(f"{label} is missing or empty: {path}")

    try:
        verify_library_archive(args.libraries_zip, args.server_jar)
        staged_server = stage_server(
            args.server_jar,
            args.libraries_zip,
            args.vanilla_server,
            args.opencomputers_jar,
            args.work_dir,
        )
    except (OSError, ValueError, zipfile.BadZipFile) as exc:
        return fail(str(exc))

    return launch_and_verify(staged_server, args.work_dir, args.log_file, args.timeout)


if __name__ == "__main__":
    raise SystemExit(main())
