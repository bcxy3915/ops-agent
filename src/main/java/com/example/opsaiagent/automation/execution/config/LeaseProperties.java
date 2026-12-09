package com.example.opsaiagent.automation.execution.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/**
 * 在途任务租约与超时配置。
 * 后台执行 / 补偿任务抢占时写租约到期时刻，编排过程中按间隔续期；租约过期仍停留在在途状态，
 * 由超时扫描与启动兜底识别为结果未知并转人工。多实例下未过期租约归属持有实例，其他实例不误判。
 */
@Data
@Validated
@Component
@ConfigurationProperties(prefix = "ops-agent.execution.lease")
public class LeaseProperties {

    /** 是否启用租约超时扫描；关闭后启动兜底仍按租约过期判定，其他实例在途记录不被误标。 */
    private boolean enabled = true;

    /** 租约有效期，单位毫秒；超过该时长未续期视为任务丢失。 */
    private long timeoutMs = 600_000;

    /** 后台任务续期间隔，单位毫秒；编排步骤间隙据此刷新租约到期时刻。 */
    private long renewIntervalMs = 30_000;
}
