package com.zhida.resume.service;

import com.zhida.common.exception.BizException;
import com.zhida.framework.security.LoginUser;
import com.zhida.framework.storage.StorageService;
import com.zhida.framework.task.SysTask;
import com.zhida.framework.task.TaskService;
import com.zhida.resume.dto.ResumeDtos.UploadResp;
import com.zhida.resume.entity.Resume;
import com.zhida.resume.mapper.ResumeMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 重试解析的三道前置：归属、有原件、没有正在跑的任务。
 * 每一道都对应一次真实的脏数据风险，所以逐条钉住。
 */
class ResumeReparseTest {

    private ResumeMapper resumeMapper;
    private TaskService taskService;
    private ResumeParseExecutor parseExecutor;
    private ResumeFileService service;

    @BeforeEach
    void setUp() {
        resumeMapper = mock(ResumeMapper.class);
        taskService = mock(TaskService.class);
        parseExecutor = mock(ResumeParseExecutor.class);
        service = new ResumeFileService(mock(StorageService.class), taskService, resumeMapper, parseExecutor);
        LoginUser user = new LoginUser(1L, "candidate", "x", "CANDIDATE");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities()));
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private Resume resume(Long owner, String status, String key) {
        Resume r = new Resume();
        r.setId(10L);
        r.setUserId(owner);
        r.setStatus(status);
        r.setFileObjectKey(key);
        r.setDeleted(0);
        return r;
    }

    @Test
    void 手工新建的简历没有原件_不能重试() {
        when(resumeMapper.selectById(10L)).thenReturn(resume(1L, "DRAFT", null));

        BizException e = assertThrows(BizException.class, () -> service.reparse(10L));
        assertTrue(e.getMessage().contains("没有原始文件"));
        verify(parseExecutor, never()).parseAsync(anyLong(), anyLong(), anyString(), anyString());
    }

    @Test
    void 已解析完成的简历不允许重跑覆盖用户手改内容() {
        when(resumeMapper.selectById(10L)).thenReturn(resume(1L, "COMPLETED", "resume/1/a.pdf"));

        BizException e = assertThrows(BizException.class, () -> service.reparse(10L));
        assertTrue(e.getMessage().contains("已解析完成"));
    }

    @Test
    void 已有任务在跑时挡住重复解析() {
        when(resumeMapper.selectById(10L)).thenReturn(resume(1L, "DRAFT", "resume/1/a.pdf"));
        when(taskService.countActive(anyString(), anyLong())).thenReturn(1L);

        BizException e = assertThrows(BizException.class, () -> service.reparse(10L));
        assertTrue(e.getMessage().contains("正在解析中"));
    }

    @Test
    void 他人简历返回403() {
        when(resumeMapper.selectById(10L)).thenReturn(resume(2L, "DRAFT", "resume/2/a.pdf"));

        BizException e = assertThrows(BizException.class, () -> service.reparse(10L));
        assertEquals(403, e.getCode());
    }

    @Test
    void 条件齐备时复用原对象键重跑() {
        when(resumeMapper.selectById(10L)).thenReturn(resume(1L, "DRAFT", "resume/1/a.docx"));
        when(taskService.countActive(anyString(), anyLong())).thenReturn(0L);
        SysTask task = new SysTask();
        task.setId(99L);
        when(taskService.create(eq(ResumeFileService.TASK_TYPE_RESUME_PARSE), eq(10L))).thenReturn(task);

        UploadResp resp = service.reparse(10L);

        assertEquals(10L, resp.resumeId());
        assertEquals(99L, resp.taskId());
        // 扩展名从对象键里取，而不是再问一遍用户
        verify(parseExecutor).parseAsync(eq(10L), eq(99L), eq("resume/1/a.docx"), eq("docx"));
    }
}
