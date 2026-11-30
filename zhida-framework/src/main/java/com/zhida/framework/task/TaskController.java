package com.zhida.framework.task;

import com.zhida.common.api.R;
import com.zhida.common.exception.BizException;
import com.zhida.framework.security.SecurityUtils;
import com.zhida.framework.security.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "公共-异步任务")
@RestController
@RequestMapping("/api/common/tasks")
@RequiredArgsConstructor
public class TaskController {

    private final TaskService taskService;

    @Operation(summary = "查询任务状态（前端轮询，仅本人与管理员）")
    @GetMapping("/{id}")
    public R<SysTask> get(@PathVariable Long id) {
        SysTask task = taskService.get(id);
        LoginUser current = SecurityUtils.current();
        if (task.getUserId() != null && !current.isAdmin() && !task.getUserId().equals(current.getId())) {
            throw new BizException(403, "无权查看该任务");
        }
        return R.ok(task);
    }
}
