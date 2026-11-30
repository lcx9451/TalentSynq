package com.zhida.framework.llm.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhida.framework.llm.entity.LlmConfig;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface LlmConfigMapper extends BaseMapper<LlmConfig> {
}
