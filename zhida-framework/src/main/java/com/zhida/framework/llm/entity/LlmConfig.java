package com.zhida.framework.llm.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 大模型配置（管理端维护）。 */
@Data
@TableName("llm_config")
public class LlmConfig {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String provider;

    private String baseUrl;

    private String apiKey;

    private String model;

    private BigDecimal temperature;

    /** 1 = mock */
    private Integer mock;

    private Integer enabled;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
