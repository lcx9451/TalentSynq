package com.zhida.job.controller;

import com.zhida.common.api.PageResult;
import com.zhida.common.api.R;
import com.zhida.job.dto.JobDtos.ApplyReq;
import com.zhida.job.dto.JobDtos.CandidateJobVO;
import com.zhida.job.dto.JobDtos.MyApplicationVO;
import com.zhida.job.entity.JobApplication;
import com.zhida.job.service.ApplicationService;
import com.zhida.job.service.PositionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 求职者职位浏览与投递。 */
@Tag(name = "求职者-职位与投递")
@RestController
@RequestMapping("/api/candidate/jobs")
@RequiredArgsConstructor
@PreAuthorize("hasRole('CANDIDATE')")
public class CandidateJobController {

    private final PositionService positionService;
    private final ApplicationService applicationService;

    @Operation(summary = "公开职位分页（仅 OPEN，keyword 搜职位名/部门/JD，location 过滤）")
    @GetMapping
    public R<PageResult<CandidateJobVO>> page(@RequestParam(defaultValue = "1") long pageNum,
                                              @RequestParam(defaultValue = "10") long pageSize,
                                              @RequestParam(required = false) String keyword,
                                              @RequestParam(required = false) String location) {
        return R.ok(positionService.pageOpen(pageNum, pageSize, keyword, location));
    }

    @Operation(summary = "职位详情（仅 OPEN 可见）")
    @GetMapping("/{positionId}")
    public R<CandidateJobVO> detail(@PathVariable Long positionId) {
        return R.ok(positionService.openDetail(positionId));
    }

    @Operation(summary = "投递职位（body: {resumeId}，投递后立即返回硬过滤结论）")
    @PostMapping("/{positionId}/apply")
    public R<MyApplicationVO> apply(@PathVariable Long positionId, @Valid @RequestBody ApplyReq req) {
        JobApplication application = applicationService.apply(positionId, req);
        return R.ok(MyApplicationVO.of(application, positionService.requireExists(positionId)));
    }

    @Operation(summary = "我的投递列表（含职位名/状态/过滤结论；status 可选过滤）")
    @GetMapping("/my-applications")
    public R<PageResult<MyApplicationVO>> myApplications(@RequestParam(defaultValue = "1") long pageNum,
                                                         @RequestParam(defaultValue = "10") long pageSize,
                                                         @RequestParam(required = false) String status) {
        return R.ok(applicationService.myApplications(pageNum, pageSize, status));
    }
}
