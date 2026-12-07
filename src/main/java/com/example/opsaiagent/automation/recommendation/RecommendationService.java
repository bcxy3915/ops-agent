package com.example.opsaiagent.automation.recommendation;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.example.opsaiagent.automation.entity.AgentTaskEntity;
import com.example.opsaiagent.automation.mapper.AgentTaskMapper;
import com.example.opsaiagent.automation.troubleshoot.TroubleshootReport;
import com.example.opsaiagent.common.error.ErrorCode;
import com.example.opsaiagent.exception.BusinessException;
import com.example.opsaiagent.inspection.service.InspectionService;
import com.example.opsaiagent.rbac.service.DataScope;
import com.example.opsaiagent.security.util.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** 建议生成与人工审核；审核通过不代表系统会执行变更，当前版本没有任何执行器。 */
@Service
@RequiredArgsConstructor
public class RecommendationService {
    private static final Set<String> REVIEW_STATUS = Set.of("APPROVED", "REJECTED");
    private final RecommendationMapper recommendations;
    private final AgentTaskMapper tasks;
    private final InspectionService inspection;
    private final DataScope scope;

    /**
     * 从排障报告中提取建议并持久化；NONE/MANUAL_INVESTIGATE 不生成待审核项。
     * @param task 已完成排障任务
     * @param report 排障报告
     * @return 生成的建议；无可执行建议时为空
     */
    @Transactional(rollbackFor = Exception.class)
    public RecommendationEntity create(AgentTaskEntity task, TroubleshootReport report) {
        if (!"TROUBLESHOOT".equals(task.getTaskType())) {
            throw new BusinessException(ErrorCode.AGENT_TASK_STATE_INVALID);
        }
        if ("NONE".equals(report.recommendation()) || "MANUAL_INVESTIGATE".equals(report.recommendation())) {
            return null;
        }
        if (!"COMPLETED".equals(report.status()) || "INSUFFICIENT".equals(report.confidence())) {
            return null;
        }
        RecommendationEntity entity = new RecommendationEntity();
        entity.setId(UUID.randomUUID().toString().replace("-", ""));
        entity.setTenantId(task.getTenantId());
        entity.setDeptId(task.getDeptId());
        entity.setServiceId(task.getServiceId());
        entity.setTaskId(task.getId());
        entity.setStatus("PENDING");
        entity.setActionType(report.recommendation());
        entity.setSummary(report.recommendationSummary());
        entity.setRootCause(report.rootCause());
        entity.setLocationType(report.locationType());
        entity.setLocationCode(report.locationCode());
        entity.setConfidence(report.confidence());
        entity.setCreatedBy(task.getRequestedBy());
        entity.setCreatedAt(LocalDateTime.now(java.time.ZoneOffset.UTC));
        recommendations.insert(entity);
        return entity;
    }

    /**
     * 人工审核建议；只有 PENDING 状态可审核，状态机由条件更新保证。
     * @param recommendationId 建议 ID
     * @param approve 是否通过
     * @param comment 审核意见
     * @return 更新后的建议详情
     */
    @Transactional(rollbackFor = Exception.class)
    public RecommendationDetail review(String recommendationId, boolean approve, String comment) {
        RecommendationEntity entity = visible(recommendationId);
        if (!"PENDING".equals(entity.getStatus())) {
            throw new BusinessException(ErrorCode.RECOMMENDATION_STATE_INVALID, "建议已审核，不能重复操作");
        }
        String username = SecurityUtils.getCurrentUsername();
        if (username == null || username.isBlank()) {
            throw new BusinessException(ErrorCode.TENANT_REQUIRED);
        }
        if (entity.getCreatedBy() != null && entity.getCreatedBy().equals(username) && approve) {
            throw new BusinessException(ErrorCode.RECOMMENDATION_SELF_APPROVAL, "生成人与审核人不能相同");
        }
        int rows = recommendations.update(null, new LambdaUpdateWrapper<RecommendationEntity>()
                .eq(RecommendationEntity::getId, entity.getId())
                .eq(RecommendationEntity::getTenantId, entity.getTenantId())
                .eq(RecommendationEntity::getStatus, "PENDING")
                .set(RecommendationEntity::getStatus, approve ? "APPROVED" : "REJECTED")
                .set(RecommendationEntity::getReviewedBy, username)
                .set(RecommendationEntity::getReviewedAt, LocalDateTime.now(java.time.ZoneOffset.UTC))
                .set(RecommendationEntity::getReviewComment, comment));
        if (rows != 1) {
            throw new BusinessException(ErrorCode.RECOMMENDATION_STATE_INVALID, "建议状态已变化，请刷新");
        }
        return detail(recommendationId);
    }

