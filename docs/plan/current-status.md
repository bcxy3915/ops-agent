# 当前现状与成熟度

判断日期：2026-12-09。证据以本地源码、配置、SQL 迁移脚本和前端路由/API 为准；本地后端/前端回归已运行（见第四节），未连接外部模型或真实中间件。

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

### 4a. 多 Agent 排障编排与建议人工审核（2026-12-07 新增，M1）

| 能力 | 后端证据 | 前端证据 |
|---|---|---|
| SQL 日志确定性分析（指纹聚合、慢 SQL、异常配对，不经模型） | `inspection/service/SqlLogAnalyzer.java`、`inspection/dto/SqlAnalysisReport.java`、`inspection/config/SqlAnalysisProperties.java` | 报告中的 SQL 专家分组展示 |
| 多 Agent 并行取证（SQL/日志/指标/探针四类专家，虚拟线程池，单专家失败不中断） | `automation/troubleshoot/EvidenceCollector.java` | `TroubleshootReportView.vue` 按专家分组的取证步骤 |
| 编排器（健康基线短路→并行取证→上下文预算→模型决策→枚举/证据引用校验→失败转 NEEDS_MANUAL） | `automation/troubleshoot/TroubleshootOrchestrator.java` | 根因结论卡、置信度、定位标识 |
| 根因决策 Agent（LangChain4j AiService，证据不足必须 INSUFFICIENT，只引用给定证据） | `automation/troubleshoot/RootCauseAgent.java`、`TroubleshootAgentConfig.java` | 证据链引用跳转 |
| 排障任务入口与持久化（TROUBLESHOOT 任务类型 + TROUBLESHOOT_REPORT 证据） | `AgentTaskController.java` POST `/api/agent-tasks/services/{serviceId}/troubleshoot`（权限 `service:read`+`diagnosis:trigger`，限流 3/60s） | 服务卡片"多 Agent 排障"入口、诊断抽屉双模式 |
| 建议生成与人工审核（状态机 PENDING/APPROVED/REJECTED/EXPIRED，条件更新防并发，禁止自审） | `automation/recommendation/RecommendationService.java`、`RecommendationController.java`（`/api/agent-recommendations`，审核权限 `recommendation:review`） | `RecommendationReview.vue` 审核工作台 |
| 建议持久化表 | `init-scripts/mysql/migrations/20261207-agent-recommendation.sql`（已并入 schema.sql/seed.sql，尚未在真实 DB 执行） | — |

### 4b. 受控执行框架与占位适配器（2026-12-07 新增，M2 骨架）

> 边界：当前适配器为测试环境占位，`execute` 不产生真实变更；不开放自由 Shell、自由 URL 或凭据写入。真实部署/回退通道对接前，以下能力仅为框架与留痕骨架。

| 能力 | 后端证据 | 前端证据 |
|---|---|---|
| 执行记录与编排步骤持久化（状态机 PENDING_DRYRUN/DRY_RUN_READY/APPROVED/EXECUTING/VERIFYING/OBSERVING/SUCCEEDED/FAILED/COMPENSATING/COMPENSATED/CANCELED/UNKNOWN） | `automation/execution/ExecutionEntity.java`、`ExecutionStepEntity.java`、`ExecutionStatus.java` | `ExecutionList.vue` 状态分组列表、`ExecutionDetail.vue` 步骤时间线与对账表 |
| 适配器白名单契约与占位实现（ROLLBACK / REDEPLOY，未绑定真实通道） | `execution/ChangeAdapter.java`、`RollbackPlaceholderAdapter.java`、`RedeployPlaceholderAdapter.java` | 详情页产物/快照区与占位结论说明 |
| 编排器（预检 → 产物校验 → 部署适配器 → 验证对账，步骤顺序落库） | `execution/ExecutionOrchestrator.java` | 编排步骤时间线、核对项预期/实际对照 |
| 执行服务（建议准入、dry-run 预览、二次批准、受控执行、取消、数据范围查询） | `execution/ExecutionService.java`、`ExecutionController.java`（`/api/agent-executions`，操作权限 `execution:operate`，查看复用 `diagnosis:read`） | 审核页"生成执行记录"入口、详情页批准/执行/取消操作 |
| 执行迁移表与权限点 | `init-scripts/mysql/migrations/20261207-agent-execution.sql`（已并入 schema.sql/seed.sql，尚未在真实 DB 执行） | 侧边栏"变更执行"菜单（按 `execution:operate` 显隐） |

### 4c. 本机部署与回退真实闭环（2026-12-07 新增，M2.1）

> 边界：本机部署（LOCAL）通道已在本机真实环境端到端跑通（2026-12-08，MySQL/ES 容器 + 后端 18080 + 前端 8888 + 本机探针 18081，REDEPLOY 基线 v1 → 升级 v2 → ROLLBACK 回退 v1 三链路均终态 SUCCEEDED）；容器化（CONTAINER）与云服务器部署（CLOUD）为预留口子——前端可选但禁用、后端返回 1051「部署方式暂未接入」，具体设计见 roadmap.md P5。

| 能力 | 后端证据 | 前端证据 |
|---|---|---|
| 部署方式扩展点（deploy_mode 列 + SUPPORTED_DEPLOY_MODES 白名单，非 LOCAL 拒绝） | `ExecutionEntity.deployMode`、`ExecutionStatus.SUPPORTED_DEPLOY_MODES`、错误码 1051、迁移 `20261207-agent-execution-deploy-mode.sql` | 审核页部署方式弹窗（LOCAL 默认可选，容器/云禁用+「预留」标签）、列表/详情页部署方式标签 |
| 本机部署目标白名单（服务端配置，API 不传命令路径） | `execution/config/LocalDeployProperties.java`（artifactsDir + targets[serviceId]{baseUrl,workDir,jarName,healthPath,startCommand,健康轮询参数}） | 弹窗说明文案 |
| jar 制品 API 直传 + 本地制品目录（SHA-256 计算、文件名白名单、防穿越、可重传覆盖） | `execution/ArtifactStore.java`、`ExecutionController POST /{id}/artifact`、`ExecutionService.registerArtifact` | 详情页 PENDING_DRYRUN 状态产物区「上传修复 jar」+ 版本说明弹窗 |
| prepare 与 dry-run 拆分（生成记录不再自动预检；REDEPLOY 需先传产物） | `ExecutionService.prepareFromRecommendation(recommendationId, deployMode)`、`dryRun(executionId)`、错误码 1052、`POST /{id}/dry-run` | 详情页「生成 dry-run 预览」按钮与产物区引导 |
| 本机重新部署真实适配器（停进程→备份旧包→替换→拉起→健康轮询→运行文件 SHA-256 对账） | `execution/LocalDeployAdapter.java`（REDEPLOY） | 详情页触发执行确认文案、编排步骤对账表 |
| 本机回退真实适配器（backups/<serviceId>/ 时间戳快照，targetVersion 前缀匹配，回退前再备份） | `execution/LocalRollbackAdapter.java`（ROLLBACK） | 详情页回退产物说明（历史版本快照） |
| 本机进程操作器（PID 文件管理、原子替换、ProcessBuilder 直启不经 shell、健康端点轮询） | `execution/LocalProcessOperator.java` | — |
| 配置示例 | `application.yml` `ops-agent.execution.local.*`（默认 targets 为空，不登记不部署） | — |

