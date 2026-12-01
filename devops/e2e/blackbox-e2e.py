#!/usr/bin/env python3
"""龙联 OA 后端黑盒核心业务链路 E2E 验收脚本（零第三方依赖）。

默认零配置适配 dev_data.sql（root/123456, user/123456, orgId=1），
覆盖 5 条端到端真实写操作闭环并在结束时自动清理测试数据：
  1. 健康检查 + 管理端/用户端登录 + JWT 登出黑名单
  2. 真实文件预签名上传 + 企划类型/原子任务/任务模板/企划创建
  3. 项目创建 + 完整任务状态机（接取 -> 暂存草稿 -> 提交 -> 驳回返修 -> 退出企划拦截 -> 重提 -> 完成）
  4. 开放接口完整闭环（签发 -> 假密钥拦截 -> 读接口 -> 写接口幂等重放与冲突 -> 吊销失效）
  5. 临时业务数据自动清理 + 用户端登出吊销
"""

from __future__ import annotations

import argparse
import base64
import json
import os
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
from dataclasses import dataclass
from typing import Any

# 最小合法 1x1 透明 PNG，用于真实预签名上传闭环
TINY_PNG = base64.b64decode(
    "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg=="
)


@dataclass
class StepRecord:
    group: str
    name: str
    status: str  # PASS | FAIL
    elapsed_ms: int
    detail: str


class BlackboxRunner:
    def __init__(self, base_url: str) -> None:
        self.base_url = base_url.rstrip("/")
        self.records: list[StepRecord] = []
        self.run_tag = f"E2E-{int(time.time())}-{uuid.uuid4().hex[:6]}"

    def http(
        self,
        method: str,
        path_or_url: str,
        body: Any = None,
        raw_bytes: bytes | None = None,
        headers: dict[str, str] | None = None,
        timeout: int = 20,
    ) -> tuple[int, Any, str]:
        url = path_or_url if path_or_url.startswith(("http://", "https://")) else self.base_url + path_or_url
        req_headers = {"Accept": "application/json"}
        if headers:
            req_headers.update(headers)

        data: bytes | None = None
        if raw_bytes is not None:
            data = raw_bytes
        elif body is not None:
            data = json.dumps(body, ensure_ascii=False).encode("utf-8")
            req_headers.setdefault("Content-Type", "application/json")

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

    def expect_ok(self, method: str, path: str, body: Any = None, headers: dict[str, str] | None = None) -> Any:
        status, payload, raw = self.http(method, path, body=body, headers=headers)
        if status != 200 or not isinstance(payload, dict) or payload.get("code") != 0:
            raise AssertionError(f"{method} {path} 预期 code=0，实际 HTTP {status}: {raw[:300]}")
        return payload.get("data")

    def expect_rejected(self, method: str, path: str, body: Any = None, headers: dict[str, str] | None = None) -> tuple[int, Any]:
        status, payload, raw = self.http(method, path, body=body, headers=headers)
        if status == 200 and isinstance(payload, dict) and payload.get("code") == 0:
            raise AssertionError(f"{method} {path} 预期被拒绝，实际返回成功: {raw[:300]}")
        return status, payload

    def step(self, group: str, name: str, fn) -> Any:
        t0 = time.monotonic()
        try:
            result = fn()
            ms = int((time.monotonic() - t0) * 1000)
            detail = result if isinstance(result, str) else "ok"
            self.records.append(StepRecord(group, name, "PASS", ms, detail))
            return result
        except Exception as exc:
            ms = int((time.monotonic() - t0) * 1000)
            self.records.append(StepRecord(group, name, "FAIL", ms, str(exc)[:260]))
            raise


def wait_for_health(runner: BlackboxRunner, timeout_sec: int) -> None:
    deadline = time.monotonic() + timeout_sec
    last_err = ""
    while time.monotonic() < deadline:
        try:
            status, payload, raw = runner.http("GET", "/common/system/info", timeout=5)
            if status == 200 and isinstance(payload, dict) and payload.get("code") == 0:
                return
            last_err = f"HTTP {status} {raw[:120]}"
        except Exception as exc:
            last_err = str(exc)
        time.sleep(2)
    raise RuntimeError(f"等待 /common/system/info 就绪超时（{timeout_sec}s）: {last_err}")


