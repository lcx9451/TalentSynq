package com.zhida.job.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 职位（job_position）。 */
@Data
@TableName("job_position")
public class JobPosition {

    public static final String STATUS_OPEN = "OPEN";
    public static final String STATUS_CLOSED = "CLOSED";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 发布该职位的 HR 用户 id */
    private Long hrId;

    private String name;

    private String dept;

    /** 职位描述（JD） */
    private String jdDesc;

    private String salaryRange;

    private String location;

    /** OPEN / CLOSED */
    private String status;

    /** 硬性过滤规则 JSON：{"minEducation":"本科","minYears":3,"mustSkills":[],"plusSkills":[]} */
    private String hardRules;

    /** 0 正常 1 已删除（逻辑删除） */
    @TableLogic
    private Integer deleted;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
