package com.zhida.resume.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhida.common.exception.BizException;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

/** 简历域请求/响应对象。 */
public final class ResumeDtos {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ResumeDtos() {
    }

    /** 简历基本信息（resume.base_info JSON 的结构化封装）。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record BaseInfo(String name, String phone, String email, String intendedPosition) {

        public static BaseInfo empty() {
            return new BaseInfo(null, null, null, null);
        }

        public static BaseInfo fromJson(String json) {
            if (json == null || json.isBlank()) {
                return empty();
            }
            try {
                return MAPPER.readValue(json, BaseInfo.class);
            } catch (Exception e) {
                throw new BizException("baseInfo JSON 解析失败: " + e.getMessage());
            }
        }

        public String toJson() {
            try {
                return MAPPER.writeValueAsString(this);
            } catch (Exception e) {
                throw new BizException("baseInfo JSON 序列化失败: " + e.getMessage());
            }
        }

        /** 是否为空对象（解析失败兜底时用）。 */
        public boolean isEmpty() {
            return name == null && phone == null && email == null && intendedPosition == null;
        }
    }

    // ---------- 教育经历 ----------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EducationItem(String school, String major, String degree,
                                String startDate, String endDate) {
    }

    // ---------- 工作经历 ----------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record WorkItem(String company, String title, String startDate, String endDate,
                           String highlights) {
    }

    // ---------- 项目经历 ----------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ProjectItem(String name, String role, String startDate, String endDate,
                              String highlights) {
    }

    // ---------- 简历 CRUD ----------

    public record CreateReq(
            @NotBlank(message = "简历标题不能为空") @Size(max = 128, message = "标题最长128字") String title,
            String baseInfo,
            String summary) {
    }

    /** 更新标题/基本信息/个人优势，字段可选（null 表示不更新）。 */
    public record UpdateReq(String title, String baseInfo, String summary) {
    }

    /** 简历列表项。 */
    public record SummaryVO(Long id, String title, String status, String fileObjectKey,
                            String updateTime) {
    }

    /** 子模块条目 VO：content 为结构化对象。 */
    public record ItemVO(Long id, String type, Integer sort, Object content) {
    }

    /** 技能条目 VO。 */
    public record SkillVO(Long id, String name, String level) {
    }

    /** 快照 VO。 */
    public record SnapshotVO(Long id, String reason, String content, String createTime) {
    }

    /** 简历详情（含子模块与技能）。 */
    public record DetailVO(Long id, Long userId, String title, BaseInfo baseInfo, String summary,
                           String status, String fileObjectKey, String createTime, String updateTime,
                           List<ItemVO> items, List<SkillVO> skills) {
    }

    // ---------- 子模块（EDU/WORK/PROJECT） ----------

    /** 新增子模块：type=EDU 时 content 为 EducationItem JSON，WORK=WorkItem，PROJECT=ProjectItem。 */
    public record ItemCreateReq(@NotBlank(message = "模块类型不能为空") String type,
                                @NotBlank(message = "模块内容不能为空") String content) {
    }

    /** 更新子模块内容（整体替换，仍需与 type 匹配）。 */
    public record ItemUpdateReq(@NotBlank(message = "模块内容不能为空") String content) {
    }

    public record ItemSortReq(@jakarta.validation.constraints.NotNull(message = "排序值不能为空") Integer sort) {
    }

    // ---------- 技能 ----------

    public record SkillReq(@NotBlank(message = "技能名不能为空") @Size(max = 64, message = "技能名最长64字") String name,
                           @Size(max = 20, message = "等级最长20字") String level) {
    }

    // ---------- AI 优化 ----------

    public record OptimizeReq(List<String> focusModules) {
    }

    /** 一条优化建议。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SuggestionDTO(String module, String original, String optimized, String reason) {
    }

    /** 优化建议列表响应（即时返回，不落库）。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record OptimizeResp(List<SuggestionDTO> suggestions) {
    }

    // ---------- 采纳建议 ----------

    public record ApplyReq(@NotBlank(message = "模块不能为空") String module,
                           String original,
                           @NotBlank(message = "优化内容不能为空") String optimized) {
    }

    /** 采纳结果：null 表示未匹配到 original（未改动）。 */
    public record ApplyResp(boolean applied, DetailVO resume) {
    }

    // ---------- AI 评分 ----------

    /** 评分维度。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DimensionDTO(String name, Integer score, String comment) {
    }

    /** 评分响应。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ScoreResp(Integer total, List<DimensionDTO> dimensions,
                            List<String> problems, List<String> suggestions) {
    }

    // ---------- 上传解析 ----------

    /** 上传响应：创建的简历 + 异步解析任务 id，前端轮询 /api/common/tasks/{taskId}。 */
    public record UploadResp(Long resumeId, Long taskId) {
    }

    // ---------- LLM 结构化输出 ----------

    /** RESUME_PARSE 的 LLM 输出结构（与 MockLlmClient 样例一致）。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ParseResult(String name, String phone, String email, String intendedPosition,
                              String summary, List<SkillDTO> skills,
                              List<ParseEducation> educations, List<ParseWork> works,
                              List<ParseProject> projects) {

        @JsonIgnoreProperties(ignoreUnknown = true)
        public record SkillDTO(String name, String level) {
        }

        @JsonIgnoreProperties(ignoreUnknown = true)
        public record ParseEducation(String school, String major, String degree,
                                     String startDate, String endDate) {
        }

        @JsonIgnoreProperties(ignoreUnknown = true)
        public record ParseWork(String company, String title, String startDate, String endDate,
                                String highlights) {
        }

        @JsonIgnoreProperties(ignoreUnknown = true)
        public record ParseProject(String name, String role, String startDate, String endDate,
                                   String highlights) {
        }
    }
}