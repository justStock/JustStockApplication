package net.juststock.trading.controller;

import jakarta.validation.Valid;
import net.juststock.trading.domain.user.UserProfile;
import net.juststock.trading.dto.*;
import net.juststock.trading.repository.OtpSessionRepository;
import net.juststock.trading.repository.UserProfileRepository;
import net.juststock.trading.service.ExpiredSignalsCleanupService;
import net.juststock.trading.service.JwtService;
import net.juststock.trading.service.interfaces.OtpService;
import net.juststock.trading.util.PhoneNormalizer;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class UserAuthController {

    private final UserProfileRepository users;
    private final JwtService jwt;
    private final OtpService otpService;
    private final OtpSessionRepository otpRepo;
    private final ExpiredSignalsCleanupService cleanupService;

    public UserAuthController(ExpiredSignalsCleanupService cleanupService,
                              UserProfileRepository users,
                              JwtService jwt,
                              OtpService otpService,
                              OtpSessionRepository otpRepo) {
        this.users = users;
        this.jwt = jwt;
        this.otpService = otpService;
        this.otpRepo = otpRepo;
        this.cleanupService = cleanupService;
    }

    
    @PostMapping("/register/start")
    public ResponseEntity<?> registerStart(@Valid @RequestBody RegisterStartReq req) {
        cleanupService.purgeExpiredMessages();

        String normalized = PhoneNormalizer.normalizeE164Loose(req.phone());
        if (normalized == null || normalized.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid phone number"));
        }

        // If already present -> ask to login instead
        if (users.existsByContactNumber(normalized)) {
            return ResponseEntity.status(409).body(Map.of(
                    "error", "Contact already registered. Please login.",
                    "loginAllowed", true
            ));
        }

        // Create new user (unverified)
        UserProfile user = new UserProfile();
        user.setContactNumber(normalized);
        user.setFullName(req.fullName());
        user.setVerified(false);
        user = users.save(user);

        // Send OTP to the RAW phone (service may normalize internally)
        otpService.requestOtp(req.phone());

        return ResponseEntity.ok(Map.of(
                "message", "OTP sent",
                "userId", user.getId(),
                "phone", user.getContactNumber()
        ));
    }

    /** Step 2 (Register): verify OTP, then issue token */
    @PostMapping("/register/verify")
    public ResponseEntity<?> registerVerify(@Valid @RequestBody RegisterVerifyReq req) {
        cleanupService.purgeExpiredMessages();

        boolean ok = otpService.verifyOtp(req.phone(), req.code());
        if (!ok) {
            return ResponseEntity.status(401).body(Map.of("error", "Invalid or expired OTP"));
        }

        String normalized = PhoneNormalizer.normalizeE164Loose(req.phone());
        var optUser = users.findByContactNumber(normalized);
        if (optUser.isEmpty()) {
            return ResponseEntity.status(404).body(Map.of(
                    "error", "User not found. Please register.",
                    "requiresRegistration", true
            ));
        }

        UserProfile user = optUser.get();
        if (!user.isVerified()) {
            user.setVerified(true);
            users.save(user);
        }

        String access = buildAccessToken(user);
        cleanupOtp(req.phone());

        return ResponseEntity.ok(new LoginResponse(
                access, null,
                new UserProfileDTO(user.getId(), user.getFullName(), user.getContactNumber())
        ));
    }

    // -------------
    // Login Flow
    // -------------

    /** Step 1 (Login): send OTP only if contact exists, else ask to register */
    @PostMapping("/login/send")
    public ResponseEntity<?> loginSend(@Valid @RequestBody LoginSendReq req) {
        cleanupService.purgeExpiredMessages();

        String normalized = PhoneNormalizer.normalizeE164Loose(req.phone());
        if (normalized == null || normalized.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid phone number"));
        }

        if (!users.existsByContactNumber(normalized)) {
            return ResponseEntity.status(404).body(Map.of(
                    "error", "Contact not registered. Please register.",
                    "requiresRegistration", true
            ));
        }

        otpService.requestOtp(req.phone());
        return ResponseEntity.ok(Map.of("message", "OTP sent"));
    }

    /** Step 2 (Login): verify OTP, ensure user exists, then issue token */
    @PostMapping("/login/verify")
    public ResponseEntity<?> loginVerify(@Valid @RequestBody LoginVerifyReq req) {
        cleanupService.purgeExpiredMessages();

        boolean ok = otpService.verifyOtp(req.phone(), req.code());
        if (!ok) {
            return ResponseEntity.status(401).body(Map.of("error", "Invalid or expired OTP"));
        }

        String normalized = PhoneNormalizer.normalizeE164Loose(req.phone());
        var optUser = users.findByContactNumber(normalized);
        if (optUser.isEmpty()) {
            return ResponseEntity.status(404).body(Map.of(
                    "error", "User not found. Please register.",
                    "requiresRegistration", true
            ));
        }

        UserProfile user = optUser.get();
        String access = buildAccessToken(user);
        cleanupOtp(req.phone());

        return ResponseEntity.ok(new LoginResponse(
                access, null,
                new UserProfileDTO(user.getId(), user.getFullName(), user.getContactNumber())
        ));
    }

    // -------------
    // Helpers
    // -------------

    private String buildAccessToken(UserProfile user) {
        int ver = user.getTokenVersion();
        var claims = Map.<String, Object>of(
                "uid", user.getId(),
                "ver", ver,
                "name", user.getFullName(),
                "phone", user.getContactNumber(),
                "createdAt", user.getCreatedAt() != null ? user.getCreatedAt().toString() : null,
                "verified", user.isVerified()
        );
        return jwt.createAccessToken(user.getContactNumber(), claims);
    }

    private void cleanupOtp(String raw) {
        String normalized = PhoneNormalizer.normalizeE164Loose(raw);
        try {
            otpRepo.deleteByMobileNumber(raw);
            if (normalized != null && !normalized.equals(raw)) {
                otpRepo.deleteByMobileNumber(normalized);
            }
        } catch (Exception ignored) {}
    }
}