### 4d. 执行异步化与重启兜底（2026-12-08 新增，M2.2）

> 边界：部署 / 回退编排不再占用 HTTP 请求线程。接口在条件抢占 `APPROVED → EXECUTING` 后立即返回执行中状态，编排交专用线程池后台执行，结论由后台任务按记录 ID + 租户 + 令牌条件回写终态；前端详情页轮询终态。补偿链路真实化、容器化部署仍为后续项。

| 能力 | 后端证据 | 前端证据 |
|---|---|---|
| 执行专用线程池（独立于 SSE 的 MVC 异步池，上下文装饰器传递租户/部门/用户，停机等待 30s，队列满 AbortPolicy） | `execution/config/ExecutionAsyncConfig.java`（bean `executionExecutor`，前缀 `exec-run-`） | — |
| 前台抢占 + 后台派发（准入校验后条件更新为 EXECUTING 并写执行人/开始时间，提交后台任务；线程池拒绝则回滚 APPROVED 并提示重试） | `ExecutionService.execute`、`ExecutionStateWriter.claimForExecution / rollbackToApproved`、`ExecutionRunner.run` | 详情页触发后提示「已提交后台执行，正在编排…」 |
| 后台编排与终态回写（后台重新加载记录，跑编排器，按令牌 + EXECUTING/VERIFYING 条件落 SUCCEEDED/FAILED；并发已终态不覆盖） | `ExecutionRunner`、`ExecutionStateWriter.finalizeOutcome / finalizeFailure` | — |
| 未预期异常兜底（后台任务抛 Throwable 时落 FAILED，写错误码与截断摘要，不悬挂执行中） | `ExecutionRunner.run` catch 分支、错误码 1055 `EXECUTION_RUNTIME_ERROR` | — |
| 重启兜底（启动扫描遗留 EXECUTING/VERIFYING 记录，标记 UNKNOWN「结果未知、转人工」，系统级扫描不按租户过滤） | `ExecutionRecoveryRunner`、`ExecutionStateWriter.markInterrupted`、错误码 1056 `EXECUTION_INTERRUPTED` | 详情页/列表「状态未知」标签 |
| 执行中自动轮询（进行中状态定时拉取详情，终态停止；重复触发禁用；组件卸载清理定时器；请求重叠守卫） | — | `ExecutionDetail.vue` 轮询定时器、`isActive`/`startPolling`/`stopPolling`、执行中禁用按钮 |

### 4e. 补偿链路真实化（2026-12-08 新增，M2.3）

> 边界：仅 REDEPLOY 失败记录可由有权限用户手动触发补偿；补偿复用回退适配器把现场恢复到变更前最近快照并做补偿后对账，后台线程执行、接口返回补偿中状态、前端轮询终态。补偿成功落 COMPENSATED；补偿动作 / 对账失败或抛未预期异常回 FAILED（转人工），不自动重试。ROLLBACK 失败不提供自动补偿。

| 能力 | 后端证据 | 前端证据 |
|---|---|---|
| 补偿准入（仅 FAILED + REDEPLOY；非失败状态拒绝，回退类失败 1057 转人工接管） | `ExecutionService.compensate`、错误码 1057 `EXECUTION_COMPENSATION_NOT_SUPPORTED` | 详情页仅失败的重新部署显示「触发补偿」按钮 |
| 补偿抢占 + 后台派发（FAILED → COMPENSATING，写补偿触发人 / 开始时间，提交执行线程池；线程池拒绝退回 FAILED） | `ExecutionStateWriter.claimForCompensation / rollbackCompensationToFailed`、`CompensationRunner.run` | 触发后提示「已提交后台补偿，正在回退…」 |
| 补偿编排（回退适配器 execute 回退变更前快照落 step5 COMPENSATE，verify 补偿后对账落 step6 COMPENSATE_VERIFY） | `ExecutionOrchestrator.compensate` | — |
| 补偿终态回写（COMPENSATING → COMPENSATED / FAILED，按记录 ID + 租户 + 令牌条件；并发已终态不覆盖；异常兜底 1058） | `ExecutionStateWriter.finalizeCompensation`、`CompensationRunner` catch 分支、错误码 1058 `EXECUTION_COMPENSATION_FAILED` | 详情页「补偿中 / 已补偿」标签 |
| 重启兜底纳入补偿中（启动扫描含 COMPENSATING 遗留记录，标记 UNKNOWN） | `ExecutionRecoveryRunner`、`ExecutionStateWriter.markInterrupted` | — |
| 补偿中轮询（COMPENSATING 纳入进行中状态，定时拉取终态，卸载清理） | — | `ExecutionDetail.vue` `ACTIVE` 常量、补偿中禁用按钮 |

### 4f. 观察窗定时复检（2026-12-09 新增，M2.4）

> 边界：初步对账通过后不直接落成功，先进入观察中（OBSERVING）；定时任务到点复检健康端点与观察窗内 FIRING 告警，通过落 SUCCEEDED；未通过的重新部署记录自动进入补偿，其余落 FAILED（转人工）。观察窗开关、时长、扫描周期均可配。告警归并：同名服务告警计入；服务名为空的全局规则按执行记录部门快照归并到同部门服务的观察窗；服务名非空且不匹配的跨服务告警自然排除。

| 能力 | 后端证据 | 前端证据 |
|---|---|---|
| 观察中状态与状态机迁移（VERIFYING → OBSERVING → SUCCEEDED/FAILED/COMPENSATING/UNKNOWN；OBSERVING 非终态） | `ExecutionStatus.OBSERVING`、TRANSITIONS 迁移表 | `diagnosis-format.js` OBSERVING「观察中」warning 标签 |
| 观察窗截止时间落库（observation_due_at 列 + DTO 暴露） | `ExecutionEntity.observationDueAt`、`ExecutionDetail`、迁移 `20261209-execution-observation.sql` | 详情页观察窗截止时间展示 |
| 复检评估器（健康端点 + 窗口内触发中告警；服务缺失 / 健康不可用 / 有 FIRING 告警判未通过；告警按服务名匹配，同名服务计入；全局规则（service 为空）按执行记录部门快照归并到同部门服务观察窗，跨服务非空告警排除） | `execution/ObservationEvaluator.java`、复用 `LocalProcessOperator.healthy`、`AlertEventMapper`、`OpsServiceMapper` | — |
| 定时扫描任务（到点记录逐条复检，单条异常隔离不影响其他记录与应用，留待下一轮扫描） | `execution/ObservationWindowTask.java`、`config/ObservationProperties.java`、`application.yml` `ops-agent.execution.observation.*` | — |
| 入窗与终态回写（VERIFYING → OBSERVING 写截止时间；OBSERVING → SUCCEEDED/FAILED/COMPENSATING 按 ID + 租户 + 令牌条件更新） | `ExecutionStateWriter.enterObservation / finalizeObservation / claimObservationForCompensation` | — |
| 重启兜底纳入观察中（启动扫描含 OBSERVING 遗留记录，标记 UNKNOWN） | `ExecutionRecoveryRunner`、`ExecutionStateWriter.markInterrupted` | — |
| 观察中轮询与禁用态（OBSERVING 纳入进行中状态，定时拉取终态，按钮禁用「观察中…」） | — | `ExecutionDetail.vue` `ACTIVE` 常量、观察中禁用按钮；`ExecutionList.vue` ACTIVE 分组 |
| 观察窗未通过结论码（1059 `OBSERVATION_FAILED`） | `common/error/ErrorCode.java` | — |

