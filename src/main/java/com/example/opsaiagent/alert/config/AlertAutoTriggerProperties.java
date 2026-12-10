package com.example.opsaiagent.alert.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/**
 * 告警自动拉起排障配置。
 *
 * 诊断链路在告警 FIRING 后默认自动触发；排障为重取证链路，默认关闭，仅在开关开启且
 * 事件升级级别达到门槛时自动建档。同服务已有执行中诊断或排障任务时跳过重复触发。
 */
@Data
@Validated
@Component
@ConfigurationProperties(prefix = "ops-agent.alert.auto-troubleshoot")
public class AlertAutoTriggerProperties {

    /** 是否启用告警自动拉起排障；默认关闭，避免一告警即全量并行取证。 */
    private boolean enabled = false;

    /** 触发自动排障所需的最低升级级别（0=未升级，1..N）；仅升级级别达到该值的事件触发。 */
    private int minEscalationLevel = 1;
}
