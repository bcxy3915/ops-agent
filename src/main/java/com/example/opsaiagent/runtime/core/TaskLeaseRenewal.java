package com.example.opsaiagent.runtime.core;

/**
 * 后台编排过程中的租约续期回调。
 *
 * 编排器在多轮间隙（诊断 ReAct 轮次、排障综合前）调用，由持有持久化职责的 Runner 注入
 * 续期实现；回调返回 false 表示续期未命中（记录已离开在途或归属其他实例），编排器据此可停止。
 * 回调为空实现表示编排过程不续期（确定性测试或短任务场景）。
 */
@FunctionalInterface
public interface TaskLeaseRenewal {

    /**
     * 续期当前任务租约。
     *
     * @return 续期命中为 true；记录已离开在途状态或归属其他实例为 false
     */
    boolean renew();
}
