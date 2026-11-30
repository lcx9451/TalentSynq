package com.zhida.interview.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 面试评估报告。 */
@Data
@TableName("interview_report")
public class InterviewReport {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long sessionId;

    private BigDecimal totalScore;

    /** 各维度得分 JSON */
    private String dims;

    private String strengths;

    private String weaknesses;

    private String suggestions;

    private Integer exported;

    private LocalDateTime createTime;
}
