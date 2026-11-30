package com.zhida.interview.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("interview_question")
public class InterviewQuestion {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 岗位方向，如 Java后端 / 前端 / 通用 */
    private String positionTag;

    /** TECH / PROJECT / BEHAVIOR / SCENARIO */
    private String type;

    /** 1-5 */
    private Integer difficulty;

    private String content;

    private String answerPoints;

    @TableLogic
    private Integer deleted;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
