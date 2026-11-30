package com.zhida.framework.task;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 异步任务状态表：前端通过 /api/common/tasks/{id} 轮询。 */
@Data
@TableName("sys_task")
public class SysTask {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String type;

    private Long bizId;

    /** 创建者用户 id（用于轮询归属校验），历史数据为 null 视为公开 */
    private Long userId;

    /** PENDING/RUNNING/DONE/FAILED */
    private String status;

    private String result;

    private String error;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
