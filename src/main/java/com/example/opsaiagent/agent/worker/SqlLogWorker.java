package com.example.opsaiagent.agent.worker;

import com.example.opsaiagent.agent.core.AgentContext;
import com.example.opsaiagent.agent.core.AgentOutcome;
import com.example.opsaiagent.inspection.service.SqlLogAnalyzer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * SQL 分析 Worker：对绑定日志源时间窗内的 SQL 行为做确定性指纹聚合与慢 SQL 标记。
 * 只读取证，不执行 SQL、不调用模型；可脱离编排独立调用。
 */
@Component
@RequiredArgsConstructor
public class SqlLogWorker extends AbstractReadOnlyWorker {

    /** 能力域标识。 */
    public static final String WORKER_ID = "SQL_ANALYST";

    private final SqlLogAnalyzer sqlAnalyzer;

    @Override
    public String workerId() {
        return WORKER_ID;
    }

    @Override
    public AgentOutcome execute(AgentContext context) {
        String sourceId = argument(context);
        long[] window = window(context);
        return wrap(context, "SQL_ANALYZE", () ->
                sqlAnalyzer.analyze(context.serviceId(), sourceId, window[0], window[1]));
    }
}
