package com.example.opsaiagent.automation.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.opsaiagent.automation.entity.AgentTaskEntity;
import com.example.opsaiagent.automation.mapper.AgentTaskMapper;
import com.example.opsaiagent.runtime.core.TaskStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

/**
 * 启动兜底：识别上次进程退出时仍停留在执行中的诊断 / 排障 / 巡检任务。
 *
 * 后台任务随进程终止而丢失，这些记录不可能再被回写终态；启动时对租约已过期或无租约的遗留任务
 * 标记 UNKNOWN（结果未知、转人工接管），避免界面误以为任务仍在进行。租约未过期的任务视为可能仍由
 * 持有实例运行，保留不动，多实例下不误标其他实例的在途任务。系统级扫描，不按租户过滤。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AgentTaskRecoveryRunner implements ApplicationRunner {

    private final AgentTaskMapper tasks;
    private final InspectionTaskPersistence persistence;

    @Override
    public void run(ApplicationArguments args) {
        List<AgentTaskEntity> hanging = tasks.selectList(
                new LambdaQueryWrapper<AgentTaskEntity>()
                        .eq(AgentTaskEntity::getStatus, TaskStatus.RUNNING));
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        List<AgentTaskEntity> expired = hanging.stream()
                .filter(task -> !isLeaseAlive(task, now))
                .toList();
        if (expired.isEmpty()) {
            return;
        }
        persistence.markInterrupted(expired);
        log.warn("启动兜底：已将 {} 条租约过期的遗留执行中任务标记为 UNKNOWN", expired.size());
    }

    /** 租约是否仍在有效期内；无租约的老数据按过期兜底。 */
    private boolean isLeaseAlive(AgentTaskEntity task, LocalDateTime now) {
        LocalDateTime expireAt = task.getLeaseExpireAt();
        return expireAt != null && expireAt.isAfter(now);
    }
}
