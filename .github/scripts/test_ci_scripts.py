#!/usr/bin/env python3
import json
import os
import stat
import subprocess
import tempfile
import unittest
from pathlib import Path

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
        "print(json.dumps(routes[endpoint]))\n",
        encoding="utf-8",
    )
    gh_path.chmod(gh_path.stat().st_mode | stat.S_IEXEC)
    return calls_file


def make_recording_gh(bin_dir: Path, existing_assets: list[str] | None) -> Path:
    state_file = bin_dir / "state.json"
    calls_file = bin_dir / "gh_calls.jsonl"
    state_file.write_text(json.dumps({"existing_assets": existing_assets}), encoding="utf-8")
    gh_path = bin_dir / "gh"
    gh_path.write_text(
        "#!/usr/bin/env python3\n"
        "import json, sys\n"
        f"state = json.loads(open({str(state_file)!r}, encoding='utf-8').read())\n"
        f"open({str(calls_file)!r}, 'a', encoding='utf-8').write(json.dumps(sys.argv[1:]) + '\\n')\n"
        "if sys.argv[1:3] == ['release', 'view']:\n"
        "    if state['existing_assets'] is None:\n"
        "        sys.exit(1)\n"
        "    for name in state['existing_assets']:\n"
        "        print(name)\n"
        "    sys.exit(0)\n"
        "sys.exit(0)\n",
        encoding="utf-8",
    )
    gh_path.chmod(gh_path.stat().st_mode | stat.S_IEXEC)
    return calls_file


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


class NightlyRunsScriptTests(unittest.TestCase):
    def run_script(self, args: list[str], routes: dict[str, dict], extra_env: dict[str, str]):
        with tempfile.TemporaryDirectory() as tmp:
            bin_dir = Path(tmp)
            calls_file = make_stub_gh(bin_dir, routes)
            env = os.environ.copy()
            env["PATH"] = f"{bin_dir}:{env['PATH']}"
            env["GITHUB_REPOSITORY"] = "dev-marzahn/gloriana"
            env.update(extra_env)
            res = subprocess.run(
                [str(SCRIPTS_DIR / "nightly-runs.sh"), *args],
                capture_output=True,
                text=True,
                env=env,
                check=False,
            )
            calls = calls_file.read_text(encoding="utf-8").splitlines() if calls_file.exists() else []
            return res, calls

    def test_require_main_accepts_main_ref(self):
        res, _ = self.run_script(["require-main"], {}, {"GITHUB_REF": "refs/heads/main"})
        self.assertEqual(res.returncode, 0, res.stderr)

    def test_require_main_rejects_non_main_refs(self):
        for bad_ref in ("refs/heads/feat/branch", "refs/tags/v1.0.0", ""):
            res, _ = self.run_script(["require-main"], {}, {"GITHUB_REF": bad_ref})
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("::error::", res.stderr)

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
        res, calls = self.run_script(["verify-green"], routes, {"GITHUB_SHA": sha})
        self.assertNotEqual(res.returncode, 0)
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
        res, _ = self.run_script(["verify-green"], routes, {"GITHUB_SHA": sha})
        self.assertEqual(res.returncode, 0, res.stderr)
        self.assertEqual(res.stdout.strip(), "202")

    def test_already_tested_is_false_when_heavy_test_passed_but_package_failed(self):
        sha = "def5678"
        runs_ep = "repos/dev-marzahn/gloriana/actions/workflows/nightly.yml/runs?branch=main&status=completed&per_page=30"
        routes = {
            runs_ep: {
                "workflow_runs": [
                    {
                        "id": 301,
                        "head_sha": sha,
                        "head_branch": "main",
                        "event": "schedule",
                        "conclusion": "failure",
                    }
                ]
            },
            "repos/dev-marzahn/gloriana/actions/runs/301/jobs?per_page=100": {
                "jobs": [
                    {"name": "heavy-test", "conclusion": "success"},
                    {"name": "package", "conclusion": "failure"},
                ]
            },
        }
        res, _ = self.run_script(["already-tested"], routes, {"GITHUB_SHA": sha, "GITHUB_RUN_ID": "999"})
        self.assertNotEqual(res.returncode, 0)

    def test_already_tested_is_true_when_run_succeeded_or_heavy_test_failed(self):
        sha = "def5678"
        runs_ep = "repos/dev-marzahn/gloriana/actions/workflows/nightly.yml/runs?branch=main&status=completed&per_page=30"
        for run_conc, job_conc in (("success", "success"), ("failure", "failure")):
            routes = {
                runs_ep: {
                    "workflow_runs": [
                        {
                            "id": 401,
                            "head_sha": sha,
                            "head_branch": "main",
                            "event": "workflow_dispatch",
                            "conclusion": run_conc,
                        }
                    ]
                },
                "repos/dev-marzahn/gloriana/actions/runs/401/jobs?per_page=100": {
                    "jobs": [{"name": "heavy-test", "conclusion": job_conc}]
                },
            }
            res, _ = self.run_script(["already-tested"], routes, {"GITHUB_SHA": sha, "GITHUB_RUN_ID": "999"})
            self.assertEqual(res.returncode, 0, f"expected already-tested for {run_conc}/{job_conc}: {res.stderr}")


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


