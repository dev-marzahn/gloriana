#!/usr/bin/env python3
import xml.etree.ElementTree as ET
from collections.abc import Iterator
from pathlib import Path
from typing import NamedTuple

from xml_report import ReportSpec, run_cli

FAILING_SEVERITIES = {"Fatal", "Error", "Warning"}


class LintIssue(NamedTuple):
    location: str
    issue_id: str
    severity: str
    message: str


def format_location(root: Path, location: ET.Element | None) -> str:
    if location is None:
        return ""
    file_attr = location.attrib.get("file", "")
    if not file_attr:
        return ""
    try:
        display_path = str(Path(file_attr).resolve().relative_to(root.resolve()))
    except ValueError:
        display_path = file_attr
    line = location.attrib.get("line", "")
    return f"{display_path}:{line}" if line else display_path


def extract_issues(xml_root: ET.Element, root: Path) -> Iterator[LintIssue]:
    for issue in xml_root.iter("issue"):
        severity = issue.attrib.get("severity", "")
        if severity not in FAILING_SEVERITIES:
            continue
        yield LintIssue(
            location=format_location(root, issue.find("location")),
            issue_id=issue.attrib.get("id", "(unknown)"),
            severity=severity,
            message=" ".join(issue.attrib.get("message", "").split()),
        )


def format_issue(issue: LintIssue) -> str:
    where = f" at `{issue.location}`" if issue.location else ""
    return f"`{issue.issue_id}` ({issue.severity}){where}: {issue.message}"


SPEC = ReportSpec(
    glob_pattern="**/build/reports/lint-results-*.xml",
    extract=extract_issues,
    format_item=format_issue,
    item_singular="Android lint issue",
    item_plural="Android lint issues",
    unreadable_label="lint XML",
    fallback_heading="Android lint failed",
    fallback_body="Check the `Run Android lint` step log for details.",
)


if __name__ == "__main__":
    run_cli(SPEC)
