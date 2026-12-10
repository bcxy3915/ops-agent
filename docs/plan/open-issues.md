# 待复核问题

下列事项中，本地后端/前端回归已运行（见验收记录）；标注为待核对/待验收的条目尚未连接真实中间件或外部模型验证，后续开发前应逐项确认并更新文档。

## 1. 技术栈与配置口径

| 问题 | 当前观察 | 复核动作 |
|---|---|---|
| AI 框架 | `pom.xml` 与 `application.yml` 使用 LangChain4j 1.23.0；已决定不引入 Spring AI，空目录 `ai/adapter/springai/` 已于 2026-12-09 删除，主代码无 `org.springframework.ai` 引用、pom 无 spring-ai 依赖 | 已收口；后续新增适配只走 LangChain4j 目录 |
| 业务数据库 | 当前默认 `application.yml` 指向 MySQL 8.4 `localhost:23306/opsdb`；根目录旧 `schema.sql` 是 PostgreSQL 16 + pgvector 结构，Compose 中 PG 为 `legacy` profile，默认不启动、不挂载到 MySQL 初始化 | 已确认全新环境初始化只使用 `init-scripts/mysql/`；根 PG 脚本为 legacy 遗留保留，待后续评估是否归档 |
| 检索存储 | ES 8.19.6 用于向量/BM25 投影；自研 ES 网关与向量适配器（复用 LangChain4j 模型类型） | 待核对：实际检索调用链、ACL 过滤位置、MySQL 复核逻辑和临时 embedding 载荷清理 |
| 精排配置 | 默认 `rerank.enabled=true`，provider 为 `xinference`，模型 `ops-bge-reranker`；阈值配置为 0.15 | 用真实问题集校准阈值；确认精排服务不可用时的降级和超时表现 |
| 限流存储 | 默认 Bucket4j 单机桶（Caffeine 缓存桶）；`rate-limit.type=redis` 装配 Redis Lua 令牌桶（`RedisRateLimiter`），多实例共享额度 | 待补：Redis 不可用时回退单机桶的降级策略；当前 Redis 故障按 503 抛出，不自动回退 |

## 2. 任务诊断前后端契约

| 问题 | 当前观察 | 复核动作 |
|---|---|---|
| 接口归属 | 后端 `AgentTaskController` 位于 `/api/agent-tasks`，前端 `agent-tasks.js` 使用相对路径 `/agent-tasks` | 确认 Axios baseURL 与后端 `/api` 前缀拼接一致，无双重前缀或缺前缀 |
| 任务状态 | 后端 `TaskStatus` 全集 PENDING/RUNNING/SUCCEEDED/FAILED/CANCELED/NEEDS_MANUAL/UNKNOWN；前端 `diagnosis-format.js` 字典已补齐 CANCELED/UNKNOWN，终态集合与后端一致 | 已对齐；后续若新增状态须同步后端枚举、前端字典与 schema 注释 |
| 任务类型 | 后端枚举 INSPECTION/DIAGNOSIS/TROUBLESHOOT，证据类型 INSPECTION_REPORT/DIAGNOSIS_REPORT/TROUBLESHOOT_REPORT；MySQL schema 三处注释已更新为完整枚举，前端标签映射一致 | 已对齐；列表筛选与 DTO 字段端到端联调记录待补 |
| 证据字段 | 证据表保存结构化脱敏 JSON；证据载体已统一 status（AVAILABLE/PARTIAL/UNAVAILABLE/UNKNOWN）、errorCode、healthStatus 三字段，部分失败归一为 PARTIAL，缺口证据 UNAVAILABLE 并落 errorCode；前端抽屉按步骤展示证据引用、观察状态、健康结论与可读原因码标签。本地闭环已核验诊断 / 排障两条链路：日志 AVAILABLE/READ_COMPLETED，探针 PARTIAL/INSUFFICIENT_EVIDENCE/REQUEST_FAILED，指标窗口缺口 UNAVAILABLE，基线巡检 AVAILABLE；取证并行上下文已随快照传播到虚拟线程子线程 | 待测试环境核对：真实业务日志目录 / GET 探针 / 指标 / 巡检绑定源在部分失败、日志不可用、采样缺失场景下的字段结构与前端展示；告警详情在真实告警事件下的渲染（本地种子无告警规则与事件） |
| 取消/刷新 | 诊断 / 排障 / 巡检已改为后台异步：提交返回运行中快照，后台线程池编排，事件总线推送 + SSE 端点，前端轮询终态；排障侧已落地租约归属与续期、租约超时扫描兜底、启动兜底回收、在途取消请求协同停止；排障 / 诊断编排均接 Supervisor 能力域选路，取证并行扇出走共享虚拟线程执行器加并发上限；多轮编排间隙续期、同服务近序终态结论证据回灌已落地；告警 FIRING 自动创建受控诊断任务并去重移交后台，升级级别达门槛可分级拉起排障（默认关闭）；告警详情按事件 ID 关联受控任务，展示结论、步骤时间线、证据引用与不足原因 | 待补：在途模型 / 工具调用的硬中断撤销与"不可撤销"提示；事件总线已抽象接口并提供内存 / Redis Pub/Sub 双后端，Redis 跨实例推送待真实多实例联通验收；受控任务与告警事件在真实中间件环境的端到端跳转联调 |

## 2b. 受控执行对接待确认（M2）

> 2026-12-08 更新：本机部署（LOCAL）通道已在本机真实环境端到端跑通，下表「本机」列已验证；容器化（CONTAINER）、云主机（CLOUD）仍待单独立项。

