package com.zhida.interview.entity;

import lombok.Data;

/**
 * 简历主表的只读投影（面试模块用）。
 *
 * <p>面试模块不依赖 zhida-resume，也不该改简历数据——只读需要的几个字段，
 * 和 {@code JobPositionRefMapper} 的做法一致：跨域只读，不引入写路径。
 */
@Data
public class ResumeRefRow {

    private Long id;

    private Long userId;

    private String title;

    /** base_info JSON：name / intendedPosition / phone 等 */
    private String baseInfo;

    private String summary;
}
