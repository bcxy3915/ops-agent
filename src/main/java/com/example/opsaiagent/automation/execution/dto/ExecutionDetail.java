package com.example.opsaiagent.automation.execution.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 执行详情视图。
 * @param id 执行记录 ID
 * @param serviceId 服务登记 ID
 * @param recommendationId 来源建议 ID
 * @param taskId 来源排障任务 ID
 * @param actionType 动作类型
 * @param deployMode 部署方式：LOCAL、CONTAINER（预留）、CLOUD（预留）
 * @param status 执行状态
 * @param summary 建议说明
 * @param rootCause 根因结论
 * @param locationType 定位维度
 * @param locationCode 定位标识
 * @param targetVersion 目标版本 / 回退快照说明
 * @param artifactName 部署产物名
 * @param artifactSize 产物大小（字节）
 * @param artifactDigest 产物校验值（占位）
 * @param artifactNote 产物备注
 * @param preparedBy 预检发起人
 * @param dryRunAt 预检完成时间，UTC
 * @param approvedBy 二次批准人
 * @param approvedAt 批准时间，UTC
 * @param approveComment 批准意见
 * @param observationNote 观察窗结论占位
 * @param observationDueAt 观察窗截止时间，UTC；到点定时复检健康与告警
 * @param createdAt 创建时间，UTC
 * @param completedAt 完成时间，UTC
 * @param steps 编排步骤
 */
public record ExecutionDetail(String id, String serviceId, String recommendationId, String taskId,
                              String actionType, String deployMode, String status, String summary, String rootCause,
                              String locationType, String locationCode, String targetVersion,
                              String artifactName, Long artifactSize, String artifactDigest,
                              String artifactNote, String preparedBy, LocalDateTime dryRunAt,
                              String approvedBy, LocalDateTime approvedAt, String approveComment,
                              String observationNote, LocalDateTime observationDueAt,
                              LocalDateTime createdAt, LocalDateTime completedAt,
                              List<StepView> steps) {
}