### 4g. 补偿自动触发与失败重试（2026-12-09 新增，M2.5）

> 边界：观察窗未通过的重新部署记录不再等待人工点补偿，自动进入补偿；补偿动作失败按固定间隔自动重试，达到尝试次数上限（含首次，默认 3 次）仍失败落 FAILED 转人工。回退类（ROLLBACK）失败不自动补偿，沿用 1057 转人工。补偿重试在同一后台任务内完成，进程崩溃遗留的补偿中记录由启动兜底标记结果未知。

| 能力 | 后端证据 | 前端证据 |
|---|---|---|
| 观察窗未通过自动补偿抢占（OBSERVING → COMPENSATING，写补偿触发人 / 开始时间，重置尝试次数） | `ExecutionStateWriter.claimObservationForCompensation`、`ObservationWindowTask.startAutomaticCompensation` | — |
| 补偿尝试次数持久化（compensate_attempts 列，每次失败自增，达上限收尾） | `ExecutionEntity.compensateAttempts`、`ExecutionStateWriter.incrementCompensateAttempt`、迁移 `20261209-execution-compensation-retry.sql` | — |
| 补偿失败自动重试（固定间隔退避，默认重试 2 次共 3 次尝试；中断即收尾落失败） | `CompensationRunner` 重试循环、`config/CompensationProperties.java`（maxAttempts / retryIntervalMs） | — |
| 补偿步骤幂等更新（同一步骤重复执行更新而非重复插入，重试不撞步骤唯一键） | `ExecutionOrchestrator.recordStep` 按 stepNo upsert | — |
| 自动补偿任务提交拒绝兜底（线程池拒绝时退回 FAILED 终态转人工） | `ObservationWindowTask` RejectedExecutionException 分支、`rollbackCompensationToFailed` | — |
| 补偿中状态展示与轮询（COMPENSATING 纳入进行中，定时拉取终态，按钮禁用「补偿中…」） | — | `ExecutionDetail.vue` `ACTIVE` 常量、补偿中禁用按钮 |

### 4h. 租约超时、取消协同与多实例归属（2026-12-09 新增，M2.6）

> 边界：后台执行 / 补偿任务抢占时写实例归属与租约到期时刻，编排步骤间隙续期；租约过期仍停留在在途状态视为任务丢失，标记 UNKNOWN 转人工。取消分两层：派发前直接落 CANCELED；在途记录置取消请求标志，后台在步骤间隙协同停止，不保证撤销已发出的外部动作。多实例下未过期租约归属持有实例，其他实例不误标。

| 能力 | 后端证据 | 前端证据 |
|---|---|---|
| 任务租约与实例归属（抢占写 ownerInstance / leaseExpireAt，步骤间隙续期） | `ExecutionStateWriter.claimForExecution / claimForCompensation / claimObservationForCompensation / renewLease`、`runtime/core/TaskLease.java`、`common/config/InstanceIdentity.java` | — |
| 租约超时扫描（过期在途记录标 UNKNOWN；未过期归属记录跳过） | `ExecutionTimeoutTask.reclaimExpiredLeases`，存活判定复用 `TaskLease.isHeldByLiveInstance` | — |
| 启动兜底归属判定（仅兜底过期 / 无租约记录，未过期留给持有实例） | `ExecutionRecoveryRunner` 租约过滤，有效期判定复用 `TaskLease.isLeaseAlive` | — |
| 取消请求标志与协同停止（在途置 cancelRequested，步骤间隙落 CANCELED） | `ExecutionStateWriter.requestCancel / finalizeCanceled`、`ExecutionRunner`、`CompensationRunner`、`ObservationWindowTask` 取消分支 | 复用既有「已取消」标签与非终态取消按钮 |
| 状态机取消迁移（EXECUTING / VERIFYING / OBSERVING / COMPENSATING → CANCELED，CANCELED 终态） | `ExecutionStatus.TRANSITIONS` | — |

### 4i. 执行详情 SSE 实时推送（2026-12-09 新增，M2.7）

> 边界：进行中记录的详情刷新由 SSE 实时推送替代定时轮询。后端按执行记录在内存总线维护订阅，状态迁移与步骤落库后发信号，端点收到信号回查库组装最新快照推送，终态关流。总线为单实例内存实现，多实例间不跨实例推送；SSE 连接失败或不可用时前端降级为既有轮询兜底。

| 能力 | 后端证据 | 前端证据 |
|---|---|---|
| 内存事件总线（按 executionId 维护订阅信号，发布 / 终态关流；实现复用通用 `runtime/core/InMemoryEventBus`，与任务链路各自独立订阅表） | `execution/ExecutionEventBus.java`（`Sinks.Many` 多路广播缓冲） | — |
| 状态迁移 / 步骤落库后推送（写库成功发信号，终态发信号并关流；编排步骤 upsert 后发信号） | `ExecutionStateWriter.publish / terminate`、`ExecutionOrchestrator.recordStep` | — |
| SSE 端点（首条当前快照 + 订阅流逐条回查库推送 ExecutionDetail，ServerSentEvent 流） | `ExecutionController.events`（`GET /{id}/events`，`text/event-stream`，`service:read` + `diagnosis:read`） | `agent-tasks.js` `subscribeExecution`（fetch + ReadableStream 解析，Bearer 头，AbortController 关流） |
| 前端订阅与降级（收到快照更新详情，终态关流；流结束 / 卸载清理；SSE 失败降级轮询；重复订阅先关旧流） | — | `ExecutionDetail.vue` `startStreaming / stopStreaming / startPolling` |

### 4j. 多 Agent 契约化、Supervisor 总控与诊断排障异步化（2026-12-09 新增，M2.8）

> 边界：基于 LangChain4j 落地三层拆分——`runtime/` 通用任务运行时、`agent/` 专职 Agent 契约与总控、`automation/` 保留场景编排。专职 Worker 可脱离编排独立注入调用，彼此不引用、不落业务表、不暴露 Controller。Supervisor 路由与汇聚已由单测覆盖；诊断 `DiagnosisLoop` 与排障 `TroubleshootOrchestrator` 均已接 Supervisor 选路，执行链路 Writer / Runner / 超时扫描 / 补偿复用通用 runtime 租约判定、到期时刻与事件总线，ReAct 多步观察—假设—验证决策归位在诊断循环内，排障综合为单次归纳。

