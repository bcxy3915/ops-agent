-- 仅供本地演示；不适用于旧数据导入，不覆盖既有账号和配置。
USE `opsdb`;
-- 后端告警/维护窗链路以 JVM 系统时钟（LocalDateTime.now()）为基准，种子 NOW() 需对齐同一时区，
-- 否则相对当前时间偏移的维护窗 until 会被到期扫描误判为已结束。
SET time_zone = '+08:00';
SET NAMES utf8mb4 COLLATE utf8mb4_0900_bin;
-- ============================================================
-- Ops Agent 基础演示数据
-- 依赖：先执行 schema.sql
-- 密码说明：
--   admin / admin123
--   operator / operator123
--   viewer / viewer123
--   zhangwei / lina / wangqiang / chenchen / yunfan / beichen 均使用 ops123456
-- ============================================================

START TRANSACTION;

-- ------------------------------------------------------------
-- 1. 租户（平台 + 三家企业）
-- ------------------------------------------------------------
INSERT INTO `ops_tenant` (`id`, `code`, `name`, `status`, `knowledge_review_mode`, `review_four_eyes`, `created_at`, `updated_at`)
VALUES
    ('0',          'PLATFORM', '平台',     'ACTIVE', 'DEPT_ONLY',       TRUE, NOW(), NOW()),
    ('t-xinghai',  'XH',       '星海科技', 'ACTIVE', 'DEPT_AND_TENANT', TRUE, NOW(), NOW()),
    ('t-yunfan',   'YF',       '云帆物流', 'ACTIVE', 'DEPT_ONLY',       TRUE, NOW(), NOW()),
    ('t-beichen',  'BC',       '北辰制造', 'ACTIVE', 'DEPT_AND_TENANT', TRUE, NOW(), NOW())
ON DUPLICATE KEY UPDATE `id` = `ops_tenant`.`id`;

-- ------------------------------------------------------------
-- 2. 部门树
-- ------------------------------------------------------------
INSERT INTO `ops_dept` (`id`, `tenant_id`, `parent_id`, `code`, `name`, `path`, `level`, `sort`, `status`, `created_at`, `updated_at`)
VALUES
    (1,  't-xinghai', NULL, 'HQ',       '总部',       '/1/',       1, 1, 'ACTIVE', NOW(), NOW()),
    (2,  't-xinghai', 1,    'OPS1',     '运维一部',   '/1/2/',     2, 1, 'ACTIVE', NOW(), NOW()),
    (3,  't-xinghai', 2,    'INFRA',    '基础架构组', '/1/2/3/',   3, 1, 'ACTIVE', NOW(), NOW()),
    (4,  't-xinghai', 2,    'APPOPS',   '应用运维组', '/1/2/4/',   3, 2, 'ACTIVE', NOW(), NOW()),
    (5,  't-xinghai', 1,    'OPS2',     '运维二部',   '/1/5/',     2, 2, 'ACTIVE', NOW(), NOW()),
    (6,  't-xinghai', 5,    'DATA',     '数据平台组', '/1/5/6/',   3, 1, 'ACTIVE', NOW(), NOW()),
    (7,  't-xinghai', 1,    'SEC',      '安全合规部', '/1/7/',     2, 3, 'ACTIVE', NOW(), NOW()),
    (8,  't-xinghai', 1,    'PLATFORM', '平台工程部', '/1/8/',     2, 4, 'ACTIVE', NOW(), NOW()),
    (9,  't-yunfan',  NULL, 'YF-HQ',    '运营总部',   '/9/',       1, 1, 'ACTIVE', NOW(), NOW()),
    (10, 't-beichen', NULL, 'BC-HQ',    '生产总部',   '/10/',      1, 1, 'ACTIVE', NOW(), NOW())
ON DUPLICATE KEY UPDATE `id` = `ops_dept`.`id`;

-- ------------------------------------------------------------
-- 3. 角色与权限点
-- ------------------------------------------------------------
INSERT INTO `ops_role` (`code`, `name`, `scope`, `builtin`, `created_at`)
VALUES
    ('PLATFORM_ADMIN', '平台管理员', 'PLATFORM', TRUE, NOW()),
    ('TENANT_ADMIN',   '企业管理员', 'TENANT',   TRUE, NOW()),
    ('DEPT_ADMIN',     '部门管理员', 'DEPT',     TRUE, NOW()),
    ('CONTRIBUTOR',    '运维工程师', 'DEPT',     TRUE, NOW()),
    ('VIEWER',         '只读成员',   'DEPT',     TRUE, NOW())
ON DUPLICATE KEY UPDATE `code` = `ops_role`.`code`;

