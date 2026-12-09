-- 2026-12-09 受控执行 M2.5：补偿自动重试
-- 新增 compensate_attempts 记录补偿已尝试次数（含首次）；补偿失败按固定间隔自动重试，超上限落失败转人工。
-- 幂等：已存在列的环境重复执行不报错。
ALTER TABLE `ops_agent_execution`
    ADD COLUMN IF NOT EXISTS `compensate_attempts` INT NOT NULL DEFAULT 0
    COMMENT '补偿已尝试次数（含首次），用于重试上限控制' AFTER `observation_due_at`;
