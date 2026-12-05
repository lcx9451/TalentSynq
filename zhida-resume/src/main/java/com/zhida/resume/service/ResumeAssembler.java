package com.zhida.resume.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhida.common.exception.BizException;
import com.zhida.framework.text.PiiMasker;
import com.zhida.resume.dto.ResumeDtos.BaseInfo;
import com.zhida.resume.dto.ResumeDtos.DetailVO;
import com.zhida.resume.dto.ResumeDtos.EducationItem;
import com.zhida.resume.dto.ResumeDtos.ItemVO;
import com.zhida.resume.dto.ResumeDtos.ParseResult;
import com.zhida.resume.dto.ResumeDtos.ProjectItem;
import com.zhida.resume.dto.ResumeDtos.SkillVO;
import com.zhida.resume.dto.ResumeDtos.WorkItem;
import com.zhida.resume.entity.Resume;
import com.zhida.resume.entity.ResumeItem;
import com.zhida.resume.entity.ResumeSkill;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * 简历结构化组装器：
 * - 详情组装（实体 → DetailVO，content 反序列化为具体 record）
 * - 结构化视图构建（供 LLM 提示词、PDF 渲染、快照共用）
 */
@Component
@RequiredArgsConstructor
public class ResumeAssembler {

    /** 结构化简历视图（快照 JSON / LLM 文本 / PDF 渲染的统一中间结构）。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record StructuredView(BaseInfo baseInfo, String summary,
                                 List<EducationItem> educations,
                                 List<WorkItem> works,
                                 List<ProjectItem> projects,
                                 List<SkillVO> skills) {
    }

    private static final DateTimeFormatter DTF = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final ObjectMapper objectMapper;

    /** 实体集合 → 详情 VO（item.content 按类型反序列化为具体结构）。 */
    public DetailVO toDetail(Resume resume, List<ResumeItem> items,
                             List<ResumeSkill> skills, List<String> types) {
        List<ItemVO> itemVos = new ArrayList<>();
        for (ResumeItem item : items) {
            if (types != null && !types.isEmpty() && !types.contains(item.getType())) {
                continue;
            }
            itemVos.add(new ItemVO(item.getId(), item.getType(), item.getSort(), readContent(item)));
        }
        List<SkillVO> skillVos = skills.stream()
                .map(s -> new SkillVO(s.getId(), s.getName(), s.getLevel()))
                .toList();
        return new DetailVO(resume.getId(), resume.getUserId(), resume.getTitle(),
                BaseInfo.fromJson(resume.getBaseInfo()), resume.getSummary(),
                resume.getStatus(), resume.getFileObjectKey(),
                resume.getCreateTime() == null ? null : DTF.format(resume.getCreateTime()),
                resume.getUpdateTime() == null ? null : DTF.format(resume.getUpdateTime()),
                itemVos, skillVos);
    }