| 能力 | 后端证据 | 前端证据 |
|---|---|---|
| 通用任务运行时（生命周期终态、后台线程池、租约判定、内存事件总线、可配线程池/租约参数） | `runtime/core/TaskStatus.java`、`TaskRuntimeProperties.java`、`TaskExecutorConfig.java`（bean `taskExecutor`，前缀 `agent-task-`，上下文装饰器透传租户/部门/用户，AbortPolicy，停机等待 30s）、`TaskEventBus.java`、`TaskLease.java` | — |
| 任务表租约 / 取消 / 开始时间字段（归属实例、租约到期时刻、取消请求标志、开始时刻；幂等迁移） | 迁移 `20261209-agent-task-lease-cancel.sql`、`AgentTaskEntity.java`、`schema.sql` `ops_agent_task` 段 | — |
| 专职 Agent 统一契约（上下文、预算、证据、结果、错误、Worker 接口；结果统一走 AgentOutcome） | `agent/core/AgentContext.java`、`AgentBudget.java`、`AgentEvidence.java`、`AgentOutcome.java`、`AgentError.java`、`OpsWorker.java` | — |
| 四个只读能力域 Worker（SQL / 日志 / 指标 / 探针，包装底层取证服务，异常转缺口证据不中断） | `agent/worker/SqlLogWorker.java`、`LogAnalystWorker.java`、`MetricAnalystWorker.java`、`ProbeAnalystWorker.java`、`AbstractReadOnlyWorker.java` | — |
| 根因综合 Worker（只依据上下文证据归纳，服务端校验决策结构与证据引用后采纳，非法引用转人工） | `agent/worker/RootCauseWorker.java` | — |
| Supervisor 总控路由（模型选 Worker 与并行/串行策略，服务端白名单校验决策，非法标识丢弃、模型不可用兜底全量并行；汇聚证据重编号唯一） | `agent/supervisor/SupervisorAgent.java`、`SupervisorDecision.java`、`SupervisorRouter.java`、`SupervisorOutcome.java` | — |
| AiService 统一注册（总控 / 根因 / 诊断决策三个 Agent，上下文与聊天窗口隔离；替代旧两个 *AgentConfig） | `agent/config/AgentServiceConfig.java` | — |
| SQL 只读分析端点（确定性指纹聚合与慢 SQL 标记，不执行 SQL、不调模型，鉴权限流对齐日志端点） | `InspectionController` GET `/api/inspections/services/{serviceId}/sql-analysis/{sourceId}`（`service:read` + `diagnosis:trigger`，限流 10/60s） | — |
| 诊断 / 排障 / 巡检后台异步（提交即返回运行中快照，编排交通用线程池；身份与状态重新加载校验，成功落库、异常兜底 FAILED，终态经总线推送） | `automation/service/AgentTaskBackgroundRunner.java`、`TroubleshootService.java`、`AutonomousDiagnosisService.java`、`InspectionTaskService.java` | 抽屉提交后轮询终态，版本守卫与卸载清理定时器 |
| 任务详情 SSE 推送（首条快照 + 订阅流回查库组装快照，终态关流；单实例内存总线，多实例不跨实例推送，轮询降级兜底） | `AgentTaskController.events`（`GET /{taskId}/events`，`text/event-stream`，`service:read` + `diagnosis:read`） | `agent-tasks.js` `subscribeAgentTask`（fetch + ReadableStream 解析） |
| 排障任务租约归属与续期（建档写归属实例 / 租约到期时刻 / 开始时间，进入编排前续期；仅归属当前实例且执行中可续期） | `InspectionTaskPersistence.begin / renewLease`、`runtime/core/TaskLease.java`、`common/config/InstanceIdentity.java` | — |
| 排障任务超时扫描与启动兜底（租约过期 / 无租约的执行中任务标 UNKNOWN 转人工；未过期留给持有实例，单条异常隔离；启动回收遗留记录） | `automation/service/AgentTaskTimeoutTask.java`、`AgentTaskRecoveryRunner.java`、`InspectionTaskPersistence.markInterrupted` | — |
| 在途取消协同（置取消请求标志，后台步骤间隙复查落 CANCELED；已发出的模型 / 工具调用不保证撤销；终态不可取消） | `InspectionTaskPersistence.requestCancel / finalizeCanceled`、`AgentTaskBackgroundRunner` 取消复查分支、`AgentTaskController.cancel`（`POST /{taskId}/cancel`，`service:read` + `diagnosis:trigger`） | `agent-tasks.js` `cancelAgentTask` 封装 |

### 4k. 统一工具观察结构（2026-12-09 新增，P1.1）

> 边界：每条只读取证证据在统一载体上表达采集观察状态、来源、观测时间、错误码、脱敏正文、部分失败标记。采集观察状态归一为四态 AVAILABLE/PARTIAL/UNAVAILABLE/UNKNOWN；各域健康结论沿用既有枚举（探针/巡检 HEALTHY/ABNORMAL/INSUFFICIENT_EVIDENCE，服务检查 UP/DOWN/UNREACHABLE/UNKNOWN），载体层原样透传、不跨域归一。服务健康检查由 UP/DOWN 二分细分出 UNREACHABLE（连接不可达/超时）与 UNKNOWN（响应无法识别）。

| 能力 | 后端证据 | 前端证据 |
|---|---|---|
| 观察状态枚举与归一分类器（外层 status 归一；下钻 previous/current 窗口按最弱聚合；UNKNOWN 视为信息缺失不拉低；健康结论透传；原因码读取；POJO/Map/JsonNode 载荷统一经 JSON 树下钻） | `agent/core/ObservationStatus.java`、`agent/core/ObservationClassifier.java` | `diagnosis-format.js` `OBSERVATION_STATUSES` 字典、`observationStatusOf`（统一字段优先，内层 data.status 兜底映射） |
| 证据载体统一字段（status/errorCode/healthStatus + 来源/观测时间/脱敏正文；available/unavailable/partial 工厂与派生方法） | `agent/core/AgentEvidence.java`、`SupervisorRouter.reindex`、`diagnosis/AutonomousDiagnosisReport.Evidence`、`troubleshoot/TroubleshootReport.Evidence`、`DiagnosisLoop`/`EvidenceCollector` 证据填充 | `ServiceDiagnosisReport.vue`、`TroubleshootReportView.vue`、`AlertDetail.vue` 证据头部观察状态与错误码标签 |
| 服务健康检查四态细分（ResourceAccessException→UNREACHABLE；body 含 UP→UP、含 DOWN→DOWN、其余→UNKNOWN；其他异常→DOWN） | `ops/service/ServiceHealthChecker.java`、`schema.sql`/`seed.sql` 状态口径对齐 | 服务管理健康状态标签 |

### 4l. 多 Agent 协同缺口收口（2026-12-09 新增，P0-P2）

> 边界：中断只停止后续动作、不回滚已发生动作，不强杀线程或强制 interrupt 阻塞中的模型 / HTTP 调用；排障自动触发默认关闭；事件总线 Redis 跨实例为可选后端，默认仍为单实例内存；二次补取证最多一轮，规则选路只做粗粒度归并，细粒度判断仍以模型选路为准。

