package com.example.opsaiagent.automation.execution;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/** 执行记录持久化映射，查询必须显式限定租户与数据范围。 */
@Mapper
public interface ExecutionMapper extends BaseMapper<ExecutionEntity> {
}
