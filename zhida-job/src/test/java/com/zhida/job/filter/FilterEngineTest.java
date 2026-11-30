package com.zhida.job.filter;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 硬条件过滤引擎单元测试（纯规则，不依赖 Spring 容器）。 */
class FilterEngineTest {

    private final FilterEngine engine = new FilterEngine();

    private static ResumeProfile profile(String degree, int years, String... skills) {
        return new ResumeProfile(degree, years, List.of(skills));
    }

    // ==================== 学历映射序 ====================

    @Test
    void degreeRankMapping() {
        assertEquals(1, FilterEngine.degreeRank("大专"));
        assertEquals(2, FilterEngine.degreeRank("本科"));
        assertEquals(3, FilterEngine.degreeRank("硕士"));
        assertEquals(4, FilterEngine.degreeRank("博士"));
        assertEquals(0, FilterEngine.degreeRank("未知"));
        assertEquals(0, FilterEngine.degreeRank(null));
        assertEquals(0, FilterEngine.degreeRank(""));
        assertEquals(0, FilterEngine.degreeRank("高中"));
    }

    @Test
    void degreeRankToleratesVariants() {
        assertEquals(2, FilterEngine.degreeRank("学士学位"));
        assertEquals(3, FilterEngine.degreeRank("硕士研究生"));
        assertEquals(4, FilterEngine.degreeRank("博士研究生"));
        assertEquals(1, FilterEngine.degreeRank("专科学历"));
    }

    // ==================== 学历/年限达标判定 ====================

    @Test
    void eduPassBoundaries() {
        HardRules ruleBachelor = new HardRules("本科", null, List.of(), List.of());
        assertTrue(engine.eduPass(profile("本科", 1), ruleBachelor));
        assertTrue(engine.eduPass(profile("硕士", 1), ruleBachelor));
        assertTrue(engine.eduPass(profile("博士", 1), ruleBachelor));
        assertFalse(engine.eduPass(profile("大专", 10), ruleBachelor));
        assertFalse(engine.eduPass(profile(null, 10), ruleBachelor));
        assertFalse(engine.eduPass(profile("高中", 10), ruleBachelor));
    }

    @Test
    void eduPassUnsetRuleAlwaysPasses() {
        HardRules noRule = HardRules.empty();
        HardRules nullEdu = new HardRules(null, 3, List.of(), List.of());
        assertTrue(engine.eduPass(profile(null, 0), noRule));
        assertTrue(engine.eduPass(profile(null, 0), nullEdu));
    }

    @Test
    void yearsPassBoundaries() {
        HardRules rule3 = new HardRules(null, 3, List.of(), List.of());
        assertFalse(engine.yearsPass(profile("本科", 2), rule3), "2 年 < 3 年应不达标");
        assertTrue(engine.yearsPass(profile("本科", 3), rule3), "3 年 = 3 年应达标（≥）");
        assertTrue(engine.yearsPass(profile("本科", 5), rule3));
        assertTrue(engine.yearsPass(profile("本科", 0), HardRules.empty()), "未配置年限不限制");
        assertTrue(engine.yearsPass(profile("本科", 0), new HardRules(null, 0, List.of(), List.of())), "0 视为不限制");
    }

    // ==================== 技能命中 ====================

    @Test
    void mustSkillHitsCaseInsensitive() {
        HardRules rules = new HardRules(null, null, List.of("Java", "Spring Boot"), List.of("Redis"));
        FilterResult r = engine.evaluate(profile("本科", 5, "java", "springboot", "redis"), rules);
        assertTrue(r.mustHits().contains("Java"));
        assertTrue(r.mustHits().contains("Spring Boot"));
        assertTrue(r.mustMiss().isEmpty());
        assertTrue(r.plusHits().contains("Redis"));
        assertEquals(1.0, r.hitRate(), 1e-9);
    }

    @Test
    void plusSkillDoesNotCountIntoMust() {
        HardRules rules = new HardRules(null, null, List.of("Java"), List.of("Redis", "Kafka"));
        FilterResult r = engine.evaluate(profile("本科", 5, "java"), rules);
        assertEquals(1.0, r.hitRate(), 1e-9);
        assertTrue(r.plusHits().isEmpty());
        assertTrue(r.mustMiss().isEmpty());
    }

    // ==================== 综合判定 ====================

    @Test
    void passWhenAllConditionsMet() {
        HardRules rules = new HardRules("本科", 3, List.of("Java", "MySQL", "Spring", "Redis", "Kafka"), List.of());
        // 4/5 = 80% ≥ 60%，学历年限达标 → PASS
        FilterResult r = engine.evaluate(profile("本科", 5, "Java", "MySQL", "Spring", "Redis"), rules);
        assertEquals(FilterResult.VERDICT_PASS, r.verdict());
        assertTrue(r.eduPass());
        assertTrue(r.yearsPass());
        assertEquals(5, r.yearsTotal());
        assertEquals(0.8, r.hitRate(), 1e-9);
        assertEquals(List.of("Kafka"), r.mustMiss());
    }

