#!/usr/bin/env python3
import json
import os
import stat
import subprocess
import sys
import tempfile
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path
from typing import NamedTuple

REPO_ROOT = Path(__file__).resolve().parents[2]
SCRIPTS_DIR = REPO_ROOT / ".github" / "scripts"


def make_stub_gh(bin_dir: Path, routes: dict[str, dict]) -> Path:
    routes_file = bin_dir / "routes.json"
    calls_file = bin_dir / "calls.log"
    routes_file.write_text(json.dumps(routes), encoding="utf-8")
    gh_path = bin_dir / "gh"
    gh_path.write_text(
        "#!/usr/bin/env python3\n"
        "import json, sys\n"
        f"routes = json.loads(open({str(routes_file)!r}, encoding='utf-8').read())\n"
        "endpoint = sys.argv[2] if len(sys.argv) > 2 and sys.argv[1] == 'api' else ''\n"
        f"open({str(calls_file)!r}, 'a', encoding='utf-8').write(endpoint + '\\n')\n"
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
    return calls_file


def make_recording_gh(bin_dir: Path) -> Path:
    calls_file = bin_dir / "gh_calls.jsonl"
    gh_path = bin_dir / "gh"
    gh_path.write_text(
        "#!/usr/bin/env python3\n"
        "import json, sys\n"
        f"open({str(calls_file)!r}, 'a', encoding='utf-8').write(json.dumps(sys.argv[1:]) + '\\n')\n",
        encoding="utf-8",
    )
    gh_path.chmod(gh_path.stat().st_mode | stat.S_IEXEC)
    return calls_file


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
    def run_script(self, routes: dict, sha: str, *args, script="nightly-runs.sh"):
        with tempfile.TemporaryDirectory() as tmp:
            bin_dir = Path(tmp)
            calls_file = make_stub_gh(bin_dir, routes)
            env = os.environ.copy()
            env["PATH"] = f"{bin_dir}:{env['PATH']}"
            env["GITHUB_REPOSITORY"] = "dev-marzahn/gloriana"
            env["GITHUB_SHA"] = sha
            res = subprocess.run(
                ["bash", str(SCRIPTS_DIR / script), *args],
                capture_output=True,
                text=True,
                env=env,
                check=False,
            )
            calls = calls_file.read_text(encoding="utf-8").splitlines() if calls_file.exists() else []
            return res, calls

    def test_only_forward_channel_moves_are_allowed(self):
        repo = "repos/dev-marzahn/gloriana"
        for channel in ("canary", "nightly"):
            for status in ("ahead", "behind", "diverged", "identical", None):
                with self.subTest(channel=channel, status=status):
                    routes = {
                        f"{repo}/git/ref/tags/{channel}": {"object": {"sha": "published"}} if status else None,
                        f"{repo}/compare/published...candidate": {"status": status},
                    }
                    res, _ = self.run_script(routes, "candidate", channel, script="channel.sh")
                    self.assertEqual(res.returncode == 0, status in (None, "ahead", "identical"), res.stderr)

    def test_verify_green_rejects_feature_branch_run_and_queries_main(self):
        sha = "abc1234"
        runs_ep = f"repos/dev-marzahn/gloriana/actions/workflows/nightly.yml/runs?branch=main&head_sha={sha}&status=completed&per_page=100"
        routes = {
            runs_ep: {
                "workflow_runs": [
                    {
                        "id": 101,
                        "head_sha": sha,
                        "head_branch": "feat/unmerged",
                        "event": "workflow_dispatch",
                        "conclusion": "success",
                    }
                ]
            },
            "repos/dev-marzahn/gloriana/actions/runs/101/jobs?per_page=100": {
                "jobs": [{"name": "heavy-test", "conclusion": "success"}]
            },
        }
        res, calls = self.run_script(routes, sha)
        self.assertEqual(res.returncode, 0, res.stderr)
        self.assertEqual(res.stdout, "")
        self.assertIn(runs_ep, calls)

    def test_verify_green_accepts_main_green_heavy_test(self):
        sha = "abc1234"
        runs_ep = f"repos/dev-marzahn/gloriana/actions/workflows/nightly.yml/runs?branch=main&head_sha={sha}&status=completed&per_page=100"
        routes = {
            runs_ep: {
                "workflow_runs": [
                    {
                        "id": 202,
                        "head_sha": sha,
                        "head_branch": "main",
                        "event": "schedule",
                        "conclusion": "success",
                    }
                ]
            },
            "repos/dev-marzahn/gloriana/actions/runs/202/jobs?per_page=100": {
                "jobs": [{"name": "heavy-test", "conclusion": "success"}]
            },
        }
        res, _ = self.run_script(routes, sha)
        self.assertEqual(res.returncode, 0, res.stderr)
        self.assertEqual(res.stdout.strip(), "202")

        names = ["SHA256SUMS"] + [f"gloriana-nightly-{suffix}" for suffix in (
            "arm64-v8a.apk", "armeabi-v7a.apk", "x86_64.apk", "linux-x64.AppImage", "linux-x64.deb",
            "macos-arm64.dmg", "macos-x64.dmg", "windows-x64.msi",
        )]
        assets = [dict(name=name, state="uploaded", size=42, label=f"{name} ({sha})") for name in names]
        live = dict(tag_name="nightly", draft=False, prerelease=True, target_commitish=sha, assets=assets)
        for tag, release in (
            (sha, None), ("older", live), (sha, dict(live, target_commitish="older")),
            (sha, dict(live, assets=assets[1:])), (sha, dict(live, assets=[dict(assets[0], label="old"), *assets[1:]])),
            (sha, live),
        ):
            with self.subTest(tag=tag, release=release):
                routes["repos/dev-marzahn/gloriana/git/ref/tags/nightly"] = {"object": {"sha": tag}}
                routes["repos/dev-marzahn/gloriana/releases/tags/nightly"] = release
                res, _ = self.run_script(routes, sha, "--published")
                self.assertEqual(res.returncode, 0, res.stderr)
                self.assertEqual(res.stdout.strip(), "202" if tag == sha and release is live else "")

    def test_failed_runs_and_skipped_suites_do_not_count_as_green(self):
        sha = "def5678"
        runs_ep = f"repos/dev-marzahn/gloriana/actions/workflows/nightly.yml/runs?branch=main&head_sha={sha}&status=completed&per_page=100"
        for run, job in (("failure", "success"), ("failure", "failure"), ("success", "skipped")):
            routes = {
                runs_ep: {"workflow_runs": [
                    {"id": 301, "head_sha": sha, "head_branch": "main", "event": "schedule", "conclusion": run}
                ]},
                "repos/dev-marzahn/gloriana/actions/runs/301/jobs?per_page=100": {
                    "jobs": [{"name": "heavy-test", "conclusion": job}]
                },
            }
            res, _ = self.run_script(routes, sha)
            self.assertEqual(res.returncode, 0, res.stderr)
            self.assertEqual(res.stdout, "", f"expected no green run for {run}/{job}")


class XmlReportHelperTests(unittest.TestCase):
    def test_shared_helper_collects_items_flags_unreadable_and_writes_fallback(self):
        if str(SCRIPTS_DIR) not in sys.path:
            sys.path.insert(0, str(SCRIPTS_DIR))
        import xml_report

        class Item(NamedTuple):
            key: str

        def extract(xml_root: ET.Element, _root: Path):
            for node in xml_root.iter("entry"):
                yield Item(key=node.attrib["name"])

        spec = xml_report.ReportSpec(
            glob_pattern="**/report-*.xml",
            extract=extract,
            format_item=lambda item: f"`{item.key}`",
            item_singular="item",
            item_plural="items",
            unreadable_label="custom XML",
            fallback_heading="Nothing parsed",
            fallback_body="Check the log.",
        )

        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / "report-b.xml").write_text('<entries><entry name="beta"/></entries>', encoding="utf-8")
            (root / "report-a.xml").write_text("<entries><broken", encoding="utf-8")
            items, unreadable = xml_report.collect_items(root, spec)
            self.assertEqual(items, [Item(key="beta")])
            self.assertEqual(unreadable, ["report-a.xml"])

            summary = root / "summary.md"
            xml_report.write_summary(summary, items, unreadable, spec)
            text = summary.read_text(encoding="utf-8")
            self.assertIn("### 1 item", text)
            self.assertIn("- `beta`", text)
            self.assertIn("### 1 unreadable custom XML report", text)
            self.assertIn("- `report-a.xml`", text)

            fallback_summary = root / "fallback.md"
            xml_report.write_summary(fallback_summary, [], [], spec)
            fallback_text = fallback_summary.read_text(encoding="utf-8")
            self.assertIn("### Nothing parsed", fallback_text)
            self.assertIn("Check the log.", fallback_text)


