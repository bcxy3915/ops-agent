package com.example.opsaiagent.automation.recommendation;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/** 建议持久化映射，查询必须显式限定租户与数据范围。 */
@Mapper
public interface RecommendationMapper extends BaseMapper<RecommendationEntity> {
}
