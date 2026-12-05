package com.zhida.interview.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhida.interview.entity.ResumeItemRefRow;
import com.zhida.interview.entity.ResumeRefRow;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 把一份简历裁成能塞进面试官 prompt 的摘要。
 *
 * <p>为什么要裁：完整简历（含全部项目的高亮、技能、教育）在真实简历上能到 2000+ 字，
 * 而面试每轮都要带一份，5 轮就是 5 份。这里按"摘要 300 字 + 最近 3 段经历各 220 字 +
 * 技能 15 个 + 总长 900 字"截断——刚好够模型判断"该问哪个项目、该验证哪条技术栈"。
 *
 * <p>全部是纯函数（输入行数据、输出文本），方便单测：截断、排序、坏 JSON 容错都不依赖数据库。
 */
final class ResumeContextAssembler {

    /** 自我描述上限（字符，非 token）。 */
    static final int SUMMARY_LIMIT = 300;
    /** 单段经历亮点上限。 */
    static final int ITEM_LIMIT = 220;
    /** 最多带几段经历（工作 + 项目混排，按结束时间倒序）。 */
    static final int MAX_ITEMS = 3;
    /** 最多带几个技能。 */
    static final int MAX_SKILLS = 15;
    /** 整段摘要的总长上限，防止简历特别长时把 prompt 撑爆。 */
    static final int TOTAL_LIMIT = 900;

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final List<String> PREFERRED_TYPES = List.of("WORK", "PROJECT", "EDU");

    private ResumeContextAssembler() {
    }

    /** 组装摘要；简历不存在或完全为空时返回 null（调用方据此跳过注入）。 */
    static String assemble(ResumeRefRow resume, List<ResumeItemRefRow> items, List<String> skills) {
        if (resume == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder(1024);
        JsonNode base = parse(resume.getBaseInfo());
        String name = base.path("name").asText("");
        String target = base.path("intendedPosition").asText("");
        String title = StringUtils.hasText(resume.getTitle()) ? resume.getTitle() : "未命名简历";
        sb.append("【候选人简历｜").append(title).append("】\n");
        if (StringUtils.hasText(name) || StringUtils.hasText(target)) {
            sb.append("姓名/目标岗位：")
                    .append(StringUtils.hasText(name) ? name : "未填写")
                    .append(" / ")
                    .append(StringUtils.hasText(target) ? target : "未填写")
                    .append('\n');
        }
        if (StringUtils.hasText(resume.getSummary())) {
            sb.append("自我描述：").append(trim(resume.getSummary(), SUMMARY_LIMIT)).append('\n');
        }

        List<ItemView> views = new ArrayList<>();
        if (items != null) {
            for (int i = 0; i < items.size(); i++) {
                ResumeItemRefRow item = items.get(i);
                if (item == null || !PREFERRED_TYPES.contains(item.getType())) {
                    continue;
                }
                ItemView view = toView(item, i);
                if (view != null) {
                    views.add(view);
                }
            }
        }
        List<ItemView> top = views.stream()
                .sorted(Comparator.comparing(ResumeContextAssembler::comparePeriod).reversed()
                        .thenComparingInt(ItemView::index))
                .limit(MAX_ITEMS)
                .toList();
        if (!top.isEmpty()) {
            sb.append("主要经历（按时间倒序）：\n");
            for (ItemView view : top) {
                sb.append(view.line()).append('\n');
            }
        }

        if (skills != null) {
            List<String> cleaned = skills.stream().filter(StringUtils::hasText).distinct()
                    .limit(MAX_SKILLS).toList();
            if (!cleaned.isEmpty()) {
                sb.append("技能：").append(String.join("、", cleaned)).append('\n');
            }
        }
        if (views.isEmpty() && !StringUtils.hasText(resume.getSummary())) {
            return null;
        }
        String text = sb.toString().strip();
        return text.length() > TOTAL_LIMIT ? trim(text, TOTAL_LIMIT) : text;
    }

    private static ItemView toView(ResumeItemRefRow item, int index) {
        JsonNode content = parse(item.getContent());
        String name = firstText(content, "name", "company", "school");
        if (!StringUtils.hasText(name)) {
            name = item.getOrgName();
        }
        String role = firstText(content, "title", "role", "degree");
        if (!StringUtils.hasText(role)) {
            role = item.getRoleName();
        }
        String period = period(content);
        String detail = firstText(content, "highlights", "description", "major");
        if (!StringUtils.hasText(name) && !StringUtils.hasText(detail)) {
            return null;
        }
        StringBuilder line = new StringBuilder("- ");
        line.append(StringUtils.hasText(name) ? name : "未命名经历");
        if (StringUtils.hasText(role)) {
            line.append('｜').append(role);
        }
        if (StringUtils.hasText(period)) {
            line.append('｜').append(period);
        }
        if (StringUtils.hasText(detail)) {
            line.append('：').append(trim(detail, ITEM_LIMIT));
        }
        return new ItemView(content.path("endDate").asText(""), line.toString(), index);
    }

    private static String period(JsonNode content) {
        String start = content.path("startDate").asText("");
        String end = content.path("endDate").asText("");
        if (!StringUtils.hasText(start) && !StringUtils.hasText(end)) {
            return "";
        }
        return (StringUtils.hasText(start) ? start : "?") + "~" + (StringUtils.hasText(end) ? end : "至今");
    }

    private static String firstText(JsonNode node, String... fields) {
        for (String field : fields) {
            String value = node.path(field).asText("");
            if (StringUtils.hasText(value)) {
                return value.strip();
            }
        }
        return "";
    }

    /** "至今" / 空串 / "yyyy-MM" 统一成可比较的字符串：至今最大，空最小。 */
    private static String comparePeriod(ItemView view) {
        String end = view.endDate();
        if (!StringUtils.hasText(end)) {
            return "";
        }
        if (end.contains("今") || end.equalsIgnoreCase("present")) {
            return "9999-99";
        }
        return end;
    }

    /** 从 base_info 读目标岗位，用来兜底面试方向（只选了简历、没选方向时）。 */
    static String intendedPosition(String baseInfo) {
        String value = parse(baseInfo).path("intendedPosition").asText("");
        return StringUtils.hasText(value) ? value.strip() : "";
    }

    static String trim(String text, int limit) {
        if (text == null) {
            return "";
        }
        String cleaned = text.replaceAll("\\s+", " ").strip();
        if (cleaned.length() <= limit) {
            return cleaned;
        }
        return cleaned.substring(0, Math.max(0, limit - 1)) + "…";
    }

    private static JsonNode parse(String json) {
        if (!StringUtils.hasText(json)) {
            return MAPPER.createObjectNode();
        }
        try {
            JsonNode node = MAPPER.readTree(json);
            return node == null || node.isNull() ? MAPPER.createObjectNode() : node;
        } catch (Exception e) {
            // 简历内容是历史脏数据时不阻断面试：当作空字段处理
            return MAPPER.createObjectNode();
        }
    }

    private record ItemView(String endDate, String line, int index) {
    }
}
