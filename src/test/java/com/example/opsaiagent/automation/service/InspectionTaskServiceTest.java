package com.example.opsaiagent.automation.service;

import com.example.opsaiagent.automation.entity.AgentTaskEntity;
import com.example.opsaiagent.exception.BusinessException;
import com.example.opsaiagent.inspection.service.InspectionService;
import com.example.opsaiagent.ops.entity.OpsServiceEntity;
import com.example.opsaiagent.rbac.context.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 验证建档后移交后台执行；实际采集与落库由后台 Runner 负责。 */
class InspectionTaskServiceTest {
    private final InspectionService inspection = mock(InspectionService.class);
    private final InspectionTaskPersistence persistence = mock(InspectionTaskPersistence.class);
    private final AgentTaskBackgroundRunner runner = mock(AgentTaskBackgroundRunner.class);
    private final AgentTaskQueryService queries = mock(AgentTaskQueryService.class);
    private final InspectionTaskService service = new InspectionTaskService(inspection, persistence, runner, queries);
    private AgentTaskEntity task;
    private OpsServiceEntity target;

    /**
     * 设置可信登录信息与服务夹具。
     * 无入参。
     * @return 无返回值
     */
    @BeforeEach
    void setUp() {
        TenantContext.set("tenant-a");
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated("alice", "test", List.of()));
        target = new OpsServiceEntity();
        target.setId("svc");
        target.setTenantId("tenant-a");
        target.setDeptId(10L);
        task = new AgentTaskEntity();
        task.setId("task");
        task.setTenantId("tenant-a");
        when(inspection.requireVisibleService("svc")).thenReturn(target);
        when(persistence.begin(eq(target), eq("tenant-a"), eq("alice"), any())).thenReturn(task);
    }

    /**
     * 清理当前线程身份，避免测试间串租户。
     * 无入参。
     * @return 无返回值
     */
    @AfterEach
    void tearDown() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    /**
     * 建档成功后提交后台执行，并返回运行中任务快照，不在请求线程采集。
     * 无入参。
     */
    @Test
    void beginsTaskAndSubmitsToBackground() {
        service.run("svc");
        verify(runner).submit(task);
        verify(queries).detail("task");
        verify(inspection).requireVisibleService("svc");
    }

    /**
     * 建档失败时不能提交后台，也不查询详情。
     * 无入参。
     */
    @Test
    void persistenceFailureBeforeStartStopsDispatch() {
        when(persistence.begin(eq(target), eq("tenant-a"), eq("alice"), any())).thenThrow(new IllegalStateException("test database unavailable"));
        assertThatThrownBy(() -> service.run("svc")).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(runner, queries);
    }

    /**
     * 缺少可信发起身份或目标租户时拒绝建档。
     * 无入参。
     */
    @Test
    void rejectsMissingIdentity() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
        assertThatThrownBy(() -> service.run("svc")).isInstanceOf(BusinessException.class);
        verifyNoInteractions(runner, queries);
    }
}
