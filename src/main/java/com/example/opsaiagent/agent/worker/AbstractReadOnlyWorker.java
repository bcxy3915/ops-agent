package com.example.opsaiagent.agent.worker;

import com.example.opsaiagent.agent.core.AgentContext;
import com.example.opsaiagent.agent.core.AgentError;
import com.example.opsaiagent.agent.core.AgentEvidence;
import com.example.opsaiagent.agent.core.AgentOutcome;
import com.example.opsaiagent.agent.core.OpsWorker;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 只读取证 Worker 基类。
 *
 * 统一处理动作参数读取、时间窗回退与异常包装；子类只负责调用对应底层取证服务并组装载荷。
 * 基类不持有其他 Worker，也不直接读写业务表。
 */
public abstract class AbstractReadOnlyWorker implements OpsWorker {

    /** 默认取证窗口长度：10 分钟。 */
    protected static final long DEFAULT_WINDOW_MS = 600_000L;

    /**
     * 从上下文读取动作参数（日志源、指标名或探针标识）。
     *
     * @param context 执行上下文
     * @return 动作参数，可为空
     */
    protected String argument(AgentContext context) {
        Object value = context.fact("argument");
        return value == null ? null : String.valueOf(value);
    }

    /**
     * 解析取证窗口；上下文未给定时以当前时刻回溯默认窗口。
     *
     * @param context 执行上下文
     * @return 长度为 2 的数组 [startMs, endMs]
     */
    protected long[] window(AgentContext context) {
        long endMs = context.endMs() != null ? context.endMs() : System.currentTimeMillis();
        long startMs = context.startMs() != null ? context.startMs() : endMs - DEFAULT_WINDOW_MS;
        return new long[]{startMs, endMs};
    }

    /**
     * 包装一次取证执行：异常转为缺口证据，不中断其他 Worker。
     *
     * @param context 执行上下文
     * @param action 动作类型
     * @param supplier 取证工作，返回载荷
     * @return 统一结果
     */
    protected AgentOutcome wrap(AgentContext context, String action, Supplier<Object> supplier) {
        long collectedAt = System.currentTimeMillis();
        String argument = argument(context);
        List<AgentEvidence> evidence = new ArrayList<>();
        try {
            Object payload = supplier.get();
            evidence.add(AgentEvidence.available("e1", workerId(), action, collectedAt, payload));
            return AgentOutcome.succeeded(evidence, null);
        } catch (Exception failure) {
            evidence.add(AgentEvidence.unavailable("e1", workerId(), action, collectedAt, "TOOL_EXECUTION_FAILED"));
            return AgentOutcome.failed(evidence, AgentError.toolFailed(failure.getClass().getSimpleName()));
        }
    }

    /**
     * 供子类读取事实映射的便捷入口。
     *
     * @param context 执行上下文
     * @return 只读事实映射
     */
    protected Map<String, Object> facts(AgentContext context) {
        return context.facts() == null ? Map.of() : context.facts();
    }
}
