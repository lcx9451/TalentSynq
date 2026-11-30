package com.zhida.framework.llm.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhida.framework.llm.entity.AiCallLog;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface AiCallLogMapper extends BaseMapper<AiCallLog> {
}
