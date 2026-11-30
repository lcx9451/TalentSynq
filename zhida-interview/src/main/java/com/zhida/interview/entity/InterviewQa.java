package com.zhida.interview.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 逐题问答。 */
@Data
@TableName("interview_qa")
public class InterviewQa {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long sessionId;

    /** 第几问 */
    private Integer seq;

    private String question;

    /** BANK / LLM */
    private String questionSource;

    private String answerText;

    /** AI 对本回答的点评 */
    private String aiFeedback;

    /** 参考答案要点（题库题回填 / AI追问题生成落库） */
    private String answerPoints;

    /** 答题用时（秒） */
    private Integer durationSec;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
