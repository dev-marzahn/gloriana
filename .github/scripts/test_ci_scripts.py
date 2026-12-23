#!/usr/bin/env python3
import json
import os
import re
import stat
import subprocess
import tempfile
import unittest
from pathlib import Path
from types import SimpleNamespace
from typing import NamedTuple

REPO_ROOT = Path(__file__).resolve().parents[2]
SCRIPTS_DIR = REPO_ROOT / ".github" / "scripts"


def make_stub_gh(bin_dir: Path, routes: dict[str, dict]) -> None:
    routes_file = bin_dir / "routes.json"
    routes_file.write_text(json.dumps(routes), encoding="utf-8")
    gh_path = bin_dir / "gh"
    gh_path.write_text(
        "#!/usr/bin/env python3\n"
        "import json, sys\n"
        f"routes = json.loads(open({str(routes_file)!r}, encoding='utf-8').read())\n"
        "endpoint = sys.argv[2] if len(sys.argv) > 2 and sys.argv[1] == 'api' else ''\n"
        "if endpoint not in routes:\n"
        "    sys.stderr.write(f'unexpected endpoint: {endpoint}\\n')\n"
        "    sys.exit(2)\n"
        "if routes[endpoint] is None:\n"
        "    print(json.dumps({'status': '404'}))\n"
        "    sys.exit(1)\n"
        "print(json.dumps(routes[endpoint]))\n",
        encoding="utf-8",
    )
    gh_path.chmod(gh_path.stat().st_mode | stat.S_IEXEC)


def make_stub_hdiutil(bin_dir: Path, outcomes: list[dict]) -> Path:
    outcomes_file = bin_dir / "outcomes.json"
    calls_file = bin_dir / "hdiutil_calls.jsonl"
    outcomes_file.write_text(json.dumps(outcomes), encoding="utf-8")
    hdiutil_path = bin_dir / "hdiutil"
    hdiutil_path.write_text(
        "#!/usr/bin/env python3\n"
        "import json, sys\n"
        "from pathlib import Path\n"
        f"outcomes_file = Path({str(outcomes_file)!r})\n"
        f"calls_file = Path({str(calls_file)!r})\n"
        "outcomes = json.loads(outcomes_file.read_text(encoding='utf-8'))\n"
        "calls = calls_file.read_text(encoding='utf-8').splitlines() if calls_file.exists() else []\n"
        "attempt = len(calls)\n"
        "with calls_file.open('a', encoding='utf-8') as f:\n"
        "    f.write(json.dumps(sys.argv[1:]) + '\\n')\n"
        "outcome = outcomes[min(attempt, len(outcomes) - 1)]\n"
        "if outcome.get('write_output'):\n"
        "    Path(sys.argv[-1]).write_text(outcome['write_output'], encoding='utf-8')\n"
        "if outcome.get('stdout'):\n"
        "    sys.stdout.write(outcome['stdout'])\n"
        "if outcome.get('stderr'):\n"
        "    sys.stderr.write(outcome['stderr'])\n"
        "sys.exit(outcome['exit_code'])\n",
        encoding="utf-8",
    )
    hdiutil_path.chmod(hdiutil_path.stat().st_mode | stat.S_IEXEC)
    return calls_file


def make_stub_sleep(bin_dir: Path) -> Path:
    sleeps_file = bin_dir / "sleep_calls.log"
    sleep_path = bin_dir / "sleep"
    sleep_path.write_text(
        "#!/usr/bin/env python3\n"
        "import sys\n"
        f"with open({str(sleeps_file)!r}, 'a', encoding='utf-8') as f:\n"
        "    f.write(' '.join(sys.argv[1:]) + '\\n')\n",
        encoding="utf-8",
    )
    sleep_path.chmod(sleep_path.stat().st_mode | stat.S_IEXEC)
    return sleeps_file