INSERT INTO `ops_permission` (`code`, `name`, `module`)
VALUES
    ('tenant:manage',       '租户管理',      'tenant'),
    ('tenant:config',       '租户配置',      'tenant'),
    ('dept:manage',         '部门管理',      'org'),
    ('dept:read',           '部门查看',      'org'),
    ('user:manage',         '用户管理',      'org'),
    ('user:read',           '用户查看',      'org'),
    ('knowledge:read',      '知识查看',      'knowledge'),
    ('knowledge:write',     '知识上传/编辑', 'knowledge'),
    ('knowledge:review',    '知识审核',      'knowledge'),
    ('knowledge:publish',   '知识发布',      'knowledge'),
    ('knowledge:delete',    '知识删除',      'knowledge'),
    ('knowledge:admin',     '知识管理',      'knowledge'),
    ('service:read',        '服务查看',      'service'),
    ('service:manage',      '服务管理',      'service'),
    ('alert:read',          '告警查看',      'alert'),
    ('alert:manage',        '告警规则管理',  'alert'),
    ('alert:ack',           '告警认领/确认', 'alert'),
    ('alert:resolve',       '告警恢复',      'alert'),
    ('alert:silence',       '告警静默',      'alert'),
    ('diagnosis:read',      '诊断查看',      'diagnosis'),
    ('diagnosis:trigger',   '诊断触发',      'diagnosis'),
    ('recommendation:review', '建议审核',    'recommendation'),
    ('execution:operate',    '变更执行操作', 'execution'),
    ('notification:read',     '通知记录/渠道查看', 'notification'),
    ('notification:manage', '通知渠道管理',  'notification'),
    ('maintenance:manage',  '维护窗口管理',  'maintenance'),
    ('oncall:manage',       '值班管理',      'oncall'),
    ('audit:read',          '审计查看',      'audit')
ON DUPLICATE KEY UPDATE `code` = `ops_permission`.`code`;

-- 角色 → 权限点
INSERT INTO `ops_role_permission` (`role_id`, `permission_id`)
SELECT r.id, p.id
FROM (
SELECT 'PLATFORM_ADMIN' AS `role_code`, 'tenant:manage' AS `perm_code`
UNION ALL
SELECT 'PLATFORM_ADMIN', 'tenant:config'
UNION ALL
SELECT 'PLATFORM_ADMIN', 'knowledge:read'
UNION ALL
SELECT 'PLATFORM_ADMIN', 'service:read'
UNION ALL
SELECT 'PLATFORM_ADMIN', 'alert:read'
UNION ALL
SELECT 'PLATFORM_ADMIN', 'diagnosis:read'
UNION ALL
SELECT 'PLATFORM_ADMIN', 'recommendation:review'
UNION ALL
SELECT 'PLATFORM_ADMIN', 'execution:operate'
UNION ALL
SELECT 'PLATFORM_ADMIN', 'user:read'
UNION ALL
SELECT 'PLATFORM_ADMIN', 'notification:read'
UNION ALL
SELECT 'PLATFORM_ADMIN', 'audit:read'
UNION ALL
SELECT 'TENANT_ADMIN', 'dept:manage'
UNION ALL
SELECT 'TENANT_ADMIN', 'dept:read'
UNION ALL
SELECT 'TENANT_ADMIN', 'user:manage'
UNION ALL
SELECT 'TENANT_ADMIN', 'user:read'
UNION ALL
SELECT 'TENANT_ADMIN', 'knowledge:read'
UNION ALL
SELECT 'TENANT_ADMIN', 'knowledge:write'
UNION ALL
SELECT 'TENANT_ADMIN', 'knowledge:review'
UNION ALL
SELECT 'TENANT_ADMIN', 'knowledge:publish'
UNION ALL
SELECT 'TENANT_ADMIN', 'knowledge:delete'
UNION ALL
SELECT 'TENANT_ADMIN', 'knowledge:admin'
UNION ALL
SELECT 'TENANT_ADMIN', 'service:read'
UNION ALL
SELECT 'TENANT_ADMIN', 'service:manage'
UNION ALL
SELECT 'TENANT_ADMIN', 'alert:read'
UNION ALL
SELECT 'TENANT_ADMIN', 'alert:manage'
UNION ALL
SELECT 'TENANT_ADMIN', 'alert:ack'
UNION ALL
SELECT 'TENANT_ADMIN', 'alert:resolve'
UNION ALL
SELECT 'TENANT_ADMIN', 'alert:silence'
UNION ALL
SELECT 'TENANT_ADMIN', 'diagnosis:read'
UNION ALL
SELECT 'TENANT_ADMIN', 'diagnosis:trigger'
UNION ALL
SELECT 'TENANT_ADMIN', 'recommendation:review'
UNION ALL
SELECT 'TENANT_ADMIN', 'execution:operate'
UNION ALL
SELECT 'TENANT_ADMIN', 'notification:read'
UNION ALL
SELECT 'TENANT_ADMIN', 'notification:manage'
UNION ALL
SELECT 'TENANT_ADMIN', 'maintenance:manage'
UNION ALL
SELECT 'TENANT_ADMIN', 'oncall:manage'
UNION ALL
SELECT 'TENANT_ADMIN', 'audit:read'
UNION ALL
SELECT 'DEPT_ADMIN', 'dept:read'
UNION ALL
SELECT 'DEPT_ADMIN', 'user:manage'
UNION ALL
SELECT 'DEPT_ADMIN', 'user:read'
UNION ALL
SELECT 'DEPT_ADMIN', 'knowledge:read'
UNION ALL
SELECT 'DEPT_ADMIN', 'knowledge:write'
UNION ALL
SELECT 'DEPT_ADMIN', 'knowledge:review'
UNION ALL
SELECT 'DEPT_ADMIN', 'knowledge:publish'
UNION ALL
SELECT 'DEPT_ADMIN', 'service:read'
UNION ALL
SELECT 'DEPT_ADMIN', 'alert:read'
UNION ALL
SELECT 'DEPT_ADMIN', 'alert:ack'
UNION ALL
SELECT 'DEPT_ADMIN', 'alert:resolve'
UNION ALL
SELECT 'DEPT_ADMIN', 'alert:silence'
UNION ALL
SELECT 'DEPT_ADMIN', 'diagnosis:read'
UNION ALL
SELECT 'DEPT_ADMIN', 'diagnosis:trigger'
UNION ALL
SELECT 'DEPT_ADMIN', 'recommendation:review'
UNION ALL
SELECT 'DEPT_ADMIN', 'execution:operate'
UNION ALL
SELECT 'DEPT_ADMIN', 'notification:read'
UNION ALL
SELECT 'DEPT_ADMIN', 'maintenance:manage'
UNION ALL
SELECT 'DEPT_ADMIN', 'oncall:manage'
UNION ALL
SELECT 'CONTRIBUTOR', 'knowledge:read'
UNION ALL
SELECT 'CONTRIBUTOR', 'knowledge:write'
UNION ALL
SELECT 'CONTRIBUTOR', 'service:read'
UNION ALL
SELECT 'CONTRIBUTOR', 'alert:read'
UNION ALL
SELECT 'CONTRIBUTOR', 'alert:ack'
UNION ALL
SELECT 'CONTRIBUTOR', 'alert:resolve'
UNION ALL
SELECT 'CONTRIBUTOR', 'alert:silence'
UNION ALL
SELECT 'CONTRIBUTOR', 'diagnosis:read'
UNION ALL
SELECT 'CONTRIBUTOR', 'diagnosis:trigger'
UNION ALL
SELECT 'CONTRIBUTOR', 'notification:read'
UNION ALL
SELECT 'VIEWER', 'knowledge:read'
UNION ALL
SELECT 'VIEWER', 'service:read'
UNION ALL
SELECT 'VIEWER', 'alert:read'
UNION ALL
SELECT 'VIEWER', 'diagnosis:read'
UNION ALL
SELECT 'VIEWER', 'notification:read'
) AS m
JOIN ops_role r ON r.code = m.role_code
JOIN ops_permission p ON p.code = m.perm_code
ON DUPLICATE KEY UPDATE `role_id` = `ops_role_permission`.`role_id`;

