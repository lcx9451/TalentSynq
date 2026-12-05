package com.zhida.job.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 投递/筛选池记录（job_application）。 */
@Data
@TableName("job_application")
public class JobApplication {

    public static final String SOURCE_APPLY = "APPLY";
    public static final String SOURCE_UPLOAD = "UPLOAD";

    public static final String STATUS_WAIT = "WAIT";
    public static final String STATUS_PASS = "PASS";
    public static final String STATUS_REJECT = "REJECT";
    public static final String STATUS_INTERVIEW = "INTERVIEW";

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long positionId;

    private Long resumeId;

    /** 求职者 id（HR 批量上传时为 0） */
    private Long candidateId;

    /** APPLY（求职者投递）/ UPLOAD（HR 批量上传） */
    private String source;

    /** WAIT / PASS / REJECT / INTERVIEW */
    private String status;

    /** 硬过滤明细 JSON（FilterResult） */
    private String filterResult;

    /** 硬过滤结论 PASS/REVIEW/OUT：filter_result 的冗余列，用于索引过滤与分页 */
    private String verdict;

    /** AI 简历评语 */
    private String aiComment;

    /** HR 备注 */
    private String hrRemark;

    /** 0 正常 1 已删除（逻辑删除） */
    @TableLogic
    private Integer deleted;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
