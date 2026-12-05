package com.zhida.framework.audit.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhida.framework.audit.entity.AuditLog;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface AuditLogMapper extends BaseMapper<AuditLog> {
}