| 能力 | 后端证据 | 前端证据 |
|---|---|---|
| 在途中断句柄下沉（取证扇出、编排边界、模型综合前复查取消；取消后保留已采证据不落根因，编排器 / 循环 / 后台 Runner 三处边界协同） | `runtime/core/CancellationHandle.java`、`automation/troubleshoot/EvidenceCollector.java`、`TroubleshootOrchestrator.java`、`automation/diagnosis/DiagnosisLoop.java`、`automation/service/AgentTaskBackgroundRunner.java` | 复用既有取消态标签与非终态取消按钮 |
| 告警分级拉起排障（FIRING 先自动诊断；升级级别达门槛且开关开启、非维护窗口内再拉起排障；同服务在途诊断 / 排障均去重，归属以服务登记租户为准） | `alert/service/AlertEvaluator.java`、`alert/config/AlertAutoTriggerProperties.java`、`automation/troubleshoot/TroubleshootService.java`、`InspectionTaskPersistence.java`（`existsActiveTroubleshoot` / 四参 `beginTroubleshoot`） | 告警详情受控任务卡片复用既有展示 |
| 事件总线接口化与跨实例后端（抽 `AgentEventBus` 接口与本地订阅表抽象；内存 / Redis Pub/Sub 双实现按 `ops-agent.runtime.event-bus.type` 条件装配；任务 / 执行链路命名空间隔离，Redis 通道广播后转发本地订阅者，轮询降级兜底） | `runtime/core/AgentEventBus.java`、`AbstractEventBus.java`、`InMemoryEventBus.java`、`AbstractRedisEventBus.java`、`TaskEventBus.java`、`InMemoryTaskEventBus.java`、`RedisTaskEventBus.java`、`automation/execution/ExecutionEventBus.java`、`InMemoryExecutionEventBus.java`、`RedisExecutionEventBus.java`、`EventBusProperties.java` | SSE 订阅 / 轮询降级链路不变 |
| 证据充分性二次选路定向补取证（首轮汇聚后评估缺口，预算与取消状态允许时只补未产出可用证据的能力域一轮，已覆盖域不重复采集；总控闭环与排障编排两处落地，证据引用复核沿用既有校验） | `agent/supervisor/SupervisorRouter.java`（`gapWorkers` / `coveredWorkers` / 补轮预算闸门）、`automation/troubleshoot/TroubleshootOrchestrator.java`（`supplementGaps`） | 补证步骤并入既有步骤时间线展示 |
| 模型不可用分级降级与规则化选路（模型 → 规则关键词选路中间档 → 全量并行兜底；规则按指标名 / 异常线索关键词映射能力域；各级兜底在决策 reason 显式标注来源与失效原因） | `agent/supervisor/RuleBasedWorkerSelector.java`、`SupervisorRouter.java`（`ruleOrFallback` / `isUsableDecision`） | — |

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
| 服务诊断任务前后端契约 | 后端已有 `/api/agent-tasks` 接口、任务/步骤/证据持久化；前端已有 API 封装和抽屉；任务状态 / 类型 / 证据类型枚举前后端口径已对齐 | 需补充端到端联调记录：错误码、空证据/部分失败、超时与刷新恢复场景；权限数据范围边界待补测 |
| 日志取证与业务探针 | 后端控制器和配置存在；本地已用只读日志目录 + 不可达探针绑定 svc-order-db 闭环：日志 AVAILABLE/READ_COMPLETED，探针 PARTIAL/INSUFFICIENT_EVIDENCE/REQUEST_FAILED，指标窗口缺口 UNAVAILABLE；诊断与排障两条链路证据分层一致 | 测试环境仍需绑定真实业务只读日志目录与 GET 探针，复核真实部分失败、采样缺失与多实例场景展示 |
| 指标时间窗对比 | 后端有时间窗接口和原型展示 | 需覆盖基线缺失、当前窗口部分采样、采样延迟和不可用状态的前端表达 |
| 异步告警增强诊断 | 告警事件、快照、轻量 LLM 诊断记录存在；诊断 / 排障 / 巡检已改为后台异步，提交即返回运行中快照，后台线程池编排、事件总线推送 + SSE 端点，前端轮询终态；排障侧租约续期、超时扫描、启动兜底与在途取消协同已落地；告警 FIRING 自动按租户 + 服务登记解析并创建受控诊断任务移交后台，同服务已有执行中诊断任务时去重跳过，未登记服务不建任务；两条链路编排前回灌同服务近序终态结论证据；执行链路超时 / 租约 / 补偿已收敛到通用 runtime；告警详情按事件 ID 关联受控诊断任务，展示结论、步骤时间线、证据引用与证据不足原因 | 待补：慢模型不阻塞通知的端到端链路验证；受控任务与告警事件在真实中间件环境下的端到端跳转联调 |
| 知识 ES 投递监控 | 投影、任务、重试和墓碑机制存在 | 需补充积压、失败、404 删除、索引重建与权限投影延迟的运维看板/告警 |
| 通知渠道真实发送 | 邮件/Webhook 渠道与记录存在 | 本次未验证真实邮件投递、Webhook 鉴权、限流与重复通知；需测试环境验收 |
| 受控执行真实通道对接 | 执行状态机、编排、对账步骤与二次批准框架已落地；适配器为占位 | 需确认目标服务部署方式、jar 上传通道（API 直传或制品库）、回退版本存储位置；对接后补真实预检/对账/健康观测 |

## 三、未落地能力

以下能力在源码中没有完整实现证据，不应在 README 或对外介绍中写成现有功能：

- 多 Agent 排障的告警联动：告警 FIRING 已自动触发受控诊断任务（后台重取证闭环）；升级级别达门槛、开关开启且非维护窗口内可自动拉起排障（默认关闭，`ops-agent.alert.auto-troubleshoot.enabled=false`），同服务在途诊断 / 排障去重。观察窗复检、未通过自动补偿、补偿失败重试、任务租约超时与在途取消协同、执行详情 SSE 实时推送、事件总线 Redis 跨实例后端已落地；尚未做：在途外部动作的硬中断撤销、多实例并发一致性验证、Redis 总线在真实多实例环境下的联通验收。
- 版本化 ActionPlan/Runbook 草案、策略引擎、多人审批流；当前执行侧仅有单条建议准入 + dry-run 预览 + 二次批准。
- 真实部署、重启、回滚、配置变更等写操作通道；当前适配器为占位，不连接目标环境，不产生真实变更；任意 Shell、自由 URL 探测或凭据写入仍未开放。
- 持久化长工作流、任务中断后断点恢复、取消在途调用。
- MCP 外部工具生态接入、自动巡检计划编排、容量预测与变更风险评估。
- 生产级高可用、备份恢复、密钥轮换、多实例一致性验证；当前 Compose 仅面向本地开发。
- 第三方 OIDC/SSO/微信登录的完整联调；表结构与登录类型仅预留扩展位。
- 桌面化打包、跨端离线能力。

## 四、测试与质量现状

