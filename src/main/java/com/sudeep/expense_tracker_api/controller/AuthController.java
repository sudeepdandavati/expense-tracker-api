package com.sudeep.expense_tracker_api.controller;

import com.sudeep.expense_tracker_api.entity.User;
import com.sudeep.expense_tracker_api.service.UserService;
import com.sudeep.expense_tracker_api.service.JwtService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/auth")
public class AuthController {

    @Autowired
    private UserService userService;

    @Autowired
    private JwtService jwtService;

    @PostMapping("/register")
    public User registerUser(@RequestBody User user) {
        return userService.registerUser(user);
    }

    @PostMapping("/login")
    public Map<String, String> login(@RequestBody User user) {
        boolean isValid = userService.validateUser(
                user.getUsername(),
                user.getPassword()
        );

        if (isValid) {
            String token = jwtService.generateToken(user.getUsername());
            return Map.of("token", token);
        } else {
            throw new RuntimeException("Invalid username or password!");
        }
    }
}