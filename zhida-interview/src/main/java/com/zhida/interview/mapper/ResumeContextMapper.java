package com.zhida.interview.mapper;

import com.zhida.interview.entity.ResumeItemRefRow;
import com.zhida.interview.entity.ResumeRefRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 读 zhida-resume 的三张表（resume / resume_item / resume_skill），只读不写。
 *
 * <p>为什么不用 BaseMapper + 实体：跨模块复用一个可写 Mapper 会让人以为面试模块
 * 能改简历；这里只有三条显式 SQL，读什么一目了然。
 */
@Mapper
public interface ResumeContextMapper {

    @Select("""
            SELECT id, user_id, title, base_info, summary
            FROM resume
            WHERE id = #{id} AND deleted = 0
            """)
    ResumeRefRow findResume(@Param("id") Long id);

    @Select("""
            SELECT type, content, org_name, role_name
            FROM resume_item
            WHERE resume_id = #{resumeId}
            ORDER BY sort ASC, id ASC
            """)
    List<ResumeItemRefRow> findItems(@Param("resumeId") Long resumeId);

    /** 技能带等级一起给（"Java｜精通"），模型判断深浅时用得上；列名是 name 不是 skill_name。 */
    @Select("""
            SELECT CONCAT(name, IF(level IS NULL OR level = '', '', CONCAT('｜', level)))
            FROM resume_skill
            WHERE resume_id = #{resumeId}
            ORDER BY id ASC
            """)
    List<String> findSkills(@Param("resumeId") Long resumeId);
}
