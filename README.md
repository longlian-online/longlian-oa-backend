<p align="center">
  <img src="./docs/logo-full.webp" alt="白箱 ShiroHako" width="96" />
</p>

<h1 align="center">白箱 ShiroHako · 后端服务</h1>

<p align="center">
  面向汉化组、字幕组与多阶段创作社团的开源在线协作平台服务端。
</p>

<p align="center">
  <a href="./LICENSE">
    <img alt="License: Apache-2.0" src="https://img.shields.io/badge/License-Apache_2.0-blue.svg" />
  </a>
  <img alt="Java 21" src="https://img.shields.io/badge/Java-21-orange.svg" />
  <img alt="Spring Boot 3.5" src="https://img.shields.io/badge/Spring_Boot-3.5.16-brightgreen.svg" />
  <a href="https://app.deepsource.com/gh/longlian-online/longlian-oa-backend/?ref=repository-badge" target="_blank">
    <img alt="DeepSource Code Coverage" src="https://app.deepsource.com/gh/longlian-online/longlian-oa-backend.svg/?label=code+coverage" />
  </a>
</p>

---

## 简介

**白箱（ShiroHako）** 是一款面向汉化组、字幕组与多阶段创作社团的开源多租户协作平台。社团可以按自身习惯自由编排「串行阶段 + 并行节点」的工作流模板，将每一部作品（企划）下的每一话（项目）拆解为清晰可接力的工序；交稿后还可通过 **Webhook** 与 **OpenAPI** 触发并回写任意外部自动化流程。

本仓库是白箱的后端 REST API 与自动化服务，负责身份认证、多组织隔离、工作流引擎、文件存储、通知投递、OpenAPI、Webhook 推送与 MCP 服务。

## 核心能力

