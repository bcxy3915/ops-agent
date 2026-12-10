package com.example.opsaiagent.automation.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.example.opsaiagent.automation.entity.AgentEvidenceEntity;
import com.example.opsaiagent.automation.entity.AgentStepEntity;
import com.example.opsaiagent.automation.entity.AgentTaskEntity;
import com.example.opsaiagent.automation.diagnosis.AutonomousDiagnosisReport;
import com.example.opsaiagent.automation.troubleshoot.TroubleshootReport;
import com.example.opsaiagent.automation.mapper.AgentEvidenceMapper;
import com.example.opsaiagent.automation.mapper.AgentStepMapper;
import com.example.opsaiagent.automation.mapper.AgentTaskMapper;
import com.example.opsaiagent.common.config.InstanceIdentity;
import com.example.opsaiagent.common.error.ErrorCode;
import com.example.opsaiagent.exception.BusinessException;
import com.example.opsaiagent.inspection.dto.InspectionReport;
import com.example.opsaiagent.ops.entity.OpsServiceEntity;
import com.example.opsaiagent.runtime.core.TaskLease;
import com.example.opsaiagent.runtime.core.TaskStatus;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** 只负责短事务，采集和模型调用不得置于本服务事务内。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InspectionTaskPersistence {
    private final AgentTaskMapper tasks;
    private final AgentStepMapper steps;
    private final AgentEvidenceMapper evidence;
    private final ObjectMapper mapper;
    private final InstanceIdentity instanceIdentity;
    private final TaskLease taskLease;

    /**
     * 原子创建任务与首个实时观测步骤。
     * @param service 已授权服务
     * @param requesterTenant 发起人的可信租户
     * @param username 可信登录名
     * @param alertEventId 来源告警事件 ID，手动发起传 null
     * @return 仅供服务端执行使用的任务，包含随机执行令牌
     */
    @Transactional(rollbackFor = Exception.class)
    public AgentTaskEntity begin(OpsServiceEntity service, String requesterTenant, String username, String alertEventId) {
        AgentTaskEntity task = new AgentTaskEntity();
        task.setId(id());
        task.setTenantId(service.getTenantId());
        task.setDeptId(service.getDeptId());
        task.setServiceId(service.getId());
        task.setRequestTenantId(requesterTenant);
        task.setRequestedBy(username);
        task.setTaskType("INSPECTION");
        task.setStatus("RUNNING");
        task.setExecutionToken(id());
        task.setAlertEventId(alertEventId);
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        task.setCreatedAt(now);
        task.setStartedAt(now);
        task.setOwnerInstance(instanceIdentity.id());
        task.setLeaseExpireAt(taskLease.expireAt(now));
        task.setCancelRequested(false);
        requireOne(tasks.insert(task));
        AgentStepEntity step = new AgentStepEntity();
        step.setId(id());
        step.setTenantId(task.getTenantId());
        step.setTaskId(task.getId());
        step.setStepNo(1);
        step.setSkill("INSPECT_SERVICE");
        step.setStatus("RUNNING");
        step.setStartedAt(task.getCreatedAt());
        requireOne(steps.insert(step));
        return task;
    }

    /**
     * 原子创建独立诊断任务与初始巡检步骤。
     * @param service 已授权服务
     * @param requesterTenant 可信发起租户
     * @param username 可信用户名
     * @return 当前诊断任务
     */
    @Transactional(rollbackFor = Exception.class)
    public AgentTaskEntity beginDiagnosis(OpsServiceEntity service, String requesterTenant, String username) {
        return beginDiagnosis(service, requesterTenant, username, null);
    }

    /**
     * 原子创建独立诊断任务与初始巡检步骤，记录来源告警事件用于追溯关联。
     * @param service 已授权服务
     * @param requesterTenant 可信发起租户
     * @param username 可信用户名
     * @param alertEventId 来源告警事件 ID，手动发起传 null
     * @return 当前诊断任务
     */
    @Transactional(rollbackFor = Exception.class)
    public AgentTaskEntity beginDiagnosis(OpsServiceEntity service, String requesterTenant, String username, String alertEventId) {
        var task = begin(service, requesterTenant, username, alertEventId);
        requireOne(tasks.update(null, new LambdaUpdateWrapper<AgentTaskEntity>()
                .eq(AgentTaskEntity::getId, task.getId()).eq(AgentTaskEntity::getTenantId, task.getTenantId())
                .set(AgentTaskEntity::getTaskType, "DIAGNOSIS")));
        task.setTaskType("DIAGNOSIS");
        return task;
    }

    /**
     * 原子创建多 Agent 排障任务与初始巡检步骤。
     * @param service 已授权服务
     * @param requesterTenant 可信发起租户
     * @param username 可信用户名
     * @return 当前排障任务
     */
    @Transactional(rollbackFor = Exception.class)
    public AgentTaskEntity beginTroubleshoot(OpsServiceEntity service, String requesterTenant, String username) {
        return beginTroubleshoot(service, requesterTenant, username, null);
    }

    /**
     * 原子创建多 Agent 排障任务与初始巡检步骤，记录来源告警事件用于追溯关联。
     * @param service 已授权服务
     * @param requesterTenant 可信发起租户
     * @param username 可信用户名
     * @param alertEventId 来源告警事件 ID，手动发起传 null
     * @return 当前排障任务
     */
    @Transactional(rollbackFor = Exception.class)
    public AgentTaskEntity beginTroubleshoot(OpsServiceEntity service, String requesterTenant, String username,
                                             String alertEventId) {
        var task = begin(service, requesterTenant, username, alertEventId);
        requireOne(tasks.update(null, new LambdaUpdateWrapper<AgentTaskEntity>()
                .eq(AgentTaskEntity::getId, task.getId()).eq(AgentTaskEntity::getTenantId, task.getTenantId())
                .set(AgentTaskEntity::getTaskType, "TROUBLESHOOT")));
        task.setTaskType("TROUBLESHOOT");
        return task;
    }

    /**
     * 按任务 ID 与归属租户重新加载记录，供后台执行前做身份与状态校验。
     *
     * @param id 任务 ID
     * @param tenantId 归属租户 ID
     * @return 任务记录，不存在返回空
     */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public AgentTaskEntity reload(String id, String tenantId) {
        return tasks.selectOne(new LambdaQueryWrapper<AgentTaskEntity>()
                .eq(AgentTaskEntity::getId, id).eq(AgentTaskEntity::getTenantId, tenantId));
    }

    /**
     * 读取同服务近序终态任务的汇总结论证据，供后续诊断 / 排障链路参考复用。
     *
     * @param tenantId 归属租户 ID
     * @param serviceId 目标服务 ID
     * @param limit 回灌条数上限
     * @return 前序结论证据列表，最新优先
     */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public List<PriorEvidence> listPriorEvidence(String tenantId, String serviceId, int limit) {
        int cap = Math.min(Math.max(limit, 1), 10);
        List<AgentTaskEntity> prior = tasks.selectList(new LambdaQueryWrapper<AgentTaskEntity>()
                .eq(AgentTaskEntity::getTenantId, tenantId)
                .eq(AgentTaskEntity::getServiceId, serviceId)
                .in(AgentTaskEntity::getStatus, TaskStatus.isTerminalList())
                .orderByDesc(AgentTaskEntity::getCreatedAt).orderByDesc(AgentTaskEntity::getId)
                .last("LIMIT " + cap));
        if (prior.isEmpty()) {
            return List.of();
        }
        Map<String, AgentTaskEntity> byId = prior.stream()
                .collect(Collectors.toMap(AgentTaskEntity::getId, task -> task));
        List<String> taskIds = new ArrayList<>(byId.keySet());
        List<AgentEvidenceEntity> reports = evidence.selectList(new LambdaQueryWrapper<AgentEvidenceEntity>()
                .eq(AgentEvidenceEntity::getTenantId, tenantId)
                .in(AgentEvidenceEntity::getTaskId, taskIds)
                .in(AgentEvidenceEntity::getEvidenceType,
                        List.of("INSPECTION_REPORT", "DIAGNOSIS_REPORT", "TROUBLESHOOT_REPORT")));
        List<PriorEvidence> result = new ArrayList<>();
        for (AgentEvidenceEntity item : reports) {
            AgentTaskEntity task = byId.get(item.getTaskId());
            if (task == null) {
                continue;
            }
            result.add(new PriorEvidence(task.getTaskType(), task.getStatus(), task.getOutcome(),
                    summarize(item), item.getObservedAt()));
        }
        return result;
    }

    /**
     * 判断同租户同服务是否仍存在执行中的诊断任务，用于告警自动触发前去重，避免重复诊断。
     *
     * @param tenantId 归属租户 ID
     * @param serviceId 目标服务登记 ID
     * @return 存在执行中 DIAGNOSIS 任务为 true
     */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public boolean existsActiveDiagnosis(String tenantId, String serviceId) {
        Long count = tasks.selectCount(new LambdaQueryWrapper<AgentTaskEntity>()
                .eq(AgentTaskEntity::getTenantId, tenantId)
                .eq(AgentTaskEntity::getServiceId, serviceId)
                .eq(AgentTaskEntity::getTaskType, "DIAGNOSIS")
                .eq(AgentTaskEntity::getStatus, TaskStatus.RUNNING));
        return count != null && count > 0;
    }

    /**
     * 判断同租户同服务是否仍存在执行中的排障任务，用于告警自动触发前去重，避免重复排障。
     *
     * @param tenantId 归属租户 ID
     * @param serviceId 目标服务登记 ID
     * @return 存在执行中 TROUBLESHOOT 任务为 true
     */
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public boolean existsActiveTroubleshoot(String tenantId, String serviceId) {
        Long count = tasks.selectCount(new LambdaQueryWrapper<AgentTaskEntity>()
                .eq(AgentTaskEntity::getTenantId, tenantId)
                .eq(AgentTaskEntity::getServiceId, serviceId)
                .eq(AgentTaskEntity::getTaskType, "TROUBLESHOOT")
                .eq(AgentTaskEntity::getStatus, TaskStatus.RUNNING));
        return count != null && count > 0;
    }

    /**
     * 从汇总报告载荷提取简短摘要，按证据类型取对应结论字段。
     *
     * @param item 已持久化的汇总证据
     * @return 脱敏后的结论摘要，最长 500 字符
     */
    private String summarize(AgentEvidenceEntity item) {
        try {
            JsonNode node = mapper.readTree(item.getPayload());
            String text = switch (item.getEvidenceType()) {
                case "DIAGNOSIS_REPORT" -> text(node, "summary");
                case "TROUBLESHOOT_REPORT" -> text(node, "rootCause");
                default -> text(node, "status");
            };
            return text.length() > 500 ? text.substring(0, 500) : text;
        } catch (Exception invalid) {
            return "";
        }
    }

    /** 读取 JSON 文本字段，缺失返回空串。 */
    private String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() ? "" : value.asText("");
    }

    /**
     * 落一条步骤级工具证据，挂到对应步骤行；与汇总报告证据分属不同步骤与类型。
     *
     * @param task 本轮任务
     * @param step 已落库的步骤行
     * @param evidenceType 工具动作或专家动作标识
     * @param payload 脱敏结构化结果 JSON
     * @param observedAt 证据采集时刻
     */
    private void insertStepEvidence(AgentTaskEntity task, AgentStepEntity step, String evidenceType,
                                    String payload, LocalDateTime observedAt) {
        AgentEvidenceEntity item = new AgentEvidenceEntity();
        item.setId(id());
        item.setTenantId(task.getTenantId());
        item.setTaskId(task.getId());
        item.setStepId(step.getId());
        item.setEvidenceType(evidenceType);
        item.setPayload(payload);
        item.setObservedAt(observedAt);
        requireOne(evidence.insert(item));
    }

    /**
     * 续期租约：仅当记录仍在执行中且归属当前实例时刷新到期时刻，避免其他实例抢占的记录被续期。
     *
     * @param task 后台执行中的任务
     * @return 影响行数；0 表示记录已离开在途或归属其他实例
     */
    @Transactional(rollbackFor = Exception.class)
    public int renewLease(AgentTaskEntity task) {
        return tasks.update(null, new LambdaUpdateWrapper<AgentTaskEntity>()
                .eq(AgentTaskEntity::getId, task.getId())
                .eq(AgentTaskEntity::getTenantId, task.getTenantId())
                .eq(AgentTaskEntity::getExecutionToken, task.getExecutionToken())
                .eq(AgentTaskEntity::getOwnerInstance, instanceIdentity.id())
                .eq(AgentTaskEntity::getStatus, TaskStatus.RUNNING)
                .set(AgentTaskEntity::getLeaseExpireAt, taskLease.expireAt()));
    }

    /**
     * 置人工取消请求标志：非终态记录标记 cancelRequested，后台任务在步骤间隙协同停止。
     * 不直接落取消终态；已发出的模型 / 工具动作不保证撤销，限制在状态与提示中说明。
     *
     * @param id       任务 ID
     * @param tenantId 归属租户 ID
     * @return 影响行数；0 表示记录已终态或不可取消
     */
    @Transactional(rollbackFor = Exception.class)
    public int requestCancel(String id, String tenantId) {
        return tasks.update(null, new LambdaUpdateWrapper<AgentTaskEntity>()
                .eq(AgentTaskEntity::getId, id)
                .eq(AgentTaskEntity::getTenantId, tenantId)
                .notIn(AgentTaskEntity::getStatus, TaskStatus.isTerminalList())
                .set(AgentTaskEntity::getCancelRequested, true));
    }

    /**
     * 后台任务协同停止后落取消终态：执行中 → CANCELED，记录完成时间与固定取消码。
     *
     * @param task 后台执行中的任务
     */
    @Transactional(rollbackFor = Exception.class)
    public void finalizeCanceled(AgentTaskEntity task) {
        LocalDateTime completed = LocalDateTime.now(ZoneOffset.UTC);
        int rows = tasks.update(null, new LambdaUpdateWrapper<AgentTaskEntity>()
                .eq(AgentTaskEntity::getId, task.getId())
                .eq(AgentTaskEntity::getTenantId, task.getTenantId())
                .eq(AgentTaskEntity::getExecutionToken, task.getExecutionToken())
                .eq(AgentTaskEntity::getStatus, TaskStatus.RUNNING)
                .set(AgentTaskEntity::getStatus, TaskStatus.CANCELED)
                .set(AgentTaskEntity::getErrorCode, "AGENT_TASK_CANCELED")
                .set(AgentTaskEntity::getCompletedAt, completed));
        if (rows != 1) {
            log.warn("取消终态任务 {} 回写跳过，影响行数 {}", task.getId(), rows);
        }
    }

    /**
     * 启动兜底与超时扫描：把租约过期或无租约的遗留执行中任务标记 UNKNOWN（结果未知、转人工）。
     *
     * @param hanging 遗留执行中任务列表
     */
    @Transactional(rollbackFor = Exception.class)
    public void markInterrupted(Collection<AgentTaskEntity> hanging) {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        for (AgentTaskEntity task : hanging) {
            tasks.update(null, new LambdaUpdateWrapper<AgentTaskEntity>()
                    .eq(AgentTaskEntity::getId, task.getId())
                    .eq(AgentTaskEntity::getTenantId, task.getTenantId())
                    .eq(AgentTaskEntity::getStatus, TaskStatus.RUNNING)
                    .set(AgentTaskEntity::getStatus, TaskStatus.UNKNOWN)
                    .set(AgentTaskEntity::getErrorCode, "AGENT_TASK_INTERRUPTED")
                    .set(AgentTaskEntity::getCompletedAt, now));
        }
    }

    /**
     * 原子保存初始巡检、实际取证步骤和完整诊断证据，人工接管不冒充成功。
     * @param task 本轮诊断任务
     * @param baseline 实际巡检报告
     * @param diagnosis 实际有界循环结果
     * @return 无返回值
     * @throws JsonProcessingException 序列化失败，事务回滚
     */
    @Transactional(rollbackFor = Exception.class)
    public void completeDiagnosis(AgentTaskEntity task, InspectionReport baseline,
                                  AutonomousDiagnosisReport diagnosis) throws JsonProcessingException {
        complete(task, baseline);
        var first = steps.selectOne(new LambdaQueryWrapper<AgentStepEntity>()
                .eq(AgentStepEntity::getTenantId, task.getTenantId()).eq(AgentStepEntity::getTaskId, task.getId())
                .eq(AgentStepEntity::getStepNo, 1));
        if (first == null) throw new BusinessException(ErrorCode.AGENT_TASK_STATE_INVALID);
        for (var observed : diagnosis.steps()) {
            AgentStepEntity step = new AgentStepEntity();
            step.setId(id());
            step.setTenantId(task.getTenantId());
            step.setTaskId(task.getId());
            step.setStepNo(observed.number());
            step.setSkill(observed.action());
            step.setStatus(observed.status());
            // 工具时间使用证据的实际采集完成时间，不伪造持久化时刻为采集开始。
            var collected = diagnosis.evidence().stream().filter(item -> item.id().equals(observed.evidenceId()))
                    .findFirst().orElseThrow(() -> new BusinessException(ErrorCode.AGENT_TASK_STATE_INVALID));
            LocalDateTime time = LocalDateTime.ofInstant(Instant.ofEpochMilli(collected.collectedAt()), ZoneOffset.UTC);
            step.setStartedAt(time);
            step.setCompletedAt(time);
            requireOne(steps.insert(step));
            insertStepEvidence(task, step, observed.action(), mapper.writeValueAsString(collected.data()), time);
        }
        AgentEvidenceEntity item = new AgentEvidenceEntity();
        item.setId(id());
        item.setTenantId(task.getTenantId());
        item.setTaskId(task.getId());
        item.setStepId(first.getId());
        item.setEvidenceType("DIAGNOSIS_REPORT");
        item.setPayload(mapper.writeValueAsString(diagnosis));
        item.setObservedAt(LocalDateTime.now(ZoneOffset.UTC));
        requireOne(evidence.insert(item));
        if ("NEEDS_MANUAL".equals(diagnosis.status())) {
            requireOne(tasks.update(null, new LambdaUpdateWrapper<AgentTaskEntity>()
                    .eq(AgentTaskEntity::getId, task.getId()).eq(AgentTaskEntity::getTenantId, task.getTenantId())
                    .eq(AgentTaskEntity::getExecutionToken, task.getExecutionToken()).eq(AgentTaskEntity::getStatus, "SUCCEEDED")
                    .set(AgentTaskEntity::getStatus, "NEEDS_MANUAL").set(AgentTaskEntity::getErrorCode, diagnosis.reason())));
        }
    }

    /**
     * 原子保存排障任务结果：基线巡检、并行取证步骤与完整排障证据。
     * @param task 本轮排障任务
     * @param baseline 实际巡检报告
     * @param report 排障编排结果
     * @return 无返回值
     * @throws JsonProcessingException 序列化失败，事务回滚
     */
    @Transactional(rollbackFor = Exception.class)
    public void completeTroubleshoot(AgentTaskEntity task, InspectionReport baseline,
                                     TroubleshootReport report) throws JsonProcessingException {
        complete(task, baseline);
        var first = steps.selectOne(new LambdaQueryWrapper<AgentStepEntity>()
                .eq(AgentStepEntity::getTenantId, task.getTenantId()).eq(AgentStepEntity::getTaskId, task.getId())
                .eq(AgentStepEntity::getStepNo, 1));
        if (first == null) throw new BusinessException(ErrorCode.AGENT_TASK_STATE_INVALID);
        for (var observed : report.steps()) {
            AgentStepEntity step = new AgentStepEntity();
            step.setId(id());
            step.setTenantId(task.getTenantId());
            step.setTaskId(task.getId());
            step.setStepNo(observed.number());
            step.setSkill(observed.agent() + ":" + observed.action());
            step.setStatus(observed.status());
            var collected = report.evidence().stream().filter(item -> item.id().equals(observed.evidenceId()))
                    .findFirst().orElseThrow(() -> new BusinessException(ErrorCode.AGENT_TASK_STATE_INVALID));
            LocalDateTime time = LocalDateTime.ofInstant(Instant.ofEpochMilli(collected.collectedAt()), ZoneOffset.UTC);
            step.setStartedAt(time);
            step.setCompletedAt(time);
            requireOne(steps.insert(step));
            insertStepEvidence(task, step, observed.action(), mapper.writeValueAsString(collected.data()), time);
        }
        AgentEvidenceEntity item = new AgentEvidenceEntity();
        item.setId(id());
        item.setTenantId(task.getTenantId());
        item.setTaskId(task.getId());
        item.setStepId(first.getId());
        item.setEvidenceType("TROUBLESHOOT_REPORT");
        item.setPayload(mapper.writeValueAsString(report));
        item.setObservedAt(LocalDateTime.now(ZoneOffset.UTC));
        requireOne(evidence.insert(item));
        if ("NEEDS_MANUAL".equals(report.status())) {
            requireOne(tasks.update(null, new LambdaUpdateWrapper<AgentTaskEntity>()
                    .eq(AgentTaskEntity::getId, task.getId()).eq(AgentTaskEntity::getTenantId, task.getTenantId())
                    .eq(AgentTaskEntity::getExecutionToken, task.getExecutionToken()).eq(AgentTaskEntity::getStatus, "SUCCEEDED")
                    .set(AgentTaskEntity::getStatus, "NEEDS_MANUAL").set(AgentTaskEntity::getErrorCode, report.reason())));
        }
    }

    /**
     * 原子记录证据并结束任务，条件更新防止晚到回调重复写入。
     * @param task 当前执行任务
     * @param report 实际采集报告
     * @return 无返回值
     * @throws JsonProcessingException 结构化证据序列化失败，事务回滚
     */
    @Transactional(rollbackFor = Exception.class)
    public void complete(AgentTaskEntity task, InspectionReport report) throws JsonProcessingException {
        if (!task.getServiceId().equals(report.serviceId())) {
            throw new BusinessException(ErrorCode.AGENT_TASK_STATE_INVALID);
        }
        String payload = mapper.writeValueAsString(report);
        LocalDateTime completed = LocalDateTime.now(ZoneOffset.UTC);
        transition(task, "SUCCEEDED", report.status(), null, completed);
        AgentStepEntity step = steps.selectOne(new LambdaQueryWrapper<AgentStepEntity>()
                .eq(AgentStepEntity::getTenantId, task.getTenantId())
                .eq(AgentStepEntity::getTaskId, task.getId()).eq(AgentStepEntity::getStepNo, 1));
        if (step == null) throw new BusinessException(ErrorCode.AGENT_TASK_STATE_INVALID);
        AgentEvidenceEntity item = new AgentEvidenceEntity();
        item.setId(id());
        item.setTenantId(task.getTenantId());
        item.setTaskId(task.getId());
        item.setStepId(step.getId());
        item.setEvidenceType("INSPECTION_REPORT");
        item.setPayload(payload);
        item.setObservedAt(LocalDateTime.ofInstant(Instant.ofEpochMilli(report.completedAt()), ZoneOffset.UTC));
        requireOne(evidence.insert(item));
        finishStep(task, "SUCCEEDED", null, completed);
    }

    /**
     * 将本轮任务与步骤原子标为失败，不保存原始异常中的地址或凭据。
     * @param task 本轮执行任务
     * @return 无返回值
     */
    @Transactional(rollbackFor = Exception.class)
    public void fail(AgentTaskEntity task) {
        LocalDateTime completed = LocalDateTime.now(ZoneOffset.UTC);
        transition(task, "FAILED", null, "INSPECTION_EXECUTION_FAILED", completed);
        finishStep(task, "FAILED", "INSPECTION_EXECUTION_FAILED", completed);
    }

    /**
     * 在租户、状态和执行令牌均匹配时结束任务。
     * @param task 当前执行身份
     * @param status 终态
     * @param outcome 观测结论，可为空
     * @param error 固定错误码，可为空
     * @param completed 完成时间
     * @return 无返回值
     */
    private void transition(AgentTaskEntity task, String status, String outcome, String error, LocalDateTime completed) {
        requireOne(tasks.update(null, new LambdaUpdateWrapper<AgentTaskEntity>()
                .eq(AgentTaskEntity::getId, task.getId()).eq(AgentTaskEntity::getTenantId, task.getTenantId())
                .eq(AgentTaskEntity::getExecutionToken, task.getExecutionToken()).eq(AgentTaskEntity::getStatus, "RUNNING")
                .set(AgentTaskEntity::getStatus, status).set(AgentTaskEntity::getOutcome, outcome)
                .set(AgentTaskEntity::getErrorCode, error).set(AgentTaskEntity::getCompletedAt, completed)));
    }

    /**
     * 同步结束唯一的巡检步骤。
     * @param task 本轮任务
     * @param status 步骤终态
     * @param error 固定错误码
     * @param completed 完成时间
     * @return 无返回值
     */
    private void finishStep(AgentTaskEntity task, String status, String error, LocalDateTime completed) {
        requireOne(steps.update(null, new LambdaUpdateWrapper<AgentStepEntity>()
                .eq(AgentStepEntity::getTenantId, task.getTenantId()).eq(AgentStepEntity::getTaskId, task.getId())
                .eq(AgentStepEntity::getStepNo, 1).eq(AgentStepEntity::getStatus, "RUNNING")
                .set(AgentStepEntity::getStatus, status).set(AgentStepEntity::getErrorCode, error)
                .set(AgentStepEntity::getCompletedAt, completed)));
    }

    /**
     * 拒绝缺失或重复状态写入。
     * @param rows 受影响行数
     * @return 无返回值
     */
    private void requireOne(int rows) {
        if (rows != 1) throw new BusinessException(ErrorCode.AGENT_TASK_STATE_INVALID);
    }

    /**
     * 生成随机记录标识或执行令牌。
     * 无入参。
     * @return 32 位随机标识
     */
    private String id() {
        return UUID.randomUUID().toString().replace("-", "");
    }
}
