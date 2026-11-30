package com.zhida.resume.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhida.resume.entity.Resume;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ResumeMapper extends BaseMapper<Resume> {
}
