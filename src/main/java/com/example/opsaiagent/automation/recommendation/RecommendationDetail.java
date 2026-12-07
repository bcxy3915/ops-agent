package com.example.opsaiagent.automation.recommendation;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 建议视图，不暴露内部执行计划。
 * @param id 建议 ID
 * @param serviceId 服务 ID
 * @param taskId 关联排障任务 ID
 * @param status PENDING、APPROVED、REJECTED 或 EXPIRED
 * @param actionType 建议动作类型
 * @param summary 建议说明
 * @param rootCause 根因结论
 * @param locationType 定位维度
 * @param locationCode 定位标识
 * @param confidence 置信度
 * @param createdBy 生成任务发起人
 * @param createdAt 生成时间，UTC
 * @param reviewedBy 审核人
 * @param reviewedAt 审核时间，UTC
 * @param reviewComment 审核意见
 * @param evidenceChain 证据引用列表
 */
public record RecommendationDetail(String id, String serviceId, String taskId, String status,
                                   String actionType, String summary, String rootCause, String locationType,
                                   String locationCode, String confidence, String createdBy,
                                   LocalDateTime createdAt, String reviewedBy, LocalDateTime reviewedAt,
                                   String reviewComment, List<String> evidenceChain) {
}
