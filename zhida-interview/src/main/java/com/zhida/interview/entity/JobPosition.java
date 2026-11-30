package com.zhida.interview.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 职位表只读映射（zhida-job 模块的同名表，本模块只做查询，不写该表，也不修改 zhida-job 模块）。
 */
@Data
@TableName("job_position")
public class JobPosition {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long hrId;

    private String name;

    private String dept;

    private String jdDesc;

    private String salaryRange;

    private String location;

    /** OPEN / CLOSED */
    private String status;

    private String hardRules;

    private Integer deleted;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
