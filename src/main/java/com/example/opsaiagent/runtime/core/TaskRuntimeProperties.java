package com.example.opsaiagent.runtime.core;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/**
 * 通用后台任务运行时配置。
 *
 * 覆盖后台线程池与在途任务租约；执行、排障、诊断等任务复用同一套默认值，
 * 避免各业务分别配置导致线程容量与租约口径漂移。
 */
@Data
@Validated
@Component
@ConfigurationProperties(prefix = "ops-agent.runtime")
public class TaskRuntimeProperties {

    /** 后台线程池配置。 */
    private Executor executor = new Executor();

    /** 在途任务租约配置。 */
    private Lease lease = new Lease();

    /**
     * 后台线程池参数。
     */
    @Data
    public static class Executor {

        /** 核心线程数。 */
        private int corePoolSize = 2;

        /** 最大线程数。 */
        private int maxPoolSize = 4;

        /** 队列容量。 */
        private int queueCapacity = 50;

        /** 空闲线程回收秒数。 */
        private int keepAliveSeconds = 60;

        /** 线程名前缀。 */
        private String threadNamePrefix = "agent-task-";
    }

    /**
     * 在途任务租约参数。
     */
    @Data
    public static class Lease {

        /** 是否启用租约超时扫描。 */
        private boolean enabled = true;

        /** 租约有效期，单位毫秒；超过该时长未续期视为任务丢失。 */
        private long timeoutMs = 600_000;

        /** 后台任务续期间隔，单位毫秒。 */
        private long renewIntervalMs = 30_000;
    }
}
