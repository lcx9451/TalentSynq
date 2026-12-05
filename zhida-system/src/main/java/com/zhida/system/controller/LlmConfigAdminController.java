package com.zhida.system.controller;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.zhida.common.api.R;
import com.zhida.common.exception.BizException;
import com.zhida.framework.audit.Audit;
import com.zhida.framework.llm.ChatMessage;
import com.zhida.framework.llm.HttpLlmClient;
import com.zhida.framework.llm.LlmProperties;
import com.zhida.framework.llm.LlmRequest;
import com.zhida.framework.llm.LlmResponse;
import com.zhida.framework.llm.entity.LlmConfig;
import com.zhida.framework.llm.mapper.LlmConfigMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Tag(name = "管理端-大模型配置")
@RestController
@RequestMapping("/api/admin/llm-configs")
@RequiredArgsConstructor
@org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN')")
public class LlmConfigAdminController {

    private final LlmConfigMapper configMapper;

    public record SaveReq(Long id, String provider, String baseUrl, String apiKey,
                          String model, BigDecimal temperature, Integer mock) {
    }

    @Operation(summary = "配置列表（apiKey 脱敏返回，仅显示首尾4位）")
    @GetMapping
    public R<List<Map<String, Object>>> list() {
        List<Map<String, Object>> result = new java.util.ArrayList<>();
        for (LlmConfig c : configMapper.selectList(Wrappers.<LlmConfig>lambdaQuery().orderByDesc(LlmConfig::getId))) {
            Map<String, Object> row = new java.util.LinkedHashMap<>();
            row.put("id", c.getId());
            row.put("provider", c.getProvider());
            row.put("baseUrl", c.getBaseUrl());
            row.put("apiKey", mask(c.getApiKey()));
            row.put("model", c.getModel());
            row.put("temperature", c.getTemperature());
            row.put("mock", c.getMock());
            row.put("enabled", c.getEnabled());
            row.put("createTime", c.getCreateTime());
            row.put("updateTime", c.getUpdateTime());
            result.add(row);
        }
        return R.ok(result);
    }

    private String mask(String key) {
        if (key == null || key.isBlank()) {
            return "";
        }
        return key.length() <= 8 ? "****" : key.substring(0, 4) + "****" + key.substring(key.length() - 4);
    }

    @Operation(summary = "新增配置")
    @PostMapping
    @Audit(action = "llm_config.create", target = "llm_config")
    public R<Void> create(@RequestBody SaveReq req) {
        LlmConfig config = new LlmConfig();
        copy(req, config, null);
        config.setEnabled(0);
        configMapper.insert(config);
        return R.ok();
    }

    @Operation(summary = "修改配置（apiKey 留空或回传脱敏值时不覆盖原 Key）")
    @PutMapping("/{id}")
    @Audit(action = "llm_config.update", target = "llm_config")
    public R<Void> update(@PathVariable Long id, @RequestBody SaveReq req) {
        LlmConfig config = require(id);
        copy(req, config, config.getApiKey());
        configMapper.updateById(config);
        return R.ok();
    }

    @Operation(summary = "启用该配置（其他配置自动停用；mock=1 或未填 apiKey 时仍走 Mock 输出）")
    @PutMapping("/{id}/enable")
    @Audit(action = "llm_config.enable", target = "llm_config")
    @Transactional
    public R<Void> enable(@PathVariable Long id) {
        LlmConfig config = require(id);
        configMapper.update(null, Wrappers.<LlmConfig>lambdaUpdate().set(LlmConfig::getEnabled, 0));
        config.setEnabled(1);
        configMapper.updateById(config);
        return R.ok();
    }

    @Operation(summary = "停用该配置（全部停用时回到 Mock 模式）")
    @PutMapping("/{id}/disable")
    @Audit(action = "llm_config.disable", target = "llm_config")
    public R<Void> disable(@PathVariable Long id) {
        LlmConfig config = require(id);
        config.setEnabled(0);
        configMapper.updateById(config);
        return R.ok();
    }

    @Operation(summary = "删除配置")
    @DeleteMapping("/{id}")
    @Audit(action = "llm_config.delete", target = "llm_config")
    public R<Void> delete(@PathVariable Long id) {
        configMapper.deleteById(id);
        return R.ok();
    }

    @Operation(summary = "连通性测试（用该配置直接调用一次对话）")
    @PostMapping("/{id}/test")
    public R<String> test(@PathVariable Long id) {
        LlmConfig config = require(id);
        if (config.getMock() != null && config.getMock() == 1) {
            return R.ok("Mock 模式配置：接口可用性依赖前端演示，不发起真实调用");
        }
        LlmProperties p = new LlmProperties();
        p.setMock(false);
        p.setProvider(config.getProvider());
        p.setBaseUrl(config.getBaseUrl());
        p.setApiKey(config.getApiKey() == null ? "" : config.getApiKey());
        p.setModel(config.getModel());
        p.setTemperature(config.getTemperature() == null ? 0.7 : config.getTemperature().doubleValue());
        HttpLlmClient client = new HttpLlmClient(p);
        LlmResponse resp = client.chat(LlmRequest.of("CONFIG_TEST",
                List.of(ChatMessage.system("你是连通性测试助手"), ChatMessage.user("请只回复：OK")),
                "config:" + id));
        return R.ok("调用成功，模型回复：" + resp.content());
    }

    private LlmConfig require(Long id) {
        LlmConfig config = configMapper.selectById(id);
        if (config == null) {
            throw new BizException("配置不存在");
        }
        return config;
    }

    /**
     * 覆盖写配置。apiKey 语义：留空 / 回传的是脱敏值（含 ****）时保留 existingKey，
     * 避免"编辑温度把真实 Key 写成 sk-1234****abcd"这类静默损坏。
     */
    private void copy(SaveReq req, LlmConfig config, String existingKey) {
        config.setProvider(req.provider());
        config.setBaseUrl(req.baseUrl());
        String incomingKey = req.apiKey();
        if (incomingKey == null || incomingKey.isBlank() || incomingKey.contains("****")) {
            config.setApiKey(existingKey);
        } else {
            config.setApiKey(incomingKey.trim());
        }
        config.setModel(req.model());
        config.setTemperature(req.temperature() == null ? new BigDecimal("0.7") : req.temperature());
        config.setMock(req.mock() == null ? 1 : req.mock());
    }
}
