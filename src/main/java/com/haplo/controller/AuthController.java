package com.haplo.controller;

import com.haplo.common.Result;
import com.haplo.entity.User;
import com.haplo.service.UserService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/auth")
@CrossOrigin(origins = "http://localhost:5173", allowCredentials = "true")
public class AuthController {

    @Autowired
    private UserService userService;

    @PostMapping("/login")
    public Result<Map<String, Object>> login(@RequestBody User loginForm) {
        try {
            User user = userService.login(loginForm.getUsername(), loginForm.getPassword());
            // 简单模拟 Token，实际可用 JWT
            Map<String, Object> map = new HashMap<>();
            map.put("token", "admin-token-" + user.getId());
            map.put("username", user.getUsername());
            return Result.success(map);
        } catch (Exception e) {
            return Result.error(e.getMessage());
        }
    }
}