- 2026-12-09（多 Agent 协同缺口收口 P0-P2）：后端 `clean test` 全量 1392 用例，Failures 0 / Errors 0 / Skipped 0；前端 `npm test` 11 文件 93 用例全过、`npm run build` 通过（仅既有 chunk >500kB 警告）。本轮：在途中断句柄下沉取证扇出、编排边界与模型综合前复查，取消后保留已采证据不落根因；告警 FIRING 分级拉起排障（诊断优先、升级级别达门槛，开关默认关闭，维护窗口内跳过，在途诊断 / 排障去重）；事件总线抽象为接口，内存 / Redis Pub/Sub 双后端按配置条件装配，任务 / 执行链路命名空间隔离；总控闭环与排障编排首轮汇聚后按缺口定向补取证一轮，已覆盖能力域不重复采集；模型不可用三级降级——模型选路 → 规则关键词选路中间档 → 全量并行兜底，各级决策 reason 显式标注来源。新增后端单测覆盖：编排 / 循环 / Runner 取消不落结论、分级触发门槛（达标 / 级别不足 / 开关关闭）、Redis 总线广播与本地转发、补轮只补缺口域、预算不足跳过补轮、规则关键词映射与规则降级链路。待测试环境：Redis 总线真实多实例联通、真实模型选路与规则命中口径复核、告警分级排障在真实告警事件下的端到端跳转。
- 2026-12-09（P1.1 统一工具观察结构）：后端 `clean test` 全量 1371 用例，Failures 0 / Errors 0 / Skipped 0；前端 `npm test` 11 文件 89 用例全过、`npm run build` 通过（仅既有 chunk >500kB 警告）。本轮：新增 `ObservationStatus` 四态枚举与 `ObservationClassifier`（外层状态归一、多窗口最弱聚合、UNKNOWN 不拉低、健康结论透传、原因码读取；POJO/Map/JsonNode 统一经 JSON 树下钻）；`AgentEvidence` record 增 status/errorCode/healthStatus 字段与 available/unavailable/partial 工厂；诊断报告、排障报告证据同步三字段，失败证据落 errorCode；服务健康检查细分 UNREACHABLE/UNKNOWN，MySQL schema/seed、知识库与原型演示标签口径对齐；前端证据头部展示观察状态与错误码标签，`observationStatusOf` 纯函数覆盖统一字段优先、内层兜底、未知回退。联调收口：本地真实环境拉起 MySQL/ES/后端/前端，诊断与排障任务端到端跑通，诊断报告基线巡检证据 AVAILABLE、指标窗口缺口归 UNAVAILABLE，排障报告不可用证据带 `TOOL_EXECUTION_FAILED` 错误码标签；修复分类器对 POJO 指标窗口下钻失败（误判 UNKNOWN）的问题并补单测；UNREACHABLE 连接不可达分支已补 SocketException 包装用例。待测试环境：探针/巡检/指标/日志真实绑定源部分失败展示、告警详情在真实告警事件下的渲染（本地种子无告警规则与事件，标签复用同源组件与单测）。
- 2026-12-09（取证并行上下文传播修复 + 证据标签可读化）：后端 `clean test` 全量 1371 用例，Failures 0 / Errors 0 / Skipped 0；前端 `npm test` 11 文件 93 用例全过、`npm run build` 通过（仅既有 chunk >500kB 警告）。根因：排障取证在共享虚拟线程执行器 `forensicVirtualExecutor` 并行扇出，虚拟线程不继承 ThreadLocal，提交线程的租户 / 部门 / 用户上下文未随任务传播，取证服务 `requireVisibleService` 在子线程读到空身份抛 TENANT_REQUIRED，被采集器统一兜底为 `TOOL_EXECUTION_FAILED`，导致日志 / 探针 / 指标证据全部误报工具失败。修复：`EvidenceCollector` 提交取证任务前捕获 `RbacContextSnapshot`，子线程恢复身份上下文后再鉴权与采集；取证异常记录真实异常类型到日志，缺口证据仍落 `TOOL_EXECUTION_FAILED`。前端：`diagnosis-format.js` 补原因码 / 健康结论可读字典与 `reasonLabel` 纯函数，诊断 / 排障报告证据头展示健康结论标签与可读原因码（未知码原样保留）。本地联调闭环：绑定 svc-order-db 本地日志目录与不可达探针，诊断与排障两条链路证据分层一致——日志 AVAILABLE/READ_COMPLETED，探针 PARTIAL/INSUFFICIENT_EVIDENCE/REQUEST_FAILED，指标窗口缺口 UNAVAILABLE。待测试环境：真实业务日志目录 / GET 探针绑定源的部分失败与采样缺失展示。
- 2026-12-09（RBAC 只读权限分级修复：通知 / 值班 / 维护窗口列表误报 403）：后端 `clean test` 全量 1371 用例，Failures 0 / Errors 0 / Skipped 0；前端 `npm test` 11 文件 90 用例全过、`npm run build` 通过（仅既有 chunk >500kB 警告）。本轮无新增测试用例。根因：告警详情拉通知发送记录时，通知记录 / 渠道列表被类级 `notification:manage` 管理权限拦截，非管理角色误报 403 并弹阻断性“权限不足”；同构缺陷为值班人列表、维护窗口列表被类级 `oncall:manage` / `maintenance:manage` 拦截。修复：通知模块细分只读点 `notification:read`（发送记录只读）；渠道配置含敏感凭据且响应未脱敏，渠道列表与创建 / 更新 / 启停 / 删除 / 测试发送均限 `notification:manage`；值班人、维护窗口列表放宽到 `service:read`，增删改仍需 `oncall:manage` / `maintenance:manage`；种子 `seed.sql`（MySQL / PG）补 `notification:read` 权限点并向五个有 `alert:read` 的角色授权，本地既有库由 `data/seed-rbac-notification-read.sql` 幂等补齐。分级复验：五角色 × 20 只读接口矩阵，通知记录、值班人、维护窗口列表五角色均 200；渠道列表仅 `notification:manage` 角色可访问；其余 403 为设计边界（平台 / 租户 / 部门 / 角色隔离，如平台管理员不读部门树、非租户管理员不读租户列表）。前端告警详情通知记录加载保留 try-catch 空降级兜底。
- 2026-12-09（P0 二次收口：文档脚本口径对齐 / 限流默认值修复 / 验收记录固化）：后端 `clean test` 全量 1349 用例，Failures 0 / Errors 0 / Skipped 0；前端 `npm test` 10 文件 83 用例全过、`npm run build` 通过（仅既有 chunk >500kB 警告）。本轮无新增测试用例。文档侧：修正 README 过时边界定位（本机部署/回退、建议审核、多 Agent 并行取证已落地）、技术栈 ES 适配器措辞、项目结构补齐 agent/runtime/exception 包与 init-scripts 目录树、测试段基线口径；AGENT.MD 移除已失效的迁移文档链接、POC/profile 描述去重、清理过时的 `spring.ai.*` 兼容分句；plan README 边界描述同步。脚本侧：`.env.example` 补全聊天/Embedding/精排/密钥/SMTP/CORS/限流/日志占位变量并与 `application.yml` 占位符逐一核对；ES 模板读写别名、向量维度 1024、standard 分词器与配置一致。配置侧：限流 `rate-limit.type` 默认值由 `redis` 对齐为唯一实现 `bucket4j`，修复默认配置下无 `RateLimiter` bean 的隐患；`redis` 分布式类型仅为预留，尚无对应实现。异常场景核实：未授权、跨租户/部门不可见、知识删除后不可检索、ES/模型不可用降级、工具超时/部分失败、任务旧令牌回写六类场景现有服务层/契约层测试覆盖到位，未补重复单测；Controller 端到端 401/403 集成断言、真实中间件联通、多实例并发一致性列入验收记录待办。新增 `docs/plan/acceptance-checklist.md` 最小验收记录（本地回归命令、*IT 启用方式、已知限制与验收门对照）。
- 2026-12-09（P0 口径收口：Spring AI 残留清理 / 状态类型枚举对齐 / schema-seed 一致性核对）：后端 `clean test` 全量 1349 用例，Failures 0 / Errors 0 / Skipped 0；前端 `npm test` 10 文件 83 用例全过、`npm run build` 通过（仅既有 chunk >500kB 警告）。本轮无新增测试用例，仅做口径清理与字典 / 注释补齐：删除空目录 `ai/adapter/springai/`（pom 无 spring-ai 依赖、主代码无 `org.springframework.ai` 引用）；前端 `diagnosis-format.js` 任务状态字典补齐 `CANCELED` / `UNKNOWN`，与后端 `TaskStatus` 全集 PENDING/RUNNING/SUCCEEDED/FAILED/CANCELED/NEEDS_MANUAL/UNKNOWN 对齐，任务类型 INSPECTION/DIAGNOSIS/TROUBLESHOOT、证据类型 INSPECTION_REPORT/DIAGNOSIS_REPORT/TROUBLESHOOT_REPORT 前后端一致；`init-scripts/mysql/schema.sql` 任务类型 / 状态 / 证据类型三处过时注释更新为完整枚举；seed 权限码逐一对照后端 `@PreAuthorize` / `SecurityUtils.hasPermission` 全集，后端用到的权限码均被 seed 覆盖，演示服务数据字段与表结构对齐。根目录 `init-scripts/schema.sql`、`seed.sql` 为 PostgreSQL 16 + pgvector 遗留脚本，仅由 Compose `legacy` profile 挂载，默认 MySQL 初始化只使用 `init-scripts/mysql/`，未被应用数据源读取。
- 2026-12-09（M2.10 排障链路接入 Supervisor 总控 / 取证线程池治理）：后端全量回归 1349 用例，Failures 0 / Errors 0 / Skipped 0；前端 `npm test` 10 文件 83 用例全过、`npm run build` 通过（仅既有 chunk >500kB 警告）。排障编排改为先由 Supervisor 按基线事实选能力域，决策经服务端校验归一化，模型不可用或空选路兜底全量；取证仍按绑定源 / 白名单指标逐个并行以保留多源多指标维度，根因综合仍走既有 RootCauseAgent 以保留定位、置信度、建议、证据链与限制等完整结构化决策，前端展示契约不破。取证并行执行器由方法内 `newFixedThreadPool` 加 `shutdownNow` 改为注入 Spring 管理的共享虚拟线程执行器 `forensicVirtualExecutor`，信号量并发上限 8，对齐下游有界连接，不再与主任务平台池嵌套争抢。新增后端单测覆盖：编排器总控选路过滤 / 选路异常降级全量、采集器全量并行 / 失败工具转缺口证据 / 选中能力域过滤。诊断链路 DiagnosisLoop 尚未接 Supervisor；执行链路 Writer / Runner / 超时 / 补偿收敛到通用 runtime、ReAct 循环归位、两条链路证据回灌闭环仍属后续项。
- 2026-12-09（M2.12 告警-诊断关联前端展示）：后端 `clean test` 全量 1361 用例，Failures 0 / Errors 0 / Skipped 0；前端 `npm test` 10 文件 85 用例全过、`npm run build` 通过（仅既有 chunk >500kB 警告）。本轮：任务表增 `alert_event_id` 来源告警事件关联列，建档时透传；任务详情投影带出事件 ID；新增按告警事件查询可见受控诊断任务接口（`GET /api/agent-tasks/by-alert/{alertEventId}`），按可见范围 + 诊断类型过滤；告警详情新增受控诊断任务卡片，展示状态 / 结论 / 局限与不足原因 / 停止原因 / 置信度 / 人工建议，以及步骤时间线（状态、起止时间、失败码）与步骤级证据引用。原型 `docs/prototype/alert-diagnosis.html` 覆盖证据充分 / 证据不足转人工 / 诊断中 / 无受控任务四态。待补：真实中间件环境下端到端跳转联调、慢模型通知不阻塞验证。
- 2026-12-09（M2.11 第二层架构收敛：诊断接 Supervisor / 执行链路归位 runtime / 证据回灌 / 告警自动诊断）：后端 `clean test` 全量 1359 用例，Failures 0 / Errors 0 / Skipped 0；前端 `npm test` 10 文件 83 用例全过、`npm run build` 通过（仅既有 chunk >500kB 警告）。本轮收敛：诊断 `DiagnosisLoop` 注入 SupervisorRouter 按总控选路过滤工具目录，选路异常 / 空选路降级全量目录；诊断与排障编排间隙经通用 `TaskLeaseRenewal` 回调续期租约，续期失败转人工（`LEASE_LOST`）；编排前回灌同服务近序终态任务结论证据（诊断取 summary、排障取 rootCause、巡检取 status，截断 500 字符），逐工具步骤证据落 `ops_agent_evidence` 并在任务详情透传步骤级数据；执行链路租约存活 / 有效期判定、到期时刻计算复用通用 `TaskLease`，抽出 `runtime/core/InMemoryEventBus` 复用实现并与任务链路各自独立订阅表，删除执行侧重复的 `LeaseProperties`（配置统一到 `ops-agent.runtime.lease.*`）；告警 FIRING 在快照环节后创建受控诊断任务移交后台，同服务活跃诊断任务去重、未登记服务跳过。新增后端单测覆盖：Supervisor 选路过滤 / 异常降级全量、间隙续期失败停止、前序结论证据提取与步骤证据落库、活跃诊断任务去重、告警触发建任务 / 未登记跳过 / 重复活跃跳过。执行专有状态机（ExecutionStatus）保持独立，未合并；受控诊断任务与告警事件的前端跳转关联、慢模型通知不阻塞的端到端验证仍属后续项。
- 2026-12-09（M2.9 排障侧租约 / 超时扫描 / 取消协同）：后端全量回归 1344 用例，Failures 0 / Errors 0 / Skipped 0；前端 `npm test` 10 文件 83 用例全过、`npm run build` 通过（仅既有 chunk >500kB 警告）。新增后端单测覆盖：排障任务租约续期条件、超时扫描只兜底过期 / 非存活持有记录、启动兜底回收遗留执行中任务、在途请求取消后协同停止不落成功结论。执行链路 Writer / Runner / 超时 / 补偿收敛到通用 runtime、多轮编排间隙续期、多实例跨实例推送、两条链路证据回灌闭环仍属后续项。
- 2026-12-09（M2.8 多 Agent 契约化 / Supervisor / 诊断排障异步化）：后端全量回归 1336 用例，Failures 0 / Errors 0 / Skipped 0；前端 `npm test` 10 文件 83 用例全过、`npm run build` 通过（仅既有 chunk >500kB 警告）。新增后端单测覆盖：四个取证 Worker 成功包装与失败降级、根因综合 Worker 决策校验 / 非法证据引用 / 模型不可用、Supervisor 路由选路 / 非法标识归一化 / 模型异常兜底 / 证据重编号、后台 Runner 成功落库 / 失败兜底 / 归属漂移不写旧租户。Supervisor 已就绪并由单测覆盖，但场景编排当前仍走既有 Orchestrator / DiagnosisLoop；执行链路收敛到通用 runtime、后台任务超时扫描与租约续期、ReAct 循环归位、两条链路证据回灌闭环本轮未接入，属后续项。
- 2026-12-09（M2.7 SSE 实时推送与告警部门归并）：后端全量回归 1324 用例，Failures 0 / Errors 0 / Skipped 0；前端 `npm test` 10 文件 83 用例全过、`npm run build` 通过（仅既有 chunk >500kB 警告）。内存事件总线、状态迁移 / 步骤落库信号推送、SSE 端点首快照 + 订阅流回查库、评估器同名服务与全局规则按部门归并由后端单测覆盖；订阅解析（多条快照、非 2xx 报错）由前端单测覆盖。总线为单实例内存实现，多实例跨实例推送与完整 SSE 端到端联通本轮未验证；前端轮询作为 SSE 失败降级保留。
- 2026-12-09（M2.6 租约超时与取消归属）：后端全量回归 1324 用例，Failures 0 / Errors 0 / Skipped 0；前端复用既有取消态展示，`npm test` 9 文件 81 用例基线保持。抢占租约与实例归属、租约超时扫描兜底、启动兜底归属判定、取消请求协同停止与状态机取消迁移由后端单测覆盖。真实多实例并发与在途外部动作硬中断本轮未验证（单实例环境、适配器内部动作不可强撤销）。
- 2026-12-09（M2.5 补偿自动触发与重试）：后端全量回归 1313 用例，Failures 0 / Errors 0 / Skipped 0；前端复用既有补偿中展示，`npm test` 9 文件 81 用例基线保持、`npm run build` 通过。观察窗未通过的重新部署自动进补偿、补偿失败固定间隔重试（默认 3 次尝试）达上限落失败、重试步骤幂等更新、任务提交拒绝兜底由后端单测覆盖。完整补偿真实闭环本轮未跑（探针 jar 制品缺失、本机无可用变更前快照），补偿回退动作复用已验收的本机回退适配器链路。
- 2026-12-09（M2.4 观察窗定时复检）：后端全量回归 1311 用例，Failures 0 / Errors 0 / Skipped 0；前端 `npm test` 9 文件 81 用例全过、`npm run build` 通过（仅既有 chunk >500kB 警告）。入窗 / 终态条件回写、评估器三分支（健康且无告警通过 / 健康不可用 / 有 FIRING 告警 / 目标缺失）、定时任务到点通过 / 未通过 / 单条异常隔离、状态机迁移合法性由后端单测覆盖。完整观察窗真实闭环本轮未跑（探针 jar 制品上轮已清理、本机无可用变更前快照），健康复检复用已验收的本机健康端点链路。
- 2026-12-08（M2.3 补偿链路真实化）：后端全量回归 1299 用例，Failures 0 / Errors 0 / Skipped 0；前端 `npm test` 9 文件 81 用例全过、`npm run build` 通过。补偿准入（非失败拒绝、回退类失败不可补偿）、抢占派发、补偿编排两步、终态回写与异常兜底由后端单测覆盖；完整 COMPENSATED 真实闭环本轮未跑（探针 jar 制品上轮已清理、本机无可用变更前快照），补偿回退动作复用已验收的本机回退适配器链路。
- 2026-12-08（M2.2 执行异步化）：后端全量回归 1288 用例，Failures 0 / Errors 0 / Skipped 0；前端 `npm test` 9 文件 81 用例全过、`npm run build` 通过。本机真实环境复核：
  - 触发接口在条件抢占后约 145ms 返回 `EXECUTING`，不再被停进程 / 备份 / 替换 / 拉起 / 健康轮询等外部动作阻塞；编排由 `exec-run-*` 后台线程执行并回写终态。
  - 后台任务未预期异常被兜底落 `FAILED`（错误码 `EXECUTION_RUNTIME_ERROR`），记录不悬挂；线程池拒绝时抢占记录回滚 `APPROVED`。
  - 重启兜底：遗留 `EXECUTING/VERIFYING` 记录在应用启动时被扫描并标记 `UNKNOWN`（`EXECUTION_INTERRUPTED`），日志记录兜底条数。
  - 说明：本次复核复用了上轮 E2E 的 ROLLBACK 记录，其历史步骤残留触发步骤号唯一键冲突，属复用旧记录的脏数据场景；新建记录流程步骤为空，不受影响。成功部署链路仍以上一轮 M2.1 三闭环为准。
