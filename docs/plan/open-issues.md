# 待复核问题

下列事项在本次文档整理中未通过运行测试或连接中间件验证；后续开发前应逐项确认并更新文档。

## 1. 技术栈与配置口径

| 问题 | 当前观察 | 复核动作 |
|---|---|---|
| AI 框架 | `pom.xml` 与 `application.yml` 使用 LangChain4j 1.23.0；已决定不引入 / 不考虑 Spring AI，`ai/adapter/springai/` 旧适配目录尚未清理 | 后续清理残留 Spring AI 适配代码与依赖，确认无引用后删除过时框架描述 |
| 业务数据库 | 当前默认 `application.yml` 指向 MySQL 8.4 `localhost:23306/opsdb`；根目录旧 `schema.sql` 是 PostgreSQL 结构，Compose 中 PG 为 `legacy` profile | 确认全新环境初始化只使用 `init-scripts/mysql/`；核对根目录 PG SQL 是否还需保留 |
| 检索存储 | ES 8.19.6 用于向量/BM25 投影；存在自定义 ES 网关与 LangChain4j ES 适配器代码 | 核对实际检索调用链、ACL 过滤位置、MySQL 复核逻辑和临时 embedding 载荷清理 |
| 精排配置 | 默认 `rerank.enabled=true`，provider 为 `xinference`，模型 `ops-bge-reranker`；旧文档阈值示例为 0.1，当前配置为 0.15 | 用真实问题集校准阈值；确认精排服务不可用时的降级和超时表现 |
| 限流存储 | `rate-limit.type` 默认 `redis`；pom 同时包含 Bucket4j 本地桶与 Caffeine | 确认多实例与单实例开发模式、Redis 不可用时是否降级或失败 |

## 2. 任务诊断前后端契约

| 问题 | 当前观察 | 复核动作 |
|---|---|---|
| 接口归属 | 后端 `AgentTaskController` 位于 `/api/agent-tasks`，前端 `agent-tasks.js` 使用相对路径 `/agent-tasks` | 确认 Axios baseURL 与后端 `/api` 前缀拼接一致，无双重前缀或缺前缀 |
| 任务状态 | SQL 注释列出 `RUNNING/SUCCEEDED/FAILED`；代码中还存在 `NEEDS_MANUAL`；原型包含“结果待确认/执行中” | 统一状态枚举、前端展示映射、空结果与错误码定义 |
| 任务类型 | 迁移脚本注释写 `INSPECTION`，代码包含 `DIAGNOSIS` 与巡检两类任务 | 确认 DTO、列表筛选、前端标签和 SQL 注释一致 |
| 证据字段 | 证据表保存结构化脱敏 JSON；前端抽屉按步骤展示证据引用 | 核对证据类型、缺失证据、部分失败、日志不可用等场景的字段结构 |
| 取消/刷新 | 诊断 / 排障 / 巡检已改为后台异步：提交返回运行中快照，后台线程池编排，事件总线推送 + SSE 端点，前端轮询终态；排障侧已落地租约归属与续期、租约超时扫描兜底、启动兜底回收、在途取消请求协同停止；排障编排已接 Supervisor 能力域选路，取证并行扇出走共享虚拟线程执行器加并发上限 | 待补：诊断 DiagnosisLoop 接 Supervisor 派单；长多轮编排的步骤间隙续期；在途模型 / 工具调用的硬中断撤销与"不可撤销"提示；多实例跨实例推送（当前总线为单实例内存实现）；执行链路超时 / 租约 / 补偿收敛到通用 runtime |

## 2b. 受控执行对接待确认（M2）

> 2026-12-08 更新：本机部署（LOCAL）通道已在本机真实环境端到端跑通，下表「本机」列已验证；容器化（CONTAINER）、云主机（CLOUD）仍待单独立项。

