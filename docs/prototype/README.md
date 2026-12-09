# 交互原型

> 静态 HTML + CSS + 原生 JS 原型，纯前端演示，不连接后端；页面中的账号、服务、指标、告警和知识数据均为示例。

## 打开方式

直接双击 `login.html`，或在本目录启动任意静态服务器：

```powershell
# Python
python -m http.server 18080

# 或 Node
npx serve .
```

访问 `http://localhost:18080/login.html`。

## 页面清单与正式页面对照

| 原型文件 | 原型页面 | 正式前端路由 / 模块 | 落地状态 |
| --- | --- | --- | --- |
| `login.html` | 登录 | `/login`、`views/Login.vue` | 页面已落地；认证以后端 `/api/auth/login` 为准 |
| `index.html` | 对话工作台 | `/chat`、`/chat/history`、`views/Chat.vue` | 已落地；原型引用角标为示例 |
| `admin-home.html` | 管理后台首页 | `/admin/home`、`views/admin/AdminHome.vue` | 已落地 |
| `tenants.html` | 租户管理 | `/admin/tenants`、`views/rbac/Tenants.vue` | 已落地；权限码 `tenant:manage` |
| `depts.html` | 部门树 | `/admin/depts`、`views/rbac/Depts.vue` | 已落地；权限码 `dept:read` |
| `users.html` | 用户管理 | `/admin/users`、`views/UserManage.vue` | 已落地；权限码 `user:manage` |
| `roles.html` | 角色权限矩阵 | `/admin/roles`、`views/rbac/Roles.vue` | 已落地；仅平台管理员 |
| `knowledge.html` | 知识库 | `/admin/knowledge`、`views/knowledge/Knowledge.vue` | 已落地；文档、分块、版本与检索测试对接后端 |
| `document-detail.html` | 文档详情三栏 | `DocumentDetailDialog.vue` | 已落地；分块与引用以真实文档数据为准 |
| `review.html` | 审核工作台 | `/admin/review`、`ReviewWorkbench.vue` | 已落地；权限码 `knowledge:review` |
| `services.html` | 服务管理 | `/admin/services`、`ServiceManage.vue` | 已落地；权限码 `service:read` |
| `alerts.html` | 告警中心 | `/admin/alerts`、`AlertEvents.vue` | 已落地；权限码 `alert:read` |
| `alert-diagnosis.html` | 告警事件 ↔ 受控诊断任务关联 | 告警详情受控诊断任务区块、`api/agent-tasks.js` | 原型阶段（P1.4）；步骤时间线、证据引用、证据不足原因与人工建议；含证据充分 / 证据不足转人工 / 诊断中 / 无受控任务四态 |
| `channels.html` | 通知渠道 | `/admin/channels`、`NotificationChannels.vue` | 已落地；权限码 `notification:manage` |
| `audit.html` | 审计日志 | `/admin/audit`、`AuditLog.vue` | 已落地；权限码 `audit:read` |
| `service-diagnosis.html` | 服务自主诊断抽屉 | 服务管理页诊断抽屉、`api/agent-tasks.js` | 部分落地；任务状态、证据缺口与异常场景待按后端契约联调 |
| `troubleshoot-report.html` | 多 Agent 排障抽屉 | 服务管理操作列「排障」入口、`TroubleshootReportView.vue`、诊断抽屉 troubleshoot 模式 | 已落地（M1）；真实模型联调待测试环境 |
| `recommendation-review.html` | 建议审核工作台 | `/admin/recommendations`、`views/admin/recommendations/RecommendationReview.vue` | 已落地（M1）；权限码 `recommendation:review`，端到端联调待测试环境；菜单对平台/企业/部门管理员可见 |
| `executions.html` | 变更执行记录列表 | `/admin/executions`、执行列表 Vue（M2 待开发） | 原型阶段（M2）；状态 Tab、来源建议关联、执行中/待批准/成功/失败场景；菜单对平台/企业/部门管理员可见 |
| `execution-detail.html` | 执行详情与编排对账 | 执行详情 Vue（M2 待开发） | 原型阶段（M2）；审批执行链、dry-run 预览、产物/回退快照、编排步骤时间线、对账表、验证观察窗、产物上传弹窗 |
| `service-diagnosis-v1-preview.png` | 诊断原型截图 | — | 设计参考 |
| `service-diagnosis-frontend-20261111.png` | 前端诊断抽屉参考截图 | — | 设计参考 |

