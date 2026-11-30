package com.zhida.resume.service;

import com.zhida.common.exception.BizException;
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
        String objectKey = "resume/" + userId + "/" + UUID.randomUUID() + "." + ext;
        try (InputStream in = file.getInputStream()) {
            storageService.put(objectKey, in, file.getSize(), file.getContentType());
        }
        Resume resume = new Resume();
        resume.setUserId(userId);
        resume.setTitle((title == null || title.isBlank())
                ? stripExt(file.getOriginalFilename()) + "（解析中）"
                : title);
        resume.setStatus("DRAFT");
        resume.setDeleted(0);
        resume.setFileObjectKey(objectKey);
        resumeMapper.insert(resume);
        Long taskId = taskService.create(TASK_TYPE_RESUME_PARSE, resume.getId()).getId();
        Long resumeId = resume.getId();
        // 事务提交后再触发异步解析：避免异步线程读库时事务尚未提交（saveParsedResume 读不到记录）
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
        return new UploadResp(resumeId, taskId);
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