class JunitReportScriptTests(unittest.TestCase):
    def test_failures_report_separates_unreadable_xml_from_failing_testcases(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            results = root / "sharedLogic" / "build" / "test-results" / "jvmTest"
            results.mkdir(parents=True)
            (results / "TEST-suite.xml").write_text(
                "<testsuite>"
                '<testcase classname="pkg.A" name="passes"/>'
                '<testcase classname="pkg.A" name="fails"><failure message="boom"/></testcase>'
                '<testcase classname="pkg.B" name="errors"><error message="err"/></testcase>'
                '<testcase classname="pkg.C" name="skips"><skipped/></testcase>'
                "</testsuite>",
                encoding="utf-8",
            )
            (results / "TEST-corrupt.xml").write_text("<testsuite><broken", encoding="utf-8")
            summary = root / "summary.md"
            res = subprocess.run(
                [
                    "python3",
                    str(SCRIPTS_DIR / "junit-report.py"),
                    "--root",
                    str(root),
                    "--summary",
                    str(summary),
                ],
                capture_output=True,
                text=True,
                check=False,
            )
            self.assertEqual(res.returncode, 0, res.stderr)
            text = summary.read_text(encoding="utf-8")
            self.assertIn("### 2 failing tests", text)
            self.assertIn("- `pkg.A` — `fails`", text)
            self.assertIn("- `pkg.B` — `errors`", text)
            self.assertIn("### 1 unreadable XML report", text)
            self.assertIn("TEST-corrupt.xml", text)
            self.assertNotIn("unreadable XML report`", text)


class LintReportScriptTests(unittest.TestCase):
    def run_report(self, root: Path, summary: Path) -> subprocess.CompletedProcess:
        return subprocess.run(
            [
                "python3",
                str(SCRIPTS_DIR / "lint-report.py"),
                "--root",
                str(root),
                "--summary",
                str(summary),
            ],
            capture_output=True,
            text=True,
            check=False,
        )

    def test_lint_report_lists_failing_issues_skips_hints_and_flags_corrupt_xml(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            kmp_reports = root / "sharedUI" / "build" / "reports"
            kmp_reports.mkdir(parents=True)
            app_reports = root / "androidApp" / "build" / "reports"
            app_reports.mkdir(parents=True)
            corrupt_reports = root / "sharedLogic" / "build" / "reports"
            corrupt_reports.mkdir(parents=True)

            kmp_source = (
                root
                / "sharedUI"
                / "src"
                / "commonMain"
                / "kotlin"
                / "dev"
                / "marzahn"
                / "gloriana"
                / "ui"
                / "components"
                / "Sheets.kt"
            )
            app_source = (
                root
                / "androidApp"
                / "src"
                / "main"
                / "kotlin"
                / "dev"
                / "marzahn"
                / "gloriana"
                / "android"
                / "MainActivity.kt"
            )
            (kmp_reports / "lint-results-androidMain.xml").write_text(
                '<?xml version="1.0" encoding="UTF-8"?>\n'
                '<issues format="6" by="lint 9.5.1">\n'
                '    <issue id="AutoboxingStateCreation" severity="Hint"'
                ' message="Prefer `mutableFloatStateOf` instead of `mutableStateOf`"'
                ' category="Performance" priority="3"'
                ' summary="`State&lt;T>` will autobox values assigned to this state."'
                ' explanation="Use a specialized state type."'
                ' errorLine1="  var partialOffset by mutableStateOf(initialOffset)"'
                ' errorLine2="                       ~~~~~~~~~~~~~~">\n'
                f'        <location file="{kmp_source}" line="107" column="24"/>\n'
                "    </issue>\n"
                '    <issue id="MissingOnRenderProcessGone" severity="Warning"'
                ' message="WebViewClient should implement `onRenderProcessGone`"'
                ' category="Correctness" priority="5"'
                ' summary="WebViewClient does not implement onRenderProcessGone"'
                ' explanation="Handle render process termination."'
                ' errorLine1="      webView.webViewClient = object : WebViewClient() {"'
                ' errorLine2="                              ~~~~~~">\n'
                f'        <location file="{kmp_source}" line="96" column="31"/>\n'
                "    </issue>\n"
                "</issues>\n",
                encoding="utf-8",
            )
            (app_reports / "lint-results-debug.xml").write_text(
                '<?xml version="1.0" encoding="UTF-8"?>\n'
                '<issues format="6" by="lint 9.5.1">\n'
                '    <issue id="NewApi" severity="Error"'
                ' message="Call requires API level 31"'
                ' category="Correctness" priority="6"'
                ' summary="Calling new methods on older versions"'
                ' explanation="Guard calls with SDK_INT."'
                ' errorLine1="    doApi31Call()"'
                ' errorLine2="    ~~~~~~~~~~~~~">\n'
                f'        <location file="{app_source}" line="42" column="5"/>\n'
                "    </issue>\n"
                "</issues>\n",
                encoding="utf-8",
            )
            (corrupt_reports / "lint-results-androidMain.xml").write_text(
                "<issues><broken",
                encoding="utf-8",
            )
            summary = root / "summary.md"

            res = self.run_report(root, summary)
            self.assertEqual(res.returncode, 0, res.stderr)
            text = summary.read_text(encoding="utf-8")
            self.assertIn("### 2 Android lint issues", text)
            self.assertIn(
                "`NewApi` (Error) at `androidApp/src/main/kotlin/dev/marzahn/gloriana/android/MainActivity.kt:42`",
                text,
            )
            self.assertIn(
                "`MissingOnRenderProcessGone` (Warning) at `sharedUI/src/commonMain/kotlin/dev/marzahn/gloriana/ui/components/Sheets.kt:96`",
                text,
            )
            self.assertNotIn("AutoboxingStateCreation", text)
            self.assertIn("### 1 unreadable lint XML report", text)
            self.assertIn("sharedLogic/build/reports/lint-results-androidMain.xml", text)

    def test_lint_report_writes_fallback_when_no_xml_issues_exist(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            summary = root / "summary.md"

            res = self.run_report(root, summary)
            self.assertEqual(res.returncode, 0, res.stderr)
            text = summary.read_text(encoding="utf-8")
            self.assertIn("### Android lint failed", text)


class PublishReleaseScriptTests(unittest.TestCase):
    def test_release_channel_creates_tagged_release_with_changelog(self):
        with tempfile.TemporaryDirectory() as tmp:
            tmp_path = Path(tmp)
            bin_dir = tmp_path / "bin"
            bin_dir.mkdir()
            calls_file = make_recording_gh(bin_dir)
            assets_dir = tmp_path / "assets"
            assets_dir.mkdir()
            (assets_dir / "SHA256SUMS").write_text("data", encoding="utf-8")
            changelog = tmp_path / "CHANGELOG.md"
            changelog.write_text("## Changes\n", encoding="utf-8")
            env = os.environ.copy()
            env["PATH"] = f"{bin_dir}:{env['PATH']}"
            env["GITHUB_REPOSITORY"] = "dev-marzahn/gloriana"
            res = subprocess.run(
                [
                    str(SCRIPTS_DIR / "publish-release.sh"),
                    "1.2.3",
                    str(assets_dir),
                    str(changelog),
                ],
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
        self.assertEqual(res.returncode, 0, res.stderr)
        self.assertEqual(len(calls), 1)
        self.assertIn("SHA256SUMS", calls[0])
        self.assertEqual(calls[0][:3], ["release", "create", "v1.2.3"])
        self.assertIn("--verify-tag", calls[0])
        self.assertIn("--notes-file", calls[0])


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
            "UDZO",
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


if __name__ == "__main__":
    unittest.main()
