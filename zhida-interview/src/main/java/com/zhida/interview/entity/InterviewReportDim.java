package com.zhida.interview.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 报告维度得分（`interview_report.dims` 的展开形式）。
 *
 * <p>为什么要单独一张表：维度分存在 JSON 数组里，只能整行捞回 Java 再平均，
 * 想回答"大家哪一维最弱"就得把全表报告都读进内存。拆成行之后，
 * 这就是一条 {@code GROUP BY name} 的普通聚合，也能按维度建索引。
 */
@Data
@TableName("interview_report_dim")
public class InterviewReportDim {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long reportId;

    /** 维度名，例如 专业能力 / 表达逻辑 / 岗位匹配 / 临场应变。 */
    private String name;

    private BigDecimal score;
}
