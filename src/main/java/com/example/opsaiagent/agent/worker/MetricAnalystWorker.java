package com.example.opsaiagent.agent.worker;

import com.example.opsaiagent.agent.core.AgentContext;
import com.example.opsaiagent.agent.core.AgentOutcome;
import com.example.opsaiagent.inspection.service.InspectionMetricWindowService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 指标分析 Worker：查询白名单指标的当前窗口与紧邻基线窗口，显式标识数据缺口。
 * 只读取证；可脱离编排独立调用。
 */
@Component
@RequiredArgsConstructor
public class MetricAnalystWorker extends AbstractReadOnlyWorker {

    /** 能力域标识。 */
    public static final String WORKER_ID = "METRIC_ANALYST";

    private static final int WINDOW_MINUTES = 5;

    private final InspectionMetricWindowService windows;

    @Override
    public String workerId() {
        return WORKER_ID;
    }

    @Override
    public AgentOutcome execute(AgentContext context) {
        String metric = argument(context);
        long[] window = window(context);
        return wrap(context, "METRIC_WINDOW", () ->
                windows.compare(context.serviceId(), metric, WINDOW_MINUTES, window[1]));
    }
}