## 角色演示说明

原型左侧栏底部可切换演示角色，角色状态保存在 `sessionStorage`；也可用 URL `?role=PLATFORM_ADMIN` 直接指定。

| 演示角色 | 原型可见菜单 |
| --- | --- |
| 平台管理员 | 租户管理、服务管理、告警中心、知识库、建议审核、变更执行、审计日志 |
| 企业管理员 | 部门树、用户管理、角色权限、服务、告警、知识库、审核工作台、建议审核、变更执行、通知渠道、审计 |
| 部门管理员 | 部门树、用户管理、服务、告警、知识库、审核工作台、建议审核、变更执行 |
| 运维工程师 | 服务、告警、知识库 |
| 只读成员 | 服务、告警、知识库（只读） |

> 原型中的角色切换只用于信息架构走查；正式系统的菜单、按钮和数据范围以后端权限码与租户/部门数据范围校验为准。

## 关键演示路径

1. **知识审核**：知识库 → 我的私有 → 提交审核 → 审核工作台 → 部门/企业审核。
2. **可见性**：知识库顶部 Tab 切换公共 / 本企业 / 本部门 / 我的私有 / 待审核。
3. **部门树**：部门树 → 选择上级部门 → 右侧查看子部门成员与服务。
4. **权限矩阵**：角色权限 → 查看不同角色的权限点差异。
5. **多租户**：切换平台管理员 → 租户管理 → 查看企业审核模式与四眼原则。
6. **服务诊断**：`service-diagnosis.html` 演示健康、异常、证据不足、结果待确认四类示例状态。
7. **多 Agent 排障**：`troubleshoot-report.html` 演示慢 SQL 定位（含建议生成）、证据不足转人工、未发现异常、任务失败四类场景；证据链角标可跳转到对应证据详情。
8. **告警诊断关联**：`alert-diagnosis.html` 从告警事件进入受控诊断任务，演示步骤时间线（状态 / 起止时间 / 失败码）、证据引用定位、证据不足原因与人工建议；覆盖证据充分、证据不足转人工、诊断中、无受控任务四态。
9. **建议审核**：`recommendation-review.html` 演示待审核/已通过/已驳回列表、通过/驳回操作、并发冲突提示（审核已被他人处理时自动刷新）与无权限角色禁用按钮。
10. **变更执行**：`executions.html` 按状态 Tab 查看受控变更记录（含部署方式标签）；`execution-detail.html` 演示待预览（上传产物）/待二次批准/执行中/成功/失败转人工场景，含部署方式选择、dry-run 预检预览、编排步骤时间线、预期 vs 实际对账、验证观察窗结论与产物上传弹窗；`recommendation-review.html` 已通过建议可打开"生成执行记录"弹窗选择部署方式（本机部署可选，容器化 / 云服务器为预留禁用）。

## 原型先行约定

后续开发如有新增页面或重大交互改造，**先在本目录补充原型（HTML+CSS+JS 静态演示），评审通过后再开发正式页面**；原型与正式页面的差异在页面清单"落地状态"列中维护。

## 说明

- 原型不包含真实接口调用，按钮点击多为 `alert` 或本地状态模拟。
- 文档详情原型使用统一示例数据，不代表正式页面所点击文档的真实分块。
- 当前后端实际能力、成熟度与待联调事项见 [`../plan/current-status.md`](../plan/current-status.md)。
