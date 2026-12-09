package com.example.opsaiagent.automation.execution;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.example.opsaiagent.automation.recommendation.RecommendationEntity;
import com.example.opsaiagent.automation.recommendation.RecommendationMapper;
import com.example.opsaiagent.common.error.ErrorCode;
import com.example.opsaiagent.exception.BusinessException;
import com.example.opsaiagent.inspection.service.InspectionService;
import com.example.opsaiagent.rbac.service.DataScope;
import com.example.opsaiagent.security.util.SecurityUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 验证执行准入、部署方式门槛、产物登记与状态机边界，不连接数据库。 */
class ExecutionServiceTest {

    private final ExecutionMapper executions = mock(ExecutionMapper.class);
    private final ExecutionStepMapper steps = mock(ExecutionStepMapper.class);
    private final RecommendationMapper recommendations = mock(RecommendationMapper.class);
    private final ExecutionOrchestrator orchestrator = mock(ExecutionOrchestrator.class);
    private final InspectionService inspection = mock(InspectionService.class);
    private final DataScope scope = mock(DataScope.class);
    private final ExecutionStateWriter stateWriter = mock(ExecutionStateWriter.class);
    private final ExecutionRunner runner = mock(ExecutionRunner.class);
    private final CompensationRunner compensationRunner = mock(CompensationRunner.class);
    private final Executor executor = mock(Executor.class);
    private final ExecutionService service = new ExecutionService(executions, steps, recommendations,
            orchestrator, inspection, scope, new ObjectMapper(), stateWriter, runner, compensationRunner, executor);