- 2026-12-08（M2.1 本机通道 E2E 验收）：后端全量回归 166 个测试类、1276 用例，Failures 0 / Errors 0 / Skipped 0；前端 `npm test` 9 文件 81 用例全过。本机真实环境三链路闭环观察：
  - REDEPLOY 基线 v1.0.0：建记录 → 上传探针 jar → dry-run `LOCAL_PRECHECK_PASSED` → 二次批准 → 执行 `LOCAL_DEPLOY_DONE` → 对账 `LOCAL_VERIFY_PASSED`，探针健康 UP、根路径版本 1.0.0，运行 jar / PID 文件就位。
  - REDEPLOY 升级 v2.0.0：停旧进程树 → 备份 v1 快照进 `backups/<svc>/` → 替换 v2 → 拉起 → 对账通过，探针版本 2.0.0 UP，旧进程退出无孤儿。
  - ROLLBACK 回退：dry-run 识别历史快照 → 批准 → 从快照恢复 → 对账 `LOCAL_ROLLBACK_VERIFY_PASSED`，探针回到 1.0.0 UP，回退前当前包再备份一份。
  - 本轮修复两处本机部署真实缺陷：① `LocalProcessOperator.stop()` 仅杀启动器父进程、未递归终止 JVM 子进程树，改为先后代后根逐个 `destroyForcibly` 并等待退出；② 进程退出后 Windows 文件句柄/锁释放有延迟，紧接着 `Files.move` 覆盖运行 jar 抛 `AccessDeniedException`，`replaceJar` 对占用类异常做有限次退避重试（5 次、300ms），并在适配器日志保留完整异常堆栈、业务异常保留根因链。