| 问题 | 本机通道现状（已验证） | 待确认 / 待立项 |
|---|---|---|
| 目标服务部署方式 | 本机主机 jar 进程，PID 文件管理，目标参数来自服务端白名单配置 | 容器/集群副本数与实例清单来源；云主机 IP、SSH 登录方式 |
| jar 上传通道 | API 直传落制品目录（按执行记录分组），SHA-256 登记、文件名白名单、防穿越 | 制品库 / 镜像仓库对接；镜像 tag 版本快照策略 |
| 回退版本存储 | 服务器本地 `backups/<serviceId>/` 时间戳快照，回退前再备份当前包，targetVersion 前缀匹配 | 快照跨环境可追溯、保留最近 N 份策略、快照清理规则 |
| 观察窗与补偿 | 观察窗定时复检已落地：到点复检健康端点与窗口内 FIRING 告警，通过落 SUCCEEDED；未通过的重新部署自动进补偿，补偿失败固定间隔重试（默认 3 次尝试）达上限落 FAILED 转人工；告警同名服务计入，全局规则（service 为空）按执行记录部门快照归并到同部门服务的观察窗 | 跨服务非空告警口径细化；全局规则跨部门 / 跨服务归并；在途外部动作硬中断撤销、多实例并发一致性验证（P4） |
| 执行执行模型 | 已异步化（2026-12-08 M2.2）：专用线程池后台编排、接口抢占后返回执行中、后台异常兜底 FAILED；M2.6 落地任务租约超时、在途取消协同与实例归属——抢占写租约、超时扫描与启动兜底只兜底过期记录、在途取消步骤间隙落 CANCELED；M2.7 落地执行详情 SSE 实时推送（内存总线 + 订阅流，终态关流，轮询降级兜底） | 在途外部动作硬中断撤销、多实例并发一致性验证；SSE 总线为单实例内存实现，多实例跨实例推送待后续 |

## 3. 数据脚本与初始化
- 核对 `init-scripts/mysql/schema.sql` 是否包含 `ops_agent_task`、`ops_agent_step`、`ops_agent_evidence`、`ops_agent_recommendation`、`ops_agent_execution`、`ops_agent_execution_step` 各表；迁移脚本仅用于已有环境补齐。
- 核对 `init-scripts/mysql/seed.sql` 与当前权限码、角色、服务、告警、知识内置文档一致。
- 核对 ES 索引模板、读写别名、向量维度、分词器与 `application.yml` 中 embedding 配置一致。
- 检查根目录 `init-scripts/schema.sql`、`init-scripts/seed.sql` 是否为 legacy PG 遗留；若是，避免被 MySQL Compose 挂载或新文档引用。
- 确认 `.env` 示例、`application-local.yml` 与 Compose 环境变量命名一致；应用不会自动读取 Compose `.env`。

## 4. 前端页面与权限

- 路由中 `/admin/roles` 标记 `platformOnly`，其他页面使用 `meta.permission`；需核对后端权限码是否全部存在于权限表/种子数据。
- 前端诊断抽屉对接的服务 ID、任务 ID、最近任务列表与后端 DTO 字段名是否一致。
- 通知渠道、告警规则、值班、维护窗口等页面的表单字段是否覆盖后端请求 DTO。
- 知识库审核、案例、版本、命中日志和质量统计页面是否存在只读/无权限状态展示。

## 5. 测试与验收缺口

本次未运行测试，以下数字和结论不能沿用旧文档：

- 后端单元测试/集成测试通过数量、失败/跳过数量、覆盖率。
- 前端单测数量、覆盖率、生产构建结果。
- 真实 MySQL/ES/Redis/模型/精排/邮件/Webhook 联调结果。

建议下次开发先运行并记录：

```powershell
# 后端（在 ops-ai-agent 目录）
.\mvnw.cmd clean test

# 前端（在 ops-agent-frontend 目录）
npm ci
npm test
npm run build
```

真实存储/外部模型测试需要中间件和密钥就绪，不能用本地 Mock 结果替代端到端验收。

## 6. 文档历史归档原则

- 早期 P0/P1/P2 交互规格、旧版 v2/v3/v4 架构评估、抽检导出和过程性验收记录不删除原件，但从 `docs` 主目录移到 `.archive/docs-20261207/`，避免与当前设计混淆。
- 若后续发现归档文档中仍有未吸收的约束，应回写到 `architecture/`、`flows/` 或 `plan/` 对应文档，而不是恢复旧目录结构。
