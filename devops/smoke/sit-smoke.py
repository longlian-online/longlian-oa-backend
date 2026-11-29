#!/usr/bin/env python3
"""SIT 测试服黑盒黄金链路冒烟验收脚本（零第三方依赖）。

用法：
  SIT_BASE_URL=https://api.sit.example.com \
  SIT_ADMIN_USERNAME=root SIT_ADMIN_PASSWORD=*** \
  SIT_USER_USERNAME=user SIT_USER_PASSWORD=*** SIT_ORG_ID=1 \
  python3 devops/smoke/sit-smoke.py
"""

from __future__ import annotations

import argparse
import json
import os
import sys
import time
import urllib.error
import urllib.request
from dataclasses import dataclass
from typing import Any


@dataclass
class CheckResult:
    name: str
    status: str  # PASS | FAIL | SKIP
    detail: str
    elapsed_ms: int = 0


def http_json(
    base_url: str,
    method: str,
    path: str,
    body: dict[str, Any] | None = None,
    headers: dict[str, str] | None = None,
    timeout: int = 15,
) -> tuple[int, dict[str, Any] | None, str]:
    url = base_url.rstrip("/") + path
    req_headers = {"Accept": "application/json"}
    if headers:
        req_headers.update(headers)
    data = None
    if body is not None:
        data = json.dumps(body).encode("utf-8")
        req_headers["Content-Type"] = "application/json"

    req = urllib.request.Request(url, data=data, headers=req_headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            raw = resp.read().decode("utf-8", errors="replace")
            try:
                return resp.status, json.loads(raw), raw
            except json.JSONDecodeError:
                return resp.status, None, raw
    except urllib.error.HTTPError as err:
        raw = err.read().decode("utf-8", errors="replace")
        try:
            return err.code, json.loads(raw), raw
        except json.JSONDecodeError:
            return err.code, None, raw


def check_health(base_url: str) -> CheckResult:
    t0 = time.monotonic()
    status, payload, raw = http_json(base_url, "GET", "/actuator/health")
    ms = int((time.monotonic() - t0) * 1000)
    if status == 200 and isinstance(payload, dict) and payload.get("status") == "UP":
        return CheckResult("1. 健康检查 (/actuator/health)", "PASS", "status=UP", ms)
    return CheckResult("1. 健康检查 (/actuator/health)", "FAIL", f"HTTP {status}: {raw[:200]}", ms)


def check_admin_flow(base_url: str) -> CheckResult:
    username = os.environ.get("SIT_ADMIN_USERNAME", "").strip()
    password = os.environ.get("SIT_ADMIN_PASSWORD", "").strip()
    if not username or not password:
        return CheckResult("2. 管理端认证与查询", "SKIP", "未配置 SIT_ADMIN_USERNAME / SIT_ADMIN_PASSWORD")

    t0 = time.monotonic()
    status, payload, raw = http_json(
        base_url, "POST", "/admin/session", {"username": username, "password": password}
    )
    if status != 200 or not payload or payload.get("code") != 0:
        return CheckResult(
            "2. 管理端认证与查询",
            "FAIL",
            f"登录失败 HTTP {status}: {raw[:200]}",
            int((time.monotonic() - t0) * 1000),
        )
    token = (payload.get("data") or {}).get("token")
    if not token:
        return CheckResult("2. 管理端认证与查询", "FAIL", "登录响应缺少 data.token", int((time.monotonic() - t0) * 1000))

    auth = {"Authorization": f"Bearer {token}"}
    st_org, p_org, r_org = http_json(base_url, "GET", "/admin/organizations?pageNum=1&pageSize=5", headers=auth)
    if st_org != 200 or not p_org or p_org.get("code") != 0:
        return CheckResult(
            "2. 管理端认证与查询",
            "FAIL",
            f"查询组织列表失败 HTTP {st_org}: {r_org[:200]}",
            int((time.monotonic() - t0) * 1000),
        )

    # 登出并验证黑名单生效
    http_json(base_url, "DELETE", "/admin/session", headers=auth)
    st_after, p_after, _ = http_json(base_url, "GET", "/admin/organizations?pageNum=1&pageSize=1", headers=auth)
    ms = int((time.monotonic() - t0) * 1000)
    if st_after == 200 and p_after and p_after.get("code") == 0:
        return CheckResult("2. 管理端认证与查询", "FAIL", "登出后旧 Token 仍可访问管理端接口", ms)
    return CheckResult("2. 管理端认证与查询", "PASS", "登录/列表查询/登出吊销均通过", ms)


def check_user_and_workspace_flow(base_url: str) -> list[CheckResult]:
    username = os.environ.get("SIT_USER_USERNAME", "").strip()
    password = os.environ.get("SIT_USER_PASSWORD", "").strip()
    org_id = os.environ.get("SIT_ORG_ID", "").strip()
    if not username or not password:
        return [
            CheckResult("3. 用户端认证、组织隔离与登出", "SKIP", "未配置 SIT_USER_USERNAME / SIT_USER_PASSWORD"),
            CheckResult("4. 企划、工坊与任务链路只读校验", "SKIP", "依赖用户端登录"),
        ]

    t0 = time.monotonic()
    status, payload, raw = http_json(
        base_url, "POST", "/app/session/pwd", {"username": username, "password": password}
    )
    if status != 200 or not payload or payload.get("code") != 0:
        err = f"登录失败 HTTP {status}: {raw[:200]}"
        return [
            CheckResult("3. 用户端认证、组织隔离与登出", "FAIL", err, int((time.monotonic() - t0) * 1000)),
            CheckResult("4. 企划、工坊与任务链路只读校验", "SKIP", "前置登录失败"),
        ]
    token = (payload.get("data") or {}).get("token")
    if not token:
        return [
            CheckResult("3. 用户端认证、组织隔离与登出", "FAIL", "登录响应缺少 data.token", int((time.monotonic() - t0) * 1000)),
            CheckResult("4. 企划、工坊与任务链路只读校验", "SKIP", "前置登录失败"),
        ]

    base_headers = {"Authorization": f"Bearer {token}"}
    if org_id:
        base_headers["X-Org-Id"] = org_id

    st_prof, p_prof, r_prof = http_json(base_url, "GET", "/app/user/profile", headers={"Authorization": f"Bearer {token}"})
    if st_prof != 200 or not p_prof or p_prof.get("code") != 0:
        return [
            CheckResult("3. 用户端认证、组织隔离与登出", "FAIL", f"读取个人资料失败 HTTP {st_prof}: {r_prof[:200]}"),
            CheckResult("4. 企划、工坊与任务链路只读校验", "SKIP", "个人资料校验失败"),
        ]

    # 可选跨组织越权检查
    other_org = os.environ.get("SIT_OTHER_ORG_ID", "").strip()
    isolation_note = "未配置 SIT_OTHER_ORG_ID，跳过跨组织越权检查"
    if other_org:
        st_iso, p_iso, _ = http_json(
            base_url,
            "POST",
            "/app/workshop/list",
            body={"pageNum": 1, "pageSize": 5},
            headers={"Authorization": f"Bearer {token}", "X-Org-Id": other_org},
        )
        if st_iso == 200 and p_iso and p_iso.get("code") == 0:
            return [
                CheckResult("3. 用户端认证、组织隔离与登出", "FAIL", f"越权访问组织 {other_org} 未被拦截"),
                CheckResult("4. 企划、工坊与任务链路只读校验", "SKIP", "组织隔离失败"),
            ]
        isolation_note = f"越权访问组织 {other_org} 已拦截"

    # 核心只读业务链路
    t1 = time.monotonic()
    read_errors: list[str] = []
    endpoints = [
        ("POST", "/app/workshop/list", {"pageNum": 1, "pageSize": 5}),
        ("GET", "/app/task/instance/mine?bucket=SUBMITTABLE&pageNum=1&pageSize=5", None),
        ("GET", "/app/openapi-keys", None),
    ]
    for method, ep, body in endpoints:
        st, pl, rw = http_json(base_url, method, ep, body=body, headers=base_headers)
        if st != 200 or not pl or pl.get("code") != 0:
            read_errors.append(f"{method} {ep} -> HTTP {st} {rw[:120]}")

    read_ms = int((time.monotonic() - t1) * 1000)
    read_res = (
        CheckResult("4. 企划、工坊与任务链路只读校验", "PASS", f"{len(endpoints)} 个核心接口均返回 code=0", read_ms)
        if not read_errors
        else CheckResult("4. 企划、工坊与任务链路只读校验", "FAIL", "; ".join(read_errors), read_ms)
    )

    # 登出并确认 JWT 黑名单生效
    http_json(base_url, "DELETE", "/app/session", headers={"Authorization": f"Bearer {token}"})
    st_revoked, p_revoked, _ = http_json(base_url, "GET", "/app/user/profile", headers={"Authorization": f"Bearer {token}"})
    auth_ms = int((time.monotonic() - t0) * 1000)
    if st_revoked == 200 and p_revoked and p_revoked.get("code") == 0:
        auth_res = CheckResult("3. 用户端认证、组织隔离与登出", "FAIL", "登出后旧 Token 仍可访问 /app/user/profile", auth_ms)
    else:
        auth_res = CheckResult("3. 用户端认证、组织隔离与登出", "PASS", f"登录/资料/登出吊销通过（{isolation_note}）", auth_ms)

    return [auth_res, read_res]


def check_openapi_flow(base_url: str) -> CheckResult:
    t0 = time.monotonic()
    st_bad, p_bad, _ = http_json(base_url, "GET", "/open/v1/projects", headers={"X-Api-Key": "oa_invalid_smoke_key"})
    if st_bad == 200 and p_bad and p_bad.get("code") == 0:
        return CheckResult("5. 开放接口鉴权与查询", "FAIL", "无效 X-Api-Key 未被拒绝", int((time.monotonic() - t0) * 1000))

    api_key = os.environ.get("SIT_OPEN_API_KEY", "").strip()
    if not api_key:
        return CheckResult(
            "5. 开放接口鉴权与查询",
            "PASS",
            "无效密钥拦截正常（未配置 SIT_OPEN_API_KEY，跳过有效密钥查询）",
            int((time.monotonic() - t0) * 1000),
        )

    st_ok, p_ok, r_ok = http_json(base_url, "GET", "/open/v1/projects?limit=5", headers={"X-Api-Key": api_key})
    ms = int((time.monotonic() - t0) * 1000)
    if st_ok != 200 or not p_ok or p_ok.get("code") != 0:
        return CheckResult("5. 开放接口鉴权与查询", "FAIL", f"有效密钥查询失败 HTTP {st_ok}: {r_ok[:200]}", ms)
    return CheckResult("5. 开放接口鉴权与查询", "PASS", "无效密钥拦截与有效密钥查询均通过", ms)


def render_report(base_url: str, results: list[CheckResult]) -> str:
    lines = [
        "## SIT 黄金链路冒烟验收报告",
        "",
        f"- 目标环境：`{base_url}`",
        "",
        "| 检查项 | 状态 | 耗时 | 说明 |",
        "| --- | --- | ---: | --- |",
    ]
    for r in results:
        lines.append(f"| {r.name} | **{r.status}** | {r.elapsed_ms}ms | {r.detail} |")
    lines.append("")
    return "\n".join(lines) + "\n"


def main() -> int:
    parser = argparse.ArgumentParser(description="SIT 后端黑盒黄金链路冒烟脚本")
    parser.add_argument("--base-url", default=os.environ.get("SIT_BASE_URL", ""), help="目标后端地址")
    parser.add_argument("--output", default="", help="可选：将 Markdown 报告写入文件")
    args = parser.parse_args()

    base_url = args.base_url.strip()
    if not base_url:
        print("错误：必须通过 --base-url 或环境变量 SIT_BASE_URL 指定目标地址", file=sys.stderr)
        return 2

    results: list[CheckResult] = [
        check_health(base_url),
        check_admin_flow(base_url),
        *check_user_and_workspace_flow(base_url),
        check_openapi_flow(base_url),
    ]

    report = render_report(base_url, results)
    print(report, end="")

    if args.output:
        with open(args.output, "w", encoding="utf-8") as fh:
            fh.write(report)

    summary_path = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary_path:
        with open(summary_path, "a", encoding="utf-8") as fh:
            fh.write(report)

    has_fail = any(r.status == "FAIL" for r in results)
    return 1 if has_fail else 0


if __name__ == "__main__":
    raise SystemExit(main())