class ReadVersionScriptTests(unittest.TestCase):
    def run_script(self, content: str) -> subprocess.CompletedProcess:
        with tempfile.TemporaryDirectory() as tmp:
            props = Path(tmp) / "gradle.properties"
            props.write_text(content, encoding="utf-8")
            return subprocess.run(
                [str(SCRIPTS_DIR / "read-version.sh"), str(props)],
                capture_output=True,
                text=True,
                check=False,
            )

    def test_valid_version_is_printed_trimmed(self):
        res = self.run_script("org.gradle.jvmargs=-Xmx2g\ngloriana.version=1.2.3 \n")
        self.assertEqual(res.returncode, 0, res.stderr)
        self.assertEqual(res.stdout.strip(), "1.2.3")

    def test_missing_or_malformed_version_fails(self):
        for bad in ("", "gloriana.version=1.2\n", "gloriana.version=1.2.3-rc1\n"):
            res = self.run_script(bad)
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("::error::", res.stdout + res.stderr)


class ChannelTests(unittest.TestCase):
    def run_script(self, routes: dict, sha: str, *args) -> subprocess.CompletedProcess:
        with tempfile.TemporaryDirectory() as tmp:
            bin_dir = Path(tmp)
            make_stub_gh(bin_dir, routes)
            env = os.environ.copy()
            env["PATH"] = f"{bin_dir}:{env['PATH']}"
            env["GITHUB_REPOSITORY"] = "dev-marzahn/gloriana"
            env["GITHUB_SHA"] = sha
            return subprocess.run(
                ["bash", str(SCRIPTS_DIR / "channel.sh"), *args],
                capture_output=True,
                text=True,
                env=env,
                check=False,
            )

    def test_only_forward_channel_moves_are_allowed(self):
        repo = "repos/dev-marzahn/gloriana"
        for channel in ("canary", "nightly"):
            for status in ("ahead", "behind", "diverged", "identical", None):
                with self.subTest(channel=channel, status=status):
                    routes = {
                        f"{repo}/git/ref/tags/{channel}": {"object": {"sha": "published"}} if status else None,
                        f"{repo}/compare/published...candidate": {"status": status},
                    }
                    res = self.run_script(routes, "candidate", channel)
                    self.assertEqual(res.returncode == 0, status in (None, "ahead", "identical"), res.stderr)


class CreateDmgRunResult(NamedTuple):
    process: subprocess.CompletedProcess
    hdiutil_calls: list[list[str]]
    sleeps: list[str]
    dmg_content: str | None
    src_dir: Path
    out_dmg: Path


