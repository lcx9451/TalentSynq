package com.zhida.interview.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhida.interview.entity.InterviewReportDim;
import com.zhida.interview.mapper.InterviewReportDimMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * 把报告里的维度分落成行，供聚合查询使用。
 *
 * <p>解析全程容错：模型返回的 dims 可能是数组、也可能是对象包裹，名字和分数还可能缺。
 * 这块数据是"锦上添花"的统计口径，**不能因为它把报告生成搞挂**——
 * 所以异常一律吞掉记 warn，报告本身照常保存。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReportDimWriter {

    private final InterviewReportDimMapper dimMapper;
    private final ObjectMapper objectMapper;

    /** 纯函数：JSON → 行列表（供单测直接钉住，不依赖数据库）。 */
    public List<InterviewReportDim> build(Long reportId, String dimsJson) {
        List<InterviewReportDim> rows = new ArrayList<>();
        if (reportId == null || dimsJson == null || dimsJson.isBlank()) {
            return rows;
        }
        try {
            JsonNode root = objectMapper.readTree(dimsJson);
            JsonNode array = root;
            if (!root.isArray()) {
                JsonNode inner = root.get("dimensions");
                array = inner != null ? inner : root.get("list");
            }
            if (array == null || !array.isArray()) {
                return rows;
            }
            for (JsonNode node : array) {
                String name = node.path("name").asText(null);
                JsonNode scoreNode = node.get("score");
                if (name == null || name.isBlank() || scoreNode == null || !scoreNode.isNumber()) {
                    continue;
                }
                InterviewReportDim row = new InterviewReportDim();
                row.setReportId(reportId);
                row.setName(name.trim());
                row.setScore(BigDecimal.valueOf(scoreNode.asDouble()));
                rows.add(row);
            }
        } catch (Exception e) {
            log.warn("[REPORT] 维度分解析失败，跳过统计落库: {}", e.getMessage());
        }
        return rows;
    }

    /** 重写某份报告的维度分（先删后插，保证重复生成时不会翻倍）。 */
    @Transactional
    public void replaceFor(Long reportId, String dimsJson) {
        if (reportId == null) {
            return;
        }
        List<InterviewReportDim> rows = build(reportId, dimsJson);
        try {
            dimMapper.delete(Wrappers.<InterviewReportDim>lambdaQuery()
                    .eq(InterviewReportDim::getReportId, reportId));
            rows.forEach(dimMapper::insert);
        } catch (Exception e) {
            // 统计落库失败不影响报告本身
            log.warn("[REPORT] 维度分落库失败 reportId={}: {}", reportId, e.getMessage());
        }
    }
}