| 问题 | 本机通道现状（已验证） | 待确认 / 待立项 |
|---|---|---|
| 目标服务部署方式 | 本机主机 jar 进程，PID 文件管理，目标参数来自服务端白名单配置 | 容器/集群副本数与实例清单来源；云主机 IP、SSH 登录方式 |
| jar 上传通道 | API 直传落制品目录（按执行记录分组），SHA-256 登记、文件名白名单、防穿越 | 制品库 / 镜像仓库对接；镜像 tag 版本快照策略 |
| 回退版本存储 | 服务器本地 `backups/<serviceId>/` 时间戳快照，回退前再备份当前包，targetVersion 前缀匹配 | 快照跨环境可追溯、保留最近 N 份策略、快照清理规则 |
| 观察窗与补偿 | 观察窗定时复检已落地：到点复检健康端点与窗口内 FIRING 告警，通过落 SUCCEEDED；未通过的重新部署自动进补偿，补偿失败固定间隔重试（默认 3 次尝试）达上限落 FAILED 转人工；告警同名服务计入，全局规则（service 为空）按执行记录部门快照归并到同部门服务的观察窗 | 跨服务非空告警口径细化；全局规则跨部门 / 跨服务归并；在途外部动作硬中断撤销、多实例并发一致性验证（P4） |
| 执行执行模型 | 已异步化（2026-12-08 M2.2）：专用线程池后台编排、接口抢占后返回执行中、后台异常兜底 FAILED；M2.6 落地任务租约超时、在途取消协同与实例归属——抢占写租约、超时扫描与启动兜底只兜底过期记录、在途取消步骤间隙落 CANCELED；M2.7 落地执行详情 SSE 实时推送（总线接口化 + 内存 / Redis 双后端，订阅流终态关流，轮询降级兜底） | 在途外部动作硬中断撤销、多实例并发一致性验证；Redis 总线跨实例推送待真实多实例联通验收 |

## 3. 数据脚本与初始化

- 已核对 `init-scripts/mysql/schema.sql` 包含 `ops_agent_task`、`ops_agent_step`、`ops_agent_evidence`、`ops_agent_recommendation`、`ops_agent_execution`、`ops_agent_execution_step` 各表；迁移脚本仅用于已有环境补齐。
- 已核对 `init-scripts/mysql/seed.sql`：后端用到的权限码（tenant/dept/user/knowledge/service/alert/diagnosis/recommendation/execution/notification/maintenance/oncall/audit 各子项）均被 seed 覆盖；通知模块细分只读点 `notification:read`（发送记录只读），渠道配置含敏感凭据，列表与增删改、测试发送均限 `notification:manage`；演示服务数据字段与表结构对齐。seed 含 `tenant:config` 但后端未直接使用，保留无害。
- 已核对：ES 索引模板 / 读写别名 / 向量维度（1024）/ 分词器（standard）与 `application.yml` embedding、vector-store 配置一致；`ES_READ_INDEX` / `ES_WRITE_INDEX` 与模板别名对应。
- 已确认根目录 `init-scripts/schema.sql`、`init-scripts/seed.sql` 为 legacy PG 遗留；MySQL Compose 只挂载 `init-scripts/mysql/`，根 PG 脚本未被 MySQL 初始化或应用数据源引用。该 legacy 脚本的服务状态枚举已一并对齐为 UP/DOWN/UNREACHABLE/UNKNOWN；其余 PG + pgvector 结构仍待后续评估是否归档。
- 已核对：`.env.example` 变量与 `application.yml` 占位符、Compose 环境变量命名一致；应用不会自动读取 Compose `.env`。

## 4. 前端页面与权限

- 路由中 `/admin/roles` 标记 `platformOnly`，其他页面使用 `meta.permission`；需核对后端权限码是否全部存在于权限表/种子数据。
- 前端诊断抽屉对接的服务 ID、任务 ID、最近任务列表与后端 DTO 字段名是否一致。
- 通知渠道、告警规则、值班、维护窗口等页面的表单字段是否覆盖后端请求 DTO。
- 知识库审核、案例、版本、命中日志和质量统计页面是否存在只读/无权限状态展示。

## 5. 测试与验收缺口

2026-12-09 已运行本地回归：后端 `clean test` 全量 1392 用例，Failures 0 / Errors 0 / Skipped 0；前端 `npm test` 11 文件 93 用例全过、`npm run build` 通过（仅既有 chunk >500kB 警告）。完整命令、*IT 启用方式与已知限制见 [最小验收记录](./acceptance-checklist.md)。

以下事项仍未通过真实中间件或外部模型验收，不能用本地 Mock 结果替代端到端结论：

- 后端集成测试与覆盖率（当前记录用例数，未统计覆盖率）；前端覆盖率。
- 真实 MySQL/ES/Redis 全链路联通与故障重试；真实模型、精排、邮件/Webhook 投递。
- 多实例并发一致性、在途外部动作硬中断撤销、Controller 端到端 401/403 集成断言（详见验收记录第 3 节）。

真实存储 / 外部模型测试需要中间件和密钥就绪，不能用本地 Mock 结果替代端到端验收。

## 6. 文档历史归档原则

- 早期 P0/P1/P2 交互规格、旧版 v2/v3/v4 架构评估、抽检导出和过程性验收记录不删除原件，但从 `docs` 主目录移到 `.archive/docs-20261207/`，避免与当前设计混淆。
- 若后续发现归档文档中仍有未吸收的约束，应回写到 `architecture/`、`flows/` 或 `plan/` 对应文档，而不是恢复旧目录结构。
