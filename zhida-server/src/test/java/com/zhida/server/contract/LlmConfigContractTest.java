package com.zhida.server.contract;

import com.zhida.framework.handler.GlobalExceptionHandler;
import com.zhida.framework.llm.entity.LlmConfig;
import com.zhida.framework.llm.mapper.LlmConfigMapper;
import com.zhida.system.controller.LlmConfigAdminController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 大模型配置接口契约：列表必须脱敏；保存时留空或回传脱敏值不得覆盖真实 Key（历史事故回归）。
 */
class LlmConfigContractTest {

    private static final String REAL_KEY = "sk-af4c0e1f9b7d4b2a8c6d5e4f3a2b1c0d70bc";

    private LlmConfigMapper configMapper;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        configMapper = mock(LlmConfigMapper.class);
        mvc = MockMvcBuilders.standaloneSetup(new LlmConfigAdminController(configMapper))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    private LlmConfig existing() {
        LlmConfig config = new LlmConfig();
        config.setId(1L);
        config.setProvider("deepseek");
        config.setBaseUrl("https://api.deepseek.com");
        config.setApiKey(REAL_KEY);
        config.setModel("deepseek-chat");
        config.setTemperature(new BigDecimal("0.7"));
        config.setMock(0);
        config.setEnabled(1);
        return config;
    }

    @Test
    void listMasksApiKey() throws Exception {
        when(configMapper.selectList(any())).thenReturn(List.of(existing()));

        mvc.perform(get("/api/admin/llm-configs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data[0].apiKey").value("sk-a****70bc"));
    }

    @Test
    void updateWithBlankKeyKeepsExisting() throws Exception {
        when(configMapper.selectById(1L)).thenReturn(existing());

        mvc.perform(put("/api/admin/llm-configs/1").contentType(APPLICATION_JSON).content("""
                        {"provider":"deepseek","baseUrl":"https://api.deepseek.com","model":"deepseek-chat",
                         "temperature":0.3,"mock":0,"apiKey":""}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        ArgumentCaptor<LlmConfig> captor = ArgumentCaptor.forClass(LlmConfig.class);
        verify(configMapper).updateById(captor.capture());
        assertEquals(REAL_KEY, captor.getValue().getApiKey());
        assertEquals(new BigDecimal("0.3"), captor.getValue().getTemperature());
    }

    @Test
    void updateWithMaskedKeyKeepsExisting() throws Exception {
        when(configMapper.selectById(1L)).thenReturn(existing());

        mvc.perform(put("/api/admin/llm-configs/1").contentType(APPLICATION_JSON).content("""
                        {"provider":"deepseek","baseUrl":"https://api.deepseek.com","model":"deepseek-chat",
                         "apiKey":"sk-a****70bc"}"""))
                .andExpect(status().isOk());

        ArgumentCaptor<LlmConfig> captor = ArgumentCaptor.forClass(LlmConfig.class);
        verify(configMapper).updateById(captor.capture());
        assertEquals(REAL_KEY, captor.getValue().getApiKey());
    }

    @Test
    void updateWithNewKeyReplacesIt() throws Exception {
        when(configMapper.selectById(1L)).thenReturn(existing());

        mvc.perform(put("/api/admin/llm-configs/1").contentType(APPLICATION_JSON).content("""
                        {"provider":"deepseek","baseUrl":"https://api.deepseek.com","model":"deepseek-chat",
                         "apiKey":"  sk-new-key-1234  "}"""))
                .andExpect(status().isOk());

        ArgumentCaptor<LlmConfig> captor = ArgumentCaptor.forClass(LlmConfig.class);
        verify(configMapper).updateById(captor.capture());
        assertEquals("sk-new-key-1234", captor.getValue().getApiKey());
    }

    @Test
    void createIsDisabledByDefault() throws Exception {
        mvc.perform(post("/api/admin/llm-configs").contentType(APPLICATION_JSON).content("""
                        {"provider":"dashscope","baseUrl":"https://dashscope.aliyuncs.com","model":"qwen-plus",
                         "apiKey":"sk-abc"}"""))
                .andExpect(status().isOk());

        ArgumentCaptor<LlmConfig> captor = ArgumentCaptor.forClass(LlmConfig.class);
        verify(configMapper).insert(captor.capture());
        assertEquals(0, captor.getValue().getEnabled());
        assertEquals("sk-abc", captor.getValue().getApiKey());
    }
}
