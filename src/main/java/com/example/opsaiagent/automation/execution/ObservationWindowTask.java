package com.example.opsaiagent.automation.execution;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.opsaiagent.automation.execution.config.ObservationProperties;
import com.example.opsaiagent.common.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

/**
 * 观察窗定时复检任务。
 * 扫描处于观察中且已到截止时间的记录，复检健康端点与窗口内触发中告警：
 * 通过落成功，异常落失败转人工；单条异常不影响其他记录与应用运行。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        name = "ops-agent.execution.observation.enabled",
        matchIfMissing = true
)
public class ObservationWindowTask {

    private final ExecutionMapper executionMapper;
    private final ObservationEvaluator evaluator;
    private final ExecutionStateWriter stateWriter;
    private final ObservationProperties properties;

    /**
     * 按固定延迟周期扫描到期的观察窗记录。
     */
    @Scheduled(fixedDelayString = "${ops-agent.execution.observation.fixed-delay-ms:60000}")
    public void finalizeObservationWindows() {
        if (!properties.isEnabled()) {
            return;
        }
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        List<ExecutionEntity> due = executionMapper.selectList(new LambdaQueryWrapper<ExecutionEntity>()
                .eq(ExecutionEntity::getStatus, ExecutionStatus.OBSERVING)
                .le(ExecutionEntity::getObservationDueAt, now));
        if (due.isEmpty()) {
            return;
        }
        log.info("[观察窗] 到点复检 {} 条记录", due.size());
        for (ExecutionEntity execution : due) {
            try {
                ObservationEvaluator.ObservationVerdict verdict = evaluator.evaluate(execution);
                String code = verdict.succeeded() ? null : ErrorCode.OBSERVATION_FAILED.name();
                stateWriter.finalizeObservation(execution.getId(), execution.getTenantId(),
                        execution.getExecutionToken(), verdict.succeeded(), code, verdict.reason());
            } catch (Exception e) {
                log.error("[观察窗] 记录 {} 复检异常，保留观察中待下一轮扫描", execution.getId(), e);
            }
        }
    }
}
