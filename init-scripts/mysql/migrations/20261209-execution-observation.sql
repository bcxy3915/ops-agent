-- 2026-12-09 受控执行 M2.4：观察窗定时复检
-- 新增 observation_due_at 记录观察窗截止时间；初步对账通过后进入观察中，定时任务到点复检健康端点与窗口内新增告警。
-- 幂等：已存在列的环境重复执行不报错。
ALTER TABLE `ops_agent_execution`
    ADD COLUMN IF NOT EXISTS `observation_due_at` DATETIME(3) NULL
    COMMENT '观察窗截止时间，UTC；到点定时复检健康与告警' AFTER `observation_note`;
