package com.zhida.interview.service.report;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/** INTERVIEW_REPORT 场景的模型输出结构：{totalScore, dimensions[{name,score,comment}], strengths, weaknesses, suggestions}。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ReportModel(
        Double totalScore,
        List<Dim> dimensions,
        String strengths,
        String weaknesses,
        String suggestions) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Dim(String name, Double score, String comment) {
    }
}
