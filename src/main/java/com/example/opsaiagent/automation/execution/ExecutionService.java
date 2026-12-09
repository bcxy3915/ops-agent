package com.example.opsaiagent.automation.execution;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.example.opsaiagent.automation.execution.dto.ExecutionDetail;
import com.example.opsaiagent.automation.execution.dto.ExecutionSummary;
import com.example.opsaiagent.automation.execution.dto.StepView;
import com.example.opsaiagent.automation.recommendation.RecommendationEntity;
import com.example.opsaiagent.automation.recommendation.RecommendationMapper;
import com.example.opsaiagent.common.error.ErrorCode;
import com.example.opsaiagent.exception.BusinessException;
import com.example.opsaiagent.inspection.service.InspectionService;
import com.example.opsaiagent.rbac.service.DataScope;
import com.example.opsaiagent.security.util.SecurityUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/**
 * 受控变更执行服务。
 * 建议审核通过只是准入条件；进入执行器仍需 dry-run 预览 + 二次批准。
 * 部署 / 回退编排提交到专用线程池后台执行，接口在抢占成功后立即返回执行中状态，前端轮询终态。
 */
@Service
public class ExecutionService {

    private static final Set<String> LISTABLE_STATUS = Set.of(
            ExecutionStatus.PENDING_DRYRUN, ExecutionStatus.DRY_RUN_READY, ExecutionStatus.APPROVED,
            ExecutionStatus.EXECUTING, ExecutionStatus.VERIFYING, ExecutionStatus.OBSERVING,
            ExecutionStatus.SUCCEEDED, ExecutionStatus.FAILED, ExecutionStatus.COMPENSATING,
            ExecutionStatus.COMPENSATED, ExecutionStatus.CANCELED, ExecutionStatus.UNKNOWN);

    private final ExecutionMapper executions;
    private final ExecutionStepMapper steps;
    private final RecommendationMapper recommendations;
    private final ExecutionOrchestrator orchestrator;
    private final InspectionService inspection;
    private final DataScope scope;
    private final ObjectMapper mapper;
    private final ExecutionStateWriter stateWriter;
    private final ExecutionRunner runner;
    private final CompensationRunner compensationRunner;
    private final Executor executor;

    public ExecutionService(ExecutionMapper executions,
                             ExecutionStepMapper steps,
                             RecommendationMapper recommendations,
                             ExecutionOrchestrator orchestrator,
                             InspectionService inspection,
                             DataScope scope,
                             ObjectMapper mapper,
                             ExecutionStateWriter stateWriter,
                             ExecutionRunner runner,
                             CompensationRunner compensationRunner,
                             @Qualifier("executionExecutor") Executor executor) {
        this.executions = executions;
        this.steps = steps;
        this.recommendations = recommendations;
        this.orchestrator = orchestrator;
        this.inspection = inspection;
        this.scope = scope;
        this.mapper = mapper;
        this.stateWriter = stateWriter;
        this.runner = runner;
        this.compensationRunner = compensationRunner;
        this.executor = executor;
    }

