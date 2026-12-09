package com.example.opsaiagent.automation.execution;

import com.example.opsaiagent.automation.execution.ChangeAdapter.AdapterResult;
import com.example.opsaiagent.common.error.ErrorCode;
import com.example.opsaiagent.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 验证编排顺序与适配器白名单选择，不连接目标环境。 */
class ExecutionOrchestratorTest {

    private final ExecutionStepMapper steps = mock(ExecutionStepMapper.class);
    private final ExecutionEventBus eventBus = mock(ExecutionEventBus.class);
    private final ChangeAdapter rollbackAdapter = Mockito.spy(new StubAdapter("ROLLBACK"));
    private final ChangeAdapter redeployAdapter = Mockito.spy(new StubAdapter("REDEPLOY"));
    private final ExecutionOrchestrator orchestrator = new ExecutionOrchestrator(steps, new ObjectMapper(),
            List.of(rollbackAdapter, redeployAdapter), eventBus);

    private ExecutionEntity execution(String actionType) {
        var e = new ExecutionEntity();
        e.setId("exec-1");
        e.setTenantId("t1");
        e.setActionType(actionType);
        e.setTargetVersion("1.9.2");
        return e;
    }

    /**
     * dry-run 记录预检与产物校验两步。
     * 无入参。
     */
    @Test
    void prepareRecordsPreCheckAndPackageCheck() {
        when(steps.insert(any(ExecutionStepEntity.class))).thenReturn(1);
        AdapterResult result = orchestrator.prepare(execution("ROLLBACK"));
        assertThat(result.success()).isTrue();
        Mockito.verify(steps, Mockito.times(2)).insert(any(ExecutionStepEntity.class));
    }

    /**
     * 部署与验证均通过时返回成功结论。
     * 无入参。
     */
    @Test
    void executeAndVerifySucceeds() {
        when(steps.insert(any(ExecutionStepEntity.class))).thenReturn(1);
        var outcome = orchestrator.executeAndVerify(execution("REDEPLOY"));
        assertThat(outcome.succeeded()).isTrue();
        Mockito.verify(steps, Mockito.times(2)).insert(any(ExecutionStepEntity.class));
    }

    /**
     * 部署步骤失败时不进入验证。
     * 无入参。
     */
    @Test
    void executeSkipsVerifyOnDeployFailure() {
        when(steps.insert(any(ExecutionStepEntity.class))).thenReturn(1);
        Mockito.doReturn(new AdapterResult(false, "DEPLOY_FAILED", "失败", true, List.of()))
                .when(redeployAdapter).execute(any());
        var outcome = orchestrator.executeAndVerify(execution("REDEPLOY"));
        assertThat(outcome.succeeded()).isFalse();
        Mockito.verify(redeployAdapter, Mockito.never()).verify(any());
    }

    /**
     * 补偿固定走回退适配器，回退与对账两步均落库。
     * 无入参。
     */
    @Test
    void compensateUsesRollbackAdapterAndRecordsTwoSteps() {
        when(steps.insert(any(ExecutionStepEntity.class))).thenReturn(1);
        var outcome = orchestrator.compensate(execution("REDEPLOY"));
        assertThat(outcome.succeeded()).isTrue();
        Mockito.verify(rollbackAdapter).execute(any());
        Mockito.verify(rollbackAdapter).verify(any());
        Mockito.verify(steps, Mockito.times(2)).insert(any(ExecutionStepEntity.class));
    }

    /**
     * 补偿回退失败时不进入补偿后对账。
     * 无入参。
     */
    @Test
    void compensateSkipsVerifyOnRestoreFailure() {
        when(steps.insert(any(ExecutionStepEntity.class))).thenReturn(1);
        Mockito.doReturn(new AdapterResult(false, "NO_SNAPSHOT", "无历史备份", true, List.of()))
                .when(rollbackAdapter).execute(any());
        var outcome = orchestrator.compensate(execution("REDEPLOY"));
        assertThat(outcome.succeeded()).isFalse();
        Mockito.verify(rollbackAdapter, Mockito.never()).verify(any());
    }

    /**
     * 未绑定适配器的动作类型明确拒绝。
     * 无入参。
     */
    @Test
    void rejectsUnboundAdapter() {
        assertThatThrownBy(() -> orchestrator.prepare(execution("SCALE_UP")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.EXECUTION_ADAPTER_UNBOUND);
    }

    /** 全通过桩适配器。 */
    static class StubAdapter implements ChangeAdapter {
        private final String action;

        StubAdapter(String action) {
            this.action = action;
        }

        @Override
        public String actionType() {
            return action;
        }

        @Override
        public AdapterResult dryRun(ExecutionEntity execution) {
            return new AdapterResult(true, "STUB_PRECHECK", "通过", true, List.of());
        }

        @Override
        public AdapterResult execute(ExecutionEntity execution) {
            return new AdapterResult(true, "STUB_DEPLOY", "通过", true, List.of());
        }

        @Override
        public AdapterResult verify(ExecutionEntity execution) {
            return new AdapterResult(true, "STUB_VERIFY", "通过", true, List.of());
        }
    }
}