class PublishReleaseScriptTests(unittest.TestCase):
    def run_script(
        self,
        channel: str,
        version: str,
        asset_names: list[str],
        existing_assets: list[str] | None,
    ) -> tuple[subprocess.CompletedProcess, list[list[str]]]:
        with tempfile.TemporaryDirectory() as tmp:
            tmp_path = Path(tmp)
            bin_dir = tmp_path / "bin"
            bin_dir.mkdir()
            calls_file = make_recording_gh(bin_dir, existing_assets)
            assets_dir = tmp_path / "assets"
            assets_dir.mkdir()
            for name in asset_names:
                (assets_dir / name).write_text("data", encoding="utf-8")
            changelog = tmp_path / "CHANGELOG.md"
            changelog.write_text("## Changes\n", encoding="utf-8")
            env = os.environ.copy()
            env["PATH"] = f"{bin_dir}:{env['PATH']}"
            env["GITHUB_REPOSITORY"] = "dev-marzahn/gloriana"
            env["GITHUB_SHA"] = "deadbeef1234"
            res = subprocess.run(
                [
                    str(SCRIPTS_DIR / "publish-release.sh"),
                    channel,
                    version,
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
            return res, calls

    def test_existing_prerelease_updates_in_place_and_deletes_stale_assets(self):
        res, calls = self.run_script(
            channel="canary",
            version="1.0.0",
            asset_names=["SHA256SUMS", "gloriana-1.0.0-arm64-v8a.apk"],
            existing_assets=["SHA256SUMS", "gloriana-0.9.0-arm64-v8a.apk"],
        )
        self.assertEqual(res.returncode, 0, res.stderr)
        commands = [c[:2] for c in calls]
        self.assertNotIn(["release", "delete"], commands)
        self.assertEqual(
            commands,
            [
                ["release", "view"],
                ["release", "upload"],
                ["api", "-X"],
                ["release", "edit"],
                ["release", "delete-asset"],
            ],
        )
        self.assertIn("--clobber", calls[1])
        self.assertIn("repos/dev-marzahn/gloriana/git/refs/tags/canary", calls[2])
        self.assertIn("gloriana-0.9.0-arm64-v8a.apk", calls[4])

    def test_missing_prerelease_creates_new_prerelease(self):
        res, calls = self.run_script(
            channel="nightly",
            version="1.0.0",
            asset_names=["SHA256SUMS"],
            existing_assets=None,
        )
        self.assertEqual(res.returncode, 0, res.stderr)
        self.assertEqual([c[:2] for c in calls], [["release", "view"], ["release", "create"]])
        self.assertIn("--prerelease", calls[1])
        self.assertIn("--latest=false", calls[1])
        self.assertIn("Gloriana Nightly", calls[1])

    def test_release_channel_creates_tagged_release_with_changelog(self):
        res, calls = self.run_script(
            channel="release",
            version="1.2.3",
            asset_names=["SHA256SUMS"],
            existing_assets=None,
        )
        self.assertEqual(res.returncode, 0, res.stderr)
        self.assertEqual(len(calls), 1)
        self.assertEqual(calls[0][:3], ["release", "create", "v1.2.3"])
        self.assertIn("--verify-tag", calls[0])
        self.assertIn("--notes-file", calls[0])


if __name__ == "__main__":
    unittest.main()
