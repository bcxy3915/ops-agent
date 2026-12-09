package com.example.opsaiagent.runtime.core;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 取证并行扇出专用虚拟线程执行器。
 *
 * 取证子任务是短阻塞 IO（读日志、查指标、探针、SQL 分析），由 JVM 虚拟线程承载；
 * 不占用主任务后台平台线程池，避免主任务持线程等待子任务形成容量倒挂。执行器由 Spring
 * 管理生命周期，应用关闭时统一优雅停止，业务代码不新建也不关闭执行器。
 */
@Configuration
public class ForensicVirtualExecutorConfig {

    /**
     * 每个取证子任务分配一个虚拟线程，线程名前缀 forensic-。
     * Spring 会对 ExecutorService bean 在应用关闭时调用 shutdown 优雅停止。
     *
     * @return 虚拟线程执行器
     */
    @Bean("forensicVirtualExecutor")
    public ExecutorService forensicVirtualExecutor() {
        return Executors.newThreadPerTaskExecutor(
                Thread.ofVirtual().name("forensic-", 0).factory());
    }
}
