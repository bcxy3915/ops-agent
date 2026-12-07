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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 验证执行准入、状态门槛与二次批准边界，不连接数据库。 */
class ExecutionServiceTest {

    private final ExecutionMapper executions = mock(ExecutionMapper.class);
    private final ExecutionStepMapper steps = mock(ExecutionStepMapper.class);
    private final RecommendationMapper recommendations = mock(RecommendationMapper.class);
    private final ExecutionOrchestrator orchestrator = mock(ExecutionOrchestrator.class);
    private final InspectionService inspection = mock(InspectionService.class);
    private final DataScope scope = mock(DataScope.class);
    private final ExecutionService service = new ExecutionService(executions, steps, recommendations,
            orchestrator, inspection, scope, new ObjectMapper());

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
     * @return 执行实体
     */
    private ExecutionEntity execution(String status) {
        var e = new ExecutionEntity();
        e.setId("exec-1");
        e.setTenantId("t1");
        e.setDeptId(1L);
        e.setServiceId("svc-1");
        e.setRecommendationId("rec-1");
        e.setTaskId("task-1");
        e.setActionType("ROLLBACK");
        e.setStatus(status);
        e.setExecutionToken("token-1");
        return e;
    }

    /**
     * 已通过的可执行建议生成 dry-run 记录，状态进入待二次批准。
     * 无入参。
     */
    @Test
    void prepareCreatesDryRunReadyExecution() {
        when(recommendations.selectOne(any())).thenReturn(recommendation("APPROVED", "ROLLBACK"));
        when(executions.selectCount(any())).thenReturn(0L);
        when(executions.insert(any(ExecutionEntity.class))).thenReturn(1);
        when(executions.update(any(), any())).thenReturn(1);
        when(steps.selectList(any())).thenReturn(List.of());
        when(executions.selectOne(any())).thenReturn(execution(ExecutionStatus.DRY_RUN_READY));

        try (MockedStatic<SecurityUtils> sec = Mockito.mockStatic(SecurityUtils.class)) {
            sec.when(SecurityUtils::getCurrentUsername).thenReturn("ops-a");
            var detail = service.prepareFromRecommendation("rec-1");
            assertThat(detail.status()).isEqualTo(ExecutionStatus.DRY_RUN_READY);
            assertThat(detail.actionType()).isEqualTo("ROLLBACK");
        }
    }

    /**
     * 未审核通过的建议不能进入执行器。
     * 无入参。
     */
    @Test
    void prepareRejectsNotApprovedRecommendation() {
        when(recommendations.selectOne(any())).thenReturn(recommendation("PENDING", "ROLLBACK"));
        assertThatThrownBy(() -> service.prepareFromRecommendation("rec-1"))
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
        assertThatThrownBy(() -> service.prepareFromRecommendation("rec-1"))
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
        assertThatThrownBy(() -> service.prepareFromRecommendation("rec-1"))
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
                .thenReturn(execution(ExecutionStatus.DRY_RUN_READY))
                .thenReturn(execution(ExecutionStatus.APPROVED));
        when(executions.update(any(), any())).thenReturn(1);
        when(steps.selectList(any())).thenReturn(List.of());

        try (MockedStatic<SecurityUtils> sec = Mockito.mockStatic(SecurityUtils.class)) {
            sec.when(SecurityUtils::getCurrentUsername).thenReturn("admin-b");
            var detail = service.approve("exec-1", "同意回退");
            assertThat(detail.status()).isEqualTo(ExecutionStatus.APPROVED);
        }
    }

    /**
     * 未二次批准的记录不能触发执行。
     * 无入参。
     */
    @Test
    void executeRejectsNotApproved() {
        when(executions.selectOne(any())).thenReturn(execution(ExecutionStatus.DRY_RUN_READY));
        assertThatThrownBy(() -> service.execute("exec-1"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.EXECUTION_NOT_APPROVED);
    }

    /**
     * 编排验证通过后记录置为成功终态。
     * 无入参。
     */
    @Test
    void executeSucceedsAfterVerification() {
        when(executions.selectOne(any()))
                .thenReturn(execution(ExecutionStatus.APPROVED))
                .thenReturn(execution(ExecutionStatus.SUCCEEDED));
        when(orchestrator.executeAndVerify(any()))
                .thenReturn(new ExecutionOrchestrator.ExecutionOutcome(true, "VERIFY_PASSED", "对账通过"));
        when(executions.update(any(), any())).thenReturn(1);
        when(steps.selectList(any())).thenReturn(List.of());

        try (MockedStatic<SecurityUtils> sec = Mockito.mockStatic(SecurityUtils.class)) {
            sec.when(SecurityUtils::getCurrentUsername).thenReturn("ops-a");
            var detail = service.execute("exec-1");
            assertThat(detail.status()).isEqualTo(ExecutionStatus.SUCCEEDED);
        }
    }

    /**
     * 终态记录不能取消。
     * 无入参。
     */
    @Test
    void cancelRejectsTerminalExecution() {
        when(executions.selectOne(any())).thenReturn(execution(ExecutionStatus.SUCCEEDED));
        assertThatThrownBy(() -> service.cancel("exec-1", "放弃"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.EXECUTION_STATE_INVALID);
    }
}
