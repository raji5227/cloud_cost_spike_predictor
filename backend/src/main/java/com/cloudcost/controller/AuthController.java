package com.cloudcost.controller;

import com.cloudcost.dto.AuthDto;
import com.cloudcost.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
public class AuthController {

    private final AuthService authService;

    @PostMapping("/signup")
    public ResponseEntity<AuthDto.ApiResponse<AuthDto.AuthResponse>> signup(
            @Valid @RequestBody AuthDto.SignupRequest req) {
        try {
            return ResponseEntity.ok(AuthDto.ApiResponse.ok("Account created", authService.signup(req)));
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(AuthDto.ApiResponse.error(e.getMessage()));
        }
    }

    @PostMapping("/login")
    public ResponseEntity<AuthDto.ApiResponse<AuthDto.AuthResponse>> login(
            @Valid @RequestBody AuthDto.LoginRequest req) {
        try {
            return ResponseEntity.ok(AuthDto.ApiResponse.ok("Login successful", authService.login(req)));
        } catch (RuntimeException e) {
            return ResponseEntity.status(401).body(AuthDto.ApiResponse.error(e.getMessage()));
        }
    }
}
