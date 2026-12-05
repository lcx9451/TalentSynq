package com.zhida.job.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.zhida.common.exception.BizException;
import com.zhida.job.entity.JobApplication;
import com.zhida.job.entity.JobPosition;
import com.zhida.job.filter.FilterResult;
import com.zhida.job.filter.HardRules;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;

/** 职位域请求/响应对象。 */
public final class JobDtos {

    private JobDtos() {
    }

    private static final DateTimeFormatter DTF = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final com.fasterxml.jackson.databind.ObjectMapper MAPPER = new com.fasterxml.jackson.databind.ObjectMapper();

    /** 职位硬性过滤规则请求侧封装（与 HardRules JSON 对应）。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record HardRulesReq(String minEducation, Integer minYears,
                               List<String> mustSkills, List<String> plusSkills) {

        public String toJson() {
            try {
                return MAPPER.writeValueAsString(this);
            } catch (Exception e) {
                throw new BizException("hardRules 序列化失败: " + e.getMessage());
            }
        }
    }

    // ==================== 职位 ====================

    public record PositionCreateReq(
            @NotBlank(message = "职位名称不能为空") @Size(max = 128, message = "职位名称最长128字") String name,
            @Size(max = 64, message = "部门最长64字") String dept,
            String jdDesc,
            @Size(max = 64, message = "薪资范围最长64字") String salaryRange,
            @Size(max = 128, message = "工作地点最长128字") String location,
            String status,
            HardRulesReq hardRules) {
    }

    /** 更新职位：全部字段可选，null 表示不更新。 */
    public record PositionUpdateReq(
            @Size(max = 128, message = "职位名称最长128字") String name,
            String dept,
            String jdDesc,
            String salaryRange,
            String location,
            String status,
            HardRulesReq hardRules) {

        public void applyTo(JobPosition position) {
            if (name != null) {
                if (name.isBlank()) {
                    throw new BizException("职位名称不能为空");
                }
                position.setName(name);
            }
            if (dept != null) position.setDept(dept);
            if (jdDesc != null) position.setJdDesc(jdDesc);
            if (salaryRange != null) position.setSalaryRange(salaryRange);
            if (location != null) position.setLocation(location);
            if (status != null) {
                if (!JobPosition.STATUS_OPEN.equals(status) && !JobPosition.STATUS_CLOSED.equals(status)) {
                    throw new BizException("状态仅支持 OPEN/CLOSED");
                }
                position.setStatus(status);
            }
            if (hardRules != null) {
                position.setHardRules(hardRules.toJson());
            }
        }
    }

    /** 职位列表/详情 VO（hardRules 为结构化规则）。 */
    public record PositionVO(Long id, Long hrId, String name, String dept, String jdDesc,
                             String salaryRange, String location, String status,
                             HardRules hardRules, String createTime) {

        public static PositionVO of(JobPosition p) {
            return new PositionVO(p.getId(), p.getHrId(), p.getName(), p.getDept(), p.getJdDesc(),
                    p.getSalaryRange(), p.getLocation(), p.getStatus(),
                    HardRules.parse(p.getHardRules()),
                    p.getCreateTime() == null ? null : DTF.format(p.getCreateTime()));
        }
    }

    /** HR 更新投递状态请求。 */
    public record ApplicationStatusReq(String status, String hrRemark) {

        private static final Set<String> ALLOWED =
                Set.of(JobApplication.STATUS_PASS, JobApplication.STATUS_REJECT, JobApplication.STATUS_INTERVIEW);

        public void validate() {
            if (status == null || !ALLOWED.contains(status)) {
                throw new BizException("状态仅支持 PASS/REJECT/INTERVIEW");
            }
        }
    }

    /** 批量 AI 评语请求。 */
    public record AiCommentBatchReq(List<Long> applicationIds) {
    }

    /** 单份 AI 评语响应。 */
    public record AiCommentResp(Long applicationId, String aiComment) {
    }

    // ==================== 求职者 ====================

    public record ApplyReq(@NotNull(message = "简历不能为空") Long resumeId) {
    }

    /** 求职者职位浏览 VO（面向 CANDIDATE 的公开字段）。 */
    public record CandidateJobVO(Long id, String name, String dept, String jdDesc,
                                 String salaryRange, String location, String status, String createTime) {

        public static CandidateJobVO of(JobPosition p) {
            return new CandidateJobVO(p.getId(), p.getName(), p.getDept(), p.getJdDesc(),
                    p.getSalaryRange(), p.getLocation(), p.getStatus(),
                    p.getCreateTime() == null ? null : DTF.format(p.getCreateTime()));
        }
    }

    /** 我的投递列表项。 */
    public record MyApplicationVO(Long applicationId, Long positionId, String positionName,
                                  String dept, String salaryRange, String location,
                                  String status, String source, String filterResult,
                                  String aiComment, String hrRemark, String createTime) {

        public static MyApplicationVO of(JobApplication a, JobPosition p) {
            return new MyApplicationVO(a.getId(), a.getPositionId(),
                    p == null ? null : p.getName(),
                    p == null ? null : p.getDept(),
                    p == null ? null : p.getSalaryRange(),
                    p == null ? null : p.getLocation(),
                    a.getStatus(), a.getSource(), a.getFilterResult(), a.getAiComment(), a.getHrRemark(),
                    a.getCreateTime() == null ? null : DTF.format(a.getCreateTime()));
        }
    }

    /** HR 批量上传响应：application id 列表 + taskId 供轮询。 */
    public record UploadResp(List<Long> applicationIds, Long taskId) {
    }

    // ==================== 筛选池 ====================

    /** 简历摘要（筛选池列表行内展示）。 */
    public record ResumeDigest(String name, String intendedPosition, String highestDegree,
                               Integer yearsTotal, List<String> skills) {
    }

    /** 硬过滤明细（filter_result JSON 结构化）。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FilterResultVO(String verdict, Boolean eduPass, Boolean yearsPass, Integer yearsTotal,
                                 List<String> mustHits, List<String> mustMiss, List<String> plusHits,
                                 Double hitRate) {

        public static FilterResultVO parse(String json) {
            if (json == null || json.isBlank()) {
                return null;
            }
            try {
                return MAPPER.readValue(json, FilterResultVO.class);
            } catch (Exception e) {
                return null;
            }
        }
    }

    /** 筛选池列表项。 */
    public record ApplicationListVO(Long id, Long positionId, Long resumeId, Long candidateId,
                                    String source, String status, String createTime,
                                    FilterResultVO filterResult, String aiComment, String hrRemark,
                                    ResumeDigest resumeDigest) {
    }

    /** 投递详情（含完整结构化简历）。 */
    public record ApplicationDetailVO(Long id, Long positionId, Long resumeId, Long candidateId,
                                      String source, String status, String hrRemark,
                                      FilterResultVO filterResult, String aiComment,
                                      Object resume, String createTime) {
    }

    /**
     * JD 解析结果：从职位描述里抽出的硬性筛选规则 + 职责要点。
     * 只做"预览"，是否写回 hard_rules 由 HR 在页面上确认——模型抽错一条会导致整批候选人被误筛。
     */
    public record JdParseResp(String minEducation, Integer minYears,
                              List<String> mustSkills, List<String> plusSkills,
                              List<String> responsibilities, String note) {
    }

    /** 序列化 FilterResult 为 filter_result JSON。 */
    public static String writeJson(FilterResult result) {
        try {
            return MAPPER.writeValueAsString(result);
        } catch (Exception e) {
            throw new BizException("过滤结果序列化失败");
        }
    }
}