-- ------------------------------------------------------------
-- 4. 用户
-- ------------------------------------------------------------
INSERT INTO `ops_user` (`id`, `username`, `password`, `role`, `enabled`, `display_name`, `tenant_id`, `dept_id`, `created_at`, `updated_at`)
VALUES
    ('u-admin',     'admin',     '$2a$10$op5oglaY.2ycnIMLU.IXfO2OxhhOXeSbthTk/WZKUOvbgGw2ZcG3G', 'ADMIN',    TRUE, '管理员',     '0',         NULL, NOW(), NOW()),
    ('u-zhangwei',  'zhangwei',  '$2a$10$4c2cPaxpxfMz15GGd5Ma2.v8k7vyRGGJZLxXZqq.qvAv5131DaEF2', 'ADMIN',    TRUE, '张伟',       't-xinghai', 2,    NOW(), NOW()),
    ('u-lina',      'lina',      '$2a$10$4c2cPaxpxfMz15GGd5Ma2.v8k7vyRGGJZLxXZqq.qvAv5131DaEF2', 'OPERATOR', TRUE, '李娜',       't-xinghai', 2,    NOW(), NOW()),
    ('u-wangqiang', 'wangqiang', '$2a$10$4c2cPaxpxfMz15GGd5Ma2.v8k7vyRGGJZLxXZqq.qvAv5131DaEF2', 'OPERATOR', TRUE, '王强',       't-xinghai', 3,    NOW(), NOW()),
    ('u-chenchen',  'chenchen',  '$2a$10$4c2cPaxpxfMz15GGd5Ma2.v8k7vyRGGJZLxXZqq.qvAv5131DaEF2', 'VIEWER',   TRUE, '陈晨',       't-xinghai', 4,    NOW(), NOW()),
    ('u-operator',  'operator',  '$2a$10$T5OjiY4mCABGLr2EOooPketAtodLLj6bumuIOd33PdBR7WPz.Ltc6', 'OPERATOR', TRUE, '运维工程师', 't-xinghai', 2,    NOW(), NOW()),
    ('u-viewer',    'viewer',    '$2a$10$Tf9enKHm052cLcVT0GFEy.j0hSD2P4YDvwk5MX1y1evLhDCMKK6xe', 'VIEWER',   TRUE, '只读成员',   't-xinghai', 4,    NOW(), NOW()),
    ('u-yunfan',    'yunfan',    '$2a$10$4c2cPaxpxfMz15GGd5Ma2.v8k7vyRGGJZLxXZqq.qvAv5131DaEF2', 'ADMIN',    TRUE, '赵敏',       't-yunfan',  9,    NOW(), NOW()),
    ('u-beichen',   'beichen',   '$2a$10$4c2cPaxpxfMz15GGd5Ma2.v8k7vyRGGJZLxXZqq.qvAv5131DaEF2', 'ADMIN',    TRUE, '孙磊',       't-beichen', 10,   NOW(), NOW())