    @BeforeAll
    static void initTableInfo() {
        var assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, ExecutionEntity.class);
        TableInfoHelper.initTableInfo(assistant, ExecutionStepEntity.class);
        TableInfoHelper.initTableInfo(assistant, RecommendationEntity.class);
    }

    @BeforeEach
    void setUpScope() {
        when(scope.tenantId()).thenReturn("t1");
        when(scope.isPlatformTenant()).thenReturn(true);
        when(scope.deptId()).thenReturn(null);
    }

    /**
     * 构造一条建议。
     * @param status 建议状态
     * @param actionType 动作类型
     * @return 建议实体
     */
    private RecommendationEntity recommendation(String status, String actionType) {
        var r = new RecommendationEntity();
        r.setId("rec-1");
        r.setTenantId("t1");
        r.setDeptId(1L);
        r.setServiceId("svc-1");
        r.setTaskId("task-1");
        r.setStatus(status);
        r.setActionType(actionType);
        r.setSummary("回退到上一稳定版本");
        return r;
    }

    /**
     * 构造执行记录。
     * @param status 执行状态
     * @param actionType 动作类型
     * @return 执行实体
     */
    private ExecutionEntity execution(String status, String actionType) {
        var e = new ExecutionEntity();
        e.setId("exec-1");
        e.setTenantId("t1");
        e.setDeptId(1L);
        e.setServiceId("svc-1");
        e.setRecommendationId("rec-1");
        e.setTaskId("task-1");
        e.setActionType(actionType);
        e.setDeployMode(ExecutionStatus.DEPLOY_LOCAL);
        e.setStatus(status);
        e.setExecutionToken("token-1");
        return e;
    }

    /**
     * 已通过的可执行建议生成待预览记录，不触发预检。
     * 无入参。
     */
    @Test
    void prepareCreatesPendingDryRunExecution() {
        when(recommendations.selectOne(any())).thenReturn(recommendation("APPROVED", "ROLLBACK"));
        when(executions.selectCount(any())).thenReturn(0L);
        when(executions.insert(any(ExecutionEntity.class))).thenReturn(1);
        when(executions.selectOne(any())).thenReturn(execution(ExecutionStatus.PENDING_DRYRUN, "ROLLBACK"));
        when(steps.selectList(any())).thenReturn(List.of());

        try (MockedStatic<SecurityUtils> sec = Mockito.mockStatic(SecurityUtils.class)) {
            sec.when(SecurityUtils::getCurrentUsername).thenReturn("ops-a");
            var detail = service.prepareFromRecommendation("rec-1", null);
            assertThat(detail.status()).isEqualTo(ExecutionStatus.PENDING_DRYRUN);
            assertThat(detail.actionType()).isEqualTo("ROLLBACK");
            assertThat(detail.deployMode()).isEqualTo(ExecutionStatus.DEPLOY_LOCAL);
        }
        Mockito.verify(orchestrator, Mockito.never()).prepare(any());
    }

    /**
     * 容器与云部署为预留方式，生成时即拒绝。
     * 无入参。
     */
    @Test
    void prepareRejectsReservedDeployMode() {
        assertThatThrownBy(() -> service.prepareFromRecommendation("rec-1", "CONTAINER"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.EXECUTION_DEPLOY_MODE_UNSUPPORTED);
        assertThatThrownBy(() -> service.prepareFromRecommendation("rec-1", "CLOUD"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.EXECUTION_DEPLOY_MODE_UNSUPPORTED);
    }

    /**
     * 未审核通过的建议不能进入执行器。
     * 无入参。
     */
    @Test
    void prepareRejectsNotApprovedRecommendation() {
        when(recommendations.selectOne(any())).thenReturn(recommendation("PENDING", "ROLLBACK"));
        assertThatThrownBy(() -> service.prepareFromRecommendation("rec-1", null))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.EXECUTION_STATE_INVALID);
    }

    /**
     * 非回退 / 部署类建议不进入受控执行器。
     * 无入参。
     */
    @Test
    void prepareRejectsNonExecutableAction() {
        when(recommendations.selectOne(any())).thenReturn(recommendation("APPROVED", "SQL_OPTIMIZE"));
        assertThatThrownBy(() -> service.prepareFromRecommendation("rec-1", null))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.EXECUTION_STATE_INVALID);
    }

    /**
     * 同一建议已有进行中执行记录时拒绝重复创建。
     * 无入参。
     */
    @Test
    void prepareRejectsDuplicateActiveExecution() {
        when(recommendations.selectOne(any())).thenReturn(recommendation("APPROVED", "ROLLBACK"));
        when(executions.selectCount(any())).thenReturn(1L);
        assertThatThrownBy(() -> service.prepareFromRecommendation("rec-1", null))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.EXECUTION_STATE_INVALID);
    }

    /**
     * 待预览记录执行 dry-run 后进入待二次批准。
     * 无入参。
     */
    @Test
    void dryRunTransitionsToReady() {
        when(executions.selectOne(any()))
                .thenReturn(execution(ExecutionStatus.PENDING_DRYRUN, "ROLLBACK"))
                .thenReturn(execution(ExecutionStatus.DRY_RUN_READY, "ROLLBACK"));
        when(executions.update(any(), any())).thenReturn(1);
        when(steps.selectList(any())).thenReturn(List.of());

        var detail = service.dryRun("exec-1");
        assertThat(detail.status()).isEqualTo(ExecutionStatus.DRY_RUN_READY);
        Mockito.verify(orchestrator).prepare(any());
    }

    /**
     * REDEPLOY 未上传产物时不能生成预览。
     * 无入参。
     */
    @Test
    void dryRunRejectsRedeployWithoutArtifact() {
        when(executions.selectOne(any())).thenReturn(execution(ExecutionStatus.PENDING_DRYRUN, "REDEPLOY"));
        assertThatThrownBy(() -> service.dryRun("exec-1"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.EXECUTION_ARTIFACT_REQUIRED);
    }

    /**
     * 非待预览状态不能生成预览。
     * 无入参。
     */
    @Test
    void dryRunRejectsNonPendingStatus() {
        when(executions.selectOne(any())).thenReturn(execution(ExecutionStatus.DRY_RUN_READY, "ROLLBACK"));
        assertThatThrownBy(() -> service.dryRun("exec-1"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.EXECUTION_STATE_INVALID);
    }

    /**
     * 上传产物登记元数据后，REDEPLOY 可继续预览。
     * 无入参。
     */
    @Test
    void registerArtifactForRedeploy() {
        var pending = execution(ExecutionStatus.PENDING_DRYRUN, "REDEPLOY");
        var registered = execution(ExecutionStatus.PENDING_DRYRUN, "REDEPLOY");
        registered.setArtifactName("fix.jar");
        registered.setArtifactSize(1024L);
        registered.setArtifactDigest("abc123");
        registered.setArtifactNote("修复版本");
        when(executions.selectOne(any()))
                .thenReturn(pending)
                .thenReturn(registered);
        when(executions.update(any(), any())).thenReturn(1);
        when(steps.selectList(any())).thenReturn(List.of());

        var detail = service.registerArtifact("exec-1", "fix.jar", 1024L, "abc123", "修复版本");
        assertThat(detail.artifactName()).isEqualTo("fix.jar");
        assertThat(detail.artifactDigest()).isEqualTo("abc123");
    }

    /**
     * 回退类动作不使用上传产物。
     * 无入参。
     */
    @Test
    void registerArtifactRejectsRollback() {
        when(executions.selectOne(any())).thenReturn(execution(ExecutionStatus.PENDING_DRYRUN, "ROLLBACK"));
        assertThatThrownBy(() -> service.registerArtifact("exec-1", "fix.jar", 1024L, "abc123", null))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.EXECUTION_STATE_INVALID);
    }

    /**
     * 待批准记录二次批准后进入待执行。
     * 无入参。
     */
    @Test
    void approveTransitionsToApproved() {
        when(executions.selectOne(any()))
                .thenReturn(execution(ExecutionStatus.DRY_RUN_READY, "ROLLBACK"))
                .thenReturn(execution(ExecutionStatus.APPROVED, "ROLLBACK"));
        when(executions.update(any(), any())).thenReturn(1);
        when(steps.selectList(any())).thenReturn(List.of());

        try (MockedStatic<SecurityUtils> sec = Mockito.mockStatic(SecurityUtils.class)) {
            sec.when(SecurityUtils::getCurrentUsername).thenReturn("admin-b");
            var detail = service.approve("exec-1", "同意回退");
            assertThat(detail.status()).isEqualTo(ExecutionStatus.APPROVED);
        }
    }

    /**
     * REDEPLOY 未登记产物时不能二次批准。
     * 无入参。
     */
    @Test
    void approveRejectsRedeployWithoutArtifact() {
        when(executions.selectOne(any())).thenReturn(execution(ExecutionStatus.DRY_RUN_READY, "REDEPLOY"));
        assertThatThrownBy(() -> service.approve("exec-1", "同意"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.EXECUTION_ARTIFACT_REQUIRED);
    }

    /**
     * 未二次批准的记录不能触发执行。
     * 无入参。
     */
    @Test
    void executeRejectsNotApproved() {
        when(executions.selectOne(any())).thenReturn(execution(ExecutionStatus.DRY_RUN_READY, "ROLLBACK"));
        assertThatThrownBy(() -> service.execute("exec-1"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.EXECUTION_NOT_APPROVED);
    }

    /**
     * 二次批准后触发执行：抢占为执行中并提交后台线程池，接口立即返回执行中状态；
     * 编排与终态回写由后台任务完成，服务层不直接调用编排器。
     * 无入参。
     */
    @Test
    void executeClaimsAndDispatchesToBackground() {
        when(executions.selectOne(any()))
                .thenReturn(execution(ExecutionStatus.APPROVED, "ROLLBACK"))
                .thenReturn(execution(ExecutionStatus.EXECUTING, "ROLLBACK"));
        when(steps.selectList(any())).thenReturn(List.of());

        try (MockedStatic<SecurityUtils> sec = Mockito.mockStatic(SecurityUtils.class)) {
            sec.when(SecurityUtils::getCurrentUsername).thenReturn("ops-a");
            var detail = service.execute("exec-1");
            assertThat(detail.status()).isEqualTo(ExecutionStatus.EXECUTING);
        }
        Mockito.verify(stateWriter).claimForExecution(any(), org.mockito.ArgumentMatchers.eq("ops-a"));
        Mockito.verify(executor).execute(any(Runnable.class));
        Mockito.verify(orchestrator, Mockito.never()).executeAndVerify(any());
    }

    /**
     * 后台线程池拒绝任务时，把记录退回待执行并抛出派发失败，不悬挂在执行中。
     * 无入参。
     */
    @Test
    void executeDispatchRejectedRollsBackToApproved() {
        when(executions.selectOne(any())).thenReturn(execution(ExecutionStatus.APPROVED, "ROLLBACK"));
        Mockito.doThrow(new RejectedExecutionException("queue full")).when(executor).execute(any(Runnable.class));

        try (MockedStatic<SecurityUtils> sec = Mockito.mockStatic(SecurityUtils.class)) {
            sec.when(SecurityUtils::getCurrentUsername).thenReturn("ops-a");
            assertThatThrownBy(() -> service.execute("exec-1"))
                    .isInstanceOf(BusinessException.class)
                    .extracting("errorCode").isEqualTo(ErrorCode.EXECUTION_DISPATCH_FAILED);
        }
        Mockito.verify(stateWriter).rollbackToApproved("exec-1", "t1", "token-1");
        Mockito.verify(orchestrator, Mockito.never()).executeAndVerify(any());
    }

    /**
     * 非失败状态记录不能触发补偿。
     * 无入参。
     */
    @Test
    void compensateRejectsNonFailedRecord() {
        when(executions.selectOne(any())).thenReturn(execution(ExecutionStatus.SUCCEEDED, "REDEPLOY"));
        assertThatThrownBy(() -> service.compensate("exec-1"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.EXECUTION_STATE_INVALID);
    }

    /**
     * 回退类动作失败不提供自动补偿，转人工接管。
     * 无入参。
     */
    @Test
    void compensateRejectsRollbackAction() {
        when(executions.selectOne(any())).thenReturn(execution(ExecutionStatus.FAILED, "ROLLBACK"));
        assertThatThrownBy(() -> service.compensate("exec-1"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.EXECUTION_COMPENSATION_NOT_SUPPORTED);
    }

    /**
     * 失败的重新部署触发补偿：抢占为补偿中并提交后台线程池，接口立即返回补偿中状态。
     * 无入参。
     */
    @Test
    void compensateClaimsAndDispatchesToBackground() {
        when(executions.selectOne(any()))
                .thenReturn(execution(ExecutionStatus.FAILED, "REDEPLOY"))
                .thenReturn(execution(ExecutionStatus.COMPENSATING, "REDEPLOY"));
        when(steps.selectList(any())).thenReturn(List.of());

        try (MockedStatic<SecurityUtils> sec = Mockito.mockStatic(SecurityUtils.class)) {
            sec.when(SecurityUtils::getCurrentUsername).thenReturn("ops-a");
            var detail = service.compensate("exec-1");
            assertThat(detail.status()).isEqualTo(ExecutionStatus.COMPENSATING);
        }
        Mockito.verify(stateWriter).claimForCompensation(any(), org.mockito.ArgumentMatchers.eq("ops-a"));
        Mockito.verify(executor).execute(any(Runnable.class));
        Mockito.verify(orchestrator, Mockito.never()).compensate(any());
    }

    /**
     * 补偿任务被线程池拒绝时，记录退回失败终态并抛出派发失败，不悬挂在补偿中。
     * 无入参。
     */
    @Test
    void compensateDispatchRejectedRollsBackToFailed() {
        when(executions.selectOne(any())).thenReturn(execution(ExecutionStatus.FAILED, "REDEPLOY"));
        Mockito.doThrow(new RejectedExecutionException("queue full")).when(executor).execute(any(Runnable.class));

        try (MockedStatic<SecurityUtils> sec = Mockito.mockStatic(SecurityUtils.class)) {
            sec.when(SecurityUtils::getCurrentUsername).thenReturn("ops-a");
            assertThatThrownBy(() -> service.compensate("exec-1"))
                    .isInstanceOf(BusinessException.class)
                    .extracting("errorCode").isEqualTo(ErrorCode.EXECUTION_DISPATCH_FAILED);
        }
        Mockito.verify(stateWriter).rollbackCompensationToFailed("exec-1", "t1", "token-1");
        Mockito.verify(orchestrator, Mockito.never()).compensate(any());
    }

    /**
     * 派发前的记录可直接取消落取消终态，不置后台取消请求。
     * 无入参。
     */
    @Test
    void cancelBeforeDispatchDirectlyMarkedCanceled() {
        when(executions.selectOne(any())).thenReturn(execution(ExecutionStatus.APPROVED, "ROLLBACK"));
        when(executions.update(any(), any())).thenReturn(1);
        when(steps.selectList(any())).thenReturn(List.of());

        service.cancel("exec-1", "放弃");

        Mockito.verify(executions).update(any(), any());
        Mockito.verify(stateWriter, Mockito.never()).requestCancel(any(), any());
    }

    /**
     * 在途记录取消只置取消请求，后台步骤间隙协同停止，接口不直接落取消终态。
     * 无入参。
     */
    @Test
    void cancelInFlightRecordsCancelRequest() {
        when(executions.selectOne(any())).thenReturn(execution(ExecutionStatus.EXECUTING, "ROLLBACK"));
        when(stateWriter.requestCancel(any(), any())).thenReturn(1);
        when(steps.selectList(any())).thenReturn(List.of());

        var detail = service.cancel("exec-1", "放弃");

        assertThat(detail.status()).isEqualTo(ExecutionStatus.EXECUTING);
        Mockito.verify(stateWriter).requestCancel("exec-1", "t1");
        Mockito.verify(executions, Mockito.never()).update(any(), any());
    }

    /**
     * 终态记录不能取消。
     * 无入参。
     */
    @Test
    void cancelRejectsTerminalExecution() {
        when(executions.selectOne(any())).thenReturn(execution(ExecutionStatus.SUCCEEDED, "ROLLBACK"));
        assertThatThrownBy(() -> service.cancel("exec-1", "放弃"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.EXECUTION_STATE_INVALID);
    }
}
