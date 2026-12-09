package com.example.opsaiagent.agent.core;

import java.util.List;

/**
 * Worker 统一执行结果。
 *
 * 一个结果只表达一种终态：成功、失败或转人工；证据随结果返回，供编排层汇总与校验。
 * 综合类 Worker 可在 conclusion 给出归纳结论，取证类 Worker 结论留空、事实落在证据中。
 */
public record AgentOutcome(String status, List<AgentEvidence> evidence, String conclusion, AgentError error) {

    /** 成功：产出可用证据或结论。 */
    public static final String SUCCEEDED = "SUCCEEDED";

    /** 失败：执行异常，携带错误描述。 */
    public static final String FAILED = "FAILED";

    /** 转人工：证据不足或输出未被服务端接受，需人工继续排查。 */
    public static final String NEEDS_MANUAL = "NEEDS_MANUAL";

    /**
     * 构造成功结果。
     *
     * @param evidence 采集到的证据
     * @param conclusion 结论文本，可为空
     * @return 成功结果
     */
    public static AgentOutcome succeeded(List<AgentEvidence> evidence, String conclusion) {
        return new AgentOutcome(SUCCEEDED, List.copyOf(evidence), conclusion, null);
    }

    /**
     * 构造失败结果。
     *
     * @param evidence 失败前已采集到的证据，可为空列表
     * @param error 错误描述
     * @return 失败结果
     */
    public static AgentOutcome failed(List<AgentEvidence> evidence, AgentError error) {
        return new AgentOutcome(FAILED, List.copyOf(evidence), null, error);
    }

    /**
     * 构造转人工结果。
     *
     * @param evidence 已采集到的证据
     * @param conclusion 转人工说明
     * @return 转人工结果
     */
    public static AgentOutcome needsManual(List<AgentEvidence> evidence, String conclusion) {
        return new AgentOutcome(NEEDS_MANUAL, List.copyOf(evidence), conclusion, null);
    }

    /**
     * 是否为成功终态。
     *
     * @return 成功为 true
     */
    public boolean isSucceeded() {
        return SUCCEEDED.equals(status);
    }
}
