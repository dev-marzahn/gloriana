#!/usr/bin/env python3
import argparse
import os
import xml.etree.ElementTree as ET
from pathlib import Path


def collect_failures(root: Path) -> tuple[list[tuple[str, str]], list[str]]:
    failures: list[tuple[str, str]] = []
    unreadable: list[str] = []
    for path in sorted(root.glob("**/build/test-results/**/TEST-*.xml")):
        try:
            tree = ET.parse(path)
        except ET.ParseError:
            unreadable.append(str(path.relative_to(root)))
            continue
        for testcase in tree.getroot().iter("testcase"):
            if testcase.find("failure") is not None or testcase.find("error") is not None:
                classname = testcase.attrib.get("classname", "(unknown class)")
                name = testcase.attrib.get("name", "(unknown test)")
                failures.append((classname, name))
    failures.sort()
    return failures, unreadable


def write_summary(summary_path: Path, failures: list[tuple[str, str]], unreadable: list[str]) -> None:
    with summary_path.open("a", encoding="utf-8") as summary:
        if failures:
            summary.write(f"### {len(failures)} failing tests\n\n")
            for classname, name in failures:
                summary.write(f"- `{classname}` — `{name}`\n")
        if unreadable:
            if failures:
                summary.write("\n")
            noun = "report" if len(unreadable) == 1 else "reports"
            summary.write(f"### {len(unreadable)} unreadable XML {noun}\n\n")
            for rel_path in unreadable:
                summary.write(f"- `{rel_path}`\n")
        if not failures and not unreadable:
            summary.write("### Nightly failed with no failing test cases recorded\n\n")
            summary.write("Check the job log for compilation, setup, or runtime errors.\n")


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--root", default=".")
    parser.add_argument("--summary", default=os.environ.get("GITHUB_STEP_SUMMARY", ""))
    args = parser.parse_args()

    failures, unreadable = collect_failures(Path(args.root))
    if args.summary:
        write_summary(Path(args.summary), failures, unreadable)


if __name__ == "__main__":
    main()
