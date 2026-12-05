package com.zhida.framework.task;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhida.common.exception.BizException;
import com.zhida.framework.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 异步任务生命周期管理。 */
@Service
@RequiredArgsConstructor
public class TaskService {

    public static final String PENDING = "PENDING";
    public static final String RUNNING = "RUNNING";
    public static final String DONE = "DONE";
    public static final String FAILED = "FAILED";

    private final SysTaskMapper taskMapper;
    private final ObjectMapper objectMapper;

    public SysTask create(String type, Long bizId) {
        SysTask task = new SysTask();
        task.setType(type);
        task.setBizId(bizId);
        task.setStatus(PENDING);
        try {
            task.setUserId(SecurityUtils.currentId());
        } catch (Exception ignored) {
            // 系统内部触发（无登录态）时允许为空
        }
        taskMapper.insert(task);
        return task;
    }

    public void running(Long taskId) {
        update(taskId, RUNNING, null, null);
    }

    public void done(Long taskId, Object result) {
        try {
            update(taskId, DONE, result == null ? null : objectMapper.writeValueAsString(result), null);
        } catch (Exception e) {
            throw new BizException("序列化任务结果失败");
        }
    }

    public void failed(Long taskId, String error) {
        update(taskId, FAILED, null, error);
    }

    /** 同类同业务对象还有几个任务在排队/执行中——用于挡住重复提交（重试入口最容易撞上的就是它）。 */
    public long countActive(String type, Long bizId) {
        if (bizId == null) {
            return 0;
        }
        return taskMapper.selectCount(Wrappers.<SysTask>lambdaQuery()
                .eq(SysTask::getType, type)
                .eq(SysTask::getBizId, bizId)
                .in(SysTask::getStatus, PENDING, RUNNING));
    }

    public SysTask get(Long taskId) {        SysTask task = taskMapper.selectById(taskId);
        if (task == null) {
            throw new BizException("任务不存在");
        }
        return task;
    }

    private void update(Long taskId, String status, String result, String error) {
        SysTask task = taskMapper.selectById(taskId);
        if (task == null) {
            return;
        }
        task.setStatus(status);
        if (result != null) {
            task.setResult(result);
        }
        if (error != null) {
            task.setError(error.length() > 1000 ? error.substring(0, 1000) : error);
        }
        taskMapper.updateById(task);
    }
}
