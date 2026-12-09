package com.example.opsaiagent.runtime.core;

import com.example.opsaiagent.common.config.InstanceIdentity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

/**
 * 在途任务租约判定辅助。
 *
 * 后台任务抢占时写实例归属与租约到期时刻，编排过程中间隙续期；租约到期仍停留在在途状态视为
 * 任务丢失。归属其他实例且租约未过期的记录不在本实例处理范围，多实例下不误判。
 */
@Component
@RequiredArgsConstructor
public class TaskLease {

    private final TaskRuntimeProperties properties;
    private final InstanceIdentity instanceIdentity;

    /**
     * 计算租约到期时刻。
     *
     * @param now 当前 UTC 时刻
     * @return 到期时刻，UTC
     */
    public LocalDateTime expireAt(LocalDateTime now) {
        return now.plus(Duration.ofMillis(properties.getLease().getTimeoutMs()));
    }

    /**
     * 计算租约到期时刻，以当前时间为基准。
     *
     * @return 到期时刻，UTC
     */
    public LocalDateTime expireAt() {
        return expireAt(LocalDateTime.now(ZoneOffset.UTC));
    }

    /**
     * 判断任务是否仍由存活实例持有：归属当前实例且租约未过期。
     *
     * @param ownerInstance 记录归属实例标识
     * @param expireAt      租约到期时刻，可为空
     * @param now           当前 UTC 时刻
     * @return 存活持有为 true
     */
    public boolean isHeldByLiveInstance(String ownerInstance, LocalDateTime expireAt, LocalDateTime now) {
        if (expireAt == null) {
            return false;
        }
        return instanceIdentity.id().equals(ownerInstance) && expireAt.isAfter(now);
    }

    /**
     * 判断租约是否仍在有效期内，不区分归属实例。
     * 供启动兜底等只按租约有效期判定的场景复用；无租约的老数据按过期处理。
     *
     * @param expireAt 租约到期时刻，可为空
     * @param now      当前 UTC 时刻
     * @return 租约在有效期内为 true
     */
    public boolean isLeaseAlive(LocalDateTime expireAt, LocalDateTime now) {
        return expireAt != null && expireAt.isAfter(now);
    }

    /**
     * 租约超时扫描是否启用。
     *
     * @return 启用为 true
     */
    public boolean isEnabled() {
        return properties.getLease().isEnabled();
    }
}
