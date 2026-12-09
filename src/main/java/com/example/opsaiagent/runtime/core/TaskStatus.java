package com.example.opsaiagent.runtime.core;

import java.util.List;
import java.util.Set;

/**
 * 通用后台任务生命周期状态。
 *
 * 与具体业务编排解耦：执行、排障、诊断等任务在此基线上叠加自身状态机。
 * 终态不再接收状态推进；在途任务由租约、超时扫描与取消协同统一管理。
 */
public final class TaskStatus {

    /** 已创建待派发。 */
    public static final String PENDING = "PENDING";
    /** 后台任务执行中。 */
    public static final String RUNNING = "RUNNING";
    /** 成功终态。 */
    public static final String SUCCEEDED = "SUCCEEDED";
    /** 失败终态，转人工接管。 */
    public static final String FAILED = "FAILED";
    /** 已取消终态。 */
    public static final String CANCELED = "CANCELED";
    /** 证据不足 / 未形成可信结论，转人工。 */
    public static final String NEEDS_MANUAL = "NEEDS_MANUAL";
    /** 适配器未绑定或结果未知，转人工核对。 */
    public static final String UNKNOWN = "UNKNOWN";

    /** 终态集合：不再接收状态推进。 */
    private static final Set<String> TERMINAL = Set.of(SUCCEEDED, FAILED, CANCELED, NEEDS_MANUAL, UNKNOWN);

    private TaskStatus() {
    }

    /**
     * 判断是否终态。
     *
     * @param status 任务状态
     * @return 终态为 true
     */
    public static boolean isTerminal(String status) {
        return TERMINAL.contains(status);
    }

    /**
     * 终态集合（供 SQL notIn 使用）。
     *
     * @return 终态状态列表
     */
    public static List<String> isTerminalList() {
        return List.copyOf(TERMINAL);
    }
}
