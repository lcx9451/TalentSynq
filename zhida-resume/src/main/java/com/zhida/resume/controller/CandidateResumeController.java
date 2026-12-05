package com.zhida.resume.controller;

import com.zhida.common.api.R;
import com.zhida.resume.dto.ResumeDtos.ApplyReq;
import com.zhida.resume.dto.ResumeDtos.ApplyResp;
import com.zhida.resume.dto.ResumeDtos.CreateReq;
import com.zhida.resume.dto.ResumeDtos.DetailVO;
import com.zhida.resume.dto.ResumeDtos.ItemCreateReq;
import com.zhida.resume.dto.ResumeDtos.ItemSortReq;
import com.zhida.resume.dto.ResumeDtos.ItemUpdateReq;
import com.zhida.resume.dto.ResumeDtos.OptimizeReq;
import com.zhida.resume.dto.ResumeDtos.OptimizeResp;
import com.zhida.resume.dto.ResumeDtos.ScoreResp;
import com.zhida.resume.dto.ResumeDtos.SkillReq;
import com.zhida.resume.dto.ResumeDtos.SkillVO;
import com.zhida.resume.dto.ResumeDtos.SnapshotVO;
import com.zhida.resume.dto.ResumeDtos.SummaryVO;
import com.zhida.resume.dto.ResumeDtos.UpdateReq;
import com.zhida.resume.dto.ResumeDtos.UploadResp;
import com.zhida.resume.service.ResumeAiService;
import com.zhida.resume.service.ResumeFileService;
import com.zhida.resume.service.ResumePdfExporter;
import com.zhida.framework.llm.AiQuotaService;
import com.zhida.framework.security.SecurityUtils;
import com.zhida.resume.service.ResumeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** 求职者简历端：CRUD / 子模块 / 技能 / 上传解析 / AI 优化评分 / 快照 / PDF 导出。 */
@Tag(name = "求职者-简历")
@RestController
@RequestMapping("/api/candidate/resumes")
@RequiredArgsConstructor
@PreAuthorize("hasRole('CANDIDATE')")
public class CandidateResumeController {

    private final ResumeService resumeService;
    private final ResumeAiService aiService;
    private final ResumeFileService fileService;
    private final ResumePdfExporter pdfExporter;
    private final AiQuotaService aiQuotaService;

    // ==================== 简历 CRUD ====================

    @Operation(summary = "创建简历")
    @PostMapping
    public R<Long> create(@Valid @RequestBody CreateReq req) {
        return R.ok(resumeService.create(req));
    }

    @Operation(summary = "我的简历列表")
    @GetMapping
    public R<List<SummaryVO>> listMine() {
        return R.ok(resumeService.listMine());
    }

    /** 前端兼容别名：GET /my 等同列表接口。 */
    @Operation(summary = "我的简历列表（/my 兼容别名）")
    @GetMapping("/my")
    public R<List<SummaryVO>> listMineAlias() {
        return R.ok(resumeService.listMine());
    }

    @Operation(summary = "简历详情（含 items/skills）")
    @GetMapping("/{id}")
    public R<DetailVO> detail(@PathVariable Long id) {
        return R.ok(resumeService.detail(id));
    }