- 2026-12-07（M2 骨架交付时）：后端执行服务 8 用例、编排器 3 用例通过；后端全量回归 165 个测试类 Failures 0 / Errors 0；前端 `npm run build` 通过、`npm test` 81/81 通过。
- 2026-12-07（M1 交付时）：后端专项测试通过——SQL 分析器 4 用例、排障编排器 6 用例、建议服务 4 用例；前端 `npm run build` 通过、`npm test` 81/81 通过（含 ServiceDiagnosisDrawer 11 个既有行为合同用例）。
- 2026-12-07 修复两处预先存在的测试基线问题（均与 M1 无关，属历史遗留）：
  - `AiProviderConfigurationTest`：提交 `045d9c9` 引入 `ConversationQueryRewriter` 后测试夹具未同步注册该 mock bean，已补注册修复。
  - `RecursiveBoundarySplitterTest`：提交 `c4fed67` 有意改为"中文句终标点直接断开"但测试断言未同步，已按实现意图更新断言。
- 尚未执行真实中间件集成验收：MySQL/ES/Redis 全链路、排障接口真实模型调用、审核面板端到端联调待测试环境执行。
- 需要重点补测：权限数据范围边界、知识删除/不可见、ES 故障重试、告警静默/维护窗口、任务状态并发与旧令牌隔离。
