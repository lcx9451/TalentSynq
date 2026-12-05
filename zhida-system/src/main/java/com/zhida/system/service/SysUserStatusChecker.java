package com.zhida.system.service;

import com.zhida.framework.security.UserStatusChecker;
import com.zhida.system.entity.SysUser;
import com.zhida.system.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 账号状态校验：sys_user.status = 0 正常，1 禁用；查不到用户视为不可用（如已被删除）。 */
@Component
@RequiredArgsConstructor
public class SysUserStatusChecker implements UserStatusChecker {

    private final SysUserMapper userMapper;

    @Override
    public boolean isActive(Long userId) {
        if (userId == null) {
            return false;
        }
        SysUser user = userMapper.selectById(userId);
        return user != null && (user.getStatus() == null || user.getStatus() == 0);
    }
}
