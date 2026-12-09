package com.example.opsaiagent.agent.worker;

import com.example.opsaiagent.agent.core.AgentContext;
import com.example.opsaiagent.agent.core.AgentOutcome;
import com.example.opsaiagent.inspection.service.BusinessProbeService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 业务探针 Worker：执行绑定到当前服务的预登记探针，不能由调用方改变方法、地址或断言。
 * 只读取证；可脱离编排独立调用。
 */
@Component
@RequiredArgsConstructor
public class ProbeAnalystWorker extends AbstractReadOnlyWorker {

    /** 能力域标识。 */
    public static final String WORKER_ID = "PROBE_ANALYST";

    private final BusinessProbeService probes;

    @Override
    public String workerId() {
        return WORKER_ID;
    }

    @Override
    public AgentOutcome execute(AgentContext context) {
        String probeId = argument(context);
        return wrap(context, "BUSINESS_PROBE", () ->
                probes.check(context.serviceId(), probeId));
    }
}
