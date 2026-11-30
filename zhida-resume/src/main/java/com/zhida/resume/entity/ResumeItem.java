package com.zhida.resume.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 简历子模块（教育/工作/项目），content 为模块内容的 JSON。 */
@Data
@TableName("resume_item")
public class ResumeItem {

    public static final String TYPE_EDU = "EDU";
    public static final String TYPE_WORK = "WORK";
    public static final String TYPE_PROJECT = "PROJECT";

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long resumeId;

    /** EDU / WORK / PROJECT */
    private String type;

    /** 同类型内的排序号，从 0 开始 */
    private Integer sort;

    /** 模块内容 JSON（如 EducationItem/WorkItem/ProjectItem 的 JSON 字符串） */
    private String content;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
