package com.example.opsaiagent.automation.execution;

import com.example.opsaiagent.automation.execution.ChangeAdapter.AdapterResult;
import com.example.opsaiagent.automation.execution.ChangeAdapter.AdapterResult.CheckItem;
import org.springframework.stereotype.Component;

import java.util.List;

/** 重新部署动作占位适配器：不连接制品库或目标环境，不产生真实变更。 */
@Component
public class RedeployPlaceholderAdapter implements ChangeAdapter {

    @Override
    public String actionType() {
        return "REDEPLOY";
    }

    @Override
    public AdapterResult dryRun(ExecutionEntity execution) {
        List<CheckItem> checks = List.of(
                new CheckItem("健康检查", "服务 UP", "UP（占位观测）", true),
                new CheckItem("版本基线", "记录当前版本与待部署版本", "基线已登记（占位）", true),
                new CheckItem("产物校验", "文件名 / 大小 / 校验值已登记", "校验值为占位", true));
        return new AdapterResult(true, "PLACEHOLDER_PRECHECK",
                "部署预检为测试环境占位结果，未连接目标环境", false, checks);
    }

    @Override
    public AdapterResult execute(ExecutionEntity execution) {
        return new AdapterResult(true, "PLACEHOLDER_EXECUTE",
                "适配器未绑定：占位部署未上传或替换任何产物", false, List.of());
    }

    @Override
    public AdapterResult verify(ExecutionEntity execution) {
        List<CheckItem> checks = List.of(
                new CheckItem("目标版本", "替换为待部署版本", "占位观测，未读取目标实例", false),
                new CheckItem("实例数", "与基线一致", "占位观测", false),
                new CheckItem("健康状态", "UP", "占位观测", false));
        return new AdapterResult(true, "PLACEHOLDER_VERIFY",
                "对账结果为占位，未接入真实指标与实例清单", false, checks);
    }
}