ON DUPLICATE KEY UPDATE `id` = `ops_user`.`id`;

-- 登录身份（LOCAL：邮箱/账号 + 密码）
INSERT INTO `ops_user_identity` (`user_id`, `provider`, `identifier`, `credential_hash`, `need_bind_email`, `status`, `last_login_at`, `created_at`)
VALUES
    ('u-admin',     'LOCAL', 'admin@local',          '$2a$10$op5oglaY.2ycnIMLU.IXfO2OxhhOXeSbthTk/WZKUOvbgGw2ZcG3G', TRUE,  'ACTIVE', NULL, NOW()),
    ('u-zhangwei',  'LOCAL', 'zhangwei@xinghai.com', '$2a$10$4c2cPaxpxfMz15GGd5Ma2.v8k7vyRGGJZLxXZqq.qvAv5131DaEF2', FALSE, 'ACTIVE', NULL, NOW()),
    ('u-lina',      'LOCAL', 'lina@xinghai.com',     '$2a$10$4c2cPaxpxfMz15GGd5Ma2.v8k7vyRGGJZLxXZqq.qvAv5131DaEF2', FALSE, 'ACTIVE', NULL, NOW()),
    ('u-wangqiang', 'LOCAL', 'wangqiang@xinghai.com','$2a$10$4c2cPaxpxfMz15GGd5Ma2.v8k7vyRGGJZLxXZqq.qvAv5131DaEF2', FALSE, 'ACTIVE', NULL, NOW()),
    ('u-chenchen',  'LOCAL', 'chenchen@xinghai.com', '$2a$10$4c2cPaxpxfMz15GGd5Ma2.v8k7vyRGGJZLxXZqq.qvAv5131DaEF2', FALSE, 'ACTIVE', NULL, NOW()),
    ('u-operator',  'LOCAL', 'operator@local',       '$2a$10$T5OjiY4mCABGLr2EOooPketAtodLLj6bumuIOd33PdBR7WPz.Ltc6', TRUE,  'ACTIVE', NULL, NOW()),
    ('u-viewer',    'LOCAL', 'viewer@local',         '$2a$10$Tf9enKHm052cLcVT0GFEy.j0hSD2P4YDvwk5MX1y1evLhDCMKK6xe', TRUE,  'ACTIVE', NULL, NOW()),
    ('u-yunfan',    'LOCAL', 'yunfan@yunfan.com',    '$2a$10$4c2cPaxpxfMz15GGd5Ma2.v8k7vyRGGJZLxXZqq.qvAv5131DaEF2', FALSE, 'ACTIVE', NULL, NOW()),
    ('u-beichen',   'LOCAL', 'beichen@beichen.com',  '$2a$10$4c2cPaxpxfMz15GGd5Ma2.v8k7vyRGGJZLxXZqq.qvAv5131DaEF2', FALSE, 'ACTIVE', NULL, NOW())
ON DUPLICATE KEY UPDATE `user_id` = `ops_user_identity`.`user_id`;

-- 用户 → 角色
INSERT INTO `ops_user_role` (`user_id`, `role_id`)
SELECT u.id, r.id
FROM (
SELECT 'u-admin' AS `user_id`, 'PLATFORM_ADMIN' AS `role_code`
UNION ALL
SELECT 'u-zhangwei', 'TENANT_ADMIN'
UNION ALL
SELECT 'u-lina', 'DEPT_ADMIN'
UNION ALL
SELECT 'u-wangqiang', 'CONTRIBUTOR'
UNION ALL
SELECT 'u-chenchen', 'VIEWER'
UNION ALL
SELECT 'u-operator', 'CONTRIBUTOR'
UNION ALL
SELECT 'u-viewer', 'VIEWER'
UNION ALL
SELECT 'u-yunfan', 'TENANT_ADMIN'
UNION ALL
SELECT 'u-beichen', 'TENANT_ADMIN'
) AS m
JOIN ops_user u ON u.id = m.user_id
JOIN ops_role r ON r.code = m.role_code
ON DUPLICATE KEY UPDATE `user_id` = `ops_user_role`.`user_id`;

