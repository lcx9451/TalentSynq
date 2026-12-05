package com.zhida.interview.service;

import com.zhida.interview.entity.ResumeItemRefRow;
import com.zhida.interview.entity.ResumeRefRow;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 简历摘要的裁剪规则：这是"按简历追问"的成本闸，token 全花在这里。
 * 盯三件事——该带的信息带上、超长的截断、坏数据不炸。
 */
class ResumeContextAssemblerTest {

    private static ResumeRefRow resume(String title, String baseInfo, String summary) {
        ResumeRefRow row = new ResumeRefRow();
        row.setId(4L);
        row.setUserId(1L);
        row.setTitle(title);
        row.setBaseInfo(baseInfo);
        row.setSummary(summary);
        return row;
    }

    private static ResumeItemRefRow item(String type, String content) {
        ResumeItemRefRow row = new ResumeItemRefRow();
        row.setType(type);
        row.setContent(content);
        return row;
    }

    @Test
    void assemblesNameTargetSummaryItemsAndSkills() {
        String baseInfo = "{\"name\":\"吕超鑫\",\"intendedPosition\":\"AI 应用开发工程师\"}";
        List<ResumeItemRefRow> items = List.of(
                item("WORK", "{\"company\":\"某科技\",\"title\":\"后端开发\",\"startDate\":\"2025-06\",\"endDate\":\"2025-09\",\"highlights\":\"负责订单服务拆分\"}"),
                item("PROJECT", "{\"name\":\"职达AI\",\"role\":\"独立开发\",\"startDate\":\"2026-03\",\"endDate\":\"至今\",\"highlights\":\"七模块后端，SSE 流式面试点评\"}"));
        List<String> skills = List.of("Java", "Spring Boot", "MySQL");

        String text = ResumeContextAssembler.assemble(resume("我的简历", baseInfo, "计算机本科"), items, skills);

        assertTrue(text.contains("我的简历"));
        assertTrue(text.contains("吕超鑫"));
        assertTrue(text.contains("AI 应用开发工程师"));
        assertTrue(text.contains("计算机本科"));
        // "至今" 应排在工作经历前面
        assertTrue(text.indexOf("职达AI") < text.indexOf("某科技"), "进行中的项目应排在前面");
        assertTrue(text.contains("Java、Spring Boot、MySQL"));
    }

    @Test
    void truncatesLongSummaryAndKeepsTotalUnderLimit() {
        String longSummary = "很".repeat(800);
        String longHighlight = "细".repeat(800);
        List<ResumeItemRefRow> items = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            items.add(item("PROJECT", "{\"name\":\"项目" + i + "\",\"endDate\":\"2025-0" + (i + 1)
                    + "\",\"highlights\":\"" + longHighlight + "\"}"));
        }

        String text = ResumeContextAssembler.assemble(resume("长简历", "{}", longSummary), items,
                List.of("S1", "S2", "S3", "S4", "S5", "S6", "S7", "S8", "S9", "S10", "S11", "S12", "S13", "S14", "S15", "S16", "S17"));

        assertTrue(text.length() <= ResumeContextAssembler.TOTAL_LIMIT,
                "总长必须受控，实际 " + text.length());
        assertTrue(text.contains("…"), "超长内容应带省略号");
        // 摘要 800 字被截到 300
        int summaryStart = text.indexOf("自我描述：") + "自我描述：".length();
        int summaryEnd = text.indexOf("\n", summaryStart);
        assertTrue(summaryEnd - summaryStart <= ResumeContextAssembler.SUMMARY_LIMIT);
    }

    @Test
    void malformedJsonIsTreatedAsEmptyInsteadOfThrowing() {
        List<ResumeItemRefRow> items = List.of(item("PROJECT", "这不是 JSON"));
        String text = ResumeContextAssembler.assemble(resume("坏数据", "{oops", "有摘要"), items, List.of("Java"));
        assertTrue(text.contains("有摘要"), "摘要仍应保留");
        assertTrue(text.contains("Java"));
        assertFalse(text.contains("null"));
    }

    @Test
    void returnsNullWhenNothingToAsk() {
        assertNull(ResumeContextAssembler.assemble(null, List.of(), List.of()));
        assertNull(ResumeContextAssembler.assemble(resume("空简历", "{}", ""), List.of(), List.of()),
                "没有任何可提问内容时不应注入空简历");
    }

    @Test
    void onlyKeepsRecentThreeExperiences() {
        List<ResumeItemRefRow> items = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            items.add(item("WORK", "{\"company\":\"公司" + i + "\",\"endDate\":\"2025-0" + i
                    + "\",\"highlights\":\"工作内容" + i + "\"}"));
        }
        String text = ResumeContextAssembler.assemble(resume("多段经历", "{}", ""), items, List.of());
        assertTrue(text.contains("公司5") && text.contains("公司3"), "最近三段应保留");
        assertFalse(text.contains("公司1"), "最早的经历应被裁掉");
        assertEquals(3, text.lines().filter(l -> l.startsWith("- ")).count());
    }

    @Test
    void intendsPositionFallsBackToResumeTarget() {
        assertEquals("AI 应用开发工程师",
                ResumeContextAssembler.intendedPosition("{\"intendedPosition\":\"AI 应用开发工程师\"}"));
        assertEquals("", ResumeContextAssembler.intendedPosition("{}"));
        assertEquals("", ResumeContextAssembler.intendedPosition("不是 JSON"));
    }
}
