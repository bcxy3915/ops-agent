# Ops Agent Core

> 运维智能体后端：基于 LangChain4j、RAG 混合检索、受控只读工具、告警闭环、知识治理与多租户 RBAC 的 Spring Boot 服务。
>
> 当前定位是**可追溯的只读诊断助手与运维管理后台**：知识检索、健康/指标/日志/探针取证、告警闭环与建议人工审核为默认能力；受控写操作仅限本机部署（LOCAL）适配器白名单动作，建议须经人工审核，不开放自由 Shell、任意 URL 探测、凭据写入或无人值守自动变更。

## 目录

- [主要功能](#主要功能)
- [技术栈](#技术栈)
- [架构与链路文档](#架构与链路文档)
- [项目结构](#项目结构)
- [运行与部署](#运行与部署)
- [API 概览](#api-概览)
- [测试与质量](#测试与质量)
- [路线图与边界](#路线图与边界)

## 主要功能

### AI 问答与诊断

- 多轮会话、消息历史、对话轮次租约与记忆回填。
- SSE 流式答案、知识引用、查询指代消解与结构化诊断输出。
- 受控只读工具：健康检查、指标查询、指标目录、服务发现。
- 有界自主诊断：最大轮次、时间预算、步骤与证据持久化，结论区分健康、异常与证据不足。

### RAG 与知识治理

- Markdown / DOCX / PDF / TXT 解析，结构化切分与标题上下文保留。
- MySQL 保存业务事实、文档原文、分块、权限与索引任务；Elasticsearch 保存向量与 BM25 检索投影。
- 混合召回、同文档候选治理、可选 Xinference 精排、权限复核与引用溯源。
- 文档审核、版本回滚、案例沉淀、命中日志、冲突解决、质量检查与统计覆盖度。

### 告警与运维闭环

- 指标采样、告警规则、事件评估、去重、静默、维护窗口、升级与已读汇总。
- 告警认领、确认、恢复、批量确认/静默；故障快照与诊断记录关联。
- 值班成员、邮件/Webhook 通知渠道、发送记录与重试任务。

### 安全与治理

- JWT 认证、RBAC 权限码、租户/部门数据范围校验。
- 操作审计、接口限流、敏感字段脱敏、字段加密、第三方超时/重试/熔断。

## 技术栈

版本以 `pom.xml` 和 `application.yml` 为准。

| 分类 | 技术 / 组件 |
| --- | --- |
| 语言与运行时 | Java 21 |
| 应用框架 | Spring Boot 4.1.2、Spring MVC、WebFlux、Validation、Actuator |
| AI 框架 | LangChain4j 1.23.0、`langchain4j-open-ai` |
| 业务数据库 | MySQL 8.4、MyBatis-Plus 3.5.18、JSQLParser |
| 检索存储 | Elasticsearch 8.19.6、自研 ES 向量适配器（复用 LangChain4j 模型类型）、自定义 ES 网关 |
| 缓存 / 限流 | Redis 7.4（Lua 令牌桶）、Bucket4j 8.10.1、Caffeine |
| 安全 | Spring Security、jjwt 0.12.6 |
| 容错 | Resilience4j 2.3.0 |
| 通知与文档解析 | JavaMail、Apache POI 5.2.5、PDFBox 3.0.7、Commonmark、jtokkit |
| API 文档 | springdoc-openapi 3.2.0 |
| 测试 | Spring Boot Test、JUnit、Reactor Test；覆盖率插件以 Maven 配置为准 |

外部模型默认通过环境变量配置：聊天模型兼容 DeepSeek OpenAI 协议；Embedding 默认百炼兼容接口；精排可对接 Xinference 本地服务。

## 架构与链路文档

文档已按当前源码重新归类：

| 文档 | 位置 |
| --- | --- |
| 架构总览说明 | [`docs/architecture/README.md`](docs/architecture/README.md) |
| 当前源码架构图（HTML） | [`docs/architecture/backend-architecture.html`](docs/architecture/backend-architecture.html) |
| 功能链路索引 | [`docs/flows/README.md`](docs/flows/README.md) |
| 对话 RAG/工具链路 | [`docs/flows/chat-rag-tool-flow.html`](docs/flows/chat-rag-tool-flow.html) |
| 告警诊断闭环链路 | [`docs/flows/alert-diagnosis-flow.html`](docs/flows/alert-diagnosis-flow.html) |
| 知识入库审核链路 | [`docs/flows/knowledge-ingest-review-flow.html`](docs/flows/knowledge-ingest-review-flow.html) |
| RBAC 数据链路 | [`docs/flows/rbac-tenant-dept-user-flow.html`](docs/flows/rbac-tenant-dept-user-flow.html) |
| 服务诊断任务链路 | [`docs/flows/service-diagnosis-task-flow.html`](docs/flows/service-diagnosis-task-flow.html) |
| 原型页面 | [`docs/prototype/README.md`](docs/prototype/README.md) |
| 现状、路线与待复核问题 | [`docs/plan/README.md`](docs/plan/README.md) |

## 项目结构

```text
src/main/java/com/example/opsaiagent/
├── agent/               # 专职 Agent 统一契约、只读能力域 Worker、Supervisor 总控路由
├── ai/                  # AI 网关、流式、记忆、查询改写、结构化输出适配
├── alert/               # 告警规则、事件、升级、静默、已读与汇总
├── audit/               # 审计注解、服务、查询与清理任务
├── automation/         # 持久化巡检/诊断/排障任务、步骤、证据、有界 ReAct 诊断、受控执行编排
├── chat/                # 会话、消息、轮次、问答控制器
├── common/              # 通用 API、错误码与共享模型
├── crypto/              # 敏感字段加密
├── diagnosis/            # 结构化诊断记录与追问
├── exception/            # 全局异常处理与安全拒绝端点
├── inspection/           # 即时巡检、指标窗、业务探针、日志取证
├── knowledge/            # 文档、案例、版本、分块、索引任务、质量与统计
├── maintenance/          # 维护窗口
├── metrics/             # 指标采样、历史查询与清理
├── notification/         # 通知渠道、记录与重试
├── oncall/              # 值班成员
├── ops/                 # 服务登记与健康检查
├── ratelimit/           # 限流注解与桶策略
├── rbac/                # 租户、部门、角色、权限与数据范围
├── registry/            # 服务注册相关模型/服务
├── resilience/           # 第三方容错配置
├── retrieval/           # ES/BM25、向量候选、融合、精排与引用复核
├── runtime/              # 通用任务运行时：生命周期状态、后台线程池、租约判定、内存事件总线
├── security/             # 认证、用户、JWT 与安全配置
├── sensitive/           # 敏感信息脱敏
├── snapshot/             # 故障快照
├── tools/               # 只读 AI 工具绑定与工具实现
└── OpsAiAgentApplication.java
```

资源与初始化脚本：

```text
src/main/resources/
├── application.yml       # 提交的默认配置
├── application-local.yml # 本地密钥与本机覆盖（不提交真实凭据）
└── knowledge/            # 内置运维知识文档

init-scripts/
├── mysql/                # MySQL 8.4 全新环境 schema、seed 与 migrations/ 增量脚本
├── elasticsearch/        # ES 索引模板、读写别名初始化 HTTP 示例
├── schema.sql            # legacy PostgreSQL 16 + pgvector 结构（仅 legacy profile，非当前数据源）
└── seed.sql              # legacy PostgreSQL 种子数据（仅 legacy profile，非当前数据源）
```

## 运行与部署

### 1. 前置条件

- JDK 21
- Maven 3.8+（或使用仓库内 `mvnw.cmd`）
- Docker Desktop（本地启动 MySQL、Elasticsearch、Redis）
- 模型 API Key：聊天模型、Embedding；如启用精排，还需 Xinference 服务与 API Key

### 2. 启动本地依赖

```powershell
cd "D:\my projects\java ai\ops-agent\ops-ai-agent"
copy .env.example .env
# 编辑 .env，至少填写 DB_PASSWORD
docker compose up -d mysql elasticsearch redis
```

| 服务 | 本地地址 | 说明 |
| --- | --- | --- |
| MySQL | `127.0.0.1:23306` | 业务库 `opsdb`；空数据卷自动执行 `init-scripts/mysql/schema.sql` 与 `seed.sql` |
| Elasticsearch | `127.0.0.1:9200` | 向量与 BM25 检索投影；索引模板/别名需按 ES 初始化脚本准备 |
| Redis | `127.0.0.1:16379` | 限流额度存储：默认 Bucket4j 单机桶；`OPS_RATE_LIMIT_TYPE=redis` 切 Redis Lua 令牌桶，多实例共享额度 |

> PostgreSQL/Pgvector Compose 服务在 `docker-compose.yml` 中属于 `legacy` profile，不是当前默认数据源。

### 3. 配置环境变量与本地覆盖

应用默认读取 `application.yml`，本地敏感配置可放入 `application-local.yml` 或通过环境变量覆盖。关键变量：

| 变量 | 用途 |
| --- | --- |
| `DB_URL` / `DB_USER` / `DB_PASSWORD` | MySQL 连接 |
| `ES_URL` / `ES_USERNAME` / `ES_PASSWORD` | Elasticsearch 连接 |
| `REDIS_HOST` / `REDIS_PORT` / `REDIS_PASSWORD` | Redis 限流存储 |
| `OPS_AI_BASE_URL` / `OPS_AI_API_KEY` / `OPS_AI_MODEL` | 聊天模型 |
| `OPS_EMBEDDING_BASE_URL` / `OPS_EMBEDDING_API_KEY` / `OPS_EMBEDDING_MODEL` | Embedding 模型 |
| `XINFERENCE_API_KEY` | 精排服务密钥 |
| `JWT_SECRET` | JWT 签名密钥，生产环境必须替换为足够长度的随机值 |
| `OPS_AES_KEY` | 字段加密密钥（Base64，32 字节） |
| `OPS_CORS_ALLOWED_ORIGINS` | 前端跨域白名单，逗号分隔 |

### 4. 启动后端

```powershell
.\mvnw.cmd spring-boot:run
```

后端默认端口：`18080`。

| 用途 | 地址 |
| --- | --- |
| 健康检查 | `http://localhost:18080/actuator/health` |
| OpenAPI / Swagger UI | `http://localhost:18080/swagger-ui.html` |
| 前端开发地址 | `http://localhost:8888`，由 Vite 将 `/api` 代理到 `18080` |

### 5. 部署注意事项

- 本地 Compose 仅用于开发；远程部署必须启用 ES 认证/TLS、Redis 访问控制、数据库备份、密钥管理和网络隔离。
- 应用不会自动读取 Compose `.env`；容器化部署时需通过环境变量或配置中心注入数据库、模型、JWT、加密与通知凭据。
- 已有旧 MySQL 环境升级时，按 `init-scripts/mysql/migrations/` 顺序执行；全新环境不要重复导入历史快照。
- 生产部署前应完成备份恢复、密钥轮换、日志脱敏、监控告警、多实例会话/任务一致性验证。

## API 概览

普通业务接口统一返回 `{ code, message, data }`；SSE 流式问答直接输出事件流。

| 模块 | 前缀 | 主要能力 |
| --- | --- | --- |
| 认证与用户 | `/api/auth`、`/api/users` | 登录、当前用户、用户管理 |
| 对话与会话 | `/api/ops`、`/api/chat` | 同步/流式问答、会话列表、历史消息 |
| 服务与指标 | `/api/services`、`/api/services/{serviceName}/metrics`、`/api/metrics/samples` | 服务登记、健康检查、指标历史 |
| 巡检与诊断任务 | `/api/inspections`、`/api/agent-tasks` | 即时巡检、持久化巡检/诊断、任务详情与最近任务 |
| 诊断记录 | `/api/diagnoses` | 结构化诊断、快照诊断、追问 |
| 故障快照 | `/api/snapshots` | 快照查询与留存 |
| 告警规则 | `/api/alerts/rules` | 规则与升级级别配置 |
| 告警事件 | `/api/alerts/events` | 事件、认领/确认/恢复/静默/批量操作/汇总/已读 |
| 维护窗口 | `/api/maintenance/windows` | 窗口 CRUD |
| 值班 | `/api/oncall/members` | 值班成员配置 |
| 通知 | `/api/notifications/channels`、`/api/notifications/records` | 渠道配置、测试发送、发送记录 |
| 知识文档 | `/api/knowledge/documents` | 上传、在线创建、审核、发布、索引状态、重建 |
| 知识案例 | `/api/knowledge/cases` | 案例生成、确认、修订、废弃 |
| 检索与质量 | `/api/knowledge/retrieval`、`/api/knowledge/quality`、`/api/knowledge/stats` | 检索测试、质量检查、冲突解决、统计覆盖度 |
| 命中与版本 | `/api/knowledge/documents/{docId}/hits`、`/api/knowledge/documents/{docId}/versions` | 命中日志、版本列表与回滚 |
| RBAC | `/api/tenants`、`/api/depts`、`/api/roles` | 租户、部门、角色与权限点 |
| 审计 | `/api/audit` | 操作日志查询 |

## 测试与质量

最近一次本地回归（2026-12-09）：后端 `clean test` 全量 1349 用例，Failures 0 / Errors 0 / Skipped 0；前端 `npm test` 83 用例全过、`npm run build` 通过。开发或提交前请在仓库根目录执行：

```powershell
# 后端单元/集成测试（ops-ai-agent 目录）
.\mvnw.cmd clean test

# 前端测试与构建（ops-agent-frontend 目录）
npm test
npm run build

# 如需真实 MySQL/ES 集成测试（*IT，默认不跑），先启动依赖并注入对应环境变量
.\mvnw.cmd "-Dstorage.live-test=true" test
```

重点验证：权限数据范围、知识删除后不可见、ES 故障重试、工具超时/部分失败、诊断证据不足、告警静默/维护窗口、任务旧令牌隔离。真实模型、邮件/Webhook 与外部精排结果需在测试环境单独验收；本地 Mock 结果不替代端到端结论。

## 路线图与边界

- 现状评估：[`docs/plan/current-status.md`](docs/plan/current-status.md)
- 后续路线：[`docs/plan/roadmap.md`](docs/plan/roadmap.md)
- 待复核问题：[`docs/plan/open-issues.md`](docs/plan/open-issues.md)

**当前不支持也不应演示为已实现**：自由 Shell、任意 URL 探测、凭据写入、自动重启/部署/回滚、审批工作流、多 Agent 并行变更、MCP 工具生态接入、生产级无人值守运维。

## 许可

仓库内 [`docs/licenses/`](docs/licenses/) 保留第三方依赖许可说明；本项目默认开源许可以仓库根目录 `LICENSE` 为准，如未提供则视为未指定。
