package com.zhida.system.controller;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.zhida.common.api.R;
import com.zhida.framework.audit.Audit;
import com.zhida.framework.config.entity.SysConfig;
import com.zhida.framework.config.mapper.SysConfigMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@Tag(name = "管理端-系统设置")
@RestController
@RequestMapping("/api/admin/settings")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class SysConfigAdminController {

    private final SysConfigMapper configMapper;

    @Operation(summary = "全部配置（键值对列表）")
    @GetMapping
    public R<List<SysConfig>> list() {
        return R.ok(configMapper.selectList(Wrappers.<SysConfig>lambdaQuery().orderByAsc(SysConfig::getConfigKey)));
    }

    @Operation(summary = "批量保存（body: {key: value, ...}，仅更新已知键）")
    @PutMapping
    @Audit(action = "settings.save", target = "sys_config")
    @Transactional
    public R<Void> save(@RequestBody Map<String, String> settings) {
        for (var e : settings.entrySet()) {
            SysConfig cfg = configMapper.selectById(e.getKey());
            if (cfg == null) {
                continue; // 不认识键：忽略，防注入任意配置
            }
            cfg.setConfigValue(e.getValue());
            configMapper.updateById(cfg);
        }
        return R.ok();
    }
}
