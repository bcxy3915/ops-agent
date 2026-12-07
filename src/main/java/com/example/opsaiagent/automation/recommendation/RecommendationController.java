package com.example.opsaiagent.automation.recommendation;

import com.example.opsaiagent.audit.annotation.AuditLog;
import com.example.opsaiagent.common.api.ApiResponse;
import com.example.opsaiagent.ratelimit.annotation.RateLimit;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 排障建议查询与人工审核入口；审核通过不触发任何自动执行。 */
@RestController
@RequestMapping("/api/agent-recommendations")
@RequiredArgsConstructor
public class RecommendationController {
    private final RecommendationService service;

    /**
     * 查询单条建议详情。
     * @param id 建议 ID
     * @return 建议详情
     */
    @Operation(summary = "查询建议详情")
    @PreAuthorize("hasAuthority('service:read') and hasAuthority('diagnosis:read')")
    @GetMapping("/{id}")
    public ApiResponse<RecommendationDetail> detail(@PathVariable String id) {
        return ApiResponse.success(service.detail(id));
    }

    /**
     * 列出可见建议，可按服务与状态过滤。
     * @param serviceId 可选服务 ID
     * @param status 可选状态
     * @param limit 上限 1～50，默认 20
     * @return 建议列表
     */
    @Operation(summary = "查询建议列表")
    @PreAuthorize("hasAuthority('service:read') and hasAuthority('diagnosis:read')")
    @GetMapping
    public ApiResponse<List<RecommendationDetail>> list(@RequestParam(required = false) String serviceId,
                                                        @RequestParam(required = false) String status,
                                                        @RequestParam(defaultValue = "20") int limit) {
        return ApiResponse.success(service.list(serviceId, status, limit));
    }

    /**
     * 人工审核建议；通过仅表示人工认可结论，不执行变更。
     * @param id 建议 ID
     * @param request 审核请求
     * @return 更新后的建议
     */
    @Operation(summary = "人工审核建议")
    @PreAuthorize("hasAuthority('service:read') and hasAuthority('recommendation:review')")
    @RateLimit(key = "recommendationReview", limit = 20, period = 60, dimension = RateLimit.Dimension.USER)
    @AuditLog(operation = "RECOMMENDATION_REVIEW", description = "人工审核排障建议")
    @PostMapping("/{id}/review")
    public ApiResponse<RecommendationDetail> review(@PathVariable String id,
                                                    @RequestBody ReviewRequest request) {
        return ApiResponse.success(service.review(id, request.approve(), request.comment()));
    }

    /**
     * 审核请求体。
     * @param approve 是否通过
     * @param comment 审核意见，可选
     */
    public record ReviewRequest(Boolean approve, String comment) {
    }
}