-- ------------------------------------------------------------
-- 5. 示例服务
-- ------------------------------------------------------------
INSERT INTO `ops_service` (`id`, `name`, `base_url`, `health_path`, `metrics_path`, `owner`, `env`, `tags`, `status`, `last_checked_at`, `registered_at`, `updated_at`, `tenant_id`, `dept_id`)
VALUES
    ('svc-todo',    'todo-service',    'http://todo-service:8080',    '/actuator/health', '/actuator/metrics', '张伟', 'prod', '{"team":"ops","language":"java"}', 'UP',       NOW(), NOW(), NOW(), 't-xinghai', 2),
    ('svc-order',   'order-service',   'http://order-service:8080',   '/actuator/health', '/actuator/metrics', '李娜', 'prod', '{"team":"ops","language":"java"}', 'UP',       NOW(), NOW(), NOW(), 't-xinghai', 4),
    ('svc-payment', 'payment-gateway', 'http://payment-gateway:8080', '/actuator/health', '/actuator/metrics', '王强', 'prod', '{"team":"pay","language":"go"}',   'DOWN',     NOW(), NOW(), NOW(), 't-xinghai', 4),
    ('svc-order-db','order-db',        'http://order-db:8080',        '/actuator/health', '/actuator/metrics', '张伟', 'prod', '{"team":"dba","language":"sql"}',  'DOWN',     NOW(), NOW(), NOW(), 't-xinghai', 2)
ON DUPLICATE KEY UPDATE `id` = `ops_service`.`id`;

-- 说明：以下为告警、通知、值班、维护窗、知识与诊断演示基础数据，租户与上方服务登记保持 t-xinghai 一致。
-- 受控任务、步骤、证据、建议、执行记录、知识分块、索引任务、检索投影、对话消息属于运行态产物，由系统运行时生成，不纳入基础种子。

-- ------------------------------------------------------------
-- 6. 指标样本（最近时段；越界与正常混合，供规则评估与趋势图展示）
-- ------------------------------------------------------------
INSERT INTO `metric_sample` (`service`, `metric`, `value`, `sampled_at`, `tenant_id`)
VALUES
    ('order-db',        'hikaricp.connections.pending', 5,  DATE_SUB(NOW(), INTERVAL 3 MINUTE), 't-xinghai'),
    ('order-db',        'hikaricp.connections.pending', 3,  DATE_SUB(NOW(), INTERVAL 2 MINUTE), 't-xinghai'),
    ('order-db',        'hikaricp.connections.pending', 4,  DATE_SUB(NOW(), INTERVAL 1 MINUTE), 't-xinghai'),
    ('payment-gateway', 'http.server.errors',          8,  DATE_SUB(NOW(), INTERVAL 3 MINUTE), 't-xinghai'),
    ('payment-gateway', 'http.server.errors',          6,  DATE_SUB(NOW(), INTERVAL 2 MINUTE), 't-xinghai'),
    ('payment-gateway', 'http.server.errors',          9,  DATE_SUB(NOW(), INTERVAL 1 MINUTE), 't-xinghai'),
    ('order-service',   'jvm.memory.used',              62, DATE_SUB(NOW(), INTERVAL 3 MINUTE), 't-xinghai'),
    ('order-service',   'jvm.memory.used',              60, DATE_SUB(NOW(), INTERVAL 2 MINUTE), 't-xinghai'),
    ('order-service',   'jvm.memory.used',              61, DATE_SUB(NOW(), INTERVAL 1 MINUTE), 't-xinghai'),
    ('todo-service',    'http.server.requests',         120, DATE_SUB(NOW(), INTERVAL 3 MINUTE), 't-xinghai'),
    ('todo-service',    'http.server.requests',         130, DATE_SUB(NOW(), INTERVAL 2 MINUTE), 't-xinghai'),
    ('todo-service',    'http.server.requests',         118, DATE_SUB(NOW(), INTERVAL 1 MINUTE), 't-xinghai');

-- ------------------------------------------------------------
-- 7. 告警规则（比较符仅支持 gt / lt）
-- ------------------------------------------------------------
INSERT INTO `alert_rule` (`id`, `name`, `description`, `service`, `metric`, `operator`, `threshold`, `compare_mode`, `duration_seconds`, `silence_seconds`, `enabled`, `escalation_enabled`, `escalation_interval_seconds`, `escalation_max_level`, `tenant_id`, `dept_id`)
VALUES
    (1, 'order-db 连接池堆积告警',  'HikariCP 等待获取连接的线程数持续大于 0', 'order-db',        'hikaricp.connections.pending', 'gt', 0, 'THRESHOLD', 60, 0, TRUE,  TRUE,  300, 2, 't-xinghai', 2),
    (2, 'payment-gateway 错误率告警', 'HTTP 5xx 错误占比持续大于阈值',          'payment-gateway', 'http.server.errors',            'gt', 5, 'THRESHOLD', 60, 0, TRUE,  FALSE, 300, 1, 't-xinghai', 4)
