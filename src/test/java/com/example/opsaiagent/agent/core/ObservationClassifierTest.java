package com.example.opsaiagent.agent.core;

import com.example.opsaiagent.inspection.dto.MetricWindowReport;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 验证底层取证状态到统一观察状态的归一规则，以及证据工厂的状态/部分失败/错误码派生。
 */
class ObservationClassifierTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void mapsKnownStatusesToUnifiedObservation() {
        assertThat(ObservationClassifier.fromStatus("AVAILABLE")).isEqualTo(ObservationStatus.AVAILABLE);
        assertThat(ObservationClassifier.fromStatus("HEALTHY")).isEqualTo(ObservationStatus.AVAILABLE);
        assertThat(ObservationClassifier.fromStatus("ABNORMAL")).isEqualTo(ObservationStatus.AVAILABLE);
        assertThat(ObservationClassifier.fromStatus("UP")).isEqualTo(ObservationStatus.AVAILABLE);
        assertThat(ObservationClassifier.fromStatus("DOWN")).isEqualTo(ObservationStatus.AVAILABLE);

        assertThat(ObservationClassifier.fromStatus("PARTIAL")).isEqualTo(ObservationStatus.PARTIAL);
        assertThat(ObservationClassifier.fromStatus("TRUNCATED")).isEqualTo(ObservationStatus.PARTIAL);
        assertThat(ObservationClassifier.fromStatus("INVALID")).isEqualTo(ObservationStatus.PARTIAL);
        assertThat(ObservationClassifier.fromStatus("INSUFFICIENT_EVIDENCE")).isEqualTo(ObservationStatus.PARTIAL);

        assertThat(ObservationClassifier.fromStatus("UNAVAILABLE")).isEqualTo(ObservationStatus.UNAVAILABLE);
        assertThat(ObservationClassifier.fromStatus(null)).isEqualTo(ObservationStatus.UNKNOWN);
        assertThat(ObservationClassifier.fromStatus("")).isEqualTo(ObservationStatus.UNKNOWN);
        assertThat(ObservationClassifier.fromStatus("SOME_NEW_STATUS")).isEqualTo(ObservationStatus.UNKNOWN);
    }

    @Test
    void classifyReadsOuterStatusAndTranslatesHealth() {
        Map<String, Object> payload = Map.of("status", "PARTIAL", "reason", "WINDOW_TRUNCATED");
        assertThat(ObservationClassifier.classify(payload)).isEqualTo(ObservationStatus.PARTIAL);
        assertThat(ObservationClassifier.healthStatus(payload)).isEqualTo("PARTIAL");
    }

    @Test
    void classifyAggregatesWindowStatusesByWeakest() throws Exception {
        Map<String, Object> payload = Map.of(
                "previous", Map.of("status", "AVAILABLE"),
                "current", Map.of("status", "UNAVAILABLE"));
        assertThat(ObservationClassifier.classify(payload)).isEqualTo(ObservationStatus.UNAVAILABLE);

        Map<String, Object> partial = Map.of(
                "previous", Map.of("status", "AVAILABLE"),
                "current", Map.of("status", "PARTIAL"));
        assertThat(ObservationClassifier.classify(partial)).isEqualTo(ObservationStatus.PARTIAL);

        assertThat(ObservationClassifier.classify(null)).isEqualTo(ObservationStatus.UNKNOWN);
    }

    @Test
    void classifiesPojoMetricWindowByWeakestWindow() {
        var unavailable = new MetricWindowReport.Window(0L, 0L, "UNAVAILABLE", 0, 0, null, null, null, null);
        var partial = new MetricWindowReport.Window(0L, 0L, "PARTIAL", 2, 1, null, null, null, null);
        var available = new MetricWindowReport.Window(0L, 0L, "AVAILABLE", 2, 2, null, 1.0, 1.0, 1.0);

        var availableAndPartial = new MetricWindowReport("svc-order-db", "process.cpu.usage", available, partial, null);
        assertThat(ObservationClassifier.classify(availableAndPartial)).isEqualTo(ObservationStatus.PARTIAL);

        var unavailableAndPartial = new MetricWindowReport("svc-order-db", "process.cpu.usage", unavailable, partial, null);
        assertThat(ObservationClassifier.classify(unavailableAndPartial)).isEqualTo(ObservationStatus.UNAVAILABLE);

        var bothUnavailable = new MetricWindowReport("svc-order-db", "process.cpu.usage", unavailable, unavailable, null);
        assertThat(ObservationClassifier.classify(bothUnavailable)).isEqualTo(ObservationStatus.UNAVAILABLE);
    }

    @Test
    void classifyReadsJsonNodeStatus() throws Exception {        var node = mapper.valueToTree(Map.of("status", "UNAVAILABLE", "reason", "NO_SOURCE"));
        assertThat(ObservationClassifier.classify(node)).isEqualTo(ObservationStatus.UNAVAILABLE);
        assertThat(ObservationClassifier.healthStatus(node)).isEqualTo("UNAVAILABLE");
    }

    @Test
    void availableEvidenceKeepsHealthAndMarksNotPartial() {
        var evidence = AgentEvidence.available("e1", "PROBE_ANALYST", "BUSINESS_PROBE", 1_000,
                Map.of("status", "ABNORMAL"));
        assertThat(evidence.status()).isEqualTo(ObservationStatus.AVAILABLE);
        assertThat(evidence.healthStatus()).isEqualTo("ABNORMAL");
        assertThat(evidence.unavailable()).isFalse();
        assertThat(evidence.partial()).isFalse();
        assertThat(evidence.errorCode()).isNull();
    }

    @Test
    void unavailableEvidenceCarriesErrorCode() {
        var evidence = AgentEvidence.unavailable("e1", "LOG_ANALYST", "LOGS", 1_000, "NO_BINDING");
        assertThat(evidence.status()).isEqualTo(ObservationStatus.UNAVAILABLE);
        assertThat(evidence.unavailable()).isTrue();
        assertThat(evidence.partial()).isFalse();
        assertThat(evidence.errorCode()).isEqualTo("NO_BINDING");
        assertThat(evidence.unavailableReason()).isEqualTo("NO_BINDING");
    }

    @Test
    void partialEvidenceMarksPartialAndKeepsErrorCode() {
        var evidence = AgentEvidence.partial("e1", "METRIC_ANALYST", "METRIC_WINDOW", 1_000,
                "SAMPLE_INCOMPLETE", Map.of("status", "PARTIAL"), "PARTIAL");
        assertThat(evidence.status()).isEqualTo(ObservationStatus.PARTIAL);
        assertThat(evidence.partial()).isTrue();
        assertThat(evidence.unavailable()).isFalse();
        assertThat(evidence.errorCode()).isEqualTo("SAMPLE_INCOMPLETE");
    }
}
