package com.zhida.system.controller;

import com.zhida.common.api.R;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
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
}
