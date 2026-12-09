package com.example.opsaiagent.automation.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.opsaiagent.automation.entity.AgentTaskEntity;
import com.example.opsaiagent.automation.mapper.AgentTaskMapper;
import com.example.opsaiagent.runtime.core.TaskLease;
import com.example.opsaiagent.runtime.core.TaskStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

/**
 * 诊断 / 排障 / 巡检后台任务租约超时扫描。
 *
 * 后台编排过程中续期租约；租约到期仍停留在执行中，视为任务丢失（进程崩溃、线程卡死或实例下线），
 * 统一标记 UNKNOWN（结果未知、转人工），避免记录悬挂。未过期租约归属持有实例，多实例下其他实例不误判。
 * 单条异常隔离，不影响其他记录与应用运行。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        name = "ops-agent.runtime.lease.enabled",
        matchIfMissing = true
)
public class AgentTaskTimeoutTask {

    private final AgentTaskMapper tasks;
    private final InspectionTaskPersistence persistence;
    private final TaskLease lease;

    /**
     * 按固定延迟扫描租约过期的执行中任务。
     */
    @Scheduled(fixedDelayString = "${ops-agent.runtime.lease.renew-interval-ms:30000}")
    public void reclaimExpiredLeases() {
        if (!lease.isEnabled()) {
            return;
        }
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        List<AgentTaskEntity> expired = tasks.selectList(
                new LambdaQueryWrapper<AgentTaskEntity>()
                        .eq(AgentTaskEntity::getStatus, TaskStatus.RUNNING)
                        .le(AgentTaskEntity::getLeaseExpireAt, now));
        if (expired.isEmpty()) {
            return;
        }
        for (AgentTaskEntity task : expired) {
            try {
                if (lease.isHeldByLiveInstance(task.getOwnerInstance(), task.getLeaseExpireAt(), now)) {
                    continue;
                }
                persistence.markInterrupted(List.of(task));
                log.warn("[租约超时] 任务 {} 租约过期，标记结果未知转人工", task.getId());
            } catch (Exception e) {
                log.error("[租约超时] 任务 {} 兜底异常，保留执行中待下一轮扫描", task.getId(), e);
            }
        }
    }
}
