package com.example.opsaiagent.agent.core;

/**
 * 专职 Worker 统一契约。
 *
 * 每个 Worker 对应一个只读能力域，可脱离编排被独立注入调用；Worker 之间不互相引用、
 * 不直接落业务表、不暴露 Controller。执行所需事实由上下文提供，结果统一走 AgentOutcome。
 */
public interface OpsWorker {

    /**
     * Worker 能力域标识，用于总控路由、证据来源与日志定位。
     *
     * @return 稳定唯一的 Worker 标识，如 SQL_ANALYST
     */
    String workerId();

    /**
     * 在给定上下文内执行一次只读取证或综合判断。
     *
     * @param context 执行上下文
     * @return 统一执行结果
     */
    AgentOutcome execute(AgentContext context);
}
