package com.example.opsaiagent.automation.execution.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/**
 * 观察窗定时复检配置。
 * 初步对账通过后进入观察中；定时任务到点复检健康端点与窗口内新增告警，
 * 通过落成功，异常落失败转人工。开关与窗口时长、扫描周期均可配。
 */
@Data
@Validated
@Component
@ConfigurationProperties(prefix = "ops-agent.execution.observation")
public class ObservationProperties {

    /** 是否启用观察窗定时复检任务。 */
    private boolean enabled = true;

    /** 观察窗时长，单位分钟；从初步对账通过起算。 */
    private int windowMinutes = 30;

    /** 定时任务扫描周期，单位毫秒；上一次执行完成后间隔该值再跑下一次。 */
    private long fixedDelayMs = 60_000;
}
