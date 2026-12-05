package com.zhida.job.service;

import com.zhida.common.exception.BizException;
import com.zhida.framework.llm.ChatMessage;
import com.zhida.framework.llm.LlmClient;
import com.zhida.framework.llm.LlmJsonUtil;
import com.zhida.framework.llm.LlmRequest;
import com.zhida.framework.llm.LlmScenes;
import com.zhida.framework.llm.LlmSchemas;
import com.zhida.job.dto.JobDtos.JdParseResp;
import com.zhida.job.entity.JobPosition;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * JD 解析：把 HR 写的职位描述抽成可执行的硬性筛选规则（学历 / 年限 / 必备技能 / 加分技能）。
 *
 * <p>为什么只返回预览、不直接落库：硬规则一错，整批候选人会被误筛（OUT）而 HR 未必察觉。
 * 所以模型只负责"从自然语言里读要求"，落库动作留给 HR 点确认。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JdParseService {

    private static final String JD_PARSE_SYSTEM = """
            你是资深招聘专家。请从职位描述（JD）中抽取硬性筛选规则与职责要点，只输出一个 JSON 对象：
            {
              "minEducation": "大专|本科|硕士|博士，未写则为 null",
              "minYears": 整数年限，未写则为 null,
              "mustSkills": ["岗位明确要求的技能，最多 8 个"],
              "plusSkills": ["写的是优先/加分/了解的技能，最多 8 个"],
              "responsibilities": ["岗位职责要点，最多 5 条，每条 20 字以内"],
              "note": "一句话说明抽取依据，例如『JD 写明本科及以上、3 年以上 Java 经验』"
            }
            规则：
            1. 只抽 JD 里明确写出的要求，没写的一律给 null 或空数组，不要按岗位名称臆测；
            2. 技能用最通用的写法（Java、Spring Boot、MySQL、Redis、Kubernetes），不要带"精通/熟悉"等修饰词；
            3. 学历只认大专/本科/硕士/博士四档，"不限"给 null；
            4. 不要输出任何解释文字或代码块围栏。""";

    private static final Set<String> EDU_LEVELS = Set.of("大专", "本科", "硕士", "博士");
    private static final int SKILL_LIMIT = 8;
    private static final int RESP_LIMIT = 5;

    private final LlmClient llmClient;
    private final PositionService positionService;

    /** 解析指定职位的 JD（仅职位所属 HR 可调用）。 */
    public JdParseResp parse(Long positionId) {
        JobPosition position = positionService.requireOwned(positionId);
        String jd = position.getJdDesc();
        if (!StringUtils.hasText(jd) || jd.trim().length() < 10) {
            throw new BizException("请先填写职位描述（JD），至少 10 个字，AI 才能抽取筛选条件");
        }
        List<ChatMessage> messages = List.of(
                ChatMessage.system(JD_PARSE_SYSTEM),
                ChatMessage.user("【职位名称】" + (position.getName() == null ? "" : position.getName())
                        + "\n【职位描述】\n" + jd.trim()));
        String raw = llmClient.chat(LlmRequest.json(LlmScenes.JD_PARSE, messages,
                "position:" + positionId, LlmSchemas.json(JdParseResp.class))).content();
        JdParseResp parsed = LlmJsonUtil.parse(raw, JdParseResp.class);
        return normalize(parsed);
    }

    /**
     * 归一化与兜底：schema 只约束形状，模型仍可能给"本科以上""3年+""Java、Spring"这类脏值。
     * 这里不抛异常（解析是辅助功能，抽歪了让 HR 手改），只做清洗与截断。
     */
    static JdParseResp normalize(JdParseResp raw) {
        if (raw == null) {
            throw new BizException("AI 未返回有效的 JD 解析结果，请重试或手动填写筛选条件");
        }
        String edu = null;
        if (StringUtils.hasText(raw.minEducation())) {
            String v = raw.minEducation().trim();
            for (String level : EDU_LEVELS) {
                if (v.contains(level)) {
                    edu = level;
                    break;
                }
            }
        }
        Integer years = raw.minYears();
        if (years != null) {
            years = Math.max(0, Math.min(20, years));
        }
        return new JdParseResp(edu, years,
                clean(raw.mustSkills(), SKILL_LIMIT),
                clean(raw.plusSkills(), SKILL_LIMIT),
                clean(raw.responsibilities(), RESP_LIMIT),
                raw.note() == null ? null : raw.note().trim());
    }

    /** 去空、去重、去修饰词尾巴、截断。 */
    private static List<String> clean(List<String> input, int limit) {
        if (input == null || input.isEmpty()) {
            return List.of();
        }
        Set<String> seen = new LinkedHashSet<>();
        for (String s : input) {
            if (!StringUtils.hasText(s)) {
                continue;
            }
            String v = s.replaceAll("[（(].*?[)）]", "").trim();
            if (v.isEmpty() || v.length() > 40) {
                continue;
            }
            seen.add(v);
            if (seen.size() >= limit) {
                break;
            }
        }
        return new ArrayList<>(seen);
    }
}
