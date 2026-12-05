package com.zhida.resume.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhida.resume.entity.ResumeItem;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ResumeItemMapper extends BaseMapper<ResumeItem> {

    /**
     * 按机构名前缀找简历：`org_name` 是 V11 加的生成列（学校/公司/项目名），前缀匹配能走 idx_type_org。
     * 只返回 resume_id，调用方再按自己的可见范围（例如"投递到我的职位"）收口——过滤能力不该顺带扩权。
     */
    @Select("SELECT DISTINCT resume_id FROM resume_item "
            + "WHERE type = #{type} AND org_name LIKE CONCAT(#{prefix}, '%')")
    List<Long> selectResumeIdsByOrgPrefix(@Param("type") String type, @Param("prefix") String prefix);
}