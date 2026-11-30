package com.zhida.resume.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 简历版本快照（AI 采纳前自动备份等）。 */
@Data
@TableName("resume_snapshot")
public class ResumeSnapshot {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long resumeId;

    /** 快照原因，如 AI采纳前自动备份 */
    private String reason;

    /** 整份简历结构化快照（JSON 字符串） */
    private String content;

    private LocalDateTime createTime;
}
