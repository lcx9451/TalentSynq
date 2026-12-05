package com.zhida.interview.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 面试会话。 */
@Data
@TableName("interview_session")
public class InterviewSession {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    /** 关联职位（可空=通用方向） */
    private Long positionId;

    /** 绑定的简历（可空=按方向追问；非空时开题与追问都围绕这份简历） */
    private Long resumeId;

    /** 岗位方向 */
    private String direction;

    /** ONGOING / FINISHED */
    private String status;

    /** 面试录像对象key */
    private String videoObjectKey;

    private Long videoSize;

    private Integer maxRounds;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
