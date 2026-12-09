package com.example.opsaiagent.agent.core;

/**
 * 单次任务的时间预算。
 *
 * 由编排层在派发前生成，Worker 只读取用，不自行放大预算；超时判定以单调时间为准，
 * 不依赖系统时钟回拨。
 *
 * @param totalMs 总预算毫秒
 * @param usedMs 已消耗毫秒
 * @param deadlineMs 截止时刻（单调时间基准）
 */
public record AgentBudget(long totalMs, long usedMs, long deadlineMs) {

    /**
     * 剩余预算毫秒。
     *
     * @param now 当前单调时刻
     * @return 非负剩余毫秒
     */
    public long remainingMs(long now) {
        return Math.max(0, deadlineMs - now);
    }

    /**
     * 预算是否已耗尽。
     *
     * @param now 当前单调时刻
     * @return 耗尽为 true
     */
    public boolean exhausted(long now) {
        return remainingMs(now) <= 0;
    }
}
