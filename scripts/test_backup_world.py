import os
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
BACKUP_SH = ROOT / "scripts" / "backup-world.sh"
BACKUP_BAT = ROOT / "scripts" / "backup-world.bat"
START_SH = ROOT / "scripts" / "start.sh"


class BackupWorldTests(unittest.TestCase):
    def test_relative_server_path_creates_archive_and_includes_dimensions_once(self):
        with tempfile.TemporaryDirectory(prefix="haswell backup ") as temporary:
            work = Path(temporary)
            server = work / "server with spaces"
            (server / "world" / "DIM-1" / "region").mkdir(parents=True)
            (server / "world" / "DIM1" / "region").mkdir(parents=True)
            (server / "world" / "region").mkdir(parents=True)
            (server / "world" / "DIM-1" / "region" / "r.0.0.mca").write_bytes(b"nether")
            (server / "world" / "DIM1" / "region" / "r.0.0.mca").write_bytes(b"end")
            (server / "world" / "region" / "r.0.0.mca").write_bytes(b"overworld")
            (server / "world" / "level.dat").write_bytes(b"level")

            result = subprocess.run(
                ["bash", str(BACKUP_SH), "server with spaces", "7"],
                cwd=work,
                text=True,
                stdout=subprocess.PIPE,
                stderr=subprocess.PIPE,
                check=False,
            )

            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            archives = list((server / "backups").glob("backup-*.tar.gz"))
            self.assertEqual(len(archives), 1)
            members = subprocess.check_output(["tar", "-tzf", str(archives[0])], text=True).splitlines()
            for member in (
                "world/level.dat",
                "world/region/r.0.0.mca",
                "world/DIM-1/region/r.0.0.mca",
                "world/DIM1/region/r.0.0.mca",
            ):
                with self.subTest(member=member):
                    self.assertEqual(members.count(member), 1)
            self.assertFalse((server / "server with spaces" / "backups").exists())

    def test_windows_backup_uses_absolute_server_dir_and_relative_archive_target(self):
        script = BACKUP_BAT.read_text(encoding="utf-8")
        self.assertIn('for %%I in ("%SERVER_DIR%") do set "SERVER_DIR=%%~fI"', script)
        self.assertIn('tar -czf "%ARCHIVE_REL%" world', script)

    def test_posix_startup_does_not_require_gnu_version_sort(self):
        real_sort = shutil.which("sort")
        self.assertIsNotNone(real_sort)

        with tempfile.TemporaryDirectory(prefix="haswell startup ") as temporary:
            work = Path(temporary)
            bin_dir = work / "bin"
            bin_dir.mkdir()
            for version in (7, 20, 100):
                (work / f"HaswellCore-1.7.10-v{version}.jar").touch()

            sort_wrapper = bin_dir / "sort"
            sort_wrapper.write_text(
                "#!/bin/sh\n"
                "for arg do\n"
                "  if [ \"$arg\" = \"-V\" ]; then echo 'GNU -V is unsupported' >&2; exit 97; fi\n"
                "done\n"
                f"exec \"{real_sort}\" \"$@\"\n",
                encoding="utf-8",
            )
            java_wrapper = bin_dir / "java"
            java_wrapper.write_text(
                "#!/bin/sh\nprintf '%s\\n' \"$@\" > \"$JAVA_ARGS_FILE\"\n",
                encoding="utf-8",
            )
            sort_wrapper.chmod(0o755)
            java_wrapper.chmod(0o755)

            env = os.environ.copy()
            env["PATH"] = str(bin_dir) + os.pathsep + env.get("PATH", "")
            env["JAVA_ARGS_FILE"] = str(work / "java-args.txt")
            result = subprocess.run(
                ["sh", str(START_SH)],
                cwd=work,
                env=env,
                text=True,
                stdout=subprocess.PIPE,
                stderr=subprocess.PIPE,
                check=False,
            )

            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            args = (work / "java-args.txt").read_text(encoding="utf-8").splitlines()
            self.assertEqual(args[args.index("-jar") + 1], "HaswellCore-1.7.10-v100.jar")


if __name__ == "__main__":
    unittest.main()
