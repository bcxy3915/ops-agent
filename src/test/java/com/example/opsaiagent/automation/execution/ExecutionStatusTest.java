package com.example.opsaiagent.automation.execution;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** 验证受控执行状态机的观察窗与自动补偿迁移合法性、终态判定。 */
class ExecutionStatusTest {

    /**
     * 初步对账通过后进观察窗，复检通过落成功、异常自动进补偿或落失败。
     * 无入参。
     */
    @Test
    void observationTransitionsAreLegal() {
        assertThat(ExecutionStatus.canTransition(ExecutionStatus.VERIFYING, ExecutionStatus.OBSERVING)).isTrue();
        assertThat(ExecutionStatus.canTransition(ExecutionStatus.OBSERVING, ExecutionStatus.SUCCEEDED)).isTrue();
        assertThat(ExecutionStatus.canTransition(ExecutionStatus.OBSERVING, ExecutionStatus.FAILED)).isTrue();
        assertThat(ExecutionStatus.canTransition(ExecutionStatus.OBSERVING, ExecutionStatus.COMPENSATING)).isTrue();
        assertThat(ExecutionStatus.canTransition(ExecutionStatus.OBSERVING, ExecutionStatus.UNKNOWN)).isTrue();
    }

    /**
     * 观察中不是终态，补偿中重试期间仍属补偿中。
     * 无入参。
     */
    @Test
    void observingIsNotTerminal() {
        assertThat(ExecutionStatus.isTerminal(ExecutionStatus.OBSERVING)).isFalse();
        assertThat(ExecutionStatus.canTransition(ExecutionStatus.COMPENSATING, ExecutionStatus.COMPENSATING)).isFalse();
    }

    /**
     * 验证通过后不再直接落成功，必须先经观察窗。
     * 无入参。
     */
    @Test
    void verifyingCannotSucceedDirectly() {
        assertThat(ExecutionStatus.canTransition(ExecutionStatus.VERIFYING, ExecutionStatus.SUCCEEDED)).isFalse();
    }

    /**
     * 在途状态可被协同取消落取消终态，取消为终态不可再推进。
     * 无入参。
     */
    @Test
    void inFlightCanTransitionToCanceled() {
        assertThat(ExecutionStatus.canTransition(ExecutionStatus.EXECUTING, ExecutionStatus.CANCELED)).isTrue();
        assertThat(ExecutionStatus.canTransition(ExecutionStatus.VERIFYING, ExecutionStatus.CANCELED)).isTrue();
        assertThat(ExecutionStatus.canTransition(ExecutionStatus.OBSERVING, ExecutionStatus.CANCELED)).isTrue();
        assertThat(ExecutionStatus.canTransition(ExecutionStatus.COMPENSATING, ExecutionStatus.CANCELED)).isTrue();
        assertThat(ExecutionStatus.isTerminal(ExecutionStatus.CANCELED)).isTrue();
        assertThat(ExecutionStatus.canTransition(ExecutionStatus.CANCELED, ExecutionStatus.FAILED)).isFalse();
    }
}