    /**
     * 由审核通过的可执行建议生成执行记录（待预览状态）；不触发任何预检。
     * @param recommendationId 来源建议 ID
     * @param deployMode 部署方式：LOCAL 已支持，CONTAINER / CLOUD 预留未接入
     * @return 执行详情
     */
    @Transactional(rollbackFor = Exception.class)
    public ExecutionDetail prepareFromRecommendation(String recommendationId, String deployMode) {
        String mode = (deployMode == null || deployMode.isBlank()) ? ExecutionStatus.DEPLOY_LOCAL : deployMode;
        if (!ExecutionStatus.SUPPORTED_DEPLOY_MODES.contains(mode)) {
            throw new BusinessException(ErrorCode.EXECUTION_DEPLOY_MODE_UNSUPPORTED,
                    "部署方式 " + mode + " 暂未接入，当前仅支持本机部署（LOCAL）");
        }
        RecommendationEntity recommendation = visibleRecommendation(recommendationId);
        if (!"APPROVED".equals(recommendation.getStatus())) {
            throw new BusinessException(ErrorCode.EXECUTION_STATE_INVALID, "建议尚未审核通过，不能进入执行");
        }
        if (!ExecutionStatus.EXECUTABLE_ACTIONS.contains(recommendation.getActionType())) {
            throw new BusinessException(ErrorCode.EXECUTION_STATE_INVALID, "该建议类型不进入受控执行器");
        }
        ensureNoActiveExecution(recommendation.getId());

        ExecutionEntity execution = new ExecutionEntity();
        execution.setId(UUID.randomUUID().toString().replace("-", ""));
        execution.setTenantId(recommendation.getTenantId());
        execution.setDeptId(recommendation.getDeptId());
        execution.setServiceId(recommendation.getServiceId());
        execution.setRecommendationId(recommendation.getId());
        execution.setTaskId(recommendation.getTaskId());
        execution.setActionType(recommendation.getActionType());
        execution.setDeployMode(mode);
        execution.setStatus(ExecutionStatus.PENDING_DRYRUN);
        execution.setSummary(recommendation.getSummary());
        execution.setRootCause(recommendation.getRootCause());
        execution.setLocationType(recommendation.getLocationType());
        execution.setLocationCode(recommendation.getLocationCode());
        execution.setPreparedBy(SecurityUtils.getCurrentUsername());
        execution.setExecutionToken(UUID.randomUUID().toString().replace("-", ""));
        execution.setCreatedAt(LocalDateTime.now(ZoneOffset.UTC));
        requireOne(executions.insert(execution));
        return detail(execution.getId());
    }

    /**
     * 生成 dry-run 预览：REDEPLOY 需已登记产物；执行只读预检并落预检、产物校验步骤。
     * @param executionId 执行记录 ID
     * @return 更新后的执行详情
     */
    @Transactional(rollbackFor = Exception.class)
    public ExecutionDetail dryRun(String executionId) {
        ExecutionEntity execution = visible(executionId);
        if (!ExecutionStatus.PENDING_DRYRUN.equals(execution.getStatus())) {
            throw new BusinessException(ErrorCode.EXECUTION_STATE_INVALID, "仅待预览的记录可生成预览");
        }
        if ("REDEPLOY".equals(execution.getActionType())
                && (execution.getArtifactName() == null || execution.getArtifactName().isBlank())) {
            throw new BusinessException(ErrorCode.EXECUTION_ARTIFACT_REQUIRED, "重新部署需先上传修复 jar 产物");
        }
        orchestrator.prepare(execution);
        requireOne(executions.update(null, new LambdaUpdateWrapper<ExecutionEntity>()
                .eq(ExecutionEntity::getId, execution.getId())
                .eq(ExecutionEntity::getTenantId, execution.getTenantId())
                .eq(ExecutionEntity::getStatus, ExecutionStatus.PENDING_DRYRUN)
                .set(ExecutionEntity::getStatus, ExecutionStatus.DRY_RUN_READY)
                .set(ExecutionEntity::getDryRunAt, LocalDateTime.now(ZoneOffset.UTC))));
        return detail(executionId);
    }

    /**
     * 执行二次批准；批准后才允许触发变更。
     * @param executionId 执行记录 ID
     * @param comment 批准意见，可选
     * @return 更新后的执行详情
     */
    @Transactional(rollbackFor = Exception.class)
    public ExecutionDetail approve(String executionId, String comment) {
        ExecutionEntity execution = visible(executionId);
        if (!ExecutionStatus.DRY_RUN_READY.equals(execution.getStatus())) {
            throw new BusinessException(ErrorCode.EXECUTION_STATE_INVALID, "仅待二次批准的记录可批准");
        }
        if ("REDEPLOY".equals(execution.getActionType())
                && (execution.getArtifactName() == null || execution.getArtifactName().isBlank())) {
            throw new BusinessException(ErrorCode.EXECUTION_ARTIFACT_REQUIRED, "重新部署缺少产物，请先上传修复 jar");
        }
        String username = requireUsername();
        requireOne(executions.update(null, new LambdaUpdateWrapper<ExecutionEntity>()
                .eq(ExecutionEntity::getId, execution.getId())
                .eq(ExecutionEntity::getTenantId, execution.getTenantId())
                .eq(ExecutionEntity::getStatus, ExecutionStatus.DRY_RUN_READY)
                .set(ExecutionEntity::getStatus, ExecutionStatus.APPROVED)
                .set(ExecutionEntity::getApprovedBy, username)
                .set(ExecutionEntity::getApprovedAt, LocalDateTime.now(ZoneOffset.UTC))
                .set(ExecutionEntity::getApproveComment, comment)));
        return detail(executionId);
    }