def run_all(runner: BlackboxRunner) -> int:
    admin_user = os.environ.get("E2E_ADMIN_USERNAME", "root")
    admin_pass = os.environ.get("E2E_ADMIN_PASSWORD", "123456")
    app_user = os.environ.get("E2E_USER_USERNAME", "user")
    app_pass = os.environ.get("E2E_USER_PASSWORD", "123456")
    org_id = os.environ.get("E2E_ORG_ID", "1")

    user_token = ""
    user_headers: dict[str, str] = {}
    org_headers: dict[str, str] = {}

    created_project_id: str | None = None
    created_type_id: str | None = None
    created_base_task_ids: list[str] = []
    created_openapi_key_id: str | None = None

    try:
        # ── 链路 1：存活 + 管理端认证/登出黑名单 + 用户端登录 ───────────────
        g1 = "1. 存活与认证鉴权"
        runner.step(g1, "系统存活检查 /common/system/info", lambda: (
            (lambda data: f"version={(data or {}).get('version', 'ok')}")(runner.expect_ok("GET", "/common/system/info"))
        ))

        def admin_auth_cycle() -> str:
            data = runner.expect_ok("POST", "/admin/session", {"username": admin_user, "password": admin_pass})
            token = (data or {}).get("token")
            if not token:
                raise AssertionError("管理端登录缺少 data.token")
            auth = {"Authorization": f"Bearer {token}"}
            orgs = runner.expect_ok("GET", "/admin/organizations/?pageNum=1&pageSize=5", headers=auth)
            if not isinstance(orgs, dict) or "list" not in orgs:
                raise AssertionError("管理端组织列表结构异常")
            runner.expect_ok("DELETE", "/admin/session", headers=auth)
            runner.expect_rejected("GET", "/admin/organizations/?pageNum=1&pageSize=1", headers=auth)
            return "登录/查组织/登出黑名单拦截通过"

        runner.step(g1, "管理端登录、查询与登出吊销", admin_auth_cycle)

        def user_login() -> str:
            nonlocal user_token, user_headers, org_headers
            data = runner.expect_ok("POST", "/app/session/pwd", {"username": app_user, "password": app_pass})
            user_token = (data or {}).get("token", "")
            if not user_token:
                raise AssertionError("用户端登录缺少 data.token")
            user_headers = {"Authorization": f"Bearer {user_token}"}
            org_headers = {"Authorization": f"Bearer {user_token}", "X-Org-Id": str(org_id)}
            profile = runner.expect_ok("GET", "/app/user/", headers=user_headers)
            if not isinstance(profile, dict) or not profile.get("id"):
                raise AssertionError("个人资料缺少 id")
            return f"userId={profile.get('id')}, orgId={org_id}"

        runner.step(g1, "用户端登录与资料读取", user_login)

        # ── 链路 2：真实文件预签名上传 + 企划/模板基础设施搭建 ─────────────
        g2 = "2. 文件上传与企划搭建"
        cover_file_id = ""

        def upload_cover() -> str:
            nonlocal cover_file_id
            data = runner.expect_ok(
                "POST",
                "/common/file/upload",
                {
                    "fileName": f"{runner.run_tag}-cover.png",
                    "fileExt": "png",
                    "fileSize": len(TINY_PNG),
                    "fileMime": "image/png",
                    "bizType": "cover",
                },
                headers=org_headers,
            )
            cover_file_id = str(data["fileId"])
            upload_url = data["uploadUrl"]
            if upload_url.startswith("/"):
                upload_url = runner.base_url + upload_url
            st, pl, raw = runner.http(
                "PUT",
                upload_url,
                raw_bytes=TINY_PNG,
                headers={"Authorization": f"Bearer {user_token}", "Content-Type": "image/png"},
            )
            if st not in (200, 201, 204):
                raise AssertionError(f"PUT 预签名上传失败 HTTP {st}: {raw[:200]}")
            return f"fileId={cover_file_id}"

        runner.step(g2, "预签名创建并上传封面 PNG", upload_cover)

        def create_project_type() -> str:
            nonlocal created_type_id
            type_name = f"E2E类型{runner.run_tag[-6:]}"
            runner.expect_ok("POST", "/orgadmin/project-types", {"name": type_name, "priority": 99}, headers=org_headers)
            page = runner.expect_ok("GET", "/orgadmin/project-types?pageNum=1&pageSize=100", headers=org_headers)
            for row in (page or {}).get("list") or []:
                if row.get("name") == type_name:
                    created_type_id = str(row["id"])
                    break
            if not created_type_id:
                raise AssertionError("创建企划类型后未在列表中找到")
            return f"typeId={created_type_id}"

        runner.step(g2, "创建企划类型", create_project_type)

        def create_base_tasks() -> str:
            names = [f"{runner.run_tag}-翻译", f"{runner.run_tag}-校对"]
            for nm in names:
                runner.expect_ok(
                    "POST",
                    "/orgadmin/task/base",
                    {"name": nm, "description": "E2E 原子任务", "submitFields": []},
                    headers=org_headers,
                )
            page = runner.expect_ok(
                "POST",
                "/orgadmin/task/base/list",
                {"pageNum": 1, "pageSize": 100},
                headers=org_headers,
            )
            found = {row["name"]: str(row["id"]) for row in ((page or {}).get("list") or []) if row.get("name") in names}
            if len(found) != 2:
                raise AssertionError(f"创建原子任务后仅找到 {len(found)}/2")
            created_base_task_ids.extend([found[names[0]], found[names[1]]])
            return f"baseTaskIds={created_base_task_ids}"

        runner.step(g2, "创建 2 个原子任务", create_base_tasks)

        template_id = ""

        def create_template() -> str:
            nonlocal template_id
            tpl_name = f"{runner.run_tag}-流程模板"
            runner.expect_ok(
                "POST",
                "/app/workshop/task-template",
                {
                    "name": tpl_name,
                    "description": "E2E 串行模板",
                    "nodes": [
                        {"baseTaskId": int(created_base_task_ids[0]), "customName": "初翻", "sort": 1, "parallelSort": 1},
                        {"baseTaskId": int(created_base_task_ids[1]), "customName": "终校", "sort": 2, "parallelSort": 1},
                    ],
                },
                headers=org_headers,
            )
            page = runner.expect_ok(
                "POST",
                "/app/workshop/task-template/list",
                {"pageNum": 1, "pageSize": 100},
                headers=org_headers,
            )
            for row in (page or {}).get("list") or []:
                if row.get("name") == tpl_name:
                    template_id = str(row["id"])
                    break
            if not template_id:
                raise AssertionError("创建任务模板后未在列表中找到")
            return f"templateId={template_id}"

        runner.step(g2, "创建工作流模板", create_template)

        project_title = f"[{runner.run_tag}] 核心链路企划"

        def create_project() -> str:
            nonlocal created_project_id
            runner.expect_ok(
                "POST",
                "/app/projects",
                {
                    "title": project_title,
                    "alias": runner.run_tag,
                    "typeId": int(created_type_id),
                    "metadata": '{"tags":[]}',
                    "description": "自动化黑盒 E2E 验证企划",
                    "coverFileId": int(cover_file_id),
                },
                headers=org_headers,
            )
            q = urllib.parse.urlencode({"pageNum": 1, "pageSize": 20, "keyword": runner.run_tag})
            page = runner.expect_ok("GET", f"/app/projects?{q}", headers=org_headers)
            for row in (page or {}).get("list") or []:
                if row.get("title") == project_title:
                    created_project_id = str(row["id"])
                    break
            if not created_project_id:
                raise AssertionError("创建企划后未在列表中找到")
            detail = runner.expect_ok("GET", f"/app/projects/{created_project_id}", headers=org_headers)
            if not (detail or {}).get("coverUrl"):
                raise AssertionError("企划详情未返回 coverUrl")
            return f"projectId={created_project_id}"

        runner.step(g2, "创建企划并校验详情与封面链接", create_project)

        # ── 链路 3：项目创建 + 任务状态机全闭环 ─────────────────────────────
        g3 = "3. 任务状态机全闭环"
        item_id = ""
        inst1_id = ""
        inst2_id = ""

        def create_item_and_instances() -> str:
            nonlocal item_id, inst1_id, inst2_id
            item_title = f"{runner.run_tag}-第一话"
            runner.expect_ok(
                "POST",
                f"/app/projects/{created_project_id}/items",
                {
                    "title": item_title,
                    "taskTemplateId": int(template_id),
                    "nodes": [
                        {"baseTaskId": int(created_base_task_ids[0]), "name": "初翻", "sort": 1, "parallelSort": 1},
                        {"baseTaskId": int(created_base_task_ids[1]), "name": "终校", "sort": 2, "parallelSort": 1},
                    ],
                },
                headers=org_headers,
            )
            page = runner.expect_ok(
                "GET", f"/app/projects/{created_project_id}/items?pageNum=1&pageSize=20", headers=org_headers
            )
            for row in (page or {}).get("list") or []:
                if row.get("title") == item_title:
                    item_id = str(row["id"])
                    break
            if not item_id:
                raise AssertionError("创建项目后未在企划项目列表中找到")
            instances = runner.expect_ok("GET", f"/app/task/instance/item/{item_id}", headers=org_headers)
            if not isinstance(instances, list) or len(instances) != 2:
                raise AssertionError(f"预期生成 2 个任务实例，实际: {len(instances) if isinstance(instances, list) else instances}")
            ordered = sorted(instances, key=lambda x: (x.get("sort", 0), x.get("parallelSort", 0)))
            inst1_id = str(ordered[0]["id"])
            inst2_id = str(ordered[1]["id"])
            return f"itemId={item_id}, instances=[{inst1_id}, {inst2_id}]"

        runner.step(g3, "创建项目并生成 2 个串行任务实例", create_item_and_instances)

        def claim_and_draft_submit() -> str:
            runner.expect_ok("POST", f"/app/task/instance/{inst1_id}/claim", headers=org_headers)
            mine = runner.expect_ok(
                "GET", "/app/task/instance/mine?bucket=SUBMITTABLE&pageNum=1&pageSize=50", headers=org_headers
            )
            mine_ids = {str(x.get("instanceId")) for x in ((mine or {}).get("list") or [])}
            if inst1_id not in mine_ids:
                raise AssertionError("接取后任务未出现在 SUBMITTABLE 待办列表")
            runner.expect_ok("PUT", f"/app/task/instance/{inst1_id}/draft", {"values": {}}, headers=org_headers)
            draft = runner.expect_ok("GET", f"/app/task/instance/{inst1_id}/draft", headers=org_headers)
            if draft is None:
                raise AssertionError("暂存草稿后读取为空")
            runner.expect_ok("POST", f"/app/task/instance/{inst1_id}/draft/submit", headers=org_headers)
            versions = runner.expect_ok("GET", f"/app/task/instance/{inst1_id}/submissions", headers=org_headers)
            if not isinstance(versions, list) or len(versions) < 1:
                raise AssertionError("提交后未生成提交版本记录")
            return f"草稿暂存与提交成功，版本数={len(versions)}"

        runner.step(g3, "接取任务 -> 暂存草稿 -> 草稿提交", claim_and_draft_submit)

        def reject_and_block_exit() -> str:
            instances = runner.expect_ok("GET", f"/app/task/instance/item/{item_id}", headers=org_headers)
            current = next((x for x in (instances or []) if str(x.get("id")) == inst1_id), None)
            revision = str((current or {}).get("revision", ""))
            if not revision:
                raise AssertionError("任务列表缺少 revision")
            runner.expect_ok(
                "POST",
                f"/app/task/instance/{inst1_id}/reject",
                {"expectedRevision": revision, "reviewComment": "E2E 返修意见"},
                headers=org_headers,
            )
            # 此时用户持有未完成的返修任务，退出企划必须被拦截
            runner.expect_rejected("DELETE", f"/app/projects/{created_project_id}/workshop", headers=org_headers)
            return "驳回返修成功，且带未完成任务退出企划已被正确拦截"

        runner.step(g3, "打回返修并校验未完成任务退出企划拦截", reject_and_block_exit)

        def resubmit_and_complete_item() -> str:
            runner.expect_ok("POST", f"/app/task/instance/{inst1_id}/submit", {"values": {}}, headers=org_headers)
            runner.expect_ok("POST", f"/app/task/instance/{inst2_id}/claim", headers=org_headers)
            runner.expect_ok("POST", f"/app/task/instance/{inst2_id}/submit", {"values": {}}, headers=org_headers)
            runner.expect_ok("POST", f"/app/projects/{created_project_id}/items/{item_id}/complete", headers=org_headers)
            return "返修重提、后续节点提交与项目标记完成全部通过"

        runner.step(g3, "返修重提 -> 节点2完成 -> 标记项目完成", resubmit_and_complete_item)

        # ── 链路 4：开放接口（OpenAPI）完整闭环 ─────────────────────────────
        g4 = "4. 开放接口与幂等闭环"

        def openapi_full_cycle() -> str:
            nonlocal created_openapi_key_id
            created = runner.expect_ok(
                "POST", "/app/openapi-keys", {"name": f"e2e-{runner.run_tag[-6:]}"}, headers=org_headers
            )
            api_key = (created or {}).get("key", "")
            created_openapi_key_id = str((created or {}).get("id", ""))
            if not api_key.startswith("oa_"):
                raise AssertionError("签发的 OpenAPI Key 格式异常")

            # 列表不得回显明文
            st_list, _, raw_list = runner.http("GET", "/app/openapi-keys", headers=user_headers)
            if st_list != 200 or api_key in raw_list:
                raise AssertionError("OpenAPI 密钥列表回显了明文或查询失败")

            # 假密钥必须拦截
            runner.expect_rejected("GET", "/open/v1/projects", headers={"X-Api-Key": "oa_invalid_e2e_key"})

            # 有效密钥查企划
            open_projects = runner.expect_ok("GET", "/open/v1/projects?limit=50", headers={"X-Api-Key": api_key})
            items = (open_projects or {}).get("items") or (open_projects or {}).get("list") or []
            if not any(str(p.get("id")) == created_project_id for p in items):
                raise AssertionError("开放接口未能查到刚创建的企划")

            # 写接口 + 幂等重放 + 幂等冲突
            idem_key = f"e2e-idem-{uuid.uuid4().hex[:12]}"
            req_body = {
                "fileName": f"{runner.run_tag}-open.docx",
                "fileExt": "docx",
                "fileSize": 128,
                "fileMime": "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "bizType": "task_submit",
            }
            idem_headers = {"X-Api-Key": api_key, "X-Idempotency-Key": idem_key}
            first = runner.expect_ok("POST", "/open/v1/files", req_body, headers=idem_headers)
            replay = runner.expect_ok("POST", "/open/v1/files", req_body, headers=idem_headers)
            if str((first or {}).get("fileId")) != str((replay or {}).get("fileId")):
                raise AssertionError(f"同幂等键重放 fileId 不一致: {first} vs {replay}")

            conflict_body = dict(req_body, fileName=f"{runner.run_tag}-conflict.docx")
            runner.expect_rejected("POST", "/open/v1/files", conflict_body, headers=idem_headers)

            # 吊销后立即失效
            runner.expect_ok("DELETE", f"/app/openapi-keys/{created_openapi_key_id}", headers=org_headers)
            created_openapi_key_id = None
            runner.expect_rejected("GET", "/open/v1/projects", headers={"X-Api-Key": api_key})
            return "签发/隐匿明文/读接口/幂等重放与冲突/吊销失效全通过"

        runner.step(g4, "密钥签发、读写、幂等重放/冲突与吊销", openapi_full_cycle)

    finally:
        # ── 链路 5：自动清理 + 登出黑名单验证 ───────────────────────────────
        g5 = "5. 自动清理与登出吊销"

        def cleanup_and_logout() -> str:
            cleaned: list[str] = []
            if created_openapi_key_id and org_headers:
                runner.http("DELETE", f"/app/openapi-keys/{created_openapi_key_id}", headers=org_headers)
                cleaned.append("openapi_key")
            if created_project_id and org_headers:
                if item_id:
                    runner.http("DELETE", f"/app/projects/{created_project_id}/items/{item_id}", headers=org_headers)
                st_p, pl_p, _ = runner.http("DELETE", f"/app/projects/{created_project_id}", headers=org_headers)
                if st_p == 200 and isinstance(pl_p, dict) and pl_p.get("code") == 0:
                    cleaned.append("project")
                else:
                    cleaned.append("project(retained_by_rule)")
            for tid in created_base_task_ids:
                if org_headers:
                    runner.http("DELETE", f"/orgadmin/task/base/{tid}", headers=org_headers)
            if created_type_id and org_headers:
                runner.http("DELETE", f"/orgadmin/project-types/{created_type_id}", headers=org_headers)
            if user_headers:
                runner.expect_ok("DELETE", "/app/session/", headers=user_headers)
                runner.expect_rejected("GET", "/app/user/", headers=user_headers)
                cleaned.append("logout_blacklist")
            return "清理结果: " + (", ".join(cleaned) if cleaned else "无")

        try:
            runner.step(g5, "清理临时业务数据并校验登出黑名单", cleanup_and_logout)
        except Exception:
            pass

    return 1 if any(r.status == "FAIL" for r in runner.records) else 0


