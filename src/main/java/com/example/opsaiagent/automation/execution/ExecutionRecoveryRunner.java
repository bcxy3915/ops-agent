package com.example.opsaiagent.automation.execution;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

/**
 * 启动兜底：识别上次进程退出时仍停留在执行 / 验证 / 观察 / 补偿中的记录。
 *
 * 后台任务随进程终止而丢失，这些记录不可能再被回写终态；启动时对租约已过期或无租约的遗留记录
 * 标记 UNKNOWN（结果未知、转人工接管），避免界面误以为变更仍在进行。租约未过期的记录视为可能仍由
 * 持有实例运行，保留不动，多实例下不误标其他实例的在途任务。系统级扫描，不按租户过滤。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExecutionRecoveryRunner implements ApplicationRunner {

    private final ExecutionMapper executions;
    private final ExecutionStateWriter stateWriter;

    @Override
    public void run(ApplicationArguments args) {
        List<ExecutionEntity> hanging = executions.selectList(
                new LambdaQueryWrapper<ExecutionEntity>()
                        .in(ExecutionEntity::getStatus, ExecutionStatus.EXECUTING,
                                ExecutionStatus.VERIFYING, ExecutionStatus.OBSERVING,
                                ExecutionStatus.COMPENSATING));
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        List<ExecutionEntity> expired = hanging.stream()
                .filter(execution -> !isLeaseAlive(execution, now))
                .toList();
        if (expired.isEmpty()) {
            return;
        }
        stateWriter.markInterrupted(expired);
        log.warn("启动兜底：已将 {} 条租约过期的遗留执行 / 验证 / 观察 / 补偿中记录标记为 UNKNOWN", expired.size());
    }

    /** 租约是否仍在有效期内；无租约的老数据按过期兜底。 */
    private boolean isLeaseAlive(ExecutionEntity execution, LocalDateTime now) {
        LocalDateTime expireAt = execution.getLeaseExpireAt();
        return expireAt != null && expireAt.isAfter(now);
    }
}
