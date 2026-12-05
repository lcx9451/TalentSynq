package com.zhida.job.controller;

import com.zhida.common.api.PageResult;
import com.zhida.common.api.R;
import com.zhida.job.dto.JobDtos.AiCommentBatchReq;
import com.zhida.job.dto.JobDtos.AiCommentResp;
import com.zhida.job.dto.JobDtos.ApplicationDetailVO;
import com.zhida.job.dto.JobDtos.ApplicationListVO;
import com.zhida.job.dto.JobDtos.ApplicationStatusReq;
import com.zhida.job.dto.JobDtos.UploadResp;
import com.zhida.framework.llm.AiQuotaService;
import com.zhida.framework.security.SecurityUtils;
import com.zhida.job.service.ApplicationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/** HR 筛选池：批量上传 / 分页 / 详情 / AI 评语（单份+批量）/ 决策。 */
@Tag(name = "HR-筛选池")
@RestController
@RequestMapping("/api/hr/positions/{positionId}")
@RequiredArgsConstructor
@PreAuthorize("hasRole('HR')")
public class HrApplicationController {

    private final ApplicationService applicationService;
    private final AiQuotaService aiQuotaService;

    @Operation(summary = "批量上传简历到职位（multipart files[]，返回 applicationIds + taskId 轮询解析）")
    @PostMapping("/resumes/upload")
    public R<UploadResp> upload(@PathVariable Long positionId,
                                @RequestParam("files") List<MultipartFile> files) throws Exception {
        return R.ok(applicationService.uploadResumes(positionId, files));
    }

    @Operation(summary = "筛选池分页（verdict/status/source 过滤，org 为机构名前缀：公司/学校/项目名，含简历摘要与过滤结论）")
    @GetMapping("/applications")
    public R<PageResult<ApplicationListVO>> page(@PathVariable Long positionId,
                                                 @RequestParam(defaultValue = "1") long pageNum,
                                                 @RequestParam(defaultValue = "10") long pageSize,
                                                 @RequestParam(required = false) String verdict,
                                                 @RequestParam(required = false) String status,
                                                 @RequestParam(required = false) String source,
                                                 @RequestParam(required = false) String org) {
        return R.ok(applicationService.poolPage(positionId, pageNum, pageSize, verdict, status, source, org));
    }

    @Operation(summary = "投递详情（含完整结构化简历）")
    @GetMapping("/applications/{applicationId}")
    public R<ApplicationDetailVO> detail(@PathVariable Long positionId, @PathVariable Long applicationId) {
        return R.ok(applicationService.detail(positionId, applicationId));
    }

    @Operation(summary = "单份 AI 评语（同步返回评语文本并落库）")
    @PostMapping("/applications/{applicationId}/ai-comment")
    public R<AiCommentResp> aiComment(@PathVariable Long positionId, @PathVariable Long applicationId) {
        aiQuotaService.check(SecurityUtils.currentRole(), SecurityUtils.currentId());
        AiCommentResp resp = applicationService.aiComment(positionId, applicationId);
        aiQuotaService.incr(SecurityUtils.currentRole(), SecurityUtils.currentId());
        return R.ok(resp);
    }

    @Operation(summary = "批量 AI 评语（body: {applicationIds[]}，返回 taskId 轮询）")
    @PostMapping("/applications/ai-comment-batch")
    public R<Long> aiCommentBatch(@PathVariable Long positionId, @RequestBody AiCommentBatchReq req) {
        aiQuotaService.check(SecurityUtils.currentRole(), SecurityUtils.currentId());
        Long taskId = applicationService.aiCommentBatch(positionId, req == null ? null : req.applicationIds());
        // 批量任务受理即按条数计费：异步线程没有登录态，无法逐条扣
        int batchSize = req == null || req.applicationIds() == null ? 1 : Math.max(1, req.applicationIds().size());
        aiQuotaService.incrBy(SecurityUtils.currentRole(), SecurityUtils.currentId(), batchSize);
        return R.ok(taskId);
    }

    @Operation(summary = "HR 决策（status: PASS/REJECT/INTERVIEW + hrRemark）")
    @PutMapping("/applications/{applicationId}/status")
    public R<Void> updateStatus(@PathVariable Long positionId, @PathVariable Long applicationId,
                                @RequestBody ApplicationStatusReq req) {
        applicationService.updateStatus(positionId, applicationId, req);
        return R.ok();
    }
}
