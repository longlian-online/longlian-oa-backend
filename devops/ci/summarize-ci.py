#!/usr/bin/env python3
"""汇总 Surefire 测试报告与 JaCoCo 覆盖率，输出 Markdown 摘要。"""

from __future__ import annotations

import os
import sys
import xml.etree.ElementTree as ET
from pathlib import Path


def collect_surefire(reports_dir: Path) -> dict:
    total = failures = errors = skipped = 0
    elapsed = 0.0
    failed_cases: list[str] = []

    if not reports_dir.is_dir():
        return {
            "exists": False,
            "total": 0,
            "passed": 0,
            "failures": 0,
            "errors": 0,
            "skipped": 0,
            "elapsed": 0.0,
            "failed_cases": [],
        }

    for xml_file in sorted(reports_dir.glob("TEST-*.xml")):
        try:
            root = ET.parse(xml_file).getroot()
        except ET.ParseError:
            continue
        total += int(root.attrib.get("tests", 0))
        failures += int(root.attrib.get("failures", 0))
        errors += int(root.attrib.get("errors", 0))
        skipped += int(root.attrib.get("skipped", 0))
        try:
            elapsed += float(root.attrib.get("time", 0.0))
        except ValueError:
            pass
        for tc in root.findall("testcase"):
            if tc.find("failure") is not None or tc.find("error") is not None:
                cls = tc.attrib.get("classname", "")
                name = tc.attrib.get("name", "")
                failed_cases.append(f"{cls}#{name}")

    passed = max(total - failures - errors - skipped, 0)
    return {
        "exists": True,
        "total": total,
        "passed": passed,
        "failures": failures,
        "errors": errors,
        "skipped": skipped,
        "elapsed": elapsed,
        "failed_cases": failed_cases,
    }


def collect_jacoco(jacoco_xml: Path) -> dict[str, tuple[int, int, float]]:
    if not jacoco_xml.is_file():
        return {}
    try:
        root = ET.parse(jacoco_xml).getroot()
    except ET.ParseError:
        return {}

    metrics: dict[str, tuple[int, int, float]] = {}
    for counter in root.findall("counter"):
        ctype = counter.attrib.get("type", "")
        missed = int(counter.attrib.get("missed", 0))
        covered = int(counter.attrib.get("covered", 0))
        total = missed + covered
        pct = (covered / total * 100.0) if total > 0 else 0.0
        metrics[ctype] = (covered, total, pct)
    return metrics


def render_markdown(surefire: dict, jacoco: dict[str, tuple[int, int, float]]) -> str:
    lines: list[str] = ["## CI 测试与覆盖率汇总", ""]

    if not surefire["exists"]:
        lines.append("- Surefire 报告目录不存在，未统计到测试结果。")
    else:
        status = "PASS" if (surefire["failures"] == 0 and surefire["errors"] == 0) else "FAIL"
        lines.extend([
            "### Surefire 测试结果",
            "",
            "| 状态 | 总数 | 通过 | 失败 | 错误 | 跳过 | 累计耗时 |",
            "| --- | ---: | ---: | ---: | ---: | ---: | ---: |",
            (
                f"| **{status}** | {surefire['total']} | {surefire['passed']} "
                f"| {surefire['failures']} | {surefire['errors']} "
                f"| {surefire['skipped']} | {surefire['elapsed']:.1f}s |"
            ),
            "",
        ])
        if surefire["failed_cases"]:
            lines.append("#### 失败用例")
            lines.append("")
            for case in surefire["failed_cases"][:50]:
                lines.append(f"- `{case}`")
            if len(surefire["failed_cases"]) > 50:
                lines.append(f"- ... 共 {len(surefire['failed_cases'])} 项失败")
            lines.append("")

    if not jacoco:
        lines.append("- 未找到 `app/target/site/jacoco/jacoco.xml`，无覆盖率数据。")
    else:
        lines.extend([
            "### JaCoCo 覆盖率",
            "",
            "| 指标 | 已覆盖 | 总计 | 覆盖率 |",
            "| --- | ---: | ---: | ---: |",
        ])
        for key, label in (("LINE", "行覆盖率 (LINE)"), ("BRANCH", "分支覆盖率 (BRANCH)"), ("INSTRUCTION", "指令覆盖率 (INSTRUCTION)")):
            if key in jacoco:
                covered, total, pct = jacoco[key]
                lines.append(f"| {label} | {covered} | {total} | **{pct:.2f}%** |")
        lines.append("")

    return "\n".join(lines) + "\n"


def main() -> int:
    root = Path(sys.argv[1]) if len(sys.argv) > 1 else Path.cwd()
    surefire = collect_surefire(root / "app/target/surefire-reports")
    jacoco = collect_jacoco(root / "app/target/site/jacoco/jacoco.xml")
    md = render_markdown(surefire, jacoco)

    summary_path = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary_path:
        with open(summary_path, "a", encoding="utf-8") as fh:
            fh.write(md)
    print(md, end="")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
