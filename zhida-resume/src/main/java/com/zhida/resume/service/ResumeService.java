package com.zhida.resume.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhida.common.exception.BizException;
import com.zhida.framework.security.SecurityUtils;
import com.zhida.resume.dto.ResumeDtos.ApplyReq;
import com.zhida.resume.dto.ResumeDtos.BaseInfo;
import com.zhida.resume.dto.ResumeDtos.CreateReq;
import com.zhida.resume.dto.ResumeDtos.DetailVO;
import com.zhida.resume.dto.ResumeDtos.EducationItem;
import com.zhida.resume.dto.ResumeDtos.ItemCreateReq;
import com.zhida.resume.dto.ResumeDtos.ItemUpdateReq;
import com.zhida.resume.dto.ResumeDtos.ProjectItem;
import com.zhida.resume.dto.ResumeDtos.SkillReq;
import com.zhida.resume.dto.ResumeDtos.SkillVO;
import com.zhida.resume.dto.ResumeDtos.SnapshotVO;
import com.zhida.resume.dto.ResumeDtos.SummaryVO;
import com.zhida.resume.dto.ResumeDtos.UpdateReq;
import com.zhida.resume.dto.ResumeDtos.WorkItem;
import com.zhida.resume.entity.Resume;
import com.zhida.resume.entity.ResumeItem;
import com.zhida.resume.entity.ResumeSkill;
import com.zhida.resume.entity.ResumeSnapshot;
import com.zhida.resume.mapper.ResumeItemMapper;
import com.zhida.resume.mapper.ResumeMapper;
import com.zhida.resume.mapper.ResumeSkillMapper;
import com.zhida.resume.mapper.ResumeSnapshotMapper;
import com.zhida.resume.service.ResumeAssembler.StructuredView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;

