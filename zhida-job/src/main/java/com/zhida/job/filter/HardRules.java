package com.zhida.job.filter;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * 职位硬性过滤规则（job_position.hard_rules JSON 的封装）。
 * 示例：{"minEducation":"本科","minYears":3,"mustSkills":["Java"],"plusSkills":["Redis"]}
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record HardRules(String minEducation, Integer minYears,
                        List<String> mustSkills, List<String> plusSkills) {

    /** 解析 JSON，空/非法内容返回空规则（不拦截任何人）。 */
    public static HardRules parse(String json) {
        if (json == null || json.isBlank()) {
            return empty();
        }
        try {
            HardRules rules = new com.fasterxml.jackson.databind.ObjectMapper()
                    .readValue(json, HardRules.class);
            return rules == null ? empty() : rules;
        } catch (Exception e) {
            return empty();
        }
    }

    public static HardRules empty() {
        return new HardRules(null, null, List.of(), List.of());
    }

    public List<String> must() {
        return mustSkills == null ? List.of() : mustSkills;
    }

    public List<String> plus() {
        return plusSkills == null ? List.of() : plusSkills;
    }
}
