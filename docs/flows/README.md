# 功能链路图文档

> 链路以当前后端 Controller、Service 包、前端路由与 API 封装为准；历史参考图保留在目录中，规划中的自动化闭环见 [`../plan/roadmap.md`](../plan/roadmap.md)。

## 链路清单

| 链路 | HTML 图 | 说明 |
|---|---|---|
| 对话问答与 RAG/工具链路 | [chat-rag-tool-flow.html](./chat-rag-tool-flow.html) | 登录鉴权、会话、查询改写、混合检索、模型/Prompt、只读工具、SSE 答案与引用落库 |
| 告警诊断闭环链路 | [alert-diagnosis-flow.html](./alert-diagnosis-flow.html) | 指标采样、规则评估、事件落库、快照、轻量诊断记录与受控诊断任务、通知/升级、人工处置 |
| 知识入库与审核链路 | [knowledge-ingest-review-flow.html](./knowledge-ingest-review-flow.html) | 上传/在线创建/内置加载、解析切分、审核、异步索引、ES 投递、命中与质量统计 |
| RBAC 租户/部门/用户链路 | [rbac-tenant-dept-user-flow.html](./rbac-tenant-dept-user-flow.html) | 平台/租户/部门/用户/角色/权限码、登录上下文、路由按钮、服务端数据范围与审计 |
| 服务诊断任务链路 | [service-diagnosis-task-flow.html](./service-diagnosis-task-flow.html) | 服务入口、权限校验、只读诊断/巡检、任务步骤证据持久化、报告回看 |
| RBAC 核心业务链路参考 | [rbac-core-flow.html](./rbac-core-flow.html) | 早期 RBAC 设计阶段静态参考图 |
| 历史核心链路参考 | [../architecture/运维智能体-核心链路图.html](../architecture/运维智能体-核心链路图.html) | 旧版全量链路图，部分规划能力需以源码现状为准 |

## 通用约束

- 所有写操作与敏感查询都经过服务端鉴权和数据范围校验；前端权限控制只用于体验，不能替代后端校验。
- 知识候选在 ES 侧可做 ACL 预过滤，但最终进入模型上下文前仍需核验文档状态、租户/部门/用户权限和未删除投影。
- 诊断/巡检工具当前只允许只读查询；任务结论不等于故障恢复，系统不自动执行重启、部署或回滚。
- 外部模型、精排、邮件/Webhook 调用失败时按容错策略降级；不能用未验证候选或空结果伪装成功。
