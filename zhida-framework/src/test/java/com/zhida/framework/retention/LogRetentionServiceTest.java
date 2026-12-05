package com.zhida.framework.retention;

import com.zhida.framework.audit.entity.AuditLog;
import com.zhida.framework.audit.mapper.AuditLogMapper;
import com.zhida.framework.llm.entity.AiCallLog;
import com.zhida.framework.llm.mapper.AiCallLogMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 日志归档：先落文件再删行，且绝不能误删保留期内的数据。 */
class LogRetentionServiceTest {

    private final AiCallLogMapper aiMapper = mock(AiCallLogMapper.class);
    private final AuditLogMapper auditMapper = mock(AuditLogMapper.class);

    @TempDir
    Path tempDir;

    private LogRetentionService service;

    @BeforeEach
    void setUp() {
        service = new LogRetentionService(aiMapper, auditMapper);
        ReflectionTestUtils.setField(service, "enabled", true);
        ReflectionTestUtils.setField(service, "aiLogDays", 90);
        ReflectionTestUtils.setField(service, "auditLogDays", 365);
        ReflectionTestUtils.setField(service, "archiveDir", tempDir.toString());
        ReflectionTestUtils.setField(service, "batchSize", 2);
        ReflectionTestUtils.setField(service, "maxBatches", 10);
    }

    private AiCallLog aiLog(long id, LocalDateTime createTime) {
        AiCallLog log = new AiCallLog();
        log.setId(id);
        log.setScene("RESUME_SCORE");
        log.setBizId("resume:1");
        log.setProvider("deepseek");
        log.setSuccess(1);
        log.setCreateTime(createTime);
        return log;
    }

    private AuditLog auditLog(long id) {
        AuditLog log = new AuditLog();
        log.setId(id);
        log.setOperatorId(3L);
        log.setOperatorName("admin");
        log.setRole("ADMIN");
        log.setAction("llm_config.update");
        log.setResult("SUCCESS");
        log.setCreateTime(LocalDateTime.now().minusDays(400));
        return log;
    }

    private List<Path> csvFiles() throws Exception {
        try (Stream<Path> files = Files.list(tempDir)) {
            return files.filter(p -> p.toString().endsWith(".csv")).toList();
        }
    }

    @Test
    void 归档后删行且同批次写进同一个文件() throws Exception {
        LocalDateTime old = LocalDateTime.now().minusDays(120);
        when(aiMapper.selectList(any()))
                .thenReturn(List.of(aiLog(1, old), aiLog(2, old)))   // 第一批：满 batchSize
                .thenReturn(List.of(aiLog(3, old)))                  // 第二批：不满，结束
                .thenReturn(List.of());
        when(aiMapper.deleteBatchIds(any())).thenReturn(2, 1);

        LogRetentionService.Result result = service.purgeAiCallLogs();

        assertEquals(3, result.archived());
        assertEquals(3, result.deleted());
        List<Path> files = csvFiles();
        assertEquals(1, files.size(), "多批次应追加到同一个 CSV");
        List<String> lines = Files.readAllLines(files.get(0), StandardCharsets.UTF_8);
        assertEquals(1 + 3, lines.size(), "1 行表头 + 3 行数据");
        assertTrue(lines.get(0).startsWith("id,scene"), "表头不带引号，便于 Excel/命令行直接看");
    }

    @Test
    void 没有过期数据时不写文件也不删() throws Exception {
        when(aiMapper.selectList(any())).thenReturn(List.of());

        LogRetentionService.Result result = service.purgeAiCallLogs();

        assertEquals(0, result.archived());
        assertNull(result.archiveFile());
        assertTrue(csvFiles().isEmpty());
        verify(aiMapper, never()).deleteBatchIds(any());
    }

    @Test
    void 审计日志超过保留期同样归档后删除() throws Exception {
        when(auditMapper.selectList(any())).thenReturn(List.of(auditLog(9L)));
        when(auditMapper.deleteBatchIds(any())).thenReturn(1);

        LogRetentionService.Result result = service.purgeAuditLogs();

        assertEquals(1, result.deleted());
        List<String> lines = Files.readAllLines(csvFiles().get(0), StandardCharsets.UTF_8);
        assertEquals(2, lines.size());
        assertTrue(lines.get(0).contains("operator_id"));
    }

    @Test
    void 关闭开关时什么都不做() {
        ReflectionTestUtils.setField(service, "enabled", false);

        LogRetentionService.Result result = service.purgeAiCallLogs();

        assertEquals(0, result.deleted());
        verify(aiMapper, never()).selectList(any());
    }

    @Test
    void 归档写入失败时必须中止删除() {
        ReflectionTestUtils.setField(service, "archiveDir", "Z:\\不存在的盘\\archive");
        when(aiMapper.selectList(any())).thenReturn(List.of(aiLog(1, LocalDateTime.now().minusDays(120))));

        assertThrows(IllegalStateException.class, () -> service.purgeAiCallLogs());
        verify(aiMapper, never()).deleteBatchIds(any());
    }

    @Test
    void CSV字段里的引号会被转义() throws Exception {
        AiCallLog log = aiLog(1, LocalDateTime.now().minusDays(120));
        log.setBizId("resume:\"1\"");
        when(aiMapper.selectList(any())).thenReturn(List.of(log)).thenReturn(List.of());
        when(aiMapper.deleteBatchIds(any())).thenReturn(1);

        service.purgeAiCallLogs();

        String content = Files.readString(csvFiles().get(0), StandardCharsets.UTF_8);
        assertTrue(content.contains("\"resume:\"\"1\"\"\""));
        assertFalse(content.contains("resume:\"1\""), "原始未转义内容不应出现");
    }
}
