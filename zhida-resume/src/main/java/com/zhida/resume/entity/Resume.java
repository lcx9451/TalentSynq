package com.zhida.resume.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 简历主表。 */
@Data
@TableName("resume")
public class Resume {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private String title;

    /** JSON 字符串：姓名/电话/邮箱/求职意向 */
    private String baseInfo;

    /** 个人优势 */
    private String summary;

    /** DRAFT / COMPLETED */
    private String status;

    /** 上传原件的对象 key（StorageService） */
    private String fileObjectKey;

    /** 0 正常 1 已删除 */
    private Integer deleted;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