    @Test
    void passExactlyAtHitRateThreshold() {
        HardRules rules = new HardRules("本科", 3, List.of("A", "B", "C", "D", "E"), List.of());
        // 3/5 = 60% 恰好达标
        FilterResult r = engine.evaluate(profile("本科", 3, "A", "B", "C"), rules);
        assertEquals(FilterResult.VERDICT_PASS, r.verdict());
        assertEquals(0.6, r.hitRate(), 1e-9);
    }

    @Test
    void outWhenEducationTooLow() {
        HardRules rules = new HardRules("硕士", 1, List.of(), List.of());
        FilterResult r = engine.evaluate(profile("本科", 10, "Java"), rules);
        assertEquals(FilterResult.VERDICT_OUT, r.verdict());
        assertTrue(r.eduPass() == false && r.yearsPass());
    }

    @Test
    void outWhenYearsTooLowEvenIfSkillsPerfect() {
        HardRules rules = new HardRules("本科", 5, List.of("Java"), List.of());
        FilterResult r = engine.evaluate(profile("博士", 2, "Java"), rules);
        assertEquals(FilterResult.VERDICT_OUT, r.verdict());
        assertTrue(r.eduPass());
        assertFalse(r.yearsPass());
        assertEquals(2, r.yearsTotal());
    }

    @Test
    void outTakesPriorityOverSkillShortage() {
        HardRules rules = new HardRules("博士", 8, List.of("Java", "Go"), List.of());
        FilterResult r = engine.evaluate(profile("大专", 1), rules);
        assertEquals(FilterResult.VERDICT_OUT, r.verdict());
        assertEquals(0.0, r.hitRate(), 1e-9);
    }

    @Test
    void reviewWhenSkillsBelowThreshold() {
        HardRules rules = new HardRules("本科", 3, List.of("Java", "MySQL", "Redis", "Kafka", "RabbitMQ", "ES"), List.of());
        // 2/6 ≈ 33% < 60%，学历年限达标 → REVIEW
        FilterResult r = engine.evaluate(profile("硕士", 6, "Java", "MySQL"), rules);
        assertEquals(FilterResult.VERDICT_REVIEW, r.verdict());
        assertTrue(r.eduPass());
        assertTrue(r.yearsPass());
        assertEquals(2.0 / 6, r.hitRate(), 1e-9);
        assertEquals(List.of("Redis", "Kafka", "RabbitMQ", "ES"), r.mustMiss());
    }

    @Test
    void passWhenNoMustSkillsConfigured() {
        HardRules rules = new HardRules("大专", 1, List.of(), List.of());
        FilterResult r = engine.evaluate(profile("大专", 2, "Excel"), rules);
        assertEquals(FilterResult.VERDICT_PASS, r.verdict());
        assertEquals(1.0, r.hitRate(), 1e-9);
    }

    @Test
    void passWhenNoRulesAtAll() {
        FilterResult r = engine.evaluate(profile(null, 0), HardRules.empty());
        assertEquals(FilterResult.VERDICT_PASS, r.verdict());
        assertTrue(r.eduPass());
        assertTrue(r.yearsPass());
        assertEquals(0, r.yearsTotal());
    }

    // ==================== HardRules JSON 解析 ====================

    @Test
    void hardRulesParse() {
        String json = "{\"minEducation\":\"本科\",\"minYears\":3,\"mustSkills\":[\"Java\"],\"plusSkills\":[\"Redis\"]}";
        HardRules rules = HardRules.parse(json);
        assertEquals("本科", rules.minEducation());
        assertEquals(3, rules.minYears());
        assertEquals(List.of("Java"), rules.must());
        assertEquals(List.of("Redis"), rules.plus());
    }

    @Test
    void hardRulesParseToleratesBlankAndBrokenJson() {
        assertEquals(List.of(), HardRules.parse(null).must());
        assertEquals(List.of(), HardRules.parse("").must());
        assertEquals(List.of(), HardRules.parse("not-json{").plus());
        assertEquals(List.of(), HardRules.parse("{}").must());
        assertEquals(null, HardRules.parse("{}").minYears());
    }

    @Test
    void nullSkillsTreatedAsEmpty() {
        ResumeProfile p = new ResumeProfile("本科", 5, null);
        assertEquals(List.of(), p.skillList());
        HardRules rules = new HardRules(null, null, List.of("Java"), List.of());
        FilterResult r = engine.evaluate(p, rules);
        assertEquals(0.0, r.hitRate(), 1e-9);
        assertEquals(FilterResult.VERDICT_REVIEW, r.verdict());
    }
}
