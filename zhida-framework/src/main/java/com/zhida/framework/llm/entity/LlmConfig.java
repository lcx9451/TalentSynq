package com.zhida.framework.llm.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zhida.framework.crypto.EncryptedStringTypeHandler;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 大模型配置（管理端维护）。api_key 落库加密（AES-GCM），读取时透明解密。 */
@Data
@TableName(value = "llm_config", autoResultMap = true)
public class LlmConfig {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String provider;

    private String baseUrl;

    /** 加密存储：enc:v1:...（历史明文读取时兼容） */
    @TableField(typeHandler = EncryptedStringTypeHandler.class)
    private String apiKey;

    private String model;

    private BigDecimal temperature;

    /** 1 = mock */
    private Integer mock;

    private Integer enabled;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