class CreateDmgScriptTests(unittest.TestCase):
    VOLNAME = "Gloriana"

    @classmethod
    def expected_hdiutil_argv(cls, run: CreateDmgRunResult) -> list[str]:
        return [
            "create",
            "-volname",
            cls.VOLNAME,
            "-srcfolder",
            str(run.src_dir),
            "-ov",
            "-format",
            "ULMO",
            str(run.out_dmg),
        ]

    def run_script(self, outcomes: list[dict]) -> CreateDmgRunResult:
        with tempfile.TemporaryDirectory() as tmp:
            tmp_path = Path(tmp)
            bin_dir = tmp_path / "bin"
            bin_dir.mkdir()
            src_dir = tmp_path / "dmg-stage"
            src_dir.mkdir()
            out_dmg = tmp_path / "gloriana-1.0.0-macos-arm64.dmg"

            calls_file = make_stub_hdiutil(bin_dir, outcomes)
            sleeps_file = make_stub_sleep(bin_dir)

            env = os.environ.copy()
            env["PATH"] = f"{bin_dir}:{env['PATH']}"

            res = subprocess.run(
                [str(SCRIPTS_DIR / "create-dmg.sh"), self.VOLNAME, str(src_dir), str(out_dmg)],
                capture_output=True,
                text=True,
                env=env,
                check=False,
            )
            calls = (
                [json.loads(line) for line in calls_file.read_text(encoding="utf-8").splitlines()]
                if calls_file.exists()
                else []
            )
            sleeps = sleeps_file.read_text(encoding="utf-8").splitlines() if sleeps_file.exists() else []
            dmg_content = out_dmg.read_text(encoding="utf-8") if out_dmg.exists() else None
            return CreateDmgRunResult(
                process=res,
                hdiutil_calls=calls,
                sleeps=sleeps,
                dmg_content=dmg_content,
                src_dir=src_dir,
                out_dmg=out_dmg,
            )

    def test_retries_resource_busy_with_pause_and_succeeds(self):
        run = self.run_script(
            [
                {"exit_code": 1, "stderr": "hdiutil: create failed - Resource busy\n"},
                {"exit_code": 1, "stderr": "hdiutil: create failed - Resource busy\n"},
                {"exit_code": 0, "stdout": "created: gloriana.dmg\n", "write_output": "dmg-bytes"},
            ]
        )
        expected_argv = self.expected_hdiutil_argv(run)
        self.assertEqual(run.process.returncode, 0, run.process.stderr)
        self.assertEqual(run.hdiutil_calls, [expected_argv] * 3)
        self.assertEqual(run.sleeps, ["5", "5"])
        self.assertEqual(run.dmg_content, "dmg-bytes")
        self.assertIn("created: gloriana.dmg", run.process.stdout)

    def test_other_hdiutil_error_fails_immediately_with_message(self):
        run = self.run_script(
            [{"exit_code": 1, "stderr": "hdiutil: create failed - No space left on device\n"}]
        )
        self.assertEqual(run.process.returncode, 1)
        self.assertEqual(run.hdiutil_calls, [self.expected_hdiutil_argv(run)])
        self.assertEqual(run.sleeps, [])
        self.assertIsNone(run.dmg_content)
        self.assertIn("hdiutil: create failed - No space left on device", run.process.stderr)

    def test_exhausted_resource_busy_retries_fails_with_hdiutil_message(self):
        run = self.run_script(
            [{"exit_code": 1, "stderr": "hdiutil: create failed - Resource busy\n"}]
        )
        self.assertEqual(run.process.returncode, 1)
        self.assertEqual(run.hdiutil_calls, [self.expected_hdiutil_argv(run)] * 5)
        self.assertEqual(run.sleeps, ["5", "5", "5", "5"])
        self.assertIsNone(run.dmg_content)
        self.assertIn("hdiutil: create failed - Resource busy", run.process.stderr)


class CheckUnpackedMsiScriptTests(unittest.TestCase):
    APP = {"Gloriana.exe": "launcher", "app/Gloriana.cfg": "config", "runtime/bin/libcef.dll": "chromium"}
    PACKED = {**APP, "app/.jpackage.xml": "jpackage state"}
    UNPACKED = {**APP, "app/.package": "Gloriana"}

    def run_script(self, unpacked: dict[str, str]) -> subprocess.CompletedProcess:
        with tempfile.TemporaryDirectory() as tmp:
            app_dirs = [Path(tmp) / "packed", Path(tmp) / "unpacked"]
            for app_dir, files in zip(app_dirs, (self.PACKED, unpacked)):
                for name, content in files.items():
                    file = app_dir / name
                    file.parent.mkdir(parents=True, exist_ok=True)
                    file.write_text(content, encoding="utf-8")
            return subprocess.run(
                [str(SCRIPTS_DIR / "check-unpacked-msi.sh"), *map(str, app_dirs)],
                capture_output=True,
                text=True,
                check=False,
            )

    def test_msi_with_the_packed_files_passes(self):
        res = self.run_script(self.UNPACKED)
        self.assertEqual(res.returncode, 0, res.stdout + res.stderr)

    def test_msi_with_a_changed_missing_added_or_moved_file_fails_and_names_it(self):
        libcef = "runtime/bin/libcef.dll"
        without_libcef = {name: content for name, content in self.UNPACKED.items() if name != libcef}
        for case, unpacked in {
            "changed": {**self.UNPACKED, libcef: "damaged"},
            "missing": without_libcef,
            "added": {**self.UNPACKED, "runtime/bin/libcef.dll.bak": "chromium"},
            "moved": {**without_libcef, "app/libcef.dll": "chromium"},
            "empty": {},
        }.items():
            with self.subTest(case=case):
                res = self.run_script(unpacked)
                self.assertEqual(res.returncode, 1)
                if unpacked:
                    self.assertIn("libcef.dll", res.stdout)


