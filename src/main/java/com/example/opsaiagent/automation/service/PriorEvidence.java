package com.example.opsaiagent.automation.service;

import java.time.LocalDateTime;

/**
 * 同服务前序任务的可复用结论证据，供后续诊断 / 排障链路参考，避免重复取证已知问题。
 *
 * @param taskType 任务类型：INSPECTION / DIAGNOSIS / TROUBLESHOOT
 * @param status 任务终态
 * @param outcome 观测结论（HEALTHY / ABNORMAL 等）
 * @param summary 前序结论摘要（根因或诊断摘要，已脱敏）
 * @param observedAt 证据采集时刻
 */
public record PriorEvidence(String taskType, String status, String outcome, String summary,
                            LocalDateTime observedAt) {
}
