package com.cloudcost.service;

import com.cloudcost.config.JwtUtil;
import com.cloudcost.dto.AuthDto;
import com.cloudcost.model.*;
import com.cloudcost.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepo;
    private final BudgetSettingsRepository budgetRepo;
    private final PasswordEncoder encoder;
    private final JwtUtil jwtUtil;
    private final EmailService emailService;

    @Transactional
    public AuthDto.AuthResponse signup(AuthDto.SignupRequest req) {
        if (userRepo.existsByEmail(req.getEmail()))
            throw new RuntimeException("Email already registered");

        User user = User.builder()
            .name(req.getName())
            .email(req.getEmail())
            .password(encoder.encode(req.getPassword()))
            .build();
        user = userRepo.save(user);

        budgetRepo.save(BudgetSettings.builder().user(user).build());
        emailService.sendWelcomeEmail(user.getEmail(), user.getName());

        return buildResponse(user);
    }

    public AuthDto.AuthResponse login(AuthDto.LoginRequest req) {
        User user = userRepo.findByEmail(req.getEmail())
            .orElseThrow(() -> new RuntimeException("Email not registered"));
        if (!encoder.matches(req.getPassword(), user.getPassword()))
            throw new RuntimeException("Incorrect password");
        return buildResponse(user);
    }

    private AuthDto.AuthResponse buildResponse(User user) {
        String token = jwtUtil.generateToken(user.getEmail(), user.getId());
        return AuthDto.AuthResponse.builder()
            .token(token).userId(user.getId())
            .name(user.getName()).email(user.getEmail())
            .avatarInitials(user.getAvatarInitials())
            .build();
    }
}
