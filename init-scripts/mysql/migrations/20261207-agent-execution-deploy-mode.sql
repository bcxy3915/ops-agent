-- 2026-12-07 受控执行 M2.1：部署方式扩展点
-- 新增 deploy_mode 列记录部署方式；当前仅接入本机（LOCAL），容器 / 云部署预留。
-- 幂等：已存在列的环境重复执行不报错。
ALTER TABLE `ops_agent_execution`
    ADD COLUMN IF NOT EXISTS `deploy_mode` VARCHAR(32) NOT NULL DEFAULT 'LOCAL'
    COMMENT '部署方式：LOCAL 已支持，CONTAINER / CLOUD 预留' AFTER `action_type`;

-- 历史数据统一归为本机部署
UPDATE `ops_agent_execution` SET `deploy_mode` = 'LOCAL' WHERE `deploy_mode` IS NULL OR `deploy_mode` = '';