    /**
     * 触发受控执行：先条件抢占 APPROVED → EXECUTING，再把部署 / 验证编排提交到专用线程池后台执行。
     * 接口在派发成功后立即返回执行中状态；编排结论由后台任务回写终态，前端轮询获取。
     *
     * @param executionId 执行记录 ID
     * @return 执行中状态的执行详情
     */
    public ExecutionDetail execute(String executionId) {
        ExecutionEntity execution = visible(executionId);
        if (!ExecutionStatus.APPROVED.equals(execution.getStatus())) {
            throw new BusinessException(ErrorCode.EXECUTION_NOT_APPROVED, "执行尚未通过二次批准");
        }
        String username = requireUsername();
        stateWriter.claimForExecution(execution, username);
        try {
            executor.execute(() -> runner.run(execution.getId(), execution.getTenantId(),
                    execution.getExecutionToken()));
        } catch (RejectedExecutionException ex) {
            stateWriter.rollbackToApproved(execution.getId(), execution.getTenantId(),
                    execution.getExecutionToken());
            throw new BusinessException(ErrorCode.EXECUTION_DISPATCH_FAILED, "执行线程繁忙，请稍后重试", ex);
        }
        return detail(executionId);
    }

    /**
     * 触发补偿：仅 REDEPLOY 失败记录可补偿。条件抢占 FAILED → COMPENSATING 后，
     * 把回退与补偿后对账提交到专用线程池后台执行，接口立即返回补偿中状态。
     *
     * @param executionId 执行记录 ID
     * @return 补偿中状态的执行详情
     */
    public ExecutionDetail compensate(String executionId) {
        ExecutionEntity execution = visible(executionId);
        if (!ExecutionStatus.FAILED.equals(execution.getStatus())) {
            throw new BusinessException(ErrorCode.EXECUTION_STATE_INVALID, "仅失败记录可触发补偿");
        }
        if (!"REDEPLOY".equals(execution.getActionType())) {
            throw new BusinessException(ErrorCode.EXECUTION_COMPENSATION_NOT_SUPPORTED,
                    "回退类动作失败不提供自动补偿，请人工接管");
        }
        String username = requireUsername();
        stateWriter.claimForCompensation(execution, username);
        try {
            executor.execute(() -> compensationRunner.run(execution.getId(), execution.getTenantId(),
                    execution.getExecutionToken()));
        } catch (RejectedExecutionException ex) {
            stateWriter.rollbackCompensationToFailed(execution.getId(), execution.getTenantId(),
                    execution.getExecutionToken());
            throw new BusinessException(ErrorCode.EXECUTION_DISPATCH_FAILED, "补偿任务提交失败，请稍后重试", ex);
        }
        return detail(executionId);
    }

    /**
     * 取消尚未进入外部动作的执行记录；在途记录置取消请求，由后台任务在步骤间隙协同停止。
     *
     * @param executionId 执行记录 ID
     * @param comment     取消意见，可选
     * @return 更新后的执行详情
     */
    @Transactional(rollbackFor = Exception.class)
    public ExecutionDetail cancel(String executionId, String comment) {
        ExecutionEntity execution = visible(executionId);
        if (ExecutionStatus.isTerminal(execution.getStatus())) {
            throw new BusinessException(ErrorCode.EXECUTION_STATE_INVALID, "终态记录不能取消");
        }
        if (isBeforeDispatch(execution.getStatus())) {
            requireOne(executions.update(null, new LambdaUpdateWrapper<ExecutionEntity>()
                    .eq(ExecutionEntity::getId, execution.getId())
                    .eq(ExecutionEntity::getTenantId, execution.getTenantId())
                    .notIn(ExecutionEntity::getStatus, ExecutionStatus.isTerminalList())
                    .set(ExecutionEntity::getStatus, ExecutionStatus.CANCELED)
                    .set(ExecutionEntity::getCompletedAt, LocalDateTime.now(ZoneOffset.UTC))));
            return detail(executionId);
        }
        // 在途：不直接落终态，置取消请求；后台任务步骤间隙识别后落 CANCELED，已发出的外部动作不保证撤销。
        requireOne(stateWriter.requestCancel(execution.getId(), execution.getTenantId()));
        return detail(executionId);
    }

