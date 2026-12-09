package com.example.opsaiagent.automation.execution;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.opsaiagent.common.error.ErrorCode;
import com.example.opsaiagent.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 受控执行编排：预检 → 产物校验 → 部署适配器 → 验证对账。
 * 编排器只决定流程与落步骤；主表状态迁移由服务层按条件更新完成。
 * 占位适配器不产生真实变更。
 */
@Component
@RequiredArgsConstructor
public class ExecutionOrchestrator {

    private final ExecutionStepMapper steps;
    private final ObjectMapper mapper;
    private final List<ChangeAdapter> adapters;
    private final ExecutionEventBus eventBus;

    /** 动作类型 → 适配器。 */
    private Map<String, ChangeAdapter> adapterMap() {
        return adapters.stream().collect(Collectors.toMap(ChangeAdapter::actionType, Function.identity()));
    }

    /**
     * 生成 dry-run 预览：执行只读预检并记录预检、产物校验步骤。
     * @param execution 执行记录
     * @return 适配器预检结果
     */
    public ChangeAdapter.AdapterResult prepare(ExecutionEntity execution) {
        ChangeAdapter adapter = requireAdapter(execution.getActionType());
        ChangeAdapter.AdapterResult precheck = adapter.dryRun(execution);
        recordStep(execution, 1, "PRE_CHECK", "只读预检", precheck);
        recordStep(execution, 2, "PACKAGE_CHECK", "产物 / 版本快照校验", packageCheck(execution));
        return precheck;
    }

    /**
     * 执行部署并完成验证对账。
     * @param execution 执行记录
     * @return 编排最终结论
     */
    public ExecutionOutcome executeAndVerify(ExecutionEntity execution) {
        ChangeAdapter adapter = requireAdapter(execution.getActionType());
        ChangeAdapter.AdapterResult deployed = adapter.execute(execution);
        recordStep(execution, 3, "DEPLOY", "白名单适配器变更", deployed);
        if (!deployed.success()) {
            return ExecutionOutcome.failed(deployed.code(), deployed.message());
        }
        ChangeAdapter.AdapterResult verified = adapter.verify(execution);
        recordStep(execution, 4, "VERIFY", "对账与观察窗", verified);
        if (!verified.success()) {
            return ExecutionOutcome.failed(verified.code(), verified.message());
        }
        return ExecutionOutcome.succeeded(verified.message());
    }

    /**
     * 补偿编排：用回退适配器把现场恢复到变更前最近快照，再做补偿后对账。
     * 仅由 REDEPLOY 失败记录触发；回退动作与对账结论交状态机落 COMPENSATED 或 FAILED。
     * @param execution 失败的执行记录
     * @return 补偿结论
     */
    public ExecutionOutcome compensate(ExecutionEntity execution) {
        ChangeAdapter adapter = requireAdapter("ROLLBACK");
        ChangeAdapter.AdapterResult restored = adapter.execute(execution);
        recordStep(execution, 5, "COMPENSATE", "补偿回退到变更前快照", restored);
        if (!restored.success()) {
            return ExecutionOutcome.failed(restored.code(), restored.message());
        }
        ChangeAdapter.AdapterResult verified = adapter.verify(execution);
        recordStep(execution, 6, "COMPENSATE_VERIFY", "补偿后对账", verified);
        if (!verified.success()) {
            return ExecutionOutcome.failed(verified.code(), verified.message());
        }
        return ExecutionOutcome.succeeded(verified.message());
    }

