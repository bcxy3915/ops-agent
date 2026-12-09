package com.example.opsaiagent.automation.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.example.opsaiagent.automation.entity.AgentEvidenceEntity;
import com.example.opsaiagent.automation.entity.AgentStepEntity;
import com.example.opsaiagent.automation.entity.AgentTaskEntity;
import com.example.opsaiagent.automation.diagnosis.AutonomousDiagnosisReport;
import com.example.opsaiagent.automation.mapper.AgentEvidenceMapper;
import com.example.opsaiagent.automation.mapper.AgentStepMapper;
import com.example.opsaiagent.automation.mapper.AgentTaskMapper;
import com.example.opsaiagent.common.config.InstanceIdentity;
import com.example.opsaiagent.exception.BusinessException;
import com.example.opsaiagent.inspection.dto.InspectionReport;
import com.example.opsaiagent.ops.entity.OpsServiceEntity;
import com.example.opsaiagent.runtime.core.TaskLease;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 通过 Spring 事务代理验证状态保护、证据契约和回滚触发，不替代真实 MySQL 验收。 */
class InspectionTaskPersistenceTest {
    private final AgentTaskMapper tasks = mock(AgentTaskMapper.class);
    private final AgentStepMapper steps = mock(AgentStepMapper.class);
    private final AgentEvidenceMapper evidence = mock(AgentEvidenceMapper.class);
    private final ObjectMapper mapper = spy(new ObjectMapper());
    private final InstanceIdentity instanceIdentity = mock(InstanceIdentity.class);
    private final TaskLease taskLease = mock(TaskLease.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private InspectionTaskPersistence persistence;
    private AgentTaskEntity task;
    private InspectionReport report;

    /**
     * 创建真实事务拦截代理及仅测试使用的任务夹具。
     * 无入参。
     * @return 无返回值
     */
    @BeforeEach
    void setUp() {
        var assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, AgentTaskEntity.class);
        TableInfoHelper.initTableInfo(assistant, AgentStepEntity.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        LocalDateTime leaseExpireAt = LocalDateTime.now(java.time.ZoneOffset.UTC).plusMinutes(10);
        when(instanceIdentity.id()).thenReturn("instance-A");
        when(taskLease.expireAt(any(LocalDateTime.class))).thenReturn(leaseExpireAt);
        when(taskLease.expireAt()).thenReturn(leaseExpireAt);
        var proxy = new ProxyFactory(new InspectionTaskPersistence(tasks, steps, evidence, mapper,
                instanceIdentity, taskLease));
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        persistence = (InspectionTaskPersistence) proxy.getProxy();
        task = new AgentTaskEntity();
        task.setId("task-id");
        task.setTenantId("tenant-a");
        task.setServiceId("service-id");
        task.setExecutionToken("private-execution-token");
        report = new InspectionReport("service-id", "mall", 1000, 2000, "ABNORMAL", List.of("连接池等待"), List.of());
        when(tasks.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);
        when(steps.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);
        var step = new AgentStepEntity();
        step.setId("step-id");
        when(steps.selectOne(any(LambdaQueryWrapper.class))).thenReturn(step);
        when(evidence.insert(any(AgentEvidenceEntity.class))).thenReturn(1);
    }

    /**
     * 任务与步骤创建成功时提交，归属来自服务而非发起平台租户。
     * 无入参。
     * @return 无返回值
     */
    @Test
    void createsTaskAndStepInOneTransaction() {
        when(tasks.insert(any(AgentTaskEntity.class))).thenReturn(1);
        when(steps.insert(any(AgentStepEntity.class))).thenReturn(1);
        OpsServiceEntity target = new OpsServiceEntity();
        target.setId("service-id");
        target.setTenantId("tenant-target");
        var result = persistence.begin(target, "0", "platform-user", null);
        assertThat(result.getTenantId()).isEqualTo("tenant-target");
        assertThat(result.getRequestTenantId()).isEqualTo("0");
        assertThat(result.getExecutionToken()).hasSize(32);
        assertThat(result.getAlertEventId()).isNull();
        verify(steps).insert(any(AgentStepEntity.class));
        verify(transactions).commit(any());
    }

    /**
     * 步骤建档失败时事务必须回滚任务建档。
     * 无入参。
     * @return 无返回值
     */
    @Test
    void stepCreationFailureRollsBack() {
        when(tasks.insert(any(AgentTaskEntity.class))).thenReturn(1);
        when(steps.insert(any(AgentStepEntity.class))).thenReturn(0);
        assertThatThrownBy(() -> persistence.begin(new OpsServiceEntity(), "tenant", "user", null))
                .isInstanceOf(BusinessException.class);
        verify(transactions).rollback(any());
        verify(transactions, never()).commit(any());
    }

    /**
     * 异常观测可以正常完成任务，执行状态与观测结论分别保存。
     * 无入参。
     * @return 无返回值
     * @throws Exception 结构化序列化失败
     */
    @Test
    void storesActualEvidenceAndGuardsTransition() throws Exception {
        persistence.complete(task, report);
        ArgumentCaptor<LambdaUpdateWrapper<AgentTaskEntity>> update = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(tasks).update(isNull(), update.capture());
        assertThat(update.getValue().getSqlSegment()).contains("tenant_id", "execution_token", "status");
        assertThat(update.getValue().getSqlSet()).contains("status", "outcome");
        assertThat(update.getValue().getParamNameValuePairs()).containsValue("SUCCEEDED").containsValue("ABNORMAL")
                .containsValue("private-execution-token");
        ArgumentCaptor<AgentEvidenceEntity> item = ArgumentCaptor.forClass(AgentEvidenceEntity.class);
        verify(evidence).insert(item.capture());
        assertThat(mapper.readValue(item.getValue().getPayload(), InspectionReport.class)).isEqualTo(report);
        assertThat(item.getValue().getPayload()).doesNotContain("private-execution-token");
        verify(transactions).commit(any());
    }

    /**
     * 晚到或重复完成不能追加证据。
     * 无入参。
     * @return 无返回值
     */
    @Test
    void rejectsStaleCompletionBeforeEvidenceInsert() {
        when(tasks.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(0);
        assertThatThrownBy(() -> persistence.complete(task, report)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(evidence);
        verify(transactions).rollback(any());
    }

    /**
     * 证据写入失败触发回滚，不允许任务成功但证据丢失。
     * 无入参。
     * @return 无返回值
     */
    @Test
    void evidenceFailureRollsBackCompletion() {
        when(evidence.insert(any(AgentEvidenceEntity.class))).thenThrow(new IllegalStateException("test database failure"));
        assertThatThrownBy(() -> persistence.complete(task, report)).isInstanceOf(IllegalStateException.class);
        verify(transactions).rollback(any());
        verify(transactions, never()).commit(any());
    }

    /**
     * 受检异常同样回滚，验证 rollbackFor=Exception.class 实际经过代理生效。
     * 无入参。
     * @return 无返回值
     * @throws Exception 设置测试序列化行为失败
     */
    @Test
    void checkedSerializationFailureRollsBack() throws Exception {
        when(mapper.writeValueAsString(eq(report))).thenThrow(new JsonProcessingException("test checked failure") { });
        assertThatThrownBy(() -> persistence.complete(task, report)).isInstanceOf(JsonProcessingException.class);
        verify(transactions).rollback(any());
        verify(transactions, never()).commit(any());
    }

    /**
     * 失败状态必须同时写入任务与步骤，不存原始异常正文。
     * 无入参。
     * @return 无返回值
     */
    @Test
    void marksTaskAndStepFailedWithoutPayload() {
        persistence.fail(task);
        verify(tasks).update(isNull(), any(LambdaUpdateWrapper.class));
        verify(steps).update(isNull(), any(LambdaUpdateWrapper.class));
        verifyNoInteractions(evidence);
        verify(transactions).commit(any());
    }

    /**
     * 诊断人工接管结果与已执行工具步骤必须在同一事务保存。
     * 无入参。
     * @return 无返回值
     * @throws Exception 序列化失败
     */
    @Test
    void persistsDynamicStepsAndManualOutcomeAtomically() throws Exception {
        when(steps.insert(any(AgentStepEntity.class))).thenReturn(1);
        var observation = new AutonomousDiagnosisReport.Evidence("e1", "LOGS", 3000,
                mapper.valueToTree(Map.of("status", "UNAVAILABLE")), "UNAVAILABLE", null, "UNAVAILABLE");
        var diagnosis = new AutonomousDiagnosisReport("NEEDS_MANUAL", "ROUND_BUDGET_EXHAUSTED", "需人工排查",
                "证据不足", List.of(), List.of(new AutonomousDiagnosisReport.Step(2, "LOGS", "main", "e1", "SUCCEEDED")),
                List.of(observation));
        persistence.completeDiagnosis(task, report, diagnosis);
        ArgumentCaptor<AgentStepEntity> step = ArgumentCaptor.forClass(AgentStepEntity.class);
        verify(steps).insert(step.capture());
        assertThat(step.getValue().getStepNo()).isEqualTo(2);
        assertThat(step.getValue().getSkill()).isEqualTo("LOGS");
        ArgumentCaptor<AgentEvidenceEntity> items = ArgumentCaptor.forClass(AgentEvidenceEntity.class);
        verify(evidence, times(3)).insert(items.capture());
        assertThat(items.getAllValues()).extracting(AgentEvidenceEntity::getEvidenceType)
                .containsExactly("INSPECTION_REPORT", "LOGS", "DIAGNOSIS_REPORT");
        verify(transactions).commit(any());
    }

    /**
     * 前序结论证据按同服务终态任务回读，摘要取自诊断报告 summary 字段。
     * 无入参。
     * @throws Exception 序列化失败
     */
    @Test
    void listsPriorEvidenceFromTerminalTasks() throws Exception {
        AgentTaskEntity prior = new AgentTaskEntity();
        prior.setId("t1");
        prior.setTenantId("tenant-a");
        prior.setServiceId("service-id");
        prior.setTaskType("DIAGNOSIS");
        prior.setStatus("SUCCEEDED");
        prior.setOutcome("ABNORMAL");
        when(tasks.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(prior));

        AutonomousDiagnosisReport diagnosis = new AutonomousDiagnosisReport(
                "COMPLETED", "AGENT_FINISHED", "慢 SQL 占满连接池", "证据不足", List.of("e0"), List.of(), List.of());
        AgentEvidenceEntity report = new AgentEvidenceEntity();
        report.setTaskId("t1");
        report.setEvidenceType("DIAGNOSIS_REPORT");
        report.setPayload(mapper.writeValueAsString(diagnosis));
        when(evidence.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(report));

        List<PriorEvidence> priorList = persistence.listPriorEvidence("tenant-a", "service-id", 5);
        assertThat(priorList).hasSize(1);
        assertThat(priorList.get(0).taskType()).isEqualTo("DIAGNOSIS");
        assertThat(priorList.get(0).status()).isEqualTo("SUCCEEDED");
        assertThat(priorList.get(0).summary()).isEqualTo("慢 SQL 占满连接池");
    }
}
