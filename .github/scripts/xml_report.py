import argparse
import os
import xml.etree.ElementTree as ET
from collections.abc import Callable, Iterable
from dataclasses import dataclass
from pathlib import Path
from typing import Generic, TypeVar

T = TypeVar("T")


@dataclass(frozen=True)
class ReportSpec(Generic[T]):
    glob_pattern: str
    extract: Callable[[ET.Element, Path], Iterable[T]]
    format_item: Callable[[T], str]
    item_singular: str
    item_plural: str
    unreadable_label: str
    fallback_heading: str
    fallback_body: str


def collect_items(root: Path, spec: ReportSpec[T]) -> tuple[list[T], list[str]]:
    items: list[T] = []
    unreadable: list[str] = []
    for path in sorted(root.glob(spec.glob_pattern)):
        try:
            tree = ET.parse(path)
        except ET.ParseError:
            unreadable.append(str(path.relative_to(root)))
            continue
        items.extend(spec.extract(tree.getroot(), root))
    items.sort()
    return items, unreadable


def write_summary(
    summary_path: Path,
    items: list[T],
    unreadable: list[str],
    spec: ReportSpec[T],
) -> None:
    with summary_path.open("a", encoding="utf-8") as summary:
        if items:
            label = spec.item_singular if len(items) == 1 else spec.item_plural
            summary.write(f"### {len(items)} {label}\n\n")
            for item in items:
                summary.write(f"- {spec.format_item(item)}\n")
        if unreadable:
            if items:
                summary.write("\n")
            noun = "report" if len(unreadable) == 1 else "reports"
            summary.write(f"### {len(unreadable)} unreadable {spec.unreadable_label} {noun}\n\n")
            for rel_path in unreadable:
                summary.write(f"- `{rel_path}`\n")
        if not items and not unreadable:
            summary.write(f"### {spec.fallback_heading}\n\n")
            summary.write(f"{spec.fallback_body}\n")


def run_cli(spec: ReportSpec[T]) -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--root", default=".")
    parser.add_argument("--summary", default=os.environ.get("GITHUB_STEP_SUMMARY", ""))
    args = parser.parse_args()

    items, unreadable = collect_items(Path(args.root), spec)
    if args.summary:
        write_summary(Path(args.summary), items, unreadable, spec)
