package com.example.opsaiagent.automation.execution.dto;

import java.time.LocalDateTime;

/**
 * 执行记录列表项视图。
 * @param id 执行记录 ID
 * @param serviceId 服务登记 ID
 * @param recommendationId 来源建议 ID
 * @param taskId 来源排障任务 ID
 * @param actionType ROLLBACK 或 REDEPLOY
 * @param deployMode 部署方式：LOCAL、CONTAINER（预留）、CLOUD（预留）
 * @param status 执行状态
 * @param summary 建议说明
 * @param targetVersion 目标版本 / 回退快照说明
 * @param preparedBy 预检发起人
 * @param approvedBy 二次批准人
 * @param createdAt 创建时间，UTC
 * @param completedAt 完成时间，UTC
 */
public record ExecutionSummary(String id, String serviceId, String recommendationId, String taskId,
                               String actionType, String deployMode, String status, String summary,
                               String targetVersion, String preparedBy, String approvedBy,
                               LocalDateTime createdAt, LocalDateTime completedAt) {
}
