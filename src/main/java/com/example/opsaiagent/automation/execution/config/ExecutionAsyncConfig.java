package com.example.opsaiagent.automation.execution.config;

import com.example.opsaiagent.common.config.ContextPropagatingTaskDecorator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * 受控变更执行专用线程池。
 *
 * 部署 / 回退编排包含停进程、备份、替换、拉起与健康轮询，长耗时且阻塞在外部动作上；
 * 不能占用 HTTP 请求线程，也不应与 SSE 流式的 MVC 异步池共用。任务提交时由
 * {@link ContextPropagatingTaskDecorator} 捕获租户 / 部门 / 用户上下文，后台线程恢复后执行。
 */
@Configuration
public class ExecutionAsyncConfig {

    /**
     * 执行编排后台线程池；队列满时抛出 {@link java.util.concurrent.RejectedExecutionException}，
     * 由服务层回滚抢占状态并提示重试，避免记录悬挂在执行中。
     *
     * @return 执行专用 Executor
     */
    @Bean("executionExecutor")
    public Executor executionExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(50);
        executor.setKeepAliveSeconds(60);
        executor.setThreadNamePrefix("exec-run-");
        executor.setTaskDecorator(new ContextPropagatingTaskDecorator());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.initialize();
        return executor;
    }
}
