# SIT 黑盒黄金链路冒烟验收

`sit-smoke.py` 仅使用 Python 3 标准库，用于在后端部署到 SIT 测试服后快速执行黑盒链路体检（健康检查、管理端/用户端认证与登出黑名单、组织隔离、核心业务只读契约、开放接口鉴权）。

## 运行方式

```bash
SIT_BASE_URL="https://api.sit.example.com" \
SIT_ADMIN_USERNAME="root" \
SIT_ADMIN_PASSWORD="<admin-password>" \
SIT_USER_USERNAME="<smoke-user>" \
SIT_USER_PASSWORD="<smoke-password>" \
SIT_ORG_ID="1" \
SIT_OTHER_ORG_ID="2" \
SIT_OPEN_API_KEY="oa_..." \
python3 devops/smoke/sit-smoke.py
```

## 环境变量说明

| 变量 | 必填 | 说明 |
| --- | --- | --- |
| `SIT_BASE_URL` | 是 | 目标后端根地址（不含末尾 `/`） |
| `SIT_ADMIN_USERNAME` / `SIT_ADMIN_PASSWORD` | 否 | 配置后执行管理端登录、查询、登出吊销校验 |
| `SIT_USER_USERNAME` / `SIT_USER_PASSWORD` | 否 | 配置后执行用户端登录、个人资料、工坊/任务/密钥只读校验与登出吊销校验 |
| `SIT_ORG_ID` | 否 | 用户端请求头 `X-Org-Id` |
| `SIT_OTHER_ORG_ID` | 否 | 配置后额外验证跨组织越权拦截 |
| `SIT_OPEN_API_KEY` | 否 | 配置后额外验证有效开放接口密钥查询 |

未配置的可选检查项会在报告中显式标记为 `SKIP`，不会静默略过；任意检查项为 `FAIL` 时脚本返回退出码 `1`。
