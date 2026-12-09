package com.example.opsaiagent.automation.execution;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.example.opsaiagent.automation.execution.config.LeaseProperties;
import com.example.opsaiagent.common.config.InstanceIdentity;
import com.example.opsaiagent.common.error.ErrorCode;
import com.example.opsaiagent.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.Duration;
import java.util.Collection;

/**
 * 执行记录状态回写。
 *
 * 所有迁移均按记录 ID + 租户 + 执行令牌做条件更新，避免旧令牌或并发覆盖终态；
 * 编排外部动作不在本组件事务内执行，这里只做短事务的状态落库。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExecutionStateWriter {

    private static final String VERIFY_NOTE = "结论基于本机适配器对账：健康端点 + 运行文件 SHA-256 比对。";
    private static final String COMPENSATION_NOTE = "补偿已将现场回退到变更前最近快照，并通过健康对账。";
    private static final String INTERRUPTED_NOTE = "应用重启时记录仍处于执行 / 验证 / 补偿中，结果未知，请人工接管核对目标实例状态。";
    private static final String CANCELED_NOTE = "人工取消请求已在步骤间隙协同停止；若外部动作已发出，目标实例状态需人工核对。";

    private final ExecutionMapper executions;
    private final LeaseProperties leaseProperties;
    private final InstanceIdentity instanceIdentity;
    private final ExecutionEventBus eventBus;

    /**
     * 计算租约到期时刻：当前时间 + 租约有效期。
     *
     * @return 租约到期时刻，UTC
     */
    private LocalDateTime leaseExpireAt() {
        return LocalDateTime.now(ZoneOffset.UTC).plus(Duration.ofMillis(leaseProperties.getTimeoutMs()));
    }

    /**
     * 抢占执行权：APPROVED → EXECUTING，写入执行人、开始时间、实例归属与租约到期时刻。
     *
     * @param execution 待执行记录
     * @param username  当前登录用户
     */
    @Transactional(rollbackFor = Exception.class)
    public void claimForExecution(ExecutionEntity execution, String username) {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        int rows = executions.update(null, new LambdaUpdateWrapper<ExecutionEntity>()
                .eq(ExecutionEntity::getId, execution.getId())
                .eq(ExecutionEntity::getTenantId, execution.getTenantId())
                .eq(ExecutionEntity::getStatus, ExecutionStatus.APPROVED)
                .set(ExecutionEntity::getStatus, ExecutionStatus.EXECUTING)
                .set(ExecutionEntity::getExecutedBy, username)
                .set(ExecutionEntity::getStartedAt, now)
                .set(ExecutionEntity::getOwnerInstance, instanceIdentity.id())
                .set(ExecutionEntity::getLeaseExpireAt, leaseExpireAt())
                .set(ExecutionEntity::getCancelRequested, false));
        requireOne(rows);
        publish(execution.getId());
    }

    /**
     * 任务提交被线程池拒绝时，把已抢占的记录退回待执行，便于稍后重试。
     *
     * @param id         执行记录 ID
     * @param tenantId   租户 ID
     * @param token      执行令牌
     * @return 回滚影响行数
     */
    @Transactional(rollbackFor = Exception.class)
    public int rollbackToApproved(String id, String tenantId, String token) {
        int rows = executions.update(null, new LambdaUpdateWrapper<ExecutionEntity>()
                .eq(ExecutionEntity::getId, id)
                .eq(ExecutionEntity::getTenantId, tenantId)
                .eq(ExecutionEntity::getExecutionToken, token)
                .eq(ExecutionEntity::getStatus, ExecutionStatus.EXECUTING)
                .set(ExecutionEntity::getStatus, ExecutionStatus.APPROVED)
                .set(ExecutionEntity::getExecutedBy, null)
                .set(ExecutionEntity::getStartedAt, null));
        if (rows == 1) {
            publish(id);
        }
        return rows;
    }

    /**
     * 编排结论落终态：EXECUTING / VERIFYING → SUCCEEDED / FAILED。
     *
     * @param id          执行记录 ID
     * @param tenantId    租户 ID
     * @param token       执行令牌
     * @param succeeded   编排是否通过
     * @param code        结论码
     * @param observation 观察窗说明
     */
    @Transactional(rollbackFor = Exception.class)
    public void finalizeOutcome(String id, String tenantId, String token,
                                boolean succeeded, String code, String observation) {
        String target = succeeded ? ExecutionStatus.SUCCEEDED : ExecutionStatus.FAILED;
        int rows = executions.update(null, new LambdaUpdateWrapper<ExecutionEntity>()
                .eq(ExecutionEntity::getId, id)
                .eq(ExecutionEntity::getTenantId, tenantId)
                .eq(ExecutionEntity::getExecutionToken, token)
                .in(ExecutionEntity::getStatus, ExecutionStatus.EXECUTING, ExecutionStatus.VERIFYING)
                .set(ExecutionEntity::getStatus, target)
                .set(ExecutionEntity::getErrorCode, code)
                .set(ExecutionEntity::getCompletedAt, LocalDateTime.now(ZoneOffset.UTC))
                .set(ExecutionEntity::getObservationNote, observation == null ? VERIFY_NOTE : observation));
        if (rows != 1) {
            // 记录已被并发取消 / 迁移到终态：不覆盖既有结论。
            log.warn("执行记录 {} 终态回写跳过，影响行数 {}", id, rows);
        } else {
            terminate(id);
        }
    }

    /**
     * 后台任务抛出未预期异常时兜底落 FAILED，避免记录悬挂在执行中。
     *
     * @param id      执行记录 ID
     * @param tenantId 租户 ID
     * @param token   执行令牌
     * @param code    错误码
     * @param message 异常摘要（脱敏后落库）
     */
    @Transactional(rollbackFor = Exception.class)
    public void finalizeFailure(String id, String tenantId, String token, String code, String message) {
        int rows = executions.update(null, new LambdaUpdateWrapper<ExecutionEntity>()
                .eq(ExecutionEntity::getId, id)
                .eq(ExecutionEntity::getTenantId, tenantId)
                .eq(ExecutionEntity::getExecutionToken, token)
                .in(ExecutionEntity::getStatus, ExecutionStatus.EXECUTING, ExecutionStatus.VERIFYING)
                .set(ExecutionEntity::getStatus, ExecutionStatus.FAILED)
                .set(ExecutionEntity::getErrorCode, code)
                .set(ExecutionEntity::getCompletedAt, LocalDateTime.now(ZoneOffset.UTC))
                .set(ExecutionEntity::getObservationNote, message));
        if (rows != 1) {
            log.warn("执行记录 {} 失败兜底跳过，影响行数 {}", id, rows);
        } else {
            terminate(id);
        }
    }

    /**
     * 初步对账通过后进入观察窗：VERIFYING → OBSERVING，记录观察窗截止时间与结论占位。
     *
     * @param id          执行记录 ID
     * @param tenantId    租户 ID
     * @param token       执行令牌
     * @param dueAt       观察窗截止时间
     * @param observation 观察窗结论占位说明
     */
    @Transactional(rollbackFor = Exception.class)
    public void enterObservation(String id, String tenantId, String token,
                                 LocalDateTime dueAt, String observation) {
        int rows = executions.update(null, new LambdaUpdateWrapper<ExecutionEntity>()
                .eq(ExecutionEntity::getId, id)
                .eq(ExecutionEntity::getTenantId, tenantId)
                .eq(ExecutionEntity::getExecutionToken, token)
                .eq(ExecutionEntity::getStatus, ExecutionStatus.VERIFYING)
                .set(ExecutionEntity::getStatus, ExecutionStatus.OBSERVING)
                .set(ExecutionEntity::getObservationDueAt, dueAt)
                .set(ExecutionEntity::getObservationNote, observation));
        if (rows != 1) {
            log.warn("观察窗入窗记录 {} 跳过，影响行数 {}", id, rows);
        } else {
            publish(id);
        }
    }

    /**
     * 观察窗复检结论落终态：OBSERVING → SUCCEEDED / FAILED。
     *
     * @param id          执行记录 ID
     * @param tenantId    租户 ID
     * @param token       执行令牌
     * @param succeeded   复检是否通过
     * @param code        结论码
     * @param observation 观察窗结论说明
     */
    @Transactional(rollbackFor = Exception.class)
    public void finalizeObservation(String id, String tenantId, String token,
                                     boolean succeeded, String code, String observation) {
        String target = succeeded ? ExecutionStatus.SUCCEEDED : ExecutionStatus.FAILED;
        int rows = executions.update(null, new LambdaUpdateWrapper<ExecutionEntity>()
                .eq(ExecutionEntity::getId, id)
                .eq(ExecutionEntity::getTenantId, tenantId)
                .eq(ExecutionEntity::getExecutionToken, token)
                .eq(ExecutionEntity::getStatus, ExecutionStatus.OBSERVING)
                .set(ExecutionEntity::getStatus, target)
                .set(ExecutionEntity::getErrorCode, code)
                .set(ExecutionEntity::getCompletedAt, LocalDateTime.now(ZoneOffset.UTC))
                .set(ExecutionEntity::getObservationNote, observation));
        if (rows != 1) {
            log.warn("观察窗终态记录 {} 回写跳过，影响行数 {}", id, rows);
        } else {
            terminate(id);
        }
    }

    /**
     * 抢占补偿权：FAILED → COMPENSATING，记录补偿触发人与开始时间，重置尝试次数。
     *
     * @param execution 失败记录
     * @param username  当前登录用户
     */
    @Transactional(rollbackFor = Exception.class)
    public void claimForCompensation(ExecutionEntity execution, String username) {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        int rows = executions.update(null, new LambdaUpdateWrapper<ExecutionEntity>()
                .eq(ExecutionEntity::getId, execution.getId())
                .eq(ExecutionEntity::getTenantId, execution.getTenantId())
                .eq(ExecutionEntity::getStatus, ExecutionStatus.FAILED)
                .set(ExecutionEntity::getStatus, ExecutionStatus.COMPENSATING)
                .set(ExecutionEntity::getExecutedBy, username)
                .set(ExecutionEntity::getStartedAt, now)
                .set(ExecutionEntity::getOwnerInstance, instanceIdentity.id())
                .set(ExecutionEntity::getLeaseExpireAt, leaseExpireAt())
                .set(ExecutionEntity::getCancelRequested, false)
                .set(ExecutionEntity::getCompensateAttempts, 0));
        requireOne(rows);
        publish(execution.getId());
    }

    /**
     * 观察窗未通过后自动抢占补偿权：OBSERVING → COMPENSATING，记录补偿触发人与开始时间，重置尝试次数。
     *
     * @param execution 观察中的执行记录
     * @param username  补偿触发标识（系统自动触发为 system）
     */
    @Transactional(rollbackFor = Exception.class)
    public void claimObservationForCompensation(ExecutionEntity execution, String username) {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        int rows = executions.update(null, new LambdaUpdateWrapper<ExecutionEntity>()
                .eq(ExecutionEntity::getId, execution.getId())
                .eq(ExecutionEntity::getTenantId, execution.getTenantId())
                .eq(ExecutionEntity::getStatus, ExecutionStatus.OBSERVING)
                .set(ExecutionEntity::getStatus, ExecutionStatus.COMPENSATING)
                .set(ExecutionEntity::getExecutedBy, username)
                .set(ExecutionEntity::getStartedAt, now)
                .set(ExecutionEntity::getOwnerInstance, instanceIdentity.id())
                .set(ExecutionEntity::getLeaseExpireAt, leaseExpireAt())
                .set(ExecutionEntity::getCancelRequested, false)
                .set(ExecutionEntity::getCompensateAttempts, 0));
        requireOne(rows);
        publish(execution.getId());
    }

    /**
     * 补偿失败后持久化一次尝试计数，返回更新后的尝试次数；记录已离开补偿中时不更新。
     *
     * @param id       执行记录 ID
     * @param tenantId 租户 ID
     * @param token    执行令牌
     * @return 更新后的补偿尝试次数；未匹配到时返回当前次数兜底
     */
    @Transactional(rollbackFor = Exception.class)
    public int incrementCompensateAttempt(String id, String tenantId, String token) {
        ExecutionEntity current = executions.selectById(id);
        int currentAttempts = current == null || current.getCompensateAttempts() == null
                ? 0 : current.getCompensateAttempts();
        int next = currentAttempts + 1;
        int rows = executions.update(null, new LambdaUpdateWrapper<ExecutionEntity>()
                .eq(ExecutionEntity::getId, id)
                .eq(ExecutionEntity::getTenantId, tenantId)
                .eq(ExecutionEntity::getExecutionToken, token)
                .eq(ExecutionEntity::getStatus, ExecutionStatus.COMPENSATING)
                .set(ExecutionEntity::getCompensateAttempts, next));
        if (rows != 1) {
            log.warn("补偿尝试计数记录 {} 回写跳过，影响行数 {}", id, rows);
            return currentAttempts;
        }
        publish(id);
        return next;
    }

    /**
     * 续期租约：仅当记录仍在在途状态且归属当前实例时刷新到期时刻，避免其他实例抢占的记录被续期。
     *
     * @param id       执行记录 ID
     * @param tenantId 租户 ID
     * @param token    执行令牌
     * @return 影响行数；0 表示记录已离开在途或归属其他实例
     */
    @Transactional(rollbackFor = Exception.class)
    public int renewLease(String id, String tenantId, String token) {
        return executions.update(null, new LambdaUpdateWrapper<ExecutionEntity>()
                .eq(ExecutionEntity::getId, id)
                .eq(ExecutionEntity::getTenantId, tenantId)
                .eq(ExecutionEntity::getExecutionToken, token)
                .eq(ExecutionEntity::getOwnerInstance, instanceIdentity.id())
                .in(ExecutionEntity::getStatus, ExecutionStatus.EXECUTING,
                        ExecutionStatus.VERIFYING, ExecutionStatus.COMPENSATING)
                .set(ExecutionEntity::getLeaseExpireAt, leaseExpireAt()));
    }

    /**
     * 置人工取消请求标志：非终态记录标记 cancelRequested，后台任务在步骤间隙协同停止。
     * 不直接落取消终态，是否撤销已发出的外部动作由后台任务与适配器边界决定。
     *
     * @param id       执行记录 ID
     * @param tenantId 租户 ID
     * @return 影响行数；0 表示记录已终态或不可取消
     */
    @Transactional(rollbackFor = Exception.class)
    public int requestCancel(String id, String tenantId) {
        int rows = executions.update(null, new LambdaUpdateWrapper<ExecutionEntity>()
                .eq(ExecutionEntity::getId, id)
                .eq(ExecutionEntity::getTenantId, tenantId)
                .notIn(ExecutionEntity::getStatus, ExecutionStatus.isTerminalList())
                .set(ExecutionEntity::getCancelRequested, true));
        if (rows == 1) {
            publish(id);
        }
        return rows;
    }

    /**
     * 后台任务协同停止后落取消终态：在途状态 → CANCELED，记录完成时间与取消说明。
     *
     * @param id       执行记录 ID
     * @param tenantId 租户 ID
     * @param token    执行令牌
     * @param note     取消说明，为空用默认说明
     */
    @Transactional(rollbackFor = Exception.class)
    public void finalizeCanceled(String id, String tenantId, String token, String note) {
        int rows = executions.update(null, new LambdaUpdateWrapper<ExecutionEntity>()
                .eq(ExecutionEntity::getId, id)
                .eq(ExecutionEntity::getTenantId, tenantId)
                .eq(ExecutionEntity::getExecutionToken, token)
                .in(ExecutionEntity::getStatus, ExecutionStatus.EXECUTING,
                        ExecutionStatus.VERIFYING, ExecutionStatus.COMPENSATING)
                .set(ExecutionEntity::getStatus, ExecutionStatus.CANCELED)
                .set(ExecutionEntity::getCompletedAt, LocalDateTime.now(ZoneOffset.UTC))
                .set(ExecutionEntity::getObservationNote, note == null || note.isBlank() ? CANCELED_NOTE : note));
        if (rows != 1) {
            log.warn("取消终态记录 {} 回写跳过，影响行数 {}", id, rows);
        } else {
            terminate(id);
        }
    }

    /**
     * 补偿任务提交被线程池拒绝时，把已抢占的记录退回失败终态，便于人工稍后重新决定。
     *
     * @param id       执行记录 ID
     * @param tenantId 租户 ID
     * @param token    执行令牌
     * @return 回滚影响行数
     */
    @Transactional(rollbackFor = Exception.class)
    public int rollbackCompensationToFailed(String id, String tenantId, String token) {
        int rows = executions.update(null, new LambdaUpdateWrapper<ExecutionEntity>()
                .eq(ExecutionEntity::getId, id)
                .eq(ExecutionEntity::getTenantId, tenantId)
                .eq(ExecutionEntity::getExecutionToken, token)
                .eq(ExecutionEntity::getStatus, ExecutionStatus.COMPENSATING)
                .set(ExecutionEntity::getStatus, ExecutionStatus.FAILED)
                .set(ExecutionEntity::getExecutedBy, null)
                .set(ExecutionEntity::getStartedAt, null));
        if (rows == 1) {
            publish(id);
        }
        return rows;
    }

    /**
     * 补偿结论落终态：COMPENSATING → COMPENSATED / FAILED。
     *
     * @param id          执行记录 ID
     * @param tenantId    租户 ID
     * @param token       执行令牌
     * @param succeeded   补偿是否通过
     * @param code        结论码
     * @param observation 补偿结论说明
     */
    @Transactional(rollbackFor = Exception.class)
    public void finalizeCompensation(String id, String tenantId, String token,
                                     boolean succeeded, String code, String observation) {
        String target = succeeded ? ExecutionStatus.COMPENSATED : ExecutionStatus.FAILED;
        int rows = executions.update(null, new LambdaUpdateWrapper<ExecutionEntity>()
                .eq(ExecutionEntity::getId, id)
                .eq(ExecutionEntity::getTenantId, tenantId)
                .eq(ExecutionEntity::getExecutionToken, token)
                .eq(ExecutionEntity::getStatus, ExecutionStatus.COMPENSATING)
                .set(ExecutionEntity::getStatus, target)
                .set(ExecutionEntity::getErrorCode, code)
                .set(ExecutionEntity::getCompletedAt, LocalDateTime.now(ZoneOffset.UTC))
                .set(ExecutionEntity::getObservationNote, observation == null ? COMPENSATION_NOTE : observation));
        if (rows != 1) {
            // 记录已被并发迁移到终态：不覆盖既有结论。
            log.warn("补偿记录 {} 终态回写跳过，影响行数 {}", id, rows);
        } else {
            terminate(id);
        }
    }

    /**
     * 启动兜底：把上次进程遗留的执行中 / 验证中 / 观察中记录标记为 UNKNOWN（结果未知，转人工）。
     *
     * @param hanging 遗留记录列表
     */
    @Transactional(rollbackFor = Exception.class)
    public void markInterrupted(Collection<ExecutionEntity> hanging) {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        for (ExecutionEntity execution : hanging) {
            executions.update(null, new LambdaUpdateWrapper<ExecutionEntity>()
                    .eq(ExecutionEntity::getId, execution.getId())
                    .eq(ExecutionEntity::getTenantId, execution.getTenantId())
                    .in(ExecutionEntity::getStatus, ExecutionStatus.EXECUTING,
                            ExecutionStatus.VERIFYING, ExecutionStatus.OBSERVING,
                            ExecutionStatus.COMPENSATING)
                    .set(ExecutionEntity::getStatus, ExecutionStatus.UNKNOWN)
                    .set(ExecutionEntity::getErrorCode, "EXECUTION_INTERRUPTED")
                    .set(ExecutionEntity::getCompletedAt, now)
                    .set(ExecutionEntity::getObservationNote, INTERRUPTED_NOTE));
            terminate(execution.getId());
        }
    }

    private void requireOne(int rows) {
        if (rows != 1) throw new BusinessException(ErrorCode.EXECUTION_STATE_INVALID);
    }

    /** 发布变更信号，通知订阅者刷新详情快照。 */
    private void publish(String executionId) {
        eventBus.publish(executionId);
    }

    /** 终态回写后发布信号并关闭订阅流。 */
    private void terminate(String executionId) {
        eventBus.publish(executionId);
        eventBus.complete(executionId);
    }
}
