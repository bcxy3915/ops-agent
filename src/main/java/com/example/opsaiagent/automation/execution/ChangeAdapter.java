package com.example.opsaiagent.automation.execution;

import java.util.List;

/**
 * 变更适配器白名单契约。
 * 当前仅有测试环境占位实现，{@link #adapterBound()} 为 false，execute 不产生真实变更；
 * 真实部署通道对接前不得放开自由命令、自由 URL 或凭据写入。
 */
public interface ChangeAdapter {

    /**
     * 适配器支持的动作类型。
     * @return ROLLBACK 或 REDEPLOY
     */
    String actionType();

    /**
     * 执行前只读预检（dry-run），不连接目标系统写操作。
     * @param execution 执行记录
     * @return 预检结果
     */
    AdapterResult dryRun(ExecutionEntity execution);

    /**
     * 在白名单内执行变更；占位实现不产生真实变更。
     * @param execution 执行记录
     * @return 执行结果
     */
    AdapterResult execute(ExecutionEntity execution);

    /**
     * 对账与健康验证。
     * @param execution 执行记录
     * @return 验证结果
     */
    AdapterResult verify(ExecutionEntity execution);

    /**
     * 适配器结果。
     * @param success 是否通过
     * @param code 固定结果码，不携带原始异常
     * @param message 结论说明
     * @param adapterBound 是否已对接真实变更通道
     * @param checks 预检 / 对账明细
     */
    record AdapterResult(boolean success, String code, String message, boolean adapterBound,
                         List<CheckItem> checks) {
        /**
         * 明细项。
         * @param name 核对项
         * @param expected 预期
         * @param actual 实际
         * @param passed 是否一致
         */
        public record CheckItem(String name, String expected, String actual, boolean passed) {
        }
    }
}
