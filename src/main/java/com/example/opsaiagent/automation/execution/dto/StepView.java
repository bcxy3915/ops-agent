package com.example.opsaiagent.automation.execution.dto;

import com.example.opsaiagent.automation.execution.ChangeAdapter.AdapterResult.CheckItem;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 编排步骤视图。
 * @param agent 步骤角色
 * @param skill 受控技能名
 * @param status 步骤状态
 * @param message 结论说明
 * @param errorCode 固定结果码
 * @param startedAt 开始时间，UTC
 * @param completedAt 完成时间，UTC
 * @param checks 预检 / 对账明细
 */
public record StepView(String agent, String skill, String status, String message, String errorCode,
                       LocalDateTime startedAt, LocalDateTime completedAt, List<CheckItem> checks) {
}
