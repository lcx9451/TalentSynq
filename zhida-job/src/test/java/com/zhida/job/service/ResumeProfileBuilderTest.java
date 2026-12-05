package com.zhida.job.service;

import com.zhida.job.filter.ResumeProfile;
import com.zhida.resume.dto.ResumeDtos.BaseInfo;
import com.zhida.resume.dto.ResumeDtos.EducationItem;
import com.zhida.resume.dto.ResumeDtos.SkillVO;
import com.zhida.resume.dto.ResumeDtos.WorkItem;
import com.zhida.resume.service.ResumeAssembler.StructuredView;
import org.junit.jupiter.api.Test;

import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 简历 → 硬过滤画像的归一逻辑（学历取最高、年限按段求和、技能去空）。 */
class ResumeProfileBuilderTest {

    private final ResumeProfileBuilder builder = new ResumeProfileBuilder();

    private static StructuredView view(List<EducationItem> edus, List<WorkItem> works, List<SkillVO> skills) {
        return new StructuredView(BaseInfo.empty(), "summary", edus, works,
                List.of(), skills);
    }

    private static EducationItem edu(String degree) {
        return new EducationItem("某大学", "计算机", degree, "2014-09", "2018-06");
    }

    private static WorkItem work(String start, String end) {
        return new WorkItem("某公司", "后端工程师", start, end, "负责核心交易链路");
    }

    @Test
    void highestDegreeWinsRegardlessOfOrder() {
        ResumeProfile profile = builder.build(view(
                List.of(edu("本科"), edu("大专"), edu("硕士")), List.of(), List.of()));
        assertEquals("硕士", profile.highestDegree());
    }

    @Test
    void highestDegreeNullWhenNoEducation() {
        ResumeProfile profile = builder.build(view(List.of(), List.of(), List.of()));
        assertNull(profile.highestDegree());
        assertEquals(0, profile.totalYears());
    }

    @Test
    void ignoresBlankDegree() {
        ResumeProfile profile = builder.build(view(
                List.of(edu(" "), edu("本科")), List.of(), List.of()));
        assertEquals("本科", profile.highestDegree());
    }

    @Test
    void totalYearsSumsSegments() {
        // 2018-01~2020-01 = 24 个月；2021-06~2022-06 = 12 个月 → 36 个月 = 3 年
        ResumeProfile profile = builder.build(view(List.of(), List.of(
                work("2018-01", "2020-01"),
                work("2021-06", "2022-06")), List.of()));
        assertEquals(3, profile.totalYears());
    }

    @Test
    void totalYearsRoundsMonthsToYear() {
        // 9 个月 ≈ 0.75 年 → 四舍五入为 1
        ResumeProfile profile = builder.build(view(List.of(),
                List.of(work("2020-01", "2020-10")), List.of()));
        assertEquals(1, profile.totalYears());
    }

    @Test
    void endBeforeStartSegmentIsSkipped() {
        ResumeProfile profile = builder.build(view(List.of(), List.of(
                work("2022-01", "2021-01"),
                work("2019-01", "2020-01")), List.of()));
        assertEquals(1, profile.totalYears());
    }

    @Test
    void unparsableStartIsSkipped() {
        ResumeProfile profile = builder.build(view(List.of(), List.of(
                work("未知", "2020-01"),
                work("2019-01", "2020-01")), List.of()));
        assertEquals(1, profile.totalYears());
    }

    @Test
    void emptyEndCountsToNow() {
        ResumeProfile profile = builder.build(view(List.of(),
                List.of(work("2015-01", "")), List.of()));
        int expected = YearMonth.now().getYear() - 2015;
        assertTrue(profile.totalYears() >= expected, "结束时间为空应按至今计算");
    }

    @Test
    void toleratesDateSeparators() {
        ResumeProfile profile = builder.build(view(List.of(), List.of(
                new WorkItem("A", "B", "2019.01", "2020/01", "")), List.of()));
        assertEquals(1, profile.totalYears());
    }

    @Test
    void skillsSkipBlankNames() {
        ResumeProfile profile = builder.build(view(List.of(), List.of(), List.of(
                new SkillVO(1L, "Java", "精通"),
                new SkillVO(2L, "  ", "熟练"),
                new SkillVO(3L, "Redis", null))));
        assertEquals(List.of("Java", "Redis"), profile.skillList());
    }

    @Test
    void nullViewIsTolerated() {
        ResumeProfile profile = builder.build(null);
        assertNull(profile.highestDegree());
        assertEquals(0, profile.totalYears());
        assertEquals(List.of(), profile.skillList());
    }
}
