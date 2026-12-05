package com.zhida.server.e2e;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.test.context.ActiveProfiles;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 端到端集成测试：一条真实的 HTTP 主线，跑在真实 MySQL + Redis 上（模型走 Mock）。
 *
 * <p>为什么要有它：之前的 125 个单元测试 + 9 条契约测试都验证不了"跨模块拼起来到底能不能用"——
 * 简历模块、投递模块、面试模块各自绿，串起来可能因为 DTO 字段名、状态机、事务边界对不上而断。
 *
 * <p>做法：独立库 {@code zhida_ai_e2e}（每次运行前 DROP 重建，Flyway 自动建表，DemoDataInitializer 自动造账号与职位），
 * Redis 用 15 号库并 flush，对象存储切成本地目录，避免碰到开发环境的任何数据。
 *
 * <p>注意：本机 MySQL/Redis 必须是起着的，所以默认**不**在 {@code mvn test} 里跑——
 * 用 {@code mvn test -De2e=true -Dtest=CandidateJourneyE2ETest} 显式开启（本地 verify 脚本传 -E2E 即可）。
 * 这样"没装中间件的机器/CI 纯单测阶段"不会因为环境缺失而红，但想验证时一条命令就能跑真链路。
 */
@EnabledIfSystemProperty(named = "e2e", matches = "true", disabledReason = "端到端测试需要本机 MySQL/Redis，用 -De2e=true 开启")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:mysql://127.0.0.1:3306/zhida_ai_e2e?createDatabaseIfNotExist=true"
                + "&useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true",
        "spring.datasource.username=root",
        "spring.datasource.password=123456",
        "spring.data.redis.host=127.0.0.1",
        "spring.data.redis.port=6379",
        "spring.data.redis.database=15",
        "zhida.storage.type=local",
        "zhida.storage.local-base-dir=./target/e2e-storage",
        "zhida.llm.mock=true",
        "zhida.retention.enabled=false",
        "zhida.task.stuck-scan-ms=3600000",
        "logging.level.com.zhida=warn"
})
@ActiveProfiles("local")
class CandidateJourneyE2ETest {

    static {
        // 未开启 e2e 时连类初始化都要绕开：否则普通的 mvn test 也会去 DROP 测试库（且没装 MySQL 的机器会直接炸）
        // 注意：静态初始化块里不能写 return（JLS 14.15 明令禁止），所以用"条件成立才调方法"的写法
        if ("true".equals(System.getProperty("e2e"))) {
            resetTestDatabase();
        }
    }

    /** 上下文启动前把测试库清空，保证每次运行是干净起点（Flyway 会自动重建表结构与演示数据）。 */
    private static void resetTestDatabase() {
        try (Connection conn = DriverManager.getConnection(
                "jdbc:mysql://127.0.0.1:3306/?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai",
                "root", "123456");
             Statement st = conn.createStatement()) {
            st.execute("DROP DATABASE IF EXISTS zhida_ai_e2e");
        } catch (Exception e) {
            throw new IllegalStateException("准备测试库失败（本机 MySQL 是否启动？）", e);
        }
    }

    @LocalServerPort
    int port;

    @Autowired
    TestRestTemplate rest;

    @Autowired
    ObjectMapper json;

    @Autowired
    StringRedisTemplate redis;

    @BeforeEach
    void cleanRedis() {
        redis.getConnectionFactory().getConnection().serverCommands().flushDb();
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    private HttpHeaders auth(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            headers.setBearerAuth(token);
        }
        return headers;
    }

    private JsonNode call(HttpMethod method, String path, String token, Object body) throws Exception {
        JsonNode node = rawCall(method, path, token, body);
        assertEquals(0, node.path("code").asInt(), () -> path + " 返回失败: " + node);
        return node.path("data");
    }

    /** 不校验 code 的调用，用于断言"失败路径"。 */
    private JsonNode rawCall(HttpMethod method, String path, String token, Object body) throws Exception {
        ResponseEntity<String> resp = rest.exchange(url(path), method,
                new HttpEntity<>(body == null ? null : json.writeValueAsString(body), auth(token)), String.class);
        assertNotNull(resp.getBody(), path + " 无响应体，HTTP " + resp.getStatusCode());
        return json.readTree(resp.getBody());
    }

    private String login(String username) throws Exception {
        JsonNode data = call(HttpMethod.POST, "/api/auth/login", null,
                Map.of("username", username, "password", "123456"));
        String token = data.path("token").asText();
        assertTrue(!token.isBlank(), username + " 登录未返回 token");
        return token;
    }

