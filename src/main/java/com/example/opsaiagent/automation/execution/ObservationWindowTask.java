package com.example.opsaiagent.automation.execution;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.opsaiagent.automation.execution.config.ObservationProperties;
import com.example.opsaiagent.common.error.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/**
 * 观察窗定时复检任务。
 * 扫描处于观察中且已到截止时间的记录，复检健康端点与窗口内触发中告警：
 * 通过落成功；未通过的重新部署记录自动进入补偿，其余落失败转人工。
 * 单条异常隔离，不影响其他记录与应用运行。
 */
@Slf4j
@Component
@ConditionalOnProperty(
        name = "ops-agent.execution.observation.enabled",
        matchIfMissing = true
)
public class ObservationWindowTask {

    private final ExecutionMapper executionMapper;
    private final ObservationEvaluator evaluator;
    private final ExecutionStateWriter stateWriter;
    private final ObservationProperties properties;
    private final CompensationRunner compensationRunner;
    private final Executor executor;

    /**
     * 创建观察窗复检任务，补偿提交复用执行专用线程池。
     *
     * @param executionMapper 执行记录 mapper
     * @param evaluator 观察窗评估器
     * @param stateWriter 状态回写器
     * @param properties 观察窗配置
     * @param compensationRunner 补偿执行器
     * @param executor 执行专用线程池
     */
    public ObservationWindowTask(ExecutionMapper executionMapper,
                                 ObservationEvaluator evaluator,
                                 ExecutionStateWriter stateWriter,
                                 ObservationProperties properties,
                                 CompensationRunner compensationRunner,
                                 @Qualifier("executionExecutor") Executor executor) {
        this.executionMapper = executionMapper;
        this.evaluator = evaluator;
        this.stateWriter = stateWriter;
        this.properties = properties;
        this.compensationRunner = compensationRunner;
        this.executor = executor;
    }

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
                if (Boolean.TRUE.equals(execution.getCancelRequested())) {
                    stateWriter.finalizeCanceled(execution.getId(), execution.getTenantId(),
                            execution.getExecutionToken(), null);
                    continue;
                }
                ObservationEvaluator.ObservationVerdict verdict = evaluator.evaluate(execution);
                if (verdict.succeeded()) {
                    stateWriter.finalizeObservation(execution.getId(), execution.getTenantId(),
                            execution.getExecutionToken(), true, null, verdict.reason());
                } else if ("REDEPLOY".equals(execution.getActionType())) {
                    startAutomaticCompensation(execution, verdict.reason());
                } else {
                    stateWriter.finalizeObservation(execution.getId(), execution.getTenantId(),
                            execution.getExecutionToken(), false,
                            ErrorCode.OBSERVATION_FAILED.name(), verdict.reason());
                }
            } catch (Exception e) {
                log.error("[观察窗] 记录 {} 复检异常，保留观察中待下一轮扫描", execution.getId(), e);
            }
        }
    }

    /**
     * 观察窗未通过的重新部署记录自动抢占补偿并提交后台补偿；线程池拒绝时退回失败终态转人工。
     *
     * @param execution 观察中的执行记录
     * @param reason   复检未通过说明
     */
    private void startAutomaticCompensation(ExecutionEntity execution, String reason) {
        stateWriter.claimObservationForCompensation(execution, "system");
        try {
            executor.execute(() -> compensationRunner.run(execution.getId(), execution.getTenantId(),
                    execution.getExecutionToken()));
        } catch (RejectedExecutionException ex) {
            log.warn("[观察窗] 记录 {} 补偿任务提交被拒绝，退回失败终态", execution.getId(), ex);
            stateWriter.rollbackCompensationToFailed(execution.getId(), execution.getTenantId(),
                    execution.getExecutionToken());
        }
    }
}
