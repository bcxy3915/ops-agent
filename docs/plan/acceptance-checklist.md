# 最小验收记录

> 汇总本地回归命令、真实中间件集成测试前置条件与已知限制。本地 Mock 单测结果不替代端到端验收；未运行的场景不得写成通过。

## 1. 本地回归（不依赖外部中间件）

### 后端（目录 `ops-ai-agent`）

```powershell
# 干净全量回归（必须 clean，避免增量编译与旧 surefire 报告导致用例数误报）
.\mvnw.cmd clean test
```

- 当前基线：1371 用例，Failures 0 / Errors 0 / Skipped 0，BUILD SUCCESS。
- 单个测试类：`.\mvnw.cmd "-Dtest=XxxTest" test`（PowerShell 下 `-Dtest` 参数须加引号）。

### 前端（目录 `ops-agent-frontend`）

```powershell
npm test
npm run build
```

- 当前基线：11 个测试文件 89 用例全过；生产构建通过（仅既有 chunk >500kB 体积警告）。

## 2. 真实中间件集成测试（*IT，默认不随 `test` 运行）

### 前置条件

- 启动本地 MySQL 8.4、Elasticsearch 8.19.6、Redis 7.4：`docker compose up -d mysql elasticsearch redis`。
- 按 `.env.example` 注入数据库 / ES / Redis / 模型 / 密钥等环境变量；应用不会自动读取 Compose 的 `.env`。
- 文本切分 A/B 评测（SplitEvalIT）另需本地 ES 与 `DASHSCOPE_API_KEY`，评测数据集缺失时自动跳过。

### 启用方式

```powershell
# 接入真实 MySQL / ES 的 *IT（StorageMigrationIT、ChatTurnMySqlIT、KnowledgeTaskMySqlIT）
.\mvnw.cmd "-Dstorage.live-test=true" test

# 文本切分 A/B 评测（surefire 默认不含 *IT，需显式指定）
.\mvnw.cmd "-Dtest=SplitEvalIT" test
```

### 集成测试清单

| 测试类 | 依赖 | 启用条件 |
| --- | --- | --- |
| `StorageMigrationIT` | MySQL + ES | `storage.live-test=true` |
| `ChatTurnMySqlIT` | MySQL | `storage.live-test=true` |
| `KnowledgeTaskMySqlIT` | MySQL | `storage.live-test=true` |
| `SplitEvalIT` | ES + Embedding 模型 | 显式 `-Dtest=SplitEvalIT`，数据集缺失自动跳过 |

## 3. 已知限制与未验证项

以下事项本地 Mock 单测未覆盖，需在测试环境单独验收，不得用本地结果推断为通过：

- 真实 MySQL / ES / Redis 全链路联通、连接池与故障重试表现。
- 真实模型调用、外部精排（Xinference）、邮件 / Webhook 通知投递与鉴权。
- 多实例并发一致性：任务租约、事件总线为单实例内存实现，不跨实例推送；多实例归属与并发回写未做集群验证。
- 在途外部动作硬中断撤销：已发出的模型 / 工具调用不保证撤回，取消仅在步骤间隙协同停止。
- Controller 层未授权 / 越权的端到端 401 / 403 集成断言：当前由 Security 过滤链 + `@PreAuthorize` 保证，拒绝响应由 EntryPoint / AccessDeniedHandler 单测覆盖，完整安全链路集成验证待补。
- 告警触发受控诊断任务与告警事件在前端视图的跳转关联已打通（告警详情按事件 ID 关联受控任务，展示结论 / 步骤时间线 / 证据引用 / 不足原因）；受控任务与告警事件在真实中间件环境下的端到端联调、慢模型诊断不阻塞基础通知的端到端链路待验收。
- 容器化（CONTAINER）与云服务器（CLOUD）部署通道未接入；当前仅本机 LOCAL 通道在本机真实环境验收过。
- 服务健康检查的 UNREACHABLE（连接不可达 / 超时）分支已有单测（`SocketException` 经框架包装为 `ResourceAccessException`，断言归 UNREACHABLE）；探针 / 巡检 / 指标 / 日志真实绑定源的部分失败、证据缺口展示仍依赖测试环境，本地仅单测覆盖状态归一与聚合规则。诊断与排障报告视图已在本地真实环境端到端核验：基线巡检证据 AVAILABLE、指标窗口缺口 UNAVAILABLE，不可用证据落 `TOOL_EXECUTION_FAILED` 错误码标签；告警详情在真实告警事件下的渲染尚待测试环境（本地种子无告警规则与事件）。

## 4. 验收门对照

- 前后端任务诊断接口字段一致；无权限、跨范围访问由服务端拒绝并留审计。
- 新文档中技术栈、数据库、检索组件与当前模块清单和源码一致。
- 关键异常路径有自动测试或明确的手工验收记录；不把未验证场景写成通过。
