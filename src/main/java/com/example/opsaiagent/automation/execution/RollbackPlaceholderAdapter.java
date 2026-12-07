package com.example.opsaiagent.automation.execution;

import com.example.opsaiagent.automation.execution.ChangeAdapter.AdapterResult;
import com.example.opsaiagent.automation.execution.ChangeAdapter.AdapterResult.CheckItem;
import org.springframework.stereotype.Component;

import java.util.List;

/** 回退动作占位适配器：不连接目标环境，不产生真实变更。 */
@Component
public class RollbackPlaceholderAdapter implements ChangeAdapter {

    @Override
    public String actionType() {
        return "ROLLBACK";
    }

    @Override
    public AdapterResult dryRun(ExecutionEntity execution) {
        List<CheckItem> checks = List.of(
                new CheckItem("健康检查", "服务 UP", "UP（占位观测）", true),
                new CheckItem("版本基线", "存在可回退历史版本", "历史版本快照已登记（占位）", true),
                new CheckItem("配置一致性", "无未纳入管理的本地配置差异", "未接入真实配置比对", false));
        return new AdapterResult(true, "PLACEHOLDER_PRECHECK",
                "回退预检为测试环境占位结果，未连接目标环境", false, checks);
    }

    @Override
    public AdapterResult execute(ExecutionEntity execution) {
        return new AdapterResult(true, "PLACEHOLDER_EXECUTE",
                "适配器未绑定：占位回退未替换任何实例版本", false, List.of());
    }

    @Override
    public AdapterResult verify(ExecutionEntity execution) {
        List<CheckItem> checks = List.of(
                new CheckItem("目标版本", "回退至保留快照", "占位观测，未读取目标实例", false),
                new CheckItem("实例数", "与基线一致", "占位观测", false),
                new CheckItem("健康状态", "UP", "占位观测", false));
        return new AdapterResult(true, "PLACEHOLDER_VERIFY",
                "对账结果为占位，未接入真实指标与实例清单", false, checks);
    }
}
