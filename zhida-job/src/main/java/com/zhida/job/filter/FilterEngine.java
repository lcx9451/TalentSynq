package com.zhida.job.filter;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 硬条件过滤引擎（纯规则，不调用 LLM）。
 *
 * <p>判定规则：
 * <ul>
 *   <li>学历映射序：大专=1、本科=2、硕士=3、博士=4，未知/未识别=0（不达标）；</li>
 *   <li>工作年限：规则 minYears 为空视为不限制（达标）；</li>
 *   <li>mustSkills 命中率 = 命中数 / 规则数（规则为空视为命中率 100%），
 *       命中率 &ge; 60% 且学历、年限均达标 &rarr; PASS；</li>
 *   <li>学历或年限不达标 &rarr; OUT；其余 &rarr; REVIEW。</li>
 * </ul>
 */
@Component
public class FilterEngine {

    /** mustSkills 命中率达标线。 */
    public static final double HIT_RATE_THRESHOLD = 0.6;

    /** 学历映射序：大专1 本科2 硕士3 博士4，未知=0。 */
    private static final Set<String> EDU_ASSOCIATE = Set.of("大专", "专科", "高职");
    private static final Set<String> EDU_BACHELOR = Set.of("本科", "学士", "大学本科");
    private static final Set<String> EDU_MASTER = Set.of("硕士", "研究生", "硕士研究生");
    private static final Set<String> EDU_DOCTOR = Set.of("博士", "博士研究生");

    /** 学历达标：简历最高学历序 ≥ 规则最低学历序（规则未配置视为达标）。 */
    public boolean eduPass(ResumeProfile profile, HardRules rules) {
        String required = rules.minEducation();
        if (required == null || required.isBlank()) {
            return true;
        }
        return degreeRank(profile.highestDegree()) >= degreeRank(required);
    }

    /** 年限达标：规则未配置或 ≤0 视为不限制。 */
    public boolean yearsPass(ResumeProfile profile, HardRules rules) {
        Integer required = rules.minYears();
        if (required == null || required <= 0) {
            return true;
        }
        return profile.totalYears() >= required;
    }

    /** 学历名 → 序（0-4），识别失败返回 0（不达标）。 */
    public static int degreeRank(String degree) {
        if (degree == null || degree.isBlank()) {
            return 0;
        }
        String d = normalize(degree);
        if (containsAny(d, EDU_DOCTOR)) {
            return 4;
        }
        if (containsAny(d, EDU_MASTER)) {
            return 3;
        }
        if (containsAny(d, EDU_BACHELOR)) {
            return 2;
        }
        if (containsAny(d, EDU_ASSOCIATE)) {
            return 1;
        }
        return 0;
    }

    /** 规则名 → 序（未配置返回 0），供规则侧使用同一套识别逻辑。 */
    public int ruleDegreeRank(String degree) {
        return degreeRank(degree);
    }

    /** 硬过滤主入口。 */
    public FilterResult evaluate(ResumeProfile profile, HardRules rules) {
        List<String> mustHits = new ArrayList<>();
        List<String> mustMiss = new ArrayList<>();
        List<String> plusHits = new ArrayList<>();
        for (String must : rules.must()) {
            if (hit(profile.skillList(), must)) {
                mustHits.add(must);
            } else {
                mustMiss.add(must);
            }
        }
        for (String plus : rules.plus()) {
            if (hit(profile.skillList(), plus)) {
                plusHits.add(plus);
            }
        }
        int mustTotal = rules.must().size();
        double hitRate = mustTotal == 0 ? 1.0 : (double) mustHits.size() / mustTotal;

        boolean eduOk = eduPass(profile, rules);
        boolean yearsOk = yearsPass(profile, rules);
        boolean skillOk = hitRate >= HIT_RATE_THRESHOLD;

        String verdict;
        if (!eduOk || !yearsOk) {
            verdict = FilterResult.VERDICT_OUT;
        } else if (skillOk) {
            verdict = FilterResult.VERDICT_PASS;
        } else {
            verdict = FilterResult.VERDICT_REVIEW;
        }
        return new FilterResult(verdict, eduOk, yearsOk, profile.totalYears(),
                List.copyOf(mustHits), List.copyOf(mustMiss), List.copyOf(plusHits), hitRate);
    }

    /** 技能命中：去括号注解后大小写不敏感的包含匹配。 */
    private boolean hit(List<String> skills, String target) {
        if (target == null || target.isBlank()) {
            return false;
        }
        String t = normalize(target);
        for (String skill : skills) {
            String s = normalize(skill);
            if (s.isEmpty()) {
                continue;
            }
            if (s.contains(t) || t.contains(s)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 匹配归一化：去掉括号内的掌握度注解（如 "Java(精通)" → "java"）、
     * 去除全部空白（"Spring Boot" 与 "SpringBoot" 等价）并小写化。
     */
    private static String normalize(String text) {
        if (text == null) {
            return "";
        }
        return text.replaceAll("[（(].*?[)）]", "").replaceAll("\s+", "").toLowerCase(Locale.ROOT);
    }

    private static boolean containsAny(String value, Set<String> candidates) {
        for (String c : candidates) {
            if (value.contains(c)) {
                return true;
            }
        }
        return false;
    }
}
