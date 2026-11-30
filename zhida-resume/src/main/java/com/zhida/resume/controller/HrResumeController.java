package com.zhida.resume.controller;

import com.zhida.common.api.R;
import com.zhida.resume.dto.ResumeDtos.DetailVO;
import com.zhida.resume.service.ResumeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** HR 简历查看端。 */
@Tag(name = "HR-简历查看")
@RestController
@RequestMapping("/api/hr/resumes")
@RequiredArgsConstructor
@PreAuthorize("hasRole('HR')")
public class HrResumeController {

    private final ResumeService resumeService;

    @Operation(summary = "查看简历完整结构化详情（含 items/skills）")
    @GetMapping("/{resumeId}")
    public R<DetailVO> detail(@PathVariable Long resumeId) {
        return R.ok(resumeService.detailOf(resumeService.requireExists(resumeId), null));
    }
}