package com.example.opsaiagent.agent.worker;

import com.example.opsaiagent.agent.core.AgentContext;
import com.example.opsaiagent.agent.core.AgentOutcome;
import com.example.opsaiagent.inspection.service.InspectionLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 日志分析 Worker：读取绑定日志源时间窗内有界的 WARN/ERROR 日志。
 * 只读取证，日志内容作为不可信数据处理；可脱离编排独立调用。
 */
@Component
@RequiredArgsConstructor
public class LogAnalystWorker extends AbstractReadOnlyWorker {

    /** 能力域标识。 */
    public static final String WORKER_ID = "LOG_ANALYST";

    private static final int LOG_LIMIT = 100;

    private final InspectionLogService logService;

    @Override
    public String workerId() {
        return WORKER_ID;
    }

    @Override
    public AgentOutcome execute(AgentContext context) {
        String sourceId = argument(context);
        long[] window = window(context);
        return wrap(context, "LOGS", () ->
                logService.read(context.serviceId(), sourceId, window[0], window[1], LOG_LIMIT));
    }
}
