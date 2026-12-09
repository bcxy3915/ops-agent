package com.example.opsaiagent.automation.troubleshoot;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;

/**
 * 多专家并行取证后的根因综合报告，结论必须引用实际证据。
 * @param status COMPLETED 或 NEEDS_MANUAL
 * @param reason 停止原因码
 * @param locationCode 定位标识，如 SQL 指纹、日志源、指标名；证据不足时为空
 * @param locationType 定位维度：SQL、LOG、METRIC、PROBE、RESOURCE 或 UNKNOWN
 * @param rootCause 根因分析；只陈述证据支持的结论
 * @param confidence 置信度 HIGH、MEDIUM、LOW 或 INSUFFICIENT
 * @param evidenceChain 结论引用的证据 ID，逗号拼接后拆分
 * @param recommendation 建议动作类型：NONE、MANUAL_INVESTIGATE、ROLLBACK、REDEPLOY、SCALE_UP、CONFIG_FIX、SQL_OPTIMIZE
 * @param recommendationSummary 建议说明，供人工审核
 * @param limitations 证据局限与未验证假设
 * @param steps 已执行的取证步骤（含并行专家）
 * @param evidence 全部真实观测证据
 */
public record TroubleshootReport(String status, String reason, String locationCode, String locationType,
                                 String rootCause, String confidence, List<String> evidenceChain,
                                 String recommendation, String recommendationSummary, String limitations,
                                 List<Step> steps, List<Evidence> evidence) {
    /**
     * 单个取证步骤。
     * @param number 顺序号
     * @param agent 执行专家名：SQL_ANALYST、LOG_ANALYST、METRIC_ANALYST、PROBE_ANALYST
     * @param action 动作名
     * @param argument 参数
     * @param evidenceId 结果证据 ID
     * @param status SUCCEEDED 或 FAILED
     */
    public record Step(int number, String agent, String action, String argument, String evidenceId, String status) {
    }

    /**
     * 观测证据。
     * @param id 证据 ID
     * @param type 证据来源类型
     * @param agent 采集专家
     * @param collectedAt 采集完成毫秒时间
     * @param data 结构化数据
     * @param status 采集观察状态 AVAILABLE/PARTIAL/UNAVAILABLE/UNKNOWN
     * @param errorCode 缺口或失败原因码，完整可用时为空
     * @param healthStatus 底层健康/可达结论，无可识别结论时为空
     */
    public record Evidence(String id, String type, String agent, long collectedAt, JsonNode data,
                           String status, String errorCode, String healthStatus) {
    }
}
