package com.zhida.interview.service.report;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhida.common.exception.BizException;
import com.zhida.framework.llm.LlmJsonUtil;

import java.util.ArrayList;
import java.util.List;

/** 报告 JSON 解析：兼容 dimensions 为数组、对象包裹数组或缺失等模型输出差异。 */
public final class ReportJsonParser {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ReportJsonParser() {
    }

    /** 解析模型输出的完整报告 JSON（对象）。 */
    public static ReportModel parse(String raw) {
        JsonNode root = LlmJsonUtil.extractJson(raw);
        try {
            ReportModel model = MAPPER.treeToValue(root, ReportModel.class);
            List<ReportModel.Dim> dims = extractDims(root);
            return new ReportModel(model.totalScore(), dims, model.strengths(),
                    model.weaknesses(), model.suggestions());
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException("解析报告 JSON 失败：" + e.getMessage());
        }
    }

    /** 解析 interview_report.dims 列（JSON 数组或兼容对象形态）。 */
    public static List<ReportModel.Dim> parseDims(String raw) {
        if (raw == null || raw.isBlank()) {
            return new ArrayList<>();
        }
        JsonNode root = LlmJsonUtil.extractJson(raw);
        try {
            if (root.isArray()) {
                return MAPPER.convertValue(root,
                        MAPPER.getTypeFactory().constructCollectionType(List.class, ReportModel.Dim.class));
            }
            if (root.isObject()) {
                return extractDims(root);
            }
            return new ArrayList<>();
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException("解析报告维度 JSON 失败：" + e.getMessage());
        }
    }

    /** dimensions 可能直接是数组，也可能被包在 {"dimensions": [...]} 或 {"dimensions": {"list": [...]}} 里。 */
    private static List<ReportModel.Dim> extractDims(JsonNode root) throws Exception {
        JsonNode dimsNode = root.get("dimensions");
        if (dimsNode != null && dimsNode.isArray()) {
            return MAPPER.convertValue(dimsNode,
                    MAPPER.getTypeFactory().constructCollectionType(List.class, ReportModel.Dim.class));
        }
        if (dimsNode != null && dimsNode.isContainerNode()) {
            for (JsonNode child : dimsNode) {
                if (child.isArray()) {
                    return MAPPER.convertValue(child,
                            MAPPER.getTypeFactory().constructCollectionType(List.class, ReportModel.Dim.class));
                }
            }
            if (dimsNode.isObject()) {
                JsonNode list = dimsNode.get("list");
                if (list != null && list.isArray()) {
                    return MAPPER.convertValue(list,
                            MAPPER.getTypeFactory().constructCollectionType(List.class, ReportModel.Dim.class));
                }
            }
        }
        return new ArrayList<>();
    }
}
