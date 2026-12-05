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
import com.zhida.system.entity.SysUser;
import com.zhida.system.mapper.SysUserMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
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
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.ByteArrayOutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** 求职者面试会话：开题 → 逐题答题 → 收尾 → 报告查看/导出。 */
@Tag(name = "求职者-模拟面试")
@Slf4j
@RestController
@RequestMapping("/api/candidate/interviews")
@RequiredArgsConstructor
@PreAuthorize("hasRole('CANDIDATE')")
public class InterviewCandidateController {

    private final InterviewService interviewService;
    private final AiQuotaService aiQuotaService;
    private final InterviewReportPdfGenerator pdfGenerator;
    private final SysUserMapper userMapper;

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
        aiQuotaService.check(SecurityUtils.currentRole(), SecurityUtils.currentId());
        AnswerResp resp = interviewService.answer(id, req);
        aiQuotaService.incr(SecurityUtils.currentRole(), SecurityUtils.currentId());
        return R.ok(resp);
    }

    /**
     * 流式版答题：点评边生成边推（event=delta），最后 event=done 带完整结果（含下一题）。
     *
     * <p>为什么用 SSE 而不是 WebSocket：这是一次单向的、有明确结束点的流，SSE 用现成的 HTTP
     * 连接就行，鉴权沿用同一个 JWT 过滤器，不需要额外维护长连接会话状态。
     *
     * <p>为什么另起虚拟线程：SseEmitter 要求请求线程尽快返回，真正的模型调用必须放在别处，
     * 否则 Tomcat 线程会被一个 30s 的流式调用占住。
     */
    @Operation(summary = "提交回答（SSE 流式返回 AI 点评，最后推送完整结果）")
    @PostMapping(value = "/sessions/{id}/answer/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter answerStream(@PathVariable Long id, @Valid @RequestBody AnswerReq req) {
        Long userId = SecurityUtils.currentId();
        String role = SecurityUtils.currentRole();
        aiQuotaService.check(role, userId);
        // 虚拟线程不继承请求线程的 ThreadLocal，鉴权上下文必须显式带过去，
        // 否则 service 里 ownedSession() 会因为拿不到用户而报"未登录"
        SecurityContext securityContext = SecurityContextHolder.getContext();
        SseEmitter emitter = new SseEmitter(180_000L);
        Thread.ofVirtual().name("interview-sse-" + id).start(() -> {
            SecurityContextHolder.setContext(securityContext);
            try {
                AnswerResp resp = interviewService.answer(id, req,
                        delta -> sendEvent(emitter, "delta", Map.of("text", delta)));
                aiQuotaService.incr(role, userId);
                sendEvent(emitter, "done", resp);
                emitter.complete();
            } catch (Exception e) {
                log.warn("[INTERVIEW][sse] 流式答题失败 session={} err={}", id, e.getMessage());
                String message = e instanceof BizException ? e.getMessage() : "AI 服务暂时不可用，请重试";
                try {
                    sendEvent(emitter, "error", Map.of("message", message));
                } catch (Exception ignored) {
                    // 连接已断，前端自己会走异常分支
                }
                emitter.complete();
            } finally {
                SecurityContextHolder.clearContext();
            }
        });
        return emitter;
    }

    private static void sendEvent(SseEmitter emitter, String event, Object data) {
        try {
            emitter.send(SseEmitter.event().name(event).data(data));
        } catch (Exception e) {
            // 包装成运行时异常，让流式循环尽早停下，不再继续烧 token
            throw new IllegalStateException("SSE 连接已断开: " + e.getMessage(), e);
        }
    }

    @Operation(summary = "按需获取某题的参考答案要点（首次生成后落库，重复请求不再调模型）")
    @GetMapping("/sessions/{id}/qa/{seq}/points")
    public R<String> answerPoints(@PathVariable Long id, @PathVariable int seq) {
        String points = interviewService.answerPoints(id, seq);
        aiQuotaService.incr(SecurityUtils.currentRole(), SecurityUtils.currentId());
        return R.ok(points);
    }

    @Operation(summary = "结束会话（可选上传录像 webm/mp4 ≤200MB），返回报告任务id供轮询")
    @PostMapping("/sessions/{id}/finish")
    public R<Long> finish(@PathVariable Long id,
                          @RequestParam(value = "file", required = false) org.springframework.web.multipart.MultipartFile file) {
        aiQuotaService.check(SecurityUtils.currentRole(), SecurityUtils.currentId());
        Long taskId = interviewService.finish(id, file);
        aiQuotaService.incr(SecurityUtils.currentRole(), SecurityUtils.currentId());
        return R.ok(taskId);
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
        // 报告是给候选人看的交付物，署名用真实姓名；查不到时退回匿名编号
        SysUser candidate = userMapper.selectById(detail.session().getUserId());
        String candidateName = candidate != null && StringUtils.hasText(candidate.getRealName())
                ? candidate.getRealName() : "候选人#" + detail.session().getUserId();
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            pdfGenerator.render(candidateName, positionName, detail.report(), out);            String filename = URLEncoder.encode("面试报告-" + id + ".pdf", StandardCharsets.UTF_8);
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
