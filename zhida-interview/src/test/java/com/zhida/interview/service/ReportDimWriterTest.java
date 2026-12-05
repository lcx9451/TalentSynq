package com.zhida.interview.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhida.interview.entity.InterviewReportDim;
import com.zhida.interview.mapper.InterviewReportDimMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/** 维度分解析：模型输出形态不稳定，解析必须"能给多少算多少"，绝不能让报告生成失败。 */
class ReportDimWriterTest {

    private ReportDimWriter writer() {
        return new ReportDimWriter(mock(InterviewReportDimMapper.class), new ObjectMapper());
    }

    @Test
    void 数组形态正常解析() {
        String json = "[{\"name\":\"专业能力\",\"score\":35.0,\"comment\":\"x\"},"
                + "{\"name\":\"表达逻辑\",\"score\":30,\"comment\":\"y\"}]";

        List<InterviewReportDim> rows = writer().build(7L, json);

        assertEquals(2, rows.size());
        assertEquals("专业能力", rows.get(0).getName());
        assertEquals(0, rows.get(0).getScore().compareTo(new java.math.BigDecimal("35.0")));
        assertEquals(7L, rows.get(0).getReportId());
    }

    @Test
    void 对象包裹形态也能解析() {
        String json = "{\"totalScore\":60,\"dimensions\":[{\"name\":\"岗位匹配\",\"score\":55}]}";

        List<InterviewReportDim> rows = writer().build(1L, json);

        assertEquals(1, rows.size());
        assertEquals("岗位匹配", rows.get(0).getName());
    }

    @Test
    void 缺名字或缺分数的那一条跳过_其余照常() {
        String json = "[{\"name\":\"专业能力\",\"score\":10},{\"score\":20},"
                + "{\"name\":\"表达逻辑\"},{\"name\":\"  \",\"score\":30},{\"name\":\"临场应变\",\"score\":40}]";

        List<InterviewReportDim> rows = writer().build(1L, json);

        assertEquals(2, rows.size());
        assertEquals("专业能力", rows.get(0).getName());
        assertEquals("临场应变", rows.get(1).getName());
    }

    @Test
    void 脏JSON返回空列表而不是抛异常() {
        assertTrue(writer().build(1L, "not a json").isEmpty());
        assertTrue(writer().build(1L, null).isEmpty());
        assertTrue(writer().build(null, "[{\"name\":\"x\",\"score\":1}]").isEmpty());
    }
}
