package com.example.opsaiagent.automation.execution.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/**
 * 补偿自动重试配置。
 * 补偿动作失败后按固定间隔自动重试，达到尝试次数上限仍失败则落失败终态转人工；
 * 重试在同一后台任务内完成，进程崩溃遗留的补偿中记录由启动兜底标记结果未知。
 */
@Data
@Validated
@Component
@ConfigurationProperties(prefix = "ops-agent.execution.compensation")
public class CompensationProperties {

    /** 补偿尝试次数上限，含首次尝试；超过该次数仍失败则落失败终态。 */
    private int maxAttempts = 3;

    /** 补偿失败后的固定重试间隔，单位毫秒。 */
    private long retryIntervalMs = 5_000;
}
