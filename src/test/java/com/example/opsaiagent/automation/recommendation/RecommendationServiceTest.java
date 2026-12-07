package com.example.opsaiagent.automation.recommendation;

import com.example.opsaiagent.automation.entity.AgentTaskEntity;
import com.example.opsaiagent.automation.troubleshoot.TroubleshootReport;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.example.opsaiagent.automation.mapper.AgentTaskMapper;
import com.example.opsaiagent.inspection.service.InspectionService;
import com.example.opsaiagent.rbac.service.DataScope;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
/** 验证建议生成规则与状态门槛，不连接数据库。 */
class RecommendationServiceTest {
    private final RecommendationMapper recommendations = mock(RecommendationMapper.class);
    private final AgentTaskMapper tasks = mock(AgentTaskMapper.class);
    private final InspectionService inspection = mock(InspectionService.class);
    private final DataScope scope = mock(DataScope.class);
    private final RecommendationService service =
            new RecommendationService(recommendations, tasks, inspection, scope);

    /**
     * 构造排障任务实体。
     * @param requestedBy 发起人
     * @return 任务实体
     */
    private AgentTaskEntity task(String requestedBy) {
        var task = new AgentTaskEntity();
        task.setId("task-1");
        task.setTenantId("t1");
        task.setDeptId(1L);
        task.setServiceId("svc-1");
        task.setTaskType("TROUBLESHOOT");
        task.setStatus("SUCCEEDED");
        task.setRequestedBy(requestedBy);
        return task;
    }

    /**
     * 构造排障报告。
     * @param recommendation 建议类型
     * @param status 报告状态
     * @param confidence 置信度
     * @return 排障报告
     */
    private TroubleshootReport report(String recommendation, String status, String confidence) {
        return new TroubleshootReport(status, "AGENT_FINISHED", "select * from orders", "SQL",
                "慢 SQL 占满连接池", confidence, List.of("e0"), recommendation, "优化索引",
                "未验证执行计划", List.of(), List.of());
    }

    /**
     * 高置信度可执行建议生成待审核记录。
     * 无入参。
     */
    @Test
    void createsPendingRecommendationForExecutableAction() {
        when(recommendations.insert(any(RecommendationEntity.class))).thenReturn(1);
        var entity = service.create(task("ops-a"), report("SQL_OPTIMIZE", "COMPLETED", "HIGH"));
        assertThat(entity).isNotNull();
        assertThat(entity.getStatus()).isEqualTo("PENDING");
        assertThat(entity.getActionType()).isEqualTo("SQL_OPTIMIZE");
    }

    /**
     * NONE 与 MANUAL_INVESTIGATE 不生成建议。
     * 无入参。
     */
    @Test
    void skipsNonExecutableActions() {
        assertThat(service.create(task("ops-a"), report("NONE", "COMPLETED", "HIGH"))).isNull();
        assertThat(service.create(task("ops-a"), report("MANUAL_INVESTIGATE", "COMPLETED", "MEDIUM"))).isNull();
    }

    /**
     * 证据不足或未完成的报告不生成建议。
     * 无入参。
     */
    @Test
    void skipsInsufficientConfidenceAndManualReports() {
        assertThat(service.create(task("ops-a"), report("ROLLBACK", "COMPLETED", "INSUFFICIENT"))).isNull();
        assertThat(service.create(task("ops-a"), report("ROLLBACK", "NEEDS_MANUAL", "HIGH"))).isNull();
    }

    /**
     * 非排障任务不能生成建议。
     * 无入参。
     */
    @Test
    void rejectsNonTroubleshootTask() {
        var task = task("ops-a");
        task.setTaskType("DIAGNOSIS");
        assertThatThrownBy(() -> service.create(task, report("SQL_OPTIMIZE", "COMPLETED", "HIGH")))
                .hasMessageContaining("任务执行状态已变化");
    }
}
