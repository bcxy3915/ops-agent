package com.example.opsaiagent.agent.supervisor;

import com.example.opsaiagent.agent.worker.LogAnalystWorker;
import com.example.opsaiagent.agent.worker.MetricAnalystWorker;
import com.example.opsaiagent.agent.worker.ProbeAnalystWorker;
import com.example.opsaiagent.agent.worker.SqlLogWorker;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 验证规则选路：指标名与异常关键词命中对应能力域，无线索时返回空交由上层全量兜底。
 */
class RuleBasedWorkerSelectorTest {

    private final RuleBasedWorkerSelector selector = new RuleBasedWorkerSelector();
    private final List<String> registered = List.of(
            SqlLogWorker.WORKER_ID, LogAnalystWorker.WORKER_ID,
            MetricAnalystWorker.WORKER_ID, ProbeAnalystWorker.WORKER_ID);

    @Test
    void sqlKeywordsMapToSqlAnalyst() {
        Map<String, Object> baseline = Map.of("findings", List.of("slow sql deadlock 连接池等待"));
        assertThat(selector.select(baseline, registered)).contains(SqlLogWorker.WORKER_ID);
    }

    @Test
    void metricObservationNameMapsToMetricAnalyst() {
        Map<String, Object> baseline = Map.of("observations", List.of(
                Map.of("name", "process.cpu.usage"), Map.of("name", "hikaricp.connections.pending")));
        assertThat(selector.select(baseline, registered)).contains(MetricAnalystWorker.WORKER_ID);
    }

    @Test
    void logKeywordsMapToLogAnalyst() {
        Map<String, Object> baseline = Map.of("findings", List.of("timeout exception 失败堆栈"));
        assertThat(selector.select(baseline, registered)).contains(LogAnalystWorker.WORKER_ID);
    }

    @Test
    void noClueReturnsEmpty() {
        assertThat(selector.select(Map.of("status", "UNHEALTHY"), registered)).isEmpty();
    }
}
