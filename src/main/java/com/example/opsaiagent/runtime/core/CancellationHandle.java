package com.example.opsaiagent.runtime.core;

/**
 * 编排过程中的取消句柄。
 *
 * 后台任务在动作前的边界由调用方复查持久化取消标志，编排器与取证扇出在多轮间隙、
 * 取证前后经本句柄复查是否已请求取消；命中即停止后续动作并转人工，已采集证据保留为中间态。
 * 句柄不强制中断阻塞中的模型或 HTTP 调用，终止语义为停止后续动作，不回滚已发生的动作。
 *
 * 回调为空实现表示编排过程不接收取消信号，确定性测试或短任务场景使用。
 */
@FunctionalInterface
public interface CancellationHandle {

    /**
     * 判断是否已请求取消当前任务。
     *
     * @return 已请求取消为 true
     */
    boolean isCancelRequested();

    /** 空实现句柄：始终不取消。 */
    CancellationHandle NONE = () -> false;
}
