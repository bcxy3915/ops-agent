package com.example.opsaiagent.agent.supervisor;

import java.util.List;

/**
 * 总控单跳路由决策。
 *
 * 模型只负责从已注册 Worker 目录中选择相关能力域并给出执行策略；选中集合、策略合法性
 * 由服务端校验后才派发。综合结论不在本决策内，由综合 Worker 依据汇聚证据产出。
 *
 * @param selectedWorkers 选中的 Worker 标识列表
 * @param strategy 执行策略：PARALLEL 并行，SERIAL 串行
 * @param reason 选路理由，简短可排查
 * @param needMoreEvidence 是否判断现有证据不足、需要补证
 */
public record SupervisorDecision(List<String> selectedWorkers, String strategy, String reason,
                                 boolean needMoreEvidence) {

    /** 并行策略。 */
    public static final String PARALLEL = "PARALLEL";

    /** 串行策略。 */
    public static final String SERIAL = "SERIAL";

    /**
     * 策略是否合法。
     *
     * @return 合法为 true
     */
    public boolean strategyValid() {
        return PARALLEL.equals(strategy) || SERIAL.equals(strategy);
    }
}
