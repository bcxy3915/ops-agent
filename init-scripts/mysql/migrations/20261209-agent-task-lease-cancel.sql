-- 2026-12-09 排障 / 诊断任务 M2.7：租约归属、取消请求与开始时间
-- owner_instance 记录持有该在途任务的实例标识；lease_expire_at 为租约到期时刻，超时扫描与启动兜底据此判定；
-- cancel_requested 标记人工取消请求，后台任务在步骤间隙协同停止；started_at 记录后台任务开始执行时刻。
-- 幂等：已存在列的环境重复执行不报错。
ALTER TABLE `ops_agent_task`
    ADD COLUMN IF NOT EXISTS `owner_instance` VARCHAR(64) NULL
    COMMENT '持有在途任务的实例标识，多实例归属判定' AFTER `completed_at`,
    ADD COLUMN IF NOT EXISTS `lease_expire_at` DATETIME(3) NULL
    COMMENT '租约到期时刻，UTC；过期视为任务丢失可兜底转人工' AFTER `owner_instance`,
    ADD COLUMN IF NOT EXISTS `cancel_requested` TINYINT(1) NOT NULL DEFAULT 0
    COMMENT '人工取消请求标志：1 表示后台应在步骤间隙协同停止' AFTER `lease_expire_at`,
    ADD COLUMN IF NOT EXISTS `started_at` DATETIME(3) NULL
    COMMENT '后台任务开始执行时刻，UTC' AFTER `cancel_requested`;
