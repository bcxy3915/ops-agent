package com.example.opsaiagent.ratelimit.exception;

/**
 * 分布式限流服务不可用时抛出；处理器按 503 返回，不把限流基础设施故障伪装成拒绝服务。
 */
public class RateLimitUnavailableException extends RuntimeException {

    /**
     * 限流基础设施不可用异常。
     * @param message 提示信息
     */
    public RateLimitUnavailableException(String message) {
        super(message);
    }

    /**
     * 限流基础设施不可用异常，保留原始原因类型用于日志。
     * @param cause 底层异常
     */
    public RateLimitUnavailableException(Throwable cause) {
        super(cause == null ? "分布式限流服务不可用" : "分布式限流服务不可用", cause);
    }
}
