package com.example.opsaiagent.automation.execution;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.opsaiagent.automation.execution.config.LeaseProperties;
import com.example.opsaiagent.common.config.InstanceIdentity;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

/**
 * 在途任务租约超时扫描。
 *
 * 后台执行 / 补偿任务编排过程中续期租约；租约到期仍停留在在途状态，视为任务丢失（进程崩溃、
 * 线程卡死或实例下线），统一标记 UNKNOWN（结果未知、转人工），避免记录悬挂。未过期租约归属持有实例，
 * 多实例下其他实例不误判。单条异常隔离，不影响其他记录与应用运行。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        name = "ops-agent.execution.lease.enabled",
        matchIfMissing = true
)
public class ExecutionTimeoutTask {

    private final ExecutionMapper executionMapper;
    private final ExecutionStateWriter stateWriter;
    private final LeaseProperties properties;
    private final InstanceIdentity instanceIdentity;

    /**
     * 按固定延迟扫描租约过期的在途记录。
     */
    @Scheduled(fixedDelayString = "${ops-agent.execution.lease.renew-interval-ms:30000}")
    public void reclaimExpiredLeases() {
        if (!properties.isEnabled()) {
            return;
        }
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        List<ExecutionEntity> expired = executionMapper.selectList(
                new LambdaQueryWrapper<ExecutionEntity>()
                        .in(ExecutionEntity::getStatus, ExecutionStatus.EXECUTING,
                                ExecutionStatus.VERIFYING, ExecutionStatus.COMPENSATING)
                        .le(ExecutionEntity::getLeaseExpireAt, now));
        if (expired.isEmpty()) {
            return;
        }
        for (ExecutionEntity execution : expired) {
            try {
                if (isHeldByLiveInstance(execution, now)) {
                    continue;
                }
                stateWriter.markInterrupted(List.of(execution));
                log.warn("[租约超时] 记录 {} 租约过期，标记结果未知转人工", execution.getId());
            } catch (Exception e) {
                log.error("[租约超时] 记录 {} 兜底异常，保留在途待下一轮扫描", execution.getId(), e);
            }
        }
    }

    /**
     * 判断记录是否仍由存活实例持有：归属当前实例且租约未过期。
     * 归属其他实例且租约未过期的记录不在本实例处理范围内；归属其他实例但已过期的按丢失兜底。
     */
    private boolean isHeldByLiveInstance(ExecutionEntity execution, LocalDateTime now) {
        LocalDateTime expireAt = execution.getLeaseExpireAt();
        if (expireAt == null) {
            return false;
        }
        return instanceIdentity.id().equals(execution.getOwnerInstance()) && expireAt.isAfter(now);
    }
}
