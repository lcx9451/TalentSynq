package com.zhida.resume.service;

import com.zhida.common.exception.BizException;
import com.zhida.framework.file.FileTypeSniffer;
import com.zhida.framework.security.SecurityUtils;
import com.zhida.framework.storage.StorageService;
import com.zhida.framework.task.TaskService;
import com.zhida.resume.dto.ResumeDtos.UploadResp;
import com.zhida.resume.entity.Resume;
import com.zhida.resume.mapper.ResumeMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * 简历上传（同步事务）。
 * 文本抽取下沉至 {@link ResumeTextExtractor}（独立组件，打破与解析执行器的依赖环路）；
 * 异步解析入口在 {@link ResumeParseExecutor}（独立 Bean，保证 @Async 经代理生效；
 * 由本类事务 afterCommit 触发，确保解析落库时简历主记录已提交可见）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ResumeFileService {

    private static final long MAX_SIZE = 20L * 1024 * 1024;
    /** docx 结构探测的扫描上限：word/document.xml 一定在压缩包前部，2MB 足够覆盖。 */
    private static final long DOCX_MARKER_SCAN_BYTES = 2L * 1024 * 1024;
    private static final Set<String> ALLOWED_EXT = Set.of("pdf", "doc", "docx");

    public static final String TASK_TYPE_RESUME_PARSE = "RESUME_PARSE";

    private final StorageService storageService;
    private final TaskService taskService;
    private final ResumeMapper resumeMapper;
    private final ResumeParseExecutor parseExecutor;

    /**
     * 上传简历：保存原件 → 创建 resume + sys_task → 触发异步解析。
     * 返回 resumeId + taskId，前端轮询 /api/common/tasks/{taskId}。
     */
    @Transactional
    public UploadResp upload(MultipartFile file, String title) throws Exception {
        Long userId = SecurityUtils.currentId();
        if (file == null || file.isEmpty()) {
            throw new BizException("请选择要上传的简历文件");
        }
        if (file.getSize() > MAX_SIZE) {
            throw new BizException("简历文件不能超过 20MB");
        }
        String ext = extension(file.getOriginalFilename());
        if (!ALLOWED_EXT.contains(ext)) {
            throw new BizException("仅支持 pdf/doc/docx 格式");
        }
        // 扩展名可以随手改，内容不会：按文件头确认真实类型，避免把任意文件喂给 POI/PDFBox
        String realExt = resolveRealExt(file, ext);
        if (!ext.equals(realExt)) {
            log.info("上传文件扩展名与内容不一致，按内容解析：uploadExt={} realExt={} size={}", ext, realExt, file.getSize());
        }
        String objectKey = "resume/" + userId + "/" + UUID.randomUUID() + "." + realExt;
        try (InputStream in = file.getInputStream()) {
            storageService.put(objectKey, in, file.getSize(), file.getContentType());
        }
        Resume resume = new Resume();
        resume.setUserId(userId);
        resume.setTitle((title == null || title.isBlank())
                ? stripExt(file.getOriginalFilename()) + ResumeService.PARSING_SUFFIX
                : title);
        resume.setStatus("DRAFT");
        resume.setDeleted(0);
        resume.setFileObjectKey(objectKey);
        resumeMapper.insert(resume);
        Long taskId = taskService.create(TASK_TYPE_RESUME_PARSE, resume.getId()).getId();
        Long resumeId = resume.getId();
        runAfterCommit(resumeId, taskId, objectKey, realExt);
        return new UploadResp(resumeId, taskId);
    }

    /**
     * 重试解析：原件还在对象存储里，就没必要让用户重新上传一遍。
     *
     * <p>三道前置（缺一道都会打出脏数据）：
     * <ol>
     *   <li>归属：只能重试自己的简历；</li>
     *   <li>有原件：手工新建的简历没有 fileObjectKey，重试无从谈起；</li>
     *   <li>没有正在跑的任务：否则同一个 resume 会被两个解析线程同时覆盖 items/skills。</li>
     * </ol>
     * 状态只挡 COMPLETED——已成功的简历重跑会覆盖用户手改过的内容，业务上不该允许。
     */
    @Transactional
    public UploadResp reparse(Long resumeId) {
        Long userId = SecurityUtils.currentId();
        Resume resume = resumeMapper.selectById(resumeId);
        if (resume == null || Integer.valueOf(1).equals(resume.getDeleted())) {
            throw new BizException("简历不存在");
        }
        if (!userId.equals(resume.getUserId())) {
            throw new BizException(403, "无权操作他人简历");
        }
        String objectKey = resume.getFileObjectKey();
        if (objectKey == null || objectKey.isBlank()) {
            throw new BizException("这条简历没有原始文件，无法重新解析");
        }
        if ("COMPLETED".equals(resume.getStatus())) {
            throw new BizException("简历已解析完成，无需重试");
        }
        if (taskService.countActive(TASK_TYPE_RESUME_PARSE, resumeId) > 0) {
            throw new BizException("该简历正在解析中，请稍候");
        }
        String ext = extension(objectKey);
        Long taskId = taskService.create(TASK_TYPE_RESUME_PARSE, resumeId).getId();
        runAfterCommit(resumeId, taskId, objectKey, ext);
        log.info("重试解析: resumeId={} taskId={} ext={}", resumeId, taskId, ext);
        return new UploadResp(resumeId, taskId);
    }

    /** 事务提交后再触发异步解析：避免异步线程读库时事务尚未提交（saveParsedResume 读不到记录）。 */
    private void runAfterCommit(Long resumeId, Long taskId, String objectKey, String ext) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    parseExecutor.parseAsync(resumeId, taskId, objectKey, ext);
                }
            });
        } else {
            parseExecutor.parseAsync(resumeId, taskId, objectKey, ext);
        }
    }

    /** 按文件头确认真实类型；docx/xlsx 都能通过 zip 头，需要再确认包里是 Word 文档结构。 */    private String resolveRealExt(MultipartFile file, String ext) throws Exception {
        byte[] head;
        try (InputStream in = file.getInputStream()) {
            head = FileTypeSniffer.readHead(in);
        }
        String kind = FileTypeSniffer.sniff(head);
        boolean wordDocument = false;
        if (FileTypeSniffer.ZIP.equals(kind)) {
            try (InputStream in = file.getInputStream()) {
                wordDocument = FileTypeSniffer.containsAscii(in, "word/document.xml", DOCX_MARKER_SCAN_BYTES);
            }
        }
        return FileTypeSniffer.verify(ext, kind, wordDocument);
    }

    private String extension(String filename) {
        if (filename == null) {
            return "";
        }
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            throw new BizException("文件缺少扩展名");
        }
        return filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private String stripExt(String filename) {
        if (filename == null) {
            return "未命名简历";
        }
        int dot = filename.lastIndexOf('.');
        return dot > 0 ? filename.substring(0, dot) : filename;
    }
}