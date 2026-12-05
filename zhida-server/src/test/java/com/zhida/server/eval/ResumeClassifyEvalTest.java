package com.zhida.server.eval;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhida.framework.llm.ChatMessage;
import com.zhida.framework.llm.LlmClient;
import com.zhida.framework.llm.LlmJsonUtil;
import com.zhida.framework.llm.LlmRequest;
import com.zhida.framework.llm.LlmSchemas;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 岗位分类准确率评测（可选跑，默认跳过）：
 * <pre>mvn -o test -pl zhida-server -Deval=true -Dtest=ResumeClassifyEvalTest</pre>
 *
 * <p>标注集：公开数据集 UpdatedResumeDataSet（962 份、25 类，人工标注岗位类别），
 * 固定种子 42 从中抽 6 类 × 10 份 = 60 份，落在 docs/bench/annotation-set.jsonl。
 * 评测的是"模型能否只凭简历内容判对岗位"，用真实 LLM 与项目同一套治理链路，结果写 docs/bench/classification-eval.md。
 */
@SpringBootTest
@EnabledIfSystemProperty(named = "eval", matches = "true")
class ResumeClassifyEvalTest {

    private static final List<String> CATEGORIES = List.of(
            "Java Developer", "Python Developer", "DevOps Engineer", "Data Science", "Testing", "Database");

    private static final String SYSTEM_PROMPT = """
            你是资深招聘专家。下面是一份候选人简历（英文），请判断它最匹配哪个岗位类别。
            候选类别（必须从中选一个，输出原样英文）：
            Java Developer / Python Developer / DevOps Engineer / Data Science / Testing / Database
            只输出一个 JSON 对象：{"category":"候选类别之一","confidence":0.0 到 1.0 的数字,"reason":"一句话依据"}
            不要输出候选类别之外的答案，不要输出解释文字或代码块围栏。""";

    @Autowired
    private LlmClient llmClient;

    private final ObjectMapper mapper = new ObjectMapper();

    public record ClassifyResp(String category, Double confidence, String reason) {
    }

    @Test
    void classifyAccuracy() throws Exception {
        Path file = Path.of("..", "docs", "bench", "annotation-set.jsonl");
        assertThat(Files.exists(file)).as("标注集不存在: " + file.toAbsolutePath()).isTrue();

        List<JsonNode> samples = new ArrayList<>();
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            if (!line.isBlank()) {
                samples.add(mapper.readTree(line));
            }
        }
        assertThat(samples).hasSize(60);

        int hit = 0;
        List<String> detailRows = new ArrayList<>();
        Map<String, Map<String, Integer>> confusion = new LinkedHashMap<>();
        long start = System.currentTimeMillis();

        for (JsonNode s : samples) {
            String label = s.get("label").asText();
            String text = sanitize(s.get("text").asText());
            String predicted = "ERROR";
            String reason = "";
            try {
                String raw = llmClient.chat(LlmRequest.json("RESUME_CLASSIFY",
                        List.of(ChatMessage.system(SYSTEM_PROMPT),
                                ChatMessage.user("【简历内容】\n" + text)),
                        "eval:classify:" + s.get("id").asInt(),
                        LlmSchemas.json(ClassifyResp.class))).content();
                ClassifyResp resp = LlmJsonUtil.parse(raw, ClassifyResp.class);
                predicted = normalize(resp.category());
                reason = resp.reason() == null ? "" : resp.reason().replace("|", "/");
            } catch (Exception e) {
                reason = "调用失败: " + e.getMessage();
            }
            boolean ok = label.equals(predicted);
            if (ok) {
                hit++;
            }
            confusion.computeIfAbsent(label, k -> new LinkedHashMap<>())
                    .merge(predicted, 1, Integer::sum);
            detailRows.add("| " + s.get("id").asInt() + " | " + label + " | " + predicted + " | "
                    + (ok ? "✅" : "❌") + " | " + reason + " |");
        }

        int n = samples.size();
        double accuracy = hit * 100.0 / n;
        long cost = System.currentTimeMillis() - start;

        StringBuilder md = new StringBuilder();
        md.append("# 岗位分类准确率评测（真实 LLM）\n\n");
        md.append("- 样本：公开数据集 UpdatedResumeDataSet 抽 6 类 × 10 份 = ").append(n)
                .append(" 份（固定种子 42，样本见 annotation-set.jsonl）\n");
        md.append("- 模型：项目当前默认引擎与模型（`ai_call_log` 的 `RESUME_CLASSIFY` 场景可逐条对账）\n");
        md.append("- 判分：模型输出的岗位类别与数据集人工标注完全一致记 1 分，否则 0 分\n");
        md.append("- 耗时：").append(cost / 1000.0).append(" 秒（串行 ").append(n).append(" 次调用）\n\n");
        md.append("**Top-1 准确率：").append(hit).append("/").append(n)
                .append(" = ").append(String.format("%.1f%%", accuracy)).append("**\n\n");
        md.append("| 标注类别 | 命中 | 明细 |\n|---|---|---|\n");
        for (var e : confusion.entrySet()) {
            int total = e.getValue().values().stream().mapToInt(Integer::intValue).sum();
            int correct = e.getValue().getOrDefault(e.getKey(), 0);
            md.append("| ").append(e.getKey()).append(" | ").append(correct).append("/").append(total)
                    .append(" | ").append(e.getValue()).append(" |\n");
        }
        md.append("\n| # | 标注 | 预测 | 结果 | 依据 |\n|---|---|---|---|---|\n");
        detailRows.forEach(r -> md.append(r).append('\n'));

        Files.writeString(Path.of("..", "docs", "bench", "classification-eval.md"),
                md.toString(), StandardCharsets.UTF_8);
        System.out.println("[EVAL] accuracy=" + hit + "/" + n + " (" + String.format("%.1f%%", accuracy) + ")");
        // 同一配置多跑几次取波动，单次数字不足以说明稳定
        Files.writeString(Path.of("..", "docs", "bench", "_eval-runs.txt"),
                java.time.LocalDateTime.now() + "  " + hit + "/" + n + "  " + String.format("%.1f%%", accuracy) + System.lineSeparator(),
                StandardCharsets.UTF_8,
                java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
    }

    /**
     * 去岗位名泄漏：数据集里的简历常自述"Java Developer"这类求职意向，直接测等于开卷。
     * 正式指标在隐去类别名后的文本上算，测的是"从技能与经历推断岗位"的能力。
     */
    private static String sanitize(String text) {
        String out = text;
        for (String c : CATEGORIES) {
            out = out.replaceAll("(?i)" + java.util.regex.Pattern.quote(c), "[岗位名已隐去]");
        }
        return out;
    }

    private static String normalize(String raw) {
        if (raw == null) {
            return "ERROR";
        }
        for (String c : CATEGORIES) {
            if (c.equalsIgnoreCase(raw.trim())) {
                return c;
            }
        }
        return raw.trim();
    }
}
