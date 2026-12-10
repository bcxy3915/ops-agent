# 架构图文档

> 基线依据：后端 `pom.xml`、`src/main/resources/application.yml`、`src/main/java` 包结构；前端 `package.json`、`src/router/index.js` 与 `src/api`。本文只描述当前代码已经覆盖的范围，规划能力见 [`../plan/roadmap.md`](../plan/roadmap.md)。

## 图入口

- [当前源码架构总览（HTML）](./backend-architecture.html)
- [历史系统架构图（HTML 参考）](./运维智能体-系统架构图.html)
- [历史系统架构图（PNG）](./运维智能体-系统架构图.png)
- [RBAC 架构参考图（HTML）](./rbac-architecture.html)
- [drawio 源文件](./运维智能体-架构图.drawio)
- [MySQL 与 Elasticsearch 迁移交付参考](./reference/mysql-es-migration.md)
- [Xinference 本地精排接入参考](./reference/xinference-rerank.md)

## 分层概览

### 前端 `ops-agent-frontend`

| 模块 | 当前入口 | 职责 |
|---|---|---|
| 对话工作台 | `/chat`、`/chat/history` | 多轮问答、历史会话、SSE 流式答案与引用展示 |
| 服务与指标 | `/admin/services`、`/admin/metrics` | 服务登记、健康检查、指标历史与时间窗展示 |
| 告警与运维 | `/admin/alerts`、`/admin/alerts/:id`、`/admin/alert-rules`、`/admin/oncall` | 告警事件、规则、值班、认领/确认/恢复/静默等处置 |
| 通知渠道 | `/admin/channels` | 邮件/Webhook 渠道配置、测试发送与发送记录 |
| 知识库 | `/admin/knowledge`、`/admin/review` | 文档、案例、检索测试、审核、版本、命中与质量统计 |
| RBAC 与审计 | `/admin/tenants`、`/admin/depts`、`/admin/users`、`/admin/roles`、`/admin/audit` | 租户、部门、用户、角色、权限点与操作审计 |

### 后端 `ops-ai-agent`

| 后端包 | 主要职责 |
|---|---|
| `chat` | 会话、消息、对话轮次、流式问答、历史读取 |
| `ai/adapter/langchain4j` | 模型网关、流式网关、记忆、查询改写、结构化输出、知识内容适配 |
| `tools` | 健康检查、指标查询、指标目录、服务发现等只读工具 |
| `retrieval` | ES/BM25 与向量候选、混合检索、引用复核、精排与同文档治理 |
| `knowledge` | 文档/案例/版本/分块/索引任务/命中日志/质量与统计 |
| `inspection` | 即时巡检、指标时间窗、业务探针、日志取证入口 |
| `automation` | 持久化巡检/诊断任务、步骤、证据、任务查询与有界 ReAct 诊断 |
| `alert` | 告警规则、事件、升级、静默、确认/恢复、已读与汇总 |
| `metrics` / `ops` | 指标采样、服务登记、健康检查 |
| `maintenance` / `oncall` / `notification` | 维护窗口、值班成员、通知渠道与记录 |
| `snapshot` / `diagnosis` | 故障快照、结构化诊断记录与追问 |
| `rbac` / `security` | 租户、部门、角色、权限、JWT、用户认证与数据范围 |
| `audit` / `ratelimit` / `crypto` / `sensitive` / `resilience` | 审计、限流、字段加密、敏感脱敏、第三方容错 |

### 当前基础设施

| 组件 | 当前配置/依赖 | 说明 |
|---|---|---|
| MySQL 8.4 | `mysql-connector-j`；默认 `jdbc:mysql://localhost:23306/opsdb` | 业务事实、文档原文、分块、权限、对话、索引任务与投递记录 |
| Elasticsearch 8.19.6 | `langchain4j-elasticsearch` 与自定义 ES 网关；默认 `http://localhost:9200` | 向量与 BM25 检索投影；ACL 候选过滤后仍由 MySQL/业务复核 |
| Redis 7.4 | Spring Data Redis；Lua 令牌桶（`RedisRateLimiter`）/ Bucket4j 单机桶 | 多实例共享限流额度；本地开发默认单机桶，可切 Redis 桶 |
| LangChain4j 1.23.0 | 模型、工具调用、记忆、向量内容适配 | 聊天模型默认 DeepSeek 兼容接口；embedding 默认百炼兼容接口 |
| 通知/精排 | JavaMail、Xinference HTTP 精排 | 邮件渠道；精排失败按配置返回空知识上下文，不伪造候选 |

## 能力边界

- 当前系统是“可调用只读工具的运维诊断助手 + 规则告警闭环 + 知识治理与 RBAC 平台”。
- 已落地的自动化以有界只读巡检、诊断报告、任务步骤/证据持久化为主；不包含任意 Shell、自由 URL 探测、凭据写入、部署、回滚、审批工作流或多 Agent 并行执行。
- PostgreSQL/Pgvector 相关 Compose 服务在 `docker-compose.yml` 中标记为 `legacy`，不是当前默认数据源；根目录旧 SQL 仅作历史保留。