ON DUPLICATE KEY UPDATE `name` = `alert_rule`.`name`;

-- ------------------------------------------------------------
-- 8. 规则升级级别（L1 未确认升级到 OPERATOR，L2 未恢复升级到 ADMIN）
-- ------------------------------------------------------------
INSERT INTO `alert_rule_escalation_level` (`id`, `rule_id`, `level_no`, `after_seconds`, `trigger_on`, `to_role`, `to_users`, `channel_ids`, `tenant_id`)
VALUES
    (1, 1, 1, 300, 'UNACKNOWLEDGED', 'OPERATOR', NULL, NULL, 't-xinghai'),
    (2, 1, 2, 900, 'UNRESOLVED',     'ADMIN',    NULL, NULL, 't-xinghai')
ON DUPLICATE KEY UPDATE `rule_id` = `alert_rule_escalation_level`.`rule_id`;

-- ------------------------------------------------------------
-- 9. 告警事件（一条进行中 FIRING，一条已恢复 RESOLVED）
-- ------------------------------------------------------------
INSERT INTO `alert_event` (`id`, `rule_id`, `rule_name`, `service`, `metric`, `operator`, `threshold`, `current_value`, `status`, `detail`, `fired_at`, `resolved_at`, `updated_at`, `acknowledged_by`, `escalation_level`, `escalated_at`, `tenant_id`, `dept_id`)
VALUES
    (1, 1, 'order-db 连接池堆积告警',  'order-db',        'hikaricp.connections.pending', 'gt', 0, 3, 'FIRING',    '连接池等待获取连接线程数达到 3，持续超过 60 秒', DATE_SUB(NOW(), INTERVAL 30 MINUTE), NULL,                               NOW(), NULL,       1, DATE_SUB(NOW(), INTERVAL 5 MINUTE), 't-xinghai', 2),
    (2, 2, 'payment-gateway 错误率告警', 'payment-gateway', 'http.server.errors',            'gt', 5, 0, 'RESOLVED', '错误率已回落到阈值以下，告警自动恢复',         DATE_SUB(NOW(), INTERVAL 120 MINUTE), DATE_SUB(NOW(), INTERVAL 60 MINUTE), NOW(), 'lina', 0, NULL,                               't-xinghai', 4)
ON DUPLICATE KEY UPDATE `rule_id` = `alert_event`.`rule_id`;

-- ------------------------------------------------------------
-- 10. 升级记录
-- ------------------------------------------------------------
INSERT INTO `alert_escalation` (`id`, `alert_event_id`, `level`, `trigger_on`, `to_role`, `to_users`, `reason`, `triggered_at`, `tenant_id`, `dept_id`)
VALUES
    (1, 1, 1, 'UNACKNOWLEDGED', 'OPERATOR', NULL, '5 分钟未确认，按规则自动升级', DATE_SUB(NOW(), INTERVAL 5 MINUTE), 't-xinghai', 2)
ON DUPLICATE KEY UPDATE `alert_event_id` = `alert_escalation`.`alert_event_id`;

-- ------------------------------------------------------------
-- 10.1 用户告警已读（user_id 存登录用户名）
-- ------------------------------------------------------------
INSERT INTO `user_alert_read` (`user_id`, `alert_event_id`, `read_at`, `tenant_id`, `dept_id`)
VALUES
    ('zhangwei', 1, NOW(), 't-xinghai', 2)
ON DUPLICATE KEY UPDATE `user_id` = `user_alert_read`.`user_id`;

-- ------------------------------------------------------------
-- 11. 通知渠道（邮件 / 飞书机器人 / 通用 Webhook）
-- ------------------------------------------------------------
INSERT INTO `notification_channel` (`id`, `name`, `type`, `enabled`, `config`, `description`, `tenant_id`, `dept_id`)
VALUES
    (1, '值班邮箱',       'EMAIL',           TRUE, '{"recipients":"ops@xinghai.com","subjectPrefix":"[Ops] "}', '邮件通知渠道',         't-xinghai', 2),
    (2, '运维飞书群',     'FEISHU_WEBHOOK',  TRUE, '{"webhookUrl":"https://open.feishu.cn/open-apis/bot/v2/hook/xxxx"}', '飞书自定义机器人',     't-xinghai', 2),
    (3, '通用告警 Webhook', 'GENERIC_WEBHOOK', TRUE, '{"webhookUrl":"https://example.com/hook","secret":"demo-secret"}', '通用 POST JSON 回调', 't-xinghai', 4)
