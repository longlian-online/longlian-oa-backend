# 后端黑盒核心业务链路 E2E 验收

通过真实 HTTP 请求验证打包后的 Spring Boot 服务与 MariaDB / Redis / Atlas 迁移的端到端核心业务闭环，无需手动配置一堆组织 ID 或密钥。

## 覆盖的 5 条核心链路

1. **存活与认证鉴权**：`/common/system/info`、管理端登录/查组织/登出 JWT 黑名单、用户端登录与资料读取。
2. **文件上传与企划搭建**：`/common/file/upload` 预签名 + `PUT` 真实 PNG 上传、创建企划类型、创建 2 个原子任务、创建工作流模板、创建企划并校验封面读取链接。
3. **任务状态机全闭环**：创建项目生成 2 个串行任务实例 → 接取任务（进 `SUBMITTABLE` 待办）→ 暂存与读取草稿 → 草稿提交 → 负责人打回返修 → **校验带未完成任务退出企划被拦截** → 返修重提 → 完成下一节点 → 标记项目完成。
4. **开放接口与幂等闭环**：签发 OpenAPI Key（列表不回显明文）→ 无效密钥被拒 → 有效密钥查企划 → `POST /open/v1/files` 同 `X-Idempotency-Key` 重放命中（返回同一 `fileId`）与异体冲突拦截 → 吊销密钥后立即失效。
5. **自动清理与登出吊销**：删除本次创建的临时企划/类型/原子任务，登出用户端并验证旧 JWT 立即失效。

## 触发方式

- **CI 自动触发（零配置）**：`.github/workflows/blackbox-e2e.yml` 在每个 PR 上自动拉起 `devops/docker-compose.e2e.yml`（使用 `devops/Dockerfile` 真实镜像）并运行全部 5 条链路。
- **本地一键运行（零配置）**：
  ```bash
  docker compose -p longlian-e2e -f devops/docker-compose.e2e.yml up --build -d
  python3 devops/e2e/blackbox-e2e.py --base-url http://127.0.0.1:18080
  docker compose -p longlian-e2e -f devops/docker-compose.e2e.yml down -v
  ```
- **针对 SIT 测试服运行**：在 GitHub Actions 的 `Blackbox E2E` 手动触发填入 `target_url`，或本地传入 `E2E_BASE_URL`、`E2E_ADMIN_USERNAME`、`E2E_ADMIN_PASSWORD`、`E2E_USER_USERNAME`、`E2E_USER_PASSWORD`、`E2E_ORG_ID`（跑完会自动清理创建的临时数据）。
