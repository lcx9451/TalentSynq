package com.zhida.job.service;

import com.zhida.common.exception.BizException;
import com.zhida.job.dto.JobDtos.JdParseResp;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** JD 解析结果的归一化：模型给的脏值不能直接变成筛选规则。 */
class JdParseServiceTest {

    @Test
    void educationIsMatchedToFourLevels() {
        assertThat(JdParseService.normalize(new JdParseResp("本科及以上", null, List.of(), List.of(), List.of(), null))
                .minEducation()).isEqualTo("本科");
        assertThat(JdParseService.normalize(new JdParseResp("硕士研究生", null, List.of(), List.of(), List.of(), null))
                .minEducation()).isEqualTo("硕士");
        assertThat(JdParseService.normalize(new JdParseResp("不限", null, List.of(), List.of(), List.of(), null))
                .minEducation()).isNull();
        assertThat(JdParseService.normalize(new JdParseResp("统招全日制", null, List.of(), List.of(), List.of(), null))
                .minEducation()).isNull();
    }

    @Test
    void yearsAreClampedToRange() {
        assertThat(JdParseService.normalize(new JdParseResp(null, -3, List.of(), List.of(), List.of(), null))
                .minYears()).isZero();
        assertThat(JdParseService.normalize(new JdParseResp(null, 99, List.of(), List.of(), List.of(), null))
                .minYears()).isEqualTo(20);
        assertThat(JdParseService.normalize(new JdParseResp(null, null, List.of(), List.of(), List.of(), null))
                .minYears()).isNull();
    }

    @Test
    void skillsAreDedupedTrimmedAndCapped() {
        JdParseResp r = JdParseService.normalize(new JdParseResp(null, 3,
                List.of("Java（精通）", "Java", " ", "Spring Boot", "MySQL", "Redis", "Kafka", "K8s", "Docker", "Go", "Rust"),
                List.of(), List.of(), "ok"));
        assertThat(r.mustSkills()).hasSize(8);
        assertThat(r.mustSkills()).startsWith("Java", "Spring Boot");
        assertThat(r.mustSkills()).doesNotContain("Java（精通）").doesNotContain(" ");
    }

    @Test
    void responsibilitiesAreCapped() {
        JdParseResp r = JdParseService.normalize(new JdParseResp(null, null, List.of(), List.of(),
                List.of("一", "二", "三", "四", "五", "六", "七"), null));
        assertThat(r.responsibilities()).hasSize(5);
    }

    @Test
    void nullResultIsRejected() {
        assertThrows(BizException.class, () -> JdParseService.normalize(null));
    }
}