    /**
     * 产物 / 快照校验：REDEPLOY 必须已登记产物名；ROLLBACK 依赖历史版本快照说明。
     * @param execution 执行记录
     * @return 校验结果
     */
    private ChangeAdapter.AdapterResult packageCheck(ExecutionEntity execution) {
        if ("REDEPLOY".equals(execution.getActionType())) {
            boolean ok = execution.getArtifactName() != null && !execution.getArtifactName().isBlank();
            return new ChangeAdapter.AdapterResult(ok, ok ? "PACKAGE_REGISTERED" : "PACKAGE_MISSING",
                    ok ? "部署产物元数据已登记" : "缺少部署产物元数据", false, List.of());
        }
        boolean ok = execution.getTargetVersion() != null && !execution.getTargetVersion().isBlank();
        return new ChangeAdapter.AdapterResult(ok, ok ? "SNAPSHOT_REGISTERED" : "SNAPSHOT_MISSING",
                ok ? "回退版本快照已登记" : "缺少回退版本快照说明", false, List.of());
    }

    /**
     * 按动作类型取白名单适配器；未绑定明确拒绝。
     */
    private ChangeAdapter requireAdapter(String actionType) {
        ChangeAdapter adapter = adapterMap().get(actionType);
        if (adapter == null) {
            throw new BusinessException(ErrorCode.EXECUTION_ADAPTER_UNBOUND);
        }
        return adapter;
    }

    /**
     * 落一条编排步骤，序列化明细为脱敏 JSON；同一执行记录的同一步骤重复执行时更新而非重复插入，
     * 保证补偿自动重试不会撞步骤唯一键。
     */
    private void recordStep(ExecutionEntity execution, int stepNo, String agent, String skill,
                            ChangeAdapter.AdapterResult result) {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        ExecutionStepEntity existing = steps.selectOne(new LambdaQueryWrapper<ExecutionStepEntity>()
                .eq(ExecutionStepEntity::getTenantId, execution.getTenantId())
                .eq(ExecutionStepEntity::getExecutionId, execution.getId())
                .eq(ExecutionStepEntity::getStepNo, stepNo));
        if (existing == null) {
            var step = new ExecutionStepEntity();
            step.setId(UUID.randomUUID().toString().replace("-", ""));
            step.setTenantId(execution.getTenantId());
            step.setExecutionId(execution.getId());
            step.setStepNo(stepNo);
            step.setAgent(agent);
            step.setSkill(skill);
            step.setStatus(result.success() ? "SUCCEEDED" : "FAILED");
            step.setMessage(result.message());
            step.setErrorCode(result.code());
            step.setStartedAt(now);
            step.setCompletedAt(now);
            step.setPayload(writeJson(result.checks()));
            requireOne(steps.insert(step));
            eventBus.publish(execution.getId());
            return;
        }
        existing.setAgent(agent);
        existing.setSkill(skill);
        existing.setStatus(result.success() ? "SUCCEEDED" : "FAILED");
        existing.setMessage(result.message());
        existing.setErrorCode(result.code());
        existing.setCompletedAt(now);
        existing.setPayload(writeJson(result.checks()));
        requireOne(steps.updateById(existing));
        eventBus.publish(execution.getId());
    }

    private String writeJson(Object payload) {
        try {
            return mapper.writeValueAsString(payload == null ? List.of() : payload);
        } catch (Exception e) {
            return "[]";
        }
    }

    private void requireOne(int rows) {
        if (rows != 1) {
            throw new BusinessException(ErrorCode.EXECUTION_STATE_INVALID);
        }
    }

    /**
     * 编排结论。
     * @param succeeded 是否成功
     * @param code 固定结论码
     * @param message 结论说明
     */
    public record ExecutionOutcome(boolean succeeded, String code, String message) {
        static ExecutionOutcome succeeded(String message) {
            return new ExecutionOutcome(true, "VERIFY_PASSED", message);
        }

        static ExecutionOutcome failed(String code, String message) {
            return new ExecutionOutcome(false, code, message);
        }
    }

    /** 供测试清理步骤引用。 */
    List<ExecutionStepEntity> listSteps(String executionId) {
        return steps.selectList(new LambdaQueryWrapper<ExecutionStepEntity>()
                .eq(ExecutionStepEntity::getExecutionId, executionId)
                .orderByAsc(ExecutionStepEntity::getStepNo));
    }
}