    @Test
    @DisplayName("候选人主线：登录 → 建简历 → 投递 → HR 可见 → 面试答题 → 出报告")
    void candidateJourney() throws Exception {
        String candidate = login("candidate");
        String hr = login("hr");

        // 1) 建简历
        long resumeId = call(HttpMethod.POST, "/api/candidate/resumes", candidate,
                Map.of("title", "E2E 简历",
                        "baseInfo", "{\"name\":\"张三\",\"phone\":\"13800138000\",\"email\":\"zhangsan@example.com\"}",
                        "summary", "五年 Java 后端，做过订单与交易系统")).asLong();
        assertTrue(resumeId > 0, "简历 id 异常");

        // 1b) 加一段工作经历：后面要验证"按公司名筛选"走的是生成列 org_name
        call(HttpMethod.POST, "/api/candidate/resumes/" + resumeId + "/items", candidate,
                Map.of("type", "WORK",
                        "content", "{\"company\":\"知达科技\",\"title\":\"Java工程师\","
                                + "\"startDate\":\"2020-07\",\"endDate\":\"\",\"highlights\":\"负责招聘系统\"}"));

        // 2) 取一个开放职位（演示数据里必有 Java后端工程师）
        JsonNode jobs = call(HttpMethod.GET, "/api/candidate/jobs?pageNum=1&pageSize=10", candidate, null);
        JsonNode records = jobs.path("records");
        assertTrue(records.size() > 0, "候选职位列表为空，演示数据未初始化？");
        long positionId = records.get(0).path("id").asLong();

        // 3) 投递
        JsonNode application = call(HttpMethod.POST, "/api/candidate/jobs/" + positionId + "/apply", candidate,
                Map.of("resumeId", resumeId));
        long applicationId = application.path("applicationId").asLong();
        assertTrue(applicationId > 0, "投递未返回申请 id");

        // 4) 重复投递必须被拦住（幂等保护，不是靠唯一索引报 500）
        JsonNode dup = rawCall(HttpMethod.POST, "/api/candidate/jobs/" + positionId + "/apply", candidate,
                Map.of("resumeId", resumeId));
        assertTrue(dup.path("code").asInt() != 0, "重复投递居然成功了");
        assertTrue(dup.path("message").asText().contains("已投递"), "重复投递提示不友好: " + dup.path("message").asText());

        // 5) HR 侧能看到这条投递
        JsonNode hrPage = call(HttpMethod.GET,
                "/api/hr/positions/" + positionId + "/applications?pageNum=1&pageSize=20", hr, null);
        boolean visible = false;
        for (JsonNode row : hrPage.path("records")) {
            if (row.path("id").asLong() == applicationId) {
                visible = true;
            }
        }
        assertTrue(visible, "HR 职位流水里看不到刚投递的申请");

        // 5b) 按公司前缀筛选：命中自己投的这份
        JsonNode hit = call(HttpMethod.GET, "/api/hr/positions/" + positionId
                + "/applications?pageNum=1&pageSize=20&org=知达", hr, null);
        boolean foundByOrg = false;
        for (JsonNode row : hit.path("records")) {
            if (row.path("id").asLong() == applicationId) {
                foundByOrg = true;
            }
        }
        assertTrue(foundByOrg, "按公司前缀筛选没命中，生成列 org_name 可能没值: " + hit);
        // 反例：不存在的前缀必须返回空页，而不是"忽略条件返回全部"
        JsonNode miss = call(HttpMethod.GET, "/api/hr/positions/" + positionId
                + "/applications?pageNum=1&pageSize=20&org=不存在的公司XYZ", hr, null);
        assertEquals(0, miss.path("total").asInt(), "不存在的公司前缀居然返回了数据: " + miss);

        // 6) 面试：建会话 → 答第一题 → 结束
        JsonNode session = call(HttpMethod.POST, "/api/candidate/interviews/sessions", candidate,
                Map.of("positionId", positionId));
        long sessionId = session.path("sessionId").asLong();
        int seq = session.path("seq").asInt();
        assertTrue(sessionId > 0 && !session.path("question").asText().isBlank(), "首题未返回");

        call(HttpMethod.POST, "/api/candidate/interviews/sessions/" + sessionId + "/answer", candidate,
                Map.of("answerText", "我用 Spring Boot 做过订单系统，QPS 峰值 3000，做了分库与本地缓存优化。", "seq", seq));

        // 7) 结束会话并等报告（异步生成，Mock 模型通常 1~2 秒）
        call(HttpMethod.POST, "/api/candidate/interviews/sessions/" + sessionId + "/finish", candidate, null);

        JsonNode detail = null;
        long deadline = System.currentTimeMillis() + 30_000;
        while (System.currentTimeMillis() < deadline) {
            detail = call(HttpMethod.GET, "/api/candidate/interviews/sessions/" + sessionId, candidate, null);
            if (detail != null && !detail.path("report").isMissingNode() && !detail.path("report").isNull()) {
                break;
            }
            Thread.sleep(1000);
        }
        assertNotNull(detail, "会话详情为空");
        JsonNode report = detail.path("report");
        assertTrue(!report.isMissingNode() && !report.isNull(), "30 秒内没有生成面试报告");
        assertTrue(report.path("totalScore").asDouble() > 0, "报告总分异常: " + report);

        // 7b) 维度分落成行：管理端能直接对维度做聚合（不再需要把 JSON 读回 Java）
        String admin = login("admin");
        JsonNode dimsAgg = call(HttpMethod.GET, "/api/admin/stats/interview-dims", admin, null);
        assertTrue(dimsAgg.size() >= 3, "维度聚合为空，interview_report_dim 没落库: " + dimsAgg);
        for (JsonNode d : dimsAgg) {
            assertTrue(!d.path("name").asText().isBlank(), "维度名缺失: " + d);
            assertTrue(d.path("avgScore").asDouble() > 0, "维度平均分异常: " + d);
            assertTrue(d.path("samples").asInt() >= 1, "维度样本数异常: " + d);
        }

        // 8) 报告可导出 PDF（含中文字体，属于最容易在容器里翻车的一环）
        ResponseEntity<byte[]> pdf = rest.exchange(
                url("/api/candidate/interviews/sessions/" + sessionId + "/report/export"),
                HttpMethod.GET, new HttpEntity<>(auth(candidate)), byte[].class);
        assertEquals(200, pdf.getStatusCode().value(), "报告导出 HTTP 状态异常");
        assertNotNull(pdf.getBody());
        assertTrue(pdf.getBody().length > 5000, "导出的 PDF 太小，可能没渲染出内容");
        assertEquals("%PDF", new String(pdf.getBody(), 0, 4), "导出内容不是 PDF");
    }
}
