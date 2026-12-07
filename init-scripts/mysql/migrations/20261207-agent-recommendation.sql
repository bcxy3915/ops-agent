-- 2026-12-07 多 Agent 排障：建议与人工审核表
-- 仅建议事实与审核留痕；不含任何执行计划、凭据或目标地址。
CREATE TABLE IF NOT EXISTS `ops_agent_recommendation` (
    `id` VARCHAR(32) NOT NULL COMMENT '建议 ID',
    `tenant_id` VARCHAR(32) NOT NULL COMMENT '目标服务所属租户',
    `dept_id` BIGINT NULL COMMENT '创建时目标部门快照',
    `service_id` VARCHAR(32) NOT NULL COMMENT '服务登记 ID',
    `task_id` VARCHAR(32) NOT NULL COMMENT '来源排障任务 ID',
    `status` VARCHAR(32) NOT NULL COMMENT 'PENDING、APPROVED、REJECTED 或 EXPIRED',
    `action_type` VARCHAR(32) NOT NULL COMMENT '建议动作类型，不含执行细节',
    `summary` VARCHAR(2000) NULL COMMENT '建议说明，供人工审核',
    `root_cause` VARCHAR(4000) NULL COMMENT '根因结论',
    `location_type` VARCHAR(32) NULL COMMENT '定位维度：SQL、LOG、METRIC、PROBE、RESOURCE、UNKNOWN',
    `location_code` VARCHAR(256) NULL COMMENT '定位标识',
    `confidence` VARCHAR(16) NULL COMMENT 'HIGH、MEDIUM、LOW 或 INSUFFICIENT',
    `created_by` VARCHAR(64) NOT NULL COMMENT '来源任务发起人',
    `created_at` DATETIME(3) NOT NULL COMMENT '生成时间，UTC',
    `reviewed_by` VARCHAR(64) NULL COMMENT '审核人',
    `reviewed_at` DATETIME(3) NULL COMMENT '审核时间，UTC',
    `review_comment` VARCHAR(1000) NULL COMMENT '审核意见',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_recommendation_tenant_id` (`tenant_id`, `id`),
    UNIQUE KEY `uk_recommendation_task` (`tenant_id`, `task_id`),
    KEY `idx_recommendation_service` (`tenant_id`, `service_id`, `status`, `created_at`),
    KEY `idx_recommendation_scope` (`tenant_id`, `dept_id`, `created_at`),
    CONSTRAINT `fk_recommendation_task` FOREIGN KEY (`tenant_id`, `task_id`)
        REFERENCES `ops_agent_task` (`tenant_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='排障修复建议与人工审核';

-- 建议审核权限：平台管理员、租户管理员、部门管理员可审核
INSERT INTO `ops_permission` (`code`, `name`, `module`) VALUES
    ('recommendation:review', '建议审核', 'recommendation')
ON DUPLICATE KEY UPDATE `code` = `ops_permission`.`code`;

-- 角色授权映射（复用 seed 的映射表模式，如无该临时表则用直接 INSERT SELECT）
INSERT INTO `ops_role_permission` (`role_id`, `permission_id`)
SELECT r.`id`, p.`id` FROM `ops_role` r JOIN `ops_permission` p ON p.`code` = 'recommendation:review'
WHERE r.`code` IN ('PLATFORM_ADMIN', 'TENANT_ADMIN', 'DEPT_ADMIN')
ON DUPLICATE KEY UPDATE `role_id` = `ops_role_permission`.`role_id`;
