package com.example.opsaiagent.agent.core;

/**
 * Worker 失败的统一错误描述。
 *
 * 只记录固定错误码与可重试标记，不携带原始异常对象与堆栈；原因类型用于区分模型不可用、
 * 工具失败、参数非法等大类，原始异常留在服务端日志。
 *
 * @param code 固定错误码
 * @param retryable 是否可重试
 * @param message 面向排查的简短说明，不暴露文件路径与内部细节
 * @param causeType 失败大类，如 MODEL_UNAVAILABLE、TOOL_FAILED、INVALID_INPUT
 */
public record AgentError(String code, boolean retryable, String message, String causeType) {

    /** 模型或服务不可用，可重试。 */
    public static AgentError modelUnavailable(String message) {
        return new AgentError("MODEL_UNAVAILABLE", true, message, "MODEL_UNAVAILABLE");
    }

    /** 取证工具执行失败，可重试。 */
    public static AgentError toolFailed(String message) {
        return new AgentError("TOOL_FAILED", true, message, "TOOL_FAILED");
    }

    /** 输入参数不被接受，不可重试。 */
    public static AgentError invalidInput(String message) {
        return new AgentError("INVALID_INPUT", false, message, "INVALID_INPUT");
    }
}
