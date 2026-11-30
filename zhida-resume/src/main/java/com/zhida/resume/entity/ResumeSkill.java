package com.zhida.resume.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 规范化技能条目。 */
@Data
@TableName("resume_skill")
public class ResumeSkill {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long resumeId;

    private String name;

    /** 了解/熟练/精通 或等级 */
    private String level;

    private LocalDateTime createTime;
}
