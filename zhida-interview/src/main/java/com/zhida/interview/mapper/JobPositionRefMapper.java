package com.zhida.interview.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhida.interview.entity.JobPosition;
import org.apache.ibatis.annotations.Mapper;

/** 只读映射 zhida-job 的 job_position 表（本模块不做任何写操作）。 */
@Mapper
public interface JobPositionRefMapper extends BaseMapper<JobPosition> {
}
