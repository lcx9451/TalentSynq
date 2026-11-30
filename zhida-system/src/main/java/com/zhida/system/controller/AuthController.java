package com.zhida.system.controller;

import com.zhida.common.api.R;
import com.zhida.system.dto.AuthDtos.LoginReq;
import com.zhida.system.dto.AuthDtos.LoginResp;
import com.zhida.system.dto.AuthDtos.RegisterReq;
import com.zhida.system.dto.AuthDtos.UserVO;
import com.zhida.system.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "认证")
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @Operation(summary = "注册（仅求职者/HR）")
    @PostMapping("/register")
    public R<UserVO> register(@Valid @RequestBody RegisterReq req) {
        return R.ok(authService.register(req));
    }

    @Operation(summary = "登录")
    @PostMapping("/login")
    public R<LoginResp> login(@Valid @RequestBody LoginReq req) {
        return R.ok(authService.login(req));
    }

    @Operation(summary = "当前用户信息")
    @GetMapping("/me")
    public R<UserVO> me() {
        return R.ok(authService.me());
    }
}
