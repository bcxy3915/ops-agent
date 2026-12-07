package com.example.opsaiagent.inspection.service;

import com.example.opsaiagent.inspection.config.InspectionLogProperties;
import com.example.opsaiagent.inspection.config.InspectionLogProperties.Source;
import com.example.opsaiagent.inspection.config.SqlAnalysisProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/** 使用临时日志文件验证 SQL 指纹聚合、慢 SQL 判定与不可用路径，不访问真实服务。 */
class SqlLogAnalyzerTest {
    @TempDir
    Path directory;
    private final ObjectMapper mapper = new ObjectMapper();
    private final InspectionService inspection = Mockito.mock(InspectionService.class);
    private final InspectionLogProperties logProperties = new InspectionLogProperties();
    private final SqlAnalysisProperties properties = new SqlAnalysisProperties();
    private SqlLogAnalyzer analyzer;
    private final long start = Instant.parse("2026-12-07T02:00:00Z").toEpochMilli();
    private final long end = start + 600_000;
    private Source source;

    /**
     * 构造绑定临时文件的 SQL 分析器夹具。
     * 无入参。
     * @return 无返回值
     */
    @BeforeEach
    void setUp() {
        source = new Source();
        source.setServiceId("svc-1");
        source.setRoot(directory.toString());
        source.setFile("sql.log");
        source.setFormat("JSONL");
        logProperties.getSources().put("sql-source", source);
        analyzer = new SqlLogAnalyzer(inspection, new InspectionLogReader(mapper, new InspectionLogRedactor()),
                logProperties, properties);
    }

    /**
     * 写入 JSON 日志行。
     * @param timestamp 时间文本
     * @param level 级别
     * @param message 消息
     * @throws IOException 写入失败
     */
    private void write(String timestamp, String level, String message) throws IOException {
        Files.writeString(directory.resolve("sql.log"),
                mapper.writeValueAsString(Map.of("timestamp", timestamp, "level", level, "message", message)) + "\n",
                java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
    }

    /**
     * 验证 MyBatis 风格日志聚合为指纹、耗时与慢 SQL 标记。
     * 无入参。
     * @throws IOException 夹具写入失败
     */
    @Test
    void aggregatesMyBatisPreparingAndTotalPairs() throws IOException {
        write("2026-12-07T02:01:00Z", "DEBUG", "==>  Preparing: SELECT * FROM orders WHERE user_id = 42 AND status = 'PAID'");
        write("2026-12-07T02:01:01Z", "DEBUG", "<==      Total: 1500");
        write("2026-12-07T02:02:00Z", "DEBUG", "==>  Preparing: SELECT * FROM orders WHERE user_id = 7 AND status = 'NEW'");
        write("2026-12-07T02:02:01Z", "DEBUG", "<==      Total: 120");
        write("2026-12-07T02:03:00Z", "ERROR", "SQLException: Lock wait timeout exceeded");
        var report = analyzer.analyze("svc-1", "sql-source", start, end);
        assertThat(report.status()).isEqualTo("AVAILABLE");
        assertThat(report.statements()).extracting("fingerprint")
                .contains("select * from orders where user_id = ? and status = ?");
        assertThat(report.statements()).anySatisfy(statement -> {
            assertThat(statement.executions()).isEqualTo(2);
            assertThat(statement.maxDurationMs()).isEqualTo(1500);
            assertThat(statement.totalDurationMs()).isEqualTo(1620);
            assertThat(statement.slow()).isTrue();
        });
        assertThat(report.statements()).anySatisfy(statement -> {
            assertThat(statement.error()).isTrue();
        });
    }

    /**
     * 验证 slow sql 独立行直接生成慢 SQL 证据。
     * 无入参。
     * @throws IOException 夹具写入失败
     */
    @Test
    void recognizesStandaloneSlowSqlLines() throws IOException {
        write("2026-12-07T02:05:00Z", "WARN", "slow sql 2400 milliseconds. select * from audit_logs where tenant_id = 9");
        var report = analyzer.analyze("svc-1", "sql-source", start, end);
        assertThat(report.statements()).hasSize(1);
        assertThat(report.statements().getFirst().slow()).isTrue();
        assertThat(report.statements().getFirst().maxDurationMs()).isEqualTo(2400);
    }

    /**
     * 未绑定源返回不可用，不抛异常、不暴露路径。
     * 无入参。
     */
    @Test
    void reportsUnavailableWhenSourceNotBound() {
        when(inspection.requireVisibleService(anyString())).thenReturn(null);
        var report = analyzer.analyze("svc-1", "not-exist", start, end);
        assertThat(report.status()).isEqualTo("UNAVAILABLE");
        assertThat(report.reason()).isEqualTo("SOURCE_NOT_BOUND");
        assertThat(report.statements()).isEmpty();
    }

    /**
     * 窗口内无 SQL 相关行时返回 NO_MATCHES，不编造结论。
     * 无入参。
     * @throws IOException 夹具写入失败
     */
    @Test
    void reportsNoMatchesWhenNoSqlLines() throws IOException {
        write("2026-12-07T02:06:00Z", "INFO", "application started");
        var report = analyzer.analyze("svc-1", "sql-source", start, end);
        assertThat(report.status()).isEqualTo("NO_MATCHES");
        assertThat(report.statements()).isEmpty();
    }
}
