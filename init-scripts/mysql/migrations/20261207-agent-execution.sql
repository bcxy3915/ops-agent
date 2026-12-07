-- 2026-12-07 受控执行：变更执行记录与编排步骤表
-- 仅记录执行事实、编排步骤与对账结论；不含凭据、目标地址或自由命令。
-- 适配器当前为测试环境占位，不产生真实变更。
CREATE TABLE IF NOT EXISTS `ops_agent_execution` (
    `id` VARCHAR(32) NOT NULL COMMENT '执行记录 ID',
    `tenant_id` VARCHAR(32) NOT NULL COMMENT '目标服务所属租户',
    `dept_id` BIGINT NULL COMMENT '创建时目标部门快照',
    `service_id` VARCHAR(32) NOT NULL COMMENT '服务登记 ID',
    `recommendation_id` VARCHAR(32) NOT NULL COMMENT '来源建议 ID',
    `task_id` VARCHAR(32) NOT NULL COMMENT '来源排障任务 ID',
    `action_type` VARCHAR(32) NOT NULL COMMENT 'ROLLBACK 或 REDEPLOY',
    `deploy_mode` VARCHAR(32) NOT NULL DEFAULT 'LOCAL' COMMENT '部署方式：LOCAL 已支持，CONTAINER / CLOUD 预留',
    `status` VARCHAR(32) NOT NULL COMMENT '执行状态机状态',
    `summary` VARCHAR(2000) NULL COMMENT '建议说明快照',
    `root_cause` VARCHAR(4000) NULL COMMENT '根因结论快照',
    `location_type` VARCHAR(32) NULL COMMENT '定位维度',
    `location_code` VARCHAR(256) NULL COMMENT '定位标识',
    `artifact_name` VARCHAR(256) NULL COMMENT '部署产物名（REDEPLOY）',
    `artifact_size` BIGINT NULL COMMENT '产物大小，字节',
    `artifact_digest` VARCHAR(128) NULL COMMENT '产物校验值（占位）',
    `artifact_note` VARCHAR(1000) NULL COMMENT '产物备注',
    `target_version` VARCHAR(128) NULL COMMENT '目标版本 / 回退快照说明',
    `prepared_by` VARCHAR(64) NULL COMMENT '预检发起人',
    `dry_run_at` DATETIME(3) NULL COMMENT 'dry-run 预览完成时间，UTC',
    `approved_by` VARCHAR(64) NULL COMMENT '二次批准人',
    `approved_at` DATETIME(3) NULL COMMENT '二次批准时间，UTC',
    `approve_comment` VARCHAR(1000) NULL COMMENT '批准意见',
    `executed_by` VARCHAR(64) NULL COMMENT '执行人',
    `started_at` DATETIME(3) NULL COMMENT '部署开始时间，UTC',
    `completed_at` DATETIME(3) NULL COMMENT '完成时间，UTC',
    `error_code` VARCHAR(64) NULL COMMENT '固定结论码，不存原始异常',
    `observation_note` VARCHAR(2000) NULL COMMENT '观察窗结论占位',
    `execution_token` VARCHAR(32) NOT NULL COMMENT '执行随机令牌，禁止通过 API 返回',
    `created_at` DATETIME(3) NOT NULL COMMENT '创建时间，UTC',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_execution_tenant_id` (`tenant_id`, `id`),
    UNIQUE KEY `uk_execution_recommendation` (`tenant_id`, `recommendation_id`),
    KEY `idx_execution_service` (`tenant_id`, `service_id`, `status`, `created_at`),
    KEY `idx_execution_scope` (`tenant_id`, `dept_id`, `created_at`),
    CONSTRAINT `fk_execution_recommendation` FOREIGN KEY (`tenant_id`, `recommendation_id`)
        REFERENCES `ops_agent_recommendation` (`tenant_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='受控变更执行记录';

CREATE TABLE IF NOT EXISTS `ops_agent_execution_step` (
    `id` VARCHAR(32) NOT NULL COMMENT '步骤 ID',
    `tenant_id` VARCHAR(32) NOT NULL COMMENT '执行所属租户',
    `execution_id` VARCHAR(32) NOT NULL COMMENT '执行记录 ID',
    `step_no` INT NOT NULL COMMENT '从 1 开始的顺序',
    `agent` VARCHAR(32) NOT NULL COMMENT 'PRE_CHECK、PACKAGE_CHECK、DEPLOY、VERIFY',
    `skill` VARCHAR(64) NOT NULL COMMENT '受控技能名',
    `status` VARCHAR(32) NOT NULL COMMENT '步骤状态',
    `message` VARCHAR(1000) NULL COMMENT '结论说明',
    `error_code` VARCHAR(64) NULL COMMENT '固定结果码',
    `payload` LONGTEXT NULL COMMENT '预检 / 对账明细 JSON，脱敏',
    `started_at` DATETIME(3) NOT NULL COMMENT '开始时间，UTC',
    `completed_at` DATETIME(3) NULL COMMENT '完成时间，UTC',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_exec_step_number` (`tenant_id`, `execution_id`, `step_no`),
    UNIQUE KEY `uk_exec_step_identity` (`tenant_id`, `execution_id`, `id`),
    CONSTRAINT `fk_exec_step_execution` FOREIGN KEY (`tenant_id`, `execution_id`)
        REFERENCES `ops_agent_execution` (`tenant_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='受控执行编排步骤';

-- 受控执行操作权限：平台管理员、租户管理员、部门管理员可操作；查看复用 diagnosis:read
INSERT INTO `ops_permission` (`code`, `name`, `module`) VALUES
    ('execution:operate', '变更执行操作', 'execution')
ON DUPLICATE KEY UPDATE `code` = `ops_permission`.`code`;

INSERT INTO `ops_role_permission` (`role_id`, `permission_id`)
SELECT r.`id`, p.`id` FROM `ops_role` r JOIN `ops_permission` p ON p.`code` = 'execution:operate'
WHERE r.`code` IN ('PLATFORM_ADMIN', 'TENANT_ADMIN', 'DEPT_ADMIN')
ON DUPLICATE KEY UPDATE `role_id` = `ops_role_permission`.`role_id`;
