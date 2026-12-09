package com.example.opsaiagent.runtime.core;

import com.example.opsaiagent.common.config.ContextPropagatingTaskDecorator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * 通用后台任务线程池。
 *
 * 排障、诊断等长耗时任务不在 HTTP 请求线程内执行；任务提交时由上下文装饰器
 * 捕获租户 / 部门 / 用户上下文，后台线程恢复后执行。队列满时 AbortPolicy 拒绝，
 * 由调用方回滚抢占状态并提示重试，避免记录悬挂在在途状态。
 */
@Configuration
public class TaskExecutorConfig {

    /**
     * 通用后台执行器；与 SSE 流式的 MVC 异步池隔离，互不挤占。
     *
     * @param properties 运行时配置
     * @return 后台任务 Executor
     */
    @Bean("taskExecutor")
    public Executor taskExecutor(TaskRuntimeProperties properties) {
        TaskRuntimeProperties.Executor pool = properties.getExecutor();
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(pool.getCorePoolSize());
        executor.setMaxPoolSize(pool.getMaxPoolSize());
        executor.setQueueCapacity(pool.getQueueCapacity());
        executor.setKeepAliveSeconds(pool.getKeepAliveSeconds());
        executor.setThreadNamePrefix(pool.getThreadNamePrefix());
        executor.setTaskDecorator(new ContextPropagatingTaskDecorator());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.initialize();
        return executor;
    }
}