ON DUPLICATE KEY UPDATE `name` = `notification_channel`.`name`;

-- ------------------------------------------------------------
-- 12. 通知发送记录
-- ------------------------------------------------------------
INSERT INTO `notification_record` (`id`, `alert_event_id`, `rule_id`, `rule_name`, `service`, `metric`, `channel_id`, `channel_name`, `channel_type`, `target`, `title`, `content`, `status`, `sent_at`, `tenant_id`, `dept_id`)
VALUES
    (1, 1, 1, 'order-db 连接池堆积告警', 'order-db', 'hikaricp.connections.pending', 1, '值班邮箱', 'EMAIL', 'ops@xinghai.com', '【告警】order-db 连接池堆积', '当前等待连接线程数 3，已升级到级别 1，请值班人员确认。', 'SENT', DATE_SUB(NOW(), INTERVAL 5 MINUTE), 't-xinghai', 2)
ON DUPLICATE KEY UPDATE `alert_event_id` = `notification_record`.`alert_event_id`;

-- ------------------------------------------------------------
-- 13. 故障快照
-- ------------------------------------------------------------
INSERT INTO `failure_snapshot` (`id`, `alert_event_id`, `rule_id`, `rule_name`, `service`, `metric`, `status`, `snapshot_json`, `tenant_id`, `dept_id`)
VALUES
    (1, 1, 1, 'order-db 连接池堆积告警', 'order-db', 'hikaricp.connections.pending', 'FIRING', '{"event":{"id":1,"ruleId":1,"ruleName":"order-db 连接池堆积告警","service":"order-db","metric":"hikaricp.connections.pending","operator":"gt","threshold":0,"currentValue":3,"status":"FIRING","detail":"连接池等待获取连接线程数达到 3，持续超过 60 秒","firedAt":"2026-12-10T06:44:00"},"serviceInfo":{"name":"order-db","baseUrl":"http://order-db:8080","healthPath":"/actuator/health","metricsPath":"/actuator/metrics","owner":"张伟","env":"prod"},"serviceStatus":{"status":"DOWN","lastCheckedAt":"2026-12-10T07:14:00"},"metricWindow":[{"timestamp":1765344120000,"value":5},{"timestamp":1765344180000,"value":3},{"timestamp":1765344240000,"value":4}],"auditLogs":[{"id":1,"username":"admin","tenantId":"t-xinghai","deptId":2,"operation":"LOGIN","target":"登录","method":"POST","uri":"/api/auth/login","result":"SUCCESS","ip":"127.0.0.1","durationMs":12,"createdAt":"2026-12-10T06:40:00"}],"capturedAt":"2026-12-10T07:14:00"}', 't-xinghai', 2)
ON DUPLICATE KEY UPDATE `alert_event_id` = `failure_snapshot`.`alert_event_id`;

-- ------------------------------------------------------------
-- 14. AI 诊断记录
-- ------------------------------------------------------------
INSERT INTO `diagnosis_record` (`id`, `alert_event_id`, `snapshot_id`, `rule_id`, `rule_name`, `service`, `metric`, `status`, `root_cause`, `evidence`, `confidence`, `suggestions`, `summary`, `references_json`, `tenant_id`, `dept_id`)
VALUES
    (1, 1, 1, 1, 'order-db 连接池堆积告警', 'order-db', 'hikaricp.connections.pending', 'SUCCESS', '疑似慢查询占用连接未释放，导致连接池等待堆积', '{"metric":"pending=3","logs":"慢查询日志出现多条长事务"}', 35, '排查慢 SQL 与长事务，必要时扩容连接池并检查连接泄漏', '连接池等待线程升高，证据不足，置信度偏低', '[{"type":"CASE","title":"order-db 连接池堆积案例"}]', 't-xinghai', 2)
ON DUPLICATE KEY UPDATE `alert_event_id` = `diagnosis_record`.`alert_event_id`;

-- ------------------------------------------------------------
-- 15. 维护窗口（一条进行中，一条已结束历史）
-- ------------------------------------------------------------
INSERT INTO `maintenance_window` (`id`, `service`, `reason`, `until`, `note`, `created_by`, `created_at`, `ended_at`, `tenant_id`, `dept_id`)
VALUES
    (1, 'order-db',        '数据库版本计划升级', DATE_ADD(NOW(), INTERVAL 2 HOUR),  '变更窗口内相关告警将被抑制', 'zhangwei', NOW(), NULL,                            't-xinghai', 2),
    (2, 'payment-gateway', '历史发布窗口',       DATE_SUB(NOW(), INTERVAL 1 DAY),    '已结束的历史维护窗口',       'lina',      NOW(), DATE_SUB(NOW(), INTERVAL 23 HOUR), 't-xinghai', 4)
ON DUPLICATE KEY UPDATE `service` = `maintenance_window`.`service`;

