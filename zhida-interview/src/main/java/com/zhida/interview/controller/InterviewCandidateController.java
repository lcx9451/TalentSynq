package com.zhida.interview.controller;

import com.zhida.common.api.PageResult;
import com.zhida.common.api.R;
import com.zhida.common.exception.BizException;
import com.zhida.interview.dto.InterviewDtos.AnswerReq;
import com.zhida.interview.dto.InterviewDtos.AnswerResp;
import com.zhida.interview.dto.InterviewDtos.CreateSessionReq;
import com.zhida.interview.dto.InterviewDtos.CreateSessionResp;
import com.zhida.interview.dto.InterviewDtos.ReportDetailResp;
import com.zhida.interview.dto.InterviewDtos.ReportVO;
import com.zhida.interview.dto.InterviewDtos.SessionVO;
import com.zhida.framework.llm.AiQuotaService;
import com.zhida.framework.security.SecurityUtils;
import com.zhida.interview.service.InterviewService;
import com.zhida.interview.service.report.InterviewReportPdfGenerator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/** 求职者面试会话：开题 → 逐题答题 → 收尾 → 报告查看/导出。 */
@Tag(name = "求职者-模拟面试")
@RestController
@RequestMapping("/api/candidate/interviews")
@RequiredArgsConstructor
@PreAuthorize("hasRole('CANDIDATE')")
public class InterviewCandidateController {

    private final InterviewService interviewService;
    private final AiQuotaService aiQuotaService;
    private final InterviewReportPdfGenerator pdfGenerator;

    @Operation(summary = "创建面试会话（positionId/direction 至少一个，返回 sessionId 与第一题）")
    @PostMapping("/sessions")
    public R<CreateSessionResp> create(@RequestBody CreateSessionReq req) {
        return R.ok(interviewService.createSession(req));
    }

    @Operation(summary = "我的会话分页列表（可按状态过滤）")
    @GetMapping("/sessions")
    public R<PageResult<SessionVO>> sessions(@RequestParam(defaultValue = "1") long pageNum,
                                             @RequestParam(defaultValue = "10") long pageSize,
                                             @RequestParam(required = false) String status) {
        return R.ok(interviewService.pageSessions(pageNum, pageSize, status));
    }

    @Operation(summary = "会话详情（全部 QA + 报告若已生成）")
    @GetMapping("/sessions/{id}")
    public R<ReportDetailResp> detail(@PathVariable Long id) {
        return R.ok(interviewService.detail(id));
    }

    @Operation(summary = "提交当前题回答，返回 AI 点评与下一题（finished=true 表示面试结束）")
    @PostMapping("/sessions/{id}/answer")
    public R<AnswerResp> answer(@PathVariable Long id, @Valid @RequestBody AnswerReq req) {
        aiQuotaService.checkAndIncr(SecurityUtils.currentRole(), SecurityUtils.currentId());
        return R.ok(interviewService.answer(id, req));
    }

    @Operation(summary = "结束会话（可选上传录像 webm/mp4 ≤200MB），返回报告任务id供轮询")
    @PostMapping("/sessions/{id}/finish")
    public R<Long> finish(@PathVariable Long id,
                          @RequestParam(value = "file", required = false) org.springframework.web.multipart.MultipartFile file) {
        aiQuotaService.checkAndIncr(SecurityUtils.currentRole(), SecurityUtils.currentId());
        return R.ok(interviewService.finish(id, file));
    }

    @Operation(summary = "中途放弃（不再生成报告）")
    @PostMapping("/sessions/{id}/abandon")
    public R<Void> abandon(@PathVariable Long id) {
        interviewService.abandon(id);
        return R.ok();
    }

    @Operation(summary = "查看报告（未生成时返回 code=2 报告生成中，请轮询任务）")
    @GetMapping("/sessions/{id}/report")
    public R<ReportVO> report(@PathVariable Long id) {
        return R.ok(interviewService.report(id));
    }

    @Operation(summary = "导出报告 PDF（附件下载）")
    @GetMapping("/sessions/{id}/report/export")
    public ResponseEntity<byte[]> exportReport(@PathVariable Long id) {
        ReportDetailResp detail = interviewService.detail(id);
        if (detail.report() == null) {
            throw new BizException(2, "报告生成中");
        }
        String positionName = StringUtils.hasText(detail.session().getDirection())
                ? detail.session().getDirection() : "通用方向";
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            pdfGenerator.render("候选人#" + detail.session().getUserId(), positionName, detail.report(), out);
            String filename = URLEncoder.encode("面试报告-" + id + ".pdf", StandardCharsets.UTF_8);
            interviewService.markExported(id);
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + filename)
                    .contentType(MediaType.APPLICATION_PDF)
                    .body(out.toByteArray());
        } catch (Exception e) {
            throw new BizException("导出报告失败：" + e.getMessage());
        }
    }
}
