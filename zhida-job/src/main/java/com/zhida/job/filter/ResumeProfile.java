package com.zhida.job.filter;

import java.util.List;

/** 硬过滤引擎的简历输入画像（由简历结构化数据归一而来）。 */
public record ResumeProfile(String highestDegree, int totalYears, List<String> skills) {

    public List<String> skillList() {
        return skills == null ? List.of() : skills;
    }
}
