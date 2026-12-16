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
                ["bash", str(BACKUP_SH), "server with spaces", "007"],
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

    def test_repeated_backups_in_the_same_second_do_not_overwrite(self):
        with tempfile.TemporaryDirectory(prefix="haswell same-second backup ") as temporary:
            work = Path(temporary)
            server = work / "server"
            world = server / "world"
            world.mkdir(parents=True)

            fake_bin = work / "bin"
            fake_bin.mkdir()
            fake_date = fake_bin / "date"
            fake_date.write_text(
                "#!/bin/sh\n"
                "printf '20261202-120000\\n'\n",
                encoding="utf-8",
            )
            fake_date.chmod(0o755)
            env = os.environ.copy()
            env["PATH"] = str(fake_bin) + os.pathsep + env.get("PATH", "")

            marker = world / "marker.txt"
            marker.write_text("first backup", encoding="utf-8")
            first_run = subprocess.run(
                ["bash", str(BACKUP_SH), str(server), "7"],
                env=env,
                text=True,
                stdout=subprocess.PIPE,
                stderr=subprocess.PIPE,
                check=False,
            )
            self.assertEqual(first_run.returncode, 0, first_run.stdout + first_run.stderr)
            first_archives = list((server / "backups").glob("backup-*.tar.gz"))
            self.assertEqual(len(first_archives), 1)

            marker.write_text("second backup", encoding="utf-8")
            second_run = subprocess.run(
                ["bash", str(BACKUP_SH), str(server), "7"],
                env=env,
                text=True,
                stdout=subprocess.PIPE,
                stderr=subprocess.PIPE,
                check=False,
            )
            self.assertEqual(second_run.returncode, 0, second_run.stdout + second_run.stderr)
            archives = list((server / "backups").glob("backup-*.tar.gz"))
            self.assertEqual(len(archives), 2)
            self.assertEqual(
                subprocess.check_output(
                    ["tar", "-xOzf", str(first_archives[0]), "world/marker.txt"], text=True
                ),
                "first backup",
            )
            newest = next(archive for archive in archives if archive != first_archives[0])
            self.assertEqual(
                subprocess.check_output(["tar", "-xOzf", str(newest), "world/marker.txt"], text=True),
                "second backup",
            )

    def test_failed_tar_removes_partial_temporary_archive(self):
        with tempfile.TemporaryDirectory(prefix="haswell failed backup ") as temporary:
            work = Path(temporary)
            server = work / "server"
            (server / "world").mkdir(parents=True)
            fake_bin = work / "bin"
            fake_bin.mkdir()
            fake_tar = fake_bin / "tar"
            fake_tar.write_text(
                "#!/bin/sh\n"
                "printf 'partial archive' > \"$2\"\n"
                "exit 1\n",
                encoding="utf-8",
            )
            fake_tar.chmod(0o755)
            env = os.environ.copy()
            env["PATH"] = str(fake_bin) + os.pathsep + env.get("PATH", "")

            result = subprocess.run(
                ["bash", str(BACKUP_SH), str(server), "7"],
                env=env,
                text=True,
                stdout=subprocess.PIPE,
                stderr=subprocess.PIPE,
                check=False,
            )

            self.assertNotEqual(result.returncode, 0, result.stdout + result.stderr)
            backups = server / "backups"
            self.assertTrue(backups.is_dir())
            self.assertEqual(list(backups.iterdir()), [])

    def test_invalid_retention_counts_fail_before_creating_backups(self):
        for keep in ("0", "0000", "-1", "abc", "2147483648"):
            with self.subTest(keep=keep), tempfile.TemporaryDirectory(prefix="haswell invalid retention ") as temporary:
                server = Path(temporary) / "server"
                (server / "world").mkdir(parents=True)
                result = subprocess.run(
                    ["bash", str(BACKUP_SH), str(server), keep],
                    text=True,
                    stdout=subprocess.PIPE,
                    stderr=subprocess.PIPE,
                    check=False,
                )

                self.assertNotEqual(result.returncode, 0, result.stdout + result.stderr)
                self.assertIn("Количество сохраняемых архивов", result.stderr)
                self.assertFalse((server / "backups").exists())

    def test_rotation_keeps_latest_archives_without_bash4_mapfile(self):
        script = BACKUP_SH.read_text(encoding="utf-8")
        self.assertNotRegex(script, r"(?m)^\s*(?:mapfile|readarray)\b")

        with tempfile.TemporaryDirectory(prefix="haswell backup retention ") as temporary:
            server = Path(temporary) / "server"
            (server / "world").mkdir(parents=True)
            backups = server / "backups"
            backups.mkdir()
            oldest = backups / "backup-20000101-000000.tar.gz"
            newest_old = backups / "backup-20000102-000000.tar.gz"
            oldest.write_bytes(b"oldest")
            newest_old.write_bytes(b"newest old")

            result = subprocess.run(
                ["bash", str(BACKUP_SH), str(server), "2"],
                text=True,
                stdout=subprocess.PIPE,
                stderr=subprocess.PIPE,
                check=False,
            )

            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            archives = sorted(backups.glob("backup-*.tar.gz"))
            self.assertEqual(len(archives), 2)
            self.assertFalse(oldest.exists())
            self.assertTrue(newest_old.exists())
            generated = [archive for archive in archives if archive != newest_old]
            self.assertEqual(len(generated), 1)
            self.assertTrue(generated[0].name.startswith("backup-"))

    def test_windows_backup_uses_absolute_server_dir_and_relative_archive_target(self):
        script = BACKUP_BAT.read_text(encoding="utf-8")
        self.assertIn('for %%I in ("%SERVER_DIR%") do set "SERVER_DIR=%%~fI"', script)
        self.assertIn('set "STAMP=!STAMP!_!BACKUP_PID_PAD!"', script)
        self.assertIn('tar -czf "%TEMP_ARCHIVE_REL%" world', script)
        self.assertIn('[IO.File]::Move($env:TEMP_ARCHIVE, $env:ARCHIVE)', script)
        self.assertIn("[int]::TryParse($env:KEEP, [ref]$keep)", script)
        self.assertLess(script.index("[int]::TryParse($env:KEEP"), script.index('mkdir "%BACKUPS%"'))
        self.assertLess(script.index("[int]::TryParse($env:KEEP"), script.index('tar -czf "%TEMP_ARCHIVE_REL%" world'))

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
