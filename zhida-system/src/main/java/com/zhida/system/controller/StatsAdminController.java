package com.zhida.system.controller;

import com.zhida.common.api.R;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Tag(name = "管理端-数据统计")
@RestController
@RequestMapping("/api/admin/stats")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class StatsAdminController {

    private final JdbcTemplate jdbcTemplate;

    private long count(String sql) {
        Long v = jdbcTemplate.queryForObject(sql, Long.class);
        return v == null ? 0 : v;
    }

    @Operation(summary = "总览统计")
    @GetMapping("/overview")
    public R<Map<String, Object>> overview() {
        Map<String, Object> data = new HashMap<>();
        data.put("users", count("SELECT COUNT(*) FROM sys_user"));
        data.put("candidates", count("SELECT COUNT(*) FROM sys_user WHERE role='CANDIDATE'"));
        data.put("hrs", count("SELECT COUNT(*) FROM sys_user WHERE role='HR'"));
        data.put("resumes", count("SELECT COUNT(*) FROM resume WHERE deleted=0"));
        data.put("positions", count("SELECT COUNT(*) FROM job_position WHERE deleted=0"));
        data.put("applications", count("SELECT COUNT(*) FROM job_application WHERE deleted=0"));
        data.put("applicationsWait", count("SELECT COUNT(*) FROM job_application WHERE deleted=0 AND status='WAIT'"));
        data.put("interviews", count("SELECT COUNT(*) FROM interview_session"));
        data.put("interviewsFinished", count("SELECT COUNT(*) FROM interview_session WHERE status='FINISHED'"));
        data.put("aiCalls", count("SELECT COUNT(*) FROM ai_call_log"));
        data.put("aiCallSuccess", count("SELECT COUNT(*) FROM ai_call_log WHERE success=1"));
        return R.ok(data);
    }

    @Operation(summary = "近7日面试场次趋势")
    @GetMapping("/interview-trend")
    public R<List<Map<String, Object>>> interviewTrend() {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT DATE(create_time) AS day, COUNT(*) AS cnt " +
                "FROM interview_session WHERE create_time >= DATE_SUB(CURDATE(), INTERVAL 7 DAY) " +
                "GROUP BY DATE(create_time) ORDER BY day");
        return R.ok(rows);
    }

    @Operation(summary = "投递状态分布")
    @GetMapping("/application-status")
    public R<List<Map<String, Object>>> applicationStatus() {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT status, COUNT(*) AS cnt FROM job_application WHERE deleted=0 " +
                "GROUP BY status ORDER BY cnt DESC");
        return R.ok(rows);
    }

    /**
     * 各维度平均分：直接对 interview_report_dim 做 GROUP BY。
     * 这些数以前算不出来（维度分在 JSON 数组里），现在是一条普通聚合。
     */
    @Operation(summary = "面试各维度平均分（来自 interview_report_dim）")
    @GetMapping("/interview-dims")
    public R<List<Map<String, Object>>> interviewDims() {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT name, ROUND(AVG(score), 1) AS avgScore, COUNT(*) AS samples, "
                + "MIN(score) AS minScore, MAX(score) AS maxScore "
                + "FROM interview_report_dim GROUP BY name ORDER BY avgScore DESC");
        return R.ok(rows);
    }

    /**
     * 人才供给分布：公司 / 学校 / 学历。
     *
     * <p>这三个数以前算不出来——简历模块的字段都在 JSON 里，只能整行捞回 Java 数。
     * V11 把它们抽成生成列后，这里就是普通 GROUP BY；分子用 DISTINCT resume_id，
     * 因为同一个人在同一家公司可能有多段经历，按行数算会把人数放大。
     */
    @Operation(summary = "人才供给分布（公司/学校/学历 TOP N）")
    @GetMapping("/talent-facets")
    public R<Map<String, Object>> talentFacets(@RequestParam(defaultValue = "10") int top) {
        int limit = Math.max(1, Math.min(top, 50));
        Map<String, Object> data = new HashMap<>();
        data.put("companies", jdbcTemplate.queryForList(
                "SELECT org_name AS name, COUNT(DISTINCT resume_id) AS cnt FROM resume_item " +
                "WHERE type='WORK' AND org_name IS NOT NULL AND org_name <> '' " +
                "GROUP BY org_name ORDER BY cnt DESC, name LIMIT ?", limit));
        data.put("schools", jdbcTemplate.queryForList(
                "SELECT org_name AS name, COUNT(DISTINCT resume_id) AS cnt FROM resume_item " +
                "WHERE type='EDU' AND org_name IS NOT NULL AND org_name <> '' " +
                "GROUP BY org_name ORDER BY cnt DESC, name LIMIT ?", limit));
        data.put("degrees", jdbcTemplate.queryForList(
                "SELECT degree AS name, COUNT(DISTINCT resume_id) AS cnt FROM resume_item " +
                "WHERE type='EDU' AND degree IS NOT NULL AND degree <> '' " +
                "GROUP BY degree ORDER BY cnt DESC"));
        return R.ok(data);
    }
}
