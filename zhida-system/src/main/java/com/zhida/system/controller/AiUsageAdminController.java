package com.zhida.system.controller;

import com.zhida.common.api.R;
import com.zhida.framework.llm.TokenCostService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * AI 成本总览：按"归属桶"看今天烧了多少 token。
 *
 * <p>为什么单独开这个口子：次数配额只说明"调了几次"，说不清"花了多少"。
 * 一次简历解析和一次追问在次数上等价，在成本上差一个数量级。
 */
@Tag(name = "管理端-AI成本")
@RestController
@RequestMapping("/api/admin/ai-usage")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AiUsageAdminController {

    private final TokenCostService tokenCostService;

    @Operation(summary = "今日 token 用量（按 角色:用户 归属，异步任务归 anonymous）")
    @GetMapping
    public R<Map<String, Object>> today() {
        Map<String, Long> raw = new TreeMap<>(tokenCostService.todayUsage());
        List<Map<String, Object>> entries = new ArrayList<>();
        long total = 0;
        for (Map.Entry<String, Long> e : raw.entrySet()) {
            total += e.getValue();
            // key 形如 ai:tokens:ROLE:ID:2026-12-03 / ai:tokens:anonymous:2026-12-03
            String[] parts = e.getKey().split(":");
            String role = parts.length >= 4 ? parts[2] : "unknown";
            String owner = parts.length >= 4 ? parts[3] : "?";
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("role", role);
            item.put("userId", "anonymous".equals(owner) ? null : parseLong(owner));
            item.put("tokens", e.getValue());
            entries.add(item);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("date", LocalDate.now().toString());
        data.put("totalTokens", total);
        data.put("buckets", entries.size());
        data.put("usage", entries);
        return R.ok(data);
    }

    private Long parseLong(String s) {
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
