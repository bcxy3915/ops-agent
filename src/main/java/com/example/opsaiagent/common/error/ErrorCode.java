package com.example.opsaiagent.common.error;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum ErrorCode {
    SERVICE_NOT_FOUND(1001, "服务不存在"),
    SERVICE_ALREADY_EXISTS(1002, "服务已存在"),
    INVALID_PARAMETER(1003, "参数不合法"),
    HEALTH_CHECK_FAILED(1004, "健康检查失败"),
    USER_ALREADY_EXISTS(1005, "用户名已存在"),
    ALERT_RULE_NOT_FOUND(1006, "告警规则不存在"),
    ALERT_RULE_NAME_EXISTS(1007, "告警规则名称已存在"),
    ALERT_RULE_INVALID(1008, "告警规则参数不合法"),
    ALERT_EVENT_NOT_FOUND(1009, "告警事件不存在"),
    NOTIFICATION_CHANNEL_NOT_FOUND(1010, "通知渠道不存在"),
    NOTIFICATION_CHANNEL_NAME_EXISTS(1011, "通知渠道名称已存在"),
    NOTIFICATION_CHANNEL_INVALID(1012, "通知渠道参数不合法"),
    SNAPSHOT_NOT_FOUND(1013, "故障快照不存在"),
    DIAGNOSIS_NOT_FOUND(1014, "诊断记录不存在"),
    INTERNAL_ERROR(9999, "内部错误"),
    KNOWLEDGE_DOCUMENT_NOT_FOUND(1015, "知识文档不存在"),
    KNOWLEDGE_DOCUMENT_INVALID(1016, "知识文档参数不合法"),
    KNOWLEDGE_CASE_NOT_FOUND(1017, "知识案例不存在"),
    KNOWLEDGE_CASE_INVALID(1018, "知识案例参数不合法"),
    KNOWLEDGE_UPLOAD_FAILED(1019, "知识文档上传失败"),
    KNOWLEDGE_RELOAD_FAILED(1020, "知识库重载失败"),
    KNOWLEDGE_CONFLICT_NOT_FOUND(1021, "知识冲突记录不存在"),
    KNOWLEDGE_CONFLICT_INVALID(1022, "知识冲突裁定参数不合法"),
    KNOWLEDGE_VERSION_NOT_FOUND(1023, "知识文档版本不存在"),
    USER_NOT_FOUND(1024, "用户不存在"),
    USER_OPERATION_FORBIDDEN(1025, "禁止对该用户执行该操作"),
    ALERT_EVENT_INVALID(1026, "告警事件操作非法"),
    MAINTENANCE_WINDOW_NOT_FOUND(1027, "维护窗口不存在"),
    TENANT_NOT_FOUND(1028, "租户不存在"),
    TENANT_CODE_EXISTS(1029, "租户编码已存在"),
    DEPT_NOT_FOUND(1030, "部门不存在"),
    DEPT_CODE_EXISTS(1031, "部门编码已存在"),
    DEPT_HAS_CHILDREN(1032, "部门下存在子部门"),
    DEPT_HAS_USERS(1033, "部门下存在用户"),
    ROLE_NOT_FOUND(1034, "角色不存在"),
    ROLE_PERMISSION_INVALID(1035, "角色权限参数不合法"),
    TENANT_REQUIRED(1036, "缺少租户上下文"),
    KNOWLEDGE_REVIEW_INVALID(1037, "知识审核状态不合法"),
    KNOWLEDGE_OPERATION_FORBIDDEN(1038, "无权操作该知识文档"),
    NOT_SUPPORTED_FILE_TYPE(1039, "不支持的文件类型"),
    CHAT_TURN_BUSY(1040, "会话正在回答"),
    CHAT_TURN_EXPIRED(1041, "问答轮次已失效"),
    AGENT_TASK_NOT_FOUND(1042, "任务不存在或不可见"),
    AGENT_TASK_STATE_INVALID(1043, "任务执行状态已变化"),
    RECOMMENDATION_NOT_FOUND(1044, "建议不存在或不可见"),
    RECOMMENDATION_STATE_INVALID(1045, "建议审核状态不合法"),
    RECOMMENDATION_SELF_APPROVAL(1046, "建议生成人与审核人不能相同"),
    EXECUTION_NOT_FOUND(1047, "执行记录不存在或不可见"),
    EXECUTION_STATE_INVALID(1048, "执行状态不合法或已被变更"),
    EXECUTION_NOT_APPROVED(1049, "执行尚未通过二次批准"),
    EXECUTION_ADAPTER_UNBOUND(1050, "对应变更适配器未绑定"),
    EXECUTION_DEPLOY_MODE_UNSUPPORTED(1051, "部署方式暂未接入"),
    EXECUTION_ARTIFACT_REQUIRED(1052, "缺少部署产物"),
    EXECUTION_TARGET_NOT_CONFIGURED(1053, "服务未配置本机部署目标"),
    EXECUTION_DISPATCH_FAILED(1054, "执行任务提交失败，请稍后重试"),
    EXECUTION_RUNTIME_ERROR(1055, "执行过程发生未预期异常"),
    EXECUTION_INTERRUPTED(1056, "应用重启导致执行中断，结果未知");

    private final int code;
    private final String message;
}
