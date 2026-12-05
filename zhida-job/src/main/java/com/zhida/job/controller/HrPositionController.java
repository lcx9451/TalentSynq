package com.zhida.job.controller;

import com.zhida.common.api.PageResult;
import com.zhida.common.api.R;
import com.zhida.job.dto.JobDtos.JdParseResp;
import com.zhida.job.dto.JobDtos.PositionCreateReq;
import com.zhida.job.dto.JobDtos.PositionUpdateReq;
import com.zhida.job.dto.JobDtos.PositionVO;
import com.zhida.job.service.JdParseService;
import com.zhida.job.service.PositionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** HR 职位管理（仅本人可改删自己的职位）。 */
@Tag(name = "HR-职位管理")
@RestController
@RequestMapping("/api/hr/positions")
@RequiredArgsConstructor
@PreAuthorize("hasRole('HR')")
public class HrPositionController {

    private final PositionService positionService;
    private final JdParseService jdParseService;

    @Operation(summary = "创建职位")
    @PostMapping
    public R<PositionVO> create(@Valid @RequestBody PositionCreateReq req) {
        return R.ok(positionService.create(req));
    }

    @Operation(summary = "我的职位分页（keyword/status 过滤）")
    @GetMapping
    public R<PageResult<PositionVO>> page(@RequestParam(defaultValue = "1") long pageNum,
                                          @RequestParam(defaultValue = "10") long pageSize,
                                          @RequestParam(required = false) String keyword,
                                          @RequestParam(required = false) String status) {
        return R.ok(positionService.pageMine(pageNum, pageSize, keyword, status));
    }

    @Operation(summary = "职位详情（仅本人）")
    @GetMapping("/{id}")
    public R<PositionVO> detail(@PathVariable Long id) {
        return R.ok(positionService.detail(id));
    }

    @Operation(summary = "更新职位（仅本人）")
    @PutMapping("/{id}")
    public R<PositionVO> update(@PathVariable Long id, @RequestBody PositionUpdateReq req) {
        return R.ok(positionService.update(id, req));
    }

    @Operation(summary = "删除职位（仅本人，逻辑删除）")
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        positionService.delete(id);
        return R.ok();
    }

    @Operation(summary = "AI 解析 JD（抽硬性筛选规则，仅返回预览不落库）")
    @PostMapping("/{id}/parse-jd")
    public R<JdParseResp> parseJd(@PathVariable Long id) {
        return R.ok(jdParseService.parse(id));
    }
}
