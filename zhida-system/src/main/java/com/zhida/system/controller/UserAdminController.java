package com.zhida.system.controller;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhida.common.api.PageResult;
import com.zhida.common.api.R;
import com.zhida.common.exception.BizException;
import com.zhida.framework.audit.Audit;
import com.zhida.framework.security.SecurityUtils;
import com.zhida.system.dto.AuthDtos.UpdateUserReq;
import com.zhida.system.dto.AuthDtos.UserVO;
import com.zhida.system.entity.SysUser;
import com.zhida.system.mapper.SysUserMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "管理端-用户管理")
@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class UserAdminController {

    private final SysUserMapper userMapper;
    private final PasswordEncoder passwordEncoder;

    @Operation(summary = "分页查询用户")
    @GetMapping
    public R<PageResult<UserVO>> page(@RequestParam(defaultValue = "1") long pageNum,
                                      @RequestParam(defaultValue = "10") long pageSize,
                                      @RequestParam(required = false) String keyword,
                                      @RequestParam(required = false) String role) {
        Page<SysUser> page = userMapper.selectPage(new Page<>(pageNum, pageSize),
                Wrappers.<SysUser>lambdaQuery()
                        .and(StringUtils.hasText(keyword), w -> w
                                .like(SysUser::getUsername, keyword)
                                .or().like(SysUser::getRealName, keyword))
                        .eq(StringUtils.hasText(role), SysUser::getRole, role)
                        .orderByDesc(SysUser::getId));
        List<UserVO> list = page.getRecords().stream().map(UserVO::of).toList();
        return R.ok(new PageResult<>(page.getTotal(), page.getPages(), page.getCurrent(), page.getSize(), list));
    }

    @Operation(summary = "更新用户（状态/角色/资料/重置密码）")
    @PutMapping("/{id}")
    @Audit(action = "user.update", target = "sys_user")
    public R<Void> update(@PathVariable Long id, @RequestBody UpdateUserReq req) {
        SysUser user = userMapper.selectById(id);
        if (user == null) {
            throw new BizException("用户不存在");
        }
        if (req.realName() != null) user.setRealName(req.realName());
        if (req.phone() != null) user.setPhone(req.phone());
        if (req.email() != null) user.setEmail(req.email());
        if (req.status() != null) user.setStatus(req.status());
        if (req.role() != null) user.setRole(req.role());
        if (StringUtils.hasText(req.password())) {
            user.setPassword(passwordEncoder.encode(req.password()));
        }
        userMapper.updateById(user);
        return R.ok();
    }

    @Operation(summary = "删除用户")
    @DeleteMapping("/{id}")
    @Audit(action = "user.delete", target = "sys_user")
    public R<Void> delete(@PathVariable Long id) {
        if (id.equals(SecurityUtils.currentId())) {
            throw new BizException("不能删除自己");
        }
        userMapper.deleteById(id);
        return R.ok();
    }
}
