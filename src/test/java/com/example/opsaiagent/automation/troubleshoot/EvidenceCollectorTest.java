package com.example.opsaiagent.automation.troubleshoot;

import com.example.opsaiagent.inspection.config.BusinessProbeProperties;
import com.example.opsaiagent.inspection.config.InspectionLogProperties;
import com.example.opsaiagent.inspection.dto.InspectionReport;
import com.example.opsaiagent.inspection.service.BusinessProbeService;
import com.example.opsaiagent.inspection.service.InspectionLogService;
import com.example.opsaiagent.inspection.service.InspectionMetricWindowService;
import com.example.opsaiagent.inspection.service.SqlLogAnalyzer;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 验证取证采集器的并行扇出、失败降级为缺口证据与能力域过滤，不调用真实模型与下游。 */
class EvidenceCollectorTest {

    private SqlLogAnalyzer sqlAnalyzer;
    private InspectionLogService logService;
    private InspectionMetricWindowService windows;
    private BusinessProbeService probes;
    private InspectionLogProperties logProperties;
    private BusinessProbeProperties probeProperties;
    private ExecutorService executor;
    private EvidenceCollector collector;

    @BeforeEach
    void setUp() {
        sqlAnalyzer = mock(SqlLogAnalyzer.class);
        logService = mock(InspectionLogService.class);
        windows = mock(InspectionMetricWindowService.class);
        probes = mock(BusinessProbeService.class);

        InspectionLogProperties.Source source = new InspectionLogProperties.Source();
        source.setServiceId("svc-1");
        source.setRoot("/tmp");
        source.setFile("app.log");
        logProperties = new InspectionLogProperties();
        logProperties.getSources().put("src-1", source);

        BusinessProbeProperties.Definition definition = new BusinessProbeProperties.Definition();
        definition.setServiceId("svc-1");
        definition.setPath("/health");
        probeProperties = new BusinessProbeProperties();
        probeProperties.getProbes().put("probe-1", definition);

        executor = Executors.newVirtualThreadPerTaskExecutor();
        collector = new EvidenceCollector(sqlAnalyzer, logService, windows, probes,
                logProperties, probeProperties, new ObjectMapper(), executor);

        when(sqlAnalyzer.analyze(any(), any(), org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.anyLong())).thenReturn(null);
        when(logService.read(any(), any(), org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyInt())).thenReturn(null);
        when(windows.compare(any(), any(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyLong())).thenReturn(null);
        when(probes.check(any(), any())).thenReturn(null);
    }

    @AfterEach
    void tearDown() {
        executor.shutdownNow();
    }

    /**
     * 全量取证：1 个 SQL 源、1 个日志源、4 个白名单指标、1 个探针共 7 条证据。
     * 无入参。
     */
    @Test
    void collectsAllBoundDomains() {
        List<EvidenceCollector.Collected> results = collector.collectAll(report(), 120_000);

        assertThat(results).hasSize(7);
        assertThat(results).noneMatch(EvidenceCollector.Collected::failed);
        assertThat(results.stream().map(EvidenceCollector.Collected::agent).distinct())
                .containsExactlyInAnyOrder("SQL_ANALYST", "LOG_ANALYST", "METRIC_ANALYST", "PROBE_ANALYST");
    }

    /**
     * 下游工具抛异常时记为不可用缺口证据，不阻断其余专家。
     * 无入参。
     */
    @Test
    void failedToolBecomesUnavailableEvidence() {
        when(logService.read(any(), any(), org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyInt()))
                .thenThrow(new IllegalStateException("log down"));

        List<EvidenceCollector.Collected> results = collector.collectAll(report(), 120_000);

        assertThat(results).hasSize(7);
        List<EvidenceCollector.Collected> failed = results.stream()
                .filter(EvidenceCollector.Collected::failed).toList();
        assertThat(failed).hasSize(1);
        assertThat(failed.getFirst().agent()).isEqualTo("LOG_ANALYST");
        assertThat(failed.getFirst().evidence().status()).isEqualTo("UNAVAILABLE");
        assertThat(failed.getFirst().evidence().errorCode()).isEqualTo("TOOL_EXECUTION_FAILED");
        assertThat(results).filteredOn(item -> !item.failed()).hasSize(6);
    }

    /**
     * 只采集总控选中的能力域，其余分组不下发。
     * 无入参。
     */
    @Test
    void collectsOnlySelectedAgents() {
        List<EvidenceCollector.Collected> results = collector.collectAll(report(), 120_000,
                Set.of("METRIC_ANALYST"));

        assertThat(results).hasSize(4);
        assertThat(results).allMatch(item -> "METRIC_ANALYST".equals(item.agent()));
    }

    /**
     * 构造当前服务的巡检基线报告。
     * @return 巡检报告
     */
    private InspectionReport report() {
        return new InspectionReport("svc-1", "order-service", 0, 1_000, "ABNORMAL",
                List.of("连接池等待"), List.of());
    }
}
