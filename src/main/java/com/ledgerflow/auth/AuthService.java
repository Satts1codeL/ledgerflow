package com.ledgerflow.auth;

import com.ledgerflow.common.exception.ConflictException;
import com.ledgerflow.common.exception.UnauthorizedException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.UUID;

/**
 * Handles user registration, credential verification, and profile lookup.
 */
@Service
public class AuthService {

    private static final String INVALID_CREDENTIALS_MESSAGE = "Invalid email or password";
    private static final String DUPLICATE_EMAIL_MESSAGE = "An account with this email already exists";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String normalizedEmail = normalizeEmail(request.email());
        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new ConflictException(DUPLICATE_EMAIL_MESSAGE);
        }

        String passwordHash = passwordEncoder.encode(request.password());
        UserEntity user = new UserEntity(normalizedEmail, passwordHash, request.fullName().trim());
        try {
            UserEntity saved = userRepository.saveAndFlush(user);
            return buildAuthResponse(saved);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException(DUPLICATE_EMAIL_MESSAGE, ex);
        }
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        String normalizedEmail = normalizeEmail(request.email());
        UserEntity user = userRepository.findByEmail(normalizedEmail)
                .orElseThrow(() -> new UnauthorizedException(INVALID_CREDENTIALS_MESSAGE));

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new UnauthorizedException(INVALID_CREDENTIALS_MESSAGE);
        }
        return buildAuthResponse(user);
    }

    @Transactional(readOnly = true)
    public UserSummary getCurrentUser(UUID userId) {
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new UnauthorizedException("User account not found"));
        return UserSummary.from(user);
    }

    private AuthResponse buildAuthResponse(UserEntity user) {
        String token = jwtService.issueToken(user);
        return new AuthResponse(token, "Bearer", jwtService.getExpirationSeconds(), UserSummary.from(user));
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