    @Operation(summary = "更新简历（标题/基本信息/个人优势，字段可选）")
    @PutMapping("/{id}")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody UpdateReq req) {
        resumeService.updateBase(id, req);
        return R.ok();
    }

    @Operation(summary = "删除简历（逻辑删）")
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        resumeService.delete(id);
        return R.ok();
    }

    // ==================== 子模块（EDU/WORK/PROJECT） ====================

    @Operation(summary = "新增子模块（type=EDU/WORK/PROJECT，content 为对应结构 JSON）")
    @PostMapping("/{id}/items")
    public R<Long> addItem(@PathVariable Long id, @Valid @RequestBody ItemCreateReq req) {
        return R.ok(resumeService.addItem(id, req));
    }

    @Operation(summary = "更新子模块内容")
    @PutMapping("/{id}/items/{itemId}")
    public R<Void> updateItem(@PathVariable Long id, @PathVariable Long itemId,
                              @Valid @RequestBody ItemUpdateReq req) {
        resumeService.updateItem(id, itemId, req);
        return R.ok();
    }

    @Operation(summary = "子模块排序（sort 为同类型内序号）")
    @PutMapping("/{id}/items/{itemId}/sort")
    public R<Void> updateItemSort(@PathVariable Long id, @PathVariable Long itemId,
                                  @Valid @RequestBody ItemSortReq req) {
        resumeService.updateItemSort(id, itemId, req.sort());
        return R.ok();
    }

    @Operation(summary = "删除子模块")
    @DeleteMapping("/{id}/items/{itemId}")
    public R<Void> deleteItem(@PathVariable Long id, @PathVariable Long itemId) {
        resumeService.deleteItem(id, itemId);
        return R.ok();
    }

    // ==================== 技能 ====================

    @Operation(summary = "新增技能")
    @PostMapping("/{id}/skills")
    public R<Long> addSkill(@PathVariable Long id, @Valid @RequestBody SkillReq req) {
        return R.ok(resumeService.addSkill(id, req));
    }

    @Operation(summary = "更新技能")
    @PutMapping("/{id}/skills/{skillId}")
    public R<Void> updateSkill(@PathVariable Long id, @PathVariable Long skillId,
                               @Valid @RequestBody SkillReq req) {
        resumeService.updateSkill(id, skillId, req);
        return R.ok();
    }

    /** 前端兼容：技能整包保存（PUT /{id}/skills，body 为技能数组），替换语义，返回更新后列表。 */
    @Operation(summary = "技能整包保存（body 为技能数组，替换语义）")
    @PutMapping("/{id}/skills")
    public R<List<SkillVO>> replaceSkills(@PathVariable Long id,
                                          @Valid @RequestBody List<SkillReq> reqs) {
        return R.ok(resumeService.replaceAllSkills(id, reqs));
    }

    @Operation(summary = "删除技能")
    @DeleteMapping("/{id}/skills/{skillId}")
    public R<Void> deleteSkill(@PathVariable Long id, @PathVariable Long skillId) {
        resumeService.deleteSkill(id, skillId);
        return R.ok();
    }

    // ==================== 快照 ====================

    @Operation(summary = "快照列表")
    @GetMapping("/{id}/snapshots")
    public R<List<SnapshotVO>> snapshots(@PathVariable Long id) {
        return R.ok(resumeService.snapshots(id));
    }

    @Operation(summary = "回退到快照（回退前自动备份当前状态）")
    @PostMapping("/{id}/snapshots/{snapshotId}/restore")
    public R<DetailVO> restore(@PathVariable Long id, @PathVariable Long snapshotId) {
        return R.ok(resumeService.restore(id, snapshotId));
    }

    /** 前端兼容别名：无 resumeId 的快照恢复，按 snapshotId 定位并校验归属。 */
    @Operation(summary = "回退到快照（按 snapshotId 定位，兼容别名）")
    @PostMapping("/snapshots/{snapshotId}/restore")
    public R<DetailVO> restoreBySnapshot(@PathVariable Long snapshotId) {
        Long resumeId = resumeService.resolveResumeIdBySnapshot(snapshotId);
        return R.ok(resumeService.restore(resumeId, snapshotId));
    }

    // ==================== 上传解析 ====================

    @Operation(summary = "上传简历（PDF/Word ≤20MB），返回 resumeId 与解析任务 id，前端轮询 /api/common/tasks/{taskId}")
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public R<UploadResp> upload(@RequestPart("file") MultipartFile file,
                                @RequestParam(value = "title", required = false) String title) throws Exception {
        aiQuotaService.check(SecurityUtils.currentRole(), SecurityUtils.currentId());
        UploadResp resp = fileService.upload(file, title);
        aiQuotaService.incr(SecurityUtils.currentRole(), SecurityUtils.currentId());
        return R.ok(resp);
    }

    /**
     * 重试解析：解析失败或中断后不用重新上传原件，直接按存储里的对象重跑。
     * 归属、有无原件、是否已有任务在跑，都由 service 统一挡。
     */
    @Operation(summary = "重新解析（复用已上传原件），返回新的 taskId 供轮询")
    @PostMapping("/{id}/reparse")
    public R<UploadResp> reparse(@PathVariable Long id) {
        aiQuotaService.check(SecurityUtils.currentRole(), SecurityUtils.currentId());
        UploadResp resp = fileService.reparse(id);
        aiQuotaService.incr(SecurityUtils.currentRole(), SecurityUtils.currentId());
        return R.ok(resp);
    }

    // ==================== AI 优化 / 采纳 / 评分 ====================
    @Operation(summary = "AI 优化建议（即时返回，不落库）")
    @PostMapping("/{id}/optimize")
    public R<OptimizeResp> optimize(@PathVariable Long id,
                                    @RequestBody(required = false) OptimizeReq req) {
        aiQuotaService.check(SecurityUtils.currentRole(), SecurityUtils.currentId());
        OptimizeResp resp = aiService.optimize(id, req);
        aiQuotaService.incr(SecurityUtils.currentRole(), SecurityUtils.currentId());
        return R.ok(resp);
    }

    @Operation(summary = "采纳优化建议（先自动快照再替换，返回更新后详情）")
    @PostMapping("/{id}/apply-suggestion")
    public R<ApplyResp> applySuggestion(@PathVariable Long id, @Valid @RequestBody ApplyReq req) {
        return R.ok(aiService.applySuggestion(id, req));
    }

    @Operation(summary = "AI 评分（即时返回）")
    @PostMapping("/{id}/score")
    public R<ScoreResp> score(@PathVariable Long id) {
        aiQuotaService.check(SecurityUtils.currentRole(), SecurityUtils.currentId());
        ScoreResp resp = aiService.score(id);
        aiQuotaService.incr(SecurityUtils.currentRole(), SecurityUtils.currentId());
        return R.ok(resp);
    }

    // ==================== PDF 导出 ====================

    @Operation(summary = "导出简历 PDF（内嵌中文字体）")
    @GetMapping(value = "/{id}/export/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> exportPdf(@PathVariable Long id) {
        byte[] pdf = pdfExporter.export(resumeService.loadView(id));
        String fileName = URLEncoder.encode("简历.pdf", StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + fileName)
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }
}