-- ------------------------------------------------------------
-- 16. 值班成员（主值班 PRIMARY / 备值班 BACKUP）
-- ------------------------------------------------------------
INSERT INTO `oncall_member` (`id`, `user_id`, `duty_role`, `added_by`, `added_at`, `tenant_id`, `dept_id`)
VALUES
    (1, 'u-zhangwei', 'PRIMARY', 'admin', NOW(), 't-xinghai', 2),
    (2, 'u-lina',     'BACKUP',  'admin', NOW(), 't-xinghai', 2)
ON DUPLICATE KEY UPDATE `user_id` = `oncall_member`.`user_id`;

-- ------------------------------------------------------------
-- 17. 知识文档（企业内私有示例；BUILTIN 底座由 classpath 加载，不进种子）
-- ------------------------------------------------------------
INSERT INTO `knowledge_document` (`id`, `title`, `doc_type`, `layer`, `trust_status`, `version`, `owner`, `service_ids`, `tags`, `hit_count`, `source`, `file_path`, `raw_content`, `chunk_count`, `submitted_at`, `last_review_at`, `effective_at`, `review_at`, `review_status`, `review_level`, `reviewed_by`, `reviewed_at`, `conflict_status`, `visibility`, `publish_status`, `published_at`, `tenant_id`, `dept_id`)
VALUES
    (1, 'order-db 连接池堆积排查手册', 'MARKDOWN', 'PRIVATE', 'VERIFIED', 1, 'zhangwei', '["order-db"]', '["数据库","连接池"]', 0, 'manual:pool.md', 'upload:pool.md', '## 现象\nHikariCP pending 等待线程数持续大于 0。\n## 排查\n1. 查看慢查询与长事务；2. 检查连接是否泄漏；3. 评估连接池上限。', 0, NOW(), NOW(), NOW(), DATE_ADD(NOW(), INTERVAL 180 DAY), 'APPROVED', 'NONE', 'zhangwei', NOW(), 'NONE', 'TENANT', 'UNPUBLISHED', NULL, 't-xinghai', 4)
ON DUPLICATE KEY UPDATE `title` = `knowledge_document`.`title`;

-- 17.1 文档版本快照
INSERT INTO `knowledge_document_version` (`id`, `doc_id`, `version`, `content_snapshot`, `changed_by`, `change_reason`, `tenant_id`, `dept_id`)
VALUES
    (1, 1, 1, '## 现象\nHikariCP pending 等待线程数持续大于 0。', 'zhangwei', '初始版本', 't-xinghai', 4)
ON DUPLICATE KEY UPDATE `doc_id` = `knowledge_document_version`.`doc_id`;

-- ------------------------------------------------------------
-- 18. 沉淀故障案例（CONFIRMED 已确认）
-- ------------------------------------------------------------
INSERT INTO `knowledge_case` (`id`, `source_alert_id`, `diagnosis_record_id`, `service`, `title`, `symptom`, `root_cause`, `real_root_cause`, `evidence`, `effective_action`, `confidence`, `masked_status`, `status`, `duration_min`, `closed_loop_at`, `confirmed_by`, `cited_count`, `tenant_id`, `dept_id`, `visibility`)
VALUES
    (1, 1, 1, 'order-db', 'order-db 连接池堆积案例', '连接池等待线程数持续升高，告警触发并升级', '疑似慢查询占用连接未释放', '长事务持有连接未提交，导致新请求排队', '[{"type":"LOG","ref":"慢查询日志"}]', 'Kill 长事务并优化慢 SQL，连接池恢复正常', 70, 'NONE', 'CONFIRMED', 35, DATE_SUB(NOW(), INTERVAL 20 MINUTE), 'zhangwei', 0, 't-xinghai', 4, 'TENANT')
ON DUPLICATE KEY UPDATE `source_alert_id` = `knowledge_case`.`source_alert_id`;

-- ------------------------------------------------------------
-- 19. 知识命中日志
-- ------------------------------------------------------------
INSERT INTO `knowledge_hit_log` (`id`, `doc_id`, `query`, `hit_source`, `channel`, `tenant_id`, `dept_id`)
VALUES
    (1, 1, '连接池堆积如何排查', 'ASK', 'diagnosis', 't-xinghai', 4)
ON DUPLICATE KEY UPDATE `doc_id` = `knowledge_hit_log`.`doc_id`;

-- ------------------------------------------------------------
-- 20. 审计日志样例（平台管理员登录）
-- ------------------------------------------------------------
INSERT INTO `ops_audit_log` (`id`, `username`, `operation`, `target`, `method`, `uri`, `params`, `result`, `ip`, `user_agent`, `duration_ms`, `tenant_id`, `dept_id`)
VALUES
    (1, 'admin', 'LOGIN', 'user:admin', 'POST', '/api/auth/login', NULL, 'SUCCESS', '127.0.0.1', 'demo-agent', 12, '0', NULL)
ON DUPLICATE KEY UPDATE `username` = `ops_audit_log`.`username`;

COMMIT;