    /** 按 item.type 把 content JSON 读成具体 record（未知类型回退为 Map）。 */
    public Object readContent(ResumeItem item) {
        String json = item.getContent();
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return switch (item.getType()) {
                case ResumeItem.TYPE_EDU -> objectMapper.readValue(json, EducationItem.class);
                case ResumeItem.TYPE_WORK -> objectMapper.readValue(json, WorkItem.class);
                case ResumeItem.TYPE_PROJECT -> objectMapper.readValue(json, ProjectItem.class);
                default -> objectMapper.readValue(json, Object.class);
            };
        } catch (Exception e) {
            throw new BizException("简历模块内容解析失败: " + e.getMessage());
        }
    }

    /** 整份简历 → 结构化视图（模块按 sort 升序）。 */
    public StructuredView toView(Resume resume, List<ResumeItem> items, List<ResumeSkill> skills) {
        List<EducationItem> educations = new ArrayList<>();
        List<WorkItem> works = new ArrayList<>();
        List<ProjectItem> projects = new ArrayList<>();
        for (ResumeItem item : items) {
            try {
                switch (item.getType()) {
                    case ResumeItem.TYPE_EDU ->
                            educations.add(objectMapper.readValue(item.getContent(), EducationItem.class));
                    case ResumeItem.TYPE_WORK ->
                            works.add(objectMapper.readValue(item.getContent(), WorkItem.class));
                    case ResumeItem.TYPE_PROJECT ->
                            projects.add(objectMapper.readValue(item.getContent(), ProjectItem.class));
                    default -> { /* 未知类型忽略 */ }
                }
            } catch (Exception e) {
                throw new BizException("简历模块内容解析失败: " + e.getMessage());
            }
        }
        List<SkillVO> skillVos = skills.stream()
                .map(s -> new SkillVO(s.getId(), s.getName(), s.getLevel()))
                .toList();
        return new StructuredView(BaseInfo.fromJson(resume.getBaseInfo()), resume.getSummary(),
                educations, works, projects, skillVos);
    }

    /** 结构化视图 → 快照 JSON 字符串。 */
    public String writeView(StructuredView view) {
        try {
            return objectMapper.writeValueAsString(view);
        } catch (Exception e) {
            throw new BizException("简历快照序列化失败: " + e.getMessage());
        }
    }

    /** 快照 JSON → 结构化视图（回退时使用）。 */
    public StructuredView readView(String json) {
        try {
            return objectMapper.readValue(json, StructuredView.class);
        } catch (Exception e) {
            throw new BizException("简历快照解析失败: " + e.getMessage());
        }
    }

    /** 结构化视图 → 紧凑纯文本（用于 LLM 提示词）。 */
    public String toPlainText(StructuredView view) {
        StringBuilder sb = new StringBuilder();
        BaseInfo base = view.baseInfo() == null ? BaseInfo.empty() : view.baseInfo();
        sb.append("【基本信息】");
        if (notBlank(base.name())) {
            sb.append("姓名: ").append(base.name());
        }
        if (notBlank(base.phone())) {
            sb.append(" | 电话: ").append(base.phone());
        }
        if (notBlank(base.email())) {
            sb.append(" | 邮箱: ").append(base.email());
        }
        if (notBlank(base.intendedPosition())) {
            sb.append(" | 求职意向: ").append(base.intendedPosition());
        }
        sb.append('\n');
        if (notBlank(view.summary())) {
            sb.append("【个人优势】\n").append(view.summary().trim()).append('\n');
        }
        if (!view.educations().isEmpty()) {
            sb.append("【教育经历】\n");
            for (EducationItem e : view.educations()) {
                sb.append("- ").append(safe(e.school())).append(" / ").append(safe(e.major()))
                        .append(" / ").append(safe(e.degree()))
                        .append(" (").append(safe(e.startDate())).append(" ~ ").append(safe(e.endDate())).append(")\n");
            }
        }
        if (!view.works().isEmpty()) {
            sb.append("【工作经历】\n");
            for (WorkItem w : view.works()) {
                sb.append("- ").append(safe(w.company())).append(" | ").append(safe(w.title()))
                        .append(" (").append(safe(w.startDate())).append(" ~ ").append(safe(w.endDate())).append(")\n");
                if (notBlank(w.highlights())) {
                    sb.append("  主要业绩: ").append(w.highlights().trim()).append('\n');
                }
            }
        }
        if (!view.projects().isEmpty()) {
            sb.append("【项目经历】\n");
            for (ProjectItem p : view.projects()) {
                sb.append("- ").append(safe(p.name())).append(" | 角色: ").append(safe(p.role()))
                        .append(" (").append(safe(p.startDate())).append(" ~ ").append(safe(p.endDate())).append(")\n");
                if (notBlank(p.highlights())) {
                    sb.append("  项目业绩: ").append(p.highlights().trim()).append('\n');
                }
            }
        }
        if (!view.skills().isEmpty()) {
            sb.append("【技能清单】");
            sb.append(view.skills().stream()
                    .map(s -> safe(s.name()) + (notBlank(s.level()) ? "(" + s.level() + ")" : ""))
                    .reduce((a, b) -> a + "、 " + b)
                    .orElse(""));
            sb.append('\n');
        }
        // 该文本只用于拼 LLM 提示词：外发前统一脱敏手机号/邮箱/身份证号（保形打码）
        return PiiMasker.mask(sb.toString());
    }

    /** 解析结果 → 结构化视图（Mock 样例对齐）。 */
    public StructuredView fromParse(ParseResult parse) {
        if (parse == null) {
            return new StructuredView(BaseInfo.empty(), null, List.of(), List.of(), List.of(), List.of());
        }
        List<EducationItem> educations = parse.educations() == null ? List.of() : parse.educations().stream()
                .map(e -> new EducationItem(e.school(), e.major(), e.degree(), e.startDate(), e.endDate()))
                .toList();
        List<WorkItem> works = parse.works() == null ? List.of() : parse.works().stream()
                .map(w -> new WorkItem(w.company(), w.title(), w.startDate(), w.endDate(), w.highlights()))
                .toList();
        List<ProjectItem> projects = parse.projects() == null ? List.of() : parse.projects().stream()
                .map(p -> new ProjectItem(p.name(), p.role(), p.startDate(), p.endDate(), p.highlights()))
                .toList();
        List<SkillVO> skills = parse.skills() == null ? List.of() : parse.skills().stream()
                .map(s -> new SkillVO(null, s.name(), s.level()))
                .toList();
        return new StructuredView(
                new BaseInfo(parse.name(), parse.phone(), parse.email(), parse.intendedPosition()),
                parse.summary(), educations, works, projects, skills);
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
