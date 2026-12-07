package com.example.opsaiagent.automation.execution;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/** 执行步骤持久化映射。 */
@Mapper
public interface ExecutionStepMapper extends BaseMapper<ExecutionStepEntity> {
}