def render_markdown(base_url: str, run_tag: str, records: list[StepRecord]) -> str:
    passed = sum(1 for r in records if r.status == "PASS")
    failed = sum(1 for r in records if r.status == "FAIL")
    lines = [
        "## 黑盒核心业务链路 E2E 验收报告",
        "",
        f"- 目标服务：`{base_url}`",
        f"- 批次标识：`{run_tag}`",
        f"- 汇总：**{passed} PASS / {failed} FAIL**（共 {len(records)} 步）",
        "",
        "| 链路 | 检查步骤 | 状态 | 耗时 | 说明 |",
        "| --- | --- | --- | ---: | --- |",
    ]
    for r in records:
        lines.append(f"| {r.group} | {r.name} | **{r.status}** | {r.elapsed_ms}ms | {r.detail} |")
    lines.append("")
    return "\n".join(lines) + "\n"


def main() -> int:
    parser = argparse.ArgumentParser(description="龙联 OA 后端黑盒核心链路 E2E 脚本")
    parser.add_argument("--base-url", default=os.environ.get("E2E_BASE_URL", "http://127.0.0.1:18080"))
    parser.add_argument("--wait-seconds", type=int, default=90, help="等待服务健康就绪超时秒数")
    parser.add_argument("--output", default="", help="可选：写入 Markdown 报告文件路径")
    args = parser.parse_args()

    runner = BlackboxRunner(args.base_url)
    exit_code = 1
    try:
        wait_for_health(runner, args.wait_seconds)
        exit_code = run_all(runner)
    except Exception as exc:
        if not any(r.status == "FAIL" for r in runner.records):
            runner.records.append(StepRecord("0. 启动检查", "服务就绪或执行中断", "FAIL", 0, str(exc)[:260]))
        exit_code = 1

    report = render_markdown(runner.base_url, runner.run_tag, runner.records)
    print(report, end="")
    if args.output:
        with open(args.output, "w", encoding="utf-8") as fh:
            fh.write(report)
    summary_path = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary_path:
        with open(summary_path, "a", encoding="utf-8") as fh:
            fh.write(report)
    return exit_code


if __name__ == "__main__":
    raise SystemExit(main())
