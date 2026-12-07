# 当前现状与成熟度

判断日期：2026-12-07。证据以本地源码、配置、SQL 迁移脚本和前端路由/API 为准；本次未运行测试、未连接外部模型或中间件。

## 一、已落地能力

### 1. 对话、记忆与模型适配

| 能力 | 后端证据 | 前端证据 |
|---|---|---|
| 登录、JWT、当前用户信息 | `security/controller/AuthController.java`、`security/service/OpsUserService.java` | `api/auth.js`、`stores/auth.js`、`Login.vue` |
| 会话列表与历史消息 | `chat/controller/ConversationController.java`、`chat/service/ConversationService.java` | `views/Chat.vue`、`views/HistoryChat.vue` |
| 流式问答与结束事件 | `chat/controller/ChatController.java`、`ai/adapter/langchain4j/*Gateway.java` | `api/chat.js` SSE 连接、聊天组件 |
| 多轮记忆与查询改写 | `ai/adapter/langchain4j/ConversationChatMemoryStore.java`、`ConversationQueryRewriter.java` | 会话上下文展示 |
| 对话轮次租约/超时/内存限制 | `application.yml` 中 `ops-agent.chat.turn`、`ops-agent.chat.memory` | 前端超时/错误提示 |

### 2. 检索、知识治理与案例沉淀

| 能力 | 后端证据 | 前端证据 |
|---|---|---|
| 文档上传、在线创建、内置加载 | `knowledge/controller/KnowledgeDocumentController.java`、`knowledge/loader/DocumentLoader.java` | `knowledge/Knowledge.vue`、`UploadDrawer.vue` |
| Markdown/DOCX/PDF/TXT 解析与切分 | `knowledge/ingest/parser/*`、`knowledge/ingest/splitter/*` | 文档详情分块展示 |
| 审核、提交、发布、驳回、版本与回滚 | `KnowledgeDocumentService.java`、`KnowledgeVersionService.java` | `ReviewWorkbench.vue`、文档详情对话框 |
| 异步索引任务、向量生成与 ES 投递 | `KnowledgeIndexTaskService.java`、`VectorIndexer.java`、`retrieval/elasticsearch/SearchProjectionService.java` | 索引状态与检索测试页面 |
| 混合检索、引用复核、同文档治理、精排 | `retrieval/elasticsearch/ElasticsearchKeywordRetriever.java`、`KnowledgeRetrievalService.java`、`application.yml` rerank/diversity 配置 | 检索 Tab、引用角标 |
| 案例生成、确认、修订、废弃与引用 | `KnowledgeCaseController.java`、`KnowledgeCaseService.java` | `CasesTab.vue` |
| 命中日志、质量检查、冲突解决、统计覆盖度 | `KnowledgeHitLogController.java`、`KnowledgeQualityController.java`、`KnowledgeStatsController.java` | 概览/统计/质量相关页面 |

### 3. 服务、指标、告警与运维闭环

| 能力 | 后端证据 | 前端证据 |
|---|---|---|
| 服务登记、健康检查、定时健康巡检 | `ops/controller/ServiceController.java`、`ops/service/ScheduledHealthChecker.java` | `ServiceManage.vue` |
| 指标采样、历史查询与清理任务 | `metrics/MetricSampler.java`、`metrics/controller/MetricController.java`、`metrics/task/MetricSampleCleanupTask.java` | `Metrics.vue` |
| 告警规则与升级级别配置 | `alert/controller/AlertRuleController.java`、`alert/service/AlertRuleService.java` | `AlertRules.vue` |
| 事件评估、去重/静默/维护窗口、已读汇总 | `alert/service/AlertEvaluator.java`、`AlertThrottleService.java`、`AlertEventService.java` | `AlertEvents.vue` |
| 认领、确认、恢复、批量确认/静默 | `AlertEventController.java`、`AlertEventService.java` | 告警详情与列表操作 |
| 维护窗口、值班成员 | `maintenance/controller/MaintenanceWindowController.java`、`oncall/controller/OncallMemberController.java` | `OncallManage.vue` |
| 通知渠道、测试发送、发送记录与重试任务 | `notification/controller/NotificationChannelController.java`、`NotificationRecordController.java`、`NotificationRetryTask.java` | `NotificationChannels.vue` |
| 故障快照与结构化诊断记录、追问 | `snapshot/controller/FailureSnapshotController.java`、`diagnosis/controller/DiagnosisController.java` | 告警详情/诊断相关组件 |

### 4. 只读巡检与持久化诊断任务

