package com.zhida.job.filter;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * 硬过滤结论（job_application.filter_result JSON）。
 * 例：{"verdict":"PASS","eduPass":true,"yearsPass":true,"yearsTotal":12,"mustHits":[],"mustMiss":[],"plusHits":[],"hitRate":0.8}
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record FilterResult(String verdict, boolean eduPass, boolean yearsPass, int yearsTotal,
                           List<String> mustHits, List<String> mustMiss, List<String> plusHits,
                           double hitRate) {

    public static final String VERDICT_PASS = "PASS";
    public static final String VERDICT_REVIEW = "REVIEW";
    public static final String VERDICT_OUT = "OUT";
}
