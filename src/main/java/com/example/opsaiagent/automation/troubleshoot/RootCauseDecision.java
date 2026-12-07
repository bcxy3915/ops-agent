package com.example.opsaiagent.automation.troubleshoot;

/**
 * 根因综合专家的结构化决策，服务端校验证据引用后才采纳。
 * @param rootCause 根因分析，只允许基于证据的陈述
 * @param locationCode 定位标识
 * @param locationType SQL、LOG、METRIC、PROBE、RESOURCE 或 UNKNOWN
 * @param confidence HIGH、MEDIUM、LOW 或 INSUFFICIENT
 * @param evidenceIds 引用的证据 ID，逗号分隔
 * @param recommendation NONE、MANUAL_INVESTIGATE、ROLLBACK、REDEPLOY、SCALE_UP、CONFIG_FIX 或 SQL_OPTIMIZE
 * @param recommendationSummary 建议说明
 * @param limitations 证据局限
 */
public record RootCauseDecision(String rootCause, String locationCode, String locationType,
                                String confidence, String evidenceIds, String recommendation,
                                String recommendationSummary, String limitations) {
}
