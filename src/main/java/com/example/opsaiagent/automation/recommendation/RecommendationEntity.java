package com.example.opsaiagent.automation.recommendation;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 排障产生的修复建议；只有人工审批后才可能进入后续执行流程，当前版本不执行任何变更。 */
@Data
@TableName("ops_agent_recommendation")
public class RecommendationEntity {
    @TableId(type = IdType.INPUT)
    private String id;
    private String tenantId;
    private Long deptId;
    private String serviceId;
    private String taskId;
    /** PENDING、APPROVED、REJECTED 或 EXPIRED。 */
    private String status;
    /** NONE、MANUAL_INVESTIGATE、ROLLBACK、REDEPLOY、SCALE_UP、CONFIG_FIX、SQL_OPTIMIZE。 */
    private String actionType;
    private String summary;
    private String rootCause;
    private String locationType;
    private String locationCode;
    private String confidence;
    private String createdBy;
    private LocalDateTime createdAt;
    private String reviewedBy;
    private LocalDateTime reviewedAt;
    private String reviewComment;
}
