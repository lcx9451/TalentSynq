package com.zhida.job.service;

import com.zhida.job.filter.ResumeProfile;
import com.zhida.resume.dto.ResumeDtos.EducationItem;
import com.zhida.resume.dto.ResumeDtos.WorkItem;
import com.zhida.resume.service.ResumeAssembler.StructuredView;
import org.springframework.stereotype.Component;

import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/**
 * 简历结构化数据 → 硬过滤画像：
 * - 最高学历取教育经历中学历序最高的一条；
 * - 工作年限 = 各段工作经历时长求和（yyyy-MM 解析，endDate 为空/"至今" 计至今）；
 * - 技能清单取规范化技能名。
 */
@Component
public class ResumeProfileBuilder {

    private static final DateTimeFormatter YM = DateTimeFormatter.ofPattern("yyyy-MM");

    /** 从结构化视图构建画像（容错：单段经历解析失败跳过，不抛异常）。 */
    public ResumeProfile build(StructuredView view) {
        String highest = highestDegree(view);
        int years = totalYears(view);
        List<String> skills = new ArrayList<>();
        if (view != null && view.skills() != null) {
            for (var s : view.skills()) {
                if (s != null && s.name() != null && !s.name().isBlank()) {
                    skills.add(s.name());
                }
            }
        }
        return new ResumeProfile(highest, years, skills);
    }

    /** 教育经历中的最高学历（无教育经历返回 null = 序 0 不达标）。 */
    private String highestDegree(StructuredView view) {
        if (view == null || view.educations() == null || view.educations().isEmpty()) {
            return null;
        }
        String best = null;
        int bestRank = -1;
        for (EducationItem e : view.educations()) {
            if (e == null || e.degree() == null || e.degree().isBlank()) {
                continue;
            }
            int rank = com.zhida.job.filter.FilterEngine.degreeRank(e.degree());
            if (rank > bestRank) {
                bestRank = rank;
                best = e.degree();
            }
        }
        return best;
    }

    /** 各段工作时长求和（月）。 */
    private int totalYears(StructuredView view) {
        if (view == null || view.works() == null) {
            return 0;
        }
        long months = 0;
        for (WorkItem w : view.works()) {
            if (w == null) {
                continue;
            }
            YearMonth start = parseYm(w.startDate());
            if (start == null) {
                continue;
            }
            YearMonth end = parseYm(w.endDate());
            if (end == null) {
                end = YearMonth.now();
            }
            if (end.isBefore(start)) {
                continue;
            }
            months += (end.getYear() - start.getYear()) * 12L + (end.getMonthValue() - start.getMonthValue());
        }
        return (int) Math.round(months / 12.0);
    }

    /** 解析 yyyy-MM；无法解析返回 null（由调用方决定兜底语义）。 */
    private YearMonth parseYm(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String t = text.trim();
        if (t.contains("至今") || t.equalsIgnoreCase("now") || t.equalsIgnoreCase("present")) {
            return YearMonth.now();
        }
        // 容忍 "2020.07" / "2020/07" / "2020-07" / "2020-07-01" 等
        t = t.replace('.', '-').replace('/', '-');
        if (t.length() >= 10) {
            t = t.substring(0, 7);
        }
        try {
            return YearMonth.parse(t, YM);
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