- **多组织协作与权限隔离**：支持单账号加入多个社团空间并独立切换，内置组员、组织管理员、组织所有者与平台管理员权限体系，支持邀请码建组、入组审核与人机校验。
- **自定义工作流与快照隔离**：支持组织级原子任务（含自定义提交表单）与工作流模板编排；项目绑定模板时生成独立任务流实例，修改模板不影响进行中的项目。
- **企划、项目与任务流转**：覆盖企划元信息与附件管理、任务广场认领、个人工坊提交/草稿/打回/历史留痕以及组织文件树浏览与批量下载。
- **双通道通知与异步投递**：内置站内信与邮件通知，基于事务内事件与 Outbox 模式可靠异步派发，配合虚拟线程执行后台任务。
- **Webhook 与 OpenAPI 自动化**：任务流转、交稿、打回、入组申请等关键事件可按组织配置 Webhook（支持 HMAC-SHA256 签名校验）；外部脚本可凭个人 OpenAPI Key 读写接口并自动推进下一棒，完整接入示例见 [ShiroHakoWebHook](https://github.com/longlian-online/ShiroHakoWebHook)。
- **MCP 服务接入**：内置基于 Spring AI 的 Streamable HTTP MCP 服务端（`/mcp`），支持 AI 工具链扩展接入。
- **灵活存储与可观测性**：文件上传与预签名访问统一抽象，支持腾讯云 COS（含 EdgeOne 缩放与 CDN 签名）与本地存储；内置 OpenTelemetry 链路追踪与 VictoriaLogs 日志采集方案。

## 技术栈

| 类别 | 技术选型 |
| --- | --- |
| 运行环境 | Java 21 |
| 核心框架 | Spring Boot 3.5.16、Spring Security |
| 数据存储 | MariaDB 10.11、MyBatis Plus 3.5.15、HikariCP、Atlas 声明式迁移 |
| 缓存与锁 | Redis、Redisson 3.52.0 |
| 认证鉴权 | JWT（`jjwt`）、刷新令牌轮换与黑名单、OpenAPI Key |
| 接口与扩展 | Springdoc OpenAPI 2.8.17、Spring AI MCP Server 1.1.8 |
| 文件与邮件 | 腾讯云 COS / 本地存储、Spring Mail |
| 可观测性 | OpenTelemetry Java Agent、VictoriaLogs |
| 构建与编排 | Maven 多模块、Docker Compose、Taskfile |

## 仓库与分层结构

```text
longlian-oa-backend/
├── common/             # 公共模块：通用枚举与代码生成注解
├── generator/          # MyBatis Plus 注解驱动代码生成器
├── app/                # Spring Boot 主应用模块
│   └── src/main/java/online/longlian/app/
│       ├── controller/ # 按端别划分：app / orgadmin / admin / common / open
│       ├── usecase/    # 跨模块编排与页面级聚合视图
│       ├── service/    # 单一业务域核心实现
│       ├── infra/      # 纯技术基础设施（存储、Outbox、幂等、限流、锁、邮件等）
│       ├── mapper/     # MyBatis Plus 数据访问层
│       ├── mcp/        # Streamable HTTP MCP 工具入口
│       └── scheduled/  # 定时任务调度引擎与内置任务
├── db/                 # Atlas 声明式表结构（schema.sql）与迁移脚本
├── devops/             # 开发、测试、生产与可观测性 Docker Compose 编排
└── docs/               # 开发指南、架构说明、规范与专题文档
```

业务代码遵循 `Controller → UseCase（按需）→ Service → Infra → Mapper` 单向分层依赖，详细说明见 [docs/structure.md](docs/structure.md)。

## 快速开始

### 方式一：Docker 一键开发环境（推荐）

需预先安装 [Docker](https://www.docker.com/) 与 [Task](https://taskfile.dev/)。

```bash
git clone https://github.com/longlian-online/longlian-oa-backend.git
cd longlian-oa-backend

# 启动 MariaDB + Redis + 数据库迁移 + 种子数据 + 后端服务
task dev
```

服务默认监听 `http://localhost:10003`（MariaDB 映射到 `10001`，Redis 映射到 `10002`）。

如需同时启用本地日志采集（VictoriaLogs）：

```bash
task dev-observability
# 访问 http://127.0.0.1:9428/select/vmui/ 查询日志
```

### 方式二：宿主机运行

需准备 JDK 21、Maven 3.9+，以及可连接的 MariaDB 10.11 与 Redis 实例。

```bash
cp app/src/main/resources/application.yml.example app/src/main/resources/application.yml
# 按本机环境修改 application.yml 中的数据库、Redis、JWT、存储与邮件配置

./mvnw spring-boot:run -pl app
```

> 首次通过 IDE 启动前，请先执行 `./mvnw -pl app -am compile` 以生成 `build-info.properties`。

### 运行测试

```bash
# 仅运行零外部依赖的单元测试
./mvnw test

# 在 Docker 中拉起独立 MariaDB + Redis，运行完整单元测试与 API 集成测试
task test-docker
```

### 生产部署

```bash
cp devops/application-prod.yml.example devops/application-prod.yml
# 编辑 devops/application-prod.yml，填写外部 MariaDB、Redis 与安全密钥
task prod
```

完整配置说明与运维细节请查阅 [docs/dev.md](docs/dev.md) 与 [db/DEVELOPMENT.md](db/DEVELOPMENT.md)。

## 文档导航

| 文档 | 说明 |
| --- | --- |
| [docs/dev.md](docs/dev.md) | 本地环境、YAML 配置、日志采集与代码生成 |
| [docs/structure.md](docs/structure.md) | 模块与分层目录结构总览 |
| [docs/standard.md](docs/standard.md) | 编码与架构规范 |
| [db/DEVELOPMENT.md](db/DEVELOPMENT.md) | Atlas 声明式数据库变更与迁移流程 |
| [docs/event-bus-webhook.md](docs/event-bus-webhook.md) | 领域事件与组织级 Webhook 机制 |
| [docs/mcp.md](docs/mcp.md) | Streamable HTTP MCP 接入说明 |
| [docs/cdn.md](docs/cdn.md) | 对象存储与 CDN 签名配置 |
| [docs/CONTRIBUTING.md](docs/CONTRIBUTING.md) | 提交规范与协作指南 |

## 白箱生态仓库

| 仓库 / 站点 | 说明 |
| --- | --- |
| [longlian-oa-frontend](https://github.com/longlian-online/longlian-oa-frontend) | 白箱 Web 前端应用与在线使用手册 |
| [longlian-oa-backend](https://github.com/longlian-online/longlian-oa-backend) | 白箱后端服务（本仓库） |
| [shirohako-site](https://github.com/longlian-online/shirohako-site) | 白箱产品官网 |
| [ShiroHakoWebHook](https://github.com/longlian-online/ShiroHakoWebHook) | 组织级 Webhook 接收示例（Go Gin + EdgeOne Makers） |
| [OpenAPI 在线文档](https://app.shirohako.cn/docs/openapi) | 开放接口与自动化接入文档 |

## 联系与接入

如需领取公有实例建组邀请码或交流自托管部署，可联系 QQ：`3474790137`（添加时备注「白箱 + 社团或汉化组名称」）。

## 许可证

本项目以 [Apache License 2.0](./LICENSE) 协议开源。

Copyright 2025-2026 longlian-online
