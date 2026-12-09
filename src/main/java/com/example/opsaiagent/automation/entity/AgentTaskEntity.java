package com.example.opsaiagent.automation.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 独立于聊天记忆的任务事实；执行令牌仅在服务端使用。 */
@Data
@TableName("ops_agent_task")
public class AgentTaskEntity {
    @TableId(type = IdType.INPUT)
    private String id;
    private String tenantId;
    private Long deptId;
    private String serviceId;
    private String requestTenantId;
    private String requestedBy;
    private String taskType;
    private String status;
    private String outcome;
    private String executionToken;
    private String errorCode;
    /** 持有在途任务的实例标识，多实例归属判定。 */
    private String ownerInstance;
    /** 租约到期时刻，UTC；过期视为任务丢失可兜底转人工。 */
    private LocalDateTime leaseExpireAt;
    /** 人工取消请求标志：true 表示后台应在步骤间隙协同停止。 */
    private Boolean cancelRequested;
    /** 后台任务开始执行时刻，UTC。 */
    private LocalDateTime startedAt;
    /** 来源告警事件 ID，仅追溯关联；手动发起的任务为空。 */
    private String alertEventId;
    private LocalDateTime createdAt;
    private LocalDateTime completedAt;
}
