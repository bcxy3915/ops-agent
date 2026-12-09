package com.example.opsaiagent.automation.execution;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** 受控执行状态机；只允许白名单动作类型进入执行器。 */
public final class ExecutionStatus {

    /** 待 dry-run 预览。 */
    public static final String PENDING_DRYRUN = "PENDING_DRYRUN";
    /** dry-run 预览已生成，待二次批准。 */
    public static final String DRY_RUN_READY = "DRY_RUN_READY";
    /** 二次批准通过，待执行。 */
    public static final String APPROVED = "APPROVED";
    /** 部署中。 */
    public static final String EXECUTING = "EXECUTING";
    /** 验证对账中。 */
    public static final String VERIFYING = "VERIFYING";
    /** 观察中：初步对账通过，进入观察窗等待定时复检健康与告警。 */
    public static final String OBSERVING = "OBSERVING";
    /** 成功终态。 */
    public static final String SUCCEEDED = "SUCCEEDED";
    /** 失败终态，转人工接管。 */
    public static final String FAILED = "FAILED";
    /** 补偿中：主变更失败后触发反向回退，后台执行恢复与对账。 */
    public static final String COMPENSATING = "COMPENSATING";
    /** 已补偿终态：现场已回退到变更前快照并对账通过。 */
    public static final String COMPENSATED = "COMPENSATED";
    /** 已取消终态。 */
    public static final String CANCELED = "CANCELED";
    /** 适配器未绑定 / 结果未知。 */
    public static final String UNKNOWN = "UNKNOWN";

    /** 可进入执行器的建议动作类型。 */
    public static final Set<String> EXECUTABLE_ACTIONS = Set.of("ROLLBACK", "REDEPLOY");

    /** 本机部署：主机 jar 进程，已支持。 */
    public static final String DEPLOY_LOCAL = "LOCAL";
    /** 容器化部署：预留，适配器未接入。 */
    public static final String DEPLOY_CONTAINER = "CONTAINER";
    /** 云服务器部署：预留，适配器未接入。 */
    public static final String DEPLOY_CLOUD = "CLOUD";

    /** 当前已接入适配器的部署方式。 */
    public static final Set<String> SUPPORTED_DEPLOY_MODES = Set.of(DEPLOY_LOCAL);

    /** 终态：不再接收状态推进。 */
    private static final Set<String> TERMINAL = Set.of(SUCCEEDED, FAILED, COMPENSATED, CANCELED, UNKNOWN);

    /**
     * 终态集合（供 SQL notIn 使用）。
     * @return 终态状态列表
     */
    public static List<String> isTerminalList() {
        return List.copyOf(TERMINAL);
    }

    /** 合法状态迁移表。 */
    private static final Map<String, Set<String>> TRANSITIONS = Map.of(
            PENDING_DRYRUN, Set.of(DRY_RUN_READY, CANCELED, UNKNOWN),
            DRY_RUN_READY, Set.of(APPROVED, CANCELED, UNKNOWN),
            APPROVED, Set.of(EXECUTING, CANCELED, UNKNOWN),
            EXECUTING, Set.of(VERIFYING, FAILED, UNKNOWN, CANCELED),
            VERIFYING, Set.of(OBSERVING, FAILED, UNKNOWN, CANCELED),
            OBSERVING, Set.of(SUCCEEDED, FAILED, COMPENSATING, UNKNOWN, CANCELED),
            FAILED, Set.of(COMPENSATING, UNKNOWN),
            COMPENSATING, Set.of(COMPENSATED, FAILED, UNKNOWN, CANCELED));

    private ExecutionStatus() {
    }

    /**
     * 判断从当前状态迁移到目标状态是否合法。
     * @param from 当前状态
     * @param to 目标状态
     * @return 合法为 true
     */
    public static boolean canTransition(String from, String to) {
        return TRANSITIONS.getOrDefault(from, Set.of()).contains(to);
    }

    /**
     * 是否终态。
     * @param status 状态
     * @return 终态为 true
     */
    public static boolean isTerminal(String status) {
        return TERMINAL.contains(status);
    }
}