| 能力 | 后端证据 | 前端证据 |
|---|---|---|
| 即时巡检、指标时间窗、业务探针、绑定日志取证 | `inspection/controller/InspectionController.java` | 服务管理/诊断抽屉入口 |
| 持久化任务、步骤、证据表 | `init-scripts/mysql/migrations/20261111-agent-task-persistence.sql`、`automation/service/InspectionTaskPersistence.java` | `api/agent-tasks.js` |
| 自主诊断任务创建、详情与最近任务查询 | `automation/controller/AgentTaskController.java`、`automation/diagnosis/AutonomousDiagnosisService.java` | 服务诊断抽屉/报告回看 |
| 有界 ReAct 诊断循环、最大轮次与超时预算 | `automation/diagnosis/DiagnosisLoop.java`、`DiagnosisAgent.java`、`application.yml` `ops-agent.inspection.diagnosis` | 诊断完成报告示例 |

### 5. RBAC、安全与横切能力

| 能力 | 后端证据 | 前端证据 |
|---|---|---|
| 租户、部门、角色、权限点、用户角色关联 | `rbac/controller/*`、`rbac/service/*`、对应 mapper/entity | `Tenants.vue`、`Depts.vue`、`Roles.vue`、`UserManage.vue` |
| 数据范围与部门树子级包含 | `rbac/service/DataScope.java`、`DeptContext.java`、`TenantContext.java` | 路由权限与菜单过滤 |
| 审计日志注解、查询与定时清理 | `audit/aspect/AuditLogAspect.java`、`audit/controller/AuditLogController.java`、`audit/task/AuditLogCleanupTask.java` | `AuditLog.vue` |
| 限流、敏感脱敏、字段加密、第三方容错 | `ratelimit`、`sensitive`、`crypto`、`resilience` 包；`application.yml` 配置 | 统一错误/脱敏展示 |

## 二、部分落地或待联调/待补强

| 能力 | 当前状态 | 待补内容 |
|---|---|---|
| 服务诊断任务前后端契约 | 后端已有 `/api/agent-tasks` 接口、任务/步骤/证据持久化；前端已有 API 封装和抽屉 | 需核对状态枚举、错误码、空证据/部分失败、超时与刷新恢复场景；补充端到端联调记录 |
| 日志取证与业务探针 | 后端控制器和配置存在，探针/日志源默认绑定为空 | 需在测试环境绑定真实只读日志目录与 GET 探针，验证不可用、部分失败和证据缺口展示 |
| 指标时间窗对比 | 后端有时间窗接口和原型展示 | 需覆盖基线缺失、当前窗口部分采样、采样延迟和不可用状态的前端表达 |
| 异步告警增强诊断 | 告警事件、快照、诊断记录存在；诊断任务当前以同步等待接口为主 | 需评估慢模型是否阻塞基础通知；明确后台任务状态、轮询/推送与结果关联 |
| 知识 ES 投递监控 | 投影、任务、重试和墓碑机制存在 | 需补充积压、失败、404 删除、索引重建与权限投影延迟的运维看板/告警 |
| 通知渠道真实发送 | 邮件/Webhook 渠道与记录存在 | 本次未验证真实邮件投递、Webhook 鉴权、限流与重复通知；需测试环境验收 |

## 三、未落地能力

以下能力在源码中没有完整实现证据，不应在 README 或对外介绍中写成现有功能：

- 多 Agent 并行专家取证、独立验证器、故障观察窗与自动补偿。
- 版本化 ActionPlan/Runbook 草案、策略引擎、审批流、dry-run 变更预览。
- 部署、重启、回滚、配置变更等写操作执行器；任意 Shell、自由 URL 探测或凭据写入。
- 持久化长工作流、任务中断后断点恢复、取消在途调用、后台实时步骤推送。
- MCP 外部工具生态接入、自动巡检计划编排、容量预测与变更风险评估。
- 生产级高可用、备份恢复、密钥轮换、多实例一致性验证；当前 Compose 仅面向本地开发。
- 第三方 OIDC/SSO/微信登录的完整联调；表结构与登录类型仅预留扩展位。
- 桌面化打包、跨端离线能力。

## 四、测试与质量现状

- 本次未执行 `mvn test`、`npm test` 或构建命令，因此不填写通过用例数、覆盖率和 CI 状态。
- 旧文档中出现的测试数量来自历史验证记录，不能作为当前代码基线；下次开发前应重新运行并记录：后端单元/集成测试、真实 MySQL/ES 集成测试、前端单测与构建结果。
- 需要重点补测：权限数据范围边界、知识删除/不可见、ES 故障重试、诊断证据不足/失败、告警静默/维护窗口、任务状态并发与旧令牌隔离。
