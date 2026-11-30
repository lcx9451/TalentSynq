package com.zhida.system.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.zhida.common.enums.Role;
import com.zhida.common.exception.BizException;
import com.zhida.framework.security.JwtUtil;
import com.zhida.framework.security.LoginUser;
import com.zhida.framework.security.SecurityUtils;
import com.zhida.system.dto.AuthDtos.LoginReq;
import com.zhida.system.dto.AuthDtos.LoginResp;
import com.zhida.system.dto.AuthDtos.RegisterReq;
import com.zhida.system.dto.AuthDtos.UserVO;
import com.zhida.system.entity.SysUser;
import com.zhida.system.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Duration;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final SysUserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    /** Redis 可选：未接入时跳过防爆破计数（本地极简模式降级） */
    private final ObjectProvider<StringRedisTemplate> redisProvider;

    private static final int FAIL_LIMIT = 5;
    private static final Duration FAIL_WINDOW = Duration.ofMinutes(15);

    public UserVO register(RegisterReq req) {
        if (!Role.registerable(req.role())) {
            throw new BizException("不支持注册该角色");
        }
        Long count = userMapper.selectCount(Wrappers.<SysUser>lambdaQuery()
                .eq(SysUser::getUsername, req.username()));
        if (count > 0) {
            throw new BizException("用户名已存在");
        }
        SysUser user = new SysUser();
        user.setUsername(req.username());
        user.setPassword(passwordEncoder.encode(req.password()));
        user.setRealName(req.realName());
        user.setPhone(req.phone());
        user.setEmail(req.email());
        user.setRole(req.role());
        user.setStatus(0);
        userMapper.insert(user);
        return UserVO.of(user);
    }

    public LoginResp login(LoginReq req) {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        String failKey = "login:fail:" + req.username();
        if (redis != null) {
            String count = redis.opsForValue().get(failKey);
            if (count != null && Integer.parseInt(count) >= FAIL_LIMIT) {
                throw new BizException("密码错误次数过多，账号已临时锁定，请15分钟后再试");
            }
        }
        SysUser user = userMapper.selectOne(Wrappers.<SysUser>lambdaQuery()
                .eq(SysUser::getUsername, req.username()));
        if (user == null || !passwordEncoder.matches(req.password(), user.getPassword())) {
            if (redis != null) {
                Long n = redis.opsForValue().increment(failKey);
                redis.expire(failKey, FAIL_WINDOW);
                long left = FAIL_LIMIT - (n == null ? 1 : n);
                if (left > 0 && left <= 2) {
                    throw new BizException("用户名或密码错误，剩余尝试次数：" + left);
                }
            }
            throw new BizException("用户名或密码错误");
        }
        if (redis != null) {
            redis.delete(failKey);
        }
        if (user.getStatus() != null && user.getStatus() != 0) {
            throw new BizException("账号已被禁用，请联系管理员");
        }
        String token = jwtUtil.generate(user.getId(), user.getUsername(), user.getRole());
        return new LoginResp(token, UserVO.of(user));
    }

    public UserVO me() {
        LoginUser login = SecurityUtils.current();
        SysUser user = userMapper.selectById(login.getId());
        if (user == null) {
            throw new BizException(401, "用户不存在");
        }
        return UserVO.of(user);
    }
}