    /** 是否已派发后台任务之前（可直接取消，无在途动作可中断）。 */
    private boolean isBeforeDispatch(String status) {
        return ExecutionStatus.PENDING_DRYRUN.equals(status)
                || ExecutionStatus.DRY_RUN_READY.equals(status)
                || ExecutionStatus.APPROVED.equals(status);
    }

    /**
     * 查询可见执行详情。
     * @param executionId 执行记录 ID
     * @return 执行详情
     */
    public ExecutionDetail detail(String executionId) {
        return toDetail(visible(executionId));
    }

    /**
     * 列出可见执行记录，可按服务与状态过滤。
     * @param serviceId 可选服务 ID
     * @param status 可选状态
     * @param limit 上限 1～50
     * @return 执行摘要列表，最新优先
     */
    public List<ExecutionSummary> list(String serviceId, String status, int limit) {
        if (limit < 1 || limit > 50) throw new BusinessException(ErrorCode.INVALID_PARAMETER);
        if (status != null && !status.isBlank() && !LISTABLE_STATUS.contains(status)) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER);
        }
        var query = visibleQuery();
        if (serviceId != null && !serviceId.isBlank()) query.eq(ExecutionEntity::getServiceId, serviceId);
        if (status != null && !status.isBlank()) query.eq(ExecutionEntity::getStatus, status);
        query.orderByDesc(ExecutionEntity::getCreatedAt).orderByDesc(ExecutionEntity::getId).last("LIMIT " + limit);
        return executions.selectList(query).stream().map(this::toSummary).toList();
    }

    /**
     * 登记部署产物元数据（由制品上传流程在文件落盘并校验 SHA-256 后调用）。
     * 仅待预览状态且 REDEPLOY 动作可登记；重复登记以最新一次为准。
     * @param executionId 执行记录 ID
     * @param artifactName 产物文件名（白名单字符）
     * @param size 字节数
     * @param digest SHA-256 校验值
     * @param note 版本说明，可选
     * @return 更新后的执行详情
     */
    @Transactional(rollbackFor = Exception.class)
    public ExecutionDetail registerArtifact(String executionId, String artifactName, long size,
                                            String digest, String note) {
        ExecutionEntity execution = visible(executionId);
        if (!"REDEPLOY".equals(execution.getActionType())) {
            throw new BusinessException(ErrorCode.EXECUTION_STATE_INVALID, "回退类动作不使用上传产物");
        }
        if (!ExecutionStatus.PENDING_DRYRUN.equals(execution.getStatus())) {
            throw new BusinessException(ErrorCode.EXECUTION_STATE_INVALID, "仅待预览的记录可上传产物");
        }
        requireOne(executions.update(null, new LambdaUpdateWrapper<ExecutionEntity>()
                .eq(ExecutionEntity::getId, execution.getId())
                .eq(ExecutionEntity::getTenantId, execution.getTenantId())
                .eq(ExecutionEntity::getStatus, ExecutionStatus.PENDING_DRYRUN)
                .set(ExecutionEntity::getArtifactName, artifactName)
                .set(ExecutionEntity::getArtifactSize, size)
                .set(ExecutionEntity::getArtifactDigest, digest)
                .set(ExecutionEntity::getArtifactNote, note)));
        return detail(executionId);
    }

    /** 同一建议不允许存在非终态执行记录。 */
    private void ensureNoActiveExecution(String recommendationId) {
        Long active = executions.selectCount(new LambdaQueryWrapper<ExecutionEntity>()
                .eq(ExecutionEntity::getRecommendationId, recommendationId)
                .notIn(ExecutionEntity::getStatus, ExecutionStatus.isTerminalList()));
        if (active != null && active > 0) {
            throw new BusinessException(ErrorCode.EXECUTION_STATE_INVALID, "该建议已存在进行中的执行记录");
        }
    }

    private RecommendationEntity visibleRecommendation(String recommendationId) {
        String tenant = scope.tenantId();
        if (tenant == null || tenant.isBlank()) throw new BusinessException(ErrorCode.TENANT_REQUIRED);
        var query = new LambdaQueryWrapper<RecommendationEntity>().eq(RecommendationEntity::getId, recommendationId);
        if (!scope.isPlatformTenant()) {
            query.eq(RecommendationEntity::getTenantId, tenant);
            if (scope.deptId() != null) {
                List<Long> departments = scope.visibleDeptIds();
                if (departments.isEmpty()) throw new BusinessException(ErrorCode.RECOMMENDATION_NOT_FOUND);
                query.in(RecommendationEntity::getDeptId, departments);
            }
        }
        RecommendationEntity recommendation = recommendations.selectOne(query);
        if (recommendation == null) throw new BusinessException(ErrorCode.RECOMMENDATION_NOT_FOUND);
        inspection.requireVisibleService(recommendation.getServiceId());
        return recommendation;
    }

    private ExecutionEntity visible(String executionId) {
        var query = visibleQuery().eq(ExecutionEntity::getId, executionId);
        ExecutionEntity execution = executions.selectOne(query);
        if (execution == null) throw new BusinessException(ErrorCode.EXECUTION_NOT_FOUND);
        inspection.requireVisibleService(execution.getServiceId());
        return execution;
    }

    private LambdaQueryWrapper<ExecutionEntity> visibleQuery() {
        String tenant = scope.tenantId();
        if (tenant == null || tenant.isBlank()) throw new BusinessException(ErrorCode.TENANT_REQUIRED);
        var query = new LambdaQueryWrapper<ExecutionEntity>();
        if (!scope.isPlatformTenant()) {
            query.eq(ExecutionEntity::getTenantId, tenant);
            if (scope.deptId() != null) {
                List<Long> departments = scope.visibleDeptIds();
                if (departments.isEmpty()) query.apply("1 = 0");
                else query.in(ExecutionEntity::getDeptId, departments);
            }
        }
        return query;
    }

    private ExecutionSummary toSummary(ExecutionEntity e) {
        return new ExecutionSummary(e.getId(), e.getServiceId(), e.getRecommendationId(), e.getTaskId(),
                e.getActionType(), e.getDeployMode(), e.getStatus(), e.getSummary(), e.getTargetVersion(),
                e.getPreparedBy(), e.getApprovedBy(), e.getCreatedAt(), e.getCompletedAt());
    }

    private ExecutionDetail toDetail(ExecutionEntity e) {
        List<StepView> stepViews = steps.selectList(new LambdaQueryWrapper<ExecutionStepEntity>()
                .eq(ExecutionStepEntity::getExecutionId, e.getId())
                .orderByAsc(ExecutionStepEntity::getStepNo))
                .stream().map(this::toStepView).toList();
        return new ExecutionDetail(e.getId(), e.getServiceId(), e.getRecommendationId(), e.getTaskId(),
                e.getActionType(), e.getDeployMode(), e.getStatus(), e.getSummary(), e.getRootCause(), e.getLocationType(),
                e.getLocationCode(), e.getTargetVersion(), e.getArtifactName(), e.getArtifactSize(),
                e.getArtifactDigest(), e.getArtifactNote(), e.getPreparedBy(), e.getDryRunAt(),
                e.getApprovedBy(), e.getApprovedAt(), e.getApproveComment(), e.getObservationNote(),
                e.getObservationDueAt(), e.getCreatedAt(), e.getCompletedAt(), stepViews);
    }

    private StepView toStepView(ExecutionStepEntity step) {
        List<ChangeAdapter.AdapterResult.CheckItem> checks = readChecks(step.getPayload());
        return new StepView(step.getAgent(), step.getSkill(), step.getStatus(), step.getMessage(),
                step.getErrorCode(), step.getStartedAt(), step.getCompletedAt(), checks);
    }

    @SuppressWarnings("unchecked")
    private List<ChangeAdapter.AdapterResult.CheckItem> readChecks(String payload) {
        if (payload == null || payload.isBlank()) return List.of();
        try {
            var list = mapper.readValue(payload, List.class);
            return list.stream().map(item -> mapper.convertValue(item, ChangeAdapter.AdapterResult.CheckItem.class)).toList();
        } catch (Exception e) {
            return List.of();
        }
    }

    private String requireUsername() {
        String username = SecurityUtils.getCurrentUsername();
        if (username == null || username.isBlank()) throw new BusinessException(ErrorCode.TENANT_REQUIRED);
        return username;
    }

    private void requireOne(int rows) {
        if (rows != 1) throw new BusinessException(ErrorCode.EXECUTION_STATE_INVALID);
    }
}
