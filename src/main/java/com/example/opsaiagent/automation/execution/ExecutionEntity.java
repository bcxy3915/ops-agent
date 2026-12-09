package com.example.opsaiagent.automation.execution;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 受控变更执行记录。
 * 只有人工审核通过、且动作类型为 ROLLBACK / REDEPLOY 的建议才能进入执行器；
 * 适配器当前为测试环境占位，不产生真实变更。
 */
@Data
@TableName("ops_agent_execution")
public class ExecutionEntity {
    @TableId(type = IdType.INPUT)
    private String id;
    private String tenantId;
    private Long deptId;
    private String serviceId;
    private String recommendationId;
    private String taskId;
    /** ROLLBACK 或 REDEPLOY。 */
    private String actionType;
    /** 部署方式：LOCAL（本机）、CONTAINER / CLOUD（预留，适配器未接入）。 */
    private String deployMode;
    /** 见 {@link ExecutionStatus}。 */
    private String status;
    private String summary;
    private String rootCause;
    private String locationType;
    private String locationCode;
    /** REDEPLOY 产物元数据；ROLLBACK 记录目标版本快照说明。 */
    private String artifactName;
    private Long artifactSize;
    private String artifactDigest;
    private String artifactNote;
    private String targetVersion;
    private String preparedBy;
    private LocalDateTime dryRunAt;
    private String approvedBy;
    private LocalDateTime approvedAt;
    private String approveComment;
    private String executedBy;
    private LocalDateTime startedAt;
    private LocalDateTime completedAt;
    private String errorCode;
    /** 验证器观察窗结论占位，不接入真实定时观察任务。 */
    private String observationNote;
    /** 观察窗截止时间，UTC；到点由定时任务复检健康与告警。 */
    private LocalDateTime observationDueAt;
    /** 补偿已尝试次数（含首次），用于重试上限控制。 */
    private Integer compensateAttempts;
    /** 持有在途任务的实例标识，多实例归属判定。 */
    private String ownerInstance;
    /** 租约到期时刻，UTC；过期视为任务丢失可兜底转人工。 */
    private LocalDateTime leaseExpireAt;
    /** 人工取消请求标志：true 表示后台应在步骤间隙协同停止。 */
    private Boolean cancelRequested;
    /** 当前执行随机令牌，禁止通过 API 返回。 */
    private String executionToken;
    private LocalDateTime createdAt;
}
