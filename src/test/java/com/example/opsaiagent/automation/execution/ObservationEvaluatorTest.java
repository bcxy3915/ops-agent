package com.example.opsaiagent.automation.execution;

import com.example.opsaiagent.alert.entity.AlertEventEntity;
import com.example.opsaiagent.alert.mapper.AlertEventMapper;
import com.example.opsaiagent.automation.execution.config.LocalDeployProperties;
import com.example.opsaiagent.automation.execution.config.ObservationProperties;
import com.example.opsaiagent.ops.entity.OpsServiceEntity;
import com.example.opsaiagent.ops.mapper.OpsServiceMapper;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 验证观察窗复检的健康端点与窗口内告警判断，不连接数据库。 */
class ObservationEvaluatorTest {

    private final LocalProcessOperator operator = mock(LocalProcessOperator.class);
    private final AlertEventMapper alertEventMapper = mock(AlertEventMapper.class);
    private final OpsServiceMapper serviceMapper = mock(OpsServiceMapper.class);
    private final ObservationProperties properties = new ObservationProperties();
    private final ObservationEvaluator evaluator =
            new ObservationEvaluator(operator, alertEventMapper, serviceMapper, properties);

    private ExecutionEntity execution() {
        var e = new ExecutionEntity();
        e.setId("exec-1");
        e.setTenantId("t1");
        e.setServiceId("svc-todo");
        e.setStatus(ExecutionStatus.OBSERVING);
        e.setObservationDueAt(LocalDateTime.now(ZoneOffset.UTC).plusMinutes(30));
        return e;
    }

    private OpsServiceEntity service() {
        var service = new OpsServiceEntity();
        service.setId("svc-todo");
        service.setName("todo-service");
        return service;
    }

    private LocalDeployProperties.Target target() {
        var target = new LocalDeployProperties.Target();
        target.setBaseUrl("http://127.0.0.1:18081");
        target.setWorkDir("todo");
        target.setJarName("app.jar");
        return target;
    }

    /**
     * 健康正常且窗口内无触发中告警时复检通过。
     * 无入参。
     */
    @Test
    void passesWhenHealthyAndNoFiringAlert() {
        when(serviceMapper.selectById("svc-todo")).thenReturn(service());
        when(operator.target("svc-todo")).thenReturn(target());
        when(operator.healthy(any())).thenReturn(true);
        when(alertEventMapper.selectCount(any())).thenReturn(0L);

        var verdict = evaluator.evaluate(execution());

        assertThat(verdict.succeeded()).isTrue();
        assertThat(verdict.reason()).contains("健康正常");
    }

    /**
     * 健康端点不可用时复检未通过。
     * 无入参。
     */
    @Test
    void failsWhenHealthCheckDown() {
        when(serviceMapper.selectById("svc-todo")).thenReturn(service());
        when(operator.target("svc-todo")).thenReturn(target());
        when(operator.healthy(any())).thenReturn(false);

        var verdict = evaluator.evaluate(execution());

        assertThat(verdict.succeeded()).isFalse();
        assertThat(verdict.reason()).contains("健康端点未通过");
        Mockito.verifyNoInteractions(alertEventMapper);
    }

    /**
     * 窗口内存在触发中告警时复检未通过。
     * 无入参。
     */
    @Test
    void failsWhenFiringAlertExists() {
        when(serviceMapper.selectById("svc-todo")).thenReturn(service());
        when(operator.target("svc-todo")).thenReturn(target());
        when(operator.healthy(any())).thenReturn(true);
        when(alertEventMapper.selectCount(any())).thenReturn(2L);

        var verdict = evaluator.evaluate(execution());

        assertThat(verdict.succeeded()).isFalse();
        assertThat(verdict.reason()).contains("2 条触发中告警");
    }

    /**
     * 服务未登记时复检未通过。
     * 无入参。
     */
    @Test
    void failsWhenServiceMissing() {
        when(serviceMapper.selectById("svc-todo")).thenReturn(null);

        var verdict = evaluator.evaluate(execution());

        assertThat(verdict.succeeded()).isFalse();
        assertThat(verdict.reason()).contains("未登记服务");
        Mockito.verifyNoInteractions(alertEventMapper);
    }
}
