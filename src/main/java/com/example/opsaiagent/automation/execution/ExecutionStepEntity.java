package com.example.opsaiagent.automation.execution;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 执行编排步骤：预检 / 产物校验 / 部署 / 验证 顺序落库。 */
@Data
@TableName("ops_agent_execution_step")
public class ExecutionStepEntity {
    @TableId(type = IdType.INPUT)
    private String id;
    private String tenantId;
    private String executionId;
    private Integer stepNo;
    /** PRE_CHECK、PACKAGE_CHECK、DEPLOY、VERIFY。 */
    private String agent;
    private String skill;
    /** RUNNING、SUCCEEDED、FAILED、SKIPPED。 */
    private String status;
    private String message;
    private String errorCode;
    /** 结构化预检 / 对账结果 JSON，不含凭据与目标地址。 */
    private String payload;
    private LocalDateTime startedAt;
    private LocalDateTime completedAt;
}
