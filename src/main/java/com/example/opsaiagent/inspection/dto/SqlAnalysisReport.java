package com.example.opsaiagent.inspection.dto;

import java.util.List;

/**
 * 确定性 SQL 日志分析结果，全部来自脱敏日志行的模式匹配，不经模型推断。
 * @param serviceId 服务登记 ID
 * @param sourceId 日志源标识
 * @param startMs 窗口起点，包含
 * @param endMs 窗口终点，不包含
 * @param status AVAILABLE、PARTIAL、UNAVAILABLE 或 NO_MATCHES
 * @param reason 结果原因码
 * @param scannedEntries 实际进入分析的日志条数
 * @param truncated 是否受扫描或输出预算限制
 * @param statements 按可疑度排序的 SQL 聚合，最多 20 条
 */
public record SqlAnalysisReport(String serviceId, String sourceId, long startMs, long endMs,
                                String status, String reason, int scannedEntries, boolean truncated,
                                List<Statement> statements) {
    /**
     * 单个 SQL 指纹聚合；无耗时信息时 durations 为空，不代表执行快。
     * @param fingerprint 归一化 SQL 指纹，字面量已替换
     * @param executions 窗口内出现次数
     * @param maxDurationMs 最大耗时；无耗时信息为 null
     * @param totalDurationMs 累计耗时；无耗时信息为 null
     * @param lastSeenAt 最近一次出现时间
     * @param sample 脱敏样例文本，最多 300 字符
     * @param slow 是否达到慢 SQL 阈值
     * @param error 是否伴随 WARN/ERROR 日志
     */
    public record Statement(String fingerprint, int executions, Long maxDurationMs, Long totalDurationMs,
                            long lastSeenAt, String sample, boolean slow, boolean error) {
    }
}
