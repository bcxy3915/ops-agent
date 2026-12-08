package com.example.opsaiagent.automation.execution;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 启动兜底：识别上次进程退出时仍停留在执行 / 验证 / 观察 / 补偿中的记录。
 *
 * 后台任务随进程终止而丢失，这些记录不可能再被回写终态；启动时统一标记为 UNKNOWN
 * （结果未知、转人工接管），避免界面或后续流程误以为变更仍在进行。系统级扫描，不按租户过滤。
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
        if (hanging.isEmpty()) {
            return;
        }
        stateWriter.markInterrupted(hanging);
        log.warn("启动兜底：已将 {} 条遗留执行 / 验证 / 观察 / 补偿中记录标记为 UNKNOWN", hanging.size());
    }
}
