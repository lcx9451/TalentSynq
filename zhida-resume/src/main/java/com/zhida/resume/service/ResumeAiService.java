package com.zhida.resume.service;

import com.zhida.common.exception.BizException;
import com.zhida.framework.llm.ChatMessage;
import com.zhida.framework.llm.LlmClient;
import com.zhida.framework.llm.LlmException;
import com.zhida.framework.llm.LlmJsonUtil;
import com.zhida.framework.llm.LlmRequest;
import com.zhida.framework.llm.LlmScenes;
import com.zhida.framework.llm.LlmSchemas;
import com.zhida.framework.text.PiiMasker;
import com.zhida.resume.dto.ResumeDtos.ApplyReq;
import com.zhida.resume.dto.ResumeDtos.ApplyResp;
import com.zhida.resume.dto.ResumeDtos.DimensionDTO;
import com.zhida.resume.dto.ResumeDtos.OptimizeReq;
import com.zhida.resume.dto.ResumeDtos.OptimizeResp;
import com.zhida.resume.dto.ResumeDtos.ParseResult;
import com.zhida.resume.dto.ResumeDtos.ScoreResp;
import com.zhida.resume.dto.ResumeDtos.SuggestionDTO;
import com.zhida.resume.service.ResumeAssembler.StructuredView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/** 简历 AI 能力：解析 / 优化 / 评分（统一走 LlmClient + LlmScenes.RESUME_*）。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ResumeAiService {

    private static final String PARSE_SYSTEM = """
            你是资深 HR 与简历解析专家。请把用户提供的简历全文解析为 JSON，字段约定：
            {
              "name": "姓名", "phone": "电话", "email": "邮箱", "intendedPosition": "求职意向",
              "summary": "个人优势摘要",
              "skills": [{"name": "技能名", "level": "了解|熟练|精通"}],
              "educations": [{"school": "学校", "major": "专业", "degree": "学历", "startDate": "yyyy-MM", "endDate": "yyyy-MM"}],
              "works": [{"company": "公司", "title": "职位", "startDate": "yyyy-MM", "endDate": "yyyy-MM 或 至今", "highlights": "主要业绩"}],
              "projects": [{"name": "项目名", "role": "角色", "startDate": "yyyy-MM", "endDate": "yyyy-MM", "highlights": "项目业绩"}]
            }
            只输出 JSON，不要输出任何解释文字；缺失字段用 null 或空数组。""";

    private static final String OPTIMIZE_SYSTEM = """
            你是资深简历优化顾问。请针对用户简历，输出 JSON：
            {"suggestions": [{"module": "summary|work|project", "original": "原文片段", "optimized": "优化后文本", "reason": "修改理由"}]}
            要求：
            1. original 必须逐字摘自简历原文（供前端高亮与一键采纳）；
            2. optimized 量化成果、使用动作动词开头、符合 STAR 法则；
            3. suggestions 为 3-6 条，按价值从高到低排序；只输出 JSON。""";

    private static final String SCORE_SYSTEM = """
            你是资深技术面试官与简历评审专家。请对用户简历打分并输出 JSON：
            {"total": 0-100 总分,
             "dimensions": [{"name": "维度名", "score": 0-100, "comment": "点评"}],
             "problems": ["问题1", ...],
             "suggestions": ["建议1", ...]}
            维度固定为：内容完整度、亮点与量化、关键词密度、表达专业性、格式结构。只输出 JSON。""";

    private final LlmClient llmClient;
    private final ResumeService resumeService;
    private final ResumeAssembler assembler;

    /**
     * 上传后解析：全文文本 → 结构化 ParseResult（由调用方落库）。
     */
    public ParseResult parse(String resumeText, String bizId) {
        List<ChatMessage> messages = List.of(
                ChatMessage.system(PARSE_SYSTEM),
                ChatMessage.user("【简历全文】\n" + PiiMasker.mask(resumeText)));
        String raw = llmClient.chat(LlmRequest.json(LlmScenes.RESUME_PARSE, messages, bizId,
                LlmSchemas.json(ParseResult.class))).content();
        ParseResult parsed = LlmJsonUtil.parse(raw, ParseResult.class);
        requireParsed(parsed);
        // 外发的是脱敏文本，联系方式从原文回填
        return ResumeParseSupport.restoreContact(parsed, resumeText);
    }

    /** AI 优化建议（即时返回，不落库）。 */
    public OptimizeResp optimize(Long resumeId, OptimizeReq req) {
        StructuredView view = resumeService.loadView(resumeId);
        String text = assembler.toPlainText(view);
        String focus = req == null || req.focusModules() == null || req.focusModules().isEmpty()
                ? "不限，优先优化个人优势与最近一段经历"
                : String.join("、", req.focusModules());
        List<ChatMessage> messages = List.of(
                ChatMessage.system(OPTIMIZE_SYSTEM),
                ChatMessage.user("【优化重点】\n" + focus + "\n\n【简历内容】\n" + text));
        String raw = llmClient.chat(
                LlmRequest.json(LlmScenes.RESUME_OPTIMIZE, messages, "resume:" + resumeId)).content();
        return new OptimizeResp(parseSuggestions(raw));
    }

    /** AI 评分（即时返回，不落库）。 */
    public ScoreResp score(Long resumeId) {
        StructuredView view = resumeService.loadView(resumeId);
        String text = assembler.toPlainText(view);
        List<ChatMessage> messages = List.of(
                ChatMessage.system(SCORE_SYSTEM),
                ChatMessage.user("【简历内容】\n" + text));
        String raw = llmClient.chat(
                LlmRequest.json(LlmScenes.RESUME_SCORE, messages, "resume:" + resumeId,
                        LlmSchemas.json(ScoreResp.class))).content();
        return parseScore(raw);
    }

    /** 采纳建议：先快照再替换，返回最新详情。 */
    public ApplyResp applySuggestion(Long resumeId, ApplyReq req) {
        resumeService.snapshot(resumeId, ResumeService.SNAPSHOT_REASON_AI_APPLY);
        boolean applied = resumeService.applySuggestion(resumeId, req);
        return new ApplyResp(applied, resumeService.detail(resumeId));
    }

    // ==================== 内部解析 ====================

    private List<SuggestionDTO> parseSuggestions(String raw) {
        OptimizeResp resp = LlmJsonUtil.parse(raw, OptimizeResp.class);
        List<SuggestionDTO> suggestions = resp.suggestions() == null ? List.of() : resp.suggestions();
        if (suggestions.isEmpty()) {
            throw new BizException("AI 未返回有效建议");
        }
        return suggestions;
    }

    private ScoreResp parseScore(String raw) {
        ScoreResp resp = LlmJsonUtil.parse(raw, ScoreResp.class);
        List<DimensionDTO> dimensions = resp.dimensions() == null ? List.of() : resp.dimensions();
        // schema 只是"告诉模型长什么样"，模型仍可能少字段/越界；这里是最终兜底。
        // 判为可重试异常，交给 LLM 客户端做一次退避重试，而不是把残缺结果返回给前端。
        if (resp.total() == null || resp.total() < 0 || resp.total() > 100) {
            throw new LlmException("评分结果越界：total=" + resp.total(), null, true);
        }
        if (dimensions.size() < 3) {
            throw new LlmException("评分维度不足：仅 " + dimensions.size() + " 个", null, true);
        }
        for (DimensionDTO dimension : dimensions) {
            if (dimension.name() == null || dimension.name().isBlank()
                    || dimension.score() == null || dimension.score() < 0 || dimension.score() > 100) {
                throw new LlmException("评分维度不合法：" + dimension, null, true);
            }
        }
        return new ScoreResp(resp.total(), dimensions,
                resp.problems() == null ? List.of() : resp.problems(),
                resp.suggestions() == null ? List.of() : resp.suggestions());
    }

    /** 解析结果至少要有姓名/摘要/工作/项目之一，否则等于把空简历落库。 */
    private void requireParsed(ParseResult parsed) {
        boolean hasContent = hasText(parsed.name()) || hasText(parsed.summary())
                || hasItems(parsed.works()) || hasItems(parsed.projects()) || hasItems(parsed.educations());
        if (!hasContent) {
            throw new LlmException("解析结果为空：模型未抽取到任何有效字段", null, true);
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static boolean hasItems(List<?> items) {
        return items != null && !items.isEmpty();
    }
}