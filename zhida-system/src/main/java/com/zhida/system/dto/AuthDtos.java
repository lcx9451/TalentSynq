package com.zhida.system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

/** 认证相关请求/响应对象。 */
public final class AuthDtos {

    private AuthDtos() {
    }

    public record RegisterReq(
            @NotBlank(message = "用户名不能为空") @Size(min = 3, max = 32, message = "用户名长度3-32") String username,
            @NotBlank(message = "密码不能为空") @Size(min = 6, max = 64, message = "密码长度6-64") String password,
            @NotBlank(message = "角色不能为空") String role,
            String realName,
            String phone,
            String email) {
    }

    public record LoginReq(
            @NotBlank(message = "用户名不能为空") String username,
            @NotBlank(message = "密码不能为空") String password) {
    }

    public record LoginResp(String token, UserVO user) {
    }

    public record UserVO(Long id, String username, String realName, String phone,
                         String email, String role, Integer status, LocalDateTime createTime) {

        public static UserVO of(com.zhida.system.entity.SysUser u) {
            return new UserVO(u.getId(), u.getUsername(), u.getRealName(), u.getPhone(),
                    u.getEmail(), u.getRole(), u.getStatus(), u.getCreateTime());
        }
    }

    public record UpdateUserReq(String realName, String phone, String email,
                                Integer status, String role, String password) {
    }
}