class DeviceTestWorkflowTests(unittest.TestCase):
    def test_nightly_and_release_device_test_task_aggregates_all_instrumented_modules(self):
        workflows_dir = REPO_ROOT / ".github" / "workflows"
        tasks = {}
        for name in ("nightly.yml", "release.yml"):
            text = (workflows_dir / name).read_text(encoding="utf-8")
            match = re.search(r"^\s*device-test-task:\s*(\S+)\s*$", text, re.MULTILINE)
            self.assertIsNotNone(match, f"{name} must set device-test-task")
            tasks[name] = match.group(1)

        self.assertEqual(tasks["nightly.yml"], tasks["release.yml"])
        task_name = tasks["nightly.yml"]
        self.assertNotIn(" ", task_name)

        root_build = (REPO_ROOT / "build.gradle.kts").read_text(encoding="utf-8")
        task_block = re.search(
            rf'tasks\.register\("{re.escape(task_name)}"\)\s*\{{(?P<body>.*?)\n\}}',
            root_build,
            re.DOTALL,
        )
        self.assertIsNotNone(
            task_block,
            f"build.gradle.kts must register aggregate task {task_name!r}",
        )
        body = task_block.group("body")

        instrumented_modules = sorted(
            path.parent.parent.name
            for pattern in ("*/src/androidTest", "*/src/androidDeviceTest")
            for path in REPO_ROOT.glob(pattern)
            if path.is_dir()
        )
        self.assertGreaterEqual(len(instrumented_modules), 3)
        for module in instrumented_modules:
            self.assertRegex(
                body,
                rf'":{re.escape(module)}:(connected|androidConnected)[A-Za-z]*"',
                f"{task_name} in build.gradle.kts must depend on :{module}'s device test task",
            )


class CanaryConcurrencyTests(unittest.TestCase):
    MAIN = "refs/heads/main"

    def concurrency(self, **github: str) -> dict[str, str]:
        workflow = (REPO_ROOT / ".github" / "workflows" / "canary.yml").read_text(encoding="utf-8")
        block = re.search(r"^concurrency:\n((?:  .+\n)+)", workflow, re.MULTILINE)
        self.assertIsNotNone(block, "canary.yml must set concurrency")

        def evaluate(expression: re.Match) -> str:
            python = expression.group(1).strip().replace("&&", "and").replace("||", "or")
            return str(eval(python, {"github": SimpleNamespace(**github)}))

        return {
            key.strip(): re.sub(r"\$\{\{(.*?)\}\}", evaluate, value)
            for key, value in (line.split(": ", 1) for line in block.group(1).splitlines())
        }

    def test_a_push_to_main_replaces_the_waiting_run_and_never_the_building_one(self):
        building = self.concurrency(event_name="push", ref=self.MAIN, run_id="1")
        newest = self.concurrency(event_name="push", ref=self.MAIN, run_id="2")
        self.assertEqual(newest["group"], building["group"])
        self.assertEqual(newest.get("queue", "single"), "single")
        self.assertEqual(newest["cancel-in-progress"].lower(), "false")

    def test_a_newer_run_of_a_pull_request_cancels_the_older_one(self):
        older = self.concurrency(event_name="pull_request", ref="refs/pull/7/merge", run_id="1")
        newer = self.concurrency(event_name="pull_request", ref="refs/pull/7/merge", run_id="2")
        self.assertEqual(newer["group"], older["group"])
        self.assertEqual(newer["cancel-in-progress"].lower(), "true")

    def test_a_run_started_by_hand_on_main_leaves_the_canary_of_a_push_alone(self):
        push = self.concurrency(event_name="push", ref=self.MAIN, run_id="1")
        by_hand = self.concurrency(event_name="workflow_dispatch", ref=self.MAIN, run_id="2")
        self.assertNotEqual(by_hand["group"], push["group"])


if __name__ == "__main__":
    unittest.main()
