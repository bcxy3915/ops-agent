package com.example.opsaiagent.inspection.service;

import com.example.opsaiagent.inspection.config.InspectionLogProperties;
import com.example.opsaiagent.inspection.config.SqlAnalysisProperties;
import com.example.opsaiagent.inspection.dto.LogEvidenceReport;
import com.example.opsaiagent.inspection.dto.SqlAnalysisReport;
import com.example.opsaiagent.inspection.dto.SqlAnalysisReport.Statement;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** SQL 日志分析专家：只做确定性模式匹配与聚合，不调用模型，不执行 SQL。 */
@Service
@RequiredArgsConstructor
public class SqlLogAnalyzer {
    private static final Pattern PREPARING = Pattern.compile("Preparing:\\s*(.+)");
    private static final Pattern TOTAL = Pattern.compile("Total:\\s*(\\d+)");
    private static final Pattern SLOW_SQL = Pattern.compile("slow sql (\\d+) (?:millis|ms)\\.?\\s*(.+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern DURATION = Pattern.compile("(\\d+)\\s*(?:ms|millis)", Pattern.CASE_INSENSITIVE);
    private static final Pattern SQL_HINT = Pattern.compile("\\b(select|insert|update|delete|with)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern SQL_TROUBLE = Pattern.compile(
            "SQLException|BadSqlGrammar|DataIntegrityViolation|Deadlock|LockWaitTimeout|Connection is not available|connection timed out|Too many connections|Communications link failure",
            Pattern.CASE_INSENSITIVE);

    private final InspectionService inspection;
    private final InspectionLogReader reader;
    private final InspectionLogProperties logProperties;
    private final SqlAnalysisProperties properties;

    /**
     * 分析目标服务绑定日志源时间窗内的 SQL 行为，输出指纹聚合与慢 SQL 标记。
     * @param serviceId 已登记服务 ID
     * @param sourceId 预绑定日志源
     * @param startMs 窗口起点，包含
     * @param endMs 窗口终点，不包含
     * @return 确定性 SQL 分析证据；源不可用或无匹配时如实标记
     */
    public SqlAnalysisReport analyze(String serviceId, String sourceId, long startMs, long endMs) {
        inspection.requireVisibleService(serviceId);
        var source = logProperties.getSources().get(sourceId);
        if (source == null || !serviceId.equals(source.getServiceId())) {
            return unavailable(serviceId, sourceId, startMs, endMs, "SOURCE_NOT_BOUND");
        }
        LogEvidenceReport lines;
        try {
            lines = reader.read(serviceId, sourceId, source, startMs, endMs, 200,
                    (level, message) -> isSqlRelevant(level, message));
        } catch (Exception failure) {
            return unavailable(serviceId, sourceId, startMs, endMs, "SOURCE_UNAVAILABLE");
        }
        if ("UNAVAILABLE".equals(lines.status())) {
            return unavailable(serviceId, sourceId, startMs, endMs, lines.reason());
        }
        Map<String, Aggregate> aggregates = new LinkedHashMap<>();
        String pendingFingerprint = null;
        String pendingSample = null;
        long pendingAt = 0;
        boolean pendingError = false;
        for (var entry : lines.entries()) {
            String message = entry.message();
            Matcher preparing = PREPARING.matcher(message);
            if (preparing.find()) {
                pendingFingerprint = fingerprint(preparing.group(1));
                pendingSample = truncate(preparing.group(1));
                pendingAt = entry.timestamp();
                pendingError = "ERROR".equals(entry.level());
                continue;
            }
            Matcher total = TOTAL.matcher(message);
            if (total.find() && pendingFingerprint != null) {
                long duration = Long.parseLong(total.group(1));
                String fingerprint = pendingFingerprint;
                String sample = pendingSample;
                boolean errorLine = pendingError;
                long at = pendingAt;
                aggregates.computeIfAbsent(fingerprint, key -> new Aggregate(sample))
                        .record(duration, at, errorLine);
                pendingFingerprint = null;
                pendingSample = null;
                pendingError = false;
                continue;
            }
            Matcher slow = SLOW_SQL.matcher(message);
            if (slow.find()) {
                String sql = slow.group(2);
                aggregates.computeIfAbsent(fingerprint(sql), key -> new Aggregate(truncate(sql)))
                        .record(Long.parseLong(slow.group(1)), entry.timestamp(), "ERROR".equals(entry.level()));
                continue;
            }
            Matcher direct = DURATION.matcher(message);
            if (direct.find() && SQL_HINT.matcher(message).find()) {
                aggregates.computeIfAbsent(fingerprint(message), key -> new Aggregate(truncate(message)))
                        .record(Long.parseLong(direct.group(1)), entry.timestamp(), "ERROR".equals(entry.level()));
                continue;
            }
            if (SQL_TROUBLE.matcher(message).find()) {
                aggregates.computeIfAbsent(fingerprint(message), key -> new Aggregate(truncate(message)))
                        .recordError(entry.timestamp());
            }
        }
        boolean truncated = lines.truncated() || lines.status().equals("PARTIAL");
        if (aggregates.isEmpty()) {
            return new SqlAnalysisReport(serviceId, sourceId, startMs, endMs,
                    truncated ? "PARTIAL" : "NO_MATCHES", truncated ? "INCOMPLETE_SCAN" : "NO_SQL_LINES",
                    lines.entries().size(), truncated, List.of());
        }
        List<Statement> statements = aggregates.entrySet().stream()
                .map(item -> item.getValue().toStatement(item.getKey(), properties.getSlowThresholdMs()))
                .sorted(Comparator.comparing(Statement::slow, Comparator.reverseOrder())
                        .thenComparing(Statement::maxDurationMs, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(Statement::executions, Comparator.reverseOrder()))
                .limit(Math.clamp(properties.getMaxStatements(), 1, 50))
                .toList();
        return new SqlAnalysisReport(serviceId, sourceId, startMs, endMs, truncated ? "PARTIAL" : "AVAILABLE",
                truncated ? "INCOMPLETE_SCAN" : "ANALYSIS_COMPLETED", lines.entries().size(), truncated, statements);
    }

    /**
     * 判断日志行是否与 SQL 分析相关：任意级别的 SQL 执行行，或 WARN/ERROR 的数据库异常。
     * @param level 日志级别
     * @param message 已脱敏消息
     * @return 是否进入分析
     */
    private boolean isSqlRelevant(String level, String message) {
        return PREPARING.matcher(message).find() || TOTAL.matcher(message).find()
                || SLOW_SQL.matcher(message).find() || SQL_TROUBLE.matcher(message).find()
                || (("WARN".equals(level) || "ERROR".equals(level)) && SQL_HINT.matcher(message).find());
    }

    /**
     * 生成 SQL 指纹：压缩空白、关键字小写、字面量替换为占位符并截断。
     * @param sql 原始 SQL 文本
     * @return 固定长度范围内的指纹
     */
    private String fingerprint(String sql) {
        String normalized = sql.strip()
                .replaceAll("'(?:[^']|'')*'", "?")
                .replaceAll("\\b\\d+\\b", "?")
                .replaceAll("\\s+", " ")
                .toLowerCase();
        return normalized.length() > 200 ? normalized.substring(0, 200) : normalized;
    }

    /**
     * 截断样例文本，避免长 SQL 撑爆证据载荷。
     * @param text 原始文本
     * @return 有界样例
     */
    private String truncate(String text) {
        String stripped = text.strip();
        int max = Math.clamp(properties.getSampleChars(), 50, 2000);
        return stripped.length() > max ? stripped.substring(0, max) : stripped;
    }

    /**
     * 返回不可用结果，不暴露文件路径或系统异常。
     */
    private SqlAnalysisReport unavailable(String serviceId, String sourceId, long startMs, long endMs, String reason) {
        return new SqlAnalysisReport(serviceId, sourceId, startMs, endMs, "UNAVAILABLE", reason, 0, false, List.of());
    }

    /** 聚合中的单条指纹统计，耗时仅在日志给出时存在。 */
    private static final class Aggregate {
        private final String sample;
        private int executions;
        private Long maxDurationMs;
        private Long totalDurationMs;
        private long lastSeenAt;
        private boolean error;

        private Aggregate(String sample) {
            this.sample = sample;
        }

        private void record(long durationMs, long at, boolean errorLine) {
            executions++;
            maxDurationMs = maxDurationMs == null ? durationMs : Math.max(maxDurationMs, durationMs);
            totalDurationMs = totalDurationMs == null ? durationMs : totalDurationMs + durationMs;
            lastSeenAt = Math.max(lastSeenAt, at);
            error |= errorLine;
        }

        private void recordError(long at) {
            executions++;
            lastSeenAt = Math.max(lastSeenAt, at);
            error = true;
        }

        private Statement toStatement(String fingerprint, long slowThresholdMs) {
            return new Statement(fingerprint, executions, maxDurationMs, totalDurationMs, lastSeenAt, sample,
                    maxDurationMs != null && maxDurationMs >= slowThresholdMs, error);
        }
    }
}
