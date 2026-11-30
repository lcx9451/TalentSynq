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

    private String provider;

    private String model;

    private Integer tokensIn;

    private Integer tokensOut;

    private Integer costMs;

    private Integer success;

    private LocalDateTime createTime;
}
