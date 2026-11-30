package com.zhida.system.controller;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhida.common.api.PageResult;
import com.zhida.common.api.R;
import com.zhida.framework.llm.entity.AiCallLog;
import com.zhida.framework.llm.mapper.AiCallLogMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

@Tag(name = "管理端-AI调用日志")
@RestController
@RequestMapping("/api/admin/ai-logs")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AiCallLogAdminController {

    private final AiCallLogMapper logMapper;

    @Operation(summary = "分页查询（scene/provider 过滤）")
    @GetMapping
    public R<PageResult<AiCallLog>> page(@RequestParam(defaultValue = "1") long pageNum,
                                         @RequestParam(defaultValue = "10") long pageSize,
                                         @RequestParam(required = false) String scene,
                                         @RequestParam(required = false) String provider) {
        Page<AiCallLog> page = logMapper.selectPage(new Page<>(pageNum, pageSize),
                Wrappers.<AiCallLog>lambdaQuery()
                        .eq(StringUtils.hasText(scene), AiCallLog::getScene, scene)
                        .eq(StringUtils.hasText(provider), AiCallLog::getProvider, provider)
                        .orderByDesc(AiCallLog::getId));
        return R.ok(new PageResult<>(page.getTotal(), page.getPages(), page.getCurrent(), page.getSize(), page.getRecords()));
    }

    @Operation(summary = "成功token用量汇总（按场景）")
    @GetMapping("/summary")
    public R<Map<String, Object>> summary() {
        Map<String, Object> data = new HashMap<>();
        data.put("totalCalls", logMapper.selectCount(null));
        data.put("successCalls", logMapper.selectCount(Wrappers.<AiCallLog>lambdaQuery().eq(AiCallLog::getSuccess, 1)));
        data.put("tokensIn", logMapper.selectList(Wrappers.<AiCallLog>lambdaQuery().isNotNull(AiCallLog::getTokensIn))
                .stream().mapToLong(l -> l.getTokensIn() == null ? 0 : l.getTokensIn()).sum());
        data.put("tokensOut", logMapper.selectList(Wrappers.<AiCallLog>lambdaQuery().isNotNull(AiCallLog::getTokensOut))
                .stream().mapToLong(l -> l.getTokensOut() == null ? 0 : l.getTokensOut()).sum());
        data.put("avgCostMs", logMapper.selectList(Wrappers.<AiCallLog>lambdaQuery().eq(AiCallLog::getSuccess, 1))
                .stream().mapToLong(l -> l.getCostMs() == null ? 0 : l.getCostMs()).average().orElse(0));
        return R.ok(data);
    }
}
