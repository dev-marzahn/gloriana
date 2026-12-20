#!/usr/bin/env python3
import xml.etree.ElementTree as ET
from collections.abc import Iterator
from pathlib import Path
from typing import NamedTuple

from xml_report import ReportSpec, run_cli


class TestFailure(NamedTuple):
    classname: str
    name: str


def extract_failures(xml_root: ET.Element, _root: Path) -> Iterator[TestFailure]:
    for testcase in xml_root.iter("testcase"):
        if testcase.find("failure") is not None or testcase.find("error") is not None:
            yield TestFailure(
                classname=testcase.attrib.get("classname", "(unknown class)"),
                name=testcase.attrib.get("name", "(unknown test)"),
            )


def format_failure(failure: TestFailure) -> str:
    return f"`{failure.classname}` — `{failure.name}`"


SPEC = ReportSpec(
    glob_pattern="**/build/test-results/**/TEST-*.xml",
    extract=extract_failures,
    format_item=format_failure,
    item_singular="failing test",
    item_plural="failing tests",
    unreadable_label="XML",
    fallback_heading="Heavy tests failed with no failing test cases recorded",
    fallback_body="Check the job log for compilation, setup, or runtime errors.",
)


if __name__ == "__main__":
    run_cli(SPEC)
