
package com.cmpt276.frasercare.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.dao.EmptyResultDataAccessException;
import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/account")
public class AccountSettingsController {

    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;

    public AccountSettingsController(
            JdbcTemplate jdbc,
            PasswordEncoder encoder) {
        this.jdbc = jdbc;
        this.encoder = encoder;
    }

    public record ProfileUpdate(String fullName) {}

    public record PasswordUpdate(
            String currentPassword,
            String newPassword,
            String confirmPassword) {}

    // Update full name
    @PutMapping("/profile")
    public ResponseEntity<String> updateProfile(
            @RequestBody ProfileUpdate request,
            Authentication authentication) {

        if (request.fullName() == null) {
            return ResponseEntity.badRequest()
                    .body("Full name is required.");
        }

        String fullName = request.fullName().trim();

        if (fullName.length() > 255 ||
                !fullName.matches("\\p{L}[\\p{L} .'-]*")) {
            return ResponseEntity.badRequest()
                    .body("Please enter a valid full name.");
        }

        int updated = jdbc.update(
                "UPDATE auth_users SET full_name = ? WHERE username = ?",
                fullName,
                authentication.getName()
        );

        if (updated == 0) {
            return ResponseEntity.notFound().build();
        }

        return ResponseEntity.ok("Profile updated successfully!");
    }

    // Change password
    @PutMapping("/password")
    public ResponseEntity<String> changePassword(
            @RequestBody PasswordUpdate request,
            Authentication authentication) {

        if (request.currentPassword() == null ||
                request.newPassword() == null ||
                request.confirmPassword() == null) {
            return ResponseEntity.badRequest()
                    .body("All fields are required.");
        }

        if (request.newPassword().length() < 8 ||
                request.newPassword()
                    .getBytes(StandardCharsets.UTF_8).length > 72) {
            return ResponseEntity.badRequest()
                    .body("Password must be at least 8 characters and at most 72 bytes.");
        }

        if (!request.newPassword().equals(request.confirmPassword())) {
            return ResponseEntity.badRequest()
                    .body("New passwords do not match.");
        }

        String email = authentication.getName();
        String storedPassword;

        try {
            storedPassword = jdbc.queryForObject(
                    "SELECT password FROM auth_users WHERE username = ?",
                    String.class,
                    email
            );
        } catch (EmptyResultDataAccessException e) {
            return ResponseEntity.notFound().build();
        }

        if (request.currentPassword()
                .getBytes(StandardCharsets.UTF_8).length > 72 ||
                storedPassword == null ||
                !encoder.matches(request.currentPassword(), storedPassword)) {
            return ResponseEntity.badRequest()
                    .body("Current password is incorrect.");
        }

        if (encoder.matches(request.newPassword(), storedPassword)) {
            return ResponseEntity.badRequest()
                    .body("New password must be different from the current password.");
        }

        int updated = jdbc.update(
                "UPDATE auth_users SET password = ? WHERE username = ? AND password = ?",
                encoder.encode(request.newPassword()),
                email,
                storedPassword
        );

        if (updated == 0) {
            return ResponseEntity.status(409)
                    .body("Password has changed. Please try again.");
        }

        return ResponseEntity.ok("Password changed successfully!");
    }
}
