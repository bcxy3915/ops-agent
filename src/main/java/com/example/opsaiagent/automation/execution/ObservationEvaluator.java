package com.example.opsaiagent.automation.execution;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.opsaiagent.alert.dto.AlertEventStatus;
import com.example.opsaiagent.alert.entity.AlertEventEntity;
import com.example.opsaiagent.alert.mapper.AlertEventMapper;
import com.example.opsaiagent.automation.execution.config.LocalDeployProperties;
import com.example.opsaiagent.automation.execution.config.ObservationProperties;
import com.example.opsaiagent.ops.entity.OpsServiceEntity;
import com.example.opsaiagent.ops.mapper.OpsServiceMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

/**
 * 观察窗复检器。
 * 到点后同时复检健康端点与窗口内触发中告警：任一不满足即判定观察窗未通过，
 * 由定时任务落失败终态转人工；不做自动补偿。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ObservationEvaluator {

    private final LocalProcessOperator operator;
    private final AlertEventMapper alertEventMapper;
    private final OpsServiceMapper serviceMapper;
    private final ObservationProperties properties;

    /**
     * 复检一条观察中的执行记录。
     * 告警归属口径：统计与本服务同名的 FIRING 事件；规则服务为空（全局规则）产生的告警按部门快照
     * 归并到同部门服务的观察窗；服务名非空且不匹配的跨服务告警自然排除。
     *
     * @param execution 观察中的执行记录
     * @return 复检结论，含是否通过与可读说明
     */
    public ObservationVerdict evaluate(ExecutionEntity execution) {
        OpsServiceEntity service = serviceMapper.selectById(execution.getServiceId());
        if (service == null) {
            return new ObservationVerdict(false, "未登记服务，无法复检健康端点与告警");
        }
        LocalDeployProperties.Target target = operator.target(execution.getServiceId());
        if (target == null) {
            return new ObservationVerdict(false, "未登记本机部署目标，无法复检健康端点");
        }
        if (!operator.healthy(target)) {
            return new ObservationVerdict(false, "健康端点未通过：服务在观察窗内不可用");
        }
        LocalDateTime windowStart = windowStart(execution);
        Long firingCount = alertEventMapper.selectCount(new LambdaQueryWrapper<AlertEventEntity>()
                .eq(AlertEventEntity::getTenantId, execution.getTenantId())
                .eq(AlertEventEntity::getStatus, AlertEventStatus.FIRING.name())
                .ge(AlertEventEntity::getFiredAt, windowStart)
                .and(w -> attachServiceScope(w, execution, service.getName())));
        if (firingCount != null && firingCount > 0) {
            return new ObservationVerdict(false, "观察窗内存在 " + firingCount + " 条触发中告警");
        }
        return new ObservationVerdict(true, "观察窗内健康正常，且无新增触发中告警");
    }

    /**
     * 组装告警服务归属条件：同名服务告警；全局规则（service 为空）按执行记录部门快照归并。
     *
     * @param wrapper   条件包装器
     * @param execution 执行记录，取部门快照
     * @param serviceName 本服务名
     * @return 组装后的条件包装器
     */
    private LambdaQueryWrapper<AlertEventEntity> attachServiceScope(LambdaQueryWrapper<AlertEventEntity> wrapper,
                                                                    ExecutionEntity execution, String serviceName) {
        wrapper.eq(AlertEventEntity::getService, serviceName);
        if (execution.getDeptId() != null) {
            wrapper.or(global -> global
                    .and(blank -> blank.isNull(AlertEventEntity::getService)
                            .or().eq(AlertEventEntity::getService, ""))
                    .eq(AlertEventEntity::getDeptId, execution.getDeptId()));
        }
        return wrapper;
    }

    /**
     * 计算观察窗起始时间：优先用截止时间回退窗口时长，截止时间缺失时按当前时间回退。
     */
    private LocalDateTime windowStart(ExecutionEntity execution) {
        LocalDateTime dueAt = execution.getObservationDueAt();
        LocalDateTime baseline = dueAt != null ? dueAt : LocalDateTime.now(ZoneOffset.UTC);
        return baseline.minusMinutes(properties.getWindowMinutes());
    }

    /**
     * 观察窗复检结论。
     *
     * @param succeeded 是否通过
     * @param reason    可读说明，落库到观察窗结论
     */
    public record ObservationVerdict(boolean succeeded, String reason) {
    }
}
