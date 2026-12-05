package com.zhida.interview.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhida.interview.entity.InterviewQa;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface InterviewQaMapper extends BaseMapper<InterviewQa> {

    /** 一次查出一批会话的题目数（避免列表页 N+1）。 */
    @Select({"<script>",
            "SELECT session_id AS sid, COUNT(*) AS asked FROM interview_qa",
            "WHERE session_id IN",
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>",
            "GROUP BY session_id",
            "</script>"})
    List<Map<String, Object>> countBySessionIds(@Param("ids") List<Long> ids);
}