    /**
     * 查询当前身份可见的建议详情。
     * @param recommendationId 建议 ID
     * @return 建议详情
     */
    public RecommendationDetail detail(String recommendationId) {
        return toDetail(visible(recommendationId));
    }

    /**
     * 按服务或状态列出可见建议。
     * @param serviceId 可选服务过滤
     * @param status 可选状态过滤
     * @param limit 上限 1～50
     * @return 建议列表，最新优先
     */
    public List<RecommendationDetail> list(String serviceId, String status, int limit) {
        if (limit < 1 || limit > 50) throw new BusinessException(ErrorCode.INVALID_PARAMETER);
        if (status != null && !REVIEW_STATUS.contains(status) && !"PENDING".equals(status)) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER);
        }
        var query = visibleQuery();
        if (serviceId != null && !serviceId.isBlank()) query.eq(RecommendationEntity::getServiceId, serviceId);
        if (status != null && !status.isBlank()) query.eq(RecommendationEntity::getStatus, status);
        query.orderByDesc(RecommendationEntity::getCreatedAt).orderByDesc(RecommendationEntity::getId)
                .last("LIMIT " + limit);
        return recommendations.selectList(query).stream().map(this::toDetail).toList();
    }

    /**
     * 加载当前可见建议，缺失或跨范围时统一拒绝。
     */
    private RecommendationEntity visible(String recommendationId) {
        var query = visibleQuery().eq(RecommendationEntity::getId, recommendationId);
        RecommendationEntity entity = recommendations.selectOne(query);
        if (entity == null) throw new BusinessException(ErrorCode.RECOMMENDATION_NOT_FOUND);
        inspection.requireVisibleService(entity.getServiceId());
        return entity;
    }

    /**
     * 构造租户与部门范围过滤。
     */
    private LambdaQueryWrapper<RecommendationEntity> visibleQuery() {
        String tenant = scope.tenantId();
        if (tenant == null || tenant.isBlank()) throw new BusinessException(ErrorCode.TENANT_REQUIRED);
        var query = new LambdaQueryWrapper<RecommendationEntity>();
        if (!scope.isPlatformTenant()) {
            query.eq(RecommendationEntity::getTenantId, tenant);
            if (scope.deptId() != null) {
                List<Long> departments = scope.visibleDeptIds();
                if (departments.isEmpty()) query.apply("1 = 0");
                else query.in(RecommendationEntity::getDeptId, departments);
            }
        }
        return query;
    }

    /**
     * 实体转视图；当前不关联证据链，后续由报告详情提供。
     */
    private RecommendationDetail toDetail(RecommendationEntity entity) {
        return new RecommendationDetail(entity.getId(), entity.getServiceId(), entity.getTaskId(),
                entity.getStatus(), entity.getActionType(), entity.getSummary(), entity.getRootCause(),
                entity.getLocationType(), entity.getLocationCode(), entity.getConfidence(), entity.getCreatedBy(),
                entity.getCreatedAt(), entity.getReviewedBy(), entity.getReviewedAt(), entity.getReviewComment(),
                List.of());
    }
}