/** 简历聚合服务：CRUD / 子模块 / 技能 / 快照 / 解析落库 / 建议采纳。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ResumeService {

    public static final String SNAPSHOT_REASON_AI_APPLY = "AI采纳前自动备份";
    public static final String SNAPSHOT_REASON_RESTORE = "回退快照前自动备份";
    /** 上传后自动生成标题时的临时后缀，解析结束（成功或失败）要去掉。 */
    public static final String PARSING_SUFFIX = "（解析中）";

    private static final Set<String> ITEM_TYPES =
            Set.of(ResumeItem.TYPE_EDU, ResumeItem.TYPE_WORK, ResumeItem.TYPE_PROJECT);

    private static final DateTimeFormatter DTF = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final ResumeMapper resumeMapper;
    private final ResumeItemMapper itemMapper;
    private final ResumeSkillMapper skillMapper;
    private final ResumeSnapshotMapper snapshotMapper;
    private final ResumeAssembler assembler;
    private final ObjectMapper objectMapper;

    // ==================== 简历 CRUD ====================

    @Transactional
    public Long create(CreateReq req) {
        Long userId = SecurityUtils.currentId();
        Resume resume = new Resume();
        resume.setUserId(userId);
        resume.setTitle(req.title());
        if (req.baseInfo() != null && !req.baseInfo().isBlank()) {
            resume.setBaseInfo(BaseInfo.fromJson(req.baseInfo()).toJson());
        }
        resume.setSummary(req.summary());
        resume.setStatus("DRAFT");
        resume.setDeleted(0);
        resumeMapper.insert(resume);
        return resume.getId();
    }

    /** 更新标题/基本信息/个人优势，字段可选（null 表示不更新）。 */
    @Transactional
    public void updateBase(Long id, UpdateReq req) {
        Resume resume = requireOwned(id);
        Resume patch = new Resume();
        patch.setId(resume.getId());
        if (req.title() != null) {
            if (req.title().isBlank()) {
                throw new BizException("简历标题不能为空");
            }
            patch.setTitle(req.title());
        }
        if (req.baseInfo() != null) {
            patch.setBaseInfo(BaseInfo.fromJson(req.baseInfo()).toJson());
        }
        if (req.summary() != null) {
            patch.setSummary(req.summary());
        }
        resumeMapper.updateById(patch);
    }

    /** 逻辑删除（deleted=1），同时清理子模块与技能明细。 */
    @Transactional
    public void delete(Long id) {
        Resume resume = requireOwned(id);
        Resume patch = new Resume();
        patch.setId(resume.getId());
        patch.setDeleted(1);
        resumeMapper.updateById(patch);
        itemMapper.delete(Wrappers.<ResumeItem>lambdaQuery().eq(ResumeItem::getResumeId, id));
        skillMapper.delete(Wrappers.<ResumeSkill>lambdaQuery().eq(ResumeSkill::getResumeId, id));
        log.info("简历已逻辑删除: resumeId={} userId={}", id, resume.getUserId());
    }

    /** 我的简历列表（不返回 baseInfo/summary 大字段）。 */
    public List<SummaryVO> listMine() {
        Long userId = SecurityUtils.currentId();
        List<Resume> list = resumeMapper.selectList(Wrappers.<Resume>lambdaQuery()
                .eq(Resume::getUserId, userId)
                .eq(Resume::getDeleted, 0)
                .orderByDesc(Resume::getUpdateTime));
        return list.stream()
                .map(r -> new SummaryVO(r.getId(), r.getTitle(), r.getStatus(), r.getFileObjectKey(),
                        r.getUpdateTime() == null ? null : DTF.format(r.getUpdateTime())))
                .toList();
    }

    /** 简历详情（含全部子模块与技能）。 */
    public DetailVO detail(Long id) {
        return detailOf(requireOwned(id), null);
    }

    /** 内部：详情组装（types 为 null 时返回全部模块）。 */
    public DetailVO detailOf(Resume resume, List<String> types) {
        List<ResumeItem> items = itemMapper.selectList(Wrappers.<ResumeItem>lambdaQuery()
                .eq(ResumeItem::getResumeId, resume.getId())
                .orderByAsc(ResumeItem::getSort)
                .orderByAsc(ResumeItem::getId));
        List<ResumeSkill> skills = skillMapper.selectList(Wrappers.<ResumeSkill>lambdaQuery()
                .eq(ResumeSkill::getResumeId, resume.getId())
                .orderByAsc(ResumeSkill::getId));
        return assembler.toDetail(resume, items, skills, types);
    }

    // ==================== 子模块（EDU/WORK/PROJECT） ====================

    @Transactional
    public Long addItem(Long resumeId, ItemCreateReq req) {
        Resume resume = requireOwned(resumeId);
        String type = req.type() == null ? "" : req.type().trim().toUpperCase();
        if (!ITEM_TYPES.contains(type)) {
            throw new BizException("模块类型必须为 EDU/WORK/PROJECT");
        }
        validateItemContent(type, req.content());
        int maxSort = itemMapper.selectList(Wrappers.<ResumeItem>lambdaQuery()
                        .eq(ResumeItem::getResumeId, resume.getId())
                        .eq(ResumeItem::getType, type))
                .stream().mapToInt(i -> i.getSort() == null ? 0 : i.getSort()).max().orElse(-1);
        ResumeItem item = new ResumeItem();
        item.setResumeId(resume.getId());
        item.setType(type);
        item.setSort(maxSort + 1);
        item.setContent(req.content());
        itemMapper.insert(item);
        return item.getId();
    }

    @Transactional
    public void updateItem(Long resumeId, Long itemId, ItemUpdateReq req) {
        ResumeItem item = requireItem(resumeId, itemId);
        validateItemContent(item.getType(), req.content());
        ResumeItem patch = new ResumeItem();
        patch.setId(item.getId());
        patch.setContent(req.content());
        itemMapper.updateById(patch);
    }

    @Transactional
    public void updateItemSort(Long resumeId, Long itemId, Integer sort) {
        ResumeItem item = requireItem(resumeId, itemId);
        if (sort == null || sort < 0) {
            throw new BizException("排序值必须为非负整数");
        }
        ResumeItem patch = new ResumeItem();
        patch.setId(item.getId());
        patch.setSort(sort);
        itemMapper.updateById(patch);
    }

    @Transactional
    public void deleteItem(Long resumeId, Long itemId) {
        requireItem(resumeId, itemId);
        itemMapper.deleteById(itemId);
    }

    // ==================== 技能 ====================

    @Transactional
    public Long addSkill(Long resumeId, SkillReq req) {
        Resume resume = requireOwned(resumeId);
        ResumeSkill skill = new ResumeSkill();
        skill.setResumeId(resume.getId());
        skill.setName(req.name());
        skill.setLevel(req.level());
        skillMapper.insert(skill);
        return skill.getId();
    }

    @Transactional
    public void updateSkill(Long resumeId, Long skillId, SkillReq req) {
        requireSkill(resumeId, skillId);
        ResumeSkill patch = new ResumeSkill();
        patch.setId(skillId);
        patch.setName(req.name());
        patch.setLevel(req.level());
        skillMapper.updateById(patch);
    }

    @Transactional
    public void deleteSkill(Long resumeId, Long skillId) {
        requireSkill(resumeId, skillId);
        skillMapper.deleteById(skillId);
    }

    /**
     * 前端兼容：技能"整包保存"（PUT /{id}/skills，body 为技能数组）。
     * 替换语义：事务内删旧全量插入，返回更新后的技能列表。
     */
    @Transactional
    public List<SkillVO> replaceAllSkills(Long resumeId, List<SkillReq> reqs) {
        requireOwned(resumeId);
        List<SkillReq> list = reqs == null ? List.of() : reqs;
        for (SkillReq req : list) {
            if (req == null || req.name() == null || req.name().isBlank()) {
                throw new BizException("技能名不能为空");
            }
        }
        skillMapper.delete(Wrappers.<ResumeSkill>lambdaQuery().eq(ResumeSkill::getResumeId, resumeId));
        for (SkillReq req : list) {
            ResumeSkill skill = new ResumeSkill();
            skill.setResumeId(resumeId);
            skill.setName(req.name().trim());
            skill.setLevel(req.level());
            skillMapper.insert(skill);
        }
        return skillsOf(resumeId);
    }

    private List<SkillVO> skillsOf(Long resumeId) {
        return skillMapper.selectList(Wrappers.<ResumeSkill>lambdaQuery()
                        .eq(ResumeSkill::getResumeId, resumeId)
                        .orderByAsc(ResumeSkill::getId))
                .stream()
                .map(s -> new SkillVO(s.getId(), s.getName(), s.getLevel()))
                .toList();
    }

    // ==================== 快照 ====================

    /** 创建快照并返回快照 id。 */
    @Transactional
    public Long snapshot(Long resumeId, String reason) {
        Resume resume = requireOwned(resumeId);
        ResumeSnapshot snapshot = new ResumeSnapshot();
        snapshot.setResumeId(resume.getId());
        snapshot.setReason(reason);
        snapshot.setContent(assembler.writeView(loadView(resume.getId())));
        snapshotMapper.insert(snapshot);
        return snapshot.getId();
    }

    /** 前端兼容：按快照 id 定位简历并校验归属（无 resumeId 的恢复入口），返回 resumeId。 */
    public Long resolveResumeIdBySnapshot(Long snapshotId) {
        ResumeSnapshot snapshot = snapshotMapper.selectById(snapshotId);
        if (snapshot == null) {
            throw new BizException("快照不存在");
        }
        requireOwned(snapshot.getResumeId());
        return snapshot.getResumeId();
    }

    public List<SnapshotVO> snapshots(Long resumeId) {
        requireOwned(resumeId);
        List<ResumeSnapshot> list = snapshotMapper.selectList(Wrappers.<ResumeSnapshot>lambdaQuery()
                .eq(ResumeSnapshot::getResumeId, resumeId)
                .orderByDesc(ResumeSnapshot::getId));
        return list.stream()
                .map(s -> new SnapshotVO(s.getId(), s.getReason(), s.getContent(),
                        s.getCreateTime() == null ? null : DTF.format(s.getCreateTime())))
                .toList();
    }

    /** 回退到快照：用快照内容整体覆盖简历（baseInfo/summary/items/skills）。 */
    @Transactional
    public DetailVO restore(Long resumeId, Long snapshotId) {
        Resume resume = requireOwned(resumeId);
        ResumeSnapshot snapshot = snapshotMapper.selectById(snapshotId);
        if (snapshot == null || !resume.getId().equals(snapshot.getResumeId())) {
            throw new BizException("快照不存在");
        }
        StructuredView view = assembler.readView(snapshot.getContent());
        // 回退前先对当前状态做一次自动备份，防误操作
        snapshot(resume.getId(), SNAPSHOT_REASON_RESTORE);
        Resume patch = new Resume();
        patch.setId(resume.getId());
        patch.setBaseInfo(view.baseInfo() == null ? null : view.baseInfo().toJson());
        patch.setSummary(view.summary());
        resumeMapper.updateById(patch);
        // 重建子模块
        itemMapper.delete(Wrappers.<ResumeItem>lambdaQuery().eq(ResumeItem::getResumeId, resume.getId()));
        int sort = 0;
        for (EducationItem e : orEmpty(view.educations())) {
            insertItem(resume.getId(), ResumeItem.TYPE_EDU, sort++, toJsonQuiet(e));
        }
        for (WorkItem w : orEmpty(view.works())) {
            insertItem(resume.getId(), ResumeItem.TYPE_WORK, sort++, toJsonQuiet(w));
        }
        for (ProjectItem p : orEmpty(view.projects())) {
            insertItem(resume.getId(), ResumeItem.TYPE_PROJECT, sort++, toJsonQuiet(p));
        }
        // 重建技能
        skillMapper.delete(Wrappers.<ResumeSkill>lambdaQuery().eq(ResumeSkill::getResumeId, resume.getId()));
        for (SkillVO s : orEmpty(view.skills())) {
            ResumeSkill skill = new ResumeSkill();
            skill.setResumeId(resume.getId());
            skill.setName(s.name());
            skill.setLevel(s.level());
            skillMapper.insert(skill);
        }
        log.info("简历已回退快照: resumeId={} snapshotId={}", resumeId, snapshotId);
        return detail(resumeId);
    }

    // ==================== 供 AI 服务复用 ====================

    /** 加载整份简历结构化视图。 */
    public StructuredView loadView(Long resumeId) {
        Resume resume = requireOwned(resumeId);
        List<ResumeItem> items = itemMapper.selectList(Wrappers.<ResumeItem>lambdaQuery()
                .eq(ResumeItem::getResumeId, resume.getId())
                .orderByAsc(ResumeItem::getSort)
                .orderByAsc(ResumeItem::getId));
        List<ResumeSkill> skills = skillMapper.selectList(Wrappers.<ResumeSkill>lambdaQuery()
                .eq(ResumeSkill::getResumeId, resume.getId())
                .orderByAsc(ResumeSkill::getId));
        return assembler.toView(resume, items, skills);
    }

    /** 采纳优化建议：替换 summary 或对应 work/project 条目的 highlights，返回是否命中。 */
    @Transactional
    public boolean applySuggestion(Long resumeId, ApplyReq req) {
        Resume resume = requireOwned(resumeId);
        String module = req.module() == null ? "" : req.module().trim().toLowerCase();
        String optimized = req.optimized();
        switch (module) {
            case "summary" -> {
                return applySummary(resume, req.original(), optimized);
            }
            case "work" -> {
                return applyToItems(resume.getId(), ResumeItem.TYPE_WORK, req.original(), optimized);
            }
            case "project" -> {
                return applyToItems(resume.getId(), ResumeItem.TYPE_PROJECT, req.original(), optimized);
            }
            case "skill", "skills", "education", "edu" -> {
                // 技能/教育无自由文本亮点，不支持下发优化文本
                return false;
            }
            default -> throw new BizException("不支持的模块类型: " + req.module());
        }
    }

    // ==================== 解析落库（供异步解析服务复用） ====================

    /** 解析失败：只去掉标题里的"（解析中）"，避免留下永久性的脏标题（状态仍为 DRAFT）。 */
    public void markParseFailed(Long resumeId) {
        try {
            Resume resume = resumeMapper.selectById(resumeId);
            String cleanTitle = resume == null ? null : stripParsingSuffix(resume.getTitle());
            if (cleanTitle != null) {
                Resume patch = new Resume();
                patch.setId(resumeId);
                patch.setTitle(cleanTitle);
                resumeMapper.updateById(patch);
            }
        } catch (Exception e) {
            log.warn("清理解析中标题失败: resumeId={} {}", resumeId, e.getMessage());
        }
    }

    /** "xx（解析中）" → "xx"；没有该后缀时返回 null（表示无需更新）。 */
    private String stripParsingSuffix(String title) {
        if (title == null || !title.endsWith(PARSING_SUFFIX)) {
            return null;
        }
        String cleaned = title.substring(0, title.length() - PARSING_SUFFIX.length()).trim();
        return cleaned.isEmpty() ? "未命名简历" : cleaned;
    }

    /** LLM 解析结果落库：覆盖 baseInfo/summary，重建 items/skills，状态置 COMPLETED（幂等，可重试）。 */
    @Transactional
    public void saveParsedResume(Long resumeId, com.zhida.resume.dto.ResumeDtos.ParseResult parsed) {
        Resume resume = requireExists(resumeId);
        BaseInfo baseInfo = new BaseInfo(parsed.name(), parsed.phone(), parsed.email(), parsed.intendedPosition());
        Resume patch = new Resume();
        patch.setId(resume.getId());
        patch.setBaseInfo(baseInfo.isEmpty() ? null : baseInfo.toJson());
        patch.setSummary(parsed.summary());
        patch.setStatus("COMPLETED");
        String cleanTitle = stripParsingSuffix(resume.getTitle());
        if (cleanTitle != null) {
            patch.setTitle(cleanTitle);
        }
        resumeMapper.updateById(patch);
        itemMapper.delete(Wrappers.<ResumeItem>lambdaQuery().eq(ResumeItem::getResumeId, resume.getId()));
        int sort = 0;
        if (parsed.educations() != null) {
            for (var e : parsed.educations()) {
                insertItem(resume.getId(), ResumeItem.TYPE_EDU, sort++, toJsonQuiet(
                        new EducationItem(e.school(), e.major(), e.degree(), e.startDate(), e.endDate())));
            }
        }
        if (parsed.works() != null) {
            for (var w : parsed.works()) {
                insertItem(resume.getId(), ResumeItem.TYPE_WORK, sort++, toJsonQuiet(
                        new WorkItem(w.company(), w.title(), w.startDate(), w.endDate(), w.highlights())));
            }
        }
        if (parsed.projects() != null) {
            for (var p : parsed.projects()) {
                insertItem(resume.getId(), ResumeItem.TYPE_PROJECT, sort++, toJsonQuiet(
                        new ProjectItem(p.name(), p.role(), p.startDate(), p.endDate(), p.highlights())));
            }
        }
        skillMapper.delete(Wrappers.<ResumeSkill>lambdaQuery().eq(ResumeSkill::getResumeId, resume.getId()));
        if (parsed.skills() != null) {
            for (var s : parsed.skills()) {
                ResumeSkill skill = new ResumeSkill();
                skill.setResumeId(resume.getId());
                skill.setName(s.name());
                skill.setLevel(s.level());
                skillMapper.insert(skill);
            }
        }
        log.info("解析结果已落库: resumeId={}", resumeId);
    }

    // ==================== 内部工具 ====================

    /** 校验当前登录用户拥有该简历。 */
    public Resume requireOwned(Long resumeId) {
        Resume resume = requireExists(resumeId);
        if (!resume.getUserId().equals(SecurityUtils.currentId())) {
            throw new BizException(403, "无权操作他人简历");
        }
        return resume;
    }

    /** 仅校验存在与未删除（HR 查看等场景）。 */
    public Resume requireExists(Long resumeId) {
        Resume resume = resumeMapper.selectById(resumeId);
        if (resume == null || (resume.getDeleted() != null && resume.getDeleted() == 1)) {
            throw new BizException("简历不存在");
        }
        return resume;
    }

    private boolean applySummary(Resume resume, String original, String optimized) {
        String current = resume.getSummary();
        String updated;
        if (original == null || original.isBlank()) {
            updated = optimized;
        } else if (current != null && current.contains(original)) {
            int idx = current.indexOf(original);
            updated = current.substring(0, idx) + optimized + current.substring(idx + original.length());
        } else {
            return false;
        }
        Resume patch = new Resume();
        patch.setId(resume.getId());
        patch.setSummary(updated);
        resumeMapper.updateById(patch);
        return true;
    }

    private boolean applyToItems(Long resumeId, String type, String original, String optimized) {
        List<ResumeItem> items = itemMapper.selectList(Wrappers.<ResumeItem>lambdaQuery()
                .eq(ResumeItem::getResumeId, resumeId)
                .eq(ResumeItem::getType, type)
                .orderByAsc(ResumeItem::getSort));
        for (ResumeItem item : items) {
            Object content = assembler.readContent(item);
            if (content instanceof WorkItem w && hit(original, w.highlights())) {
                persistItem(item, new WorkItem(w.company(), w.title(), w.startDate(), w.endDate(),
                        replaceIn(w.highlights(), original, optimized)));
                return true;
            }
            if (content instanceof ProjectItem p && hit(original, p.highlights())) {
                persistItem(item, new ProjectItem(p.name(), p.role(), p.startDate(), p.endDate(),
                        replaceIn(p.highlights(), original, optimized)));
                return true;
            }
        }
        return false;
    }

    /** original 为空视为命中第一条，否则要求 highlights 包含 original。 */
    private static boolean hit(String original, String highlights) {
        if (original == null || original.isBlank()) {
            return true;
        }
        return highlights != null && highlights.contains(original);
    }

    private static String replaceIn(String text, String original, String optimized) {
        if (text == null) {
            return optimized;
        }
        if (original == null || original.isBlank() || !text.contains(original)) {
            return optimized;
        }
        int idx = text.indexOf(original);
        return text.substring(0, idx) + optimized + text.substring(idx + original.length());
    }

    private ResumeItem requireItem(Long resumeId, Long itemId) {
        requireOwned(resumeId);
        ResumeItem item = itemMapper.selectById(itemId);
        if (item == null || !resumeId.equals(item.getResumeId())) {
            throw new BizException("简历模块不存在");
        }
        return item;
    }

    private ResumeSkill requireSkill(Long resumeId, Long skillId) {
        requireOwned(resumeId);
        ResumeSkill skill = skillMapper.selectById(skillId);
        if (skill == null || !resumeId.equals(skill.getResumeId())) {
            throw new BizException("技能条目不存在");
        }
        return skill;
    }

    private void validateItemContent(String type, String content) {
        try {
            switch (type) {
                case ResumeItem.TYPE_EDU -> objectMapper.readValue(content, EducationItem.class);
                case ResumeItem.TYPE_WORK -> objectMapper.readValue(content, WorkItem.class);
                case ResumeItem.TYPE_PROJECT -> objectMapper.readValue(content, ProjectItem.class);
                default -> throw new BizException("未知模块类型");
            }
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException("模块内容 JSON 与类型不匹配: " + e.getMessage());
        }
    }

    private void persistItem(ResumeItem item, Object content) {
        ResumeItem patch = new ResumeItem();
        patch.setId(item.getId());
        patch.setContent(toJsonQuiet(content));
        itemMapper.updateById(patch);
    }

    private void insertItem(Long resumeId, String type, int sort, String content) {
        ResumeItem item = new ResumeItem();
        item.setResumeId(resumeId);
        item.setType(type);
        item.setSort(sort);
        item.setContent(content);
        itemMapper.insert(item);
    }

    private String toJsonQuiet(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new BizException("模块内容序列化失败");
        }
    }

    private static <T> List<T> orEmpty(List<T> list) {
        return list == null ? List.of() : list;
    }
}