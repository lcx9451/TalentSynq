package com.zhida.framework.llm.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("ai_call_log")
public class AiCallLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String scene;

    /** 业务对象标识：resume:{id} / session:{id} / application:{id} / config:{id} */
    private String bizId;

    /** 一次 HTTP 请求的追踪 ID，异步任务为空 */
    private String requestId;

    /** 提示词版本（PromptRegistry 维护），0/空表示未受控 */
    private Integer promptVersion;

    /** 提示词指纹：messages 拼接的 SHA-256 前 16 位，用于识别"文案被悄悄改过" */
    private String promptHash;

    private String provider;

    private String model;

    private Integer tokensIn;

    private Integer tokensOut;

    private Integer costMs;

    private Integer success;

    private LocalDateTime createTime;
}
